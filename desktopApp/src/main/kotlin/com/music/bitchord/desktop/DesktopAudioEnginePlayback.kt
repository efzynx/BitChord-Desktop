package com.music.bitchord.desktop

import kotlinx.coroutines.flow.update

/**
 * Audio-thread playback loop, bit-perfect hardware output, sink configuration,
 * DSP chain, seeking, and state publishing for [DesktopPlaybackEngine].
 */
internal fun DesktopPlaybackEngine.pump() {
    DesktopAudioStability.ensureRenderThreadPriority()
    while (running.get()) {
        runCatching { step() }.onFailure { failure ->
            if (failure is InterruptedException) return
            DesktopTrackLog.log("audio thread recovered from: ${failure.message}")
        }
    }
    closeEverything()
}

internal fun DesktopPlaybackEngine.step() {
    DesktopAudioStability.ensureRenderThreadPriority()
    drainCommands()
    val track = current
    if (track == null || paused) {
        if (paused && !sinkPaused) {
            sink.pause()
            sinkPaused = true
        }
        if (paused && fadeRemaining > 0) publishBlend(playing = false)
        Thread.sleep(20)
        return
    }
    if (!sink.isOpen) {
        if (!reconfigureSink(pauseOnFailure = true) || !sink.isOpen) {
            paused = true
            sinkPaused = true
            Thread.sleep(20)
            return
        }
    }
    sinkPaused = false
    sink.resume()
    if (track.bitPerfectActive) {
        stepBitPerfect(track)
        return
    }

    val block = readCurrent(track)
    val count = currentReadCount
    if (block == null) {
        if (fadeRemaining > 0 && upcoming != null) {
            val channels = sink.format.channels.coerceAtLeast(1)
            val wanted = DesktopPlaybackEngine.MIX_END_PADDING_FRAMES * channels
            if (endPadding.size < wanted) endPadding = FloatArray(wanted)
            java.util.Arrays.fill(endPadding, 0, wanted, 0f)
            val (blended, blendedCount) = blend(track, endPadding, wanted)
            val (stretched, stretchedCount) = stretch(blended, blendedCount)
            play(track, stretched, stretchedCount)
            publishPosition(track)
            return
        }
        finishTrack(track)
        return
    }
    if (count == 0) return

    val (blended, blendedCount) = blend(track, block, count)
    val quiet = silence?.also { it.enabled = skipSilenceEnabled }
    val skippedBefore = quiet?.skippedFrames ?: 0L
    val trimmed = quiet?.process(blended, blendedCount) ?: blended
    val trimmedCount = quiet?.outputCount ?: blendedCount
    val skipped = (quiet?.skippedFrames ?: 0L) - skippedBefore
    val (stretched, stretchedCount) = stretch(trimmed, trimmedCount)
    play(track, stretched, stretchedCount, skipped)
    publishPosition(track)
}

/** Hardware bit-perfect playback loop bypassing EQ, Spatial, Skip Silence, Speed, Automix and gain. */
internal fun DesktopPlaybackEngine.stepBitPerfect(track: DesktopPlaybackEngine.Track) {
    val block = track.decoder.readIntSamples()
    val count = track.decoder.sampleCount
    if (block == null) {
        track.dacConverter?.let { conv ->
            var done = false
            while (!done) {
                if (track.pcmStaging.size < conv.maxOutputBytesFor(64)) {
                    track.pcmStaging = ByteArray(conv.maxOutputBytesFor(64))
                }
                val (bytes, drained) = conv.drain(track.pcmStaging)
                done = drained
                if (bytes > 0) {
                    val written = sink.writePcmBytes(track.pcmStaging, bytes)
                    if (written > 0) {
                        framesWritten += bytes / sink.format.frameBytes.coerceAtLeast(1)
                    }
                }
            }
        }
        finishTrack(track)
        return
    }
    if (count == 0) return

    val byteCount = encodeBitPerfectBlock(track, block, count)
    if (byteCount <= 0) return

    val rate = sink.format.sampleRate
    if (rate > 0) {
        playhead.change(
            frame = framesWritten,
            usPerFrame = 1_000_000.0 / rate,
            skippedUs = 0.0,
        )
    }
    val written = sink.writePcmBytes(track.pcmStaging, byteCount)
    if (written < 0) {
        // Exclusive device disconnected or preempted: fall back to shared output without stopping playback.
        DesktopTrackLog.log("bit-perfect write interrupted; falling back to shared audio output")
        val posUs = playhead.peek(framesWritten)
        track.bitPerfectActive = false
        track.dacConverter = null
        DesktopBitPerfect.publishStatus(
            DesktopBitPerfectStatus(
                active = false,
                sourceBits = track.decoder.outputFormat.validBitsPerSample,
                sourceRateHz = track.decoder.outputFormat.sampleRate,
                fallbackReason = DesktopStrings["bit_perfect_device_lost", "Exclusive device lost"],
            ),
        )
        sink.open(track.decoder.outputFormat.copy(bytesPerSample = precisionBytes(), isFloat = preferFloat))
            .onSuccess {
                sink.gain = volume
                framesWritten = sink.framesPlayed()
                buildChain()
                resetPlayhead(track, posUs)
            }
            .onFailure { err ->
                paused = true
                _state.update { it.copy(isPlaying = false, isLoading = false, error = "No audio output: ${err.message}") }
            }
        return
    }
    framesWritten += byteCount / sink.format.frameBytes.coerceAtLeast(1)
    if (_state.value.awaitingAudio) _state.update { it.copy(awaitingAudio = false) }
    publishPosition(track)
}

