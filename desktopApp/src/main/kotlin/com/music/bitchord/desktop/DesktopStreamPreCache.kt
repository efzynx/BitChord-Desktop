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
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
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

    private data class PartialState(
        val windowBytes: Int,
        val totalLength: Long,
        val present: Set<Int>,
        val windowSizes: Map<Int, Int>,
        val sourceId: String?,
    )

    /**
     * Growable disk cache slot backed by `<key>.part` for a track currently being played.
     *
     * Windows are aligned to multiples of [windowBytes] so random seeks and sequential reads can
     * populate the file out of order. Once every expected window is present, the slot closes its
     * handle and promotes `<key>.part` to `<key>.audio` through [finalizeEntry]. Any disk error
     * (disk full, external deletion, permission error) disables caching silently so playback keeps
     * streaming without surfacing errors to the user.
     */
    internal inner class PlaybackSlot(
        val key: String,
        val quality: DesktopAudioQuality,
        val path: Path,
        val windowBytes: Int,
        initialTotalLength: Long = -1L,
        initialPresent: Set<Int> = emptySet(),
        initialWindowSizes: Map<Int, Int> = emptyMap(),
        initialMeta: EntryMeta? = null,
    ) : AutoCloseable {
        private val slotLock = Any()

        @Volatile
        var totalLength: Long = initialTotalLength
            private set

        /** Window indices already written to disk (guarded by [slotLock]). */
        val present: MutableSet<Int> = LinkedHashSet(initialPresent)
        private val windowSizes: MutableMap<Int, Int> = HashMap(initialWindowSizes)
        private var pendingMeta: EntryMeta? = initialMeta
        private var channel: FileChannel? = null
        private var finalized = false
        private var failed = false
        private var closed = false
        private var loggedFailure = false

        fun hasWindow(index: Int): Boolean = synchronized(slotLock) {
            !failed && !closed && index >= 0 && index in present
        }

        fun isComplete(): Boolean = synchronized(slotLock) {
            isCompleteLocked()
        }

        /** Reads window [index] from disk, or returns null when absent or unreadable. */
        fun readWindow(index: Int): ByteArray? = synchronized(slotLock) {
            if (failed || closed || index < 0 || index !in present) return null
            val expectedLen = windowSizes[index]
                ?: expectedWindowSize(index, totalLength, windowBytes)
                ?: return null
            if (expectedLen <= 0) return null
            val offset = index.toLong() * windowBytes
            try {
                val ch = ensureReadChannelLocked() ?: return null
                val buf = ByteBuffer.allocate(expectedLen)
                var pos = offset
                while (buf.hasRemaining()) {
                    val read = ch.read(buf, pos)
                    if (read <= 0) return null
                    pos += read
                }
                buf.array()
            } catch (_: Throwable) {
                null
            }
        }

        /** Writes window [index] at offset `index * windowBytes` and finalizes once complete. */
        fun writeWindow(index: Int, body: ByteArray, reportedTotalLength: Long = -1L) {
            synchronized(slotLock) {
                if (failed || closed || finalized || index < 0 || body.isEmpty()) return
                if (body.size > windowBytes) return
                if (reportedTotalLength > maxEntryBytes) {
                    disableLocked("entry exceeds max cache size ($reportedTotalLength bytes)", null)
                    return
                }
                if (reportedTotalLength > 0L) {
                    if (totalLength > 0L && totalLength != reportedTotalLength) {
                        // Rendition length changed mid-session; discard stale windows and start fresh.
                        resetPartLocked()
                    }
                    totalLength = reportedTotalLength
                }
                val offset = index.toLong() * windowBytes
                if (offset + body.size > maxEntryBytes) {
                    disableLocked("window offset exceeds max cache size", null)
                    return
                }
                try {
                    val ch = ensureWriteChannelLocked()
                    val buf = ByteBuffer.wrap(body)
                    var pos = offset
                    while (buf.hasRemaining()) {
                        val written = ch.write(buf, pos)
                        if (written <= 0) throw IOException("short write to playback cache")
                        pos += written
                    }
                    present.add(index)
                    windowSizes[index] = body.size
                    if (isCompleteLocked()) {
                        tryFinalizeLocked()
                    }
                } catch (err: Throwable) {
                    disableLocked("write failed", err)
                }
            }
        }

        /** Updates stream metadata once the decoder measures actual codec/sample-rate/bit-depth. */
        fun updateMeta(meta: EntryMeta) {
            synchronized(slotLock) {
                pendingMeta = meta
                if (closed || failed) return
                if (finalized) {
                    if (quality.isStrict && !quality.satisfiesFormat(meta.toStreamFormat())) {
                        closeChannelLocked()
                        deleteEntry(key)
                        finalized = false
                        failed = true
                    } else {
                        writeMeta(key, meta)
                    }
                } else if (isCompleteLocked()) {
                    tryFinalizeLocked()
                }
            }
        }

        override fun close() {
            synchronized(slotLock) {
                if (closed) return
                if (!finalized && !failed && isCompleteLocked()) {
                    tryFinalizeLocked()
                }
                closeChannelLocked()
                closed = true
                if (!finalized && !failed && present.isNotEmpty() && Files.isRegularFile(path)) {
                    // Leave `.part` on disk during the session; LRU evicts it if space is needed,
                    // and shutdown() removes all remaining `.part` files on app exit.
                    partialEntries[key] = PartialState(
                        windowBytes = windowBytes,
                        totalLength = totalLength,
                        present = HashSet(present),
                        windowSizes = HashMap(windowSizes),
                        sourceId = pendingMeta?.sourceId,
                    )
                } else if (finalized) {
                    partialEntries.remove(key)
                }
                activePlaybackKeys.remove(key, this)
                partOwner.remove(key, this)
            }
        }

        private fun isCompleteLocked(): Boolean {
            val total = totalLength
            if (total <= 0L || total > maxEntryBytes) return false
            val expectedWindows = ((total + windowBytes - 1L) / windowBytes).toInt()
            if (expectedWindows <= 0 || present.size < expectedWindows) return false
            for (i in 0 until expectedWindows) {
                if (i !in present) return false
                val expectedSize = expectedWindowSize(i, total, windowBytes) ?: return false
                val recordedSize = windowSizes[i] ?: return false
                if (recordedSize != expectedSize) return false
            }
            return true
        }

        private fun tryFinalizeLocked() {
            if (finalized || failed || !isCompleteLocked()) return
            val meta = pendingMeta ?: EntryMeta(createdAtMs = System.currentTimeMillis())
            if (quality.isStrict && meta.codec != null && !quality.satisfiesFormat(meta.toStreamFormat())) {
                return
            }
            try {
                // Close the `.part` channel before renaming (required on Windows).
                closeChannelLocked()
                val actualSize = runCatching { Files.size(path) }.getOrDefault(-1L)
                if (actualSize != totalLength) return
                finalizeEntry(key, path, meta)
                finalized = true
                partialEntries.remove(key)
                DesktopTrackLog.log("playback-cache: cached '$key' (${totalLength} bytes)")
            } catch (err: Throwable) {
                disableLocked("finalize failed", err)
            }
        }

        private fun ensureWriteChannelLocked(): FileChannel {
            channel?.let { if (it.isOpen) return it }
            Files.createDirectories(cacheDir)
            val opened = FileChannel.open(
                path,
                StandardOpenOption.CREATE,
                StandardOpenOption.READ,
                StandardOpenOption.WRITE,
            )
            channel = opened
            return opened
        }

        private fun ensureReadChannelLocked(): FileChannel? {
            channel?.let { if (it.isOpen) return it }
            val activePath = if (finalized) audioFile(key) else path
            if (!Files.isRegularFile(activePath)) return null
            val opened = if (finalized) {
                FileChannel.open(activePath, StandardOpenOption.READ)
            } else {
                FileChannel.open(activePath, StandardOpenOption.READ, StandardOpenOption.WRITE)
            }
            channel = opened
            return opened
        }

        private fun resetPartLocked() {
            present.clear()
            windowSizes.clear()
            partialEntries.remove(key)
            runCatching { channel?.truncate(0L) }
        }

        private fun closeChannelLocked() {
            runCatching { channel?.close() }
            channel = null
        }

        private fun disableLocked(reason: String, err: Throwable?) {
            failed = true
            closeChannelLocked()
            partialEntries.remove(key)
            if (!loggedFailure) {
                loggedFailure = true
                val detail = err?.let { ": ${it.javaClass.simpleName}: ${it.message}" }.orEmpty()
                DesktopTrackLog.log("playback-cache: $reason, continuing with direct streaming$detail")
            }
        }
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val prefetchClient: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SEC, TimeUnit.SECONDS)
        .build()
    private val metaCache = ConcurrentHashMap<String, EntryMeta>()
    private val partialEntries = ConcurrentHashMap<String, PartialState>()
    private val activePlaybackKeys = ConcurrentHashMap<String, PlaybackSlot>()
    private val partOwner = ConcurrentHashMap<String, Any>()
    private val keyLocks = ConcurrentHashMap<String, Any>()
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

    private fun lockFor(key: String): Any = keyLocks.computeIfAbsent(key) { Any() }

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

    /**
     * Opens or reuses a growable `<key>.part` slot for live playback of [videoId] at [quality].
     *
     * Cancels any in-flight prefetch targeting the same key so two writers never contend on the
     * same `.part` file. Returns null if the entry is already cached completely, already held by
     * another active playback slot, or if disk setup fails.
     */
    fun openForPlayback(
        videoId: String,
        quality: DesktopAudioQuality,
        windowBytes: Int = DesktopAudioDecoder.AUDIO_RANGE_WINDOW_BYTES,
        meta: EntryMeta? = null,
    ): PlaybackSlot? {
        if (videoId.isBlank() || windowBytes <= 0) return null
        val key = cacheKey(videoId, quality)
        if (activeKey.get() == key) {
            cancelActive()
        }
        return synchronized(lockFor(key)) {
            if (activePlaybackKeys.containsKey(key)) return null
            val target = audioFile(key)
            if (Files.isRegularFile(target) && runCatching { Files.size(target) }.getOrDefault(0L) > 0L) {
                return null
            }
            val part = partFile(key)
            runCatching {
                Files.createDirectories(cacheDir)
                val reusableState = partialEntries[key]?.takeIf { existing ->
                    existing.windowBytes == windowBytes &&
                        (existing.sourceId == null || meta?.sourceId == null || existing.sourceId == meta.sourceId) &&
                        Files.isRegularFile(part) &&
                        isPartialFileValid(part, existing)
                }
                if (reusableState == null) {
                    partialEntries.remove(key)
                    FileChannel.open(
                        part,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE,
                        StandardOpenOption.TRUNCATE_EXISTING,
                    ).close()
                }
                val slot = PlaybackSlot(
                    key = key,
                    quality = quality,
                    path = part,
                    windowBytes = windowBytes,
                    initialTotalLength = reusableState?.totalLength ?: -1L,
                    initialPresent = reusableState?.present ?: emptySet(),
                    initialWindowSizes = reusableState?.windowSizes ?: emptyMap(),
                    initialMeta = meta,
                )
                activePlaybackKeys[key] = slot
                partOwner[key] = slot
                slot
            }.onFailure { err ->
                activePlaybackKeys.remove(key)
                DesktopTrackLog.log(
                    "playback-cache: failed to open slot for '$key', streaming directly: ${err.javaClass.simpleName}: ${err.message}",
                )
            }.getOrNull()
        }
    }

    private fun isPartialFileValid(part: Path, state: PartialState): Boolean {
        val fileSize = runCatching { Files.size(part) }.getOrDefault(-1L)
        if (fileSize <= 0L) return false
        for (index in state.present) {
            val len = state.windowSizes[index] ?: return false
            val end = index.toLong() * state.windowBytes + len
            if (end > fileSize) return false
        }
        return true
    }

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
        if (activePlaybackKeys.containsKey(key)) {
            // Playback is already writing this key; never spawn a competing writer.
            return
        }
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
                if (activePlaybackKeys.containsKey(key)) return@launch
                val resolved = resolver() ?: return@launch
                ensureActive()
                if (activePlaybackKeys.containsKey(key)) return@launch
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
        val prefetchToken = Any()
        val acquired = synchronized(lockFor(key)) {
            if (activePlaybackKeys.containsKey(key)) return@synchronized false
            if (Files.isRegularFile(target) && runCatching { Files.size(target) }.getOrDefault(0L) > 0L) {
                return@synchronized false
            }
            partialEntries.remove(key)
            partOwner[key] = prefetchToken
            runCatching { Files.deleteIfExists(part) }
            true
        }
        if (!acquired) {
            return@withContext if (Files.isRegularFile(target) && runCatching { Files.size(target) }.getOrDefault(0L) > 0L) {
                cachedStreamFor(song, quality)
            } else {
                null
            }
        }

        var success = false
        try {
            var offset = 0L
            var totalLength = -1L
            val buffer = ByteArray(64 * 1024)
            while (true) {
                ensureActive()
                if (activePlaybackKeys.containsKey(key) || partOwner[key] !== prefetchToken) {
                    return@withContext null
                }
                var chunkDone = false
                var attempt = 0
                while (!chunkDone) {
                    ensureActive()
                    if (activePlaybackKeys.containsKey(key) || partOwner[key] !== prefetchToken) {
                        return@withContext null
                    }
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
                                    val writeAt = offset
                                    if (writeAt + n > maxEntryBytes) return@withContext null
                                    val wrote = synchronized(lockFor(key)) {
                                        if (activePlaybackKeys.containsKey(key) || partOwner[key] !== prefetchToken) {
                                            return@synchronized false
                                        }
                                        FileChannel.open(
                                            part,
                                            StandardOpenOption.CREATE,
                                            StandardOpenOption.WRITE,
                                        ).use { ch ->
                                            val byteBuf = ByteBuffer.wrap(buffer, 0, n)
                                            var pos = writeAt
                                            while (byteBuf.hasRemaining()) {
                                                val w = ch.write(byteBuf, pos)
                                                if (w <= 0) throw IOException("short write to pre-cache")
                                                pos += w
                                            }
                                        }
                                        true
                                    }
                                    if (!wrote) return@withContext null
                                    offset += n
                                    writtenInChunk += n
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

            synchronized(lockFor(key)) {
                if (activePlaybackKeys.containsKey(key) || partOwner[key] !== prefetchToken) {
                    return@withContext null
                }
                if (runCatching { Files.size(part) }.getOrDefault(0L) <= 0L) {
                    return@withContext null
                }
                finalizeEntry(key, part, EntryMeta.from(stream))
                success = true
            }
            cachedStreamFor(song, quality)
        } finally {
            synchronized(lockFor(key)) {
                if (!success && partOwner[key] === prefetchToken) {
                    runCatching { Files.deleteIfExists(part) }
                }
                partOwner.remove(key, prefetchToken)
            }
        }
    }

    private fun finalizeEntry(key: String, part: Path, meta: EntryMeta) {
        val target = audioFile(key)
        writeMeta(key, meta)
        try {
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
        }
        evictIfNeeded(protectedKey = key)
    }

    internal fun evictIfNeeded(protectedKey: String? = null) {
        if (!Files.isDirectory(cacheDir)) return
        val cacheFiles = runCatching {
            Files.list(cacheDir).use { stream ->
                stream.filter { file ->
                    if (!Files.isRegularFile(file)) return@filter false
                    val name = file.fileName.toString()
                    name.endsWith(".audio") || name.endsWith(".part")
                }.toList()
            }
        }.getOrDefault(emptyList())

        var totalBytes = cacheFiles.sumOf { runCatching { Files.size(it) }.getOrDefault(0L) }
        if (totalBytes <= maxBytes) return

        val ordered = cacheFiles.sortedBy {
            runCatching { Files.getLastModifiedTime(it).toMillis() }.getOrDefault(0L)
        }
        for (file in ordered) {
            if (totalBytes <= maxBytes) break
            val name = file.fileName.toString()
            val key = when {
                name.endsWith(".audio") -> name.removeSuffix(".audio")
                name.endsWith(".part") -> name.removeSuffix(".part")
                else -> continue
            }
            if (key == protectedKey || activePlaybackKeys.containsKey(key) || key == activeKey.get()) {
                continue
            }
            val size = runCatching { Files.size(file) }.getOrDefault(0L)
            deleteEntry(key)
            totalBytes = (totalBytes - size).coerceAtLeast(0L)
        }
    }

    fun clearAll() {
        cancelActive()
        activePlaybackKeys.values.toList().forEach { runCatching { it.close() } }
        activePlaybackKeys.clear()
        partialEntries.clear()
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
        activePlaybackKeys.values.toList().forEach { runCatching { it.close() } }
        activePlaybackKeys.clear()
        partialEntries.clear()
        // Incomplete `.part` entries from skipped or interrupted playback are intentionally
        // discarded on app exit at this stage; finalized `.audio` entries persist across restarts.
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
        partialEntries.remove(key)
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

        internal fun expectedWindowSize(index: Int, totalLength: Long, windowBytes: Int): Int? {
            if (index < 0 || totalLength <= 0L || windowBytes <= 0) return null
            val offset = index.toLong() * windowBytes
            if (offset >= totalLength) return null
            return minOf(windowBytes.toLong(), totalLength - offset).toInt()
        }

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

    fun openForPlayback(
        videoId: String,
        quality: DesktopAudioQuality,
        windowBytes: Int = DesktopAudioDecoder.AUDIO_RANGE_WINDOW_BYTES,
        meta: DesktopStreamPreCacheStore.EntryMeta? = null,
    ): DesktopStreamPreCacheStore.PlaybackSlot? =
        store.openForPlayback(videoId, quality, windowBytes, meta)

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
