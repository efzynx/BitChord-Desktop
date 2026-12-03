package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.MixBlend
import com.music.bitchord.data.settings.SmartAnalysis
import com.music.bitchord.data.settings.TrackAnalysisState
import com.music.bitchord.data.settings.TransitionWindow
import com.music.bitchord.playback.TransitionFilter
import com.music.bitchord.playback.smart.CrossfadeMode
import com.music.bitchord.playback.smart.TransitionPlan
import com.music.bitchord.playback.smart.TransitionStyle
import com.music.bitchord.playback.smart.echoTailSeconds
import com.music.bitchord.playback.smart.planTransition
import kotlinx.coroutines.flow.update
import kotlin.math.ceil

/**
 * Automix planning, crossfade blending, tempo beat-matching, transition FX,
 * and track analysis orchestration for [DesktopPlaybackEngine].
 */
internal fun DesktopPlaybackEngine.transitionSecondsFor(next: Song?): Int = when {
    next == null -> 0
    bitPerfectMode.isEnabled && current?.isBitPerfectCapable == true -> 0
    crossfadeSeconds > 0 -> crossfadeSeconds
    automixEnabled -> DesktopPlaybackEngine.AUTOMIX_FALLBACK_SECONDS
    // Skip-mix needs the incoming deck open to blend into, even when neither Automix nor a
    // Crossfade length would otherwise prepare one.
    skipMixEnabled -> DesktopPlaybackEngine.AUTOMIX_FALLBACK_SECONDS
    else -> 0
}

