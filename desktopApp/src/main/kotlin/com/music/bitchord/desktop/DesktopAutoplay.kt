package com.music.bitchord.desktop

import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.QueueBuilder

/** Most Autoplay-suggested tracks kept queued ahead of the current one at once. */
const val MAX_QUEUED_AUTOPLAY = 10

/** The station that keeps playing when the queue runs out. */
internal object DesktopAutoplay {

    /** The same deterministic party supplier election used by the phone. */
    fun supplierId(party: DesktopListenTogether.State): String? {
        if (!party.inParty) return null
        val host = party.members.firstOrNull { it.isHost && it.connected }?.memberId
        if (party.hostOnlyControl) return host
        return host ?: party.members.asSequence()
            .filter { it.connected }
            .minByOrNull { it.memberId }
            ?.memberId
    }

    fun enabled(party: DesktopListenTogether.State, localPreference: Boolean): Boolean =
        if (party.inParty) party.playback.autoplayEnabled else localPreference

    /** Same re-arm rule as the phone when a queue edit exposes the current track as the tail. */
    fun queueNeedsRefresh(
        enabled: Boolean,
        repeatAll: Boolean,
        currentIndex: Int,
        itemCount: Int,
        loadInProgress: Boolean,
    ): Boolean = enabled &&
        !repeatAll &&
        !loadInProgress &&
        currentIndex >= 0 &&
        currentIndex == itemCount - 1

    /** The YouTube id to seed a station on. */
    suspend fun youtubeSeedFor(song: Song): String? {
        if (DesktopMusicSources.hasYouTubeOriginal(song)) return song.videoId
        val query = DesktopTrackMatcher.queries(song).firstOrNull() ?: return null
        // YouTube specifically, not the configured sources.
        return DesktopSearchClient.search(query, SearchFilter.SONGS)
            .getOrNull()
            ?.mapNotNull { result ->
                when (result) {
                    is SearchResult.Track -> result.song
                    is SearchResult.TopTrack -> result.song
                    is SearchResult.Browse -> null
                }
            }
            ?.let { DesktopTrackMatcher.best(it, song) }
            ?.videoId
    }

    private const val MAX_LOSSLESS_AUTOPLAY = 6

    /** One batch of station tracks to append after [existing]. */
    suspend fun tracksFor(
        existing: List<Song>,
        seedSong: Song,
        limit: Int = MAX_QUEUED_AUTOPLAY,
    ): Result<List<Song>> {
        val strictLossless = DesktopPersistence().audioQuality() == DesktopAudioQuality.LOSSLESS
        val seed = youtubeSeedFor(seedSong)
        val related = if (seed != null) {
            DesktopSearchClient.radio(seed).getOrElse { failure ->
                if (!strictLossless) return Result.failure(failure)
                emptyList()
            }
        } else {
            DesktopTrackLog.log("autoplay: no YouTube match to seed a station on for '${seedSong.title}'")
            emptyList()
        }
        val candidates = if (related.isNotEmpty()) {
            DesktopTrackLog.log("autoplay: station for '${seedSong.title}' offered ${related.size} tracks")
            related
        } else if (strictLossless) {
            DesktopMusicSources.searchAddonStation(seedSong, limit)
        } else {
            return Result.success(emptyList())
        }

        if (!strictLossless) {
            val extra = QueueBuilder.extend(existing, candidates, limit)
            if (extra.isEmpty()) return Result.success(emptyList())
            return Result.success(extra.map { it.copy(queueTier = QueueTier.AUTOPLAY, radioName = seedSong.radioName) })
        }

        // Strict Lossless mode: verify candidates sequentially against enabled lossless addons so
        // every queued autoplay track resolves cleanly without "lossless not found" errors.
        val deduped = QueueBuilder.extend(existing, candidates, candidates.size)
        val targetCount = minOf(limit, MAX_LOSSLESS_AUTOPLAY)
        val maxChecks = minOf(deduped.size, targetCount * 3)
        val verified = ArrayList<Song>(targetCount)
        val seenIds = existing.mapTo(HashSet()) { it.videoId }
        for (candidate in deduped.take(maxChecks)) {
            if (verified.size >= targetCount) break
            val matched = DesktopMusicSources.findStrictLosslessMatch(candidate) ?: continue
            if (!seenIds.add(matched.videoId)) continue
            verified += matched.copy(
                queueTier = QueueTier.AUTOPLAY,
                radioName = seedSong.radioName,
            )
        }
        DesktopTrackLog.log(
            "autoplay (lossless): verified ${verified.size} of $maxChecks candidates for '${seedSong.title}'",
        )
        return Result.success(verified)
    }
}
