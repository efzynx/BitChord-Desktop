package com.music.bitchord.desktop

import java.util.concurrent.TimeUnit

/**
 * Direct ALSA `hw:card,dev` bit-perfect output bridge for Linux.
 *
 * Uses `bitchord_linux_audio` (dynamically bound to `libasound.so.2` at runtime) and coordinates
 * device release with PipeWire / PulseAudio via [DesktopLinuxAudioReservation].
 */
internal object DesktopLinuxAudio {

    internal data class OpenResult(
        val bufferBytes: Int,
        val msbInS32: Boolean,
        val bufferFrames: Int,
        val deviceName: String,
    )

    internal data class SharedOpenResult(
        val bufferBytes: Int,
        val deviceName: String,
    )

    private val libraryLoaded: Boolean by lazy {
        DesktopPlatform.isLinux &&
            runCatching { DesktopAnalysisRuntime.loadNative(LIBRARY) }
                .onFailure { DesktopTrackLog.log("native Linux ALSA audio unavailable: ${it.message}") }
                .isSuccess
    }

    val available: Boolean
        get() = libraryLoaded && runCatching { nativeAvailable() }.getOrDefault(false)

    val sharedAvailable: Boolean
        get() = libraryLoaded && runCatching { nativeSharedAvailable() }.getOrDefault(false)

    fun devices(): List<DesktopAudioDevice> {
        if (!available) return emptyList()
        return runCatching {
            nativeDevices().toList().chunked(2).mapNotNull { pair ->
                val id = pair.getOrNull(0)?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                val name = pair.getOrNull(1)?.ifBlank { id } ?: id
                DesktopAudioDevice(id = id, name = name, description = "ALSA Direct ($id)")
            }
        }.getOrDefault(emptyList())
    }

    fun applyThreadPriority(realtime: Boolean): Boolean =
        libraryLoaded && runCatching { nativeApplyAudioThreadPriority(realtime) }.getOrDefault(false)

    fun probeSupportedRates(hwDevice: String, channels: Int, candidateRates: IntArray): IntArray {
        if (!available || hwDevice.isBlank() || candidateRates.isEmpty()) return intArrayOf()
        val alreadyHeld = DesktopLinuxAudioReservation.heldCard() == parseAlsaCard(hwDevice)
        val reserved = !alreadyHeld && DesktopLinuxAudioReservation.acquire(hwDevice)
        return try {
            runCatching { nativeProbeSupportedRates(hwDevice, channels, candidateRates) }
                .getOrDefault(intArrayOf())
        } finally {
            if (reserved) DesktopLinuxAudioReservation.release()
        }
    }

    fun openExclusive(
        hwDevice: String,
        friendlyName: String,
        sampleRate: Int,
        channels: Int,
        validBits: Int,
        containerBits: Int,
        tryMsbS32For24: Boolean,
        bufferMs: Int = DesktopAudioStability.bufferMs.value,
    ): Result<OpenResult> = runCatching {
        check(available) { "ALSA direct audio library is unavailable" }
        val clampedMs = DesktopAudioStability.normalizeBufferMs(bufferMs)
        val alreadyHeld = DesktopLinuxAudioReservation.heldCard() == parseAlsaCard(hwDevice)
        val reserved = !alreadyHeld && DesktopLinuxAudioReservation.acquire(hwDevice)
        var info = nativeOpen(
            hwDevice,
            friendlyName,
            sampleRate,
            channels,
            validBits,
            containerBits,
            tryMsbS32For24,
            clampedMs,
        )
        // Some audio servers take slightly longer to finish closing their handle after ReleaseDevice1.
        if (info.isEmpty() && (reserved || alreadyHeld)) {
            Thread.sleep(RETRY_DELAY_MS)
            info = nativeOpen(
                hwDevice,
                friendlyName,
                sampleRate,
                channels,
                validBits,
                containerBits,
                tryMsbS32For24,
                clampedMs,
            )
        }
        if (info.size < 3 || info[0] <= 0) {
            if (reserved) DesktopLinuxAudioReservation.release()
            error(nativeLastError().ifBlank { "ALSA could not open $hwDevice exclusively" })
        }
        OpenResult(
            bufferBytes = info[0],
            msbInS32 = info[1] != 0,
            bufferFrames = info[2],
            deviceName = friendlyName.ifBlank { hwDevice },
        )
    }