internal fun DesktopPlaybackEngine.encodeBitPerfectBlock(
    track: DesktopPlaybackEngine.Track,
    samples: IntArray,
    count: Int,
): Int {
    val conv = track.dacConverter
    if (conv != null) {
        val needed = conv.maxOutputBytesFor(count)
        if (track.pcmStaging.size < needed) track.pcmStaging = ByteArray(needed)
        return conv.process(samples, count, track.pcmStaging)
    }
    val containerBits = sink.format.bytesPerSample * 8
    val needed = count * (containerBits / 8)
    if (track.pcmStaging.size < needed) track.pcmStaging = ByteArray(needed)
    return DesktopBitPerfectPcm.packLeftAligned32(
        samples = samples,
        count = count,
        containerBits = containerBits,
        alsaLsb24 = sink.alsaLsb24,
        out = track.pcmStaging,
    )
}

/**
 * Hands a block to the sink, first telling [playhead] how it maps onto [track]: at what rate,
 * and how much silence was cut ahead of it. Recorded against the frame it starts on, so it
 * takes effect when that frame is heard rather than a queue's length early.
 */
internal fun DesktopPlaybackEngine.play(
    track: DesktopPlaybackEngine.Track,
    samples: FloatArray,
    count: Int,
    skippedFrames: Long = 0L,
) {
    val rate = sink.format.sampleRate
    if (rate > 0) {
        val deck = deckRate(track)
        playhead.change(
            frame = framesWritten,
            usPerFrame = usPerFrame(track),
            // Cut before the listener's stretch, so it is the deck's time, not the speaker's.
            skippedUs = skippedFrames.coerceAtLeast(0L) * 1_000_000.0 / rate * deck,
        )
    }
    sink.write(samples, count)
    framesWritten += count / sink.format.channels.coerceAtLeast(1)
    if (count > 0 && _state.value.awaitingAudio) _state.update { it.copy(awaitingAudio = false) }
}

/** The beatmatch stretch [track] is actually rendered at — [DesktopTempoBuffer]'s clamp included. */
internal fun DesktopPlaybackEngine.deckRate(track: DesktopPlaybackEngine.Track): Double =
    if (track.tempo != null && !track.tempoDrained) track.tempoRate.coerceIn(1.0, 1.1) else 1.0

/** Source time each output frame of [track] covers: the listener's speed times the deck's. */
internal fun DesktopPlaybackEngine.usPerFrame(track: DesktopPlaybackEngine.Track): Double =
    1_000_000.0 / sink.format.sampleRate.coerceAtLeast(1) * playbackSpeed * deckRate(track)

/** Starts [playhead] over: what the speakers are playing right now is [positionUs] of [track]. */
internal fun DesktopPlaybackEngine.resetPlayhead(track: DesktopPlaybackEngine.Track, positionUs: Long) {
    playhead.reset(sink.framesPlayed(), positionUs, usPerFrame(track))
}

