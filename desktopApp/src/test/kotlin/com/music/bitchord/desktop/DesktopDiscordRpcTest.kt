package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopDiscordRpcTest {

    @Test
    fun resolveWatchUrlUsesExtensionExternalUrlAndOmitsBrokenLocalOrUnlinkedExtUrls() {
        val ytSong = Song(
            videoId = "dQw4w9WgXcQ",
            title = "Never Gonna Give You Up",
            artist = "Rick Astley",
            thumbnailUrl = null,
        )
        assertEquals(
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ",
            DesktopDiscordRpc.resolveWatchUrl(ytSong, null),
        )

        val extSong = Song(
            videoId = "ext:qobuz-web::999",
            title = "Qobuz Track",
            artist = "Artist",
            thumbnailUrl = null,
        )
        assertNull(DesktopDiscordRpc.resolveWatchUrl(extSong, null))
        assertEquals(
            "https://open.qobuz.com/track/999",
            DesktopDiscordRpc.resolveWatchUrl(
                extSong,
                DesktopStreamMetadata(externalUrl = "https://open.qobuz.com/track/999"),
            ),
        )

        val localSong = Song(
            videoId = "local:abc",
            title = "Local FLAC",
            artist = "Local Artist",
            thumbnailUrl = null,
            localPath = "/tmp/local.flac",
        )
        assertNull(DesktopDiscordRpc.resolveWatchUrl(localSong, null))
    }

    @Test
    fun buttonLabelsResolveVariablesAndDropFirstButtonWhenNoTrackUrlExists() {
        val beforeBtn1Vis = DesktopDiscordSettings.button1Visible.value
        val beforeBtn2Vis = DesktopDiscordSettings.button2Visible.value
        val beforeBtn1Text = DesktopDiscordSettings.button1Text.value
        val beforeBtn2Text = DesktopDiscordSettings.button2Text.value
        try {
            DesktopDiscordSettings.setButton1Visible(true)
            DesktopDiscordSettings.setButton2Visible(true)
            DesktopDiscordSettings.setButton1Text("Play {song_name}")
            DesktopDiscordSettings.setButton2Text("By {artist_name} · {album_name}")

            val extSong = Song(
                videoId = "ext:spotify-web::123",
                title = "Midnight",
                artist = "Luna",
                thumbnailUrl = "https://example.com/art.jpg",
                albumName = "Moon",
            )
            val withExtUrl = DesktopDiscordRpc.buttonLabels(
                extSong,
                DesktopStreamMetadata(externalUrl = "https://open.spotify.com/track/123"),
            )
            assertEquals(2, withExtUrl.size)
            assertEquals("Play Midnight" to "https://open.spotify.com/track/123", withExtUrl[0])
            assertEquals("By Luna · Moon" to DesktopSystemInfo.repoUrl, withExtUrl[1])

            val localSong = Song(
                videoId = "local:99",
                title = "Demo",
                artist = "Artist",
                thumbnailUrl = null,
                localPath = "/tmp/demo.flac",
            )
            val localButtons = DesktopDiscordRpc.buttonLabels(localSong, null)
            assertEquals(1, localButtons.size)
            assertEquals(DesktopSystemInfo.repoUrl, localButtons[0].second)
        } finally {
            DesktopDiscordSettings.setButton1Visible(beforeBtn1Vis)
            DesktopDiscordSettings.setButton2Visible(beforeBtn2Vis)
            DesktopDiscordSettings.setButton1Text(beforeBtn1Text)
            DesktopDiscordSettings.setButton2Text(beforeBtn2Text)
        }
    }

    @Test
    fun ipcActivityReflectsDisplaySettingsQualityAndButtons() {
        val beforeUseDetails = DesktopDiscordSettings.useDetails.value
        val beforeActivityType = DesktopDiscordSettings.activityType.value
        val beforeActivityName = DesktopDiscordSettings.activityName.value
        val beforeBtn1Vis = DesktopDiscordSettings.button1Visible.value
        val beforeBtn2Vis = DesktopDiscordSettings.button2Visible.value
        try {
            DesktopDiscordSettings.setUseDetails(true)
            DesktopDiscordSettings.setActivityType("playing")
            DesktopDiscordSettings.setActivityName("BitChord Studio")
            DesktopDiscordSettings.setButton1Visible(true)
            DesktopDiscordSettings.setButton2Visible(true)

            val song = Song(
                videoId = "ext:tidal-web::77",
                title = "Studio Take",
                artist = "Session Band",
                thumbnailUrl = "https://example.com/cover.jpg",
            )
            val payload = DesktopDiscordRpc.ipcActivity(
                song = song,
                title = "Studio Take",
                startMs = 1000L,
                endMs = 2000L,
                quality = "Lossless · FLAC · 24-bit · 96 kHz",
                streamMeta = DesktopStreamMetadata(externalUrl = "https://tidal.com/browse/track/77"),
            )
            assertEquals("0", payload["type"]?.jsonPrimitive?.content)
            assertEquals("BitChord Studio", payload["name"]?.jsonPrimitive?.content)
            assertEquals("2", payload["status_display_type"]?.jsonPrimitive?.content)

            DesktopDiscordSettings.setUseDetails(false)
            val artistLeadPayload = DesktopDiscordRpc.ipcActivity(
                song = song,
                title = "Studio Take",
                startMs = 1000L,
                endMs = 2000L,
                quality = null,
                streamMeta = null,
            )
            assertEquals("1", artistLeadPayload["status_display_type"]?.jsonPrimitive?.content)
            assertEquals("Studio Take", payload["details"]?.jsonPrimitive?.content)
            assertEquals("Session Band", payload["state"]?.jsonPrimitive?.content)
            val assets = payload["assets"]?.jsonObject
            assertEquals("Lossless · FLAC · 24-bit · 96 kHz", assets?.get("large_text")?.jsonPrimitive?.content)
            val buttons = payload["buttons"]?.jsonArray
            assertEquals(2, buttons?.size)
            assertTrue(
                buttons?.get(0)?.jsonObject?.get("url")?.jsonPrimitive?.content == "https://tidal.com/browse/track/77",
            )
        } finally {
            DesktopDiscordSettings.setUseDetails(beforeUseDetails)
            DesktopDiscordSettings.setActivityType(beforeActivityType)
            DesktopDiscordSettings.setActivityName(beforeActivityName)
            DesktopDiscordSettings.setButton1Visible(beforeBtn1Vis)
            DesktopDiscordSettings.setButton2Visible(beforeBtn2Vis)
        }
    }

    @Test
    fun discordArtworkFilterRejectsLocalPrivateSubsonicAndOversizedUrls() {
        assertTrue(DesktopDiscordArtwork.isPublicDiscordUrl("https://lh3.googleusercontent.com/abc=w480-h480-l90-rj", "6OQVAxV9DhM"))
        assertFalse(DesktopDiscordArtwork.isPublicDiscordUrl("file:///home/efzyn/.cache/bitchord/art.jpg", "local:/tmp/a.flac"))
        assertFalse(DesktopDiscordArtwork.isPublicDiscordUrl("http://192.168.1.50:4533/rest/getCoverArt.view?id=1", "subsonic:srv::1"))
        assertFalse(DesktopDiscordArtwork.isPublicDiscordUrl("https://navidrome.example.com/rest/getCoverArt.view?u=me&t=abc&s=xyz&id=1", "subsonic:srv::1"))
        assertFalse(DesktopDiscordArtwork.isPublicDiscordUrl("http://localhost:4533/cover.jpg", "ext:x::1"))
        assertFalse(DesktopDiscordArtwork.isPublicDiscordUrl("https://example.com/${"a".repeat(250)}.jpg", "ext:x::1"))

        val localSong = Song(
            videoId = "local:/music/burn.flac",
            title = "&burn",
            artist = "Billie Eilish, Vince Staples",
            thumbnailUrl = "file:///tmp/burn.jpg",
            localPath = "/music/burn.flac",
        )
        assertNull(DesktopDiscordArtwork.resolveDirectArtworkUrl(localSong))
    }

    @Test
    fun itunesArtworkMatcherSelectsVerifiedAlbumArtAndRejectsMismatches() {
        val sampleJson = """
            {
              "resultCount": 2,
              "results": [
                {
                  "trackName": "BILLIE EILISH.",
                  "artistName": "Armani White",
                  "collectionName": "BILLIE EILISH. - Single",
                  "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/wrong/100x100bb.jpg"
                },
                {
                  "trackName": "&burn",
                  "artistName": "Billie Eilish & Vince Staples",
                  "collectionName": "dont smile at me",
                  "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/right/100x100bb.jpg"
                }
              ]
            }
        """.trimIndent()

        val matched = DesktopDiscordArtwork.selectBestItunesArtwork(
            responseJson = sampleJson,
            trackTitle = "&burn",
            trackArtist = "Billie Eilish, Vince Staples",
            albumName = "dont smile at me",
        )
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/right/512x512bb.jpg", matched)

        val mismatched = DesktopDiscordArtwork.selectBestItunesArtwork(
            responseJson = sampleJson,
            trackTitle = "Completely Different Song",
            trackArtist = "Billie Eilish",
        )
        assertNull(mismatched)
    }
}
