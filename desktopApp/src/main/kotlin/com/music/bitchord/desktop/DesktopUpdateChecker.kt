package com.music.bitchord.desktop

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Pilihan saluran pembaruan aplikasi.
 */
enum class DesktopUpdateChannel(val id: String) {
    STABLE("stable"),
    PRERELEASE("prerelease");

    val label: String
        get() = when (this) {
            STABLE -> DesktopStrings["d_channel_stable", "Stable Releases"]
            PRERELEASE -> DesktopStrings["d_channel_prerelease", "Beta / Pre-release"]
        }

    val description: String
        get() = when (this) {
            STABLE -> DesktopStrings["d_channel_stable_desc", "Official stable releases only"]
            PRERELEASE -> DesktopStrings["d_channel_prerelease_desc", "Receive beta updates and latest features"]
        }
}

/**
 * Pengaturan preferensi saluran pembaruan.
 */
internal object DesktopUpdateSettings {
    private const val KEY_CHANNEL = "update_channel"
    private const val KEY_AUTO_DOWNLOAD = "update_auto_download"
    private val persistence = DesktopPersistence()

    fun channel(): DesktopUpdateChannel {
        val stored = persistence.string(KEY_CHANNEL)
        return when (stored) {
            "stable" -> DesktopUpdateChannel.STABLE
            "prerelease" -> DesktopUpdateChannel.PRERELEASE
            else -> {
                if (DesktopUpdateChecker.currentVersion.contains(Regex("(beta|alpha|rc|preview)", RegexOption.IGNORE_CASE))) {
                    DesktopUpdateChannel.PRERELEASE
                } else {
                    DesktopUpdateChannel.STABLE
                }
            }
        }
    }

    fun setChannel(channel: DesktopUpdateChannel) {
        persistence.saveString(KEY_CHANNEL, channel.id)
    }

    fun autoDownload(): Boolean = persistence.boolean(KEY_AUTO_DOWNLOAD, default = true)

    fun setAutoDownload(enabled: Boolean) {
        persistence.saveBoolean(KEY_AUTO_DOWNLOAD, enabled)
    }
}

/**
 * Memeriksa pembaruan rilis terbaru BitChord Desktop dari repository GitHub efzynx/BitChord-Desktop.
 */
internal object DesktopUpdateChecker {

    data class ReleaseAsset(
        val name: String,
        val downloadUrl: String,
        val sizeBytes: Long?,
        val digest: String? = null,
    )

    data class UpdateInfo(
        val version: String,
        val releaseUrl: String,
        val downloadUrl: String?,
        val notes: String?,
        val assets: List<ReleaseAsset> = emptyList(),
        val isPrerelease: Boolean = false,
    )

    sealed interface UpdateCheckStatus {
        object Idle : UpdateCheckStatus
        object Checking : UpdateCheckStatus
        data class UpToDate(
            val currentVersion: String,
            val releaseUrl: String? = null,
            val channel: DesktopUpdateChannel = DesktopUpdateChannel.STABLE,
        ) : UpdateCheckStatus
        data class UpdateAvailable(val update: UpdateInfo) : UpdateCheckStatus
        data class Error(val message: String) : UpdateCheckStatus
    }

    /**
     * Endpoint API rilis GitHub BitChord-Desktop milik pengguna.
     */
    const val RELEASES_API_URL =
        "https://api.github.com/repos/efzynx/BitChord-Desktop/releases?per_page=20"

    val currentVersion: String = System.getProperty("bitchord.version") ?: "1.11.12"

    private val json = Json { ignoreUnknownKeys = true }

