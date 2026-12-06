package com.music.bitchord.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/**
 * Portable JSON backup & restore of desktop library, listening stats, and non-credential settings,
 * with bidirectional compatibility for BitChord Mobile backup files.
 */
internal object DesktopBackup {

    private const val APP_TAG = "bitchord"
    private const val PLATFORM_TAG = "desktop"
    private const val MOBILE_PLATFORM_TAG = "mobile"
    private const val SCHEMA_VERSION = 1
    private val MOBILE_MONTH_REGEX = Regex("""\d{4}-\d{2}""")

    private val prettyJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val compactJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    /** Keys exported safely (excluding tokens, cookies, DPAPI secrets, and Drive grants). */
    private val BOOLEAN_KEYS = listOf(
        "autoplay",
        "automix",
        "automix_on_skip",
        "auto_download_liked",
        "shuffle",
        "tray_icon",
        "close_to_tray",
        "spatial_audio",
        "dolby_atmos",
        "skip_silence",
        "smart_version_alignment",
        "legacy_mesh_gradient",
        "animated_canvas",
        "animated_artist_banner",
        "show_nerd_stats",
        "full_bleed_artwork",
        "show_total_duration",
        "show_best_part",
        "replay_genres",
        "automix_art_transition",
        "automix_mini_art_transition",
        "dont_repeat_suggestions",
        "hide_lyrics_preview",
        DesktopAppearanceSettings.KEY_AUTO_HIDE_LYRICS_IN_VIDEO,
        "swipe_back_gesture",
        "ambient_backdrop",
        "reduce_animation",
        "smooth_transitions",
        "reduce_dynamic_blur",
        "disable_blend_effects",
        "liquid_glass",
        "glass_click_animations",
        "glass_performance",
        "high_performance_mode",
        "hide_volume_bar",
        "use_custom_title_bar",
        DesktopLyricsClient.KEY_SYNCED_LYRICS,
        DesktopLyricsClient.KEY_LYRICS_BLUR,
        DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES,
        DesktopLocalMusic.KEY_FILTER_NON_MUSIC_AUDIO,
        DesktopPersistence.KEY_DOWNLOAD_AUTO_SWITCH,
    )

    private val STRING_KEYS = listOf(
        "automix_performance",
        "automix_phrase_bars",
        "repeat_mode",
        "playback_speed",
        "crossfade_seconds",
        "download_quality",
        "output_precision",
        "audio_quality",
        "theme_mode",
        "liquid_glass_level",
        "ambient_backdrop",
        "ambient_backdrop_style",
        "performance_refresh_rate",
        "last_player_screen",
        "app_language",
        "translation_language",
        DesktopLyricsClient.KEY_LYRICS_ORDER,
        DesktopLyricsClient.KEY_LYRICS_SOURCES,
        DesktopLyricsClient.KEY_LYRICS_SOURCES_SEEN,
    )

    private val INT_KEYS = listOf(
        "lyrics_offset_ms",
        "liquid_glass_rainbow_scale",
        "liquid_glass_outline_reflection_scale",
    )

    @Serializable
    data class BackupPlaylist(
        val id: String,
        val title: String,
        val songsEncoded: List<String> = emptyList(),
    )

    @Serializable
    data class MobilePrefValue(
        val type: String = "",
        val value: String? = null,
        val values: List<String> = emptyList(),
    )

    @Serializable
    data class MobileNameEntry(
        val name: String = "",
        val sub: String? = null,
        val art: String? = null,
        val id: String? = null,
        val ms: Long = 0L,
        val plays: Int = 0,
        val key: String? = null,
    )

    @Serializable
    data class MobileTrackEntry(
        val id: String = "",
        val title: String = "",
        val artist: String = "",
        val album: String? = null,
        val albumId: String? = null,
        val artistId: String? = null,
        val art: String? = null,
        val ms: Long = 0L,
        val plays: Int = 0,
        val last: Long = 0L,
    )

    @Serializable
    data class MobileStoredBucket(
        val version: Int = 1,
        val month: String = "",
        val tracks: List<MobileTrackEntry> = emptyList(),
        val artists: List<MobileNameEntry> = emptyList(),
        val albums: List<MobileNameEntry> = emptyList(),
        val hours: List<Long> = emptyList(),
        val days: Map<Int, Long> = emptyMap(),
    )

