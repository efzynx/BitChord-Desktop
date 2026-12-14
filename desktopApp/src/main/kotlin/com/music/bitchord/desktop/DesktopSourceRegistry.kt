package com.music.bitchord.desktop

import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/** What playback got to start with, and what is still being looked for. */
internal class DesktopLiveResolution(
    val stream: DesktopStream,
    /**
     * The substitution search that had not finished when sound started, or null when nothing is
     * outstanding.
     */
    val pendingSubstitute: Deferred<DesktopStream?>? = null,
)

internal data class DesktopSourceDescriptor(
    val id: String,
    val name: String,
    val detail: String,
    val kind: DesktopSourceKind,
    val configured: Boolean,
    val enabled: Boolean,
    val supportsLossless: Boolean,
    /** Enabled, but the ceiling in force will not let it answer a stream. */
    val skippedByQuality: Boolean = false,
)

internal data class DesktopDownloadFormatOption(
    val qualityKey: String,
    val label: String,
    val detail: String,
    val supported: Boolean = true,
    val warningNote: String? = null,
)

internal data class DesktopDownloadPlatformOption(
    val sourceId: String,
    val platformName: String,
    val detail: String,
    val matchedSong: Song,
    val formats: List<DesktopDownloadFormatOption>,
    val needsVerification: Boolean = false,
    val extId: String? = null,
    val extDirPath: String? = null,
    val errorMessage: String? = null,
)

internal data class DesktopDownloadProviderDescriptor(
    val sourceId: String,
    val name: String,
    val detail: String,
    val supportsLossless: Boolean,
    val extId: String? = null,
    val extDirPath: String? = null,
    val hasSignedSession: Boolean = false,
    val authenticated: Boolean = true,
)

/** Raised when Auto-switch is turned off and the requested quality tier is unavailable across providers. */
internal class DesktopStrictQualityUnavailableException(
    val requestedQuality: String,
    message: String,
) : IllegalStateException(message)

/** Desktop counterpart of Android's SourceRegistry. */
internal object DesktopSourceRegistry {
    private interface SourceAdapter {
        val config: DesktopSourceConfig
        val descriptor: DesktopSourceDescriptor
        suspend fun resolve(song: Song, quality: String?): Result<DesktopStream?>
        /** [resolve] for a row this source owns, played as itself rather than as a match. */
        suspend fun resolveOwned(song: Song, quality: String?): Result<DesktopStream?> = resolve(song, quality)
        suspend fun resolveForDownload(
            song: Song,
            quality: String?,
            allowFallback: Boolean,
            onProgress: ((downloaded: Long, total: Long?) -> Unit)? = null,
        ): Result<DesktopStream?> = resolve(song, quality)
        /** Every copy this source holds of [song], most confident first. */
        suspend fun matches(song: Song): List<Song> = emptyList()
        suspend fun matchesForDownload(song: Song): List<Song> = matches(song)

        suspend fun match(song: Song): Song? = matches(song).firstOrNull()
        fun owns(song: Song): Boolean = false
    }

    private class OpenSubsonicAdapter(
        override val config: DesktopSourceConfig,
    ) : SourceAdapter {
        override val descriptor: DesktopSourceDescriptor
            get() = config.descriptor()

        override fun owns(song: Song): Boolean =
            DesktopOpenSubsonic.parseTrack(song.videoId)?.let { ref ->
                ref.sourceId == config.id || ref.sourceId == config.id.replace(':', '_')
            } == true

        override suspend fun resolve(song: Song, quality: String?): Result<DesktopStream?> =
            DesktopOpenSubsonic.stream(config, song, quality)

        override suspend fun resolveOwned(song: Song, quality: String?): Result<DesktopStream?> =
            DesktopOpenSubsonic.stream(config, song, quality)

        override suspend fun resolveForDownload(
            song: Song,
            quality: String?,
            allowFallback: Boolean,
            onProgress: ((downloaded: Long, total: Long?) -> Unit)?,
        ): Result<DesktopStream?> = DesktopOpenSubsonic.stream(config, song, quality)

        override suspend fun matches(song: Song): List<Song> = DesktopOpenSubsonic.matches(config, song)
    }

    private class AddonAdapter(
        override val config: DesktopSourceConfig,
    ) : SourceAdapter {
        override val descriptor: DesktopSourceDescriptor
            get() = config.descriptor()

        override fun owns(song: Song): Boolean =
            DesktopAddonSource.parseTrack(song.videoId)?.sourceId == config.id

        override suspend fun resolve(song: Song, quality: String?): Result<DesktopStream?> =
            DesktopAddonSource.stream(config, song, quality)

        override suspend fun resolveOwned(song: Song, quality: String?): Result<DesktopStream?> =
            DesktopAddonSource.stream(config, song, quality, picked = true)

        override suspend fun matches(song: Song): List<Song> = DesktopAddonSource.matches(config, song)
    }

    private class ModuleAdapter(
        override val config: DesktopSourceConfig,
    ) : SourceAdapter {
        override val descriptor: DesktopSourceDescriptor
            get() = config.descriptor()

        override fun owns(song: Song): Boolean =
            DesktopModuleSource.parseTrack(song.videoId)?.let { ref ->
                ref.sourceId == null || ref.sourceId == config.id
            } == true

        override suspend fun resolve(song: Song, quality: String?): Result<DesktopStream?> =
            DesktopModuleSource.stream(config, song, quality)

        override suspend fun matches(song: Song): List<Song> = DesktopModuleSource.matches(config, song)
    }

    private class ExtensionAdapter(
        val ext: DesktopInstalledExtension,
    ) : SourceAdapter {
        override val config = DesktopSourceConfig(
            id = DesktopExtensionSource.sourceId(ext.id),
            kind = DesktopSourceKind.CUSTOM_MODULE,
            label = ext.displayName.ifBlank { ext.id },
            baseUrl = ext.installPath,
            enabled = true,
        )

        override val descriptor: DesktopSourceDescriptor
            get() = DesktopSourceDescriptor(
                id = config.id,
                name = config.label,
                detail = ext.description.ifBlank { "BYO Extension (${ext.version})" },
                kind = DesktopSourceKind.CUSTOM_MODULE,
                configured = true,
                enabled = true,
                supportsLossless = true,
            )

        override fun owns(song: Song): Boolean =
            DesktopExtensionSource.parseTrack(song.videoId)?.extId == ext.id

        override suspend fun resolve(song: Song, quality: String?): Result<DesktopStream?> =
            DesktopExtensionSource.stream(ext, song, quality, interactiveVerify = false)

        override suspend fun resolveOwned(song: Song, quality: String?): Result<DesktopStream?> =
            DesktopExtensionSource.stream(ext, song, quality, interactiveVerify = true)

        override suspend fun resolveForDownload(
            song: Song,
            quality: String?,
            allowFallback: Boolean,
            onProgress: ((downloaded: Long, total: Long?) -> Unit)?,
        ): Result<DesktopStream?> = DesktopExtensionSource.stream(
            ext = ext,
            song = song,
            qualityOverride = quality,
            interactiveVerify = false,
            allowFallback = allowFallback,
            onProgress = onProgress,
        )

        override suspend fun matches(song: Song): List<Song> =
            DesktopExtensionSource.matches(ext, song)

        override suspend fun matchesForDownload(song: Song): List<Song> =
            DesktopExtensionSource.matchesForDownload(ext, song)
    }

