package com.music.bitchord.desktop

import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences

/** Small OS-backed store for desktop state; no Android Context is required. */
class DesktopPersistence(
    internal val preferences: Preferences = Preferences.userRoot().node("com.music.bitchord.desktop"),
) {
    private val sourceJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun likedIds(): Set<String> = readLines(KEY_LIKED_IDS).toSet()

    fun saveLikedIds(ids: Set<String>) = writeLines(KEY_LIKED_IDS, ids.toList())

    fun saveLikedIdsAsync(ids: Set<String>) = enqueueWrite(KEY_LIKED_IDS) { saveLikedIds(ids) }

    /** Thumbed-down tracks. */
    fun dislikedIds(): Set<String> = readLines(KEY_DISLIKED_IDS).toSet()

    fun saveDislikedIds(ids: Set<String>) = writeLines(KEY_DISLIKED_IDS, ids.toList())

    fun saveDislikedIdsAsync(ids: Set<String>) = enqueueWrite(KEY_DISLIKED_IDS) { saveDislikedIds(ids) }

    /** Every lyric database, in the order they are asked (built-ins + enabled lyrics extensions). */
    fun lyricsSourceOrder(): List<String> {
        val extSources = DesktopExtensionSource.enabledLyricsExtensions()
            .map(DesktopLyricsClient::extensionSourceName)
        val saved = readNames(DesktopLyricsClient.KEY_LYRICS_ORDER)
        val orderedBuiltIns = LyricsSource.ordered(saved.mapNotNull(::lyricsSourceNamed)).map { it.label }
        if (extSources.isEmpty()) return orderedBuiltIns
        val extSet = extSources.toSet()
        val result = orderedBuiltIns.toMutableList()
        val savedKnown = saved.filter { it in extSet || lyricsSourceNamed(it) != null }
        for (extName in extSources) {
            val savedIdx = savedKnown.indexOf(extName)
            if (savedIdx >= 0) {
                val nextBuiltIn = savedKnown.drop(savedIdx + 1)
                    .firstOrNull { it !in extSet }
                    ?.let(::lyricsSourceNamed)
                    ?.label
                val insertAt = nextBuiltIn?.let { result.indexOf(it) }?.takeIf { it >= 0 } ?: result.size
                result.add(insertAt.coerceIn(0, result.size), extName)
            } else {
                result.add(extName)
            }
        }
        return result.distinct()
    }

    fun saveLyricsSourceOrder(names: List<String>) =
        saveString(DesktopLyricsClient.KEY_LYRICS_ORDER, names.joinToString(","))

    /** The ticked sources. */
    fun lyricsEnabledSources(): Set<String> {
        val known = DesktopLyricsClient.allSources().map { it.name }
        val stored = string(DesktopLyricsClient.KEY_LYRICS_SOURCES, UNSET)
        if (stored == UNSET) return known.toSet()
        val ticked = stored.split(',').map(String::trim).filter(String::isNotBlank).toSet()
        val offered = readNames(DesktopLyricsClient.KEY_LYRICS_SOURCES_SEEN).toSet()
        return ticked + known.filterNot { it in offered }
    }

    fun saveLyricsEnabledSources(names: Set<String>) {
        saveString(DesktopLyricsClient.KEY_LYRICS_SOURCES, names.joinToString(","))
        // Whatever was on screen when this was saved has now been offered, so a source left
        // unticked here is a decision rather than an omission.
        saveString(
            DesktopLyricsClient.KEY_LYRICS_SOURCES_SEEN,
            DesktopLyricsClient.allSources().joinToString(",") { it.name },
        )
    }

    private fun readNames(key: String): List<String> =
        string(key, "").split(',').map(String::trim).filter(String::isNotBlank)

    /**
     * Distinguishes "never chosen" from "chosen to be empty", which a plain blank string cannot.
     */
    private val UNSET = "\u0000unset"

    fun history(): List<Song> = readSongs(KEY_HISTORY)

    fun saveHistory(songs: List<Song>) = writeSongs(KEY_HISTORY, songs.take(MAX_HISTORY))

    fun saveHistoryAsync(songs: List<Song>) = enqueueWrite(KEY_HISTORY) { saveHistory(songs) }

    fun queue(): List<Song> = readSongs(KEY_QUEUE)

    fun saveQueue(songs: List<Song>) = writeSongs(KEY_QUEUE, songs.take(MAX_QUEUE))

    fun saveQueueAsync(songs: List<Song>, index: Int? = null) = enqueueWrite(KEY_QUEUE) {
        saveQueue(songs)
        if (index != null) saveString("queue_index", index.toString())
    }

    /** Tracks pinned to YouTube's own upload — see [DesktopOriginalVersion]. */
    internal fun originalVersionIds(): Set<String> = readLines(KEY_ORIGINAL_VERSIONS).toSet()

    internal fun saveOriginalVersionIds(ids: Set<String>) = writeLines(KEY_ORIGINAL_VERSIONS, ids.toList())

    fun downloads(): List<Song> = readSongs(KEY_DOWNLOADS)

    fun saveDownloads(songs: List<Song>) = writeSongs(KEY_DOWNLOADS, songs)

    fun saveDownloadsAsync(songs: List<Song>) = enqueueWrite(KEY_DOWNLOADS) { saveDownloads(songs) }

    fun autoDownloadLiked(): Boolean = boolean(KEY_AUTO_DOWNLOAD_LIKED, false)

    fun saveAutoDownloadLiked(value: Boolean) = saveBoolean(KEY_AUTO_DOWNLOAD_LIKED, value)

    fun downloadIncludeLyrics(): Boolean = boolean(KEY_DOWNLOAD_INCLUDE_LYRICS, true)

    fun saveDownloadIncludeLyrics(value: Boolean) = saveBoolean(KEY_DOWNLOAD_INCLUDE_LYRICS, value)

    fun downloadAutoSwitch(): Boolean = boolean(KEY_DOWNLOAD_AUTO_SWITCH, true)

    fun saveDownloadAutoSwitch(value: Boolean) = saveBoolean(KEY_DOWNLOAD_AUTO_SWITCH, value)

    fun playlists(): List<DesktopPlaylist> = readLines(KEY_PLAYLISTS).mapNotNull(::decodePlaylist)

    fun savePlaylists(playlists: List<DesktopPlaylist>) = writeLines(KEY_PLAYLISTS, playlists.map(DesktopPlaylist::toPreferenceLine))

    fun savePlaylistsAsync(playlists: List<DesktopPlaylist>) = enqueueWrite(KEY_PLAYLISTS) { savePlaylists(playlists) }

    private fun enqueueWrite(key: String, block: () -> Unit) = enqueueWrite(preferences, key, block)

    fun boolean(key: String, default: Boolean): Boolean = preferences.getBoolean(key, default)

    fun saveBoolean(key: String, value: Boolean) = preferences.putBoolean(key, value)

    fun int(key: String, default: Int): Int = preferences.getInt(key, default)

    fun saveInt(key: String, value: Int) = preferences.putInt(key, value)

    fun float(key: String, default: Float): Float = preferences.getFloat(key, default)

    fun saveFloat(key: String, value: Float) = preferences.putFloat(key, value)

    fun sourceEnabled(sourceId: String): Boolean = boolean("source_${sourceId}_enabled", true)

    fun saveSourceEnabled(sourceId: String, enabled: Boolean) =
        saveBoolean("source_${sourceId}_enabled", enabled)

    /** The source list is the desktop equivalent of Android's encrypted SourceRegistry state. */
    internal fun sourceConfigs(): List<DesktopSourceConfig> {
        val protected = DesktopPreferenceChunks.read(preferences, KEY_SOURCE_CONFIGS_PROTECTED)
        val legacy = DesktopPreferenceChunks.read(preferences, KEY_SOURCE_CONFIGS)
        val raw = if (protected != null) {
            runCatching { Base64.getDecoder().decode(protected) }.getOrNull()
                ?.let(DesktopWindowsCrypto::unprotect)
                ?.toString(StandardCharsets.UTF_8)
        } else {
            legacy
        }
        val stored = raw?.let {
            runCatching { sourceJson.decodeFromString<List<DesktopSourceConfig>>(it) }.getOrNull()
        }
        // Something is stored and could not be read.
        if ((raw != null || protected != null) && stored == null) {
            DesktopTrackLog.log("stored sources could not be read; leaving them untouched")
            return listOf(
                DesktopSourceConfig("jiosaavn", DesktopSourceKind.JIOSAAVN, enabled = sourceEnabled("jiosaavn")),
                DesktopSourceConfig("youtube", DesktopSourceKind.YOUTUBE),
            ).inSourceOrder()
        }
        // A build-seeded module index and previously seeded built-in addon are no longer carried;
        // drop any persisted legacy entries so only JioSaavn, YouTube, and user-added sources remain.
        val initial = (stored ?: migrateLegacySources())
            .filterNot { it.kind == DesktopSourceKind.MODULE || it.id == LEGACY_SEEDED_ADDON_ID }
        val withBuiltIns = initial.toMutableList().apply {
            if (none { it.kind == DesktopSourceKind.JIOSAAVN }) {
                add(
                    DesktopSourceConfig(
                        "jiosaavn",
                        DesktopSourceKind.JIOSAAVN,
                        enabled = sourceEnabled("jiosaavn"),
                    ),
                )
            }
            if (none { it.kind == DesktopSourceKind.YOUTUBE }) {
                add(DesktopSourceConfig("youtube", DesktopSourceKind.YOUTUBE))
            }
        }

        // YouTube remains the non-removable catalogue fallback, matching the Android source
        // registry.
        val normalized = withBuiltIns.map {
            if (it.kind == DesktopSourceKind.YOUTUBE && !it.enabled) it.copy(enabled = true) else it
        }.inSourceOrder()
        if (stored == null || normalized != stored || (DesktopPlatform.isWindows && protected == null)) {
            saveSourceConfigs(normalized)
            if (DesktopPlatform.isWindows && stored == null) {
                DesktopPreferenceChunks.remove(preferences, KEY_MODULE_INDEX_URL)
            }
        }
        return normalized
    }

    internal fun saveSourceConfigs(configs: List<DesktopSourceConfig>) {
        val normalized = configs
            .filterNot { it.id == LEGACY_SEEDED_ADDON_ID }
            .map { config ->
                when (config.kind) {
                    DesktopSourceKind.ADDON ->
                        config.copy(baseUrl = DesktopAddonClient.normalizeBase(config.baseUrl))
                    DesktopSourceKind.OPENSUBSONIC ->
                        config.copy(
                            baseUrl = DesktopOpenSubsonic.normalizeBaseUrl(config.baseUrl),
                            username = config.username.trim(),
                        )
                    else -> config
                }
            }
        val raw = sourceJson.encodeToString(normalized)
        if (DesktopPlatform.isWindows) {
            val sealed = DesktopWindowsCrypto.protect(raw.toByteArray(StandardCharsets.UTF_8))
                ?: error("Windows could not protect the configured source credentials")
            DesktopPreferenceChunks.write(
                preferences,
                KEY_SOURCE_CONFIGS_PROTECTED,
                Base64.getEncoder().encodeToString(sealed),
            )
            DesktopPreferenceChunks.remove(preferences, KEY_SOURCE_CONFIGS)
        } else {
            DesktopPreferenceChunks.write(preferences, KEY_SOURCE_CONFIGS, raw)
        }
    }

    /** The stream ceiling in force. */
    internal fun audioQuality(): DesktopAudioQuality =
        DesktopAudioQuality.stored(
            preferences.get(KEY_AUDIO_QUALITY, null),
            hasFourRungs = preferences.getBoolean(KEY_AUDIO_QUALITY_RUNGS, false),
        )

    internal fun saveAudioQuality(value: DesktopAudioQuality) {
        preferences.put(KEY_AUDIO_QUALITY, value.name)
        preferences.putBoolean(KEY_AUDIO_QUALITY_RUNGS, true)
        runCatching { preferences.flush() }
    }

    fun string(key: String, default: String = ""): String =
        DesktopPreferenceChunks.read(preferences, key) ?: default

    fun saveString(key: String, value: String) =
        DesktopPreferenceChunks.write(preferences, key, value)

    /** A configured module index, when one is still set up. */
    fun moduleIndexUrl(): String =
        sourceConfigs().firstOrNull { it.kind == DesktopSourceKind.CUSTOM_MODULE }?.baseUrl.orEmpty()

    /** BYO extension registry URLs added by the user (empty by default). */
    fun extensionRepoUrls(): List<String> = readLines(KEY_EXTENSION_REPOS)

    fun saveExtensionRepoUrls(urls: List<String>) {
        writeLines(KEY_EXTENSION_REPOS, urls.map(String::trim).filter(String::isNotBlank).distinct())
    }

    fun addExtensionRepoUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return false
        val wanted = canonicalSourceUrl(trimmed)
        val current = extensionRepoUrls()
        if (current.any { canonicalSourceUrl(it) == wanted }) return false
        saveExtensionRepoUrls(current + trimmed)
        return true
    }

    fun removeExtensionRepoUrl(url: String) {
        val wanted = canonicalSourceUrl(url.trim())
        saveExtensionRepoUrls(extensionRepoUrls().filterNot { canonicalSourceUrl(it) == wanted })
    }

    fun extensionEnabled(extId: String): Boolean =
        preferences.getBoolean("byo_ext_enabled_${extId.trim()}", true)

    fun setExtensionEnabled(extId: String, enabled: Boolean) {
        preferences.putBoolean("byo_ext_enabled_${extId.trim()}", enabled)
        runCatching { preferences.flush() }
    }

    fun extensionCustomEndpoint(extId: String): String =
        string("byo_ext_endpoint_${extId.trim()}")

    fun extensionCustomEndpointApiKey(extId: String): String =
        string("byo_ext_apikey_${extId.trim()}")

    fun saveExtensionSettings(extId: String, customEndpoint: String, apiKey: String) {
        val id = extId.trim()
        saveString("byo_ext_endpoint_$id", customEndpoint.trim())
        saveString("byo_ext_apikey_$id", apiKey.trim())
        val updated = extensionSettingsMap(id).toMutableMap()
        if (customEndpoint.isBlank()) updated.remove("customEndpoint") else updated["customEndpoint"] = customEndpoint.trim()
        if (apiKey.isBlank()) updated.remove("customEndpointApiKey") else updated["customEndpointApiKey"] = apiKey.trim()
        saveExtensionSettingsMap(id, updated)
    }

    fun extensionSettingsMap(extId: String): Map<String, String> {
        val id = extId.trim()
        val storedRaw = string("byo_ext_settings_$id")
        val parsed = if (storedRaw.isNotBlank()) {
            runCatching { sourceJson.decodeFromString<Map<String, String>>(storedRaw) }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }
        val merged = parsed.toMutableMap()
        extensionCustomEndpoint(id).takeIf { it.isNotBlank() && "customEndpoint" !in merged }?.let {
            merged["customEndpoint"] = it
        }
        extensionCustomEndpointApiKey(id).takeIf { it.isNotBlank() && "customEndpointApiKey" !in merged }?.let {
            merged["customEndpointApiKey"] = it
        }
        return merged
    }

    fun saveExtensionSettingsMap(extId: String, values: Map<String, String>) {
        val id = extId.trim()
        val cleaned = values.entries
            .mapNotNull { (k, v) -> k.trim().takeIf(String::isNotEmpty)?.let { key -> key to v } }
            .toMap()
        saveString("byo_ext_settings_$id", sourceJson.encodeToString(cleaned))
        cleaned["customEndpoint"]?.let { saveString("byo_ext_endpoint_$id", it.trim()) }
        cleaned["customEndpointApiKey"]?.let { saveString("byo_ext_apikey_$id", it.trim()) }
    }

    fun extensionSettingsJson(extId: String): String =
        DesktopExtensionBridge.buildSettingsJson(
            extensionCustomEndpoint(extId),
            extensionCustomEndpointApiKey(extId),
            extraSettings = extensionSettingsMap(extId),
        )

    /** Whether YouTube Music serves live streams directly instead of racing add-ons/extensions. */
    fun streamPrimaryYouTube(): Boolean =
        preferences.getBoolean(KEY_STREAM_PRIMARY_YOUTUBE, true)

    fun setStreamPrimaryYouTube(enabled: Boolean) {
        preferences.putBoolean(KEY_STREAM_PRIMARY_YOUTUBE, enabled)
        runCatching { preferences.flush() }
    }

    /** The single module URL older desktop builds stored, as a source entry. */
    private fun migrateLegacySources(): List<DesktopSourceConfig> {
        val legacyUrl = string(KEY_MODULE_INDEX_URL).trim()
        if (legacyUrl.isBlank()) return emptyList()
        return listOf(
            DesktopSourceConfig(
                id = "custom-module",
                kind = DesktopSourceKind.CUSTOM_MODULE,
                baseUrl = legacyUrl,
                enabled = sourceEnabled("module"),
            ),
        )
    }

    private fun readSongs(key: String): List<Song> = readLines(key).mapNotNull(::decodeSong)

    private fun writeSongs(key: String, songs: List<Song>) =
        writeLines(key, songs.map(::encodeSong))

    internal fun readLines(key: String): List<String> =
        DesktopPreferenceChunks.read(preferences, key).orEmpty()
            .split('\n')
            .filter(String::isNotBlank)

    internal fun writeLines(key: String, lines: List<String>) =
        DesktopPreferenceChunks.write(preferences, key, lines.joinToString("\n"))

    private fun encodeSong(song: Song): String = Companion.encodeSongFields(song)

    private fun decodeSong(value: String): Song? = Companion.decodeSongFields(value)

    private fun decodePlaylist(value: String): DesktopPlaylist? {
        val fields = value.split(PLAYLIST_DELIMITER)
        if (fields.size < 3) return null
        val id = decode(fields[0]).ifBlank { return null }
        val title = decode(fields[1]).ifBlank { return null }
        val songs = fields[2].split(SONG_DELIMITER).filter(String::isNotBlank).mapNotNull(::decodeSong)
        return DesktopPlaylist(id, title, songs)
    }

    internal companion object {
        private val asyncQueueLock = Any()
        private val asyncWriteLock = Any()
        private val pendingWrites = LinkedHashMap<Pair<Preferences, String>, () -> Unit>()
        private val ioExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "BitChord-persistence-io").apply { isDaemon = true }
        }

        init {
            runCatching {
                Runtime.getRuntime().addShutdownHook(Thread({ flushPending() }, "BitChord-persistence-shutdown"))
            }
        }

        fun enqueueWrite(preferences: Preferences, key: String, block: () -> Unit) {
            synchronized(asyncQueueLock) {
                pendingWrites[preferences to key] = block
            }
            runCatching { ioExecutor.execute(::drainPending) }
        }

        fun flushPending() {
            drainPending()
            runCatching {
                ioExecutor.submit(::drainPending).get(3, TimeUnit.SECONDS)
            }
        }

        private fun drainPending() {
            synchronized(asyncWriteLock) {
                while (true) {
                    val next = synchronized(asyncQueueLock) {
                        val iter = pendingWrites.entries.iterator()
                        if (!iter.hasNext()) {
                            null
                        } else {
                            val entry = iter.next().value
                            iter.remove()
                            entry
                        }
                    } ?: break
                    runCatching { next() }
                }
            }
        }

        fun encode(value: String): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(StandardCharsets.UTF_8))

        fun decode(value: String): String =
            runCatching { String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8) }.getOrDefault("")

        fun decodeSongFields(value: String): Song? {
            val fields = value.split(DELIMITER).map(::decode)
            if (fields.size < 10 || fields[0].isBlank()) return null
            val isVideo = fields.getOrNull(10)?.toBooleanStrictOrNull() ?: false
            val sourceType = fields.getOrNull(19)?.takeIf(String::isNotBlank)?.let { raw ->
                PlaybackSourceType.entries.firstOrNull { it.name == raw }
            }
            return Song(
                videoId = fields[0],
                title = fields[1],
                artist = fields[2],
                thumbnailUrl = fields[3].ifBlank { null },
                durationText = fields[4].ifBlank { null },
                artistId = fields[5].ifBlank { null },
                albumId = fields[6].ifBlank { null },
                albumName = fields[7].ifBlank { null },
                localUri = fields[8].ifBlank { null },
                localPath = fields[9].ifBlank { null },
                isVideo = isVideo,
                isVideoOrigin = fields.getOrNull(11)?.toBooleanStrictOrNull() ?: isVideo,
                setVideoId = fields.getOrNull(12)?.ifBlank { null },
                queueTier = if (fields.getOrNull(13)?.toBooleanStrictOrNull() == true) QueueTier.AUTOPLAY else QueueTier.CONTEXT,
                localDateAddedSeconds = fields.getOrNull(14)?.toLongOrNull(),
                localDateModifiedSeconds = fields.getOrNull(15)?.toLongOrNull(),
                sourceQuality = fields.getOrNull(16)?.ifBlank { null },
                isExplicit = fields.getOrNull(17)?.toBooleanStrictOrNull(),
                playbackSource = fields.getOrNull(18)?.ifBlank { null },
                playbackSourceType = sourceType,
                playbackSourceId = fields.getOrNull(20)?.ifBlank { null },
                trackNumber = fields.getOrNull(21)?.toIntOrNull(),
                sourceHiRes = fields.getOrNull(22)?.toBooleanStrictOrNull() ?: false,
            )
        }

        fun encodeSongFields(song: Song): String = listOf(
            song.videoId,
            song.title,
            song.artist,
            song.thumbnailUrl.orEmpty(),
            song.durationText.orEmpty(),
            song.artistId.orEmpty(),
            song.albumId.orEmpty(),
            song.albumName.orEmpty(),
            song.localUri.orEmpty(),
            song.localPath.orEmpty(),
            song.isVideo.toString(),
            song.isVideoOrigin.toString(),
            song.setVideoId.orEmpty(),
            song.fromAutoplay.toString(),
            song.localDateAddedSeconds?.toString().orEmpty(),
            song.localDateModifiedSeconds?.toString().orEmpty(),
            song.sourceQuality.orEmpty(),
            song.isExplicit?.toString().orEmpty(),
            song.playbackSource.orEmpty(),
            song.playbackSourceType?.name.orEmpty(),
            song.playbackSourceId.orEmpty(),
            song.trackNumber?.toString().orEmpty(),
            song.sourceHiRes.toString(),
        ).joinToString(DELIMITER, transform = ::encode)

        fun encodePlaylistLine(playlist: DesktopPlaylist): String = listOf(
            encode(playlist.id),
            encode(playlist.title),
            playlist.songs.joinToString(SONG_DELIMITER, transform = ::encodeSongFields),
        ).joinToString(PLAYLIST_DELIMITER)

        const val KEY_LIKED_IDS = "liked_ids"
        const val KEY_DISLIKED_IDS = "disliked_ids"
        const val KEY_HISTORY = "history"
        const val KEY_QUEUE = "queue"
        const val KEY_DOWNLOADS = "downloads"
        const val KEY_AUTO_DOWNLOAD_LIKED = "auto_download_liked"
        const val KEY_DOWNLOAD_AUTO_SWITCH = "download_auto_switch"
        const val KEY_PLAYLISTS = "playlists"
        const val KEY_MODULE_INDEX_URL = "module_index_url"
        private const val KEY_ORIGINAL_VERSIONS = "original_versions"
        private const val KEY_AUDIO_QUALITY = "audio_quality"
        private const val KEY_AUDIO_QUALITY_RUNGS = "audio_quality_rungs"
        const val KEY_SOURCE_CONFIGS = "source_configs"
        const val KEY_SOURCE_CONFIGS_PROTECTED = "source_configs_dpapi_v1"
        private const val LEGACY_SEEDED_ADDON_ID = "bitchord-desktop-addon"
        const val KEY_EXTENSION_REPOS = "byo_extension_repos"
        const val KEY_STREAM_PRIMARY_YOUTUBE = "stream_primary_youtube"
        const val KEY_DOWNLOAD_INCLUDE_LYRICS = "download_include_lyrics"
        const val MAX_HISTORY = 100
        const val MAX_QUEUE = 200
        const val DELIMITER = "|"
        const val PLAYLIST_DELIMITER = "#"
        const val SONG_DELIMITER = ";"
    }
}

data class DesktopPlaylist(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val songs: List<Song> = emptyList(),
)

private fun DesktopPlaylist.toPreferenceLine(): String = DesktopPersistence.encodePlaylistLine(this)
