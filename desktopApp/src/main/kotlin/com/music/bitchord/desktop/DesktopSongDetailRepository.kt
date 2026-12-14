package com.music.bitchord.desktop

import com.music.bitchord.data.SongCredit
import com.music.bitchord.data.SongInfo
import com.music.bitchord.data.SongInfoRepository
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.Image
import java.io.File
import java.nio.file.Files
import java.util.Locale

/** Full aggregated metadata snapshot displayed by the Song Detail dialog. */
internal data class DesktopSongDetail(
    val song: Song,
    val title: String,
    val artist: String,
    val album: String? = null,
    val albumArtist: String? = null,
    val coverUrl: String? = null,
    val localFilePath: String? = null,
    val trackNumber: Int? = null,
    val totalTracks: Int? = null,
    val discNumber: Int? = null,
    val totalDiscs: Int? = null,
    val releaseDate: String? = null,
    val genre: String? = null,
    val composer: String? = null,
    val comment: String? = null,
    val credits: List<SongCredit> = emptyList(),
    val views: String? = null,
    val likes: String? = null,
    val commentsCount: String? = null,
    val releaseType: String? = null,
    val label: String? = null,
    val copyright: String? = null,
    val isrc: String? = null,
    val providerId: String? = null,
    val providerIdLabel: String? = null,
    val providerTrackId: String? = null,
    val upc: String? = null,
    val externalUrl: String? = null,
    val durationText: String? = null,
    val audioQualityLabel: String? = null,
    val container: String? = null,
    val fileSizeBytes: Long? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
    val channels: Int? = null,
    val coverWidth: Int? = null,
    val coverHeight: Int? = null,
    val serviceLabel: String? = null,
    val downloadedOrModifiedAtMs: Long? = null,
    val lyricsSource: String? = null,
    val lyricsText: String? = null,
    val isOffline: Boolean = false,
)

/** Loads rich metadata across local audio tags, installed extensions, YouTube info, and lyrics caches. */
internal object DesktopSongDetailRepository {

    private val EAN13_PARITY = arrayOf(
        "LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG",
        "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL",
    )
    private val L_CODES = arrayOf(
        "0001101", "0011001", "0010011", "0111101", "0100011",
        "0110001", "0101111", "0111011", "0110111", "0001011",
    )
    private val G_CODES = arrayOf(
        "0100111", "0110011", "0011011", "0100001", "0011101",
        "0111001", "0000101", "0010001", "0001001", "0010111",
    )
    private val R_CODES = arrayOf(
        "1110010", "1100110", "1101100", "1000010", "1011100",
        "1001110", "1010000", "1000100", "1001000", "1110100",
    )