    private class JioAdapter(
        override val config: DesktopSourceConfig,
    ) : SourceAdapter {
        override val descriptor: DesktopSourceDescriptor
            get() = config.descriptor()

        override fun owns(song: Song): Boolean = song.videoId.startsWith("jiosaavn:")

        override suspend fun resolve(song: Song, quality: String?): Result<DesktopStream?> =
            DesktopJioSaavn.stream(song.videoId)

        override suspend fun matches(song: Song): List<Song> = DesktopJioSaavn.matches(song)
    }

    private class YouTubeAdapter(
        override val config: DesktopSourceConfig,
    ) : SourceAdapter {
        override val descriptor: DesktopSourceDescriptor
            get() = config.descriptor()

        override suspend fun resolve(song: Song, quality: String?): Result<DesktopStream?> =
            DesktopStreamClient.resolve(song, youtubeCeiling(quality)).map { it.copy(sourceId = config.id) }

        /** Allows an unavailable module/Jio stream to fall back by identity. */
        override suspend fun matches(song: Song): List<Song> = youTubeMatches(song)
    }

    /** YouTube Music's copies of [song], most confident first, found by title and artist. */
    private suspend fun youTubeMatches(song: Song): List<Song> {
        if (song.title.isBlank() || song.isVideo) return emptyList()
        for (query in DesktopTrackMatcher.queries(song)) {
            val candidates = DesktopSearchClient.search(query, SearchFilter.SONGS)
                .getOrDefault(emptyList())
                .mapNotNull { (it as? SearchResult.Track)?.song }
            DesktopTrackMatcher.ranked(candidates, song).ifEmpty { null }?.let { return it }
        }
        return emptyList()
    }

    /**
     * The YouTube upload Automix measures [song] on: the row itself when it is one, else the best
     * YouTube Music match for an addon, module or JioSaavn row. Android's
     * `TrackAnalyzer.analysisUriFor` does the same.
     */
    suspend fun youTubeIdentity(song: Song): Song? = when {
        hasYouTubeOriginal(song) -> song
        // A row picked from the Addons search is that addon's or nothing — no YouTube search and
        // Opus fetch behind it just to measure it. Left unmeasured, as in a party.
        DesktopAddonSource.parseTrack(song.videoId) != null ||
            DesktopOpenSubsonic.parseTrack(song.videoId) != null -> null
        else -> youTubeMatches(song).firstOrNull()
    }

    /**
     * Whether resolving [song] could ask an addon for it — an addon's own row, or a YouTube row
     * with an addon ranked above YouTube to substitute it.
     *
     * Such a track is not read ahead: an addon is only asked for a stream once the track is about
     * to play, as on Android, whose read-ahead only warms sources that are
     * `worthPrefetching`.
     */
    fun mayServeFromAddon(song: Song): Boolean {
        if (DesktopPersistence().streamPrimaryYouTube() && hasYouTubeOriginal(song)) return false
        val addons = playbackAdapters(null).filter {
            it is AddonAdapter || it is ExtensionAdapter || it is OpenSubsonicAdapter
        }
        if (addons.isEmpty()) return false
        if (DesktopAddonSource.parseTrack(song.videoId) != null ||
            DesktopExtensionSource.parseTrack(song.videoId) != null ||
            DesktopOpenSubsonic.parseTrack(song.videoId) != null
        ) {
            return true
        }
        return hasYouTubeOriginal(song) && !song.isVideo && !DesktopOriginalVersion.isPinned(song.videoId)
    }

    private fun DesktopSourceConfig.descriptor() = DesktopSourceDescriptor(
        id = id,
        name = displayName,
        detail = if (kind.needsServer && baseUrl.isBlank()) "Setup required" else kind.detail,
        kind = kind,
        configured = isComplete,
        enabled = enabled,
        supportsLossless = kind.supportsLossless,
        skippedByQuality = enabled && !DesktopPersistence().audioQuality().permits(kind),
    )

    private fun configs(): List<DesktopSourceConfig> = DesktopPersistence().sourceConfigs()

    /**
     * The sources a *stream* may come from: enabled, complete, and permitted by the ceiling in
     * force.
     */
    private fun playbackAdapters(quality: String?, forDownload: Boolean = false): List<SourceAdapter> {
        val ceiling = ceiling(quality)
        return adapters(forDownload).filter { ceiling.permits(it.config.kind) }
    }

    /**
     * For a download, minus any addon whose manifest says `allowDownloads: 0`, so the next source
     * in line serves the file.
     */
    private fun adapters(forDownload: Boolean = false): List<SourceAdapter> {
        val configuredAdapters = configs()
            .inSourceOrder()
            .filter { it.enabled && it.isComplete }
            .filterNot {
                forDownload &&
                    (it.kind == DesktopSourceKind.ADDON || it.kind == DesktopSourceKind.OPENSUBSONIC) &&
                    !it.allowDownloads
            }
            .map { config ->
                when (config.kind) {
                    DesktopSourceKind.OPENSUBSONIC -> OpenSubsonicAdapter(config)
                    DesktopSourceKind.ADDON -> AddonAdapter(config)
                    DesktopSourceKind.CUSTOM_MODULE,
                    DesktopSourceKind.MODULE,
                    -> ModuleAdapter(config)
                    DesktopSourceKind.JIOSAAVN -> JioAdapter(config)
                    DesktopSourceKind.YOUTUBE -> YouTubeAdapter(config)
                }
            }
        val extensionAdapters = if (forDownload) {
            DesktopExtensionSource.enabledExtensions()
                .filter(DesktopExtensionSource::isDownloadCapable)
                .map(::ExtensionAdapter)
        } else {
            // Only stream-capable, already-verified extensions participate in passive playback/autoplay.
            // Download/metadata-only extensions (e.g. Apple Music, Tidal, Qobuz, Deezer) are invoked
            // strictly when the user explicitly selects them for search, browsing, or downloads.
            DesktopExtensionSource.enabledExtensions()
                .filter { DesktopExtensionSource.isStreamCapable(it) && DesktopExtensionSource.isSessionReady(it) }
                .map(::ExtensionAdapter)
        }
        return if (forDownload) {
            extensionAdapters + configuredAdapters
        } else {
            configuredAdapters + extensionAdapters
        }
    }

    fun descriptors(): List<DesktopSourceDescriptor> = configs()
        .inSourceOrder()
        .map { it.descriptor() }

    fun isEnabled(sourceId: String): Boolean = configs().firstOrNull { it.id == sourceId }?.enabled == true

    /** Searching is YouTube Music's job, and only YouTube Music's. */
    suspend fun search(query: String, filter: SearchFilter): Result<List<SearchResult>> =
        DesktopSearchClient.search(query, filter)