    private val http = HttpClient(CIO) {
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 10_000
        }
    }

    /**
     * Pengecekan otomatis saat aplikasi pertama kali dibuka (hanya mengembalikan jika ada update baru).
     */
    suspend fun check(): UpdateInfo? = runCatching {
        when (val res = checkManual()) {
            is UpdateCheckStatus.UpdateAvailable -> res.update
            else -> null
        }
    }.getOrNull()

    /**
     * Pengecekan manual untuk tampilan menu Updater di Settings.
     */
    suspend fun checkManual(channel: DesktopUpdateChannel = DesktopUpdateSettings.channel()): UpdateCheckStatus = runCatching {
        val response = http.get(RELEASES_API_URL) {
            header("Accept", "application/vnd.github+json")
        }

        if (response.status == HttpStatusCode.NotFound) {
            return UpdateCheckStatus.UpToDate(
                currentVersion = currentVersion,
                releaseUrl = "https://github.com/efzynx/BitChord-Desktop/releases",
                channel = channel,
            )
        }

        if (!response.status.isSuccess()) {
            return UpdateCheckStatus.Error(
                DesktopStrings.format("d_update_github_error", response.status.value, fallback = "Failed to connect to GitHub server (${response.status.value}).")
            )
        }

        val releases = runCatching { json.parseToJsonElement(response.bodyAsText()).jsonArray }.getOrNull()
            ?: return UpdateCheckStatus.Error(DesktopStrings["d_update_invalid_json", "Invalid GitHub release response."])

        val targetRelease = selectTargetRelease(
            releases = releases.mapNotNull { it as? JsonObject },
            channel = channel,
        ) ?: return UpdateCheckStatus.UpToDate(
            currentVersion = currentVersion,
            releaseUrl = "https://github.com/efzynx/BitChord-Desktop/releases",
            channel = channel,
        )

        val tag = targetRelease["tag_name"]?.jsonPrimitive?.contentOrNull
            ?: return UpdateCheckStatus.Error("Tag rilis tidak ditemukan.")
        val url = targetRelease["html_url"]?.jsonPrimitive?.contentOrNull
            ?: "https://github.com/efzynx/BitChord-Desktop/releases"
        val latest = tag.removePrefix("v")
        val rawPre = targetRelease["prerelease"]?.jsonPrimitive?.contentOrNull?.toBoolean() ?: false
        val isPre = isPrereleaseRelease(tag, rawPre)

        val assets = targetRelease["assets"]?.jsonArray?.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val dlUrl = obj["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val size = obj["size"]?.jsonPrimitive?.longOrNull
            val digest = obj["digest"]?.jsonPrimitive?.contentOrNull
            ReleaseAsset(name, dlUrl, size, digest)
        }.orEmpty()

        val updateInfo = UpdateInfo(
            version = latest,
            releaseUrl = url,
            downloadUrl = preferredInstallerUrl(assets),
            notes = targetRelease["body"]?.jsonPrimitive?.contentOrNull,
            assets = assets,
            isPrerelease = isPre,
        )

        if (isNewer(latest, currentVersion)) {
            UpdateCheckStatus.UpdateAvailable(updateInfo)
        } else {
            UpdateCheckStatus.UpToDate(currentVersion, url, channel)
        }
    }.getOrElse {
        UpdateCheckStatus.Error(it.message ?: DesktopStrings["d_update_error", "An error occurred while checking for updates."])
    }

    /**
     * Memilih aset rilis yang paling sesuai dengan metode instalasi dan OS pengguna.
     */
    internal fun preferredAsset(
        assets: List<ReleaseAsset>,
        type: InstallType = DesktopSystemInfo.installType,
    ): ReleaseAsset? {
        if (assets.isEmpty()) return null

        // Cari berdasarkan jenis instalasi saat ini
        val preferred = when (type) {
            InstallType.APPIMAGE -> assets.firstOrNull { it.name.endsWith(".AppImage", ignoreCase = true) }
            InstallType.DEB -> assets.firstOrNull { it.name.endsWith(".deb", ignoreCase = true) }
            InstallType.RPM -> assets.firstOrNull { it.name.endsWith(".rpm", ignoreCase = true) }
            InstallType.ARCH -> assets.firstOrNull { it.name.endsWith(".pkg.tar.zst", ignoreCase = true) }
            InstallType.WINDOWS_PORTABLE -> assets.firstOrNull { it.name.contains("windows-portable", ignoreCase = true) || it.name.endsWith(".zip", ignoreCase = true) }
            InstallType.WINDOWS_INSTALLED -> assets.firstOrNull { it.name.endsWith("-setup.exe", ignoreCase = true) || it.name.endsWith(".exe", ignoreCase = true) || it.name.endsWith(".msi", ignoreCase = true) }
            else -> null
        }
        if (preferred != null) return preferred

        // Fallback berdasarkan OS
        return when {
            DesktopPlatform.isWindows -> assets.firstOrNull { it.name.endsWith("-setup.exe", ignoreCase = true) || it.name.endsWith(".exe", ignoreCase = true) || it.name.endsWith(".zip", ignoreCase = true) }
            DesktopPlatform.isLinux -> assets.firstOrNull { it.name.endsWith(".AppImage", ignoreCase = true) || it.name.endsWith(".deb", ignoreCase = true) }
            else -> assets.firstOrNull()
        }
    }

    /**
     * Memilih URL installer yang paling sesuai dengan metode instalasi dan OS pengguna.
     */
    internal fun preferredInstallerUrl(
        assets: List<ReleaseAsset>,
        type: InstallType = DesktopSystemInfo.installType,
    ): String? = preferredAsset(assets, type)?.downloadUrl

    private class Parsed(val parts: List<Int>, val preReleaseSuffix: String?)

    private fun parse(raw: String): Parsed {
        val clean = raw.removePrefix("v").trim()
        val dash = clean.indexOf('-')
        val base = if (dash >= 0) clean.substring(0, dash) else clean
        val suffix = if (dash >= 0) clean.substring(dash + 1).takeIf { it.isNotBlank() } else null
        return Parsed(base.split('.').map { it.toIntOrNull() ?: 0 }, suffix)
    }

    internal fun isPrereleaseVersion(raw: String): Boolean =
        parse(raw).preReleaseSuffix != null

    internal fun isPrereleaseRelease(tagName: String, githubPrereleaseFlag: Boolean): Boolean =
        githubPrereleaseFlag || isPrereleaseVersion(tagName)

    /**
     * Memilih rilis non-draft dengan versi tertinggi yang cocok dengan saluran yang dipilih:
     * - [DesktopUpdateChannel.STABLE]: hanya rilis stabil (non-prerelease).
     * - [DesktopUpdateChannel.PRERELEASE]: hanya rilis pra-release (beta/alpha/rc/preview).
     */
    internal fun selectTargetRelease(
        releases: List<JsonObject>,
        channel: DesktopUpdateChannel,
    ): JsonObject? {
        val candidates = releases.filter { obj ->
            val draft = obj["draft"]?.jsonPrimitive?.contentOrNull?.toBoolean() ?: false
            if (draft) return@filter false
            val tag = obj["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@filter false
            val preFlag = obj["prerelease"]?.jsonPrimitive?.contentOrNull?.toBoolean() ?: false
            val isPre = isPrereleaseRelease(tag, preFlag)
            when (channel) {
                DesktopUpdateChannel.STABLE -> !isPre
                DesktopUpdateChannel.PRERELEASE -> isPre
            }
        }
        return candidates.maxWithOrNull { a, b ->
            val tagA = a["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val tagB = b["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            compareVersions(tagA, tagB)
        }
    }

    internal fun matchesChannel(
        update: UpdateInfo,
        channel: DesktopUpdateChannel = DesktopUpdateSettings.channel(),
    ): Boolean {
        val isPre = update.isPrerelease || isPrereleaseVersion(update.version)
        return when (channel) {
            DesktopUpdateChannel.STABLE -> !isPre
            DesktopUpdateChannel.PRERELEASE -> isPre
        }
    }

    /** Perbandingan versi SemVer lengkap beserta segmen pra-rilis. */
    internal fun compareVersions(aRaw: String, bRaw: String): Int {
        val a = parse(aRaw)
        val b = parse(bRaw)
        for (i in 0 until maxOf(a.parts.size, b.parts.size)) {
            val av = a.parts.getOrElse(i) { 0 }
            val bv = b.parts.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        val aPre = a.preReleaseSuffix
        val bPre = b.preReleaseSuffix
        if (aPre == null && bPre == null) return 0
        if (aPre == null) return 1
        if (bPre == null) return -1

        val aSegs = aPre.split('.')
        val bSegs = bPre.split('.')
        for (i in 0 until maxOf(aSegs.size, bSegs.size)) {
            val aSeg = aSegs.getOrNull(i) ?: return -1
            val bSeg = bSegs.getOrNull(i) ?: return 1
            val aNum = aSeg.toIntOrNull()
            val bNum = bSeg.toIntOrNull()
            val cmp = when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                aNum != null -> -1 // SemVer: numeric identifiers have lower precedence than non-numeric
                bNum != null -> 1
                else -> aSeg.lowercase().compareTo(bSeg.lowercase())
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    /** Perbandingan versi numerik dan pra-rilis. */
    internal fun isNewer(latest: String, current: String): Boolean =
        compareVersions(latest, current) > 0

    /** Formats pre-release versions for Arch PKGBUILD/.PKGINFO (`1.10.1-rc.1` -> `1.10.1rc1`). */
    internal fun formatArchPkgVersion(raw: String): String {
        val clean = raw.removePrefix("v").trim()
        return Regex("""-([A-Za-z]+)\.?([0-9]*)""")
            .replace(clean) { m -> m.groupValues[1] + m.groupValues[2] }
            .replace('-', '_')
    }

    /** Formats pre-release versions for Debian/RPM repositories (`1.10.1-rc.1` -> `1.10.1~rc.1`). */
    internal fun formatDebRpmVersion(raw: String): String {
        val clean = raw.removePrefix("v").trim()
        val dash = clean.indexOf('-')
        if (dash < 0) return clean
        return clean.substring(0, dash) + "~" + clean.substring(dash + 1)
    }
}
