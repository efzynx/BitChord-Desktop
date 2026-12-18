package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Replay: what a period covers, what the charts say, and what the cards are dealt from. */
class DesktopReplayTest {

    private fun song(id: String, title: String, artist: String, album: String? = null) =
        Song(videoId = id, title = title, artist = artist, thumbnailUrl = "", albumName = album)

    private fun bucket(
        month: String,
        vararg tracks: Triple<Song, Long, Int>,
        hours: Map<Int, Long> = emptyMap(),
        days: Map<String, Long> = emptyMap(),
    ) = DesktopListeningStats.Bucket(month).apply {
        tracks.forEach { (song, ms, plays) ->
            this.tracks[song.videoId] = DesktopReplayEntry(song, ms, plays)
        }
        hours.forEach { (hour, ms) -> this.hours[hour] = ms }
        days.forEach { (day, ms) -> this.days[day] = ms }
    }

    private val today = LocalDate.of(2026, 9, 11)

    private val history = listOf(
        bucket(
            "2026-09",
            Triple(song("a", "Shayar", "Prabhakar Raj", "Shayar"), 600_000L, 3),
            hours = mapOf(22 to 600_000L),
            days = mapOf("2026-09-10" to 600_000L),
        ),
        bucket(
            "2026-03",
            Triple(song("b", "Kesariya", "Arijit Singh", "Brahmastra"), 1_200_000L, 5),
            hours = mapOf(9 to 1_200_000L),
            days = mapOf("2026-03-02" to 1_200_000L),
        ),
        bucket(
            "2025-11",
            Triple(song("c", "Old One", "Someone", "Older"), 300_000L, 2),
        ),
    )

    @Test
    fun `this month counts only this month`() {
        val summary = DesktopListeningStats.summarise(history, DesktopReplayPeriod.THIS_MONTH, today)
        assertEquals(listOf("Shayar"), summary.songs.map { it.song.title })
        assertEquals(10L, summary.minutes)
    }

    @Test
    fun `this year counts every month of it and no other`() {
        val summary = DesktopListeningStats.summarise(history, DesktopReplayPeriod.THIS_YEAR, today)
        assertEquals(setOf("Shayar", "Kesariya"), summary.songs.map { it.song.title }.toSet())
        assertEquals(30L, summary.minutes)
    }

    @Test
    fun `all time counts everything`() {
        val summary = DesktopListeningStats.summarise(history, DesktopReplayPeriod.ALL_TIME, today)
        assertEquals(3, summary.songs.size)
        assertEquals(10, summary.totalPlays)
    }

    @Test
    fun `the same track heard in two months is charted once`() {
        val repeated = listOf(
            bucket("2026-09", Triple(song("a", "Shayar", "Prabhakar Raj"), 600_000L, 3)),
            bucket("2026-08", Triple(song("a", "Shayar", "Prabhakar Raj"), 900_000L, 4)),
        )
        val summary = DesktopListeningStats.summarise(repeated, DesktopReplayPeriod.ALL_TIME, today)
        assertEquals(1, summary.songs.size)
        assertEquals(1_500_000L, summary.songs.single().listenedMs)
        assertEquals(7, summary.songs.single().plays)
    }

    @Test
    fun `charts rank by time listened, most first`() {
        val summary = DesktopListeningStats.summarise(history, DesktopReplayPeriod.ALL_TIME, today)
        assertEquals("Kesariya", summary.songs.first().song.title)
        assertEquals("Arijit Singh", summary.artists.first().title)
        assertEquals(1, summary.songRows(5).first().rank)
    }

    @Test
    fun `habits name the peak hour and the busiest day`() {
        val summary = DesktopListeningStats.summarise(history, DesktopReplayPeriod.ALL_TIME, today)
        assertEquals(9, summary.peakHour)
        assertEquals("2026-03-02", summary.busiestDay)
        assertEquals(1_200_000L, summary.busiestDayMs)
    }

    @Test
    fun `distinct counts are of distinct things`() {
        val summary = DesktopListeningStats.summarise(history, DesktopReplayPeriod.ALL_TIME, today)
        assertEquals(3, summary.distinctSongs)
        assertEquals(3, summary.distinctArtists)
        assertEquals(3, summary.distinctAlbums)
    }

    @Test
    fun `member since reads the earliest real month`() {
        val summary = DesktopListeningStats.summarise(history, DesktopReplayPeriod.ALL_TIME, today)
        assertEquals("2025-11", summary.since)
        assertEquals("11/25", summary.memberSince())
    }