internal fun DesktopPlaybackEngine.blend(
    track: DesktopPlaybackEngine.Track,
    block: FloatArray,
    count: Int,
): Pair<FloatArray, Int> {
    val incoming = upcoming
    // Normalize local track loudness first (when not Bit-Perfect), then widen and equalise.
    applyReplayGain(track, block, count)
    widen(spatial, track, block, count)
    equalise(equalizer, block, count)
    if (fadeRemaining <= 0 || incoming == null) return block to count

    if (mixed.size < count) mixed = FloatArray(count)
    val other = readIncoming(incoming, count)
    val otherCount = incomingReadCount
    val incomingRate = deckRate(incoming)
    incomingSourceFrames += otherCount.toDouble() / sink.format.channels.coerceAtLeast(1) * incomingRate
    if (other != null) {
        applyReplayGain(incoming, other, otherCount)
        widen(spatialIncoming, incoming, other, otherCount)
        equalise(equalizerIncoming, other, otherCount)
    }
    val channels = sink.format.channels.coerceAtLeast(1)
    val plan = activePlan
    val subBlock = TransitionFilter.GLIDE_FRAMES * channels

    var index = 0
    while (index < count) {
        val progress = ((transitionTotal - fadeRemaining).toFloat() / fadeTotal.coerceAtLeast(1))
        val styleProgress = progress.coerceIn(0f, 1f)
        plan?.let { DesktopTransitionRide.aim(it, styleProgress, outgoingFilter, incomingFilter) }
        outgoingFilter.advance()
        incomingFilter.advance()

        if (plan != null) DesktopTransitionRide.gains(plan, styleProgress, transitionGains)
        val out = if (plan != null) transitionGains[0] else kotlin.math.sqrt(1f - styleProgress)
        val into = if (plan != null) transitionGains[1] else kotlin.math.sqrt(styleProgress)
        // Equal-power gains sum past 1 — up to 1.41 at the midpoint — and two loud masters
        // peaking together would be clipped hard by the sink. A smooth trim of
        // 1 / sqrt(out + into) holds that to 1.19 for at most 1.5 dB, and reshapes nothing:
        // the same trim Android's two players take.
        val outgoingLevel = if (plan != null && plan.echoSeconds > 0.0) {
            DesktopTransitionRide.echoLevel(plan, progress)
        } else {
            out
        }
        val trim = 1f / kotlin.math.sqrt((outgoingLevel + into).coerceAtLeast(1f))
        val stop = minOf(count, index + subBlock)
        val span = stop - index
        while (index < stop) {
            val channel = index % channels
            var leaving = outgoingFilter.filter(channel, block[index])
            if (plan != null && plan.echoSeconds > 0.0) {
                val echoAt = DesktopTransitionRide.echoAt(plan)
                val echoFrom = DesktopTransitionRide.echoFrom(plan)
                if (progress >= echoFrom) {
                    val send = if (progress >= echoAt) 0f else ((progress - echoFrom) / (echoAt - echoFrom)).coerceIn(0f, 1f)
                    val kill = DesktopTransitionRide.echoKill(plan)
                    val dry = (1f - ((progress - echoAt) / kill).coerceIn(0f, 1f))
                    leaving = transitionEcho?.process(leaving, send, dry) ?: leaving
                }
            }
            val arriving = if (index < otherCount) {
                incomingFilter.filter(channel, other!![index])
            } else {
                0f
            }
            // Post-fader sends on the outgoing deck: a frozen beat-roll and a reverb tail. Added
            // after the fader so they keep sounding once the outgoing dry has faded to nothing,
            // ringing out over the incoming track through the extended tail.
            var fxSend = 0f
            if (beatRepeatActive) {
                val roll = transitionBeatRepeat
                if (roll != null) {
                    if (progress >= DesktopPlaybackEngine.ROLL_START && !beatRepeatLatched) {
                        roll.latch()
                        beatRepeatLatched = true
                    }
                    // Fed every sample so the ring always holds the last slice of live audio.
                    val wet = roll.process(leaving, 1f, 0f)
                    val ramp = ((progress - DesktopPlaybackEngine.ROLL_START) / (1f - DesktopPlaybackEngine.ROLL_START)).coerceIn(0f, 1f) * DesktopPlaybackEngine.ROLL_SEND
                    fxSend += wet * ramp
                }
            }
            if (reverbActive) {
                val reverb = transitionReverb
                if (reverb != null) {
                    val ramp = ((progress - DesktopPlaybackEngine.REVERB_START) / (1f - DesktopPlaybackEngine.REVERB_START)).coerceIn(0f, 1f) * DesktopPlaybackEngine.REVERB_SEND
                    // Only fed once the ramp opens, so the tail is of the outgoing's exit, not a
                    // wash of its whole fade; afterwards it rings from the combs' own feedback.
                    if (ramp > 0f) fxSend += reverb.process(channel, leaving) * ramp
                }
            }
            if (textureActive) {
                val texture = transitionTexture
                if (texture != null) {
                    val ramp = ((progress - DesktopPlaybackEngine.TEXTURE_START) / (1f - DesktopPlaybackEngine.TEXTURE_START)).coerceIn(0f, 1f) * DesktopPlaybackEngine.TEXTURE_SEND
                    if (ramp > 0f) fxSend += texture.process(channel, leaving) * ramp
                }
            }
            mixed[index] = ((leaving * out + arriving * into) + fxSend) * trim
            index++
        }
        fadeRemaining -= span
    }
    val progress = ((transitionTotal - fadeRemaining).toFloat() / fadeTotal.coerceAtLeast(1))
    val handoffAt = plan?.let(DesktopTransitionRide::handoffAt) ?: DesktopPlaybackEngine.DISPLAY_SWITCH_AT
    if (!displaySwitched && progress >= handoffAt && fadeRemaining > 0) switchDisplay(incoming)
    if (fadeRemaining <= 0) promoteUpcoming() else publishBlend(playing = true)
    return mixed to count
}

/** Eases a promoted beatmatch stretch back by at most 0.75% on each beat. */
internal fun DesktopPlaybackEngine.advanceTempoEase(track: DesktopPlaybackEngine.Track, outputFrames: Int) {
    if (track.tempoEaseStep <= 0.0 || outputFrames <= 0) return
    track.tempoOutputFrames += outputFrames
    while (track.tempoOutputFrames >= track.tempoEaseNextFrame && track.tempoRate > 1.0) {
        track.tempoRate = (track.tempoRate - track.tempoEaseStep).coerceAtLeast(1.0)
        track.tempoEaseNextFrame += track.tempoEaseEveryFrames
    }
    if (track.tempoRate <= 1.0001) track.tempoRate = 1.0
}

