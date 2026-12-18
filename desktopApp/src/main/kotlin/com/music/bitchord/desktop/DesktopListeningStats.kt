package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Base64
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences

/** One track's listening inside a month. */
data class DesktopReplayEntry(
    val song: Song,
    val listenedMs: Long,
    val plays: Int,
)

/** A charted artist, album or genre — counted by name, with whatever the credit carried. */
data class DesktopRankedEntry(
    val title: String,
    val subtitle: String?,
    val artworkUrl: String?,
    val browseId: String?,
    val ms: Long,
    val plays: Int,
)

/** The stretches a Replay can cover. Months and years, because that is how the listening is kept. */
enum class DesktopReplayPeriod(val chip: String) {
    THIS_MONTH("This month"),
    THIS_YEAR("This year"),
    ALL_TIME("All time"),
    ;

    fun covers(month: String, today: LocalDate): Boolean = when (this) {
        // Anything migrated from the store that predates monthly buckets.
        THIS_MONTH -> month == YearMonth.from(today).toString()
        THIS_YEAR -> month.startsWith("${today.year}-")
        ALL_TIME -> true
    }
}

/** One month's number-one track inside an annual Replay story. */
data class DesktopMonthTop(
    val month: YearMonth,
    val song: DesktopReplayEntry,
)

/** Everything an annual Replay story needs across a calendar year. */
data class DesktopReplayYearData(
    val year: Int,
    val summary: DesktopReplaySummary = DesktopReplaySummary(),
    val monthTops: List<DesktopMonthTop> = emptyList(),
    val dayMs: Map<LocalDate, Long> = emptyMap(),
    val busiestDaySong: DesktopReplayEntry? = null,
)

data class DesktopReplaySummary(
    val period: DesktopReplayPeriod = DesktopReplayPeriod.ALL_TIME,
    val label: String = "",
    val totalMs: Long = 0L,
    val totalPlays: Int = 0,
    val songs: List<DesktopReplayEntry> = emptyList(),
    val artists: List<DesktopRankedEntry> = emptyList(),
    val albums: List<DesktopRankedEntry> = emptyList(),
    val hourOfDay: List<Long> = List(24) { 0L },
    /** `YYYY-MM-DD` of the day with the most listening. */
    val busiestDay: String? = null,
    val busiestDayMs: Long = 0L,
    val distinctSongs: Int = 0,
    val distinctArtists: Int = 0,
    val distinctAlbums: Int = 0,
    /** The earliest month with anything in it, `YYYY-MM`. */
    val since: String? = null,
) {
    /** One track is enough: a small Replay is a small Replay, and it grows. */
    val isEmpty: Boolean get() = songs.isEmpty()

    val minutes: Long get() = totalMs / 60_000L
    val hours: Long get() = totalMs / 3_600_000L

    val peakHour: Int?
        get() = hourOfDay.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.index
}

/**
 * What has been listened to, kept in monthly buckets so a Replay can be asked for a period.
 *
 * Mirrors Android's `ListeningStats`: per month, the tracks heard with their time and play count,
 * the hour-of-day spread, and the per-day totals that name the busiest day.
 */
object DesktopListeningStats {

