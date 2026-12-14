package com.music.bitchord.desktop

import com.music.bitchord.data.Http
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.data.model.Song
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Stream resolution, opening, quality-upgrade watching, and version swapping
 * for [DesktopPlaybackEngine].
 */
internal fun DesktopPlaybackEngine.loadInternal(
    song: Song,
    playWhenReady: Boolean,
    excludedSourceId: String? = null,
    startAtMs: Long = 0L,
    /** Why the first attempt failed, when this call is the retry. */
    priorFailure: Throwable? = null,
) {
    resolveJob?.cancel()
    nextResolveJob?.cancel()
    upgradeJob?.cancel()
    commands += DesktopPlaybackEngine.Command.Flush
    searchingBetterFor = null
    incomingSearchingFor = null
    _state.value = DesktopPlaybackState(song = song, volume = volume, isLoading = true)
    resolveJob = scope.launch {
        // Offline/downloaded records carry localPath/localUri. Never silently fall back to online
        // streaming when their file has been deleted from disk; surface the missing-file error.
        val isLocalRecord = song.localPath != null || song.localUri != null
        val localUrl = DesktopDownloadManager.savedFile(song)?.toAbsolutePath()?.toString()
        val qualityMode = DesktopMusicSources.ceiling(audioQuality)
        val preCached = if (localUrl == null && !isLocalRecord && excludedSourceId == null) {
            DesktopStreamPreCache.cachedStreamFor(song, qualityMode)
        } else {
            null
        }
        val resolved = if (localUrl != null) {
            Result.success(DesktopLiveResolution(DesktopStream(localUrl)))
        } else if (isLocalRecord) {
            Result.failure(IllegalStateException("Downloaded or local audio file no longer exists on disk"))
        } else if (preCached != null) {
            DesktopTrackLog.log("pre-cache hit: playing '${song.title}' from local cache")
            Result.success(DesktopLiveResolution(preCached))
        } else {
            // Free bandwidth for immediate playback before starting a live resolve.
            DesktopStreamPreCache.cancelActive()
            DesktopMusicSources.resolveLive(song, audioQuality, excludedSourceId)
        }
        resolved.fold(
            onSuccess = { live ->
                val opened = openTrack(song, live.stream, startAtMs)
                opened.fold(
                    onSuccess = { track ->
                        searchingBetterFor = song.videoId.takeIf { live.pendingSubstitute != null }
                        commands += DesktopPlaybackEngine.Command.Start(track, playWhenReady)
                        live.pendingSubstitute?.let { watchForUpgrade(song, it) }
                    },
                    onFailure = { failure -> retryAfterFailure(song, playWhenReady, live.stream, failure) },
                )
            },
            onFailure = { failure ->
                val reported = priorFailure ?: failure
                val mode = DesktopMusicSources.ceiling(audioQuality)
                val isNotFound = reported is DesktopStrictQualityException &&
                    reported.reason == DesktopStrictQualityException.Reason.SOURCE_NOT_FOUND
                DesktopTrackLog.log(
                    "playback failed for '${song.title}' (${mode.name}): ${reported.javaClass.simpleName}: ${reported.message}",
                )
                _state.value = DesktopPlaybackState(
                    song = song,
                    volume = volume,
                    error = DesktopPlaybackErrorFormatter.format(reported, mode),
                    errorIsSourceNotFound = isNotFound,
                )
            },
        )
    }
}