    fun writePcm(bytes: ByteArray, length: Int): Int {
        if (!available) return -1
        val written = nativeWritePcm(bytes, length)
        val xruns = runCatching { nativeConsumeXrunCount() }.getOrDefault(0L)
        if (xruns > 0L) {
            DesktopTrackLog.log("ALSA Direct recovered $xruns xrun(s)/suspend(s) during playback")
        }
        return written
    }

    fun framesPlayed(): Long =
        if (available) nativeFramesPlayed() else 0L

    fun pause() {
        if (available) nativePause()
    }

    fun resume() {
        if (available) nativeResume()
    }

    fun flush() {
        if (available) nativeFlush()
    }

    fun drain() {
        if (available) nativeDrain()
    }

    fun close() {
        if (available) nativeClose()
        DesktopLinuxAudioReservation.release()
    }

    fun openSharedPulse(
        selectedId: String,
        format: DesktopPcmFormat,
        bufferMs: Int = DesktopAudioStability.bufferMs.value,
    ): Result<SharedOpenResult> = runCatching {
        check(sharedAvailable) { "PipeWire/PulseAudio shared backend is unavailable" }
        val (sinkName, friendlyLabel) = resolveSharedPulseTarget(selectedId).getOrThrow()
        val clampedMs = DesktopAudioStability.normalizeBufferMs(bufferMs)
        val bufferBytes = nativeSharedOpen(
            sinkName.orEmpty(),
            format.sampleRate,
            format.channels,
            format.bytesPerSample,
            format.isFloat,
            clampedMs,
        )
        if (bufferBytes <= 0) {
            error(sharedLastError() ?: "Could not open PipeWire/PulseAudio shared stream")
        }
        val activeName = friendlyLabel
            ?: nativeSharedDeviceName().takeIf(String::isNotBlank)
            ?: "PipeWire / PulseAudio"
        SharedOpenResult(bufferBytes = bufferBytes, deviceName = activeName)
    }

    fun writeSharedPulse(bytes: ByteArray, length: Int): Int =
        if (sharedAvailable) nativeSharedWrite(bytes, length) else -1

    fun framesPlayedSharedPulse(): Long =
        if (sharedAvailable) nativeSharedFramesPlayed() else 0L

    fun pauseSharedPulse() {
        if (sharedAvailable) nativeSharedPause()
    }

    fun resumeSharedPulse() {
        if (sharedAvailable) nativeSharedResume()
    }

    fun flushSharedPulse() {
        if (sharedAvailable) nativeSharedFlush()
    }

    fun drainSharedPulse() {
        if (sharedAvailable) nativeSharedDrain()
    }

    fun closeSharedPulse() {
        if (sharedAvailable) nativeSharedClose()
    }

    fun sharedLastError(): String? =
        if (sharedAvailable) nativeSharedLastError().takeIf(String::isNotBlank) else null

    fun lastError(): String? =
        if (available) nativeLastError().takeIf(String::isNotBlank) else null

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
     * Ensures the ALSA hardware DAC mixer for an explicit ALSA device selection (such as
     * `"DC04U [plughw:1,0]"`) is unmuted at unity gain (0 dB, or hardware max if below 0 dB),
     * preventing shared playback from inheriting PipeWire or prior mixer attenuation.
     */
    fun ensureUnityVolumeForSelection(selectedId: String): Double? {
        if (!available) return null
        val (card, dev) = parseAlsaCardAndDevice(selectedId) ?: return null
        val settled = runCatching { nativeEnsureHardwareUnityDb("hw:$card,$dev") }.getOrDefault(Double.NaN)
        return settled.takeIf { it.isFinite() }
    }

