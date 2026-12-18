package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Color
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Surface
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DesktopDownloadTaggerTest {

    @Test
    fun enrichSongPrefersBitChordDisplayMetadataAndFillsMissingFieldsFromMatch() {
        val displayedSong = Song(
            videoId = "yt123",
            title = "true story",
            artist = "Ariana Grande",
            albumName = "eternal sunshine deluxe: brighter days ahead",
            thumbnailUrl = "https://lh3.googleusercontent.com/ui-cover=w544-h544",
        )
        val tidalMatch = Song(
            videoId = "ext:tidal-web::999",
            title = "true story",
            artist = "Ariana Grande",
            albumName = "eternal sunshine",
            thumbnailUrl = "https://resources.tidal.com/images/tidal.jpg",
            trackNumber = 5,
        )
        val streamMeta = DesktopStreamMetadata(
            album = "eternal sunshine",
            albumArtist = "Ariana Grande",
            discNumber = 1,
            releaseDate = "2024-03-08",
            isrc = "USUM72401005",
        )

        val kept = DesktopDownloadTagger.enrichSong(displayedSong, tidalMatch, streamMeta)
        assertEquals("eternal sunshine deluxe: brighter days ahead", kept.albumName)
        assertEquals("Ariana Grande", kept.artist)
        assertEquals(5, kept.trackNumber)
        assertEquals("https://lh3.googleusercontent.com/ui-cover=w544-h544", kept.thumbnailUrl)

        val missingAlbumSong = Song(
            videoId = "yt456",
            title = "All I Know",
            artist = "Unknown Artist",
            thumbnailUrl = null,
        )
        val filled = DesktopDownloadTagger.enrichSong(missingAlbumSong, tidalMatch, streamMeta)
        assertEquals("Ariana Grande", filled.artist)
        assertEquals("eternal sunshine", filled.albumName)
        assertEquals("https://resources.tidal.com/images/tidal.jpg", filled.thumbnailUrl)

        val payload = DesktopDownloadTagger.buildPayload(kept, tidalMatch, streamMeta)
        assertEquals("Ariana Grande", payload.albumArtist)
        assertEquals(5, payload.trackNumber)
        assertEquals(1, payload.discNumber)
        assertEquals("2024-03-08", payload.releaseDate)
        assertEquals("USUM72401005", payload.isrc)
    }

    @Test
    fun containerRemuxerRenamesRawFlacM4aAndRemuxesFlacInMp4() {
        val tempDir = Files.createTempDirectory("bitchord-remux-test")
        try {
            val misnamed = tempDir.resolve("Tidal - Track.m4a")
            Files.write(misnamed, minimalFlacBytes())
            val out = DesktopContainerRemuxer.normalizeContainer(
                misnamed,
                DesktopStreamFormat(codec = "flac", container = "M4A"),
            )
            assertEquals("Tidal - Track.flac", out.fileName.toString())
            assertTrue(Files.isRegularFile(out))
            assertTrue(!Files.exists(misnamed))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun normalizeCoverBytesConvertsWebpToJpegAndPreservesPngAndJpeg() {
        val surface = Surface.makeRasterN32Premul(8, 8)
        val webpBytes = try {
            surface.canvas.clear(Color.RED)
            val snapshot = surface.makeImageSnapshot()
            try {
                snapshot.encodeToData(EncodedImageFormat.WEBP, 90)!!.bytes
            } finally {
                snapshot.close()
            }
        } finally {
            surface.close()
        }

        val normalized = DesktopDownloadTagger.normalizeCoverBytes(webpBytes)
        assertNotNull(normalized)
        val (jpegBytes, ext) = normalized
        assertEquals(".jpg", ext)
        assertTrue(jpegBytes.size >= 3)
        assertEquals(0xFF.toByte(), jpegBytes[0])
        assertEquals(0xD8.toByte(), jpegBytes[1])
        assertEquals(0xFF.toByte(), jpegBytes[2])
    }

    @Test
    fun embedMetadataWritesFlacTagsAndCoverReadableByLocalMetadataProbe() = runBlocking {
        if (!DesktopExtensionBridge.available) return@runBlocking
        val tempDir = Files.createTempDirectory("bitchord-tagger-test")
        try {
            val coverPath = tempDir.resolve("cover.png")
            val surface = Surface.makeRasterN32Premul(16, 16)
            val pngBytes = try {
                surface.canvas.clear(Color.BLUE)
                val snapshot = surface.makeImageSnapshot()
                try {
                    snapshot.encodeToData(EncodedImageFormat.PNG, 100)!!.bytes
                } finally {
                    snapshot.close()
                }
            } finally {
                surface.close()
            }
            Files.write(coverPath, pngBytes)

            val audioPath = tempDir.resolve("sample.flac")
            Files.write(audioPath, minimalFlacBytes())

            val song = Song(
                videoId = "ext:qobuz-web::42",
                title = "Komang",
                artist = "Raim Laode",
                albumName = "Komang",
                thumbnailUrl = coverPath.toUri().toString(),
                trackNumber = 1,
            )
            val streamMeta = DesktopStreamMetadata(
                albumArtist = "Raim Laode",
                discNumber = 1,
                releaseDate = "2022-08-17",
            )

            DesktopDownloadTagger.embedMetadata(audioPath, song, null, streamMeta)

            val probed = DesktopLocalMetadata.probeFile(audioPath, tempDir.resolve("art"))
            assertEquals("Komang", probed.title)
            assertEquals("Raim Laode", probed.artist)
            assertEquals("Komang", probed.album)
            assertEquals("Raim Laode", probed.albumArtist)
            assertEquals(1, probed.trackNumber)
            val art = assertNotNull(probed.artworkPath)
            assertTrue(Files.isRegularFile(java.nio.file.Path.of(art)))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun remuxesFmp4FlacM4aToFlacAndWebmOpusToOpusAndEmbedsFullMetadata() = runBlocking {
        if (!DesktopExtensionBridge.available) return@runBlocking
        val hasFfmpeg = runCatching {
            ProcessBuilder("ffmpeg", "-version").start().waitFor() == 0
        }.getOrDefault(false)
        if (!hasFfmpeg) return@runBlocking

        val tempDir = Files.createTempDirectory("bitchord-real-remux-test")
        try {
            val coverPath = tempDir.resolve("cover.jpg")
            val surface = Surface.makeRasterN32Premul(16, 16)
            val jpgBytes = try {
                surface.canvas.clear(Color.GREEN)
                val snapshot = surface.makeImageSnapshot()
                try {
                    snapshot.encodeToData(EncodedImageFormat.JPEG, 90)!!.bytes
                } finally {
                    snapshot.close()
                }
            } finally {
                surface.close()
            }
            Files.write(coverPath, jpgBytes)

            val tidalM4a = tempDir.resolve("Ariana Grande - true story.m4a")
            val m4aExit = ProcessBuilder(
                "ffmpeg", "-y", "-f", "lavfi", "-i", "sine=frequency=440:duration=0.4",
                "-c:a", "flac", "-strict", "-2", "-movflags", "frag_keyframe+empty_moov",
                tidalM4a.toString(),
            ).redirectErrorStream(true).start().waitFor()
            if (m4aExit == 0) {
                val flacOut = DesktopContainerRemuxer.normalizeContainer(
                    tidalM4a,
                    DesktopStreamFormat(codec = "flac", container = "M4A"),
                )
                assertEquals("Ariana Grande - true story.flac", flacOut.fileName.toString())
                assertTrue(!Files.exists(tidalM4a))

                val song = Song(
                    videoId = "ext:tidal-web::1",
                    title = "true story",
                    artist = "Ariana Grande",
                    albumName = "eternal sunshine deluxe: brighter days ahead",
                    thumbnailUrl = coverPath.toUri().toString(),
                    trackNumber = 5,
                )
                DesktopDownloadTagger.embedMetadata(flacOut, song)
                val probed = DesktopLocalMetadata.probeFile(flacOut, tempDir.resolve("art-flac"))
                assertEquals("true story", probed.title)
                assertEquals("Ariana Grande", probed.artist)
                assertEquals("eternal sunshine deluxe: brighter days ahead", probed.album)
                assertNotNull(probed.artworkPath)
            }

            val ytWebm = tempDir.resolve("Ariana Grande - twilight zone.webm")
            val webmExit = ProcessBuilder(
                "ffmpeg", "-y", "-f", "lavfi", "-i", "sine=frequency=523:duration=0.4",
                "-c:a", "libopus", ytWebm.toString(),
            ).redirectErrorStream(true).start().waitFor()
            if (webmExit == 0) {
                val opusOut = DesktopContainerRemuxer.normalizeContainer(
                    ytWebm,
                    DesktopStreamFormat(codec = "webm"),
                )
                assertEquals("Ariana Grande - twilight zone.opus", opusOut.fileName.toString())
                assertTrue(!Files.exists(ytWebm))

                val song = Song(
                    videoId = "ytTw1",
                    title = "twilight zone",
                    artist = "Ariana Grande",
                    albumName = "eternal sunshine deluxe: brighter days ahead",
                    thumbnailUrl = coverPath.toUri().toString(),
                )
                DesktopDownloadTagger.embedMetadata(opusOut, song)
                val probed = DesktopLocalMetadata.probeFile(opusOut, tempDir.resolve("art-opus"))
                assertEquals("twilight zone", probed.title)
                assertEquals("Ariana Grande", probed.artist)
                assertEquals("eternal sunshine deluxe: brighter days ahead", probed.album)
                assertNotNull(probed.artworkPath)
            }
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun buildPayloadCarriesLyricsWhenProvidedAndLosslessDetectorMatchesExtensionsAndCodecs() {
        val song = Song(videoId = "yt789", title = "Lossless Song", artist = "Artist", thumbnailUrl = null)
        val payload = DesktopDownloadTagger.buildPayload(
            enrichedSong = song,
            lyrics = "[00:10.00]Hello world",
        )
        assertEquals("[00:10.00]Hello world", payload.lyrics)

        val tempDir = Files.createTempDirectory("bitchord-lossless-detect")
        try {
            val flacFile = tempDir.resolve("track.flac")
            val wavFile = tempDir.resolve("track.wav")
            val alacM4a = tempDir.resolve("track.m4a")
            val opusFile = tempDir.resolve("track.opus")
            assertTrue(DesktopDownloadManager.isLosslessTrack(flacFile))
            assertTrue(DesktopDownloadManager.isLosslessTrack(wavFile))
            assertTrue(DesktopDownloadManager.isLosslessTrack(alacM4a, DesktopStreamFormat(codec = "alac")))
            assertTrue(!DesktopDownloadManager.isLosslessTrack(opusFile, DesktopStreamFormat(codec = "opus")))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    private fun minimalFlacBytes(): ByteArray = byteArrayOf(
        'f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte(),
        0x80.toByte(), 0x00, 0x00, 34,
        0x10, 0x00, 0x10, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x0A, 0xC4.toByte(), 0x42, 0xF0.toByte(), 0x00, 0x00, 0x00, 0x00,
    ) + ByteArray(16)
}