/** Opens a decoder on [stream], off the audio thread. */
internal suspend fun DesktopPlaybackEngine.openTrack(
    song: Song,
    stream: DesktopStream,
    startAtMs: Long,
): Result<DesktopPlaybackEngine.Track> = withContext(Dispatchers.IO) {
    val isRemoteStream = stream.isRemoteHttp()
    val qualityMode = DesktopMusicSources.ceiling(audioQuality)
    val cacheSlot = if (isRemoteStream && stream.transport == null) {
        DesktopStreamPreCache.openForPlayback(
            videoId = song.videoId,
            quality = qualityMode,
            windowBytes = DesktopAudioDecoder.AUDIO_RANGE_WINDOW_BYTES,
            meta = DesktopStreamPreCacheStore.EntryMeta.from(stream),
        )
    } else {
        null
    }
    val decoder = DesktopAudioDecoder()
    var handedToDecoder = false
    try {
        decoder.open(
            url = stream.url,
            headers = stream.headers,
            // Float throughout: the processors work in it and the sink converts once, at the
            // end.
            requested = DesktopPcmFormat(44_100, 2, bytesPerSample = 4, isFloat = true),
            windowed = stream.windowedReads || cacheSlot != null,
            transport = stream.transport,
            preserveSourcePcm = bitPerfectMode.isEnabled && !stream.isDolbyAtmos,
            cacheSlot = cacheSlot,
        ).also {
            handedToDecoder = true
        }.map {
            cacheSlot?.updateMeta(mergedCacheMeta(stream, decoder.measuredFormat))
            if (startAtMs > 0) decoder.seek(startAtMs * 1_000)
            // From here the decoder belongs to its own read-ahead thread: the audio thread only
            // ever takes what has already been decoded, so a slow network read is not a gap.
            val aheadSeconds = if (isRemoteStream) {
                DesktopDecodeAhead.REMOTE_AHEAD_SECONDS
            } else {
                DesktopDecodeAhead.AHEAD_SECONDS
            }
            val ahead = DesktopDecodeAhead(
                source = decoder,
                outputFormat = decoder.outputFormat,
                durationUs = decoder.durationUs,
                measuredFormat = decoder.measuredFormat,
                aheadSamples = decoder.outputFormat.sampleRate * decoder.outputFormat.channels * aheadSeconds,
                name = "BitChord-Decode ${song.title.take(24)}",
            )
            val replayGain = resolveLocalReplayGain(song, stream)
            DesktopPlaybackEngine.Track(song, ahead, stream, startAtMs * 1_000, replayGain = replayGain)
        }.onFailure {
            decoder.close()
            if (stream.sourceId == "youtube" || stream.url.contains("googlevideo.com", ignoreCase = true)) {
                StreamResolver.invalidate(stream.url)
            }
        }
    } finally {
        if (!handedToDecoder) {
            runCatching { cacheSlot?.close() }
        }
    }
}

private fun mergedCacheMeta(
    stream: DesktopStream,
    measured: DesktopStreamFormat?,
): DesktopStreamPreCacheStore.EntryMeta {
    val declared = stream.format
    val merged = DesktopStreamFormat(
        codec = measured?.codec ?: declared.codec,
        kbps = measured?.kbps ?: declared.kbps,
        sampleRateHz = measured?.sampleRateHz ?: declared.sampleRateHz,
        bitDepth = measured?.bitDepth ?: declared.bitDepth,
        channels = measured?.channels ?: declared.channels,
        container = measured?.container ?: declared.container,
    )
    return DesktopStreamPreCacheStore.EntryMeta.from(stream.copy(format = merged))
}

private fun resolveLocalReplayGain(song: Song, stream: DesktopStream): ReplayGainInfo? {
    val candidate = stream.url.takeIf { it.isNotBlank() && !it.startsWith("http://", true) && !it.startsWith("https://", true) }
        ?: song.localPath
        ?: return null
    val path = runCatching { Path.of(candidate) }.getOrNull() ?: return null
    if (!Files.isRegularFile(path)) return null
    return DesktopLocalMetadata.replayGainForPath(path)
}

/**
 * A source that cannot actually be decoded is struck off and the track asked for again, once.
 */
internal fun DesktopPlaybackEngine.retryAfterFailure(
    song: Song,
    playWhenReady: Boolean,
    stream: DesktopStream,
    failure: Throwable,
) {
    if (stream.sourceId == "youtube" && retriedYoutubeSongId != song.videoId) {
        retriedYoutubeSongId = song.videoId
        StreamResolver.invalidate(stream.url)
        DesktopTrackLog.log(
            "could not decode '${song.title}' from YouTube Music (${failure.message}); trying another YouTube client",
        )
        loadInternal(song, playWhenReady, excludedSourceId = null, priorFailure = failure)
        return
    }
    if (retryingSongId != song.videoId) {
        retryingSongId = song.videoId
        DesktopTrackLog.log("could not decode '${song.title}' from ${DesktopMusicSources.sourceNameFor(stream)}: ${failure.message}")
        stream.sourceId?.let { refusedSources[song.videoId] = it }
        loadInternal(song, playWhenReady, excludedSourceId = stream.sourceId, priorFailure = failure)
    } else {
        val mode = DesktopMusicSources.ceiling(audioQuality)
        val isNotFound = failure is DesktopStrictQualityException &&
            failure.reason == DesktopStrictQualityException.Reason.SOURCE_NOT_FOUND
        DesktopTrackLog.log(
            "exhausted playback retries for '${song.title}' (${mode.name}): ${failure.javaClass.simpleName}: ${failure.message}",
        )
        _state.value = DesktopPlaybackState(
            song = song,
            volume = volume,
            error = DesktopPlaybackErrorFormatter.format(failure, mode),
            errorIsSourceNotFound = isNotFound,
        )
    }
}

