package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import bitchord.desktopapp.generated.resources.Res
import bitchord.desktopapp.generated.resources.logo
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.ui.icons.BitChordIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

internal data class DesktopMiniPlayerSnapshot(
    val song: Song? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val activeLyricLine: String? = null,
    val previousEnabled: Boolean = false,
)

/**
 * State and compact always-on-top floating window for controlling playback and viewing the
 * active lyric line without keeping the full application window open.
 *
 * Collects [DesktopPlaybackEngine.state] directly on its own background scope so controls,
 * artwork, track titles, and lyrics stay live even when the main window is closed to the tray.
 */
internal object DesktopMiniPlayer {
    private const val KEY_ALWAYS_ON_TOP = "mini_player_always_on_top"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var engineJob: Job? = null
    private var lyricsFallbackJob: Job? = null

    private val _open = MutableStateFlow(false)
    val open: StateFlow<Boolean> = _open.asStateFlow()

    private val _alwaysOnTop = MutableStateFlow(
        DesktopPersistence().boolean(KEY_ALWAYS_ON_TOP, true),
    )
    val alwaysOnTop: StateFlow<Boolean> = _alwaysOnTop.asStateFlow()

    private val _snapshot = MutableStateFlow(DesktopMiniPlayerSnapshot())
    val snapshot: StateFlow<DesktopMiniPlayerSnapshot> = _snapshot.asStateFlow()

    @Volatile private var lastPlayback = DesktopPlaybackState()
    @Volatile private var lyricsByVideoId: Pair<String, List<LyricLine>?>? = null
    @Volatile private var lyricsOffsetMs: Int = 0
    @Volatile private var hasPreviousProvider: () -> Boolean = { false }

    @Volatile private var onPlayPause: () -> Unit = {}
    @Volatile private var onPrevious: () -> Unit = {}
    @Volatile private var onNext: () -> Unit = {}
    @Volatile private var onSeek: (Float) -> Unit = {}
    @Volatile private var onExpandMain: () -> Unit = {}
    @Volatile private var canStayHiddenInBackground: () -> Boolean = { false }

    fun open() {
        publishSnapshot()
        _open.value = true
    }

    fun close() {
        _open.value = false
        if (!DesktopWindowVisibility.visible.value && !canStayHiddenInBackground()) {
            onExpandMain()
        }
    }

    fun toggle() {
        if (_open.value) close() else open()
    }

    fun setAlwaysOnTop(enabled: Boolean) {
        if (_alwaysOnTop.value == enabled) return
        _alwaysOnTop.value = enabled
        DesktopPersistence().saveBoolean(KEY_ALWAYS_ON_TOP, enabled)
    }

    fun bindEngine(engine: DesktopPlaybackEngine) {
        engineJob?.cancel()
        engineJob = scope.launch {
            engine.state.collect { state ->
                val songChanged = state.song?.videoId != lastPlayback.song?.videoId
                lastPlayback = state
                if (_open.value) {
                    publishSnapshot()
                }
                if (songChanged) {
                    scheduleFallbackLyricsLookup(state.song, state.durationMs)
                }
            }
        }
    }

    fun bindActions(
        onPlayPause: () -> Unit,
        onPrevious: () -> Unit,
        onNext: () -> Unit,
        onSeek: (Float) -> Unit,
        onExpandMain: () -> Unit,
        hasPrevious: () -> Boolean = { false },
        canStayHiddenInBackground: () -> Boolean = { false },
    ) {
        this.onPlayPause = onPlayPause
        this.onPrevious = onPrevious
        this.onNext = onNext
        this.onSeek = onSeek
        this.onExpandMain = onExpandMain
        this.hasPreviousProvider = hasPrevious
        this.canStayHiddenInBackground = canStayHiddenInBackground
        publishSnapshot()
    }

    fun updateLyrics(videoId: String?, lines: List<LyricLine>?, offsetMs: Int) {
        lyricsByVideoId = videoId?.let { it to lines }
        lyricsOffsetMs = offsetMs
        if (videoId != null && lines != null) {
            lyricsFallbackJob?.cancel()
        }
        publishSnapshot()
    }

