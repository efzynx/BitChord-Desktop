package com.music.bitchord.desktop

import java.util.concurrent.atomic.AtomicLong

/**
 * Windows' shared-mode WASAPI output.
 *
 * Java Sound's DirectSound bridge can claim that a USB endpoint accepts ordinary PCM and then
 * either reject the line or render silence when the Windows mix format is unusually high (for
 * example 384 kHz, 32-bit float). WASAPI shared mode accepts the decoder's normal rate and asks
 * the Windows audio engine to convert it to the endpoint's native mix format.
 */
internal object DesktopWindowsAudio {

    private val generation = AtomicLong(0L)
    private val lifecycleLock = Any()

    private val available: Boolean by lazy {
        DesktopPlatform.isWindows &&
            runCatching { DesktopAnalysisRuntime.loadNative(LIBRARY) }
                .onFailure { DesktopTrackLog.log("native Windows audio unavailable: ${it.message}") }
                .isSuccess
    }

    fun currentGeneration(): Long = generation.get()

    fun isOwner(ownerGeneration: Long): Boolean =
        ownerGeneration > 0L && generation.get() == ownerGeneration

    fun applyThreadPriority(realtime: Boolean): Boolean =
        available && runCatching { nativeApplyAudioThreadPriority(realtime) }.getOrDefault(false)

    fun open(
        device: String,
        format: DesktopPcmFormat,
        bufferMs: Int = DesktopAudioStability.bufferMs.value,
        eventDriven: Boolean = DesktopAudioStability.wasapiMode.value.isEventDriven,
    ): Result<Int> =
        openOwned(device, format, bufferMs, eventDriven).map { it.first }

    fun openOwned(
        device: String,
        format: DesktopPcmFormat,
        bufferMs: Int = DesktopAudioStability.bufferMs.value,
        eventDriven: Boolean = DesktopAudioStability.wasapiMode.value.isEventDriven,
    ): Result<Pair<Int, Long>> = runCatching {
        check(available) { "native Windows audio is unavailable" }
        synchronized(lifecycleLock) {
            val nextGen = generation.incrementAndGet()
            val clampedMs = DesktopAudioStability.normalizeBufferMs(bufferMs)
            val bytes = nativeOpen(
                device,
                format.sampleRate,
                format.channels,
                format.bytesPerSample,
                format.isFloat,
                clampedMs,
                eventDriven,
            )
            if (bytes <= 0) {
                generation.incrementAndGet()
                error(nativeLastError().ifBlank { "WASAPI could not open the audio endpoint" })
            }
            bytes to nextGen
        }
    }

    fun probeExclusiveRates(
        device: String,
        channels: Int,
        validBits: Int,
        containerBits: Int,
        candidateRates: IntArray,
    ): IntArray {
        if (!available || candidateRates.isEmpty()) return intArrayOf()
        return runCatching {
            nativeProbeExclusiveRates(device, channels, validBits, containerBits, candidateRates)
        }.getOrDefault(intArrayOf())
    }

    fun openExclusive(
        device: String,
        sampleRate: Int,
        channels: Int,
        validBits: Int,
        containerBits: Int,
        bufferMs: Int = DesktopAudioStability.bufferMs.value,
        eventDriven: Boolean = DesktopAudioStability.wasapiMode.value.isEventDriven,
    ): Result<Int> =
        openExclusiveOwned(device, sampleRate, channels, validBits, containerBits, bufferMs, eventDriven).map { it.first }

    fun openExclusiveOwned(
        device: String,
        sampleRate: Int,
        channels: Int,
        validBits: Int,
        containerBits: Int,
        bufferMs: Int = DesktopAudioStability.bufferMs.value,
        eventDriven: Boolean = DesktopAudioStability.wasapiMode.value.isEventDriven,
    ): Result<Pair<Int, Long>> = runCatching {
        check(available) { "native Windows audio is unavailable" }
        synchronized(lifecycleLock) {
            val nextGen = generation.incrementAndGet()
            val clampedMs = DesktopAudioStability.normalizeBufferMs(bufferMs)
            val bytes = nativeOpenExclusive(
                device,
                sampleRate,
                channels,
                validBits,
                containerBits,
                clampedMs,
                eventDriven,
            )
            if (bytes <= 0) {
                generation.incrementAndGet()
                error(nativeLastError().ifBlank { "WASAPI exclusive could not open the audio endpoint" })
            }
            bytes to nextGen
        }
    }

    fun write(samples: FloatArray, count: Int, gain: Float, ownerGeneration: Long = currentGeneration()): Int {
        if (!available || !isOwner(ownerGeneration)) return 0
        return nativeWrite(samples, count, gain)
    }

    fun writePcm(bytes: ByteArray, length: Int, ownerGeneration: Long = currentGeneration()): Int {
        if (!available || !isOwner(ownerGeneration)) return -1
        return nativeWritePcm(bytes, length)
    }

