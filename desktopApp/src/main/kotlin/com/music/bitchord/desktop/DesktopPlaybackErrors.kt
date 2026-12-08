package com.music.bitchord.desktop

import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import javax.net.ssl.SSLException

/** Raised when a strict static audio quality tier cannot be satisfied without downgrading. */
internal class DesktopStrictQualityException(
    val quality: DesktopAudioQuality,
    val reason: Reason,
    cause: Throwable? = null,
) : IllegalStateException(
    DesktopPlaybackErrorFormatter.strictMessage(quality, reason),
    cause,
) {
    enum class Reason {
        SOURCE_NOT_FOUND,
        SOURCE_DISABLED,
        NETWORK_UNSTABLE,
        BUILTIN_KEY_EXPIRED,
        QUOTA_EXCEEDED,
    }
}

/** Translates playback and stream resolution failures into concise, user-friendly messages. */
internal object DesktopPlaybackErrorFormatter {

    fun isNetworkFailure(failure: Throwable?): Boolean {
        if (failure == null) return false
        for (cause in generateSequence(failure) { it.cause }.take(8)) {
            if (cause is UnknownHostException ||
                cause is SocketTimeoutException ||
                cause is ConnectException ||
                cause is SocketException ||
                cause is SSLException ||
                cause is NoRouteToHostException ||
                cause is InterruptedIOException ||
                cause is UnresolvedAddressException
            ) {
                return true
            }
            val msg = cause.message?.lowercase().orEmpty()
            if (msg.isNotEmpty() && NETWORK_HINTS.any { it in msg }) {
                return true
            }
        }
        return false
    }

    fun strictMessage(
        quality: DesktopAudioQuality,
        reason: DesktopStrictQualityException.Reason,
    ): String = when (reason) {
        DesktopStrictQualityException.Reason.NETWORK_UNSTABLE ->
            DesktopStrings["d_error_network_unstable", "Your network connection is unstable"]
        DesktopStrictQualityException.Reason.BUILTIN_KEY_EXPIRED ->
            DesktopSeededAddon.expiredNotice()
        DesktopStrictQualityException.Reason.QUOTA_EXCEEDED ->
            DesktopStrings[
                "d_error_quota_tracks",
                "Your daily limit for this source is spent. It resets at 00:00 WIB, or use a key with a higher limit.",
            ]
        DesktopStrictQualityException.Reason.SOURCE_DISABLED -> when (quality) {
            DesktopAudioQuality.LOSSLESS -> DesktopStrings[
                "d_error_lossless_source_disabled",
                "No lossless source enabled. Enable an addon or switch to Auto.",
            ]
            DesktopAudioQuality.HIGH -> DesktopStrings[
                "d_error_high_source_disabled",
                "No high quality source enabled. Enable JioSaavn or switch to Auto.",
            ]
            else -> DesktopStrings["d_error_source_not_found", "Source not found"]
        }
        DesktopStrictQualityException.Reason.SOURCE_NOT_FOUND -> when (quality) {
            DesktopAudioQuality.LOSSLESS -> DesktopStrings[
                "d_error_lossless_not_found",
                "Lossless source not found for this track",
            ]
            DesktopAudioQuality.HIGH -> DesktopStrings[
                "d_error_high_not_found",
                "High quality source not found for this track",
            ]
            else -> DesktopStrings["d_error_source_not_found", "Source not found"]
        }
    }

    internal fun findQuotaFailure(failure: Throwable?): DesktopAddonQuota? =
        failure?.let { root ->
            generateSequence(root) { it.cause }
                .take(8)
                .filterIsInstance<DesktopAddonQuota>()
                .firstOrNull()
        }

    internal fun quotaMessage(quota: DesktopAddonQuota): String = when (quota.reason) {
        "daily-tracks" -> DesktopStrings[
            "d_error_quota_tracks",
            "Your daily limit for this source is spent. It resets at 00:00 WIB, or use a key with a higher limit.",
        ]
        "daily-budget" -> DesktopStrings[
            "d_error_quota_budget",
            "This source has served its daily transfer budget. Try again tomorrow.",
        ]
        else -> quota.message?.takeIf(String::isNotBlank)
            ?: DesktopStrings["d_error_source_not_found", "Source not found"]
    }

    fun strictFailure(
        quality: DesktopAudioQuality,
        cause: Throwable? = null,
    ): DesktopStrictQualityException = DesktopStrictQualityException(
        quality = quality,
        reason = when {
            findQuotaFailure(cause) != null -> DesktopStrictQualityException.Reason.QUOTA_EXCEEDED
            isNetworkFailure(cause) -> DesktopStrictQualityException.Reason.NETWORK_UNSTABLE
            else -> DesktopStrictQualityException.Reason.SOURCE_NOT_FOUND
        },
        cause = cause,
    )

    fun format(failure: Throwable?, quality: DesktopAudioQuality): String {
        findQuotaFailure(failure)?.let { quota ->
            return quotaMessage(quota)
        }
        if (failure is DesktopStrictQualityException) {
            return strictMessage(failure.quality, failure.reason)
        }
        val rawMsg = failure?.message.orEmpty()
        if (rawMsg.contains("no longer exists on disk", ignoreCase = true)) {
            return DesktopStrings["d_error_local_file_missing", "Audio file not found on disk"]
        }
        if (isNetworkFailure(failure)) {
            return DesktopStrings["d_error_network_unstable", "Your network connection is unstable"]
        }
        return if (quality.isStrict) {
            strictMessage(quality, DesktopStrictQualityException.Reason.SOURCE_NOT_FOUND)
        } else {
            DesktopStrings["d_error_source_not_found", "Source not found"]
        }
    }

