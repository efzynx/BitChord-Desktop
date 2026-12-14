package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.TrackAnalysisState
import com.music.bitchord.playback.EqCurve
import com.music.bitchord.playback.TransitionFilter
import com.music.bitchord.playback.smart.TransitionPlan
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Playback, decoded here rather than behind JavaFX. */
/**
 * Interleaved samples the blend has fed the incoming decoder, as that track's own elapsed time.
 *
 * A crossfade plays the incoming track underneath the outgoing one for the whole fade, so by the
 * time it becomes current it is already seconds in. Reporting its start instead left the scrubber
 * and the lyrics a fade-length behind the audio — words arriving late, fixable only by dragging
 * the scrubber.
 */
internal fun blendElapsedUs(samples: Long, channels: Int, sampleRate: Int): Long {
    if (sampleRate <= 0 || channels <= 0 || samples <= 0L) return 0L
    return (samples / channels) * 1_000_000L / sampleRate
}

class DesktopPlaybackEngine(
    internal val onEnded: () -> Unit,
    internal val onCrossfaded: (Song) -> Unit = {},
) {
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    internal val _state = MutableStateFlow(DesktopPlaybackState())
    val state: StateFlow<DesktopPlaybackState> = _state.asStateFlow()

    internal val sink = DesktopAudioSink()

    /** Automix's evidence. */
    internal val analyzer = DesktopTrackAnalyzer(
        performance = { automixPerformance },
        // Automix is off in a party, so whatever was queued for it before the party began is
        // dropped rather than run to completion.
        stopped = { DesktopListenTogether.state.value.inParty },
    )
    internal val commands = ConcurrentLinkedQueue<Command>()
    internal val running = AtomicBoolean(true)

    // The output sheet changes the persisted mixer directly. Observe that single source of truth
    // here so both the shared main-player sheet and the desktop settings dialog move the live
    // stream, on Windows and Linux alike.
    private var observedOutputDevice = DesktopAudioDevices.selected.value
    private var observedBitPerfectMode = DesktopBitPerfect.mode.value
    private var observedConvertForDac = DesktopBitPerfect.convertForLimitedDac.value
    @Volatile internal var bitPerfectMode = DesktopBitPerfect.mode.value
    @Volatile internal var convertForLimitedDac = DesktopBitPerfect.convertForLimitedDac.value
    @Volatile internal var replayGainMode = DesktopReplayGain.mode.value
    @Volatile internal var reopeningStreamForBitPerfect: String? = null
    private val outputDeviceJob = scope.launch {
        DesktopAudioDevices.selected.collect { selected ->
            if (selected != observedOutputDevice) {
                observedOutputDevice = selected
                commands += Command.Reconfigure
            }
        }
    }
    private val bitPerfectJob = scope.launch {
        DesktopBitPerfect.mode.collect { mode ->
            bitPerfectMode = mode
            if (mode != observedBitPerfectMode) {
                observedBitPerfectMode = mode
                commands += Command.Reconfigure
            }
        }
    }
    private val bitPerfectConvertJob = scope.launch {
        DesktopBitPerfect.convertForLimitedDac.collect { enabled ->
            convertForLimitedDac = enabled
            if (enabled != observedConvertForDac) {
                observedConvertForDac = enabled
                commands += Command.Reconfigure
            }
        }
    }
    private val replayGainJob = scope.launch {
        DesktopReplayGain.mode.collect { mode ->
            replayGainMode = mode
        }
    }
    private val audioBufferJob = scope.launch {
        var lastBufferMs = DesktopAudioStability.bufferMs.value
        DesktopAudioStability.bufferMs.collect { ms ->
            if (ms != lastBufferMs) {
                lastBufferMs = ms
                commands += Command.Reconfigure
            }
        }
    }
    private val wasapiModeJob = scope.launch {
        var lastMode = DesktopAudioStability.wasapiMode.value
        DesktopAudioStability.wasapiMode.collect { mode ->
            if (mode != lastMode) {
                lastMode = mode
                if (DesktopPlatform.isWindows) commands += Command.Reconfigure
            }
        }
    }

    init {
        // Windows' endpoint watcher bumps the same signal from the OS's own push; Linux asks the
        // kernel on a poll — see [DesktopLinuxAudioWatcher]. A device change reconfigures a
        // playing line only when the line was opened on a per-device mixer that is no longer
        // there; the plain `default` mixer follows the desktop's routing on its own under
        // PipeWire, so it needs no help.
        DesktopLinuxAudioWatcher.ensureStarted()
        scope.launch {
            DesktopAudioDevices.changes.collect {
                if (DesktopPlatform.isWindows) return@collect // its native side moves the stream itself
                observedOutputDevice.let { chosen ->
                    val chosenCoords = DesktopLinuxAudio.parseAlsaCardAndDevice(chosen)
                    val hwExists = chosenCoords != null && DesktopLinuxAudio.devices().any {
                        it.id == chosen || DesktopLinuxAudio.parseAlsaCardAndDevice(it.id) == chosenCoords
                    }
                    if (chosen != DesktopAudioDevices.SYSTEM_DEFAULT &&
                        DesktopAudioDevices.mixerFor(chosen) == null &&
                        !hwExists
                    ) {
                        // The stored device is gone: fall back to the system default rather than
                        // leaving playback pointed at a mixer that no longer exists.
                        DesktopAudioDevices.select(DesktopAudioDevices.SYSTEM_DEFAULT)
                        observedOutputDevice = DesktopAudioDevices.SYSTEM_DEFAULT
                        commands += Command.Reconfigure
                    }
                }
            }
        }
    }

    internal var resolveJob: Job? = null
    internal var upgradeJob: Job? = null
    internal var nextResolveJob: Job? = null

    @Volatile internal var playbackSpeed = 1f
    @Volatile internal var volume = 1f
    @Volatile internal var paused = true
    @Volatile internal var sinkPaused = false
    // Volatile, every one of them: these are set from the UI thread when a setting changes and read
    // from the audio thread on the next block.
    @Volatile internal var audioQuality = "AUTO"
    @Volatile internal var crossfadeSeconds = 0
    @Volatile internal var automixEnabled = false
    /**
     * Whether a manual skip may blend into the next track instead of cutting. When on but neither
     * Automix nor a Crossfade length is set, it still keeps the incoming deck prepared so a skip has
     * something to mix into — see [transitionSecondsFor] and [beginSkipMix].
     */
    @Volatile internal var skipMixEnabled = false
    /**
     * Apple-style Automix phrase length in bars: 0 leaves the adaptive planner in
     * charge, 8 or 16 asks the shared planner for a mix of exactly that many bars.
     */
    @Volatile internal var automixPhraseBars = 0
    @Volatile internal var nextSong: Song? = null

    /** [nextSong]'s downloaded file, when it has one, for its analysis. */
    @Volatile internal var nextLocalStream: DesktopStream? = null

    /**
     * The track whose incoming deck is open and ready to blend into, read from outside the audio
     * thread only to answer [beginSkipMix] — a manual skip can only mix when this already names the
     * song being skipped to. It is set when a [Command.Upcoming] lands and cleared once the deck is
     * promoted, flushed or dropped.
     */
    @Volatile internal var nextDeckOpenId: String? = null

    /** Whether a blend is currently running, so a second skip cannot interrupt one at its seam. */
    @Volatile internal var blendActive = false

    /**
     * A [nextSong] an addon may serve, not yet resolved: it is held until the transition into it
     * is close, then armed by [armAddonUpcoming].
     */
    internal val awaitingArm = java.util.concurrent.atomic.AtomicReference<Song?>(null)
    internal var retryingSongId: String? = null
    internal var retriedYoutubeSongId: String? = null
    @Volatile
    internal var midStreamRecoverySongId: String? = null

    /**
     * Sources that handed over a URL they could not actually serve, by track.
     *
     * Remembered for the session, not just for the retry: without it every play of the same track
     * asks the same dead source again and waits for it to fail before falling back.
     */
    internal val refusedSources = ConcurrentHashMap<String, String>()

    /** Owned by the audio thread once handed over; never touched from outside. */
    internal class Track(
        val song: Song,
        val decoder: DesktopDecodeAhead,
        val stream: DesktopStream,
        /**
         * Where in this track its first rendered sample sits.
         *
         * A `var` because Automix moves it: cueing the incoming track to a downbeat seeks its
         * decoder, and a position published against an unmoved start is short by the whole cue.
         */
        var startUs: Long,
        val replayGain: ReplayGainInfo? = null,
        val openedAtMs: Long = System.currentTimeMillis(),
    ) {
        var gain = 1f
        var finished = false
        var tempo: DesktopTempoBuffer? = null
        var tempoRate = 1.0
        var tempoEaseStep = 0.0
        var tempoEaseEveryFrames = 0L
        var tempoEaseNextFrame = Long.MAX_VALUE
        var tempoOutputFrames = 0L
        /** The stretch has eased out and [tempo] is only playing off what it still held. */
        var tempoDrained = false
        /** Brings this track to the output stream's rate, when the two differ; see [readSource]. */
        var converter: DesktopRateConverter? = null
        var bitPerfectActive: Boolean = false
        var dacConverter: DesktopDacFormatConverter? = null
        var pcmStaging: ByteArray = ByteArray(0)

        val isBitPerfectCapable: Boolean
            get() = !decoder.outputFormat.isFloat &&
                !stream.isDolbyAtmos &&
                (decoder.measuredFormat?.isLossless == true || stream.format.isLossless)

        /** Back to the decoder at the listener's speed, dropping any beatmatch stretch. */
        fun dropTempo() {
            // The converter's history is from before whatever moved the decoder.
            converter = null
            dacConverter?.reset()
            tempo = null
            tempoRate = 1.0
            tempoEaseStep = 0.0
            tempoEaseNextFrame = Long.MAX_VALUE
            tempoDrained = false
        }
    }

    internal sealed interface Command {
        class Start(val track: Track, val playWhenReady: Boolean) : Command
        /** Replaces only the playing deck; a quality upgrade must not discard the prepared next deck. */
        class ReplaceCurrent(val track: Track, val playWhenReady: Boolean) : Command
        class Upcoming(val track: Track) : Command
        /** A better copy of the incoming track, found after it was opened; see [upgradeIncoming]. */
        class ReplaceUpcoming(val track: Track) : Command
        class SeekTo(val millis: Long) : Command
        /** Blend into the already-prepared next track right now, over [fadeSeconds]. */
        class MixNow(val fadeSeconds: Int) : Command
        data object ClearUpcoming : Command
        data object Reconfigure : Command
        data object Flush : Command
    }

    private val thread = Thread(::pump, "BitChord-Audio").apply {
        isDaemon = true
        priority = Thread.NORM_PRIORITY + 2
        start()
    }

    // ---- audio-thread state -----------------------------------------------

    @Volatile internal var current: Track? = null
    @Volatile internal var upcoming: Track? = null
    internal var speedProcessor: DesktopAudioSpeed? = null
    /** One widener per side of a mix, because widening is a property of a track. */
    internal var spatial: DesktopSpatialAudio? = null
    internal var spatialIncoming: DesktopSpatialAudio? = null

    /**
     * One equaliser over each side of a mix, matching Android's per-player pair.
     *
     * Ahead of the transition filter for the reason Android's chain gives: the equaliser belongs to
     * the listener and the whole session, while the filter belongs to one handoff and has to have
     * the last word on it.
     */
    internal var equalizer = DesktopEqualizer()
    internal var equalizerIncoming = DesktopEqualizer()
    internal var silence: DesktopSilenceSkipper? = null

    /** The playing track's heard position, on the sink's played-frame count; see [play]. */
    internal val playhead = DesktopPlayhead()
    internal var fadeRemaining = 0
    internal var fadeTotal = 0
    /** Fade plus any echo/roll/reverb tail. [fadeTotal] remains the nominal fader span. */
    internal var transitionTotal = 0
    internal var transitionEcho: DesktopTransitionEcho? = null
    internal var transitionBeatRepeat: DesktopTransitionBeatRepeat? = null
    internal var transitionReverb: DesktopTransitionReverb? = null
    internal var transitionTexture: DesktopTransitionTexture? = null
    internal var beatRepeatActive = false
    internal var beatRepeatLatched = false
    internal var reverbActive = false
    internal var textureActive = false
    internal var incomingSourceFrames = 0.0
    internal var mixed = FloatArray(0)
    internal var endPadding = FloatArray(0)
    internal val transitionGains = FloatArray(2)
    internal var currentReadCount = 0
    internal var incomingReadCount = 0
    /** How much of the array [readSource] returned is this block. */
    internal var sourceReadCount = 0
    internal var framesWritten = 0L

    @Volatile internal var displaySwitched = false
    internal val blendLock = Any()
    internal var deferredNext: Song? = null
    internal var hasDeferredNext = false

    /** One filter over each side of a mix. */
    internal val outgoingFilter = TransitionFilter()
    internal val incomingFilter = TransitionFilter()

    /** The plan the running fade was started from, for the filter ride. */
    internal var activePlan: TransitionPlan? = null

    /** The track a second look is running for, started as it began playing. */
    @Volatile internal var searchingBetterFor: String? = null

    /** The incoming track whose raced resolve is still waiting on a better copy. */
    @Volatile internal var incomingSearchingFor: String? = null

    // ---- output precision & DSP toggles -----------------------------------

    @Volatile internal var preferFloat = false
    @Volatile internal var spatialEnabled = false
    @Volatile internal var equalizerEnabled = false
    @Volatile internal var equalizerCurve: EqCurve = EqCurve.FLAT
    @Volatile internal var equalizerBalance = 0f
    @Volatile internal var skipSilenceEnabled = false
    @Volatile internal var smartVersionAlignmentEnabled = true
    @Volatile internal var activeStream: DesktopStream? = null
    @Volatile internal var automixPerformance = DesktopAutomixPerformanceMode.BALANCED
        private set

    // ---- the surface the application uses -------------------------------

    fun load(song: Song, playWhenReady: Boolean = true, startAtMs: Long = 0L) {
        retryingSongId = null
        retriedYoutubeSongId = null
        midStreamRecoverySongId = null
        loadInternal(
            song,
            playWhenReady,
            excludedSourceId = refusedSources[song.videoId],
            startAtMs = startAtMs.coerceAtLeast(0L),
        )
    }

    /** Switches the currently playing track between alternate versions (e.g. Song <-> Video) in place. */
    suspend fun swapToVersion(sourceSong: Song, targetSong: Song): Result<Unit> = runCatching {
        val current = _state.value
        check(current.song?.videoId == sourceSong.videoId) { "Track changed before version switch completed" }
        val stream = DesktopDownloadManager.savedFile(targetSong)?.toAbsolutePath()?.toString()
            ?.let { DesktopStream(it) }
            ?: DesktopMusicSources.resolve(targetSong, audioQuality).getOrThrow()
        swapTrackInternal(
            sourceSong = sourceSong,
            targetSong = targetSong,
            stream = stream,
            positionMs = current.positionMs,
            surfaceFailures = false,
        ).getOrThrow()
    }

    /** Re-opens the current track, keeping the playhead. */
    fun reloadCurrent(forceSourceRefresh: Boolean = false) {
        val current = _state.value
        val song = current.song ?: return
        if (forceSourceRefresh) DesktopAddonSource.clearCompletedTrackCalls()
        upgradeJob?.cancel()
        DesktopTrackLog.log(
            "re-opening '${song.title}' — pinned to the original: " +
                "${DesktopOriginalVersion.isPinned(song.videoId)}",
        )
        scope.launch {
            DesktopMusicSources.resolve(song, audioQuality).fold(
                onSuccess = { stream ->
                    if (_state.value.song?.videoId != song.videoId) return@fold
                    DesktopTrackLog.log("re-opened from ${DesktopMusicSources.sourceNameFor(stream)}")
                    swapStream(song, stream, current.positionMs)
                },
                onFailure = { failure ->
                    DesktopTrackLog.log("could not re-open '${song.title}': ${failure.message}")
                    _state.update {
                        it.copy(
                            error = "Could not switch version: ${failure.message ?: "no source answered"}",
                        )
                    }
                },
            )
        }
    }

    fun togglePlayPause() {
        if (paused) play() else pause()
    }

    fun play() {
        val active = current
        val nextDeck = upcoming
        val nowMs = System.currentTimeMillis()
        if (paused && nextDeck != null && isStaleRemoteTrack(nextDeck, nowMs)) {
            clearUpcoming()
        }
        if (paused && active != null && isStaleRemoteTrack(active, nowMs)) {
            val resumeMs = _state.value.positionMs.coerceAtLeast(0L)
            DesktopTrackLog.log("refreshing stale paused stream for '${active.song.title}' at ${resumeMs}ms")
            midStreamRecoverySongId = active.song.videoId
            recoverRemoteTrack(active, resumeMs, playWhenReady = true)
            return
        }
        paused = false
        _state.update { it.copy(isPlaying = true) }
    }

    fun pause() {
        paused = true
        _state.update { it.copy(isPlaying = false) }
    }

    fun seekTo(positionMs: Long) {
        // TEMP seek diagnostics: who asked, so a seek undone by a second one shows up.
        DesktopTrackLog.log(
            "seek requested: ${positionMs}ms (at ${_state.value.positionMs}ms) from " +
                Throwable().stackTrace.drop(1).take(6).joinToString(" < ") { "${it.fileName}:${it.lineNumber}" },
        )
        commands += Command.SeekTo(positionMs.coerceAtLeast(0))
    }

    fun setPlaybackSpeed(speed: Float) {
        playbackSpeed = speed.coerceIn(0.25f, 3.0f)
    }

    fun setVolume(value: Float) {
        volume = value.coerceIn(0f, 1f)
        sink.gain = if (current?.bitPerfectActive == true) 1f else volume
        _state.update { it.copy(volume = volume) }
    }

    /** Sets the source quality ceiling used the next time a track is resolved. */
    fun setAudioQuality(quality: String) {
        audioQuality = quality.uppercase()
    }

    fun setCrossfadeSeconds(seconds: Int) {
        crossfadeSeconds = seconds.coerceIn(0, MAX_CROSSFADE_SECONDS)
        if (crossfadeSeconds == 0 && !automixEnabled && !skipMixEnabled) clearUpcoming()
    }

    /** Enables Android's separate Automix setting. */
    fun setAutomixEnabled(enabled: Boolean) {
        automixEnabled = enabled
        if (!enabled && crossfadeSeconds == 0 && !skipMixEnabled) clearUpcoming()
    }

    /** Enables blending into the next track on a manual skip; see [beginSkipMix]. */
    fun setSkipMixEnabled(enabled: Boolean) {
        skipMixEnabled = enabled
        if (!enabled && !automixEnabled && crossfadeSeconds == 0) clearUpcoming()
    }

    /**
     * Sets the Apple-style Automix phrase length. Only 8 or 16 bars are meaningful;
     * anything else (including 0) turns the fixed-phrase mix off and hands timing
     * back to the adaptive planner.
     */
    fun setAutomixPhraseBars(bars: Int) {
        automixPhraseBars = if (bars == 8 || bars == 16) bars else 0
    }

    /**
     * Asks the engine to blend into the already-prepared next track right now, rather than waiting
     * for the outgoing one to run out.
     */
    fun beginSkipMix(nextVideoId: String, fadeSeconds: Int): Boolean {
        if (blendActive || nextDeckOpenId != nextVideoId) return false
        commands += Command.MixNow(fadeSeconds.coerceIn(2, MAX_CROSSFADE_SECONDS * 2))
        return true
    }

    /** Resolves and prepares the next queue item without starting it. */
    fun prepareNext(song: Song?) {
        synchronized(blendLock) {
            if (displaySwitched) {
                deferredNext = song
                hasDeferredNext = true
                return
            }
        }
        nextResolveJob?.cancel()
        clearUpcoming()
        if (song == null || transitionSecondsFor(song) == 0) return
        nextSong = song
        val local = DesktopDownloadManager.savedFile(song)?.toAbsolutePath()?.toString()?.let { DesktopStream(it) }
            ?: DesktopStreamPreCache.cachedStreamFor(song, DesktopMusicSources.ceiling(audioQuality))
        nextLocalStream = local
        if (local == null && DesktopMusicSources.mayServeFromAddon(song)) {
            DesktopTrackLog.log("'${song.title}' may come from an addon, so it is not read ahead")
            awaitingArm.set(song)
            return
        }
        resolveUpcoming(song, local)
    }

    fun release() {
        analyzer.release()
        running.set(false)
        resolveJob?.cancel()
        nextResolveJob?.cancel()
        upgradeJob?.cancel()
        thread.interrupt()
        scope.cancel()
    }

    /**
     * [release], then waits for the audio thread to close its decoders and the output stream.
     */
    fun shutdown(timeoutMs: Long = 2_000) {
        release()
        runCatching { thread.join(timeoutMs) }
        DesktopStreamPreCache.shutdown()
    }

    /** Android's "Smart audio alignment": align playback time when swapping renditions. */
    fun setSmartVersionAlignment(enabled: Boolean) {
        smartVersionAlignmentEnabled = enabled
    }

    /** Android's "Automix performance": how much CPU background analysis may use. */
    internal fun setAutomixPerformance(mode: DesktopAutomixPerformanceMode) {
        automixPerformance = mode
    }

    /** Aims the equaliser. */
    fun setEqualizer(enabled: Boolean, curve: EqCurve, balance: Float) {
        equalizerCurve = curve
        equalizerBalance = balance.coerceIn(-1f, 1f)
        equalizerEnabled = enabled
    }

    /** Android's "Spatial audio". */
    fun setSpatialAudio(enabled: Boolean) {
        spatialEnabled = enabled
    }

    /** Android's "Skip silence", on the same terms. */
    fun setSkipSilence(enabled: Boolean) {
        skipSilenceEnabled = enabled
        if (!enabled) silence?.reset()
    }

    /** Android's "Output precision", which is two rungs there and two here. */
    fun setOutputPrecision(mode: String) {
        val wanted = mode.uppercase() == "FLOAT_32"
        if (wanted == preferFloat) return
        preferFloat = wanted
        commands += Command.Reconfigure
    }

    /**
     * The whole signal chain as it stands, for the pipeline readout: what arrived, what decoded it,
     * whether it is being resampled, what is processing it, and what it is being written to.
     */
    internal fun pipeline(): DesktopAudioPipeline {
        val track = current
        val measured = track?.decoder?.measuredFormat
        val declared = track?.stream?.format
        val sourceFormat = measured?.mergedWith(declared) ?: declared
        val decoded = track?.decoder?.outputFormat
        val out = sink.format
        return DesktopAudioPipeline(
            sourceFormat = sourceFormat,
            decoderName = measured?.codec ?: declared?.codec,
            decodedSampleRateHz = decoded?.sampleRate,
            decodedChannels = decoded?.channels,
            decodedBytesPerSample = decoded?.bytesPerSample,
            decodedIsFloat = decoded?.isFloat,
            outputSampleRateHz = out.sampleRate.takeIf { sink.isOpen },
            outputChannels = out.channels.takeIf { sink.isOpen },
            outputIsFloat = out.isFloat.takeIf { sink.isOpen },
            outputBytesPerSample = out.bytesPerSample.takeIf { sink.isOpen },
            deviceName = sink.deviceName,
            bufferBytes = sink.bufferBytes,
            equalizerEnabled = equalizerEnabled,
            skipSilence = skipSilenceEnabled,
            spatialEnabled = spatialEnabled,
            bitPerfect = DesktopBitPerfect.status.value,
        )
    }

    /** What the device actually accepted, for the settings screen to report. */
    fun outputSummary(): String = if (!sink.isOpen) "Not started" else {
        val bp = DesktopBitPerfect.status.value
        if (bp.active) {
            val tag = if (bp.exact) "Bit-Perfect" else "Exclusive DAC"
            "$tag · ${bp.driver.orEmpty()} · ${bp.outputBits}-bit · ${bp.sampleRateHz / 1000.0} kHz"
        } else {
            with(sink.format) {
                val depth = if (isFloat) "32-bit float" else "${bytesPerSample * 8}-bit"
                "$depth · ${sampleRate / 1000.0} kHz · ${if (channels == 2) "stereo" else "$channels ch"}"
            }
        }
    }

    companion object {
        /** Maximum age before an idle paused/pre-opened remote HTTP stream is refreshed on resume. */
        internal const val STALE_REMOTE_STREAM_MS = 15L * 60L * 1_000L

        /** How many times a lossy substitute is asked to be beaten before the question is closed. */
        internal const val LOSSLESS_FOLLOW_UPS = 2

        /** Avoid a decoder seek for sub-tick drift while an upgraded rendition is opening. */
        internal const val UPGRADE_RESEEK_THRESHOLD_MS = 250L

        /** Enough of a measurement on the incoming track to cue into it. */
        val MEASURED_ENOUGH_TO_ENTER_ON = setOf(
            TrackAnalysisState.ANALYSED,
            TrackAnalysisState.REFINING,
        )

        /** Where in a blend the player moves to the incoming song: halfway, as on Android. */
        internal const val DISPLAY_SWITCH_AT = 0.5f

        /** Jitter tolerated in a republished beat anchor; see [publishBlend]. */
        internal const val ANCHOR_TOLERANCE_NANOS = 25_000_000L

        internal const val MIX_END_PADDING_FRAMES = 2_048
        internal const val DEFAULT_TEMPO_OUTPUT_SAMPLES = 4_096
        internal const val TEMPO_STEP_PER_BEAT = 0.0075
        internal const val EASE_FALLBACK_SECONDS = 0.5

        internal const val ADDON_ARM_LEAD_MS = 15_000L

        /** Wait briefly after playback starts so buffering and UI settle before background analysis runs. */
        internal const val ANALYSIS_START_DELAY_MS = 4_000L
        internal const val ANALYSIS_SHORT_TRACK_MS = 12_000L

        /** How long a better copy waits for the blend into its track to finish: up to a minute. */
        internal const val BLEND_WAIT_POLLS = 300
        internal const val BLEND_WAIT_POLL_MS = 200L

        const val MAX_CROSSFADE_SECONDS = 12
        const val AUTOMIX_FALLBACK_SECONDS = 6

        internal const val EIGHTH_NOTE_MAX_BEAT_SECONDS = 0.4
        internal const val ROLL_START = 0.55f
        internal const val ROLL_SEND = 0.5f
        internal const val ROLL_TAIL_SECONDS = 0.9
        internal const val REVERB_TAIL_SECONDS = 1.4
        internal const val REVERB_START = 0.5f
        internal const val REVERB_SEND = 0.55f
        internal const val TEXTURE_START = 0.4f
        internal const val TEXTURE_SEND = 0.4f
        internal const val TEXTURE_TAIL_SECONDS = 0.6
    }
}