    private fun scheduleFallbackLyricsLookup(song: Song?, knownDurationMs: Long) {
        lyricsFallbackJob?.cancel()
        val target = song ?: return
        if (lyricsByVideoId?.first == target.videoId && !lyricsByVideoId?.second.isNullOrEmpty()) return
        lyricsFallbackJob = scope.launch {
            // Give the main window a moment to supply lyrics when visible, avoiding duplicate lookups.
            delay(350L)
            if (!_open.value) return@launch
            if (lastPlayback.song?.videoId != target.videoId) return@launch
            if (lyricsByVideoId?.first == target.videoId && !lyricsByVideoId?.second.isNullOrEmpty()) return@launch
            val lengthMs = lastPlayback.durationMs.takeIf { it > 0L }
                ?: knownDurationMs.takeIf { it > 0L }
                ?: target.durationMillis()
            if (lengthMs <= 0L) return@launch
            DesktopLyricsClient.lookup(target, lengthMs).onSuccess { fetched ->
                if (lastPlayback.song?.videoId == target.videoId) {
                    lyricsByVideoId = target.videoId to fetched.lines
                    publishSnapshot()
                }
            }
        }
    }

    private fun publishSnapshot() {
        val playback = lastPlayback
        val song = playback.song
        val lines = song?.videoId?.let { vid ->
            lyricsByVideoId?.takeIf { it.first == vid }?.second
        }
        _snapshot.value = DesktopMiniPlayerSnapshot(
            song = song,
            isPlaying = playback.isPlaying,
            isLoading = playback.isLoading,
            positionMs = playback.positionMs,
            durationMs = playback.durationMs,
            activeLyricLine = resolveActiveLyricLine(
                lines = lines,
                positionMs = playback.positionMs,
                offsetMs = lyricsOffsetMs,
            ),
            previousEnabled = hasPreviousProvider() || playback.positionMs > BACK_RESTARTS_AFTER_MS,
        )
    }

    internal fun playPause() = onPlayPause()
    internal fun previous() = onPrevious()
    internal fun next() = onNext()
    internal fun seek(fraction: Float) = onSeek(fraction)
    internal fun expandMain() {
        onExpandMain()
        _open.value = false
    }

    /**
     * Resolves the single active synced lyric line at [positionMs] (adjusted by [offsetMs]).
     */
    fun resolveActiveLyricLine(
        lines: List<LyricLine>?,
        positionMs: Long,
        offsetMs: Int = 0,
    ): String? {
        if (lines.isNullOrEmpty()) return null
        val targetMs = (positionMs + offsetMs).coerceAtLeast(0L)
        var best: LyricLine? = null
        for (line in lines) {
            if (line.timeMs <= targetMs) {
                if (!line.isGap && line.text.isNotBlank()) {
                    best = line
                }
            } else {
                break
            }
        }
        return best?.text?.trim()?.takeIf(String::isNotBlank)
    }
}