internal fun DesktopPlaybackEngine.promoteUpcoming() {
    val incoming = upcoming ?: return
    val plan = activePlan
    activePlan = null
    transitionEcho = null
    transitionBeatRepeat = null
    transitionReverb = null
    transitionTexture = null
    beatRepeatActive = false
    beatRepeatLatched = false
    reverbActive = false
    textureActive = false
    outgoingFilter.open()
    incomingFilter.open()
    current?.decoder?.close()
    current = incoming
    if (incoming.tempo != null && incoming.tempoRate > 1.0) {
        val steps = ceil((incoming.tempoRate - 1.0) / DesktopPlaybackEngine.TEMPO_STEP_PER_BEAT).toInt().coerceAtLeast(1)
        incoming.tempoEaseStep = (incoming.tempoRate - 1.0) / steps
        incoming.tempoEaseEveryFrames = (
            (plan?.beatSeconds ?: 0.0).takeIf { it > 0.0 } ?: DesktopPlaybackEngine.EASE_FALLBACK_SECONDS
            ).times(sink.format.sampleRate).toLong().coerceAtLeast(1L)
        incoming.tempoEaseNextFrame = incoming.tempoOutputFrames + incoming.tempoEaseEveryFrames
    }
    // The equalisers swap with the tracks they belong to. The incoming one has been filtering
    // this track for the whole crossfade, and its sections — a 60 Hz shelf above all — are
    // ringing with that audio; handing the track over to the other one instead would hand it
    // the outgoing track's history at the seam.
    val promoted = equalizerIncoming
    equalizerIncoming = equalizer
    equalizer = promoted
    // Whichever is now idle starts the next incoming track clean.
    equalizerIncoming.reset()
    upcoming = null
    nextSong = null
    fadeRemaining = 0
    speedProcessor?.reset()
    // Where the incoming track really is, not where it starts. Published as
    // its start left the scrubber and the lyrics a whole fade behind the
    // audio, which only a manual seek could put right.
    // Less what is still queued in the sink: [playhead] restarts from the played-frame count
    // here, so the queued audio — this track's — is counted again as it plays out.
    val handoverUs = incoming.startUs + incomingElapsedUs() - queuedSourceUs(deckRate(incoming))
    resetPlayhead(incoming, handoverUs)
    DesktopTrackLog.log(
        "transition complete: '${incoming.song.title}' resumes at " +
            "${"%.1f".format(handoverUs / 1_000_000.0)}s " +
            "(cued ${"%.1f".format(incoming.startUs / 1_000_000.0)}s " +
            "+ ${"%.1f".format(incomingElapsedUs() / 1_000_000.0)}s blended)",
    )
    publishTrack(incoming, isPlaying = !paused, positionUs = handoverUs)
    incomingSourceFrames = 0.0
    val announced = displaySwitched
    endBlend()
    nextDeckOpenId = null
    blendActive = false
    if (!announced) onCrossfaded(incoming.song)
}

/**
 * Moves the player onto the incoming song halfway through the blend: its title, its
 * artwork, its position — and the app's queue, through [onCrossfaded]. The audio is
 * untouched and keeps blending to the end; [promoteUpcoming] then only retires the
 * outgoing decoder.
 */
internal fun DesktopPlaybackEngine.switchDisplay(incoming: DesktopPlaybackEngine.Track) {
    synchronized(blendLock) { displaySwitched = true }
    DesktopTrackLog.log("blend midpoint: showing '${incoming.song.title}'")
    publishTrack(incoming, isPlaying = !paused, positionUs = incomingHeardUs(incoming))
    onCrossfaded(incoming.song)
}

