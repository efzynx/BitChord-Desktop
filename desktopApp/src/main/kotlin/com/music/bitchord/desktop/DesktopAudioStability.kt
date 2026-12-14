package com.music.bitchord.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

internal enum class DesktopWasapiMode(val persistedValue: String) {
    PUSH("PUSH"),
    EVENT("EVENT"),
    ;

    val isEventDriven: Boolean get() = this == EVENT

    companion object {
        fun stored(raw: String?): DesktopWasapiMode = when (raw?.trim()?.uppercase()) {
            "EVENT", "EVENT_DRIVEN" -> EVENT
            else -> PUSH
        }
    }
}

/**
 * Runtime audio render stability configuration across Windows (WASAPI) and Linux (ALSA / Java Sound):
 * configurable buffer duration (50-250 ms), elevated native render thread priority (Windows MMCSS
 * "Pro Audio" / Linux POSIX RT-or-nice priority), and Windows WASAPI Push vs Event-Driven mode.
 */
internal object DesktopAudioStability {

    internal const val KEY_BUFFER_MS = "audio_buffer_ms"
    internal const val KEY_REALTIME_PRIORITY = "audio_realtime_priority"
    internal const val KEY_WASAPI_MODE = "audio_wasapi_mode"

    internal const val MIN_BUFFER_MS = 50
    internal const val MAX_BUFFER_MS = 250
    internal const val STEP_BUFFER_MS = 10
    internal const val DEFAULT_BUFFER_MS = 150

    private val persistence = DesktopPersistence()

    private val _bufferMs = MutableStateFlow(
        normalizeBufferMs(persistence.int(KEY_BUFFER_MS, DEFAULT_BUFFER_MS)),
    )
    val bufferMs: StateFlow<Int> = _bufferMs

    private val _realtimePriority = MutableStateFlow(
        persistence.boolean(KEY_REALTIME_PRIORITY, true),
    )
    val realtimePriority: StateFlow<Boolean> = _realtimePriority

    private val _wasapiMode = MutableStateFlow(
        DesktopWasapiMode.stored(persistence.string(KEY_WASAPI_MODE, DesktopWasapiMode.PUSH.persistedValue)),
    )
    val wasapiMode: StateFlow<DesktopWasapiMode> = _wasapiMode

    private val revisionListeners = ArrayList<() -> Unit>(2)

    @Volatile
    private var lastAppliedThreadPriority: Boolean? = null

    fun normalizeBufferMs(ms: Int): Int {
        val clamped = ms.coerceIn(MIN_BUFFER_MS, MAX_BUFFER_MS)
        val stepped = ((clamped - MIN_BUFFER_MS) / STEP_BUFFER_MS.toFloat()).roundToInt() * STEP_BUFFER_MS + MIN_BUFFER_MS
        return stepped.coerceIn(MIN_BUFFER_MS, MAX_BUFFER_MS)
    }

    /** Frame-aligned PCM buffer size in bytes for [format] at [bufferMs] milliseconds. */
    fun bufferBytesFor(
        format: DesktopPcmFormat,
        bufferMs: Int = _bufferMs.value,
    ): Int {
        val ms = normalizeBufferMs(bufferMs)
        val frameBytes = format.frameBytes.coerceAtLeast(1)
        val rate = format.sampleRate.coerceAtLeast(8_000)
        val frames = ((rate.toLong() * ms) / 1_000L).coerceAtLeast(64L)
        return (frames * frameBytes).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    fun setBufferMs(ms: Int) {
        val normalized = normalizeBufferMs(ms)
        if (_bufferMs.value == normalized) return
        persistence.saveInt(KEY_BUFFER_MS, normalized)
        _bufferMs.value = normalized
        notifyListeners()
    }

    fun setRealtimePriority(enabled: Boolean) {
        if (_realtimePriority.value == enabled) return
        persistence.saveBoolean(KEY_REALTIME_PRIORITY, enabled)
        _realtimePriority.value = enabled
        lastAppliedThreadPriority = null
        notifyListeners()
    }

    fun setWasapiMode(mode: DesktopWasapiMode) {
        if (_wasapiMode.value == mode) return
        persistence.saveString(KEY_WASAPI_MODE, mode.persistedValue)
        _wasapiMode.value = mode
        notifyListeners()
    }

    fun onChanged(listener: () -> Unit) {
        synchronized(revisionListeners) {
            revisionListeners.add(listener)
        }
    }

    private fun notifyListeners() {
        val snapshot = synchronized(revisionListeners) { revisionListeners.toList() }
        snapshot.forEach { it.invoke() }
    }

    /**
     * Applies JVM + native OS thread scheduling priority on the calling audio render thread
     * whenever playback starts or the setting toggles. Safe to call repeatedly per audio loop step.
     */
    fun ensureRenderThreadPriority(thread: Thread = Thread.currentThread()) {
        val wanted = _realtimePriority.value
        if (lastAppliedThreadPriority == wanted) return
        lastAppliedThreadPriority = wanted
        runCatching {
            thread.priority = if (wanted) Thread.MAX_PRIORITY else (Thread.NORM_PRIORITY + 2)
        }
        when {
            DesktopPlatform.isWindows -> DesktopWindowsAudio.applyThreadPriority(wanted)
            DesktopPlatform.isLinux -> DesktopLinuxAudio.applyThreadPriority(wanted)
        }
    }
}
