package com.music.bitchord.desktop

import com.music.bitchord.data.innertube.StreamResolver
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DesktopLiveStreamTest {

    @Test
    fun `isHlsUrl identifies hls playlists and ignores progressive urls`() {
        assertTrue(DesktopHlsResolver.isHlsUrl("https://manifest.googlevideo.com/api/manifest/hls_variant/file/index.m3u8"))
        assertTrue(DesktopHlsResolver.isHlsUrl("https://manifest.googlevideo.com/api/manifest/hls_playlist/expire/123"))
        assertTrue(DesktopHlsResolver.isHlsUrl("https://rr1---sn.googlevideo.com/videoplayback?mime=application%2Fx-mpegurl&id=1"))
        assertFalse(DesktopHlsResolver.isHlsUrl("https://rr1---sn.googlevideo.com/videoplayback?mime=audio%2Fmp4&itag=140"))
    }

    @Test
    fun `parseAudioVariant prefers default EXT-X-MEDIA audio track over video streams`() {
        val masterUrl = "https://manifest.googlevideo.com/api/manifest/hls_variant/master.m3u8"
        val playlist = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud-hi",NAME="English",DEFAULT=NO,AUTOSELECT=YES,URI="audio/hi.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud-main",NAME="Main",DEFAULT=YES,AUTOSELECT=YES,URI="/api/manifest/hls_playlist/audio_main.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1920x1080,CODECS="avc1.640028,mp4a.40.2",AUDIO="aud-main"
            video/1080p.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=450000,RESOLUTION=640x360,CODECS="avc1.4d401e,mp4a.40.2",AUDIO="aud-main"
            video/360p.m3u8
        """.trimIndent()

        assertEquals(
            "https://manifest.googlevideo.com/api/manifest/hls_playlist/audio_main.m3u8",
            DesktopHlsResolver.parseAudioVariant(masterUrl, playlist),
        )
    }

    @Test
    fun `parseAudioVariant falls back to lowest bandwidth stream with audio codecs`() {
        val masterUrl = "https://cdn.example.com/live/master.m3u8"
        val playlist = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=1920x1080,CODECS="avc1.640028,mp4a.40.2"
            variants/1080p.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=128000,RESOLUTION=426x240,CODECS="avc1.42c015,mp4a.40.2"
            variants/240p.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=64000,RESOLUTION=256x144,CODECS="avc1.42c00c"
            variants/video_only.m3u8
        """.trimIndent()

        assertEquals(
            "https://cdn.example.com/live/variants/240p.m3u8",
            DesktopHlsResolver.parseAudioVariant(masterUrl, playlist),
        )
    }

    @Test
    fun `StreamResolver isLiveUrl detects live broadcast markers`() {
        assertTrue(StreamResolver.isLiveUrl("https://rr1---sn.googlevideo.com/videoplayback?live=1&itag=140"))
        assertTrue(StreamResolver.isLiveUrl("https://rr1---sn.googlevideo.com/videoplayback?source=yt_live_broadcast&itag=251"))
        assertFalse(StreamResolver.isLiveUrl("https://rr1---sn.googlevideo.com/videoplayback?source=youtube&itag=251&clen=12345"))
    }

    @Test
    fun `DesktopAudioDecoder opens HLS playlist when seg_ts contains non-ts audio`() {
        val wavSegment = wavSegmentBytes(frames = 22_050)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:1
            #EXT-X-MEDIA-SEQUENCE:1
            #EXTINF:0.500,
            http://127.0.0.1:$port/file/seg.ts
            #EXT-X-ENDLIST
        """.trimIndent().toByteArray()

        server.createContext("/index.m3u8") { ex ->
            ex.responseHeaders.add("Content-Type", "application/vnd.apple.mpegurl")
            ex.sendResponseHeaders(200, playlist.size.toLong())
            ex.responseBody.use { it.write(playlist) }
        }
        server.createContext("/file/seg.ts") { ex ->
            ex.responseHeaders.add("Content-Type", "audio/wav")
            ex.sendResponseHeaders(200, wavSegment.size.toLong())
            ex.responseBody.use { it.write(wavSegment) }
        }
        server.start()

        val decoder = DesktopAudioDecoder()
        try {
            decoder.open(
                url = "http://127.0.0.1:$port/index.m3u8",
                requested = DesktopPcmFormat(44_100, 2, 2),
                windowed = false,
                transport = DesktopAddonStream.HLS,
            ).getOrThrow()
            val firstChunk = decoder.read()
            assertNotNull(firstChunk)
            assertTrue(firstChunk.isNotEmpty())
        } finally {
            decoder.close()
            server.stop(0)
        }
    }

    private fun wavSegmentBytes(frames: Int): ByteArray {
        val pcm = ByteArray(frames * 4)
        val format = AudioFormat(44_100f, 16, 2, true, false)
        val stream = AudioInputStream(pcm.inputStream(), format, frames.toLong())
        val out = ByteArrayOutputStream()
        AudioSystem.write(stream, AudioFileFormat.Type.WAVE, out)
        return out.toByteArray()
    }
}