/** Reads the playing deck, preserving a tempo buffer inherited from its incoming handoff. */
internal fun DesktopPlaybackEngine.readCurrent(track: DesktopPlaybackEngine.Track): FloatArray? {
    // An eased-out stretch whose held audio has all been played: back on the decoder itself.
    // Left in place, the stretcher went on windowing the track at 1x until it ended — never
    // quite transparent, and heard as the tempo and the pitch never coming back.
    if (track.tempoDrained && track.tempo?.available == 0) {
        track.tempo = null
        track.tempoDrained = false
    }
    val tempo = track.tempo ?: run {
        val block = readSource(track)
        currentReadCount = if (block == null) 0 else sourceReadCount
        return block
    }
    while (tempo.available == 0) {
        val source = readSource(track) ?: run {
            currentReadCount = 0
            return null
        }
        tempo.speed = track.tempoRate.toFloat()
        tempo.push(source, sourceReadCount)
    }
    val block = tempo.take(DesktopPlaybackEngine.DEFAULT_TEMPO_OUTPUT_SAMPLES)
    currentReadCount = tempo.outputCount
    advanceTempoEase(track, currentReadCount / sink.format.channels.coerceAtLeast(1))
    if (track.tempoRate <= 1.0 && !track.tempoDrained) {
        // Nothing more is pushed from here; what the stretcher holds is queued unstretched and
        // the decoder takes over once it has played.
        tempo.finish()
        track.tempoDrained = true
    }
    return block
}

/** Supplies exactly one outgoing block of the incoming deck, retaining any stretched surplus. */
internal fun DesktopPlaybackEngine.readIncoming(track: DesktopPlaybackEngine.Track, wanted: Int): FloatArray? {
    // Always through a buffer, even unstretched. Read raw, the incoming deck gave one decoder
    // block per outgoing block whatever its size: a shorter one (Opus hands over 20ms at a
    // time) left the rest of the mix block silent, and a longer one had its end cut off — the
    // crackle all through an Automix blend. At 1x the buffer is a plain FIFO, and once the
    // track is promoted [readCurrent] drains it and goes back to the decoder.
    val tempo = track.tempo ?: DesktopTempoBuffer(
        sink.format.channels.coerceAtLeast(1),
        sink.format.sampleRate,
    ).also { track.tempo = it }
    while (tempo.available < wanted) {
        val source = readSource(track) ?: break
        tempo.speed = track.tempoRate.toFloat()
        tempo.push(source, sourceReadCount)
    }
    if (tempo.available == 0) {
        incomingReadCount = 0
        return null
    }
    val block = tempo.take(wanted)
    incomingReadCount = tempo.outputCount
    return block
}

/**
 * The next block of [track], at the output stream's rate.
 *
 * The stream is opened at the rate of the track that started it, and a decoder hands over its
 * file's own rate. Mixed in unconverted — the incoming track of every Automix blend whose rate
 * differed — 48 kHz audio on a 44.1 kHz stream plays 8% slow and a semitone and a half flat,
 * and stayed that way for the rest of the track, until Next reopened the stream at its rate.
 * Android never meets it: each of its players has its own output.
 */
internal fun DesktopPlaybackEngine.readSource(track: DesktopPlaybackEngine.Track): FloatArray? {
    val block = track.decoder.readSamples() ?: return null
    val count = track.decoder.sampleCount
    val from = track.decoder.outputFormat.sampleRate
    val to = sink.format.sampleRate
    if (from <= 0 || to <= 0 || from == to) {
        track.converter = null
        sourceReadCount = count
        return block
    }
    val converter = track.converter?.takeIf { it.fromRate == from && it.toRate == to }
        ?: DesktopRateConverter(from, to, sink.format.channels.coerceAtLeast(1)).also {
            DesktopTrackLog.log("converting '${track.song.title}' from $from Hz to the stream's $to Hz")
            track.converter = it
        }
    val converted = converter.process(block, count)
    sourceReadCount = converter.outputCount
    return converted
}

/** Widens one track's samples, unless the audio is Dolby Atmos. */
internal fun DesktopPlaybackEngine.widen(
    widener: DesktopSpatialAudio?,
    track: DesktopPlaybackEngine.Track,
    samples: FloatArray,
    count: Int,
) {
    val processor = widener ?: return
    processor.enabled = spatialEnabled && !track.stream.isDolbyAtmos
    processor.process(samples, count)
}

