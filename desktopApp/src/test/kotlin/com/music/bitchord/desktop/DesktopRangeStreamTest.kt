package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The reader exists because Google's media servers will not hand over a whole file, so the server
 * here behaves the way theirs does.
 */
class DesktopRangeStreamTest {

    private val body = ByteArray(300_000) { (it % 251).toByte() }

    /** The largest span this server will serve at once, as googlevideo has one. */
    private val allowance = 64 * 1024

    private fun serve(
        block: (url: String, requested: MutableList<String>) -> Unit,
    ) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val requested = mutableListOf<String>()
        server.createContext("/media") { exchange ->
            val range = exchange.requestHeaders.getFirst("Range")
            requested += range ?: "(none)"
            val match = Regex("bytes=(\\d+)-(\\d+)").find(range.orEmpty())
            if (match == null) {
                // No range at all: the whole file, which is what is refused.
                exchange.sendResponseHeaders(403, -1)
                exchange.close()
                return@createContext
            }
            val from = match.groupValues[1].toInt()
            val to = minOf(match.groupValues[2].toInt(), body.size - 1)
            if (to - from + 1 > allowance || from >= body.size) {
                exchange.sendResponseHeaders(403, -1)
                exchange.close()
                return@createContext
            }
            val slice = body.copyOfRange(from, to + 1)
            exchange.responseHeaders.add("Content-Range", "bytes $from-$to/${body.size}")
            exchange.sendResponseHeaders(206, slice.size.toLong())
            exchange.responseBody.use { it.write(slice) }
        }
        server.start()
        try {
            block("http://127.0.0.1:${server.address.port}/media", requested)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `reads a whole file a window at a time`() = serve { url, requested ->
        val stream = DesktopRangeStream(url, windowBytes = 32 * 1024)
        val collected = ArrayList<Byte>(body.size)
        val buffer = ByteArray(8192)
        while (true) {
            val taken = stream.read(buffer, buffer.size)
            if (taken <= 0) break
            repeat(taken) { collected += buffer[it] }
        }
        assertContentEquals(body, collected.toByteArray())
        assertEquals(body.size.toLong(), stream.length)
        // Every request was bounded: this server, like Google's, refuses anything else, and a
        // reader that asked for the file in one go would have collected nothing at all.
        assertTrue(requested.all { it.startsWith("bytes=") })
    }

    @Test
    fun `a seek forward fetches the window it lands in`() = serve { url, requested ->
        val stream = DesktopRangeStream(url, windowBytes = 32 * 1024)
        val buffer = ByteArray(16)
        stream.read(buffer, buffer.size)
        requested.clear()

        stream.seek(200_000)
        val taken = stream.read(buffer, buffer.size)
        assertEquals(16, taken)
        assertContentEquals(body.copyOfRange(200_000, 200_016), buffer)
        // One request, for the window containing the target rather than for everything between here
        // and there.
        assertEquals(1, requested.size)
    }

    @Test
    fun `a read inside the window already held costs no request`() = serve { url, requested ->
        val stream = DesktopRangeStream(url, windowBytes = 32 * 1024)
        val buffer = ByteArray(1024)
        stream.read(buffer, buffer.size)
        val after = requested.size
        repeat(8) { stream.read(buffer, buffer.size) }
        assertEquals(after, requested.size)
    }

    @Test
    fun `the end of the file is the end of the stream`() = serve { url, _ ->
        val stream = DesktopRangeStream(url, windowBytes = 32 * 1024)
        stream.seek(body.size.toLong())
        assertEquals(-1, stream.read(ByteArray(16), 16))
    }

    @Test
    fun `a server that ignores ranges is still read`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val whole = ByteArray(4_096) { (it % 97).toByte() }
        server.createContext("/media") { exchange ->
            // No Content-Range, the whole body: an ordinary source that does not do partial
            // responses.
            exchange.sendResponseHeaders(200, whole.size.toLong())
            exchange.responseBody.use { it.write(whole) }
        }
        server.start()
        val seen = AtomicReference<ByteArray>()
        try {
            val stream = DesktopRangeStream("http://127.0.0.1:${server.address.port}/media")
            val buffer = ByteArray(whole.size)
            val taken = stream.read(buffer, buffer.size)
            seen.set(buffer.copyOf(taken))
        } finally {
            server.stop(0)
        }
        assertContentEquals(whole, seen.get())
    }

