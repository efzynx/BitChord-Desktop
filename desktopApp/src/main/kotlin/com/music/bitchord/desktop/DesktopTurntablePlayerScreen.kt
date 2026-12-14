package com.music.bitchord.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.settings.PlayerTheme
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.LyricsProviderState
import com.music.bitchord.ui.components.SourceQuality
import com.music.bitchord.ui.components.SourceQualityBadge
import com.music.bitchord.ui.components.menuAnchor
import com.music.bitchord.ui.components.sourceQualityBadge
import com.music.bitchord.ui.player.ArtworkMeshBackdrop
import com.music.bitchord.ui.player.LocalPlayerBackdropIntensity
import com.music.bitchord.ui.player.LocalPlayerLightTheme
import com.music.bitchord.ui.player.LocalPlayerSurfaceInk
import com.music.bitchord.ui.player.LyricsSidePanel
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.rememberArtworkColors
import com.music.bitchord.ui.player.rememberArtworkMesh
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private const val ARC_START_DEG = -62f
private const val ARC_SWEEP_DEG = 124f
private const val DISC_DEG_PER_SEC = 20f

/**
 * Turntable Main Player layout inspired by a split desktop audio stage:
 * left spinning vinyl platter with articulated tonearm, circular progress arc,
 * and vertical volume rail; right hero artist headline, audio telemetry, and
 * queue/lyrics deck; anchored by a full-width transport bar at the bottom.
 *
 * All surface fills, backdrop meshes, inks, and accents follow the active
 * BitChord Desktop theme and player palette settings.
 */
