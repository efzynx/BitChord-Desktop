package com.music.bitchord.desktop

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
internal data class DesktopInstalledExtension(
    val id: String = "",
    val name: String = "",
    @SerialName("display_name") val displayName: String = "",
    val version: String = "",
    val description: String = "",
    val sha256: String = "",
    @SerialName("install_path") val installPath: String = "",
    @SerialName("has_signed_session") val hasSignedSession: Boolean = false,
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
    val isrc: String = "",
    @SerialName("item_type") val itemType: String = "",
    @SerialName("quality_label") val qualityLabel: String = "",
    @SerialName("max_bit_depth") val maxBitDepth: Int = 0,
    @SerialName("max_sampling_rate") val maxSamplingRate: Double = 0.0,
    val hires: Boolean = false,
)

@Serializable
internal data class DesktopExtensionResolveRequest(
    val isrc: String = "",
    val name: String = "",
    val artists: String = "",
    @SerialName("duration_ms") val durationMs: Long = 0L,
    @SerialName("album_name") val albumName: String = "",
    @SerialName("album_artist") val albumArtist: String = "",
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
    fun bitchord_ext_js_resolve_audio(
        extDir: String,
        settingsJson: String?,
        workDir: String,
        trackId: String?,
        quality: String?,
        reqJson: String?,
        preferStream: Int,
    ): Pointer?
    fun bitchord_ext_session_status(extDir: String): Pointer?
    fun bitchord_ext_session_clear(extDir: String): Pointer?
    fun bitchord_ext_session_preflight(extDir: String, callbackUrl: String?): Pointer?
    fun bitchord_ext_session_complete_grant(extDir: String, grant: String, callbackUrl: String?): Pointer?
}

/** JNA bridge to the native Rust BYO extension core (`bitchord_extensions`). */
internal object DesktopExtensionBridge {
    private const val LIBRARY_NAME = "bitchord_extensions"
    private const val OVERRIDE_PROP = "bitchord.extensions.lib"
    @Volatile internal var installRootOverride: File? = null
    @Volatile internal var workRootOverride: File? = null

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
            if (loaded != null) return@lazy loaded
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

    fun resolveAudio(
        extDir: File,
        settingsJson: String = "{}",
        workDir: File = defaultWorkRoot(),
        trackId: String = "",
        quality: String = "LOSSLESS",
        request: DesktopExtensionResolveRequest = DesktopExtensionResolveRequest(),
        preferStream: Boolean = true,
    ): Result<DesktopExtensionResolvedAudio> = invokeJson {
        val reqJson = json.encodeToString(DesktopExtensionResolveRequest.serializer(), request)
        it.bitchord_ext_js_resolve_audio(
            extDir.absolutePath,
            settingsJson,
            workDir.absolutePath,
            trackId,
            quality,
            reqJson,
            if (preferStream) 1 else 0,
        )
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

    fun buildSettingsJson(
        customEndpoint: String,
        customEndpointApiKey: String,
        callbackUrl: String = "",
    ): String = buildJsonObject {
        if (customEndpoint.isNotBlank()) put("customEndpoint", customEndpoint.trim())
        if (customEndpointApiKey.isNotBlank()) put("customEndpointApiKey", customEndpointApiKey.trim())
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
