package com.music.bitchord.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bitchord.desktopapp.generated.resources.Res
import bitchord.desktopapp.generated.resources.logo_mark
import bitchord.desktopapp.generated.resources.sf_pro_display_heavy
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HEADER_ART_PX
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.ui.player.BestPart
import com.music.bitchord.ui.player.BestPartStart
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.MeshPalette
import com.music.bitchord.ui.player.artworkMeshColors
import com.music.bitchord.ui.player.rememberArtworkColors
import com.music.bitchord.ui.screens.ReplayYearBadge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.Font as composeResourceFont
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.skia.EncodedImageFormat
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.prefs.Preferences
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Every card the Desktop annual Replay story can show, matching mobile reveal timings. */
internal enum class DesktopYearSlide(val hue: Float, val revealAtMs: Long) {
    OPENER(hue = 0f, revealAtMs = 1_150L),
    MINUTES(hue = 24f, revealAtMs = 600L),
    BUSIEST_DAY(hue = 48f, revealAtMs = 1_300L),
    CLOCK(hue = 82f, revealAtMs = 1_500L),
    ARTIST_REVEAL(hue = 135f, revealAtMs = 2_800L),
    TOP_ARTISTS(hue = 160f, revealAtMs = 600L),
    SONG_REVEAL(hue = 210f, revealAtMs = 2_200L),
    TOP_SONGS(hue = 236f, revealAtMs = 600L),
    ALBUMS(hue = 268f, revealAtMs = 600L),
    MONTHS(hue = 302f, revealAtMs = 600L),
    DISCOVERY(hue = 332f, revealAtMs = 600L),
    SUMMARY(hue = 0f, revealAtMs = 450L),
}

internal enum class DesktopListeningPersonality(
    val titleKey: String,
    val titleFallback: String,
    val detailKey: String,
    val detailFallback: String,
) {
    NIGHT_OWL(
        "d_replay_year_night_owl",
        "Night Owl",
        "d_replay_year_night_owl_detail",
        "So much of your listening happened after 10 pm.",
    ),
    EARLY_RISER(
        "d_replay_year_early_bird",
        "Early Riser",
        "d_replay_year_early_bird_detail",
        "Your days started with music before 10 am.",
    ),
    GOLDEN_HOUR(
        "d_replay_year_golden_hour",
        "Golden Hour",
        "d_replay_year_golden_hour_detail",
        "Evenings were when the music came out.",
    ),
    DAYTIME_DRIFTER(
        "d_replay_year_daytime",
        "Daytime Drifter",
        "d_replay_year_daytime_detail",
        "You kept the music going through the day.",
    ),
    AROUND_THE_CLOCK(
        "d_replay_year_all_day",
        "Around the Clock",
        "d_replay_year_all_day_detail",
        "Morning, noon or night, something was playing.",
    ),
}

@Immutable
internal data class DesktopReplayYear(
    val year: Int,
    val data: DesktopReplayYearData,
    val slides: List<DesktopYearSlide>,
    val clips: Map<DesktopYearSlide, Song>,
    val personality: DesktopListeningPersonality,
) {
    companion object {
        /** Calendar year whose Replay story is featured right now, matching Mobile rules. */
        fun yearShown(today: LocalDate = LocalDate.now()): Int? = when {
            today.month == Month.DECEMBER -> today.year
            today.month == Month.JANUARY && today.dayOfMonth <= 14 -> today.year - 1
            else -> null
        }

        fun badgeFor(
            data: DesktopReplayYearData,
            today: LocalDate = LocalDate.now(),
            onOpen: (Int) -> Unit,
        ): ReplayYearBadge? {
            val targetYear = yearShown(today) ?: return null
            if (data.year != targetYear || data.summary.isEmpty) return null
            val artwork = data.summary.songs.firstOrNull()?.song?.thumbnailUrl
                ?: data.summary.artists.firstOrNull()?.artworkUrl
            return ReplayYearBadge(
                year = targetYear,
                artworkUrl = artwork,
                contentDescription = DesktopStrings.format("d_replay_year_open", targetYear.toString(), fallback = "Open your Replay %s"),
                onOpen = { onOpen(targetYear) },
            )
        }

        fun build(data: DesktopReplayYearData): DesktopReplayYear {
            val summary = data.summary
            val slides = buildList {
                if (summary.isEmpty) return@buildList
                add(DesktopYearSlide.OPENER)
                if (summary.minutes > 0L) add(DesktopYearSlide.MINUTES)
                if (!summary.busiestDay.isNullOrBlank() && summary.busiestDayMs > 0L) {
                    add(DesktopYearSlide.BUSIEST_DAY)
                }
                if (summary.peakHour != null) add(DesktopYearSlide.CLOCK)
                if (summary.artists.isNotEmpty()) add(DesktopYearSlide.ARTIST_REVEAL)
                if (summary.artists.size >= 2) add(DesktopYearSlide.TOP_ARTISTS)
                if (summary.songs.isNotEmpty()) add(DesktopYearSlide.SONG_REVEAL)
                if (summary.songs.size >= 2) add(DesktopYearSlide.TOP_SONGS)
                if (summary.albums.isNotEmpty()) add(DesktopYearSlide.ALBUMS)
                if (data.monthTops.size >= 2) add(DesktopYearSlide.MONTHS)
                if (summary.distinctSongs > 0) add(DesktopYearSlide.DISCOVERY)
                add(DesktopYearSlide.SUMMARY)
            }
            val hourTotal = summary.hourOfDay.sum()
            val personality = personalityOf(summary.hourOfDay, hourTotal)
            val clips = planClips(data, slides)
            return DesktopReplayYear(
                year = data.year,
                data = data,
                slides = slides,
                clips = clips,
                personality = personality,
            )
        }

        fun personalityOf(hourOfDay: List<Long>, totalMs: Long): DesktopListeningPersonality {
            if (totalMs <= 0L || hourOfDay.size < 24) return DesktopListeningPersonality.AROUND_THE_CLOCK
            val night = listOf(22, 23, 0, 1, 2, 3, 4).sumOf { hourOfDay[it] }
            val morning = (5..9).sumOf { hourOfDay[it] }
            val evening = (17..21).sumOf { hourOfDay[it] }
            val daytime = (10..16).sumOf { hourOfDay[it] }
            val shares = listOf(
                DesktopListeningPersonality.NIGHT_OWL to night,
                DesktopListeningPersonality.EARLY_RISER to morning,
                DesktopListeningPersonality.GOLDEN_HOUR to evening,
                DesktopListeningPersonality.DAYTIME_DRIFTER to daytime,
            )
            val lead = shares.maxByOrNull { it.second } ?: return DesktopListeningPersonality.AROUND_THE_CLOCK
            return if (lead.second.toDouble() / totalMs.toDouble() >= PERSONALITY_SHARE) {
                lead.first
            } else {
                DesktopListeningPersonality.AROUND_THE_CLOCK
            }
        }

        internal fun planClips(
            data: DesktopReplayYearData,
            slides: List<DesktopYearSlide>,
        ): Map<DesktopYearSlide, Song> {
            val songs = data.summary.songs.map { it.song }
            if (songs.isEmpty()) return emptyMap()
            val topSong = songs.first()
            val topArtistName = data.summary.artists.firstOrNull()?.title
            val topArtistSong = topArtistName?.let { artist ->
                songs.firstOrNull { it.artist.equals(artist, ignoreCase = true) }
            } ?: topSong

            val out = LinkedHashMap<DesktopYearSlide, Song>()
            slides.forEachIndexed { idx, slide ->
                val picked = when (slide) {
                    DesktopYearSlide.ARTIST_REVEAL -> topArtistSong
                    DesktopYearSlide.SONG_REVEAL -> topSong
                    DesktopYearSlide.SUMMARY -> topSong
                    DesktopYearSlide.BUSIEST_DAY -> data.busiestDaySong?.song ?: songs[idx % songs.size]
                    else -> songs[idx % songs.size]
                }
                out[slide] = picked
            }
            return out
        }

        private const val PERSONALITY_SHARE = 0.36
    }
}

// ── Motion primitives (1:1 parity with mobile ReplayYearMotion.kt) ───────────

@Immutable
private class SlideClock(
    val elapsedMs: () -> Float,
    val reduceMotion: Boolean,
) {
    fun elapsed(): Float = elapsedMs()
}

private val LocalSlideClock = compositionLocalOf { SlideClock({ 0f }, reduceMotion = false) }

/** Preloaded cover bitmaps and mesh palettes for synchronous off-screen [ImageComposeScene] still export. */
private val LocalStillArtwork = compositionLocalOf<Map<String, ImageBitmap>?> { null }
private val LocalStillPalette = compositionLocalOf<MeshPalette?> { null }

private data class KineticRun(val text: String, val bold: Boolean = false)

private fun window(elapsedMs: Float, startMs: Long, durationMs: Long): Float {
    if (durationMs <= 0L) return 1f
    return ((elapsedMs - startMs) / durationMs.toFloat()).coerceIn(0f, 1f)
}