    @Serializable
    data class MobileBackupFile(
        val app: String = APP_TAG,
        val version: Int = SCHEMA_VERSION,
        val versionName: String = "",
        val exportedAt: String = "",
        val settings: Map<String, MobilePrefValue> = emptyMap(),
        val listening: List<MobileStoredBucket> = emptyList(),
    )

    @Serializable
    data class BackupFile(
        val app: String = APP_TAG,
        val platform: String = PLATFORM_TAG,
        val schemaVersion: Int = SCHEMA_VERSION,
        val versionName: String = "",
        val exportedAt: String = "",
        val booleans: Map<String, Boolean> = emptyMap(),
        val strings: Map<String, String> = emptyMap(),
        val ints: Map<String, Int> = emptyMap(),
        val likedIds: List<String> = emptyList(),
        val dislikedIds: List<String> = emptyList(),
        val historyEncoded: List<String> = emptyList(),
        val playlists: List<BackupPlaylist> = emptyList(),
        val originalVersionIds: List<String> = emptyList(),
        val listening: List<DesktopListeningStats.BackupBucket> = emptyList(),
        @Transient val fromMobile: Boolean = false,
        @Transient val rawMobileSettings: Map<String, MobilePrefValue> = emptyMap(),
    )

    data class Summary(
        val months: Int,
        val playlists: Int,
        val likedCount: Int,
        val settingsCount: Int,
        val fromVersion: String,
        val exportedAt: String,
        val fromMobile: Boolean = false,
    )

    fun suggestedFilename(): String {
        val date = DateTimeFormatter.ofPattern("yyyy-MM-dd")
            .format(Instant.now().atZone(ZoneId.systemDefault()))
        return "bitchord-backup-$date.json"
    }

    fun suggestedMobileFilename(): String {
        val date = DateTimeFormatter.ofPattern("yyyy-MM-dd")
            .format(Instant.now().atZone(ZoneId.systemDefault()))
        return "bitchord-mobile-backup-$date.json"
    }

    fun captureSnapshot(
        persistence: DesktopPersistence = DesktopPersistence(),
        versionName: String = DesktopSystemInfo.appVersion,
    ): BackupFile {
        val prefs = persistence.preferences
        val booleans = LinkedHashMap<String, Boolean>()
        for (key in BOOLEAN_KEYS) {
            if (prefs.get(key, null) != null) {
                booleans[key] = prefs.getBoolean(key, false)
            }
        }
        val strings = LinkedHashMap<String, String>()
        for (key in STRING_KEYS) {
            val value = DesktopPreferenceChunks.read(prefs, key)
            if (value != null) strings[key] = value
        }
        val ints = LinkedHashMap<String, Int>()
        for (key in INT_KEYS) {
            if (prefs.get(key, null) != null) {
                ints[key] = prefs.getInt(key, 0)
            }
        }
        return BackupFile(
            app = APP_TAG,
            platform = PLATFORM_TAG,
            schemaVersion = SCHEMA_VERSION,
            versionName = versionName,
            exportedAt = Instant.now().toString(),
            booleans = booleans,
            strings = strings,
            ints = ints,
            likedIds = persistence.likedIds().toList(),
            dislikedIds = persistence.dislikedIds().toList(),
            historyEncoded = persistence.history().map(DesktopPersistence::encodeSongFields),
            playlists = persistence.playlists().map { pl ->
                BackupPlaylist(
                    id = pl.id,
                    title = pl.title,
                    songsEncoded = pl.songs.map(DesktopPersistence::encodeSongFields),
                )
            },
            originalVersionIds = persistence.originalVersionIds().toList(),
            listening = DesktopListeningStats.exportBackupBuckets(),
        )
    }

