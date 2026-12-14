package com.music.bitchord.desktop

import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Path

@Serializable
internal data class DesktopExtensionRegistryEntry(
    val id: String = "",
    val name: String = "",
    @SerialName("display_name") val displayName: String = "",
    val version: String = "",
    val description: String = "",
    @SerialName("download_url") val downloadUrl: String = "",
    val sha256: String = "",
    val category: String = "",
    val tags: List<String> = emptyList(),
    @SerialName("icon_url") val iconUrl: String = "",
    val runtime: String = "",
    @SerialName("min_app_version") val minAppVersion: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
internal data class DesktopExtensionRegistry(
    val version: Int = 0,
    @SerialName("updated_at") val updatedAt: String = "",
    val extensions: List<DesktopExtensionRegistryEntry> = emptyList(),
)

@Serializable
internal data class DesktopExtensionSettingOption(
    val value: String = "",
    val label: String = "",
    val description: String = "",
)

@Serializable
internal data class DesktopExtensionSettingField(
    val key: String = "",
    val label: String = "",
    @SerialName("setting_type") val settingType: String = "string",
    val description: String = "",
    @SerialName("default_value") val defaultValue: String = "",
    val placeholder: String = "",
    val options: List<DesktopExtensionSettingOption> = emptyList(),
    val action: String = "",
    val required: Boolean = false,
    val secret: Boolean = false,
)

@Serializable
internal data class DesktopExtensionQualityOption(
    val id: String = "",
    val label: String = "",
    val description: String = "",
)

@Serializable
internal data class DesktopInstalledExtension(
    val id: String = "",
    val name: String = "",
    @SerialName("display_name") val displayName: String = "",
    val version: String = "",
    val description: String = "",
    val sha256: String = "",
    @SerialName("install_path") val installPath: String = "",
    @SerialName("has_signed_session") val hasSignedSession: Boolean = false,
    @SerialName("ext_types") val extTypes: List<String> = emptyList(),
    val capabilities: List<String> = emptyList(),
    @SerialName("settings_schema") val settingsSchema: List<DesktopExtensionSettingField> = emptyList(),
    @SerialName("quality_options") val qualityOptions: List<DesktopExtensionQualityOption> = emptyList(),
    @SerialName("requires_native_container_conversion") val requiresNativeContainerConversion: Boolean = false,
    @SerialName("url_handler_patterns") val urlHandlerPatterns: List<String> = emptyList(),
    @SerialName("search_enabled") val searchEnabled: Boolean = true,
    @SerialName("search_filters") val searchFilters: List<String> = emptyList(),
)

@Serializable
internal data class DesktopExtensionActionResult(
    val ok: Boolean = false,
    val message: String = "",
    @SerialName("session_cleared") val sessionCleared: Boolean = false,
    @SerialName("cache_cleared") val cacheCleared: Boolean = false,
)

@Serializable
internal data class DesktopExtensionTrack(
    val id: String = "",
    val name: String = "",
    val artists: String = "",
    @SerialName("album_name") val albumName: String = "",
    @SerialName("album_artist") val albumArtist: String = "",
    @SerialName("duration_ms") val durationMs: Long = 0L,
    @SerialName("cover_url") val coverUrl: String = "",
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("track_number") val trackNumber: Int = 0,
    @SerialName("total_tracks") val totalTracks: Int = 0,
    @SerialName("disc_number") val discNumber: Int = 0,
    @SerialName("total_discs") val totalDiscs: Int = 0,
    val genre: String = "",
    val composer: String = "",
    val comment: String = "",
    @SerialName("album_type") val albumType: String = "",
    val label: String = "",
    val copyright: String = "",
    val upc: String = "",
    @SerialName("external_urls") val externalUrls: String = "",
    @SerialName("provider_id") val providerId: String = "",
    val isrc: String = "",
    @SerialName("item_type") val itemType: String = "",
    @SerialName("quality_label") val qualityLabel: String = "",
    @SerialName("max_bit_depth") val maxBitDepth: Int = 0,
    @SerialName("max_sampling_rate") val maxSamplingRate: Double = 0.0,
    val hires: Boolean = false,
    @SerialName("audio_modes") val audioModes: String = "",
    @SerialName("has_atmos") val hasAtmos: Boolean = false,
)

@Serializable
internal data class DesktopExtensionAvailability(
    val available: Boolean = false,
    @SerialName("track_id") val trackId: String = "",
    val reason: String = "",
)

@Serializable
internal data class DesktopExtensionCatalogItem(
    val id: String = "",
    @SerialName("item_type") val itemType: String = "",
    val name: String = "",
    val artists: String = "",
    val owner: String = "",
    @SerialName("album_name") val albumName: String = "",
    @SerialName("album_id") val albumId: String = "",
    @SerialName("cover_url") val coverUrl: String = "",
    @SerialName("featured_cover_url") val featuredCoverUrl: String = "",
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("total_tracks") val totalTracks: Int = 0,
    @SerialName("album_type") val albumType: String = "",
    val description: String = "",
    @SerialName("external_urls") val externalUrls: String = "",
    @SerialName("provider_id") val providerId: String = "",
    @SerialName("duration_ms") val durationMs: Long = 0L,
    val track: DesktopExtensionTrack? = null,
)

@Serializable
internal data class DesktopExtensionHomeSection(
    val uri: String = "",
    val title: String = "",
    val layout: String = "",
    val items: List<DesktopExtensionCatalogItem> = emptyList(),
)

@Serializable
internal data class DesktopExtensionHomeFeed(
    val success: Boolean = false,
    val greeting: String = "",
    val error: String = "",
    val sections: List<DesktopExtensionHomeSection> = emptyList(),
)

@Serializable
internal data class DesktopExtensionAlbumDetail(
    val id: String = "",
    val name: String = "",
    val artists: String = "",
    @SerialName("artist_id") val artistId: String = "",
    @SerialName("cover_url") val coverUrl: String = "",
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("total_tracks") val totalTracks: Int = 0,
    @SerialName("album_type") val albumType: String = "",
    val label: String = "",
    val copyright: String = "",
    val genre: String = "",
    val description: String = "",
    @SerialName("external_urls") val externalUrls: String = "",
    @SerialName("provider_id") val providerId: String = "",
    val tracks: List<DesktopExtensionTrack> = emptyList(),
)

@Serializable
internal data class DesktopExtensionArtistDetail(
    val id: String = "",
    val name: String = "",
    @SerialName("image_url") val imageUrl: String = "",
    @SerialName("header_image") val headerImage: String = "",
    @SerialName("external_urls") val externalUrls: String = "",
    @SerialName("provider_id") val providerId: String = "",
    val albums: List<DesktopExtensionCatalogItem> = emptyList(),
    @SerialName("albums_next") val albumsNext: String = "",
    @SerialName("top_tracks") val topTracks: List<DesktopExtensionTrack> = emptyList(),
)

@Serializable
internal data class DesktopExtensionPlaylistDetail(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val owner: String = "",
    @SerialName("cover_url") val coverUrl: String = "",
    @SerialName("total_tracks") val totalTracks: Int = 0,
    @SerialName("external_urls") val externalUrls: String = "",
    @SerialName("provider_id") val providerId: String = "",
    val tracks: List<DesktopExtensionTrack> = emptyList(),
)

@Serializable
internal data class DesktopExtensionUrlResult(
    val success: Boolean = false,
    val error: String = "",
    @SerialName("item_type") val itemType: String = "",
    val track: DesktopExtensionTrack? = null,
    val album: DesktopExtensionAlbumDetail? = null,
    val artist: DesktopExtensionArtistDetail? = null,
    val playlist: DesktopExtensionPlaylistDetail? = null,
)

@Serializable
internal data class DesktopExtensionLyricsLine(
    @SerialName("start_time_ms") val startTimeMs: Long = -1L,
    @SerialName("end_time_ms") val endTimeMs: Long = -1L,
    val words: String = "",
)

@Serializable
internal data class DesktopExtensionLyricsResult(
    @SerialName("sync_type") val syncType: String = "",
    val instrumental: Boolean = false,
    @SerialName("plain_lyrics") val plainLyrics: String = "",
    val provider: String = "",
    val lines: List<DesktopExtensionLyricsLine> = emptyList(),
)

@Serializable
internal data class DesktopExtensionResolveRequest(
    val id: String = "",
    val isrc: String = "",
    val name: String = "",
    val artists: String = "",
    @SerialName("duration_ms") val durationMs: Long = 0L,
    @SerialName("album_name") val albumName: String = "",
    @SerialName("album_artist") val albumArtist: String = "",
    @SerialName("allow_fallback") val allowFallback: Boolean = true,
)

@Serializable
internal data class DesktopExtensionResolvedAudio(
    val mode: String = "",
    @SerialName("track_id") val trackId: String = "",
    @SerialName("stream_url") val streamUrl: String = "",
    val headers: Map<String, String> = emptyMap(),
    @SerialName("file_path") val filePath: String = "",
    @SerialName("verification_url") val verificationUrl: String = "",
    @SerialName("bit_depth") val bitDepth: Int = 0,
    @SerialName("sample_rate") val sampleRate: Int = 0,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    @SerialName("duration_ms") val durationMs: Long = 0L,
    @SerialName("output_extension") val outputExtension: String = "",
    @SerialName("audio_codec") val audioCodec: String = "",
    @SerialName("album_artist") val albumArtist: String = "",
    @SerialName("track_number") val trackNumber: Int = 0,
    @SerialName("total_tracks") val totalTracks: Int = 0,
    @SerialName("disc_number") val discNumber: Int = 0,
    @SerialName("total_discs") val totalDiscs: Int = 0,
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("cover_url") val coverUrl: String = "",
    val genre: String = "",
    val composer: String = "",
    val comment: String = "",
    @SerialName("album_type") val albumType: String = "",
    val label: String = "",
    val copyright: String = "",
    val upc: String = "",
    @SerialName("external_urls") val externalUrls: String = "",
    @SerialName("provider_id") val providerId: String = "",
    val isrc: String = "",
)

@Serializable
internal data class DesktopExtensionAudioTagPayload(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    @SerialName("album_artist") val albumArtist: String = "",
    @SerialName("track_number") val trackNumber: Int = 0,
    @SerialName("total_tracks") val totalTracks: Int = 0,
    @SerialName("disc_number") val discNumber: Int = 0,
    @SerialName("total_discs") val totalDiscs: Int = 0,
    @SerialName("release_date") val releaseDate: String = "",
    val genre: String = "",
    val composer: String = "",
    val comment: String = "",
    @SerialName("album_type") val albumType: String = "",
    val label: String = "",
    val copyright: String = "",
    val isrc: String = "",
    val upc: String = "",
    @SerialName("external_url") val externalUrl: String = "",
    @SerialName("provider_id") val providerId: String = "",
    val lyrics: String = "",
    @SerialName("cover_path") val coverPath: String = "",
)

@Serializable
internal data class DesktopExtensionAudioTagReadResult(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    @SerialName("album_artist") val albumArtist: String = "",
    @SerialName("track_number") val trackNumber: Int = 0,
    @SerialName("total_tracks") val totalTracks: Int = 0,
    @SerialName("disc_number") val discNumber: Int = 0,
    @SerialName("total_discs") val totalDiscs: Int = 0,
    @SerialName("release_date") val releaseDate: String = "",
    val genre: String = "",
    val composer: String = "",
    val comment: String = "",
    @SerialName("album_type") val albumType: String = "",
    val label: String = "",
    val copyright: String = "",
    val isrc: String = "",
    val upc: String = "",
    @SerialName("external_url") val externalUrl: String = "",
    @SerialName("provider_id") val providerId: String = "",
    val lyrics: String = "",
    @SerialName("file_type") val fileType: String = "",
    @SerialName("tag_type") val tagType: String = "",
    @SerialName("file_size_bytes") val fileSizeBytes: Long = 0L,
    @SerialName("modified_ms") val modifiedMs: Long = 0L,
    @SerialName("duration_ms") val durationMs: Long = 0L,
    @SerialName("bitrate_kbps") val bitrateKbps: Int = 0,
    @SerialName("sample_rate_hz") val sampleRateHz: Int = 0,
    @SerialName("bit_depth") val bitDepth: Int = 0,
    val channels: Int = 0,
    @SerialName("has_cover") val hasCover: Boolean = false,
    @SerialName("cover_mime") val coverMime: String = "",
    @SerialName("cover_width") val coverWidth: Int = 0,
    @SerialName("cover_height") val coverHeight: Int = 0,
)

@Serializable
internal data class DesktopExtensionAudioTagResult(
    val written: Boolean = false,
    @SerialName("tag_type") val tagType: String = "",
    @SerialName("cover_embedded") val coverEmbedded: Boolean = false,
    val reason: String = "",
)

@Serializable
internal data class DesktopExtensionSessionStatus(
    val authenticated: Boolean = false,
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("expires_at") val expiresAt: String = "",
)

@Serializable
internal data class DesktopExtensionPreflight(
    val needsVerification: Boolean = false,
    val authenticated: Boolean = false,
    @SerialName("auth_url") val authUrl: String = "",
)

@Serializable
internal data class DesktopExtensionGrantResult(
    val success: Boolean = false,
    @SerialName("expires_at") val expiresAt: String = "",
)

@Serializable
private data class RustFfiEnvelope<T>(
    val ok: Boolean = false,
    val data: T? = null,
    val error: String? = null,
)

internal interface NativeMediaConvertCallback : Callback {
    fun invoke(
        inputPath: String?,
        outputPath: String?,
        format: String?,
        codec: String?,
        bitrateKbps: Int,
    ): Int
}

internal interface NativeProgressCallback : Callback {
    fun invoke(done: Long, total: Long)
}

internal interface NativeExtensionLibrary : Library {
    fun bitchord_ext_version(): Pointer?
    fun bitchord_ext_free_string(ptr: Pointer?)
    fun bitchord_ext_parse_registry(json: String): Pointer?
    fun bitchord_ext_fetch_registry(url: String): Pointer?
    fun bitchord_ext_install_sflx_file(filePath: String, expectedSha256: String?, installRoot: String): Pointer?
    fun bitchord_ext_install_sflx_url(url: String, expectedSha256: String?, installRoot: String): Pointer?
    fun bitchord_ext_list_installed(installRoot: String): Pointer?
    fun bitchord_ext_uninstall(installRoot: String, extId: String): Pointer?
    fun bitchord_ext_js_search(
        extDir: String,
        settingsJson: String?,
        query: String,
        filter: String?,
        limit: Int,
    ): Pointer?
    fun bitchord_ext_js_search_catalog(
        extDir: String,
        settingsJson: String?,
        query: String,
        filter: String?,
        limit: Int,
        offset: Int,
    ): Pointer?
    fun bitchord_ext_js_home_feed(extDir: String, settingsJson: String?): Pointer?
    fun bitchord_ext_js_get_track(extDir: String, settingsJson: String?, trackId: String): Pointer?
    fun bitchord_ext_js_get_album(extDir: String, settingsJson: String?, albumId: String): Pointer?
    fun bitchord_ext_js_get_artist(extDir: String, settingsJson: String?, artistId: String): Pointer?
    fun bitchord_ext_js_get_playlist(extDir: String, settingsJson: String?, playlistId: String): Pointer?
    fun bitchord_ext_js_handle_url(extDir: String, settingsJson: String?, url: String): Pointer?
    fun bitchord_ext_js_fetch_lyrics(
        extDir: String,
        settingsJson: String?,
        trackName: String?,
        artistName: String?,
        albumName: String?,
        durationSec: Long,
        isrc: String?,
    ): Pointer?
    fun bitchord_ext_js_check_availability(
        extDir: String,
        settingsJson: String?,
        workDir: String,
        trackId: String?,
        quality: String?,
        reqJson: String?,
    ): Pointer?
    fun bitchord_ext_js_resolve_audio(
        extDir: String,
        settingsJson: String?,
        workDir: String,
        trackId: String?,
        quality: String?,
        reqJson: String?,
        preferStream: Int,
    ): Pointer?
    fun bitchord_ext_js_resolve_audio_with_progress(
        extDir: String,
        settingsJson: String?,
        workDir: String,
        trackId: String?,
        quality: String?,
        reqJson: String?,
        preferStream: Int,
        progressCb: NativeProgressCallback?,
    ): Pointer?
    fun bitchord_ext_session_status(extDir: String): Pointer?
    fun bitchord_ext_session_clear(extDir: String): Pointer?
    fun bitchord_ext_session_preflight(extDir: String, callbackUrl: String?): Pointer?
    fun bitchord_ext_session_complete_grant(extDir: String, grant: String, callbackUrl: String?): Pointer?
    fun bitchord_ext_write_audio_tags(filePath: String, payloadJson: String?): Pointer?
    fun bitchord_ext_read_audio_tags(filePath: String): Pointer?
    fun bitchord_ext_js_run_action(
        extDir: String,
        settingsJson: String?,
        actionName: String?,
        settingKey: String?,
    ): Pointer?
    fun bitchord_ext_register_media_converter(cb: NativeMediaConvertCallback?)
}

/** JNA bridge to the native Rust BYO extension core (`bitchord_extensions`). */
internal object DesktopExtensionBridge {
    private const val LIBRARY_NAME = "bitchord_extensions"
    private const val OVERRIDE_PROP = "bitchord.extensions.lib"
    @Volatile internal var installRootOverride: File? = null
    @Volatile internal var workRootOverride: File? = null

    private val mediaConvertHook = object : NativeMediaConvertCallback {
        override fun invoke(
            inputPath: String?,
            outputPath: String?,
            format: String?,
            codec: String?,
            bitrateKbps: Int,
        ): Int {
            val inStr = inputPath?.trim()?.takeIf(String::isNotBlank) ?: return 1
            val outStr = outputPath?.trim()?.takeIf(String::isNotBlank) ?: return 1
            val ok = runCatching {
                DesktopContainerRemuxer.convertAudio(
                    source = Path.of(inStr),
                    destination = Path.of(outStr),
                    format = format.orEmpty(),
                    codec = codec.orEmpty(),
                    bitrateKbps = bitrateKbps,
                )
            }.getOrDefault(false)
            return if (ok) 0 else 1
        }
    }

    internal val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    private val library: NativeExtensionLibrary? by lazy {
        val options = mapOf(Library.OPTION_STRING_ENCODING to "UTF-8")
        val explicitPath = System.getProperty(OVERRIDE_PROP)?.trim()?.takeIf { it.isNotBlank() }
        val candidates = listOfNotNull(
            explicitPath,
            DesktopAnalysisRuntime.unpackNative(LIBRARY_NAME)?.toString(),
            LIBRARY_NAME,
        )
        for (target in candidates) {
            val loaded = runCatching {
                Native.load(target, NativeExtensionLibrary::class.java, options)
            }.getOrNull()
            if (loaded != null) {
                runCatching { loaded.bitchord_ext_register_media_converter(mediaConvertHook) }
                return@lazy loaded
            }
        }
        null
    }

    val available: Boolean get() = library != null

    fun version(): String? = library?.let { lib ->
        runCatching { lib.bitchord_ext_version()?.getString(0, "UTF-8") }.getOrNull()
    }

    fun defaultInstallRoot(): File {
        installRootOverride?.let { return it }
        val dir: Path = if (DesktopPlatform.isWindows) {
            DesktopSingleInstance.defaultStateDirectory().resolve("extensions")
        } else {
            val base = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                ?: "${System.getProperty("user.home")}/.local/share"
            Path.of(base, "bitchord", "extensions")
        }
        return dir.toFile()
    }

    fun defaultWorkRoot(): File {
        workRootOverride?.let { return it }
        val dir: Path = if (DesktopPlatform.isWindows) {
            DesktopSingleInstance.defaultStateDirectory().resolve("extension-work")
        } else {
            val base = System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() }
                ?: "${System.getProperty("user.home")}/.cache"
            Path.of(base, "bitchord", "extension-work")
        }
        return dir.toFile()
    }

    fun parseRegistry(rawJson: String): Result<DesktopExtensionRegistry> =
        invokeJson { it.bitchord_ext_parse_registry(rawJson) }

    fun fetchRegistry(url: String): Result<DesktopExtensionRegistry> =
        invokeJson { it.bitchord_ext_fetch_registry(url) }

    fun installPackageFile(
        file: File,
        expectedSha256: String? = null,
        installRoot: File = defaultInstallRoot(),
    ): Result<DesktopInstalledExtension> =
        invokeJson { it.bitchord_ext_install_sflx_file(file.absolutePath, expectedSha256, installRoot.absolutePath) }

    fun installPackageUrl(
        url: String,
        expectedSha256: String? = null,
        installRoot: File = defaultInstallRoot(),
    ): Result<DesktopInstalledExtension> =
        invokeJson { it.bitchord_ext_install_sflx_url(url, expectedSha256, installRoot.absolutePath) }

    fun listInstalled(installRoot: File = defaultInstallRoot()): Result<List<DesktopInstalledExtension>> =
        invokeJson { it.bitchord_ext_list_installed(installRoot.absolutePath) }

    fun uninstall(extId: String, installRoot: File = defaultInstallRoot()): Result<Boolean> =
        invokeJson { it.bitchord_ext_uninstall(installRoot.absolutePath, extId) }

    fun searchTracks(
        extDir: File,
        settingsJson: String = "{}",
        query: String,
        filter: String = "track",
        limit: Int = 20,
    ): Result<List<DesktopExtensionTrack>> = invokeJson {
        it.bitchord_ext_js_search(extDir.absolutePath, settingsJson, query, filter, limit)
    }

    fun searchCatalog(
        extDir: File,
        settingsJson: String = "{}",
        query: String,
        filter: String = "all",
        limit: Int = 20,
        offset: Int = 0,
    ): Result<List<DesktopExtensionCatalogItem>> = invokeJson {
        it.bitchord_ext_js_search_catalog(extDir.absolutePath, settingsJson, query, filter, limit, offset)
    }

    fun homeFeed(
        extDir: File,
        settingsJson: String = "{}",
    ): Result<DesktopExtensionHomeFeed> = invokeJson {
        it.bitchord_ext_js_home_feed(extDir.absolutePath, settingsJson)
    }

    fun getTrack(
        extDir: File,
        settingsJson: String = "{}",
        trackId: String,
    ): Result<DesktopExtensionTrack> = invokeJson {
        it.bitchord_ext_js_get_track(extDir.absolutePath, settingsJson, trackId)
    }

    fun getAlbum(
        extDir: File,
        settingsJson: String = "{}",
        albumId: String,
    ): Result<DesktopExtensionAlbumDetail> = invokeJson {
        it.bitchord_ext_js_get_album(extDir.absolutePath, settingsJson, albumId)
    }

    fun getArtist(
        extDir: File,
        settingsJson: String = "{}",
        artistId: String,
    ): Result<DesktopExtensionArtistDetail> = invokeJson {
        it.bitchord_ext_js_get_artist(extDir.absolutePath, settingsJson, artistId)
    }

    fun getPlaylist(
        extDir: File,
        settingsJson: String = "{}",
        playlistId: String,
    ): Result<DesktopExtensionPlaylistDetail> = invokeJson {
        it.bitchord_ext_js_get_playlist(extDir.absolutePath, settingsJson, playlistId)
    }

    fun handleUrl(
        extDir: File,
        settingsJson: String = "{}",
        url: String,
    ): Result<DesktopExtensionUrlResult> = invokeJson {
        it.bitchord_ext_js_handle_url(extDir.absolutePath, settingsJson, url)
    }

    fun fetchLyrics(
        extDir: File,
        settingsJson: String = "{}",
        trackName: String,
        artistName: String,
        albumName: String = "",
        durationSec: Long = 0L,
        isrc: String = "",
    ): Result<DesktopExtensionLyricsResult?> = invokeJson {
        it.bitchord_ext_js_fetch_lyrics(
            extDir.absolutePath,
            settingsJson,
            trackName,
            artistName,
            albumName,
            durationSec,
            isrc,
        )
    }

    fun checkAvailability(
        extDir: File,
        settingsJson: String = "{}",
        workDir: File = defaultWorkRoot(),
        trackId: String = "",
        quality: String = "LOSSLESS",
        request: DesktopExtensionResolveRequest = DesktopExtensionResolveRequest(),
    ): Result<DesktopExtensionAvailability> = invokeJson {
        val reqJson = json.encodeToString(DesktopExtensionResolveRequest.serializer(), request)
        it.bitchord_ext_js_check_availability(
            extDir.absolutePath,
            settingsJson,
            workDir.absolutePath,
            trackId,
            quality,
            reqJson,
        )
    }

    fun resolveAudio(
        extDir: File,
        settingsJson: String = "{}",
        workDir: File = defaultWorkRoot(),
        trackId: String = "",
        quality: String = "LOSSLESS",
        request: DesktopExtensionResolveRequest = DesktopExtensionResolveRequest(),
        preferStream: Boolean = true,
        onProgress: ((done: Long, total: Long) -> Unit)? = null,
    ): Result<DesktopExtensionResolvedAudio> = invokeJson {
        val reqJson = json.encodeToString(DesktopExtensionResolveRequest.serializer(), request)
        val preferFlag = if (preferStream) 1 else 0
        if (onProgress == null) {
            it.bitchord_ext_js_resolve_audio(
                extDir.absolutePath,
                settingsJson,
                workDir.absolutePath,
                trackId,
                quality,
                reqJson,
                preferFlag,
            )
        } else {
            val cb = object : NativeProgressCallback {
                override fun invoke(done: Long, total: Long) {
                    runCatching { onProgress(done, total) }
                }
            }
            try {
                it.bitchord_ext_js_resolve_audio_with_progress(
                    extDir.absolutePath,
                    settingsJson,
                    workDir.absolutePath,
                    trackId,
                    quality,
                    reqJson,
                    preferFlag,
                    cb,
                )
            } catch (_: UnsatisfiedLinkError) {
                it.bitchord_ext_js_resolve_audio(
                    extDir.absolutePath,
                    settingsJson,
                    workDir.absolutePath,
                    trackId,
                    quality,
                    reqJson,
                    preferFlag,
                )
            }
        }
    }

    fun sessionStatus(extDir: File): Result<DesktopExtensionSessionStatus> =
        invokeJson { it.bitchord_ext_session_status(extDir.absolutePath) }

    fun sessionClear(extDir: File): Result<Boolean> =
        invokeJson { it.bitchord_ext_session_clear(extDir.absolutePath) }

    fun sessionPreflight(extDir: File, callbackUrl: String): Result<DesktopExtensionPreflight> =
        invokeJson { it.bitchord_ext_session_preflight(extDir.absolutePath, callbackUrl) }

    fun sessionCompleteGrant(
        extDir: File,
        grant: String,
        callbackUrl: String,
    ): Result<DesktopExtensionGrantResult> =
        invokeJson { it.bitchord_ext_session_complete_grant(extDir.absolutePath, grant, callbackUrl) }

    fun writeAudioTags(
        audioFile: File,
        payload: DesktopExtensionAudioTagPayload,
    ): Result<DesktopExtensionAudioTagResult> = invokeJson {
        val payloadJson = json.encodeToString(DesktopExtensionAudioTagPayload.serializer(), payload)
        it.bitchord_ext_write_audio_tags(audioFile.absolutePath, payloadJson)
    }

    fun runAction(
        extDir: File,
        settingsJson: String = "{}",
        actionName: String,
        settingKey: String = "",
    ): Result<DesktopExtensionActionResult> = invokeJson {
        it.bitchord_ext_js_run_action(extDir.absolutePath, settingsJson, actionName, settingKey)
    }

    fun readAudioTags(file: File): Result<DesktopExtensionAudioTagReadResult> = invokeJson {
        it.bitchord_ext_read_audio_tags(file.absolutePath)
    }

    fun buildSettingsJson(
        customEndpoint: String,
        customEndpointApiKey: String,
        callbackUrl: String = "",
        extraSettings: Map<String, String> = emptyMap(),
    ): String = buildJsonObject {
        for ((k, v) in extraSettings) {
            val cleanKey = k.trim()
            if (cleanKey.isNotEmpty() && v.isNotEmpty()) {
                put(cleanKey, v)
            }
        }
        if (customEndpoint.isNotBlank() && "customEndpoint" !in extraSettings) {
            put("customEndpoint", customEndpoint.trim())
        }
        if (customEndpointApiKey.isNotBlank() && "customEndpointApiKey" !in extraSettings) {
            put("customEndpointApiKey", customEndpointApiKey.trim())
        }
        if (callbackUrl.isNotBlank()) put("__callbackUrl", callbackUrl.trim())
    }.toString()

    private inline fun <reified T> invokeJson(call: (NativeExtensionLibrary) -> Pointer?): Result<T> {
        val lib = library ?: return Result.failure(
            IllegalStateException("Native Rust extension library ($LIBRARY_NAME) is not loaded"),
        )
        return runCatching {
            val ptr = call(lib) ?: error("Native call returned null pointer")
            val raw = try {
                ptr.getString(0, "UTF-8")
            } finally {
                lib.bitchord_ext_free_string(ptr)
            }
            val envelope = json.decodeFromString<RustFfiEnvelope<T>>(raw)
            if (!envelope.ok) {
                error(envelope.error ?: "Unknown native extension error")
            }
            envelope.data ?: error("Native extension returned empty data")
        }
    }
}