/**
 * Clears everything a blend leaves behind — the scrubber's beat, the switched display — and
 * carries out a [prepareNext] that arrived while it ran. Called however the blend ended.
 */
internal fun DesktopPlaybackEngine.endBlend() {
    DesktopPlayerSettings.smartMixBlend.value = null
    var had = false
    var next: Song? = null
    synchronized(blendLock) {
        displaySwitched = false
        had = hasDeferredNext
        next = deferredNext
        hasDeferredNext = false
        deferredNext = null
    }
    if (had) prepareNext(next)
}

/** Source time of audio written to the sink but not yet heard. */
internal fun DesktopPlaybackEngine.queuedSourceUs(deckRate: Double = 1.0): Long {
    val rate = sink.format.sampleRate
    if (rate <= 0) return 0L
    val queued = (framesWritten - sink.framesPlayed()).coerceAtLeast(0L)
    return (queued * 1_000_000L / rate * playbackSpeed * deckRate).toLong()
}

/** Where in the incoming track the listener is right now, mid-blend. */
internal fun DesktopPlaybackEngine.incomingHeardUs(incoming: DesktopPlaybackEngine.Track): Long =
    (incoming.startUs + incomingElapsedUs() - queuedSourceUs(deckRate(incoming))).coerceAtLeast(incoming.startUs)

/**
 * Tells the shared scrubber where the blend's beats fall — see Android's
 * `CrossfadeController.publishBlend`, whose rules this follows: the grid of whichever song is
 * the louder, placed against what is heard rather than what is decoded, and only re-sent when
 * it has moved further than a tick's jitter.
 */
internal fun DesktopPlaybackEngine.publishBlend(playing: Boolean) {
    if (!automixEnabled) return
    val track = current ?: return
    val incoming = upcoming ?: return
    val last = DesktopPlayerSettings.smartMixBlend.value
    if (last != null && !playing && !last.playing) return
    val listenerSpeed = playbackSpeed.toDouble().takeIf { it > 0.0 } ?: 1.0
    val outgoingHeardUs = _state.value.let { state ->
        if (state.song?.videoId == track.song.videoId) state.positionMs * 1_000 else null
    } ?: outgoingHeardUs()
    val sides = listOf(
        Triple(analyzer.analysisFor(track.song.videoId), outgoingHeardUs, listenerSpeed * track.tempoRate),
        Triple(analyzer.analysisFor(incoming.song.videoId), incomingHeardUs(incoming), listenerSpeed * incoming.tempoRate),
    ).let { if (displaySwitched) it.reversed() else it }
    val side = sides.firstOrNull { (analysis, _, _) -> analysis.beatInterval > 0.0 || analysis.bpm > 0.0 }
    var beatMs = 0f
    var anchor = 0L
    if (side != null) {
        val (analysis, heardUs, speed) = side
        val beat = if (analysis.beatInterval > 0.0) analysis.beatInterval else 60.0 / analysis.bpm
        val sinceBeat = ((heardUs / 1_000_000.0 - analysis.firstBeat) % beat + beat) % beat
        beatMs = (beat * 1000.0 / speed).toFloat()
        anchor = System.nanoTime() - (sinceBeat / speed * 1e9).toLong()
    }
    if (last != null && last.playing == playing && sameGrid(last, beatMs, anchor)) return
    DesktopPlayerSettings.smartMixBlend.value = MixBlend(beatMs = beatMs, beatAnchorNanos = anchor, playing = playing)
}

/** The outgoing track's heard position, from the sink's clock — [publishPosition]'s sum. */
internal fun DesktopPlaybackEngine.outgoingHeardUs(): Long = playhead.at(sink.framesPlayed())

