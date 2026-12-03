package com.music.bitchord.desktop

import java.util.Locale
import kotlin.math.pow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How ReplayGain loudness tags on local audio files are applied when Bit-Perfect is off.
 */
internal enum class DesktopReplayGainMode {
    OFF,
    TRACK,
    ALBUM;

    companion object {
        fun stored(raw: String): DesktopReplayGainMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TRACK
    }
}

internal data class ReplayGainInfo(
    val trackDb: Float? = null,
    val albumDb: Float? = null,
    val trackPeak: Float? = null,
    val albumPeak: Float? = null,
) {
    val isEmpty: Boolean
        get() = trackDb == null && albumDb == null && trackPeak == null && albumPeak == null
}

/**
 * Parses and evaluates `REPLAYGAIN_*` and Opus `R128_*` loudness tags for local audio playback.
 */
internal object DesktopReplayGain {
    private const val KEY_MODE = "replaygain_mode"
    private const val MIN_DB = -30f
    private const val MAX_DB = 24f
    private const val MIN_PEAK = 0.0001f
    private const val MAX_PEAK = 10f
    private const val MIN_LINEAR = 0.05f
    private const val MAX_LINEAR = 4.0f
    private val DB_NUMBER_REGEX = Regex("""([+-]?\d+(?:[.,]\d+)?)""")

    private val _mode = MutableStateFlow(
        DesktopReplayGainMode.stored(DesktopPersistence().string(KEY_MODE, DesktopReplayGainMode.TRACK.name)),
    )
    val mode: StateFlow<DesktopReplayGainMode> = _mode.asStateFlow()

    fun setMode(mode: DesktopReplayGainMode) {
        if (_mode.value == mode) return
        _mode.value = mode
        DesktopPersistence().saveString(KEY_MODE, mode.name)
    }

    /** Parses standard ReplayGain tag strings such as `"-6.42 dB"`, `"+1.20 db"`, or `"-3.5"`. */
    fun parseGainDb(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val match = DB_NUMBER_REGEX.find(raw.trim()) ?: return null
        val parsed = match.groupValues[1].replace(',', '.').toFloatOrNull() ?: return null
        if (!parsed.isFinite()) return null
        return parsed.coerceIn(MIN_DB, MAX_DB)
    }

    /**
     * Parses Opus R128 Q7.8 integer gain tags (`R128_TRACK_GAIN` / `R128_ALBUM_GAIN`), converting
     * from the EBU R128 -23 LUFS reference to the ReplayGain -18 LUFS reference (+5.0 dB).
     */
    fun parseR128GainDb(raw: String?): Float? {
        val q78 = raw?.trim()?.toIntOrNull() ?: return null
        val db = (q78 / 256f) + 5.0f
        if (!db.isFinite()) return null
        return db.coerceIn(MIN_DB, MAX_DB)
    }

    fun parsePeak(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val parsed = raw.trim().replace(',', '.').toFloatOrNull() ?: return null
        if (!parsed.isFinite() || parsed <= 0f) return null
        return parsed.coerceIn(MIN_PEAK, MAX_PEAK)
    }

    fun selectGainDb(info: ReplayGainInfo?, mode: DesktopReplayGainMode): Float? {
        if (info == null || mode == DesktopReplayGainMode.OFF) return null
        return when (mode) {
            DesktopReplayGainMode.OFF -> null
            DesktopReplayGainMode.TRACK -> info.trackDb ?: info.albumDb
            DesktopReplayGainMode.ALBUM -> info.albumDb ?: info.trackDb
        }
    }

    fun selectPeak(info: ReplayGainInfo?, mode: DesktopReplayGainMode): Float? {
        if (info == null || mode == DesktopReplayGainMode.OFF) return null
        return when (mode) {
            DesktopReplayGainMode.OFF -> null
            DesktopReplayGainMode.TRACK -> info.trackPeak ?: info.albumPeak
            DesktopReplayGainMode.ALBUM -> info.albumPeak ?: info.trackPeak
        }
    }

    /**
     * Converts the selected ReplayGain dB offset into a linear amplitude multiplier, capping
     * positive gain against the track/album peak sample value to prevent digital clipping.
     */
    fun computeLinearGain(info: ReplayGainInfo?, mode: DesktopReplayGainMode): Float {
        val db = selectGainDb(info, mode) ?: return 1f
        var linear = 10.0.pow(db / 20.0).toFloat()
        val peak = selectPeak(info, mode)
        if (peak != null && peak > 0f && linear * peak > 1f) {
            linear = 1f / peak
        }
        return linear.coerceIn(MIN_LINEAR, MAX_LINEAR)
    }

    fun formatGainDb(db: Float?): String? =
        db?.let { "%+.2f dB".format(Locale.US, it) }
}