private fun easeOutCubic(t: Float): Float = 1f - (1f - t.coerceIn(0f, 1f)).pow(3f)

private fun easeInOutCubic(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3f) / 2f
}

private fun easeOutBack(t: Float, overshoot: Float = 1.70158f): Float {
    val x = t.coerceIn(0f, 1f)
    val c3 = overshoot + 1f
    return 1f + c3 * (x - 1f).pow(3f) + overshoot * (x - 1f).pow(2f)
}

private fun Modifier.enter(
    clock: SlideClock,
    start: Long,
    duration: Long = 560,
    fromY: Dp = 36.dp,
    fromX: Dp = 0.dp,
    fromScale: Float = 1f,
    fromRotation: Float = 0f,
): Modifier = graphicsLayer {
    val p = window(clock.elapsed(), start, duration)
    alpha = easeOutCubic((p * 1.6f).coerceAtMost(1f))
    if (clock.reduceMotion) return@graphicsLayer
    val e = easeOutBack(p)
    translationY = fromY.toPx() * (1f - e)
    translationX = fromX.toPx() * (1f - e)
    val s = fromScale + (1f - fromScale) * e
    scaleX = s
    scaleY = s
    rotationZ = fromRotation * (1f - e)
}

private fun Modifier.slam(clock: SlideClock, start: Long, duration: Long = 480, from: Float = 2.6f): Modifier = graphicsLayer {
    val t = clock.elapsed()
    val p = window(t, start, duration)
    alpha = easeOutCubic((p * 2.2f).coerceAtMost(1f))
    if (clock.reduceMotion) return@graphicsLayer
    val s = from + (1f - from) * easeOutBack(p, overshoot = 1.2f)
    scaleX = s
    scaleY = s
    val after = t - start - duration
    if (after in 0f..SHAKE_MS) {
        val decay = exp(-after / 90f)
        translationX = sin(after / 14f) * 14.dp.toPx() * decay
        rotationZ = sin(after / 19f) * 2.2f * decay
    }
}

private fun Modifier.shake(clock: SlideClock, at: Long): Modifier = graphicsLayer {
    if (clock.reduceMotion) return@graphicsLayer
    val after = clock.elapsed() - at
    if (after in 0f..SHAKE_MS) {
        val decay = exp(-after / 110f)
        translationX = sin(after / 11f) * 7.dp.toPx() * decay
        translationY = cos(after / 13f) * 5.dp.toPx() * decay
    }
}

private fun Modifier.breathe(clock: SlideClock, start: Long, amount: Float = 0.025f, periodMs: Float = 2_600f): Modifier =
    graphicsLayer {
        if (clock.reduceMotion) return@graphicsLayer
        val after = clock.elapsed() - start
        if (after <= 0f) return@graphicsLayer
        val ramp = (after / 600f).coerceAtMost(1f)
        val s = 1f + amount * ramp * sin(2f * PI.toFloat() * after / periodMs)
        scaleX = s
        scaleY = s
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KineticText(
    runs: List<KineticRun>,
    start: Long,
    style: TextStyle,
    modifier: Modifier = Modifier,
    stagger: Long = 55,
    color: Color = Color.White,
    center: Boolean = false,
) {
    val clock = LocalSlideClock.current
    val words = remember(runs) {
        runs.flatMap { run ->
            run.text.split(' ').filter { it.isNotEmpty() }.map { it to run.bold }
        }
    }
    val gap = style.fontSize.value.dp * 0.16f
    FlowRow(
        modifier = modifier,
        horizontalArrangement = if (center) Arrangement.spacedBy(gap, Alignment.CenterHorizontally) else Arrangement.spacedBy(gap),
    ) {
        words.forEachIndexed { index, (word, bold) ->
            Text(
                text = word,
                style = style,
                fontWeight = if (bold) FontWeight.W900 else FontWeight.W500,
                color = if (bold) color else color.copy(alpha = 0.82f),
                modifier = Modifier.enter(
                    clock,
                    start = start + index * stagger,
                    fromY = 30.dp,
                    fromRotation = if (index % 2 == 0) 7f else -5f,
                ),
            )
        }
    }
}

@Composable
private fun CountUp(
    target: Long,
    start: Long,
    duration: Long,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    format: (Long) -> String,
) {
    val clock = LocalSlideClock.current
    val shown by remember(target, start, duration, clock) {
        derivedStateOf {
            val p = if (clock.reduceMotion) 1f else easeOutCubic(window(clock.elapsed(), start, duration))
            (target * p).toLong()
        }
    }
    Text(text = format(shown), style = style, color = color, modifier = modifier)
}

@Composable
private fun Burst(at: Long, colors: List<Color>, modifier: Modifier = Modifier, count: Int = 56, seed: Int = 7) {
    val clock = LocalSlideClock.current
    if (clock.reduceMotion) return
    val parts = remember(count, seed) {
        val random = Random(seed)
        FloatArray(count * 5) { i ->
            when (i % 5) {
                0 -> random.nextFloat() * 2f * PI.toFloat()
                1 -> 0.45f + random.nextFloat() * 0.75f
                2 -> random.nextFloat() * 360f
                3 -> 4f + random.nextFloat() * 7f
                else -> random.nextFloat()
            }
        }
    }
    Spacer(
        modifier.drawBehind {
            val t = (clock.elapsed() - at) / 1000f
            if (t < 0f || t > BURST_SECONDS || colors.isEmpty()) return@drawBehind
            val fade = 1f - (t / BURST_SECONDS).let { it * it }
            val reach = size.minDimension / 2f
            val gravity = reach * 0.9f
            for (i in 0 until count) {
                val b = i * 5
                val angle = parts[b]
                val speed = parts[b + 1] * reach * 1.7f
                val drag = 1f - exp(-t * 3.2f)
                val x = center.x + cos(angle) * speed * drag / 3.2f
                val y = center.y + sin(angle) * speed * drag / 3.2f + gravity * t * t * 0.5f
                val side = parts[b + 3].dp.toPx()
                val color = colors[(parts[b + 4] * colors.size).toInt().coerceIn(0, colors.lastIndex)]
                    .copy(alpha = fade)
                if (parts[b + 4] > 0.5f) {
                    rotate(parts[b + 2] + t * 540f, Offset(x, y)) {
                        drawRect(color, Offset(x - side / 2f, y - side / 4f), Size(side, side / 2f))
                    }
                } else {
                    drawCircle(color, side / 2.6f, Offset(x, y))
                }
            }
        },
    )
}

@Composable
private fun OrbitRings(start: Long, color: Color, modifier: Modifier = Modifier) {
    val clock = LocalSlideClock.current
    Spacer(
        modifier.drawBehind {
            val t = clock.elapsed()
            val grow = easeOutCubic(window(t, start, 900))
            if (grow <= 0f) return@drawBehind
            val turn = if (clock.reduceMotion) 0f else t / 40f
            val base = size.minDimension / 2f
            for (i in 0 until 3) {
                val radius = base * (0.62f + i * 0.17f) * grow
                rotate(turn * (if (i % 2 == 0) 1f else -0.7f) + i * 40f) {
                    drawArc(
                        color = color.copy(alpha = 0.55f - i * 0.14f),
                        startAngle = 0f,
                        sweepAngle = 250f - i * 50f,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = (2.5f - i * 0.5f).dp.toPx()),
                    )
                }
            }
        },
    )
}

// ── Isolated preview clip player ──────────────────────────────────────────────