internal fun DesktopPlaybackEngine.sameGrid(last: MixBlend, beatMs: Float, anchor: Long): Boolean {
    if (beatMs <= 0f || last.beatMs <= 0f) return beatMs <= 0f && last.beatMs <= 0f
    if (kotlin.math.abs(beatMs - last.beatMs) > beatMs * 0.005f) return false
    val beatNanos = (beatMs * 1_000_000.0).toLong().coerceAtLeast(1L)
    val offset = Math.floorMod(anchor - last.beatAnchorNanos, beatNanos)
    return minOf(offset, beatNanos - offset) <= DesktopPlaybackEngine.ANCHOR_TOLERANCE_NANOS
}

/**
 * Starts a skip-mix on the audio thread: the already-open [upcoming] deck blends in over the
 * remaining seconds, capped at the requested length, instead of the outgoing track cutting. The
 * request is gated in [beginSkipMix], which only queues it when the incoming deck is open and no
 * blend is running; this just builds the forced plan the shared [armIncomingBlend] arms with.
 */
internal fun DesktopPlaybackEngine.startSkipMix(fadeSeconds: Int) {
    val outgoing = current ?: return
    val incoming = upcoming ?: return
    if (fadeRemaining > 0) return
    val positionMs = _state.value.positionMs
    val remainingOutMs = (outgoing.decoder.durationUs ?: 0L).let { if (it > 0) it / 1_000 - positionMs else Long.MAX_VALUE }
    val remainingInMs = incoming.decoder.durationUs?.let { it / 1_000 } ?: Long.MAX_VALUE
    val fade = fadeSeconds.toDouble()
        .coerceAtMost(remainingOutMs / 1000.0)
        .coerceAtMost(remainingInMs / 1000.0)
        .coerceAtLeast(2.0)
    val nowSec = positionMs / 1000.0
    val plan = TransitionPlan(
        shouldStart = true,
        transitionStart = nowSec,
        transitionEnd = nowSec + fade,
        fadeSeconds = fade,
        transitionStyle = TransitionStyle.EQUAL_POWER,
    )
    DesktopTrackLog.log("skip-mix into '${incoming.song.title}': ${"%.1f".format(fade)}s")
    armIncomingBlend(incoming, plan)
}

/** Asks for a track to be analysed, if Automix is on and there is anything to analyse. */
internal fun DesktopPlaybackEngine.requestAnalysis(track: DesktopPlaybackEngine.Track) {
    if (!automixEnabled) return
    val seconds = (track.decoder.durationUs ?: 0L) / 1_000_000.0
    val known = seconds.takeIf { it > 0 }
        ?: (track.song.durationText.durationSeconds())
    analyzer.request(track.song, track.stream, known)
}

/** Measures the pair around the playhead — the playing track first, then the one after it. */
internal fun DesktopPlaybackEngine.requestAnalysisAround(
    track: DesktopPlaybackEngine.Track,
    positionMs: Long = Long.MAX_VALUE,
) {
    if (!automixEnabled) return
    val durationMs = (track.decoder.durationUs ?: 0L) / 1_000L
    if (durationMs !in 1L until DesktopPlaybackEngine.ANALYSIS_SHORT_TRACK_MS &&
        positionMs < DesktopPlaybackEngine.ANALYSIS_START_DELAY_MS
    ) {
        return
    }
    val next = upcoming
    // A track held back from read-ahead has no decoder yet, but is measured all the same.
    val held = if (next == null) nextSong else null
    if (track.song.isVideoOrigin || next?.song?.isVideoOrigin == true || held?.isVideoOrigin == true) return
    requestAnalysis(track)
    next?.let(::requestAnalysis)
    held?.let { analyzer.request(it, nextLocalStream, it.durationText.durationSeconds()) }
}

/** How much of the incoming track the blend has already played, in source time. */
internal fun DesktopPlaybackEngine.incomingElapsedUs(): Long =
    (incomingSourceFrames * 1_000_000.0 / sink.format.sampleRate.coerceAtLeast(1)).toLong()

/**
 * Matches Android's Automix signal: a plain equal-power fallback is still a crossfade, but it
 * does not light the Automix animation unless analysis changed the style, cue or tempo.
 */
