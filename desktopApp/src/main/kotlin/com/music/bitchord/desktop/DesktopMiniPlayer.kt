package com.music.bitchord.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import bitchord.desktopapp.generated.resources.Res
import bitchord.desktopapp.generated.resources.logo
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.CARD_ART_PX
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
    val canResumeLastPlayed: Boolean = false,
    val isLiked: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: DesktopRepeatMode = DesktopRepeatMode.OFF,
    val isMuted: Boolean = false,
    val muteAvailable: Boolean = true,
    val outputLabel: String? = null,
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
    @Volatile private var likedSongIds: Set<String> = emptySet()
    @Volatile private var shuffleEnabled: Boolean = false
    @Volatile private var repeatMode: DesktopRepeatMode = DesktopRepeatMode.OFF
    @Volatile private var isMuted: Boolean = false
    @Volatile private var muteAvailable: Boolean = true
    @Volatile private var outputLabel: String? = null
    @Volatile private var hasPreviousProvider: () -> Boolean = { false }
    @Volatile private var hasLastPlayedProvider: () -> Boolean = { false }

    @Volatile private var onPlayPause: () -> Unit = {}
    @Volatile private var onPrevious: () -> Unit = {}
    @Volatile private var onNext: () -> Unit = {}
    @Volatile private var onSeek: (Float) -> Unit = {}
    @Volatile private var onExpandMain: () -> Unit = {}
    @Volatile private var canStayHiddenInBackground: () -> Boolean = { false }
    @Volatile private var onToggleShuffle: () -> Unit = {}
    @Volatile private var onCycleRepeat: () -> Unit = {}
    @Volatile private var onToggleLike: (Song) -> Unit = {}
    @Volatile private var onAddToPlaylist: (Song) -> Unit = {}
    @Volatile private var onShare: (Song) -> Unit = {}
    @Volatile private var onToggleMute: () -> Unit = {}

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
        hasLastPlayed: () -> Boolean = { false },
        onToggleShuffle: () -> Unit = {},
        onCycleRepeat: () -> Unit = {},
        onToggleLike: (Song) -> Unit = {},
        onAddToPlaylist: (Song) -> Unit = {},
        onShare: (Song) -> Unit = {},
        onToggleMute: () -> Unit = {},
    ) {
        this.onPlayPause = onPlayPause
        this.onPrevious = onPrevious
        this.onNext = onNext
        this.onSeek = onSeek
        this.onExpandMain = onExpandMain
        this.hasPreviousProvider = hasPrevious
        this.canStayHiddenInBackground = canStayHiddenInBackground
        this.hasLastPlayedProvider = hasLastPlayed
        this.onToggleShuffle = onToggleShuffle
        this.onCycleRepeat = onCycleRepeat
        this.onToggleLike = onToggleLike
        this.onAddToPlaylist = onAddToPlaylist
        this.onShare = onShare
        this.onToggleMute = onToggleMute
        publishSnapshot()
    }

    fun updatePlaybackOptions(
        likedIds: Set<String> = likedSongIds,
        shuffle: Boolean = shuffleEnabled,
        repeatMode: DesktopRepeatMode = this.repeatMode,
        isMuted: Boolean = this.isMuted,
        muteAvailable: Boolean = this.muteAvailable,
        outputLabel: String? = this.outputLabel,
    ) {
        this.likedSongIds = likedIds
        this.shuffleEnabled = shuffle
        this.repeatMode = repeatMode
        this.isMuted = isMuted
        this.muteAvailable = muteAvailable
        this.outputLabel = outputLabel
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
            canResumeLastPlayed = hasLastPlayedProvider(),
            isLiked = song != null && song.videoId in likedSongIds,
            shuffle = shuffleEnabled,
            repeatMode = repeatMode,
            isMuted = isMuted,
            muteAvailable = muteAvailable,
            outputLabel = outputLabel,
        )
    }

    internal fun playPause() = onPlayPause()
    internal fun previous() = onPrevious()
    internal fun next() = onNext()
    internal fun seek(fraction: Float) = onSeek(fraction)
    internal fun toggleShuffle() = onToggleShuffle()
    internal fun cycleRepeat() = onCycleRepeat()
    internal fun toggleLike() {
        snapshot.value.song?.let(onToggleLike)
    }
    internal fun addToPlaylist() {
        snapshot.value.song?.let(onAddToPlaylist)
    }
    internal fun shareCurrent() {
        snapshot.value.song?.let(onShare)
    }
    internal fun toggleMute() = onToggleMute()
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