    fun applySnapshot(
        file: BackupFile,
        persistence: DesktopPersistence = DesktopPersistence(),
        importListening: (List<DesktopListeningStats.BackupBucket>) -> Unit = DesktopListeningStats::importBackupBuckets,
    ): Summary {
        require(file.app == APP_TAG) { "That backup is not from BitChord" }
        require(file.schemaVersion <= SCHEMA_VERSION) {
            "That backup was created by a newer version of BitChord"
        }
        if (file.fromMobile) {
            val appliedPrefs = applyMobileSettings(file.rawMobileSettings, persistence)
            importListening(file.listening)
            return Summary(
                months = file.listening.size,
                playlists = 0,
                likedCount = 0,
                settingsCount = appliedPrefs,
                fromVersion = file.versionName,
                exportedAt = file.exportedAt,
                fromMobile = true,
            )
        }
        val prefs = persistence.preferences
        file.booleans.forEach { (key, value) ->
            if (key in BOOLEAN_KEYS) prefs.putBoolean(key, value)
        }
        file.strings.forEach { (key, value) ->
            if (key in STRING_KEYS) DesktopPreferenceChunks.write(prefs, key, value)
        }
        file.ints.forEach { (key, value) ->
            if (key in INT_KEYS) prefs.putInt(key, value)
        }

        persistence.saveLikedIds(file.likedIds.filter(String::isNotBlank).toSet())
        persistence.saveDislikedIds(file.dislikedIds.filter(String::isNotBlank).toSet())
        persistence.saveHistory(file.historyEncoded.mapNotNull(DesktopPersistence::decodeSongFields))
        persistence.savePlaylists(
            file.playlists.mapNotNull { pl ->
                if (pl.id.isBlank() || pl.title.isBlank()) null
                else DesktopPlaylist(
                    id = pl.id,
                    title = pl.title,
                    songs = pl.songsEncoded.mapNotNull(DesktopPersistence::decodeSongFields),
                )
            },
        )
        persistence.saveOriginalVersionIds(file.originalVersionIds.filter(String::isNotBlank).toSet())
        importListening(file.listening)
        runCatching { prefs.flush() }

        // Refresh observable singleton settings right away where applicable.
        refreshSingletonSettings(persistence)

        return Summary(
            months = file.listening.size,
            playlists = file.playlists.size,
            likedCount = file.likedIds.size,
            settingsCount = file.booleans.size + file.strings.size + file.ints.size,
            fromVersion = file.versionName,
            exportedAt = file.exportedAt,
        )
    }

    /**
     * Captures listening stats and compatible non-credential settings in the BitChord Mobile
     * [MobileBackupFile] schema so exported files restore cleanly on Android.
     */
    fun captureMobileSnapshot(
        persistence: DesktopPersistence = DesktopPersistence(),
        versionName: String = DesktopSystemInfo.appVersion,
        buckets: List<DesktopListeningStats.BackupBucket> = DesktopListeningStats.exportBackupBuckets(),
    ): MobileBackupFile {
        val desktop = captureSnapshot(persistence = persistence, versionName = versionName)
        return MobileBackupFile(
            app = APP_TAG,
            version = SCHEMA_VERSION,
            versionName = versionName,
            exportedAt = desktop.exportedAt,
            settings = exportMobileSettings(desktop.booleans, desktop.strings, desktop.ints),
            listening = buckets.mapNotNull(::toMobileStoredBucket),
        )
    }