    private fun String?.clean(): String? =
        this?.trim()?.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }

    suspend fun load(
        song: Song,
        activeFormat: DesktopStreamFormat? = null,
        activeSourceId: String? = null,
        activeLyricsSource: String? = null,
        activeLyricsText: String? = null,
    ): DesktopSongDetail = withContext(Dispatchers.IO) {
        coroutineScope {
            val savedPath = DesktopDownloadManager.savedFile(song)
                ?: song.localPath?.let { runCatching { java.nio.file.Path.of(it) }.getOrNull() }
                    ?.takeIf { Files.isRegularFile(it) }
            val localFile: File? = savedPath?.toFile()
            val extRef = DesktopExtensionSource.parseTrack(song.videoId)
            val subsonicRef = DesktopOpenSubsonic.parseTrack(song.videoId)
            val isYt = DesktopSearchClient.isVideoId(song.videoId)

            val localTagFuture = async {
                localFile?.takeIf { DesktopExtensionBridge.available }?.let { file ->
                    DesktopExtensionBridge.readAudioTags(file).getOrNull()
                }
            }
            val localProbeFuture = async {
                savedPath?.let { path -> DesktopLocalMetadata.probeFile(path) }
            }
            val ytFuture = async {
                if (isYt && localFile == null) {
                    withTimeoutOrNull(8_000L) { SongInfoRepository.load(song) }
                } else if (isYt) {
                    withTimeoutOrNull(5_000L) { SongInfoRepository.load(song) }
                } else {
                    null
                }
            }
            val initialCached = DesktopExtensionSource.cachedTrackMeta(song.videoId)
            val extFetchFuture = async {
                val missingRich = initialCached == null || (
                    initialCached.label.isBlank() &&
                        initialCached.copyright.isBlank() &&
                        initialCached.upc.isBlank() &&
                        initialCached.composer.isBlank() &&
                        initialCached.isrc.isBlank()
                    )
                if (extRef != null && missingRich) {
                    withTimeoutOrNull(8_000L) {
                        DesktopExtensionSource.fetchTrackMetadata(extRef.extId, extRef.trackId)
                    }
                } else {
                    null
                }
            }
            val subsonicFuture = async {
                if (subsonicRef != null) {
                    withTimeoutOrNull(8_000L) {
                        DesktopOpenSubsonic.songMetadata(song)
                    }
                } else {
                    null
                }
            }
            val lyricsFuture = async {
                if (!activeLyricsText.isNullOrBlank()) {
                    null
                } else {
                    withTimeoutOrNull(4_000L) {
                        DesktopLyricsClient.lookup(song).getOrNull()
                    }
                }
            }

            val localTag = localTagFuture.await()
            val localProbe = localProbeFuture.await()
            val ytInfo: SongInfo? = ytFuture.await()
            val fetchedExtMeta = extFetchFuture.await() ?: initialCached
            val subsonicData = subsonicFuture.await()
            val subsonicConfig = subsonicData?.first
            val subsonicMeta = subsonicData?.second
            val lookedUpLyrics = lyricsFuture.await()

            val effectiveExtId = extRef?.extId
                ?: fetchedExtMeta?.providerId.clean()
                ?: localTag?.providerId.clean()
            val effectiveExtName = effectiveExtId?.let { id ->
                DesktopExtensionSource.installedExtension(id)?.displayName
            } ?: subsonicConfig?.displayName
            val effectiveProviderTrackId = extRef?.trackId
                ?: subsonicRef?.songId
                ?: fetchedExtMeta?.providerTrackId.clean()
                ?: song.videoId.takeIf { isYt }

            val title = localTag?.title.clean()
                ?: localProbe?.title.clean()
                ?: subsonicMeta?.title.clean()
                ?: song.title.clean()
                ?: song.title
            val artist = localTag?.artist.clean()
                ?: localProbe?.artist.clean()
                ?: subsonicMeta?.artist.clean()
                ?: song.artist.clean()
                ?: song.artist
            val album = localTag?.album.clean()
                ?: localProbe?.album.clean()
                ?: subsonicMeta?.album.clean()
                ?: song.albumName.clean()
                ?: ytInfo?.album.clean()
            val albumArtist = localTag?.albumArtist.clean()
                ?: localProbe?.albumArtist.clean()
                ?: fetchedExtMeta?.albumArtist.clean()
            val trackNumber = localTag?.trackNumber?.takeIf { it > 0 }
                ?: localProbe?.trackNumber?.takeIf { it > 0 }
                ?: subsonicMeta?.track?.takeIf { it > 0 }
                ?: song.trackNumber?.takeIf { it > 0 }
            val totalTracks = localTag?.totalTracks?.takeIf { it > 0 }
                ?: fetchedExtMeta?.totalTracks?.takeIf { it > 0 }
            val discNumber = localTag?.discNumber?.takeIf { it > 0 }
                ?: subsonicMeta?.discNumber?.takeIf { it > 0 }
                ?: fetchedExtMeta?.discNumber?.takeIf { it > 0 }
            val totalDiscs = localTag?.totalDiscs?.takeIf { it > 0 }
                ?: fetchedExtMeta?.totalDiscs?.takeIf { it > 0 }

            val releaseDate = localTag?.releaseDate.clean()
                ?: fetchedExtMeta?.releaseDate.clean()
                ?: subsonicMeta?.year?.takeIf { it > 0 }?.toString()
                ?: ytInfo?.releaseDate.clean()
                ?: ytInfo?.releaseYear.clean()
            val genre = localTag?.genre.clean() ?: subsonicMeta?.genre.clean() ?: fetchedExtMeta?.genre.clean()
            val composer = localTag?.composer.clean()
                ?: fetchedExtMeta?.composer.clean()
                ?: ytInfo?.credits
                    ?.filter { it.role.contains("composer", ignoreCase = true) || it.role.contains("writer", ignoreCase = true) }
                    ?.joinToString(", ") { it.text }
                    ?.clean()
            val comment = localTag?.comment.clean() ?: fetchedExtMeta?.comment.clean()
            val releaseType = localTag?.albumType.clean() ?: fetchedExtMeta?.albumType.clean()
            val label = localTag?.label.clean() ?: fetchedExtMeta?.label.clean()
            val copyright = localTag?.copyright.clean() ?: fetchedExtMeta?.copyright.clean()
            val isrc = localTag?.isrc.clean() ?: fetchedExtMeta?.isrc.clean()
            val upc = localTag?.upc.clean() ?: fetchedExtMeta?.upc.clean()
            val externalUrl = localTag?.externalUrl.clean()
                ?: fetchedExtMeta?.externalUrl.clean()
                ?: song.videoId.takeIf { isYt }?.let { "https://music.youtube.com/watch?v=$it" }

            val sampleRateHz = localTag?.sampleRateHz?.takeIf { it > 0 }
                ?: localProbe?.sampleRateHz?.takeIf { it > 0 }
                ?: activeFormat?.sampleRateHz?.takeIf { it > 0 }
                ?: subsonicMeta?.samplingRate?.takeIf { it > 0 }
                ?: fetchedExtMeta?.maxSamplingRate?.takeIf { it > 0.0 }?.let { (it * 1000.0).toInt() }
            val bitDepth = localTag?.bitDepth?.takeIf { it > 0 }
                ?: localProbe?.bitDepth?.takeIf { it > 0 }
                ?: activeFormat?.bitDepth?.takeIf { it > 0 }
                ?: subsonicMeta?.bitDepth?.takeIf { it > 0 }
                ?: fetchedExtMeta?.maxBitDepth?.takeIf { it > 0 }
            val bitrateKbps = localTag?.bitrateKbps?.takeIf { it > 0 }
                ?: activeFormat?.kbps?.takeIf { it > 0 }
                ?: subsonicMeta?.bitRate?.takeIf { it > 0 }
            val channels = localTag?.channels?.takeIf { it > 0 }
                ?: activeFormat?.channels?.takeIf { it > 0 }
                ?: subsonicMeta?.channelCount?.takeIf { it > 0 }
            val container = localTag?.fileType.clean()
                ?: activeFormat?.container.clean()
                ?: subsonicMeta?.suffix.clean()?.uppercase(Locale.ROOT)
                ?: localProbe?.codec.clean()?.uppercase(Locale.ROOT)
                ?: localFile?.extension?.takeIf(String::isNotBlank)?.uppercase(Locale.ROOT)

            val durationMs = localTag?.durationMs?.takeIf { it > 0 }
                ?: song.durationMillis().takeIf { it > 0 }
                ?: 0L
            val durationText = formatDuration(durationMs)
                ?: song.durationText.clean()
                ?: localProbe?.durationText.clean()

            val audioQualityLabel = formatQualitySummary(
                bitDepth = bitDepth,
                sampleRateHz = sampleRateHz,
                bitrateKbps = bitrateKbps,
                fallbackLabel = fetchedExtMeta?.qualityLabel.clean() ?: song.sourceQuality.clean(),
            )

            val coverUrl = song.thumbnailUrl.clean() ?: localProbe?.artworkPath?.let { "file:$it" }
            var coverWidth = localTag?.coverWidth?.takeIf { it > 0 }
            var coverHeight = localTag?.coverHeight?.takeIf { it > 0 }
            if ((coverWidth == null || coverHeight == null) && coverUrl != null) {
                val measured = measureImageUrl(coverUrl)
                if (measured != null) {
                    coverWidth = measured.first
                    coverHeight = measured.second
                }
            }

            val serviceLabel = resolveServiceLabel(
                effectiveExtId = effectiveExtId,
                effectiveExtName = effectiveExtName,
                activeSourceId = activeSourceId,
                isYoutube = isYt,
                isLocal = localFile != null,
            )
            val providerIdLabel = resolveProviderIdLabel(effectiveExtId, effectiveExtName, isYt)

            val lyricsText = activeLyricsText.clean()
                ?: lookedUpLyrics?.plainText.clean()
                ?: localTag?.lyrics.clean()
            val lyricsSource = when {
                !activeLyricsText.isNullOrBlank() -> activeLyricsSource.clean()
                !lookedUpLyrics?.plainText.isNullOrBlank() -> lookedUpLyrics.source.clean()
                !localTag?.lyrics.isNullOrBlank() -> DesktopStrings["d_embedded_lyrics", "Embedded tags"]
                else -> null
            }

            DesktopSongDetail(
                song = song,
                title = title,
                artist = artist,
                album = album,
                albumArtist = albumArtist,
                coverUrl = coverUrl,
                localFilePath = localFile?.absolutePath,
                trackNumber = trackNumber,
                totalTracks = totalTracks,
                discNumber = discNumber,
                totalDiscs = totalDiscs,
                releaseDate = releaseDate,
                genre = genre,
                composer = composer,
                comment = comment,
                credits = ytInfo?.credits.orEmpty(),
                views = ytInfo?.views.clean(),
                likes = ytInfo?.likes.clean(),
                commentsCount = ytInfo?.comments.clean(),
                releaseType = releaseType,
                label = label,
                copyright = copyright,
                isrc = isrc,
                providerId = effectiveExtId,
                providerIdLabel = providerIdLabel,
                providerTrackId = effectiveProviderTrackId,
                upc = upc,
                externalUrl = externalUrl,
                durationText = durationText,
                audioQualityLabel = audioQualityLabel,
                container = container,
                fileSizeBytes = localTag?.fileSizeBytes?.takeIf { it > 0 }
                    ?: localFile?.length()?.takeIf { it > 0 },
                bitrateKbps = bitrateKbps,
                sampleRateHz = sampleRateHz,
                bitDepth = bitDepth,
                channels = channels,
                coverWidth = coverWidth,
                coverHeight = coverHeight,
                serviceLabel = serviceLabel,
                downloadedOrModifiedAtMs = localTag?.modifiedMs?.takeIf { it > 0 }
                    ?: localFile?.lastModified()?.takeIf { it > 0 },
                lyricsSource = lyricsSource,
                lyricsText = lyricsText,
                isOffline = localFile != null && !isYt && extRef == null,
            )
        }
    }

    private fun resolveServiceLabel(
        effectiveExtId: String?,
        effectiveExtName: String?,
        activeSourceId: String?,
        isYoutube: Boolean,
        isLocal: Boolean,
    ): String? = when {
        !effectiveExtId.isNullOrBlank() -> effectiveExtId.uppercase(Locale.ROOT)
        !effectiveExtName.isNullOrBlank() -> effectiveExtName.uppercase(Locale.ROOT)
        !activeSourceId.isNullOrBlank() -> activeSourceId.removePrefix("ext:").uppercase(Locale.ROOT)
        isYoutube -> "YOUTUBE MUSIC"
        isLocal -> "LOCAL FILE"
        else -> null
    }

    private fun resolveProviderIdLabel(
        extId: String?,
        extName: String?,
        isYoutube: Boolean,
    ): String = when {
        !extName.isNullOrBlank() -> "$extName ID"
        !extId.isNullOrBlank() -> when (extId.lowercase(Locale.ROOT)) {
            "qobuz-web", "qobuz" -> "Qobuz ID"
            "apple-music" -> "Apple Music ID"
            "spotify-web", "spotify" -> "Spotify ID"
            "tidal-web", "tidal" -> "Tidal ID"
            "deezer" -> "Deezer ID"
            "jiosaavn" -> "JioSaavn ID"
            else -> "${extId.replaceFirstChar { it.uppercase(Locale.ROOT) }} ID"
        }
        isYoutube -> "YouTube ID"
        else -> DesktopStrings["d_track_id", "Track ID"]
    }

    private fun formatDuration(durationMs: Long): String? {
        if (durationMs <= 0L) return null
        val totalSec = durationMs / 1000L
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return "$mins:${secs.toString().padStart(2, '0')}"
    }

    internal fun formatQualitySummary(
        bitDepth: Int?,
        sampleRateHz: Int?,
        bitrateKbps: Int?,
        fallbackLabel: String?,
    ): String? {
        if (sampleRateHz != null && sampleRateHz > 0) {
            val khz = if (sampleRateHz % 1000 == 0) {
                "${sampleRateHz / 1000}kHz"
            } else {
                String.format(Locale.ROOT, "%.1fkHz", sampleRateHz / 1000.0)
            }
            return if (bitDepth != null && bitDepth > 0) "$bitDepth-bit/$khz" else khz
        }
        if (bitrateKbps != null && bitrateKbps > 0) {
            return "${bitrateKbps}kbps"
        }
        return fallbackLabel
    }

    private suspend fun measureImageUrl(coverUrl: String): Pair<Int, Int>? = runCatching {
        val bytes = DesktopArtworkCache.fetchArtworkBytes(coverUrl) ?: return null
        val image = Image.makeFromEncoded(bytes)
        try {
            if (image.width > 0 && image.height > 0) image.width to image.height else null
        } finally {
            image.close()
        }
    }.getOrNull()

    /**
     * Encodes a 12-digit UPC-A or 13-digit EAN-13 numeric code into its standard 95-module GS1
     * black/white bar sequence (`true` = dark bar, `false` = light space), or returns null if
     * the code is not a valid 12/13-digit numeric EAN/UPC identifier.
     */
    internal fun encodeEan13Modules(rawCode: String): List<Boolean>? {
        val digits = rawCode.trim()
        val ean13 = when (digits.length) {
            12 -> "0$digits"
            13 -> digits
            else -> return null
        }
        if (!ean13.all(Char::isDigit)) return null
        val parity = EAN13_PARITY[ean13[0] - '0']
        val bits = StringBuilder(95)
        bits.append("101") // Left guard
        for (i in 1..6) {
            val d = ean13[i] - '0'
            bits.append(if (parity[i - 1] == 'L') L_CODES[d] else G_CODES[d])
        }
        bits.append("01010") // Center guard
        for (i in 7..12) {
            bits.append(R_CODES[ean13[i] - '0'])
        }
        bits.append("101") // Right guard
        return bits.map { it == '1' }
    }
}