internal fun DesktopPlaybackEngine.isSmartMixInProgress(): Boolean {
    val plan = activePlan ?: return false
    return automixEnabled && fadeRemaining > 0 && (
        plan.transitionStyle == TransitionStyle.DJ_BLEND ||
            plan.transitionStyle == TransitionStyle.DJ_FILTER ||
            plan.incomingCueTime > 0.0 ||
            plan.incomingPlaybackRate != 1.0
        )
}

/** Both halves of the next transition, for the player's Automix line. */
internal fun DesktopPlaybackEngine.analysisStatus(track: DesktopPlaybackEngine.Track): SmartAnalysis = SmartAnalysis(
    current = analyzer.stateFor(track.song.videoId),
    next = analyzer.stateFor(upcoming?.song?.videoId ?: nextSong?.videoId.orEmpty()),
)

internal fun DesktopPlaybackEngine.maybeStartCrossfade(track: DesktopPlaybackEngine.Track, positionMs: Long) {
    if (track.bitPerfectActive) return
    val incoming = upcoming
    if (incoming == null) {
        // A next track not open yet — held back from read-ahead, or still resolving — is
        // still planned for on its catalogue length, so the marker shows from the start of the
        // song rather than only once the incoming deck is open.
        val held = nextSong
        val duration = (track.decoder.durationUs ?: 0L) / 1_000
        if (held == null || duration <= 0) {
            _state.update { it.copy(transitionWindow = null) }
            return
        }
        val nextMs = (held.durationText.durationSeconds() * 1_000).toLong()
        val plan = transitionPlan(track, held, nextMs, positionMs, duration)
        publishTransitionWindow(track, plan, duration)
        armAddonUpcoming(held, plan, positionMs, duration)
        return
    }
    if (fadeRemaining > 0) return
    val duration = (track.decoder.durationUs ?: return) / 1_000
    if (duration <= 0) return

    val plan = transitionPlan(track, incoming.song, (incoming.decoder.durationUs ?: 0L) / 1_000, positionMs, duration)
    publishTransitionWindow(track, plan, duration)

    if (!plan.shouldStart || plan.blocked) return
    armIncomingBlend(incoming, plan)
}

/**
 * Open the blend that is already armed on both decks. Shared by the position-gated planner and
 * by a manual skip that asks to mix now: the only difference is which [TransitionPlan] is handed
 * in, so both routes get the same cue, tempo, echo and texture arming.
 */