/**
 * The second look: a track that started on YouTube because the other sources were still
 * searching gets swapped once one of them answers.
 */
internal fun DesktopPlaybackEngine.watchForUpgrade(song: Song, pending: Deferred<DesktopStream?>) {
    upgradeJob = scope.launch {
        try {
            if (take(song, runCatching { pending.await() }.getOrNull())) return@launch
            // The live race takes the first copy that beats YouTube, so a slower lossless
            // source can still be searching when a lossy one wins — and a source that failed
            // that minute may answer properly now. Android asks again; so does this.
            repeat(DesktopPlaybackEngine.LOSSLESS_FOLLOW_UPS) {
                val current = _state.value
                if (current.song?.videoId != song.videoId) return@launch
                if (current.streamFormat?.isLossless == true) return@launch
                if (current.streamFormat?.isDolbyAtmos == true) return@launch
                val currentMode = DesktopMusicSources.ceiling(null)
                if (currentMode != DesktopAudioQuality.AUTO && currentMode != DesktopAudioQuality.LOSSLESS) return@launch
                val playing = DesktopStream(url = "", format = current.streamFormat ?: DesktopStreamFormat(), sourceId = current.streamSourceId)
                if (take(song, DesktopMusicSources.upgradeFor(song, playing))) return@launch
            }
            DesktopTrackLog.log("no better copy of '${song.title}' was found")
        } finally {
            // Settled either way: the badge stops saying "upgrading" the moment the search
            // stops, never on a timer.
            // Only this song's: by now the queue may have blended on to another whose own
            // search is still running.
            if (searchingBetterFor == song.videoId) searchingBetterFor = null
            _state.update { if (it.song?.videoId == song.videoId) it.copy(searchingBetter = false) else it }
        }
    }
}

/** Swaps [better] in when it is worth the break, and says whether the question is settled. */
internal suspend fun DesktopPlaybackEngine.take(song: Song, better: DesktopStream?): Boolean {
    if (better == null) return false
    val current = _state.value
    if (current.song?.videoId != song.videoId) return true
    if (!DesktopMusicSources.worthSwapping(better.format, current.streamFormat)) {
        DesktopTrackLog.log(
            "keeping '${song.title}' on what is playing — " +
                "${DesktopMusicSources.sourceNameFor(better)} offered nothing better",
        )
        return false
    }
    DesktopTrackLog.log(
        "upgrading '${song.title}' to ${better.format.summary.ifBlank { "another rendition" }}" +
            " from ${DesktopMusicSources.sourceNameFor(better)}",
    )
    swapStream(song, better, current.positionMs)
    return true
}

/** Re-opens the current track on a different stream, carrying the playhead over. */
internal fun DesktopPlaybackEngine.swapStream(song: Song, stream: DesktopStream, positionMs: Long) {
    scope.launch {
        swapTrackInternal(
            sourceSong = song,
            targetSong = song,
            stream = stream,
            positionMs = positionMs,
            surfaceFailures = true,
        )
    }
}