    suspend fun resolve(
        song: Song,
        quality: String?,
        excludedSourceId: String? = null,
        /** A download: addons that said `allowDownloads: 0` are left out, see [adapters]. */
        forDownload: Boolean = false,
    ): Result<DesktopStream> = runCatching {
        val startedAt = System.currentTimeMillis()
        val mode = ceiling(quality)
        val available = playbackAdapters(quality, forDownload)
        var lastFailure: Throwable? = null

        fun rememberFailure(candidate: Throwable?) {
            if (candidate == null) return
            if (lastFailure == null || DesktopPlaybackErrorFormatter.isNetworkFailure(candidate)) {
                lastFailure = candidate
            }
        }

        if (available.isEmpty() && mode.isStrict) {
            throw DesktopStrictQualityException(mode, DesktopStrictQualityException.Reason.SOURCE_DISABLED)
        }

        val moduleReference = DesktopModuleSource.parseTrack(song.videoId)
        val extensionReference = DesktopExtensionSource.parseTrack(song.videoId)
        val addonReference = DesktopAddonSource.parseTrack(song.videoId)
        val subsonicReference = DesktopOpenSubsonic.parseTrack(song.videoId)
        val owned = when {
            extensionReference != null -> available.firstOrNull {
                it.config.id == DesktopExtensionSource.sourceId(extensionReference.extId)
            }
            subsonicReference != null -> available.firstOrNull {
                it.config.id == subsonicReference.sourceId ||
                    it.config.id.replace(':', '_') == subsonicReference.sourceId
            }
            addonReference != null -> available.firstOrNull { it.config.id == addonReference.sourceId }
            moduleReference?.sourceId != null -> available.firstOrNull { it.config.id == moduleReference.sourceId }
            moduleReference != null -> available.firstOrNull {
                it.config.kind == DesktopSourceKind.CUSTOM_MODULE || it.config.kind == DesktopSourceKind.MODULE
            }
            song.videoId.startsWith("jiosaavn:") -> available.firstOrNull { it.config.kind == DesktopSourceKind.JIOSAAVN }
            else -> null
        }

        // A row from an addon that is out of the walk only for policy — a download from one whose
        // manifest says `allowDownloads: 0` — is looked up elsewhere, like any other track, rather
        // than refused the way a disabled source's row is.
        val integrationExtensionHeldBack = extensionReference != null && owned == null &&
            DesktopExtensionSource.enabledExtensions().any {
                it.id.equals(extensionReference.extId, ignoreCase = true)
            }
        val heldBack = integrationExtensionHeldBack || (
            addonReference != null && owned == null &&
                configs().any { it.id == addonReference.sourceId && it.enabled && it.isComplete }
        ) || (
            subsonicReference != null && owned == null &&
                configs().any {
                    it.kind == DesktopSourceKind.OPENSUBSONIC &&
                        (it.id == subsonicReference.sourceId || it.id.replace(':', '_') == subsonicReference.sourceId) &&
                        it.enabled && it.isComplete
                }
        )
        if (!heldBack && (extensionReference != null || subsonicReference != null || addonReference != null || moduleReference != null || song.videoId.startsWith("jiosaavn:"))) {
            if (owned == null) {
                if (mode.isStrict) {
                    throw DesktopStrictQualityException(mode, DesktopStrictQualityException.Reason.SOURCE_NOT_FOUND)
                }
                error("The source for this track is disabled or no longer configured")
            }
            // This path has nothing to race.
            DesktopTrackLog.log(
                "resolving '${song.title}' — this row belongs to ${owned.descriptor.name}" +
                    ", asking at the ${mode.name.lowercase()} rung",
            )
            if (owned.config.id != excludedSourceId) {
                val ownedRes = owned.resolveOwned(song, quality)
                val ownedStream = ownedRes.getOrNull()
                if (ownedStream != null && playableHere(owned, ownedStream)) {
                    if (mode.satisfiesFormat(ownedStream.format)) {
                        DesktopTrackLog.log(
                            "  ${owned.descriptor.name} served it at " +
                                ownedStream.format.summary.ifBlank { "an unstated format" },
                        )
                        return@runCatching ownedStream
                    }
                    DesktopTrackLog.log(
                        "  ${owned.descriptor.name} offered ${ownedStream.format.summary.ifBlank { "an unstated format" }}" +
                            ", which does not satisfy strict ${mode.name}",
                    )
                } else {
                    rememberFailure(ownedRes.exceptionOrNull())
                    rememberFailure(DesktopAddonSource.recentNetworkFailure(owned.config.id, startedAt))
                    val ownedErr = ownedRes.exceptionOrNull()?.message?.takeIf(String::isNotBlank)
                    DesktopTrackLog.log(
                        "  ${owned.descriptor.name} had no usable stream for it" +
                            (ownedErr?.let { " ($it)" } ?: ""),
                    )
                }
            }
            // Walk only sources permitted by the active quality tier.
            // Never YouTube under an addon's own row: its Opus is not the copy that was picked.
            for (fallback in available.filter {
                it !== owned && it.config.id != excludedSourceId &&
                    !((addonReference != null || subsonicReference != null) && it.config.kind == DesktopSourceKind.YOUTUBE)
            }) {
                val found = openBest(fallback, song, quality, onFailure = ::rememberFailure)
                if (found != null) {
                    DesktopTrackLog.log(
                        "  fell through to ${fallback.descriptor.name} at " +
                            found.format.summary.ifBlank { "an unstated format" },
                    )
                    return@runCatching found
                }
                rememberFailure(DesktopAddonSource.recentNetworkFailure(fallback.config.id, startedAt))
            }
            if (mode.isStrict) {
                throw DesktopPlaybackErrorFormatter.strictFailure(mode, lastFailure)
            }
            throw IllegalStateException("${owned.descriptor.name} did not return an audio stream", lastFailure)
        }

        // In Auto mode, respect YouTube primary streaming if enabled; in strict Lossless/High modes,
        // always query the tier's permitted sources without falling back to YouTube.
        val preferYouTubeStream = !forDownload && mode.isAuto && DesktopPersistence().streamPrimaryYouTube()
        if (!preferYouTubeStream) {
            for (source in available.filter {
                it.config.kind != DesktopSourceKind.YOUTUBE &&
                    it.config.id != excludedSourceId &&
                    !DesktopOriginalVersion.isPinned(song.videoId)
            }) {
                val found = openBest(source, song, quality, onFailure = ::rememberFailure)
                if (found != null) return@runCatching found
                rememberFailure(DesktopAddonSource.recentNetworkFailure(source.config.id, startedAt))
            }
        }
        val youtube = available.firstOrNull {
            it.config.kind == DesktopSourceKind.YOUTUBE && it.config.id != excludedSourceId
        }
        if (youtube == null) {
            if (mode.isStrict) {
                throw DesktopPlaybackErrorFormatter.strictFailure(mode, lastFailure)
            }
            error(
                if (excludedSourceId != null) {
                    "No other source has a copy of this track"
                } else {
                    "No enabled music source is configured"
                },
            )
        }
        // A held-back addon row carries that addon's id, which means nothing to YouTube.
        val target = if (heldBack) {
            youtube.match(song) ?: if (mode.isStrict) {
                throw DesktopStrictQualityException(mode, DesktopStrictQualityException.Reason.SOURCE_NOT_FOUND)
            } else {
                error("No other source has a copy of this track")
            }
        } else {
            song
        }
        youtube.resolve(target, quality).fold(
            onSuccess = { stream ->
                if (stream == null) {
                    if (mode.isStrict) {
                        throw DesktopPlaybackErrorFormatter.strictFailure(mode, lastFailure)
                    }
                    error("${youtube.descriptor.name} did not return an audio stream")
                }
                if (mode.isStrict && !mode.satisfiesFormat(stream.format)) {
                    DesktopTrackLog.log(
                        "${youtube.descriptor.name} offered ${stream.format.summary.ifBlank { "an unstated format" }}" +
                            ", which does not satisfy strict ${mode.name}",
                    )
                    throw DesktopStrictQualityException(mode, DesktopStrictQualityException.Reason.SOURCE_NOT_FOUND)
                }
                stream
            },
            onFailure = { failure ->
                if (mode.isStrict) {
                    throw DesktopPlaybackErrorFormatter.strictFailure(mode, failure)
                }
                throw failure
            },
        )
    }

