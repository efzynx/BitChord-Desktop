package com.music.bitchord.desktop

import com.music.bitchord.data.lyrics.LyricLine
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopPhase2FeaturesTest {

    @Test
    fun `ReplayGain gain and peak parsers handle standard and R128 tags`() {
        assertEquals(-6.42f, DesktopReplayGain.parseGainDb("-6.42 dB")!!, 0.001f)
        assertEquals(1.25f, DesktopReplayGain.parseGainDb("+1.25db")!!, 0.001f)
        assertEquals(-3.5f, DesktopReplayGain.parseGainDb("  -3.5 ")!!, 0.001f)
        assertNull(DesktopReplayGain.parseGainDb("not a number"))
        assertNull(DesktopReplayGain.parseGainDb(""))

        // Opus R128_TRACK_GAIN is Q7.8 relative to -23 LUFS (+5 dB shift to -18 LUFS).
        assertEquals(5.0f, DesktopReplayGain.parseR128GainDb("0")!!, 0.001f)
        assertEquals(0.0f, DesktopReplayGain.parseR128GainDb("-1280")!!, 0.001f)

        assertEquals(0.95f, DesktopReplayGain.parsePeak("0.95")!!, 0.001f)
        assertNull(DesktopReplayGain.parsePeak("0.0"))
        assertNull(DesktopReplayGain.parsePeak("-0.5"))
    }

    @Test
    fun `ReplayGain linear gain respects mode, fallback, and peak anti-clipping`() {
        val info = ReplayGainInfo(
            trackDb = -6.0f,
            albumDb = 6.0f,
            trackPeak = 0.9f,
            albumPeak = 0.8f,
        )
        assertEquals(1f, DesktopReplayGain.computeLinearGain(info, DesktopReplayGainMode.OFF), 0.0001f)

        // -6 dB ~= 0.501187 linear
        val trackGain = DesktopReplayGain.computeLinearGain(info, DesktopReplayGainMode.TRACK)
        assertTrue(abs(trackGain - 0.5012f) < 0.005f, "Expected ~0.5012, got $trackGain")

        // +6 dB ~= 1.995x, but albumPeak=0.8 caps gain at 1 / 0.8 = 1.25 to prevent clipping.
        val albumGain = DesktopReplayGain.computeLinearGain(info, DesktopReplayGainMode.ALBUM)
        assertEquals(1.25f, albumGain, 0.001f)

        val albumOnly = ReplayGainInfo(albumDb = -3.0f)
        assertEquals(
            DesktopReplayGain.computeLinearGain(albumOnly, DesktopReplayGainMode.ALBUM),
            DesktopReplayGain.computeLinearGain(albumOnly, DesktopReplayGainMode.TRACK),
            0.0001f,
        )
    }

    @Test
    fun `MiniPlayer resolves active synced lyric line with offset and skips gaps`() {
        val lines = listOf(
            LyricLine(timeMs = 1_000L, text = "First line"),
            LyricLine(timeMs = 4_000L, text = ""),
            LyricLine(timeMs = 6_000L, text = "Second line"),
            LyricLine(timeMs = 10_000L, text = "Third line"),
        )
        assertNull(DesktopMiniPlayer.resolveActiveLyricLine(lines, positionMs = 500L))
        assertEquals("First line", DesktopMiniPlayer.resolveActiveLyricLine(lines, positionMs = 1_000L))
        assertEquals("First line", DesktopMiniPlayer.resolveActiveLyricLine(lines, positionMs = 4_500L))
        assertEquals("Second line", DesktopMiniPlayer.resolveActiveLyricLine(lines, positionMs = 7_500L))
        assertEquals("Third line", DesktopMiniPlayer.resolveActiveLyricLine(lines, positionMs = 9_600L, offsetMs = 500))
        assertNull(DesktopMiniPlayer.resolveActiveLyricLine(emptyList(), positionMs = 5_000L))
    }

    @Test
    fun `MiniPlayer updates playback options snapshot and forwards transport and mute callbacks`() {
        var shuffleCalls = 0
        var repeatCalls = 0
        var muteCalls = 0
        DesktopMiniPlayer.bindActions(
            onPlayPause = {},
            onPrevious = {},
            onNext = {},
            onSeek = {},
            onExpandMain = {},
            onToggleShuffle = { shuffleCalls++ },
            onCycleRepeat = { repeatCalls++ },
            onToggleMute = { muteCalls++ },
        )
        try {
            DesktopMiniPlayer.updatePlaybackOptions(
                likedIds = setOf("vid-1"),
                shuffle = true,
                repeatMode = DesktopRepeatMode.ONE,
                isMuted = true,
                muteAvailable = false,
                outputLabel = "BIT-PERFECT",
            )
            val snap = DesktopMiniPlayer.snapshot.value
            assertTrue(snap.shuffle)
            assertEquals(DesktopRepeatMode.ONE, snap.repeatMode)
            assertTrue(snap.isMuted)
            assertTrue(!snap.muteAvailable)
            assertEquals("BIT-PERFECT", snap.outputLabel)

            DesktopMiniPlayer.toggleShuffle()
            DesktopMiniPlayer.cycleRepeat()
            DesktopMiniPlayer.toggleMute()
            assertEquals(1, shuffleCalls)
            assertEquals(1, repeatCalls)
            assertEquals(1, muteCalls)
        } finally {
            DesktopMiniPlayer.updatePlaybackOptions(
                likedIds = emptySet(),
                shuffle = false,
                repeatMode = DesktopRepeatMode.OFF,
                isMuted = false,
                muteAvailable = true,
                outputLabel = null,
            )
        }
    }

    @Test
    fun `JvmProfile writes and reads flags cleanly and detects startup profiles`() {
        val tempDir = Files.createTempDirectory("bitchord-jvm-profile-test-")
        try {
            val written = DesktopJvmProfile.writeFlagsFile(DesktopJvmMemoryProfile.HIGH_CAPACITY, tempDir)
            assertTrue(Files.isRegularFile(written))
            val readBack = DesktopJvmProfile.readFlagsFile(tempDir)
            assertNotNull(readBack)
            assertTrue("-Xmx1024m" in readBack)
            assertTrue("-XX:+UseG1GC" in readBack)

            assertEquals(
                DesktopJvmMemoryProfile.COMPACT,
                DesktopJvmProfile.detectStartupProfile(384L * 1024 * 1024, listOf("G1 Young Generation")),
            )
            assertEquals(
                DesktopJvmMemoryProfile.BALANCED,
                DesktopJvmProfile.detectStartupProfile(512L * 1024 * 1024, listOf("G1 Young Generation")),
            )
            assertEquals(
                DesktopJvmMemoryProfile.HIGH_CAPACITY,
                DesktopJvmProfile.detectStartupProfile(1024L * 1024 * 1024, listOf("G1 Young Generation")),
            )
            assertEquals(
                DesktopJvmMemoryProfile.LOW_LATENCY,
                DesktopJvmProfile.detectStartupProfile(768L * 1024 * 1024, listOf("ZGC Cycles")),
            )
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `MiniPlayer style parses stored keys and idle play resumes last played song`() {
        assertEquals(DesktopMiniPlayerStyle.DEFAULT, DesktopMiniPlayerStyle.stored("default"))
        assertEquals(DesktopMiniPlayerStyle.STYLE_1, DesktopMiniPlayerStyle.stored("STYLE_1"))
        assertEquals(DesktopMiniPlayerStyle.STYLE_1, DesktopMiniPlayerStyle.stored("unknown"))

        val previousStyle = DesktopAppearanceSettings.miniPlayerStyle.value
        try {
            DesktopAppearanceSettings.setMiniPlayerStyle(DesktopMiniPlayerStyle.DEFAULT)
            assertEquals(DesktopMiniPlayerStyle.DEFAULT, DesktopAppearanceSettings.miniPlayerStyle.value)
            DesktopAppearanceSettings.setMiniPlayerStyle(DesktopMiniPlayerStyle.STYLE_1)
            assertEquals(DesktopMiniPlayerStyle.STYLE_1, DesktopAppearanceSettings.miniPlayerStyle.value)
        } finally {
            DesktopAppearanceSettings.setMiniPlayerStyle(previousStyle)
        }

        var playCalls = 0
        DesktopMiniPlayer.bindActions(
            onPlayPause = { playCalls++ },
            onPrevious = {},
            onNext = {},
            onSeek = {},
            onExpandMain = {},
            hasLastPlayed = { true },
        )
        try {
            assertNull(DesktopMiniPlayer.snapshot.value.song)
            assertTrue(DesktopMiniPlayer.snapshot.value.canResumeLastPlayed)
            DesktopMiniPlayer.playPause()
            assertEquals(1, playCalls)
        } finally {
            DesktopMiniPlayer.bindActions(
                onPlayPause = {},
                onPrevious = {},
                onNext = {},
                onSeek = {},
                onExpandMain = {},
                hasLastPlayed = { false },
            )
        }
    }

    @Test
    fun `MainPlayer style parses stored keys and updates settings state`() {
        assertEquals(DesktopMainPlayerStyle.DEFAULT, DesktopMainPlayerStyle.stored("default"))
        assertEquals(DesktopMainPlayerStyle.TURNTABLE, DesktopMainPlayerStyle.stored("turntable"))
        assertEquals(DesktopMainPlayerStyle.DEFAULT, DesktopMainPlayerStyle.stored("unknown"))

        val previousStyle = DesktopAppearanceSettings.mainPlayerStyle.value
        val previousDisc = DesktopAppearanceSettings.turntableDiscScale.value
        val previousArtist = DesktopAppearanceSettings.turntableArtistScale.value
        val previousDeck = DesktopAppearanceSettings.turntableDeckScale.value
        val previousWindowGlow = DesktopAppearanceSettings.ambientWindowGlowIntensity.value
        val previousPlayerGlow = DesktopAppearanceSettings.mainPlayerGlowIntensity.value
        try {
            DesktopAppearanceSettings.setMainPlayerStyle(DesktopMainPlayerStyle.TURNTABLE)
            assertEquals(DesktopMainPlayerStyle.TURNTABLE, DesktopAppearanceSettings.mainPlayerStyle.value)
            DesktopAppearanceSettings.setMainPlayerStyle(DesktopMainPlayerStyle.DEFAULT)
            assertEquals(DesktopMainPlayerStyle.DEFAULT, DesktopAppearanceSettings.mainPlayerStyle.value)

            DesktopAppearanceSettings.setTurntableDiscScale(1.20f)
            DesktopAppearanceSettings.setTurntableArtistScale(1.50f)
            DesktopAppearanceSettings.setTurntableDeckScale(1.15f)
            assertEquals(1.20f, DesktopAppearanceSettings.turntableDiscScale.value)
            assertEquals(1.50f, DesktopAppearanceSettings.turntableArtistScale.value)
            assertEquals(1.15f, DesktopAppearanceSettings.turntableDeckScale.value)

            DesktopAppearanceSettings.setAmbientWindowGlowIntensity(0.45f)
            DesktopAppearanceSettings.setMainPlayerGlowIntensity(0.80f)
            assertEquals(0.45f, DesktopAppearanceSettings.ambientWindowGlowIntensity.value)
            assertEquals(0.80f, DesktopAppearanceSettings.mainPlayerGlowIntensity.value)

            DesktopAppearanceSettings.resetTurntableLayoutScales()
            assertEquals(DesktopAppearanceSettings.DEFAULT_TURNTABLE_DISC_SCALE, DesktopAppearanceSettings.turntableDiscScale.value)
            assertEquals(DesktopAppearanceSettings.DEFAULT_TURNTABLE_ARTIST_SCALE, DesktopAppearanceSettings.turntableArtistScale.value)
            assertEquals(DesktopAppearanceSettings.DEFAULT_TURNTABLE_DECK_SCALE, DesktopAppearanceSettings.turntableDeckScale.value)
        } finally {
            DesktopAppearanceSettings.setMainPlayerStyle(previousStyle)
            DesktopAppearanceSettings.setTurntableDiscScale(previousDisc)
            DesktopAppearanceSettings.setTurntableArtistScale(previousArtist)
            DesktopAppearanceSettings.setTurntableDeckScale(previousDeck)
            DesktopAppearanceSettings.setAmbientWindowGlowIntensity(previousWindowGlow)
            DesktopAppearanceSettings.setMainPlayerGlowIntensity(previousPlayerGlow)
        }
    }
}