internal fun DesktopPlaybackEngine.armIncomingBlend(incoming: DesktopPlaybackEngine.Track, plan: TransitionPlan) {
    val seconds = plan.fadeSeconds.takeIf { it > 0 } ?: return
    // A planned transition says where the incoming track should be entered, which is the whole
    // difference between Automix and a crossfade.
    if (plan.incomingCueTime > 0) {
        val cueUs = (plan.incomingCueTime * 1_000_000).toLong()
        incoming.decoder.seek(cueUs)
        // The track now begins here, and every position reported for it is measured from it.
        // Left at zero, the scrubber and the lyrics ran the whole cue behind the audio for the
        // rest of the track — which only a manual seek could put right.
        incoming.startUs = cueUs
    }
    DesktopTrackLog.log(
        "transition into '${incoming.song.title}': ${"%.1f".format(seconds)}s" +
            ", ${plan.transitionStyle}" +
            (if (plan.transitionBeats > 0) ", ${plan.transitionBeats} beats" else "") +
            (if (plan.incomingCueTime > 0) ", cued at ${"%.1f".format(plan.incomingCueTime)}s" else ""),
    )
    fadeTotal = (seconds * sink.format.sampleRate * sink.format.channels).toInt()
    val echoTail = (echoTailSeconds(plan.echoSeconds) * sink.format.sampleRate * sink.format.channels).toInt()
    // The beat-roll and reverb-tail are the subtler alternative to a planned echo, so they only
    // arm on a smart DJ transition the planner gave no echo to, and never stack with one.
    val djStyle = plan.transitionStyle == TransitionStyle.DJ_BLEND ||
        plan.transitionStyle == TransitionStyle.DJ_FILTER
    val noEcho = plan.echoSeconds <= 0.0
    beatRepeatActive = noEcho && djStyle && plan.beatSeconds > 0.0 && plan.transitionBeats >= 4
    reverbActive = noEcho && djStyle
    val textureKind = if (noEcho && djStyle) chooseTexture(plan) else TransitionTexture.NONE
    textureActive = textureKind != TransitionTexture.NONE
    beatRepeatLatched = false
    transitionBeatRepeat = if (beatRepeatActive) {
        val division = if (plan.beatSeconds < DesktopPlaybackEngine.EIGHTH_NOTE_MAX_BEAT_SECONDS) 2.0 else 1.0
        DesktopTransitionBeatRepeat(sink.format.sampleRate, sink.format.channels)
            .also { it.configure(plan.beatSeconds / division) }
    } else null
    transitionReverb = if (reverbActive) {
        DesktopTransitionReverb(sink.format.sampleRate, sink.format.channels).also { it.reset() }
    } else null
    transitionTexture = if (textureActive) {
        newTexture(textureKind, sink.format.sampleRate, sink.format.channels).also { it.reset() }
    } else null
    val fxTail = (
        (if (beatRepeatActive) DesktopPlaybackEngine.ROLL_TAIL_SECONDS else 0.0) +
            (if (reverbActive) DesktopPlaybackEngine.REVERB_TAIL_SECONDS else 0.0) +
            (if (textureActive) DesktopPlaybackEngine.TEXTURE_TAIL_SECONDS else 0.0)
        ).let { (it * sink.format.sampleRate * sink.format.channels).toInt() }
    transitionTotal = fadeTotal + echoTail + fxTail
    fadeRemaining = transitionTotal
    incomingSourceFrames = 0.0
    activePlan = plan
    incoming.tempo = if (plan.incomingPlaybackRate > 1.0001) {
        DesktopTempoBuffer(sink.format.channels, sink.format.sampleRate).also {
            it.speed = plan.incomingPlaybackRate.toFloat()
        }
    } else null
    incoming.tempoRate = plan.incomingPlaybackRate.coerceAtLeast(1.0)
    transitionEcho = if (plan.echoSeconds > 0.0) {
        DesktopTransitionEcho(sink.format.sampleRate, sink.format.channels).also { it.configure(plan.echoSeconds) }
    } else null
    outgoingFilter.flush()
    incomingFilter.flush()
    blendActive = true
}

/**
 * Which texture the outgoing tail gets for this plan, read from what the planner already knows
 * about the pair rather than from a user choice — one effect is applied per transition, never a
 * stack. Fast, sparse material takes the bit-crush; a tempo gap between the two grids takes the
 * phaser's whoosh to bridge it; slow, sustained material takes the vibrato's pitch sway; two
 * vocals singing over each other take the stereo spread to pull them apart. The flanger is the
 * default when nothing more specific applies.
 */
internal fun DesktopPlaybackEngine.chooseTexture(plan: TransitionPlan): TransitionTexture {
    val bpm = plan.outgoingBpm
    if (bpm <= 0.0) return TransitionTexture.FLANGER
    val gap = kotlin.math.abs(plan.incomingBpm - plan.outgoingBpm)
    return when {
        plan.vocalOverlap >= 0.5 -> TransitionTexture.STEREO
        bpm >= 128.0 && plan.vocalOverlap <= 0.15 -> TransitionTexture.CRUSH
        gap > 4.0 -> TransitionTexture.PHASER
        bpm < 95.0 -> TransitionTexture.VIBRATO
        else -> TransitionTexture.FLANGER
    }
}