private class DesktopYearClipPlayer {
    data class Clip(val song: Song, val startMs: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val streamCache = ConcurrentHashMap<String, DesktopStream>()
    private val playbackMutex = Mutex()
    private var playJob: Job? = null

    @Volatile
    private var muted = false

    @Volatile
    private var paused = false

    @Volatile
    private var closed = false

    fun clipFor(song: Song, startMs: Long): Clip = Clip(song, startMs.coerceAtLeast(0L))

    fun setMuted(value: Boolean) {
        muted = value
    }

    fun hold(value: Boolean) {
        paused = value
    }

    fun prime(song: Song) {
        if (closed || streamCache.containsKey(song.videoId)) return
        scope.launch {
            resolveStream(song)?.let { streamCache[song.videoId] = it }
        }
    }

    fun play(clip: Clip) {
        val previous = playJob
        previous?.cancel()
        if (closed) return
        playJob = scope.launch {
            previous?.cancelAndJoin()
            playbackMutex.withLock {
                if (!isActive || closed) return@withLock
                val stream = streamCache[clip.song.videoId] ?: resolveStream(clip.song) ?: return@withLock
                streamCache[clip.song.videoId] = stream
                if (!isActive || closed) return@withLock

                val decoder = DesktopAudioDecoder()
                val sink = DesktopAudioSink()
                try {
                    val targetFormat = DesktopPcmFormat(44_100, 2, bytesPerSample = 4, isFloat = true)
                    val opened = decoder.open(
                        url = stream.url,
                        headers = stream.headers,
                        requested = targetFormat,
                        windowed = stream.windowedReads,
                        transport = stream.transport,
                        preserveSourcePcm = false,
                    )
                    if (opened.isFailure || !isActive || closed) return@withLock
                    if (clip.startMs > 0L) decoder.seek(clip.startMs * 1_000L)

                    val sinkOpen = sink.open(DesktopPcmFormat(44_100, 2, bytesPerSample = 2))
                    if (sinkOpen.isFailure) {
                        DesktopTrackLog.log("replay story audio failed: ${sinkOpen.exceptionOrNull()?.message}")
                        return@withLock
                    }

                    var playedSamples = 0L
                    var sinkHold = false
                    val fadeSamples = 44_100 * 2
                    while (isActive && !closed) {
                        if (paused) {
                            if (!sinkHold) {
                                sink.pause()
                                sinkHold = true
                            }
                            while (paused && isActive && !closed) delay(35L)
                            if (!isActive || closed) break
                            sinkHold = false
                            sink.resume()
                        }
                        val floats = decoder.readSamples() ?: break
                        val count = decoder.sampleCount
                        if (count <= 0) continue

                        val rampGain = if (muted) 0f else 0.72f
                        val fade = ((playedSamples.toFloat() / fadeSamples.toFloat()).coerceIn(0f, 1f))
                        sink.gain = rampGain * fade
                        val written = sink.write(floats, count)
                        if (written <= 0) break
                        playedSamples += count
                    }
                } catch (_: CancellationException) {
                } catch (_: Exception) {
                } finally {
                    runCatching { decoder.close() }
                    runCatching { sink.close() }
                }
            }
        }
    }

    fun close() {
        closed = true
        playJob?.cancel()
        scope.cancel()
        streamCache.clear()
    }

    private suspend fun resolveStream(song: Song): DesktopStream? {
        DesktopDownloadManager.savedFile(song)?.toAbsolutePath()?.toString()?.let {
            return DesktopStream(it)
        }
        return runCatching { DesktopMusicSources.resolve(song, "LOW").getOrNull() }.getOrNull()
    }
}

private object DesktopReplayYearPrefs {
    private val prefs: Preferences = Preferences.userRoot().node("com.music.bitchord.desktop.replay_year")
    fun readMuted(): Boolean = runCatching { prefs.getBoolean("muted", false) }.getOrDefault(false)
    fun writeMuted(muted: Boolean) {
        runCatching { prefs.putBoolean("muted", muted) }
    }
}

// ── Public overlay host ───────────────────────────────────────────────────────

@Composable
internal fun DesktopReplayYearStoryOverlay(
    yearData: DesktopReplayYearData,
    holder: String,
    isMainPlaying: Boolean,
    onPauseMain: () -> Unit,
    onResumeMain: () -> Unit,
    onDismiss: () -> Unit,
) {
    val replayYear = remember(yearData) { DesktopReplayYear.build(yearData) }
    if (replayYear.slides.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val reduceMotion by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    var muted by remember { mutableStateOf(DesktopReplayYearPrefs.readMuted()) }
    var index by remember(replayYear.year) { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    var holding by remember { mutableStateOf(false) }
    var shareTarget by remember { mutableStateOf<DesktopReplayPoster.RenderedPoster?>(null) }
    var shareError by remember { mutableStateOf<String?>(null) }
    var capturingShare by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    val starts = remember { ConcurrentHashMap<String, BestPartStart>() }

    val clipPlayer = remember { DesktopYearClipPlayer() }
    val wasMainPlaying = remember { isMainPlaying }
    DisposableEffect(Unit) {
        if (wasMainPlaying) onPauseMain()
        onDispose {
            clipPlayer.close()
            if (wasMainPlaying) onResumeMain()
        }
    }

    LaunchedEffect(replayYear.year) {
        clipPlayer.setMuted(muted)
        val buildStart = System.currentTimeMillis()
        withTimeoutOrNull(BUILD_MAX_MS) {
            val gate = Semaphore(LOOKUPS_AT_ONCE)
            val distinctSongs = replayYear.clips.values.distinctBy { it.videoId }
            coroutineScope {
                distinctSongs.map { song ->
                    async(Dispatchers.IO) {
                        gate.withPermit {
                            runCatching {
                                starts[song.videoId] = DesktopBestParts.startFor(song)
                            }
                        }
                    }
                }.awaitAll()
            }
        }
        val elapsed = System.currentTimeMillis() - buildStart
        if (elapsed < BUILD_MIN_MS) delay(BUILD_MIN_MS - elapsed)
        ready = true
    }

    val slide = replayYear.slides[index]
    var slideElapsedMs by remember(index, ready) { mutableLongStateOf(0L) }
    val paused = holding || shareTarget != null || capturingShare

    LaunchedEffect(holding, shareTarget, capturingShare) {
        clipPlayer.hold(paused)
    }

    LaunchedEffect(index, ready) {
        if (!ready) return@LaunchedEffect
        val song = replayYear.clips[slide]
        if (song != null) {
            val best = starts[song.videoId] ?: DesktopBestParts.known(song.videoId)
                ?: BestPartStart(BestPart.fallbackMs(song.durationText.durationMillis()), BestPartStart.Source.FALLBACK)
            val seek = (best.startMs + SNAP_LEAD_MS - slide.revealAtMs).coerceAtLeast(0L)
            clipPlayer.play(clipPlayer.clipFor(song, seek))
        }
        replayYear.slides.getOrNull(index + 1)?.let { next ->
            replayYear.clips[next]?.let(clipPlayer::prime)
        }
    }

    LaunchedEffect(index, ready) {
        if (!ready) return@LaunchedEffect
        slideElapsedMs = 0L
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (lastNanos != 0L && !paused) {
                    val deltaMs = ((now - lastNanos) / 1_000_000L).coerceIn(0L, 100L)
                    slideElapsedMs += deltaMs
                }
                lastNanos = now
            }
            if (slideElapsedMs >= PAGE_MS.toLong()) {
                if (index < replayYear.slides.lastIndex) {
                    forward = true
                    index++
                } else {
                    break
                }
            }
        }
    }

    fun stepBack() {
        if (index > 0) {
            forward = false
            index--
        } else {
            slideElapsedMs = 0L
        }
    }

    fun stepForward() {
        if (index < replayYear.slides.lastIndex) {
            forward = true
            index++
        } else {
            onDismiss()
        }
    }

    val scope = rememberCoroutineScope()

    fun triggerShare() {
        if (capturingShare) return
        capturingShare = true
        shareError = null
        scope.launch {
            runCatching {
                DesktopReplayStoryPoster.render(replayYear, slide)
            }.fold(
                onSuccess = { shareTarget = it },
                onFailure = { shareError = it.message },
            )
            capturingShare = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.84f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        if (shareTarget != null) shareTarget = null else onDismiss()
                        true
                    }
                    Key.DirectionLeft -> {
                        if (shareTarget == null) stepBack()
                        true
                    }
                    Key.DirectionRight, Key.Spacebar -> {
                        if (shareTarget == null) stepForward()
                        true
                    }
                    Key.M -> {
                        muted = !muted
                        DesktopReplayYearPrefs.writeMuted(muted)
                        clipPlayer.setMuted(muted)
                        true
                    }
                    else -> false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(24.dp)
        Box(
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .fillMaxHeight(0.92f)
                .widthIn(max = CARD_WIDTH.dp)
                .aspectRatio(CARD_WIDTH / CARD_HEIGHT, matchHeightConstraintsFirst = true)
                .shadow(28.dp, shape)
                .clip(shape)
                .background(Color(0xFF17171A))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            if (!ready) {
                YearBackdrop(slide = slide, palette = paletteFor(replayYear, slide))
                BuildingView()
            } else {
                val palette = paletteFor(replayYear, slide)
                YearBackdrop(slide = slide, palette = palette)

                BoxWithConstraints(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(index, ready) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val downX = down.position.x
                                var totalDrag = 0f
                                var isDragging = false
                                val holdJob = scope.launch {
                                    delay(160L)
                                    holding = true
                                }
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        val dx = change.position.x - downX
                                        if (abs(dx) > 14f) {
                                            isDragging = true
                                            totalDrag = dx
                                        }
                                    }
                                } finally {
                                    holdJob.cancel()
                                    val wasHolding = holding
                                    holding = false
                                    if (isDragging && abs(totalDrag) >= SWIPE_PX) {
                                        if (totalDrag < 0f) stepForward() else stepBack()
                                    } else if (!wasHolding && !isDragging) {
                                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                                        if (downX < widthPx * 0.34f) stepBack() else stepForward()
                                    }
                                }
                            }
                        },
                ) {
                    val clock = remember(ready, index, reduceMotion) {
                        SlideClock(
                            elapsedMs = { slideElapsedMs.toFloat() },
                            reduceMotion = reduceMotion,
                        )
                    }

                    AnimatedContent(
                        targetState = slide,
                        transitionSpec = { transitionInto(targetState, forward, reduceMotion) },
                        label = "desktop-year-slide",
                    ) { activeSlide ->
                        val activePalette = paletteFor(replayYear, activeSlide)
                        CompositionLocalProvider(LocalSlideClock provides clock) {
                            YearSlideContent(activeSlide, replayYear, activePalette)
                        }
                    }

                    YearChrome(
                        year = replayYear.year,
                        count = replayYear.slides.size,
                        current = index,
                        progress = { (slideElapsedMs.toFloat() / PAGE_MS).coerceIn(0f, 1f) },
                        muted = muted,
                        onMute = {
                            muted = !muted
                            DesktopReplayYearPrefs.writeMuted(muted)
                            clipPlayer.setMuted(muted)
                        },
                        onClose = onDismiss,
                    )

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(20.dp)
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                            .clickable(onClick = ::triggerShare),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (capturingShare) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = DesktopStrings["share_my_replay", "Share my Replay"],
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        shareTarget?.let { captured ->
            DesktopReplayStoryShareDialog(
                poster = captured,
                year = replayYear.year,
                holder = holder,
                initialError = shareError,
                onDismiss = { shareTarget = null },
            )
        }
    }
}