    private val preferences: Preferences = Preferences.userRoot().node("com.music.bitchord.desktop.stats")
    private val peerPreferences: Preferences = Preferences.userRoot().node("com.music.bitchord.desktop.stats.peers")
    private val peerJson = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private const val FLUSH_DELAY_MS = 30_000L
    private const val PLAY_COUNT_FLUSH_DELAY_MS = 1_000L
    private var cachedBuckets: LinkedHashMap<String, Bucket>? = null
    private var dirty = false
    private var pendingFlush: ScheduledFuture<*>? = null
    private val flushExecutor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "BitChord-stats-io").apply { isDaemon = true }
    }

    init {
        runCatching {
            Runtime.getRuntime().addShutdownHook(Thread({ flush() }, "BitChord-stats-shutdown"))
        }
    }

    @kotlinx.serialization.Serializable
    data class BackupTrack(
        val songEncoded: String,
        val listenedMs: Long,
        val plays: Int,
    )

    @kotlinx.serialization.Serializable
    data class BackupBucket(
        val month: String,
        val tracks: List<BackupTrack> = emptyList(),
        val hours: List<Long> = emptyList(),
        val days: Map<String, Long> = emptyMap(),
    )

    fun exportBackupBuckets(): List<BackupBucket> = synchronized(lock) {
        bucketsLocked().values.map { bucket ->
            BackupBucket(
                month = bucket.month,
                tracks = bucket.tracks.values.map { entry ->
                    BackupTrack(
                        songEncoded = DesktopPersistence.encodeSongFields(entry.song),
                        listenedMs = entry.listenedMs,
                        plays = entry.plays,
                    )
                },
                hours = bucket.hours.toList(),
                days = bucket.days.toMap(),
            )
        }
    }

    fun importBackupBuckets(imported: List<BackupBucket>) = synchronized(lock) {
        val next = parseBackupBuckets(imported).associateByTo(LinkedHashMap(), Bucket::month)
        cachedBuckets = next
        dirty = true
        flushLocked()
    }

    internal fun parseBackupBuckets(imported: List<BackupBucket>): List<Bucket> =
        imported.mapNotNull { b ->
            val month = b.month.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val bucket = Bucket(month = month)
            b.tracks.forEach { t ->
                val song = DesktopPersistence.decodeSongFields(t.songEncoded) ?: return@forEach
                bucket.tracks[song.videoId] = DesktopReplayEntry(
                    song = song,
                    listenedMs = t.listenedMs.coerceAtLeast(0L),
                    plays = t.plays.coerceAtLeast(0),
                )
            }
            for (h in 0 until minOf(24, b.hours.size)) {
                bucket.hours[h] = b.hours[h].coerceAtLeast(0L)
            }
            b.days.forEach { (day, ms) ->
                if (day.isNotBlank() && ms > 0L) bucket.days[day] = ms
            }
            bucket
        }

    fun setPeerBuckets(deviceId: String, imported: List<BackupBucket>) = synchronized(lock) {
        if (deviceId.isBlank()) return@synchronized
        val currentIds = readPeerIds().toMutableSet()
        if (imported.isEmpty()) {
            DesktopPreferenceChunks.remove(peerPreferences, peerKey(deviceId))
            currentIds.remove(deviceId)
        } else {
            val encoded = peerJson.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(BackupBucket.serializer()),
                imported,
            )
            DesktopPreferenceChunks.write(peerPreferences, peerKey(deviceId), encoded)
            currentIds.add(deviceId)
        }
        DesktopPreferenceChunks.write(peerPreferences, KEY_PEER_IDS, currentIds.joinToString("\n"))
        runCatching { peerPreferences.flush() }
    }

    fun removePeerDevice(deviceId: String) = synchronized(lock) {
        if (deviceId.isBlank()) return@synchronized
        DesktopPreferenceChunks.remove(peerPreferences, peerKey(deviceId))
        val remaining = readPeerIds().filterNot { it == deviceId }
        DesktopPreferenceChunks.write(peerPreferences, KEY_PEER_IDS, remaining.joinToString("\n"))
        runCatching { peerPreferences.flush() }
    }

    fun retainOnlyPeerDevices(activeIds: Set<String>) = synchronized(lock) {
        val current = readPeerIds()
        val dropped = current.filterNot { it in activeIds }
        if (dropped.isEmpty()) return@synchronized
        dropped.forEach { DesktopPreferenceChunks.remove(peerPreferences, peerKey(it)) }
        DesktopPreferenceChunks.write(
            peerPreferences,
            KEY_PEER_IDS,
            current.filter { it in activeIds }.joinToString("\n"),
        )
        runCatching { peerPreferences.flush() }
    }

    fun clearAllPeerBuckets() = synchronized(lock) {
        readPeerIds().forEach { DesktopPreferenceChunks.remove(peerPreferences, peerKey(it)) }
        DesktopPreferenceChunks.remove(peerPreferences, KEY_PEER_IDS)
        runCatching { peerPreferences.flush() }
    }

    fun peerDeviceCount(): Int = synchronized(lock) { readPeerIds().size }

    fun hasPeerDevice(deviceId: String): Boolean = synchronized(lock) {
        deviceId.isNotBlank() && readPeerIds().contains(deviceId)
    }

    private fun readPeerIds(): List<String> = DesktopPreferenceChunks.read(peerPreferences, KEY_PEER_IDS)
        .orEmpty()
        .lineSequence()
        .map(String::trim)
        .filter(String::isNotBlank)
        .distinct()
        .toList()

    private fun readAllPeerBuckets(): List<Bucket> = readPeerIds().flatMap { id ->
        val raw = DesktopPreferenceChunks.read(peerPreferences, peerKey(id)).orEmpty()
        if (raw.isBlank()) return@flatMap emptyList()
        val parsed = runCatching {
            peerJson.decodeFromString(
                kotlinx.serialization.builtins.ListSerializer(BackupBucket.serializer()),
                raw,
            )
        }.getOrDefault(emptyList())
        parseBackupBuckets(parsed)
    }

    private fun peerKey(deviceId: String): String = "peer_$deviceId"

    /** A month's listening. */
    internal data class Bucket(
        val month: String,
        val tracks: MutableMap<String, DesktopReplayEntry> = LinkedHashMap(),
        val hours: LongArray = LongArray(24),
        val days: MutableMap<String, Long> = LinkedHashMap(),
    )

    fun record(song: Song, playedMs: Long, countsAsPlay: Boolean) {
        if (song.videoId.isBlank() || (playedMs <= 0L && !countsAsPlay)) return
        val at = Instant.now().atZone(ZoneId.systemDefault())
        synchronized(lock) {
            val buckets = bucketsLocked()
            val key = YearMonth.from(at).toString()
            val bucket = buckets.getOrPut(key) { Bucket(key) }
            val previous = bucket.tracks[song.videoId]
            bucket.tracks[song.videoId] = DesktopReplayEntry(
                song = mergeSong(previous?.song, song),
                listenedMs = (previous?.listenedMs ?: 0L) + playedMs.coerceAtLeast(0L),
                plays = (previous?.plays ?: 0) + if (countsAsPlay) 1 else 0,
            )
            val added = playedMs.coerceAtLeast(0L)
            bucket.hours[at.hour] += added
            val day = at.toLocalDate().toString()
            bucket.days[day] = (bucket.days[day] ?: 0L) + added
            dirty = true
            scheduleFlushLocked(if (countsAsPlay) PLAY_COUNT_FLUSH_DELAY_MS else FLUSH_DELAY_MS)
        }
    }

    fun flush() = synchronized(lock) { flushLocked() }

    fun flushAsync() {
        runCatching { flushExecutor.execute(::flush) }
    }

    fun summary(period: DesktopReplayPeriod = DesktopReplayPeriod.ALL_TIME): DesktopReplaySummary =
        synchronized(lock) { summarise(bucketsLocked().values.toList() + readAllPeerBuckets(), period, LocalDate.now()) }

    fun year(year: Int): DesktopReplayYearData =
        synchronized(lock) { yearFromBuckets(bucketsLocked().values.toList() + readAllPeerBuckets(), year) }

    internal fun yearFromBuckets(buckets: List<Bucket>, year: Int): DesktopReplayYearData {
        val today = LocalDate.of(year, 12, 31)
        val summary = summarise(buckets, DesktopReplayPeriod.THIS_YEAR, today).copy(label = year.toString())
        val yearBuckets = buckets.filter { it.month.startsWith("$year-") }

        val monthTops = yearBuckets
            .groupBy { it.month }
            .entries
            .mapNotNull { (monthKey, grouped) ->
                val ym = runCatching { YearMonth.parse(monthKey) }.getOrNull() ?: return@mapNotNull null
                val mergedTracks = grouped.flatMap { it.tracks.values }
                    .groupBy { it.song.videoId }
                    .map { (_, plays) ->
                        DesktopReplayEntry(
                            song = plays.map(DesktopReplayEntry::song).reduce { a, b -> mergeSong(a, b) },
                            listenedMs = plays.sumOf(DesktopReplayEntry::listenedMs),
                            plays = plays.sumOf(DesktopReplayEntry::plays),
                        )
                    }
                val top = mergedTracks.maxByOrNull(DesktopReplayEntry::listenedMs) ?: return@mapNotNull null
                DesktopMonthTop(month = ym, song = top)
            }
            .sortedBy { it.month }

        val dayMs = LinkedHashMap<LocalDate, Long>()
        yearBuckets.forEach { bucket ->
            bucket.days.forEach { (dayStr, ms) ->
                if (ms > 0L) {
                    val date = runCatching { LocalDate.parse(dayStr) }.getOrNull()
                    if (date != null && date.year == year) {
                        dayMs[date] = (dayMs[date] ?: 0L) + ms
                    }
                }
            }
        }

        val busiestMonthKey = summary.busiestDay?.take(7)
        val busiestDaySong = busiestMonthKey?.let { key ->
            monthTops.firstOrNull { it.month.toString() == key }?.song
        } ?: summary.songs.firstOrNull()

        return DesktopReplayYearData(
            year = year,
            summary = summary,
            monthTops = monthTops,
            dayMs = dayMs,
            busiestDaySong = busiestDaySong,
        )
    }

    /** Everything recorded, thrown away. */
    fun clear() = synchronized(lock) {
        pendingFlush?.cancel(false)
        pendingFlush = null
        cachedBuckets = LinkedHashMap()
        dirty = false
        DesktopPreferenceChunks.write(preferences, KEY_BUCKETS, "")
        DesktopPreferenceChunks.write(preferences, KEY_ENTRIES, "")
    }

    private fun bucketsLocked(): LinkedHashMap<String, Bucket> {
        cachedBuckets?.let { return it }
        return read().associateByTo(LinkedHashMap(), Bucket::month).also { cachedBuckets = it }
    }

    private fun scheduleFlushLocked(delayMs: Long) {
        val current = pendingFlush
        if (delayMs <= PLAY_COUNT_FLUSH_DELAY_MS && current != null && !current.isDone) {
            current.cancel(false)
            pendingFlush = null
        }
        if (pendingFlush == null || pendingFlush?.isDone == true) {
            pendingFlush = flushExecutor.schedule(::flush, delayMs, TimeUnit.MILLISECONDS)
        }
    }

    private fun flushLocked() {
        pendingFlush?.cancel(false)
        pendingFlush = null
        if (!dirty) return
        val buckets = cachedBuckets ?: return
        write(buckets.values.toList())
        dirty = false
    }

    /**
     * The aggregation, apart from where the buckets came from.
     *
     * Split out so it can be checked without a store: the real one is the listener's own play
     * history, and a test that wrote to it would be rewriting what it is meant to be reporting.
     */
    internal fun summarise(
        buckets: List<Bucket>,
        period: DesktopReplayPeriod,
        today: LocalDate,
    ): DesktopReplaySummary {
        val inPeriod = buckets.filter { period.covers(it.month, today) }
        val entries = inPeriod.flatMap { it.tracks.values }
            .groupBy { it.song.videoId }
            .map { (_, plays) ->
                DesktopReplayEntry(
                    song = plays.map(DesktopReplayEntry::song).reduce { a, b -> mergeSong(a, b) },
                    listenedMs = plays.sumOf(DesktopReplayEntry::listenedMs),
                    plays = plays.sumOf(DesktopReplayEntry::plays),
                )
            }
            .filter { it.listenedMs > 0L || it.plays > 0 }

        val hours = LongArray(24)
        inPeriod.forEach { bucket -> bucket.hours.forEachIndexed { hour, ms -> hours[hour] += ms } }
        val days = LinkedHashMap<String, Long>()
        inPeriod.forEach { bucket ->
            bucket.days.forEach { (day, ms) -> days[day] = (days[day] ?: 0L) + ms }
        }
        val busiest = days.maxByOrNull { it.value }

        val musicEntries = entries.filterNot { it.song.isPodcast }
        return DesktopReplaySummary(
            period = period,
            label = labelFor(period, today),
            totalMs = entries.sumOf(DesktopReplayEntry::listenedMs),
            totalPlays = musicEntries.sumOf(DesktopReplayEntry::plays),
            songs = musicEntries.sortedByDescending(DesktopReplayEntry::listenedMs),
            artists = rank(musicEntries) { it.song.artist.ifBlank { "Unknown Artist" } },
            albums = rank(musicEntries) { it.song.albumName?.takeIf(String::isNotBlank) ?: "Unknown Album" },
            hourOfDay = hours.toList(),
            busiestDay = busiest?.key,
            busiestDayMs = busiest?.value ?: 0L,
            distinctSongs = entries.size,
            distinctArtists = entries.map { it.song.artist.ifBlank { "Unknown Artist" } }.distinct().size,
            distinctAlbums = entries.mapNotNull { it.song.albumName?.takeIf(String::isNotBlank) }.distinct().size,
            since = buckets.map(Bucket::month).filter { it != LEGACY_MONTH }.minOrNull(),
        )
    }

    /** The credit as the lead artist, not the whole billing — a guest verse is not a chart entry. */
    internal fun primaryArtist(credit: String): String =
        credit.split(",", "&", " feat.", " ft.", " x ", " × ")
            .firstOrNull()?.trim()?.takeIf(String::isNotBlank) ?: credit.trim()

    private fun rank(
        entries: List<DesktopReplayEntry>,
        by: (DesktopReplayEntry) -> String,
    ): List<DesktopRankedEntry> = entries
        .groupBy(by)
        .map { (name, plays) ->
            val lead = plays.maxByOrNull(DesktopReplayEntry::listenedMs)?.song
            DesktopRankedEntry(
                title = name,
                subtitle = null,
                artworkUrl = lead?.thumbnailUrl,
                browseId = null,
                ms = plays.sumOf(DesktopReplayEntry::listenedMs),
                plays = plays.sumOf(DesktopReplayEntry::plays),
            )
        }
        .sortedByDescending(DesktopRankedEntry::ms)

    private fun labelFor(period: DesktopReplayPeriod, today: LocalDate): String = when (period) {
        DesktopReplayPeriod.THIS_MONTH ->
            today.month.name.lowercase(Locale.ROOT).replaceFirstChar(Char::uppercase)
        DesktopReplayPeriod.THIS_YEAR -> today.year.toString()
        DesktopReplayPeriod.ALL_TIME -> "All time"
    }

    internal fun mergeSong(old: Song?, current: Song): Song = old?.copy(
        title = current.title.ifBlank { old.title },
        artist = current.artist.ifBlank { old.artist },
        thumbnailUrl = current.thumbnailUrl ?: old.thumbnailUrl,
        albumId = current.albumId ?: old.albumId,
        albumName = current.albumName ?: old.albumName,
    ) ?: current

    // ── Storage ──────────────────────────────────────────────────────────

    private fun read(): List<Bucket> {
        val stored = DesktopPreferenceChunks.read(preferences, KEY_BUCKETS).orEmpty()
        val buckets = stored.lineSequence()
            .filter(String::isNotBlank)
            .mapNotNull(::decodeBucketLine)
            .fold(LinkedHashMap<String, Bucket>()) { acc, (month, line) ->
                acc.getOrPut(month) { Bucket(month) }.also { applyLine(it, line) }
                acc
            }
        if (buckets.isNotEmpty()) return buckets.values.toList()
        return migrateLegacy()
    }

    /**
     * The flat, undated store this replaced.
     *
     * There is no month to file those plays under, so they go to a bucket no dated period matches:
     * counting them as this month's listening would be a straight invention.
     */
    private fun migrateLegacy(): List<Bucket> {
        val legacy = DesktopPreferenceChunks.read(preferences, KEY_ENTRIES).orEmpty()
            .lineSequence()
            .filter(String::isNotBlank)
            .mapNotNull(::decodeLegacy)
            .toList()
        if (legacy.isEmpty()) return emptyList()
        val bucket = Bucket(LEGACY_MONTH)
        legacy.forEach { bucket.tracks[it.song.videoId] = it }
        return listOf(bucket)
    }

    private fun write(buckets: List<Bucket>) {
        val text = buildString {
            buckets.forEach { bucket ->
                bucket.tracks.values.forEach { entry ->
                    append(encodeTrack(bucket.month, entry)).append('\n')
                }
                bucket.hours.forEachIndexed { hour, ms ->
                    if (ms > 0L) append(encodeHour(bucket.month, hour, ms)).append('\n')
                }
                bucket.days.forEach { (day, ms) ->
                    if (ms > 0L) append(encodeDay(bucket.month, day, ms)).append('\n')
                }
            }
        }
        DesktopPreferenceChunks.write(preferences, KEY_BUCKETS, text)
    }

    private fun decodeBucketLine(value: String): Pair<String, List<String>>? {
        val fields = value.split('|').map(::decodeField)
        val month = fields.getOrNull(0)?.takeIf(String::isNotBlank) ?: return null
        return month to fields
    }

    private fun applyLine(bucket: Bucket, fields: List<String>) {
        when (fields.getOrNull(1)) {
            ROW_TRACK -> {
                val id = fields.getOrNull(2)?.takeIf(String::isNotBlank) ?: return
                bucket.tracks[id] = DesktopReplayEntry(
                    song = Song(
                        videoId = id,
                        title = fields.getOrElse(3) { "" },
                        artist = fields.getOrElse(4) { "" },
                        thumbnailUrl = fields.getOrElse(5) { "" }.ifBlank { null },
                        albumName = fields.getOrElse(6) { "" }.ifBlank { null },
                        albumId = fields.getOrElse(7) { "" }.ifBlank { null },
                        durationText = fields.getOrElse(8) { "" }.ifBlank { null },
                    ),
                    listenedMs = fields.getOrElse(9) { "" }.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                    plays = fields.getOrElse(10) { "" }.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                )
            }
            ROW_HOUR -> {
                val hour = fields.getOrNull(2)?.toIntOrNull()?.takeIf { it in 0..23 } ?: return
                bucket.hours[hour] = fields.getOrNull(3)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            }
            ROW_DAY -> {
                val day = fields.getOrNull(2)?.takeIf(String::isNotBlank) ?: return
                bucket.days[day] = fields.getOrNull(3)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            }
        }
    }

    private fun encodeTrack(month: String, entry: DesktopReplayEntry) = listOf(
        month,
        ROW_TRACK,
        entry.song.videoId,
        entry.song.title,
        entry.song.artist,
        entry.song.thumbnailUrl.orEmpty(),
        entry.song.albumName.orEmpty(),
        entry.song.albumId.orEmpty(),
        entry.song.durationText.orEmpty(),
        entry.listenedMs.toString(),
        entry.plays.toString(),
    ).joinToString("|", transform = ::encodeField)

    private fun encodeHour(month: String, hour: Int, ms: Long) =
        listOf(month, ROW_HOUR, hour.toString(), ms.toString()).joinToString("|", transform = ::encodeField)

    private fun encodeDay(month: String, day: String, ms: Long) =
        listOf(month, ROW_DAY, day, ms.toString()).joinToString("|", transform = ::encodeField)

    private fun decodeLegacy(value: String): DesktopReplayEntry? {
        val fields = value.split('|').map(::decodeField)
        if (fields.size < 9 || fields[0].isBlank()) return null
        return DesktopReplayEntry(
            song = Song(
                videoId = fields[0],
                title = fields[1],
                artist = fields[2],
                thumbnailUrl = fields[3].ifBlank { null },
                albumName = fields[4].ifBlank { null },
                albumId = fields[5].ifBlank { null },
                durationText = fields[6].ifBlank { null },
            ),
            listenedMs = fields[7].toLongOrNull()?.coerceAtLeast(0L) ?: return null,
            plays = fields[8].toIntOrNull()?.coerceAtLeast(0) ?: return null,
        )
    }

    private fun encodeField(value: String): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(value.toByteArray(StandardCharsets.UTF_8))

    private fun decodeField(value: String): String = runCatching {
        String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8)
    }.getOrDefault("")

    /** Plays carried over from the undated store; no dated period matches it. */
    internal const val LEGACY_MONTH = "0000-00"

    private const val ROW_TRACK = "t"
    private const val ROW_HOUR = "h"
    private const val ROW_DAY = "d"
    private const val KEY_BUCKETS = "buckets"
    private const val KEY_ENTRIES = "entries"
    private const val KEY_PEER_IDS = "peer_ids"
}
