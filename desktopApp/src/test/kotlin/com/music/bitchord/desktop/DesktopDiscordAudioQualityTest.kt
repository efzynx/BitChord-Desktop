package com.music.bitchord.desktop

import com.music.bitchord.data.NerdStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopDiscordAudioQualityTest {

    @Test
    fun flacMeasuresProduceFullLineAndAppendBitPerfectOnlyWhenActive() {
        val stats = NerdStats.Snapshot(
            mimeType = "audio/flac",
            bitrateKbps = 4608,
            sampleRateHz = 96000,
            channels = 2,
            bitDepth = 24,
        )
        assertEquals(
            "Hi-Res Lossless · FLAC · 4608 kbps · 24-bit · 96 kHz · Stereo",
            desktopAudioQualityLine(stats, DesktopBitPerfectStatus(active = false)),
        )
        assertEquals(
            "Hi-Res Lossless · FLAC · 4608 kbps · 24-bit · 96 kHz · Stereo · Bit-Perfect",
            desktopAudioQualityLine(
                stats,
                DesktopBitPerfectStatus(
                    active = true,
                    sampleRateHz = 96000,
                    outputBits = 24,
                    exact = true,
                ),
            ),
        )
        assertEquals(
            "Hi-Res Lossless · FLAC · 4608 kbps · 24-bit · 96 kHz · Stereo · Exclusive DAC (48 kHz)",
            desktopAudioQualityLine(
                stats,
                DesktopBitPerfectStatus(
                    active = true,
                    sampleRateHz = 48000,
                    outputBits = 24,
                    exact = false,
                    dacLimited = true,
                ),
            ),
        )
    }

    @Test
    fun lossyStreamsShowCodecBitrateAndSampleRate() {
        val hiQualityAac = NerdStats.Snapshot(
            mimeType = "audio/mp4a-latm",
            bitrateKbps = 320,
            sampleRateHz = 44100,
            channels = 2,
        )
        assertEquals(
            "High Quality · AAC · 320 kbps · 44.1 kHz · Stereo",
            desktopAudioQualityLine(hiQualityAac),
        )

        val youtubeOpus = NerdStats.Snapshot(
            mimeType = "audio/opus",
            bitrateKbps = 160,
            sampleRateHz = 48000,
            channels = 2,
        )
        assertEquals(
            "Opus · 160 kbps · 48 kHz · Stereo",
            desktopAudioQualityLine(youtubeOpus),
        )
    }

    @Test
    fun emptyStatsReturnNullUnlessBitPerfectIsActive() {
        assertNull(desktopAudioQualityLine(null))
        assertNull(desktopAudioQualityLine(NerdStats.Snapshot(null, null, null, null)))
        assertEquals(
            "Bit-Perfect",
            desktopAudioQualityLine(
                stats = null,
                bitPerfect = DesktopBitPerfectStatus(active = true, exact = true),
            ),
        )
    }

    @Test
    fun veryLongLineRespectsDiscordLimitWithoutChoppingBitPerfect() {
        val stats = NerdStats.Snapshot(
            mimeType = "audio/flac",
            bitrateKbps = 9216,
            sampleRateHz = 192000,
            channels = 2,
            bitDepth = 24,
        )
        val line = desktopAudioQualityLine(
            stats,
            DesktopBitPerfectStatus(active = true, sampleRateHz = 192000, outputBits = 24, exact = true),
        )!!
        assertTrue(line.length <= 128)
        assertTrue(line.endsWith("Bit-Perfect"))
    }
}
