package com.music.bitchord.desktop

import kotlinx.serialization.Serializable
import java.net.URI

/** The kinds of source this build knows how to talk to. */
@Serializable
internal enum class DesktopSourceKind(
    val label: String,
    val detail: String,
    val labels: List<String>,
    val needsServer: Boolean,
    val supportsLossless: Boolean,
    val rank: Int,
) {
    /** An OpenSubsonic-compatible personal music server (Navidrome, Gonic, Airsonic, Ampache). */
    OPENSUBSONIC(
        label = "OpenSubsonic",
        detail = "Navidrome, Gonic, Airsonic — search, browse albums, artists & playlists, Home shelves, and streaming.",
        labels = listOf("FLAC", "Lossless", "Hi-Res", "Library"),
        needsServer = true,
        supportsLossless = true,
        rank = 0,
    ),

    /** An addon server the user pointed at themselves. */
    ADDON(
        label = "Addon",
        detail = "An addon server you host or were given a link to. Searched and streamed over " +
            "plain HTTP — no code is downloaded or run.",
        labels = listOf("FLAC", "Lossless", "Hi-Res"),
        needsServer = true,
        supportsLossless = true,
        rank = 0,
    ),

    /** A module index the user pointed at themselves. */
    CUSTOM_MODULE(
        label = DesktopStrings["d_custom_module", "Custom module"],
        detail = "Your own compatible module index. Tried before the built-in one.",
        labels = listOf("FLAC", "Lossless", "Hi-Res", "Plugins"),
        needsServer = true,
        supportsLossless = true,
        rank = 0,
    ),

    /** A module index seeded from a build-time URL. */
    MODULE(
        label = DesktopStrings["d_module_source", "Module source"],
        detail = "JavaScript modules for FLAC, lossless, Hi-Res and more.",
        labels = listOf("FLAC", "Lossless", "Hi-Res", "Plugins"),
        needsServer = true,
        supportsLossless = true,
        rank = 1,
    ),
    JIOSAAVN(
        label = "JioSaavn",
        detail = "High Quality · 320kbps",
        labels = listOf("High Quality", "320kbps"),
        needsServer = false,
        supportsLossless = false,
        rank = 2,
    ),
    YOUTUBE(
        label = "YouTube Music",
        detail = "Lossy · Full catalogue · Radio",
        labels = listOf("Lossy", "Full catalogue", "Radio"),
        needsServer = false,
        supportsLossless = false,
        rank = 3,
    ),
}

/** The stream quality policy in force, as the rungs the settings sheet offers. */
internal enum class DesktopAudioQuality(
    /** Ceiling for the YouTube ladder. */
    val maxKbps: Int,
    /** Whether playback may step down automatically across tiers when higher quality fails or is slow. */
    val isAuto: Boolean = false,
) {
    LOW(64),
    MEDIUM(Int.MAX_VALUE),
    HIGH(Int.MAX_VALUE),
    LOSSLESS(Int.MAX_VALUE),
    AUTO(Int.MAX_VALUE, isAuto = true),
    ;

    val isStrict: Boolean get() = !isAuto

    val label: String
        get() = when (this) {
            AUTO -> DesktopStrings["d_quality_auto", "Auto"]
            LOSSLESS -> DesktopStrings["d_quality_lossless", "Lossless"]
            HIGH -> DesktopStrings["d_quality_high", "High"]
            MEDIUM -> DesktopStrings["d_quality_medium", "Medium"]
            LOW -> DesktopStrings["d_quality_low", "Low"]
        }

    val detail: String
        get() = when (this) {
            AUTO -> DesktopStrings[
                "d_stream_quality_auto_detail",
                "Starts at the highest available quality and steps down automatically if unavailable or signal is weak",
            ]
            LOSSLESS -> DesktopStrings[
                "d_stream_quality_lossless_detail",
                "Strict Lossless / Hi-Res FLAC from addons & extensions only (no fallback)",
            ]
            HIGH -> DesktopStrings[
                "d_stream_quality_high_detail",
                "Strict High Quality up to 320 kbps (no fallback to lower tiers)",
            ]
            MEDIUM -> DesktopStrings[
                "d_stream_quality_medium_detail",
                "Strict Medium Quality ~171 kbps Opus (YouTube Music)",
            ]
            LOW -> DesktopStrings[
                "d_stream_quality_low_detail",
                "Strict Low Quality ~64 kbps (smallest data usage)",
            ]
        }

    /** Whether a stream started under this mode may be served by [kind]. */
    fun permits(kind: DesktopSourceKind): Boolean = when (this) {
        AUTO -> true
        LOSSLESS -> kind.supportsLossless
        HIGH -> kind == DesktopSourceKind.JIOSAAVN
        MEDIUM, LOW -> kind == DesktopSourceKind.YOUTUBE
    }

    /**
     * Whether [format] fulfills this mode. In [AUTO] mode any playable format is accepted;
     * in static modes the delivered stream must actually match the selected tier.
     */
    fun satisfiesFormat(format: DesktopStreamFormat): Boolean = when (this) {
        AUTO -> true
        LOSSLESS -> format.isLossless || format.isDolbyAtmos
        HIGH -> !format.isLossless && (format.kbps == null || format.kbps >= STRICT_HIGH_MIN_KBPS)
        MEDIUM -> !format.isLossless && (format.kbps == null || format.kbps > STRICT_LOW_MAX_KBPS)
        LOW -> !format.isLossless && (format.kbps == null || format.kbps <= STRICT_LOW_MAX_KBPS)
    }

    companion object {
        private const val STRICT_HIGH_MIN_KBPS = 240
        private const val STRICT_LOW_MAX_KBPS = 96

        /** The stored rung, defaulting to [AUTO] on fresh installs. */
        fun stored(raw: String?, hasFourRungs: Boolean): DesktopAudioQuality {
            val value = raw?.trim()?.uppercase()?.takeIf { it.isNotBlank() } ?: return AUTO
            val parsed = entries.firstOrNull { it.name == value }
                ?: if (value == "STANDARD") MEDIUM else null
                ?: return AUTO
            return if (!hasFourRungs && parsed == HIGH) AUTO else parsed
        }
    }
}