@Composable
private fun DesktopReplayStoryShareDialog(
    poster: DesktopReplayPoster.RenderedPoster,
    year: Int,
    holder: String,
    initialError: String?,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var errorNote by remember { mutableStateOf(initialError) }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 440, popup = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = DesktopStrings["share_my_replay", "Share my Replay"],
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = DesktopInk,
            )
            Text(
                text = holder.ifBlank { DesktopStrings["replay", "Replay"] },
                style = MaterialTheme.typography.bodySmall,
                color = DesktopSecondary,
            )

            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(max = 400.dp)
                    .aspectRatio(9f / 16f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(DesktopInk.copy(alpha = 0.08f))
                    .border(0.75.dp, DesktopCardEdge, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = poster.preview,
                    contentDescription = DesktopStrings["your_replay", "Your Replay"],
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            errorNote?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopDestructive,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        val file = DesktopReplayPoster.chooseSaveFile("BitChord-Replay-$year-Story.png")
                            ?: return@OutlinedButton
                        scope.launch {
                            DesktopReplayPoster.savePng(file, poster.pngBytes).fold(
                                onSuccess = { saved = true },
                                onFailure = { errorNote = it.message },
                            )
                        }
                    },
                    enabled = !saved,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (saved) Icons.Rounded.Check else Icons.Rounded.Download,
                        contentDescription = null,
                        tint = DesktopInk,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (saved) DesktopStrings["saved", "Saved"] else DesktopStrings["save", "Save"],
                        color = DesktopInk,
                        fontWeight = FontWeight.Medium,
                    )
                }

                Button(
                    onClick = {
                        scope.launch {
                            DesktopReplayPoster.copyPngToClipboard(poster.pngBytes).fold(
                                onSuccess = { copied = true },
                                onFailure = { errorNote = it.message },
                            )
                        }
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = DesktopAccent, contentColor = DesktopOnAccent),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (copied) DesktopStrings["d_copied", "Copied"] else DesktopStrings["d_copy_image", "Copy image"],
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

// ── Still card (identical 1:1 Composable captured off-screen via ImageComposeScene) ─

@Composable
internal fun YearCardStill(
    year: DesktopReplayYear,
    slide: DesktopYearSlide,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStillPalette.current ?: paletteFor(year, slide)
    val clock = remember { SlideClock({ PAGE_MS }, reduceMotion = false) }
    Box(modifier.background(Color(0xFF17171A))) {
        YearBackdrop(slide, palette)
        CompositionLocalProvider(LocalSlideClock provides clock) {
            YearSlideContent(slide, year, palette)
        }
        YearChrome(
            year = year.year,
            count = year.slides.size,
            current = year.slides.indexOf(slide).coerceAtLeast(0),
            progress = { 1f },
            muted = false,
            onMute = {},
            onClose = {},
            still = true,
        )
    }
}

internal object DesktopReplayStoryPoster {

    suspend fun render(
        year: DesktopReplayYear,
        slide: DesktopYearSlide,
    ): DesktopReplayPoster.RenderedPoster = coroutineScope {
        val urls = collectUrls(year, slide)
        val loaded = urls.associateWith { url ->
            async(Dispatchers.IO) { DesktopArtworkCache.load(url) }
        }.mapValues { it.value.await() }
            .mapNotNull { (k, v) -> if (v != null) k to v else null }
            .toMap()

        val leadUrl = year.clips[slide]?.thumbnailUrl ?: year.data.summary.songs.firstOrNull()?.song?.thumbnailUrl
        val leadUrlPx = leadUrl?.artworkAt(CARD_ART_PX) ?: leadUrl
        val leadBitmap = loaded[leadUrlPx] ?: loaded[leadUrl]
        val basePalette = if (leadBitmap != null) {
            MeshPalette(artworkMeshColors(leadBitmap))
        } else {
            MeshPalette(
                listOf(
                    Color(0xFF3A1C71),
                    Color(0xFFD76D77),
                    Color(0xFF2B5876),
                    Color(0xFFFFAF7B),
                ),
            )
        }.rotateHue(slide.hue)

        withContext(Dispatchers.Default) {
            renderViaScene(year, slide, loaded, basePalette)
        }
    }

    internal fun renderViaScene(
        year: DesktopReplayYear,
        slide: DesktopYearSlide,
        preloadedArtwork: Map<String, ImageBitmap>,
        palette: MeshPalette,
    ): DesktopReplayPoster.RenderedPoster {
        val density = EXPORT_W / CARD_WIDTH
        val scene = ImageComposeScene(
            width = EXPORT_W,
            height = EXPORT_H,
            density = Density(density),
        ) {
            CompositionLocalProvider(
                LocalStillArtwork provides preloadedArtwork,
                LocalStillPalette provides palette,
            ) {
                YearCardStill(
                    year = year,
                    slide = slide,
                    modifier = Modifier.requiredSize(CARD_WIDTH.dp, CARD_HEIGHT.dp),
                )
            }
        }
        return try {
            scene.render(0L).close()
            val skiaImage = scene.render(16_000_000L)
            try {
                val pngData = skiaImage.encodeToData(EncodedImageFormat.PNG)
                    ?: error("Could not encode Replay story PNG")
                DesktopReplayPoster.RenderedPoster(
                    preview = skiaImage.toComposeImageBitmap(),
                    pngBytes = pngData.bytes,
                )
            } finally {
                skiaImage.close()
            }
        } finally {
            scene.close()
        }
    }

    private fun collectUrls(year: DesktopReplayYear, slide: DesktopYearSlide): Set<String> {
        val urls = linkedSetOf<String>()
        val summary = year.data.summary
        val lead = year.clips[slide]?.thumbnailUrl ?: summary.songs.firstOrNull()?.song?.thumbnailUrl
        addVariants(urls, lead)
        when (slide) {
            DesktopYearSlide.OPENER -> {
                summary.songs.take(WALL_ROWS * 7).forEach { addVariants(urls, it.song.thumbnailUrl) }
                summary.albums.take(WALL_ROWS * 7).forEach { addVariants(urls, it.artworkUrl) }
            }
            DesktopYearSlide.BUSIEST_DAY -> addVariants(urls, year.data.busiestDaySong?.song?.thumbnailUrl)
            DesktopYearSlide.ARTIST_REVEAL -> addVariants(urls, summary.artists.firstOrNull()?.artworkUrl)
            DesktopYearSlide.TOP_ARTISTS -> summary.artists.take(5).forEach { addVariants(urls, it.artworkUrl) }
            DesktopYearSlide.SONG_REVEAL -> addVariants(urls, summary.songs.firstOrNull()?.song?.thumbnailUrl)
            DesktopYearSlide.TOP_SONGS -> summary.songs.take(5).forEach { addVariants(urls, it.song.thumbnailUrl) }
            DesktopYearSlide.ALBUMS -> summary.albums.take(5).forEach { addVariants(urls, it.artworkUrl) }
            DesktopYearSlide.MONTHS -> year.data.monthTops.forEach { addVariants(urls, it.song.song.thumbnailUrl) }
            DesktopYearSlide.SUMMARY -> {
                addVariants(urls, summary.artists.firstOrNull()?.artworkUrl)
                addVariants(urls, summary.songs.firstOrNull()?.song?.thumbnailUrl)
            }
            DesktopYearSlide.MINUTES, DesktopYearSlide.CLOCK, DesktopYearSlide.DISCOVERY -> Unit
        }
        return urls
    }

    private fun addVariants(dest: MutableSet<String>, url: String?) {
        if (url.isNullOrBlank()) return
        dest += url
        url.artworkAt(ROW_ART_PX)?.let { dest += it }
        url.artworkAt(CARD_ART_PX)?.let { dest += it }
        url.artworkAt(HEADER_ART_PX)?.let { dest += it }
    }
}

// ── Chrome & Backdrop ─────────────────────────────────────────────────────────

@Composable
private fun BuildingView() {
    val clockAnim = remember { Animatable(0f) }
    LaunchedEffect(Unit) { clockAnim.animateTo(1f, tween(BUILD_MAX_MS.toInt(), easing = LinearEasing)) }
    val clock = remember { SlideClock({ clockAnim.value * BUILD_MAX_MS }, reduceMotion = false) }
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CompositionLocalProvider(LocalSlideClock provides clock) {
            OrbitRings(start = 0L, color = Color.White, modifier = Modifier.size(160.dp))
            Spacer(Modifier.height(20.dp))
            Text(
                DesktopStrings["d_replay_year_building", "Building your year…"],
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.W800,
                color = Color.White,
                modifier = Modifier.breathe(clock, 0L, amount = 0.04f, periodMs = 1_400f),
            )
        }
    }
}

