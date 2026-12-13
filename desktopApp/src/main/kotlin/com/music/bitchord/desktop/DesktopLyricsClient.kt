package com.music.bitchord.desktop

import com.music.bitchord.data.lyrics.LrcLib
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsRepository
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.lyrics.withBackgroundVocals
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import java.util.concurrent.ConcurrentHashMap

/** A track's lyrics and which provider they came from, by its label. */
data class DesktopLyrics(val source: String, val lines: List<LyricLine>) {
    val plainText: String get() = lines.joinToString("\n") { it.text }
    val wordSynced: Boolean get() = lines.any(LyricLine::isWordSynced)
}

/**
 * The desktop's lyrics lookup.
 *
 * The providers, the race between them and the parsing are the phone's own
 * [LyricsRepository], shared from `:shared`. What stays here is the desktop's
 * settings — which providers are ticked, in what order, stored by label — and
 * the one source only a desktop has: the words inside a local file.
 */
object DesktopLyricsClient {
    private const val CACHE_TTL_MS = 12L * 60L * 60L * 1_000L

    /** Keys the settings screen writes and this reads. */
    internal const val KEY_SYNCED_LYRICS = "synced_lyrics"
    internal const val KEY_PRIORITIZE_SYLLABLES = "prioritize_syllable_lyrics"
    internal const val KEY_LYRICS_BLUR = "lyrics_blur"
    internal const val KEY_LYRICS_SOURCES = "lyrics_sources"

    /**
     * Which sources have ever been put in front of the listener; see
     * [DesktopPersistence.lyricsEnabledSources].
     */
    internal const val KEY_LYRICS_SOURCES_SEEN = "lyrics_sources_seen"
    internal const val KEY_LYRICS_ORDER = "lyrics_source_order"

    /** One lyric database, as the settings screen needs to describe it. */
    internal data class Source(val name: String, val detail: String, val wordSynced: Boolean)

    /** Every built-in lyric database, in the order it asks them out of the box. */
    internal val sources: List<Source> = LyricsSource.offered.map { Source(it.label, it.detail, it.wordSynced) }

    internal fun extensionSourceName(ext: DesktopInstalledExtension): String = "${ext.displayName} (Extension)"

    internal fun extensionSources(): List<Source> =
        DesktopExtensionSource.enabledLyricsExtensions().map { ext ->
            Source(
                name = extensionSourceName(ext),
                detail = DesktopStrings.format(
                    "d_ext_lyrics_detail",
                    ext.displayName,
                    fallback = "Synced lyrics via %1\$s extension",
                ),
                wordSynced = true,
            )
        }

    internal fun allSources(): List<Source> = sources + extensionSources()

    internal fun extensionForSourceName(name: String): DesktopInstalledExtension? =
        DesktopExtensionSource.enabledLyricsExtensions().firstOrNull {
            extensionSourceName(it).equals(name, ignoreCase = true) ||
                it.displayName.equals(name, ignoreCase = true) ||
                it.id.equals(name, ignoreCase = true)
        }

    /** The sources that will actually be asked, in the order they are asked. */
    internal fun enabledSources(order: List<String>, enabled: Set<String>): List<String> =
        order.filter { it in enabled }

    private class Cached(val createdAt: Long, val result: Result<DesktopLyrics>)

    private val cache = ConcurrentHashMap<String, Cached>()

