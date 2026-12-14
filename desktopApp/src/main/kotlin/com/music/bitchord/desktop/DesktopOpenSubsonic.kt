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
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.URLBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

internal enum class OpenSubsonicBrowseKind(val wireName: String) {
    ALBUM("album"),
    ARTIST("artist"),
    PLAYLIST("playlist"),
}

internal data class OpenSubsonicTrackRef(
    val sourceId: String,
    val songId: String,
)

internal data class OpenSubsonicBrowseRef(
    val sourceId: String,
    val kind: OpenSubsonicBrowseKind,
    val rawId: String,
)

internal data class OpenSubsonicServerInfo(
    val serverName: String,
    val serverVersion: String,
    val openSubsonic: Boolean,
    val extensions: Set<String>,
    val downloadAllowed: Boolean,
    val summary: String,
)

internal data class OpenSubsonicSongMeta(
    val id: String,
    val title: String,
    val artist: String,
    val album: String?,
    val artistId: String?,
    val albumId: String?,
    val coverArt: String?,
    val durationSec: Int?,
    val track: Int?,
    val discNumber: Int?,
    val year: Int?,
    val genre: String?,
    val suffix: String?,
    val contentType: String?,
    val bitRate: Int?,
    val samplingRate: Int?,
    val bitDepth: Int?,
    val channelCount: Int?,
    val sizeBytes: Long?,
)

internal data class OpenSubsonicMusicFolder(
    val id: String,
    val name: String,
)

internal data class OpenSubsonicServerLibrary(
    val config: DesktopSourceConfig,
    val serverLabel: String,
    val musicFolders: List<OpenSubsonicMusicFolder> = emptyList(),
    val albums: List<BrowseItem> = emptyList(),
    val artists: List<BrowseItem> = emptyList(),
    val playlists: List<BrowseItem> = emptyList(),
    val songs: List<Song> = emptyList(),
    val hasMoreSongs: Boolean = false,
    val starredAlbums: List<BrowseItem> = emptyList(),
    val starredArtists: List<BrowseItem> = emptyList(),
    val starredSongs: List<Song> = emptyList(),
)

