package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Bounded ephemeral disk cache for pre-fetching the upcoming track's audio stream.
 *
 * Uses chunked HTTP Range windows (512 KiB) so it works cleanly with proxy relays even when
 * whole-file requests are disallowed, keeps at most one prefetch active at a time (staying well
 * inside Monochrome's per-IP concurrency limit), and preserves stream format & source metadata
 * so Hi-Res / Lossless badges stay accurate when playback opens the cached file.
 */
internal class DesktopStreamPreCacheStore(
    private val cacheDir: Path,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val maxEntryBytes: Long = DEFAULT_MAX_ENTRY_BYTES,
    private val windowBytes: Int = DEFAULT_WINDOW_BYTES,
    private val httpClient: OkHttpClient = Http.client,
) {

    @Serializable
    internal data class EntryMeta(
        val codec: String? = null,
        val kbps: Int? = null,
        val sampleRateHz: Int? = null,
        val bitDepth: Int? = null,
        val channels: Int? = null,
        val container: String? = null,
        val sourceId: String? = null,
        val createdAtMs: Long = 0L,
    ) {
        fun toStreamFormat(): DesktopStreamFormat = DesktopStreamFormat(
            codec = codec,
            kbps = kbps,
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
            channels = channels,
            container = container,
        )

        companion object {
            fun from(stream: DesktopStream): EntryMeta = EntryMeta(
                codec = stream.format.codec,
                kbps = stream.format.kbps,
                sampleRateHz = stream.format.sampleRateHz,
                bitDepth = stream.format.bitDepth,
                channels = stream.format.channels,
                container = stream.format.container,
                sourceId = stream.sourceId,
                createdAtMs = System.currentTimeMillis(),
            )
        }
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val prefetchClient: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SEC, TimeUnit.SECONDS)
        .build()
    private val metaCache = ConcurrentHashMap<String, EntryMeta>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJob = AtomicReference<Job?>(null)
    private val activeKey = AtomicReference<String?>(null)

    init {
        runCatching {
            Files.createDirectories(cacheDir)
            cleanPartFiles()
            evictIfNeeded()
        }
    }

    internal fun cacheKey(videoId: String, quality: DesktopAudioQuality): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$videoId|${quality.name}".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    private fun audioFile(key: String): Path = cacheDir.resolve("$key.audio")
    private fun metaFile(key: String): Path = cacheDir.resolve("$key.json")
    private fun partFile(key: String): Path = cacheDir.resolve("$key.part")

    /** Returns a local playable [DesktopStream] when [song] is already cached for [quality]. */
    fun cachedStreamFor(song: Song, quality: DesktopAudioQuality): DesktopStream? {
        val key = cacheKey(song.videoId, quality)
        val file = audioFile(key)
        if (!Files.isRegularFile(file)) return null
        val size = runCatching { Files.size(file) }.getOrDefault(0L)
        if (size <= 0L) {
            deleteEntry(key)
            return null
        }
        val meta = readMeta(key)
        if (meta != null && quality.isStrict && !quality.satisfiesFormat(meta.toStreamFormat())) {
            return null
        }
        runCatching {
            Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis()))
        }
        return DesktopStream(
            url = file.toAbsolutePath().toString(),
            format = meta?.toStreamFormat() ?: DesktopStreamFormat(),
            sourceId = meta?.sourceId,
            windowedReads = false,
        )
    }

    fun isCached(song: Song, quality: DesktopAudioQuality): Boolean =
        cachedStreamFor(song, quality) != null

    /** Cancels any in-flight prefetch so bandwidth goes straight to an immediate playback request. */
    fun cancelActive() {
        activeKey.set(null)
        activeJob.getAndSet(null)?.cancel()
    }

    /**
     * Schedules a single background prefetch for [song] at [quality].
     * Any previous prefetch for a different song is cancelled first (strict concurrency = 1).
     */
    fun schedulePrefetch(
        song: Song,
        quality: DesktopAudioQuality,
        resolver: suspend () -> DesktopStream?,
        onReady: (DesktopStream) -> Unit = {},
    ) {
        val key = cacheKey(song.videoId, quality)
        cachedStreamFor(song, quality)?.let { existing ->
            onReady(existing)
            return
        }
        if (activeKey.get() == key && activeJob.get()?.isActive == true) {
            return
        }
        cancelActive()
        activeKey.set(key)
        val job = scope.launch {
            try {
                val resolved = resolver() ?: return@launch
                ensureActive()
                if (!resolved.url.startsWith("http://", ignoreCase = true) &&
                    !resolved.url.startsWith("https://", ignoreCase = true)
                ) {
                    return@launch
                }
                if (resolved.transport != null) {
                    // Manifest-based DASH/HLS streams are already segmented; skip whole-file pre-cache.
                    return@launch
                }
                val cached = downloadIntoCache(song, quality, resolved) ?: return@launch
                ensureActive()
                DesktopTrackLog.log(
                    "pre-cache: ready '${song.title}' (${cached.format.summary.ifBlank { "cached" }})",
                )
                onReady(cached)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                DesktopTrackLog.log(
                    "pre-cache: skipped '${song.title}': ${failure.javaClass.simpleName}: ${failure.message}",
                )
            } finally {
                activeKey.compareAndSet(key, null)
            }
        }
        activeJob.set(job)
    }

    /** Downloads [stream] via chunked Range windows into the bounded LRU cache. */
    internal suspend fun downloadIntoCache(
        song: Song,
        quality: DesktopAudioQuality,
        stream: DesktopStream,
    ): DesktopStream? = withContext(Dispatchers.IO) {
        if (quality.isStrict && !quality.satisfiesFormat(stream.format)) return@withContext null
        Files.createDirectories(cacheDir)
        val key = cacheKey(song.videoId, quality)
        val target = audioFile(key)
        val part = partFile(key)
        if (Files.isRegularFile(target) && runCatching { Files.size(target) }.getOrDefault(0L) > 0L) {
            return@withContext cachedStreamFor(song, quality)
        }
        runCatching { Files.deleteIfExists(part) }

        var success = false
        try {
            FileOutputStream(part.toFile()).use { out ->
                var offset = 0L
                var totalLength = -1L
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    ensureActive()
                    var chunkDone = false
                    var attempt = 0
                    while (!chunkDone) {
                        ensureActive()
                        val chunkStart = offset
                        val end = if (totalLength > 0L) {
                            minOf(chunkStart + windowBytes - 1L, totalLength - 1L)
                        } else {
                            chunkStart + windowBytes - 1L
                        }
                        val req = Request.Builder()
                            .url(stream.url)
                            .header("Range", "bytes=$chunkStart-$end")
                            .header("Accept-Encoding", "identity")
                            .apply {
                                stream.headers.forEach { (k, v) ->
                                    if (!k.equals("Range", ignoreCase = true) &&
                                        !k.equals("Accept-Encoding", ignoreCase = true)
                                    ) {
                                        header(k, v)
                                    }
                                }
                            }
                            .build()

                        var retryableError: Throwable? = null
                        try {
                            prefetchClient.newCall(req).execute().use { response ->
                                val code = response.code
                                if (code == 416 && offset > 0L) {
                                    // Reached EOF cleanly.
                                    totalLength = offset
                                    chunkDone = true
                                    return@use
                                }
                                if (code in RETRYABLE_HTTP_CODES) {
                                    retryableError = IOException("HTTP $code")
                                    return@use
                                }
                                if (code != 206 && code != 200) {
                                    return@withContext null
                                }
                                val body = response.body
                                if (code == 206) {
                                    val parsedTotal = parseTotalLength(response.header("Content-Range"))
                                    if (parsedTotal > 0L) {
                                        if (parsedTotal > maxEntryBytes) return@withContext null
                                        totalLength = parsedTotal
                                    }
                                } else {
                                    // Server returned 200 OK full body instead of partial range.
                                    val contentLen = body.contentLength()
                                    if (contentLen > maxEntryBytes) return@withContext null
                                    if (offset > 0L) return@withContext null
                                    totalLength = contentLen
                                }

                                val input = body.byteStream()
                                var writtenInChunk = 0L
                                while (true) {
                                    ensureActive()
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    if (n > 0) {
                                        offset += n
                                        writtenInChunk += n
                                        if (offset > maxEntryBytes) return@withContext null
                                        out.write(buffer, 0, n)
                                    }
                                }
                                if (code == 200) {
                                    totalLength = offset
                                    chunkDone = true
                                    return@use
                                }
                                if (writtenInChunk == 0L) {
                                    totalLength = offset
                                }
                                chunkDone = true
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (io: IOException) {
                            retryableError = io
                        }

                        if (!chunkDone) {
                            attempt++
                            if (attempt >= MAX_CHUNK_ATTEMPTS) {
                                throw retryableError ?: IOException("Pre-cache chunk failed at offset $offset")
                            }
                            // Resume from the exact [offset] already written to `.part`.
                            delay(CHUNK_RETRY_BASE_MS * attempt)
                        }
                    }

                    if (totalLength >= 0L && offset >= totalLength) break
                }
                out.flush()
            }

            if (runCatching { Files.size(part) }.getOrDefault(0L) <= 0L) {
                return@withContext null
            }

            val meta = EntryMeta.from(stream)
            writeMeta(key, meta)
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            success = true
            evictIfNeeded(protectedKey = key)
            cachedStreamFor(song, quality)
        } finally {
            if (!success) {
                runCatching { Files.deleteIfExists(part) }
            }
        }
    }

    internal fun evictIfNeeded(protectedKey: String? = null) {
        if (!Files.isDirectory(cacheDir)) return
        val audioFiles = runCatching {
            Files.list(cacheDir).use { stream ->
                stream.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".audio") }
                    .toList()
            }
        }.getOrDefault(emptyList())

        var totalBytes = audioFiles.sumOf { runCatching { Files.size(it) }.getOrDefault(0L) }
        if (totalBytes <= maxBytes) return

        val ordered = audioFiles.sortedBy {
            runCatching { Files.getLastModifiedTime(it).toMillis() }.getOrDefault(0L)
        }
        for (file in ordered) {
            if (totalBytes <= maxBytes) break
            val key = file.fileName.toString().removeSuffix(".audio")
            if (key == protectedKey) continue
            val size = runCatching { Files.size(file) }.getOrDefault(0L)
            deleteEntry(key)
            totalBytes = (totalBytes - size).coerceAtLeast(0L)
        }
    }

    fun clearAll() {
        cancelActive()
        metaCache.clear()
        if (!Files.isDirectory(cacheDir)) return
        runCatching {
            Files.list(cacheDir).use { stream ->
                stream.forEach { runCatching { Files.deleteIfExists(it) } }
            }
        }
    }

    fun shutdown() {
        cancelActive()
        cleanPartFiles()
    }

    private fun cleanPartFiles() {
        if (!Files.isDirectory(cacheDir)) return
        runCatching {
            Files.list(cacheDir).use { stream ->
                stream.filter { it.fileName.toString().endsWith(".part") }
                    .forEach { runCatching { Files.deleteIfExists(it) } }
            }
        }
    }

    private fun readMeta(key: String): EntryMeta? {
        metaCache[key]?.let { return it }
        val file = metaFile(key)
        if (!Files.isRegularFile(file)) return null
        return runCatching {
            json.decodeFromString<EntryMeta>(Files.readString(file))
        }.getOrNull()?.also { metaCache[key] = it }
    }

    private fun writeMeta(key: String, meta: EntryMeta) {
        metaCache[key] = meta
        runCatching {
            Files.writeString(metaFile(key), json.encodeToString(meta))
        }
    }

    private fun deleteEntry(key: String) {
        metaCache.remove(key)
        runCatching { Files.deleteIfExists(audioFile(key)) }
        runCatching { Files.deleteIfExists(metaFile(key)) }
        runCatching { Files.deleteIfExists(partFile(key)) }
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 512L * 1024L * 1024L
        const val DEFAULT_MAX_ENTRY_BYTES = 256L * 1024L * 1024L
        const val DEFAULT_WINDOW_BYTES = 512 * 1024
        private const val CONNECT_TIMEOUT_SEC = 20L
        private const val READ_TIMEOUT_SEC = 35L
        private const val MAX_CHUNK_ATTEMPTS = 3
        private const val CHUNK_RETRY_BASE_MS = 450L
        private val RETRYABLE_HTTP_CODES = setOf(429, 502, 503, 504)

        private val CONTENT_RANGE_TOTAL = Regex("""bytes\s+\d+-\d+/(\d+)""", RegexOption.IGNORE_CASE)

        internal fun parseTotalLength(contentRange: String?): Long =
            contentRange?.let { CONTENT_RANGE_TOTAL.find(it)?.groupValues?.getOrNull(1)?.toLongOrNull() } ?: -1L

        fun defaultCacheDir(): Path = if (DesktopPlatform.isWindows) {
            DesktopLocalMetadata.defaultDataDirectory().resolve("stream-cache")
        } else {
            val xdg = System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() }
                ?: "${System.getProperty("user.home")}/.cache"
            Path.of(xdg, "bitchord", "stream-cache")
        }
    }
}

/** Process-wide ephemeral stream pre-cache singleton. */
internal object DesktopStreamPreCache {
    private val store by lazy { DesktopStreamPreCacheStore(DesktopStreamPreCacheStore.defaultCacheDir()) }

    fun cachedStreamFor(song: Song, quality: DesktopAudioQuality): DesktopStream? =
        store.cachedStreamFor(song, quality)

    fun isCached(song: Song, quality: DesktopAudioQuality): Boolean =
        store.isCached(song, quality)

    fun cancelActive() = store.cancelActive()

    fun schedulePrefetch(
        song: Song,
        quality: DesktopAudioQuality,
        resolver: suspend () -> DesktopStream?,
        onReady: (DesktopStream) -> Unit = {},
    ) = store.schedulePrefetch(song, quality, resolver, onReady)

    fun clearAll() = store.clearAll()

    fun shutdown() = store.shutdown()
}