    /**
     * Maps any desktop device selection (ALSA `hw:X,Y`, `plughw:X,Y`, JavaSound `plughw:X,Y` labels,
     * or friendly device name) to a direct ALSA `hw:X,Y` id present in [hwDevices].
     *
     * When [DesktopAudioDevices.SYSTEM_DEFAULT] is active, consults the user's PipeWire / PulseAudio
     * default sink first so bit-perfect output follows the OS default (e.g. a USB DAC) rather than
     * always locking onto card 0.
     */
    fun resolveHwTarget(
        selectedId: String,
        hwDevices: List<DesktopAudioDevice>,
        systemDefaultHwId: String? = null,
    ): DesktopAudioDevice? {
        if (hwDevices.isEmpty()) return null
        if (selectedId == DesktopAudioDevices.SYSTEM_DEFAULT) {
            return resolveDefaultHwDevice(hwDevices, systemDefaultHwId)
        }
        parseAlsaCardAndDevice(selectedId)?.let { (card, dev) ->
            val targetId = "hw:$card,$dev"
            hwDevices.firstOrNull { it.id == targetId }?.let { return it }
            return DesktopAudioDevice(targetId, targetId, "ALSA Direct ($targetId)")
        }
        val lower = selectedId.lowercase()
        hwDevices.firstOrNull { it.id.equals(selectedId, ignoreCase = true) }?.let { return it }
        hwDevices.firstOrNull { device ->
            val devLower = device.name.lowercase()
            devLower == lower || devLower in lower || lower in devLower
        }?.let { return it }
        // Only fall back to the OS default card when the user asked for a pulse/pipewire virtual default mixer.
        return if ("pulse" in lower || "pipewire" in lower || "default" in lower) {
            resolveDefaultHwDevice(hwDevices, systemDefaultHwId)
        } else {
            null
        }
    }

    private fun resolveDefaultHwDevice(
        hwDevices: List<DesktopAudioDevice>,
        systemDefaultHwId: String?,
    ): DesktopAudioDevice {
        val preferredHwId = systemDefaultHwId ?: run {
            val heldCard = DesktopLinuxAudioReservation.heldCard()
            if (heldCard != null) {
                hwDevices.firstOrNull { parseAlsaCard(it.id) == heldCard }?.id
            } else {
                resolveSystemDefaultHwId()
            }
        }
        if (!preferredHwId.isNullOrBlank()) {
            hwDevices.firstOrNull { it.id.equals(preferredHwId, ignoreCase = true) }?.let { return it }
            parseAlsaCard(preferredHwId)?.let { card ->
                hwDevices.firstOrNull { parseAlsaCard(it.id) == card }?.let { return it }
            }
        }
        return hwDevices.first()
    }

    internal fun resolveSystemDefaultHwId(): String? {
        if (!DesktopPlatform.isLinux) return null
        runCommandText("wpctl", "inspect", "@DEFAULT_AUDIO_SINK@")?.let { output ->
            parseAlsaCardDeviceFromProperties(output)?.let { return it }
        }
        val defaultSink = runCommandText("pactl", "get-default-sink")?.trim()?.takeIf { it.isNotBlank() }
            ?: return null
        val sinksDump = runCommandText("pactl", "list", "sinks") ?: return null
        return parseDefaultSinkHwFromPactl(defaultSink, sinksDump)
    }

    internal fun parseAlsaCardDeviceFromProperties(text: String): String? {
        val card = ALSA_CARD_PROP_PATTERN.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: return null
        val dev = ALSA_DEVICE_PROP_PATTERN.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        return "hw:$card,$dev"
    }

    internal fun parseDefaultSinkHwFromPactl(defaultSinkName: String, sinksOutput: String): String? {
        val sinkHeaderPattern = Regex("""^\s*Name:\s*(\S+)\s*$""", RegexOption.MULTILINE)
        val matches = sinkHeaderPattern.findAll(sinksOutput).toList()
        for (i in matches.indices) {
            val name = matches[i].groupValues[1]
            if (name != defaultSinkName) continue
            val blockEnd = matches.getOrNull(i + 1)?.range?.first ?: sinksOutput.length
            val block = sinksOutput.substring(matches[i].range.first, blockEnd)
            return parseAlsaCardDeviceFromProperties(block)
        }
        return null
    }

