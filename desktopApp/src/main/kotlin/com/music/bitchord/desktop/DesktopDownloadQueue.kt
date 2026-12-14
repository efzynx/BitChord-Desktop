package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/** Where a track is between "not on this computer" and "on it". */
sealed interface DesktopDownloadState {

    /** Accepted, waiting for the one in front of it. */
    data object Queued : DesktopDownloadState

    /** [fraction] is 0f until the length is known; [downloadedBytes] tracks raw progress when total is unknown. */
    data class Running(
        val fraction: Float,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long? = null,
    ) : DesktopDownloadState

    /** Paused because the provider's signed session expired or needs browser verification. */
    data class PausedVerification(
        val extId: String,
        val extName: String,
        val authUrl: String = "",
        val reason: String,
    ) : DesktopDownloadState

    /** Paused because Auto-switch is off and the requested quality tier is unavailable. */
    data class AwaitingQualityConfirmation(
        val requestedQuality: String,
        val reason: String,
    ) : DesktopDownloadState

    data class Failed(val reason: String) : DesktopDownloadState
}

/** One row of the downloads manager. */
data class DesktopDownloadItem(
    val song: Song,
    val state: DesktopDownloadState,
    /** The order it was asked for in, which is the order the queue reaches it in. */
    val sequence: Long,
    val quality: String? = null,
    val preferredSourceId: String? = null,
    val matchedSong: Song? = null,
    val excludedSourceIds: Set<String> = emptySet(),
    val allowQualitySwitchOverride: Boolean? = null,
    val allowProviderSwitchOverride: Boolean? = null,
    val retryAfterVerify: Boolean = false,
    val autoRetryCount: Int = 0,
)

/**
 * The download queue, and what came out of it.
 *
 * [WORKERS] run at once, each pulling from the same queue, so one slow track does not hold up the
 * rest and a release asked for as a whole arrives in the order it was asked for.
 */
object DesktopDownloadQueue {

    /** How many transfers run at once. Android's `DownloadService` uses the same number. */
    internal const val WORKERS = 4

