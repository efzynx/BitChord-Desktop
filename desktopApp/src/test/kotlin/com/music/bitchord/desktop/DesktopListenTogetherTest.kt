package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopListenTogetherTest {

    @Test
    fun `server address is canonicalized before it is persisted`() {
        assertEquals(
            "https://party.example.com/base",
            DesktopListenTogether.normalizeServerUrl(" PARTY.Example.com/base/ ").getOrThrow(),
        )
        assertEquals("", DesktopListenTogether.normalizeServerUrl("  ").getOrThrow())
    }

    @Test
    fun `unsafe or ambiguous server addresses are rejected`() {
        listOf(
            "ftp://party.example.com",
            "https://user:pass@party.example.com",
            "https://party.example.com?secret=yes",
            "https://party.example.com/#fragment",
            "https://party.example.com/a/../b",
            "party example.com",
            "https://party.example.com:99999",
        ).forEach { address ->
            assertTrue(
                DesktopListenTogether.normalizeServerUrl(address).isFailure,
                "$address should not be accepted",
            )
        }
    }

    @Test
    fun `non YouTube Music stream sources are flagged for cross-platform compatibility notice`() {
        val ytSong = Song(videoId = "dQw4w9WgXcQ", title = "Song", artist = "Artist", thumbnailUrl = null)
        assertEquals(null, desktopListenTogetherNonYouTubeLabel(ytSong, "youtube"))
        assertEquals(null, desktopListenTogetherNonYouTubeLabel(ytSong, null))
        assertEquals("jiosaavn", desktopListenTogetherNonYouTubeLabel(ytSong, "jiosaavn"))

        val subsonicSong = Song(
            videoId = DesktopOpenSubsonic.trackId("navidrome", "42"),
            title = "Subsonic Track",
            artist = "Artist",
            thumbnailUrl = null,
        )
        assertEquals("OpenSubsonic", desktopListenTogetherNonYouTubeLabel(subsonicSong, "youtube"))
        assertEquals(null, desktopListenTogetherNonYouTubeLabel(null, "youtube"))
    }
}