internal suspend fun DesktopPlaybackEngine.swapTrackInternal(
    sourceSong: Song,
    targetSong: Song,
    stream: DesktopStream,
    positionMs: Long,
    surfaceFailures: Boolean,
): Result<Unit> {
    val sourceStream = activeStream
    val shouldAlign = smartVersionAlignmentEnabled &&
        sourceStream != null &&
        sourceStream.url.isNotBlank() &&
        stream.url.isNotBlank() &&
        DesktopVersionAudioAligner.renditionKey(sourceSong, sourceStream) !=
            DesktopVersionAudioAligner.renditionKey(targetSong, stream)
    if (shouldAlign) {
        DesktopPlayerSettings.versionAlignmentInProgress.value = true
    }
    return try {
        val offsetMs = if (shouldAlign) {
            val result = withTimeoutOrNull(30_000L) {
                DesktopVersionAudioAligner.findOffsetMs(sourceSong, sourceStream, targetSong, stream)
            } ?: 0L
            if (result != 0L) {
                DesktopTrackLog.log("smart audio alignment for '${targetSong.title}': offset=${result}ms")
            }
            result
        } else {
            0L
        }
        if (_state.value.song?.videoId != sourceSong.videoId) {
            return Result.failure(IllegalStateException("Track changed during version switch"))
        }
        val openPosMs = (_state.value.positionMs.coerceAtLeast(positionMs) + offsetMs).coerceAtLeast(0L)
        val opened = openTrack(targetSong, stream, openPosMs)
        opened.fold(
            onSuccess = { track ->
                val latest = _state.value
                if (latest.song?.videoId != sourceSong.videoId) {
                    track.decoder.close()
                    return Result.failure(IllegalStateException("Track changed during version switch"))
                }
                // Resolving, aligning, and opening the better rendition can take a few
                // seconds. Hand it over at the live aligned playhead rather than jumping
                // back to the position at which the swap began.
                val targetPosMs = (latest.positionMs + offsetMs).coerceAtLeast(0L)
                if (kotlin.math.abs(targetPosMs - openPosMs) >= DesktopPlaybackEngine.UPGRADE_RESEEK_THRESHOLD_MS) {
                    track.decoder.seek(targetPosMs * 1_000)
                    track.startUs = targetPosMs * 1_000
                }
                commands += DesktopPlaybackEngine.Command.ReplaceCurrent(track, playWhenReady = latest.isPlaying)
                Result.success(Unit)
            },
            onFailure = { failure ->
                DesktopTrackLog.log(
                    "could not open the copy of '${targetSong.title}' from " +
                        "${DesktopMusicSources.sourceNameFor(stream)}: ${failure.message}",
                )
                if (surfaceFailures) {
                    _state.update {
                        it.copy(
                            error = "Could not switch version: ${failure.message ?: "that copy would not open"}",
                        )
                    }
                }
                Result.failure(failure)
            },
        )
    } finally {
        DesktopPlayerSettings.versionAlignmentInProgress.value = false
    }
}

internal fun DesktopPlaybackEngine.resolveUpcoming(song: Song, local: DesktopStream? = null, race: Boolean = false) {
    nextResolveJob = scope.launch {
        val askedAt = System.nanoTime()
        val resolved: Result<DesktopLiveResolution> = when {
            local != null -> Result.success(DesktopLiveResolution(local))
            race -> DesktopMusicSources.resolveLive(song, audioQuality)
            else -> DesktopMusicSources.resolve(song, audioQuality).map { DesktopLiveResolution(it) }
        }
        resolved.fold(
            onSuccess = { live ->
                openTrack(song, live.stream, startAtMs = 0).fold(
                    onSuccess = { track ->
                        // A newer [prepareNext] may have asked for another track while this one
                        // was resolving.
                        if (nextSong?.videoId != song.videoId) {
                            track.decoder.close()
                            live.pendingSubstitute?.cancel()
                            return@fold
                        }
                        DesktopTrackLog.log(
                            "incoming '${song.title}' ready from ${DesktopMusicSources.sourceNameFor(live.stream)}" +
                                " in ${(System.nanoTime() - askedAt) / 1_000_000}ms",
                        )
                        commands += DesktopPlaybackEngine.Command.Upcoming(track)
                        live.pendingSubstitute?.let { upgradeIncoming(song, track.stream, it) }
                    },
                    onFailure = { failure ->
                        DesktopTrackLog.log("could not open incoming '${song.title}': ${failure.message}")
                        live.pendingSubstitute?.cancel()
                        if (nextSong?.videoId == song.videoId) nextSong = null
                    },
                )
            },
            onFailure = { failure ->
                DesktopTrackLog.log("could not resolve incoming '${song.title}': ${failure.message}")
                if (nextSong?.videoId == song.videoId) nextSong = null
            },
        )
    }
}