@Composable
private fun YearChrome(
    year: Int,
    count: Int,
    current: Int,
    progress: () -> Float,
    muted: Boolean,
    onMute: () -> Unit,
    onClose: () -> Unit,
    still: Boolean = false,
) {
    val controlsAlpha = if (still) 0f else 1f
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp).alpha(controlsAlpha),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = DesktopStrings[if (muted) "d_replay_year_unmute" else "d_replay_year_mute", if (muted) "Unmute story" else "Mute story"],
                tint = Color.White,
                modifier = Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onMute).padding(4.dp),
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = DesktopStrings["close", "Close"],
                tint = Color.White,
                modifier = Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onClose).padding(4.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth().alpha(controlsAlpha),
        ) {
            repeat(count) { i ->
                val fill = when {
                    i < current -> 1f
                    i == current -> progress()
                    else -> 0f
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.28f)),
                ) {
                    if (fill > 0f) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fill.coerceIn(0f, 1f))
                                .background(Color.White),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Replay ${(year % 100).toString().padStart(2, '0')}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.W700,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(Res.drawable.logo_mark),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(width = 26.dp, height = 17.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = "BitChord",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.W700,
                color = Color.White.copy(alpha = 0.9f),
            )
        }
    }
}

@Composable
private fun YearBackdrop(slide: DesktopYearSlide, palette: MeshPalette) {
    MeshGradientBackground(palette = palette, trackKey = slide.name, animated = false)
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Black.copy(alpha = 0.45f),
                    0.35f to Color.Black.copy(alpha = 0.10f),
                    1.0f to Color.Black.copy(alpha = 0.34f),
                ),
            ),
    )
}

@Composable
private fun paletteFor(year: DesktopReplayYear, slide: DesktopYearSlide): MeshPalette {
    LocalStillPalette.current?.let { return it }
    val artwork = year.clips[slide]?.thumbnailUrl ?: year.data.summary.songs.firstOrNull()?.song?.thumbnailUrl
    return rememberArtworkColors(artwork).rotateHue(slide.hue)
}

// ── Transitions & Slide layout ────────────────────────────────────────────────

private fun transitionInto(slide: DesktopYearSlide, forward: Boolean, reduceMotion: Boolean): ContentTransform {
    if (reduceMotion) return fadeIn(tween(220)) togetherWith fadeOut(tween(180))
    val enterMs = 420
    val exitMs = 320
    return when (slide.ordinal % 3) {
        0 -> (scaleIn(tween(enterMs), initialScale = if (forward) 0.82f else 1.18f) + fadeIn(tween(enterMs))) togetherWith
            (scaleOut(tween(exitMs), targetScale = if (forward) 1.2f else 0.85f) + fadeOut(tween(exitMs)))
        1 -> (slideInVertically(tween(enterMs)) { if (forward) it / 2 else -it / 2 } + fadeIn(tween(enterMs))) togetherWith
            (slideOutVertically(tween(exitMs)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(exitMs)))
        else -> (slideInHorizontally(tween(enterMs)) { if (forward) it else -it } + fadeIn(tween(enterMs / 2))) togetherWith
            (slideOutHorizontally(tween(exitMs)) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(exitMs)))
    }
}

@Composable
private fun YearSlideContent(slide: DesktopYearSlide, year: DesktopReplayYear, palette: MeshPalette) {
    val accent = remember(palette) { accentOf(palette) }
    val confetti = remember(palette) { confettiOf(palette) }
    val summary = year.data.summary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp)
            .padding(top = 104.dp, bottom = 72.dp),
    ) {
        when (slide) {
            DesktopYearSlide.OPENER -> Opener(year, confetti)
            DesktopYearSlide.MINUTES -> Minutes(year, accent, confetti)
            DesktopYearSlide.BUSIEST_DAY -> BusiestDay(year, accent)
            DesktopYearSlide.CLOCK -> ClockSlide(year, accent)
            DesktopYearSlide.ARTIST_REVEAL -> ArtistReveal(year, accent, confetti)
            DesktopYearSlide.TOP_ARTISTS -> RankList(
                title = DesktopStrings["top_artists", "Your top artists"],
                rows = summary.artistRows(5),
                circular = true,
                accent = accent,
            )
            DesktopYearSlide.SONG_REVEAL -> SongReveal(year, accent, confetti)
            DesktopYearSlide.TOP_SONGS -> RankList(
                title = DesktopStrings["d_replay_year_top_songs", "The rest of your top songs"],
                rows = summary.songRows(5).drop(1),
                circular = false,
                accent = accent,
            )
            DesktopYearSlide.ALBUMS -> RankList(
                title = DesktopStrings["d_replay_year_albums", "Albums you lived in"],
                rows = summary.albumRows(5),
                circular = false,
                accent = accent,
            )
            DesktopYearSlide.MONTHS -> Months(year, accent)
            DesktopYearSlide.DISCOVERY -> Discovery(year, accent)
            DesktopYearSlide.SUMMARY -> SummarySlide(year, accent)
        }
    }
}

// ── Slides (matching mobile ReplayYearSlides.kt) ─────────────────────────────

