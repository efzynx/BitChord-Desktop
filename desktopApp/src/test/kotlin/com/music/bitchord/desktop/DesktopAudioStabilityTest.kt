package com.music.bitchord.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopAudioStabilityTest {

    @Test
    fun `normalizeBufferMs clamps bounds and snaps to 10ms steps`() {
        assertEquals(50, DesktopAudioStability.normalizeBufferMs(10))
        assertEquals(50, DesktopAudioStability.normalizeBufferMs(50))
        assertEquals(100, DesktopAudioStability.normalizeBufferMs(98))
        assertEquals(150, DesktopAudioStability.normalizeBufferMs(150))
        assertEquals(250, DesktopAudioStability.normalizeBufferMs(250))
        assertEquals(250, DesktopAudioStability.normalizeBufferMs(500))
    }

    @Test
    fun `bufferBytesFor always produces frame-aligned byte counts`() {
        val cd16 = DesktopPcmFormat(sampleRate = 44_100, channels = 2, bytesPerSample = 2)
        val bytes50 = DesktopAudioStability.bufferBytesFor(cd16, 50)
        assertEquals(0, bytes50 % cd16.frameBytes)
        assertEquals(2_205 * 4, bytes50)

        val hiresFloat = DesktopPcmFormat(sampleRate = 192_000, channels = 2, bytesPerSample = 4, isFloat = true)
        val bytes150 = DesktopAudioStability.bufferBytesFor(hiresFloat, 150)
        assertEquals(0, bytes150 % hiresFloat.frameBytes)
        assertEquals(28_800 * 8, bytes150)
    }

    @Test
    fun `wasapiMode stored maps push and event values safely`() {
        assertEquals(DesktopWasapiMode.PUSH, DesktopWasapiMode.stored(null))
        assertEquals(DesktopWasapiMode.PUSH, DesktopWasapiMode.stored(""))
        assertEquals(DesktopWasapiMode.PUSH, DesktopWasapiMode.stored("unknown"))
        assertEquals(DesktopWasapiMode.PUSH, DesktopWasapiMode.stored("push"))
        assertFalse(DesktopWasapiMode.PUSH.isEventDriven)

        assertEquals(DesktopWasapiMode.EVENT, DesktopWasapiMode.stored("EVENT"))
        assertEquals(DesktopWasapiMode.EVENT, DesktopWasapiMode.stored("event_driven"))
        assertTrue(DesktopWasapiMode.EVENT.isEventDriven)
    }

    @Test
    fun `settings setters persist and restore cleanly`() {
        val origBuffer = DesktopAudioStability.bufferMs.value
        val origPriority = DesktopAudioStability.realtimePriority.value
        val origWasapi = DesktopAudioStability.wasapiMode.value
        var listenerHits = 0
        DesktopAudioStability.onChanged { listenerHits++ }
        try {
            val nextBuf = if (origBuffer == 150) 200 else 150
            DesktopAudioStability.setBufferMs(nextBuf)
            assertEquals(nextBuf, DesktopAudioStability.bufferMs.value)

            DesktopAudioStability.setRealtimePriority(!origPriority)
            assertEquals(!origPriority, DesktopAudioStability.realtimePriority.value)

            val nextMode = if (origWasapi == DesktopWasapiMode.PUSH) DesktopWasapiMode.EVENT else DesktopWasapiMode.PUSH
            DesktopAudioStability.setWasapiMode(nextMode)
            assertEquals(nextMode, DesktopAudioStability.wasapiMode.value)
            assertTrue(listenerHits >= 3)
        } finally {
            DesktopAudioStability.setBufferMs(origBuffer)
            DesktopAudioStability.setRealtimePriority(origPriority)
            DesktopAudioStability.setWasapiMode(origWasapi)
        }
    }

    @Test
    fun `linux native thread priority call executes safely without crashing`() {
        if (!DesktopPlatform.isLinux) return
        // Either succeeds (RT/nice allowed) or returns false cleanly under restricted containers.
        DesktopLinuxAudio.applyThreadPriority(true)
        DesktopLinuxAudio.applyThreadPriority(false)
    }
}