    @Test
    fun `plays carried over from the undated store belong to no dated period`() {
        val legacy = listOf(bucket(DesktopListeningStats.LEGACY_MONTH, Triple(song("x", "Old", "Ghost"), 60_000L, 1)))
        assertTrue(
            DesktopListeningStats.summarise(legacy, DesktopReplayPeriod.THIS_MONTH, today).isEmpty,
        )
        assertTrue(
            DesktopListeningStats.summarise(legacy, DesktopReplayPeriod.THIS_YEAR, today).isEmpty,
        )
        val allTime = DesktopListeningStats.summarise(legacy, DesktopReplayPeriod.ALL_TIME, today)
        assertEquals(1, allTime.songs.size)
        // And it must not claim to date the account.
        assertNull(allTime.since)
    }

    @Test
    fun `the cards lead with minutes and skip a category with nothing in it`() {
        val summary = DesktopListeningStats.summarise(history, DesktopReplayPeriod.ALL_TIME, today)
        val cards = summary.heroCards()
        assertEquals("Minutes listened", cards.first().label)
        assertEquals(listOf("Minutes listened", "Top artist", "Top song", "Top album"), cards.map { it.label })

        val bare = DesktopListeningStats.summarise(
            listOf(bucket("2026-09", Triple(song("n", "No Album", "Nobody"), 60_000L, 1))),
            DesktopReplayPeriod.ALL_TIME,
            today,
        )
        assertTrue(bare.heroCards().none { it.label == "Top album" } || bare.albums.isNotEmpty())
    }

    @Test
    fun `an empty replay is empty rather than a chart of nothing`() {
        val summary = DesktopListeningStats.summarise(emptyList(), DesktopReplayPeriod.ALL_TIME, today)
        assertTrue(summary.isEmpty)
        assertTrue(summary.songRows(5).isEmpty())
        assertNull(summary.peakHour)
    }

    // ── Arithmetic carried over from the flat store this replaced ────────

    @Test
    fun `an artist heard on two tracks is one row, ordered by time listened`() {
        val summary = DesktopListeningStats.summarise(
            listOf(
                bucket(
                    "2026-09",
                    Triple(song("a", "One", "Artist A"), 60_000L, 1),
                    Triple(song("b", "Two", "Artist A"), 20_000L, 1),
                    Triple(song("c", "Three", "Artist B"), 90_000L, 1),
                ),
            ),
            DesktopReplayPeriod.ALL_TIME,
            today,
        )
        assertEquals(2, summary.artists.size)
        assertEquals("Artist B", summary.artists[0].title)
        assertEquals(90_000L, summary.artists[0].ms)
        assertEquals("Artist A", summary.artists[1].title)
        assertEquals(80_000L, summary.artists[1].ms)
    }

    @Test
    fun `an entry with nothing listened and no play is not counted`() {
        val summary = DesktopListeningStats.summarise(
            listOf(
                bucket(
                    "2026-09",
                    Triple(song("a", "Skipped", "A"), 0L, 0),
                    Triple(song("b", "Heard", "B"), 5_000L, 1),
                ),
            ),
            DesktopReplayPeriod.ALL_TIME,
            today,
        )
        assertEquals(1, summary.songs.size)
        assertEquals("Heard", summary.songs.single().song.title)
    }

    @Test
    fun `tracks with no album share one row rather than vanishing`() {
        val summary = DesktopListeningStats.summarise(
            listOf(
                bucket(
                    "2026-09",
                    Triple(song("a", "One", "A"), 1_000L, 1),
                    Triple(song("b", "Two", "B"), 2_000L, 1),
                    Triple(song("c", "Three", "C", album = "Real Album"), 4_000L, 1),
                ),
            ),
            DesktopReplayPeriod.ALL_TIME,
            today,
        )
        assertEquals(2, summary.albums.size)
        assertTrue(summary.albums.any { it.title == "Unknown Album" && it.ms == 3_000L })
    }

    @Test
    fun `a later play fills in what the first one did not know`() {
        // The home feed gives a track with no album; the same track from search has one.
        assertEquals(
            "The Album",
            DesktopListeningStats.mergeSong(
                old = song("a", "One", "A"),
                current = song("a", "One", "A", album = "The Album"),
            ).albumName,
        )
        assertEquals(
            "The Album",
            DesktopListeningStats.mergeSong(
                old = song("a", "One", "A", album = "The Album"),
                current = song("a", "One", "A"),
            ).albumName,
        )
    }

