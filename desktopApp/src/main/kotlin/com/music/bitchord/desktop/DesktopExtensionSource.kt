package com.music.bitchord.desktop

import com.music.bitchord.data.lyrics.LrcLib
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.withBackgroundVocals
import com.music.bitchord.data.model.ArtistPage
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Raised when a BYO extension session is missing, expired, or revoked and needs browser verification. */
internal class DesktopVerificationRequiredException(
    val extId: String,
    val extName: String,
    val authUrl: String = "",
    message: String = "$extName requires browser verification",
) : IllegalStateException(message)

/** Adapter connecting installed Rust/QuickJS BYO extensions into BitChord's search and playback registry. */
internal object DesktopExtensionSource {
    private const val TRACK_PREFIX = "ext:"
    private const val ALBUM_PREFIX = "ext-album:"
    private const val ARTIST_PREFIX = "ext-artist:"
    private const val PLAYLIST_PREFIX = "ext-playlist:"
    private const val SEPARATOR = "::"
    private const val SOURCE_ID_PREFIX = "ext:"

    internal enum class ExtensionBrowseKind { ALBUM, ARTIST, PLAYLIST }

    internal data class ExtensionBrowseRef(
        val extId: String,
        val kind: ExtensionBrowseKind,
        val rawId: String,
    )

    internal sealed interface ExtensionUrlOutcome {
        data class Track(val ext: DesktopInstalledExtension, val song: Song) : ExtensionUrlOutcome
        data class Collection(val ext: DesktopInstalledExtension, val collection: DesktopCollection) : ExtensionUrlOutcome
        data class Artist(
            val ext: DesktopInstalledExtension,
            val browseId: String,
            val name: String,
            val page: ArtistPage,
        ) : ExtensionUrlOutcome
    }

    internal data class CachedTrackMeta(
        val albumArtist: String = "",
        val totalTracks: Int = 0,
        val discNumber: Int = 0,
        val totalDiscs: Int = 0,
        val releaseDate: String = "",
        val genre: String = "",
        val composer: String = "",
        val comment: String = "",
        val albumType: String = "",
        val label: String = "",
        val copyright: String = "",
        val isrc: String = "",
        val upc: String = "",
        val externalUrl: String = "",
        val providerId: String = "",
        val providerTrackId: String = "",
        val qualityLabel: String = "",
        val maxBitDepth: Int = 0,
        val maxSamplingRate: Double = 0.0,
        val hires: Boolean = false,
        val audioModes: String = "",
        val hasAtmos: Boolean = false,
    )

    private val trackMetadataCache = ConcurrentHashMap<String, CachedTrackMeta>()

    internal fun cachedTrackMeta(videoId: String): CachedTrackMeta? = trackMetadataCache[videoId]

    internal data class ExtensionTrackRef(
        val extId: String,
        val trackId: String,
    )

    fun sourceId(extId: String): String = "$SOURCE_ID_PREFIX$extId"

    fun trackKey(extId: String, trackId: String): String =
        "$TRACK_PREFIX$extId$SEPARATOR$trackId"

    fun browseId(extId: String, kind: ExtensionBrowseKind, rawId: String): String {
        val prefix = when (kind) {
            ExtensionBrowseKind.ALBUM -> ALBUM_PREFIX
            ExtensionBrowseKind.ARTIST -> ARTIST_PREFIX
            ExtensionBrowseKind.PLAYLIST -> PLAYLIST_PREFIX
        }
        return "$prefix$extId$SEPARATOR$rawId"
    }

    fun parseBrowseId(browseId: String): ExtensionBrowseRef? {
        val (prefix, kind) = when {
            browseId.startsWith(ALBUM_PREFIX) -> ALBUM_PREFIX to ExtensionBrowseKind.ALBUM
            browseId.startsWith(ARTIST_PREFIX) -> ARTIST_PREFIX to ExtensionBrowseKind.ARTIST
            browseId.startsWith(PLAYLIST_PREFIX) -> PLAYLIST_PREFIX to ExtensionBrowseKind.PLAYLIST
            else -> return null
        }
        val rest = browseId.removePrefix(prefix)
        val sep = rest.indexOf(SEPARATOR)
        if (sep <= 0) return null
        val extId = rest.substring(0, sep)
        val rawId = rest.substring(sep + SEPARATOR.length)
        if (extId.isBlank() || rawId.isBlank()) return null
        return ExtensionBrowseRef(extId, kind, rawId)
    }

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

    fun installedExtension(
        extId: String,
        installRoot: File = DesktopExtensionBridge.defaultInstallRoot(),
    ): DesktopInstalledExtension? = installedExtensions(installRoot).firstOrNull {
        it.id.equals(extId, ignoreCase = true)
    }

    fun isStreamCapable(ext: DesktopInstalledExtension): Boolean =
        ext.extTypes.any { it in setOf("stream_provider", "stream") }

    fun isDownloadCapable(ext: DesktopInstalledExtension): Boolean =
        ext.extTypes.isEmpty() || ext.extTypes.any {
            it in setOf("download_provider", "download", "stream_provider", "stream")
        }

    fun isSessionReady(ext: DesktopInstalledExtension): Boolean {
        if (!ext.hasSignedSession) return true
        return DesktopExtensionBridge.sessionStatus(File(ext.installPath)).getOrNull()?.authenticated == true
    }

    fun isSearchCapable(ext: DesktopInstalledExtension): Boolean =
        ext.searchEnabled &&
            (ext.extTypes.isEmpty() || ext.extTypes.any {
                it in setOf("metadata_provider", "metadata", "download_provider", "download", "stream_provider", "stream")
            })

