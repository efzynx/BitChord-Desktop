package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopSongDetailTest {

    @Test
    fun encodeEan13ModulesBuilds95ModulesWithStandardGuards() {
        val upcA = DesktopSongDetailRepository.encodeEan13Modules("012345678905")
        assertNotNull(upcA)
        assertEquals(95, upcA.size)
        // Left guard 101
        assertEquals(listOf(true, false, true), upcA.subList(0, 3))
        // Center guard 01010
        assertEquals(listOf(false, true, false, true, false), upcA.subList(45, 50))
        // Right guard 101
        assertEquals(listOf(true, false, true), upcA.subList(92, 95))

        val ean13 = DesktopSongDetailRepository.encodeEan13Modules("0602458912345")
        assertNotNull(ean13)
        assertEquals(95, ean13.size)

        assertNull(DesktopSongDetailRepository.encodeEan13Modules("12345"))
        assertNull(DesktopSongDetailRepository.encodeEan13Modules("01234567890X"))
        assertNull(DesktopSongDetailRepository.encodeEan13Modules(""))
    }

    @Test
    fun formatQualitySummaryFormatsHiResCdBitrateAndFallback() {
        assertEquals(
            "24-bit/96kHz",
            DesktopSongDetailRepository.formatQualitySummary(24, 96000, null, null),
        )
        assertEquals(
            "16-bit/44.1kHz",
            DesktopSongDetailRepository.formatQualitySummary(16, 44100, 1411, null),
        )
        assertEquals(
            "320kbps",
            DesktopSongDetailRepository.formatQualitySummary(null, null, 320, "Opus"),
        )
        assertEquals(
            "AAC 256kbps",
            DesktopSongDetailRepository.formatQualitySummary(0, 0, 0, "AAC 256kbps"),
        )
        assertNull(DesktopSongDetailRepository.formatQualitySummary(null, null, null, null))
    }

    @Test
    fun downloadTaggerBuildPayloadPreservesExtendedReleaseMetadata() {
        val song = Song(
            videoId = "ext:qobuz-web::999",
            title = "Midnight Test",
            artist = "Test Artist",
            thumbnailUrl = null,
            albumName = "Test Album",
            trackNumber = 3,
        )
        val streamMeta = DesktopStreamMetadata(
            albumArtist = "Test Album Artist",
            trackNumber = 3,
            totalTracks = 12,
            discNumber = 1,
            totalDiscs = 2,
            releaseDate = "2025-05-01",
            genre = "Electronic",
            composer = "A. Composer",
            comment = "Mastered for Hi-Res",
            albumType = "album",
            label = "Independent Records",
            copyright = "2025 Independent Records",
            isrc = "USXYZ2500003",
            upc = "0602458912345",
            externalUrl = "https://open.qobuz.com/track/999",
            providerId = "999",
        )

        val payload = DesktopDownloadTagger.buildPayload(song, null, streamMeta)
        assertEquals("Test Album Artist", payload.albumArtist)
        assertEquals(3, payload.trackNumber)
        assertEquals(12, payload.totalTracks)
        assertEquals(1, payload.discNumber)
        assertEquals(2, payload.totalDiscs)
        assertEquals("2025-05-01", payload.releaseDate)
        assertEquals("Electronic", payload.genre)
        assertEquals("A. Composer", payload.composer)
        assertEquals("Mastered for Hi-Res", payload.comment)
        assertEquals("album", payload.albumType)
        assertEquals("Independent Records", payload.label)
        assertEquals("2025 Independent Records", payload.copyright)
        assertEquals("USXYZ2500003", payload.isrc)
        assertEquals("0602458912345", payload.upc)
        assertEquals("https://open.qobuz.com/track/999", payload.externalUrl)
        assertEquals("999", payload.providerId)
    }

    @Test
    fun nativeBridgeGetTrackAndReadAudioTagsWorkEndToEnd() {
        val bundled = DesktopExtensionBridge::class.java
            .getResource("/native/${System.mapLibraryName("bitchord_extensions")}") != null
        if (!bundled && !DesktopExtensionBridge.available) return
        assertTrue(DesktopExtensionBridge.available)

        val tempDir = Files.createTempDirectory("bitchord-song-detail-test").toFile()
        try {
            val extDir = File(tempDir, "ext-demo").apply { mkdirs() }
            File(extDir, "manifest.json").writeText(
                """{"name":"ext-demo","displayName":"Demo","version":"1.0.0"}""",
            )
            File(extDir, "index.js").writeText(
                """
                registerExtension({
                  getTrack: function(trackId) {
                    return {
                      id: trackId,
                      name: "Midnight Track",
                      artists: "Demo Artist",
                      album_name: "Demo Album",
                      album_artist: "Demo Album Artist",
                      track_number: 2,
                      total_tracks: 10,
                      disc_number: 1,
                      total_discs: 1,
                      release_date: "2025-02-14",
                      genre: "Synthwave",
                      composer: "Demo Composer",
                      album_type: "single",
                      label: "Demo Label",
                      copyright: "2025 Demo Label",
                      upc: "012345678905",
                      external_urls: "https://example.com/track/" + trackId,
                      provider_id: trackId,
                      isrc: "USDM12500002"
                    };
                  }
                });
                """.trimIndent(),
            )

            val track = DesktopExtensionBridge.getTrack(extDir, "{}", "trk-42").getOrThrow()
            assertEquals("trk-42", track.id)
            assertEquals("Midnight Track", track.name)
            assertEquals(10, track.totalTracks)
            assertEquals("Synthwave", track.genre)
            assertEquals("Demo Composer", track.composer)
            assertEquals("single", track.albumType)
            assertEquals("Demo Label", track.label)
            assertEquals("2025 Demo Label", track.copyright)
            assertEquals("012345678905", track.upc)
            assertEquals("https://example.com/track/trk-42", track.externalUrls)
            assertEquals("trk-42", track.providerId)

            val flacFile = File(tempDir, "test.flac")
            val exit = runCatching {
                ProcessBuilder(
                    "ffmpeg", "-y", "-f", "lavfi", "-i", "sine=frequency=440:duration=0.25",
                    "-c:a", "flac", flacFile.absolutePath,
                ).redirectErrorStream(true).start().waitFor()
            }.getOrNull()
            if (exit == 0 && flacFile.isFile) {
                val writeRes = DesktopExtensionBridge.writeAudioTags(
                    flacFile,
                    DesktopExtensionAudioTagPayload(
                        title = "Midnight Track",
                        artist = "Demo Artist",
                        album = "Demo Album",
                        albumArtist = "Demo Album Artist",
                        trackNumber = 2,
                        totalTracks = 10,
                        discNumber = 1,
                        totalDiscs = 2,
                        releaseDate = "2025-02-14",
                        genre = "Synthwave",
                        composer = "Demo Composer",
                        comment = "Tag note",
                        albumType = "album",
                        label = "Demo Label",
                        copyright = "2025 Demo Label",
                        isrc = "USDM12500002",
                        upc = "012345678905",
                        externalUrl = "https://example.com/track/trk-42",
                        providerId = "trk-42",
                        lyrics = "Line one\nLine two",
                    ),
                ).getOrThrow()
                assertTrue(writeRes.written, writeRes.reason)

                val readBack = DesktopExtensionBridge.readAudioTags(flacFile).getOrThrow()
                assertEquals("Midnight Track", readBack.title)
                assertEquals("Demo Artist", readBack.artist)
                assertEquals("Demo Album", readBack.album)
                assertEquals(2, readBack.trackNumber)
                assertEquals(10, readBack.totalTracks)
                assertEquals(1, readBack.discNumber)
                assertEquals(2, readBack.totalDiscs)
                assertEquals("Synthwave", readBack.genre)
                assertEquals("Demo Composer", readBack.composer)
                assertEquals("Tag note", readBack.comment)
                assertEquals("album", readBack.albumType)
                assertEquals("Demo Label", readBack.label)
                assertEquals("2025 Demo Label", readBack.copyright)
                assertEquals("USDM12500002", readBack.isrc)
                assertEquals("012345678905", readBack.upc)
                assertEquals("https://example.com/track/trk-42", readBack.externalUrl)
                assertEquals("trk-42", readBack.providerId)
                assertEquals("Line one\nLine two", readBack.lyrics)
                assertTrue(readBack.sampleRateHz > 0)
                assertTrue(readBack.channels > 0)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