private val MINI_PLAYER_DEFAULT_WINDOW_WIDTH = 376.dp
private val MINI_PLAYER_DEFAULT_WINDOW_HEIGHT = 172.dp
private val MINI_PLAYER_DEFAULT_ART_SIZE = 48.dp

private val MINI_PLAYER_WINDOW_WIDTH = 436.dp
private val MINI_PLAYER_WINDOW_HEIGHT = 188.dp
private val MINI_PLAYER_CARD_WIDTH = 382.dp
private val MINI_PLAYER_CARD_HEIGHT = 172.dp
private val MINI_PLAYER_ART_SIZE = 140.dp
private val MINI_PLAYER_DRAWER_WIDTH = 58.dp
private val MINI_PLAYER_DRAWER_HEIGHT = 156.dp
private val MINI_PLAYER_DRAWER_TUCK = 20.dp

private fun DesktopMiniPlayerStyle.windowSize(): DpSize = when (this) {
    DesktopMiniPlayerStyle.DEFAULT -> DpSize(MINI_PLAYER_DEFAULT_WINDOW_WIDTH, MINI_PLAYER_DEFAULT_WINDOW_HEIGHT)
    DesktopMiniPlayerStyle.STYLE_1 -> DpSize(MINI_PLAYER_WINDOW_WIDTH, MINI_PLAYER_WINDOW_HEIGHT)
}

private fun Modifier.miniPlayerShadow(elevation: Dp, shape: Shape): Modifier =
    if (DesktopPlatform.isLinux) this else shadow(elevation = elevation, shape = shape, clip = false)