    fun isHomeFeedCapable(ext: DesktopInstalledExtension): Boolean =
        ext.capabilities.any { it.equals("homeFeed", ignoreCase = true) }

    fun isLyricsCapable(ext: DesktopInstalledExtension): Boolean =
        ext.extTypes.any { it in setOf("lyrics_provider", "lyrics") }

    fun enabledSearchExtensions(installRoot: File = DesktopExtensionBridge.defaultInstallRoot()): List<DesktopInstalledExtension> =
        enabledExtensions(installRoot).filter(::isSearchCapable)

    fun enabledHomeFeedExtensions(installRoot: File = DesktopExtensionBridge.defaultInstallRoot()): List<DesktopInstalledExtension> =
        enabledExtensions(installRoot).filter(::isHomeFeedCapable)

    fun enabledLyricsExtensions(installRoot: File = DesktopExtensionBridge.defaultInstallRoot()): List<DesktopInstalledExtension> =
        enabledExtensions(installRoot).filter(::isLyricsCapable)

    private suspend fun <T> withExtensionVerifyRetry(
        ext: DesktopInstalledExtension,
        block: () -> Result<T>,
    ): Result<T> {
        val attempt = block()
        val errMsg = attempt.exceptionOrNull()?.message.orEmpty()
        if (ext.hasSignedSession && isVerificationError(errMsg)) {
            val authRes = DesktopExtensionAuth.verifyInBrowser(
                extId = ext.id,
                extDir = File(ext.installPath),
                extName = ext.displayName,
            )
            if (authRes.isSuccess) {
                return block()
            }
        }
        if (listOf("HTTP 500", "HTTP 502", "HTTP 503", "HTTP 504").any { errMsg.contains(it, ignoreCase = true) }) {
            delay(300)
            return block()
        }
        return attempt
    }

    suspend fun verifyIfSessionMissing(ext: DesktopInstalledExtension) = withContext(Dispatchers.IO) {
        if (!ext.hasSignedSession || !DesktopExtensionBridge.available) return@withContext
        val extDir = File(ext.installPath)
        val authed = DesktopExtensionBridge.sessionStatus(extDir).getOrNull()?.authenticated == true
        if (!authed && DesktopExtensionAuth.shouldAutoPrompt(ext.id)) {
            DesktopExtensionAuth.verifyInBrowser(
                extId = ext.id,
                extDir = extDir,
                extName = ext.displayName,
            )
        }
    }

    suspend fun searchCatalog(
        ext: DesktopInstalledExtension,
        query: String,
        filter: SearchFilter = SearchFilter.ALL,
        limit: Int = 25,
    ): Result<List<SearchResult>> = withContext(Dispatchers.IO) {
        val apiFilter = when (filter) {
            SearchFilter.ALL -> "all"
            SearchFilter.SONGS -> "tracks"
            SearchFilter.ALBUMS -> "albums"
            SearchFilter.ARTISTS -> "artists"
            SearchFilter.PLAYLISTS -> "playlists"
            SearchFilter.VIDEOS, SearchFilter.LIBRARY -> return@withContext Result.success(emptyList())
        }
        val extDir = File(ext.installPath)
        val settings = DesktopPersistence().extensionSettingsJson(ext.id)
        withExtensionVerifyRetry(ext) {
            DesktopExtensionBridge.searchCatalog(
                extDir = extDir,
                settingsJson = settings,
                query = query,
                filter = apiFilter,
                limit = limit,
                offset = 0,
            )
        }.map { items ->
            items.mapNotNull { item -> item.toSearchResult(ext) }
        }
    }

    suspend fun fetchHomeShelves(
        installRoot: File = DesktopExtensionBridge.defaultInstallRoot(),
    ): List<HomeShelf> = withContext(Dispatchers.IO) {
        val exts = enabledHomeFeedExtensions(installRoot)
        if (exts.isEmpty() || !DesktopExtensionBridge.available) return@withContext emptyList()
        coroutineScope {
            exts.map { ext ->
                async {
                    val feed = withTimeoutOrNull(12_000L) {
                        val settings = DesktopPersistence().extensionSettingsJson(ext.id)
                        DesktopExtensionBridge.homeFeed(File(ext.installPath), settings).getOrNull()
                    } ?: return@async emptyList()
                    if (!feed.success && feed.sections.isEmpty()) return@async emptyList()
                    feed.sections.mapNotNull { section ->
                        val items = section.items.mapNotNull { item -> item.toShelfItem(ext) }
                        if (items.isEmpty()) return@mapNotNull null
                        HomeShelf(
                            title = section.title,
                            items = items,
                            subtitle = ext.displayName,
                            layout = if (section.layout.equals("list", ignoreCase = true)) {
                                ShelfLayout.LIST
                            } else {
                                ShelfLayout.CARDS
                            },
                        )
                    }
                }
            }.flatMap { it.await() }
        }
    }

    suspend fun fetchTrackMetadata(
        extId: String,
        trackId: String,
        installRoot: File = DesktopExtensionBridge.defaultInstallRoot(),
    ): CachedTrackMeta? = withContext(Dispatchers.IO) {
        if (!DesktopExtensionBridge.available || extId.isBlank() || trackId.isBlank()) return@withContext null
        val ext = installedExtension(extId, installRoot) ?: return@withContext null
        val settings = DesktopPersistence().extensionSettingsJson(ext.id)
        val track = withExtensionVerifyRetry(ext) {
            DesktopExtensionBridge.getTrack(File(ext.installPath), settings, trackId)
        }.getOrNull() ?: return@withContext null
        track.toSong(ext.id)
        cachedTrackMeta(trackKey(ext.id, track.id.ifBlank { trackId }))
    }

