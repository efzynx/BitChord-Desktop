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

    fun strictFailure(
        quality: DesktopAudioQuality,
        cause: Throwable? = null,
    ): DesktopStrictQualityException = DesktopStrictQualityException(
        quality = quality,
        reason = if (isNetworkFailure(cause)) {
            DesktopStrictQualityException.Reason.NETWORK_UNSTABLE
        } else {
            DesktopStrictQualityException.Reason.SOURCE_NOT_FOUND
        },
        cause = cause,
    )

    fun format(failure: Throwable?, quality: DesktopAudioQuality): String {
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
