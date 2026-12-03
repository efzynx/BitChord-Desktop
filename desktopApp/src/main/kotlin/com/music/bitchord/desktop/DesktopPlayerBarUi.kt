package com.music.bitchord.desktop

import com.music.bitchord.data.AppleCatalogue
import androidx.compose.foundation.lazy.LazyListState
import com.music.bitchord.ui.components.LocalShelfRowChrome
import com.music.bitchord.ui.components.ShelfRowChrome
import com.music.bitchord.ui.components.ShelfRow
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateListOf
import com.music.bitchord.ui.components.LocalPillSegmentedGlassStyle
import com.music.bitchord.ui.components.LocalPlayingBarsMotion
import com.music.bitchord.ui.components.LocalSearchFieldGlassStyle
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.PillSegmentedControl
import com.music.bitchord.ui.components.PillSegmentedGlassStyle
import com.music.bitchord.ui.components.SearchFieldGlassStyle
import com.music.bitchord.ui.components.SearchPlayingBars
import com.music.bitchord.ui.components.SourceQualityBadge
import com.music.bitchord.ui.components.sourceQualityBadge
import com.music.bitchord.ui.components.contextClick
import com.music.bitchord.ui.components.trackColumnWidth
import com.music.bitchord.ui.replay.ReplayCreditCard
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.EntityType
import com.music.bitchord.data.model.QueueEntryIdentity
import com.music.bitchord.data.model.SearchHistoryEntity
import com.music.bitchord.ui.player.QueueBulkAction
import com.music.bitchord.ui.LocalPullToRefreshEnabled
import com.music.bitchord.ui.LocalUiAnimationsActive
import com.music.bitchord.data.AppleArtistPhotos
import com.music.bitchord.data.TopPicks
import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.KeyedMix
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.TopPickMood
import com.music.bitchord.ui.screens.ExploreScreen
import com.music.bitchord.ui.screens.HomeScreen
import com.music.bitchord.ui.screens.CompactTrackRow
import com.music.bitchord.ui.screens.LibraryGridPage
import com.music.bitchord.ui.screens.LibraryLink
import com.music.bitchord.ui.screens.LibraryScreen
import com.music.bitchord.ui.screens.MixesScreen
import com.music.bitchord.ui.screens.MoodGenrePlaylistsScreen
import com.music.bitchord.ui.screens.MoodGridPage
import com.music.bitchord.ui.screens.SearchScreen
import com.music.bitchord.data.NerdStats
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.playback.QueueSource
import com.music.bitchord.playback.QueueTimeline
import com.music.bitchord.playback.QueueTimeline.asQueueEntry
import com.music.bitchord.data.listentogether.partyQueueIndexOf
import com.music.bitchord.data.listentogether.partyUpcomingAfter
import com.music.bitchord.ui.LyricsProviderState
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.ui.player.LyricsSidePanel
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.MeshPalette
import com.music.bitchord.ui.player.NowPlayingScreen
import com.music.bitchord.ui.player.QueueSidePanel
import com.music.bitchord.ui.player.PlayerBack
import com.music.bitchord.ui.player.RepeatModes
import com.music.bitchord.ui.player.rememberMixPulse
import androidx.compose.runtime.SideEffect
import com.music.bitchord.data.model.QueueTier
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.ui.unit.DpOffset
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import com.music.bitchord.ui.player.artistCredits
import com.music.bitchord.data.model.creditSegments
import com.music.bitchord.data.model.ArtistCredit
import com.music.bitchord.data.model.CreditSegment
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bitchord.desktopapp.generated.resources.Res
import bitchord.desktopapp.generated.resources.logo
import bitchord.desktopapp.generated.resources.logo_mark
import bitchord.desktopapp.generated.resources.sf_pro_display_bold
import bitchord.desktopapp.generated.resources.sf_pro_display_heavy
import bitchord.desktopapp.generated.resources.sf_pro_display_medium
import bitchord.desktopapp.generated.resources.sf_pro_display_regular
import bitchord.desktopapp.generated.resources.sf_pro_display_semibold
import com.music.bitchord.data.model.ArtistPage
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HEADER_ART_PX
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.LibraryPage
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.MoodGenre
import com.music.bitchord.data.model.MoodGenreSection
import com.music.bitchord.data.model.PLAYER_ART_PX
import com.music.bitchord.data.model.PlaylistPrivacy
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.SubscriptionState
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.UserPlaylist
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.data.model.isMatchMissing
import com.music.bitchord.data.model.isMatchPending
import com.music.bitchord.data.model.isSameTrackAs
import com.music.bitchord.data.model.playingRowMatcher
import com.music.bitchord.data.model.isUnresolvedSpotify
import com.music.bitchord.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.bitchord.data.spotify.SpotifyLibrary
import com.music.bitchord.sharedui.resources.Res as SharedRes
import com.music.bitchord.sharedui.resources.spotify_logo
import com.music.bitchord.data.model.withoutRepeatsOf
import com.music.bitchord.data.settings.AutomixPerformanceMode
import com.music.bitchord.data.settings.LastPlayerScreen
import com.music.bitchord.data.settings.SmartAnalysis
import com.music.bitchord.data.settings.TrackAnalysisState
import com.music.bitchord.data.settings.TransitionWindow
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.player.BestPartStart
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.HazeMaterials
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.system.exitProcess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.jetbrains.compose.resources.Font as composeFont
import org.jetbrains.compose.resources.painterResource


