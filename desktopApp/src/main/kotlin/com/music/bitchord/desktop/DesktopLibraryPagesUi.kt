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


internal val SIDEBAR_CAPTION_HEIGHT = 34.dp


internal val HERO_LOCAL_MUSIC_COLORS = listOf(Color(0xFF134E5E), Color(0xFF2B7A67), Color(0xFF71B280))
internal val HERO_DOWNLOADS_COLORS = listOf(Color(0xFF162B52), Color(0xFF1E3C72), Color(0xFF2A5298))
internal val HERO_HISTORY_COLORS = listOf(Color(0xFF2D1B4E), Color(0xFF512D73), Color(0xFFA64378))

internal val HERO_LOCAL_MUSIC_LIGHT_COLORS = listOf(Color(0xFFB5F0D4), Color(0xFF91E3C3), Color(0xFF74D6B8))
internal val HERO_DOWNLOADS_LIGHT_COLORS = listOf(Color(0xFFC8E2FF), Color(0xFFA0CAFF), Color(0xFF87B6FF))
internal val HERO_HISTORY_LIGHT_COLORS = listOf(Color(0xFFEBD2FF), Color(0xFFD9B5FF), Color(0xFFF6BCDC))

internal fun resolveHeroColors(darkColors: List<Color>, isDark: Boolean): List<Color> = when {
    isDark -> darkColors
    darkColors == HERO_LOCAL_MUSIC_COLORS -> HERO_LOCAL_MUSIC_LIGHT_COLORS
    darkColors == HERO_DOWNLOADS_COLORS -> HERO_DOWNLOADS_LIGHT_COLORS
    darkColors == HERO_HISTORY_COLORS -> HERO_HISTORY_LIGHT_COLORS
    else -> darkColors
}

internal fun resolveHeroIconInk(isDark: Boolean): Color =
    if (isDark) Color.White else Color(0xFF0A0A0C)