    internal fun exportMobileSettings(
        booleans: Map<String, Boolean>,
        strings: Map<String, String>,
        ints: Map<String, Int>,
    ): Map<String, MobilePrefValue> {
        val out = LinkedHashMap<String, MobilePrefValue>()
        booleans.forEach { (key, value) ->
            val mobileKey = when (key) {
                "automix" -> "smart_fade_enabled"
                "shuffle" -> "shuffle_enabled"
                "auto_download_liked" -> "download_liked_songs"
                DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES -> "prioritize_syllable_sync"
                "tray_icon", "close_to_tray", "use_custom_title_bar",
                "smooth_transitions", "glass_click_animations", "ambient_backdrop",
                DesktopAppearanceSettings.KEY_AUTO_HIDE_LYRICS_IN_VIDEO, "swipe_back_gesture",
                -> null
                else -> key
            }
            if (mobileKey != null) {
                out[mobileKey] = MobilePrefValue(type = "bool", value = value.toString())
            }
        }
        strings.forEach { (key, value) ->
            when (key) {
                "playback_speed" -> value.toFloatOrNull()?.let {
                    out["playback_speed"] = MobilePrefValue(type = "float", value = it.toString())
                }
                "crossfade_seconds" -> value.toIntOrNull()?.let {
                    out["crossfade_seconds"] = MobilePrefValue(type = "int", value = it.toString())
                }
                "performance_refresh_rate" -> value.toIntOrNull()?.let {
                    out["performance_refresh_rate"] = MobilePrefValue(type = "int", value = it.toString())
                }
                "repeat_mode" -> {
                    val code = when (value.uppercase(Locale.ROOT)) {
                        "ONE" -> 1
                        "ALL" -> 2
                        else -> 0
                    }
                    out["repeat_mode"] = MobilePrefValue(type = "int", value = code.toString())
                }
                "audio_quality" -> {
                    out["audio_quality"] = MobilePrefValue(type = "string", value = value)
                    out["audio_quality_wifi"] = MobilePrefValue(type = "string", value = value)
                    out["audio_quality_cellular"] = MobilePrefValue(type = "string", value = value)
                }
                "automix_performance" -> {
                    val mobileValue = if (value.equals(DesktopAutomixPerformanceMode.LITE.name, ignoreCase = true)) {
                        "EFFICIENT"
                    } else {
                        value
                    }
                    out["automix_performance_mode"] = MobilePrefValue(type = "string", value = mobileValue)
                }
                "download_quality" ->
                    out["audio_quality_download"] = MobilePrefValue(type = "string", value = value)
                "output_precision" ->
                    out["output_pcm_mode"] = MobilePrefValue(type = "string", value = value)
                "automix_phrase_bars", "app_language", "ambient_backdrop",
                "ambient_backdrop_style", "liquid_glass_level",
                -> Unit
                else -> out[key] = MobilePrefValue(type = "string", value = value)
            }
        }
        ints.forEach { (key, value) ->
            if (key == "lyrics_offset_ms") {
                out["lyrics_offset_ms"] = MobilePrefValue(type = "int", value = value.toString())
            }
        }
        return out
    }

    internal fun toMobileStoredBucket(bucket: DesktopListeningStats.BackupBucket): MobileStoredBucket? {
        val month = bucket.month
            .takeIf { it != DesktopListeningStats.LEGACY_MONTH && runCatching { YearMonth.parse(it) }.isSuccess }
            ?: return null
        val decodedTracks = bucket.tracks.mapNotNull { entry ->
            val song = DesktopPersistence.decodeSongFields(entry.songEncoded) ?: return@mapNotNull null
            song to entry
        }
        val tracks = decodedTracks.map { (song, entry) ->
            MobileTrackEntry(
                id = song.videoId,
                title = song.title,
                artist = song.artist,
                album = song.albumName,
                albumId = song.albumId,
                art = song.thumbnailUrl,
                ms = entry.listenedMs.coerceAtLeast(0L),
                plays = entry.plays.coerceAtLeast(0),
            )
        }
        val artists = decodedTracks
            .mapNotNull { (song, entry) ->
                val lead = DesktopListeningStats.primaryArtist(song.artist)
                if (lead.isBlank()) null else Triple(lead, song, entry)
            }
            .groupBy { (lead, _, _) -> lead.lowercase(Locale.ROOT) }
            .map { (key, group) ->
                val lead = group.first().first
                val topArt = group.maxByOrNull { it.third.listenedMs }?.second?.thumbnailUrl
                MobileNameEntry(
                    name = lead,
                    art = topArt,
                    ms = group.sumOf { it.third.listenedMs.coerceAtLeast(0L) },
                    plays = group.sumOf { it.third.plays.coerceAtLeast(0) },
                    key = key,
                )
            }
        val albums = decodedTracks
            .mapNotNull { (song, entry) ->
                val album = song.albumName?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                val lead = DesktopListeningStats.primaryArtist(song.artist)
                val key = song.albumId?.takeIf(String::isNotBlank)
                    ?: "${album.lowercase(Locale.ROOT)}|${lead.lowercase(Locale.ROOT)}"
                Triple(key, song, entry)
            }
            .groupBy { it.first }
            .map { (key, group) ->
                val leadSong = group.maxByOrNull { it.third.listenedMs }?.second ?: group.first().second
                val leadArtist = DesktopListeningStats.primaryArtist(leadSong.artist)
                MobileNameEntry(
                    name = leadSong.albumName.orEmpty(),
                    sub = leadArtist.ifBlank { null },
                    art = leadSong.thumbnailUrl,
                    id = leadSong.albumId,
                    ms = group.sumOf { it.third.listenedMs.coerceAtLeast(0L) },
                    plays = group.sumOf { it.third.plays.coerceAtLeast(0) },
                    key = key,
                )
            }
        val days = LinkedHashMap<Int, Long>()
        val monthPrefix = "$month-"
        bucket.days.forEach { (dateKey, ms) ->
            if (ms > 0L && dateKey.startsWith(monthPrefix)) {
                val day = dateKey.removePrefix(monthPrefix).toIntOrNull()
                if (day != null && day in 1..31) {
                    days[day] = (days[day] ?: 0L) + ms
                }
            }
        }
        return MobileStoredBucket(
            version = SCHEMA_VERSION,
            month = month,
            tracks = tracks,
            artists = artists,
            albums = albums,
            hours = List(24) { bucket.hours.getOrElse(it) { 0L }.coerceAtLeast(0L) },
            days = days,
        )
    }

