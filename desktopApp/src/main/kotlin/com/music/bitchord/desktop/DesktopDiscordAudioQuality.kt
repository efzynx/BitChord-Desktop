package com.music.bitchord.desktop

import com.music.bitchord.data.NerdStats
import java.util.Locale

internal fun desktopAudioQualityLine(
    stats: NerdStats.Snapshot?,
    bitPerfect: DesktopBitPerfectStatus? = null,
): String? {
    val bpLabel = formatBitPerfectBadge(bitPerfect)
    if (stats == null) return bpLabel

    val quality = when {
        stats.isDolbyAtmos -> "◗◖ Dolby Atmos"
        stats.isHiRes -> "Hi-Res Lossless"
        stats.isLossless -> "Lossless"
        stats.isHiQuality -> "High Quality"
        else -> null
    }
    val channelLabel = stats.channels?.takeIf { it > 0 }?.let { ch ->
        when (ch) {
            1 -> "Mono"
            2 -> "Stereo"
            else -> "$ch ch"
        }
    }
    val parts = buildList {
        quality?.let(::add)
        NerdStats.codecLabel(stats.mimeType)?.let(::add)
        stats.bitrateKbps?.takeIf { it > 0 }?.let { add("$it kbps") }
        stats.bitDepth?.takeIf { it > 0 }?.let { add("$it-bit") }
        stats.sampleRateHz?.takeIf { it > 0 }?.let {
            val khz = String.format(Locale.ROOT, "%.1f", it / 1000f).removeSuffix(".0")
            add(NerdStats.megahertzLabel(it) ?: "$khz kHz")
        }
        channelLabel?.let(::add)
        bpLabel?.let(::add)
    }
    if (parts.isEmpty()) return null
    val joined = parts.joinToString(PART_SEPARATOR)
    if (joined.length <= DISCORD_TEXT_LIMIT) return joined

    // Drop channel count first if the full metadata string ever overflows Discord's 128-char limit,
    // so bitrate, sample rate, and Bit-Perfect status stay intact.
    if (channelLabel != null) {
        val withoutChannels = parts.filterNot { it === channelLabel }.joinToString(PART_SEPARATOR)
        if (withoutChannels.length <= DISCORD_TEXT_LIMIT) return withoutChannels
    }
    return fitOnPartBoundaries(parts)
}

private fun formatBitPerfectBadge(bitPerfect: DesktopBitPerfectStatus?): String? {
    if (bitPerfect == null || !bitPerfect.active) return null
    return when {
        bitPerfect.exact -> "Bit-Perfect"
        bitPerfect.dacLimited && bitPerfect.sampleRateHz > 0 ->
            "Exclusive DAC (${formatRateKhz(bitPerfect.sampleRateHz)})"
        else -> "Exclusive DAC"
    }
}

private fun fitOnPartBoundaries(parts: List<String>): String {
    val fitted = mutableListOf<String>()
    var length = 0
    for (part in parts) {
        val nextLength = if (fitted.isEmpty()) part.length else length + PART_SEPARATOR.length + part.length
        if (nextLength > DISCORD_TEXT_LIMIT) break
        fitted += part
        length = nextLength
    }
    return if (fitted.isNotEmpty()) {
        fitted.joinToString(PART_SEPARATOR)
    } else {
        parts.first().take(DISCORD_TEXT_LIMIT).trimEnd()
    }
}

private const val PART_SEPARATOR = " · "
private const val DISCORD_TEXT_LIMIT = 128
