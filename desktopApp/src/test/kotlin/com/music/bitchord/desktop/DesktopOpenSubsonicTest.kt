package com.music.bitchord.desktop

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.UUID
import java.util.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DesktopOpenSubsonicTest {

    @Test
    fun urlNormalizationAuthParamsAndNamespaceIdsWorkWithColonIds() {
        assertEquals(
            "https://music.example.com",
            DesktopOpenSubsonic.normalizeBaseUrl("https://music.example.com/rest/ping.view"),
        )
        assertEquals(
            "https://music.example.com/subpath",
            DesktopOpenSubsonic.normalizeBaseUrl("music.example.com/subpath/rest"),
        )

        val track = DesktopOpenSubsonic.trackId("srv-1", "al:42:tr:99")
        val parsedTrack = DesktopOpenSubsonic.parseTrack(track)
        assertNotNull(parsedTrack)
        assertEquals("srv-1", parsedTrack.sourceId)
        assertEquals("al:42:tr:99", parsedTrack.songId)

        val albumBrowse = DesktopOpenSubsonic.browseId("srv-1", OpenSubsonicBrowseKind.ALBUM, "alb:123")
        val parsedAlbum = DesktopOpenSubsonic.parseBrowseId(albumBrowse)
        assertNotNull(parsedAlbum)
        assertEquals(OpenSubsonicBrowseKind.ALBUM, parsedAlbum.kind)
        assertEquals("alb:123", parsedAlbum.rawId)
        assertEquals(BrowseType.ALBUM, browseTypeOf(albumBrowse))
        assertEquals(
            BrowseType.ARTIST,
            browseTypeOf(DesktopOpenSubsonic.browseId("srv-1", OpenSubsonicBrowseKind.ARTIST, "art-1")),
        )
        assertEquals(
            BrowseType.PLAYLIST,
            browseTypeOf(DesktopOpenSubsonic.browseId("srv-1", OpenSubsonicBrowseKind.PLAYLIST, "pl-1")),
        )

        val tokenCfg = DesktopSourceConfig(
            id = "srv-1",
            kind = DesktopSourceKind.OPENSUBSONIC,
            baseUrl = "https://music.example.com",
            username = "alice",
            password = "secret",
        )
        val params = DesktopOpenSubsonic.authParams(tokenCfg, saltOverride = "fixedsalt").toMap()
        val expectedMd5 = MessageDigest.getInstance("MD5")
            .digest("secretfixedsalt".toByteArray())
            .joinToString("") { "%02x".format(it) }
        assertEquals("alice", params["u"])
        assertEquals("fixedsalt", params["s"])
        assertEquals(expectedMd5, params["t"])
        assertEquals("1.16.1", params["v"])

        val legacyParams = DesktopOpenSubsonic.authParams(tokenCfg.copy(useLegacyAuth = true)).toMap()
        assertEquals("enc:736563726574", legacyParams["p"])

        val apiKeyCfg = tokenCfg.copy(username = "", password = "my-api-key")
        val apiKeyParams = DesktopOpenSubsonic.authParams(apiKeyCfg).toMap()
        assertEquals("my-api-key", apiKeyParams["apiKey"])
    }

    @Test
    fun openSubsonicSearchBrowseHomeStreamingAndLyricsWorkEndToEnd() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/rest/") { exchange ->
            val path = exchange.requestURI.path.substringAfterLast('/')
            val query = exchange.requestURI.rawQuery.orEmpty()
            val jsonBody = when (path) {
                "ping.view" -> """
                    {"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.53.3","openSubsonic":true}}
                """.trimIndent()
                "getOpenSubsonicExtensions.view" -> """
                    {"subsonic-response":{"status":"ok","openSubsonicExtensions":[{"name":"songLyrics","versions":[1]}]}}
                """.trimIndent()
                "getUser.view" -> """
                    {"subsonic-response":{"status":"ok","user":{"username":"alice","downloadRole":true}}}
                """.trimIndent()
                "search3.view" -> """
                    {
                      "subsonic-response":{
                        "status":"ok",
                        "searchResult3":{
                          "artist":[{"id":"ar-1","name":"Linkin Park","albumCount":5,"coverArt":"ar-1"}],
                          "album":[{"id":"al-1","name":"Meteora","artist":"Linkin Park","year":2003,"coverArt":"al-1","songCount":13}],
                          "song":[{"id":"so-1","title":"Numb","artist":"Linkin Park","artistId":"ar-1","album":"Meteora","albumId":"al-1","coverArt":"al-1","duration":187,"track":13,"suffix":"flac","bitRate":1050,"samplingRate":96000,"bitDepth":24,"channelCount":2}]
                        }
                      }
                    }
                """.trimIndent()
                "getPlaylists.view" -> """
                    {
                      "subsonic-response":{
                        "status":"ok",
                        "playlists":{
                          "playlist":[{"id":"pl-1","name":"Linkin Favorites","owner":"alice","songCount":2,"coverArt":"pl-1"}]
                        }
                      }
                    }
                """.trimIndent()
                "getAlbum.view" -> """
                    {
                      "subsonic-response":{
                        "status":"ok",
                        "album":{
                          "id":"al-1","name":"Meteora","artist":"Linkin Park","year":2003,"coverArt":"al-1",
                          "song":[
                            {"id":"so-2","title":"Somewhere I Belong","artist":"Linkin Park","artistId":"ar-1","album":"Meteora","albumId":"al-1","coverArt":"al-1","duration":213,"track":3,"discNumber":1,"suffix":"flac"},
                            {"id":"so-1","title":"Numb","artist":"Linkin Park","artistId":"ar-1","album":"Meteora","albumId":"al-1","coverArt":"al-1","duration":187,"track":1,"discNumber":1,"suffix":"flac","samplingRate":96000,"bitDepth":24}
                          ]
                        }
                      }
                    }
                """.trimIndent()
                "getPlaylist.view" -> """
                    {
                      "subsonic-response":{
                        "status":"ok",
                        "playlist":{
                          "id":"pl-1","name":"Linkin Favorites","owner":"alice","coverArt":"pl-1",
                          "entry":[{"id":"so-1","title":"Numb","artist":"Linkin Park","artistId":"ar-1","album":"Meteora","albumId":"al-1","coverArt":"al-1","duration":187,"suffix":"flac"}]
                        }
                      }
                    }
                """.trimIndent()
                "getArtist.view" -> """
                    {
                      "subsonic-response":{
                        "status":"ok",
                        "artist":{
                          "id":"ar-1","name":"Linkin Park","coverArt":"ar-1",
                          "album":[{"id":"al-1","name":"Meteora","year":2003,"songCount":13,"coverArt":"al-1"}]
                        }
                      }
                    }
                """.trimIndent()
                "getArtistInfo2.view" -> """
                    {"subsonic-response":{"status":"ok","artistInfo2":{"biography":"American rock band","largeImageUrl":"https://img.example/lp.jpg"}}}
                """.trimIndent()
                "getTopSongs.view" -> """
                    {"subsonic-response":{"status":"ok","topSongs":{"song":[{"id":"so-1","title":"Numb","artist":"Linkin Park","artistId":"ar-1","album":"Meteora","albumId":"al-1","duration":187,"suffix":"flac"}]}}}
                """.trimIndent()
                "getMusicFolders.view" -> """
                    {"subsonic-response":{"status":"ok","musicFolders":{"musicFolder":[{"id":"mf-1","name":"FLAC Library"},{"id":"mf-2","name":"Podcasts"}]}}}
                """.trimIndent()
                "getArtists.view" -> {
                    val artists = if (query.contains("musicFolderId=mf-2")) {
                        "[]"
                    } else {
                        """[{"name":"L","artist":[{"id":"ar-1","name":"Linkin Park","albumCount":1,"coverArt":"ar-1"}]}]"""
                    }
                    """
                        {"subsonic-response":{"status":"ok","artists":{"index":$artists}}}
                    """.trimIndent()
                }
                "getStarred2.view" -> """
                    {
                      "subsonic-response":{
                        "status":"ok",
                        "starred2":{
                          "artist":[{"id":"ar-1","name":"Linkin Park","albumCount":1,"coverArt":"ar-1"}],
                          "album":[{"id":"al-1","name":"Meteora","artist":"Linkin Park","year":2003,"coverArt":"al-1"}],
                          "song":[{"id":"so-1","title":"Numb","artist":"Linkin Park","artistId":"ar-1","album":"Meteora","albumId":"al-1","coverArt":"al-1","duration":187,"suffix":"flac"}]
                        }
                      }
                    }
                """.trimIndent()
                "getAlbumList2.view" -> {
                    val albums = if (query.contains("musicFolderId=mf-2")) {
                        "[]"
                    } else {
                        """[{"id":"al-1","name":"Meteora","artist":"Linkin Park","year":2003,"coverArt":"al-1"}]"""
                    }
                    """
                        {"subsonic-response":{"status":"ok","albumList2":{"album":$albums}}}
                    """.trimIndent()
                }
                "getSong.view" -> """
                    {"subsonic-response":{"status":"ok","song":{"id":"so-1","title":"Numb","artist":"Linkin Park","artistId":"ar-1","album":"Meteora","albumId":"al-1","coverArt":"al-1","duration":187,"suffix":"flac","bitRate":1050,"samplingRate":96000,"bitDepth":24,"channelCount":2}}}
                """.trimIndent()
                "getLyricsBySongId.view" -> {
                    assertTrue(query.contains("id=so-1"))
                    """
                        {"subsonic-response":{"status":"ok","lyricsList":{"structuredLyrics":[{"synced":true,"line":[{"start":1200,"value":"I'm tired of being what you want me to be"}]}]}}}
                    """.trimIndent()
                }
                else -> """{"subsonic-response":{"status":"ok"}}"""
            }
            val bytes = jsonBody.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()

        val node = Preferences.userRoot().node("com.music.bitchord.desktop.test.${UUID.randomUUID()}")
        try {
            val config = DesktopSourceConfig(
                id = "navidrome-home",
                kind = DesktopSourceKind.OPENSUBSONIC,
                label = "My Navidrome",
                baseUrl = "http://127.0.0.1:${server.address.port}",
                username = "alice",
                password = "secret",
                enabled = true,
            )
            assertTrue(config.isComplete)
            assertTrue(config.isUserAdded)

            val health = DesktopOpenSubsonic.health(config).getOrThrow()
            assertEquals("Navidrome", health.serverName)
            assertTrue(health.openSubsonic)
            assertTrue("songLyrics" in health.extensions)
            assertTrue(health.downloadAllowed)
            assertEquals("Navidrome 0.53.3 · OpenSubsonic", health.summary)

            // Search returns top track, artist, album, playlist, and songs.
            val allResults = DesktopOpenSubsonic.searchCatalog(config, "Linkin", SearchFilter.ALL).getOrThrow()
            assertTrue(allResults.any { it is SearchResult.Browse && it.item.type == BrowseType.ARTIST && it.item.title == "Linkin Park" })
            assertTrue(allResults.any { it is SearchResult.Browse && it.item.type == BrowseType.ALBUM && it.item.title == "Meteora" })
            assertTrue(allResults.any { it is SearchResult.Browse && it.item.type == BrowseType.PLAYLIST && it.item.title == "Linkin Favorites" })
            val searchedTrack = allResults.filterIsInstance<SearchResult.Track>().first().song
            assertEquals(DesktopOpenSubsonic.trackId("navidrome-home", "so-1"), searchedTrack.videoId)
            assertEquals(DesktopOpenSubsonic.browseId("navidrome-home", OpenSubsonicBrowseKind.ARTIST, "ar-1"), searchedTrack.artistId)
            assertEquals(DesktopOpenSubsonic.browseId("navidrome-home", OpenSubsonicBrowseKind.ALBUM, "al-1"), searchedTrack.albumId)

            val playlistFilterResults = DesktopOpenSubsonic.searchCatalog(config, "Favorites", SearchFilter.PLAYLISTS).getOrThrow()
            assertEquals(1, playlistFilterResults.size)

            // Browse Album orders tracks by track number.
            val albumCol = DesktopOpenSubsonic.loadCollection(
                DesktopOpenSubsonic.parseBrowseId(
                    DesktopOpenSubsonic.browseId("navidrome-home", OpenSubsonicBrowseKind.ALBUM, "al-1"),
                )!!,
                configs = listOf(config),
            ).getOrThrow()
            assertEquals(BrowseType.ALBUM, albumCol.type)
            assertEquals(listOf("Numb", "Somewhere I Belong"), albumCol.songs.map { it.title })

            // Browse Playlist.
            val plCol = DesktopOpenSubsonic.loadCollection(
                DesktopOpenSubsonic.parseBrowseId(
                    DesktopOpenSubsonic.browseId("navidrome-home", OpenSubsonicBrowseKind.PLAYLIST, "pl-1"),
                )!!,
                configs = listOf(config),
            ).getOrThrow()
            assertEquals(BrowseType.PLAYLIST, plCol.type)
            assertEquals("Linkin Favorites", plCol.title)
            assertEquals(1, plCol.songs.size)

            // Browse Artist.
            val artistPage = DesktopOpenSubsonic.loadArtistPage(
                DesktopOpenSubsonic.parseBrowseId(
                    DesktopOpenSubsonic.browseId("navidrome-home", OpenSubsonicBrowseKind.ARTIST, "ar-1"),
                )!!,
                configs = listOf(config),
            ).getOrThrow()
            assertEquals("Linkin Park", artistPage.name)
            assertEquals("American rock band", artistPage.description)
            assertEquals(1, artistPage.songs.size)
            assertEquals("Albums", artistPage.sections.first().title)

            // Home shelves.
            val shelves = DesktopOpenSubsonic.fetchHomeShelves(listOf(config))
            assertTrue(shelves.any { it.title == "Recently Added · My Navidrome" })
            assertTrue(shelves.any { it.title == "Playlists · My Navidrome" })

            // Full server library (folders, albums, artists, playlists, songs, starred) and folder filtering.
            val library = DesktopOpenSubsonic.fetchServerLibrary(config).getOrThrow()
            assertEquals("Navidrome 0.53.3 · OpenSubsonic", library.serverLabel)
            assertEquals(listOf("FLAC Library", "Podcasts"), library.musicFolders.map { it.name })
            assertEquals(listOf("Meteora"), library.albums.map { it.title })
            assertEquals(listOf("Linkin Park"), library.artists.map { it.title })
            assertEquals(listOf("Linkin Favorites"), library.playlists.map { it.title })
            assertEquals(listOf("Numb"), library.songs.map { it.title })
            assertEquals(listOf("Linkin Park"), library.starredArtists.map { it.title })
            assertEquals(listOf("Meteora"), library.starredAlbums.map { it.title })
            assertEquals(listOf("Numb"), library.starredSongs.map { it.title })

            val filteredLibrary = DesktopOpenSubsonic.fetchServerLibrary(config, musicFolderId = "mf-2").getOrThrow()
            assertTrue(filteredLibrary.albums.isEmpty())
            assertTrue(filteredLibrary.artists.isEmpty())

            // Streaming preserves raw lossless vs maxBitRate transcoding.
            val rawStream = DesktopOpenSubsonic.stream(config, searchedTrack, DesktopAudioQuality.LOSSLESS.name).getOrThrow()
            assertNotNull(rawStream)
            assertTrue(rawStream.url.contains("format=raw"))
            assertTrue(rawStream.format.isLossless)
            assertEquals(96_000, rawStream.format.sampleRateHz)
            assertEquals(24, rawStream.format.bitDepth)

            val highStream = DesktopOpenSubsonic.stream(config, searchedTrack, DesktopAudioQuality.HIGH.name).getOrThrow()
            assertNotNull(highStream)
            assertTrue(highStream.url.contains("maxBitRate=320"))
            assertFalse(highStream.format.isLossless)
            assertEquals(320, highStream.format.kbps)

            // Persistence round-trip keeps OpenSubsonic config & credentials.
            val persistence = DesktopPersistence(node)
            persistence.saveSourceConfigs(listOf(config) + persistence.sourceConfigs())
            val saved = persistence.sourceConfigs().first { it.id == "navidrome-home" }
            assertEquals(DesktopSourceKind.OPENSUBSONIC, saved.kind)
            assertEquals("alice", saved.username)
            assertEquals("secret", saved.password)
        } finally {
            server.stop(0)
            node.removeNode()
        }
    }
}