/** Applies local ReplayGain normalization to float samples when Bit-Perfect is inactive. */
internal fun DesktopPlaybackEngine.applyReplayGain(
    track: DesktopPlaybackEngine.Track,
    samples: FloatArray,
    count: Int,
) {
    if (track.bitPerfectActive || count <= 0) return
    val gain = DesktopReplayGain.computeLinearGain(track.replayGain, replayGainMode)
    if (kotlin.math.abs(gain - 1f) < 0.0005f) return
    for (index in 0 until count) {
        samples[index] *= gain
    }
}

/** The listener's own tuning, applied to one side of the mix. */
internal fun DesktopPlaybackEngine.equalise(processor: DesktopEqualizer, samples: FloatArray, count: Int) {
    processor.setTuning(equalizerEnabled, equalizerCurve, equalizerBalance)
    processor.process(samples, count)
}

internal fun DesktopPlaybackEngine.stretch(samples: FloatArray, count: Int): Pair<FloatArray, Int> {
    val processor = speedProcessor ?: return samples to count
    processor.speed = playbackSpeed
    val out = processor.process(samples, count)
    return out to processor.outputCount
}

/** End of a track. */
internal fun DesktopPlaybackEngine.finishTrack(track: DesktopPlaybackEngine.Track) {
    val playedMs = (playhead.at(sink.framesPlayed()) / 1_000).coerceAtLeast(0L)
    val durationMs = (track.decoder.durationUs ?: 0L) / 1_000
    val interruptedEarly = durationMs <= 0L || playedMs + 5_000L < durationMs
    if (track.stream.isRemoteHttp() &&
        track.decoder.streamFailed &&
        interruptedEarly &&
        midStreamRecoverySongId != track.song.videoId
    ) {
        DesktopTrackLog.log("stream interrupted early at ${playedMs}ms for '${track.song.title}'; refreshing stream")
        midStreamRecoverySongId = track.song.videoId
        current = null
        track.decoder.close()
        recoverRemoteTrack(track, playedMs, playWhenReady = !paused)
        return
    }
    val nextDeck = upcoming
    if (nextDeck != null) {
        if (isStaleRemoteTrack(nextDeck)) {
            nextDeck.decoder.close()
            upcoming = null
            nextSong = null
            nextDeckOpenId = null
        } else {
            promoteUpcoming()
            return
        }
    }
    track.finished = true
    sink.drain()
    current = null
    track.decoder.close()
    _state.update {
        it.copy(isPlaying = false, positionMs = it.durationMs, positionSampledAtNanos = System.nanoTime())
    }
    onEnded()
}

internal fun DesktopPlaybackEngine.drainCommands() {
    while (true) {
        when (val command = commands.poll() ?: return) {
            is DesktopPlaybackEngine.Command.Start -> startTrack(command.track, command.playWhenReady)
            is DesktopPlaybackEngine.Command.ReplaceCurrent -> replaceCurrent(command.track, command.playWhenReady)
            is DesktopPlaybackEngine.Command.Upcoming -> {
                upcoming?.decoder?.close()
                upcoming = command.track
                nextDeckOpenId = command.track.song.videoId
            }
            is DesktopPlaybackEngine.Command.ReplaceUpcoming -> {
                val track = command.track
                if (upcoming?.song?.videoId == track.song.videoId && fadeRemaining <= 0 && !displaySwitched) {
                    DesktopTrackLog.log(
                        "incoming '${track.song.title}' upgraded to " +
                            "${track.stream.format.summary.ifBlank { "another rendition" }} before its transition",
                    )
                    upcoming?.decoder?.close()
                    upcoming = track
                    settleIncomingSearch(track.song)
                } else {
                    // The blend began while it was opening: it is heard on the playing deck instead.
                    track.decoder.close()
                    playingUpgrade(track.song, track.stream)
                }
            }
            is DesktopPlaybackEngine.Command.SeekTo -> performSeek(command.millis)
            is DesktopPlaybackEngine.Command.MixNow -> startSkipMix(command.fadeSeconds)
            DesktopPlaybackEngine.Command.Reconfigure -> reconfigureSink()
            DesktopPlaybackEngine.Command.ClearUpcoming -> {
                upcoming?.decoder?.close()
                upcoming = null
                nextDeckOpenId = null
                val wasBlending = fadeRemaining > 0
                fadeRemaining = 0
                blendActive = false
                if (wasBlending) endBlend()
            }
            DesktopPlaybackEngine.Command.Flush -> {
                current?.decoder?.close()
                current = null
                activeStream = null
                upcoming?.decoder?.close()
                upcoming = null
                nextDeckOpenId = null
                fadeRemaining = 0
                blendActive = false
                sink.flush()
                framesWritten = sink.framesPlayed()
                endBlend()
            }
        }
    }
}