    internal var downloadExecutor: suspend (
        item: DesktopDownloadItem,
        onProgress: (downloaded: Long, total: Long?) -> Unit,
    ) -> Result<Song> = { item, onProgress ->
        DesktopDownloadManager.download(
            song = item.song,
            quality = item.quality ?: DesktopPersistence().string("download_quality", "AUTO"),
            preferredSourceId = item.preferredSourceId,
            resolvedSong = item.matchedSong,
            excludedSourceIds = item.excludedSourceIds,
            allowQualitySwitchOverride = item.allowQualitySwitchOverride,
            allowProviderSwitchOverride = item.allowProviderSwitchOverride,
            onProgress = onProgress,
        )
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val sequence = AtomicLong(0)

    /** Asked for, not yet claimed by a worker. Insertion-ordered, which is queue order. */
    private val pending = LinkedHashMap<String, DesktopDownloadItem>()

    /** Claimed by a worker; the job is attached once it exists. */
    private val running = LinkedHashMap<String, Job?>()

    private var workers = 0

    private val _active = MutableStateFlow<Map<String, DesktopDownloadItem>>(emptyMap())

    /** Everything queued, running, paused or failed, keyed by videoId. */
    val active: StateFlow<Map<String, DesktopDownloadItem>> = _active

    private val _finished = MutableSharedFlow<Song>(extraBufferCapacity = 64)

    /** Tracks that reached disk, for the library to record. */
    val finished: SharedFlow<Song> = _finished

    init {
        scope.launch {
            DesktopExtensionAuth.completions.collect { verifiedExtId ->
                resumePausedForExtension(verifiedExtId)
            }
        }
    }

    /**
     * Adds [song] to the queue, unless it is already in it.
     *
     * A second tap on a track already queued or running is a no-op rather than a second transfer:
     * the row it would produce is the same row.
     */
    fun enqueue(
        song: Song,
        quality: String? = null,
        preferredSourceId: String? = null,
        matchedSong: Song? = null,
    ) = enqueueInternal(
        song = song,
        quality = quality,
        preferredSourceId = preferredSourceId,
        matchedSong = matchedSong,
    )

    private fun enqueueInternal(
        song: Song,
        quality: String?,
        preferredSourceId: String?,
        matchedSong: Song?,
        excludedSourceIds: Set<String> = emptySet(),
        allowQualitySwitchOverride: Boolean? = null,
        allowProviderSwitchOverride: Boolean? = null,
        retryAfterVerify: Boolean = false,
        autoRetryCount: Int = 0,
    ) {
        val id = song.videoId
        if (id.isBlank()) return
        synchronized(lock) {
            if (id in pending || id in running) return
            val item = DesktopDownloadItem(
                song = song,
                state = DesktopDownloadState.Queued,
                sequence = sequence.incrementAndGet(),
                quality = quality,
                preferredSourceId = preferredSourceId,
                matchedSong = matchedSong,
                excludedSourceIds = excludedSourceIds,
                allowQualitySwitchOverride = allowQualitySwitchOverride,
                allowProviderSwitchOverride = allowProviderSwitchOverride,
                retryAfterVerify = retryAfterVerify,
                autoRetryCount = autoRetryCount,
            )
            pending[id] = item
            _active.update { it + (id to item) }
        }
        ensureWorkers()
    }

    fun enqueueAll(
        songs: List<Song>,
        preferredSourceId: String? = null,
    ) = songs.forEach { enqueue(song = it, preferredSourceId = preferredSourceId) }

    /** Drops [videoId] from the queue, or stops it if it is one of the ones running. */
    fun cancel(videoId: String) {
        val job = synchronized(lock) {
            pending.remove(videoId)
            if (videoId !in running) return@synchronized null
            running.remove(videoId)
        }
        job?.cancel()
        DesktopDownloadManager.cancel(videoId)
        _active.update { it - videoId }
    }

    fun cancelAll() = _active.value.keys.toList().forEach(::cancel)

    /** Drops finished/failed rows, leaving active and paused rows intact. */
    fun clearFinished() {
        _active.update { current ->
            current.filterValues { it.state !is DesktopDownloadState.Failed }
        }
    }

    /** Puts a failed or paused track back at the end of the queue from scratch. */
    fun retry(videoId: String) {
        val item = _active.value[videoId] ?: return
        _active.update { it - videoId }
        enqueueInternal(
            song = item.song,
            quality = item.quality,
            preferredSourceId = item.preferredSourceId,
            matchedSong = item.matchedSong,
            excludedSourceIds = item.excludedSourceIds,
            allowQualitySwitchOverride = item.allowQualitySwitchOverride,
            allowProviderSwitchOverride = item.allowProviderSwitchOverride,
            retryAfterVerify = false,
            autoRetryCount = 0,
        )
    }

    /** Automatically resumes all paused downloads waiting on [extId] once verification completes. */
    fun resumePausedForExtension(extId: String) {
        val matches = _active.value.values.filter { item ->
            val paused = item.state as? DesktopDownloadState.PausedVerification ?: return@filter false
            paused.extId.equals(extId, ignoreCase = true)
        }
        if (matches.isEmpty()) return
        DesktopTrackLog.log("resuming ${matches.size} download(s) after $extId verification")
        matches.sortedBy(DesktopDownloadItem::sequence).forEach { item ->
            _active.update { it - item.song.videoId }
            enqueueInternal(
                song = item.song,
                quality = item.quality,
                preferredSourceId = item.preferredSourceId,
                matchedSong = item.matchedSong,
                excludedSourceIds = item.excludedSourceIds,
                allowQualitySwitchOverride = item.allowQualitySwitchOverride,
                allowProviderSwitchOverride = item.allowProviderSwitchOverride,
                retryAfterVerify = true,
                autoRetryCount = 0,
            )
        }
    }

    /** Switches a paused or failed track away from its current/expired extension provider to other providers. */
    fun switchProvider(videoId: String) {
        val item = _active.value[videoId] ?: return
        val pausedExtSource = (item.state as? DesktopDownloadState.PausedVerification)
            ?.extId
            ?.let(DesktopExtensionSource::sourceId)
        val excluded = buildSet {
            addAll(item.excludedSourceIds)
            item.preferredSourceId?.let(::add)
            pausedExtSource?.let(::add)
        }
        _active.update { it - videoId }
        enqueueInternal(
            song = item.song,
            quality = item.quality,
            preferredSourceId = null,
            matchedSong = null,
            excludedSourceIds = excluded,
            allowQualitySwitchOverride = item.allowQualitySwitchOverride,
            allowProviderSwitchOverride = true,
            retryAfterVerify = false,
            autoRetryCount = 0,
        )
    }

    fun switchAllPausedForExtension(extId: String) {
        _active.value.values
            .filter { (it.state as? DesktopDownloadState.PausedVerification)?.extId.equals(extId, ignoreCase = true) }
            .sortedBy(DesktopDownloadItem::sequence)
            .forEach { switchProvider(it.song.videoId) }
    }

    /** Lets a strict-quality download proceed with another available quality or provider. */
    fun confirmQualitySwitch(videoId: String) {
        val item = _active.value[videoId] ?: return
        _active.update { it - videoId }
        enqueueInternal(
            song = item.song,
            quality = item.quality,
            preferredSourceId = item.preferredSourceId,
            matchedSong = item.matchedSong,
            excludedSourceIds = item.excludedSourceIds,
            allowQualitySwitchOverride = true,
            allowProviderSwitchOverride = item.allowProviderSwitchOverride,
            retryAfterVerify = false,
            autoRetryCount = 0,
        )
    }

    fun confirmAllQualitySwitches() {
        _active.value.values
            .filter { it.state is DesktopDownloadState.AwaitingQualityConfirmation }
            .sortedBy(DesktopDownloadItem::sequence)
            .forEach { confirmQualitySwitch(it.song.videoId) }
    }

    private fun ensureWorkers() {
        val toStart = synchronized(lock) {
            val wanted = minOf(WORKERS, pending.size + running.size)
            val starting = (wanted - workers).coerceAtLeast(0)
            workers += starting
            starting
        }
        repeat(toStart) { scope.launch { work() } }
    }

    private suspend fun work() {
        var decremented = false
        try {
            while (true) {
                val item = takeNextOrReleaseWorker { decremented = true } ?: return
                val id = item.song.videoId
                onRunning(id, currentJob())
                _active.update { current ->
                    if (id !in current && synchronized(lock) { id !in running }) current
                    else current + (id to item.copy(state = DesktopDownloadState.Running(0f)))
                }
                var lastEmittedFraction = -1f
                var lastEmittedBytes = -1L
                val result = runCatching {
                    downloadExecutor(item) { downloaded, total ->
                        val fraction = if (total != null && total > 0L) {
                            (downloaded.toDouble() / total).toFloat().coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val shouldEmit = when {
                            lastEmittedFraction < 0f -> true
                            fraction >= 1f && lastEmittedFraction < 1f -> true
                            fraction > 0f && kotlin.math.abs(fraction - lastEmittedFraction) >= 0.005f -> true
                            fraction == 0f && downloaded > 0L && (lastEmittedBytes <= 0L || downloaded - lastEmittedBytes >= 64 * 1024L) -> true
                            else -> false
                        }
                        if (!shouldEmit) return@downloadExecutor
                        lastEmittedFraction = fraction
                        lastEmittedBytes = downloaded
                        _active.update { current ->
                            if (id !in current) current
                            else current + (
                                id to item.copy(
                                    state = DesktopDownloadState.Running(
                                        fraction = fraction,
                                        downloadedBytes = downloaded.coerceAtLeast(0L),
                                        totalBytes = total?.takeIf { it > 0L },
                                    ),
                                )
                            )
                        }
                    }
                }
                onIdle(id)
                result.fold(
                    onSuccess = { outcome ->
                        outcome.fold(
                            onSuccess = { saved ->
                                _active.update { it - id }
                                _finished.tryEmit(saved)
                            },
                            onFailure = { failed(id, item, it) },
                        )
                    },
                    onFailure = { failed(id, item, it) },
                )
            }
        } finally {
            if (!decremented) {
                synchronized(lock) { workers-- }
            }
        }
    }

    private fun failed(id: String, item: DesktopDownloadItem, cause: Throwable) {
        if (cause is CancellationException) return
        if (id !in _active.value) return

        when (cause) {
            is DesktopVerificationRequiredException -> {
                if (item.retryAfterVerify && item.autoRetryCount < 1) {
                    val excluded = item.excludedSourceIds + DesktopExtensionSource.sourceId(cause.extId)
                    DesktopTrackLog.log(
                        "download '${item.song.title}': ${cause.extName} still needs verification after grant; switching provider automatically",
                    )
                    _active.update { it - id }
                    enqueueInternal(
                        song = item.song,
                        quality = item.quality,
                        preferredSourceId = null,
                        matchedSong = null,
                        excludedSourceIds = excluded,
                        allowQualitySwitchOverride = item.allowQualitySwitchOverride,
                        allowProviderSwitchOverride = true,
                        retryAfterVerify = false,
                        autoRetryCount = item.autoRetryCount + 1,
                    )
                    return
                }
                val pausedState = DesktopDownloadState.PausedVerification(
                    extId = cause.extId,
                    extName = cause.extName,
                    authUrl = cause.authUrl,
                    reason = cause.message?.takeIf(String::isNotBlank)
                        ?: "${cause.extName} requires browser verification",
                )
                pauseVerificationForItemAndSiblingPending(id, item, pausedState)
                DesktopTrackLog.log("download paused for '${item.song.title}' — ${pausedState.reason}")
                return
            }

            is DesktopStrictQualityUnavailableException -> {
                val awaiting = DesktopDownloadState.AwaitingQualityConfirmation(
                    requestedQuality = cause.requestedQuality,
                    reason = cause.message?.takeIf(String::isNotBlank)
                        ?: "Requested quality (${cause.requestedQuality}) is unavailable",
                )
                _active.update { it + (id to item.copy(state = awaiting)) }
                DesktopTrackLog.log("download awaiting quality confirmation for '${item.song.title}' — ${awaiting.reason}")
                return
            }
        }

        // Automatic post-verify recovery: try switching provider first, then perform one clean restart retry.
        if (item.retryAfterVerify && item.autoRetryCount < 2) {
            val nextExcluded = if (item.autoRetryCount == 0 && !item.preferredSourceId.isNullOrBlank()) {
                item.excludedSourceIds + item.preferredSourceId
            } else {
                emptySet()
            }
            val actionLabel = if (nextExcluded.isNotEmpty()) "switching provider" else "restarting from start"
            DesktopTrackLog.log("post-verify download retry for '${item.song.title}' ($actionLabel)")
            _active.update { it - id }
            enqueueInternal(
                song = item.song,
                quality = item.quality,
                preferredSourceId = null,
                matchedSong = if (nextExcluded.isNotEmpty()) null else item.matchedSong,
                excludedSourceIds = nextExcluded,
                allowQualitySwitchOverride = item.allowQualitySwitchOverride,
                allowProviderSwitchOverride = if (nextExcluded.isNotEmpty()) true else item.allowProviderSwitchOverride,
                retryAfterVerify = true,
                autoRetryCount = item.autoRetryCount + 1,
            )
            return
        }

        val rawDetail = cause.message?.takeIf(String::isNotBlank) ?: cause.javaClass.simpleName
        val friendlyReason = DesktopDownloadErrorFormatter.format(cause)
        _active.update { it + (id to item.copy(state = DesktopDownloadState.Failed(friendlyReason))) }
        DesktopTrackLog.log("download failed for '${item.song.title}' — $rawDetail")
    }

    private fun pauseVerificationForItemAndSiblingPending(
        id: String,
        item: DesktopDownloadItem,
        pausedState: DesktopDownloadState.PausedVerification,
    ) {
        val targetSourceId = DesktopExtensionSource.sourceId(pausedState.extId)
        val siblingIds = synchronized(lock) {
            pending.entries
                .filter { (_, queued) ->
                    queued.preferredSourceId == targetSourceId ||
                        (queued.preferredSourceId == null && targetSourceId !in queued.excludedSourceIds)
                }
                .map { it.key }
                .onEach { key -> pending.remove(key) }
        }
        _active.update { current ->
            val updated = current.toMutableMap()
            updated[id] = item.copy(state = pausedState)
            for (siblingId in siblingIds) {
                current[siblingId]?.let { sibling ->
                    updated[siblingId] = sibling.copy(state = pausedState)
                }
            }
            updated
        }
    }

    private inline fun takeNextOrReleaseWorker(onRelease: () -> Unit): DesktopDownloadItem? =
        synchronized(lock) {
            val entry = pending.entries.firstOrNull()
            if (entry == null) {
                workers--
                onRelease()
                return null
            }
            pending.remove(entry.key)
            running[entry.key] = null
            entry.value
        }

    private fun onRunning(videoId: String, job: Job?) {
        val cancelled = synchronized(lock) {
            if (videoId !in running) return@synchronized true
            running[videoId] = job
            false
        }
        if (cancelled) job?.cancel()
    }

    private fun onIdle(videoId: String) {
        synchronized(lock) { running.remove(videoId) }
    }

    private suspend fun currentJob(): Job? = kotlin.coroutines.coroutineContext[Job]
}