    /**
     * Resolves a track for immediate playback, racing the sources ranked above YouTube against
     * YouTube itself.
     */
    suspend fun resolveLive(
        song: Song,
        quality: String?,
        excludedSourceId: String? = null,
    ): Result<DesktopLiveResolution> = runCatching {
        val mode = ceiling(quality)
        val available = playbackAdapters(quality)
        val owned = available.any { it.owns(song) } ||
            DesktopModuleSource.parseTrack(song.videoId) != null ||
            song.videoId.startsWith("jiosaavn:")
        if (owned || mode.isStrict) {
            return@runCatching DesktopLiveResolution(resolve(song, quality, excludedSourceId).getOrThrow())
        }

        val youtube = available.firstOrNull {
            it.config.kind == DesktopSourceKind.YOUTUBE && it.config.id != excludedSourceId
        }
        val higher = if (DesktopPersistence().streamPrimaryYouTube()) {
            emptyList()
        } else if (DesktopOriginalVersion.isPinned(song.videoId)) {
            // Sent back to YouTube's own upload by hand.
            DesktopTrackLog.log("'${song.title}' is pinned to YouTube's original by the listener")
            emptyList()
        } else {
            available.filter {
                it.config.kind != DesktopSourceKind.YOUTUBE && it.config.id != excludedSourceId
            }
        }
        // Nothing outranks YouTube, so there is no race to run — this is the plain resolve.
        if (higher.isEmpty() || youtube == null) {
            return@runCatching DesktopLiveResolution(resolve(song, quality, excludedSourceId).getOrThrow())
        }

        // Both legs are parented to the registry's own scope rather than the caller's.
        DesktopTrackLog.log(
            "resolving '${song.title}' by '${song.artist}' — racing " +
                higher.joinToString { it.descriptor.name } + " against YouTube",
        )
        if (song.isVideo) {
            // A video upload is another recording, and can be another song altogether — the sources
            // are never asked to stand in for one.
            DesktopTrackLog.log("  this row is a video upload, so no source will be asked to match it")
        } else {
            DesktopTrackLog.log(
                "  asking for: " + DesktopTrackMatcher.queries(song).joinToString(" | ").ifBlank { "(nothing)" },
            )
        }
        val lookup = scope.async {
            withTimeoutOrNull(SUBSTITUTE_TIMEOUT_MS) { firstSubstitute(higher, song, quality) }
        }
        val fallback = scope.async { youtube.resolve(song, quality).getOrNull() }

        val quick: DesktopStream? = select {
            lookup.onAwait { it }
            // A YouTube leg that finished without a URL has not won anything.
            fallback.onAwait { stream -> if (stream != null) null else lookup.await() }
        }

        if (quick != null) {
            fallback.cancel()
            DesktopTrackLog.log(
                "substituted: '${song.title}' served by ${sourceNameFor(quick)} over YouTube" +
                    " at ${quick.format.summary.ifBlank { "an unstated format" }}",
            )
            // Winning the race is not the same as being the best copy.
            return@runCatching DesktopLiveResolution(quick, betterThan(quick, higher, song, quality))
        }

        val youtubeStream = fallback.await()
            ?: lookup.await()
            ?: error("No enabled music source could play this track")
        // Still running means it lost the race rather than ran out of answers.
        val pending = lookup.takeIf { it.isActive }
        if (pending != null) {
            DesktopTrackLog.log("'${song.title}' started on YouTube while the other sources keep looking")
        }
        DesktopLiveResolution(youtubeStream, pending)
    }

    /**
     * A patient second look for a copy that beats the one now playing, or null when nothing could.
     */
    private fun betterThan(
        playing: DesktopStream,
        candidates: List<SourceAdapter>,
        song: Song,
        quality: String?,
    ): Deferred<DesktopStream?>? {
        if (playing.format.isLossless) return null
        val winnerRank = configs().firstOrNull { it.id == playing.sourceId }?.kind?.rank
            ?: DesktopSourceKind.YOUTUBE.rank
        val better = candidates.filter { it.config.kind.rank < winnerRank }
        if (better.isEmpty()) return null
        DesktopTrackLog.log(
            "still looking for a better copy of '${song.title}' from " +
                better.joinToString { it.descriptor.name },
        )
        // The registry's own scope, like both legs of the race above: this outlives the call that
        // started it by design.
        return scope.async { withTimeoutOrNull(UPGRADE_TIMEOUT_MS) { firstSubstitute(better, song, quality) } }
    }

    /** The first usable stream from any of [sources], each asked in parallel. */
    private suspend fun firstSubstitute(
        sources: List<SourceAdapter>,
        song: Song,
        quality: String?,
    ): DesktopStream? = coroutineScope {
        val running = sources
            .map { source ->
                async { openBest(source, song, quality) }
            }
            .toMutableList()
        try {
            while (running.isNotEmpty()) {
                val done = select<Deferred<DesktopStream?>> {
                    running.forEach { candidate -> candidate.onAwait { candidate } }
                }
                running -= done
                done.await()?.let { return@coroutineScope it }
            }
            null
        } finally {
            running.forEach { it.cancel() }
        }
    }

    /** Whether a copy found after the fact is worth interrupting playback for. */
    internal fun worthSwapping(candidate: DesktopStreamFormat, playing: DesktopStreamFormat?): Boolean {
        if (candidate.isLossless) return true
        val gain = (candidate.kbps ?: return false) - (playing?.kbps ?: return false)
        return gain >= UPGRADE_MIN_GAIN_KBPS
    }