/**
 * Installs a better rendition without treating it as a new queue item.
 *
 * The old full [Command.Flush] path also closed [upcoming]. Analysis is keyed by song id, so
 * Stats for nerds still said both tracks were measured even though the incoming decoder had
 * vanished; with no incoming deck there could be neither a seekbar marker nor an Automix.
 */
internal fun DesktopPlaybackEngine.replaceCurrent(track: DesktopPlaybackEngine.Track, playWhenReady: Boolean) {
    // An upgrade that arrives after the handoff has begun is no longer worth interrupting the
    // audible transition. Keep the running pair intact and retire the unused decoder.
    if (fadeRemaining > 0 || displaySwitched) {
        track.decoder.close()
        return
    }
    sink.flush()
    framesWritten = sink.framesPlayed()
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
    startTrack(track, playWhenReady)
}

internal fun DesktopPlaybackEngine.startTrack(track: DesktopPlaybackEngine.Track, playWhenReady: Boolean) {
    // Never the one being started: a restart of the current track would otherwise close the
    // decoder it is about to read from.
    if (current !== track) current?.decoder?.close()
    current = track
    activeStream = track.stream
    fadeRemaining = 0
    reopeningStreamForBitPerfect = null

    val output = configureSinkForTrack(track, forceReopen = false)
    output.onFailure { failure ->
        paused = true
        DesktopTrackLog.log("audio output failed: ${failure.message}")
        _state.update { it.copy(isPlaying = false, isLoading = false, error = "No audio output: ${failure.message}") }
        return
    }
    framesWritten = sink.framesPlayed()
    buildChain()
    resetPlayhead(track, track.startUs)
    paused = !playWhenReady
    sinkPaused = !playWhenReady
    publishTrack(track, isPlaying = playWhenReady)
}

/** Reopens the output on the current decoder, keeping the track playing. */
internal fun DesktopPlaybackEngine.reconfigureSink(pauseOnFailure: Boolean = false): Boolean {
    val track = current ?: return false
    val positionUs = playhead.peek(framesWritten)
    val wantsIntegerDecode = bitPerfectMode.isEnabled &&
        !track.stream.isDolbyAtmos &&
        (track.decoder.measuredFormat?.isLossless == true || track.stream.format.isLossless)
    if (wantsIntegerDecode && track.decoder.outputFormat.isFloat &&
        reopeningStreamForBitPerfect != track.stream.url
    ) {
        reopeningStreamForBitPerfect = track.stream.url
        swapStream(track.song, track.stream, (positionUs / 1_000).coerceAtLeast(0L))
        return true
    }

    configureSinkForTrack(track, forceReopen = true)
        .onSuccess {
            framesWritten = sink.framesPlayed()
            buildChain()
            // A reopened line counts frames from zero again, so the clock has to be rebased
            // onto wherever the track had got to.
            resetPlayhead(track, positionUs)
            return true
        }
        .onFailure { failure ->
            if (pauseOnFailure) paused = true
            _state.update {
                it.copy(
                    isPlaying = if (pauseOnFailure) false else it.isPlaying,
                    isLoading = false,
                    error = "No audio output: ${failure.message}",
                )
            }
        }
    return false
}