internal fun DesktopPlaybackEngine.newTexture(
    kind: TransitionTexture,
    sampleRate: Int,
    channels: Int,
): DesktopTransitionTexture = when (kind) {
    TransitionTexture.CRUSH -> DesktopTransitionCrush(sampleRate, channels)
    TransitionTexture.PHASER -> DesktopTransitionPhaser(sampleRate, channels)
    TransitionTexture.VIBRATO -> DesktopTransitionVibrato(sampleRate, channels)
    TransitionTexture.STEREO -> DesktopTransitionStereo(sampleRate, channels)
    else -> DesktopTransitionFlanger(sampleRate, channels)
}

/** The marker on the scrubber, showing where the mix will happen before it happens. */
internal fun DesktopPlaybackEngine.publishTransitionWindow(
    track: DesktopPlaybackEngine.Track,
    plan: TransitionPlan,
    duration: Long,
) {
    val status = analysisStatus(track)
    val markable = !plan.blocked &&
        plan.markerVisible &&
        status.current == TrackAnalysisState.ANALYSED &&
        status.next in DesktopPlaybackEngine.MEASURED_ENOUGH_TO_ENTER_ON
    _state.update {
        it.copy(
            transitionWindow = if (markable) {
                TransitionWindow(
                    start = (plan.transitionStart * 1_000.0 / duration).toFloat().coerceIn(0f, 1f),
                    end = (plan.transitionEnd * 1_000.0 / duration).toFloat().coerceIn(0f, 1f),
                )
            } else {
                null
            },
        )
    }
}

/**
 * Resolves the held-back addon track once the transition into it is [ADDON_ARM_LEAD_MS] away —
 * Android's arming, with a longer lead because an addon is slower to answer than a cache.
 *
 * The plan is made on the next song's catalogue length, since it has no decoder yet; the
 * analysis it reads is already there, measured on YouTube Opus. A track that would not blend
 * is armed the same distance before its end, so the hand-over is still gapless.
 */
internal fun DesktopPlaybackEngine.armAddonUpcoming(
    song: Song,
    plan: TransitionPlan,
    positionMs: Long,
    duration: Long,
) {
    if (awaitingArm.get() !== song) return
    val startMs = if (!plan.blocked && plan.fadeSeconds > 0) {
        (plan.transitionStart * 1_000).toLong()
    } else {
        duration - transitionSecondsFor(song) * 1_000L
    }
    if (startMs - positionMs > DesktopPlaybackEngine.ADDON_ARM_LEAD_MS) return
    // Whichever of this thread and a newer [prepareNext] gets there first owns it.
    if (!awaitingArm.compareAndSet(song, null)) return
    DesktopTrackLog.log(
        "arming '${song.title}' ${"%.1f".format((startMs - positionMs).coerceAtLeast(0) / 1_000.0)}s " +
            "before its transition",
    )
    resolveUpcoming(song, race = true)
}

/** What the shared planner makes of this pair. */
internal fun DesktopPlaybackEngine.transitionPlan(
    track: DesktopPlaybackEngine.Track,
    next: Song,
    nextDurationMs: Long,
    positionMs: Long,
    durationMs: Long,
): TransitionPlan {
    val manualSeconds = crossfadeSeconds
    val smart = automixEnabled
    if (!smart && manualSeconds <= 0) return TransitionPlan()
    return planTransition(
        analysis = analyzer.analysisFor(track.song.videoId),
        nextAnalysis = analyzer.analysisFor(next.videoId),
        currentTrack = track.song.transitionInfo(durationMs),
        nextTrack = next.transitionInfo(nextDurationMs),
        currentTime = positionMs / 1_000.0,
        duration = durationMs / 1_000.0,
        fadeSeconds = if (manualSeconds > 0) manualSeconds.toDouble() else DesktopPlaybackEngine.AUTOMIX_FALLBACK_SECONDS.toDouble(),
        mode = if (smart) CrossfadeMode.SMART else CrossfadeMode.STANDARD,
        advanced = smart,
        // A fixed phrase length only means anything under Automix; a manual
        // crossfade keeps its slider length.
        phraseBars = if (smart) automixPhraseBars else 0,
        // The last/first 30 s window; the phone's planner calls leave it off.
        mixWindow = true,
    )
}