@Composable
private fun ColumnScope.Opener(year: DesktopReplayYear, confetti: List<Color>) {
    val clock = LocalSlideClock.current
    val reveal = DesktopYearSlide.OPENER.revealAtMs
    val digitsFont = rememberYearDigitsFont()

    SetupLine(
        "${DesktopStrings["d_replay_year_opener_start", "Your"]} ${year.year} ${DesktopStrings["d_replay_year_opener_end", "in BitChord"]}",
    )
    Spacer(Modifier.height(12.dp))
    Box(
        Modifier.fillMaxWidth().weight(1f),
        contentAlignment = Alignment.Center,
    ) {
        CoverWall(year, start = 60L, modifier = Modifier.matchParentSize())
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.radialGradient(
                        0f to Color.Black.copy(alpha = 0.68f),
                        0.7f to Color.Black.copy(alpha = 0.3f),
                        1f to Color.Transparent,
                    ),
                ),
        )
        Burst(at = reveal, colors = confetti, modifier = Modifier.matchParentSize())
        Row(Modifier.shake(clock, reveal)) {
            year.year.toString().forEachIndexed { index, digit ->
                Text(
                    text = digit.toString(),
                    style = huge(112.sp).copy(
                        fontFamily = digitsFont,
                        shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 6f), blurRadius = 28f),
                    ),
                    color = Color.White,
                    modifier = Modifier.slam(clock, start = 380L + index * 190L, from = 3.2f),
                )
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(
        text = DesktopStrings["d_replay_year_opener_detail", "Let's look back at what you played."],
        style = DetailStyle.copy(fontWeight = FontWeight.W500),
        color = Color.White.copy(alpha = 0.8f),
        modifier = Modifier.enter(clock, reveal + 300L),
    )
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun CoverWall(year: DesktopReplayYear, start: Long, modifier: Modifier) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val rows = remember(summary) {
        val art = (summary.songs.mapNotNull { it.song.thumbnailUrl } + summary.albums.mapNotNull { it.artworkUrl })
            .distinct()
            .take(WALL_ROWS * 7)
        if (art.isEmpty()) {
            emptyList()
        } else {
            List(WALL_ROWS) { r ->
                val own = art.filterIndexed { i, _ -> i % WALL_ROWS == r }
                own.ifEmpty { art.drop(r % art.size) + art.take(r % art.size) }
            }
        }
    }
    if (rows.isEmpty()) return
    Box(
        modifier
            .layout { measurable, constraints ->
                val bleed = WALL_BLEED.roundToPx()
                val width = constraints.maxWidth + bleed * 2
                val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
            }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.2f to Color.Black,
                        0.8f to Color.Black,
                        1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(WALL_GAP, Alignment.CenterVertically),
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    rotationZ = -9f
                    if (clock.reduceMotion) {
                        alpha = 0.6f
                        return@graphicsLayer
                    }
                    val p = easeOutCubic(window(clock.elapsed(), start, 1_500L))
                    val s = 1.18f - 0.18f * p
                    scaleX = s
                    scaleY = s
                    alpha = 0.6f * easeOutCubic((p * 1.8f).coerceAtMost(1f))
                },
        ) {
            rows.forEachIndexed { r, covers ->
                val leftward = r % 2 == 0
                val shown = remember(covers) { List(covers.size + 10) { covers[it % covers.size] } }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(WALL_GAP),
                    modifier = Modifier
                        .wrapContentWidth(Alignment.Start, unbounded = true)
                        .graphicsLayer {
                            val step = (WALL_COVER + WALL_GAP).toPx()
                            val run = covers.size * step
                            val t = clock.elapsed()
                            val drift = if (clock.reduceMotion) 0f else (t * WALL_SPEED_DP * density / 1000f) % run
                            val sweep = if (clock.reduceMotion) {
                                0f
                            } else {
                                (1f - easeOutCubic(window(t, start + r * 120L, 1_100L))) * 340.dp.toPx()
                            }
                            translationX = if (leftward) sweep - drift - step else drift - run - sweep
                        },
                ) {
                    shown.forEach { url ->
                        CoverArt(
                            url = url,
                            fallbackText = "",
                            size = WALL_COVER,
                            shape = RoundedCornerShape(10.dp),
                            px = CARD_ART_PX,
                            elevated = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Minutes(year: DesktopReplayYear, accent: Color, confetti: List<Color>) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val reveal = DesktopYearSlide.MINUTES.revealAtMs
    val countFor = 1_900L
    val landed = reveal + countFor
    SetupLine(DesktopStrings["d_replay_year_minutes_start", "This year you listened for"])
    Spacer(Modifier.weight(0.7f))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        OrbitRings(start = reveal, color = accent, modifier = Modifier.matchParentSize().aspectRatio(1f))
        Burst(at = landed, colors = confetti, modifier = Modifier.matchParentSize())
        Column(Modifier.shake(clock, landed)) {
            val digits = grouped(summary.minutes).length
            CountUp(
                target = summary.minutes,
                start = reveal,
                duration = countFor,
                style = huge(if (digits > 6) 84.sp else 104.sp),
                modifier = Modifier
                    .enter(clock, reveal, duration = 320L, fromY = 0.dp, fromScale = 0.6f)
                    .graphicsLayer {
                        val p = window(clock.elapsed(), landed, 360L)
                        val s = 1f + 0.14f * sin(p * PI.toFloat())
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    },
                format = ::grouped,
            )
            Text(
                text = DesktopStrings["minutes_listened", "minutes"].lowercase(),
                style = huge(40.sp),
                color = accent,
                modifier = Modifier.enter(clock, reveal + 250L),
            )
        }
    }
    Spacer(Modifier.weight(1f))
    val days = summary.minutes / 1_440.0
    val amount = if (days >= 1) {
        DesktopStrings.format(
            "d_replay_year_minutes_days_value",
            String.format(Locale.getDefault(), "%.1f", days),
            fallback = "%s days",
        )
    } else {
        DesktopStrings.format(
            "d_replay_year_minutes_hours_value",
            grouped(summary.hours),
            fallback = "%s hours",
        )
    }
    KineticText(
        runs = listOf(
            KineticRun(DesktopStrings["d_replay_year_minutes_days_start", "That's"] + " ", bold = false),
            KineticRun(amount, bold = true),
            KineticRun(" " + DesktopStrings["d_replay_year_minutes_days_end", "of music."], bold = false),
        ),
        start = landed + 450L,
        style = SetupStyle.copy(fontSize = 26.sp, lineHeight = 30.sp),
    )
}

@Composable
private fun ColumnScope.BusiestDay(year: DesktopReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val reveal = DesktopYearSlide.BUSIEST_DAY.revealAtMs
    val busiest = summary.busiestDay ?: return
    val busiestDate = runCatching { LocalDate.parse(busiest) }.getOrNull() ?: return
    val formattedDate = busiestDate.format(DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()))
    val minutes = (summary.busiestDayMs / 60_000L).coerceAtLeast(1L)

    SetupLine(DesktopStrings["d_replay_year_busiest_start", "Your biggest day was"])
    Spacer(Modifier.height(10.dp))
    Text(
        text = formattedDate,
        style = huge(54.sp),
        color = accent,
        modifier = Modifier.slam(clock, reveal, from = 2.2f),
    )
    Spacer(Modifier.height(18.dp))
    YearGrid(year, busiestDate, accent, reveal, Modifier.fillMaxWidth().weight(1f))
    Spacer(Modifier.height(14.dp))
    Text(
        text = DesktopStrings.format("d_replay_year_busiest_minutes", grouped(minutes), fallback = "%s minutes of music in one day"),
        style = DetailStyle,
        modifier = Modifier.enter(clock, reveal + 500L),
    )
    year.data.busiestDaySong?.let { top ->
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.enter(clock, reveal + 850L)) {
            CoverArt(top.song.thumbnailUrl, top.song.title, 44.dp, RoundedCornerShape(5.dp), ROW_ART_PX, elevated = false)
            Spacer(Modifier.width(12.dp))
            Text(
                text = DesktopStrings.format("d_replay_year_busiest_song", top.song.title, fallback = "Mostly %s"),
                style = DetailStyle.copy(fontWeight = FontWeight.W500),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Twelve rows (J..D) of rounded daily cells glowing brighter on heavy days and flaring on the busiest day. */
@Composable
private fun YearGrid(
    year: DesktopReplayYear,
    busiest: LocalDate,
    accent: Color,
    reveal: Long,
    modifier: Modifier,
) {
    val clock = LocalSlideClock.current
    val cells = remember(year) {
        val max = year.data.dayMs.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        Array(12) { m ->
            val month = YearMonth.of(year.year, m + 1)
            FloatArray(31) { d ->
                if (d >= month.lengthOfMonth()) {
                    -1f
                } else {
                    (year.data.dayMs[LocalDate.of(year.year, m + 1, d + 1)] ?: 0L).toFloat() / max.toFloat()
                }
            }
        }
    }
    val target = busiest.monthValue - 1 to busiest.dayOfMonth - 1
    val monthLabels = remember {
        Month.entries.map { it.getDisplayName(DateTextStyle.NARROW, Locale.getDefault()) }
    }
    Row(modifier) {
        Column(Modifier.padding(end = 6.dp), verticalArrangement = Arrangement.SpaceEvenly) {
            monthLabels.forEachIndexed { m, label ->
                Text(
                    label,
                    style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.W700),
                    color = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.weight(1f).enter(clock, 200L + m * 70L, fromY = 0.dp, fromX = (-12).dp),
                )
            }
        }
        Spacer(
            Modifier
                .weight(1f)
                .fillMaxSize()
                .drawBehind {
                    val t = clock.elapsed()
                    val rowH = size.height / 12f
                    val cell = minOf(size.width / 31f, rowH)
                    val gap = cell * 0.18f
                    val box = cell - gap
                    for (m in 0 until 12) {
                        val rowIn = easeOutCubic(window(t, 200L + m * 70L, 420L))
                        if (rowIn <= 0f) continue
                        val y = m * rowH + (rowH - box) / 2f
                        for (d in 0 until 31) {
                            val v = cells[m][d]
                            if (v < 0f) continue
                            val x = d * cell
                            val lit = if (v > 0f) 0.25f + 0.75f * v else 0.08f
                            drawRoundRect(
                                color = (if (v > 0f) accent else Color.White).copy(alpha = lit * rowIn),
                                topLeft = Offset(x, y),
                                size = Size(box, box),
                                cornerRadius = CornerRadius(box * 0.28f),
                            )
                        }
                    }
                    val (tm, td) = target
                    val p = window(t, reveal, 900L)
                    if (p > 0f) {
                        val cx = td * cell + box / 2f
                        val cy = tm * rowH + rowH / 2f
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(cx - box / 2f, cy - box / 2f),
                            size = Size(box, box),
                            cornerRadius = CornerRadius(box * 0.28f),
                        )
                        val ring = if (clock.reduceMotion) 0f else easeOutCubic(p)
                        if (ring in 0.01f..0.99f) {
                            drawCircle(
                                color = Color.White.copy(alpha = 1f - ring),
                                radius = box * (1f + ring * 6f),
                                center = Offset(cx, cy),
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        }
                    }
                },
        )
    }
}

@Composable
private fun ColumnScope.ClockSlide(year: DesktopReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val reveal = DesktopYearSlide.CLOCK.revealAtMs
    val peak = summary.peakHour ?: return
    val p = year.personality

    SetupLine(DesktopStrings["d_replay_year_clock_start", "You came alive around"])
    Spacer(Modifier.weight(0.4f))
    Box(Modifier.fillMaxWidth().aspectRatio(1.15f), contentAlignment = Alignment.Center) {
        val hours = remember(summary) {
            val max = summary.hourOfDay.maxOrNull()?.coerceAtLeast(1L) ?: 1L
            FloatArray(24) { summary.hourOfDay.getOrElse(it) { 0L }.toFloat() / max.toFloat() }
        }
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                val t = clock.elapsed()
                val outer = size.minDimension / 2f
                val inner = outer * 0.42f
                for (h in 0 until 24) {
                    val grow = easeOutBack(window(t, BAR_START + h * BAR_STAGGER, BAR_GROW))
                    if (grow <= 0f) continue
                    val angle = (h / 24f) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    val length = (outer - inner) * (0.12f + 0.88f * hours[h]) * grow
                    val isPeak = h == peak
                    val pulse = if (isPeak && !clock.reduceMotion && t > reveal) {
                        1f + 0.08f * sin((t - reveal) / 160f)
                    } else {
                        1f
                    }
                    val start = Offset(center.x + cos(angle) * inner, center.y + sin(angle) * inner)
                    val end = Offset(
                        center.x + cos(angle) * (inner + length * pulse),
                        center.y + sin(angle) * (inner + length * pulse),
                    )
                    drawLine(
                        color = if (isPeak && t > reveal) accent else Color.White.copy(alpha = 0.55f),
                        start = start,
                        end = end,
                        strokeWidth = (if (isPeak) 9.dp else 5.dp).toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            },
        )
        Text(
            text = formatClockHour(peak),
            style = huge(34.sp).copy(letterSpacing = (-1).sp),
            modifier = Modifier.slam(clock, reveal, from = 2f),
        )
    }
    Spacer(Modifier.weight(0.5f))
    Text(
        text = DesktopStrings[p.titleKey, p.titleFallback],
        style = huge(48.sp).copy(letterSpacing = (-1.5).sp),
        color = accent,
        modifier = Modifier.enter(clock, reveal + 650L, fromScale = 0.5f, fromY = 0.dp),
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = DesktopStrings[p.detailKey, p.detailFallback],
        style = DetailStyle,
        modifier = Modifier.enter(clock, reveal + 1_000L),
    )
}

@Composable
private fun ColumnScope.ArtistReveal(
    year: DesktopReplayYear,
    accent: Color,
    confetti: List<Color>,
) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val reveal = DesktopYearSlide.ARTIST_REVEAL.revealAtMs
    val top = summary.artists.firstOrNull() ?: return
    SetupLine(DesktopStrings["d_replay_year_artist_start", "Your top artist this year was…"])
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        val runners = summary.artists.drop(1).take(4).reversed()
        val step = if (runners.isEmpty()) 0L else ((reveal - 1_500L) / runners.size).coerceAtMost(420L)
        runners.forEachIndexed { index, artist ->
            val rank = runners.size - index + 1
            val from = 1_500L + index * step
            Text(
                text = "#$rank  ${artist.title}",
                style = huge(34.sp).copy(letterSpacing = (-1).sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.graphicsLayer {
                    val t = clock.elapsed()
                    val p = window(t, from, step.coerceAtLeast(1L))
                    alpha = if (p <= 0f || p >= 1f) 0f else sin(p * PI.toFloat())
                    if (!clock.reduceMotion) {
                        val s = 0.7f + 0.5f * p
                        scaleX = s
                        scaleY = s
                    }
                },
            )
        }
        OrbitRings(start = reveal, color = accent, modifier = Modifier.size(300.dp))
        Burst(at = reveal + 380L, colors = confetti, modifier = Modifier.size(340.dp))
        CoverArt(
            url = top.artworkUrl,
            fallbackText = top.title,
            size = 210.dp,
            shape = CircleShape,
            px = HEADER_ART_PX,
            modifier = Modifier
                .breathe(clock, reveal + 900L)
                .slam(clock, reveal, from = 2.4f),
        )
    }
    KineticText(
        runs = listOf(KineticRun(top.title, bold = true)),
        start = reveal + 420L,
        style = huge(46.sp).copy(letterSpacing = (-1.5).sp),
    )
    Spacer(Modifier.height(8.dp))
    val minutes = (top.ms / 60_000L).coerceAtLeast(1L)
    Text(
        text = DesktopStrings.format("d_replay_year_minutes_together", grouped(minutes), fallback = "%s minutes together") +
            "  ·  " +
            DesktopStrings.format("d_replay_year_played_times", grouped(top.plays.toLong()), fallback = "Played %s times"),
        style = DetailStyle,
        modifier = Modifier.enter(clock, reveal + 900L),
    )
}

@Composable
private fun ColumnScope.SongReveal(
    year: DesktopReplayYear,
    accent: Color,
    confetti: List<Color>,
) {
    val clock = LocalSlideClock.current
    val reveal = DesktopYearSlide.SONG_REVEAL.revealAtMs
    val top = year.data.summary.songs.firstOrNull() ?: return
    val song = top.song
    SetupLine(DesktopStrings["d_replay_year_song_start", "And your song of the year…"])
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(230.dp)
                .graphicsLayer {
                    val t = clock.elapsed()
                    alpha = 1f - window(t, reveal - 120L, 160L)
                    if (!clock.reduceMotion) {
                        val s = 0.92f + 0.05f * sin(t / 180f)
                        scaleX = s
                        scaleY = s
                        rotationZ = sin(t / 260f) * 3f
                    }
                }
                .background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text("?", style = huge(110.sp), color = Color.White.copy(alpha = 0.75f))
        }
        OrbitRings(start = reveal, color = accent, modifier = Modifier.size(320.dp))
        Burst(at = reveal + 300L, colors = confetti, modifier = Modifier.size(360.dp), seed = 11)
        CoverArt(
            url = song.thumbnailUrl,
            fallbackText = song.title,
            size = 236.dp,
            shape = RoundedCornerShape(10.dp),
            px = HEADER_ART_PX,
            modifier = Modifier
                .breathe(clock, reveal + 900L)
                .graphicsLayer {
                    if (clock.reduceMotion) return@graphicsLayer
                    rotationY = 90f * (1f - easeOutCubic(window(clock.elapsed(), reveal, 420L)))
                    cameraDistance = 14f * density
                }
                .slam(clock, reveal, from = 1.8f),
        )
    }
    val typed by remember(song.title, clock) {
        derivedStateOf {
            if (clock.reduceMotion) return@derivedStateOf song.title.length
            ((clock.elapsed() - reveal - TYPE_DELAY) / TYPE_MS).toInt().coerceIn(0, song.title.length)
        }
    }
    Text(
        text = song.title.take(typed),
        style = huge(42.sp).copy(letterSpacing = (-1.2).sp),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Text(
        text = song.artist,
        style = DetailStyle.copy(fontSize = 21.sp),
        color = accent,
        modifier = Modifier.enter(clock, reveal + 600L),
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = DesktopStrings.format("d_replay_year_played_times", grouped(top.plays.toLong()), fallback = "Played %s times"),
        style = DetailStyle,
        modifier = Modifier.enter(clock, reveal + 900L),
    )
}

@Composable
private fun ColumnScope.RankList(
    title: String,
    rows: List<DesktopReplayRow>,
    circular: Boolean,
    accent: Color,
) {
    val clock = LocalSlideClock.current
    val reveal = 900L
    SetupLine(title)
    Spacer(Modifier.weight(0.4f))
    rows.forEachIndexed { index, row ->
        val lead = index == 0
        val art = if (lead) 92.dp else 60.dp
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .enter(clock, reveal + index * 170L, duration = 600L, fromX = 140.dp, fromY = 0.dp, fromRotation = 3f),
        ) {
            Text(
                "${row.rank}",
                style = huge(if (lead) 44.sp else 30.sp).copy(letterSpacing = (-1).sp),
                color = if (lead) accent else Color.White.copy(alpha = 0.85f),
                modifier = Modifier.width(42.dp),
            )
            CoverArt(
                url = row.artworkUrl,
                fallbackText = row.title,
                size = art,
                shape = if (circular) CircleShape else RoundedCornerShape(6.dp),
                px = if (lead) CARD_ART_PX else ROW_ART_PX,
                modifier = if (lead) Modifier.breathe(clock, reveal + 700L) else Modifier,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    row.title,
                    style = TextStyle(fontSize = if (lead) 23.sp else 18.sp, fontWeight = FontWeight.W800),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                row.subtitle?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.W500),
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.Months(year: DesktopReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val tops = year.data.monthTops
    SetupLine(DesktopStrings["d_replay_year_months", "Your year, month by month"])
    Spacer(Modifier.weight(0.5f))
    val card = 148.dp
    val gap = 14.dp
    BoxWithConstraints(Modifier.fillMaxWidth().height(card + 68.dp).clipToBounds()) {
        val travel = ((card + gap) * tops.size - gap - maxWidth).coerceAtLeast(0.dp)
        Row(
            horizontalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .graphicsLayer {
                    val p = if (clock.reduceMotion) 0f else easeInOutCubic(window(clock.elapsed(), RIBBON_START, RIBBON_MS))
                    translationX = -travel.toPx() * p
                },
        ) {
            tops.forEachIndexed { index, top ->
                Column(
                    Modifier
                        .width(card)
                        .enter(clock, 500L + index * 90L, fromY = 60.dp, fromRotation = if (index % 2 == 0) -6f else 6f)
                        .graphicsLayer { rotationZ = if (index % 2 == 0) -2f else 2f },
                ) {
                    Text(
                        top.month.month.getDisplayName(DateTextStyle.SHORT, Locale.getDefault()).uppercase(),
                        style = huge(26.sp).copy(letterSpacing = 0.sp),
                        color = accent,
                    )
                    Spacer(Modifier.height(6.dp))
                    CoverArt(
                        url = top.song.song.thumbnailUrl,
                        fallbackText = top.song.song.title,
                        size = card,
                        shape = RoundedCornerShape(8.dp),
                        px = CARD_ART_PX,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        top.song.song.title,
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.W700),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.Discovery(year: DesktopReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val reveal = DesktopYearSlide.DISCOVERY.revealAtMs
    SetupLine(DesktopStrings["d_replay_year_discovery_start", "This year you explored"])
    Spacer(Modifier.weight(0.5f))
    val stats = listOf(
        summary.distinctSongs to DesktopStrings["songs", "songs"].lowercase(),
        summary.distinctArtists to DesktopStrings["artists", "artists"].lowercase(),
        summary.distinctAlbums to DesktopStrings["albums", "albums"].lowercase(),
    ).filter { it.first > 0 }
    stats.forEachIndexed { index, (count, label) ->
        val start = reveal + index * 550L
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.enter(clock, start, fromX = (-160).dp, fromY = 0.dp),
        ) {
            CountUp(
                target = count.toLong(),
                start = start,
                duration = 1_300L,
                style = huge(76.sp),
                color = if (index == 0) accent else Color.White,
                format = ::grouped,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = label,
                style = huge(26.sp).copy(letterSpacing = (-0.5).sp),
                color = Color.White,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.SummarySlide(year: DesktopReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val artist = summary.artists.firstOrNull()
    Row(verticalAlignment = Alignment.CenterVertically) {
        CoverArt(
            url = artist?.artworkUrl ?: summary.songs.firstOrNull()?.song?.thumbnailUrl,
            fallbackText = artist?.title.orEmpty(),
            size = 104.dp,
            shape = if (artist != null) CircleShape else RoundedCornerShape(8.dp),
            px = CARD_ART_PX,
            modifier = Modifier.slam(clock, 200L, from = 1.8f),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            DesktopStrings.format("d_replay_year_summary_title", year.year.toString(), fallback = "Your %s"),
            style = huge(42.sp).copy(letterSpacing = (-1.5).sp),
            color = Color.White,
            modifier = Modifier.enter(clock, 450L),
        )
    }
    Spacer(Modifier.height(24.dp))
    Row(Modifier.fillMaxWidth()) {
        SummaryColumn(
            DesktopStrings["d_replay_year_summary_artists", "Top artists"],
            summary.artists.take(5).map { it.title },
            start = 700L,
            accent = accent,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(14.dp))
        SummaryColumn(
            DesktopStrings["d_replay_year_summary_songs", "Top songs"],
            summary.songs.take(5).map { it.song.title },
            start = 950L,
            accent = accent,
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.weight(1f))
    SummaryStat(
        label = DesktopStrings["d_replay_year_summary_minutes", "Minutes listened"],
        value = grouped(summary.minutes),
        start = 1_900L,
    )
}

@Composable
private fun SummaryColumn(
    title: String,
    names: List<String>,
    start: Long,
    accent: Color,
    modifier: Modifier,
) {
    val clock = LocalSlideClock.current
    Column(modifier) {
        Text(
            title,
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.W700),
            color = Color.White.copy(alpha = 0.7f),
            modifier = Modifier.enter(clock, start),
        )
        Spacer(Modifier.height(6.dp))
        names.forEachIndexed { index, name ->
            Row(Modifier.padding(vertical = 3.dp).enter(clock, start + 120L + index * 110L, fromY = 18.dp)) {
                Text(
                    "${index + 1}",
                    style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.W900),
                    color = accent,
                    modifier = Modifier.width(20.dp),
                )
                Text(
                    name,
                    style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.W700),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String, start: Long) {
    val clock = LocalSlideClock.current
    Column(Modifier.enter(clock, start, fromScale = 0.7f)) {
        Text(
            label,
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.W700),
            color = Color.White.copy(alpha = 0.7f),
        )
        Text(
            value,
            style = huge(30.sp).copy(letterSpacing = (-0.8).sp),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ── Building blocks ───────────────────────────────────────────────────────────

@Composable
private fun SetupLine(text: String, start: Long = 120L) {
    KineticText(listOf(KineticRun(text, bold = true)), start = start, style = SetupStyle)
}

@Composable
private fun CoverArt(
    url: String?,
    fallbackText: String,
    size: Dp,
    shape: androidx.compose.ui.graphics.Shape,
    px: Int,
    modifier: Modifier = Modifier,
    elevated: Boolean = true,
) {
    val resolved = url?.artworkAt(px) ?: url
    val stillMap = LocalStillArtwork.current
    val preloaded = stillMap?.let { map -> resolved?.let { map[it] } ?: url?.let { map[it] } }
    val sized = modifier
        .size(size)
        .let { if (elevated) it.shadow(16.dp, shape) else it }
        .clip(shape)

    when {
        preloaded != null -> Image(
            bitmap = preloaded,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = sized,
        )
        !resolved.isNullOrBlank() && stillMap == null -> DesktopArtwork(
            url = resolved,
            modifier = sized,
            contentScale = ContentScale.Crop,
            px = px,
        )
        else -> {
            val hue = ((fallbackText.hashCode() % 360) + 360) % 360
            Box(
                modifier = sized.background(Color.hsl(hue.toFloat(), 0.48f, 0.36f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = fallbackText.take(2).uppercase(),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.W800,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun rememberYearDigitsFont(): FontFamily {
    val heavy = composeResourceFont(Res.font.sf_pro_display_heavy, FontWeight.W900)
    return remember(heavy) { FontFamily(heavy) }
}

// ── Typography, formatting & colour math ──────────────────────────────────────

private val SetupStyle = TextStyle(fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp)
private val HugeBase = TextStyle(fontWeight = FontWeight.W900, letterSpacing = (-3).sp, color = Color.White)
private val DetailStyle = TextStyle(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.W600, color = Color.White)

private fun huge(size: TextUnit): TextStyle = HugeBase.copy(fontSize = size, lineHeight = size * 0.95f)

private fun formatClockHour(hour: Int): String {
    val h = hour.mod(24)
    val ampm = if (h < 12) "AM" else "PM"
    val h12 = when (h % 12) {
        0 -> 12
        else -> h % 12
    }
    return "$h12:00 $ampm"
}

private fun MeshPalette.rotateHue(degrees: Float): MeshPalette {
    if (degrees == 0f) return this
    return MeshPalette(colors.map { shiftColorHue(it, degrees) })
}

private fun accentOf(palette: MeshPalette): Color {
    val best = palette.colors.maxByOrNull { color ->
        val hsl = colorToHsl(color.toArgb())
        hsl[1] * (1f - abs(hsl[2] - 0.5f))
    } ?: return Color.White
    val hsl = colorToHsl(best.toArgb())
    hsl[1] = hsl[1].coerceAtLeast(0.55f)
    hsl[2] = 0.72f
    return Color.hsl(hsl[0], hsl[1], hsl[2])
}

private fun confettiOf(palette: MeshPalette): List<Color> = palette.colors.map { color ->
    val hsl = colorToHsl(color.toArgb())
    Color.hsl(hsl[0], hsl[1].coerceAtLeast(0.6f), 0.68f)
} + Color.White

private fun shiftColorHue(color: Color, degrees: Float): Color {
    val hsl = colorToHsl(color.toArgb())
    val rotated = ((hsl[0] + degrees) % 360f + 360f) % 360f
    return Color.hsl(rotated, hsl[1], hsl[2])
}

private fun colorToHsl(argb: Int): FloatArray {
    val r = ((argb ushr 16) and 0xFF) / 255f
    val g = ((argb ushr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val maxC = maxOf(r, g, b)
    val minC = minOf(r, g, b)
    val d = maxC - minC
    val l = (maxC + minC) / 2f
    val s = if (d == 0f) 0f else (d / (1f - abs(2f * l - 1f))).coerceIn(0f, 1f)
    val h = when {
        d == 0f -> 0f
        maxC == r -> 60f * (((g - b) / d) % 6f)
        maxC == g -> 60f * (((b - r) / d) + 2f)
        else -> 60f * (((r - g) / d) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return floatArrayOf(h, s, l)
}

private val WALL_COVER = 96.dp
private val WALL_GAP = 10.dp
private val WALL_BLEED = 90.dp
private const val WALL_ROWS = 3
private const val WALL_SPEED_DP = 16f

private const val CARD_WIDTH = 405f
private const val CARD_HEIGHT = 720f
private const val EXPORT_W = 1080
private const val EXPORT_H = 1920

private const val BAR_START = 150L
private const val BAR_STAGGER = 45L
private const val BAR_GROW = 520L
private const val SHAKE_MS = 420f
private const val BURST_SECONDS = 1.6f
private const val PAGE_MS = 15_000f
private const val BUILD_MIN_MS = 1_200L
private const val BUILD_MAX_MS = 2_500L
private const val LOOKUPS_AT_ONCE = 3
private const val SNAP_LEAD_MS = 250L
private const val SWIPE_PX = 120f
private const val TYPE_DELAY = 250L
private const val TYPE_MS = 38L
private const val RIBBON_START = 1_500L
private const val RIBBON_MS = 9_000L