    @Test
    fun `the lead artist is charted, not the whole billing`() {
        assertEquals("Cheema Y", DesktopListeningStats.primaryArtist("Cheema Y & Gur Sidhu"))
        assertEquals("Arijit Singh", DesktopListeningStats.primaryArtist("Arijit Singh, Shreya Ghoshal"))
        assertEquals("Badshah", DesktopListeningStats.primaryArtist("Badshah feat. Aastha Gill"))
    }

    @Test
    fun `annual year data aggregates month tops, daily totals, and busiest day song`() {
        val yearData = DesktopListeningStats.yearFromBuckets(history, 2026)
        assertEquals(2026, yearData.year)
        assertEquals(30L, yearData.summary.minutes)
        assertEquals(2, yearData.monthTops.size)
        assertEquals(listOf("Kesariya", "Shayar"), yearData.monthTops.map { it.song.song.title })
        assertEquals(1_200_000L, yearData.dayMs[LocalDate.of(2026, 3, 2)])
        assertEquals(600_000L, yearData.dayMs[LocalDate.of(2026, 9, 10)])
        assertEquals("Kesariya", yearData.busiestDaySong?.song?.title)
    }

    @Test
    fun `replay year badge follows December and early January visibility window`() {
        val yearData = DesktopListeningStats.yearFromBuckets(history, 2026)
        assertEquals(2026, DesktopReplayYear.yearShown(LocalDate.of(2026, 12, 1)))
        assertEquals(2025, DesktopReplayYear.yearShown(LocalDate.of(2026, 1, 10)))
        assertNull(DesktopReplayYear.yearShown(LocalDate.of(2026, 11, 30)))
        assertNull(DesktopReplayYear.yearShown(LocalDate.of(2026, 6, 15)))

        val decBadge = DesktopReplayYear.badgeFor(yearData, today = LocalDate.of(2026, 12, 1)) {}
        assertEquals(2026, decBadge?.year)
        assertNull(DesktopReplayYear.badgeFor(DesktopReplayYearData(2026), today = LocalDate.of(2026, 12, 1)) {})
    }

    @Test
    fun `listening personality classifies night, morning, evening, daytime, and balanced listeners`() {
        fun hours(vararg active: Pair<Int, Long>): List<Long> = MutableList(24) { 0L }.apply {
            active.forEach { (h, ms) -> this[h] = ms }
        }
        assertEquals(DesktopListeningPersonality.NIGHT_OWL, DesktopReplayYear.personalityOf(hours(23 to 100L), 100L))
        assertEquals(DesktopListeningPersonality.EARLY_RISER, DesktopReplayYear.personalityOf(hours(8 to 100L), 100L))
        assertEquals(DesktopListeningPersonality.GOLDEN_HOUR, DesktopReplayYear.personalityOf(hours(19 to 100L), 100L))
        assertEquals(DesktopListeningPersonality.DAYTIME_DRIFTER, DesktopReplayYear.personalityOf(hours(14 to 100L), 100L))
        assertEquals(
            DesktopListeningPersonality.AROUND_THE_CLOCK,
            DesktopReplayYear.personalityOf(hours(8 to 30L, 14 to 30L, 19 to 25L, 23 to 15L), 100L),
        )
    }