    internal fun convertMobileBucket(raw: MobileStoredBucket): DesktopListeningStats.BackupBucket? {
        val month = raw.month.takeIf(String::isNotBlank) ?: return null
        val tracks = raw.tracks.mapNotNull { t ->
            if (t.id.isBlank()) return@mapNotNull null
            val song = com.music.bitchord.data.model.Song(
                videoId = t.id,
                title = t.title,
                artist = t.artist,
                thumbnailUrl = t.art,
                albumName = t.album,
                albumId = t.albumId,
            )
            DesktopListeningStats.BackupTrack(
                songEncoded = DesktopPersistence.encodeSongFields(song),
                listenedMs = t.ms.coerceAtLeast(0L),
                plays = t.plays.coerceAtLeast(0),
            )
        }
        val days = buildMap {
            if (MOBILE_MONTH_REGEX.matches(month)) {
                raw.days.forEach { (dayInt, ms) ->
                    if (dayInt in 1..31 && ms > 0L) {
                        put("$month-${dayInt.toString().padStart(2, '0')}", ms)
                    }
                }
            }
        }
        return DesktopListeningStats.BackupBucket(
            month = month,
            tracks = tracks,
            hours = raw.hours.take(24),
            days = days,
        )
    }

    internal fun applyMobileSettings(
        settings: Map<String, MobilePrefValue>,
        persistence: DesktopPersistence = DesktopPersistence(),
    ): Int {
        val booleans = LinkedHashMap<String, Boolean>()
        val strings = LinkedHashMap<String, String>()
        val ints = LinkedHashMap<String, Int>()
        settings.forEach { (key, pref) ->
            when (pref.type) {
                "bool" -> pref.value?.toBooleanStrictOrNull()?.let { v ->
                    val desktopKey = when (key) {
                        "smart_fade_enabled" -> "automix"
                        "shuffle_enabled" -> "shuffle"
                        "download_liked_songs" -> "auto_download_liked"
                        "prioritize_syllable_sync" -> DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES
                        else -> key
                    }
                    booleans[desktopKey] = v
                }
                "string" -> pref.value?.let { v ->
                    val desktopKey = when (key) {
                        "automix_performance_mode" -> "automix_performance"
                        "audio_quality_download" -> "download_quality"
                        "output_pcm_mode" -> "output_precision"
                        "audio_quality_wifi" -> "audio_quality"
                        else -> key
                    }
                    if (key == "audio_quality_wifi" && strings.containsKey("audio_quality")) return@let
                    strings[desktopKey] = v
                }
                "int" -> pref.value?.toIntOrNull()?.let { v ->
                    when (key) {
                        "crossfade_seconds" -> strings["crossfade_seconds"] = v.coerceIn(0, 12).toString()
                        "performance_refresh_rate" -> strings["performance_refresh_rate"] = v.toString()
                        "repeat_mode" -> strings["repeat_mode"] = when (v) {
                            1 -> "ONE"
                            2 -> "ALL"
                            else -> "OFF"
                        }
                        else -> ints[key] = v
                    }
                }
                "float" -> pref.value?.toFloatOrNull()?.let { v ->
                    if (key == "playback_speed") {
                        strings["playback_speed"] = v.coerceIn(0.25f, 3.0f).toString()
                    }
                }
            }
        }
        return applyMobilePreferences(booleans, strings, ints, persistence)
    }

