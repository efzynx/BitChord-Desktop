package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.extension

/** Downloads resolved audio into the user's own BitChord folder. */
object DesktopDownloadManager {
    private val activeJobs = ConcurrentHashMap<String, Job>()

    /** Keeps an interrupted transfer in place and resumes it when the user tries again. */
    suspend fun download(
        song: Song,
        quality: String = DesktopPersistence().string("download_quality", "AUTO"),
        preferredSourceId: String? = null,
        resolvedSong: Song? = null,
        excludedSourceIds: Set<String> = emptySet(),
        allowQualitySwitchOverride: Boolean? = null,
        allowProviderSwitchOverride: Boolean? = null,
        onProgress: (downloaded: Long, total: Long?) -> Unit = { _, _ -> },
    ): Result<Song> {
        val job = currentCoroutineContext()[Job]
        if (job != null) activeJobs[song.videoId] = job
        return try {
            require(song.localPath == null) { "This track is already local" }
            val allowProviderSwitch = allowProviderSwitchOverride ?: DesktopPersistence().downloadAutoSwitch()
            val allowQualitySwitch = allowQualitySwitchOverride ?: false
            DesktopTrackLog.log(
                "downloading '${song.title}' via ${preferredSourceId ?: "auto"} ($quality, providerSwitch=$allowProviderSwitch, qualityFallback=${allowQualitySwitch || quality.equals("AUTO", ignoreCase = true)})",
            )
            val stream = DesktopMusicSources.resolveForDownload(
                song = song,
                qualityOverride = quality,
                preferredSourceId = preferredSourceId,
                resolvedSong = resolvedSong,
                allowAutoSwitch = allowQualitySwitch,
                allowProviderSwitch = allowProviderSwitch,
                excludedSourceIds = excludedSourceIds,
                onProgress = onProgress,
            ).getOrThrow()
            val directory = downloadDirectory()
            Files.createDirectories(directory)
            val safeName = safeFileStem(song)
            // A manifest is an index of the audio, not the audio: fetched as a file it saved a few
            // KB of XML as `.flac`. Its segments are fMP4, so it can only become FLAC or M4A.
            val manifest = DesktopManifestDownload.isManifest(stream)
            val extension = if (stream.url.startsWith("file:", ignoreCase = true)) {
                runCatching { Path.of(URI(stream.url)).extension.lowercase() }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: stream.format.fileExtension()
            } else {
                stream.format.fileExtension().let { if (manifest && it != "flac") "m4a" else it }
            }
            val target = directory.resolve("$safeName.$extension")
            val temporary = directory.resolve(".$safeName.$extension.part")
            if (Files.isRegularFile(target) && Files.size(target) > 0L) {
                return Result.success(completeDownload(song, target, stream.format, stream.metadata, resolvedSong))
            }

            if (stream.url.startsWith("file:", ignoreCase = true)) {
                val localSource = Path.of(URI(stream.url))
                check(Files.isRegularFile(localSource) && Files.size(localSource) > 0L) {
                    "Local extension file missing or empty"
                }
                val size = Files.size(localSource)
                onProgress(size, size)
                Files.copy(localSource, temporary, StandardCopyOption.REPLACE_EXISTING)
                runCatching {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                }.getOrElse {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
                }
                val workRoot = DesktopExtensionBridge.defaultWorkRoot().toPath().toAbsolutePath().normalize()
                if (localSource.toAbsolutePath().normalize().startsWith(workRoot)) {
                    runCatching { Files.deleteIfExists(localSource) }
                }
                return Result.success(completeDownload(song, target, stream.format, stream.metadata, resolvedSong))
            }

            if (manifest) {
                // Segments are fetched and joined whole, so there is no partial file to resume.
                Files.deleteIfExists(temporary)
                Files.newOutputStream(temporary).buffered().use { output ->
                    DesktopManifestDownload.save(
                        stream,
                        extension,
                        output,
                        tempDir = java.io.File(System.getProperty("java.io.tmpdir")),
                        userAgent = DOWNLOAD_USER_AGENT,
                    ) { done, total -> onProgress(done, total) }
                }
                check(Files.size(temporary) > 0L) { "Download failed: nothing was sent" }
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
                return Result.success(completeDownload(song, target, stream.format, stream.metadata, resolvedSong))
            }

            val existing = if (Files.isRegularFile(temporary)) Files.size(temporary) else 0L
            val request = DesktopDownloadHttp.request(
                stream.url,
                DOWNLOAD_USER_AGENT,
                stream.headers,
                rangeFrom = existing.takeIf { it > 0L },
            )
            DesktopDownloadHttp.client.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "Download failed (HTTP ${response.code})" }
                val body = response.body
                val append = existing > 0L && response.code == HTTP_PARTIAL
                val offset = if (append) existing else 0L
                val total = response.header("Content-Range")
                    ?.substringAfterLast('/')
                    ?.toLongOrNull()
                    ?.takeIf { it > 0L }
                    ?: body.contentLength().takeIf { it > 0L }?.let { it + offset }
                if (!append && existing > 0L) Files.deleteIfExists(temporary)
                Files.newOutputStream(
                    temporary,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                    if (append) StandardOpenOption.APPEND else StandardOpenOption.TRUNCATE_EXISTING,
                ).use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var downloaded = offset
                        onProgress(downloaded, total)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                    }
                }
            }
            check(Files.size(temporary) > 0L) { "Download failed: nothing was sent" }
            runCatching {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }.getOrElse {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
            Result.success(completeDownload(song, target, stream.format, stream.metadata, resolvedSong))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            Result.failure(failure)
        } finally {
            if (job != null) activeJobs.remove(song.videoId, job)
        }
    }

    fun cancel(videoId: String) {
        activeJobs[videoId]?.cancel(CancellationException("Download cancelled"))
    }

    /**
     * The file saved for [song], or null when the record has outlived it.
     *
     * A download record is a claim about a folder this app does not own: the listener is expected
     * to manage it with a file manager, so an entry can name a file that has since been moved or
     * deleted. Android checks before it answers for the same reason — without it the player is
     * handed a path that is simply not there and the track refuses to play, saying only "could not
     * open stream".
     */
    fun savedFile(song: Song): Path? {
        val path = song.localPath?.let { runCatching { Path.of(it) }.getOrNull() }
            ?: song.localUri?.takeIf { it.startsWith("file:") }
                ?.let { runCatching { Path.of(URI(it)) }.getOrNull() }
            ?: return null
        return path.takeIf { Files.isRegularFile(it) && runCatching { Files.size(it) > 0 }.getOrDefault(false) }
    }

    /** Whether [song] is really on this computer, rather than merely recorded as being. */
    fun isSaved(song: Song): Boolean = savedFile(song) != null

    /**
     * The records that still name a file, with the rest dropped and local stream quality probed.
     *
     * A claim that has just been shown to be false is not worth keeping to be shown false again on
     * the next play.
     */
    fun verified(downloads: List<Song>): List<Song> {
        val verifiedSongs = downloads.mapNotNull { song ->
            val file = savedFile(song) ?: return@mapNotNull null
            refreshSavedQuality(song, file)
        }
        DesktopLocalMetadata.flushCache()
        return verifiedSongs
    }

    private suspend fun completeDownload(
        song: Song,
        target: Path,
        streamFormat: DesktopStreamFormat? = null,
        streamMeta: DesktopStreamMetadata? = null,
        resolvedSong: Song? = null,
    ): Song {
        val normalizedTarget = withTimeoutOrNull(15_000L) {
            DesktopContainerRemuxer.normalizeContainer(target, streamFormat)
        } ?: target
        val fallbackResolved = resolvedSong ?: if (
            song.albumName.isNullOrBlank() &&
            streamMeta?.album.isNullOrBlank() &&
            DesktopSearchClient.isVideoId(song.videoId)
        ) {
            withTimeoutOrNull(4_000L) { DesktopSearchClient.trackLinks(song.videoId).getOrNull() }
        } else {
            null
        }
        DesktopTrackLog.log("downloaded '${song.title}' -> ${normalizedTarget.fileName}")
        val enrichedForLyrics = DesktopDownloadTagger.enrichSong(song, fallbackResolved, streamMeta)
        val isLossless = isLosslessTrack(normalizedTarget, streamFormat)
        val embeddableLyrics = if (isLossless && DesktopPersistence().downloadIncludeLyrics()) {
            DesktopDownloadTagger.fetchEmbeddableLyrics(enrichedForLyrics, normalizedTarget)
        } else {
            null
        }
        val tagOutcome = withTimeoutOrNull(12_000L) {
            DesktopDownloadTagger.embedMetadataDetailed(
                target = normalizedTarget,
                song = song,
                resolvedSong = fallbackResolved,
                streamMeta = streamMeta,
                lyricsLrc = embeddableLyrics?.plain.orEmpty(),
            )
        } ?: DesktopDownloadTagger.EmbedOutcome(song, tagWritten = false)
        if (embeddableLyrics != null && (!tagOutcome.tagWritten || normalizedTarget.extension.equals("wav", ignoreCase = true))) {
            writeLyricsSidecar(normalizedTarget, embeddableLyrics.enhanced ?: embeddableLyrics.plain)
        }
        val taggedSong = tagOutcome.song
        val completed = finishedSong(taggedSong, normalizedTarget, streamFormat)
        withTimeoutOrNull(8_000L) { DesktopArtworkCache.cacheForOffline(completed.thumbnailUrl) }
        return completed
    }

    internal fun isLosslessTrack(
        target: Path,
        streamFormat: DesktopStreamFormat? = null,
    ): Boolean {
        if (streamFormat?.isLossless == true) return true
        val ext = target.extension.lowercase()
        if (ext in LOSSLESS_EXTENSIONS) return true
        val attrs = runCatching { Files.readAttributes(target, BasicFileAttributes::class.java) }.getOrNull()
        if (attrs != null) {
            val probed = DesktopLocalMetadata.probeCached(
                target,
                attrs.lastModifiedTime().toInstant().epochSecond,
                attrs.size(),
            )
            if (DesktopStreamFormat(codec = probed.codec).isLossless) return true
        }
        return false
    }

    private fun writeLyricsSidecar(target: Path, lrcContent: String) {
        if (lrcContent.isBlank()) return
        val stem = target.fileName.toString().substringBeforeLast('.', "")
        if (stem.isBlank()) return
        val sidecar = target.parent?.resolve("$stem.lrc") ?: return
        runCatching {
            Files.writeString(sidecar, lrcContent)
            DesktopTrackLog.log("lyrics: saved sidecar '${sidecar.fileName}'")
        }.onFailure { err ->
            DesktopTrackLog.log("lyrics: could not write sidecar '${sidecar.fileName}': ${err.message}")
        }
    }

    private fun finishedSong(
        song: Song,
        target: Path,
        streamFormat: DesktopStreamFormat? = null,
    ): Song {
        val completed = refreshSavedQuality(
            song.copy(localUri = target.toUri().toString(), localPath = target.toString()),
            target,
            streamFormat,
        )
        DesktopLocalMetadata.flushCache()
        return completed
    }

    /**
     * Prefetches remote artwork for existing downloads into [DesktopArtworkCache.artworkDirectory]
     * so Songs, Artists, and Albums display full cover art in offline mode.
     */
    suspend fun prefetchArtworkForDownloads(downloads: List<Song>) {
        val urls = downloads.asSequence()
            .mapNotNull { it.thumbnailUrl }
            .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .distinct()
            .toList()
        if (urls.isEmpty()) return
        val gate = Semaphore(4)
        coroutineScope {
            urls.forEach { url ->
                launch(Dispatchers.IO) {
                    gate.withPermit {
                        withTimeoutOrNull(10_000L) { DesktopArtworkCache.cacheForOffline(url) }
                    }
                }
            }
        }
    }

    private fun refreshSavedQuality(
        song: Song,
        file: Path,
        streamFormat: DesktopStreamFormat? = null,
    ): Song {
        val attrs = runCatching { Files.readAttributes(file, BasicFileAttributes::class.java) }.getOrNull()
        val mtimeSec = attrs?.lastModifiedTime()?.toInstant()?.epochSecond ?: 0L
        val sizeBytes = attrs?.size() ?: 0L
        val probed = DesktopLocalMetadata.probeCached(file, mtimeSec, sizeBytes)
        val resolved = DesktopLocalMetadata.resolveAudioQuality(probed, file.extension, streamFormat)
        val probedIsLossless = DesktopStreamFormat(codec = probed.codec ?: resolved.sourceQuality).isLossless ||
            streamFormat?.isLossless == true
        val offlineThumb = song.thumbnailUrl ?: probed.artworkPath?.let { path ->
            runCatching { Path.of(path).toUri().toString() }.getOrNull()
        }
        return if (probedIsLossless) {
            song.copy(
                thumbnailUrl = offlineThumb,
                sourceQuality = resolved.sourceQuality ?: song.sourceQuality,
                sourceHiRes = resolved.sourceHiRes || song.sourceHiRes,
            )
        } else if (offlineThumb != song.thumbnailUrl) {
            song.copy(thumbnailUrl = offlineThumb)
        } else {
            song
        }
    }

    /** Deletes the file saved for [song], falling back to the expected file in [directory]. Returns whether anything was deleted. */
    fun delete(song: Song, directory: Path = downloadDirectory()): Boolean {
        var deletedAny = false
        val explicit = savedFile(song)
        if (explicit != null) {
            runCatching {
                if (Files.deleteIfExists(explicit)) {
                    deletedAny = true
                    DesktopTrackLog.log("deleted download '${song.title}' -> ${explicit.fileName}")
                }
            }.onFailure {
                DesktopTrackLog.log("could not delete the download of '${song.title}': ${it.message}")
            }
        }
        val stem = safeFileStem(song)
        if (stem.isNotBlank() && Files.isDirectory(directory)) {
            val candidates = KNOWN_EXTENSIONS.flatMap { ext ->
                listOf(directory.resolve("$stem.$ext"), directory.resolve(".$stem.$ext.part"))
            }
            for (candidate in candidates) {
                if (explicit != null && candidate == explicit) continue
                if (!Files.isRegularFile(candidate)) continue
                runCatching {
                    if (Files.deleteIfExists(candidate)) {
                        deletedAny = true
                        DesktopTrackLog.log("deleted download '${song.title}' -> ${candidate.fileName}")
                    }
                }.onFailure {
                    DesktopTrackLog.log("could not delete the download of '${song.title}': ${it.message}")
                }
            }
            runCatching { Files.deleteIfExists(directory.resolve("$stem.lrc")) }
        }
        explicit?.let { audio ->
            val audioStem = audio.fileName.toString().substringBeforeLast('.', "")
            if (audioStem.isNotBlank()) {
                runCatching { Files.deleteIfExists(audio.parent?.resolve("$audioStem.lrc")) }
            }
        }
        return deletedAny
    }

    internal fun downloadDirectory(): Path =
        Path.of(System.getProperty("user.home"), "Music", "BitChord")

    internal fun safeFileStem(song: Song): String = buildString {
        append(song.artist)
        append(" - ")
        append(song.title)
    }.replace(ILLEGAL_FILENAME, "_").trim().take(180).ifBlank { song.videoId }

    private val KNOWN_EXTENSIONS = listOf("flac", "m4a", "opus", "ogg", "wav", "aac", "mp3", "webm")
    private val LOSSLESS_EXTENSIONS = setOf("flac", "alac", "wav", "aiff", "aif", "wv", "ape")

    private fun DesktopStreamFormat.fileExtension(): String {
        val codec = codec.orEmpty().substringAfterLast('/').substringBefore(';').lowercase()
        return when (codec) {
            "flac" -> "flac"
            "wav", "wave" -> "wav"
            "alac" -> "m4a"
            "aac" -> "m4a"
            "mp3" -> "mp3"
            "ogg", "opus" -> "ogg"
            "webm" -> "webm"
            else -> "m4a"
        }
    }

    private const val HTTP_PARTIAL = 206
    private const val DOWNLOAD_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
    private val ILLEGAL_FILENAME = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]")
}
