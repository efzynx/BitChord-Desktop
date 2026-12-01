package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.TrackAnalysisState
import com.music.bitchord.playback.smart.AnalysisStore
import com.music.bitchord.playback.smart.BeatSide
import com.music.bitchord.playback.smart.BeatTracker
import com.music.bitchord.playback.smart.MelSpectrogram
import com.music.bitchord.playback.smart.TrackAnalysis
import com.music.bitchord.playback.smart.TrackFeatures
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlinx.coroutines.runBlocking

/** CPU & AI budget for Desktop Automix background analysis. */
internal enum class DesktopAutomixPerformanceMode(
    val inferenceThreads: Int,
    val usesAiModel: Boolean,
    val chunkPauseMs: Long,
    val interTrackCooldownMs: Long,
) {
    LITE(inferenceThreads = 0, usesAiModel = false, chunkPauseMs = 0L, interTrackCooldownMs = 150L),
    EFFICIENT(inferenceThreads = 1, usesAiModel = true, chunkPauseMs = 35L, interTrackCooldownMs = 350L),
    BALANCED(inferenceThreads = 2, usesAiModel = true, chunkPauseMs = 20L, interTrackCooldownMs = 200L),
    PERFORMANCE(inferenceThreads = 4, usesAiModel = true, chunkPauseMs = 0L, interTrackCooldownMs = 0L);

    /** Whether background analysis yields priority and paces itself around audio playback. */
    val yieldsToPlayback: Boolean get() = this != PERFORMANCE

    /** Caps ONNX intra-op threads on low-core laptops so audio playback keeps dedicated headroom. */
    fun effectiveThreads(cpuCount: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)): Int = when (this) {
        LITE -> 0
        EFFICIENT -> 1
        BALANCED -> minOf(inferenceThreads, maxOf(1, cpuCount / 2))
        PERFORMANCE -> minOf(inferenceThreads, cpuCount)
    }

    companion object {
        fun stored(raw: String): DesktopAutomixPerformanceMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BALANCED
    }
}

/** A file on this machine — a download or a local track — rather than anything streamed. */
internal val DesktopStream.isLocalFile: Boolean
    get() = !url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)

/**
 * Produces the evidence Automix mixes on: tempo, beat grid, key, structure and where a track can be
 * entered and left.
 */