    @Test
    fun `async prefetch reads full media accurately across multiple windows`() = serve { url, requested ->
        val stream = DesktopRangeStream(url, windowBytes = 32 * 1024, prefetchNextWindow = true)
        val collected = ArrayList<Byte>(body.size)
        val buffer = ByteArray(16 * 1024)
        stream.use {
            while (true) {
                val taken = it.read(buffer, buffer.size)
                if (taken <= 0) break
                repeat(taken) { idx -> collected += buffer[idx] }
            }
        }
        assertContentEquals(body, collected.toByteArray())
        assertTrue(requested.size >= 10, "expected full ranged fetch sequence, got ${requested.size}")
    }

    @Test
    fun `rejects non-media HTML responses even on HTTP 200 and reports refusal`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/media") { exchange ->
            val html = "<html><body>consent</body></html>".toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(200, html.size.toLong())
            exchange.responseBody.use { it.write(html) }
        }
        server.start()
        val refusedCodes = mutableListOf<Int>()
        try {
            val stream = DesktopRangeStream(
                url = "http://127.0.0.1:${server.address.port}/media",
                onHttpRefusal = { refusedCodes += it },
            )
            assertEquals(-1, stream.read(ByteArray(64), 64))
            assertTrue(stream.failed)
        } finally {
            server.stop(0)
        }
        assertEquals(listOf(403), refusedCodes)
    }

    @Test
    fun `marks normal EOF without setting failed flag`() = serve { url, _ ->
        val stream = DesktopRangeStream(url, windowBytes = 64 * 1024)
        stream.seek(body.size.toLong())
        assertEquals(-1, stream.read(ByteArray(16), 16))
        assertTrue(!stream.failed)
    }

    @Test
    fun `seeking back more than one window reads from playback cache slot without HTTP requests`() = serve { url, requested ->
        val tempDir = Files.createTempDirectory("bitchord-range-slot-seek")
        try {
            val store = DesktopStreamPreCacheStore(cacheDir = tempDir, maxBytes = 4L * 1024L * 1024L)
            val slot = store.openForPlayback(
                videoId = "seek-track",
                quality = DesktopAudioQuality.LOSSLESS,
                windowBytes = 32 * 1024,
            )
            assertNotNull(slot)
            val stream = DesktopRangeStream(
                url = url,
                windowBytes = 32 * 1024,
                prefetchNextWindow = true,
                cacheSlot = slot,
            )
            stream.use {
                val buf = ByteArray(16 * 1024)
                var totalRead = 0
                while (totalRead < 110_000) {
                    val n = it.read(buf, buf.size)
                    assertTrue(n > 0)
                    totalRead += n
                }
                // Let any in-flight next-window prefetch settle before counting backward-seek requests.
                Thread.sleep(100)
                val requestsBeforeSeek = requested.size

                // Seek back more than two full 32 KiB windows and re-read 96 KiB from disk cache.
                it.seek(0L)
                val reRead = ByteArray(96 * 1024)
                var filled = 0
                while (filled < reRead.size) {
                    val chunk = ByteArray(minOf(16 * 1024, reRead.size - filled))
                    val n = it.read(chunk, chunk.size)
                    assertTrue(n > 0)
                    System.arraycopy(chunk, 0, reRead, filled, n)
                    filled += n
                }
                assertContentEquals(body.copyOfRange(0, reRead.size), reRead)
                assertEquals(
                    requestsBeforeSeek,
                    requested.size,
                    "Expected zero new HTTP range requests when seeking back across cached windows",
                )
            }
            slot.close()
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `completing playback finalizes cache entry and persists across store restart`() = serve { url, _ ->
        val tempDir = Files.createTempDirectory("bitchord-range-slot-persist")
        try {
            val song = Song(
                videoId = "persist-track",
                title = "Hi-Res Demo",
                artist = "Artist",
                thumbnailUrl = null,
                fromAutoplay = false,
            )
            val meta = DesktopStreamPreCacheStore.EntryMeta(
                codec = "flac",
                kbps = 2400,
                sampleRateHz = 96_000,
                bitDepth = 24,
                channels = 2,
                container = "FLAC",
                sourceId = DesktopSeededAddon.SEEDED_ID,
                createdAtMs = System.currentTimeMillis(),
            )
            val store = DesktopStreamPreCacheStore(cacheDir = tempDir, maxBytes = 4L * 1024L * 1024L)
            val slot = store.openForPlayback(
                videoId = song.videoId,
                quality = DesktopAudioQuality.LOSSLESS,
                windowBytes = 32 * 1024,
                meta = meta,
            )
            assertNotNull(slot)
            DesktopRangeStream(
                url = url,
                windowBytes = 32 * 1024,
                prefetchNextWindow = true,
                cacheSlot = slot,
            ).use { stream ->
                val collected = ArrayList<Byte>(body.size)
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = stream.read(buf, buf.size)
                    if (n <= 0) break
                    repeat(n) { idx -> collected += buf[idx] }
                }
                assertContentEquals(body, collected.toByteArray())
            }
            slot.close()

            val sameSessionHit = store.cachedStreamFor(song, DesktopAudioQuality.LOSSLESS)
            assertNotNull(sameSessionHit)
            assertContentEquals(body, Files.readAllBytes(Path.of(sameSessionHit.url)))
            assertEquals("flac", sameSessionHit.format.codec)
            assertEquals(96_000, sameSessionHit.format.sampleRateHz)

            // Simulate app shutdown and restart on the same cache directory.
            store.shutdown()
            val reopened = DesktopStreamPreCacheStore(cacheDir = tempDir, maxBytes = 4L * 1024L * 1024L)
            val persistedHit = reopened.cachedStreamFor(song, DesktopAudioQuality.LOSSLESS)
            assertNotNull(persistedHit)
            assertContentEquals(body, Files.readAllBytes(Path.of(persistedHit.url)))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `cache disk failure degrades gracefully to direct HTTP streaming`() = serve { url, _ ->
        val tempDir = Files.createTempDirectory("bitchord-range-slot-fallback")
        try {
            val store = DesktopStreamPreCacheStore(cacheDir = tempDir, maxBytes = 4L * 1024L * 1024L)
            val slot = store.openForPlayback(
                videoId = "disk-fail-track",
                quality = DesktopAudioQuality.AUTO,
                windowBytes = 32 * 1024,
            )
            assertNotNull(slot)
            DesktopRangeStream(
                url = url,
                windowBytes = 32 * 1024,
                prefetchNextWindow = false,
                cacheSlot = slot,
            ).use { stream ->
                val first = ByteArray(4096)
                assertEquals(first.size, stream.read(first, first.size))

                // Simulate external eviction / unwritable cache path mid-playback.
                Files.deleteIfExists(slot.path)
                Files.createDirectory(slot.path)

                // Seek back to 0 and read the entire file; playback must succeed cleanly via HTTP.
                stream.seek(0L)
                val collected = ArrayList<Byte>(body.size)
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = stream.read(buf, buf.size)
                    if (n <= 0) break
                    repeat(n) { idx -> collected += buf[idx] }
                }
                assertContentEquals(body, collected.toByteArray())
                assertTrue(!stream.failed)
            }
            slot.close()
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }
}
