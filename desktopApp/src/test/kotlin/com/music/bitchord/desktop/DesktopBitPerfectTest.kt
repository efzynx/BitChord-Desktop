package com.music.bitchord.desktop

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Unit tests for desktop bit-perfect PCM negotiation, packing, resampling, and ALSA device routing. */
class DesktopBitPerfectTest {

    @Test
    fun `rankRates prioritizes exact rate then same-family upsampling before cross-family`() {
        val offered = listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000)

        assertEquals(
            listOf(44_100, 88_200, 176_400, 48_000, 96_000, 192_000),
            DesktopBitPerfectPcm.rankRates(44_100, offered),
        )
        assertEquals(
            listOf(96_000, 192_000, 48_000, 176_400, 88_200, 44_100),
            DesktopBitPerfectPcm.rankRates(96_000, offered),
        )
    }

    @Test
    fun `outputBits and dacBits select smallest lossless container or fall back cleanly`() {
        assertEquals(16, DesktopBitPerfectPcm.outputBits(16, listOf(16, 24, 32)))
        assertEquals(32, DesktopBitPerfectPcm.outputBits(24, listOf(16, 32)))
        assertNull(DesktopBitPerfectPcm.outputBits(24, listOf(16)))
        assertEquals(16, DesktopBitPerfectPcm.dacBits(24, listOf(16)))
    }

    @Test
    fun `packLeftAligned32 encodes 16-bit and all 24-bit or 32-bit container variants accurately`() {
        val samples = intArrayOf(0x12345600, -0x00800000)

        val out16 = ByteArray(4)
        assertEquals(4, DesktopBitPerfectPcm.packLeftAligned32(samples, 2, containerBits = 16, alsaLsb24 = false, out16))
        assertContentEquals(
            byteArrayOf(0x34, 0x12, 0x80.toByte(), 0xFF.toByte()),
            out16,
        )

        val out24Packed = ByteArray(6)
        assertEquals(6, DesktopBitPerfectPcm.packLeftAligned32(samples, 2, containerBits = 24, alsaLsb24 = false, out24Packed))
        assertContentEquals(
            byteArrayOf(0x56, 0x34, 0x12, 0x00, 0x80.toByte(), 0xFF.toByte()),
            out24Packed,
        )

        val outS24Lsb32 = ByteArray(8)
        assertEquals(8, DesktopBitPerfectPcm.packLeftAligned32(samples, 2, containerBits = 32, alsaLsb24 = true, outS24Lsb32))
        assertContentEquals(
            byteArrayOf(
                0x56, 0x34, 0x12, 0x00,
                0x00, 0x80.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            ),
            outS24Lsb32,
        )

        val outS32Msb = ByteArray(8)
        assertEquals(8, DesktopBitPerfectPcm.packLeftAligned32(samples, 2, containerBits = 32, alsaLsb24 = false, outS32Msb))
        assertContentEquals(
            byteArrayOf(
                0x00, 0x56, 0x34, 0x12,
                0x00, 0x00, 0x80.toByte(), 0xFF.toByte(),
            ),
            outS32Msb,
        )
    }

    @Test
    fun `DacFormatConverter preserves true digital silence and resamples tones without clipping`() {
        assertTrue(DesktopDacFormatConverter.canResample(96_000, 48_000))
        assertTrue(DesktopDacFormatConverter.canResample(44_100, 48_000))

        val silent = DesktopDacFormatConverter(
            channels = 2,
            inputRate = 96_000,
            outputRate = 48_000,
            validBits = 16,
            containerBits = 16,
        )
        val zeros = IntArray(512)
        val silentOut = ByteArray(silent.maxOutputBytesFor(zeros.size))
        val silentBytes = silent.process(zeros, zeros.size, silentOut)
        for (i in 0 until silentBytes) {
            assertEquals(0.toByte(), silentOut[i], "non-zero dither on silent byte $i")
        }

        val converter = DesktopDacFormatConverter(
            channels = 2,
            inputRate = 96_000,
            outputRate = 48_000,
            validBits = 16,
            containerBits = 16,
        )
        val inFrames = 2_048
        val sine = IntArray(inFrames * 2)
        for (f in 0 until inFrames) {
            val s = (sin(2.0 * PI * 1_000.0 * f / 96_000.0) * 1_800_000_000.0).toInt()
            sine[f * 2] = s
            sine[f * 2 + 1] = s
        }
        val out = ByteArray(converter.maxOutputBytesFor(sine.size))
        val written = converter.process(sine, sine.size, out)
        val (drained, done) = converter.drain(out.copyOf())
        assertTrue(done)
        assertTrue(written > 1_000)
        assertTrue(drained >= 0)

        var peak = 0
        for (at in 0 until written - 1 step 2) {
            val sample = ((out[at].toInt() and 0xFF) or (out[at + 1].toInt() shl 8)).toShort().toInt()
            peak = maxOf(peak, abs(sample))
        }
        assertTrue(peak in 20_000..32_767, "resampled peak out of expected range: $peak")
    }

    @Test
    fun `Linux ALSA card parsing and device resolution cover hardware and virtual defaults`() {
        assertEquals(0 to 0, DesktopLinuxAudio.parseAlsaCardAndDevice("hw:0,0"))
        assertEquals(2 to 3, DesktopLinuxAudio.parseAlsaCardAndDevice("plughw:2,3"))
        assertEquals(1 to 0, DesktopLinuxAudio.parseAlsaCardAndDevice("PCH [HDA Intel], hw:1"))
        assertNull(DesktopLinuxAudio.parseAlsaCardAndDevice("pipewire"))

        val hwDevices = listOf(
            DesktopAudioDevice("hw:0,0", "ALC897 Analog", "ALSA Direct (hw:0,0)"),
            DesktopAudioDevice("hw:1,0", "USB-C DAC", "ALSA Direct (hw:1,0)"),
        )
        assertEquals(
            "hw:0,0",
            DesktopLinuxAudio.resolveHwTarget(DesktopAudioDevices.SYSTEM_DEFAULT, hwDevices, systemDefaultHwId = "")?.id,
        )
        assertEquals(
            "hw:1,0",
            DesktopLinuxAudio.resolveHwTarget(
                DesktopAudioDevices.SYSTEM_DEFAULT,
                hwDevices,
                systemDefaultHwId = "hw:1,0",
            )?.id,
        )
        assertEquals("hw:1,0", DesktopLinuxAudio.resolveHwTarget("plughw:1,0", hwDevices)?.id)
        assertEquals("hw:1,0", DesktopLinuxAudio.resolveHwTarget("USB-C DAC", hwDevices)?.id)
        assertEquals(
            "hw:0,0",
            DesktopLinuxAudio.resolveHwTarget("PipeWire Mixer", hwDevices, systemDefaultHwId = "")?.id,
        )
        assertEquals(
            "hw:1,0",
            DesktopLinuxAudio.resolveHwTarget("alsa_playback.java [default]", hwDevices, systemDefaultHwId = "hw:1,0")?.id,
        )
        assertNull(DesktopLinuxAudio.resolveHwTarget("Bluetooth Headset", hwDevices))
    }

    @Test
    fun `DesktopBitPerfectStatus formats rate and depth summaries`() {
        val exact = DesktopBitPerfectStatus(
            active = true,
            driver = "ALSA Direct",
            deviceName = "ALC897 Analog",
            sampleRateHz = 44_100,
            outputBits = 16,
            sourceBits = 16,
            sourceRateHz = 44_100,
            exact = true,
        )
        assertEquals("44.1 kHz · 16-bit", exact.label)

        val limited = DesktopBitPerfectStatus(
            active = true,
            driver = "ALSA Direct",
            deviceName = "ALC897 Analog",
            sampleRateHz = 96_000,
            outputBits = 24,
            sourceBits = 24,
            sourceRateHz = 192_000,
            exact = false,
            dacLimited = true,
        )
        assertEquals("192 kHz -> 96 kHz · 24-bit", limited.label)

        assertFalse(DesktopBitPerfectStatus().active)
        assertNull(DesktopBitPerfectStatus().label)
    }

    @Test
    fun `DesktopDacVolume maps dB linearly across hardware range and falls back to null when fixed`() {
        val snap = DesktopHardwareVolumeSnapshot(
            controlName = "Master",
            minDb = -65.25,
            maxDb = 0.0,
            currentDb = -22.50,
            muted = false,
        )
        assertTrue(snap.available)
        val frac = DesktopDacVolume.fractionOf(snap)
        assertTrue(frac in 0.64f..0.67f, "expected ~0.655 for -22.5 dB, got $frac")
        assertEquals(0.0, DesktopDacVolume.dbOf(snap, 1f), 1e-6)
        assertEquals(-65.25, DesktopDacVolume.dbOf(snap, 0f), 1e-6)

        val wideSnap = DesktopHardwareVolumeSnapshot("USB DAC", minDb = -127.0, maxDb = 0.0, currentDb = -40.0)
        // Floors at -80 dB so wide-range USB DAC sliders stay responsive across the full travel.
        assertEquals(0.5f, DesktopDacVolume.fractionOf(wideSnap), 0.01f)

        var lastDb: Double? = null
        var lastMute: Boolean? = null
        try {
            DesktopDacVolume.onOpened(
                initial = snap,
                setter = { db, mute ->
                    lastDb = db
                    lastMute = mute
                    db
                },
            )
            assertEquals(frac, DesktopDacVolume.level.value!!, 0.01f)

            DesktopDacVolume.set(1.0f)
            assertEquals(1.0f, DesktopDacVolume.level.value!!, 0.001f)
            val deadline1 = System.currentTimeMillis() + 500
            while (lastDb == null && System.currentTimeMillis() < deadline1) Thread.sleep(10)
            assertEquals(0.0, lastDb!!, 0.05)
            assertEquals(false, lastMute)

            DesktopDacVolume.toggleMute()
            assertEquals(0f, DesktopDacVolume.level.value!!, 0.001f)
            val deadline2 = System.currentTimeMillis() + 500
            while (lastMute != true && System.currentTimeMillis() < deadline2) Thread.sleep(10)
            assertEquals(true, lastMute)

            DesktopDacVolume.onOpened(initial = null, setter = { _, _ -> null })
            assertNull(DesktopDacVolume.level.value)
        } finally {
            DesktopDacVolume.onClosed()
        }
    }

    @Test
    fun `DesktopDacVolume switches cleanly between Fixed 100pct and Hardware DAC control`() {
        assertEquals(
            0.0,
            DesktopDacVolume.unityDbFor(DesktopHardwareVolumeSnapshot("PCM", -80.0, 0.0, -30.0)),
            1e-6,
        )
        assertEquals(
            0.0,
            DesktopDacVolume.unityDbFor(DesktopHardwareVolumeSnapshot("PCM", -60.0, 6.0, -24.0)),
            1e-6,
        )
        assertEquals(
            -3.0,
            DesktopDacVolume.unityDbFor(DesktopHardwareVolumeSnapshot("PCM", -80.0, -3.0, -30.0)),
            1e-6,
        )

        val previousMode = DesktopBitPerfect.volumeMode.value
        var hwDb = -32.0
        var hwMuted = true
        val reader = {
            DesktopHardwareVolumeSnapshot("Master", minDb = -64.0, maxDb = 0.0, currentDb = hwDb, muted = hwMuted)
        }
        val setter: (Double, Boolean) -> Double? = { db, mute ->
            hwDb = db
            hwMuted = mute
            db
        }

        try {
            DesktopBitPerfect.setVolumeMode(DesktopBitPerfectVolumeMode.FIXED_FULL)
            DesktopDacVolume.onOpened(
                initial = reader(),
                setter = setter,
                infoReader = reader,
                volumeMode = DesktopBitPerfectVolumeMode.FIXED_FULL,
            )
            assertNull(DesktopDacVolume.level.value)
            val deadline1 = System.currentTimeMillis() + 500
            while ((hwMuted || abs(hwDb) > 0.01) && System.currentTimeMillis() < deadline1) Thread.sleep(10)
            assertEquals(0.0, hwDb, 1e-3)
            assertFalse(hwMuted)

            // Switch live to Hardware DAC control: slider unlocks and tracks current DAC dB.
            hwDb = -16.0
            DesktopBitPerfect.setVolumeMode(DesktopBitPerfectVolumeMode.HARDWARE_DAC)
            val deadline2 = System.currentTimeMillis() + 500
            while (DesktopDacVolume.level.value == null && System.currentTimeMillis() < deadline2) Thread.sleep(10)
            val unlockedLevel = assertNotNull(DesktopDacVolume.level.value)
            assertTrue(unlockedLevel in 0.70f..0.80f, "expected ~0.75 for -16 dB, got $unlockedLevel")

            // Switch back live to Fixed 100%: slider locks again and DAC returns to 0 dB.
            DesktopBitPerfect.setVolumeMode(DesktopBitPerfectVolumeMode.FIXED_FULL)
            assertNull(DesktopDacVolume.level.value)
            val deadline3 = System.currentTimeMillis() + 500
            while (abs(hwDb) > 0.01 && System.currentTimeMillis() < deadline3) Thread.sleep(10)
            assertEquals(0.0, hwDb, 1e-3)
        } finally {
            DesktopDacVolume.onClosed()
            DesktopBitPerfect.setVolumeMode(previousMode)
        }
    }

    @Test
    fun `openAfterLinuxExclusiveHandoff skips wait when inactive and settles plus retries when releasing ALSA Direct`() {
        val noHandoffSleeps = mutableListOf<Long>()
        val immediate = openAfterLinuxExclusiveHandoff(
            wasLinuxExclusive = false,
            sleep = { noHandoffSleeps += it },
        ) { index, isFinal ->
            assertEquals(0, index)
            assertTrue(isFinal)
            "shared"
        }
        assertEquals("shared", immediate)
        assertTrue(noHandoffSleeps.isEmpty())

        val handoffSleeps = mutableListOf<Long>()
        var attempts = 0
        val recovered = openAfterLinuxExclusiveHandoff(
            wasLinuxExclusive = true,
            settleDelayMs = 180L,
            retryDelayMs = 100L,
            maxAttempts = 3,
            sleep = { handoffSleeps += it },
        ) { index, isFinal ->
            attempts++
            if (index < 2) {
                assertFalse(isFinal)
                error("mixer still settling")
            }
            assertTrue(isFinal)
            "recovered"
        }
        assertEquals("recovered", recovered)
        assertEquals(3, attempts)
        assertEquals(listOf(180L, 100L, 100L), handoffSleeps)
    }

    @Test
    fun `DesktopDacVolume restores pre-Bit-Perfect hardware level on close in HARDWARE_DAC mode`() {
        var hwDb = -12.0
        var hwMuted = false
        val reader = {
            DesktopHardwareVolumeSnapshot("PCM", minDb = -80.0, maxDb = 0.0, currentDb = hwDb, muted = hwMuted)
        }
        val setter: (Double, Boolean) -> Double? = { db, mute ->
            hwDb = db
            hwMuted = mute
            db
        }

        try {
            DesktopDacVolume.onOpened(
                initial = reader(),
                setter = setter,
                infoReader = reader,
                volumeMode = DesktopBitPerfectVolumeMode.HARDWARE_DAC,
            )
            DesktopDacVolume.set(0.25f)
            val deadline = System.currentTimeMillis() + 500
            while (hwDb > -20.0 && System.currentTimeMillis() < deadline) Thread.sleep(10)
            assertTrue(hwDb < -20.0, "expected attenuated DAC volume before closing, got $hwDb")

            // Closing Bit-Perfect before opening shared YT Music must restore initial DAC mixer level.
            DesktopDacVolume.onClosed()
            assertNull(DesktopDacVolume.level.value)
            assertEquals(-12.0, hwDb, 1e-3)
            assertFalse(hwMuted)
        } finally {
            DesktopDacVolume.onClosed()
        }

        assertEquals(1 to 0, DesktopLinuxAudio.parseAlsaCardAndDevice("DC04U [plughw:1,0]"))
    }

    @Test
    fun `openSharedLineWithRetry releases busy prior hardware line before retrying`() {
        var lineBusy = true
        val sleeps = mutableListOf<Long>()
        var attempts = 0
        val result = openSharedLineWithRetry(
            hasPreviousLine = { lineBusy },
            releasePreviousLine = { lineBusy = false },
            settleDelayMs = 40L,
            sleep = { sleeps += it },
        ) {
            attempts++
            if (lineBusy) error("line with format PCM_SIGNED 48000.0 Hz not supported")
            "opened-shared"
        }
        assertEquals("opened-shared", result)
        assertEquals(2, attempts)
        assertFalse(lineBusy)
        assertEquals(listOf(40L), sleeps)

        // When no prior line is held, failure must surface directly without sleeping or retrying.
        val noRetrySleeps = mutableListOf<Long>()
        var noRetryAttempts = 0
        val failed = runCatching {
            openSharedLineWithRetry(
                hasPreviousLine = { false },
                releasePreviousLine = { error("must not release when nothing is held") },
                sleep = { noRetrySleeps += it },
            ) {
                noRetryAttempts++
                error("no audio device")
            }
        }
        assertTrue(failed.isFailure)
        assertEquals(1, noRetryAttempts)
        assertTrue(noRetrySleeps.isEmpty())
    }

    @Test
    fun `Linux PipeWire and ALSA device merge keeps busy USB DACs visible and parses OS default sink`() {
        val wpctlInspect = """
            id 55, type PipeWire:Interface:Node
                alsa.card = "1"
                alsa.card_name = "JadeAudio JA11"
                alsa.device = "0"
                node.name = "alsa_output.usb-FIIO_JadeAudio_JA11-00.analog-stereo"
        """.trimIndent()
        assertEquals("hw:1,0", DesktopLinuxAudio.parseAlsaCardDeviceFromProperties(wpctlInspect))

        val pactlSinks = """
            Sink #5
                State: SUSPENDED
                Name: alsa_output.pci-0000_00_1f.3.analog-stereo
                Properties:
                    alsa.card = "0"
                    alsa.device = "0"
            Sink #7
                State: RUNNING
                Name: alsa_output.usb-FIIO_JadeAudio_JA11-00.analog-stereo
                Properties:
                    alsa.card = "1"
                    alsa.device = "0"
        """.trimIndent()
        assertEquals(
            "hw:1,0",
            DesktopLinuxAudio.parseDefaultSinkHwFromPactl(
                "alsa_output.usb-FIIO_JadeAudio_JA11-00.analog-stereo",
                pactlSinks,
            ),
        )

        val mixers = listOf(
            DesktopAudioDevices.LinuxMixerCandidate("Port JA11 [hw:1]", "USB Mixer", lineSupported = false),
            DesktopAudioDevices.LinuxMixerCandidate("PCH [plughw:0,0]", "ALC897 Analog", lineSupported = true),
            DesktopAudioDevices.LinuxMixerCandidate("JA11 [plughw:1,0]", "JadeAudio JA11", lineSupported = false),
            DesktopAudioDevices.LinuxMixerCandidate("OldDac [plughw:2,0]", "Unplugged", lineSupported = false),
        )
        val alsaPlayback = listOf(
            DesktopAudioDevice("hw:0,0", "HDA Intel PCH — ALC897 Analog", "ALSA Direct (hw:0,0)"),
            DesktopAudioDevice("hw:1,0", "JadeAudio JA11 — USB Audio", "ALSA Direct (hw:1,0)"),
            DesktopAudioDevice("hw:3,0", "Hotplugged DAC — USB Audio", "ALSA Direct (hw:3,0)"),
        )
        val merged = DesktopAudioDevices.mergeLinuxOutputDevices(mixers, alsaPlayback)
        assertEquals(
            listOf("PCH [plughw:0,0]", "JA11 [plughw:1,0]", "hw:3,0"),
            merged.map { it.id },
        )
    }

    @Test
    fun `resolveSharedPulseTarget routes System default and ALSA hardware choices through PipeWire sinks`() {
        val pactlSinks = """
            Sink #48
                State: SUSPENDED
                Name: alsa_output.pci-0000_00_1f.3.analog-stereo
                Description: Built-in Audio Analog Stereo
                Properties:
                    alsa.card = "1"
                    alsa.device = "0"
            Sink #1074
                State: RUNNING
                Name: alsa_output.usb-FIIO_JadeAudio_JA11-00.analog-stereo.18
                Description: JadeAudio JA11 Analog Stereo
                Properties:
                    alsa.card = "0"
                    alsa.device = "0"
        """.trimIndent()

        val sysDefault = DesktopLinuxAudio.resolveSharedPulseTarget(DesktopAudioDevices.SYSTEM_DEFAULT, pactlSinks).getOrThrow()
        assertNull(sysDefault.first)

        val alsaPlaybackDefault = DesktopLinuxAudio.resolveSharedPulseTarget("alsa_playback.BitChord [default]", pactlSinks).getOrThrow()
        assertNull(alsaPlaybackDefault.first)

        val ja11Plughw = DesktopLinuxAudio.resolveSharedPulseTarget("JA11 [plughw:0,0]", pactlSinks).getOrThrow()
        assertEquals("alsa_output.usb-FIIO_JadeAudio_JA11-00.analog-stereo.18", ja11Plughw.first)
        assertEquals("JadeAudio JA11 Analog Stereo", ja11Plughw.second)

        val ja11Hw = DesktopLinuxAudio.resolveSharedPulseTarget("hw:0,0", pactlSinks).getOrThrow()
        assertEquals("alsa_output.usb-FIIO_JadeAudio_JA11-00.analog-stereo.18", ja11Hw.first)

        val pchPlughw = DesktopLinuxAudio.resolveSharedPulseTarget("PCH [plughw:1,0]", pactlSinks).getOrThrow()
        assertEquals("alsa_output.pci-0000_00_1f.3.analog-stereo", pchPlughw.first)
        assertEquals("Built-in Audio Analog Stereo", pchPlughw.second)

        val missing = DesktopLinuxAudio.resolveSharedPulseTarget("PCH [plughw:1,9]", pactlSinks)
        assertTrue(missing.isFailure)
    }

    @Test
    fun `Linux shared PulseAudio playback opens active PipeWire sink without acquiring ALSA D-Bus lock`() {
        if (!DesktopPlatform.isLinux || !DesktopLinuxAudio.sharedAvailable) return
        val devices = DesktopLinuxAudio.devices()
        val sampleDevice = devices.firstOrNull() ?: return
        val target = DesktopLinuxAudio.resolveSharedPulseTarget(sampleDevice.id).getOrNull() ?: return
        assertNotNull(target.first)

        val fmt = DesktopPcmFormat(sampleRate = 48_000, channels = 2, bytesPerSample = 2, isFloat = false)
        val opened = DesktopLinuxAudio.openSharedPulse(sampleDevice.id, fmt, bufferMs = 100)
        try {
            assertTrue(opened.isSuccess, "expected PipeWire shared open to succeed: ${opened.exceptionOrNull()?.message}")
            assertNull(
                DesktopLinuxAudioReservation.heldCard(),
                "shared PipeWire mode must not acquire exclusive D-Bus ALSA reservation",
            )
            val silence = ByteArray(1920)
            val written = DesktopLinuxAudio.writeSharedPulse(silence, silence.size)
            assertEquals(silence.size, written)
            assertTrue(DesktopLinuxAudio.framesPlayedSharedPulse() >= 0L)
            DesktopLinuxAudio.pauseSharedPulse()
            DesktopLinuxAudio.resumeSharedPulse()
            DesktopLinuxAudio.flushSharedPulse()
        } finally {
            DesktopLinuxAudio.closeSharedPulse()
        }
    }
}