    /**
     * A second look, asked from scratch once the first one has settled for nothing better.
     *
     * The live race deliberately takes the first copy that beats YouTube, so a slower lossless
     * source can still be searching when a lossy one wins — and a source that answered HTTP 502
     * that minute may well answer properly now. Mirrors Android's `SourceResolver.upgradeFor`.
     */
    suspend fun upgradeFor(
        song: Song,
        playing: DesktopStream?,
        quality: String? = null,
    ): DesktopStream? {
        // This is an explicit second look. Empty catalogue answers and failed/expired stream URLs
        // from the first pass must not make the retry a cache hit.
        DesktopAddonSource.clearCompletedTrackCalls()
        val playingRank = configs().firstOrNull { it.id == playing?.sourceId }?.kind?.rank
            ?: DesktopSourceKind.YOUTUBE.rank
        val better = playbackAdapters(quality).filter {
            it.config.kind != DesktopSourceKind.YOUTUBE && it.config.kind.rank < playingRank
        }
        if (better.isEmpty()) return null
        DesktopTrackLog.log(
            "asking ${better.joinToString { it.descriptor.name }} again for a better copy of " +
                "'${song.title}'",
        )
        return withTimeoutOrNull(UPGRADE_TIMEOUT_MS) { firstSubstitute(better, song, quality) }
    }

    /** Whether a stream a source handed back can actually be played here. */
    /**
     * The best copy [source] can actually serve for [song], or null when it has none.
     *
     * More than one row is opened, because a catalogue that holds a track can still fail on the
     * particular row matched first — and rows advertising the tier being asked for go first.
     */
    private suspend fun openBest(
        source: SourceAdapter,
        song: Song,
        quality: String?,
        onFailure: (Throwable) -> Unit = {},
    ): DesktopStream? {
        val matches = runCatching { source.matches(song) }
            .onFailure(onFailure)
            .getOrDefault(emptyList())
        if (matches.isEmpty()) {
            // A leg cancelled by a sibling winning the race has not missed anything.
            if (currentCoroutineContext().isActive) {
                DesktopTrackLog.log("${source.descriptor.name} has no copy of '${song.title}'")
            }
            return null
        }
        val mode = ceiling(quality)
        val wantsLossless = mode == DesktopAudioQuality.AUTO || mode == DesktopAudioQuality.LOSSLESS
        var settleFor: DesktopStream? = null
        for (match in preferred(matches, song, wantsLossless).take(STREAM_ATTEMPTS)) {
            val resolved = source.resolve(match, quality)
            val stream = resolved.getOrNull()
            if (stream == null) {
                resolved.exceptionOrNull()?.let(onFailure)
                continue
            }
            if (!playableHere(source, stream)) continue
            val served = stream.format
            if (mode.isStrict) {
                if (mode.satisfiesFormat(served)) {
                    DesktopTrackLog.log(
                        "${source.descriptor.name} matched '${match.title}' by '${match.artist}'" +
                            " → ${served.summary.ifBlank { "an unstated format" }}",
                    )
                    return stream
                }
                DesktopTrackLog.log(
                    "${source.descriptor.name} offered ${served.summary.ifBlank { "an unstated format" }}" +
                        " for '${match.title}'; rejected under strict ${mode.name}",
                )
                continue
            }
            if (!wantsLossless || served.isLossless || served.isDolbyAtmos) {
                DesktopTrackLog.log(
                    "${source.descriptor.name} matched '${match.title}' by '${match.artist}'" +
                        " → ${served.summary.ifBlank { "an unstated format" }}",
                )
                return stream
            }
            DesktopTrackLog.log(
                "${source.descriptor.name} offered ${served.summary.ifBlank { "an unstated format" }}" +
                    " for '${match.title}'; looking further",
            )
            // The floor is the best of what was refused, not the first of it.
            settleFor = betterOf(settleFor, stream)
        }
        if (settleFor == null && currentCoroutineContext().isActive) {
            DesktopTrackLog.log("${source.descriptor.name} matched '${song.title}' but returned no stream")
        }
        return settleFor
    }

    /** The matching rows in the order they are worth opening. */
    internal fun preferred(matches: List<Song>, target: Song, wantsLossless: Boolean): List<Song> {
        val sameLength = matches.filter { DesktopTrackMatcher.withinSeconds(it, target, SAME_RECORDING_SEC) }
        val eligible = sameLength.ifEmpty { matches }
        if (!wantsLossless) return eligible
        // Stable, so the confidence order the matcher produced survives inside each tier.
        return eligible.sortedByDescending { it.sourceQuality == DesktopModuleSource.LOSSLESS }
    }

    /** Which of two renditions of the same recording is the better one. */
    private fun betterOf(current: DesktopStream?, candidate: DesktopStream): DesktopStream {
        val held = current ?: return candidate
        val a = candidate.format
        val b = held.format
        if (a.isLossless != b.isLossless) return if (a.isLossless) candidate else held
        if (a.isDolbyAtmos != b.isDolbyAtmos) return if (a.isDolbyAtmos) candidate else held
        return if ((a.kbps ?: 0) > (b.kbps ?: 0)) candidate else held
    }

    private fun playableHere(source: SourceAdapter, stream: DesktopStream): Boolean {
        if (stream.isDolbyAtmos && !DesktopCodecs.supportsDolbyAtmos) {
            DesktopTrackLog.log(
                "${source.descriptor.name} offered a Dolby Atmos rendition, " +
                    "which this build has no E-AC-3 decoder for",
            )
            return false
        }
        if (stream.isDolbyAtmos && !DesktopAddonSettings.dolbyAtmosEnabled) {
            DesktopTrackLog.log(
                "${source.descriptor.name} offered a Dolby Atmos rendition, which is switched off",
            )
            return false
        }
        return true
    }

    /**
     * Lightweight sequential catalog lookup for strict Lossless mode.
     *
     * Checks enabled lossless sources (addons / lossless extensions) one by one without calling
     * `/stream`, returning the matched song carrying its addon/extension track ID when found.
     */
    suspend fun findStrictLosslessMatch(song: Song): Song? {
        if (song.localPath != null || song.localUri != null) return song
        val losslessAdapters = playbackAdapters(DesktopAudioQuality.LOSSLESS.name)
        if (losslessAdapters.isEmpty()) return null
        val owned = losslessAdapters.firstOrNull { it.owns(song) }
        if (owned != null) {
            val quality = song.sourceQuality
            return if (quality == null || quality == DesktopModuleSource.LOSSLESS || quality == DesktopModuleSource.DOLBY) {
                song
            } else {
                null
            }
        }
        if (song.isVideo) return null
        for (source in losslessAdapters) {
            val matches = runCatching { source.matches(song) }.getOrDefault(emptyList())
            val best = preferred(matches, song, wantsLossless = true).firstOrNull { candidate ->
                val q = candidate.sourceQuality
                q == null || q == DesktopModuleSource.LOSSLESS || q == DesktopModuleSource.DOLBY
            }
            if (best != null) {
                return best.copy(
                    albumName = best.albumName ?: song.albumName,
                    thumbnailUrl = best.thumbnailUrl ?: song.thumbnailUrl,
                    durationText = best.durationText ?: song.durationText,
                    queueTier = song.queueTier,
                    radioName = song.radioName,
                )
            }
        }
        return null
    }

