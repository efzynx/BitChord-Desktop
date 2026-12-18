package com.music.bitchord.desktop

import com.music.bitchord.data.AppleCatalogue
import androidx.compose.foundation.lazy.LazyListState
import com.music.bitchord.ui.components.LocalShelfRowChrome
import com.music.bitchord.ui.components.ShelfRowChrome
import com.music.bitchord.ui.components.ShelfRow
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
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
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WifiOff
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
import com.music.bitchord.ui.screens.ReplayYearBadge
import com.music.bitchord.ui.screens.ReplayYearButton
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


@Suppress("Unused", "UNUSED_PARAMETER")
@Composable
internal fun DesktopTopBar(
    compact: Boolean,
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    previousEnabled: Boolean,
    progress: Float,
    volume: Float,
    shuffle: Boolean,
    repeatMode: DesktopRepeatMode,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShuffleChange: (Boolean) -> Unit,
    onRepeatModeChange: (DesktopRepeatMode) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onOpenAudioOutput: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    /** Which of the two the column beside the page is showing, lit on its button. */
    sidePanel: DesktopSidePanel?,
    accountAvatar: String?,
    onOpenAccounts: () -> Unit,
    /** The app's one way back — every page's own arrow was folded into this. */
    canGoBack: Boolean,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var skipHint by remember { mutableStateOf(1f) }
    val skipDirection = rememberTrackSkipDirection(song?.videoId, skipHint)
    val prevNudge = remember { Animatable(0f) }
    val nextNudge = remember { Animatable(0f) }

    val inlineCaption = rememberInlineCaptionEnabled()
    // The same claim the player's scrubber runs through an Automix blend, but breathing slowly and
    // gently rather than strobing on the beat — the desktop's calm reading of a mix.
    val mixBlend = DesktopPlayerSettings.smartMixBlend.collectAsState()
    val reduceAnimation by DesktopPlayerSettings.reduceAnimation.collectAsState()
    val mixPulse = rememberMixPulse({ mixBlend.value }, enabled = !reduceAnimation)
    val currentProgress by rememberUpdatedState(progress)

    // Apple Music uses one calm strip for both player controls and window furniture. The left
    // sidebar owns the traffic lights; the rest is a balanced transport / now-playing / utility
    // layout with deliberately smaller glyphs than the phone player.
    DesktopTitleBarDragArea(Modifier.fillMaxWidth().height(64.dp)) {
        Box(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            // The window's own buttons live at the head of the sidebar; a compact window has no
            // sidebar, so there they lead this bar instead.
            if (compact && inlineCaption) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .desktopWindowGlass(DesktopChromeEdge.BOTTOM)
                        .padding(start = if (DesktopPlatform.isMac) 16.dp else 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    DesktopWindowButtons()
                }
            }
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .desktopWindowGlass(DesktopChromeEdge.BOTTOM)
                    .padding(start = 14.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The mark leads the player's own controls, now that the sidebar runs to the top.
                Image(
                    painter = painterResource(Res.drawable.logo_mark),
                    contentDescription = "BitChord",
                    colorFilter = if (DesktopIsDark) null else androidx.compose.ui.graphics.ColorFilter.tint(DesktopInk),
                    modifier = Modifier.size(width = 28.dp, height = 18.dp),
                )
                Spacer(Modifier.width(14.dp))
                DesktopToolbarButton(onClick = onBack, enabled = canGoBack, size = 32.dp) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        DesktopStrings["back", "Back"],
                        tint = if (canGoBack) DesktopInk else DesktopSecondary.copy(alpha = 0.40f),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                if (!compact) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DesktopToolbarButton(onClick = { onShuffleChange(!shuffle) }, size = 32.dp) {
                            Icon(
                                BitChordIcons.Shuffle,
                                DesktopStrings["shuffle", "Shuffle"],
                                tint = if (shuffle) DesktopAccent else DesktopSecondary,
                                modifier = Modifier.size(18.dp),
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
                            size = 32.dp,
                        ) {
                            Icon(
                                Icons.Rounded.FastRewind,
                                DesktopStrings["widget_previous", "Previous"],
                                tint = if (previousEnabled) DesktopInk else DesktopSecondary.copy(alpha = 0.40f),
                                modifier = Modifier
                                    .size(21.dp)
                                    .graphicsLayer { translationX = prevNudge.value.dp.toPx() },
                            )
                        }
                        DesktopToolbarButton(onClick = onPlayPause, size = 32.dp) {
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
                                    label = "topBarPlayPause",
                                ) { playing ->
                                    Icon(
                                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        if (playing) "Pause" else "Play",
                                        tint = DesktopInk,
                                        modifier = Modifier.size(23.dp),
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
                            size = 32.dp,
                        ) {
                            Icon(
                                Icons.Rounded.FastForward,
                                DesktopStrings["widget_next", "Next"],
                                tint = DesktopInk,
                                modifier = Modifier
                                    .size(21.dp)
                                    .graphicsLayer { translationX = nextNudge.value.dp.toPx() },
                            )
                        }
                        DesktopToolbarButton(
                            onClick = { onRepeatModeChange(repeatMode.next()) },
                            size = 32.dp,
                        ) {
                            val tint = if (repeatMode != DesktopRepeatMode.OFF) DesktopAccent else DesktopSecondary
                            if (repeatMode == DesktopRepeatMode.ONE) {
                                Text(
                                    "1",
                                    color = tint,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.semantics { contentDescription = "Repeat one" },
                                )
                            } else {
                                Icon(
                                    BitChordIcons.Repeat,
                                    "Repeat ${repeatMode.label()}",
                                    tint = tint,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    Box(
                        Modifier.weight(1f).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val compactBarInk = DesktopInk
                        val compactBarBg = if (DesktopIsDark) Color(0xFF323236) else LocalDesktopPalette.current.surfaceRaised
                        Surface(
                            modifier = Modifier
                                .widthIn(min = 300.dp, max = 520.dp)
                                .fillMaxWidth()
                                .height(46.dp)
                                .border(1.dp, DesktopCardEdge, RoundedCornerShape(4.dp))
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onOpenNowPlaying),
                            color = compactBarBg,
                            tonalElevation = 0.dp,
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                if (song == null) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(
                                            BitChordIcons.MusicNote,
                                            DesktopStrings["playback_channel_name", "Now playing"],
                                            tint = DesktopSecondary.copy(alpha = 0.65f),
                                            modifier = Modifier.size(21.dp),
                                        )
                                    }
                                } else {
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
                                        label = "topBarTrackTransition",
                                    ) { activeSong ->
                                        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                                            DesktopArtwork(
                                                activeSong.thumbnailUrl,
                                                Modifier.size(44.dp).clip(RoundedCornerShape(3.dp)),
                                                px = ROW_ART_PX,
                                            )
                                            Column(
                                                Modifier.weight(1f).padding(start = 12.dp, end = 56.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                            ) {
                                                Text(
                                                    activeSong.title,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Text(
                                                    activeSong.artist,
                                                    color = DesktopSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    style = MaterialTheme.typography.labelSmall,
                                                )
                                            }
                                        }
                                    }
                                    // Drawn rather than sized: through a blend the line covers
                                    // the full width and pulses on the beat, as the player's
                                    // scrubber does, and reading either in draw keeps the frame
                                    // clock from recomposing the whole bar.
                                    val barMixInk = DesktopInk
                                    Box(
                                        Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(start = 44.dp)
                                            .fillMaxWidth()
                                            .height(2.dp)
                                            .drawBehind {
                                                val base = currentProgress.coerceIn(0f, 1f)
                                                val fraction = base + (1f - base) * mixPulse.cover
                                                drawRect(
                                                    color = barMixInk.copy(alpha = mixPulse.alpha(0.48f)),
                                                    size = Size(size.width * fraction, size.height),
                                                )
                                            },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }

                val hideVolumeBar by DesktopAppearanceSettings.hideVolumeBar.collectAsState()
                val bitPerfectStatus by DesktopBitPerfect.status.collectAsState()
                val dacVolumeLevel by DesktopDacVolume.level.collectAsState()
                Row(
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!hideVolumeBar) {
                        val activeHwVol = if (bitPerfectStatus.active) dacVolumeLevel else null
                        val bpLocked = bitPerfectStatus.active && activeHwVol == null
                        val displayedVolume = activeHwVol ?: volume
                        Icon(
                            if (!bpLocked && displayedVolume <= 0.001f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                            DesktopStrings["d_volume", "Volume"],
                            tint = DesktopSecondary.copy(alpha = if (bpLocked) 0.4f else 1f),
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        DesktopThinSlider(
                            value = if (bpLocked) 1f else displayedVolume,
                            onValueChange = { next ->
                                if (activeHwVol != null) DesktopDacVolume.set(next) else onVolumeChange(next)
                            },
                            enabled = !bpLocked,
                            idleHeight = 4.dp,
                            activeHeight = 8.dp,
                            activeColor = DesktopInk.copy(alpha = if (bpLocked) 0.35f else 0.92f),
                            modifier = Modifier.width(78.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                    DesktopToolbarButton(onClick = onOpenAudioOutput, size = 32.dp) {
                        Icon(
                            Icons.Rounded.Headphones,
                            DesktopStrings["audio_output", "Audio output"],
                            tint = DesktopSecondary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    DesktopToolbarButton(onClick = onOpenLyrics, size = 32.dp) {
                        Icon(
                            BitChordIcons.LyricsQuote,
                            DesktopStrings["lyrics", "Lyrics"],
                            tint = if (sidePanel == DesktopSidePanel.LYRICS) DesktopAccent else DesktopSecondary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    DesktopToolbarButton(onClick = onOpenQueue, size = 32.dp) {
                        Icon(
                            BitChordIcons.Queue,
                            DesktopStrings["queue", "Queue"],
                            tint = if (sidePanel == DesktopSidePanel.QUEUE) DesktopAccent else DesktopSecondary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    DesktopAccountButton(avatar = accountAvatar, onClick = onOpenAccounts)
                }
            }
            }
            HorizontalDivider(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                thickness = 1.dp,
                color = desktopChromeDivider(),
            )
        }
    }
}

@Composable
internal fun DesktopToolbarButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: Dp = 36.dp,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .desktopHoverWash()
            .desktopGlassPress(CircleShape, interactionSource = interactionSource, pressScale = 0.92f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
internal fun DesktopSidebar(
    compact: Boolean = false,
    minimized: Boolean = compact,
    onToggleMinimize: () -> Unit = {},
    destination: DesktopDestination,
    settingsOpen: Boolean,
    accountPlaylists: List<ShelfItem>,
    localPlaylists: List<DesktopPlaylist>,
    openedCollectionId: String?,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onDestinationSelected: (DesktopDestination) -> Unit,
    onOpenAccountPlaylist: (ShelfItem) -> Unit,
    onOpenLocalPlaylist: (DesktopPlaylist) -> Unit,
    onDeleteAccountPlaylist: ((ShelfItem) -> Unit)? = null,
    onRenameLocalPlaylist: ((DesktopPlaylist) -> Unit)? = null,
    onDeleteLocalPlaylist: ((DesktopPlaylist) -> Unit)? = null,
    onOpenLikedMusic: () -> Unit = {},
    onOpenSettings: () -> Unit,
    /** Search was picked: the sidebar's box is the page's field, so it takes the focus. */
    focusSearch: Boolean,
    onSearchFocused: () -> Unit,
    canGoBack: Boolean = false,
    onBack: () -> Unit = {},
    accountAvatar: String? = null,
    accountName: String? = null,
    onOpenAccounts: () -> Unit = {},
    replayYear: ReplayYearBadge? = null,
    searchPlaceholder: String = DesktopStrings["search", "Search"],
    searchProviderPicker: (@Composable (onMenuOpenChange: (Boolean) -> Unit, refocusSearch: () -> Unit) -> Unit)? = null,
    offlineMode: Boolean = false,
    checkingConnection: Boolean = false,
    onRetryConnection: () -> Unit = {},
) {
    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(focusSearch) {
        if (focusSearch) {
            runCatching { searchFocusRequester.requestFocus() }
            onSearchFocused()
        }
    }
    val windowInfo = LocalWindowInfo.current
    var searchFocused by remember { mutableStateOf(false) }
    var restoreSearchFocus by remember { mutableStateOf(false) }

    LaunchedEffect(windowInfo.isWindowFocused) {
        if (!windowInfo.isWindowFocused) {
            restoreSearchFocus = searchFocused
            DesktopArtworkCache.trimMemory()
            DesktopAudioSpectrumAnalyzer.trimMemory()
        } else if (restoreSearchFocus) {
            // Let the desktop window finish its activation before asking Compose to put the native
            // text input target back in focus.
            yield()
            searchFocusRequester.requestFocus()
            restoreSearchFocus = false
        }
    }

    val inlineCaption = rememberInlineCaptionEnabled()
    // Rows the listener has tucked away; keyed the same way the sidebar lists them.
    val hiddenSidebar by DesktopSidebarVisibility.hidden.collectAsState()
    val liquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
    val floatingSidebarGlass = liquidGlass && DesktopPlatform.supportsLiquidGlass && !reduceDynamicBlur
    val sidebarShape = RoundedCornerShape(20.dp)

    val reduceAnimation by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val animatedSidebarWidth by animateDpAsState(
        targetValue = when {
            minimized && floatingSidebarGlass -> 72.dp
            minimized -> 64.dp
            floatingSidebarGlass -> 230.dp
            else -> 220.dp
        },
        animationSpec = if (reduceAnimation) {
            snap()
        } else {
            spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "desktopSidebarWidth",
    )

    val effectiveMaterial = rememberEffectiveWindowBackdrop()
    val useOpaqueShadow = effectiveMaterial == DesktopBackdrop.OFF

    val seasonalTheme = LocalDesktopSeasonalTheme.current
    val seasonalVisualEffects by DesktopAppearanceSettings.seasonalVisualEffects.collectAsState()
    Box(
        Modifier
            .width(animatedSidebarWidth)
            .fillMaxHeight()
            .then(
                if (floatingSidebarGlass) {
                    Modifier
                        .padding(
                            start = 10.dp,
                            top = if (inlineCaption) 8.dp else 10.dp,
                            end = 4.dp,
                            bottom = 10.dp,
                        )
                        .then(if (useOpaqueShadow) Modifier.shadow(12.dp, sidebarShape) else Modifier)
                        .clip(sidebarShape)
                        .desktopSidebarGlass(sidebarShape)
                } else {
                    Modifier
                        .desktopWindowGlass(DesktopChromeEdge.END, fade = 0.07f)
                        .desktopSeasonalGlassFrost(RectangleShape, frostStrength = 0.92f, seedBias = 27.4f)
                },
            ),
    ) {
        AnimatedContent(
            targetState = minimized,
            transitionSpec = {
                if (reduceAnimation) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    (fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 0.96f, animationSpec = tween(200, easing = FastOutSlowInEasing)))
                        .togetherWith(fadeOut(tween(120, easing = FastOutLinearInEasing)))
                }
            },
            label = "desktopSidebarMode",
        ) { isMinimized ->
        if (isMinimized) {
            Column(
                Modifier.fillMaxSize().padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (inlineCaption) {
                    DesktopTitleBarDragArea(Modifier.fillMaxWidth().height(SIDEBAR_CAPTION_HEIGHT)) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            DesktopWindowButtons()
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Image(
                    painter = painterResource(Res.drawable.logo_mark),
                    contentDescription = "BitChord",
                    colorFilter = if (DesktopIsDark) null else androidx.compose.ui.graphics.ColorFilter.tint(DesktopInk),
                    modifier = Modifier
                        .size(width = 26.dp, height = 17.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable {
                            onDestinationSelected(
                                if (offlineMode) DesktopDestination.DOWNLOADS else DesktopDestination.LISTEN_NOW,
                            )
                        },
                )
                if (!offlineMode && replayYear != null) {
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(DesktopAccent.copy(alpha = 0.20f))
                            .border(0.75.dp, DesktopAccent.copy(alpha = 0.55f), RoundedCornerShape(50))
                            .clickable(onClick = replayYear.onOpen)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "'${(replayYear.year % 100).toString().padStart(2, '0')}",
                            color = DesktopInk,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.W800,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (canGoBack) {
                    DesktopSidebarRailItem(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        label = DesktopStrings["back", "Back"],
                        selected = false,
                        onClick = onBack,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                if (offlineMode) {
                    DesktopSidebarRailItem(
                        icon = Icons.Rounded.WifiOff,
                        label = DesktopStrings["d_offline_mode_retry", "Offline mode · Click to retry"],
                        selected = false,
                        onClick = onRetryConnection,
                    )
                    Spacer(Modifier.height(8.dp))
                    DesktopSidebarRailItem(
                        icon = BitChordIcons.Download,
                        label = DesktopStrings["downloads", "Downloads"],
                        selected = destination == DesktopDestination.DOWNLOADS && !settingsOpen,
                        onClick = { onDestinationSelected(DesktopDestination.DOWNLOADS) },
                    )
                    Spacer(Modifier.height(6.dp))
                    DesktopSidebarRailItem(
                        icon = BitChordIcons.Library,
                        label = DesktopStrings["local_music", "Local Music"],
                        selected = destination == DesktopDestination.LOCAL_MUSIC && !settingsOpen,
                        onClick = { onDestinationSelected(DesktopDestination.LOCAL_MUSIC) },
                    )
                    if (localPlaylists.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        DesktopSidebarRailPlaylistsItem(
                            accountPlaylists = emptyList(),
                            localPlaylists = localPlaylists,
                            hiddenSidebar = emptyMap(),
                            openedCollectionId = openedCollectionId,
                            onOpenAccountPlaylist = onOpenAccountPlaylist,
                            onOpenLocalPlaylist = onOpenLocalPlaylist,
                        )
                    }
                } else {
                    DesktopSidebarRailItem(
                        icon = BitChordIcons.Search,
                        label = DesktopStrings["search", "Search"],
                        selected = destination == DesktopDestination.SEARCH,
                        onClick = { onDestinationSelected(DesktopDestination.SEARCH) },
                    )
                    Spacer(Modifier.height(8.dp))
                    DesktopSidebarRailItem(
                        icon = BitChordIcons.Home,
                        label = DesktopStrings["home", "Home"],
                        selected = destination == DesktopDestination.LISTEN_NOW,
                        onClick = { onDestinationSelected(DesktopDestination.LISTEN_NOW) },
                    )
                    Spacer(Modifier.height(6.dp))
                    DesktopSidebarRailItem(
                        icon = BitChordIcons.Explore,
                        label = DesktopStrings["explore", "Explore"],
                        selected = destination == DesktopDestination.EXPLORE,
                        onClick = { onDestinationSelected(DesktopDestination.EXPLORE) },
                    )
                    Spacer(Modifier.height(6.dp))
                    DesktopSidebarRailItem(
                        icon = BitChordIcons.TabRadio,
                        label = DesktopStrings["radio", "Radio"],
                        selected = destination == DesktopDestination.RADIO,
                        onClick = { onDestinationSelected(DesktopDestination.RADIO) },
                    )
                    Spacer(Modifier.height(6.dp))
                    DesktopSidebarRailItem(
                        icon = BitChordIcons.Library,
                        label = DesktopStrings["library", "Library"],
                        selected = destination == DesktopDestination.LIBRARY && openedCollectionId != "VLLM",
                        onClick = { onDestinationSelected(DesktopDestination.LIBRARY) },
                    )
                    Spacer(Modifier.height(6.dp))
                    DesktopSidebarRailItem(
                        icon = BitChordIcons.HeartFilled,
                        label = DesktopStrings["auto_liked", "Liked songs"],
                        selected = openedCollectionId == "VLLM",
                        onClick = onOpenLikedMusic,
                    )
                    Spacer(Modifier.height(6.dp))
                    if (HISTORY_KEY !in hiddenSidebar) {
                        DesktopSidebarRailItem(
                            icon = BitChordIcons.Clock,
                            label = DesktopStrings["history", "History"],
                            selected = destination == DesktopDestination.HISTORY,
                            onClick = { onDestinationSelected(DesktopDestination.HISTORY) },
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    if (DOWNLOADS_KEY !in hiddenSidebar) {
                        DesktopSidebarRailItem(
                            icon = BitChordIcons.Download,
                            label = DesktopStrings["downloads", "Downloads"],
                            selected = destination == DesktopDestination.DOWNLOADS,
                            onClick = { onDestinationSelected(DesktopDestination.DOWNLOADS) },
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    DesktopSidebarRailPlaylistsItem(
                        accountPlaylists = accountPlaylists,
                        localPlaylists = localPlaylists,
                        hiddenSidebar = hiddenSidebar,
                        openedCollectionId = openedCollectionId,
                        onOpenAccountPlaylist = onOpenAccountPlaylist,
                        onOpenLocalPlaylist = onOpenLocalPlaylist,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (offlineMode) {
                    DesktopSidebarRailItem(
                        icon = Icons.Rounded.Settings,
                        label = DesktopStrings["settings", "Settings"],
                        selected = settingsOpen,
                        onClick = onOpenSettings,
                    )
                } else {
                    DesktopAccountButton(avatar = accountAvatar, onClick = onOpenAccounts)
                }
                if (!compact) {
                    Spacer(Modifier.height(8.dp))
                    DesktopSidebarRailItem(
                        icon = BitChordIcons.ChevronRight,
                        label = DesktopStrings["d_expand_sidebar", "Expand sidebar"],
                        selected = false,
                        onClick = onToggleMinimize,
                    )
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                // The sidebar runs to the top of the window, so its head is the window's caption: the
                // three buttons, and room to take hold of the window by.
                if (inlineCaption) {
                    DesktopTitleBarDragArea(Modifier.fillMaxWidth().height(SIDEBAR_CAPTION_HEIGHT)) {
                        Row(
                            Modifier
                                .fillMaxSize()
                                .padding(
                                    start = if (DesktopPlatform.isMac) 16.dp else 10.dp,
                                    end = 10.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DesktopWindowButtons()
                                if (canGoBack) {
                                    Spacer(Modifier.width(8.dp))
                                    DesktopToolbarButton(
                                        onClick = onBack,
                                        size = 26.dp,
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = DesktopStrings["back", "Back"],
                                            tint = DesktopInk,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Column(
                    Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = if (inlineCaption) 6.dp else 14.dp, bottom = 14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            painter = painterResource(Res.drawable.logo_mark),
                            contentDescription = "BitChord",
                            colorFilter = if (DesktopIsDark) null else androidx.compose.ui.graphics.ColorFilter.tint(DesktopInk),
                            modifier = Modifier
                                .size(width = 30.dp, height = 20.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    onDestinationSelected(
                                        if (offlineMode) DesktopDestination.DOWNLOADS else DesktopDestination.LISTEN_NOW,
                                    )
                                },
                        )
                        if (!offlineMode && replayYear != null) {
                            Spacer(Modifier.width(10.dp))
                            ReplayYearButton(replayYear, height = 24.dp)
                        } else {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "BitChord",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.W800,
                                color = DesktopInk,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        onDestinationSelected(
                                            if (offlineMode) DesktopDestination.DOWNLOADS else DesktopDestination.LISTEN_NOW,
                                        )
                                    },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (!inlineCaption && canGoBack) {
                            DesktopToolbarButton(
                                onClick = onBack,
                                size = 26.dp,
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = DesktopStrings["back", "Back"],
                                    tint = DesktopInk,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    if (offlineMode) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(DesktopInk.copy(alpha = 0.08f))
                                .border(0.75.dp, desktopChromeDivider(), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.WifiOff,
                                contentDescription = null,
                                tint = DesktopSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = DesktopStrings["d_offline_mode", "Offline mode"],
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DesktopInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = DesktopStrings["d_offline_mode_subtitle", "Offline menus only"],
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DesktopSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            DesktopToolbarButton(
                                onClick = onRetryConnection,
                                enabled = !checkingConnection,
                                size = 26.dp,
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = DesktopStrings["retry", "Retry"],
                                    tint = DesktopSecondary.copy(alpha = if (checkingConnection) 0.4f else 0.9f),
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                    } else {
                        DesktopSearchField(
                            query = query,
                            onQueryChange = onQueryChange,
                            onSearch = onSearch,
                            focusRequester = searchFocusRequester,
                            onFocusChanged = { searchFocused = it },
                            placeholder = searchPlaceholder,
                        )
                        var searchPickerMenuOpen by remember { mutableStateOf(false) }
                        var showSearchPicker by remember { mutableStateOf(false) }
                        LaunchedEffect(searchFocused, searchPickerMenuOpen) {
                            if (searchFocused || searchPickerMenuOpen) {
                                showSearchPicker = true
                            } else {
                                delay(180)
                                showSearchPicker = false
                            }
                        }
                        if (searchProviderPicker != null) {
                            AnimatedVisibility(
                                visible = showSearchPicker,
                                enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                                exit = fadeOut(tween(120)) + shrinkVertically(tween(150)),
                            ) {
                                Box(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                                    searchProviderPicker(
                                        { searchPickerMenuOpen = it },
                                        { runCatching { searchFocusRequester.requestFocus() } },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                        DesktopSidebarItem(BitChordIcons.Home, DesktopStrings["home", "Home"], destination == DesktopDestination.LISTEN_NOW) {
                            onDestinationSelected(DesktopDestination.LISTEN_NOW)
                        }
                        DesktopSidebarItem(BitChordIcons.Explore, DesktopStrings["explore", "Explore"], destination == DesktopDestination.EXPLORE) {
                            onDestinationSelected(DesktopDestination.EXPLORE)
                        }
                        DesktopSidebarItem(BitChordIcons.TabRadio, DesktopStrings["radio", "Radio"], destination == DesktopDestination.RADIO) {
                            onDestinationSelected(DesktopDestination.RADIO)
                        }
                        DesktopSidebarItem(BitChordIcons.Library, DesktopStrings["library", "Library"], destination == DesktopDestination.LIBRARY && openedCollectionId != "VLLM") {
                            onDestinationSelected(DesktopDestination.LIBRARY)
                        }
                        DesktopSidebarItem(
                            BitChordIcons.HeartFilled,
                            DesktopStrings["auto_liked", "Liked songs"],
                            openedCollectionId == "VLLM",
                        ) {
                            onOpenLikedMusic()
                        }
                        DesktopSidebarItem(BitChordIcons.Search, DesktopStrings["search", "Search"], destination == DesktopDestination.SEARCH) {
                            onDestinationSelected(DesktopDestination.SEARCH)
                        }
                        Spacer(Modifier.height(6.dp))
                        HorizontalDivider(color = desktopChromeDivider())
                        Spacer(Modifier.height(12.dp))
                        if (HISTORY_KEY !in hiddenSidebar) {
                            DesktopSidebarItem(
                                BitChordIcons.Clock,
                                DesktopStrings["history", "History"],
                                destination == DesktopDestination.HISTORY,
                                onClick = { onDestinationSelected(DesktopDestination.HISTORY) },
                                onHide = { DesktopSidebarVisibility.hide(HISTORY_KEY, DesktopStrings["history", "History"]) },
                            )
                        }
                    }
            val queued by DesktopDownloadQueue.active.collectAsState()
            if (offlineMode || DOWNLOADS_KEY !in hiddenSidebar) {
                DesktopSidebarItem(
                    BitChordIcons.Download,
                    if (queued.isEmpty()) DesktopStrings["downloads", "Downloads"] else "${DesktopStrings["downloads", "Downloads"]} · ${queued.size}",
                    destination == DesktopDestination.DOWNLOADS && !settingsOpen && openedCollectionId == null,
                    onClick = { onDestinationSelected(DesktopDestination.DOWNLOADS) },
                    onHide = if (offlineMode) null else { { DesktopSidebarVisibility.hide(DOWNLOADS_KEY, DesktopStrings["downloads", "Downloads"]) } },
                )
            }
            if (offlineMode || LOCAL_MUSIC_KEY !in hiddenSidebar) {
                DesktopSidebarItem(
                    BitChordIcons.Library,
                    DesktopStrings["local_music", "Local Music"],
                    destination == DesktopDestination.LOCAL_MUSIC && !settingsOpen && openedCollectionId == null,
                    onClick = { onDestinationSelected(DesktopDestination.LOCAL_MUSIC) },
                    onHide = if (offlineMode) null else { { DesktopSidebarVisibility.hide(LOCAL_MUSIC_KEY, DesktopStrings["local_music", "Local Music"]) } },
                )
            }
            val visibleAccount = if (offlineMode) {
                emptyList()
            } else {
                accountPlaylists
                    .filterNot { "account:${it.browseId}" in hiddenSidebar }
                    .filterNot {
                        it.browseId == "VLLM" || it.browseId == "LM" ||
                            it.title.equals("Liked Music", ignoreCase = true) ||
                            it.title.equals("Musik yang Disukai", ignoreCase = true)
                    }
            }
            val visibleLocal = if (offlineMode) {
                localPlaylists
            } else {
                localPlaylists.filterNot { "local:${it.id}" in hiddenSidebar }
            }
            if (!offlineMode || visibleLocal.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = desktopChromeDivider())
                Spacer(Modifier.height(8.dp))
                Text(
                    text = DesktopStrings["playlists", "Playlists"],
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopSecondary.copy(alpha = 0.65f),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                )
                Spacer(Modifier.height(2.dp))
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    items(visibleAccount, key = { "account:${it.browseId}" }) { playlist ->
                        DesktopSidebarItem(
                            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                            label = playlist.title,
                            selected = openedCollectionId == playlist.browseId,
                            onDelete = onDeleteAccountPlaylist?.let { del -> { del(playlist) } },
                            onClick = { onOpenAccountPlaylist(playlist) },
                            onHide = {
                                DesktopSidebarVisibility.hide("account:${playlist.browseId}", playlist.title)
                            },
                        )
                    }
                    items(visibleLocal, key = { "local:${it.id}" }) { playlist ->
                        DesktopSidebarItem(
                            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                            label = playlist.title,
                            selected = openedCollectionId == playlist.id,
                            onRename = onRenameLocalPlaylist?.let { ren -> { ren(playlist) } },
                            onDelete = onDeleteLocalPlaylist?.let { del -> { del(playlist) } },
                            onClick = { onOpenLocalPlaylist(playlist) },
                            onHide = if (offlineMode) null else { { DesktopSidebarVisibility.hide("local:${playlist.id}", playlist.title) } },
                        )
                    }
                    if (!offlineMode && visibleAccount.isEmpty() && visibleLocal.isEmpty()) {
                        item {
                            Text(
                                DesktopStrings["d_playlists_empty_hint", "Your playlists will appear here"],
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                                color = DesktopSecondary.copy(alpha = 0.68f),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            HorizontalDivider(color = desktopChromeDivider())
            Spacer(Modifier.height(8.dp))
            if (!offlineMode && hiddenSidebar.isNotEmpty()) {
                DesktopSidebarRestoreRow(hiddenSidebar)
            }
            val accountInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (offlineMode) {
                    Row(
                        Modifier
                            .weight(1f)
                            .desktopGlassPress(RoundedCornerShape(10.dp), interactionSource = accountInteraction, pressScale = 0.97f)
                            .clip(RoundedCornerShape(10.dp))
                            .desktopHoverFill(corner = 10.dp, alpha = 0.12f)
                            .clickable(
                                interactionSource = accountInteraction,
                                indication = null,
                                onClick = onOpenSettings,
                            )
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = if (settingsOpen) DesktopAccent else DesktopInk.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = DesktopStrings["settings", "Settings"],
                            color = if (settingsOpen) DesktopAccent else DesktopInk,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Row(
                        Modifier
                            .weight(1f)
                            .desktopGlassPress(RoundedCornerShape(10.dp), interactionSource = accountInteraction, pressScale = 0.97f)
                            .clip(RoundedCornerShape(10.dp))
                            .desktopHoverFill(corner = 10.dp, alpha = 0.12f)
                            .clickable(
                                interactionSource = accountInteraction,
                                indication = null,
                                onClick = onOpenAccounts,
                            )
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (accountAvatar != null) {
                            DesktopArtwork(
                                accountAvatar,
                                Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, DesktopCardEdge, CircleShape),
                                contentScale = ContentScale.Crop,
                                px = 96,
                            )
                        } else {
                            Box(
                                Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(DesktopInk.copy(alpha = 0.12f))
                                    .border(1.dp, DesktopCardEdge, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Person,
                                    null,
                                    tint = DesktopInk.copy(alpha = 0.85f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = accountName ?: DesktopStrings["accounts", "Account"],
                                color = DesktopInk,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = DesktopStrings["switch_account", "Switch account"],
                                color = DesktopSecondary,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
                if (!compact) {
                    DesktopToolbarButton(
                        onClick = onToggleMinimize,
                        size = 36.dp,
                    ) {
                        Icon(
                            Icons.Rounded.ChevronLeft,
                            contentDescription = DesktopStrings["d_minimize_sidebar", "Minimize sidebar"],
                            tint = DesktopSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        }
        }
        }
        DesktopSidebarSeasonalDecor(
            theme = seasonalTheme,
            visualEffects = seasonalVisualEffects,
            isDark = DesktopIsDark,
            minimized = minimized,
            modifier = Modifier.matchParentSize(),
        )
        if (!floatingSidebarGlass) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(desktopChromeDivider()),
            )
        }
    }
}

@Composable
internal fun DesktopSidebarItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    /** When set, a right-click offers to rename the item. */
    onRename: (() -> Unit)? = null,
    /** When set, a right-click offers to delete the item. */
    onDelete: (() -> Unit)? = null,
    /** When set, a right-click offers to hide the row — see [DesktopSidebarVisibility]. */
    onHide: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val hasMenu = onRename != null || onDelete != null || onHide != null
    val interactionSource = remember { MutableInteractionSource() }
    val liquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
    val glassSurface = liquidGlass && DesktopPlatform.supportsLiquidGlass && !reduceDynamicBlur
    val itemShape = RoundedCornerShape(9.dp)
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .desktopHoverFill(corner = 9.dp)
                .desktopGlassPress(
                    shape = itemShape,
                    interactionSource = interactionSource,
                    pressScale = 0.975f,
                    hoverScale = 1.008f,
                )
                .clip(itemShape)
                .then(
                    if (selected) {
                        val ink = DesktopInk
                        val isDark = DesktopIsDark
                        if (glassSurface) {
                            Modifier
                                .background(
                                    Brush.verticalGradient(
                                        if (isDark) {
                                            listOf(
                                                Color.White.copy(alpha = 0.18f),
                                                Color.White.copy(alpha = 0.09f),
                                            )
                                        } else {
                                            listOf(
                                                Color.White.copy(alpha = 0.64f),
                                                Color.White.copy(alpha = 0.36f),
                                            )
                                        },
                                    ),
                                )
                                .border(
                                    0.75.dp,
                                    Brush.linearGradient(
                                        if (isDark) {
                                            listOf(
                                                Color.White.copy(alpha = 0.24f),
                                                Color.White.copy(alpha = 0.06f),
                                            )
                                        } else {
                                            listOf(
                                                ink.copy(alpha = 0.11f),
                                                ink.copy(alpha = 0.04f),
                                            )
                                        },
                                    ),
                                    itemShape,
                                )
                        } else {
                            Modifier.background(ink.copy(alpha = if (isDark) 0.13f else 0.09f))
                        }
                    } else {
                        Modifier
                    },
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                )
                .then(
                    if (!hasMenu) Modifier
                    else Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                    menuOpen = true
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                    },
                )
                .padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, label, tint = if (selected) DesktopAccent else DesktopSecondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                label,
                color = if (selected) DesktopInk else DesktopSecondary,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (hasMenu) {
            val menuShape = RoundedCornerShape(14.dp)
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                modifier = Modifier
                    .shadow(14.dp, menuShape)
                    .clip(menuShape)
                    .desktopBarGlass(menuShape),
                containerColor = Color.Transparent,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                shape = menuShape,
            ) {
                if (onRename != null) {
                    DropdownMenuItem(
                        text = { Text(DesktopStrings["rename", "Rename"]) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                }
                if (onDelete != null) {
                    DropdownMenuItem(
                        text = { Text(DesktopStrings["delete", "Delete"]) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
                if (onHide != null) {
                    DropdownMenuItem(
                        text = { Text(DesktopStrings["hide_from_sidebar", "Hide from sidebar"]) },
                        onClick = {
                            menuOpen = false
                            onHide()
                        },
                    )
                }
            }
        }
    }
}

/** The secondary destinations that can be tucked away, by the key they hide under. */
private const val HISTORY_KEY = "dest:HISTORY"
private const val DOWNLOADS_KEY = "dest:DOWNLOADS"
private const val LOCAL_MUSIC_KEY = "dest:LOCAL_MUSIC"

/**
 * The "N hidden" row that brings tucked-away rows back: a menu of everything
 * hidden, each restoring on its own, plus a "Show all". Only drawn while
 * something is hidden, so an ordinary sidebar never shows it.
 */
@Composable
internal fun DesktopSidebarRestoreRow(hidden: Map<String, String>) {
    var open by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val restoreRowShape = RoundedCornerShape(7.dp)
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .desktopHoverFill()
                .desktopGlassPress(restoreRowShape, interactionSource = interactionSource, pressScale = 0.975f)
                .clip(restoreRowShape)
                .clickable(interactionSource = interactionSource, indication = null) { open = true }
                .padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.RemoveCircleOutline,
                null,
                tint = DesktopSecondary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                DesktopStrings.format("n_hidden", hidden.size, fallback = "%1\$d hidden"),
                color = DesktopSecondary,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val restoreShape = RoundedCornerShape(14.dp)
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier
                .shadow(14.dp, restoreShape)
                .clip(restoreShape)
                .desktopBarGlass(restoreShape),
            containerColor = Color.Transparent,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            shape = restoreShape,
        ) {
            hidden.forEach { (key, label) ->
                DropdownMenuItem(
                    text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        DesktopSidebarVisibility.show(key)
                        if (DesktopSidebarVisibility.hidden.value.isEmpty()) open = false
                    },
                )
            }
            if (hidden.size > 1) {
                DropdownMenuItem(
                    text = { Text(DesktopStrings["show_all", "Show all"]) },
                    onClick = {
                        DesktopSidebarVisibility.showAll()
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
internal fun Modifier.desktopRailGlassTile(
    selected: Boolean,
    hovered: Boolean,
    shape: Shape = RoundedCornerShape(12.dp),
): Modifier {
    val liquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
    val reduceAnimation by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val glassEnabled = liquidGlass && DesktopPlatform.supportsLiquidGlass && !reduceDynamicBlur
    val hoverProgress by animateFloatAsState(
        targetValue = if (hovered) 1f else 0f,
        animationSpec = tween(durationMillis = if (reduceAnimation) 0 else 130),
        label = "railHover",
    )
    val ink = DesktopInk
    val isDark = DesktopIsDark
    if (!glassEnabled) {
        return this
            .clip(shape)
            .background(
                when {
                    selected -> DesktopAccent.copy(alpha = if (isDark) 0.20f else 0.12f)
                    hoverProgress > 0.01f -> ink.copy(alpha = 0.09f * hoverProgress)
                    else -> Color.Transparent
                },
            )
    }
    val fillBrush = when {
        selected -> Brush.verticalGradient(
            if (isDark) {
                listOf(
                    DesktopAccent.copy(alpha = 0.26f + 0.06f * hoverProgress),
                    DesktopAccent.copy(alpha = 0.14f + 0.04f * hoverProgress),
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.66f),
                    Color.White.copy(alpha = 0.38f + 0.08f * hoverProgress),
                )
            },
        )
        hoverProgress > 0.01f -> Brush.verticalGradient(
            listOf(
                ink.copy(alpha = (if (isDark) 0.17f else 0.11f) * hoverProgress),
                ink.copy(alpha = 0.05f * hoverProgress),
            ),
        )
        else -> null
    }
    val rimAlpha = if (selected) 0.20f + 0.07f * hoverProgress else 0.18f * hoverProgress
    return this
        .graphicsLayer {
            val scale = if (!reduceAnimation) 1f + 0.045f * hoverProgress else 1f
            scaleX = scale
            scaleY = scale
        }
        .clip(shape)
        .then(if (fillBrush != null) Modifier.background(fillBrush, shape) else Modifier)
        .then(
            if (rimAlpha > 0.01f) {
                Modifier.border(
                    width = 0.85.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            ink.copy(alpha = rimAlpha),
                            ink.copy(alpha = rimAlpha * 0.28f),
                        ),
                    ),
                    shape = shape,
                )
            } else {
                Modifier
            },
        )
}

@Composable
internal fun DesktopSidebarRailItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var hovered by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val tileShape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .size(40.dp)
            .desktopRailGlassTile(selected = selected, hovered = hovered, shape = tileShape)
            .desktopGlassPress(tileShape, interactionSource = interactionSource, pressScale = 0.92f)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        hovered = event.type == PointerEventType.Enter || event.type == PointerEventType.Move
                        if (event.type == PointerEventType.Exit) hovered = false
                    }
                }
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = when {
                selected -> DesktopAccent
                hovered -> DesktopInk
                else -> DesktopSecondary
            },
            modifier = Modifier.size(20.dp),
        )
        if (hovered && label.isNotBlank()) {
            val density = LocalDensity.current
            val offsetX = with(density) { 48.dp.roundToPx() }
            val tooltipShape = RoundedCornerShape(12.dp)
            Popup(
                alignment = Alignment.CenterStart,
                offset = IntOffset(x = offsetX, y = 0),
                properties = PopupProperties(focusable = false),
            ) {
                Box(
                    modifier = Modifier
                        .desktopPopupMotion(pivotX = 0f, pivotY = 0.5f, slideXDp = (-6).dp, slideYDp = 0.dp)
                        .shadow(12.dp, tooltipShape)
                        .clip(tooltipShape)
                        .desktopBarGlass(tooltipShape, tintAlpha = 0.52f, borderAlpha = 0.14f)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = label,
                        color = DesktopInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
internal fun DesktopSidebarRailPlaylistsItem(
    accountPlaylists: List<ShelfItem>,
    localPlaylists: List<DesktopPlaylist>,
    hiddenSidebar: Map<String, String>,
    openedCollectionId: String?,
    onOpenAccountPlaylist: (ShelfItem) -> Unit,
    onOpenLocalPlaylist: (DesktopPlaylist) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visibleAccount = remember(accountPlaylists, hiddenSidebar) {
        accountPlaylists
            .filterNot { "account:${it.browseId}" in hiddenSidebar }
            .filterNot {
                it.browseId == "VLLM" || it.browseId == "LM" ||
                    it.title.equals("Liked Music", ignoreCase = true) ||
                    it.title.equals("Musik yang Disukai", ignoreCase = true)
            }
    }
    val visibleLocal = remember(localPlaylists, hiddenSidebar) {
        localPlaylists.filterNot { "local:${it.id}" in hiddenSidebar }
    }
    val anySelected = (visibleAccount.any { openedCollectionId == it.browseId }) ||
        (visibleLocal.any { openedCollectionId == it.id })

    var iconHovered by remember { mutableStateOf(false) }
    var flyoutHovered by remember { mutableStateOf(false) }
    var showFlyout by remember { mutableStateOf(false) }

    LaunchedEffect(iconHovered, flyoutHovered) {
        if (iconHovered || flyoutHovered) {
            showFlyout = true
        } else {
            delay(220)
            if (!iconHovered && !flyoutHovered) {
                showFlyout = false
            }
        }
    }

    val interactionSource = remember { MutableInteractionSource() }
    val tileShape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .size(40.dp)
            .desktopRailGlassTile(selected = anySelected, hovered = iconHovered || showFlyout, shape = tileShape)
            .desktopGlassPress(tileShape, interactionSource = interactionSource, pressScale = 0.92f)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        iconHovered = event.type == PointerEventType.Enter || event.type == PointerEventType.Move
                        if (event.type == PointerEventType.Exit) iconHovered = false
                    }
                }
            }
            .clickable(interactionSource = interactionSource, indication = null) { showFlyout = !showFlyout },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
            contentDescription = DesktopStrings["playlists", "Playlists"],
            tint = when {
                anySelected -> DesktopAccent
                iconHovered || showFlyout -> DesktopInk
                else -> DesktopSecondary
            },
            modifier = Modifier.size(20.dp),
        )

        if (showFlyout) {
            val density = LocalDensity.current
            val offsetX = with(density) { 48.dp.roundToPx() }
            val shape = RoundedCornerShape(16.dp)
            Popup(
                alignment = Alignment.CenterStart,
                offset = IntOffset(x = offsetX, y = 0),
                properties = PopupProperties(focusable = false),
            ) {
                Box(
                    modifier = Modifier
                        .desktopPopupMotion(pivotX = 0f, pivotY = 0.5f, slideXDp = (-8).dp, slideYDp = 0.dp)
                        .shadow(16.dp, shape)
                        .clip(shape)
                        .desktopBarGlass(shape, tintAlpha = 0.54f, borderAlpha = 0.15f)
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    flyoutHovered = event.type == PointerEventType.Enter || event.type == PointerEventType.Move
                                    if (event.type == PointerEventType.Exit) flyoutHovered = false
                                }
                            }
                        }
                        .widthIn(min = 210.dp, max = 280.dp),
                ) {
                    Column(
                        Modifier
                            .padding(vertical = 8.dp)
                            .heightIn(max = 380.dp),
                    ) {
                        Text(
                            text = DesktopStrings["playlists", "Playlists"],
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = DesktopSecondary.copy(alpha = 0.70f),
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                        )
                        HorizontalDivider(
                            color = desktopChromeDivider(),
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        if (visibleAccount.isEmpty() && visibleLocal.isEmpty()) {
                            Text(
                                text = DesktopStrings["d_playlists_empty_hint", "Your playlists will appear here"],
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopSecondary.copy(alpha = 0.65f),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = false),
                            ) {
                                items(visibleAccount, key = { "account:${it.browseId}" }) { item ->
                                    val isSelected = openedCollectionId == item.browseId
                                    DesktopSidebarFlyoutItem(
                                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                        title = item.title,
                                        selected = isSelected,
                                        onClick = {
                                            showFlyout = false
                                            iconHovered = false
                                            flyoutHovered = false
                                            onOpenAccountPlaylist(item)
                                        },
                                    )
                                }
                                items(visibleLocal, key = { "local:${it.id}" }) { item ->
                                    val isSelected = openedCollectionId == item.id
                                    DesktopSidebarFlyoutItem(
                                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                        title = item.title,
                                        selected = isSelected,
                                        onClick = {
                                            showFlyout = false
                                            iconHovered = false
                                            flyoutHovered = false
                                            onOpenLocalPlaylist(item)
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

@Composable
internal fun DesktopSidebarFlyoutItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val ink = DesktopInk
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) ink.copy(alpha = 0.12f) else Color.Transparent)
            .desktopHoverFill(corner = 8.dp, alpha = 0.10f)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) DesktopAccent else DesktopSecondary,
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) DesktopInk else DesktopInk.copy(alpha = 0.88f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontSize = 13.sp,
        )
    }
}

