package com.music.bitchord.desktop

import com.music.bitchord.data.lyrics.toEnhancedLrc
import com.music.bitchord.data.lyrics.toLrc
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.nio.file.Files
import java.nio.file.Path

/**
 * Writes structured ID3/Vorbis/MP4 metadata tags and front cover art directly into downloaded
 * audio files via the native Rust `lofty` tagger so files keep full tags when copied externally.
 */
internal object DesktopDownloadTagger {

    private fun String?.meaningful(): String? =
        this?.trim()?.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }

    internal fun enrichSong(
        song: Song,
        resolvedSong: Song? = null,
        streamMeta: DesktopStreamMetadata? = null,
    ): Song {
        val title = song.title.meaningful()
            ?: resolvedSong?.title.meaningful()
            ?: streamMeta?.title.meaningful()
            ?: song.title
        val artist = song.artist.meaningful()
            ?: resolvedSong?.artist.meaningful()
            ?: streamMeta?.artist.meaningful()
            ?: song.artist
        val albumName = song.albumName.meaningful()
            ?: resolvedSong?.albumName.meaningful()
            ?: streamMeta?.album.meaningful()
        val trackNumber = song.trackNumber?.takeIf { it > 0 }
            ?: resolvedSong?.trackNumber?.takeIf { it > 0 }
            ?: streamMeta?.trackNumber?.takeIf { it > 0 }
        val thumbnailUrl = song.thumbnailUrl.meaningful()
            ?: resolvedSong?.thumbnailUrl.meaningful()
            ?: streamMeta?.coverUrl.meaningful()

        return song.copy(
            title = title,
            artist = artist,
            albumName = albumName,
            trackNumber = trackNumber,
            thumbnailUrl = thumbnailUrl,
        )
    }

    internal data class EmbeddableLyrics(val plain: String, val enhanced: String?)

    internal data class EmbedOutcome(val song: Song, val tagWritten: Boolean)

    private const val MAX_LRC_CHARS = 64_000
    private const val LYRICS_LOOKUP_TIMEOUT_MS = 15_000L

    internal suspend fun fetchEmbeddableLyrics(
        song: Song,
        audioFile: Path? = null,
    ): EmbeddableLyrics? {
        val knownDurationMs = song.durationMillis()
        val durationMs = if (knownDurationMs > 0L) {
            knownDurationMs
        } else if (audioFile != null && DesktopExtensionBridge.available && Files.isRegularFile(audioFile)) {
            runCatching {
                DesktopExtensionBridge.readAudioTags(audioFile.toFile()).getOrNull()?.durationMs ?: 0L
            }.getOrDefault(0L)
        } else {
            0L
        }
        val lookupSong = if (audioFile != null) {
            // Ensure lookup ignores any pre-existing localPath/localUri so it queries providers.
            song.copy(localPath = null, localUri = null)
        } else {
            song
        }
        val found = try {
            withTimeoutOrNull(LYRICS_LOOKUP_TIMEOUT_MS) {
                DesktopLyricsClient.lookup(lookupSong, durationMs = durationMs).getOrNull()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DesktopTrackLog.log("lyrics: download lookup skipped for '${song.title}': ${e.message}")
            null
        } ?: return null

        if (found.lines.none { it.text.isNotBlank() }) return null
        val plain = found.lines.toLrc()
        if (plain.isBlank() || plain.length > MAX_LRC_CHARS) return null
        val enhanced = found.lines.toEnhancedLrc().takeIf {
            it.isNotBlank() && it.length <= MAX_LRC_CHARS * 2
        }
        DesktopTrackLog.log(
            "lyrics: including ${found.source} lyrics for lossless download '${song.title}'" +
                if (enhanced != null) " (word-synced)" else "",
        )
        return EmbeddableLyrics(plain = plain, enhanced = enhanced)
    }

    internal fun buildPayload(
        enrichedSong: Song,
        resolvedSong: Song? = null,
        streamMeta: DesktopStreamMetadata? = null,
        coverPath: String = "",
        lyrics: String = "",
    ): DesktopExtensionAudioTagPayload {
        val cachedSongMeta = DesktopExtensionSource.cachedTrackMeta(enrichedSong.videoId)
        val cachedResolvedMeta = resolvedSong?.let { DesktopExtensionSource.cachedTrackMeta(it.videoId) }

        val title = enrichedSong.title.meaningful().orEmpty()
        val artist = enrichedSong.artist.meaningful().orEmpty()
        val album = enrichedSong.albumName.meaningful()
            ?: artist
        val albumArtist = streamMeta?.albumArtist.meaningful()
            ?: cachedResolvedMeta?.albumArtist.meaningful()
            ?: cachedSongMeta?.albumArtist.meaningful()
            ?: resolvedSong?.artist.meaningful()
            ?: artist
        val trackNumber = enrichedSong.trackNumber ?: 0
        val totalTracks = streamMeta?.totalTracks?.takeIf { it > 0 }
            ?: cachedResolvedMeta?.totalTracks?.takeIf { it > 0 }
            ?: cachedSongMeta?.totalTracks?.takeIf { it > 0 }
            ?: 0
        val discNumber = streamMeta?.discNumber?.takeIf { it > 0 }
            ?: cachedResolvedMeta?.discNumber?.takeIf { it > 0 }
            ?: cachedSongMeta?.discNumber?.takeIf { it > 0 }
            ?: 0
        val totalDiscs = streamMeta?.totalDiscs?.takeIf { it > 0 }
            ?: cachedResolvedMeta?.totalDiscs?.takeIf { it > 0 }
            ?: cachedSongMeta?.totalDiscs?.takeIf { it > 0 }
            ?: 0
        val releaseDate = streamMeta?.releaseDate.meaningful()
            ?: cachedResolvedMeta?.releaseDate.meaningful()
            ?: cachedSongMeta?.releaseDate.meaningful()
            ?: ""
        val genre = streamMeta?.genre.meaningful()
            ?: cachedResolvedMeta?.genre.meaningful()
            ?: cachedSongMeta?.genre.meaningful()
            ?: ""
        val composer = streamMeta?.composer.meaningful()
            ?: cachedResolvedMeta?.composer.meaningful()
            ?: cachedSongMeta?.composer.meaningful()
            ?: ""
        val comment = streamMeta?.comment.meaningful()
            ?: cachedResolvedMeta?.comment.meaningful()
            ?: cachedSongMeta?.comment.meaningful()
            ?: ""
        val albumType = streamMeta?.albumType.meaningful()
            ?: cachedResolvedMeta?.albumType.meaningful()
            ?: cachedSongMeta?.albumType.meaningful()
            ?: ""
        val label = streamMeta?.label.meaningful()
            ?: cachedResolvedMeta?.label.meaningful()
            ?: cachedSongMeta?.label.meaningful()
            ?: ""
        val copyright = streamMeta?.copyright.meaningful()
            ?: cachedResolvedMeta?.copyright.meaningful()
            ?: cachedSongMeta?.copyright.meaningful()
            ?: ""
        val isrc = streamMeta?.isrc.meaningful()
            ?: cachedResolvedMeta?.isrc.meaningful()
            ?: cachedSongMeta?.isrc.meaningful()
            ?: ""
        val upc = streamMeta?.upc.meaningful()
            ?: cachedResolvedMeta?.upc.meaningful()
            ?: cachedSongMeta?.upc.meaningful()
            ?: ""
        val externalUrl = streamMeta?.externalUrl.meaningful()
            ?: cachedResolvedMeta?.externalUrl.meaningful()
            ?: cachedSongMeta?.externalUrl.meaningful()
            ?: ""
        val providerId = streamMeta?.providerId.meaningful()
            ?: cachedResolvedMeta?.providerId.meaningful()
            ?: cachedSongMeta?.providerId.meaningful()
            ?: ""

        return DesktopExtensionAudioTagPayload(
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            trackNumber = trackNumber,
            totalTracks = totalTracks,
            discNumber = discNumber,
            totalDiscs = totalDiscs,
            releaseDate = releaseDate,
            genre = genre,
            composer = composer,
            comment = comment,
            albumType = albumType,
            label = label,
            copyright = copyright,
            isrc = isrc,
            upc = upc,
            externalUrl = externalUrl,
            providerId = providerId,
            lyrics = lyrics,
            coverPath = coverPath,
        )
    }

    /**
     * Converts WebP or unrecognized image payloads into standard JPEG so mobile music players
     * consistently display embedded artwork inside FLAC, M4A, and MP3 containers.
     */
    internal fun normalizeCoverBytes(raw: ByteArray): Pair<ByteArray, String>? {
        if (raw.isEmpty()) return null
        if (raw.size >= 3 && raw[0] == 0xFF.toByte() && raw[1] == 0xD8.toByte() && raw[2] == 0xFF.toByte()) {
            return raw to ".jpg"
        }
        if (
            raw.size >= 8 &&
            raw[0] == 0x89.toByte() &&
            raw[1] == 0x50.toByte() &&
            raw[2] == 0x4E.toByte() &&
            raw[3] == 0x47.toByte()
        ) {
            return raw to ".png"
        }
        val transcoded = runCatching {
            val image = Image.makeFromEncoded(raw)
            try {
                image.encodeToData(EncodedImageFormat.JPEG, 92)?.bytes
            } finally {
                image.close()
            }
        }.getOrNull() ?: return null
        return transcoded.takeIf { it.isNotEmpty() }?.let { it to ".jpg" }
    }

    suspend fun embedMetadata(
        target: Path,
        song: Song,
        resolvedSong: Song? = null,
        streamMeta: DesktopStreamMetadata? = null,
        lyricsLrc: String = "",
    ): Song = embedMetadataDetailed(target, song, resolvedSong, streamMeta, lyricsLrc).song

    suspend fun embedMetadataDetailed(
        target: Path,
        song: Song,
        resolvedSong: Song? = null,
        streamMeta: DesktopStreamMetadata? = null,
        lyricsLrc: String = "",
    ): EmbedOutcome {
        val enriched = enrichSong(song, resolvedSong, streamMeta)
        if (!DesktopExtensionBridge.available || !Files.isRegularFile(target)) {
            return EmbedOutcome(enriched, tagWritten = false)
        }
        var tempCover: Path? = null
        var tagWritten = false
        try {
            val coverUrl = enriched.thumbnailUrl
            val rawCover = DesktopArtworkCache.fetchArtworkBytes(coverUrl)
            val normalized = rawCover?.let(::normalizeCoverBytes)
            val coverPath = if (normalized != null) {
                val (bytes, ext) = normalized
                Files.createTempFile("bitchord-cover-", ext).also { tmp ->
                    tempCover = tmp
                    Files.write(tmp, bytes)
                }.toAbsolutePath().toString()
            } else {
                ""
            }
            val payload = buildPayload(enriched, resolvedSong, streamMeta, coverPath, lyrics = lyricsLrc)
            DesktopExtensionBridge.writeAudioTags(target.toFile(), payload)
                .onSuccess { res ->
                    tagWritten = res.written
                    if (!res.written && res.reason.isNotBlank()) {
                        DesktopTrackLog.log("tagger skipped '${target.fileName}': ${res.reason}")
                    }
                }
                .onFailure { err ->
                    DesktopTrackLog.log("tagger failed for '${target.fileName}': ${err.message}")
                }
        } catch (err: Throwable) {
            DesktopTrackLog.log("tagger error for '${target.fileName}': ${err.message}")
        } finally {
            tempCover?.let { runCatching { Files.deleteIfExists(it) } }
        }
        return EmbedOutcome(enriched, tagWritten = tagWritten)
    }
}