/** Opens either the exclusive Bit-Perfect hardware sink or the shared DSP sink for [track]. */
internal fun DesktopPlaybackEngine.configureSinkForTrack(
    track: DesktopPlaybackEngine.Track,
    forceReopen: Boolean,
): Result<Unit> {
    val decoded = track.decoder.outputFormat
    val selectedId = DesktopAudioDevices.selected.value
    val wantExclusive = bitPerfectMode.isEnabled && track.isBitPerfectCapable
    if (wantExclusive) {
        val needOpen = forceReopen ||
            !sink.isOpen ||
            !sink.isExclusive ||
            !sink.isUsingSelection(selectedId) ||
            (sink.format.sampleRate != decoded.sampleRate && track.dacConverter == null) ||
            sink.format.channels != decoded.channels
        val exclusiveResult = if (needOpen) {
            sink.openExclusive(decoded, decoded.validBitsPerSample, convertForLimitedDac)
        } else {
            val active = DesktopBitPerfect.status.value
            Result.success(
                DesktopExclusiveOpenResult(
                    driver = active.driver ?: sink.exclusiveDriver ?: "Exclusive",
                    deviceName = active.deviceName ?: sink.deviceName ?: "DAC",
                    sampleRateHz = sink.format.sampleRate,
                    outputBits = sink.format.validBitsPerSample,
                    containerBits = sink.format.bytesPerSample * 8,
                    alsaLsb24 = sink.alsaLsb24,
                    exact = sink.format.sampleRate == decoded.sampleRate &&
                        sink.format.validBitsPerSample >= decoded.validBitsPerSample,
                    dacLimited = sink.format.sampleRate != decoded.sampleRate ||
                        sink.format.validBitsPerSample < decoded.validBitsPerSample,
                ),
            )
        }
        if (exclusiveResult.isSuccess) {
            val res = exclusiveResult.getOrThrow()
            track.bitPerfectActive = true
            track.dacConverter = if (res.sampleRateHz != decoded.sampleRate ||
                res.outputBits != decoded.validBitsPerSample
            ) {
                DesktopDacFormatConverter(
                    channels = decoded.channels,
                    inputRate = decoded.sampleRate,
                    outputRate = res.sampleRateHz,
                    validBits = res.outputBits,
                    containerBits = res.containerBits,
                    alsaLsb24 = res.alsaLsb24,
                )
            } else {
                null
            }
            sink.gain = 1f
            upcoming?.decoder?.close()
            upcoming = null
            nextDeckOpenId = null
            fadeRemaining = 0
            blendActive = false
            DesktopBitPerfect.publishStatus(
                DesktopBitPerfectStatus(
                    active = true,
                    driver = res.driver,
                    deviceName = res.deviceName,
                    sampleRateHz = res.sampleRateHz,
                    outputBits = res.outputBits,
                    sourceBits = decoded.validBitsPerSample,
                    sourceRateHz = decoded.sampleRate,
                    exact = res.exact && track.dacConverter == null,
                    dacLimited = res.dacLimited || track.dacConverter != null,
                    fallbackReason = null,
                ),
            )
            return Result.success(Unit)
        }
        val err = exclusiveResult.exceptionOrNull()
        DesktopTrackLog.log("bit-perfect open failed (${err?.message}); falling back to shared output")
        DesktopBitPerfect.publishStatus(
            DesktopBitPerfectStatus(
                active = false,
                sourceBits = decoded.validBitsPerSample,
                sourceRateHz = decoded.sampleRate,
                fallbackReason = err?.message ?: "Exclusive output unavailable",
            ),
        )
    } else {
        DesktopBitPerfect.publishStatus(DesktopBitPerfectStatus())
    }

    track.bitPerfectActive = false
    track.dacConverter = null
    val sharedFormat = decoded.copy(bytesPerSample = precisionBytes(), isFloat = preferFloat)
    val needSharedOpen = forceReopen ||
        !sink.isUsingSelection(selectedId) ||
        !sink.matchesSharedFormat(sharedFormat)
    return if (needSharedOpen) {
        sink.open(sharedFormat).map { sink.gain = volume }
    } else {
        sink.gain = volume
        Result.success(Unit)
    }
}

internal fun DesktopPlaybackEngine.buildChain() {
    speedProcessor = DesktopAudioSpeed(sink.format.channels, sink.format.sampleRate)
    spatial = DesktopSpatialAudio(sink.format.channels, sink.format.sampleRate)
    spatialIncoming = DesktopSpatialAudio(sink.format.channels, sink.format.sampleRate)
    equalizer.configure(sink.format.channels, sink.format.sampleRate)
    equalizerIncoming.configure(sink.format.channels, sink.format.sampleRate)
    silence = DesktopSilenceSkipper(sink.format.channels, sink.format.sampleRate)
        .apply { enabled = skipSilenceEnabled }
    outgoingFilter.configure(sink.format.channels, sink.format.sampleRate)
    incomingFilter.configure(sink.format.channels, sink.format.sampleRate)
}