    /**
     * Builds a fallback addon-native station from the first enabled addon when YouTube Radio
     * cannot seed a track in strict Lossless mode.
     */
    suspend fun searchAddonStation(seedSong: Song, limit: Int): List<Song> {
        val query = seedSong.artist.trim().ifBlank { seedSong.title.trim() }
        if (query.isBlank()) return emptyList()
        val addon = configs()
            .inSourceOrder()
            .firstOrNull { it.enabled && it.kind == DesktopSourceKind.ADDON && it.isComplete }
            ?: return emptyList()
        val rows = DesktopAddonSource.search(addon, query, (limit * 2).coerceAtLeast(10))
            .getOrDefault(emptyList())
        return rows.mapNotNull { (it as? SearchResult.Track)?.song }
            .filterNot {
                it.videoId == seedSong.videoId ||
                    (it.title.equals(seedSong.title, ignoreCase = true) && it.artist.equals(seedSong.artist, ignoreCase = true))
            }
            .sortedByDescending { it.sourceQuality == DesktopModuleSource.LOSSLESS }
            .take(limit)
    }

    /** Whether this row has a YouTube upload behind it to go back to. */
    fun hasYouTubeOriginal(song: Song): Boolean =
        DesktopAddonSource.parseTrack(song.videoId) == null &&
            DesktopOpenSubsonic.parseTrack(song.videoId) == null &&
            DesktopExtensionSource.parseTrack(song.videoId) == null &&
            DesktopModuleSource.parseTrack(song.videoId) == null &&
            !song.videoId.startsWith("jiosaavn:") &&
            song.videoId.isNotBlank()

    /** The configured source a stream came from, for a log line. */
    internal fun sourceNameFor(stream: DesktopStream): String =
        configs().firstOrNull { it.id == stream.sourceId }?.displayName
            ?: DesktopExtensionSource.installedExtensions()
                .firstOrNull { DesktopExtensionSource.sourceId(it.id) == stream.sourceId }
                ?.displayName
            ?: "a configured source"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** How long the live path waits on the sources before starting on whatever YouTube has. */
    private const val SUBSTITUTE_TIMEOUT_MS = 20_000L

    /**
     * The patient second look's budget. Longer than the race's, because nobody is waiting on the
     * first note by then and a cold addon routinely needs more than one call to settle.
     */
    private const val UPGRADE_TIMEOUT_MS = 90_000L

    /** How many matched rows are opened before a source is written off. */
    private const val STREAM_ATTEMPTS = 3

    /** The runtime agreement that says two rows are the same recording. */
    private const val SAME_RECORDING_SEC = 2

    /** The smallest bitrate gain worth a break in the audio for. */
    private const val UPGRADE_MIN_GAIN_KBPS = 96

    /** The ceiling a call is made under: an explicit override, else the stored rung. */
    internal fun ceiling(qualityOverride: String?): DesktopAudioQuality =
        qualityOverride?.let { override ->
            DesktopAudioQuality.entries.firstOrNull { it.name.equals(override, ignoreCase = true) }
        } ?: DesktopPersistence().audioQuality()

    private fun youtubeCeiling(qualityOverride: String?): Int = ceiling(qualityOverride).maxKbps

    /**
     * Probes every enabled downloadable platform in parallel to see which ones have a matching
     * copy of [song], together with the download formats each platform offers.
     */
    suspend fun probeDownloadOptions(song: Song): List<DesktopDownloadPlatformOption> = coroutineScope {
        val sources = adapters(forDownload = true)
        sources.map { source ->
            async {
                val outcome = withTimeoutOrNull(DOWNLOAD_PROBE_TIMEOUT_MS) {
                    Result.success(probeSingleSource(source, song))
                }
                if (outcome == null) {
                    if (source is ExtensionAdapter) {
                        DesktopTrackLog.log("${source.descriptor.name}: timed out searching for '${song.title}'")
                    }
                    null
                } else {
                    outcome.getOrNull()
                }
            }
        }.mapNotNull { it.await() }
    }

    private suspend fun probeSingleSource(
        source: SourceAdapter,
        song: Song,
    ): DesktopDownloadPlatformOption? {
        if (source is ExtensionAdapter) {
            val extDir = java.io.File(source.ext.installPath)
            val authed = !source.ext.hasSignedSession ||
                DesktopExtensionBridge.sessionStatus(extDir).getOrNull()?.authenticated == true
            if (!authed) {
                DesktopTrackLog.log("${source.descriptor.name}: verification required before searching/downloading")
                return DesktopDownloadPlatformOption(
                    sourceId = source.config.id,
                    platformName = source.descriptor.name,
                    detail = "Verification required",
                    matchedSong = song,
                    formats = emptyList(),
                    needsVerification = true,
                    extId = source.ext.id,
                    extDirPath = source.ext.installPath,
                )
            }

            val probe = if (source.owns(song)) {
                DesktopExtensionSource.ExtensionDownloadProbe(matchedSong = song, needsVerification = false)
            } else {
                DesktopExtensionSource.probeDownload(source.ext, song)
            }
            if (probe.needsVerification) {
                return DesktopDownloadPlatformOption(
                    sourceId = source.config.id,
                    platformName = source.descriptor.name,
                    detail = "Verification required",
                    matchedSong = song,
                    formats = emptyList(),
                    needsVerification = true,
                    extId = source.ext.id,
                    extDirPath = source.ext.installPath,
                )
            }
            val matched = probe.matchedSong ?: return null
            val matchedLabel = listOfNotNull(
                matched.title.takeIf(String::isNotBlank),
                matched.artist.takeIf(String::isNotBlank),
            ).joinToString(" — ")
            return DesktopDownloadPlatformOption(
                sourceId = source.config.id,
                platformName = source.descriptor.name,
                detail = matchedLabel.ifBlank { source.descriptor.detail },
                matchedSong = matched,
                formats = downloadFormatsFor(source, matched),
                needsVerification = false,
                extId = source.ext.id,
                extDirPath = source.ext.installPath,
            )
        }

        val matched = when {
            source.owns(song) -> song
            source.config.kind == DesktopSourceKind.YOUTUBE && hasYouTubeOriginal(song) -> song
            else -> runCatching { source.match(song) }.getOrNull()
        } ?: return null

        val formats = downloadFormatsFor(source, matched)
        val matchedLabel = listOfNotNull(
            matched.title.takeIf(String::isNotBlank),
            matched.artist.takeIf(String::isNotBlank),
        ).joinToString(" — ")
        return DesktopDownloadPlatformOption(
            sourceId = source.config.id,
            platformName = source.descriptor.name,
            detail = matchedLabel.ifBlank { source.descriptor.detail },
            matchedSong = matched,
            formats = formats,
        )
    }

