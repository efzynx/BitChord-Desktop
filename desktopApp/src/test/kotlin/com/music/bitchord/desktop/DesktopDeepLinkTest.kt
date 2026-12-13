package com.music.bitchord.desktop

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopDeepLinkTest {

    @Test
    fun `share links build clean BitChord subdomain URLs for tracks and collections`() {
        val ytSong = Song(
            videoId = "kXYiU_JCYtU",
            title = "Numb",
            artist = "Linkin Park",
            thumbnailUrl = null,
        )
        assertEquals(
            "https://share.bitchord-desktop.my.id/track/kXYiU_JCYtU",
            DesktopShareLinks.songUrl(ytSong),
        )

        val addonSong = Song(
            videoId = "addon:monochrome:12345",
            title = "Super Shy",
            artist = "NewJeans",
            thumbnailUrl = null,
        )
        val addonUrl = DesktopShareLinks.songUrl(addonSong)
        assertTrue(addonUrl.startsWith("https://share.bitchord-desktop.my.id/track/search?"))
        assertTrue(addonUrl.contains("t=Super+Shy"))
        assertTrue(addonUrl.contains("a=NewJeans"))

        val playlist = DesktopCollection(
            browseId = "VLPLabc123",
            title = "Night Drive",
            subtitle = "Playlist",
            thumbnailUrl = null,
            type = BrowseType.PLAYLIST,
            songs = emptyList(),
        )
        val playlistUrl = DesktopShareLinks.collectionUrl(playlist)
        assertEquals(
            "https://share.bitchord-desktop.my.id/playlist/PLabc123?t=Night+Drive",
            playlistUrl,
        )

        val album = DesktopCollection(
            browseId = "MPREb_xyz789",
            title = "Hybrid Theory",
            subtitle = "Linkin Park",
            thumbnailUrl = null,
            type = BrowseType.ALBUM,
            songs = emptyList(),
        )
        val albumUrl = DesktopShareLinks.collectionUrl(album)
        assertEquals(
            "https://share.bitchord-desktop.my.id/album/MPREb_xyz789?t=Hybrid+Theory&a=Linkin+Park",
            albumUrl,
        )
    }

    @Test
    fun `parser decodes bitchord scheme and share HTTPS links for track playlist album artist and party`() {
        val track = assertIs<DesktopDeepLink.Track>(
            DesktopDeepLink.parse("bitchord://track/kXYiU_JCYtU?t=Numb&a=Linkin+Park"),
        )
        assertEquals("kXYiU_JCYtU", track.videoId)
        assertEquals("Numb", track.title)
        assertEquals("Linkin Park", track.artist)

        val searchTrack = assertIs<DesktopDeepLink.Track>(
            DesktopDeepLink.parse("https://share.bitchord-desktop.my.id/track/search?t=Super+Shy&a=NewJeans"),
        )
        assertNull(searchTrack.videoId)
        assertEquals("Super Shy", searchTrack.title)
        assertEquals("NewJeans", searchTrack.artist)

        val playlist = assertIs<DesktopDeepLink.Playlist>(
            DesktopDeepLink.parse("bitchord://playlist/VLPL999?t=Chill"),
        )
        assertEquals("PL999", playlist.playlistId)
        assertEquals("Chill", playlist.title)

        val album = assertIs<DesktopDeepLink.Album>(
            DesktopDeepLink.parse("bitchord://album/MPREb_123?t=Meteora&a=Linkin+Park"),
        )
        assertEquals("MPREb_123", album.browseId)
        assertEquals("Meteora", album.title)
        assertEquals("Linkin Park", album.artist)

        val artist = assertIs<DesktopDeepLink.Artist>(
            DesktopDeepLink.parse("bitchord://artist/UC12345?t=Linkin+Park"),
        )
        assertEquals("UC12345", artist.browseId)
        assertEquals("Linkin Park", artist.name)

        val party = assertIs<DesktopDeepLink.Party>(
            DesktopDeepLink.parse("bitchord://party/abc123?server=https%3A%2F%2Fparty.bitchord-desktop.my.id"),
        )
        assertEquals("ABC123", party.code)
        assertEquals("https://party.bitchord-desktop.my.id", party.serverUrl)

        val httpsParty = assertIs<DesktopDeepLink.Party>(
            DesktopDeepLink.parse("https://party.bitchord-desktop.my.id/invite/xyz789"),
        )
        assertEquals("XYZ789", httpsParty.code)
        assertNull(httpsParty.serverUrl)

        assertNull(DesktopDeepLink.parse("https://example.com/track/kXYiU_JCYtU"))
        assertNull(DesktopDeepLink.parse("bitchord://auth?grant=xyz"))
    }

    @Test
    fun `single instance forwards bitchord deep links to the running primary instance`() {
        val dir = Files.createTempDirectory("bitchord-deeplink-ipc-test")
        try {
            val primary = assertIs<DesktopSingleInstance.Companion.Acquisition.Primary>(
                DesktopSingleInstance.acquire(dir, emptyArray()),
            ).instance
            val received = AtomicReference<DesktopDeepLink?>(null)
            val latch = CountDownLatch(1)
            primary.bindActions(
                onShow = {},
                onAction = {},
                onDeepLink = { link ->
                    received.set(link)
                    latch.countDown()
                },
            )
            // Also bind UI callback reference so dispatchPayload routes immediately rather than queuing.
            DesktopSingleInstance.bindUiActions(
                onShow = {},
                onAction = {},
                onDeepLink = { link ->
                    received.set(link)
                    latch.countDown()
                },
            )
            val forwarded = DesktopSingleInstance.acquire(dir, arrayOf("bitchord://track/kXYiU_JCYtU"))
            assertEquals(DesktopSingleInstance.Companion.Acquisition.Forwarded, forwarded)
            assertTrue(latch.await(3, TimeUnit.SECONDS))
            val parsed = assertIs<DesktopDeepLink.Track>(received.get())
            assertEquals("kXYiU_JCYtU", parsed.videoId)
            primary.close()
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