    internal fun resolveSharedPulseTarget(
        selectedId: String,
        pactlSinksOutput: String? = null,
    ): Result<Pair<String?, String?>> = runCatching {
        if (selectedId == DesktopAudioDevices.SYSTEM_DEFAULT) return@runCatching null to null
        val coords = parseAlsaCardAndDevice(selectedId)
        val lower = selectedId.lowercase()
        if (coords == null && ("default" in lower || "pulse" in lower || "pipewire" in lower)) {
            return@runCatching null to null
        }
        val sinksDump = pactlSinksOutput ?: runCommandText("pactl", "list", "sinks")
            ?: error("pactl sink listing unavailable")
        if (coords != null) {
            return@runCatching parseSinkForCoordsFromPactl(coords.first, coords.second, sinksDump)
                ?: error("No active PipeWire/PulseAudio sink for card=${coords.first}, device=${coords.second}")
        }
        parseSinkByNameHintFromPactl(selectedId, sinksDump)
            ?: error("No active PipeWire/PulseAudio sink matching '$selectedId'")
    }

    internal fun parseSinkForCoordsFromPactl(
        targetCard: Int,
        targetDevice: Int,
        sinksOutput: String,
    ): Pair<String, String>? {
        val blocks = parsePactlSinkBlocks(sinksOutput)
        val exact = blocks.filter { it.card == targetCard && (it.device ?: 0) == targetDevice }
        val chosen = exact.firstOrNull { !it.state.equals("SUSPENDED", ignoreCase = true) }
            ?: exact.firstOrNull()
            ?: return null
        return chosen.name to (chosen.description.ifBlank { chosen.name })
    }

    private fun parseSinkByNameHintFromPactl(selectedId: String, sinksOutput: String): Pair<String, String>? {
        val needle = selectedId.trim().lowercase()
        if (needle.isEmpty()) return null
        val blocks = parsePactlSinkBlocks(sinksOutput)
        val matched = blocks.firstOrNull {
            it.name.equals(selectedId, ignoreCase = true) ||
                it.description.equals(selectedId, ignoreCase = true) ||
                needle in it.description.lowercase() ||
                it.description.lowercase() in needle
        } ?: return null
        return matched.name to (matched.description.ifBlank { matched.name })
    }

    private data class PactlSinkBlock(
        val name: String,
        val state: String,
        val description: String,
        val card: Int?,
        val device: Int?,
    )

    private fun parsePactlSinkBlocks(sinksOutput: String): List<PactlSinkBlock> {
        val sinkHeaderPattern = Regex("""^\s*Name:\s*(\S+)\s*$""", RegexOption.MULTILINE)
        val statePattern = Regex("""^\s*State:\s*(\S+)\s*$""", RegexOption.MULTILINE)
        val descPattern = Regex("""^\s*Description:\s*(.+?)\s*$""", RegexOption.MULTILINE)
        val matches = sinkHeaderPattern.findAll(sinksOutput).toList()
        val result = ArrayList<PactlSinkBlock>(matches.size)
        for (i in matches.indices) {
            val nameStart = matches[i].range.first
            val name = matches[i].groupValues[1]
            val prevNameEnd = if (i == 0) 0 else matches[i - 1].range.last
            val headerStart = sinksOutput.lastIndexOf("Sink #", nameStart)
                .takeIf { it >= prevNameEnd }
                ?: prevNameEnd
            val nextHeaderStart = matches.getOrNull(i + 1)?.let { next ->
                sinksOutput.lastIndexOf("Sink #", next.range.first)
                    .takeIf { it > nameStart }
                    ?: next.range.first
            } ?: sinksOutput.length
            val headerSlice = sinksOutput.substring(headerStart, nameStart)
            val bodySlice = sinksOutput.substring(nameStart, nextHeaderStart)
            val state = statePattern.find(headerSlice)?.groupValues?.getOrNull(1)
                ?: statePattern.find(bodySlice)?.groupValues?.getOrNull(1)
                ?: ""
            val description = descPattern.find(bodySlice)?.groupValues?.getOrNull(1).orEmpty()
            val card = ALSA_CARD_PROP_PATTERN.find(bodySlice)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val dev = ALSA_DEVICE_PROP_PATTERN.find(bodySlice)?.groupValues?.getOrNull(1)?.toIntOrNull()
            result += PactlSinkBlock(name = name, state = state, description = description, card = card, device = dev)
        }
        return result
    }