/**
 * Desktop frosted-mesh compact hero banner used for top-level personal libraries (Local Music,
 * Downloads, History): a translucent ambient mesh card with a compact icon badge, left-aligned
 * title + metadata summary chips, and Shuffle + Play/Pause pills on the right.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopSectionHeroHeader(
    heroKey: String,
    gradientColors: List<Color>,
    icon: ImageVector,
    title: String,
    subtitle: String,
    showActions: Boolean,
    isPlaying: Boolean,
    onShuffle: () -> Unit,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier,
    summaryChips: List<String> = emptyList(),
) {
    val isDark = DesktopIsDark
    val themedColors = resolveHeroColors(gradientColors, isDark)
    val cardShape = RoundedCornerShape(20.dp)
    val iconShape = RoundedCornerShape(16.dp)
    val palette = remember(heroKey, themedColors) { MeshPalette(themedColors) }
    val cardBorder = if (isDark) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.06f)))
    } else {
        Brush.verticalGradient(listOf(DesktopInk.copy(alpha = 0.11f), DesktopInk.copy(alpha = 0.05f)))
    }
    val iconBorder = if (isDark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.10f)
    val cardFill = if (isDark) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.085f), Color.White.copy(alpha = 0.035f)))
    } else {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.80f), Color.White.copy(alpha = 0.62f)))
    }
    val accentGlow = themedColors.last().copy(alpha = if (isDark) 0.18f else 0.12f)
    val liquidGlassHero by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val reduceBlurHero by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
    val glassHeroSurface = liquidGlassHero && DesktopPlatform.supportsLiquidGlass && !reduceBlurHero

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 12.dp)
            .clip(cardShape)
            .background(cardFill)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(accentGlow, Color.Transparent),
                        center = Offset(72.dp.toPx(), size.height * 0.5f),
                        radius = size.height * 2.4f,
                    ),
                )
            }
            .border(0.85.dp, cardBorder, cardShape),
    ) {

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            val compactLayout = maxWidth < 560.dp
            val actionsBlock: @Composable () -> Unit = {
                val shuffleInteraction = remember { MutableInteractionSource() }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            .desktopGlassPress(CircleShape, interactionSource = shuffleInteraction, pressScale = 0.96f)
                            .clip(CircleShape)
                            .then(
                                if (glassHeroSurface) {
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
                                                        Color.White.copy(alpha = 0.78f),
                                                        Color.White.copy(alpha = 0.52f),
                                                    )
                                                },
                                            ),
                                        )
                                        .border(
                                            0.85.dp,
                                            Brush.linearGradient(
                                                if (isDark) {
                                                    listOf(
                                                        Color.White.copy(alpha = 0.28f),
                                                        Color.White.copy(alpha = 0.08f),
                                                    )
                                                } else {
                                                    listOf(
                                                        DesktopInk.copy(alpha = 0.14f),
                                                        DesktopInk.copy(alpha = 0.06f),
                                                    )
                                                },
                                            ),
                                            CircleShape,
                                        )
                                } else {
                                    Modifier
                                        .background(DesktopInk.copy(alpha = if (isDark) 0.12f else 0.08f))
                                        .border(1.dp, DesktopCardEdge, CircleShape)
                                },
                            )
                            .desktopHoverFill(corner = 20.dp)
                            .clickable(interactionSource = shuffleInteraction, indication = null, onClick = onShuffle)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = BitChordIcons.Shuffle,
                                contentDescription = null,
                                tint = DesktopInk,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = DesktopStrings["shuffle", "Shuffle"],
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = DesktopInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    DesktopPlayPill(
                        label = if (isPlaying) DesktopStrings["pause", "Pause"] else DesktopStrings["play", "Play"],
                        isPlaying = isPlaying,
                        onClick = onPlayPause,
                        size = 40.dp,
                    )
                }
            }

            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .shadow(
                                elevation = 12.dp,
                                shape = iconShape,
                                ambientColor = themedColors.first().copy(alpha = if (isDark) 0.42f else 0.20f),
                                spotColor = themedColors.last().copy(alpha = if (isDark) 0.38f else 0.18f),
                            )
                            .clip(iconShape)
                            .border(1.dp, iconBorder, iconShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        CompositionLocalProvider(com.music.bitchord.ui.player.LocalPlayerLightTheme provides !isDark) {
                            MeshGradientBackground(
                                palette = palette,
                                trackKey = "$heroKey:badge",
                                blurRadius = 24.dp,
                                continuous = false,
                                animated = false,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = resolveHeroIconInk(isDark),
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = DesktopInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitle.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = DesktopSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (summaryChips.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                summaryChips.forEach { chip ->
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(DesktopInk.copy(alpha = if (isDark) 0.08f else 0.06f))
                                            .border(0.75.dp, DesktopCardEdge, CircleShape)
                                            .padding(horizontal = 10.dp, vertical = 3.dp),
                                    ) {
                                        Text(
                                            text = chip,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = DesktopSecondary,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (showActions && !compactLayout) {
                        Spacer(Modifier.width(16.dp))
                        actionsBlock()
                    }
                }
                if (showActions && compactLayout) {
                    Spacer(Modifier.height(14.dp))
                    actionsBlock()
                }
            }
        }
    }
}

internal fun formatDesktopSongCount(count: Int): String = if (count == 1) {
    DesktopStrings.format("song_count", count, fallback = "$count song")
} else {
    DesktopStrings.format("d_songs_count", count, fallback = "$count songs")
}

/**
 * Real-time frosted Liquid Glass surface for sticky scrolled headers over local lists & grids.
 * Kept inactive when [alpha] is ~0 so unpinned scrolling pays zero extra blur cost.
 */
@Composable
internal fun Modifier.desktopStickyBarGlass(
    haze: HazeState,
    alpha: Float,
    backdrop: DesktopLayerBackdrop? = null,
    shape: Shape = RoundedCornerShape(20.dp),
): Modifier {
    val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
    val liquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
    if (alpha <= 0.01f) return this
    if (reduceDynamicBlur) {
        return this.clip(shape).background(DesktopSurface.copy(alpha = 0.92f * alpha), shape)
    }
    if (liquidGlass && DesktopPlatform.supportsLiquidGlass && backdrop != null) {
        return this.clip(shape).desktopLiquidGlass(
            shape = shape,
            backdrop = backdrop,
            underlayBackdrop = LocalDesktopChromeBackdrop.current,
            tintAlpha = 0.44f * alpha,
            borderAlpha = 0.13f * alpha,
        )
    }
    val surfaceColor = DesktopSurface
    val barGlassColor = DesktopBarGlass
    val isDark = DesktopIsDark
    return this
        .clip(shape)
        .hazeEffect(state = haze) {
            blurEnabled = true
            backgroundColor = surfaceColor
            blurRadius = 30.dp
            tints = listOf(HazeTint(barGlassColor.copy(alpha = (if (isDark) 0.62f else 0.78f) * alpha)))
            noiseFactor = 0.04f
        }
        .border(0.5.dp, DesktopBarEdge.copy(alpha = alpha), shape)
}