    /** Fast local snapshot of enabled download providers without issuing search/network calls. */
    fun downloadProvidersSnapshot(): List<DesktopDownloadProviderDescriptor> = adapters(forDownload = true).map { adapter ->
        if (adapter is ExtensionAdapter) {
            val ext = adapter.ext
            val authed = !ext.hasSignedSession ||
                DesktopExtensionBridge.sessionStatus(java.io.File(ext.installPath)).getOrNull()?.authenticated == true
            DesktopDownloadProviderDescriptor(
                sourceId = adapter.config.id,
                name = adapter.descriptor.name,
                detail = if (ext.hasSignedSession && !authed) {
                    "Verification required"
                } else {
                    adapter.descriptor.detail
                },
                supportsLossless = adapter.descriptor.supportsLossless,
                extId = ext.id,
                extDirPath = ext.installPath,
                hasSignedSession = ext.hasSignedSession,
                authenticated = authed,
            )
        } else {
            DesktopDownloadProviderDescriptor(
                sourceId = adapter.config.id,
                name = adapter.descriptor.name,
                detail = adapter.descriptor.detail,
                supportsLossless = adapter.descriptor.supportsLossless,
            )
        }
    }

    /**
     * Resolves [song] for downloading across [preferredSourceId] (if any) and other installed
     * extensions/addons.
     *
     * [allowProviderSwitch] controls switching across installed providers at the same quality tier.
     * [allowAutoSwitch] (or `quality == "AUTO"`) controls stepping down to lower qualities/lossy
     * providers when the target quality tier is unavailable.
     */
    suspend fun resolveForDownload(
        song: Song,
        quality: String?,
        preferredSourceId: String? = null,
        resolvedSong: Song? = null,
        allowAutoSwitch: Boolean = false,
        allowProviderSwitch: Boolean = DesktopPersistence().downloadAutoSwitch(),
        excludedSourceIds: Set<String> = emptySet(),
        onProgress: ((downloaded: Long, total: Long?) -> Unit)? = null,
    ): Result<DesktopStream> = runCatching {
        val requestedQuality = quality?.trim()?.uppercase()?.ifBlank { "AUTO" } ?: "AUTO"
        val isAutoQuality = requestedQuality == "AUTO"
        val targetQuality = if (isAutoQuality) "LOSSLESS" else requestedQuality
        val allowQualityFallback = allowAutoSwitch || isAutoQuality
        val wantsLossless = targetQuality in setOf("HI_RES_LOSSLESS", "HI_RES", "LOSSLESS")
        val allAdapters = adapters(forDownload = true).filterNot { it.config.id in excludedSourceIds }
        if (allAdapters.isEmpty()) error("No enabled download source is configured")

        val preferred = preferredSourceId?.let { id -> allAdapters.firstOrNull { it.config.id == id } }
        if (preferredSourceId != null && preferred == null && !allowProviderSwitch) {
            error("Selected download provider is unavailable or excluded")
        }
        val scopedAdapters = when {
            !allowProviderSwitch && preferred != null -> listOf(preferred)
            !allowProviderSwitch -> allAdapters.take(1)
            else -> allAdapters
        }
        val losslessPeers = scopedAdapters.filter { it !== preferred && it.descriptor.supportsLossless }
        val lossyPeers = scopedAdapters.filter { it !== preferred && !it.descriptor.supportsLossless }
        val pass1Candidates = buildList {
            if (preferred != null && (!wantsLossless || preferred.descriptor.supportsLossless)) {
                add(preferred)
            }
            addAll(losslessPeers)
            if (!wantsLossless) {
                if (preferred != null && !preferred.descriptor.supportsLossless) add(preferred)
                addAll(lossyPeers)
            }
        }

        var pendingVerify: DesktopVerificationRequiredException? = null
        var lastError: Throwable? = null
        var qualityUnavailableOrMismatch = false

        fun isQualityRelatedError(err: Throwable): Boolean {
            val msg = err.message.orEmpty()
            return msg.contains("quality_unavailable", ignoreCase = true) ||
                msg.contains("APPLE_CODEC_UNAVAILABLE", ignoreCase = true) ||
                msg.contains("SUPPORTER_REQUIRED", ignoreCase = true) ||
                msg.contains("not_found", ignoreCase = true) ||
                msg.contains("Track unavailable on extension", ignoreCase = true)
        }

        suspend fun tryCandidate(
            candidate: SourceAdapter,
            tier: String,
            allowFallback: Boolean,
            enforceTier: Boolean,
        ): DesktopStream? {
            val matchList = try {
                when {
                    candidate === preferred && resolvedSong != null -> listOf(resolvedSong)
                    candidate.owns(song) -> listOf(song)
                    candidate.config.kind == DesktopSourceKind.YOUTUBE && hasYouTubeOriginal(song) -> listOf(song)
                    else -> candidate.matchesForDownload(song)
                }
            } catch (verify: DesktopVerificationRequiredException) {
                if (!allowProviderSwitch || (candidate === preferred && !wantsLossless)) {
                    throw verify
                }
                if (pendingVerify == null) pendingVerify = verify
                DesktopTrackLog.log("  ${candidate.descriptor.name} skipped: ${verify.message}")
                return null
            } catch (err: Throwable) {
                lastError = err
                if (isQualityRelatedError(err)) qualityUnavailableOrMismatch = true
                return null
            }

            if (matchList.isEmpty()) {
                qualityUnavailableOrMismatch = true
                return null
            }
            val ordered = if (enforceTier && wantsLossless) {
                preferred(matchList, song, wantsLossless = true).take(STREAM_ATTEMPTS)
            } else {
                matchList.take(STREAM_ATTEMPTS)
            }
            for (target in ordered) {
                val res = candidate.resolveForDownload(target, tier, allowFallback, onProgress)
                val err = res.exceptionOrNull()
                if (err != null) {
                    if (err is DesktopVerificationRequiredException) {
                        if (!allowProviderSwitch || (candidate === preferred && !wantsLossless)) {
                            throw err
                        }
                        if (pendingVerify == null) pendingVerify = err
                        DesktopTrackLog.log("  ${candidate.descriptor.name} session needs verification: ${err.message}")
                        break
                    }
                    lastError = err
                    if (isQualityRelatedError(err)) qualityUnavailableOrMismatch = true
                    DesktopTrackLog.log("  ${candidate.descriptor.name} download attempt failed: ${err.message}")
                    continue
                }
                val stream = res.getOrNull() ?: continue
                if (!playableHere(candidate, stream)) {
                    qualityUnavailableOrMismatch = true
                    continue
                }
                if (enforceTier && wantsLossless && !stream.format.isLossless && !stream.format.isDolbyAtmos) {
                    DesktopTrackLog.log(
                        "  ${candidate.descriptor.name} offered non-lossless (${stream.format.summary.ifBlank { "lossy" }}); skipping under strict $requestedQuality",
                    )
                    qualityUnavailableOrMismatch = true
                    continue
                }
                if (candidate !== preferred && preferred != null) {
                    DesktopTrackLog.log("download failover: '${song.title}' resolved via ${candidate.descriptor.name}")
                }
                return stream
            }
            return null
        }

        // Pass 1: target quality tier across allowed providers (preferred + peers if provider switch is ON).
        for (candidate in pass1Candidates) {
            tryCandidate(
                candidate = candidate,
                tier = targetQuality,
                allowFallback = false,
                enforceTier = wantsLossless,
            )?.let { return@runCatching it }
        }

        // Never drop silently to lossy/fallback providers when the target provider failed only due to expired session.
        pendingVerify?.let { throw it }

        if (!allowQualityFallback) {
            if (preferredSourceId != null && !qualityUnavailableOrMismatch) {
                lastError?.let { throw it }
            }
            throw DesktopStrictQualityUnavailableException(
                requestedQuality = requestedQuality,
                message = "Requested quality ($requestedQuality) is unavailable for '${song.title}'",
            )
        }

        // Pass 2: AUTO quality or user-confirmed fallback steps down to HIGH/lossy providers.
        val fallbackTier = if (wantsLossless) "HIGH" else targetQuality
        val pass2Candidates = buildList {
            if (preferred != null) add(preferred)
            addAll(losslessPeers)
            addAll(lossyPeers)
        }
        for (candidate in pass2Candidates) {
            tryCandidate(
                candidate = candidate,
                tier = fallbackTier,
                allowFallback = true,
                enforceTier = false,
            )?.let { return@runCatching it }
        }

        pendingVerify?.let { throw it }
        throw lastError ?: IllegalStateException("No enabled download source could resolve '${song.title}'")
    }

