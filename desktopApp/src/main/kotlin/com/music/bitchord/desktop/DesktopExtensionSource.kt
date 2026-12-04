package com.music.bitchord.desktop

import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Adapter connecting installed Rust/QuickJS BYO extensions into BitChord's search and playback registry. */
internal object DesktopExtensionSource {
    private const val TRACK_PREFIX = "ext:"
    private const val SEPARATOR = "::"
    private const val SOURCE_ID_PREFIX = "ext:"

    internal data class ExtensionTrackRef(
        val extId: String,
        val trackId: String,
    )

    fun sourceId(extId: String): String = "$SOURCE_ID_PREFIX$extId"

    fun trackKey(extId: String, trackId: String): String =
        "$TRACK_PREFIX$extId$SEPARATOR$trackId"

    fun parseTrack(videoId: String): ExtensionTrackRef? {
        if (!videoId.startsWith(TRACK_PREFIX)) return null
        val rest = videoId.removePrefix(TRACK_PREFIX)
        val sep = rest.indexOf(SEPARATOR)
        if (sep <= 0) return null
        val extId = rest.substring(0, sep)
        val trackId = rest.substring(sep + SEPARATOR.length)
        if (extId.isBlank() || trackId.isBlank()) return null
        return ExtensionTrackRef(extId, trackId)
    }

    fun installedExtensions(installRoot: File = DesktopExtensionBridge.defaultInstallRoot()): List<DesktopInstalledExtension> {
        if (!DesktopExtensionBridge.available) return emptyList()
        return DesktopExtensionBridge.listInstalled(installRoot).getOrDefault(emptyList())
    }

    fun enabledExtensions(installRoot: File = DesktopExtensionBridge.defaultInstallRoot()): List<DesktopInstalledExtension> {
        val persistence = DesktopPersistence()
        return installedExtensions(installRoot).filter { persistence.extensionEnabled(it.id) }
    }

    suspend fun search(
        ext: DesktopInstalledExtension,
        query: String,
        limit: Int = 20,
    ): Result<List<SearchResult>> = withContext(Dispatchers.IO) {
        val settings = DesktopPersistence().extensionSettingsJson(ext.id)
        DesktopExtensionBridge.searchTracks(
            extDir = File(ext.installPath),
            settingsJson = settings,
            query = query,
            filter = "track",
            limit = limit,
        ).map { tracks ->
            tracks.map { it.toSearchResult(ext.id) }
        }
    }

    internal data class ExtensionDownloadProbe(
        val matchedSong: Song? = null,
        val needsVerification: Boolean = false,
        val errorDetail: String? = null,
    )

    private data class SearchOutcome(
        val matches: List<Song>,
        val verifyRequired: Boolean = false,
        val lastFailure: Throwable? = null,
    )

    private suspend fun searchMatches(
        ext: DesktopInstalledExtension,
        song: Song,
    ): SearchOutcome = withContext(Dispatchers.IO) {
        if (!DesktopExtensionBridge.available || song.title.isBlank() || song.isVideo) {
            return@withContext SearchOutcome(emptyList())
        }
        val settings = DesktopPersistence().extensionSettingsJson(ext.id)
        val extDir = File(ext.installPath)
        var lastFailure: Throwable? = null
        for (query in DesktopTrackMatcher.queries(song)) {
            val res = DesktopExtensionBridge.searchTracks(
                extDir = extDir,
                settingsJson = settings,
                query = query,
                filter = "track",
                limit = 20,
            )
            res.fold(
                onSuccess = { rawTracks ->
                    val candidates = rawTracks.map { it.toSong(ext.id) }
                    DesktopTrackMatcher.ranked(candidates, song).ifEmpty { null }?.let { ranked ->
                        DesktopTrackLog.log("${ext.displayName} matched ${ranked.size} track(s) for '$query'")
                        return@withContext SearchOutcome(ranked)
                    }
                },
                onFailure = { err ->
                    lastFailure = err
                    val msg = err.message.orEmpty()
                    if (isVerificationError(msg)) {
                        DesktopTrackLog.log("${ext.displayName} search requires browser verification")
                        return@withContext SearchOutcome(emptyList(), verifyRequired = true, lastFailure = err)
                    }
                    DesktopTrackLog.log("${ext.displayName} search failed for '$query': $msg")
                },
            )
        }
        SearchOutcome(emptyList(), verifyRequired = false, lastFailure = lastFailure)
    }

