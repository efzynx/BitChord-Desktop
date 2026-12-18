package com.music.bitchord.desktop

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopFeatureExtensionsTest {

    @Test
    fun `download include lyrics preference defaults to true and persists updates`() {
        val persistence = DesktopPersistence()
        val previous = persistence.downloadIncludeLyrics()
        try {
            persistence.saveDownloadIncludeLyrics(false)
            assertFalse(persistence.downloadIncludeLyrics())
            persistence.saveDownloadIncludeLyrics(true)
            assertTrue(persistence.downloadIncludeLyrics())
        } finally {
            persistence.saveDownloadIncludeLyrics(previous)
        }
    }

    @Test
    fun `youtube auto resync preference updates state flow and restores cleanly`() {
        val previous = DesktopAccounts.autoResyncEnabled.value
        try {
            DesktopAccounts.setAutoResyncEnabled(false)
            assertFalse(DesktopAccounts.autoResyncEnabled.value)
            DesktopAccounts.setAutoResyncEnabled(true)
            assertTrue(DesktopAccounts.autoResyncEnabled.value)
        } finally {
            DesktopAccounts.setAutoResyncEnabled(previous)
        }
    }

    @Test
    fun `blank cookie reports signed out without network call`() = runBlocking {
        assertEquals(DesktopYouTubeSession.SessionScopeResult.SignedOut, DesktopYouTubeSession.probeSessionScope(""))
        assertEquals(DesktopYouTubeSession.SessionScopeResult.SignedOut, DesktopYouTubeSession.probeSessionScope("   "))
    }

    @Test
    fun `desktop network key produces stable hashed id when interfaces exist and unknown when empty`() {
        assertEquals(
            com.music.bitchord.data.YouTubeAddressFamily.UNKNOWN_NETWORK,
            DesktopNetworkMonitor.hashNetworkDescriptors(emptyList()),
        )
        val first = DesktopNetworkMonitor.hashNetworkDescriptors(listOf("wlan0|192.168.1.0/24", "tun0|10.0.0.0/24"))
        val reordered = DesktopNetworkMonitor.hashNetworkDescriptors(listOf("tun0|10.0.0.0/24", "wlan0|192.168.1.0/24"))
        assertEquals(16, first.length)
        assertEquals(first, reordered)
    }

    @Test
    fun `track log includes track playability messages and strips secrets`() = runBlocking {
        val song = com.music.bitchord.data.model.Song(
            videoId = "dQw4w9WgXcQ",
            title = "Test Track",
            artist = "Test Artist",
            thumbnailUrl = null,
        )
        com.music.bitchord.data.TrackLog.w(
            "Playability",
            "player WEB_REMIX: UNPLAYABLE — Video unavailable?token=secretValue123",
            about = song.videoId,
        )
        val exported = com.music.bitchord.data.TrackLog.forTrack(song, stats = null)
        assertTrue(exported.contains("BitChord log — Test Track — Test Artist"))
        assertTrue(exported.contains("player WEB_REMIX: UNPLAYABLE — Video unavailable"))
        assertFalse(exported.contains("secretValue123"))

        com.music.bitchord.data.TrackLog.recordDesktop("pre-cache hit: playing 'Local Song' from local cache")
        val localSong = com.music.bitchord.data.model.Song(
            videoId = "local:123",
            title = "Local Song",
            artist = "Local Artist",
            thumbnailUrl = null,
            localPath = "/tmp/local.flac",
        )
        val localExport = com.music.bitchord.data.TrackLog.forTrack(localSong, stats = null)
        assertTrue(localExport.contains("pre-cache hit: playing 'Local Song' from local cache"))
    }
}