    fun framesPlayed(ownerGeneration: Long = currentGeneration()): Long =
        if (available && isOwner(ownerGeneration)) nativeFramesPlayed() else 0L

    fun pause(ownerGeneration: Long = currentGeneration()) {
        if (!available || !isOwner(ownerGeneration)) return
        synchronized(lifecycleLock) {
            if (isOwner(ownerGeneration)) nativePause()
        }
    }

    fun resume(ownerGeneration: Long = currentGeneration()) {
        if (!available || !isOwner(ownerGeneration)) return
        synchronized(lifecycleLock) {
            if (isOwner(ownerGeneration)) nativeResume()
        }
    }

    fun flush(ownerGeneration: Long = currentGeneration()) {
        if (!available || !isOwner(ownerGeneration)) return
        synchronized(lifecycleLock) {
            if (isOwner(ownerGeneration)) nativeFlush()
        }
    }

    fun drain(ownerGeneration: Long = currentGeneration()) {
        if (available && isOwner(ownerGeneration)) nativeDrain()
    }

    fun close(ownerGeneration: Long = currentGeneration()) {
        if (!available) return
        synchronized(lifecycleLock) {
            if (!isOwner(ownerGeneration)) return
            generation.incrementAndGet()
            nativeClose()
        }
    }

    fun deviceName(ownerGeneration: Long = currentGeneration()): String? =
        if (available && isOwner(ownerGeneration)) nativeDeviceName().takeIf(String::isNotBlank) else null

    fun hardwareVolumeInfo(): DesktopHardwareVolumeSnapshot? {
        if (!available) return null
        val name = runCatching { nativeHardwareVolumeName() }.getOrDefault("").trim()
        if (name.isEmpty()) return null
        val range = runCatching { nativeHardwareVolumeRange() }.getOrDefault(DoubleArray(0))
        if (range.size < 4 || range[1] <= range[0]) return null
        return DesktopHardwareVolumeSnapshot(
            controlName = name,
            minDb = range[0],
            maxDb = range[1],
            currentDb = range[2],
            muted = range[3] != 0.0,
        )
    }

    fun setHardwareVolumeDb(db: Double, mute: Boolean): Double? {
        if (!available) return null
        val settled = runCatching { nativeSetHardwareVolumeDb(db, mute) }.getOrDefault(Double.NaN)
        return settled.takeIf { it.isFinite() }
    }

    /**
     * The active render endpoints, keyed by their endpoint id; null when the native library is
     * missing, so the caller can fall back to Java Sound's mixers.
     */
    fun devices(): List<DesktopAudioDevice>? {
        if (!available) return null
        return runCatching {
            nativeDevices().toList().chunked(2).map { (id, name) -> DesktopAudioDevice(id, name.ifBlank { id }, "") }
        }.getOrNull()
    }

    /** Called from the native side when an endpoint is added, removed, enabled or disabled. */
    @JvmStatic
    fun onDevicesChanged() = DesktopAudioDevices.systemChanged()

    @JvmStatic private external fun nativeApplyAudioThreadPriority(realtime: Boolean): Boolean

    @JvmStatic private external fun nativeOpen(
        device: String,
        sampleRate: Int,
        channels: Int,
        bytesPerSample: Int,
        floatingPoint: Boolean,
        bufferMs: Int,
        eventDriven: Boolean,
    ): Int

    @JvmStatic private external fun nativeProbeExclusiveRates(
        device: String,
        channels: Int,
        validBits: Int,
        containerBits: Int,
        candidateRates: IntArray,
    ): IntArray

    @JvmStatic private external fun nativeOpenExclusive(
        device: String,
        sampleRate: Int,
        channels: Int,
        validBits: Int,
        containerBits: Int,
        bufferMs: Int,
        eventDriven: Boolean,
    ): Int

    @JvmStatic private external fun nativeDevices(): Array<String>
    @JvmStatic private external fun nativeWrite(samples: FloatArray, count: Int, gain: Float): Int
    @JvmStatic private external fun nativeWritePcm(bytes: ByteArray, length: Int): Int
    @JvmStatic private external fun nativeFramesPlayed(): Long
    @JvmStatic private external fun nativePause()
    @JvmStatic private external fun nativeResume()
    @JvmStatic private external fun nativeFlush()
    @JvmStatic private external fun nativeDrain()
    @JvmStatic private external fun nativeClose()
    @JvmStatic private external fun nativeDeviceName(): String
    @JvmStatic private external fun nativeLastError(): String
    @JvmStatic private external fun nativeHardwareVolumeName(): String
    @JvmStatic private external fun nativeHardwareVolumeRange(): DoubleArray
    @JvmStatic private external fun nativeSetHardwareVolumeDb(db: Double, mute: Boolean): Double

    private const val LIBRARY = "bitchord_window"
}