@Composable
internal fun Modifier.desktopMarquee(
    enabled: Boolean = LocalUiAnimationsActive.current,
    initialDelayMillis: Int = 2500,
    repeatDelayMillis: Int = 3000,
    velocityDp: Float = 28f,
): Modifier = if (enabled) {
    basicMarquee(
        iterations = Int.MAX_VALUE,
        initialDelayMillis = initialDelayMillis,
        repeatDelayMillis = repeatDelayMillis,
        velocity = velocityDp.dp,
    )
} else {
    this
}

@Composable
internal fun HoverableLinkText(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = DesktopSecondary,
    fontSize: androidx.compose.ui.unit.TextUnit = 11.sp,
    lineHeight: androidx.compose.ui.unit.TextUnit = 12.sp,
    softWrap: Boolean = false,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    Text(
        text = text,
        color = if (isHovered) DesktopInk else color,
        fontSize = fontSize,
        lineHeight = lineHeight,
        textDecoration = if (isHovered) TextDecoration.Underline else TextDecoration.None,
        maxLines = 1,
        softWrap = softWrap,
        overflow = overflow,
        modifier = modifier
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    )
}

@Composable
internal fun DesktopTimelineSlider(
    valueProvider: () -> Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    scrubberAlpha: Float,
    interactionSource: MutableInteractionSource,
    bestPartFraction: Float? = null,
    showBestPart: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val ink = DesktopInk
    val isDark = DesktopIsDark
    Box(
        modifier = modifier
            .hoverable(interactionSource)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    onValueChange((down.position.x / size.width).coerceIn(0f, 1f))
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!pointer.pressed) {
                            pointer.consume()
                            break
                        }
                        if (pointer.positionChanged()) {
                            onValueChange((pointer.position.x / size.width).coerceIn(0f, 1f))
                            pointer.consume()
                        }
                    }
                    onValueChangeFinished()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val centerY = size.height / 2f
            val trackH = (2.5f + (5.0f - 2.5f) * scrubberAlpha).dp.toPx()
            val thumbR = (5.5f * scrubberAlpha).dp.toPx()
            val corner = CornerRadius(trackH / 2f)

            val inactiveAlpha = 0.16f + (0.28f - 0.16f) * scrubberAlpha
            val activeAlpha = 0.75f + (0.95f - 0.75f) * scrubberAlpha

            val trackTop = centerY - trackH / 2f

            // Inactive background track
            drawRoundRect(
                color = ink.copy(alpha = inactiveAlpha),
                topLeft = Offset(0f, trackTop),
                size = androidx.compose.ui.geometry.Size(size.width, trackH),
                cornerRadius = corner,
            )

            // Best Part highlight marker on the scrubber track
            if (showBestPart && bestPartFraction != null && bestPartFraction in 0.005f..0.995f) {
                val markerX = size.width * bestPartFraction
                val markerW = 3.dp.toPx()
                val markerH = trackH + 3.5.dp.toPx()
                val markerAlpha = 0.85f * (0.65f + 0.35f * scrubberAlpha)
                val markerTint = if (isDark) Color(0xFFFFD54F) else Color(0xFFD99500)
                drawRoundRect(
                    color = markerTint.copy(alpha = markerAlpha),
                    topLeft = Offset(markerX - markerW / 2f, centerY - markerH / 2f),
                    size = androidx.compose.ui.geometry.Size(markerW, markerH),
                    cornerRadius = CornerRadius(markerW / 2f),
                )
            }

            // Active played track
            val frac = valueProvider().coerceIn(0f, 1f)
            val playedWidth = size.width * frac
            if (playedWidth > 0f) {
                drawRoundRect(
                    color = ink.copy(alpha = activeAlpha),
                    topLeft = Offset(0f, trackTop),
                    size = androidx.compose.ui.geometry.Size(playedWidth, trackH),
                    cornerRadius = corner,
                )
            }

            // Circle thumb handle (smoothly scales up with scrubberAlpha)
            if (thumbR > 0.5f) {
                drawCircle(
                    color = ink,
                    radius = thumbR,
                    center = Offset(playedWidth.coerceIn(thumbR, size.width - thumbR), centerY),
                )
            }
        }
    }
}