internal class DesktopOpenSubsonicException(
    val code: Int?,
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/**
 * Native OpenSubsonic / Subsonic REST API (`1.16.1`) client and source integration.
 *
 * Supports Navidrome, Gonic, Airsonic-Advanced, Ampache, and compliant OpenSubsonic servers
 * with salted MD5 token auth, optional legacy enc:password auth, or OpenSubsonic `apiKey`,
 * plus full search, album/artist/playlist browsing, Home shelves, synced lyrics, and
 * bit-exact (`format=raw`) or transcoded (`maxBitRate`) streaming & downloads.
 */
internal object DesktopOpenSubsonic {

    private const val API_VERSION = "1.16.1"
    private const val CLIENT_NAME = "BitChordDesktop"
    private const val REQUEST_TIMEOUT_MS = 20_000L
    private const val HOME_SHELF_TIMEOUT_MS = 10_000L
    private const val COVER_ART_SIZE = 512
    private const val TRACK_PREFIX = "subsonic:"
    private const val SALT_ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private val random = SecureRandom()

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
    }

    private val http = HttpClient(CIO) {
        install(HttpTimeout) { requestTimeoutMillis = REQUEST_TIMEOUT_MS }
    }

    private val trackCache = ConcurrentHashMap<String, OpenSubsonicSongMeta>()
    private val serverExtensions = ConcurrentHashMap<String, Set<String>>()

    fun trackId(sourceId: String, rawSongId: String): String =
        "$TRACK_PREFIX${sourceId.replace(':', '_')}:track:$rawSongId"

    fun parseTrack(videoId: String): OpenSubsonicTrackRef? {
        if (!videoId.startsWith(TRACK_PREFIX)) return null
        val parts = videoId.removePrefix(TRACK_PREFIX).split(':', limit = 3)
        if (parts.size != 3 || parts[1] != "track") return null
        val sourceId = parts[0].takeIf { it.isNotBlank() } ?: return null
        val songId = parts[2].takeIf { it.isNotBlank() } ?: return null
        return OpenSubsonicTrackRef(sourceId = sourceId, songId = songId)
    }

    fun browseId(sourceId: String, kind: OpenSubsonicBrowseKind, rawId: String): String =
        "$TRACK_PREFIX${sourceId.replace(':', '_')}:${kind.wireName}:$rawId"

    fun parseBrowseId(browseId: String): OpenSubsonicBrowseRef? {
        if (!browseId.startsWith(TRACK_PREFIX)) return null
        val parts = browseId.removePrefix(TRACK_PREFIX).split(':', limit = 3)
        if (parts.size != 3) return null
        val sourceId = parts[0].takeIf { it.isNotBlank() } ?: return null
        val kind = OpenSubsonicBrowseKind.entries.firstOrNull { it.wireName == parts[1] } ?: return null
        val rawId = parts[2].takeIf { it.isNotBlank() } ?: return null
        return OpenSubsonicBrowseRef(sourceId = sourceId, kind = kind, rawId = rawId)
    }

    fun normalizeBaseUrl(raw: String): String {
        var cleaned = raw.trim().trimEnd('/')
        if (cleaned.isBlank()) return ""
        if (!cleaned.contains("://")) cleaned = "https://$cleaned"
        cleaned = cleaned.substringBefore('?').substringBefore('#').trimEnd('/')
        // Users sometimes paste .../rest or .../rest/ping.view directly.
        val restView = Regex("""/rest(?:/[^/]+\.view)?$""", RegexOption.IGNORE_CASE)
        cleaned = cleaned.replace(restView, "")
        return cleaned.trimEnd('/')
    }

    internal fun authParams(config: DesktopSourceConfig, saltOverride: String? = null): List<Pair<String, String>> {
        val base = buildList {
            if (config.username.isNotBlank()) {
                val user = config.username.trim()
                add("u" to user)
                if (config.useLegacyAuth) {
                    val hex = config.password.toByteArray(Charsets.UTF_8)
                        .joinToString("") { "%02x".format(it) }
                    add("p" to "enc:$hex")
                } else {
                    val salt = saltOverride ?: generateSalt()
                    val token = md5Hex("${config.password}$salt")
                    add("t" to token)
                    add("s" to salt)
                }
            } else if (config.password.isNotBlank()) {
                add("apiKey" to config.password.trim())
            }
            add("v" to API_VERSION)
            add("c" to CLIENT_NAME)
            add("f" to "json")
        }
        return base
    }

    internal fun endpointUrl(
        config: DesktopSourceConfig,
        endpoint: String,
        params: List<Pair<String, String>> = emptyList(),
        saltOverride: String? = null,
    ): String {
        val base = normalizeBaseUrl(config.baseUrl)
        val cleanEndpoint = endpoint.trim().trimStart('/').removeSuffix(".view")
        val builder = URLBuilder("$base/rest/$cleanEndpoint.view")
        authParams(config, saltOverride).forEach { (k, v) -> builder.parameters.append(k, v) }
        params.forEach { (k, v) -> builder.parameters.append(k, v) }
        return builder.buildString()
    }

    internal fun coverArtUrl(config: DesktopSourceConfig, coverArtId: String?): String? {
        val id = coverArtId?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return endpointUrl(config, "getCoverArt", listOf("id" to id, "size" to COVER_ART_SIZE.toString()))
    }

    internal fun streamUrl(
        config: DesktopSourceConfig,
        songId: String,
        quality: String?,
        sourceFormat: DesktopStreamFormat,
    ): Pair<String, DesktopStreamFormat> {
        val upperQuality = quality?.trim()?.uppercase().orEmpty()
        val maxBitRate = when (upperQuality) {
            "HIGH" -> 320
            "MEDIUM" -> 192
            "LOW" -> 96
            else -> null
        }
        val params = buildList {
            add("id" to songId)
            if (maxBitRate == null) {
                // `format=raw` asks compliant OpenSubsonic/Subsonic servers for the untouched file.
                add("format" to "raw")
            } else {
                add("maxBitRate" to maxBitRate.toString())
            }
        }
        val url = endpointUrl(config, "stream", params)
        val effectiveFormat = if (maxBitRate != null && (sourceFormat.isLossless || (sourceFormat.kbps ?: 0) > maxBitRate)) {
            DesktopStreamFormat(
                codec = null,
                kbps = maxBitRate,
                sampleRateHz = sourceFormat.sampleRateHz,
                channels = sourceFormat.channels,
            )
        } else {
            sourceFormat
        }
        return url to effectiveFormat
    }

    private fun configuredServers(): List<DesktopSourceConfig> =
        DesktopPersistence().sourceConfigs()
            .filter { it.kind == DesktopSourceKind.OPENSUBSONIC && it.enabled && it.isComplete }

    private fun serverById(
        sourceId: String,
        configs: List<DesktopSourceConfig> = configuredServers(),
    ): DesktopSourceConfig? =
        configs.firstOrNull {
            it.kind == DesktopSourceKind.OPENSUBSONIC &&
                it.enabled &&
                it.isComplete &&
                (it.id == sourceId || it.id.replace(':', '_') == sourceId)
        }

    suspend fun health(config: DesktopSourceConfig): Result<OpenSubsonicServerInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(config.baseUrl)
            require(base.startsWith("http://") || base.startsWith("https://")) {
                "A valid http or https server URL is required"
            }
            require(config.username.isNotBlank() || config.password.isNotBlank()) {
                "Username and password (or API key) are required"
            }
            val pingRoot = request(config, "ping")
            val serverType = pingRoot.str("type")?.takeIf { it.isNotBlank() } ?: "Subsonic"
            val serverVersion = pingRoot.str("serverVersion").orEmpty()
            val isOpenSubsonic = pingRoot.bool("openSubsonic") == true

            val exts = if (isOpenSubsonic) {
                runCatching {
                    val extRoot = request(config, "getOpenSubsonicExtensions")
                    extRoot.objArray("openSubsonicExtensions")
                        .mapNotNull { it.str("name")?.takeIf(String::isNotBlank) }
                        .toSet()
                }.getOrDefault(emptySet())
            } else {
                emptySet()
            }
            if (config.id.isNotBlank()) {
                serverExtensions[config.id] = exts
            }

            val downloadAllowed = if (config.username.isNotBlank()) {
                runCatching {
                    val userRoot = request(config, "getUser", listOf("username" to config.username.trim()))
                    userRoot.obj("user")?.bool("downloadRole") ?: true
                }.getOrDefault(true)
            } else {
                true
            }

            val label = buildList {
                add(
                    listOfNotNull(
                        serverType.replaceFirstChar { it.uppercase(Locale.ROOT) },
                        serverVersion.takeIf { it.isNotBlank() },
                    ).joinToString(" "),
                )
                if (isOpenSubsonic) add("OpenSubsonic")
                if (!downloadAllowed) add("Streaming only")
            }.joinToString(" · ")

            OpenSubsonicServerInfo(
                serverName = serverType.replaceFirstChar { it.uppercase(Locale.ROOT) },
                serverVersion = serverVersion,
                openSubsonic = isOpenSubsonic,
                extensions = exts,
                downloadAllowed = downloadAllowed,
                summary = label,
            )
        }
    }

    suspend fun healthSummary(config: DesktopSourceConfig): Result<String> =
        health(config).map(OpenSubsonicServerInfo::summary)

    suspend fun searchCatalog(
        config: DesktopSourceConfig,
        query: String,
        filter: SearchFilter = SearchFilter.ALL,
        limit: Int = 25,
    ): Result<List<SearchResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val q = query.trim()
            if (q.isEmpty()) return@runCatching emptyList()
            when (filter) {
                SearchFilter.VIDEOS, SearchFilter.LIBRARY -> return@runCatching emptyList()
                SearchFilter.PLAYLISTS -> return@runCatching searchPlaylists(config, q, limit)
                else -> {}
            }
            val (songCount, albumCount, artistCount) = when (filter) {
                SearchFilter.SONGS -> Triple(limit.coerceAtLeast(30), 0, 0)
                SearchFilter.ALBUMS -> Triple(0, limit.coerceAtLeast(30), 0)
                SearchFilter.ARTISTS -> Triple(0, 0, limit.coerceAtLeast(30))
                else -> Triple(20, 15, 15)
            }
            val (searchRoot, playlists) = coroutineScope {
                val searchCall = async {
                    request(
                        config,
                        "search3",
                        listOf(
                            "query" to q,
                            "songCount" to songCount.toString(),
                            "albumCount" to albumCount.toString(),
                            "artistCount" to artistCount.toString(),
                        ),
                    )
                }
                val playlistCall = async {
                    if (filter == SearchFilter.ALL) {
                        runCatching { searchPlaylists(config, q, limit = 10) }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                }
                searchCall.await() to playlistCall.await()
            }
            val result3 = searchRoot.obj("searchResult3") ?: return@runCatching playlists
            val artists = result3.objArray("artist").mapNotNull { artistToBrowse(config, it) }
            val albums = result3.objArray("album").mapNotNull { albumToBrowse(config, it) }
            val songs = result3.objArray("song").mapNotNull { obj ->
                val meta = parseSongMeta(obj) ?: return@mapNotNull null
                rememberMeta(config.id, meta)
                SearchResult.Track(meta.toSong(config))
            }
            buildList {
                if (filter == SearchFilter.ALL) {
                    songs.firstOrNull()?.let { add(SearchResult.TopTrack(it.song)) }
                }
                addAll(artists)
                addAll(albums)
                addAll(playlists)
                addAll(songs)
            }
        }
    }

    private suspend fun searchPlaylists(
        config: DesktopSourceConfig,
        query: String,
        limit: Int,
    ): List<SearchResult> {
        val root = request(config, "getPlaylists")
        val lowered = query.lowercase(Locale.ROOT)
        return root.obj("playlists")
            ?.objArray("playlist")
            ?.mapNotNull { obj ->
                val name = obj.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val comment = obj.str("comment").orEmpty()
                if (!name.lowercase(Locale.ROOT).contains(lowered) &&
                    !comment.lowercase(Locale.ROOT).contains(lowered)
                ) {
                    return@mapNotNull null
                }
                playlistToBrowse(config, obj)
            }
            ?.take(limit)
            .orEmpty()
    }

    suspend fun matches(config: DesktopSourceConfig, song: Song): List<Song> = withContext(Dispatchers.IO) {
        val collected = LinkedHashMap<String, Song>()
        for (q in DesktopTrackMatcher.queries(song)) {
            val rows = searchCatalog(config, q, SearchFilter.SONGS, limit = 20).getOrDefault(emptyList())
            for (row in rows) {
                val candidate = (row as? SearchResult.Track)?.song ?: continue
                collected.putIfAbsent(candidate.videoId, candidate)
            }
            if (collected.isNotEmpty()) break
        }
        DesktopTrackMatcher.ranked(collected.values.toList(), song)
    }

    suspend fun stream(
        config: DesktopSourceConfig,
        song: Song,
        quality: String? = null,
    ): Result<DesktopStream?> = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = parseTrack(song.videoId)
            val rawSongId = parsed?.songId ?: song.videoId
            if (parsed != null && parsed.sourceId != config.id && parsed.sourceId != config.id.replace(':', '_')) {
                return@runCatching null
            }
            val cached = trackCache[cacheKey(config.id, rawSongId)]
            val meta = if (cached != null && (cached.samplingRate != null || cached.bitRate != null)) {
                cached
            } else {
                runCatching {
                    val songRoot = request(config, "getSong", listOf("id" to rawSongId))
                    songRoot.obj("song")?.let { parseSongMeta(it) }?.let { rememberMeta(config.id, it) }
                }.getOrNull() ?: cached
            }
            val declaredFormat = meta?.toStreamFormat() ?: DesktopStreamFormat(
                codec = song.sourceQuality?.lowercase(Locale.ROOT)?.takeIf { it == "flac" || it == "alac" },
            )
            val (url, format) = streamUrl(config, rawSongId, quality, declaredFormat)
            DesktopStream(
                url = url,
                format = format,
                sourceId = config.id,
                durationSec = meta?.durationSec,
                windowedReads = true,
            )
        }
    }

    suspend fun loadCollection(
        ref: OpenSubsonicBrowseRef,
        configs: List<DesktopSourceConfig> = configuredServers(),
    ): Result<DesktopCollection> = withContext(Dispatchers.IO) {
        runCatching {
            val config = serverById(ref.sourceId, configs)
                ?: error("OpenSubsonic server '${ref.sourceId}' is disabled or not configured")
            when (ref.kind) {
                OpenSubsonicBrowseKind.ALBUM -> {
                    val root = request(config, "getAlbum", listOf("id" to ref.rawId))
                    val albumObj = root.obj("album") ?: error("Album not found on ${config.displayName}")
                    val albumTitle = albumObj.str("name")?.ifBlank { null }
                        ?: albumObj.str("title").orEmpty().ifBlank { "Album" }
                    val albumArtist = albumObj.str("artist").orEmpty()
                    val year = albumObj.int("year")?.takeIf { it > 0 }?.toString()
                    val songs = albumObj.objArray("song")
                        .mapNotNull { obj -> parseSongMeta(obj) }
                        .sortedWith(compareBy<OpenSubsonicSongMeta>({ it.discNumber ?: 1 }, { it.track ?: Int.MAX_VALUE }))
                        .map { meta ->
                            rememberMeta(config.id, meta)
                            meta.toSong(config, fallbackAlbum = albumTitle)
                        }
                    val sub = listOfNotNull(
                        albumArtist.takeIf { it.isNotBlank() },
                        year,
                        "${songs.size} songs".takeIf { songs.isNotEmpty() },
                    ).joinToString(" · ").ifBlank { config.displayName }
                    DesktopCollection(
                        browseId = browseId(config.id, OpenSubsonicBrowseKind.ALBUM, ref.rawId),
                        title = albumTitle,
                        subtitle = sub,
                        thumbnailUrl = coverArtUrl(config, albumObj.str("coverArt")),
                        type = BrowseType.ALBUM,
                        songs = songs,
                    )
                }
                OpenSubsonicBrowseKind.PLAYLIST -> {
                    val root = request(config, "getPlaylist", listOf("id" to ref.rawId))
                    val plObj = root.obj("playlist") ?: error("Playlist not found on ${config.displayName}")
                    val name = plObj.str("name").orEmpty().ifBlank { "Playlist" }
                    val owner = plObj.str("owner").orEmpty()
                    val songs = plObj.objArray("entry")
                        .mapNotNull { obj -> parseSongMeta(obj) }
                        .map { meta ->
                            rememberMeta(config.id, meta)
                            meta.toSong(config)
                        }
                    val sub = listOfNotNull(
                        owner.takeIf { it.isNotBlank() },
                        "${songs.size} songs".takeIf { songs.isNotEmpty() },
                        config.displayName,
                    ).joinToString(" · ")
                    DesktopCollection(
                        browseId = browseId(config.id, OpenSubsonicBrowseKind.PLAYLIST, ref.rawId),
                        title = name,
                        subtitle = sub,
                        thumbnailUrl = coverArtUrl(config, plObj.str("coverArt"))
                            ?: songs.firstOrNull()?.thumbnailUrl,
                        type = BrowseType.PLAYLIST,
                        songs = songs,
                    )
                }
                OpenSubsonicBrowseKind.ARTIST -> error("Artists open via artist page")
            }
        }
    }

    suspend fun loadArtistPage(
        ref: OpenSubsonicBrowseRef,
        configs: List<DesktopSourceConfig> = configuredServers(),
    ): Result<ArtistPage> = withContext(Dispatchers.IO) {
        runCatching {
            require(ref.kind == OpenSubsonicBrowseKind.ARTIST) { "Expected OpenSubsonic artist reference" }
            val config = serverById(ref.sourceId, configs)
                ?: error("OpenSubsonic server '${ref.sourceId}' is disabled or not configured")
            val artistRoot = request(config, "getArtist", listOf("id" to ref.rawId))
            val artistObj = artistRoot.obj("artist") ?: error("Artist not found on ${config.displayName}")
            val artistName = artistObj.str("name").orEmpty().ifBlank { "Artist" }
            val albumObjs = artistObj.objArray("album")

            val (infoObj, topSongObjs) = coroutineScope {
                val infoDeferred = async {
                    runCatching {
                        request(config, "getArtistInfo2", listOf("id" to ref.rawId)).obj("artistInfo2")
                    }.getOrNull()
                }
                val topDeferred = async {
                    runCatching {
                        request(config, "getTopSongs", listOf("artist" to artistName, "count" to "25"))
                            .obj("topSongs")
                            ?.objArray("song")
                            .orEmpty()
                    }.getOrDefault(emptyList())
                }
                infoDeferred.await() to topDeferred.await()
            }

            val topSongs = topSongObjs.mapNotNull { obj ->
                val meta = parseSongMeta(obj) ?: return@mapNotNull null
                rememberMeta(config.id, meta)
                meta.toSong(config)
            }.ifEmpty {
                // Fallback for servers whose getTopSongs requires external metadata: gather tracks from first albums.
                coroutineScope {
                    albumObjs.take(3).mapNotNull { it.str("id") }.map { albId ->
                        async {
                            runCatching {
                                request(config, "getAlbum", listOf("id" to albId))
                                    .obj("album")
                                    ?.objArray("song")
                                    .orEmpty()
                                    .mapNotNull { parseSongMeta(it) }
                                    .map { meta ->
                                        rememberMeta(config.id, meta)
                                        meta.toSong(config)
                                    }
                            }.getOrDefault(emptyList())
                        }
                    }.awaitAll().flatten().take(15)
                }
            }

            val albumItems = albumObjs.mapNotNull { obj ->
                val albId = obj.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val albTitle = obj.str("name")?.ifBlank { null } ?: obj.str("title").orEmpty()
                if (albTitle.isBlank()) return@mapNotNull null
                val year = obj.int("year")?.takeIf { it > 0 }?.toString()
                val songCount = obj.int("songCount")?.takeIf { it > 0 }?.let { "$it songs" }
                ShelfItem(
                    title = albTitle,
                    subtitle = listOfNotNull(year, songCount).joinToString(" · ").ifBlank { config.displayName },
                    thumbnailUrl = coverArtUrl(config, obj.str("coverArt")),
                    videoId = null,
                    browseId = browseId(config.id, OpenSubsonicBrowseKind.ALBUM, albId),
                )
            }
            val sections = if (albumItems.isNotEmpty()) {
                listOf(HomeShelf(title = "Albums", items = albumItems, layout = ShelfLayout.CARDS))
            } else {
                emptyList()
            }
            val bio = infoObj?.str("biography")
                ?.replace(Regex("<[^>]+>"), "")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            val imageUrl = infoObj?.str("largeImageUrl")?.takeIf { it.isNotBlank() }
                ?: infoObj?.str("mediumImageUrl")?.takeIf { it.isNotBlank() }
                ?: coverArtUrl(config, artistObj.str("coverArt"))
                ?: albumItems.firstOrNull()?.thumbnailUrl

            ArtistPage(
                songs = topSongs,
                moreSongsBrowseId = null,
                sections = sections,
                thumbnailUrl = imageUrl,
                name = artistName,
                description = bio,
            )
        }
    }

    suspend fun fetchHomeShelves(
        servers: List<DesktopSourceConfig> = configuredServers(),
    ): List<HomeShelf> = withContext(Dispatchers.IO) {
        val active = servers.filter { it.kind == DesktopSourceKind.OPENSUBSONIC && it.enabled && it.isComplete }
        if (active.isEmpty()) return@withContext emptyList()
        coroutineScope {
            active.map { config ->
                async {
                    withTimeoutOrNull(HOME_SHELF_TIMEOUT_MS) {
                        fetchServerHomeShelves(config)
                    }.orEmpty()
                }
            }.awaitAll().flatten()
        }
    }

    private suspend fun fetchServerHomeShelves(config: DesktopSourceConfig): List<HomeShelf> = coroutineScope {
        val label = config.displayName
        val albumTypes = listOf(
            "newest" to "Recently Added",
            "recent" to "Recently Played",
            "frequent" to "Most Played",
            "random" to "Discover",
        )
        val albumJobs = albumTypes.map { (type, title) ->
            async {
                runCatching {
                    val root = request(config, "getAlbumList2", listOf("type" to type, "size" to "15"))
                    val items = root.obj("albumList2")
                        ?.objArray("album")
                        ?.mapNotNull { albumToShelfItem(config, it) }
                        .orEmpty()
                    if (items.isEmpty()) null
                    else HomeShelf(
                        title = "$title · $label",
                        items = items,
                        subtitle = label,
                        layout = ShelfLayout.CARDS,
                    )
                }.getOrNull()
            }
        }
        val playlistJob = async {
            runCatching {
                val root = request(config, "getPlaylists")
                val items = root.obj("playlists")
                    ?.objArray("playlist")
                    ?.take(15)
                    ?.mapNotNull { playlistToShelfItem(config, it) }
                    .orEmpty()
                if (items.isEmpty()) null
                else HomeShelf(
                    title = "Playlists · $label",
                    items = items,
                    subtitle = label,
                    layout = ShelfLayout.CARDS,
                )
            }.getOrNull()
        }
        buildList {
            albumJobs.awaitAll().filterNotNull().forEach(::add)
            playlistJob.await()?.let(::add)
        }
    }

    suspend fun fetchServerLibrary(
        config: DesktopSourceConfig,
        musicFolderId: String? = null,
    ): Result<OpenSubsonicServerLibrary> = withContext(Dispatchers.IO) {
        runCatching {
            val pingRoot = request(config, "ping")
            val serverType = pingRoot.str("type")?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase(Locale.ROOT) }
                ?: "Subsonic"
            val serverVer = pingRoot.str("serverVersion").orEmpty()
            val serverLabel = buildList {
                add(listOfNotNull(serverType, serverVer.takeIf { it.isNotBlank() }).joinToString(" "))
                if (pingRoot.bool("openSubsonic") == true) add("OpenSubsonic")
            }.joinToString(" · ")

            val folderParam = musicFolderId?.takeIf { it.isNotBlank() }?.let { listOf("musicFolderId" to it) }.orEmpty()

            coroutineScope {
                val foldersDeferred = async {
                    runCatching {
                        request(config, "getMusicFolders")
                            .obj("musicFolders")
                            ?.objArray("musicFolder")
                            ?.mapNotNull { obj ->
                                val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                                val name = obj.str("name")?.takeIf { it.isNotBlank() } ?: id
                                OpenSubsonicMusicFolder(id = id, name = name)
                            }
                            .orEmpty()
                    }.getOrDefault(emptyList())
                }
                val albumsDeferred = async {
                    val out = LinkedHashMap<String, BrowseItem>()
                    var offset = 0
                    val pageSize = 500
                    for (page in 0 until 10) {
                        val root = request(
                            config,
                            "getAlbumList2",
                            listOf("type" to "alphabeticalByName", "size" to pageSize.toString(), "offset" to offset.toString()) + folderParam,
                        )
                        val rows = root.obj("albumList2")
                            ?.objArray("album")
                            ?.mapNotNull { albumToBrowse(config, it) }
                            .orEmpty()
                        val before = out.size
                        rows.forEach { out.putIfAbsent(it.item.browseId, it.item) }
                        if (rows.size < pageSize || out.size == before) break
                        offset += pageSize
                    }
                    out.values.toList()
                }
                val artistsDeferred = async {
                    runCatching {
                        request(config, "getArtists", folderParam)
                            .obj("artists")
                            ?.objArray("index")
                            ?.flatMap { it.objArray("artist") }
                            ?.mapNotNull { artistToBrowse(config, it)?.item }
                            .orEmpty()
                    }.getOrDefault(emptyList())
                }
                val playlistsDeferred = async {
                    runCatching {
                        request(config, "getPlaylists")
                            .obj("playlists")
                            ?.objArray("playlist")
                            ?.mapNotNull { playlistToBrowse(config, it)?.item }
                            .orEmpty()
                    }.getOrDefault(emptyList())
                }
                val songsDeferred = async {
                    val out = LinkedHashMap<String, Song>()
                    var offset = 0
                    val pageSize = 500
                    var more = false
                    for (page in 0 until 4) {
                        val rows = fetchLibrarySongsPage(config, offset = offset, limit = pageSize, musicFolderId = musicFolderId)
                        val before = out.size
                        rows.forEach { out.putIfAbsent(it.videoId, it) }
                        if (rows.size < pageSize || out.size == before) {
                            more = false
                            break
                        }
                        offset += pageSize
                        more = page == 3
                    }
                    if (out.isEmpty()) {
                        // Older strict Subsonic servers disallow empty query in search3.
                        runCatching {
                            request(config, "getRandomSongs", listOf("size" to "200") + folderParam)
                                .obj("randomSongs")
                                ?.objArray("song")
                                ?.mapNotNull { parseSongMeta(it) }
                                ?.forEach { meta ->
                                    rememberMeta(config.id, meta)
                                    val song = meta.toSong(config)
                                    out.putIfAbsent(song.videoId, song)
                                }
                        }
                    }
                    out.values.toList() to more
                }
                val starredDeferred = async {
                    runCatching {
                        val starred = request(config, "getStarred2", folderParam).obj("starred2")
                        val stArtists = starred?.objArray("artist")?.mapNotNull { artistToBrowse(config, it)?.item }.orEmpty()
                        val stAlbums = starred?.objArray("album")?.mapNotNull { albumToBrowse(config, it)?.item }.orEmpty()
                        val stSongs = starred?.objArray("song")?.mapNotNull { obj ->
                            val meta = parseSongMeta(obj) ?: return@mapNotNull null
                            rememberMeta(config.id, meta)
                            meta.toSong(config)
                        }.orEmpty()
                        Triple(stArtists, stAlbums, stSongs)
                    }.getOrDefault(Triple(emptyList(), emptyList(), emptyList()))
                }

                val (songsList, hasMore) = songsDeferred.await()
                val (stArtists, stAlbums, stSongs) = starredDeferred.await()
                OpenSubsonicServerLibrary(
                    config = config,
                    serverLabel = serverLabel,
                    musicFolders = foldersDeferred.await(),
                    albums = albumsDeferred.await(),
                    artists = artistsDeferred.await(),
                    playlists = playlistsDeferred.await(),
                    songs = songsList,
                    hasMoreSongs = hasMore,
                    starredAlbums = stAlbums,
                    starredArtists = stArtists,
                    starredSongs = stSongs,
                )
            }
        }
    }

    suspend fun fetchLibrarySongsPage(
        config: DesktopSourceConfig,
        offset: Int,
        limit: Int = 500,
        musicFolderId: String? = null,
    ): List<Song> = withContext(Dispatchers.IO) {
        val params = buildList {
            add("query" to "")
            add("songCount" to limit.toString())
            add("songOffset" to offset.toString())
            add("albumCount" to "0")
            add("artistCount" to "0")
            musicFolderId?.takeIf { it.isNotBlank() }?.let { add("musicFolderId" to it) }
        }
        runCatching {
            request(config, "search3", params)
                .obj("searchResult3")
                ?.objArray("song")
                ?.mapNotNull { obj ->
                    val meta = parseSongMeta(obj) ?: return@mapNotNull null
                    rememberMeta(config.id, meta)
                    meta.toSong(config)
                }
                .orEmpty()
        }.getOrDefault(emptyList())
    }

    suspend fun fetchLyrics(song: Song): DesktopLyrics? = withContext(Dispatchers.IO) {
        val ref = parseTrack(song.videoId) ?: return@withContext null
        val config = serverById(ref.sourceId) ?: return@withContext null
        // Try OpenSubsonic structured lyrics (`getLyricsBySongId`) first, then fallback `getLyrics`.
        val structured = runCatching {
            val root = request(config, "getLyricsBySongId", listOf("id" to ref.songId))
            root.obj("lyricsList")?.objArray("structuredLyrics").orEmpty()
        }.getOrDefault(emptyList())

        val syncedEntry = structured.firstOrNull { it.bool("synced") == true }
            ?: structured.firstOrNull()
        if (syncedEntry != null) {
            val synced = syncedEntry.bool("synced") == true
            val rawLines = syncedEntry.objArray("line")
            val parsed = rawLines.mapNotNull { item ->
                val text = item.str("value")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val startMs = item.long("start") ?: 0L
                LyricLine(timeMs = if (synced) startMs else 0L, text = text)
            }
            if (parsed.isNotEmpty()) {
                val formatted = if (synced) parsed.withBackgroundVocals() else parsed
                return@withContext DesktopLyrics(config.displayName, formatted)
            }
        }

        val plain = runCatching {
            val params = buildList {
                song.artist.takeIf { it.isNotBlank() }?.let { add("artist" to it) }
                song.title.takeIf { it.isNotBlank() }?.let { add("title" to it) }
            }
            if (params.isEmpty()) null
            else request(config, "getLyrics", params).obj("lyrics")?.str("value")?.trim()?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: return@withContext null

        val lrcLines = LrcLib.parseLrc(plain).takeIf { lines -> lines.any { it.text.isNotBlank() } }
        val lines = lrcLines?.withBackgroundVocals()
            ?: plain.lines().map(String::trim).filter(String::isNotBlank).map { LyricLine(timeMs = 0L, text = it) }
        if (lines.isNotEmpty()) DesktopLyrics(config.displayName, lines) else null
    }

    suspend fun songMetadata(song: Song): Pair<DesktopSourceConfig, OpenSubsonicSongMeta>? = withContext(Dispatchers.IO) {
        val ref = parseTrack(song.videoId) ?: return@withContext null
        val config = serverById(ref.sourceId) ?: return@withContext null
        val cached = trackCache[cacheKey(config.id, ref.songId)]
        if (cached != null) return@withContext config to cached
        val fetched = runCatching {
            request(config, "getSong", listOf("id" to ref.songId))
                .obj("song")
                ?.let { parseSongMeta(it) }
                ?.also { rememberMeta(config.id, it) }
        }.getOrNull() ?: return@withContext null
        config to fetched
    }

    fun sourceDisplayName(videoId: String): String? {
        val ref = parseTrack(videoId) ?: return null
        return serverById(ref.sourceId)?.displayName
    }

    private suspend fun request(
        config: DesktopSourceConfig,
        endpoint: String,
        params: List<Pair<String, String>> = emptyList(),
    ): JsonObject {
        val url = endpointUrl(config, endpoint, params)
        val response = http.get(url) {
            header("Accept", "application/json")
            header("User-Agent", DesktopAddonClient.USER_AGENT)
        }
        val body = response.bodyAsText()
        if (response.status.value !in 200..299) {
            throw DesktopOpenSubsonicException(response.status.value, "OpenSubsonic HTTP ${response.status.value}")
        }
        val parsed = runCatching { json.parseToJsonElement(body).jsonObject }.getOrElse { err ->
            throw DesktopOpenSubsonicException(null, "Invalid OpenSubsonic response", err)
        }
        val root = parsed.obj("subsonic-response")
            ?: throw DesktopOpenSubsonicException(null, "Unexpected response from server (missing subsonic-response)")
        val status = root.str("status").orEmpty()
        if (!status.equals("ok", ignoreCase = true)) {
            val errObj = root.obj("error")
            val code = errObj?.int("code")
            val msg = errObj?.str("message")?.takeIf { it.isNotBlank() } ?: "OpenSubsonic error"
            throw DesktopOpenSubsonicException(code, msg)
        }
        return root
    }

    private fun parseSongMeta(obj: JsonObject): OpenSubsonicSongMeta? {
        val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val title = obj.str("title")?.takeIf { it.isNotBlank() } ?: return null
        val artist = obj.str("artist")?.takeIf { it.isNotBlank() }
            ?: obj.objArray("artists").firstNotNullOfOrNull { it.str("name")?.takeIf(String::isNotBlank) }
            ?: "Unknown Artist"
        val artistId = obj.str("artistId")?.takeIf { it.isNotBlank() }
            ?: obj.objArray("artists").firstNotNullOfOrNull { it.str("id")?.takeIf(String::isNotBlank) }
        return OpenSubsonicSongMeta(
            id = id,
            title = title,
            artist = artist,
            album = obj.str("album")?.takeIf { it.isNotBlank() },
            artistId = artistId,
            albumId = obj.str("albumId")?.takeIf { it.isNotBlank() },
            coverArt = obj.str("coverArt")?.takeIf { it.isNotBlank() },
            durationSec = obj.int("duration")?.takeIf { it > 0 },
            track = obj.int("track")?.takeIf { it > 0 },
            discNumber = obj.int("discNumber")?.takeIf { it > 0 },
            year = obj.int("year")?.takeIf { it > 0 },
            genre = obj.str("genre")?.takeIf { it.isNotBlank() },
            suffix = obj.str("suffix")?.takeIf { it.isNotBlank() },
            contentType = obj.str("contentType")?.takeIf { it.isNotBlank() },
            bitRate = obj.int("bitRate")?.takeIf { it > 0 },
            samplingRate = obj.int("samplingRate")?.takeIf { it > 0 },
            bitDepth = obj.int("bitDepth")?.takeIf { it > 0 },
            channelCount = obj.int("channelCount")?.takeIf { it > 0 },
            sizeBytes = obj.long("size")?.takeIf { it > 0 },
        )
    }

    private fun OpenSubsonicSongMeta.toStreamFormat(): DesktopStreamFormat {
        val codec = suffix?.lowercase(Locale.ROOT) ?: contentType?.substringAfterLast('/')?.lowercase(Locale.ROOT)
        val lossless = DesktopStreamFormat(codec = codec).isLossless
        return DesktopStreamFormat(
            codec = codec,
            kbps = bitRate,
            sampleRateHz = samplingRate,
            bitDepth = bitDepth?.takeIf { lossless },
            channels = channelCount,
            container = suffix?.uppercase(Locale.ROOT),
        )
    }

    private fun OpenSubsonicSongMeta.toSong(
        config: DesktopSourceConfig,
        fallbackAlbum: String? = null,
    ): Song {
        val streamFmt = toStreamFormat()
        val qualityTag = when {
            streamFmt.isLossless -> DesktopModuleSource.LOSSLESS
            (bitRate ?: 0) >= 256 -> "HIGH"
            else -> null
        }
        return Song(
            videoId = trackId(config.id, id),
            title = title,
            artist = artist,
            thumbnailUrl = coverArtUrl(config, coverArt),
            durationText = durationSec?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" },
            artistId = artistId?.let { browseId(config.id, OpenSubsonicBrowseKind.ARTIST, it) },
            albumId = albumId?.let { browseId(config.id, OpenSubsonicBrowseKind.ALBUM, it) },
            albumName = album ?: fallbackAlbum,
            trackNumber = track,
            sourceQuality = qualityTag,
            sourceHiRes = streamFmt.isHiRes,
        )
    }

    private fun artistToBrowse(config: DesktopSourceConfig, obj: JsonObject): SearchResult.Browse? {
        val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val name = obj.str("name")?.takeIf { it.isNotBlank() } ?: return null
        val albums = obj.int("albumCount")?.takeIf { it > 0 }?.let { "$it albums" }
        return SearchResult.Browse(
            BrowseItem(
                browseId = browseId(config.id, OpenSubsonicBrowseKind.ARTIST, id),
                title = name,
                subtitle = albums ?: config.displayName,
                thumbnailUrl = coverArtUrl(config, obj.str("coverArt")) ?: obj.str("artistImageUrl"),
                type = BrowseType.ARTIST,
            ),
        )
    }

    private fun albumToBrowse(config: DesktopSourceConfig, obj: JsonObject): SearchResult.Browse? {
        val item = albumToShelfItem(config, obj) ?: return null
        return SearchResult.Browse(
            BrowseItem(
                browseId = item.browseId ?: return null,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
                type = BrowseType.ALBUM,
            ),
        )
    }

    private fun albumToShelfItem(config: DesktopSourceConfig, obj: JsonObject): ShelfItem? {
        val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val title = obj.str("name")?.ifBlank { null } ?: obj.str("title").orEmpty()
        if (title.isBlank()) return null
        val artist = obj.str("artist")
        val year = obj.int("year")?.takeIf { it > 0 }?.toString()
        val sub = listOfNotNull(artist?.takeIf { it.isNotBlank() }, year).joinToString(" · ")
            .ifBlank { config.displayName }
        return ShelfItem(
            title = title,
            subtitle = sub,
            thumbnailUrl = coverArtUrl(config, obj.str("coverArt")),
            videoId = null,
            browseId = browseId(config.id, OpenSubsonicBrowseKind.ALBUM, id),
        )
    }

    private fun playlistToBrowse(config: DesktopSourceConfig, obj: JsonObject): SearchResult.Browse? {
        val item = playlistToShelfItem(config, obj) ?: return null
        return SearchResult.Browse(
            BrowseItem(
                browseId = item.browseId ?: return null,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
                type = BrowseType.PLAYLIST,
            ),
        )
    }

    private fun playlistToShelfItem(config: DesktopSourceConfig, obj: JsonObject): ShelfItem? {
        val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val name = obj.str("name")?.takeIf { it.isNotBlank() } ?: return null
        val owner = obj.str("owner")
        val count = obj.int("songCount")?.takeIf { it > 0 }?.let { "$it songs" }
        val sub = listOfNotNull(owner?.takeIf { it.isNotBlank() }, count)
            .joinToString(" · ")
            .ifBlank { config.displayName }
        return ShelfItem(
            title = name,
            subtitle = sub,
            thumbnailUrl = coverArtUrl(config, obj.str("coverArt")),
            videoId = null,
            browseId = browseId(config.id, OpenSubsonicBrowseKind.PLAYLIST, id),
        )
    }

    private fun rememberMeta(sourceId: String, meta: OpenSubsonicSongMeta): OpenSubsonicSongMeta =
        trackCache.compute(cacheKey(sourceId, meta.id)) { _, prev ->
            if (prev == null) meta
            else meta.copy(
                album = meta.album ?: prev.album,
                artistId = meta.artistId ?: prev.artistId,
                albumId = meta.albumId ?: prev.albumId,
                coverArt = meta.coverArt ?: prev.coverArt,
                durationSec = meta.durationSec ?: prev.durationSec,
                track = meta.track ?: prev.track,
                discNumber = meta.discNumber ?: prev.discNumber,
                year = meta.year ?: prev.year,
                genre = meta.genre ?: prev.genre,
                suffix = meta.suffix ?: prev.suffix,
                contentType = meta.contentType ?: prev.contentType,
                bitRate = meta.bitRate ?: prev.bitRate,
                samplingRate = meta.samplingRate ?: prev.samplingRate,
                bitDepth = meta.bitDepth ?: prev.bitDepth,
                channelCount = meta.channelCount ?: prev.channelCount,
                sizeBytes = meta.sizeBytes ?: prev.sizeBytes,
            )
        }!!

    private fun cacheKey(sourceId: String, songId: String): String = "$sourceId::$songId"

    private fun generateSalt(): String = buildString(16) {
        repeat(16) { append(SALT_ALPHABET[random.nextInt(SALT_ALPHABET.length)]) }
    }

    private fun md5Hex(input: String): String =
        MessageDigest.getInstance("MD5")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.content

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.content.toIntOrNull() }

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.content.toLongOrNull() }

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.let { it.booleanOrNull ?: it.content.toBooleanStrictOrNull() }

    private fun JsonObject.obj(key: String): JsonObject? =
        this[key] as? JsonObject

    private fun JsonObject.objArray(key: String): List<JsonObject> =
        when (val el: JsonElement? = this[key]) {
            is JsonArray -> el.mapNotNull { it as? JsonObject }
            is JsonObject -> listOf(el)
            else -> emptyList()
        }
}