    private val NETWORK_HINTS = listOf(
        "timed out",
        "timeout",
        "connection reset",
        "connection refused",
        "network is unreachable",
        "no route to host",
        "broken pipe",
        "unexpected end of stream",
        "failed to connect",
        "unable to resolve host",
        "http 429",
        "http 502",
        "http 503",
        "http 504",
        "temporarily unavailable",
        "rate limit",
        "eof",
    )
}

/** Translates download failures (including native JS extension errors) into user-friendly copy. */
internal object DesktopDownloadErrorFormatter {

    fun format(failure: Throwable?): String {
        DesktopPlaybackErrorFormatter.findQuotaFailure(failure)?.let { quota ->
            return DesktopPlaybackErrorFormatter.quotaMessage(quota)
        }
        val combined = buildString {
            if (failure != null) {
                for (cause in generateSequence(failure) { it.cause }.take(8)) {
                    if (cause is java.nio.file.AccessDeniedException) {
                        return DesktopStrings[
                            "d_dl_err_permission",
                            "Could not write to the downloads folder. Check folder permissions.",
                        ]
                    }
                    val msg = cause.message?.trim().orEmpty()
                    if (msg.isNotEmpty()) {
                        if (isNotEmpty()) append(' ')
                        append(msg)
                    }
                }
            }
        }
        val lower = combined.lowercase()

        if (DISK_FULL_HINTS.any { it in lower }) {
            return DesktopStrings[
                "d_dl_err_disk_full",
                "Not enough storage space to save this track.",
            ]
        }
        if (PERMISSION_HINTS.any { it in lower }) {
            return DesktopStrings[
                "d_dl_err_permission",
                "Could not write to the downloads folder. Check folder permissions.",
            ]
        }
        if (RATE_LIMIT_HINTS.any { it in lower }) {
            return DesktopStrings[
                "d_dl_err_rate_limited",
                "Too many requests right now. Wait a moment and try again.",
            ]
        }
        if (SERVER_HINTS.any { it in lower }) {
            return DesktopStrings[
                "d_dl_err_server",
                "The provider server is temporarily unavailable. Try again later.",
            ]
        }
        if (UNAVAILABLE_HINTS.any { it in lower }) {
            return DesktopStrings[
                "d_dl_err_unavailable",
                "This track is unavailable on the selected source. Try another provider.",
            ]
        }
        if (RESTRICTED_HINTS.any { it in lower }) {
            return DesktopStrings[
                "d_dl_err_restricted",
                "This track or quality is restricted by the provider. Try another quality or provider.",
            ]
        }
        if (DesktopPlaybackErrorFormatter.isNetworkFailure(failure) || NETWORK_EXTRA_HINTS.any { it in lower }) {
            return DesktopStrings[
                "d_dl_err_network",
                "Network error while downloading. Check your connection and try again.",
            ]
        }
        if (EXTENSION_RUNTIME_HINTS.any { it in lower }) {
            return DesktopStrings[
                "d_dl_err_extension",
                "The extension ran into an error while fetching this track. Try retrying or switching provider.",
            ]
        }
        return DesktopStrings[
            "d_dl_err_generic",
            "Download failed. Please try again or switch provider.",
        ]
    }

    private val DISK_FULL_HINTS = listOf(
        "no space left",
        "enospc",
        "disk full",
        "not enough space",
        "there is not enough space on the disk",
    )

    private val PERMISSION_HINTS = listOf(
        "permission denied",
        "read-only file system",
        "access is denied",
        "accessdenied",
    )

    private val RATE_LIMIT_HINTS = listOf(
        "http 429",
        "status 429",
        "rate limit",
        "too many requests",
    )

    private val SERVER_HINTS = listOf(
        "http 500",
        "http 502",
        "http 503",
        "http 504",
        "status 500",
        "status 502",
        "status 503",
        "status 504",
        "bad gateway",
        "service unavailable",
        "server error",
        "temporarily unavailable",
    )

    private val UNAVAILABLE_HINTS = listOf(
        "not_found",
        "track unavailable",
        "track not found",
        "no enabled download source",
        "could not resolve",
        "no other source",
        "http 404",
        "status 404",
        "nothing was sent",
        "missing or empty",
        "unavailable or excluded",
    )

    private val RESTRICTED_HINTS = listOf(
        "supporter_required",
        "apple_codec_unavailable",
        "quality_unavailable",
        "http 401",
        "http 403",
        "status 401",
        "status 403",
        "forbidden",
        "unauthorized",
        "region",
        "geo",
    )

    private val NETWORK_EXTRA_HINTS = listOf(
        "network",
        "dns",
        "ssl",
        "tls",
        "certificate",
        "socket",
        "unreachable",
        "connection",
        "exceeded size limit",
    )

    private val EXTENSION_RUNTIME_HINTS = listOf(
        "js runtime error",
        "runtime_error",
        "typeerror",
        "referenceerror",
        "syntaxerror",
        "rangeerror",
        "quickjs",
        "native rust extension",
        "native call returned null",
        "unknown native extension error",
        "extension download failed",
        "extension does not implement",
        "invalid segments json",
        "invalid request json",
    )
}