internal fun DesktopPlaybackEngine.performSeek(millis: Long) {
    // Past the midpoint the listener is looking at — and seeking in — the incoming song, so
    // the blend is finished on the spot and the seek lands on that one.
    if (displaySwitched && upcoming != null) promoteUpcoming()
    val track = current ?: return
    val landed = track.decoder.seek(millis * 1_000)
    // TEMP seek diagnostics.
    DesktopTrackLog.log("seek performed: ${millis}ms on '${track.song.title}' ${if (landed) "ok" else "FAILED"}")
    // The stretcher still holds audio from before the seek, which would play first; and a
    // listener who has moved the playhead is past the handoff, so the ease ends here — as it
    // does on Android.
    track.dropTempo()
    track.dacConverter?.reset()
    sink.flush()
    framesWritten = sink.framesPlayed()
    speedProcessor?.reset()
    spatial?.reset()
    spatialIncoming?.reset()
    // A seek is not a continuous signal, so the filters are cleared rather than left ringing
    // with the audio from before it — a strong band otherwise rings that state out over the
    // first moments of the new position.
    equalizer.reset()
    equalizerIncoming.reset()
    silence?.reset()
    resetPlayhead(track, millis * 1_000)
    // Cleared by [play] once the first of the new position's audio is on its way out.
    _state.update {
        it.copy(
            positionMs = millis,
            positionSampledAtNanos = System.nanoTime(),
            seeks = it.seeks + 1,
            awaitingAudio = true,
        )
    }
}

internal fun DesktopPlaybackEngine.publishTrack(
    track: DesktopPlaybackEngine.Track,
    isPlaying: Boolean,
    positionUs: Long = track.startUs,
) {
    _state.value = DesktopPlaybackState(
        song = track.song,
        isPlaying = isPlaying,
        volume = volume,
        isLoading = false,
        positionMs = positionUs / 1_000,
        positionSampledAtNanos = System.nanoTime(),
        // A track opened, or the playing one replaced, starts the playhead somewhere new.
        seeks = _state.value.seeks + 1,
        durationMs = (track.decoder.durationUs ?: 0L) / 1_000,
        // What the decoder is actually being fed, falling back to declared stream figures for
        // metadata FFmpeg does not populate (such as WebM/Opus bitrate).
        streamFormat = track.decoder.measuredFormat?.mergedWith(track.stream.format) ?: track.stream.format,
        streamSourceId = track.stream.sourceId,
        searchingBetter = track.song.videoId.let { it == searchingBetterFor || it == incomingSearchingFor },
        smartAnalysis = analysisStatus(track),
    )
}

/** Position from what the device has actually rendered, not from what has been decoded. */
internal fun DesktopPlaybackEngine.publishPosition(track: DesktopPlaybackEngine.Track) {
    val format = sink.format
    if (format.sampleRate == 0) return
    if (displaySwitched) {
        val incoming = upcoming ?: return
        val positionMs = incomingHeardUs(incoming) / 1_000
        val sampledAt = System.nanoTime()
        if (_state.value.positionMs / 250 == positionMs / 250) return
        _state.update {
            it.copy(
                positionMs = positionMs,
                positionSampledAtNanos = sampledAt,
                isPlaying = !paused,
                mixing = isSmartMixInProgress(),
            )
        }
        return
    }
    val positionMs = (playhead.at(sink.framesPlayed()) / 1_000).coerceAtLeast(0)
    // Taken with the reading, here on the audio thread: see DesktopPlaybackState.
    val sampledAt = System.nanoTime()
    if (_state.value.song?.videoId != track.song.videoId) return
    requestAnalysisAround(track, positionMs)
    val status = analysisStatus(track)
    // Published when the clock moves *or* when Automix's answer does.
    val moved = _state.value.positionMs / 250 != positionMs / 250
    if (!moved && _state.value.smartAnalysis == status) return
    _state.update {
        it.copy(
            positionMs = positionMs,
            positionSampledAtNanos = sampledAt,
            isPlaying = !paused,
            smartAnalysis = status,
            mixing = isSmartMixInProgress(),
        )
    }

    maybeStartCrossfade(track, positionMs)
}

internal fun DesktopPlaybackEngine.closeEverything() {
    current?.decoder?.close()
    upcoming?.decoder?.close()
    current = null
    upcoming = null
    sink.close()
}

internal fun DesktopPlaybackEngine.precisionBytes(): Int = if (preferFloat) 4 else 2