/**
 * Swaps in the better copy a raced resolve of the incoming track was still waiting on.
 *
 * Not a child of [nextResolveJob]: the next [prepareNext] cancels that the moment the blend
 * moves the queue on, and by then this answer belongs to the track now playing.
 */
internal fun DesktopPlaybackEngine.upgradeIncoming(song: Song, opened: DesktopStream, pending: Deferred<DesktopStream?>) {
    // The player says "upgrading" for this track from the moment it is shown, mid-blend.
    incomingSearchingFor = song.videoId
    scope.launch {
        val better = runCatching { pending.await() }.getOrNull()
            ?.takeIf { DesktopMusicSources.worthSwapping(it.format, opened.format) }
        if (better == null) {
            settleIncomingSearch(song)
            return@launch
        }
        // Not heard yet: the incoming deck itself is replaced, with nothing to interrupt.
        if (upcoming?.song?.videoId == song.videoId && fadeRemaining <= 0 && !displaySwitched) {
            openTrack(song, better, startAtMs = 0).fold(
                onSuccess = { commands += DesktopPlaybackEngine.Command.ReplaceUpcoming(it) },
                onFailure = { settleIncomingSearch(song) },
            )
            return@launch
        }
        playingUpgrade(song, better)
    }
}

/** The incoming track's search is over without anything for the playing-track upgrade. */
internal fun DesktopPlaybackEngine.settleIncomingSearch(song: Song) {
    if (incomingSearchingFor != song.videoId) return
    incomingSearchingFor = null
    _state.update { if (it.song?.videoId == song.videoId) it.copy(searchingBetter = false) else it }
}

/**
 * Hands a better copy of [song] to the ordinary playing-track upgrade, once the blend into it
 * has finished — [replaceCurrent] refuses anything mid-blend.
 */
internal fun DesktopPlaybackEngine.playingUpgrade(song: Song, better: DesktopStream) {
    scope.launch {
        repeat(DesktopPlaybackEngine.BLEND_WAIT_POLLS) {
            val playing = _state.value.song?.videoId == song.videoId
            if (playing && !displaySwitched && fadeRemaining <= 0) {
                // Handed over: from here the search is the playing track's, and ends with it.
                searchingBetterFor = song.videoId
                if (incomingSearchingFor == song.videoId) incomingSearchingFor = null
                watchForUpgrade(song, CompletableDeferred(better))
                return@launch
            }
            // Skipped past, or never reached.
            if (!playing && upcoming?.song?.videoId != song.videoId) {
                settleIncomingSearch(song)
                return@launch
            }
            delay(DesktopPlaybackEngine.BLEND_WAIT_POLL_MS)
        }
        settleIncomingSearch(song)
    }
}

internal fun DesktopStream.isRemoteHttp(): Boolean =
    url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

internal fun DesktopPlaybackEngine.isStaleRemoteTrack(
    track: DesktopPlaybackEngine.Track,
    nowMs: Long = System.currentTimeMillis(),
): Boolean = track.stream.isRemoteHttp() && nowMs - track.openedAtMs >= DesktopPlaybackEngine.STALE_REMOTE_STREAM_MS

internal fun DesktopPlaybackEngine.recoverRemoteTrack(
    track: DesktopPlaybackEngine.Track,
    resumeAtMs: Long,
    playWhenReady: Boolean,
) {
    paused = true
    runCatching { Http.client.connectionPool.evictAll() }
    if (track.stream.sourceId == "youtube" || track.stream.url.contains("googlevideo.com", ignoreCase = true)) {
        StreamResolver.invalidate(track.stream.url)
    }
    retriedYoutubeSongId = null
    retryingSongId = null
    loadInternal(
        song = track.song,
        playWhenReady = playWhenReady,
        excludedSourceId = refusedSources[track.song.videoId],
        startAtMs = resumeAtMs.coerceAtLeast(0L),
    )
}

internal fun DesktopPlaybackEngine.clearUpcoming() {
    nextSong = null
    nextLocalStream = null
    awaitingArm.set(null)
    commands += DesktopPlaybackEngine.Command.ClearUpcoming
}
