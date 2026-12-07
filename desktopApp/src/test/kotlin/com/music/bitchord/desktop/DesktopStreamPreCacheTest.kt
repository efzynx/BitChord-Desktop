package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger

class DesktopStreamPreCacheTest {

    @Test
    fun `chunked Range download caches full audio and preserves lossless metadata`() = runBlocking {
        val payload = ByteArray(180 * 1024) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
        val rangeRequests = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/media/track1") { exchange ->
            val range = exchange.requestHeaders.getFirst("Range")
            val match = Regex("""bytes=(\d+)-(\d+)""").find(range.orEmpty())
            if (match == null) {
                exchange.sendResponseHeaders(416, -1)
                exchange.close()
                return@createContext
            }
            rangeRequests.incrementAndGet()
            val start = match.groupValues[1].toInt()
            val end = minOf(match.groupValues[2].toInt(), payload.lastIndex)
            if (start >= payload.size) {
                exchange.sendResponseHeaders(416, -1)
                exchange.close()
                return@createContext
            }
            val slice = payload.copyOfRange(start, end + 1)
            exchange.responseHeaders.add("Content-Range", "bytes $start-$end/${payload.size}")
            exchange.responseHeaders.add("Content-Type", "audio/flac")
            exchange.sendResponseHeaders(206, slice.size.toLong())
            exchange.responseBody.use { it.write(slice) }
        }
        server.start()

