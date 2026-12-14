package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import com.music.bitchord.data.innertube.StreamResolver
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Reads a remote file in bounded windows rather than as one open-ended request. */
internal class DesktopRangeStream(
    private val url: String,
    private val headers: Map<String, String> = emptyMap(),
    private val windowBytes: Int = DEFAULT_WINDOW,
    private val onHttpRefusal: (Int) -> Unit = { status -> StreamResolver.onPlaybackRefused(url, status) },
    private val prefetchNextWindow: Boolean = false,
    private val httpClient: OkHttpClient = Http.client,
    private val cacheSlot: DesktopStreamPreCacheStore.PlaybackSlot? = null,
) : AutoCloseable {

    private data class FetchedWindow(
        val windowStart: Long,
        val body: ByteArray,
        val totalLength: Long,
    )

    /** Total length in bytes, or -1 until the first response has stated one. */
    var length: Long = -1L
        private set

    /** True once a required range read fails due to HTTP refusal or network error rather than EOF. */
    @Volatile
    var failed: Boolean = false
        private set

    private var position = 0L
    private var window = ByteArray(0)

    /** Where [window] starts in the file; -1 when nothing is held. */
    private var windowStart = -1L

    private val prefetchLock = Any()

    @Volatile
    private var closed = false
    private var generation = 0L
    private var prefetchInFlightStart = -1L
    private var prefetched: FetchedWindow? = null

    /** Where the next read will come from. */
    fun position(): Long = position

    fun seek(offset: Long) {
        val next = offset.coerceAtLeast(0)
        position = next
        if (!holds(next)) {
            synchronized(prefetchLock) {
                val cached = prefetched
                if (cached == null || next < cached.windowStart || next >= cached.windowStart + cached.body.size) {
                    generation++
                    prefetched = null
                    prefetchInFlightStart = -1L
                }
            }
        }
    }

    /**
     * Fills up to [count] bytes at the current position, returning how many — or -1 at the end of
     * the file.
     */
    fun read(into: ByteArray, count: Int): Int {
        if (count <= 0) return 0
        if (length >= 0 && position >= length) return -1
        if (!holds(position) && !fetchWindowFor(position)) return -1
        val offset = (position - windowStart).toInt()
        val available = window.size - offset
        if (available <= 0) return -1
        val taken = minOf(count, available)
        System.arraycopy(window, offset, into, 0, taken)
        position += taken
        if (prefetchNextWindow && !closed) {
            maybePrefetchNextWindow()
        }
        return taken
    }

    override fun close() {
        closed = true
        synchronized(prefetchLock) {
            generation++
            prefetched = null
            prefetchInFlightStart = -1L
        }
    }

    private fun holds(at: Long): Boolean =
        windowStart >= 0 && at >= windowStart && at < windowStart + window.size

    private fun maybePrefetchNextWindow() {
        val wStart = windowStart
        val wLen = window.size
        if (wStart < 0L || wLen <= 0) return
        if (position - wStart < wLen / 2) return
        val nextStart = wStart + wLen
        if (length >= 0L && nextStart >= length) return
        val slot = cacheSlot
        if (slot != null &&
            slot.windowBytes == windowBytes &&
            nextStart % windowBytes == 0L &&
            slot.hasWindow((nextStart / windowBytes).toInt())
        ) {
            return
        }
        val activeGen = synchronized(prefetchLock) {
            val cached = prefetched
            if (cached != null && nextStart >= cached.windowStart && nextStart < cached.windowStart + cached.body.size) {
                return
            }
            if (prefetchInFlightStart >= 0L) return
            prefetchInFlightStart = nextStart
            generation
        }
        prefetchExecutor.execute {
            try {
                if (closed) return@execute
                val stale = synchronized(prefetchLock) { generation != activeGen }
                if (stale) return@execute
                val fetched = fetchRange(nextStart, reportRefusal = false) ?: return@execute
                if (closed || fetched.body.isEmpty()) return@execute
                cacheWindow(fetched, nextStart)
                synchronized(prefetchLock) {
                    if (!closed && generation == activeGen && prefetchInFlightStart == nextStart) {
                        prefetched = fetched
                    }
                }
            } finally {
                synchronized(prefetchLock) {
                    if (prefetchInFlightStart == nextStart) {
                        prefetchInFlightStart = -1L
                    }
                }
            }
        }
    }

    /** Fetches the window containing [at], reusing a prefetched or disk-cached window when ready. */
    private fun fetchWindowFor(at: Long): Boolean {
        val hit = synchronized(prefetchLock) {
            val cached = prefetched
            if (cached != null && at >= cached.windowStart && at < cached.windowStart + cached.body.size) {
                prefetched = null
                cached
            } else {
                null
            }
        }
        if (hit != null) {
            windowStart = hit.windowStart
            window = hit.body
            if (hit.totalLength >= 0L) length = hit.totalLength
            if (length < 0L) length = windowStart + hit.body.size
            return hit.body.isNotEmpty()
        }

        val start = at - (at % windowBytes)
        val slot = cacheSlot
        if (slot != null && slot.windowBytes == windowBytes) {
            val index = (start / windowBytes).toInt()
            val diskBody = slot.readWindow(index)
            if (diskBody != null && diskBody.isNotEmpty()) {
                windowStart = start
                window = diskBody
                val slotTotal = slot.totalLength
                if (slotTotal >= 0L) length = slotTotal
                if (length < 0L) length = windowStart + diskBody.size
                return true
            }
        }

        val fetched = fetchRange(start, reportRefusal = true) ?: return false
        cacheWindow(fetched, start)
        windowStart = fetched.windowStart
        window = fetched.body
        if (fetched.totalLength >= 0L) length = fetched.totalLength
        if (length < 0L) length = windowStart + fetched.body.size
        return fetched.body.isNotEmpty()
    }

    private fun cacheWindow(fetched: FetchedWindow, expectedStart: Long) {
        val slot = cacheSlot ?: return
        if (fetched.body.isEmpty() || slot.windowBytes != windowBytes) return
        if (fetched.windowStart == expectedStart &&
            expectedStart % windowBytes == 0L &&
            fetched.body.size <= windowBytes
        ) {
            val index = (expectedStart / windowBytes).toInt()
            slot.writeWindow(index, fetched.body, fetched.totalLength)
        } else if (fetched.windowStart == 0L &&
            fetched.totalLength == fetched.body.size.toLong() &&
            fetched.body.size > windowBytes
        ) {
            var offset = 0
            var index = 0
            while (offset < fetched.body.size) {
                val end = minOf(offset + windowBytes, fetched.body.size)
                slot.writeWindow(index, fetched.body.copyOfRange(offset, end), fetched.totalLength)
                offset = end
                index++
            }
        }
    }

    private fun fetchRange(start: Long, reportRefusal: Boolean): FetchedWindow? {
        val end = start + windowBytes - 1
        var response: okhttp3.Response? = null
        var lastError: Throwable? = null
        for (attempt in 0..1) {
            if (closed) return null
            val builder = Request.Builder()
                .url(url)
                .header("Range", "bytes=$start-$end")
                .header("Accept", "*/*")
                // Anything else would arrive compressed and the byte offsets the caller is counting in
                // would stop meaning anything.
                .header("Accept-Encoding", "identity")
            headers.forEach { (name, value) -> runCatching { builder.header(name, value) } }
            val result = runCatching { httpClient.newCall(builder.build()).execute() }
            if (result.isSuccess) {
                response = result.getOrThrow()
                break
            }
            lastError = result.exceptionOrNull()
            if (attempt == 0 && !closed) {
                // Evict stale keep-alive sockets after long idle/sleep before retrying once.
                runCatching { httpClient.connectionPool.evictAll() }
            }
        }
        val openedResponse = response ?: run {
            if (reportRefusal) {
                failed = true
                lastError?.let { err ->
                    DesktopTrackLog.log("range fetch failed at $start..$end: ${err.javaClass.simpleName}: ${err.message}")
                }
            }
            return null
        }

        return openedResponse.use { res ->
            val code = res.code
            if (code !in 200..299) {
                if (reportRefusal) {
                    failed = true
                    DesktopTrackLog.log("range fetch HTTP $code at $start..$end")
                    onHttpRefusal(code)
                }
                return@use null
            }

            val contentType = res.header("Content-Type")?.lowercase()
            if (contentType != null &&
                (contentType.startsWith("text/") || "html" in contentType || "json" in contentType)
            ) {
                if (reportRefusal) {
                    failed = true
                    DesktopTrackLog.log("range fetch returned non-media Content-Type '$contentType' at $start..$end")
                    onHttpRefusal(403)
                }
                return@use null
            }

            val body = res.body.bytes()
            if (body.isEmpty() && start == 0L) {
                if (reportRefusal) {
                    failed = true
                    DesktopTrackLog.log("range fetch returned empty body at start=0")
                }
                return@use null
            }

            // A server that honoured the range says where the bytes came from and how many there are in
            // total.
            val stated = res.header("Content-Range")
            val actualStart: Long
            val totalLen: Long
            if (stated != null) {
                actualStart = stated.substringAfter("bytes ").substringBefore('-').trim().toLongOrNull() ?: start
                totalLen = stated.substringAfterLast('/').trim().toLongOrNull() ?: -1L
            } else {
                actualStart = 0L
                totalLen = body.size.toLong()
            }
            FetchedWindow(
                windowStart = actualStart,
                body = body,
                totalLength = totalLen,
            )
        }
    }

    private companion object {
        /** Comfortably inside what Google will serve. */
        const val DEFAULT_WINDOW = 512 * 1024

        private val prefetchThreadIndex = AtomicInteger(1)
        val prefetchExecutor: ExecutorService = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "bitchord-range-prefetch-${prefetchThreadIndex.getAndIncrement()}").apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY - 1
            }
        }
    }
}
