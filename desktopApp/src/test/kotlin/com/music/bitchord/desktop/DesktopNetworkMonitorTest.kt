package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopNetworkMonitorTest {

    @AfterTest
    fun tearDown() {
        DesktopNetworkMonitor.resetForTest(initialOnline = true)
    }

    @Test
    fun `only offline-capable destinations are available without internet`() {
        val offline = DesktopDestination.entries.filter { it.offlineAvailable }.toSet()
        assertEquals(
            setOf(
                DesktopDestination.DOWNLOADS,
                DesktopDestination.LOCAL_MUSIC,
                DesktopDestination.SETTINGS,
            ),
            offline,
        )
        assertFalse(DesktopDestination.LISTEN_NOW.offlineAvailable)
        assertFalse(DesktopDestination.EXPLORE.offlineAvailable)
        assertFalse(DesktopDestination.RADIO.offlineAvailable)
        assertFalse(DesktopDestination.LIBRARY.offlineAvailable)
        assertFalse(DesktopDestination.SEARCH.offlineAvailable)
        assertFalse(DesktopDestination.HISTORY.offlineAvailable)
    }

    @Test
    fun `loss of network interface immediately flips offline and recovery restores online`() = runBlocking {
        DesktopNetworkMonitor.resetForTest(initialOnline = true)
        DesktopNetworkMonitor.interfaceOverride = { false }
        DesktopNetworkMonitor.probeOverride = { true }

        assertFalse(DesktopNetworkMonitor.runCheck(immediate = true))
        assertFalse(DesktopNetworkMonitor.online.value)

        DesktopNetworkMonitor.interfaceOverride = { true }
        DesktopNetworkMonitor.probeOverride = { true }

        assertTrue(DesktopNetworkMonitor.runCheck(immediate = true))
        assertTrue(DesktopNetworkMonitor.online.value)
    }

    @Test
    fun `single transient probe failure recovers on confirmation while persistent failure flips offline`() = runBlocking {
        DesktopNetworkMonitor.resetForTest(initialOnline = true)
        DesktopNetworkMonitor.interfaceOverride = { true }

        // First probe fails, immediate confirmation succeeds -> remains online.
        val attempts = AtomicInteger(0)
        DesktopNetworkMonitor.probeOverride = { attempts.incrementAndGet() >= 2 }
        assertTrue(DesktopNetworkMonitor.runCheck(immediate = true))
        assertTrue(DesktopNetworkMonitor.online.value)

        // Persistent failure -> flips offline.
        DesktopNetworkMonitor.probeOverride = { false }
        assertFalse(DesktopNetworkMonitor.runCheck(immediate = true))
        assertFalse(DesktopNetworkMonitor.online.value)
    }

    @Test
    fun `offline playlist filter hides online-only playlists and keeps only playable songs in mixed playlists`() {
        val onlineSong1 = Song(videoId = "yt-1", title = "Online 1", artist = "Artist", thumbnailUrl = null)
        val onlineSong2 = Song(videoId = "yt-2", title = "Online 2", artist = "Artist", thumbnailUrl = null)
        val downloadedRef = Song(videoId = "yt-dl", title = "Downloaded Track", artist = "Artist", thumbnailUrl = null)
        val downloadedOnDisk = downloadedRef.copy(
            localPath = "/music/downloaded.flac",
            localUri = "file:///music/downloaded.flac",
            sourceQuality = "LOSSLESS",
        )
        val localFileSong = Song(
            videoId = "local:1",
            title = "Local Track",
            artist = "Local Artist",
            thumbnailUrl = null,
            localPath = "/music/local.flac",
            localUri = "file:///music/local.flac",
        )

        val onlineOnlyPlaylist = DesktopPlaylist(id = "pl-online", title = "Hip-Dut mendut", songs = listOf(onlineSong1, onlineSong2))
        val mixedPlaylist = DesktopPlaylist(id = "pl-mixed", title = "Chill", songs = listOf(onlineSong1, downloadedRef))
        val offlineOnlyPlaylist = DesktopPlaylist(id = "pl-local", title = "Local Mix", songs = listOf(localFileSong))
        val emptyPlaylist = DesktopPlaylist(id = "pl-empty", title = "Empty", songs = emptyList())

        val filtered = DesktopOfflinePlaylistFilter.filterForOffline(
            playlists = listOf(onlineOnlyPlaylist, mixedPlaylist, offlineOnlyPlaylist, emptyPlaylist),
            downloads = listOf(downloadedOnDisk),
            localSongs = listOf(localFileSong),
            hasSavedFile = { it.localPath != null || it.localUri != null },
        )

        assertEquals(listOf("pl-mixed", "pl-local"), filtered.map(DesktopPlaylist::id))
        assertEquals(1, filtered[0].songs.size)
        assertEquals("yt-dl", filtered[0].songs[0].videoId)
        assertEquals("/music/downloaded.flac", filtered[0].songs[0].localPath)
        assertEquals("LOSSLESS", filtered[0].songs[0].sourceQuality)
        assertEquals(listOf("local:1"), filtered[1].songs.map(Song::videoId))
    }
}