        val tempDir = Files.createTempDirectory("bitchord-precache-test")
        try {
            val store = DesktopStreamPreCacheStore(
                cacheDir = tempDir,
                maxBytes = 2L * 1024L * 1024L,
                windowBytes = 64 * 1024,
                httpClient = OkHttpClient(),
            )
            val song = Song(
                videoId = "yt-abc-123",
                title = "Demo Track",
                artist = "Demo Artist",
                thumbnailUrl = null,
                fromAutoplay = false,
            )
            val remote = DesktopStream(
                url = "http://127.0.0.1:${server.address.port}/media/track1",
                format = DesktopStreamFormat(
                    codec = "flac",
                    kbps = 960,
                    sampleRateHz = 44_100,
                    bitDepth = 16,
                    channels = 2,
                    container = "FLAC",
                ),
                sourceId = DesktopSeededAddon.SEEDED_ID,
            )

            val cached = store.downloadIntoCache(song, DesktopAudioQuality.LOSSLESS, remote)
            assertNotNull(cached)
            assertTrue("Expected multiple 64 KiB Range requests", rangeRequests.get() >= 3)
            assertEquals("flac", cached!!.format.codec)
            assertEquals(960, cached.format.kbps)
            assertEquals(DesktopSeededAddon.SEEDED_ID, cached.sourceId)
            assertFalse(cached.windowedReads)
            assertArrayEquals(payload, Files.readAllBytes(Path.of(cached.url)))

            // Lookup hits cache with metadata intact and rejects strict LOSSLESS mismatch if lossy.
            val hit = store.cachedStreamFor(song, DesktopAudioQuality.LOSSLESS)
            assertNotNull(hit)
            assertEquals("flac", hit!!.format.codec)
            assertNull(store.cachedStreamFor(song, DesktopAudioQuality.HIGH))
        } finally {
            server.stop(0)
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `rejects lossy stream under strict LOSSLESS and enforces LRU eviction cap`() = runBlocking {
        val payload = ByteArray(120 * 1024) { it.toByte() }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/media/") { exchange ->
            exchange.responseHeaders.add("Content-Type", "audio/flac")
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }
        server.start()

        val tempDir = Files.createTempDirectory("bitchord-precache-lru")
        try {
            // Cap slightly below 2 * 120 KiB so caching a second entry evicts the first.
            val store = DesktopStreamPreCacheStore(
                cacheDir = tempDir,
                maxBytes = 180L * 1024L,
                windowBytes = 64 * 1024,
                httpClient = OkHttpClient(),
            )
            val baseUrl = "http://127.0.0.1:${server.address.port}/media"
            val songA = Song(videoId = "song-a", title = "A", artist = "Artist", thumbnailUrl = null, fromAutoplay = false)
            val songB = Song(videoId = "song-b", title = "B", artist = "Artist", thumbnailUrl = null, fromAutoplay = false)

            // Lossy stream must be rejected under strict LOSSLESS.
            val rejected = store.downloadIntoCache(
                songA,
                DesktopAudioQuality.LOSSLESS,
                DesktopStream(
                    url = "$baseUrl/a",
                    format = DesktopStreamFormat(codec = "aac", kbps = 256),
                    sourceId = DesktopSeededAddon.SEEDED_ID,
                ),
            )
            assertNull(rejected)

            val flacFormat = DesktopStreamFormat(codec = "flac", kbps = 900, sampleRateHz = 44_100, bitDepth = 16)
            assertNotNull(store.downloadIntoCache(songA, DesktopAudioQuality.LOSSLESS, DesktopStream("$baseUrl/a", format = flacFormat)))
            Thread.sleep(25)
            assertNotNull(store.downloadIntoCache(songB, DesktopAudioQuality.LOSSLESS, DesktopStream("$baseUrl/b", format = flacFormat)))

            assertNull("Oldest entry should be evicted by LRU cap", store.cachedStreamFor(songA, DesktopAudioQuality.LOSSLESS))
            assertNotNull("Newest entry should remain cached", store.cachedStreamFor(songB, DesktopAudioQuality.LOSSLESS))
        } finally {
            server.stop(0)
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `retries transient chunk failure and resumes from exact byte offset`() = runBlocking {
        val payload = ByteArray(150 * 1024) { idx -> ((idx * 17 + 3) and 0xFF).toByte() }
        val failedOnceAtChunk2 = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/media/flaky") { exchange ->
            val range = exchange.requestHeaders.getFirst("Range").orEmpty()
            val match = Regex("""bytes=(\d+)-(\d+)""").find(range)!!
            val start = match.groupValues[1].toInt()
            val end = minOf(match.groupValues[2].toInt(), payload.lastIndex)
            if (start == 64 * 1024 && failedOnceAtChunk2.getAndIncrement() == 0) {
                // Simulate a transient upstream stall/503 on chunk #2.
                exchange.sendResponseHeaders(503, -1)
                exchange.close()
                return@createContext
            }
            val slice = payload.copyOfRange(start, end + 1)
            exchange.responseHeaders.add("Content-Range", "bytes $start-$end/${payload.size}")
            exchange.responseHeaders.add("Content-Type", "audio/flac")
            exchange.sendResponseHeaders(206, slice.size.toLong())
            exchange.responseBody.use { it.write(slice) }
        }
        server.start()

        val tempDir = Files.createTempDirectory("bitchord-precache-retry")
        try {
            val store = DesktopStreamPreCacheStore(
                cacheDir = tempDir,
                maxBytes = 2L * 1024L * 1024L,
                windowBytes = 64 * 1024,
                httpClient = OkHttpClient(),
            )
            val song = Song(videoId = "flaky-1", title = "Flaky", artist = "Artist", thumbnailUrl = null, fromAutoplay = false)
            val remote = DesktopStream(
                url = "http://127.0.0.1:${server.address.port}/media/flaky",
                format = DesktopStreamFormat(codec = "flac", kbps = 1200, sampleRateHz = 96_000, bitDepth = 24),
                sourceId = DesktopSeededAddon.SEEDED_ID,
            )

            val cached = store.downloadIntoCache(song, DesktopAudioQuality.LOSSLESS, remote)
            assertNotNull("Pre-cache should recover after transient 503", cached)
            assertEquals(2, failedOnceAtChunk2.get())
            assertArrayEquals(payload, Files.readAllBytes(Path.of(cached!!.url)))
        } finally {
            server.stop(0)
            tempDir.toFile().deleteRecursively()
        }
    }
}