internal fun shouldHandleBackPointerGesture(
    gestureEnabled: Boolean,
    isBackPressed: Boolean,
): Boolean = gestureEnabled && isBackPressed

/**
 * Recognizes unconsumed two-finger horizontal trackpad swipes (`PointerEventType.Scroll` with
 * dominant `deltaX`), which Windows Precision Touchpads and Linux libinput drivers deliver as
 * horizontal scroll events rather than mouse Back-button presses.
 */
internal class DesktopSwipeBackTracker(
    private val threshold: Float = SWIPE_BACK_SCROLL_THRESHOLD,
    private val gestureTimeoutMs: Long = SWIPE_BACK_TIMEOUT_MS,
    private val cooldownMs: Long = SWIPE_BACK_COOLDOWN_MS,
) {
    private var accumulatedX = 0f
    private var lastDirection = 0
    private var lastEventAtMs = -1L
    private var lastTriggeredAtMs = -1L

    fun reset() {
        accumulatedX = 0f
        lastDirection = 0
        lastEventAtMs = -1L
    }

    fun onScroll(
        gestureEnabled: Boolean,
        deltaX: Float,
        deltaY: Float,
        consumed: Boolean,
        nowMs: Long,
    ): Boolean {
        if (!gestureEnabled || consumed) {
            reset()
            return false
        }
        if (lastTriggeredAtMs >= 0L && (nowMs - lastTriggeredAtMs) < cooldownMs) {
            return false
        }
        val absX = kotlin.math.abs(deltaX)
        val absY = kotlin.math.abs(deltaY)
        if (absY > absX * VERTICAL_DOMINANCE_RATIO) {
            reset()
            return false
        }
        if (absX < MIN_HORIZONTAL_DELTA || absX <= absY * HORIZONTAL_DOMINANCE_RATIO) {
            return false
        }
        if (lastEventAtMs >= 0L && (nowMs - lastEventAtMs) > gestureTimeoutMs) {
            accumulatedX = 0f
            lastDirection = 0
        }
        val direction = if (deltaX < 0f) -1 else 1
        if (lastDirection != 0 && lastDirection != direction) {
            accumulatedX = 0f
        }
        lastDirection = direction
        lastEventAtMs = nowMs
        accumulatedX += deltaX
        if (kotlin.math.abs(accumulatedX) >= threshold) {
            reset()
            lastTriggeredAtMs = nowMs
            return true
        }
        return false
    }

    companion object {
        internal const val SWIPE_BACK_SCROLL_THRESHOLD = 2.2f
        internal const val SWIPE_BACK_TIMEOUT_MS = 320L
        internal const val SWIPE_BACK_COOLDOWN_MS = 550L
        private const val MIN_HORIZONTAL_DELTA = 0.05f
        private const val HORIZONTAL_DOMINANCE_RATIO = 1.4f
        private const val VERTICAL_DOMINANCE_RATIO = 1.15f
    }
}

internal fun resolveSharedPageTopPadding(inlineCaption: Boolean): Dp =
    if (inlineCaption) 4.dp else 14.dp

internal fun resolveTrackSkipDirection(
    previousId: String?,
    nextId: String?,
    hint: Float,
): Float = if (previousId != nextId && hint < 0f) -1f else 1f

@Composable
internal fun rememberTrackSkipDirection(songId: String?, hint: Float): Float {
    val previousId = remember { mutableStateOf(songId) }
    val direction = remember { mutableStateOf(1f) }
    if (previousId.value != songId) {
        direction.value = resolveTrackSkipDirection(previousId.value, songId, hint)
        previousId.value = songId
    }
    return direction.value
}