    suspend fun loadCollection(
        ref: ExtensionBrowseRef,
        installRoot: File = DesktopExtensionBridge.defaultInstallRoot(),
    ): Result<DesktopCollection> = withContext(Dispatchers.IO) {
        runCatching {
            val ext = installedExtension(ref.extId, installRoot)
                ?: error("Extension '${ref.extId}' is not installed")
            val settings = DesktopPersistence().extensionSettingsJson(ext.id)
            val extDir = File(ext.installPath)
            when (ref.kind) {
                ExtensionBrowseKind.ALBUM -> {
                    val album = withExtensionVerifyRetry(ext) {
                        DesktopExtensionBridge.getAlbum(extDir, settings, ref.rawId)
                    }.getOrThrow()
                    album.toDesktopCollection(ext, ref.rawId)
                }
                ExtensionBrowseKind.PLAYLIST -> {
                    val playlist = withExtensionVerifyRetry(ext) {
                        DesktopExtensionBridge.getPlaylist(extDir, settings, ref.rawId)
                    }.getOrThrow()
                    playlist.toDesktopCollection(ext, ref.rawId)
                }
                ExtensionBrowseKind.ARTIST -> error("Artists open via artist page")
            }
        }
    }

    suspend fun loadArtistPage(
        ref: ExtensionBrowseRef,
        installRoot: File = DesktopExtensionBridge.defaultInstallRoot(),
    ): Result<ArtistPage> = withContext(Dispatchers.IO) {
        runCatching {
            require(ref.kind == ExtensionBrowseKind.ARTIST) { "Expected artist reference" }
            val ext = installedExtension(ref.extId, installRoot)
                ?: error("Extension '${ref.extId}' is not installed")
            val settings = DesktopPersistence().extensionSettingsJson(ext.id)
            val artist = withExtensionVerifyRetry(ext) {
                DesktopExtensionBridge.getArtist(File(ext.installPath), settings, ref.rawId)
            }.getOrThrow()
            artist.toArtistPage(ext)
        }
    }

    suspend fun tryHandleUrl(
        rawUrl: String,
        installRoot: File = DesktopExtensionBridge.defaultInstallRoot(),
    ): ExtensionUrlOutcome? = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val isHttpUrl = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        if (!isHttpUrl && !trimmed.contains(':')) {
            return@withContext null
        }
        val host = if (isHttpUrl) {
            runCatching { URI.create(trimmed).host.orEmpty().lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        } else {
            ""
        }
        if ((isHttpUrl && host.isBlank()) || !DesktopExtensionBridge.available) return@withContext null
        val matchingExts = enabledExtensions(installRoot).filter { ext ->
            ext.urlHandlerPatterns.any { pat -> matchesUrlPattern(host, trimmed, pat) }
        }
        for (ext in matchingExts) {
            val settings = DesktopPersistence().extensionSettingsJson(ext.id)
            val res = withExtensionVerifyRetry(ext) {
                DesktopExtensionBridge.handleUrl(File(ext.installPath), settings, trimmed)
            }.getOrNull() ?: continue
            if (!res.success && res.track == null && res.album == null && res.artist == null && res.playlist == null) {
                continue
            }
            res.album?.let { alb ->
                val rawAlbumId = alb.id.ifBlank { trimmed }
                return@withContext ExtensionUrlOutcome.Collection(ext, alb.toDesktopCollection(ext, rawAlbumId))
            }
            res.playlist?.let { pl ->
                val rawPlaylistId = pl.id.ifBlank { trimmed }
                return@withContext ExtensionUrlOutcome.Collection(ext, pl.toDesktopCollection(ext, rawPlaylistId))
            }
            res.artist?.let { art ->
                val rawArtistId = art.id.ifBlank { trimmed }
                return@withContext ExtensionUrlOutcome.Artist(
                    ext = ext,
                    browseId = browseId(ext.id, ExtensionBrowseKind.ARTIST, rawArtistId),
                    name = art.name,
                    page = art.toArtistPage(ext),
                )
            }
            res.track?.let { tr ->
                return@withContext ExtensionUrlOutcome.Track(ext, tr.toSong(ext.id))
            }
        }
        null
    }

    suspend fun fetchLyrics(
        ext: DesktopInstalledExtension,
        song: Song,
        durationMs: Long,
    ): List<LyricLine>? = withContext(Dispatchers.IO) {
        if (!DesktopExtensionBridge.available || song.title.isBlank()) return@withContext null
        val settings = DesktopPersistence().extensionSettingsJson(ext.id)
        val isrc = cachedTrackMeta(song.videoId)?.isrc.orEmpty()
        val res = DesktopExtensionBridge.fetchLyrics(
            extDir = File(ext.installPath),
            settingsJson = settings,
            trackName = song.title,
            artistName = song.artist.takeUnless { it.equals("Unknown Artist", ignoreCase = true) }.orEmpty(),
            albumName = song.albumName.orEmpty(),
            durationSec = (durationMs / 1000L).coerceAtLeast(0L),
            isrc = isrc,
        ).getOrNull() ?: return@withContext null

        val syncedLines = res.lines.filter { it.startTimeMs in 0 until 999_000_000L && it.words.isNotBlank() }
        if (syncedLines.isNotEmpty() && !res.syncType.equals("UNSYNCED", ignoreCase = true)) {
            val lrc = buildString {
                for (line in syncedLines) {
                    val totalCs = (line.startTimeMs / 10L).coerceAtLeast(0L)
                    val mm = (totalCs / 6000L)
                    val ss = (totalCs % 6000L) / 100L
                    val cc = totalCs % 100L
                    append("[%02d:%02d.%02d]%s\n".format(Locale.US, mm, ss, cc, line.words))
                }
            }
            val parsed = LrcLib.parseLrc(lrc).takeIf { lines -> lines.any { it.text.isNotBlank() } }
            if (parsed != null) return@withContext parsed.withBackgroundVocals()
        }
        val plain = res.plainLyrics.ifBlank {
            res.lines.map { it.words.trim() }.filter(String::isNotBlank).joinToString("\n")
        }
        if (plain.isNotBlank()) {
            return@withContext plain.lines()
                .filter(String::isNotBlank)
                .map { LyricLine(timeMs = 0L, text = it.trim()) }
        }
        null
    }