internal class DesktopTrackAnalyzer(
    /**
     * How much CPU the listener has allowed background analysis, read fresh on every pass so a
     * change takes effect on the next track rather than the next launch.
     */
    private val performance: () -> DesktopAutomixPerformanceMode = { DesktopAutomixPerformanceMode.BALANCED },
    /**
     * True while analysis has no use — in a party, where Automix is off. Checked on request, before
     * a queued pass starts, and between and during its decodes, as Android's `TrackAnalyzer` does:
     * a request made a moment before the party started would otherwise run a whole-track decode
     * and a model pass for a transition that cannot happen. A stopped pass records nothing.
     */
    private val stopped: () -> Boolean = { false },
    private val onAnalysed: (String) -> Unit = {},
) {
    /** One analysis at a time, on a thread of this class's own making. */
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(null, runnable, "BitChord-Analysis", ANALYSIS_STACK_BYTES).apply {
            isDaemon = true
        }
    }

    /** Analyses kept between runs, so a track measured yesterday is not measured again today. */
    private val store = AnalysisStore { DesktopAnalysisRuntime.analysisHome() }

    private val results = ConcurrentHashMap<String, TrackAnalysis>()
    private val running = ConcurrentHashMap.newKeySet<String>()

    /** Tracks the analyser could not measure. */
    private val failed = ConcurrentHashMap.newKeySet<String>()

    /** When each of [failed] last failed, so it is retried on a cooldown rather than every tick. */
    private val failedAt = ConcurrentHashMap<String, Long>()

    /** Said once, not once a tick. */
    private val warnedNoAnalyser = java.util.concurrent.atomic.AtomicBoolean(false)

    private val beats by lazy {
        BeatTracker(
            modelPath = { DesktopAnalysisRuntime.modelPath(BeatTracker.MODEL_ASSET) },
            inferenceThreads = { performance().effectiveThreads().coerceAtLeast(1) },
            chunkPauseMs = { performance().chunkPauseMs },
        )
    }

    /** What is known now, never a computation — the planner asks this every tick. */
    fun analysisFor(trackId: String): TrackAnalysis =
        results[trackId] ?: restored(trackId) ?: TrackAnalysis(trackId = trackId)

    /** A stored analysis, promoted into memory on first ask. */
    private fun restored(trackId: String): TrackAnalysis? =
        store.load(trackId)?.also { results[trackId] = it }

    fun isAnalysed(trackId: String): Boolean =
        results.containsKey(trackId) || restored(trackId) != null

    /** How far this track has got, for the player's Automix line. */
    fun stateFor(trackId: String): TrackAnalysisState = when {
        trackId.isBlank() -> TrackAnalysisState.WAITING
        !DesktopAnalysisRuntime.available -> TrackAnalysisState.FAILED
        // Usable first and a pass in flight second, the order Android settled on.
        results[trackId]?.isUsable == true ->
            if (trackId in running) TrackAnalysisState.REFINING else TrackAnalysisState.ANALYSED
        trackId in running -> TrackAnalysisState.ANALYSING
        // A recorded-but-unusable result is the analyser saying it tried and got nothing, and that
        // it will not try again.
        trackId in failed || results.containsKey(trackId) -> TrackAnalysisState.FAILED
        else -> TrackAnalysisState.WAITING
    }

    /**
     * Asks for [song] to be analysed, if it has not been already.
     *
     * [stream] is only read when it is a file on this machine. Anything streamed is measured on
     * the track's YouTube Opus instead — never on the addon, JioSaavn or lossless copy playback
     * may be using — exactly as Android's analyser reads its own pinned Opus rendition (see
     * `AutomixAnalysisSource`). That keeps an addon from being asked for a track nobody is
     * playing yet, and one recording's measurements from being stored under another's id.
     */
    fun request(song: Song, stream: DesktopStream?, durationSeconds: Double) {
        val trackId = song.videoId
        if (trackId.isBlank()) return
        if (durationSeconds <= 0) return
        if (stopped()) return
        if (!DesktopAnalysisRuntime.available) {
            if (warnedNoAnalyser.compareAndSet(false, true)) {
                DesktopTrackLog.log("automix: this build has no analyser, so nothing will be measured")
            }
            return
        }
        if (results.containsKey(trackId) || restored(trackId) != null) return
        // Asked every tick; a track that just failed is not resolved and decoded again each time.
        failedAt[trackId]?.let { if (System.currentTimeMillis() - it < RETRY_AFTER_MS) return }
        if (!running.add(trackId)) return
        failed.remove(trackId)
        val local = stream?.takeIf { it.isLocalFile }
        DesktopTrackLog.log(
            "automix: analysing '${song.title}' (${"%.0f".format(durationSeconds)}s)" +
                if (local != null) " from the file" else " from YouTube Opus",
        )

        worker.execute {
            run {
                if (stopped()) {
                    running.remove(trackId)
                    return@execute
                }
                val mode = performance()
                Thread.currentThread().priority =
                    if (mode.yieldsToPlayback) Thread.MIN_PRIORITY else Thread.NORM_PRIORITY
                val analysis = runCatching {
                    val source = local ?: youTubeOpus(song) ?: return@runCatching null
                    analyse(trackId, source, durationSeconds, mode)
                }
                    .onFailure { DesktopTrackLog.log("analysis of '${song.title}' failed: ${it.message}") }
                    .getOrNull()
                if (analysis == null && stopped()) {
                    // Called off, not failed: it is free to be measured once the party ends.
                    running.remove(trackId)
                    return@execute
                }
                if (analysis == null) {
                    failed += trackId
                    failedAt[trackId] = System.currentTimeMillis()
                }
                if (analysis != null) {
                    failedAt.remove(trackId)
                    store.save(trackId, analysis)
                    results[trackId] = analysis
                    DesktopTrackLog.log(
                        "analysed '${song.title}' (${mode.name.lowercase()}): ${"%.1f".format(analysis.bpm)} bpm" +
                            ", ${analysis.downbeats.size} downbeats" +
                            ", key ${analysis.key.ifBlank { "unknown" }}",
                    )
                    onAnalysed(trackId)
                }
                running.remove(trackId)
                if (mode.interTrackCooldownMs > 0L && !stopped()) {
                    runCatching { Thread.sleep(mode.interTrackCooldownMs) }
                }
            }
        }
    }

    /**
     * [song]'s YouTube Opus stream, bypassing the source race playback runs — or null when there
     * is no YouTube copy of it to measure.
     */
    private fun youTubeOpus(song: Song): DesktopStream? = runBlocking {
        val identity = DesktopSourceRegistry.youTubeIdentity(song)
        if (identity == null) {
            DesktopTrackLog.log("automix: no YouTube copy of '${song.title}' to measure")
            return@runBlocking null
        }
        if (identity.videoId != song.videoId) {
            DesktopTrackLog.log("automix: measuring '${song.title}' on YouTube's ${identity.videoId}")
        }
        DesktopStreamClient.resolve(identity).getOrThrow()
    }

    private class PreparedAiInputs(
        val features: TrackFeatures.Features,
        val fullGridSamples: FloatArray?,
        val headSamples: FloatArray?,
        val tailSamples: FloatArray?,
        val tailOffsetSeconds: Double,
    )

    private fun analyse(
        trackId: String,
        stream: DesktopStream,
        durationSeconds: Double,
        mode: DesktopAutomixPerformanceMode = performance(),
    ): TrackAnalysis? {
        if (!mode.usesAiModel) {
            val features = decode(stream, TrackFeatures.sampleRate)
                ?.let { TrackFeatures.analyze(it, durationSeconds) }
                ?: return null
            if (stopped()) return null
            return TrackAnalysis(
                status = TrackAnalysis.STATUS_READY,
                trackId = trackId,
                duration = durationSeconds,
                bpm = features.bpm,
                beatInterval = features.beatInterval,
                beatConfidence = features.beatConfidence,
                downbeats = features.downbeats,
                firstBeat = features.firstBeat,
                phraseBoundaries = features.phraseBoundaries,
                key = features.key,
                keyConfidence = features.keyConfidence,
                audibleStartTime = features.audibleStartTime,
                pickupTime = features.pickupTime,
                introEndTime = features.introEndTime,
                contentEndTime = features.contentEndTime,
                outroStartTime = features.outroStartTime,
                mixInTime = features.mixInTime,
                mixOutTime = features.mixOutTime,
                mixInCandidates = features.mixInCandidates,
                mixOutCandidates = features.mixOutCandidates,
                energyCurve = features.energyCurve,
                lowEnergyCurve = features.lowEnergyCurve,
                vocalActivityMask = features.vocalActivityMask,
                vocalProbability = features.vocalProbability,
            )
        }

        val melRate = MelSpectrogram.sampleRate
        val featureRate = TrackFeatures.sampleRate
        val prepared = prepareAiInputs(stream, melRate, featureRate, durationSeconds) ?: return null
        val features = prepared.features
        if (stopped()) return null

        val headGrid: BeatTracker.Grid?
        val tailGrid: BeatTracker.Grid?
        val fullGrid: BeatTracker.Grid?
        if (prepared.fullGridSamples != null) {
            fullGrid = beats.track(prepared.fullGridSamples)
            headGrid = fullGrid?.let { sliceGrid(it, fromSec = 0.0, toSec = HEAD_BEAT_SECONDS) }
            tailGrid = fullGrid?.let {
                val tailFrom = (durationSeconds - TAIL_BEAT_SECONDS).coerceAtLeast(0.0)
                sliceGrid(it, fromSec = tailFrom, toSec = Double.POSITIVE_INFINITY)
            }
        } else {
            fullGrid = null
            headGrid = prepared.headSamples?.let { beats.track(it, offsetSeconds = 0.0) }
            tailGrid = if (!stopped()) {
                prepared.tailSamples?.let { beats.track(it, offsetSeconds = prepared.tailOffsetSeconds) }
            } else {
                null
            }
        }
        val leading = fullGrid ?: tailGrid ?: headGrid
        val mergedDownbeats = (fullGrid?.downbeats ?: (headGrid?.downbeats.orEmpty() + tailGrid?.downbeats.orEmpty()))
            .distinct()
            .sorted()
            .ifEmpty { features.downbeats }

        return TrackAnalysis(
            status = TrackAnalysis.STATUS_READY,
            trackId = trackId,
            duration = durationSeconds,
            // The grid wins where it has an opinion: a trained model reads meter, which
            // autocorrelation cannot.
            bpm = leading?.bpm ?: features.bpm,
            beatInterval = leading?.beatInterval ?: features.beatInterval,
            beatConfidence = leading?.beatConfidence ?: features.beatConfidence,
            downbeats = mergedDownbeats,
            firstBeat = fullGrid?.firstBeat ?: headGrid?.firstBeat ?: features.firstBeat,
            phraseBoundaries = features.phraseBoundaries,
            key = features.key,
            keyConfidence = features.keyConfidence,
            audibleStartTime = features.audibleStartTime,
            pickupTime = features.pickupTime,
            introEndTime = features.introEndTime,
            contentEndTime = features.contentEndTime,
            outroStartTime = features.outroStartTime,
            mixInTime = features.mixInTime,
            mixOutTime = features.mixOutTime,
            mixInCandidates = features.mixInCandidates,
            mixOutCandidates = features.mixOutCandidates,
            energyCurve = features.energyCurve,
            lowEnergyCurve = features.lowEnergyCurve,
            vocalActivityMask = features.vocalActivityMask,
            vocalProbability = features.vocalProbability,
            headBeats = headGrid?.let { BeatSide(it.beats, it.downbeats, it.bpm, it.beatConfidence) },
            tailBeats = tailGrid?.let { BeatSide(it.beats, it.downbeats, it.bpm, it.beatConfidence) },
        )
    }

    /**
     * Decodes once at 22.05 kHz, runs C++ structural analysis, and releases the full-track array
     * before returning only the head (~30 s) and tail (~45 s) windows needed for AI beat tracking.
     */
    private fun prepareAiInputs(
        stream: DesktopStream,
        melRate: Double,
        featureRate: Double,
        durationSeconds: Double,
    ): PreparedAiInputs? {
        val melSamples = decode(stream, melRate) ?: return null
        if (stopped()) return null
        val features = analyzeStructure(stream, melSamples, melRate, featureRate, durationSeconds)
            ?: return null
        if (stopped()) return null

        val decodedSeconds = melSamples.size / melRate
        if (decodedSeconds <= HEAD_BEAT_SECONDS + TAIL_BEAT_SECONDS + AI_FULL_THRESHOLD_MARGIN_SECONDS) {
            return PreparedAiInputs(
                features = features,
                fullGridSamples = melSamples,
                headSamples = null,
                tailSamples = null,
                tailOffsetSeconds = 0.0,
            )
        }
        val headCount = (HEAD_BEAT_SECONDS * melRate).toInt().coerceIn(0, melSamples.size)
        val tailCount = (TAIL_BEAT_SECONDS * melRate).toInt().coerceIn(0, melSamples.size)
        val tailStart = (melSamples.size - tailCount).coerceAtLeast(0)
        return PreparedAiInputs(
            features = features,
            fullGridSamples = null,
            headSamples = melSamples.copyOfRange(0, headCount),
            tailSamples = melSamples.copyOfRange(tailStart, melSamples.size),
            tailOffsetSeconds = tailStart / melRate,
        )
    }

    private fun sliceGrid(grid: BeatTracker.Grid, fromSec: Double, toSec: Double): BeatTracker.Grid? {
        val beatsInWindow = grid.beats.filter { it >= fromSec && it <= toSec }
        if (beatsInWindow.isEmpty()) return null
        val downbeatsInWindow = grid.downbeats.filter { it >= fromSec && it <= toSec }
        return grid.copy(
            beats = beatsInWindow,
            downbeats = downbeatsInWindow,
            firstBeat = beatsInWindow.first(),
        )
    }

    private fun analyzeStructure(
        stream: DesktopStream,
        melSamples: FloatArray,
        melRate: Double,
        featureRate: Double,
        durationSeconds: Double,
    ): TrackFeatures.Features? {
        val featureSamples = if (kotlin.math.abs(melRate - featureRate) < 1.0) {
            melSamples
        } else {
            TrackFeatures.resample(melSamples, melRate, featureRate) ?: decode(stream, featureRate)
        }
        return featureSamples?.let { TrackFeatures.analyze(it, durationSeconds) }
    }

    /** The whole track as mono float at [rate]. */
    private fun decode(stream: DesktopStream, rate: Double): FloatArray? {
        val decoder = DesktopAudioDecoder()
        val opened = decoder.open(
            url = stream.url,
            headers = stream.headers,
            requested = DesktopPcmFormat(rate.toInt(), channels = 1, bytesPerSample = 4, isFloat = true),
            windowed = stream.windowedReads,
            transport = stream.transport,
        )
        if (opened.isFailure) {
            decoder.close()
            return null
        }
        return try {
            val out = ArrayList<FloatArray>()
            var total = 0
            while (true) {
                if (stopped()) return null
                val block = decoder.readSamples() ?: break
                val count = decoder.sampleCount
                if (count <= 0) continue
                out += block.copyOf(count)
                total += count
                if (total > MAX_SAMPLES) break
            }
            if (total == 0) return null
            val samples = FloatArray(total)
            var at = 0
            for (block in out) {
                block.copyInto(samples, at)
                at += block.size
            }
            samples
        } finally {
            decoder.close()
        }
    }

    fun release() {
        worker.shutdownNow()
        results.clear()
        running.clear()
        failed.clear()
        failedAt.clear()
    }

    internal companion object {

        /** How long a track that failed to be measured waits before it is tried again. */
        const val RETRY_AFTER_MS = 60_000L

        /**
         * A ceiling of about twenty minutes at the analyser's rate, so a mis-tagged eight-hour
         * upload cannot eat the heap.
         */
        const val MAX_SAMPLES = 20 * 60 * 11_025

        /** Stack for the analysis thread. */
        const val ANALYSIS_STACK_BYTES = 8L * 1024 * 1024

        /** Mix-in beat model span (one BeatTracker chunk covering the 30s entry window). */
        const val HEAD_BEAT_SECONDS = 30.0

        /** Mix-out beat model span (covering the 30s exit window plus lead-in context). */
        const val TAIL_BEAT_SECONDS = 45.0

        /** Tracks near head+tail length skip splitting so they run in one short pass. */
        const val AI_FULL_THRESHOLD_MARGIN_SECONDS = 5.0
    }
}

/** The queue facts the shared planner needs, from a [Song]. */
internal fun Song.transitionInfo(durationMs: Long) = com.music.bitchord.playback.smart.TransitionTrackInfo(
    id = videoId,
    durationMs = durationMs,
    title = title,
    artist = artist,
    album = albumName.orEmpty(),
    albumId = albumId.orEmpty(),
)

/** "3:27" as seconds, or zero when there is nothing to read. */
internal fun String?.durationSeconds(): Double {
    val parts = this?.split(':')?.mapNotNull { it.trim().toIntOrNull() } ?: return 0.0
    return when (parts.size) {
        2 -> (parts[0] * 60 + parts[1]).toDouble()
        3 -> (parts[0] * 3_600 + parts[1] * 60 + parts[2]).toDouble()
        else -> 0.0
    }
}