@Composable
internal fun DesktopAppleMusicBottomBar(
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    hasQueuePrevious: Boolean,
    positionMsProvider: () -> Long,
    durationMs: Long = 0L,
    onSeek: (Float) -> Unit,
    volume: Float,
    shuffle: Boolean,
    repeatMode: DesktopRepeatMode,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShuffleChange: (Boolean) -> Unit,
    onRepeatModeChange: (DesktopRepeatMode) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenArtist: ((id: String?, name: String) -> Unit)? = null,
    onOpenAlbum: ((id: String?, name: String?) -> Unit)? = null,
    onVolumeChange: (Float) -> Unit,
    onOpenAudioOutput: (() -> Unit)? = null,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    sidePanel: DesktopSidePanel?,
    menu: (@Composable () -> Unit)? = null,
) {
    if (song == null) return

    val scope = rememberCoroutineScope()
    val reduceAnimation by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    var skipHint by remember { mutableStateOf(1f) }
    val skipDirection = rememberTrackSkipDirection(song.videoId, skipHint)
    val prevNudge = remember { Animatable(0f) }
    val nextNudge = remember { Animatable(0f) }

    val shape = RoundedCornerShape(percent = 50)
    val sidePanelPadding by animateDpAsState(
        targetValue = if (sidePanel != null) 360.dp else 0.dp,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "bottomBarSidePanelPadding",
    )
    val maxBarWidth by animateDpAsState(
        targetValue = if (sidePanel != null) 560.dp else 700.dp,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "bottomBarMaxWidth",
    )

    var isSeeking by remember { mutableStateOf(false) }
    var seekProgress by remember { mutableStateOf(0f) }
    val previousEnabled by remember(hasQueuePrevious, positionMsProvider) {
        derivedStateOf { hasQueuePrevious || positionMsProvider() > BACK_RESTARTS_AFTER_MS }
    }

    val showTotalDuration by DesktopPlayerSettings.showTotalDuration.collectAsState()
    val showBestPart by DesktopPlayerSettings.showBestPart.collectAsState()
    val bestPartMs by produceState<Long?>(null, song.videoId) {
        value = runCatching { DesktopBestParts.startFor(song).takeIf { it.source != BestPartStart.Source.FALLBACK }?.startMs }.getOrNull()
    }
    val bestPartFraction = remember(bestPartMs, durationMs) {
        if (durationMs > 0 && bestPartMs != null) (bestPartMs!!.toFloat() / durationMs).coerceIn(0f, 1f) else null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 16.dp,
                end = 16.dp + sidePanelPadding,
                top = 10.dp,
                bottom = 10.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val liquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
        val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
        val useRealLiquidGlass = liquidGlass && DesktopPlatform.supportsLiquidGlass && !reduceDynamicBlur
        Surface(
            modifier = Modifier
                .widthIn(max = maxBarWidth)
                .fillMaxWidth()
                .height(60.dp)
                .shadow(16.dp, shape)
                .clip(shape)
                .then(
                    if (useRealLiquidGlass) {
                        Modifier.desktopLiquidGlass(
                            shape = shape,
                            backdrop = LocalDesktopContentBackdrop.current ?: LocalDesktopBackdrop.current,
                            underlayBackdrop = LocalDesktopChromeBackdrop.current,
                            tintAlpha = 0.42f,
                            borderAlpha = 0.15f,
                        )
                    } else {
                        Modifier.desktopBarGlass(shape)
                    },
                ),
            shape = shape,
            color = Color.Transparent,
            tonalElevation = 0.dp,
        ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: 5 playback controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                DesktopToolbarButton(
                    onClick = { onShuffleChange(!shuffle) },
                    size = 30.dp,
                ) {
                    Icon(
                        BitChordIcons.Shuffle,
                        DesktopStrings["shuffle", "Shuffle"],
                        tint = if (shuffle) DesktopAccent else DesktopInk.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp),
                    )
                }
                DesktopToolbarButton(
                    onClick = {
                        skipHint = -1f
                        if (!reduceAnimation) {
                            scope.launch {
                                prevNudge.snapTo(0f)
                                prevNudge.animateTo(-4.5f, tween(durationMillis = 85))
                                prevNudge.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium),
                                )
                            }
                        }
                        onPrevious()
                    },
                    enabled = previousEnabled,
                    size = 30.dp,
                ) {
                    Icon(
                        Icons.Rounded.FastRewind,
                        DesktopStrings["widget_previous", "Previous"],
                        tint = if (previousEnabled) DesktopInk else DesktopSecondary.copy(alpha = 0.40f),
                        modifier = Modifier
                            .size(19.dp)
                            .graphicsLayer { translationX = prevNudge.value.dp.toPx() },
                    )
                }
                DesktopToolbarButton(
                    onClick = onPlayPause,
                    size = 34.dp,
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = DesktopInk,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        AnimatedContent(
                            targetState = isPlaying,
                            transitionSpec = {
                                if (reduceAnimation) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    (scaleIn(initialScale = 0.78f, animationSpec = tween(150)) + fadeIn(tween(150)))
                                        .togetherWith(
                                            scaleOut(targetScale = 0.78f, animationSpec = tween(110)) + fadeOut(tween(110)),
                                        )
                                }
                            },
                            label = "miniPlayerPlayPause",
                        ) { playing ->
                            Icon(
                                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                if (playing) "Pause" else "Play",
                                tint = DesktopInk,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
                DesktopToolbarButton(
                    onClick = {
                        skipHint = 1f
                        if (!reduceAnimation) {
                            scope.launch {
                                nextNudge.snapTo(0f)
                                nextNudge.animateTo(4.5f, tween(durationMillis = 85))
                                nextNudge.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium),
                                )
                            }
                        }
                        onNext()
                    },
                    size = 30.dp,
                ) {
                    Icon(
                        Icons.Rounded.FastForward,
                        DesktopStrings["widget_next", "Next"],
                        tint = DesktopInk,
                        modifier = Modifier
                            .size(19.dp)
                            .graphicsLayer { translationX = nextNudge.value.dp.toPx() },
                    )
                }
                DesktopToolbarButton(
                    onClick = { onRepeatModeChange(repeatMode.next()) },
                    size = 30.dp,
                ) {
                    val tint = if (repeatMode != DesktopRepeatMode.OFF) DesktopAccent else DesktopInk.copy(alpha = 0.72f)
                    if (repeatMode == DesktopRepeatMode.ONE) {
                        Text(
                            "1",
                            color = tint,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    } else {
                        Icon(
                            BitChordIcons.Repeat,
                            "Repeat ${repeatMode.label()}",
                            tint = tint,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.width(10.dp))

            // Center: Unified Apple Music Section (Cover art + Title/Artist + Scrubber)
            val artInteractionSource = remember { MutableInteractionSource() }
                val isArtHovered by artInteractionSource.collectIsHoveredAsState()
                val artScale by animateFloatAsState(
                    targetValue = if (isArtHovered) 1.08f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    label = "artScale",
                )
                val artHoverAlpha by animateFloatAsState(
                    targetValue = if (isArtHovered) 1f else 0f,
                    animationSpec = tween(durationMillis = 140),
                    label = "artHoverAlpha",
                )

                val sliderInteractionSource = remember { MutableInteractionSource() }
                val isSliderHovered by sliderInteractionSource.collectIsHoveredAsState()
                val isScrubActive = isSliderHovered || isSeeking

                val textBlur by animateDpAsState(
                    targetValue = if (isScrubActive) 9.dp else 0.dp,
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    label = "textBlur",
                )
                val textAlpha by animateFloatAsState(
                    targetValue = if (isScrubActive) 0.18f else 1f,
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    label = "textAlpha",
                )
                val scrubberAlpha by animateFloatAsState(
                    targetValue = if (isScrubActive) 1f else 0f,
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    label = "scrubberAlpha",
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    // 1. Background layer: Cover art & Track info (pinned cleanly at TopStart above the scrubber)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = textAlpha }
                            .then(
                                if (textBlur > 0.5.dp) {
                                    Modifier.blur(textBlur, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                                } else {
                                    Modifier
                                }
                            ),
                        contentAlignment = Alignment.TopStart,
                    ) {
                        AnimatedContent(
                            targetState = song,
                            contentKey = { it.videoId },
                            transitionSpec = {
                                if (reduceAnimation) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) {
                                        (it * 0.14f * skipDirection).roundToInt()
                                    } + fadeIn(tween(220, easing = FastOutSlowInEasing))).togetherWith(
                                        slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) {
                                            (-it * 0.12f * skipDirection).roundToInt()
                                        } + fadeOut(tween(160, easing = FastOutLinearInEasing)),
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.TopStart,
                            label = "miniPlayerTrackTransition",
                        ) { activeSong ->
                            Row(
                                modifier = Modifier
                                    .padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                            // Cover art: zoom on hover + maximize icon overlay + click to maximize
                            Box(
                                modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .hoverable(artInteractionSource)
                                .clickable(
                                    interactionSource = artInteractionSource,
                                    indication = null,
                                    onClick = onOpenNowPlaying,
                                ),
                                contentAlignment = Alignment.Center,
                            ) {
                                DesktopArtwork(
                                    activeSong.thumbnailUrl,
                                    Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            scaleX = artScale
                                            scaleY = artScale
                                        },
                                    px = ROW_ART_PX,
                                )
                                if (artHoverAlpha > 0.01f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer { alpha = artHoverAlpha }
                                            .background(Color.Black.copy(alpha = 0.52f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.OpenInFull,
                                            contentDescription = DesktopStrings["d_maximize_player", "Maximize player"],
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.width(10.dp))

                            // Title & Multi-Artist / Album Column (tight 0.5 - 1 px gap between title and artist)
                            Column(
                                modifier = Modifier.weight(1f, fill = false),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = activeSong.title,
                                    color = DesktopInk,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    lineHeight = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.desktopMarquee(
                                        enabled = LocalUiAnimationsActive.current && isPlaying,
                                        initialDelayMillis = 2500,
                                        repeatDelayMillis = 3000,
                                        velocityDp = 30f,
                                    ),
                                )
                                Spacer(Modifier.height(0.5.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .desktopMarquee(
                                            enabled = LocalUiAnimationsActive.current && isPlaying,
                                            initialDelayMillis = 2500,
                                            repeatDelayMillis = 3000,
                                            velocityDp = 30f,
                                        )
                                        .clipToBounds(),
                                ) {
                                    val credits = remember(activeSong.artist, activeSong.artists, activeSong.artistId) {
                                        artistCredits(activeSong.artist, activeSong.artists, activeSong.artistId)
                                    }
                                    val segments = remember(activeSong.artist, credits) {
                                        creditSegments(activeSong.artist, credits)
                                    }
                                    val albumName = activeSong.albumName
                                    val albumId = activeSong.albumId

                                    segments.forEach { segment ->
                                        val credit = segment.credit
                                        if (credit != null) {
                                            HoverableLinkText(
                                                text = segment.text,
                                                onClick = { onOpenArtist?.invoke(credit.browseId, credit.name) },
                                                fontSize = 11.sp,
                                                lineHeight = 12.sp,
                                            )
                                        } else {
                                            Text(
                                                text = segment.text,
                                                color = DesktopSecondary,
                                                fontSize = 11.sp,
                                                lineHeight = 12.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        }
                                    }
                                    if (!albumName.isNullOrBlank()) {
                                        Text(
                                            text = " — ",
                                            color = DesktopSecondary.copy(alpha = 0.6f),
                                            fontSize = 11.sp,
                                            lineHeight = 12.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                        HoverableLinkText(
                                            text = albumName,
                                            onClick = {
                                                onOpenAlbum?.invoke(albumId, albumName)
                                            },
                                            fontSize = 11.sp,
                                            lineHeight = 12.sp,
                                        )
                                    }
                                }
                            }
                        }
                        }
                    }

                    // 2. Active timestamps above scrubber
                    if (scrubberAlpha > 0.01f) {
                        val currentMs = if (isSeeking) {
                            (seekProgress * durationMs).toLong().coerceIn(0L, durationMs)
                        } else {
                            positionMsProvider().coerceIn(0L, durationMs.coerceAtLeast(0L))
                        }
                        val elapsedStr = formatTime(currentMs)
                        val remainingMs = (durationMs - currentMs).coerceAtLeast(0L)
                        val remainingStr = if (showTotalDuration && durationMs > 0) {
                            formatTime(durationMs)
                        } else {
                            "-" + formatTime(remainingMs)
                        }

                        // Timestamps above the scrubber track
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .padding(top = 18.dp)
                                .graphicsLayer { alpha = scrubberAlpha },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = elapsedStr,
                                color = DesktopInk.copy(alpha = 0.92f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = remainingStr,
                                color = DesktopInk.copy(alpha = 0.92f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    // 3. Unified timeline slider (always responsive to clicks and hover with generous hit target)
                    DesktopTimelineSlider(
                        valueProvider = {
                            if (isSeeking) {
                                seekProgress
                            } else if (durationMs > 0L) {
                                (positionMsProvider().toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                        },
                        onValueChange = { frac ->
                            isSeeking = true
                            seekProgress = frac
                        },
                        onValueChangeFinished = {
                            isSeeking = false
                            onSeek(seekProgress)
                        },
                        scrubberAlpha = scrubberAlpha,
                        bestPartFraction = bestPartFraction,
                        showBestPart = showBestPart,
                        interactionSource = sliderInteractionSource,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(bottom = 2.dp)
                            .height(22.dp),
                    )
                }

            Spacer(Modifier.width(4.dp))

            // Right: Lyrics, Queue, More (...), Volume
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                DesktopToolbarButton(
                    onClick = onOpenLyrics,
                    size = 28.dp,
                ) {
                    Icon(
                        BitChordIcons.LyricsQuote,
                        DesktopStrings["lyrics", "Lyrics"],
                        tint = if (sidePanel == DesktopSidePanel.LYRICS) DesktopAccent else DesktopInk.copy(alpha = 0.80f),
                        modifier = Modifier.size(16.dp),
                    )
                }
                DesktopToolbarButton(
                    onClick = onOpenQueue,
                    size = 28.dp,
                ) {
                    Icon(
                        BitChordIcons.Queue,
                        DesktopStrings["queue", "Queue"],
                        tint = if (sidePanel == DesktopSidePanel.QUEUE) DesktopAccent else DesktopInk.copy(alpha = 0.80f),
                        modifier = Modifier.size(16.dp),
                    )
                }
                menu?.invoke()
                val hideVolumeBar by DesktopAppearanceSettings.hideVolumeBar.collectAsState()
                val bitPerfectStatus by DesktopBitPerfect.status.collectAsState()
                val bitPerfectVolumeMode by DesktopBitPerfect.volumeMode.collectAsState()
                val dacVolumeLevel by DesktopDacVolume.level.collectAsState()
                if (!hideVolumeBar) {
                    var volumePopupOpen by remember { mutableStateOf(false) }
                    val activeHwVol = if (bitPerfectStatus.active) dacVolumeLevel else null
                    val bpLocked = bitPerfectStatus.active && activeHwVol == null
                    val displayedVolume = activeHwVol ?: volume
                    Box {
                        DesktopToolbarButton(onClick = { volumePopupOpen = !volumePopupOpen }, size = 28.dp) {
                            Icon(
                                if (!bpLocked && displayedVolume <= 0.001f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                DesktopStrings["d_volume", "Volume"],
                                tint = DesktopInk.copy(alpha = if (bpLocked) 0.45f else 0.85f),
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        if (volumePopupOpen) {
                            Popup(
                                alignment = Alignment.TopCenter,
                                offset = IntOffset(0, if (bitPerfectStatus.active) -96 else -60),
                                onDismissRequest = { volumePopupOpen = false },
                                properties = PopupProperties(focusable = true),
                            ) {
                                val volShape = if (bitPerfectStatus.active) RoundedCornerShape(18.dp) else RoundedCornerShape(percent = 50)
                                Box(
                                    modifier = Modifier
                                        .desktopPopupMotion(pivotX = 0.5f, pivotY = 1f, slideYDp = 6.dp)
                                        .padding(bottom = 8.dp)
                                        .shadow(16.dp, volShape)
                                        .clip(volShape)
                                        .desktopBarGlass(volShape, tintAlpha = 0.52f, borderAlpha = 0.15f),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            DesktopThinSlider(
                                                value = if (bpLocked) 1f else displayedVolume,
                                                onValueChange = { next ->
                                                    if (activeHwVol != null) DesktopDacVolume.set(next) else onVolumeChange(next)
                                                },
                                                enabled = !bpLocked,
                                                idleHeight = 4.dp,
                                                activeHeight = 6.dp,
                                                activeColor = DesktopInk.copy(alpha = if (bpLocked) 0.35f else 0.92f),
                                                modifier = Modifier.width(90.dp),
                                            )
                                            onOpenAudioOutput?.let { openOutput ->
                                                Spacer(Modifier.width(6.dp))
                                                DesktopToolbarButton(
                                                    onClick = {
                                                        volumePopupOpen = false
                                                        openOutput()
                                                    },
                                                    size = 24.dp,
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Headphones,
                                                        DesktopStrings["audio_output", "Audio output"],
                                                        tint = DesktopSecondary,
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                }
                                            }
                                        }
                                        if (bitPerfectStatus.active) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                DesktopBitPerfectVolumeChip(
                                                    label = DesktopStrings["bit_perfect_volume_fixed_short", "Fixed 100%"],
                                                    selected = bitPerfectVolumeMode == DesktopBitPerfectVolumeMode.FIXED_FULL,
                                                    onClick = {
                                                        DesktopBitPerfect.setVolumeMode(DesktopBitPerfectVolumeMode.FIXED_FULL)
                                                    },
                                                )
                                                DesktopBitPerfectVolumeChip(
                                                    label = DesktopStrings["bit_perfect_volume_hardware_short", "Hardware"],
                                                    selected = bitPerfectVolumeMode == DesktopBitPerfectVolumeMode.HARDWARE_DAC,
                                                    onClick = {
                                                        DesktopBitPerfect.setVolumeMode(DesktopBitPerfectVolumeMode.HARDWARE_DAC)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
private fun DesktopBitPerfectVolumeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(percent = 50)
    val bg = if (selected) DesktopAccent.copy(alpha = 0.24f) else DesktopInk.copy(alpha = 0.08f)
    val fg = if (selected) DesktopAccent else DesktopSecondary
    Box(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun DesktopSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() },
    onFocusChanged: (Boolean) -> Unit = {},
    placeholder: String = "Search",
) {
    val liquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
    val glassSurface = liquidGlass && DesktopPlatform.supportsLiquidGlass && !reduceDynamicBlur
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val searchShape = RoundedCornerShape(if (glassSurface) 10.dp else 7.dp)
    val ink = DesktopInk
    val isDark = DesktopIsDark
    Box(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .desktopGlassPress(
                shape = searchShape,
                interactionSource = interactionSource,
                pressScale = 0.988f,
                hoverScale = 1f,
                rimBoostAlpha = 0.30f,
            )
            .clip(searchShape)
            .then(
                if (glassSurface) {
                    Modifier
                        .background(
                            Brush.verticalGradient(
                                if (isDark) {
                                    listOf(
                                        Color.White.copy(alpha = if (isFocused) 0.14f else 0.10f),
                                        Color(0xFF0E0E13).copy(alpha = 0.34f),
                                    )
                                } else {
                                    listOf(
                                        Color.White.copy(alpha = if (isFocused) 0.76f else 0.58f),
                                        Color.White.copy(alpha = if (isFocused) 0.58f else 0.38f),
                                    )
                                },
                            ),
                        )
                        .border(
                            width = if (isFocused) 1.dp else 0.85.dp,
                            brush = Brush.linearGradient(
                                if (isDark) {
                                    listOf(
                                        Color.White.copy(alpha = if (isFocused) 0.34f else 0.21f),
                                        Color.White.copy(alpha = if (isFocused) 0.14f else 0.06f),
                                    )
                                } else {
                                    listOf(
                                        ink.copy(alpha = if (isFocused) 0.24f else 0.12f),
                                        ink.copy(alpha = if (isFocused) 0.11f else 0.05f),
                                    )
                                },
                            ),
                            shape = searchShape,
                        )
                } else {
                    Modifier
                        .background(ink.copy(alpha = if (isDark) 0.07f else 0.055f))
                        .border(1.dp, ink.copy(alpha = if (isDark) 0.10f else 0.11f), searchShape)
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { focusRequester.requestFocus() },
            )
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .desktopTrackTextInput()
                .onFocusChanged {
                    isFocused = it.isFocused
                    onFocusChanged(it.isFocused)
                }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Enter) {
                        onSearch()
                        true
                    } else {
                        false
                    }
                },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = ink),
            cursorBrush = SolidColor(DesktopAccent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            decorationBox = { innerTextField ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        BitChordIcons.Search,
                        contentDescription = null,
                        tint = DesktopSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isBlank()) {
                            Text(placeholder, color = DesktopSecondary, maxLines = 1)
                        }
                        innerTextField()
                    }
                    if (query.isNotEmpty()) {
                        Spacer(Modifier.width(4.dp))
                        val clearInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .desktopGlassPress(
                                    CircleShape,
                                    interactionSource = clearInteraction,
                                    pressScale = 0.90f,
                                )
                                .background(ink.copy(alpha = if (isDark) 0.12f else 0.09f))
                                .clickable(interactionSource = clearInteraction, indication = null) {
                                    onQueryChange("")
                                    runCatching { focusRequester.requestFocus() }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = DesktopStrings["d_clear_search", "Clear search"],
                                tint = ink.copy(alpha = 0.85f),
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            },
        )
    }
}