    private fun matchesUrlPattern(host: String, fullUrl: String, pattern: String): Boolean {
        val clean = pattern.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return false
        return when {
            clean.endsWith(":") -> fullUrl.lowercase(Locale.ROOT).startsWith(clean)
            clean.startsWith("*.") -> {
                val suffix = clean.removePrefix("*.")
                host == suffix || host.endsWith(".$suffix")
            }
            clean.contains("/") -> fullUrl.lowercase(Locale.ROOT).contains(clean)
            else -> host.isNotEmpty() && (host == clean || host.endsWith(".$clean"))
        }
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
        val extDir = File(ext.installPath)
        if (ext.hasSignedSession) {
            val authed = DesktopExtensionBridge.sessionStatus(extDir).getOrNull()?.authenticated == true
            if (!authed) {
                DesktopTrackLog.log("${ext.displayName} requires browser verification before searching")
                return@withContext SearchOutcome(emptyList(), verifyRequired = true)
            }
        }
        val settings = DesktopPersistence().extensionSettingsJson(ext.id)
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

    suspend fun matchesForDownload(ext: DesktopInstalledExtension, song: Song): List<Song> {
        val outcome = searchMatches(ext, song)
        if (outcome.verifyRequired) {
            throw DesktopVerificationRequiredException(
                extId = ext.id,
                extName = ext.displayName,
                message = "${ext.displayName} requires verification before downloading",
            )
        }
        return outcome.matches
    }

    suspend fun probeDownload(ext: DesktopInstalledExtension, song: Song): ExtensionDownloadProbe = withContext(Dispatchers.IO) {
        val extDir = File(ext.installPath)
        val authed = if (ext.hasSignedSession && DesktopExtensionBridge.available) {
            DesktopExtensionBridge.sessionStatus(extDir).getOrNull()?.authenticated == true
        } else {
            true
        }
        if (ext.hasSignedSession && !authed) {
            return@withContext ExtensionDownloadProbe(
                matchedSong = null,
                needsVerification = true,
                errorDetail = "Verification required",
            )
        }
        val outcome = searchMatches(ext, song)
        val settings = DesktopPersistence().extensionSettingsJson(ext.id)
        val workDir = File(DesktopExtensionBridge.defaultWorkRoot(), ext.id)
        var verifiedBest: Song? = null
        var availError: String? = null
        var needsVerify = outcome.verifyRequired
        for (candidate in outcome.matches.take(2)) {
            val tid = parseTrack(candidate.videoId)?.trackId.orEmpty()
            val cached = trackMetadataCache[candidate.videoId]
            val req = DesktopExtensionResolveRequest(
                id = tid,
                isrc = cached?.isrc.orEmpty(),
                name = candidate.title.ifBlank { song.title },
                artists = candidate.artist.ifBlank { song.artist },
                durationMs = parseDurationMs(candidate.durationText ?: song.durationText),
                albumName = candidate.albumName ?: song.albumName.orEmpty(),
                albumArtist = cached?.albumArtist.orEmpty(),
                allowFallback = true,
            )
            val avail = DesktopExtensionBridge.checkAvailability(
                extDir = extDir,
                settingsJson = settings,
                workDir = workDir,
                trackId = tid,
                quality = mapQuality(DesktopPersistence().string("download_quality", "AUTO"), ext),
                request = req,
            )
            val errMsg = avail.exceptionOrNull()?.message.orEmpty()
            if (isVerificationError(errMsg)) {
                needsVerify = true
                availError = "Verification required"
                break
            }
            val result = avail.getOrNull()
            if (result != null && result.available) {
                verifiedBest = candidate
                break
            } else if (result != null && result.reason.isNotBlank()) {
                availError = result.reason
            }
        }
        val best = verifiedBest
        val errorDetail = when {
            needsVerify -> "Verification required"
            best == null -> availError ?: outcome.lastFailure?.message
            else -> null
        }
        ExtensionDownloadProbe(
            matchedSong = best,
            needsVerification = needsVerify,
            errorDetail = errorDetail,
        )
    }

    internal fun isVerificationError(message: String): Boolean =
        message.contains("VERIFY_REQUIRED", ignoreCase = true) ||
            message.contains("verification_required", ignoreCase = true) ||
            message.contains("SESSION_INVALID", ignoreCase = true) ||
            message.contains("SESSION_EXPIRED", ignoreCase = true) ||
            message.contains("requires verification", ignoreCase = true) ||
            message.contains("requires browser verification", ignoreCase = true)

    suspend fun stream(
        ext: DesktopInstalledExtension,
        song: Song,
        qualityOverride: String? = null,
        preferStream: Boolean = true,
        interactiveVerify: Boolean = false,
        allowFallback: Boolean = true,
        onProgress: ((downloaded: Long, total: Long?) -> Unit)? = null,
    ): Result<DesktopStream?> = withContext(Dispatchers.IO) {
        if (!DesktopExtensionBridge.available) return@withContext Result.success(null)
        val persistence = DesktopPersistence()
        val settings = persistence.extensionSettingsJson(ext.id)
        val quality = mapQuality(qualityOverride ?: persistence.audioQuality().name, ext)
        val ref = parseTrack(song.videoId)
        val trackId = ref?.takeIf { it.extId == ext.id }?.trackId.orEmpty()
        val durationMs = parseDurationMs(song.durationText)
        val cachedMeta = trackMetadataCache[song.videoId]
        val request = DesktopExtensionResolveRequest(
            id = trackId,
            isrc = cachedMeta?.isrc.orEmpty(),
            name = song.title,
            artists = song.artist,
            durationMs = durationMs,
            albumName = song.albumName.orEmpty(),
            albumArtist = cachedMeta?.albumArtist.orEmpty(),
            allowFallback = allowFallback,
        )
        val extDir = File(ext.installPath)
        val workDir = File(DesktopExtensionBridge.defaultWorkRoot(), ext.id)
        if (ext.hasSignedSession) {
            val preAuthed = DesktopExtensionBridge.sessionStatus(extDir).getOrNull()?.authenticated == true
            if (!preAuthed) {
                if (!interactiveVerify || !DesktopExtensionAuth.shouldAutoPrompt(ext.id)) {
                    DesktopTrackLog.log("${ext.displayName}: verification required before downloading")
                    return@withContext Result.failure(
                        DesktopVerificationRequiredException(
                            extId = ext.id,
                            extName = ext.displayName,
                            message = "${ext.displayName} requires verification before downloading",
                        ),
                    )
                }
                val authRes = DesktopExtensionAuth.verifyInBrowser(extId = ext.id, extDir = extDir)
                val postAuthed = DesktopExtensionBridge.sessionStatus(extDir).getOrNull()?.authenticated == true
                if (authRes.isFailure || !postAuthed) {
                    val cause = authRes.exceptionOrNull()
                    return@withContext Result.failure(
                        DesktopVerificationRequiredException(
                            extId = ext.id,
                            extName = ext.displayName,
                            message = cause?.message ?: "Verification failed for ${ext.displayName}",
                        ),
                    )
                }
            }
        }
        val bridgeProgress: ((Long, Long) -> Unit)? = onProgress?.let { cb ->
            { done, total -> cb(done, total.takeIf { it > 0L }) }
        }
        var attempt = DesktopExtensionBridge.resolveAudio(
            extDir = extDir,
            settingsJson = settings,
            workDir = workDir,
            trackId = trackId,
            quality = quality,
            request = request,
            preferStream = preferStream,
            onProgress = bridgeProgress,
        )
        val pendingVerify = attempt.getOrNull()?.takeIf { it.mode == "verification_required" }
        val failedMsg = attempt.exceptionOrNull()?.message.orEmpty()
        if (pendingVerify != null || isVerificationError(failedMsg)) {
            if (interactiveVerify && DesktopExtensionAuth.shouldAutoPrompt(ext.id)) {
                val authRes = DesktopExtensionAuth.verifyInBrowser(
                    extId = ext.id,
                    extDir = extDir,
                    explicitAuthUrl = pendingVerify?.verificationUrl?.takeIf(String::isNotBlank),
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
                        onProgress = bridgeProgress,
                    )
                    val secondVerify = attempt.getOrNull()?.takeIf { it.mode == "verification_required" }
                    val secondMsg = attempt.exceptionOrNull()?.message.orEmpty()
                    if (secondVerify != null || isVerificationError(secondMsg)) {
                        return@withContext Result.failure(
                            DesktopVerificationRequiredException(
                                extId = ext.id,
                                extName = ext.displayName,
                                authUrl = secondVerify?.verificationUrl.orEmpty(),
                                message = "${ext.displayName} session still requires verification",
                            ),
                        )
                    }
                } else {
                    val cause = authRes.exceptionOrNull()
                    return@withContext Result.failure(
                        DesktopVerificationRequiredException(
                            extId = ext.id,
                            extName = ext.displayName,
                            authUrl = pendingVerify?.verificationUrl.orEmpty(),
                            message = cause?.message ?: "Verification failed for ${ext.displayName}",
                        ),
                    )
                }
            } else {
                DesktopTrackLog.log(
                    "${ext.displayName} needs browser verification — verify in Settings -> Sources and extensions",
                )
                return@withContext Result.failure(
                    DesktopVerificationRequiredException(
                        extId = ext.id,
                        extName = ext.displayName,
                        authUrl = pendingVerify?.verificationUrl.orEmpty(),
                        message = "${ext.displayName} requires browser verification",
                    ),
                )
            }
        }
        attempt.mapCatching { resolved ->
            val targetUrl = when (resolved.mode) {
                "stream_url" -> resolved.streamUrl.takeIf(String::isNotBlank)
                "local_file" -> resolved.filePath.takeIf(String::isNotBlank)?.let { File(it).toURI().toString() }
                "verification_required" -> throw DesktopVerificationRequiredException(
                    extId = ext.id,
                    extName = ext.displayName,
                    authUrl = resolved.verificationUrl,
                    message = "${ext.displayName} requires browser verification",
                )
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
                .ifBlank {
                    when (extClean) {
                        "mp3" -> "mp3"
                        "opus" -> "opus"
                        "ogg" -> "vorbis"
                        "aac" -> "aac"
                        "wav" -> "pcm_s16le"
                        "m4a", "mp4" -> if (quality.equals("HIGH", ignoreCase = true) || quality.equals("LOW", ignoreCase = true)) "aac" else "flac"
                        else -> "flac"
                    }
                }
            val resolvedContainer = when (extClean) {
                "m4a", "mp4" -> "M4A"
                "mp3" -> "MP3"
                "opus" -> "OPUS"
                "ogg" -> "OGG"
                "aac" -> "AAC"
                "wav" -> "WAV"
                else -> when {
                    resolvedCodec == "opus" -> "OPUS"
                    resolvedCodec == "vorbis" -> "OGG"
                    resolvedCodec == "mp3" -> "MP3"
                    resolvedCodec in setOf("aac", "alac", "eac3", "ac3", "ac4") -> "M4A"
                    else -> "FLAC"
                }
            }
            val format = DesktopStreamFormat(
                codec = resolvedCodec,
                sampleRateHz = sampleRateHz,
                bitDepth = bitDepth,
                container = resolvedContainer,
            )
            val streamMeta = DesktopStreamMetadata(
                title = resolved.title.takeIf(String::isNotBlank) ?: song.title.takeIf(String::isNotBlank),
                artist = resolved.artist.takeIf(String::isNotBlank)
                    ?: song.artist.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) },
                album = resolved.album.takeIf(String::isNotBlank) ?: song.albumName?.takeIf(String::isNotBlank),
                albumArtist = resolved.albumArtist.takeIf(String::isNotBlank)
                    ?: cachedMeta?.albumArtist?.takeIf(String::isNotBlank),
                trackNumber = resolved.trackNumber.takeIf { it > 0 } ?: song.trackNumber,
                totalTracks = resolved.totalTracks.takeIf { it > 0 } ?: cachedMeta?.totalTracks?.takeIf { it > 0 },
                discNumber = resolved.discNumber.takeIf { it > 0 } ?: cachedMeta?.discNumber?.takeIf { it > 0 },
                totalDiscs = resolved.totalDiscs.takeIf { it > 0 } ?: cachedMeta?.totalDiscs?.takeIf { it > 0 },
                releaseDate = resolved.releaseDate.takeIf(String::isNotBlank)
                    ?: cachedMeta?.releaseDate?.takeIf(String::isNotBlank),
                genre = resolved.genre.takeIf(String::isNotBlank) ?: cachedMeta?.genre?.takeIf(String::isNotBlank),
                composer = resolved.composer.takeIf(String::isNotBlank) ?: cachedMeta?.composer?.takeIf(String::isNotBlank),
                comment = resolved.comment.takeIf(String::isNotBlank) ?: cachedMeta?.comment?.takeIf(String::isNotBlank),
                albumType = resolved.albumType.takeIf(String::isNotBlank) ?: cachedMeta?.albumType?.takeIf(String::isNotBlank),
                label = resolved.label.takeIf(String::isNotBlank) ?: cachedMeta?.label?.takeIf(String::isNotBlank),
                copyright = resolved.copyright.takeIf(String::isNotBlank) ?: cachedMeta?.copyright?.takeIf(String::isNotBlank),
                isrc = resolved.isrc.takeIf(String::isNotBlank) ?: cachedMeta?.isrc?.takeIf(String::isNotBlank),
                upc = resolved.upc.takeIf(String::isNotBlank) ?: cachedMeta?.upc?.takeIf(String::isNotBlank),
                externalUrl = resolved.externalUrls.takeIf(String::isNotBlank)
                    ?: cachedMeta?.externalUrl?.takeIf(String::isNotBlank),
                providerId = resolved.providerId.takeIf(String::isNotBlank)
                    ?: cachedMeta?.providerId?.takeIf(String::isNotBlank)
                    ?: ext.id,
                providerTrackId = resolved.trackId.takeIf(String::isNotBlank)
                    ?: cachedMeta?.providerTrackId?.takeIf(String::isNotBlank)
                    ?: trackId.takeIf(String::isNotBlank),
                coverUrl = resolved.coverUrl.takeIf(String::isNotBlank) ?: song.thumbnailUrl?.takeIf(String::isNotBlank),
            )
            val cacheKey = trackKey(ext.id, resolved.trackId.ifBlank { trackId })
            if (resolved.trackId.isNotBlank() || trackId.isNotBlank()) {
                val prev = trackMetadataCache[cacheKey]
                trackMetadataCache[cacheKey] = CachedTrackMeta(
                    albumArtist = streamMeta.albumArtist.orEmpty(),
                    totalTracks = streamMeta.totalTracks ?: prev?.totalTracks ?: 0,
                    discNumber = streamMeta.discNumber ?: prev?.discNumber ?: 0,
                    totalDiscs = streamMeta.totalDiscs ?: prev?.totalDiscs ?: 0,
                    releaseDate = streamMeta.releaseDate.orEmpty(),
                    genre = streamMeta.genre.orEmpty(),
                    composer = streamMeta.composer.orEmpty(),
                    comment = streamMeta.comment.orEmpty(),
                    albumType = streamMeta.albumType.orEmpty(),
                    label = streamMeta.label.orEmpty(),
                    copyright = streamMeta.copyright.orEmpty(),
                    isrc = streamMeta.isrc.orEmpty(),
                    upc = streamMeta.upc.orEmpty(),
                    externalUrl = streamMeta.externalUrl.orEmpty(),
                    providerId = streamMeta.providerId.orEmpty(),
                    providerTrackId = streamMeta.providerTrackId.orEmpty(),
                    qualityLabel = prev?.qualityLabel.orEmpty(),
                    maxBitDepth = bitDepth?.takeIf { it > 0 } ?: prev?.maxBitDepth ?: 0,
                    maxSamplingRate = sampleRateHz?.takeIf { it > 0 }?.let { it / 1000.0 } ?: prev?.maxSamplingRate ?: 0.0,
                    hires = prev?.hires ?: (((bitDepth ?: 0) > 16) || (sampleRateHz ?: 0) > 48_000),
                    audioModes = prev?.audioModes.orEmpty(),
                    hasAtmos = prev?.hasAtmos ?: false,
                )
            }
            DesktopStream(
                url = targetUrl,
                format = format,
                headers = resolved.headers,
                sourceId = sourceId(ext.id),
                durationSec = (resolved.durationMs / 1000L).toInt().takeIf { it > 0 },
                metadata = streamMeta,
            )
        }
    }

    internal fun mapQuality(raw: String, ext: DesktopInstalledExtension? = null): String {
        val trimmed = raw.trim()
        val isAppleMusic = ext?.id.equals("apple-music", ignoreCase = true)
        if (ext != null && ext.qualityOptions.isNotEmpty()) {
            ext.qualityOptions.firstOrNull { it.id.equals(trimmed, ignoreCase = true) }?.let {
                return it.id
            }
        }
        if (isAppleMusic) {
            return when (trimmed.uppercase(Locale.ROOT)) {
                "DOLBY_ATMOS", "DOLBY_DIGITAL", "ALAC_LOSSLESS", "AAC_256" -> trimmed.uppercase(Locale.ROOT)
                else -> "AAC_256"
            }
        }
        return when (trimmed.uppercase(Locale.ROOT)) {
            "AUTO" -> "LOSSLESS"
            "HI_RES_LOSSLESS" -> "HI_RES_LOSSLESS"
            "HI_RES" -> "HI_RES"
            "LOSSLESS" -> "LOSSLESS"
            "HIGH" -> "HIGH"
            "STANDARD", "MEDIUM", "LOW" -> "LOW"
            "" -> "LOSSLESS"
            else -> trimmed
        }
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
        val isHiRes = hires ||
            maxBitDepth > 16 ||
            maxSamplingRate > 48.0 ||
            qualityLabel.contains("24-bit", ignoreCase = true) ||
            qualityLabel.contains("HI_RES", ignoreCase = true)
        val isLossyLabel = qualityLabel.equals("LOSSY", ignoreCase = true) ||
            qualityLabel.equals("AAC", ignoreCase = true) ||
            qualityLabel.equals("MP3", ignoreCase = true)
        val qualityTier = when {
            isHiRes -> DesktopModuleSource.LOSSLESS
            isLossyLabel -> "HIGH"
            else -> DesktopModuleSource.LOSSLESS
        }
        val key = trackKey(extId, id)
        if (trackMetadataCache.size >= 512) {
            trackMetadataCache.clear()
        }
        trackMetadataCache[key] = CachedTrackMeta(
            albumArtist = albumArtist,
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
            externalUrl = externalUrls,
            providerId = providerId.ifBlank { extId },
            providerTrackId = id,
            qualityLabel = qualityLabel,
            maxBitDepth = maxBitDepth,
            maxSamplingRate = maxSamplingRate,
            hires = isHiRes,
            audioModes = audioModes,
            hasAtmos = hasAtmos,
        )
        return Song(
            videoId = key,
            title = name,
            artist = artists.ifBlank { "Unknown Artist" },
            albumName = albumName.ifBlank { null },
            thumbnailUrl = coverUrl.ifBlank { null },
            durationText = sec.takeIf { it > 0 }?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" },
            trackNumber = trackNumber.takeIf { it > 0 },
            sourceQuality = qualityTier,
            sourceHiRes = isHiRes,
        )
    }

    private fun DesktopExtensionTrack.toSearchResult(extId: String): SearchResult.Track =
        SearchResult.Track(toSong(extId))

    private fun DesktopExtensionCatalogItem.toSearchResult(ext: DesktopInstalledExtension): SearchResult? =
        when (itemType.lowercase(Locale.ROOT)) {
            "album" -> SearchResult.Browse(
                BrowseItem(
                    browseId = browseId(ext.id, ExtensionBrowseKind.ALBUM, id),
                    title = name,
                    subtitle = listOfNotNull(
                        artists.takeIf(String::isNotBlank),
                        albumType.takeIf(String::isNotBlank)?.replaceFirstChar { it.uppercase(Locale.ROOT) },
                        releaseDate.take(4).takeIf(String::isNotBlank),
                    ).joinToString(" · ").ifBlank { ext.displayName },
                    thumbnailUrl = coverUrl.ifBlank { null },
                    type = BrowseType.ALBUM,
                ),
            )
            "artist" -> SearchResult.Browse(
                BrowseItem(
                    browseId = browseId(ext.id, ExtensionBrowseKind.ARTIST, id),
                    title = name,
                    subtitle = ext.displayName,
                    thumbnailUrl = coverUrl.ifBlank { null },
                    type = BrowseType.ARTIST,
                ),
            )
            "playlist" -> SearchResult.Browse(
                BrowseItem(
                    browseId = browseId(ext.id, ExtensionBrowseKind.PLAYLIST, id),
                    title = name,
                    subtitle = owner.ifBlank { artists }.ifBlank { ext.displayName },
                    thumbnailUrl = coverUrl.ifBlank { null },
                    type = BrowseType.PLAYLIST,
                ),
            )
            else -> {
                val t = track ?: DesktopExtensionTrack(
                    id = id,
                    name = name,
                    artists = artists,
                    albumName = albumName,
                    durationMs = durationMs,
                    coverUrl = coverUrl,
                    releaseDate = releaseDate,
                )
                SearchResult.Track(t.toSong(ext.id))
            }
        }

    private fun DesktopExtensionCatalogItem.toShelfItem(ext: DesktopInstalledExtension): ShelfItem? {
        if (id.isBlank() || name.isBlank()) return null
        return when (itemType.lowercase(Locale.ROOT)) {
            "album" -> ShelfItem(
                title = name,
                subtitle = artists.ifBlank { ext.displayName },
                thumbnailUrl = featuredCoverUrl.ifBlank { coverUrl }.ifBlank { null },
                videoId = null,
                browseId = browseId(ext.id, ExtensionBrowseKind.ALBUM, id),
            )
            "artist" -> ShelfItem(
                title = name,
                subtitle = ext.displayName,
                thumbnailUrl = featuredCoverUrl.ifBlank { coverUrl }.ifBlank { null },
                videoId = null,
                browseId = browseId(ext.id, ExtensionBrowseKind.ARTIST, id),
            )
            "playlist" -> ShelfItem(
                title = name,
                subtitle = owner.ifBlank { artists }.ifBlank { ext.displayName },
                thumbnailUrl = featuredCoverUrl.ifBlank { coverUrl }.ifBlank { null },
                videoId = null,
                browseId = browseId(ext.id, ExtensionBrowseKind.PLAYLIST, id),
            )
            else -> {
                val trackObj = track ?: DesktopExtensionTrack(
                    id = id,
                    name = name,
                    artists = artists,
                    albumName = albumName,
                    durationMs = durationMs,
                    coverUrl = coverUrl,
                    releaseDate = releaseDate,
                )
                val song = trackObj.toSong(ext.id)
                ShelfItem(
                    title = song.title,
                    subtitle = song.artist,
                    thumbnailUrl = song.thumbnailUrl,
                    videoId = song.videoId,
                    browseId = albumId.takeIf(String::isNotBlank)?.let {
                        browseId(ext.id, ExtensionBrowseKind.ALBUM, it)
                    },
                )
            }
        }
    }

    private fun DesktopExtensionAlbumDetail.toDesktopCollection(
        ext: DesktopInstalledExtension,
        fallbackId: String,
    ): DesktopCollection {
        val rawAlbumId = id.ifBlank { fallbackId }
        val songs = tracks.map { track ->
            track.copy(
                albumName = track.albumName.ifBlank { name },
                albumArtist = track.albumArtist.ifBlank { artists },
                coverUrl = track.coverUrl.ifBlank { coverUrl },
                releaseDate = track.releaseDate.ifBlank { releaseDate },
                totalTracks = track.totalTracks.takeIf { it > 0 } ?: totalTracks,
                albumType = track.albumType.ifBlank { albumType },
                label = track.label.ifBlank { label },
                copyright = track.copyright.ifBlank { copyright },
                genre = track.genre.ifBlank { genre },
                externalUrls = track.externalUrls.ifBlank { externalUrls },
                providerId = track.providerId.ifBlank { providerId.ifBlank { ext.id } },
            ).toSong(ext.id)
        }
        val sub = listOfNotNull(
            artists.takeIf(String::isNotBlank),
            releaseDate.take(4).takeIf(String::isNotBlank),
            totalTracks.takeIf { it > 0 }?.let { "$it songs" } ?: songs.size.takeIf { it > 0 }?.let { "$it songs" },
        ).joinToString(" · ").ifBlank { ext.displayName }
        return DesktopCollection(
            browseId = browseId(ext.id, ExtensionBrowseKind.ALBUM, rawAlbumId),
            title = name.ifBlank { "Album" },
            subtitle = sub,
            thumbnailUrl = coverUrl.ifBlank { null },
            type = BrowseType.ALBUM,
            songs = songs,
        )
    }

    private fun DesktopExtensionPlaylistDetail.toDesktopCollection(
        ext: DesktopInstalledExtension,
        fallbackId: String,
    ): DesktopCollection {
        val rawPlaylistId = id.ifBlank { fallbackId }
        val songs = tracks.map { it.toSong(ext.id) }
        val sub = listOfNotNull(
            owner.takeIf(String::isNotBlank),
            totalTracks.takeIf { it > 0 }?.let { "$it songs" } ?: songs.size.takeIf { it > 0 }?.let { "$it songs" },
        ).joinToString(" · ").ifBlank { ext.displayName }
        return DesktopCollection(
            browseId = browseId(ext.id, ExtensionBrowseKind.PLAYLIST, rawPlaylistId),
            title = name.ifBlank { "Playlist" },
            subtitle = sub,
            thumbnailUrl = coverUrl.ifBlank { null },
            type = BrowseType.PLAYLIST,
            songs = songs,
        )
    }

    private fun DesktopExtensionArtistDetail.toArtistPage(ext: DesktopInstalledExtension): ArtistPage {
        val songs = topTracks.map { it.toSong(ext.id) }
        val albumShelfItems = albums.mapNotNull { album ->
            val albumId = album.id.takeIf(String::isNotBlank) ?: return@mapNotNull null
            ShelfItem(
                title = album.name,
                subtitle = listOfNotNull(
                    album.albumType.takeIf(String::isNotBlank)?.replaceFirstChar { it.uppercase(Locale.ROOT) },
                    album.releaseDate.take(4).takeIf(String::isNotBlank),
                ).joinToString(" · ").ifBlank { ext.displayName },
                thumbnailUrl = album.coverUrl.ifBlank { null },
                videoId = null,
                browseId = browseId(ext.id, ExtensionBrowseKind.ALBUM, albumId),
            )
        }
        val sections = if (albumShelfItems.isNotEmpty()) {
            listOf(HomeShelf(title = "Albums & Releases", items = albumShelfItems, layout = ShelfLayout.CARDS))
        } else {
            emptyList()
        }
        return ArtistPage(
            songs = songs,
            moreSongsBrowseId = null,
            sections = sections,
            thumbnailUrl = headerImage.ifBlank { imageUrl }.ifBlank { null },
            name = name.takeIf(String::isNotBlank),
            description = null,
        )
    }
}