    /**
     * The track's lyrics from the configured providers — or, with [only], from that one provider,
     * which is how the player's provider picker asks for a specific source's answer.
     *
     * [onSourceStarted] and [onSourceResult] report each provider's race as it runs, so the song
     * menu's provider drawer can show what each one turned up rather than only the winner. They
     * fire off the IO dispatcher and only for a lookup that actually reaches the network — a cache
     * hit or a local file's embedded words return at once and report nothing.
     */
    suspend fun lookup(
        song: Song,
        durationMs: Long = song.durationMillis(),
        only: String? = null,
        onSourceStarted: ((LyricsSource) -> Unit)? = null,
        onSourceResult: ((LyricsSource, Boolean) -> Unit)? = null,
    ): Result<DesktopLyrics> {
        val persistence = DesktopPersistence()
        // Off in Settings means no lookup at all rather than a lookup nobody sees.
        if (!persistence.boolean(KEY_SYNCED_LYRICS, true)) {
            return Result.failure(IllegalStateException("Synced lyrics are switched off"))
        }
        val configuredNames = enabledSources(persistence.lyricsSourceOrder(), persistence.lyricsEnabledSources())
        val askedNames = only?.let { listOf(it) } ?: configuredNames
        val askedBuiltIns = askedNames.mapNotNull(::lyricsSourceNamed)
        val hasOnlyExtension = only != null && extensionForSourceName(only) != null
        // Every source unticked is a state the listener can reach, and it means the same thing as
        // the feature being off.
        if (askedNames.isEmpty() || (only != null && askedBuiltIns.isEmpty() && !hasOnlyExtension)) {
            return Result.failure(IllegalStateException("No lyrics sources are enabled"))
        }

        // The title and artist are part of the key, not just the video id: the
        // player's manual search asks the same track's providers under a typed
        // query, and a cache keyed only on the id would hand back the earlier
        // automatic answer and look as though the search had done nothing.
        val cacheKey = "${song.videoId}|$durationMs|${song.title}|${song.artist}|${only.orEmpty()}"
        cache[cacheKey]?.takeIf { System.currentTimeMillis() - it.createdAt < CACHE_TTL_MS }?.let { return it.result }

        // A downloaded or local file carries its own words; asking servers for a string already
        // on disk is a round trip, and it is why a download showed nothing offline.
        val embedded = if (only == null) embedded(song) else null
        val subsonicLyrics = if (embedded == null && only == null && DesktopOpenSubsonic.parseTrack(song.videoId) != null) {
            DesktopOpenSubsonic.fetchLyrics(song)
        } else {
            null
        }
        val result = if (embedded != null) {
            Result.success(DesktopLyrics("Downloaded", embedded))
        } else if (subsonicLyrics != null) {
            Result.success(subsonicLyrics)
        } else {
            val prioritizeSyllables = persistence.boolean(KEY_PRIORITIZE_SYLLABLES, false)
            val firstBuiltInIdx = askedNames.indexOfFirst { lyricsSourceNamed(it) != null }
            val leadingExtensions = if (firstBuiltInIdx >= 0) {
                askedNames.take(firstBuiltInIdx).mapNotNull(::extensionForSourceName)
            } else {
                askedNames.mapNotNull(::extensionForSourceName)
            }
            val trailingExtensions = if (firstBuiltInIdx >= 0) {
                askedNames.drop(firstBuiltInIdx + 1).mapNotNull(::extensionForSourceName)
            } else {
                emptyList()
            }

            var resolved: DesktopLyrics? = null
            var fallbackExt: DesktopLyrics? = null

            for (ext in leadingExtensions) {
                val lines = DesktopExtensionSource.fetchLyrics(ext, song, durationMs) ?: continue
                val candidate = DesktopLyrics(extensionSourceName(ext), lines)
                if (!prioritizeSyllables || candidate.wordSynced) {
                    resolved = candidate
                    break
                } else if (fallbackExt == null) {
                    fallbackExt = candidate
                }
            }

            if (resolved == null && askedBuiltIns.isNotEmpty()) {
                val found = LyricsRepository.lyrics(
                    videoId = song.videoId,
                    title = song.title,
                    artist = song.artist,
                    durationMs = durationMs,
                    album = song.albumName,
                    sources = askedBuiltIns.toSet(),
                    order = askedBuiltIns,
                    prioritizeSyllableSync = prioritizeSyllables,
                    onSourceStarted = onSourceStarted,
                    onSourceResult = { source, res -> onSourceResult?.invoke(source, res != null) },
                )
                if (found != null) {
                    val candidate = DesktopLyrics(found.source.label, found.lines)
                    if (!prioritizeSyllables || candidate.wordSynced || trailingExtensions.isEmpty()) {
                        resolved = candidate
                    } else if (fallbackExt == null) {
                        fallbackExt = candidate
                    }
                }
            }

            if (resolved == null) {
                for (ext in trailingExtensions) {
                    val lines = DesktopExtensionSource.fetchLyrics(ext, song, durationMs) ?: continue
                    val candidate = DesktopLyrics(extensionSourceName(ext), lines)
                    if (!prioritizeSyllables || candidate.wordSynced) {
                        resolved = candidate
                        break
                    } else if (fallbackExt == null) {
                        fallbackExt = candidate
                    }
                }
            }

            val winner = resolved ?: fallbackExt
            if (winner == null) {
                Result.failure(IllegalStateException("Lyrics unavailable"))
            } else {
                Result.success(winner)
            }
        }
        cache[cacheKey] = Cached(System.currentTimeMillis(), result)
        return result
    }

    /** The words inside the file this track plays from, when it plays from one. */
    private fun embedded(song: Song): List<LyricLine>? {
        val path = song.localPath?.let { runCatching { java.nio.file.Paths.get(it) }.getOrNull() }
            ?: song.localUri?.let { runCatching { java.nio.file.Paths.get(java.net.URI(it)) }.getOrNull() }
            ?: return null
        val raw = DesktopEmbeddedLyrics.read(path) ?: return null
        // The same last pass the network sources get, as on the phone.
        return LrcLib.parseLrc(raw).takeIf { lines -> lines.any { it.text.isNotBlank() } }?.withBackgroundVocals()
    }
}
