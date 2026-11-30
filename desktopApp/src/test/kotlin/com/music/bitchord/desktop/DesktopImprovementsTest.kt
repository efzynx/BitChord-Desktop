package com.music.bitchord.desktop

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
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
}
