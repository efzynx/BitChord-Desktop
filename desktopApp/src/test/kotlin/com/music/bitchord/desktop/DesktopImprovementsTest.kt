package com.music.bitchord.desktop

import androidx.compose.ui.input.key.Key
import com.music.bitchord.data.model.Song
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.prefs.Preferences
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class DesktopImprovementsTest {

    @Test
    fun `DesktopArtworkCache persists artwork to disk and resolves alternate sized URLs offline`() {
        val tempDir = Files.createTempDirectory("bitchord-artwork-offline-test")
        try {
            val img = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
            val pngBytes = ByteArrayOutputStream().use { out ->
                ImageIO.write(img, "png", out)
                out.toByteArray()
            }

            val cachedUrl = "https://lh3.googleusercontent.com/sample-cover=w544-h544-l90-rj"
            val requestedCardUrl = "https://lh3.googleusercontent.com/sample-cover=w320-h320-l90-rj"
            val requestedRowUrl = "https://lh3.googleusercontent.com/sample-cover=w120-h120-l90-rj"

            DesktopArtworkCache.writeToDisk(cachedUrl, pngBytes, diskDir = tempDir)
            assertEquals(
                DesktopArtworkCache.canonicalUrlKey(cachedUrl),
                DesktopArtworkCache.canonicalUrlKey(requestedCardUrl),
            )

            runBlocking {
                val cardBitmap = DesktopArtworkCache.load(requestedCardUrl, diskDir = tempDir)
                val rowBitmap = DesktopArtworkCache.load(requestedRowUrl, diskDir = tempDir)
                assertNotNull(cardBitmap)
                assertNotNull(rowBitmap)
                assertEquals(8, cardBitmap.width)
                assertEquals(8, rowBitmap.width)
            }
        } finally {
            DesktopArtworkCache.clear()
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `DesktopVersionSwitcher disables automatic video mode by default`() {
        val prevAutoVideo = DesktopAppearanceSettings.autoMusicVideo.value
        try {
            DesktopAppearanceSettings.setAutoMusicVideo(false)
            val videoId = "dQw4w9WgXcQ"
            assertFalse(DesktopVersionSwitcher.showsVideoPicture(videoId))

            DesktopAppearanceSettings.setAutoMusicVideo(true)
            assertTrue(DesktopVersionSwitcher.showsVideoPicture(videoId))
        } finally {
            DesktopAppearanceSettings.setAutoMusicVideo(prevAutoVideo)
        }
    }

    @Test
    fun `DesktopVersionSwitcher blocks video mode in turntable style`() {
        val prevAutoVideo = DesktopAppearanceSettings.autoMusicVideo.value
        val prevStyle = DesktopAppearanceSettings.mainPlayerStyle.value
        try {
            assertTrue(DesktopVersionSwitcher.canToggleVideoInPlayerStyle(DesktopMainPlayerStyle.DEFAULT))
            assertFalse(DesktopVersionSwitcher.canToggleVideoInPlayerStyle(DesktopMainPlayerStyle.TURNTABLE))

            DesktopAppearanceSettings.setAutoMusicVideo(true)
            val videoId = "turntable-video-guard"

            DesktopAppearanceSettings.setMainPlayerStyle(DesktopMainPlayerStyle.DEFAULT)
            assertTrue(DesktopVersionSwitcher.showsVideoPicture(videoId))

            DesktopAppearanceSettings.setMainPlayerStyle(DesktopMainPlayerStyle.TURNTABLE)
            assertFalse(DesktopVersionSwitcher.showsVideoPicture(videoId))
        } finally {
            DesktopAppearanceSettings.setAutoMusicVideo(prevAutoVideo)
            DesktopAppearanceSettings.setMainPlayerStyle(prevStyle)
        }
    }

    @Test
    fun `resolveWelcomeGreeting produces expected time-of-day headings and toggle works`() {
        assertEquals("Good morning, Budi", resolveWelcomeGreeting(9, "Budi Santoso"))
        assertEquals("Good afternoon", resolveWelcomeGreeting(14, null))
        assertEquals("Good evening, Budi", resolveWelcomeGreeting(19, "Budi"))
        assertEquals("Welcome back", resolveWelcomeGreeting(23, ""))

        val prevWelcome = DesktopAppearanceSettings.showWelcomeMessage.value
        try {
            DesktopAppearanceSettings.setShowWelcomeMessage(false)
            assertFalse(DesktopAppearanceSettings.showWelcomeMessage.value)
            DesktopAppearanceSettings.setShowWelcomeMessage(true)
            assertTrue(DesktopAppearanceSettings.showWelcomeMessage.value)
        } finally {
            DesktopAppearanceSettings.setShowWelcomeMessage(prevWelcome)
        }
    }

    @Test
    fun `DesktopMiniPlayer close expands hidden main window when tray background mode is disabled`() {
        var expanded = false
        DesktopMiniPlayer.bindActions(
            onPlayPause = {},
            onPrevious = {},
            onNext = {},
            onSeek = {},
            onExpandMain = { expanded = true },
            canStayHiddenInBackground = { false },
        )
        try {
            DesktopMiniPlayer.open()
            assertTrue(DesktopMiniPlayer.open.value)
            DesktopWindowVisibility.keepRunningWhenClosed = true
            // Simulate main window closed while mini player was open
            assertFalse(DesktopWindowVisibility.onCloseRequest())
            assertFalse(DesktopWindowVisibility.visible.value)

            DesktopMiniPlayer.close()
            assertFalse(DesktopMiniPlayer.open.value)
            assertTrue(expanded)
        } finally {
            DesktopWindowVisibility.keepRunningWhenClosed = false
            DesktopWindowVisibility.show()
        }
    }

    @Test
    fun `DesktopWindowVisibility hide updates visible and MiniPlayer toggle off restores main window`() {
        var expanded = false
        DesktopMiniPlayer.bindActions(
            onPlayPause = {},
            onPrevious = {},
            onNext = {},
            onSeek = {},
            onExpandMain = { expanded = true },
            canStayHiddenInBackground = { false },
        )
        try {
            DesktopWindowVisibility.show()
            assertTrue(DesktopWindowVisibility.visible.value)

            DesktopMiniPlayer.toggle()
            assertTrue(DesktopMiniPlayer.open.value)

            DesktopWindowVisibility.hide()
            assertFalse(DesktopWindowVisibility.visible.value)

            // Toggling Mini Player off invokes close() and restores hidden main window
            DesktopMiniPlayer.toggle()
            assertFalse(DesktopMiniPlayer.open.value)
            assertTrue(expanded)
        } finally {
            if (DesktopMiniPlayer.open.value) DesktopMiniPlayer.close()
            DesktopWindowVisibility.keepRunningWhenClosed = false
            DesktopWindowVisibility.show()
        }
    }

    @Test
    fun `DesktopSwipeBackTracker detects unconsumed horizontal touchpad swipes on Windows and Linux`() {
        val tracker = DesktopSwipeBackTracker()

        // Vertical scrolling never triggers swipe-back
        assertFalse(tracker.onScroll(gestureEnabled = true, deltaX = -0.3f, deltaY = 2.0f, consumed = false, nowMs = 100L))

        // Consumed horizontal LazyRow scroll never triggers swipe-back
        assertFalse(tracker.onScroll(gestureEnabled = true, deltaX = -3.0f, deltaY = 0f, consumed = true, nowMs = 200L))

        // Windows Precision Touchpad left-to-right natural scroll (negative deltaX)
        assertFalse(tracker.onScroll(gestureEnabled = true, deltaX = -1.1f, deltaY = 0.1f, consumed = false, nowMs = 300L))
        assertTrue(tracker.onScroll(gestureEnabled = true, deltaX = -1.3f, deltaY = 0f, consumed = false, nowMs = 340L))

        // Cooldown prevents accidental multi-page back inside cooldown window
        assertFalse(tracker.onScroll(gestureEnabled = true, deltaX = -3.5f, deltaY = 0f, consumed = false, nowMs = 500L))

        // Traditional non-natural positive deltaX after cooldown triggers cleanly
        assertFalse(tracker.onScroll(gestureEnabled = true, deltaX = 1.2f, deltaY = 0f, consumed = false, nowMs = 1_000L))
        assertTrue(tracker.onScroll(gestureEnabled = true, deltaX = 1.2f, deltaY = 0f, consumed = false, nowMs = 1_040L))

        // Disabled setting suppresses gesture
        assertFalse(tracker.onScroll(gestureEnabled = false, deltaX = -4.0f, deltaY = 0f, consumed = false, nowMs = 2_000L))
    }

    @Test
    fun `DesktopKeyboardShortcuts deduplicates KeyDown repeats, resets on blur, and tracks text input focus`() {
        DesktopKeyboardShortcuts.clearTransientState()
        try {
            val wCode = Key.W.keyCode
            // Initial press -> not repeat (triggers shortcut); held repeat -> repeat == true (suppressed)
            assertEquals(false, DesktopKeyboardShortcuts.trackKeyCode(wCode, isKeyDown = true, isKeyUp = false))
            assertEquals(true, DesktopKeyboardShortcuts.trackKeyCode(wCode, isKeyDown = true, isKeyUp = false))

            // KeyUp clears held state so subsequent KeyDown fires again
            assertEquals(null, DesktopKeyboardShortcuts.trackKeyCode(wCode, isKeyDown = false, isKeyUp = true))
            assertEquals(false, DesktopKeyboardShortcuts.trackKeyCode(wCode, isKeyDown = true, isKeyUp = false))

            // Window focus loss clears held keys so shortcuts don't stick across WM workspace switches
            DesktopKeyboardShortcuts.clearTransientState()
            assertEquals(false, DesktopKeyboardShortcuts.trackKeyCode(wCode, isKeyDown = true, isKeyUp = false))

            // Windows browser-back key codes are recognized cleanly
            assertTrue(DesktopKeyboardShortcuts.isWinBrowserBackKeyCodes(0xA6, 0))
            assertTrue(DesktopKeyboardShortcuts.isWinBrowserBackKeyCodes(0, 0xA6))
            assertFalse(DesktopKeyboardShortcuts.isWinBrowserBackKeyCodes(65, 65))

            val tokenA = Any()
            val tokenB = Any()
            DesktopKeyboardShortcuts.setTextInputFocused(tokenA, true)
            DesktopKeyboardShortcuts.setTextInputFocused(tokenB, true)
            assertTrue(DesktopKeyboardShortcuts.isTextInputFocused())
            DesktopKeyboardShortcuts.setTextInputFocused(tokenA, false)
            assertTrue(DesktopKeyboardShortcuts.isTextInputFocused())
            DesktopKeyboardShortcuts.setTextInputFocused(tokenB, false)
            assertFalse(DesktopKeyboardShortcuts.isTextInputFocused())
        } finally {
            DesktopKeyboardShortcuts.setMainHandler(null)
            DesktopKeyboardShortcuts.clearTransientState()
        }
    }

    @Test
    fun `DesktopAnalysisRuntime reuses unpacked binaries when size and stamp match without reading bytes`() {
        val stamp = "1048576:1700000000000:1.10.2-beta.1"
        assertTrue(
            DesktopAnalysisRuntime.shouldReuseUnpackedFile(
                targetSize = 1_048_576L,
                expectedSize = 1_048_576L,
                targetModifiedMs = 1_700_000_005_000L,
                builtAtMs = 1_700_000_000_000L,
                storedStamp = stamp,
                expectedStamp = stamp,
            ),
        )
        // Rebuilt library with different version stamp or newer build timestamp must re-unpack
        assertFalse(
            DesktopAnalysisRuntime.shouldReuseUnpackedFile(
                targetSize = 1_048_576L,
                expectedSize = 1_048_576L,
                targetModifiedMs = 1_700_000_005_000L,
                builtAtMs = 1_700_000_000_000L,
                storedStamp = "1048576:1700000000000:1.10.1",
                expectedStamp = stamp,
            ),
        )
        assertFalse(
            DesktopAnalysisRuntime.shouldReuseUnpackedFile(
                targetSize = 1_048_576L,
                expectedSize = 1_048_576L,
                targetModifiedMs = 1_699_999_000_000L,
                builtAtMs = 1_700_000_000_000L,
                storedStamp = stamp,
                expectedStamp = stamp,
            ),
        )
        // Missing or mismatched size must re-unpack
        assertFalse(
            DesktopAnalysisRuntime.shouldReuseUnpackedFile(
                targetSize = -1L,
                expectedSize = 1_048_576L,
                targetModifiedMs = 0L,
                builtAtMs = 1_700_000_000_000L,
                storedStamp = stamp,
                expectedStamp = stamp,
            ),
        )
    }

    @Test
    fun `DesktopJvmMemoryProfile includes low-pause GC and CDS flags without periodic GC thrashing`() {
        for (profile in listOf(
            DesktopJvmMemoryProfile.COMPACT,
            DesktopJvmMemoryProfile.BALANCED,
            DesktopJvmMemoryProfile.HIGH_CAPACITY,
        )) {
            assertTrue("-XX:+UseG1GC" in profile.jvmFlags, "${profile.name} missing UseG1GC")
            assertTrue("-XX:MaxGCPauseMillis=25" in profile.jvmFlags, "${profile.name} missing MaxGCPauseMillis")
            assertTrue("-Xshare:auto" in profile.jvmFlags, "${profile.name} missing -Xshare:auto")
            assertFalse("-XX:+UseStringDeduplication" in profile.jvmFlags, "${profile.name} should not enable UseStringDeduplication")
            assertFalse(
                profile.jvmFlags.any { it.startsWith("-XX:G1PeriodicGCInterval=") },
                "${profile.name} should not force periodic GC intervals",
            )
        }
        assertTrue("-Xmx512m" in DesktopJvmMemoryProfile.BALANCED.jvmFlags)
        assertTrue("-Xshare:auto" in DesktopJvmMemoryProfile.LOW_LATENCY.jvmFlags)
        assertFalse("-XX:SoftRefLRUPolicyMSPerMB=250" in DesktopJvmMemoryProfile.LOW_LATENCY.jvmFlags)

        DesktopDisplayPerformance.applyFramePacing(enabled = true, refreshRate = 120)
        assertEquals("true", System.getProperty("skiko.vsync.enabled"))
        assertEquals("true", System.getProperty("compose.swing.render.on.graphics"))
    }

    @Test
    fun `DesktopPersistence async writes coalesce updates and flush synchronously on exit`() {
        val node = Preferences.userRoot().node("com.music.bitchord.desktop.test.async.${System.nanoTime()}")
        try {
            val persistence = DesktopPersistence(node)
            val songs1 = listOf(Song(videoId = "v1", title = "First", artist = "Artist", thumbnailUrl = null))
            val songs2 = listOf(
                Song(videoId = "v2", title = "Second", artist = "Artist", thumbnailUrl = null),
                Song(videoId = "v1", title = "First", artist = "Artist", thumbnailUrl = null),
            )
            persistence.saveHistoryAsync(songs1)
            persistence.saveHistoryAsync(songs2)
            persistence.saveQueueAsync(songs2, index = 1)
            persistence.saveLikedIdsAsync(setOf("v1", "v2"))

            DesktopPersistence.flushPending()

            assertEquals(listOf("v2", "v1"), persistence.history().map(Song::videoId))
            assertEquals(listOf("v2", "v1"), persistence.queue().map(Song::videoId))
            assertEquals("1", persistence.string("queue_index"))
            assertEquals(setOf("v1", "v2"), persistence.likedIds())
        } finally {
            runCatching { node.removeNode() }
        }
    }

    @Test
    fun `DesktopListeningStats updates in-memory cache immediately and flushes cleanly`() {
        DesktopListeningStats.clear()
        try {
            val track = Song(videoId = "stats-test-1", title = "Cached Track", artist = "Tester", thumbnailUrl = null)
            DesktopListeningStats.record(track, playedMs = 15_000L, countsAsPlay = true)

            val summary = DesktopListeningStats.summary(DesktopReplayPeriod.THIS_MONTH)
            val entry = summary.songs.firstOrNull { it.song.videoId == "stats-test-1" }
            assertNotNull(entry)
            assertEquals(15_000L, entry.listenedMs)
            assertEquals(1, entry.plays)

            DesktopListeningStats.flush()
            val exported = DesktopListeningStats.exportBackupBuckets()
            assertTrue(exported.any { bucket -> bucket.tracks.any { it.songEncoded.isNotBlank() && it.listenedMs == 15_000L } })
        } finally {
            DesktopListeningStats.clear()
        }
    }

    @Test
    fun `DesktopJvmProfile rewrites Windows jpackage cfg JavaOptions without disturbing app properties`() {
        val original = """
            |[Application]
            |app.classpath=${'$'}APPDIR\bitchord-app.jar
            |app.mainclass=com.music.bitchord.desktop.MainKt
            |
            |[JavaOptions]
            |java-options=-Djpackage.app-version=1.10.2
            |java-options=-Xms64m
            |java-options=-Xmx768m
            |java-options=-XX:+UseG1GC
            |java-options=-XX:MaxGCPauseMillis=25
            |java-options=-Xshare:auto
            |java-options=-Dbitchord.version=1.10.2-rc.1
            |
        """.trimMargin().replace("\n", "\r\n")

        val compact = DesktopJvmProfile.rewriteJpackageConfig(original, DesktopJvmMemoryProfile.COMPACT)
        assertTrue("java-options=-Xms48m" in compact)
        assertTrue("java-options=-Xmx384m" in compact)
        assertTrue("java-options=-XX:+UseG1GC" in compact)
        assertFalse("java-options=-Xmx768m" in compact)
        assertTrue("java-options=-Dbitchord.version=1.10.2-rc.1" in compact)
        assertTrue("\r\n" in compact)

        val zgc = DesktopJvmProfile.rewriteJpackageConfig(compact, DesktopJvmMemoryProfile.LOW_LATENCY)
        assertTrue("java-options=-XX:+UseZGC" in zgc)
        assertTrue("java-options=-Xmx768m" in zgc)
        assertFalse("java-options=-Xmx384m" in zgc)
        assertFalse("java-options=-XX:+UseG1GC" in zgc)
    }

    @Test
    fun `Balanced profile label matches 512 MB ceiling and Windows audio guards stale owners`() {
        assertTrue("512" in jvmProfileLabel(DesktopJvmMemoryProfile.BALANCED))
        assertTrue("512" in jvmProfileDetail(DesktopJvmMemoryProfile.BALANCED))
        assertEquals(512, DesktopJvmMemoryProfile.BALANCED.maxHeapMb)

        assertFalse(DesktopWindowsAudio.isOwner(0L))
        assertFalse(DesktopWindowsAudio.isOwner(-1L))
        assertFalse(DesktopWindowsAudio.isOwner(DesktopWindowsAudio.currentGeneration() + 99L))
        val sink = DesktopAudioSink()
        assertFalse(sink.isOpen)
        assertEquals(0, sink.write(floatArrayOf(0.5f, -0.5f), 2))
        sink.close()
    }
}