    suspend fun matches(ext: DesktopInstalledExtension, song: Song): List<Song> =
        searchMatches(ext, song).matches

    suspend fun probeDownload(ext: DesktopInstalledExtension, song: Song): ExtensionDownloadProbe = withContext(Dispatchers.IO) {
        val extDir = File(ext.installPath)
        val authed = if (ext.hasSignedSession && DesktopExtensionBridge.available) {
            DesktopExtensionBridge.sessionStatus(extDir).getOrNull()?.authenticated == true
        } else {
            true
        }
        val outcome = searchMatches(ext, song)
        val best = outcome.matches.firstOrNull()
        val needsVerify = outcome.verifyRequired || (ext.hasSignedSession && !authed)
        val errorDetail = when {
            outcome.verifyRequired || (best == null && needsVerify) -> "Verification required"
            best == null -> outcome.lastFailure?.message
            else -> null
        }
        ExtensionDownloadProbe(
            matchedSong = best,
            needsVerification = needsVerify,
            errorDetail = errorDetail,
        )
    }

    private fun isVerificationError(message: String): Boolean =
        message.contains("VERIFY_REQUIRED", ignoreCase = true) ||
            message.contains("verification_required", ignoreCase = true)

    suspend fun stream(
        ext: DesktopInstalledExtension,
        song: Song,
        qualityOverride: String? = null,
        preferStream: Boolean = true,
        interactiveVerify: Boolean = false,
    ): Result<DesktopStream?> = withContext(Dispatchers.IO) {
        if (!DesktopExtensionBridge.available) return@withContext Result.success(null)
        val persistence = DesktopPersistence()
        val settings = persistence.extensionSettingsJson(ext.id)
        val quality = mapQuality(qualityOverride ?: persistence.audioQuality().name)
        val ref = parseTrack(song.videoId)
        val trackId = ref?.takeIf { it.extId == ext.id }?.trackId.orEmpty()
        val durationMs = parseDurationMs(song.durationText)
        val request = DesktopExtensionResolveRequest(
            name = song.title,
            artists = song.artist,
            durationMs = durationMs,
            albumName = song.albumName.orEmpty(),
        )
        val extDir = File(ext.installPath)
        val workDir = File(DesktopExtensionBridge.defaultWorkRoot(), ext.id)
        if (ext.hasSignedSession) {
            val preAuthed = DesktopExtensionBridge.sessionStatus(extDir).getOrNull()?.authenticated == true
            if (!preAuthed) {
                if (!interactiveVerify || !DesktopExtensionAuth.shouldAutoPrompt(ext.id)) {
                    DesktopTrackLog.log("${ext.displayName}: verification required before downloading")
                    return@withContext Result.failure(
                        IllegalStateException("${ext.displayName} requires verification before downloading"),
                    )
                }
                val authRes = DesktopExtensionAuth.verifyInBrowser(extId = ext.id, extDir = extDir)
                val postAuthed = DesktopExtensionBridge.sessionStatus(extDir).getOrNull()?.authenticated == true
                if (authRes.isFailure || !postAuthed) {
                    return@withContext Result.failure(
                        authRes.exceptionOrNull()
                            ?: IllegalStateException("Verification failed for ${ext.displayName}"),
                    )
                }
            }
        }
        var attempt = DesktopExtensionBridge.resolveAudio(
            extDir = extDir,
            settingsJson = settings,
            workDir = workDir,
            trackId = trackId,
            quality = quality,
            request = request,
            preferStream = preferStream,
        )
        val pendingVerify = attempt.getOrNull()?.takeIf { it.mode == "verification_required" }
        if (pendingVerify != null) {
            if (interactiveVerify && DesktopExtensionAuth.shouldAutoPrompt(ext.id)) {
                val authRes = DesktopExtensionAuth.verifyInBrowser(
                    extId = ext.id,
                    extDir = extDir,
                )
                if (authRes.isSuccess) {
                    attempt = DesktopExtensionBridge.resolveAudio(
                        extDir = extDir,
                        settingsJson = settings,
                        workDir = workDir,
                        trackId = trackId,
                        quality = quality,
                        request = request,
                        preferStream = preferStream,
                    )
                } else {
                    return@withContext Result.failure(
                        authRes.exceptionOrNull()
                            ?: IllegalStateException("Verification failed for ${ext.displayName}"),
                    )
                }
            } else {
                DesktopTrackLog.log(
                    "${ext.displayName} needs browser verification — verify in Settings -> BYO Extensions",
                )
                return@withContext Result.failure(
                    IllegalStateException("${ext.displayName} requires browser verification"),
                )
            }
        }
        attempt.mapCatching { resolved ->
            val targetUrl = when (resolved.mode) {
                "stream_url" -> resolved.streamUrl.takeIf(String::isNotBlank)
                "local_file" -> resolved.filePath.takeIf(String::isNotBlank)?.let { File(it).toURI().toString() }
                "verification_required" -> error("${ext.displayName} requires browser verification")
                else -> null
            } ?: return@mapCatching null
            val sampleRateHz = resolved.sampleRate.takeIf { it > 0 }?.let {
                if (it < 1000) it * 1000 else it
            }
            val bitDepth = resolved.bitDepth.takeIf { it > 0 }
            val extFromFile = resolved.filePath.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val extClean = resolved.outputExtension.trim().trimStart('.').lowercase(Locale.ROOT)
                .ifBlank { extFromFile }
            val resolvedCodec = resolved.audioCodec.trim().lowercase(Locale.ROOT)
                .ifBlank { if (extClean == "m4a" && quality == "HIGH") "aac" else "flac" }
            val resolvedContainer = when (extClean) {
                "m4a" -> "M4A"
                "mp3" -> "MP3"
                else -> "FLAC"
            }
            val format = DesktopStreamFormat(
                codec = resolvedCodec,
                sampleRateHz = sampleRateHz,
                bitDepth = bitDepth,
                container = resolvedContainer,
            )
            DesktopStream(
                url = targetUrl,
                format = format,
                headers = resolved.headers,
                sourceId = sourceId(ext.id),
                durationSec = (resolved.durationMs / 1000L).toInt().takeIf { it > 0 },
            )
        }
    }