    private fun runCommandText(vararg command: String): String? = runCatching {
        val process = ProcessBuilder(*command)
            .redirectErrorStream(false)
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        if (!process.waitFor(COMMAND_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
            process.destroyForcibly()
            return null
        }
        if (process.exitValue() == 0) output else null
    }.getOrNull()

    fun parseAlsaCard(spec: String): Int? =
        parseAlsaCardAndDevice(spec)?.first

    fun parseAlsaCardAndDevice(spec: String): Pair<Int, Int>? {
        val match = ALSA_HW_PATTERN.find(spec) ?: return null
        val card = match.groupValues[1].toIntOrNull() ?: return null
        val dev = match.groupValues[2].toIntOrNull() ?: 0
        return card to dev
    }

    @JvmStatic private external fun nativeAvailable(): Boolean
    @JvmStatic private external fun nativeDevices(): Array<String>
    @JvmStatic private external fun nativeProbeSupportedRates(
        hwDevice: String,
        channels: Int,
        candidateRates: IntArray,
    ): IntArray
    @JvmStatic private external fun nativeApplyAudioThreadPriority(realtime: Boolean): Boolean
    @JvmStatic private external fun nativeOpen(
        hwDevice: String,
        friendlyName: String,
        sampleRate: Int,
        channels: Int,
        validBits: Int,
        containerBits: Int,
        tryMsbS32For24: Boolean,
        bufferMs: Int,
    ): IntArray
    @JvmStatic private external fun nativeWritePcm(bytes: ByteArray, length: Int): Int
    @JvmStatic private external fun nativeConsumeXrunCount(): Long
    @JvmStatic private external fun nativeFramesPlayed(): Long
    @JvmStatic private external fun nativePause()
    @JvmStatic private external fun nativeResume()
    @JvmStatic private external fun nativeFlush()
    @JvmStatic private external fun nativeDrain()
    @JvmStatic private external fun nativeClose()
    @JvmStatic private external fun nativeLastError(): String
    @JvmStatic private external fun nativeHardwareVolumeName(): String
    @JvmStatic private external fun nativeHardwareVolumeRange(): DoubleArray
    @JvmStatic private external fun nativeSetHardwareVolumeDb(db: Double, mute: Boolean): Double
    @JvmStatic private external fun nativeEnsureHardwareUnityDb(hwDevice: String): Double
    @JvmStatic private external fun nativeSharedAvailable(): Boolean
    @JvmStatic private external fun nativeSharedOpen(
        sinkName: String,
        sampleRate: Int,
        channels: Int,
        bytesPerSample: Int,
        isFloat: Boolean,
        bufferMs: Int,
    ): Int
    @JvmStatic private external fun nativeSharedWrite(bytes: ByteArray, length: Int): Int
    @JvmStatic private external fun nativeSharedFramesPlayed(): Long
    @JvmStatic private external fun nativeSharedPause()
    @JvmStatic private external fun nativeSharedResume()
    @JvmStatic private external fun nativeSharedFlush()
    @JvmStatic private external fun nativeSharedDrain()
    @JvmStatic private external fun nativeSharedClose()
    @JvmStatic private external fun nativeSharedDeviceName(): String
    @JvmStatic private external fun nativeSharedLastError(): String

    private const val LIBRARY = "bitchord_linux_audio"
    private const val RETRY_DELAY_MS = 90L
    private const val COMMAND_TIMEOUT_MS = 600L
    private val ALSA_HW_PATTERN = Regex("""(?:plug)?hw:(\d+)(?:,(\d+))?""", RegexOption.IGNORE_CASE)
    private val ALSA_CARD_PROP_PATTERN = Regex("""alsa\.card\s*=\s*"(\d+)"""")
    private val ALSA_DEVICE_PROP_PATTERN = Regex("""alsa\.device\s*=\s*"(\d+)"""")
}