@Composable
internal fun DesktopMiniPlayerWindowHost() {
    val isOpen by DesktopMiniPlayer.open.collectAsState()
    if (!isOpen) return

    val alwaysOnTop by DesktopMiniPlayer.alwaysOnTop.collectAsState()
    val snapshot by DesktopMiniPlayer.snapshot.collectAsState()
    val mainWindowVisible by DesktopWindowVisibility.visible.collectAsState()
    val themeMode by DesktopAppearanceSettings.themeMode.collectAsState()
    val seasonalThemeMode by DesktopAppearanceSettings.seasonalThemeMode.collectAsState()
    val seasonalVisualEffects by DesktopAppearanceSettings.seasonalVisualEffects.collectAsState()
    val resolvedSeasonal = remember(seasonalThemeMode) {
        DesktopAppearanceSettings.resolveSeasonalTheme(seasonalThemeMode)
    }
    val miniPlayerStyle by DesktopAppearanceSettings.miniPlayerStyle.collectAsState()
    val dark = resolveDarkTheme(themeMode, isSystemInDarkTheme())
    val palette = resolveDesktopPalette(dark, resolvedSeasonal)
    val targetWindowSize = miniPlayerStyle.windowSize()

    val windowState = rememberWindowState(
        width = targetWindowSize.width,
        height = targetWindowSize.height,
        position = WindowPosition.Aligned(Alignment.BottomEnd),
    )

    LaunchedEffect(targetWindowSize) {
        if (windowState.size != targetWindowSize) {
            windowState.size = targetWindowSize
        }
    }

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

        CompositionLocalProvider(
            LocalDesktopPalette provides palette,
            LocalDesktopSeasonalTheme provides resolvedSeasonal,
        ) {
            ProvideDesktopSeasonalClock(resolvedSeasonal, seasonalVisualEffects) {
            MaterialTheme(
                colorScheme = desktopColorSchemeFor(dark, resolvedSeasonal),
                typography = desktopTypography(),
            ) {
                WindowDraggableArea(modifier = Modifier.fillMaxSize()) {
                    DesktopMiniPlayerCard(
                        style = miniPlayerStyle,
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
                        onToggleShuffle = DesktopMiniPlayer::toggleShuffle,
                        onCycleRepeat = DesktopMiniPlayer::cycleRepeat,
                        onToggleLike = DesktopMiniPlayer::toggleLike,
                        onAddToPlaylist = DesktopMiniPlayer::addToPlaylist,
                        onShare = DesktopMiniPlayer::shareCurrent,
                        onToggleMute = DesktopMiniPlayer::toggleMute,
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun DesktopMiniPlayerCard(
    style: DesktopMiniPlayerStyle,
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
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onToggleMute: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val seasonalTheme = LocalDesktopSeasonalTheme.current
    val seasonalEffects by DesktopAppearanceSettings.seasonalVisualEffects.collectAsState()
    val reduceAnimation by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val marqueeEnabled = !reduceAnimation && snapshot.isPlaying
    val song = snapshot.song
    val artworkPalette = rememberDesktopArtworkPalette(song?.thumbnailUrl)
    val coverTint = if (song != null) artworkPalette.primary else DesktopAccent

    val effectiveSeasonal = if (seasonalEffects) seasonalTheme else ResolvedSeasonalTheme.NONE
    val baseBg = when (effectiveSeasonal) {
        ResolvedSeasonalTheme.WINTER -> if (palette.isDark) {
            Color(0xFF102032).copy(alpha = 0.86f)
        } else {
            Color(0xFFEAF5FF).copy(alpha = 0.92f)
        }
        ResolvedSeasonalTheme.CHRISTMAS -> if (palette.isDark) {
            Color(0xFF112018).copy(alpha = 0.91f)
        } else {
            Color(0xFFF3F8F4).copy(alpha = 0.94f)
        }
        ResolvedSeasonalTheme.NONE -> if (palette.isDark) {
            Color(0xFF14161D).copy(alpha = 0.93f)
        } else {
            Color(0xFFF6F7FA).copy(alpha = 0.95f)
        }
    }
    val coverWash = coverTint.copy(alpha = if (palette.isDark) 0.16f else 0.09f)
    val borderColor = when (effectiveSeasonal) {
        ResolvedSeasonalTheme.WINTER -> if (palette.isDark) Color(0xFFBBE9FF).copy(alpha = 0.36f) else Color(0xFF0284C7).copy(alpha = 0.28f)
        ResolvedSeasonalTheme.CHRISTMAS -> if (palette.isDark) Color(0xFFFCD34D).copy(alpha = 0.32f) else Color(0xFFB45309).copy(alpha = 0.26f)
        ResolvedSeasonalTheme.NONE -> if (palette.isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
    }

    when (style) {
        DesktopMiniPlayerStyle.DEFAULT -> DesktopMiniPlayerDefaultCard(
            snapshot = snapshot,
            marqueeEnabled = marqueeEnabled,
            alwaysOnTop = alwaysOnTop,
            mainWindowVisible = mainWindowVisible,
            baseBg = baseBg,
            coverWash = coverWash,
            borderColor = borderColor,
            onToggleAlwaysOnTop = onToggleAlwaysOnTop,
            onToggleMainWindow = onToggleMainWindow,
            onExpandMain = onExpandMain,
            onClose = onClose,
            onPlayPause = onPlayPause,
            onPrevious = onPrevious,
            onNext = onNext,
            onSeek = onSeek,
            onToggleShuffle = onToggleShuffle,
            onCycleRepeat = onCycleRepeat,
            onToggleLike = onToggleLike,
            onToggleMute = onToggleMute,
        )

        DesktopMiniPlayerStyle.STYLE_1 -> DesktopMiniPlayerCapsuleCard(
            snapshot = snapshot,
            marqueeEnabled = marqueeEnabled,
            reduceAnimation = reduceAnimation,
            alwaysOnTop = alwaysOnTop,
            mainWindowVisible = mainWindowVisible,
            coverTint = coverTint,
            baseBg = baseBg,
            coverWash = coverWash,
            borderColor = borderColor,
            onToggleAlwaysOnTop = onToggleAlwaysOnTop,
            onToggleMainWindow = onToggleMainWindow,
            onExpandMain = onExpandMain,
            onClose = onClose,
            onPlayPause = onPlayPause,
            onPrevious = onPrevious,
            onNext = onNext,
            onSeek = onSeek,
            onToggleShuffle = onToggleShuffle,
            onCycleRepeat = onCycleRepeat,
            onToggleLike = onToggleLike,
            onAddToPlaylist = onAddToPlaylist,
            onShare = onShare,
            onToggleMute = onToggleMute,
        )
    }
}

@Composable
private fun Modifier.miniPlayerCardSurface(
    shape: Shape,
    baseBg: Color,
    coverWash: Color,
    borderColor: Color,
    isDark: Boolean,
): Modifier =
    miniPlayerShadow(elevation = 14.dp, shape = shape)
        .clip(shape)
        .background(baseBg)
        .background(Brush.horizontalGradient(listOf(Color.Transparent, coverWash)))
        .background(
            Brush.verticalGradient(
                if (isDark) {
                    listOf(
                        Color.White.copy(alpha = 0.055f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.16f),
                    )
                } else {
                    listOf(
                        Color.White.copy(alpha = 0.50f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.03f),
                    )
                },
            ),
        )
        .border(1.dp, borderColor, shape)
        .desktopSeasonalGlassFrost(shape, frostStrength = 1.02f, seedBias = 41.3f)

@Composable
private fun DesktopMiniPlayerDefaultCard(
    snapshot: DesktopMiniPlayerSnapshot,
    marqueeEnabled: Boolean,
    alwaysOnTop: Boolean,
    mainWindowVisible: Boolean,
    baseBg: Color,
    coverWash: Color,
    borderColor: Color,
    onToggleAlwaysOnTop: () -> Unit,
    onToggleMainWindow: () -> Unit,
    onExpandMain: () -> Unit,
    onClose: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleMute: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val song = snapshot.song
    val hasSong = song != null
    val cardShape = RoundedCornerShape(18.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .miniPlayerCardSurface(cardShape, baseBg, coverWash, borderColor, palette.isDark)
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(MINI_PLAYER_DEFAULT_ART_SIZE)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.ink.copy(alpha = 0.08f))
                        .border(1.dp, borderColor, RoundedCornerShape(10.dp))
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
                            imageVector = BitChordIcons.MusicNote,
                            contentDescription = null,
                            tint = palette.secondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = song?.title ?: DesktopStrings["d_nothing_playing", "Nothing playing"],
                        color = palette.ink,
                        fontSize = 14.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Bold,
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
                        color = palette.ink.copy(alpha = 0.80f),
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Medium,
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
                        onClick = onToggleLike,
                        enabled = hasSong,
                        size = 20.dp,
                    ) {
                        Icon(
                            imageVector = if (snapshot.isLiked) BitChordIcons.HeartFilled else BitChordIcons.Heart,
                            contentDescription = DesktopStrings["like", "Like"],
                            tint = if (snapshot.isLiked) {
                                Color(0xFFFF4D6D)
                            } else {
                                palette.secondary.copy(alpha = if (hasSong) 0.78f else 0.35f)
                            },
                            modifier = Modifier.size(12.5.dp),
                        )
                    }
                    MiniPlayerIconButton(
                        onClick = onToggleMute,
                        enabled = snapshot.muteAvailable,
                        size = 20.dp,
                    ) {
                        Icon(
                            imageVector = if (snapshot.isMuted) {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = DesktopStrings["d_volume", "Volume"],
                            tint = when {
                                !snapshot.muteAvailable -> palette.secondary.copy(alpha = 0.35f)
                                snapshot.isMuted -> DesktopAccent
                                else -> palette.secondary.copy(alpha = 0.78f)
                            },
                            modifier = Modifier.size(12.5.dp),
                        )
                    }
                    MiniPlayerWindowButtons(
                        alwaysOnTop = alwaysOnTop,
                        mainWindowVisible = mainWindowVisible,
                        onToggleAlwaysOnTop = onToggleAlwaysOnTop,
                        onToggleMainWindow = onToggleMainWindow,
                        onClose = onClose,
                    )
                }
            }

            MiniPlayerLyricLine(
                snapshot = snapshot,
                marqueeEnabled = marqueeEnabled,
                showFallback = false,
            )

            MiniPlayerScrubberAndTransport(
                snapshot = snapshot,
                onSeek = onSeek,
                onToggleShuffle = onToggleShuffle,
                onPrevious = onPrevious,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onCycleRepeat = onCycleRepeat,
            )
        }
    }
}

@Composable
private fun DesktopMiniPlayerCapsuleCard(
    snapshot: DesktopMiniPlayerSnapshot,
    marqueeEnabled: Boolean,
    reduceAnimation: Boolean,
    alwaysOnTop: Boolean,
    mainWindowVisible: Boolean,
    coverTint: Color,
    baseBg: Color,
    coverWash: Color,
    borderColor: Color,
    onToggleAlwaysOnTop: () -> Unit,
    onToggleMainWindow: () -> Unit,
    onExpandMain: () -> Unit,
    onClose: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onToggleMute: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val song = snapshot.song
    var drawerOpen by remember { mutableStateOf(false) }

    val cardShape = RoundedCornerShape(
        topStart = 24.dp,
        bottomStart = 24.dp,
        topEnd = 86.dp,
        bottomEnd = 86.dp,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(8.dp),
    ) {
        AnimatedVisibility(
            visible = drawerOpen,
            modifier = Modifier.align(Alignment.CenterStart),
            enter = if (reduceAnimation) {
                EnterTransition.None
            } else {
                slideInHorizontally(
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                ) { it / 2 } + fadeIn(tween(durationMillis = 180))
            },
            exit = if (reduceAnimation) {
                ExitTransition.None
            } else {
                slideOutHorizontally(
                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                ) { it / 2 } + fadeOut(tween(durationMillis = 140))
            },
        ) {
            MiniPlayerActionDrawer(
                snapshot = snapshot,
                coverTint = coverTint,
                onToggleLike = onToggleLike,
                onAddToPlaylist = onAddToPlaylist,
                onShare = onShare,
                onToggleMute = onToggleMute,
            )
        }

        // Main asymmetric capsule card anchored to the right so opening the left strip never shifts the card.
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(MINI_PLAYER_CARD_WIDTH)
                .height(MINI_PLAYER_CARD_HEIGHT)
                .miniPlayerCardSurface(cardShape, baseBg, coverWash, borderColor, palette.isDark)
                .padding(start = 8.dp, end = 16.dp, top = 11.dp, bottom = 11.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Left-edge 3-dot toggle for the docked action strip
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .fillMaxHeight()
                        .padding(top = 2.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    MiniPlayerIconButton(
                        onClick = { drawerOpen = !drawerOpen },
                        size = 24.dp,
                    ) {
                        Icon(
                            imageVector = if (drawerOpen) Icons.Rounded.MoreHoriz else Icons.Rounded.MoreVert,
                            contentDescription = "Quick actions",
                            tint = DesktopAccent.copy(alpha = 0.90f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                // Track metadata, synced lyric, scrubber, and transport row
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(start = 4.dp, end = 10.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    MiniPlayerHeaderBar(
                        sourceBadge = snapshot.outputLabel ?: if (song?.localPath != null) "LOCAL" else "BITCHORD",
                        isBitPerfect = snapshot.outputLabel == "BIT-PERFECT",
                        alwaysOnTop = alwaysOnTop,
                        mainWindowVisible = mainWindowVisible,
                        onToggleAlwaysOnTop = onToggleAlwaysOnTop,
                        onToggleMainWindow = onToggleMainWindow,
                        onClose = onClose,
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = song?.title ?: DesktopStrings["d_nothing_playing", "Nothing playing"],
                            color = palette.ink,
                            fontSize = 14.5.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Bold,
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
                            color = palette.ink.copy(alpha = 0.80f),
                            fontSize = 12.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.desktopMarquee(
                                enabled = marqueeEnabled,
                                initialDelayMillis = 2000,
                                repeatDelayMillis = 2500,
                                velocityDp = 28f,
                            ),
                        )
                        MiniPlayerLyricLine(
                            snapshot = snapshot,
                            marqueeEnabled = marqueeEnabled,
                            showFallback = true,
                        )
                    }

                    MiniPlayerScrubberAndTransport(
                        snapshot = snapshot,
                        onSeek = onSeek,
                        onToggleShuffle = onToggleShuffle,
                        onPrevious = onPrevious,
                        onPlayPause = onPlayPause,
                        onNext = onNext,
                        onCycleRepeat = onCycleRepeat,
                    )
                }

                MiniPlayerArtworkCircle(
                    song = song,
                    onClick = onExpandMain,
                )
            }
        }
    }
}

@Composable
private fun MiniPlayerLyricLine(
    snapshot: DesktopMiniPlayerSnapshot,
    marqueeEnabled: Boolean,
    showFallback: Boolean,
) {
    val palette = LocalDesktopPalette.current
    val song = snapshot.song
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(15.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val lyric = snapshot.activeLyricLine
        if (!lyric.isNullOrBlank()) {
            Text(
                text = lyric,
                color = palette.secondary.copy(alpha = 0.94f),
                fontSize = 11.sp,
                lineHeight = 14.sp,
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
        } else if (song != null && showFallback) {
            Text(
                text = song.albumName?.takeIf(String::isNotBlank)
                    ?: DesktopStrings["d_mini_player_no_lyrics", "No synced lyric line"],
                color = palette.secondary.copy(alpha = 0.68f),
                fontSize = 11.sp,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MiniPlayerScrubberAndTransport(
    snapshot: DesktopMiniPlayerSnapshot,
    onSeek: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeat: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val song = snapshot.song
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
            hitTargetHeight = 12.dp,
            activeColor = DesktopAccent,
            inactiveColor = palette.ink.copy(alpha = if (palette.isDark) 0.16f else 0.14f),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatTime(displayedMs),
                color = palette.secondary.copy(alpha = 0.85f),
                fontSize = 10.5.sp,
                lineHeight = 12.sp,
            )
            Text(
                text = formatTime(snapshot.durationMs),
                color = palette.secondary.copy(alpha = 0.85f),
                fontSize = 10.5.sp,
                lineHeight = 12.sp,
                textAlign = TextAlign.End,
            )
        }
        MiniPlayerTransportRow(
            snapshot = snapshot,
            onToggleShuffle = onToggleShuffle,
            onPrevious = onPrevious,
            onPlayPause = onPlayPause,
            onNext = onNext,
            onCycleRepeat = onCycleRepeat,
        )
    }
}

@Composable
private fun MiniPlayerActionDrawer(
    snapshot: DesktopMiniPlayerSnapshot,
    coverTint: Color,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onToggleMute: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val seasonalTheme = LocalDesktopSeasonalTheme.current
    val seasonalEffects by DesktopAppearanceSettings.seasonalVisualEffects.collectAsState()
    val effectiveSeasonal = if (seasonalEffects) seasonalTheme else ResolvedSeasonalTheme.NONE
    val hasSong = snapshot.song != null
    val drawerShape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
    val baseStrip = when (effectiveSeasonal) {
        ResolvedSeasonalTheme.WINTER -> if (palette.isDark) Color(0xFF15273B).copy(alpha = 0.90f) else Color(0xFFE4F2FF).copy(alpha = 0.94f)
        ResolvedSeasonalTheme.CHRISTMAS -> if (palette.isDark) Color(0xFF15251D).copy(alpha = 0.94f) else Color(0xFFEDF5F0).copy(alpha = 0.95f)
        ResolvedSeasonalTheme.NONE -> if (palette.isDark) Color(0xFF21242E).copy(alpha = 0.96f) else Color(0xFFEAECEF).copy(alpha = 0.96f)
    }
    val stripBorder = if (palette.isDark) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.10f)

    var copiedLink by remember { mutableStateOf(false) }
    LaunchedEffect(copiedLink) {
        if (copiedLink) {
            delay(1500L)
            copiedLink = false
        }
    }

    Box(
        modifier = Modifier
            .width(MINI_PLAYER_DRAWER_WIDTH)
            .height(MINI_PLAYER_DRAWER_HEIGHT)
            .miniPlayerShadow(elevation = 10.dp, shape = drawerShape)
            .clip(drawerShape)
            .background(baseStrip)
            .background(coverTint.copy(alpha = if (palette.isDark) 0.24f else 0.16f))
            .border(1.dp, stripBorder, drawerShape)
            .desktopSeasonalGlassFrost(drawerShape, frostStrength = 0.95f, seedBias = 63.7f)
            .padding(end = MINI_PLAYER_DRAWER_TUCK, top = 8.dp, bottom = 8.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            MiniPlayerIconButton(
                onClick = onToggleLike,
                enabled = hasSong,
                size = 28.dp,
                filled = snapshot.isLiked,
            ) {
                Icon(
                    imageVector = if (snapshot.isLiked) BitChordIcons.HeartFilled else BitChordIcons.Heart,
                    contentDescription = if (snapshot.isLiked) {
                        DesktopStrings["remove_from_liked", "Remove from Liked Music"]
                    } else {
                        DesktopStrings["like", "Like"]
                    },
                    tint = if (snapshot.isLiked) {
                        Color(0xFFFF4D6D)
                    } else {
                        palette.ink.copy(alpha = if (hasSong) 0.88f else 0.35f)
                    },
                    modifier = Modifier.size(16.dp),
                )
            }
            MiniPlayerIconButton(
                onClick = onAddToPlaylist,
                enabled = hasSong,
                size = 28.dp,
            ) {
                Icon(
                    imageVector = BitChordIcons.Plus,
                    contentDescription = DesktopStrings["add_to_playlist", "Add to playlist"],
                    tint = palette.ink.copy(alpha = if (hasSong) 0.88f else 0.35f),
                    modifier = Modifier.size(16.dp),
                )
            }
            MiniPlayerIconButton(
                onClick = {
                    onShare()
                    copiedLink = true
                },
                enabled = hasSong,
                size = 28.dp,
            ) {
                Icon(
                    imageVector = if (copiedLink) Icons.Rounded.Check else Icons.Rounded.Share,
                    contentDescription = DesktopStrings["share", "Share"],
                    tint = if (copiedLink) {
                        DesktopAccent
                    } else {
                        palette.ink.copy(alpha = if (hasSong) 0.88f else 0.35f)
                    },
                    modifier = Modifier.size(15.dp),
                )
            }
            MiniPlayerIconButton(
                onClick = onToggleMute,
                enabled = snapshot.muteAvailable,
                size = 28.dp,
                filled = snapshot.isMuted && snapshot.muteAvailable,
            ) {
                Icon(
                    imageVector = if (snapshot.isMuted) {
                        Icons.AutoMirrored.Rounded.VolumeOff
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    contentDescription = DesktopStrings["d_volume", "Volume"],
                    tint = palette.ink.copy(
                        alpha = when {
                            !snapshot.muteAvailable -> 0.35f
                            snapshot.isMuted -> 1f
                            else -> 0.88f
                        },
                    ),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun MiniPlayerHeaderBar(
    sourceBadge: String,
    isBitPerfect: Boolean,
    alwaysOnTop: Boolean,
    mainWindowVisible: Boolean,
    onToggleAlwaysOnTop: () -> Unit,
    onToggleMainWindow: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = sourceBadge,
            color = if (isBitPerfect) DesktopAccent else palette.secondary.copy(alpha = 0.78f),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        MiniPlayerWindowButtons(
            alwaysOnTop = alwaysOnTop,
            mainWindowVisible = mainWindowVisible,
            onToggleAlwaysOnTop = onToggleAlwaysOnTop,
            onToggleMainWindow = onToggleMainWindow,
            onClose = onClose,
        )
    }
}

@Composable
private fun MiniPlayerWindowButtons(
    alwaysOnTop: Boolean,
    mainWindowVisible: Boolean,
    onToggleAlwaysOnTop: () -> Unit,
    onToggleMainWindow: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiniPlayerIconButton(
            onClick = onToggleAlwaysOnTop,
            size = 20.dp,
        ) {
            Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = DesktopStrings["d_mini_player_pin", "Always on top"],
                tint = if (alwaysOnTop) DesktopAccent else palette.secondary.copy(alpha = 0.72f),
                modifier = Modifier.size(12.5.dp),
            )
        }
        MiniPlayerIconButton(
            onClick = onToggleMainWindow,
            size = 20.dp,
        ) {
            Icon(
                imageVector = if (mainWindowVisible) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                contentDescription = if (mainWindowVisible) {
                    DesktopStrings["d_hide_main_window", "Hide main window"]
                } else {
                    DesktopStrings["d_show_main_window", "Show main window"]
                },
                tint = if (mainWindowVisible) palette.secondary.copy(alpha = 0.72f) else DesktopAccent,
                modifier = Modifier.size(12.5.dp),
            )
        }
        MiniPlayerIconButton(
            onClick = onClose,
            size = 20.dp,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = DesktopStrings["close", "Close"],
                tint = palette.secondary.copy(alpha = 0.78f),
                modifier = Modifier.size(13.5.dp),
            )
        }
    }
}

@Composable
private fun MiniPlayerTransportRow(
    snapshot: DesktopMiniPlayerSnapshot,
    onToggleShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeat: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val hasSong = snapshot.song != null
    val canPlayPause = hasSong || snapshot.canResumeLastPlayed

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiniPlayerIconButton(
            onClick = onToggleShuffle,
            enabled = hasSong,
            size = 26.dp,
        ) {
            Icon(
                imageVector = BitChordIcons.Shuffle,
                contentDescription = DesktopStrings["shuffle", "Shuffle"],
                tint = when {
                    !hasSong -> palette.secondary.copy(alpha = 0.35f)
                    snapshot.shuffle -> DesktopAccent
                    else -> palette.secondary.copy(alpha = 0.76f)
                },
                modifier = Modifier.size(14.dp),
            )
        }
        Spacer(Modifier.width(4.dp))
        MiniPlayerIconButton(
            onClick = onPrevious,
            enabled = hasSong && snapshot.previousEnabled,
            size = 28.dp,
        ) {
            Icon(
                imageVector = Icons.Rounded.FastRewind,
                contentDescription = DesktopStrings["widget_previous", "Previous"],
                tint = if (hasSong && snapshot.previousEnabled) {
                    palette.ink
                } else {
                    palette.secondary.copy(alpha = 0.35f)
                },
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .requiredSize(34.dp)
                .clip(CircleShape)
                .background(palette.ink.copy(alpha = if (palette.isDark) 0.10f else 0.06f))
                .border(
                    width = 1.4.dp,
                    color = if (canPlayPause) DesktopAccent.copy(alpha = 0.88f) else palette.secondary.copy(alpha = 0.35f),
                    shape = CircleShape,
                )
                .clickable(enabled = canPlayPause, onClick = onPlayPause),
            contentAlignment = Alignment.Center,
        ) {
            if (snapshot.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    color = DesktopAccent,
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = if (snapshot.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (snapshot.isPlaying) "Pause" else "Play",
                    tint = if (canPlayPause) DesktopAccent else palette.secondary.copy(alpha = 0.40f),
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        MiniPlayerIconButton(
            onClick = onNext,
            enabled = hasSong,
            size = 28.dp,
        ) {
            Icon(
                imageVector = Icons.Rounded.FastForward,
                contentDescription = DesktopStrings["widget_next", "Next"],
                tint = if (hasSong) palette.ink else palette.secondary.copy(alpha = 0.35f),
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(4.dp))
        MiniPlayerIconButton(
            onClick = onCycleRepeat,
            enabled = hasSong,
            size = 26.dp,
        ) {
            val repeatTint = when {
                !hasSong -> palette.secondary.copy(alpha = 0.35f)
                snapshot.repeatMode != DesktopRepeatMode.OFF -> DesktopAccent
                else -> palette.secondary.copy(alpha = 0.76f)
            }
            if (snapshot.repeatMode == DesktopRepeatMode.ONE) {
                Text(
                    text = "1",
                    color = repeatTint,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                )
            } else {
                Icon(
                    imageVector = BitChordIcons.Repeat,
                    contentDescription = "Repeat ${snapshot.repeatMode.label()}",
                    tint = repeatTint,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun MiniPlayerArtworkCircle(
    song: Song?,
    onClick: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val ringColor = if (palette.isDark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.12f)
    Box(
        modifier = Modifier
            .size(MINI_PLAYER_ART_SIZE)
            .clip(CircleShape)
            .background(palette.ink.copy(alpha = 0.08f))
            .border(1.25.dp, ringColor, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (song != null) {
            key(song.videoId, song.thumbnailUrl) {
                DesktopArtwork(
                    url = song.thumbnailUrl,
                    modifier = Modifier.fillMaxSize(),
                    px = CARD_ART_PX,
                )
            }
        } else {
            Icon(
                imageVector = BitChordIcons.MusicNote,
                contentDescription = null,
                tint = palette.secondary,
                modifier = Modifier.size(34.dp),
            )
        }
    }
}

@Composable
private fun MiniPlayerIconButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: Dp = 28.dp,
    filled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .alpha(if (enabled) 1f else 0.7f)
            .then(
                if (filled) {
                    Modifier.background(palette.ink.copy(alpha = if (palette.isDark) 0.14f else 0.09f))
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