@Composable
internal fun DesktopMiniPlayerWindowHost() {
    val isOpen by DesktopMiniPlayer.open.collectAsState()
    if (!isOpen) return

    val alwaysOnTop by DesktopMiniPlayer.alwaysOnTop.collectAsState()
    val snapshot by DesktopMiniPlayer.snapshot.collectAsState()
    val mainWindowVisible by DesktopWindowVisibility.visible.collectAsState()
    val themeMode by DesktopAppearanceSettings.themeMode.collectAsState()
    val dark = resolveDarkTheme(themeMode, isSystemInDarkTheme())
    val palette = if (dark) DesktopDarkPalette else DesktopLightPalette

    val windowState = rememberWindowState(
        width = 376.dp,
        height = 166.dp,
        position = WindowPosition.Aligned(Alignment.BottomEnd),
    )

    Window(
        onCloseRequest = DesktopMiniPlayer::close,
        state = windowState,
        title = DesktopStrings["d_mini_player", "Mini Player"],
        icon = painterResource(Res.drawable.logo),
        undecorated = true,
        transparent = true,
        resizable = false,
        alwaysOnTop = alwaysOnTop,
        onPreviewKeyEvent = { event ->
            DesktopKeyboardShortcuts.dispatchMiniPlayer(
                event = event,
                onPlayPause = DesktopMiniPlayer::playPause,
                onPrevious = DesktopMiniPlayer::previous,
                onNext = DesktopMiniPlayer::next,
                onCloseMiniPlayer = DesktopMiniPlayer::close,
            )
        },
    ) {
        LaunchedEffect(window) {
            window.background = java.awt.Color(0, 0, 0, 0)
            window.contentPane.background = java.awt.Color(0, 0, 0, 0)
            (window.contentPane as? javax.swing.JComponent)?.isOpaque = false
            window.rootPane.isOpaque = false
            window.addWindowFocusListener(object : java.awt.event.WindowFocusListener {
                override fun windowGainedFocus(e: java.awt.event.WindowEvent?) = Unit
                override fun windowLostFocus(e: java.awt.event.WindowEvent?) {
                    DesktopKeyboardShortcuts.clearTransientState()
                }
            })
        }

        CompositionLocalProvider(LocalDesktopPalette provides palette) {
            MaterialTheme(
                colorScheme = desktopColorSchemeFor(dark),
                typography = desktopTypography(),
            ) {
                WindowDraggableArea(modifier = Modifier.fillMaxSize()) {
                    DesktopMiniPlayerCard(
                        snapshot = snapshot,
                        alwaysOnTop = alwaysOnTop,
                        mainWindowVisible = mainWindowVisible,
                        onToggleAlwaysOnTop = { DesktopMiniPlayer.setAlwaysOnTop(!alwaysOnTop) },
                        onToggleMainWindow = {
                            if (mainWindowVisible) {
                                DesktopWindowVisibility.hide()
                            } else {
                                DesktopMiniPlayer.expandMain()
                            }
                        },
                        onExpandMain = DesktopMiniPlayer::expandMain,
                        onClose = DesktopMiniPlayer::close,
                        onPlayPause = DesktopMiniPlayer::playPause,
                        onPrevious = DesktopMiniPlayer::previous,
                        onNext = DesktopMiniPlayer::next,
                        onSeek = DesktopMiniPlayer::seek,
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopMiniPlayerCard(
    snapshot: DesktopMiniPlayerSnapshot,
    alwaysOnTop: Boolean,
    mainWindowVisible: Boolean,
    onToggleAlwaysOnTop: () -> Unit,
    onToggleMainWindow: () -> Unit,
    onExpandMain: () -> Unit,
    onClose: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Float) -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val reduceAnimation by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val marqueeEnabled = !reduceAnimation && snapshot.isPlaying
    val song = snapshot.song
    val shape = RoundedCornerShape(18.dp)
    val baseBg = if (palette.isDark) Color(0xFF15161B).copy(alpha = 0.94f) else Color(0xFFF6F7FA).copy(alpha = 0.95f)
    val accentWash = DesktopAccent.copy(alpha = if (palette.isDark) 0.14f else 0.08f)
    val borderColor = if (palette.isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.11f)

    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(0f) }
    val liveProgress = if (snapshot.durationMs > 0L) {
        (snapshot.positionMs.toFloat() / snapshot.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val displayedProgress = if (isSeeking) seekFraction else liveProgress
    val displayedMs = if (isSeeking) {
        (seekFraction * snapshot.durationMs).toLong().coerceIn(0L, snapshot.durationMs.coerceAtLeast(0L))
    } else {
        snapshot.positionMs.coerceIn(0L, snapshot.durationMs.coerceAtLeast(0L))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(6.dp)
            .shadow(14.dp, shape)
            .clip(shape)
            .background(baseBg)
            .background(
                Brush.linearGradient(listOf(accentWash, Color.Transparent)),
            )
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top row: artwork, track metadata, window actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.ink.copy(alpha = 0.08f))
                        .clickable(onClick = onExpandMain),
                    contentAlignment = Alignment.Center,
                ) {
                    if (song != null) {
                        key(song.videoId, song.thumbnailUrl) {
                            DesktopArtwork(
                                url = song.thumbnailUrl,
                                modifier = Modifier.fillMaxSize(),
                                px = ROW_ART_PX,
                            )
                        }
                    } else {
                        Icon(
                            BitChordIcons.MusicNote,
                            contentDescription = null,
                            tint = palette.secondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Spacer(Modifier.width(10.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = song?.title ?: DesktopStrings["d_nothing_playing", "Nothing playing"],
                        color = palette.ink,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.desktopMarquee(
                            enabled = marqueeEnabled,
                            initialDelayMillis = 2000,
                            repeatDelayMillis = 2500,
                            velocityDp = 28f,
                        ),
                    )
                    Text(
                        text = song?.artist ?: "BitChord Desktop",
                        color = palette.secondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.desktopMarquee(
                            enabled = marqueeEnabled,
                            initialDelayMillis = 2000,
                            repeatDelayMillis = 2500,
                            velocityDp = 28f,
                        ),
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MiniPlayerIconButton(
                        onClick = onToggleAlwaysOnTop,
                        size = 26.dp,
                    ) {
                        Icon(
                            Icons.Rounded.PushPin,
                            contentDescription = DesktopStrings["d_mini_player_pin", "Always on top"],
                            tint = if (alwaysOnTop) DesktopAccent else palette.secondary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    MiniPlayerIconButton(
                        onClick = onToggleMainWindow,
                        size = 26.dp,
                    ) {
                        Icon(
                            if (mainWindowVisible) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                            contentDescription = if (mainWindowVisible) {
                                DesktopStrings["d_hide_main_window", "Hide main window"]
                            } else {
                                DesktopStrings["d_show_main_window", "Show main window"]
                            },
                            tint = if (mainWindowVisible) palette.secondary else DesktopAccent,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    MiniPlayerIconButton(
                        onClick = onClose,
                        size = 26.dp,
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = DesktopStrings["close", "Close"],
                            tint = palette.secondary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }

            // Middle row: single active synced lyric line
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                val lyric = snapshot.activeLyricLine
                if (!lyric.isNullOrBlank()) {
                    Text(
                        text = lyric,
                        color = palette.ink.copy(alpha = 0.90f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.desktopMarquee(
                            enabled = marqueeEnabled,
                            initialDelayMillis = 1500,
                            repeatDelayMillis = 2000,
                            velocityDp = 28f,
                        ),
                    )
                } else if (song != null) {
                    Text(
                        text = song.albumName?.takeIf(String::isNotBlank)
                            ?: DesktopStrings["d_mini_player_no_lyrics", "No synced lyric line"],
                        color = palette.secondary.copy(alpha = 0.72f),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Bottom row: progress bar + transport controls
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                DesktopThinSlider(
                    value = displayedProgress,
                    onValueChange = { frac ->
                        isSeeking = true
                        seekFraction = frac
                    },
                    onValueChangeFinished = {
                        isSeeking = false
                        onSeek(seekFraction)
                    },
                    enabled = song != null && snapshot.durationMs > 0L,
                    idleHeight = 3.dp,
                    activeHeight = 5.dp,
                    activeColor = DesktopAccent,
                    modifier = Modifier.fillMaxWidth().height(12.dp),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatTime(displayedMs),
                        color = palette.secondary,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(42.dp),
                    )
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MiniPlayerIconButton(
                            onClick = onPrevious,
                            enabled = song != null && snapshot.previousEnabled,
                            size = 28.dp,
                        ) {
                            Icon(
                                Icons.Rounded.FastRewind,
                                contentDescription = DesktopStrings["widget_previous", "Previous"],
                                tint = if (song != null && snapshot.previousEnabled) {
                                    palette.ink
                                } else {
                                    palette.secondary.copy(alpha = 0.4f)
                                },
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        MiniPlayerIconButton(
                            onClick = onPlayPause,
                            enabled = song != null,
                            size = 32.dp,
                            filled = true,
                        ) {
                            if (snapshot.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    color = palette.ink,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    if (snapshot.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (snapshot.isPlaying) "Pause" else "Play",
                                    tint = palette.ink,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        MiniPlayerIconButton(
                            onClick = onNext,
                            enabled = song != null,
                            size = 28.dp,
                        ) {
                            Icon(
                                Icons.Rounded.FastForward,
                                contentDescription = DesktopStrings["widget_next", "Next"],
                                tint = if (song != null) palette.ink else palette.secondary.copy(alpha = 0.4f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Text(
                        text = formatTime(snapshot.durationMs),
                        color = palette.secondary,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(42.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerIconButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: androidx.compose.ui.unit.Dp = 28.dp,
    filled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .then(
                if (filled) {
                    Modifier.background(palette.ink.copy(alpha = if (palette.isDark) 0.12f else 0.08f))
                } else {
                    Modifier
                },
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