    /**
     * Applies compatible non-credential preferences exported from a BitChord Mobile device
     * manifest, returning how many settings matched desktop's allowlist.
     */
    fun applyMobilePreferences(
        booleans: Map<String, Boolean>,
        strings: Map<String, String>,
        ints: Map<String, Int>,
        persistence: DesktopPersistence = DesktopPersistence(),
    ): Int {
        val prefs = persistence.preferences
        var applied = 0
        booleans.forEach { (key, value) ->
            if (key in BOOLEAN_KEYS) {
                prefs.putBoolean(key, value)
                applied++
            }
        }
        strings.forEach { (key, value) ->
            if (key in STRING_KEYS) {
                DesktopPreferenceChunks.write(prefs, key, value)
                applied++
            }
        }
        ints.forEach { (key, value) ->
            if (key in INT_KEYS) {
                prefs.putInt(key, value)
                applied++
            }
        }
        runCatching { prefs.flush() }
        refreshSingletonSettings(persistence)
        return applied
    }

    private fun refreshSingletonSettings(persistence: DesktopPersistence) {
        DesktopAppearanceSettings.setSwipeBackGesture(
            persistence.boolean("swipe_back_gesture", true),
        )
        DesktopAppearanceSettings.setHideLyricsPreview(
            persistence.boolean("hide_lyrics_preview", false),
        )
        DesktopAppearanceSettings.setAutoHideLyricsInVideo(
            persistence.boolean(DesktopAppearanceSettings.KEY_AUTO_HIDE_LYRICS_IN_VIDEO, true),
        )
        DesktopAppearanceSettings.setAmbientBackdrop(
            persistence.boolean(
                DesktopAppearanceSettings.KEY_AMBIENT_BACKDROP,
                DesktopAppearanceSettings.ambientBackdrop.value,
            ),
        )
        DesktopAppearanceSettings.setAmbientBackdropStyle(
            DesktopAmbientBackdropStyle.stored(
                persistence.string(
                    DesktopAppearanceSettings.KEY_AMBIENT_BACKDROP_STYLE,
                    DesktopAmbientBackdropStyle.MESH.name,
                ),
            ),
        )
    }

    fun encodeJsonBytes(snapshot: BackupFile, pretty: Boolean): ByteArray {
        val serializer = BackupFile.serializer()
        val text = (if (pretty) prettyJson else compactJson).encodeToString(serializer, snapshot)
        return text.encodeToByteArray()
    }

    /**
     * Strips volatile metadata (`exportedAt`, `versionName`) and sorts map/bucket order so
     * two snapshots holding identical library, listening, and settings state hash identically.
     */
    fun canonicalSnapshot(snapshot: BackupFile): BackupFile = snapshot.copy(
        versionName = "",
        exportedAt = "",
        booleans = snapshot.booleans.toSortedMap(),
        strings = snapshot.strings.toSortedMap(),
        ints = snapshot.ints.toSortedMap(),
        listening = snapshot.listening
            .sortedBy { it.month }
            .map { bucket ->
                bucket.copy(
                    tracks = bucket.tracks.sortedBy { it.songEncoded },
                    days = bucket.days.toSortedMap(),
                )
            },
    )

    /** Returns the deterministic SHA-256 content digest of [snapshot]. */
    fun contentHash(snapshot: BackupFile): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(encodeJsonBytes(canonicalSnapshot(snapshot), pretty = false))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun encodeMobileJsonBytes(snapshot: MobileBackupFile, pretty: Boolean): ByteArray {
        val serializer = MobileBackupFile.serializer()
        val text = (if (pretty) prettyJson else compactJson).encodeToString(serializer, snapshot)
        return text.encodeToByteArray()
    }