    private fun mapQuality(raw: String): String = when (raw.trim().uppercase(Locale.ROOT)) {
        "HI_RES" -> "HI_RES"
        "LOSSLESS", "HI_RES_LOSSLESS" -> "HI_RES_LOSSLESS"
        else -> "LOSSLESS"
    }

    private fun parseDurationMs(durationText: String?): Long {
        val parts = durationText?.trim()?.split(":")?.mapNotNull { it.toLongOrNull() } ?: return 0L
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]) * 1000L
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
            else -> 0L
        }
    }

    private fun DesktopExtensionTrack.toSong(extId: String): Song {
        val sec = (durationMs / 1000L).toInt()
        val qualityTier = if (hires || maxBitDepth > 16 || maxSamplingRate > 48.0) {
            DesktopModuleSource.LOSSLESS
        } else {
            DesktopModuleSource.LOSSLESS
        }
        return Song(
            videoId = trackKey(extId, id),
            title = name,
            artist = artists.ifBlank { "Unknown Artist" },
            albumName = albumName.ifBlank { null },
            thumbnailUrl = coverUrl.ifBlank { null },
            durationText = sec.takeIf { it > 0 }?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" },
            sourceQuality = qualityTier,
            sourceHiRes = hires || maxBitDepth > 16,
        )
    }

    private fun DesktopExtensionTrack.toSearchResult(extId: String): SearchResult.Track =
        SearchResult.Track(toSong(extId))
}