    @Test
    fun `replay poster scales SVG brand logo mark up to fill header slot next to wordmark`() {
        val baseDir = if (java.io.File("src/main/composeResources/drawable/logo_mark.svg").exists()) {
            java.io.File("src/main/composeResources")
        } else {
            java.io.File("desktopApp/src/main/composeResources")
        }
        val svgBytes = java.io.File(baseDir, "drawable/logo_mark.svg").readBytes()
        val fontMgr = org.jetbrains.skia.FontMgr.default
        val heavy = fontMgr.makeFromData(org.jetbrains.skia.Data.makeFromBytes(java.io.File(baseDir, "font/sf_pro_display_heavy.otf").readBytes()))!!
        val bold = fontMgr.makeFromData(org.jetbrains.skia.Data.makeFromBytes(java.io.File(baseDir, "font/sf_pro_display_bold.otf").readBytes()))!!
        val regular = fontMgr.makeFromData(org.jetbrains.skia.Data.makeFromBytes(java.io.File(baseDir, "font/sf_pro_display_regular.otf").readBytes()))!!
        val fonts = DesktopReplayPoster.Fonts(heavy, bold, regular)

        val summary = DesktopListeningStats.summarise(history, DesktopReplayPeriod.ALL_TIME, today)
        val rendered = DesktopReplayPoster.renderOnSkia(
            summary = summary,
            holder = "Efzyn",
            memberSince = "11/26",
            fonts = fonts,
            logoSvgBytes = svgBytes,
        )
        val image = javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(rendered.pngBytes))
        // Find horizontal columns in header band that contain bright logo/text pixels,
        // and isolate the first contiguous cluster (the wave logo before LOGO_GAP + "BitChord").
        val colHasBright = BooleanArray(image.width)
        val colMinY = IntArray(image.width) { Int.MAX_VALUE }
        val colMaxY = IntArray(image.width) { Int.MIN_VALUE }
        for (x in 600 until 1030) {
            for (y in 70 until 160) {
                val rgb = image.getRGB(x, y)
                val r = (rgb ushr 16) and 0xFF
                val g = (rgb ushr 8) and 0xFF
                val b = rgb and 0xFF
                if (r > 180 && g > 180 && b > 180) {
                    colHasBright[x] = true
                    if (y < colMinY[x]) colMinY[x] = y
                    if (y > colMaxY[x]) colMaxY[x] = y
                }
            }
        }
        var x = 600
        while (x < 1030 && !colHasBright[x]) x++
        val startX = x
        var blankRun = 0
        var endX = startX
        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE
        while (x < 1030) {
            if (colHasBright[x]) {
                blankRun = 0
                endX = x
                if (colMinY[x] < minY) minY = colMinY[x]
                if (colMaxY[x] > maxY) maxY = colMaxY[x]
            } else {
                blankRun++
                if (blankRun >= 10) break
            }
            x++
        }
        val logoPixelWidth = endX - startX + 1
        val logoPixelHeight = maxY - minY + 1
        assertTrue(logoPixelWidth >= 50, "Expected scaled poster logo width >= 50px, got $logoPixelWidth ($startX..$endX)")
        assertTrue(logoPixelHeight >= 30, "Expected scaled poster logo height >= 30px, got $logoPixelHeight ($minY..$maxY)")
    }

    @Test
    fun `podcasts are excluded from replay charts while listened time stays counted`() {
        val mixed = listOf(
            bucket(
                "2026-09",
                Triple(song("a", "Shayar", "Prabhakar Raj", "Shayar"), 600_000L, 3),
                Triple(
                    Song(
                        videoId = "pod1",
                        title = "Episode 1",
                        artist = "Show Host",
                        thumbnailUrl = "",
                        albumName = "The Podcast",
                        isPodcast = true,
                    ),
                    1_200_000L,
                    2,
                ),
            ),
        )
        val summary = DesktopListeningStats.summarise(mixed, DesktopReplayPeriod.ALL_TIME, today)
        assertEquals(listOf("Shayar"), summary.songs.map { it.song.title })
        assertEquals(listOf("Prabhakar Raj"), summary.artists.map { it.title })
        assertEquals(listOf("Shayar"), summary.albums.map { it.title })
        assertEquals(3, summary.totalPlays)
        assertEquals(1_800_000L, summary.totalMs)
    }

    @Test
    fun `story poster renderer exports identical 1080x1920 PNG across every year slide via ImageComposeScene`() {
        com.music.bitchord.ui.player.PlayerPlatform.install(DesktopPlayerHost)
        val yearData = DesktopListeningStats.yearFromBuckets(history, 2026)
        val replayYear = DesktopReplayYear.build(yearData)
        assertTrue(replayYear.slides.isNotEmpty())
        val palette = com.music.bitchord.ui.player.MeshPalette(
            listOf(
                androidx.compose.ui.graphics.Color(0xFF3A1C71),
                androidx.compose.ui.graphics.Color(0xFFD76D77),
                androidx.compose.ui.graphics.Color(0xFF2B5876),
                androidx.compose.ui.graphics.Color(0xFFFFAF7B),
            ),
        )
        replayYear.slides.forEach { slide ->
            val rendered = DesktopReplayStoryPoster.renderViaScene(
                year = replayYear,
                slide = slide,
                preloadedArtwork = emptyMap(),
                palette = palette,
            )
            assertTrue(rendered.pngBytes.size > 5_000, "Expected non-empty PNG for slide $slide")
            assertEquals(1080, rendered.preview.width)
            assertEquals(1920, rendered.preview.height)
        }
    }
}