    fun decodeJsonBytes(bytes: ByteArray): BackupFile {
        val text = bytes.decodeToString()
        val root = runCatching { prettyJson.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: error("That file does not look like a BitChord backup")
        val app = root["app"]?.jsonPrimitive?.contentOrNull
            ?: error("That file does not look like a BitChord backup")
        require(app == APP_TAG) { "That backup is from another app" }

        val hasSchemaVersion = "schemaVersion" in root
        val hasDesktopPayload = "booleans" in root ||
            "strings" in root ||
            "ints" in root ||
            "playlists" in root ||
            "likedIds" in root ||
            root["platform"]?.jsonPrimitive?.contentOrNull == PLATFORM_TAG
        val isMobilePayload = !hasSchemaVersion &&
            !hasDesktopPayload &&
            ("settings" in root || "version" in root)

        if (isMobilePayload) {
            val parsed = runCatching { prettyJson.decodeFromString(MobileBackupFile.serializer(), text) }
                .getOrElse { error("That file does not look like a BitChord backup") }
            require(parsed.app == APP_TAG) { "That backup is from another app" }
            require(parsed.version <= SCHEMA_VERSION) {
                "That backup was written by a newer version of BitChord"
            }
            return BackupFile(
                app = parsed.app,
                platform = MOBILE_PLATFORM_TAG,
                schemaVersion = parsed.version,
                versionName = parsed.versionName,
                exportedAt = parsed.exportedAt,
                listening = parsed.listening.mapNotNull(::convertMobileBucket),
                fromMobile = true,
                rawMobileSettings = parsed.settings,
            )
        }

        val parsed = runCatching { prettyJson.decodeFromString(BackupFile.serializer(), text) }
            .getOrElse { error("That file does not look like a BitChord backup") }
        require(parsed.app == APP_TAG) { "That backup is from another app" }
        require(parsed.schemaVersion <= SCHEMA_VERSION) {
            "That backup was written by a newer version of BitChord"
        }
        return parsed
    }

    fun gzip(raw: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(raw) }
        return out.toByteArray()
    }

    fun gunzip(compressed: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(compressed)).use { it.readBytes() }

    suspend fun exportToFile(target: File): Result<Summary> = withContext(Dispatchers.IO) {
        runCatching {
            val snapshot = captureSnapshot()
            val bytes = encodeJsonBytes(snapshot, pretty = true)
            target.writeBytes(bytes)
            Summary(
                months = snapshot.listening.size,
                playlists = snapshot.playlists.size,
                likedCount = snapshot.likedIds.size,
                settingsCount = snapshot.booleans.size + snapshot.strings.size + snapshot.ints.size,
                fromVersion = snapshot.versionName,
                exportedAt = snapshot.exportedAt,
            )
        }
    }

    suspend fun exportMobileToFile(target: File): Result<Summary> = withContext(Dispatchers.IO) {
        runCatching {
            val snapshot = captureMobileSnapshot()
            val bytes = encodeMobileJsonBytes(snapshot, pretty = true)
            target.writeBytes(bytes)
            Summary(
                months = snapshot.listening.size,
                playlists = 0,
                likedCount = 0,
                settingsCount = snapshot.settings.size,
                fromVersion = snapshot.versionName,
                exportedAt = snapshot.exportedAt,
                fromMobile = true,
            )
        }
    }

    suspend fun importFromFile(source: File): Result<Summary> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = source.readBytes()
            val jsonBytes = if (raw.size >= 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()) {
                gunzip(raw)
            } else {
                raw
            }
            val parsed = decodeJsonBytes(jsonBytes)
            applySnapshot(parsed)
        }
    }

    fun chooseExportFile(defaultName: String = suggestedFilename()): File? = runCatching {
        val chooser = JFileChooser(File(System.getProperty("user.home"))).apply {
            dialogTitle = "Export BitChord Backup"
            selectedFile = File(System.getProperty("user.home"), defaultName)
            fileFilter = FileNameExtensionFilter("BitChord Backup (*.json)", "json")
        }
        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return null
        val picked = chooser.selectedFile ?: return null
        if (picked.name.endsWith(".json", ignoreCase = true)) picked else File(picked.parentFile, "${picked.name}.json")
    }.getOrNull()

    fun chooseImportFile(): File? = runCatching {
        val chooser = JFileChooser(File(System.getProperty("user.home"))).apply {
            dialogTitle = "Import BitChord Backup"
            fileFilter = FileNameExtensionFilter("BitChord Backup (*.json, *.json.gz)", "json", "gz")
        }
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return null
        chooser.selectedFile
    }.getOrNull()
}