/** One source entry, including the user-visible name and enabled state. */
@Serializable
internal data class DesktopSourceConfig(
    val id: String,
    val kind: DesktopSourceKind,
    val label: String = "",
    val baseUrl: String = "",
    val enabled: Boolean = true,
    /** The addon manifest's `allowDownloads`, or OpenSubsonic `downloadRole`, as last read. */
    val allowDownloads: Boolean = true,
    val username: String = "",
    val password: String = "",
    val useLegacyAuth: Boolean = false,
) {
    val displayName: String
        get() = label.ifBlank {
            baseUrl.takeIf(String::isNotBlank)
                ?.let { runCatching { URI.create(it).host }.getOrNull() }
                ?.takeIf(String::isNotBlank)
                ?: kind.label
        }

    val isComplete: Boolean
        get() = when (kind) {
            DesktopSourceKind.OPENSUBSONIC ->
                baseUrl.isNotBlank() && (username.isNotBlank() || password.isNotBlank())
            else -> !kind.needsServer || baseUrl.isNotBlank()
        }

    /** Whether this entry exists because the user added it, and so can be edited or removed. */
    val isUserAdded: Boolean
        get() = kind == DesktopSourceKind.ADDON ||
            kind == DesktopSourceKind.CUSTOM_MODULE ||
            kind == DesktopSourceKind.OPENSUBSONIC
}

/**
 * The walk order: by kind rank, and within a rank by the order the list is stored in, which is the
 * order the user added or arranged them in.
 */
internal fun List<DesktopSourceConfig>.inSourceOrder(): List<DesktopSourceConfig> =
    sortedBy { it.kind.rank }

/** URL identity used to reject a second config for the same addon. */
internal fun canonicalSourceUrl(raw: String): String {
    val trimmed = raw.trim().trimEnd('/')
    return runCatching {
        val uri = URI.create(trimmed)
        val scheme = uri.scheme?.lowercase() ?: return@runCatching trimmed
        val host = uri.host?.lowercase() ?: return@runCatching trimmed
        val port = when {
            uri.port < 0 -> ""
            scheme == "http" && uri.port == 80 -> ""
            scheme == "https" && uri.port == 443 -> ""
            else -> ":${uri.port}"
        }
        val path = uri.rawPath.orEmpty().trimEnd('/').let { if (it == "/") "" else it }
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        "$scheme://$host$port$path$query"
    }.getOrDefault(trimmed)
}

internal fun List<DesktopSourceConfig>.duplicateOf(
    url: String,
    exceptId: String? = null,
    kind: DesktopSourceKind? = null,
    username: String = "",
): DesktopSourceConfig? {
    val wanted = canonicalSourceUrl(url)
    if (wanted.isBlank()) return null
    val normalizedUser = username.trim().lowercase()
    return firstOrNull { existing ->
        if (existing.id == exceptId) return@firstOrNull false
        if (kind != null && existing.kind != kind) return@firstOrNull false
        val urlMatches = canonicalSourceUrl(existing.baseUrl) == wanted
        if (!urlMatches) return@firstOrNull false
        if (existing.kind == DesktopSourceKind.OPENSUBSONIC || kind == DesktopSourceKind.OPENSUBSONIC) {
            existing.username.trim().lowercase() == normalizedUser
        } else {
            true
        }
    }
}

/** Moves one user-added source within the priority group shared by addons and legacy indexes. */
internal fun moveUserSource(
    configs: List<DesktopSourceConfig>,
    sourceId: String,
    delta: Int,
): List<DesktopSourceConfig> {
    val userAdded = configs.inSourceOrder().filter(DesktopSourceConfig::isUserAdded).toMutableList()
    val from = userAdded.indexOfFirst { it.id == sourceId }
    if (from < 0) return configs
    val to = (from + delta).coerceIn(0, userAdded.lastIndex)
    if (from == to) return configs
    val moved = userAdded.removeAt(from)
    userAdded.add(to, moved)
    return (userAdded + configs.filterNot(DesktopSourceConfig::isUserAdded)).inSourceOrder()
}