@Composable
internal fun DesktopTurntablePlayerScreen(
    song: Song,
    playedBy: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    position: PlaybackPosition,
    durationMs: Long,
    queue: List<Song>,
    queueIndex: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    repeatMode: DesktopRepeatMode,
    shuffleEnabled: Boolean,
    likeStatus: LikeStatus,
    volume: Float,
    originLabel: String,
    streamFormat: DesktopStreamFormat?,
    streamSourceId: String?,
    audioSpecLine: String?,
    audioDeviceLabel: String,
    miniPlayerOpen: Boolean,
    lyrics: List<LyricLine>?,
    lyricsSource: LyricsSource?,
    lyricsProviderStates: Map<LyricsSource, LyricsProviderState>,
    onSelectLyricsProvider: (LyricsSource) -> Unit,
    lyricsUnavailable: Boolean,
    onBack: () -> Unit,
    onToggleMiniPlayer: () -> Unit,
    onOpenAudioOutput: () -> Unit,
    onOpenMenu: () -> Unit,
    onToggleLike: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekFraction: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onJumpTo: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (browseId: String?, name: String) -> Unit,
    onOpenListenTogether: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDesktopPalette.current
    val lightTheme = LocalPlayerLightTheme.current
    val ink = LocalPlayerSurfaceInk.current
    val secondaryInk = ink.copy(alpha = if (lightTheme) 0.64f else 0.66f)
    val hideVolumeBar by DesktopAppearanceSettings.hideVolumeBar.collectAsState()
    val reduceAnimation by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val discScale by DesktopAppearanceSettings.turntableDiscScale.collectAsState()
    val artistScale by DesktopAppearanceSettings.turntableArtistScale.collectAsState()
    val deckScale by DesktopAppearanceSettings.turntableDeckScale.collectAsState()
    val controlsLocked = DesktopListenTogether.state.collectAsState().value.controlsLocked
    var selectedTab by remember { mutableIntStateOf(0) }

    val qualityBadge = remember(streamFormat, streamSourceId, song.videoId) {
        val stats = streamFormat?.nerdSnapshot(streamSourceId)
        when {
            stats?.isDolbyAtmos == true -> SourceQuality.DOLBY_ATMOS
            stats?.isHiRes == true -> SourceQuality.HI_RES_LOSSLESS
            stats?.isLossless == true -> SourceQuality.LOSSLESS
            stats?.isHiQuality == true -> SourceQuality.HIGH_QUALITY
            else -> song.sourceQualityBadge()
        }
    }

    CompositionLocalProvider(LocalContentColor provides ink) {
        Box(modifier = modifier.fillMaxSize()) {
            TurntableBackdrop(
                song = song,
                lightTheme = lightTheme,
                baseSurface = palette.surface,
            )

            Column(Modifier.fillMaxSize()) {
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    val stageSlotMax = (maxWidth * 0.48f).coerceAtLeast(280.dp)
                    val basePlatterR = minOf(
                        maxHeight * 0.405f,
                        (stageSlotMax - 76.dp) / 1.48f,
                    ).coerceAtLeast(100.dp)
                    val targetPlatterR = (basePlatterR * discScale).coerceIn(
                        96.dp,
                        minOf(maxHeight * 0.465f, maxWidth * 0.34f),
                    )
                    val targetStageWidth = (
                        targetPlatterR * 0.24f +
                            targetPlatterR * 1.15f +
                            if (hideVolumeBar) 24.dp else 82.dp
                        ).coerceIn(250.dp, maxWidth * 0.50f)

                    Row(Modifier.fillMaxSize()) {
                        TurntableStage(
                            artworkUrl = song.thumbnailUrl,
                            isPlaying = isPlaying,
                            position = position,
                            durationMs = durationMs,
                            volume = volume,
                            discScale = discScale,
                            hideVolumeBar = hideVolumeBar,
                            reduceAnimation = reduceAnimation,
                            lightTheme = lightTheme,
                            palette = palette,
                            ink = ink,
                            secondaryInk = secondaryInk,
                            controlsLocked = controlsLocked,
                            onTogglePlayPause = onPlayPause,
                            onSeekFraction = onSeekFraction,
                            onVolumeChange = onVolumeChange,
                            onToggleMute = onToggleMute,
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(targetStageWidth),
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(top = 18.dp, start = 8.dp, end = 28.dp, bottom = 10.dp),
                        ) {
                            TurntableTopControls(
                                originLabel = originLabel,
                                audioDeviceLabel = audioDeviceLabel,
                                miniPlayerOpen = miniPlayerOpen,
                                ink = ink,
                                secondaryInk = secondaryInk,
                                palette = palette,
                                onBack = onBack,
                                onToggleMiniPlayer = onToggleMiniPlayer,
                                onOpenAudioOutput = onOpenAudioOutput,
                            )

                            Spacer(Modifier.height(18.dp))

                            TurntableHeroHeader(
                                song = song,
                                playedBy = playedBy,
                                audioSpecLine = audioSpecLine,
                                artistScale = artistScale,
                                deckScale = deckScale,
                                ink = ink,
                                secondaryInk = secondaryInk,
                                accent = palette.accent,
                                onOpenArtist = { onOpenArtist(song.artistId, song.artist) },
                                onOpenAlbum = {
                                    song.albumId?.takeIf(String::isNotBlank)?.let(onOpenAlbum)
                                },
                                onOpenListenTogether = onOpenListenTogether,
                            )

                            Spacer(Modifier.height(18.dp))

                            TurntableDeckTabs(
                                selectedTab = selectedTab,
                                queueCount = queue.size,
                                deckScale = deckScale,
                                ink = ink,
                                secondaryInk = secondaryInk,
                                accent = palette.accent,
                                onSelectTab = { selectedTab = it },
                            )

                            Spacer(Modifier.height(12.dp))

                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                if (selectedTab == 0) {
                                    TurntableQueueList(
                                        queue = queue,
                                        queueIndex = queueIndex,
                                        activeQualityBadge = qualityBadge,
                                        deckScale = deckScale,
                                        controlsLocked = controlsLocked,
                                        ink = ink,
                                        secondaryInk = secondaryInk,
                                        palette = palette,
                                        onJumpTo = onJumpTo,
                                        onRemoveFromQueue = onRemoveFromQueue,
                                    )
                                } else {
                                    LyricsSidePanel(
                                        song = song,
                                        isPlaying = isPlaying,
                                        position = position,
                                        lyrics = lyrics,
                                        lyricsSource = lyricsSource,
                                        lyricsProviderStates = lyricsProviderStates,
                                        onSelectLyricsProvider = onSelectLyricsProvider,
                                        lyricsUnavailable = lyricsUnavailable,
                                        onSeek = onSeek,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                }

                TurntableBottomBar(
                    song = song,
                    queueIndex = queueIndex,
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    position = position,
                    durationMs = durationMs,
                    hasPrevious = hasPrevious,
                    hasNext = hasNext,
                    shuffleEnabled = shuffleEnabled,
                    repeatMode = repeatMode,
                    liked = likeStatus == LikeStatus.LIKE,
                    controlsLocked = controlsLocked,
                    ink = ink,
                    secondaryInk = secondaryInk,
                    palette = palette,
                    onToggleLike = onToggleLike,
                    onToggleShuffle = onToggleShuffle,
                    onPrevious = onPrevious,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    onCycleRepeat = onCycleRepeat,
                    onOpenMenu = onOpenMenu,
                    onOpenAlbum = {
                        song.albumId?.takeIf(String::isNotBlank)?.let(onOpenAlbum)
                    },
                )
            }
        }
    }
}

@Composable
private fun TurntableBackdrop(
    song: Song,
    lightTheme: Boolean,
    baseSurface: Color,
) {
    val playerTheme by DesktopPlayerSettings.playerTheme.collectAsState()
    val disableBlendEffects by DesktopAppearanceSettings.disableBlendEffects.collectAsState()
    val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
    val backdropIntensity = LocalPlayerBackdropIntensity.current.coerceIn(0f, 1f)
    val artUrl = remember(song.thumbnailUrl) {
        song.thumbnailUrl?.let { it.artworkAt(CARD_ART_PX) ?: it }
    }

    Box(Modifier.fillMaxSize().background(baseSurface)) {
        if (!disableBlendEffects && !reduceDynamicBlur && artUrl != null && backdropIntensity > 0.001f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = backdropIntensity },
            ) {
                when (playerTheme) {
                    PlayerTheme.SIMPLE -> Unit
                    PlayerTheme.LEGACY -> {
                        val palette = rememberArtworkColors(artUrl)
                        MeshGradientBackground(
                            palette = palette,
                            trackKey = song.videoId,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    else -> {
                        val mesh = rememberArtworkMesh(artUrl)
                        ArtworkMeshBackdrop(
                            mesh = mesh,
                            modifier = Modifier.fillMaxSize(),
                            fallback = baseSurface,
                        )
                    }
                }
                // Subtle readability veil so hero text, vinyl grooves, and glass chrome stay sharp.
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            if (lightTheme) Color.White.copy(alpha = 0.14f)
                            else Color.Black.copy(alpha = 0.22f),
                        ),
                )
            }
        }
    }
}

@Composable
private fun TurntableTopControls(
    originLabel: String,
    audioDeviceLabel: String,
    miniPlayerOpen: Boolean,
    ink: Color,
    secondaryInk: Color,
    palette: DesktopPalette,
    onBack: () -> Unit,
    onToggleMiniPlayer: () -> Unit,
    onOpenAudioOutput: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(36.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onBack)
                .padding(end = 10.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(palette.glass)
                    .border(1.dp, palette.cardEdge, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = originLabel,
                    tint = ink,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = originLabel,
                color = secondaryInk,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TurntableTopPill(
                icon = Icons.Rounded.PictureInPictureAlt,
                label = DesktopStrings["d_turntable_mini_window", "Mini Window"],
                active = miniPlayerOpen,
                ink = ink,
                palette = palette,
                onClick = onToggleMiniPlayer,
            )
            TurntableTopPill(
                icon = Icons.Rounded.Speaker,
                label = audioDeviceLabel,
                active = false,
                ink = ink,
                palette = palette,
                onClick = onOpenAudioOutput,
                modifier = Modifier.widthIn(max = 220.dp),
            )
        }
    }
}

@Composable
private fun TurntableTopPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    ink: Color,
    palette: DesktopPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (active) palette.accent else palette.glass
    val content = if (active) palette.onAccent else ink
    val border = if (active) Color.Transparent else palette.cardEdge
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(14.dp))
        Text(
            text = label,
            color = content,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TurntableStage(
    artworkUrl: String?,
    isPlaying: Boolean,
    position: PlaybackPosition,
    durationMs: Long,
    volume: Float,
    discScale: Float,
    hideVolumeBar: Boolean,
    reduceAnimation: Boolean,
    lightTheme: Boolean,
    palette: DesktopPalette,
    ink: Color,
    secondaryInk: Color,
    controlsLocked: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var platterAngle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying, reduceAnimation) {
        if (!isPlaying || reduceAnimation) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    platterAngle = (platterAngle + dt * DISC_DEG_PER_SEC) % 360f
                }
                lastNanos = now
            }
        }
    }

    val tonearmEngaged by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = if (reduceAnimation) tween(0) else spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessLow,
        ),
        label = "tonearmEngaged",
    )

    var scrubbingArc by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(modifier = modifier) {
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val volumeReservePx = if (hideVolumeBar) with(density) { 18.dp.toPx() } else with(density) { 78.dp.toPx() }

        val maxPlatterR = minOf(hPx * 0.465f, (wPx - volumeReservePx) / 1.39f).coerceAtLeast(100f)
        val basePlatterR = minOf(
            hPx * 0.405f,
            ((wPx - volumeReservePx) / 1.48f).coerceAtLeast(100f),
        ).coerceAtLeast(96f)
        val platterRadius = (basePlatterR * discScale).coerceIn(96f, maxPlatterR)

        val centerX = platterRadius * 0.24f
        val centerY = hPx * 0.50f
        val platterCenter = Offset(centerX, centerY)
        val arcRadius = platterRadius * 1.15f
        val labelRadius = platterRadius * 0.345f
        val labelDiameterDp = with(density) { (labelRadius * 2f).toDp() }
        val spindleRingDiameterDp = with(density) { (labelRadius * 0.28f).toDp() }
        val spindleHoleDiameterDp = with(density) { (labelRadius * 0.11f).toDp() }

        val wellFill = if (lightTheme) ink.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.07f)
        val platterBase = if (lightTheme) palette.surfaceRaised else Color(0xFF141418)
        val platterRim = if (lightTheme) ink.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.14f)
        val grooveColor = if (lightTheme) ink.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.09f)
        val arcTrackColor = ink.copy(alpha = 0.15f)
        val arcActiveColor = palette.accent
        val auraColor = palette.accent.copy(alpha = if (lightTheme) 0.10f else 0.14f)

        fun fractionFromArcPointer(pos: Offset): Float? {
            val dx = pos.x - platterCenter.x
            val dy = pos.y - platterCenter.y
            val dist = hypot(dx, dy)
            val hitSlop = with(density) { 30.dp.toPx() }
            if (dist < arcRadius - hitSlop || dist > arcRadius + hitSlop) return null
            val deg = (atan2(dy, dx) * 180f / PI.toFloat())
            val clamped = deg.coerceIn(ARC_START_DEG, ARC_START_DEG + ARC_SWEEP_DEG)
            return ((clamped - ARC_START_DEG) / ARC_SWEEP_DEG).coerceIn(0f, 1f)
        }

        // Platter well, grooves, interactive progress arc, and tonearm drawn cleanly in one Canvas.
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(controlsLocked, durationMs, platterCenter, arcRadius) {
                    detectTapGestures { pos ->
                        if (!controlsLocked && durationMs > 0L) {
                            fractionFromArcPointer(pos)?.let { frac ->
                                onSeekFraction(frac)
                                return@detectTapGestures
                            }
                        }
                        val dist = hypot(pos.x - platterCenter.x, pos.y - platterCenter.y)
                        if (dist <= platterRadius) {
                            onTogglePlayPause()
                        }
                    }
                }
                .pointerInput(controlsLocked, durationMs, platterCenter, arcRadius) {
                    if (controlsLocked || durationMs <= 0L) return@pointerInput
                    detectDragGestures(
                        onDragStart = { pos ->
                            fractionFromArcPointer(pos)?.let { frac ->
                                scrubbingArc = true
                                scrubFraction = frac
                            }
                        },
                        onDrag = { change, _ ->
                            if (scrubbingArc) {
                                change.consume()
                                val dx = change.position.x - platterCenter.x
                                val dy = change.position.y - platterCenter.y
                                val deg = (atan2(dy, dx) * 180f / PI.toFloat())
                                    .coerceIn(ARC_START_DEG, ARC_START_DEG + ARC_SWEEP_DEG)
                                scrubFraction = ((deg - ARC_START_DEG) / ARC_SWEEP_DEG).coerceIn(0f, 1f)
                            }
                        },
                        onDragEnd = {
                            if (scrubbingArc) {
                                scrubbingArc = false
                                onSeekFraction(scrubFraction)
                            }
                        },
                        onDragCancel = { scrubbingArc = false },
                    )
                },
        ) {
            // 1. Ambient Turntable Aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(auraColor, Color.Transparent),
                    center = platterCenter,
                    radius = platterRadius * 1.25f,
                ),
                radius = platterRadius * 1.25f,
                center = platterCenter,
            )

            // 2. Outer Platter Well
            drawCircle(
                color = wellFill,
                radius = platterRadius * 1.07f,
                center = platterCenter,
            )
            drawCircle(
                color = platterRim,
                radius = platterRadius * 1.07f,
                center = platterCenter,
                style = Stroke(width = 1.dp.toPx()),
            )

            // 3. Rotating Vinyl Platter & Grooves
            rotate(degrees = platterAngle, pivot = platterCenter) {
                drawCircle(
                    color = platterBase,
                    radius = platterRadius,
                    center = platterCenter,
                )
                drawCircle(
                    color = platterRim,
                    radius = platterRadius,
                    center = platterCenter,
                    style = Stroke(width = 1.4.dp.toPx()),
                )

                // Soft rotating radial sheen so disc rotation stays perceptible cleanly.
                drawArc(
                    color = ink.copy(alpha = if (lightTheme) 0.05f else 0.045f),
                    startAngle = -28f,
                    sweepAngle = 46f,
                    useCenter = true,
                    topLeft = Offset(platterCenter.x - platterRadius, platterCenter.y - platterRadius),
                    size = Size(platterRadius * 2f, platterRadius * 2f),
                )
                drawArc(
                    color = ink.copy(alpha = if (lightTheme) 0.04f else 0.035f),
                    startAngle = 152f,
                    sweepAngle = 46f,
                    useCenter = true,
                    topLeft = Offset(platterCenter.x - platterRadius, platterCenter.y - platterRadius),
                    size = Size(platterRadius * 2f, platterRadius * 2f),
                )

                val grooveFractions = listOf(0.92f, 0.83f, 0.74f, 0.64f, 0.54f, 0.45f)
                grooveFractions.forEach { frac ->
                    drawCircle(
                        color = grooveColor,
                        radius = platterRadius * frac,
                        center = platterCenter,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }

            // 4. Progress Arc Track & Active Fill (reads PlaybackPosition strictly in draw scope)
            val liveProgress = if (scrubbingArc) {
                scrubFraction
            } else if (durationMs > 0L) {
                (position.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }

            val arcTopLeft = Offset(platterCenter.x - arcRadius, platterCenter.y - arcRadius)
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)

            drawArc(
                color = arcTrackColor,
                startAngle = ARC_START_DEG,
                sweepAngle = ARC_SWEEP_DEG,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
            )
            if (liveProgress > 0.002f) {
                drawArc(
                    color = arcActiveColor,
                    startAngle = ARC_START_DEG,
                    sweepAngle = ARC_SWEEP_DEG * liveProgress,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = 3.4.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            val thumbAngleRad = (ARC_START_DEG + ARC_SWEEP_DEG * liveProgress) * PI.toFloat() / 180f
            val thumbCenter = Offset(
                x = platterCenter.x + arcRadius * cos(thumbAngleRad),
                y = platterCenter.y + arcRadius * sin(thumbAngleRad),
            )
            drawCircle(
                color = if (lightTheme) Color.White else Color(0xFF141418),
                radius = 6.5.dp.toPx(),
                center = thumbCenter,
            )
            drawCircle(
                color = arcActiveColor,
                radius = 6.5.dp.toPx(),
                center = thumbCenter,
                style = Stroke(width = 2.6.dp.toPx()),
            )
        }

        // Rotating circular Record Label (Album artwork) + Spindle
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = (platterCenter.x - labelRadius).roundToInt(),
                        y = (platterCenter.y - labelRadius).roundToInt(),
                    )
                }
                .size(labelDiameterDp)
                .graphicsLayer { rotationZ = platterAngle }
                .clip(CircleShape)
                .background(palette.surfaceRaised)
                .border(1.5.dp, platterRim, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            DesktopArtwork(
                url = artworkUrl,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .size(spindleRingDiameterDp)
                    .clip(CircleShape)
                    .background(palette.surface.copy(alpha = 0.85f))
                    .border(1.5.dp, palette.cardEdge, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(spindleHoleDiameterDp)
                        .clip(CircleShape)
                        .background(if (lightTheme) Color(0xFF1A1A1F) else Color(0xFF0A0A0D)),
                )
            }
        }

        // Articulated Tonearm overlaid above record label edge
        Canvas(Modifier.fillMaxSize()) {
            val pivotCenter = Offset(
                x = platterCenter.x + platterRadius * 0.56f,
                y = (platterCenter.y - platterRadius * 1.14f).coerceAtLeast(24.dp.toPx()),
            )
            val liveTrackFraction = if (durationMs > 0L) {
                (position.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            // Swings from parked rest angle (-26 deg outward) onto vinyl grooves (+12 deg .. +21 deg).
            val restAngle = -24f
            val grooveStartAngle = 11f
            val grooveInnerAngle = 20f
            val targetEngagedAngle = grooveStartAngle + (grooveInnerAngle - grooveStartAngle) * liveTrackFraction
            val armAngleDeg = restAngle + (targetEngagedAngle - restAngle) * tonearmEngaged

            val pivotBaseRadius = 20.dp.toPx()
            val pivotCapRadius = 7.dp.toPx()
            val armLength = (platterCenter.y - pivotCenter.y) * 0.62f + platterRadius * 0.14f
            val bendLength = armLength * 0.72f
            val bendOffset = armLength * 0.11f

            // Pivot Housing
            drawCircle(
                color = if (lightTheme) Color.White.copy(alpha = 0.88f) else Color(0xFF232328),
                radius = pivotBaseRadius,
                center = pivotCenter,
            )
            drawCircle(
                color = platterRim,
                radius = pivotBaseRadius,
                center = pivotCenter,
                style = Stroke(width = 1.dp.toPx()),
            )

            rotate(degrees = armAngleDeg, pivot = pivotCenter) {
                val wandColor = if (lightTheme) Color(0xFF3A3C42) else Color(0xFFD5D7DF)
                val headshellColor = if (lightTheme) Color(0xFF1E2025) else Color(0xFF2A2A32)
                val elbow = Offset(pivotCenter.x, pivotCenter.y + bendLength)
                val tip = Offset(pivotCenter.x - bendOffset, pivotCenter.y + armLength)

                // Subtle arm drop shadow
                val shadowPath = Path().apply {
                    moveTo(pivotCenter.x + 3.dp.toPx(), pivotCenter.y + 3.dp.toPx())
                    lineTo(elbow.x + 3.dp.toPx(), elbow.y + 3.dp.toPx())
                    lineTo(tip.x + 3.dp.toPx(), tip.y + 3.dp.toPx())
                }
                drawPath(
                    path = shadowPath,
                    color = Color.Black.copy(alpha = 0.18f),
                    style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )

                val wandPath = Path().apply {
                    moveTo(pivotCenter.x, pivotCenter.y)
                    lineTo(elbow.x, elbow.y)
                    lineTo(tip.x, tip.y)
                }
                drawPath(
                    path = wandPath,
                    color = wandColor,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )

                // Headshell & Cartridge tilted cleanly toward the groove
                rotate(degrees = 18f, pivot = tip) {
                    val shellW = 14.dp.toPx()
                    val shellH = 26.dp.toPx()
                    drawRoundRect(
                        color = headshellColor,
                        topLeft = Offset(tip.x - shellW / 2f, tip.y - 4.dp.toPx()),
                        size = Size(shellW, shellH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    )
                    drawRoundRect(
                        color = platterRim,
                        topLeft = Offset(tip.x - shellW / 2f, tip.y - 4.dp.toPx()),
                        size = Size(shellW, shellH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                        style = Stroke(width = 0.8.dp.toPx()),
                    )
                    drawCircle(
                        color = arcActiveColor,
                        radius = 2.4.dp.toPx(),
                        center = Offset(tip.x, tip.y + shellH - 9.dp.toPx()),
                    )
                }
            }

            drawCircle(
                color = if (lightTheme) Color(0xFF4B4D54) else Color(0xFFB5B8C2),
                radius = pivotCapRadius,
                center = pivotCenter,
            )
        }

        // Vertical Volume Slider anchored consistently beside the outer progress arc
        if (!hideVolumeBar) {
            val bitPerfectStatus by DesktopBitPerfect.status.collectAsState()
            val dacVolumeLevel by DesktopDacVolume.level.collectAsState()
            val activeHwVol = if (bitPerfectStatus.active) dacVolumeLevel else null
            val bpLocked = bitPerfectStatus.active && activeHwVol == null
            val displayedVolume = if (bpLocked) 1f else (activeHwVol ?: volume).coerceIn(0f, 1f)
            val volBarWidthPx = with(density) { 36.dp.toPx() }
            val volOffsetX = (centerX + arcRadius + with(density) { 18.dp.toPx() })
                .coerceAtMost((wPx - volBarWidthPx - with(density) { 8.dp.toPx() }).coerceAtLeast(0f))
            val volHalfHeightPx = with(density) { 125.dp.toPx() }

            TurntableVerticalVolumeBar(
                volume = displayedVolume,
                locked = bpLocked,
                ink = ink,
                secondaryInk = secondaryInk,
                accent = palette.accent,
                lightTheme = lightTheme,
                onVolumeChange = { next ->
                    if (activeHwVol != null) DesktopDacVolume.set(next) else onVolumeChange(next)
                },
                onToggleMute = onToggleMute,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = volOffsetX.roundToInt(),
                            y = (centerY - volHalfHeightPx).roundToInt().coerceAtLeast(0),
                        )
                    },
            )
        }
    }
}

@Composable
private fun TurntableVerticalVolumeBar(
    volume: Float,
    locked: Boolean,
    ink: Color,
    secondaryInk: Color,
    accent: Color,
    lightTheme: Boolean,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.width(36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(210.dp)
                .pointerInput(locked) {
                    if (locked) return@pointerInput
                    detectTapGestures { offset ->
                        val fraction = (1f - offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                        onVolumeChange(fraction)
                    }
                }
                .pointerInput(locked) {
                    if (locked) return@pointerInput
                    detectDragGestures { change, _ ->
                        change.consume()
                        val fraction = (1f - change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                        onVolumeChange(fraction)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val trackTop = 8.dp.toPx()
                val trackBottom = size.height - 8.dp.toPx()
                val trackHeight = (trackBottom - trackTop).coerceAtLeast(1f)
                val fillTop = trackBottom - trackHeight * volume.coerceIn(0f, 1f)

                drawLine(
                    color = ink.copy(alpha = 0.16f),
                    start = Offset(cx, trackTop),
                    end = Offset(cx, trackBottom),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = if (locked) accent.copy(alpha = 0.38f) else accent,
                    start = Offset(cx, fillTop),
                    end = Offset(cx, trackBottom),
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round,
                )

                val knobW = 8.dp.toPx()
                val knobH = 18.dp.toPx()
                drawRoundRect(
                    color = if (locked) secondaryInk else accent,
                    topLeft = Offset(cx - knobW / 2f, (fillTop - knobH / 2f).coerceIn(0f, size.height - knobH)),
                    size = Size(knobW, knobH),
                    cornerRadius = CornerRadius(knobW / 2f, knobW / 2f),
                )
                if (!locked) {
                    drawRoundRect(
                        color = if (lightTheme) Color.White else Color.Black.copy(alpha = 0.45f),
                        topLeft = Offset(cx - knobW / 2f, (fillTop - knobH / 2f).coerceIn(0f, size.height - knobH)),
                        size = Size(knobW, knobH),
                        cornerRadius = CornerRadius(knobW / 2f, knobW / 2f),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
        }

        val volumeIcon = when {
            volume <= 0.001f -> Icons.AutoMirrored.Rounded.VolumeOff
            volume < 0.45f -> Icons.AutoMirrored.Rounded.VolumeDown
            else -> Icons.AutoMirrored.Rounded.VolumeUp
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(enabled = !locked, onClick = onToggleMute),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                volumeIcon,
                contentDescription = DesktopStrings["volume", "Volume"],
                tint = if (locked) secondaryInk.copy(alpha = 0.5f) else secondaryInk,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun TurntableHeroHeader(
    song: Song,
    playedBy: String?,
    audioSpecLine: String?,
    artistScale: Float,
    deckScale: Float,
    ink: Color,
    secondaryInk: Color,
    accent: Color,
    onOpenArtist: () -> Unit,
    onOpenAlbum: () -> Unit,
    onOpenListenTogether: () -> Unit,
) {
    val artistDisplay = song.artist.ifBlank { DesktopStrings["unknown_artist", "Unknown artist"] }
    val baseArtistSp = when {
        artistDisplay.length > 26 -> 44f
        artistDisplay.length > 16 -> 52f
        else -> 62f
    }
    val headlineSize = (baseArtistSp * artistScale).coerceIn(30f, 98f).sp
    val metaFontSize = (11.5f * deckScale).coerceIn(10f, 15f).sp

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = artistDisplay.uppercase(),
            color = ink,
            fontSize = headlineSize,
            lineHeight = (headlineSize.value * 0.94f).sp,
            fontWeight = FontWeight.Black,
            letterSpacing = (-1.2).sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onOpenArtist),
        )

        Spacer(Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val metaParts = buildList {
                add(song.title.uppercase())
                song.albumName?.takeIf(String::isNotBlank)?.let { add(it.uppercase()) }
                audioSpecLine?.takeIf(String::isNotBlank)?.let { add(it.uppercase()) }
            }.joinToString(" · ")

            Text(
                text = metaParts,
                color = secondaryInk,
                fontFamily = FontFamily.Monospace,
                fontSize = metaFontSize,
                letterSpacing = 0.85.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .then(
                        if (!song.albumId.isNullOrBlank()) {
                            Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onOpenAlbum)
                        } else {
                            Modifier
                        },
                    ),
            )

            if (playedBy != null) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.14f))
                        .clickable(onClick = onOpenListenTogether)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = accent, modifier = Modifier.size(12.dp))
                    Text(
                        text = playedBy,
                        color = accent,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun TurntableDeckTabs(
    selectedTab: Int,
    queueCount: Int,
    deckScale: Float,
    ink: Color,
    secondaryInk: Color,
    accent: Color,
    onSelectTab: (Int) -> Unit,
) {
    val queueLabel = DesktopStrings["d_turntable_tab_queue", "Queue"].uppercase() +
        if (queueCount > 0) " ($queueCount)" else ""
    val lyricsLabel = DesktopStrings["d_turntable_tab_lyrics", "Lyrics"].uppercase()
    val tabs = listOf(queueLabel, lyricsLabel)
    val tabFontSize = (12f * deckScale).coerceIn(10.5f, 15f).sp

    Row(
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, label ->
            val selected = selectedTab == index
            val textColor by animateColorAsState(
                targetValue = if (selected) accent else secondaryInk,
                animationSpec = tween(160),
                label = "turntableTabColor",
            )
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelectTab(index) },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = label,
                    color = textColor,
                    fontSize = tabFontSize,
                    letterSpacing = 1.3.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .height(2.dp)
                        .width(44.dp)
                        .background(if (selected) accent else Color.Transparent, CircleShape),
                )
            }
        }
    }
}

@Composable
private fun TurntableQueueList(
    queue: List<Song>,
    queueIndex: Int,
    activeQualityBadge: SourceQuality?,
    deckScale: Float,
    controlsLocked: Boolean,
    ink: Color,
    secondaryInk: Color,
    palette: DesktopPalette,
    onJumpTo: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
) {
    if (queue.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = DesktopStrings["d_turntable_queue_empty", "Queue is empty"],
                color = secondaryInk,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        return
    }

    val listState = rememberLazyListState()
    LaunchedEffect(queueIndex) {
        if (queueIndex in queue.indices) {
            listState.animateScrollToItem((queueIndex - 1).coerceAtLeast(0))
        }
    }

    val queuePadding = PaddingValues(top = 4.dp, bottom = 14.dp)
    DesktopScrollableListBox(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = queuePadding,
    ) {
        LazyColumn(
            state = listState,
            contentPadding = queuePadding,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(
                items = queue,
                key = { idx, item -> "${item.queueEntryId ?: item.videoId}#$idx" },
            ) { index, track ->
                val isRowActive = index == queueIndex
                TurntableQueueRow(
                    index = index,
                    song = track,
                    active = isRowActive,
                    qualityBadge = track.sourceQualityBadge() ?: activeQualityBadge.takeIf { isRowActive },
                    deckScale = deckScale,
                    canRemove = !controlsLocked && !isRowActive,
                    ink = ink,
                    secondaryInk = secondaryInk,
                    palette = palette,
                    onClick = { if (!controlsLocked) onJumpTo(index) },
                    onRemove = { onRemoveFromQueue(index) },
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TurntableQueueRow(
    index: Int,
    song: Song,
    active: Boolean,
    qualityBadge: SourceQuality?,
    deckScale: Float,
    canRemove: Boolean,
    ink: Color,
    secondaryInk: Color,
    palette: DesktopPalette,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    val rowBg = when {
        active -> if (palette.isDark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.68f)
        hovered -> palette.rowHover
        else -> Color.Transparent
    }
    val rowBorder = if (active) palette.cardEdge else Color.Transparent
    val artSize = (42f * deckScale).coerceIn(34f, 52f).dp
    val titleSp = (14f * deckScale).coerceIn(12f, 18f).sp
    val subSp = (12f * deckScale).coerceIn(10.5f, 15.5f).sp
    val verticalPad = (9f * deckScale).coerceIn(6f, 13f).dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(rowBg)
            .border(1.dp, rowBorder, RoundedCornerShape(14.dp))
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = verticalPad),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${index + 1}.",
            color = if (active) palette.accent else secondaryInk,
            fontSize = subSp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.width(30.dp),
        )
        DesktopArtwork(
            url = song.thumbnailUrl,
            modifier = Modifier
                .size(artSize)
                .clip(RoundedCornerShape(8.dp))
                .border(0.75.dp, palette.cardEdge, RoundedCornerShape(8.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = if (active) palette.accent else ink,
                fontSize = titleSp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = song.albumName?.takeIf(String::isNotBlank) ?: song.artist
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    color = secondaryInk,
                    fontSize = subSp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        qualityBadge?.let { quality ->
            SourceQualityBadge(
                quality = quality,
                color = if (active) palette.accent else secondaryInk,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = (10.5f * deckScale).coerceIn(9.5f, 13.5f).sp,
                ),
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        if (hovered && canRemove) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(palette.glass)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = DesktopStrings["remove", "Remove"],
                    tint = secondaryInk,
                    modifier = Modifier.size(14.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        song.durationText?.takeIf(String::isNotBlank)?.let { dur ->
            Text(
                text = dur,
                color = if (active) palette.accent else secondaryInk,
                fontSize = subSp,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TurntableBottomBar(
    song: Song,
    queueIndex: Int,
    isPlaying: Boolean,
    isLoading: Boolean,
    position: PlaybackPosition,
    durationMs: Long,
    hasPrevious: Boolean,
    hasNext: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: DesktopRepeatMode,
    liked: Boolean,
    controlsLocked: Boolean,
    ink: Color,
    secondaryInk: Color,
    palette: DesktopPalette,
    onToggleLike: () -> Unit,
    onToggleShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenMenu: () -> Unit,
    onOpenAlbum: () -> Unit,
) {
    val barBg = if (palette.isDark) Color.Black.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.44f)
    Column(Modifier.fillMaxWidth().background(barBg)) {
        HorizontalDivider(color = palette.barEdge, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: active queue index + thumbnail + track meta
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .then(if (!song.albumId.isNullOrBlank()) Modifier.clickable(onClick = onOpenAlbum) else Modifier)
                    .padding(vertical = 4.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val trackNum = ((queueIndex.coerceAtLeast(0)) + 1).toString().padStart(2, '0')
                Text(
                    text = "$trackNum.",
                    color = secondaryInk,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.width(28.dp),
                )
                DesktopArtwork(
                    url = song.thumbnailUrl,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(0.75.dp, palette.cardEdge, RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        color = ink,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = listOfNotNull(
                        song.artist.takeIf(String::isNotBlank),
                        song.albumName?.takeIf(String::isNotBlank),
                    ).joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            color = secondaryInk,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Center: Transport buttons matching N02 hierarchy
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TurntableTransportCircle(
                    icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = DesktopStrings["liked_songs", "Like"],
                    size = 36.dp,
                    iconSize = 17.dp,
                    active = liked,
                    ink = ink,
                    palette = palette,
                    onClick = onToggleLike,
                )
                TurntableTransportCircle(
                    icon = Icons.Rounded.Shuffle,
                    contentDescription = DesktopStrings["shuffle", "Shuffle"],
                    size = 36.dp,
                    iconSize = 17.dp,
                    active = shuffleEnabled,
                    enabled = !controlsLocked,
                    ink = ink,
                    palette = palette,
                    onClick = onToggleShuffle,
                )
                TurntableTransportCircle(
                    icon = Icons.Rounded.SkipPrevious,
                    contentDescription = DesktopStrings["previous", "Previous"],
                    size = 42.dp,
                    iconSize = 20.dp,
                    active = false,
                    enabled = !controlsLocked && (hasPrevious || true),
                    elevated = true,
                    ink = ink,
                    palette = palette,
                    onClick = onPrevious,
                )

                // Prominent Primary Play/Pause button
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .shadow(8.dp, CircleShape, clip = false)
                        .clip(CircleShape)
                        .background(palette.accent)
                        .clickable(onClick = onPlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = palette.onAccent,
                            strokeWidth = 2.2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) DesktopStrings["pause", "Pause"] else DesktopStrings["play", "Play"],
                            tint = palette.onAccent,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }

                TurntableTransportCircle(
                    icon = Icons.Rounded.SkipNext,
                    contentDescription = DesktopStrings["next", "Next"],
                    size = 42.dp,
                    iconSize = 20.dp,
                    active = false,
                    enabled = !controlsLocked && hasNext,
                    elevated = true,
                    ink = ink,
                    palette = palette,
                    onClick = onNext,
                )
                TurntableTransportCircle(
                    icon = if (repeatMode == DesktopRepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = DesktopStrings["repeat", "Repeat"],
                    size = 36.dp,
                    iconSize = 17.dp,
                    active = repeatMode != DesktopRepeatMode.OFF,
                    enabled = !controlsLocked,
                    ink = ink,
                    palette = palette,
                    onClick = onCycleRepeat,
                )
                TurntableTransportCircle(
                    icon = Icons.Rounded.Tune,
                    contentDescription = DesktopStrings["more", "More"],
                    size = 36.dp,
                    iconSize = 17.dp,
                    active = false,
                    ink = ink,
                    palette = palette,
                    modifier = Modifier.menuAnchor(),
                    onClick = onOpenMenu,
                )
            }

            // Right: Tabular elapsed / total time readout
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterEnd,
            ) {
                TurntableDurationReadout(
                    position = position,
                    durationMs = durationMs,
                    ink = ink,
                    secondaryInk = secondaryInk,
                )
            }
        }
    }
}

@Composable
private fun TurntableTransportCircle(
    icon: ImageVector,
    contentDescription: String,
    size: Dp,
    iconSize: Dp,
    active: Boolean,
    ink: Color,
    palette: DesktopPalette,
    enabled: Boolean = true,
    elevated: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = when {
        active -> palette.accent.copy(alpha = 0.22f)
        elevated -> if (palette.isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.78f)
        else -> Color.Transparent
    }
    val tint = when {
        !enabled -> ink.copy(alpha = 0.28f)
        active -> palette.accent
        else -> ink.copy(alpha = 0.88f)
    }
    val border = when {
        active -> palette.accent.copy(alpha = 0.45f)
        elevated -> palette.cardEdge
        else -> Color.Transparent
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/**
 * Isolates [PlaybackPosition.positionMs] reads so the timer text updates once per second
 * without recomposing the surrounding turntable player layout.
 */
@Composable
private fun TurntableDurationReadout(
    position: PlaybackPosition,
    durationMs: Long,
    ink: Color,
    secondaryInk: Color,
) {
    val elapsed = if (durationMs > 0L) position.positionMs.coerceIn(0L, durationMs) else position.positionMs.coerceAtLeast(0L)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = formatTime(elapsed),
            color = ink,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
        )
        Text(
            text = " / ${formatTime(durationMs.coerceAtLeast(0L))}",
            color = secondaryInk,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
        )
    }
}