/**
 * Fades scrolled items smoothly along the top margin while a floating sticky pill header is pinned
 * so covers do not peek above the header's top gap without obscuring ambient artwork glow behind.
 */
internal fun Modifier.desktopStickyTopMask(
    clearTop: Dp = 18.dp,
    softFade: Dp = 16.dp,
    strength: Float = 1f,
): Modifier {
    if (strength <= 0.01f) return this
    val clamped = strength.coerceIn(0f, 1f)
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val clearPx = clearTop.toPx()
            val fadeEndPx = clearPx + softFade.toPx()
            if (fadeEndPx > 1f) {
                val edgeAlpha = 1f - clamped
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = edgeAlpha),
                            (clearPx / fadeEndPx).coerceIn(0f, 1f) to Color.Black.copy(alpha = edgeAlpha),
                            1.0f to Color.Black,
                        ),
                        startY = 0f,
                        endY = fadeEndPx,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
}

@Composable
internal fun DesktopHistoryPage(
    history: List<Song>,
    isPlaying: Boolean = false,
    onTogglePlayPause: () -> Unit = {},
    onSongClick: (Song) -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onShuffleAll: (List<Song>) -> Unit,
    likedIds: Set<String> = emptySet(),
    onToggleLike: ((Song) -> Unit)? = null,
    onDownload: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    downloadedIds: Set<String>,
    downloadInProgress: Set<String>,
    contentPadding: PaddingValues,
    menu: (@Composable (Song) -> Unit)? = null,
) {
    DesktopPageScaffold(contentPadding) {
        val currentSong = LocalNowPlaying.current
        val isCurrentRow = rememberPlayingRowMatcher(history)
        val isHistoryActive = isContextSourceMatch(
            currentSong = currentSong,
            sourceId = "history:all",
            tracks = history,
            isCurrentRow = isCurrentRow,
        )
        val isHistoryPlaying = isPlaying && isHistoryActive
        val baseSubtitle = DesktopStrings["d_recently_played_on_this_computer", "Recently played on this computer"]
        val heroSubtitle = if (history.isNotEmpty()) "$baseSubtitle · ${formatDesktopSongCount(history.size)}" else baseSubtitle
        val listState = rememberLazyListState()
        val historyHaze = remember { HazeState() }
        val historyBackdrop = rememberDesktopLayerBackdrop()
        val liquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
        val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
        val glassLayerActive = liquidGlass && DesktopPlatform.supportsLiquidGlass && !reduceDynamicBlur
        val isPinned by remember {
            derivedStateOf { listState.firstVisibleItemIndex >= 1 }
        }
        val glassAlpha by animateFloatAsState(
            targetValue = if (isPinned) 1f else 0f,
            animationSpec = tween(durationMillis = 180),
            label = "history-sticky-glass",
        )

        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(historyHaze)
                    .desktopLayerBackdrop(historyBackdrop, enabled = glassLayerActive && glassAlpha > 0.01f)
                    .desktopStickyTopMask(strength = glassAlpha),
                contentPadding = pagePadding(start = DesktopPageGutter, end = DesktopPageGutter, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item(key = "history:hero") {
                    DesktopSectionHeroHeader(
                        heroKey = "local:history",
                        gradientColors = HERO_HISTORY_COLORS,
                        icon = BitChordIcons.Clock,
                        title = DesktopStrings["history", "History"],
                        subtitle = heroSubtitle,
                        showActions = history.isNotEmpty(),
                        isPlaying = isHistoryPlaying,
                        onShuffle = { onShuffleAll(history) },
                        onPlayPause = {
                            if (isHistoryActive) {
                                onTogglePlayPause()
                            } else if (history.isNotEmpty()) {
                                onPlaySongs(history, 0)
                            }
                        },
                    )
                }
                if (history.isEmpty()) {
                    item(key = "history:empty") {
                        DesktopEmptyPage(BitChordIcons.Clock, "Nothing played yet", "Songs you play will show up here.")
                    }
                } else {
                    itemsIndexed(history, key = { index, song -> "${song.videoId}:$index" }) { index, song ->
                        DesktopSongRow(
                            song = song,
                            isCurrent = isCurrentRow(song),
                            liked = song.videoId in likedIds,
                            onClick = { onPlaySongs(history, index) },
                            onToggleLike = onToggleLike,
                            onDownload = onDownload,
                            onAddToPlaylist = onAddToPlaylist,
                            downloaded = song.videoId in downloadedIds,
                            downloadInProgress = song.videoId in downloadInProgress,
                            menu = menu,
                        )
                    }
                }
            }
            DesktopVerticalScrollbar(
                state = listState,
                contentPadding = PaddingValues(bottom = 32.dp),
            )
            if (glassAlpha > 0.01f && history.isNotEmpty()) {
                val historyStickyShape = RoundedCornerShape(20.dp)
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = glassAlpha }
                            .shadow(14.dp * glassAlpha, historyStickyShape)
                            .desktopStickyBarGlass(historyHaze, glassAlpha, historyBackdrop, historyStickyShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = DesktopStrings["history", "History"],
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = DesktopInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = formatDesktopSongCount(history.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DesktopCircleButton(
                                icon = BitChordIcons.Shuffle,
                                contentDescription = DesktopStrings["shuffle", "Shuffle"],
                                onClick = { onShuffleAll(history) },
                                size = 36.dp,
                            )
                            DesktopPlayPill(
                                label = if (isHistoryPlaying) DesktopStrings["pause", "Pause"] else DesktopStrings["play", "Play"],
                                isPlaying = isHistoryPlaying,
                                onClick = {
                                    if (isHistoryActive) {
                                        onTogglePlayPause()
                                    } else {
                                        onPlaySongs(history, 0)
                                    }
                                },
                                size = 36.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun shouldKeepLocalHeaderPinnedOnTabSwitch(
    isPinned: Boolean,
    alreadyLocked: Boolean,
): Boolean = isPinned || alreadyLocked

@Composable
internal fun DesktopDownloadsPage(
    downloads: List<Song>,
    isPlaying: Boolean = false,
    onTogglePlayPause: () -> Unit = {},
    onSongClick: (Song) -> Unit,
    onPlaySongs: (List<Song>, Int, DesktopQueueSource?) -> Unit,
    onShuffleAll: (List<Song>, DesktopQueueSource?) -> Unit,
    likedIds: Set<String>,
    onToggleLike: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    contentPadding: PaddingValues,
    menu: (@Composable (Song) -> Unit)? = null,
) {
    DesktopLocalMusicPage(
        songs = downloads,
        isPlaying = isPlaying,
        onTogglePlayPause = onTogglePlayPause,
        onSongClick = onSongClick,
        onPlaySongs = onPlaySongs,
        onShuffleAll = onShuffleAll,
        likedIds = likedIds,
        onToggleLike = onToggleLike,
        onAddToPlaylist = onAddToPlaylist,
        localPlaylists = emptyList(),
        onCreatePlaylist = null,
        onOpenPlaylist = null,
        showPlaylistsAndFolders = false,
        contentPadding = contentPadding,
        menu = menu,
        title = DesktopStrings["downloads", "Downloads"],
        subtitle = DesktopStrings["d_available_offline", "Available offline"],
        heroIcon = BitChordIcons.Download,
        heroColors = HERO_DOWNLOADS_COLORS,
        emptyIcon = BitChordIcons.Download,
        emptyTitle = DesktopStrings["d_no_downloads", "No downloads"],
        emptyDescription = DesktopStrings["d_downloaded_songs_will_appear_here", "Downloaded songs will appear here."],
        persistenceKey = "downloaded",
    )
}

internal const val LOCAL_LIKED_GROUP_ID = "local:liked_songs"