    /** Resolves [song] specifically through the chosen [sourceId] for downloading. */
    suspend fun resolveForSource(
        song: Song,
        sourceId: String,
        quality: String?,
    ): Result<DesktopStream> = resolveForDownload(
        song = song,
        quality = quality,
        preferredSourceId = sourceId,
        allowAutoSwitch = true,
        allowProviderSwitch = false,
    )

    private fun downloadFormatsFor(source: SourceAdapter, matched: Song): List<DesktopDownloadFormatOption> = when {
        source is ExtensionAdapter -> {
            val baseOptions = if (source.ext.qualityOptions.isNotEmpty()) {
                source.ext.qualityOptions.map { opt ->
                    val unsupportedAppleAlac = isUnsupportedAppleAlac(source.ext.id, opt.id)
                    DesktopDownloadFormatOption(
                        qualityKey = opt.id,
                        label = opt.label.ifBlank { opt.id },
                        detail = if (unsupportedAppleAlac) {
                            DesktopStrings["d_not_supported_in_desktop", "Not supported in BitChord Desktop"]
                        } else {
                            opt.description
                        },
                        supported = !unsupportedAppleAlac,
                        warningNote = if (unsupportedAppleAlac) {
                            DesktopStrings[
                                "d_apple_alac_supporter_warning",
                                "Warning: Apple Music ALAC Lossless is only for extension supporters and is not supported in BitChord Desktop.",
                            ]
                        } else {
                            null
                        },
                    )
                }
            } else {
                listOf(
                    DesktopDownloadFormatOption("HI_RES_LOSSLESS", "FLAC 24-Bit Max", "Highest available Hi-Res FLAC"),
                    DesktopDownloadFormatOption("HI_RES", "FLAC 24-Bit", "Up to 24-bit / 96 kHz FLAC"),
                    DesktopDownloadFormatOption("LOSSLESS", "FLAC 16-Bit", "CD quality 16-bit / 44.1 kHz"),
                )
            }
            val meta = DesktopExtensionSource.cachedTrackMeta(matched.videoId)
            filterExtensionFormatsForTrack(baseOptions, matched, meta)
        }
        source.config.kind == DesktopSourceKind.OPENSUBSONIC -> listOf(
            DesktopDownloadFormatOption("LOSSLESS", "Original / Lossless (raw)", "Bit-exact original file from server"),
            DesktopDownloadFormatOption("HIGH", "High Quality (320 kbps)", "Server transcoding max 320 kbps"),
            DesktopDownloadFormatOption("MEDIUM", "Medium (192 kbps)", "Server transcoding max 192 kbps"),
            DesktopDownloadFormatOption("LOW", "Low (96 kbps)", "Server transcoding max 96 kbps"),
        )
        source.config.kind == DesktopSourceKind.ADDON || source.config.kind == DesktopSourceKind.CUSTOM_MODULE || source.config.kind == DesktopSourceKind.MODULE -> listOf(
            DesktopDownloadFormatOption("LOSSLESS", "FLAC / Lossless", "Bit-exact lossless where offered"),
            DesktopDownloadFormatOption("HIGH", "High Quality", "Standard compressed stream"),
        )
        source.config.kind == DesktopSourceKind.JIOSAAVN -> listOf(
            DesktopDownloadFormatOption("HIGH", "AAC / M4A", "320 kbps"),
        )
        else -> listOf(
            DesktopDownloadFormatOption("HIGH", "Best Audio", "Opus / M4A highest available"),
            DesktopDownloadFormatOption("MEDIUM", "Medium", "~171 kbps Opus"),
            DesktopDownloadFormatOption("LOW", "Low", "~64 kbps smallest download"),
        )
    }

    private fun filterExtensionFormatsForTrack(
        options: List<DesktopDownloadFormatOption>,
        matched: Song,
        meta: DesktopExtensionSource.CachedTrackMeta?,
    ): List<DesktopDownloadFormatOption> {
        if (options.size <= 1 || meta == null) return options
        val atmosAvailable = meta.hasAtmos ||
            meta.audioModes.contains("ATMOS", ignoreCase = true) ||
            meta.audioModes.contains("SPATIAL", ignoreCase = true)
        val hiResConfirmedMissing = !matched.sourceHiRes &&
            (meta.maxBitDepth in 1..16 ||
                meta.qualityLabel.equals("16-bit", ignoreCase = true) ||
                meta.qualityLabel.equals("LOSSLESS", ignoreCase = true) ||
                meta.qualityLabel.contains("LOSSY", ignoreCase = true))
        val losslessConfirmedMissing = meta.qualityLabel.equals("LOSSY", ignoreCase = true) ||
            meta.qualityLabel.equals("AAC", ignoreCase = true) ||
            meta.qualityLabel.equals("MP3", ignoreCase = true)

        val filtered = options.filter { opt ->
            val key = opt.qualityKey.trim().uppercase()
            when {
                key in setOf("DOLBY_ATMOS", "DOLBY_DIGITAL", "ATMOS", "AC3", "AC4") ||
                    key.contains("ATMOS") ||
                    key.contains("DOLBY") -> atmosAvailable
                key == "HI_RES_LOSSLESS" || key == "HI_RES" -> !hiResConfirmedMissing
                key in setOf("LOSSLESS", "ALAC_LOSSLESS", "FLAC") -> !losslessConfirmedMissing
                else -> true
            }
        }
        return if (filtered.any { it.supported }) filtered else options
    }

    private fun isUnsupportedAppleAlac(extId: String, qualityKey: String): Boolean =
        extId.equals("apple-music", ignoreCase = true) &&
            qualityKey.equals("ALAC_LOSSLESS", ignoreCase = true)

    private const val DOWNLOAD_PROBE_TIMEOUT_MS = 25_000L
}
