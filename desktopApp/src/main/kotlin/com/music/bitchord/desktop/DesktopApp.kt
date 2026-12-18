package com.music.bitchord.desktop

import com.music.bitchord.data.AppleCatalogue
import androidx.compose.foundation.lazy.LazyListState
import com.music.bitchord.ui.components.LocalShelfRowChrome
import com.music.bitchord.ui.components.LocalVerticalScrollChrome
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
import androidx.compose.ui.input.key.isShiftPressed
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
import com.music.bitchord.ui.components.PillSegmentedControl
import com.music.bitchord.ui.components.PillSegmentedGlassStyle
import com.music.bitchord.ui.components.SearchFieldGlassStyle
import com.music.bitchord.ui.components.SearchPlayingBars
import com.music.bitchord.ui.components.SourceQualityBadge
import com.music.bitchord.ui.components.sourceQualityBadge
import com.music.bitchord.ui.components.contextClick
import com.music.bitchord.ui.components.trackColumnWidth
import com.music.bitchord.ui.LocalUiAnimationsActive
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
import com.music.bitchord.data.model.HomeChip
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
import com.music.bitchord.data.TrackLog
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
import androidx.compose.material.icons.rounded.Dns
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.input.key.key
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
fun BitChordDesktopApp() {
    val scope = rememberCoroutineScope()
    // Filled once the audio engine exists. Local playback helpers use this single hook so every
    // transport and queue gesture reaches Listen Together without duplicating protocol logic.
    val partySyncHolder = remember { arrayOfNulls<DesktopPartySync>(1) }
    val partyState by DesktopListenTogether.state.collectAsState()
    var personalQueueStash by remember { mutableStateOf<DesktopQueue?>(null) }
    var personalPositionStash by remember { mutableStateOf(0L) }
    var personalPlayingStash by remember { mutableStateOf(false) }
    val persistence = remember { DesktopPersistence() }
    var availableUpdate by remember { mutableStateOf<DesktopUpdateChecker.UpdateInfo?>(null) }
    var dismissedReadyUpdateVersion by remember { mutableStateOf<String?>(null) }
    var welcomeDismissedThisSession by remember { mutableStateOf(false) }
    val showWelcomeMessage by DesktopAppearanceSettings.showWelcomeMessage.collectAsState()
    val autoUpdateState by DesktopAutoUpdater.state.collectAsState()
    LaunchedEffect(Unit) {
        // Yield initial frame & Home request before checking GitHub releases.
        delay(2_000L)
        val found = DesktopUpdateChecker.check()
        if (found != null) {
            if (DesktopAutoUpdater.isSelfUpdateSupported && DesktopUpdateSettings.autoDownload()) {
                DesktopAutoUpdater.startBackgroundDownload(found)
            } else {
                availableUpdate = found
            }
        }
    }
    val isOnline by DesktopNetworkMonitor.online.collectAsState()
    val checkingConnection by DesktopNetworkMonitor.checking.collectAsState()
    val offlineMode = !isOnline
    LaunchedEffect(Unit) {
        DesktopNetworkMonitor.start()
    }
    var destination by remember {
        mutableStateOf(
            if (DesktopNetworkMonitor.online.value) DesktopDestination.LISTEN_NOW else DesktopDestination.DOWNLOADS,
        )
    }
    var query by remember { mutableStateOf("") }
    var searchFilter by remember { mutableStateOf(SearchFilter.ALL) }
    var searchProviderId by remember { mutableStateOf("youtube") }
    var searchRows by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    // What has been searched before, and what YouTube thinks is being typed.
    val searchHistory by DesktopSearchHistory.recent.collectAsState()
    // Whether anything has been searched for since the field was last emptied: until then the
    // page shows recent searches rather than a result set.
    var searchCommitted by remember { mutableStateOf(false) }
    var searchScrollReset by remember { mutableStateOf(0) }
    var searchFocusRequested by remember { mutableStateOf(false) }
    var searchSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    // Playable rows for the half-typed query, shown under the text completions.
    var searchTypeahead by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    // False while the query is being set *by* the app.
    var searchTyping by remember { mutableStateOf(false) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var homeState by remember { mutableStateOf<UiState<List<HomeShelf>>>(UiState.Loading) }
    var homeChips by remember { mutableStateOf<List<HomeChip>>(emptyList()) }
    var selectedHomeChip by remember { mutableStateOf<HomeChip?>(null) }
    // The home feed is paged: `FEmusic_home` answers with a couple of shelves and a token, and
    // everything else arrives by following it.
    var homeContinuation by remember { mutableStateOf<String?>(null) }
    var homeLoadingMore by remember { mutableStateOf(false) }
    // Recently Played has its own request and its own skeleton at the head of the page, as on the
    // phone; it is only asked for with an account to have played on.
    var homeRecentsLoading by remember { mutableStateOf(false) }
    // Held out here so a page keeps its place when another is visited and it is come back to.
    val homeListState = rememberLazyListState()
    val exploreListState = rememberLazyListState()
    val moodGenreListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val libraryListState = rememberLazyListState()
    val libraryGridState = rememberLazyGridState()
    /** A Library shelf's "Show all", open as a grid in place of the page. */
    var libraryShowAll by remember { mutableStateOf<HomeShelf?>(null) }
    /** What the Spotify grid is waiting on, or why it is empty; null once its playlists are in. */
    var spotifyLibraryStatus by remember { mutableStateOf<String?>(null) }
    var spotifyImportOpen by remember { mutableStateOf(false) }
    var openedSubsonicLibrary by remember { mutableStateOf<DesktopSubsonicLibraryTarget?>(null) }
    var subsonicLibraryState by remember { mutableStateOf<UiState<OpenSubsonicServerLibrary>>(UiState.Loading) }
    var subsonicLibraryFolderId by remember { mutableStateOf<String?>(null) }
    var subsonicLibraryReloads by remember { mutableStateOf(0) }
    val subsonicLibraryCache = remember { mutableStateMapOf<String, OpenSubsonicServerLibrary>() }
    /** Where the one back button in the top bar goes: every place visited, oldest first. */
    val navHistory = remember { mutableStateListOf<DesktopNavEntry>() }
    /** Set while [goBack] puts a place back, so that move is not itself recorded as a visit. */
    val navRestoring = remember { booleanArrayOf(false) }
    /** Opens a song's menu at the pointer; set by the pages' menu host once it is in place. */
    var pageMenu by remember { mutableStateOf<(Song) -> Unit>({}) }
    val homeSeenTitles = remember { HashSet<String>() }
    var homeGeneration by remember { mutableStateOf(0) }
    var homeIdentity by remember { mutableStateOf<String?>(null) }
    var exploreState by remember { mutableStateOf<UiState<List<MoodGenreSection>>>(UiState.Loading) }
    var selectedMoodGenre by remember { mutableStateOf<MoodGenre?>(null) }
    var homeMoodsAllOpen by remember { mutableStateOf(false) }
    val moodsGridState = rememberLazyGridState()
    var mixesState by remember { mutableStateOf<UiState<List<KeyedMix>>>(UiState.Loading) }
    var mixesReloads by remember { mutableStateOf(0) }
    var mixesIdentity by remember { mutableStateOf<String?>(null) }
    val mixesListState = rememberLazyListState()
    var topPicks by remember { mutableStateOf<List<TopPick>?>(null) }
    var topPicksLoading by remember { mutableStateOf(false) }
    var topPicksSlotShown by remember { mutableStateOf<String?>(null) }
    var topPicksIdentity by remember { mutableStateOf<String?>(null) }
    var topPicksJob by remember { mutableStateOf<Job?>(null) }
    // Bumped by a retry so the loaders below re-run without the state they are keyed on having to
    // change to something and back again.
    var exploreReloads by remember { mutableStateOf(0) }
    var moodGenreReloads by remember { mutableStateOf(0) }
    var moodGenreShelves by remember { mutableStateOf<UiState<List<HomeShelf>>>(UiState.Loading) }
    var selectedSong by remember { mutableStateOf<Song?>(null) }
    // The live queue: what is playing, what played before it, what is next.
    var liveQueue by remember {
        mutableStateOf(
            DesktopQueue.restored(
                persistence.queue(),
                persistence.string("queue_index", "0").toIntOrNull() ?: 0,
            ),
        )
    }
    // The order the queue was in before shuffle rearranged it, so the toggle can be undone.
    var preShuffleOrder by remember { mutableStateOf<List<String>>(emptyList()) }
    // One party AutoPlay top-up at a time; see topUpPartyAutoplay.
    val partyAutoplayLock = remember { Mutex() }
    val queue = liveQueue.songs
    // What was played on this computer. The account's own history replaces it
    // while signed in — see [remoteHistory] — because that is what Android's
    // History screen is and what makes a phone and a desktop agree.
    var history by remember { mutableStateOf(persistence.history()) }
    var remoteHistory by remember { mutableStateOf<List<Song>>(emptyList()) }
    var likedIds by remember { mutableStateOf(persistence.likedIds()) }
    // In-flight tail of the Liked Music chain; replaced whenever the library is fetched again.
    var likedSyncJob by remember { mutableStateOf<Job?>(null) }
    var dislikedIds by remember { mutableStateOf(persistence.dislikedIds()) }
    val overlays = remember { DesktopOverlays() }
    val searchExts = remember(overlays.settingsPage, destination) {
        DesktopExtensionSource.enabledSearchExtensions()
    }
    var downloads by remember { mutableStateOf(persistence.downloads()) }
    var localSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    val downloadQueue by DesktopDownloadQueue.active.collectAsState()
    val downloadInProgress = downloadQueue.keys
    var playlists by remember { mutableStateOf(persistence.playlists()) }
    val visibleLocalPlaylists = remember(offlineMode, playlists, downloads, localSongs) {
        if (offlineMode) {
            DesktopOfflinePlaylistFilter.filterForOffline(playlists, downloads, localSongs)
        } else {
            playlists
        }
    }
    var statsRevision by remember { mutableStateOf(0L) }
    var replayPeriod by remember { mutableStateOf(DesktopReplayPeriod.ALL_TIME) }
    val replayHolder = remember { DesktopAccounts.active()?.name.orEmpty() }
    var replaySummary by remember { mutableStateOf(DesktopListeningStats.summary()) }
    var replayYearData by remember {
        mutableStateOf(
            DesktopListeningStats.year(DesktopReplayYear.yearShown() ?: java.time.LocalDate.now().year),
        )
    }
    var replayGenres by remember { mutableStateOf(persistence.boolean("replay_genres", true)) }
    var statsCountedSongs by remember { mutableStateOf<Set<String>>(emptySet()) }
    var playlistTarget by remember { mutableStateOf<Song?>(null) }
    var playlistTargets by remember { mutableStateOf<List<Song>>(emptyList()) }
    var autoDownloadLiked by remember { mutableStateOf(persistence.autoDownloadLiked()) }
    // One busy flag and one message for every playlist edit: only one of them can be in flight,
    // because each is driven by a dialog that is modal.
    var playlistBusy by remember { mutableStateOf(false) }
    var playlistError by remember { mutableStateOf<String?>(null) }
    // The album and artist pages the playing track belongs to, looked up while
    // the player is open. Whatever started a track knew its title and artwork
    // but rarely its ids — a home-feed tile carries neither — so without this
    // the credit under the title is not a link at all. Android does the same
    // thing, and for the same reason; see its `links` in MainActivity.
    var trackLinks by remember { mutableStateOf<Song?>(null) }
    // Settings is a modal over whatever page is open, the way Music puts its own preferences in a
    // sheet rather than a navigation destination.
    var autoplay by remember { mutableStateOf(persistence.boolean("autoplay", true)) }
    var dontRepeatSuggestions by remember {
        mutableStateOf(persistence.boolean(KEY_DONT_REPEAT_SUGGESTIONS, false))
    }
    /** Everything AutoPlay has played or offered this run — see [KEY_DONT_REPEAT_SUGGESTIONS]. */
    val sessionSongHistory = remember { mutableListOf<Song>() }
    var filterNonMusicAudio by remember {
        mutableStateOf(persistence.boolean(DesktopLocalMusic.KEY_FILTER_NON_MUSIC_AUDIO, false))
    }
    var localMusicRevision by remember { mutableStateOf(0) }
    // The track the queued station was built around, so a top-up is asked for once per song rather
    // than once per recomposition.
    var autoplaySeed by remember { mutableStateOf<String?>(null) }
    var autoplayJob by remember { mutableStateOf<Job?>(null) }
    var automix by remember { mutableStateOf(persistence.boolean("automix", false)) }
    // A manual skip blends into the already-prepared next track over ~15s instead of cutting.
    var automixOnSkip by remember { mutableStateOf(persistence.boolean("automix_on_skip", false)) }
    // Apple-style Automix phrase length in bars: 0 = adaptive (default), 8 or 16 = fixed.
    var automixPhraseBars by remember {
        mutableStateOf(persistence.string("automix_phrase_bars", "0").toIntOrNull()?.let { if (it == 8 || it == 16) it else 0 } ?: 0)
    }
    var automixPerformance by remember {
        mutableStateOf(
            DesktopAutomixPerformanceMode.stored(persistence.string("automix_performance", "BALANCED")),
        )
    }
    var autoMixArtTransition by remember { mutableStateOf(persistence.boolean("automix_art_transition", false)) }
    var autoMixMiniArtTransition by remember { mutableStateOf(persistence.boolean("automix_mini_art_transition", false)) }
    var showBestPart by remember { mutableStateOf(persistence.boolean("show_best_part", true)) }
    var showTotalDuration by remember { mutableStateOf(persistence.boolean("show_total_duration", false)) }
    var shuffle by remember { mutableStateOf(persistence.boolean("shuffle", false)) }
    var repeatMode by remember {
        mutableStateOf(
            runCatching { DesktopRepeatMode.valueOf(persistence.string("repeat_mode", "OFF")) }
                .getOrDefault(DesktopRepeatMode.OFF),
        )
    }
    var playbackSpeed by remember { mutableStateOf(persistence.string("playback_speed", "1.0").toFloatOrNull() ?: 1.0f) }
    var volume by remember { mutableStateOf(persistence.string("volume", "1.0").toFloatOrNull()?.coerceIn(0.0f, 1.0f) ?: 1.0f) }
    var preMuteVolume by remember { mutableStateOf(volume.takeIf { it > 0.001f } ?: 1f) }
    val mediaOptionsHolder = remember { arrayOf<MutableStateFlow<Triple<Boolean, DesktopRepeatMode, Float>>?>(null) }
    var crossfadeSeconds by remember { mutableStateOf(persistence.string("crossfade_seconds", "0").toIntOrNull()?.coerceIn(0, 12) ?: 0) }
    var downloadQuality by remember { mutableStateOf(persistence.string("download_quality", "AUTO")) }
    var downloadAutoSwitch by remember { mutableStateOf(persistence.downloadAutoSwitch()) }
    var downloadIncludeLyrics by remember { mutableStateOf(persistence.downloadIncludeLyrics()) }
    var trayIconEnabled by remember { mutableStateOf(persistence.boolean("tray_icon", true)) }
    var closeToTray by remember { mutableStateOf(persistence.boolean("close_to_tray", true)) }
    // The three the FFmpeg engine unlocked: none of them could exist while JavaFX owned the decode,
    // because none of them can be done without the samples themselves.
    var spatialAudio by remember { mutableStateOf(persistence.boolean("spatial_audio", false)) }
    var dolbyAtmos by remember { mutableStateOf(persistence.boolean("dolby_atmos", true)) }
    var skipSilence by remember { mutableStateOf(persistence.boolean("skip_silence", false)) }
    var smartVersionAlignment by remember { mutableStateOf(persistence.boolean("smart_version_alignment", true)) }
    var outputPrecision by remember { mutableStateOf(persistence.string("output_precision", "PCM_16")) }
    // The blob backdrop the mesh replaced, kept as an opt-out.
    var legacyMeshGradient by remember { mutableStateOf(persistence.boolean("legacy_mesh_gradient", false)) }
    var animatedCanvas by remember { mutableStateOf(persistence.boolean("animated_canvas", true)) }
    var animatedArtistBanner by remember { mutableStateOf(persistence.boolean("animated_artist_banner", true)) }
    var spotifyCanvasCookie by remember { mutableStateOf(DesktopSpotifyToken.cookie()) }
    // Held here rather than by the Integrations page, so leaving the page does not close the
    // sign-in window.
    var spotifySignInJob by remember { mutableStateOf<Job?>(null) }
    var spotifySignInError by remember { mutableStateOf<String?>(null) }
    var discordSignInJob by remember { mutableStateOf<Job?>(null) }
    var discordSignInError by remember { mutableStateOf<String?>(null) }
    var showNerdStats by remember { mutableStateOf(persistence.boolean("show_nerd_stats", false)) }
    var syncedLyrics by remember {
        mutableStateOf(persistence.boolean(DesktopLyricsClient.KEY_SYNCED_LYRICS, true))
    }
    var lyricsBlur by remember {
        mutableStateOf(persistence.boolean(DesktopLyricsClient.KEY_LYRICS_BLUR, true))
    }
    var prioritizeSyllables by remember {
        mutableStateOf(persistence.boolean(DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES, false))
    }
    var lyricsOrder by remember { mutableStateOf(persistence.lyricsSourceOrder()) }
    var lyricsOn by remember { mutableStateOf(persistence.lyricsEnabledSources()) }
    var fullBleedArtwork by remember { mutableStateOf(persistence.boolean("full_bleed_artwork", false)) }
    var accounts by remember { mutableStateOf(DesktopAccounts.accounts()) }
    var activeAccountId by remember { mutableStateOf(DesktopAccounts.activeAccountId()) }
    var activeProfileId by remember { mutableStateOf(DesktopAccounts.activeProfileId()) }
    var signInBusy by remember { mutableStateOf<String?>(null) }
    var signInError by remember { mutableStateOf<String?>(null) }
    var webSignInJob by remember { mutableStateOf<Job?>(null) }
    val activeAccount = accounts.firstOrNull { it.accountId == activeAccountId } ?: accounts.firstOrNull()
    // The account's own library, fetched once a session is in force.
    var libraryState by remember { mutableStateOf<UiState<LibraryPage>>(UiState.Loading) }
    // Whether YouTube is actually accepting the session, which is not the same as having an account
    // saved.
    var youtubeSignedIn by remember { mutableStateOf(false) }
    // Set by an edit that the library feed has not caught up with yet.
    var libraryStale by remember { mutableStateOf(false) }
    // Bumped when the session changes underneath, so the loader below re-runs without anything it
    // is keyed on having to change to something and back.
    var sessionRevision by remember { mutableStateOf(0) }
    // Read off the library rather than fetched again: the Playlists shelf is the same feed the
    // picker wants, minus the entries no edit can be aimed at.
    val accountPlaylists = remember(libraryState) {
        (libraryState as? UiState.Success)?.data?.shelves
            ?.firstOrNull { it.title == PLAYLISTS_SHELF }
            ?.items
            ?.let(DesktopSearchClient::userPlaylists)
            .orEmpty()
    }
    // The add-to-playlist dialog intentionally keeps only playlists owned by the account. The
    // sidebar is a library browser instead, so it shows the complete paged shelf: owned, saved,
    // and YouTube's built-in playlists such as Liked Music.
    val sidebarAccountPlaylists = remember(libraryState) {
        (libraryState as? UiState.Success)?.data?.shelves
            ?.firstOrNull { it.title == PLAYLISTS_SHELF }
            ?.items
            ?.filter { it.browseId != null }
            .orEmpty()
    }

    fun reloadLibrary() {
        libraryState = UiState.Loading
        sessionRevision++
    }

    /** Edits the Playlists shelf in place, without re-fetching it. */
    fun editPlaylistShelf(edit: (List<ShelfItem>) -> List<ShelfItem>) {
        val page = (libraryState as? UiState.Success)?.data ?: return
        val index = page.shelves.indexOfFirst { it.title == PLAYLISTS_SHELF }
        val shelves = if (index >= 0) {
            page.shelves.toMutableList().apply {
                this[index] = this[index].copy(items = edit(this[index].items))
            }
        } else {
            // A fresh account has no Playlists shelf at all, and it is exactly the account most
            // likely to be making its first one.
            val items = edit(emptyList())
            if (items.isEmpty()) return
            listOf(HomeShelf(PLAYLISTS_SHELF, items)) + page.shelves
        }
        libraryState = UiState.Success(page.copy(shelves = shelves.toList()))
    }

    val autoResyncYouTube by DesktopAccounts.autoResyncEnabled.collectAsState()
    val youtubeResyncing by DesktopAccounts.syncing.collectAsState()
    var lastAutoResyncAttemptMs by remember { mutableStateOf(0L) }

    suspend fun resyncYouTubeAccount(reason: String, manual: Boolean = false) {
        if (offlineMode) {
            if (manual) {
                DesktopPlayerHost.showMessage(DesktopStrings["d_offline_mode_banner", "Offline mode — using local and downloaded tracks"])
            }
            return
        }
        if (DesktopAccounts.active() == null) return
        val now = System.currentTimeMillis()
        if (!manual && now - lastAutoResyncAttemptMs < 60_000L) return
        lastAutoResyncAttemptMs = now
        val outcome = withContext(Dispatchers.IO) { DesktopAccounts.resync() }
        accounts = withContext(Dispatchers.IO) { DesktopAccounts.accounts() }
        activeAccountId = DesktopAccounts.activeAccountId()
        activeProfileId = DesktopAccounts.activeProfileId()
        youtubeSignedIn = DesktopYouTubeAuth.isSignedIn
        when (outcome) {
            DesktopAccounts.ResyncOutcome.SYNCED,
            DesktopAccounts.ResyncOutcome.RENEWED_FROM_BROWSER, -> {
                DesktopTrackLog.log("youtube: auto re-sync ($reason) refreshed account and library")
                libraryStale = false
                sessionRevision++
                if (manual) {
                    DesktopPlayerHost.showMessage(
                        DesktopStrings["d_youtube_resync_done", "YouTube Music account synced"],
                    )
                }
            }
            DesktopAccounts.ResyncOutcome.SIGNED_OUT -> {
                if (manual) {
                    DesktopPlayerHost.showMessage(
                        DesktopStrings["d_session_expired_sign_in_again", "Session expired. Sign in again to sync."],
                    )
                }
            }
            DesktopAccounts.ResyncOutcome.NETWORK_ERROR -> {
                if (manual) {
                    DesktopPlayerHost.showMessage(
                        DesktopStrings["d_youtube_resync_failed", "Could not sync YouTube account right now"],
                    )
                }
            }
            DesktopAccounts.ResyncOutcome.NO_ACCOUNT -> Unit
        }
    }

    // Whoever was signed in last is signed in again, before anything asks YouTube for something
    // that depends on it.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { DesktopAccounts.activate() }
        sessionRevision++
    }

    var wasOfflineForResync by remember { mutableStateOf(offlineMode) }
    LaunchedEffect(offlineMode, autoResyncYouTube, activeAccountId) {
        if (wasOfflineForResync && !offlineMode && autoResyncYouTube && activeAccountId != null) {
            resyncYouTubeAccount(reason = "network_restored")
        }
        wasOfflineForResync = offlineMode
    }

    LaunchedEffect(autoResyncYouTube, offlineMode, activeAccountId) {
        if (!autoResyncYouTube || offlineMode || activeAccountId == null) return@LaunchedEffect
        while (currentCoroutineContext().isActive) {
            delay(15 * 60_000L)
            resyncYouTubeAccount(reason = "periodic")
        }
    }

    val mainWindowVisible by DesktopWindowVisibility.visible.collectAsState()
    LaunchedEffect(mainWindowVisible, autoResyncYouTube, offlineMode, activeAccountId) {
        if (!mainWindowVisible || !autoResyncYouTube || offlineMode || activeAccountId == null) return@LaunchedEffect
        val elapsed = System.currentTimeMillis() - DesktopAccounts.lastSyncAtMs.value
        if (elapsed >= 5 * 60_000L) {
            resyncYouTubeAccount(reason = "window_focus")
        }
    }
    var audioQuality by remember { mutableStateOf(persistence.audioQuality()) }
    var sourceConfigs by remember { mutableStateOf(persistence.sourceConfigs()) }
    var sourceStatus by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val youtubeSourceEnabled = sourceConfigs.any {
        it.kind == DesktopSourceKind.YOUTUBE && it.enabled
    }
    val sleepTimerMinutes by DesktopSleepTimer.minutes.collectAsState()
    val sleepAfterTrack by DesktopSleepTimer.afterTrack.collectAsState()
    var sleepTimerTick by remember { mutableStateOf(0L) }
    LaunchedEffect(sleepTimerMinutes) {
        while (sleepTimerMinutes != null && currentCoroutineContext().isActive) {
            delay(1_000L)
            sleepTimerTick++
        }
    }
    val sleepRemainingMs = remember(sleepTimerMinutes, sleepTimerTick) {
        DesktopSleepTimer.remainingMs()
    }
    var openedCollection by remember { mutableStateOf<DesktopCollection?>(null) }
    var collectionLoadingMore by remember { mutableStateOf(false) }
    var collectionError by remember { mutableStateOf<String?>(null) }
    var collectionReloads by remember { mutableStateOf(0) }
    // The artist page is its own destination rather than a collection with a different header.
    var openedArtist by remember { mutableStateOf<DesktopArtistTarget?>(null) }
    var artistState by remember { mutableStateOf<UiState<ArtistPage>>(UiState.Loading) }
    var artistReloads by remember { mutableStateOf(0) }

    fun canonicalSong(song: Song): Song {
        val homeSong = (homeState as? UiState.Success)?.data.orEmpty()
            .asSequence()
            .flatMap { it.items.asSequence() }
            .filter { it.videoId == song.videoId }
            .map(ShelfItem::toSong)
            .firstOrNull()
        return if (homeSong != null && song.artist.isUnknownArtist()) {
            song.copy(
                artist = homeSong.artist,
                durationText = song.durationText ?: homeSong.durationText,
                thumbnailUrl = song.thumbnailUrl ?: homeSong.thumbnailUrl,
            )
        } else {
            song
        }
    }

    lateinit var startSong: (Song, Boolean) -> Unit
    lateinit var playbackEngine: DesktopPlaybackEngine

    fun saveQueue() {
        // A party queue is temporary. The phone keeps the listener's own queue aside and so does
        // desktop; never let a shared running order overwrite the queue restored after leaving or
        // after a process restart.
        if (DesktopListenTogether.state.value.inParty) return
        persistence.saveQueueAsync(liveQueue.songs, liveQueue.index)
    }

    /** Opens whatever the queue is currently pointing at. */
    val unavailableLosslessIds = remember { mutableStateListOf<String>() }
    var autoAdvancePending by remember { mutableStateOf(false) }
    var consecutiveLosslessSkips by remember { mutableStateOf(0) }

    LaunchedEffect(audioQuality, sourceConfigs) {
        unavailableLosslessIds.clear()
        DesktopStreamPreCache.cancelActive()
    }

    fun nextUpcomingSong(skipUnavailableLossless: Boolean): Song? {
        val currentId = selectedSong?.videoId ?: return null
        if (repeatMode == DesktopRepeatMode.ONE) return null
        val songs = liveQueue.songs
        if (songs.isEmpty()) return null
        val startIdx = liveQueue.index.takeIf { it in songs.indices }
            ?: songs.indexOfFirst { it.videoId == currentId }.takeIf { it >= 0 }
            ?: return null
        val repeatAll = repeatMode == DesktopRepeatMode.ALL
        val maxSteps = if (repeatAll) songs.size - 1 else (songs.lastIndex - startIdx)
        for (step in 1..maxSteps) {
            val idx = if (repeatAll) (startIdx + step) % songs.size else startIdx + step
            val candidate = songs[idx]
            if (candidate.videoId == currentId) continue
            if (skipUnavailableLossless && candidate.videoId in unavailableLosslessIds) continue
            return candidate
        }
        return null
    }

    fun playCurrent(startPlaying: Boolean = true, autoAdvance: Boolean = false) {
        val song = liveQueue.current ?: return
        autoAdvancePending = autoAdvance
        if (!autoAdvance) consecutiveLosslessSkips = 0
        selectedSong = song
        history = (listOf(song) + history.filterNot { it.videoId == song.videoId }).take(50)
        saveQueue()
        persistence.saveHistoryAsync(history)
        playbackEngine.load(song, startPlaying)
        partySyncHolder[0]?.onLocalIntent(song.videoId)
        scope.launch { DesktopScrobbling.updateNowPlaying(song) }
    }

    fun partyTrackChangeBlocked(): Boolean {
        if (!DesktopListenTogether.state.value.controlsLocked) return false
        DesktopPlayerHost.showMessage("Only the party host can change playback")
        return true
    }

    /**
     * The phone's party queue for a track picked here: that track, then what the party's members
     * queued by hand. Never the album around it, and never the last track's AutoPlay — the party
     * shares one running order, and the phone builds it exactly this way.
     */
    fun partyPlaybackQueue(tapped: Song): List<Song> {
        val party = DesktopListenTogether.state.value
        val upcoming = partyUpcomingAfter(party.queue, party.playback, party.playback.track?.videoId)
        return QueueTimeline.buildPartyPlaybackQueue(
            tapped,
            tapped.queueSource(),
            DesktopQueue.adopt(liveQueue.upcoming, upcoming.map { it.toDesktopSong() }),
        )
    }

    /** A song played on its own — from a search row, a shelf card, history. */
    fun playSong(song: Song, startPlaying: Boolean = true, source: DesktopQueueSource? = null) {
        if (partyTrackChangeBlocked()) return
        if ((song.localPath != null || song.localUri != null || source?.id?.startsWith("downloaded:") == true) &&
            DesktopDownloadManager.savedFile(song) == null
        ) {
            downloads = downloads.filterNot {
                it.videoId == song.videoId || (song.localPath != null && it.localPath == song.localPath)
            }
            persistence.saveDownloadsAsync(downloads)
            localMusicRevision++
            DesktopPlayerHost.showMessage("Downloaded file is no longer on disk")
            return
        }
        val tapped = canonicalSong(song).withSource(source)
        val songs = if (DesktopListenTogether.state.value.inParty) {
            partyPlaybackQueue(tapped)
        } else {
            // The phone's one-off queue: the song, then whatever the listener had queued by hand.
            QueueTimeline.buildOneOffQueue(liveQueue.songs, liveQueue.index, tapped, tapped.queueSource())
        }
        liveQueue = DesktopQueue(songs, index = 0)
        preShuffleOrder = emptyList()
        playCurrent(startPlaying)
    }

    /** Opens the Spotify sign-in window for an `sp_dc`, or closes the one already open. */
    fun signInToSpotify() {
        spotifySignInJob?.let {
            it.cancel()
            return
        }
        spotifySignInError = null
        spotifySignInJob = scope.launch {
            try {
                val cookie = DesktopWebSignIn.captureSpotify()
                DesktopSpotifyToken.setCookie(cookie)
                spotifyCanvasCookie = cookie
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DesktopTrackLog.log("sign-in: Spotify failed: ${failure.message}")
                spotifySignInError = failure.message ?: "Could not complete the Spotify sign-in."
            } finally {
                spotifySignInJob = null
            }
        }
    }

    /** Opens the Discord sign-in window to capture a user token, or closes the one already open. */
    fun signInToDiscord() {
        discordSignInJob?.let {
            it.cancel()
            return
        }
        discordSignInError = null
        discordSignInJob = scope.launch {
            try {
                val capturedToken = DesktopWebSignIn.captureDiscord()
                DesktopDiscordRpc.signIn(capturedToken)
                    .onFailure {
                        discordSignInError = DesktopStrings[
                            "discord_token_rejected",
                            "Discord rejected that token.",
                        ]
                    }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DesktopTrackLog.log("sign-in: Discord failed: ${failure.message}")
                discordSignInError = failure.message ?: DesktopStrings[
                    "d_discord_sign_in_failed",
                    "Could not complete the Discord sign-in.",
                ]
            } finally {
                discordSignInJob = null
            }
        }
    }

    /** Takes a captured cookie all the way to a saved account. */
    suspend fun signIn(cookie: String, label: String, sourceProfile: String? = null) {
        signInError = null
        signInBusy = label
        try {
            val scope = withContext(Dispatchers.IO) { DesktopYouTubeSession.adoptSessionScope(cookie) }
            if (scope == null) {
                signInError = "$label is not signed in to YouTube Music."
                return
            }
            DesktopYouTubeAuth.adopt(scope)
            // Asked with the session in force, so they describe the account that was just captured
            // rather than nobody in particular.
            val details = DesktopSearchClient.accountMenu().getOrNull()?.let(DesktopAccountParser::account)
            val channels = DesktopSearchClient.accountsList().getOrNull()
                ?.let(DesktopAccountParser::channels)
                .orEmpty()
            // Off the UI thread: saving reaches the platform keyring over D-Bus, and a blocking
            // call to another process is not something to do on the thread that is drawing.
            withContext(Dispatchers.IO) { DesktopAccounts.save(cookie, scope, details, channels, sourceProfile) }
            accounts = withContext(Dispatchers.IO) { DesktopAccounts.accounts() }
            activeAccountId = DesktopAccounts.activeAccountId()
            activeProfileId = DesktopAccounts.activeProfileId()
            overlays.signIn = false
            overlays.accounts = false
        } finally {
            signInBusy = null
        }
    }

    fun playSongs(songs: List<Song>, startIndex: Int = 0, source: DesktopQueueSource? = null) {
        // A Spotify playlist's rows still being matched to YouTube Music, or with no match, have
        // nothing to play: they stay out of the queue, and the pick moves to the next playable row.
        val isDownloadedContext = source?.id?.startsWith("downloaded:") == true
        val cleanedSongs = if (isDownloadedContext) {
            val missing = songs.filter { DesktopDownloadManager.savedFile(it) == null }
            if (missing.isNotEmpty()) {
                val missingIds = missing.mapTo(mutableSetOf()) { it.videoId }
                val missingPaths = missing.mapNotNullTo(mutableSetOf()) { it.localPath }
                downloads = downloads.filterNot {
                    it.videoId in missingIds || (it.localPath != null && it.localPath in missingPaths)
                }
                persistence.saveDownloadsAsync(downloads)
                localMusicRevision++
            }
            val present = songs.filter { DesktopDownloadManager.savedFile(it) != null }
            if (present.isEmpty()) {
                DesktopPlayerHost.showMessage("Downloaded files are no longer on disk")
                return
            }
            present
        } else {
            songs
        }
        val resolved = cleanedSongs.withIndex().filterNot { it.value.isUnresolvedSpotify }
        if (resolved.isEmpty()) return
        if (partyTrackChangeBlocked()) return
        val playable = resolved.map { canonicalSong(it.value).withSource(source) }
        // Past the end still means the last row, as the clamp here always did.
        val at = resolved.indexOfFirst { it.index >= startIndex }.takeIf { it >= 0 } ?: resolved.lastIndex
        if (DesktopListenTogether.state.value.inParty) {
            liveQueue = DesktopQueue(partyPlaybackQueue(playable[at]), index = 0)
            preShuffleOrder = emptyList()
            playCurrent()
            return
        }
        // The phone's context queue: the album up to the pick, the pick, what the listener had
        // queued by hand, then the rest of the album.
        val built = QueueTimeline.buildContextQueue(
            currentTimeline = liveQueue.songs,
            currentIndex = liveQueue.index,
            newContextSongs = playable,
            selectedIndex = at,
            contextSource = playable[at].queueSource(),
        )
        liveQueue = if (shuffle) {
            DesktopQueue.shuffledStartingAt(built.timeline, built.startIndex)
        } else {
            // Keep the complete queue so Previous can navigate to the tracks before the selected one.
            DesktopQueue.startingAt(built.timeline, built.startIndex)
        }
        preShuffleOrder = if (shuffle) built.timeline.map(DesktopQueue::orderKey) else emptyList()
        playCurrent()
    }

    /** Moves within the queue, dropping whatever a forward jump passed over. */
    fun playQueueIndex(target: Int) {
        if (target !in liveQueue.songs.indices) return
        if (partyTrackChangeBlocked()) return
        liveQueue = liveQueue.jumpTo(target)
        playCurrent()
    }

    fun cycleSleepTimer() {
        when {
            sleepAfterTrack -> DesktopSleepTimer.cancel()
            sleepTimerMinutes == null -> DesktopSleepTimer.start(DesktopSleepTimer.presets.first())
            sleepTimerMinutes == DesktopSleepTimer.presets.last() -> DesktopSleepTimer.startAfterTrack()
            else -> {
                val current = DesktopSleepTimer.presets.indexOf(sleepTimerMinutes)
                DesktopSleepTimer.start(DesktopSleepTimer.presets.getOrElse(current + 1) { DesktopSleepTimer.presets.last() })
            }
        }
    }
    startSong = ::playSong

    fun downloadSong(song: Song) {
        // A second tap on something already queued or running calls it off.
        if (song.videoId in downloadInProgress) {
            DesktopDownloadQueue.cancel(song.videoId)
            return
        }
        if (song.videoId in downloads.map(Song::videoId) || song.localPath != null) return
        overlays.downloadPickerSong = song
    }

    /** Deletes the file a download saved and forgets the record. */
    fun removeDownload(song: Song) {
        val matchingRecords = downloads.filter {
            it.videoId == song.videoId ||
                (song.localPath != null && it.localPath == song.localPath)
        }
        val deleteTargets = (matchingRecords + song).distinctBy {
            it.localPath ?: it.localUri ?: it.videoId
        }
        val removedIds = matchingRecords.mapTo(mutableSetOf()) { it.videoId } + song.videoId
        downloads = downloads.filterNot {
            it.videoId in removedIds ||
                (song.localPath != null && it.localPath == song.localPath)
        }
        persistence.saveDownloadsAsync(downloads)
        scope.launch {
            withContext(Dispatchers.IO) {
                deleteTargets.forEach { DesktopDownloadManager.delete(it) }
            }
            localMusicRevision++
        }
    }

    /** Everything on a page, in the order it is listed. */
    fun downloadAll(songs: List<Song>) {
        val have = downloads.map(Song::videoId).toSet()
        val eligible = songs.filterNot {
            it.videoId in have || it.localPath != null || it.isUnresolvedSpotify
        }
        if (eligible.isEmpty()) return
        if (downloadAutoSwitch) {
            DesktopDownloadQueue.enqueueAll(eligible)
        } else {
            overlays.downloadAllTargets = eligible
        }
    }

    /** Applies a rating locally and carries it to the account. */
    fun rate(song: Song, status: LikeStatus) {
        val wasLiked = song.videoId in likedIds
        likedIds = if (status == LikeStatus.LIKE) likedIds + song.videoId else likedIds - song.videoId
        dislikedIds = if (status == LikeStatus.DISLIKE) {
            dislikedIds + song.videoId
        } else {
            dislikedIds - song.videoId
        }
        persistence.saveLikedIdsAsync(likedIds)
        persistence.saveDislikedIdsAsync(dislikedIds)
        DesktopMiniPlayer.updatePlaybackOptions(likedIds = likedIds)
        if (DesktopSearchClient.isVideoId(song.videoId)) {
            scope.launch {
                DesktopSearchClient.rate(song.videoId, status)
                    .onFailure { DesktopTrackLog.log("youtube: rating ${song.videoId} failed: ${it.message}") }
            }
        }
        if (status == LikeStatus.LIKE && !wasLiked && autoDownloadLiked && song.localPath == null) {
            downloadSong(song)
        }
    }

    fun toggleLike(song: Song) =
        rate(song, if (song.videoId in likedIds) LikeStatus.INDIFFERENT else LikeStatus.LIKE)

    fun toggleDislike(song: Song) =
        rate(song, if (song.videoId in dislikedIds) LikeStatus.INDIFFERENT else LikeStatus.DISLIKE)

    /** The origin the live queue is carrying, for anything appended to it. */
    fun currentQueueSource(): DesktopQueueSource? = liveQueue.current?.playbackSource?.let {
        DesktopQueueSource(
            it,
            liveQueue.current?.playbackSourceType ?: PlaybackSourceType.QUEUE,
            liveQueue.current?.playbackSourceId,
        )
    }

    /**
     * Queues a track by hand, into the listener's own section — "Play next" at its head, "Add to
     * queue" at its end, above the album and AutoPlay either way. In a party, held to the same
     * twenty-five upcoming songs the phone and the server allow.
     */
    fun enqueue(song: Song, next: Boolean) {
        val party = DesktopListenTogether.state.value
        if (party.controlsLocked) return
        if (party.inParty && liveQueue.upcoming.size >= DesktopPartySync.MAX_PARTY_UPCOMING_QUEUE) {
            DesktopPlayerHost.showMessage(
                "Queue is full (maximum ${DesktopPartySync.MAX_PARTY_UPCOMING_QUEUE} songs in party)",
            )
            return
        }
        val queued = canonicalSong(song).copy(radioName = liveQueue.current?.radioName)
            .withSource(currentQueueSource())
        liveQueue = liveQueue.enqueue(queued, playNext = next)
        saveQueue()
        partySyncHolder[0]?.onLocalIntent()
    }

    /** Slots a track in right after the one playing. */
    fun playNext(song: Song) = enqueue(song, next = true)

    /** Puts a track at the end of what the listener queued — not the end of the queue. */
    fun addToQueue(song: Song) = enqueue(song, next = false)

    /** Starts the station YouTube Music builds around one track. */
    fun startRadio(song: Song) {
        if (partyTrackChangeBlocked()) return
        val seed = canonicalSong(song).copy(
            radioName = song.title,
            playbackSource = song.title,
            playbackSourceType = PlaybackSourceType.SHARED_LINK,
            playbackSourceId = song.videoId,
        )
        scope.launch {
            // AutoPlay's section behind the seed, as the phone queues a station — which is also
            // what lets a party share it: a context tail is never published.
            val related = DesktopAutoplay.tracksFor(listOf(seed), seed, INITIAL_RADIO_TRACKS)
                .getOrNull()
                .orEmpty()
            if (related.isEmpty()) {
                DesktopTrackLog.log("radio: nothing to build a station on for '${song.title}'")
                DesktopPlayerHost.showMessage(DesktopStrings["couldnt_load_tracks", "Could not load these tracks"])
                return@launch
            }
            if (partyTrackChangeBlocked()) return@launch
            if (liveQueue.current?.videoId == seed.videoId) {
                val updatedCurrent = liveQueue.current!!.copy(radioName = song.title)
                liveQueue = DesktopQueue(listOf(updatedCurrent) + related, index = 0)
                saveQueue()
                partySyncHolder[0]?.onLocalIntent()
            } else {
                val station = listOf(seed.asQueueEntry(QueueTier.CONTEXT)) + related
                liveQueue = if (shuffle) DesktopQueue.shuffledStartingAt(station, 0) else DesktopQueue(station, 0)
                preShuffleOrder = if (shuffle) station.map(DesktopQueue::orderKey) else emptyList()
                playCurrent()
            }
            DesktopPlayerHost.showMessage(
                DesktopStrings.format("radio_started", song.title, fallback = "%1\$s radio started"),
            )
            DesktopTrackLog.log("radio: started a station on '${song.title}' with ${related.size} tracks")
        }
    }

    /**
     * Opens an album or playlist in place of whatever page was open. The page it replaces is kept
     * in the history, not underneath: an artist page left standing under an album would be drawn
     * over it, which is how an album opened from an artist once went nowhere.
     */
    fun showCollection(collection: DesktopCollection) {
        openedArtist = null
        openedSubsonicLibrary = null
        homeMoodsAllOpen = false
        overlays.replay = false
        overlays.settingsPage = null
        collectionError = null
        openedCollection = collection
    }

    /**
     * Opens an album or playlist by id straight away, with a loader where the tracks go, the way an
     * artist's page opens — rather than leaving the click with nothing to show until YouTube answers.
     * [fallback] is what the card that was clicked already knew.
     */
    fun openCollection(browseId: String, fallback: BrowseItem? = null) {
        val current = openedCollection
        if (current?.browseId == browseId && !current.loading) {
            showCollection(current)
            return
        }
        showCollection(
            DesktopCollection(
                browseId = browseId,
                title = fallback?.title.orEmpty(),
                subtitle = fallback?.subtitle.orEmpty(),
                thumbnailUrl = fallback?.thumbnailUrl,
                type = fallback?.type?.takeIf { it != BrowseType.OTHER } ?: browseTypeOf(browseId),
                songs = emptyList(),
                loading = true,
            ),
        )
        collectionReloads++
    }

    // Keyed on the id, so a second page opened before the first answered cancels the first rather
    // than racing it; and a loading page restored by Back fetches again.
    LaunchedEffect(openedCollection?.browseId, openedCollection?.loading, collectionReloads) {
        val pending = openedCollection
            ?.takeIf { it.loading && !it.browseId.startsWith(SPOTIFY_PAGE_PREFIX) }
            ?: return@LaunchedEffect
        collectionError = null
        val extRef = DesktopExtensionSource.parseBrowseId(pending.browseId)
        if (extRef != null) {
            DesktopExtensionSource.installedExtension(extRef.extId)?.let {
                DesktopExtensionSource.verifyIfSessionMissing(it)
            }
            DesktopExtensionSource.loadCollection(extRef).fold(
                onSuccess = { loaded ->
                    if (openedCollection?.browseId == pending.browseId) openedCollection = loaded
                },
                onFailure = {
                    collectionError = it.message ?: "Could not open ${pending.title.ifBlank { "this page" }}"
                },
            )
            return@LaunchedEffect
        }
        val subsonicRef = DesktopOpenSubsonic.parseBrowseId(pending.browseId)
        if (subsonicRef != null) {
            DesktopOpenSubsonic.loadCollection(subsonicRef).fold(
                onSuccess = { loaded ->
                    if (openedCollection?.browseId == pending.browseId) openedCollection = loaded
                },
                onFailure = {
                    collectionError = DesktopAddonClient.redactUrlsInText(
                        it.message ?: "Could not open ${pending.title.ifBlank { "this page" }}",
                    )
                },
            )
            return@LaunchedEffect
        }
        DesktopSearchClient.browse(
            browseId = pending.browseId,
            fallback = BrowseItem(
                browseId = pending.browseId,
                title = pending.title,
                subtitle = pending.subtitle,
                thumbnailUrl = pending.thumbnailUrl,
                type = pending.type,
            ),
        ).fold(
            onSuccess = { loaded ->
                if (openedCollection?.browseId == pending.browseId) openedCollection = loaded
            },
            onFailure = {
                if (pending.browseId == "VLLM") {
                    val allKnown = (downloads + history + localSongs).distinctBy { it.videoId }
                    val liked = allKnown.filter { it.videoId in likedIds }
                    if (liked.isNotEmpty()) {
                        openedCollection = pending.copy(
                            songs = liked,
                            loading = false,
                            subtitle = "${liked.size} songs",
                        )
                        return@fold
                    }
                }
                collectionError = it.message ?: "Could not open ${pending.title.ifBlank { "this page" }}"
            },
        )
    }

    // A Spotify playlist: its tracks, then each one's YouTube Music match. Keyed like the browse
    // above, so opening another page cancels it, and Back to a page left half matched (or Retry
    // on one that failed) reads it again.
    LaunchedEffect(openedCollection?.browseId, collectionReloads) {
        val page = openedCollection?.takeIf { it.browseId.startsWith(SPOTIFY_PAGE_PREFIX) }
            ?: return@LaunchedEffect
        if (!page.loading && page.songs.none { it.isMatchPending }) return@LaunchedEffect
        collectionError = null
        fun update(change: (DesktopCollection) -> DesktopCollection) {
            openedCollection?.takeIf { it.browseId == page.browseId }?.let { openedCollection = change(it) }
        }
        runCatching { loadSpotifyPlaylist(page.browseId.removePrefix(SPOTIFY_PAGE_PREFIX), ::update) }
            .onFailure { failure ->
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                DesktopTrackLog.log("spotify: playlist ${page.title} failed: ${failure.message}")
                collectionError = failure.message ?: "Could not open ${page.title}"
                // The error page stands in for the list only while there is no list.
                update { if (it.songs.isEmpty()) it.copy(loading = true) else it }
            }
    }

    fun openAlbum(browseId: String) = openCollection(browseId)

    fun openAlbumByName(name: String) {
        scope.launch {
            val match = DesktopSearchClient.search(name, SearchFilter.ALBUMS)
                .getOrDefault(emptyList())
                .filterIsInstance<SearchResult.Browse>()
                .map { it.item }
                .firstOrNull { it.browseId.isNotBlank() }
                ?: return@launch
            openAlbum(match.browseId)
        }
    }

    /** Opens Liked Music playlist (VLLM), or the local liked collection when offline/not signed in. */
    fun openLikedMusic() {
        if (youtubeSignedIn) {
            openCollection(
                browseId = "VLLM",
                fallback = BrowseItem(
                    browseId = "VLLM",
                    title = DesktopStrings["auto_liked", "Liked songs"],
                    subtitle = DesktopStrings["auto_playlist", "Auto playlist"],
                    thumbnailUrl = null,
                    type = BrowseType.PLAYLIST,
                ),
            )
        } else {
            val allKnown = (downloads + history + localSongs).distinctBy { it.videoId }
            val liked = allKnown.filter { it.videoId in likedIds }
            showCollection(
                DesktopCollection(
                    browseId = "VLLM",
                    title = DesktopStrings["auto_liked", "Liked songs"],
                    subtitle = "${liked.size} songs",
                    thumbnailUrl = null,
                    type = BrowseType.PLAYLIST,
                    songs = liked,
                ),
            )
        }
    }

    /** Copies the track's BitChord share link. */
    fun shareSong(song: Song) {
        DesktopExternalLinks.copy(DesktopShareLinks.songUrl(song))
        DesktopTrackLog.log("copied a share link to '${song.title}'")
        DesktopPlayerHost.messages.value = DesktopStrings["link_copied", "Link copied to clipboard"]
    }

    /** Copies the collection's BitChord share link (public YouTube playlists/albums/artists). */
    fun shareCollection(collection: DesktopCollection) {
        if (playlists.any { it.id == collection.browseId }) return
        val url = DesktopShareLinks.collectionUrl(collection) ?: return
        DesktopExternalLinks.copy(url)
        DesktopTrackLog.log("copied a share link to '${collection.title}'")
        DesktopPlayerHost.messages.value = DesktopStrings["link_copied", "Link copied to clipboard"]
    }

    /** Keeps a station queued ahead of whatever is playing. */

    /**
     * How many AutoPlay tracks the party already has waiting after [videoId], or null outside a
     * party or while its queue does not hold that track yet.
     */
    fun partyAutoplayWaiting(party: DesktopListenTogether.State, videoId: String): Int? {
        if (!party.inParty) return null
        if (partyQueueIndexOf(party.queue, party.playback, videoId) < 0) return null
        return partyUpcomingAfter(party.queue, party.playback, videoId).count { it.fromAutoplay }
    }

    /**
     * Sends [suggestions] to the party and waits for them to come back; the phone's
     * `topUpPartyAutoplay`.
     *
     * Serialised, and the send-and-wait not cancellable, because a track change cancels the load in
     * flight and starts another: the second used to read the party before the first batch had
     * echoed, find nothing waiting, and send the same station again — every suggestion twice, on
     * every device. Holding the lock until the echo means the next top-up reads a queue that
     * already has these in it, and filters against it.
     */
    suspend fun topUpPartyAutoplay(currentId: String, suggestions: List<Song>): Boolean =
        partyAutoplayLock.withLock {
            withContext(NonCancellable) {
                val party = DesktopListenTogether.state.value
                val waiting = partyUpcomingAfter(party.queue, party.playback, currentId)
                val waitingIds = waiting.mapTo(HashSet()) { it.videoId }
                val room = MAX_QUEUED_AUTOPLAY - waiting.count { it.fromAutoplay }
                val fresh = suggestions.filterNot { it.videoId in waitingIds }.take(room.coerceAtLeast(0))
                if (fresh.isEmpty()) return@withContext true
                DesktopListenTogether.queueAdd(fresh.map { it.toPartyTrack(0L) })
                val added = fresh.first().videoId
                withTimeoutOrNull(PARTY_AUTOPLAY_ECHO_TIMEOUT_MS) {
                    DesktopListenTogether.state.first { state -> state.queue.items.any { it.videoId == added } }
                } != null
            }
        }

    fun loadAutoplaySongs(playFirst: Boolean = false) {
        val current = selectedSong ?: return
        val party = DesktopListenTogether.state.value
        if (!DesktopAutoplay.enabled(party, autoplay) ||
            repeatMode == DesktopRepeatMode.ALL ||
            (party.inParty && DesktopAutoplay.supplierId(party) != party.you?.memberId)
        ) return

        if (dontRepeatSuggestions) sessionSongHistory += current

        // In a party the server's queue is the one being topped up, and this computer's copy of it
        // lags by however long reconcile is held off. Counted from the copy, a batch that had
        // already landed read as missing and the same station went out again.
        val queued = partyAutoplayWaiting(party, current.videoId)
            ?: liveQueue.songs.drop(liveQueue.index + 1).count { it.fromAutoplay }
        val needed = MAX_QUEUED_AUTOPLAY - queued
        if (needed <= 0 && !playFirst) return
        // One request per seed.
        if (!playFirst && autoplaySeed == current.videoId) return
        autoplaySeed = current.videoId

        autoplayJob?.cancel()
        autoplayJob = scope.launch {
            var remaining = needed.coerceAtLeast(1)
            var emptyRefreshesRemaining = 1
            while (isActive) {
                DesktopTrackLog.log("autoplay: building a station from '${current.title}'")
                val at = liveQueue.songs.size
                // What the queue holds — the party's too — plus everything this session has
                // already offered.
                val partyQueue = DesktopListenTogether.state.value
                    .takeIf { it.inParty }?.queue?.items.orEmpty().map { it.toDesktopSong() }
                val suggestions = DesktopAutoplay.tracksFor(
                    existing = if (dontRepeatSuggestions) {
                        liveQueue.songs + partyQueue + sessionSongHistory
                    } else {
                        liveQueue.songs + partyQueue
                    },
                    seedSong = current,
                    limit = remaining,
                ).getOrElse { failure ->
                    DesktopTrackLog.log("autoplay: could not build a station: ${failure.message}")
                    emptyList()
                }
                // The listener may have moved on while the station was being fetched; appending
                // then would attach it to the wrong seed.
                val latestParty = DesktopListenTogether.state.value
                if (selectedSong?.videoId != current.videoId ||
                    !DesktopAutoplay.enabled(latestParty, autoplay) ||
                    (latestParty.inParty && DesktopAutoplay.supplierId(latestParty) != latestParty.you?.memberId)
                ) return@launch
                if (suggestions.isEmpty()) {
                    DesktopTrackLog.log("autoplay: no station came back for '${current.title}'")
                    // Match the phone's bounded recovery: retry once after a short delay, but only
                    // while the current track genuinely has no tail to play next.
                    if (liveQueue.index < 0 || liveQueue.index != liveQueue.songs.lastIndex) return@launch
                    if (emptyRefreshesRemaining-- <= 0) return@launch
                    delay(AUTOPLAY_EMPTY_REFRESH_DELAY_MS)
                    remaining = MAX_QUEUED_AUTOPLAY
                    continue
                }
                // The station carries on from what was playing, so it keeps that queue's origin —
                // Android holds the source on every queue item, not just the ones picked by hand.
                val inherited = current.playbackSource?.let {
                    DesktopQueueSource(it, current.playbackSourceType ?: PlaybackSourceType.QUEUE, current.playbackSourceId)
                }
                val queuedSuggestions = suggestions.map { it.withSource(inherited) }
                if (latestParty.inParty) {
                    // Match the phone: the server owns the party queue. Do not mutate this one
                    // device first; queueAdd is echoed back and all members apply it atomically.
                    val landed = topUpPartyAutoplay(current.videoId, queuedSuggestions)
                    if (!landed) {
                        autoplaySeed = null
                        DesktopTrackLog.log("autoplay: party refused the queue top-up; retry is armed")
                        return@launch
                    }
                    if (playFirst) DesktopListenTogether.next()
                } else {
                    liveQueue = liveQueue.append(queuedSuggestions)
                    saveQueue()
                    // The mix continues from where it was added rather than starting a queue of
                    // its own.
                    if (playFirst) playQueueIndex(at)
                }
                if (dontRepeatSuggestions) sessionSongHistory += suggestions
                DesktopTrackLog.log(
                    "autoplay: queued ${suggestions.size} after '${current.title}'",
                )
                return@launch
            }
        }
    }

    /**
     * Turning AutoPlay on or off, and what that does to the queue.
     *
     * Android runs one path for this — `toggleAutoplayFromNotification` — whether the switch was
     * thrown in the player or anywhere else, and it does more than set a flag. Off drops the
     * suggestions it had already queued, because switching it off is the listener saying they do
     * not want them. On clears the seed first, so the station is fetched again for the track
     * already playing rather than being refused as one this seed has been loaded for.
     */
    fun setAutoplay(enabled: Boolean) {
        if (DesktopListenTogether.state.value.controlsLocked) return
        autoplay = enabled
        persistence.saveBoolean("autoplay", enabled)
        autoplayJob?.cancel()
        autoplayJob = null
        autoplaySeed = null
        if (DesktopListenTogether.state.value.inParty) {
            // As on the phone, the server owns the effective setting and queue while connected.
            // Keep the personal preference for after leaving, but do not trim or top up this one
            // device ahead of the server's state broadcast.
            DesktopListenTogether.setAutoplay(enabled)
            return
        }
        if (enabled) {
            loadAutoplaySongs()
        } else {
            val trimmed = liveQueue.withoutAutoplay()
            if (trimmed !== liveQueue) {
                liveQueue = trimmed
                saveQueue()
            }
        }
    }

    fun advanceNext(autoAdvance: Boolean) {
        if (DesktopListenTogether.state.value.controlsLocked) return
        val skipUnavailable = autoAdvance && audioQuality == DesktopAudioQuality.LOSSLESS
        // Automix on skip: when enabled and the next deck is already prepared, blend into it over a
        // short crossfade instead of cutting. The blend's own hand-off advances the queue, so a
        // successful mix returns here without touching liveQueue; anything else falls through to the
        // ordinary skip below.
        if (automixOnSkip && repeatMode != DesktopRepeatMode.ONE) {
            val upcoming = nextUpcomingSong(skipUnavailableLossless = audioQuality == DesktopAudioQuality.LOSSLESS)
            if (upcoming != null && playbackEngine.beginSkipMix(upcoming.videoId, SKIP_MIX_ON_SKIP_SECONDS)) {
                return
            }
        }
        if (skipUnavailable && liveQueue.songs.isNotEmpty()) {
            val repeatAll = repeatMode == DesktopRepeatMode.ALL
            val songs = liveQueue.songs
            val startIdx = liveQueue.index.coerceIn(songs.indices)
            val maxSteps = if (repeatAll) songs.size - 1 else (songs.lastIndex - startIdx)
            for (step in 1..maxSteps) {
                val idx = if (repeatAll) (startIdx + step) % songs.size else startIdx + step
                if (songs[idx].videoId !in unavailableLosslessIds) {
                    liveQueue = liveQueue.copy(index = idx)
                    playCurrent(autoAdvance = true)
                    return
                }
            }
            if (DesktopAutoplay.enabled(DesktopListenTogether.state.value, autoplay)) {
                loadAutoplaySongs(playFirst = true)
            }
            return
        }
        when {
            liveQueue.hasNext -> {
                liveQueue = liveQueue.next()
                playCurrent(autoAdvance = autoAdvance)
            }
            repeatMode == DesktopRepeatMode.ALL && liveQueue.songs.isNotEmpty() -> {
                liveQueue = liveQueue.copy(index = 0)
                playCurrent(autoAdvance = autoAdvance)
            }
            DesktopAutoplay.enabled(DesktopListenTogether.state.value, autoplay) ->
                loadAutoplaySongs(playFirst = true)
        }
    }

    fun playNext() = advanceNext(autoAdvance = false)

    fun playPrevious() {
        if (DesktopListenTogether.state.value.controlsLocked) return
        val positionMs = playbackEngine.state.value.positionMs

        // After 10 seconds, Previous restarts the current song.
        if (positionMs > BACK_RESTARTS_AFTER_MS) {
            playbackEngine.seekTo(0L)
            partySyncHolder[0]?.onLocalIntent()
            return
        }

        // Within 10 seconds, Previous goes to the previous song in queue.
        if (!liveQueue.hasPrevious) return
        liveQueue = liveQueue.previous()
        playCurrent()
    }

    /**
     * Shuffle rearranges the queue rather than switching playback to a hidden random order, so what
     * the queue shows stays what plays.
     */
    fun setShuffle(enabled: Boolean) {
        if (DesktopListenTogether.state.value.controlsLocked) return
        shuffle = enabled
        persistence.saveBoolean("shuffle", enabled)
        liveQueue = if (enabled) {
            preShuffleOrder = liveQueue.orderKeys()
            liveQueue.shuffledAhead()
        } else {
            liveQueue.inOrderOf(preShuffleOrder).also { preShuffleOrder = emptyList() }
        }
        saveQueue()
        partySyncHolder[0]?.onLocalIntent()
        DesktopMiniPlayer.updatePlaybackOptions(shuffle = enabled)
        mediaOptionsHolder[0]?.value = Triple(enabled, repeatMode, playbackSpeed)
    }

    fun closePlaylistDialogs() {
        overlays.playlistDialog = false
        overlays.localPlaylistDialog = false
        playlistTarget = null
        playlistTargets = emptyList()
        overlays.rename = false
        overlays.delete = false
        overlays.reorder = false
        playlistError = null
        playlistBusy = false
    }

    /** Creates a playlist — on the account when there is one, otherwise here. */
    fun createPlaylist(title: String, privacy: PlaylistPrivacy) {
        val name = title.trim()
        if (name.isBlank()) return
        val seeds = if (playlistTargets.isNotEmpty()) playlistTargets else listOfNotNull(playlistTarget)
        // A track from another source (or a playlist opened from Local Music) cannot go in an
        // account playlist, so the playlist made to hold it is kept here.
        if (overlays.localPlaylistDialog || !DesktopYouTubeAuth.isSignedIn || seeds.any { !DesktopSearchClient.isVideoId(it.videoId) }) {
            val cleanSeeds = seeds.map(Song::withoutPlaybackOrigin).distinctBy(Song::videoId)
            playlists = playlists + DesktopPlaylist(title = name, songs = cleanSeeds)
            persistence.savePlaylistsAsync(playlists)
            closePlaylistDialogs()
            return
        }
        playlistBusy = true
        playlistError = null
        val seed = seeds.firstOrNull()
        scope.launch {
            DesktopSearchClient.createPlaylist(name, privacy, seeds.map(Song::videoId))
                .onSuccess { playlistId ->
                    closePlaylistDialogs()
                    editPlaylistShelf { items ->
                        val card = ShelfItem(
                            title = name,
                            // Only what this request itself establishes: an unseeded playlist gets
                            // a card of just its name rather than a guess at what the feed will
                            // call it.
                            subtitle = if (seeds.size == 1) "1 song" else if (seeds.size > 1) "${seeds.size} songs" else "",
                            thumbnailUrl = seed?.thumbnailUrl,
                            videoId = null,
                            browseId = "VL$playlistId",
                        )
                        // Leads the shelf because it is the newest, which is the order the feed
                        // itself comes in.
                        listOf(card) + items.filterNot { it.browseId == card.browseId }
                    }
                    libraryStale = true
                }
                .onFailure {
                    playlistBusy = false
                    playlistError = it.message ?: "Could not create the playlist"
                }
        }
    }

    fun openPlaylist(playlist: DesktopPlaylist) {
        val effective = if (offlineMode) {
            visibleLocalPlaylists.firstOrNull { it.id == playlist.id } ?: return
        } else {
            playlist
        }
        showCollection(
            DesktopCollection(
                browseId = effective.id,
                title = effective.title,
                subtitle = "Playlist • ${effective.songs.size} songs",
                thumbnailUrl = effective.songs.firstOrNull()?.thumbnailUrl,
                type = BrowseType.PLAYLIST,
                songs = effective.songs,
                owned = true,
            ),
        )
    }

    /**
     * Keeps an imported Spotify playlist where the phone does: on the account when signed in,
     * otherwise on this computer, which is also the fallback if the account refuses it. Returns a
     * note only for that fallback.
     */
    suspend fun importSpotifyPlaylist(title: String, songs: List<Song>): String? {
        val signedIn = DesktopYouTubeAuth.isSignedIn
        if (signedIn) {
            val created = DesktopSearchClient.createPlaylist(title, PlaylistPrivacy.PRIVATE, songs.map(Song::videoId))
            created.getOrNull()?.let { playlistId ->
                editPlaylistShelf { items ->
                    val card = ShelfItem(
                        title = title,
                        subtitle = "${songs.size} songs",
                        thumbnailUrl = songs.firstOrNull()?.thumbnailUrl,
                        videoId = null,
                        browseId = "VL$playlistId",
                    )
                    listOf(card) + items.filterNot { it.browseId == card.browseId }
                }
                libraryStale = true
                openCollection("VL$playlistId")
                return null
            }
            DesktopTrackLog.log("spotify import: account playlist failed: ${created.exceptionOrNull()?.message}")
        }
        val playlist = DesktopPlaylist(title = title, songs = songs)
        playlists = playlists + playlist
        persistence.savePlaylistsAsync(playlists)
        openPlaylist(playlist)
        return if (signedIn) {
            DesktopStrings.format(
                "spotify_import_local_fallback",
                title,
                fallback = "Couldn't create it on YouTube Music, so '%1\$s' was saved on this device instead.",
            )
        } else {
            null
        }
    }

    fun saveCollectionAsPlaylist(collection: DesktopCollection) {
        val songsToSave = collection.songs
        if (songsToSave.isEmpty()) return
        val title = collection.title.ifBlank { "Playlist" }
        val newPlaylist = DesktopPlaylist(title = title, songs = songsToSave)
        playlists = playlists + newPlaylist
        persistence.savePlaylistsAsync(playlists)
        DesktopPlayerHost.showMessage(
            DesktopStrings.format(
                "d_playlist_saved",
                title,
                songsToSave.size,
                fallback = "Saved \"$title\" to your playlists (${songsToSave.size} songs)"
            )
        )
    }

    fun addToPlaylist(playlist: DesktopPlaylist) {
        val songsToAdd = (if (playlistTargets.isNotEmpty()) playlistTargets else listOfNotNull(playlistTarget))
            .map(Song::withoutPlaybackOrigin)
        if (songsToAdd.isEmpty()) return
        playlists = playlists.map { current ->
            if (current.id == playlist.id) current.copy(songs = (current.songs + songsToAdd).distinctBy(Song::videoId)) else current
        }
        persistence.savePlaylistsAsync(playlists)
        closePlaylistDialogs()
    }

    fun addToAccountPlaylist(playlist: UserPlaylist) {
        val songsToAdd = if (playlistTargets.isNotEmpty()) playlistTargets else listOfNotNull(playlistTarget)
        if (songsToAdd.isEmpty()) return
        playlistBusy = true
        playlistError = null
        scope.launch {
            DesktopSearchClient.addToPlaylist(playlist.playlistId, songsToAdd.map { it.videoId })
                .onSuccess { closePlaylistDialogs() }
                .onFailure {
                    DesktopTrackLog.log("playlist: could not add: ${it.message}")
                    playlistBusy = false
                    playlistError = it.message ?: "Could not add to ${playlist.title}"
                }
        }
    }

    playbackEngine = remember {
        DesktopPlaybackEngine(
            onEnded = {
                selectedSong?.let(DesktopScrobbling::onPlaybackEnded)
                if (DesktopSleepTimer.afterTrack.value) {
                    DesktopSleepTimer.cancel()
                } else if (repeatMode == DesktopRepeatMode.ONE) {
                    // Replayed in place. [startSong] makes the track a queue of one, which threw
                    // the rest of the queue away the first time it repeated.
                    val song = selectedSong
                    if (song != null && liveQueue.current?.videoId == song.videoId) {
                        playCurrent()
                    } else {
                        song?.let { startSong(it, true) }
                    }
                } else {
                    advanceNext(autoAdvance = true)
                }
            },
            onCrossfaded = { song ->
                scope.launch {
                    // The queue moves with the audio. Only the selection used to, which left the
                    // queue on the track that had just finished — so Next "advanced" onto the song
                    // already playing, and every later skip landed one behind.
                    liveQueue = liveQueue.afterHandoffTo(song.videoId)
                    saveQueue()
                    selectedSong = song
                    history = (listOf(song) + history.filterNot { it.videoId == song.videoId }).take(50)
                    persistence.saveHistoryAsync(history)
                    DesktopScrobbling.updateNowPlaying(song)
                    partySyncHolder[0]?.onLocalIntent()
                }
            },
        )
    }
    val partySync = remember(playbackEngine) {
        DesktopPartySync(
            scope = scope,
            engine = playbackEngine,
            playTrack = { shared, at ->
                // The phone's PartySync.load: the party's running order, standing on its track —
                // so the queue on screen moves with the song rather than keeping the old one as
                // "now playing" and the new one as the first thing still to come.
                val songs = DesktopQueue.adopt(liveQueue.songs, shared.map { it.toDesktopSong() })
                liveQueue = DesktopQueue(songs, at.coerceIn(songs.indices)).trimmed()
                liveQueue.current?.let { song ->
                    selectedSong = song
                    playbackEngine.load(song, playWhenReady = false)
                }
            },
            localQueue = { liveQueue.songs to liveQueue.index },
            applyPartyUpcoming = { upcoming ->
                val aligned = liveQueue.withPartyUpcoming(upcoming.map { it.toDesktopSong() })
                if (aligned !== liveQueue) liveQueue = aligned
            },
            applyPartyAutoplay = { _ ->
                // The party setting overrides the personal preference only while connected. The
                // phone deliberately does not persist it or delete queue rows on this device.
                autoplayJob?.cancel()
                autoplayJob = null
                autoplaySeed = null
            },
            onEnteredParty = {
                if (personalQueueStash == null) {
                    personalQueueStash = liveQueue
                    personalPositionStash = playbackEngine.state.value.positionMs
                    personalPlayingStash = playbackEngine.state.value.isPlaying
                }
            },
            onLeftParty = {
                personalQueueStash?.let { stashed ->
                    liveQueue = stashed
                    selectedSong = stashed.current
                    stashed.current?.let {
                        playbackEngine.load(it, personalPlayingStash, personalPositionStash)
                    }
                    saveQueue()
                }
                personalQueueStash = null
            },
        )
    }
    DisposableEffect(partySync) {
        partySyncHolder[0] = partySync
        partySync.start()
        onDispose {
            partySync.stop()
            if (partySyncHolder[0] === partySync) partySyncHolder[0] = null
        }
    }
    fun togglePlayPauseFromUser() {
        if (partySync.handleLockedPlayPause()) return
        playbackEngine.togglePlayPause()
        partySync.onLocalIntent()
    }
    fun playFromUser() {
        if (DesktopListenTogether.state.value.controlsLocked) {
            if (!playbackEngine.state.value.isPlaying) partySync.handleLockedPlayPause()
            return
        }
        playbackEngine.play()
        partySync.onLocalIntent()
    }
    fun pauseFromUser() {
        if (DesktopListenTogether.state.value.controlsLocked) {
            if (playbackEngine.state.value.isPlaying) partySync.handleLockedPlayPause()
            return
        }
        playbackEngine.pause()
        partySync.onLocalIntent()
    }
    val mprisController = remember(playbackEngine) {
        DesktopMprisController(
            onPlay = ::playFromUser,
            onPause = ::pauseFromUser,
            onPlayPause = ::togglePlayPauseFromUser,
            onNext = ::playNext,
            onPrevious = ::playPrevious,
            onShuffleChanged = { enabled ->
                shuffle = enabled
                persistence.saveBoolean("shuffle", enabled)
            },
            onLoopStatusChanged = { status ->
                repeatMode = when (status) {
                    "Track" -> DesktopRepeatMode.ONE
                    "Playlist" -> DesktopRepeatMode.ALL
                    else -> DesktopRepeatMode.OFF
                }
                persistence.saveString("repeat_mode", repeatMode.name)
            },
            onRateChanged = { value ->
                playbackSpeed = value.toFloat().coerceIn(0.25f, 3.0f)
                persistence.saveString("playback_speed", playbackSpeed.toString())
            },
            onVolumeChanged = { value ->
                if (DesktopDacVolume.level.value != null) {
                    DesktopDacVolume.set(value.toFloat())
                } else if (!DesktopBitPerfect.status.value.active) {
                    volume = value.toFloat().coerceIn(0.0f, 1.0f)
                    persistence.saveString("volume", volume.toString())
                }
            },
            onSeek = { positionMs ->
                if (!DesktopListenTogether.state.value.controlsLocked) {
                    playbackEngine.seekTo(positionMs)
                    partySync.onLocalIntent()
                }
            },
        )
    }
    DisposableEffect(mprisController) {
        mprisController.start()
        onDispose { mprisController.stop() }
    }
    // The Windows half of the same idea. Linux has MPRIS above; on Windows this
    // is what the media keys and the volume flyout's card talk to.
    DisposableEffect(playbackEngine) {
        DesktopAutoUpdater.bindPrepareRestartHook { playbackEngine.shutdown() }
        DesktopWindowsMedia.start(
            DesktopWindowsMedia.Controller(
                onPlay = ::playFromUser,
                onPause = ::pauseFromUser,
                onNext = ::playNext,
                onPrevious = ::playPrevious,
                onStop = ::pauseFromUser,
                onSeek = { positionMs ->
                    if (!DesktopListenTogether.state.value.controlsLocked) {
                        playbackEngine.seekTo(positionMs)
                        partySync.onLocalIntent()
                    }
                },
            ),
        )
        onDispose { DesktopWindowsMedia.stop() }
    }

    LaunchedEffect(playbackSpeed) { playbackEngine.setPlaybackSpeed(playbackSpeed) }
    LaunchedEffect(volume) {
        if (volume > 0.001f) preMuteVolume = volume
        playbackEngine.setVolume(volume)
    }
    LaunchedEffect(audioQuality) { playbackEngine.setAudioQuality(audioQuality.name) }
    LaunchedEffect(automixPerformance) {
        playbackEngine.setAutomixPerformance(automixPerformance)
    }
    // Every one of the seven settings renders the same curve, so they are collected together
    // rather than destructured — seven sources of one tuning is seven chances to read them in the
    // wrong order.
    val eqEnabled by DesktopEqualizerSettings.enabled.collectAsState()
    val eqMode by DesktopEqualizerSettings.mode.collectAsState()
    val eqToneX by DesktopEqualizerSettings.toneX.collectAsState()
    val eqToneY by DesktopEqualizerSettings.toneY.collectAsState()
    val eqFocused by DesktopEqualizerSettings.focused.collectAsState()
    val eqBalance by DesktopEqualizerSettings.balance.collectAsState()
    val eqBands by DesktopEqualizerSettings.bands.collectAsState()
    LaunchedEffect(eqEnabled, eqMode, eqToneX, eqToneY, eqFocused, eqBalance, eqBands) {
        playbackEngine.setEqualizer(eqEnabled, DesktopEqualizerSettings.curve(), eqBalance)
        DesktopPlayerHost.pipeline.value = playbackEngine.pipeline()
    }
    LaunchedEffect(spatialAudio, skipSilence, smartVersionAlignment, outputPrecision) {
        playbackEngine.setSpatialAudio(spatialAudio)
        playbackEngine.setSkipSilence(skipSilence)
        playbackEngine.setSmartVersionAlignment(smartVersionAlignment)
        playbackEngine.setOutputPrecision(outputPrecision)
        DesktopPlayerHost.pipeline.value = playbackEngine.pipeline()
    }
    // Not while listening together, exactly as on the phone: a blend starts the next track early,
    // by a length this computer decides from its own copy of the audio, so every member would begin
    // the next song at a different moment and be dragged back by a correcting seek. The transition a
    // party shares is the plain one. The settings themselves are left alone and come back after.
    val inParty = partyState.inParty
    LaunchedEffect(automix, automixOnSkip, automixPhraseBars, crossfadeSeconds, inParty, audioQuality, selectedSong?.videoId, queue, liveQueue.index, shuffle, repeatMode, unavailableLosslessIds.size) {
        playbackEngine.setAutomixEnabled(automix && !inParty)
        playbackEngine.setAutomixPhraseBars(if (automix && !inParty) automixPhraseBars else 0)
        playbackEngine.setCrossfadeSeconds(if (inParty) 0 else crossfadeSeconds)
        // A party mixes only with the plain transition, so a skip there cuts like it always did.
        playbackEngine.setSkipMixEnabled(automixOnSkip && !inParty)
        // Exactly what Next would play, so a crossfade can never blend into anything else. Shuffle
        // is already the queue's order; picking "the first track that is not this one" under it
        // blended into a song from history whenever the current one was not at the top.
        // Repeat-one prepares nothing: the track ends and [onEnded] starts it again, rather than
        // blending into the next one.
        val next = nextUpcomingSong(skipUnavailableLossless = audioQuality == DesktopAudioQuality.LOSSLESS)
        playbackEngine.prepareNext(next)
    }
    // Topped up on every track change, the way Android does it, rather than only once the queue has
    // run dry.
    LaunchedEffect(selectedSong?.videoId, autoplay, repeatMode) {
        loadAutoplaySongs()
    }
    val partyAutoplaySupplier = DesktopAutoplay.supplierId(partyState)
    LaunchedEffect(
        partyState.code,
        partyState.playback.autoplayEnabled,
        partyAutoplaySupplier,
    ) {
        if (partyState.inParty &&
            partyState.playback.autoplayEnabled &&
            partyAutoplaySupplier == partyState.you?.memberId
        ) {
            autoplayJob?.cancel()
            autoplayJob = null
            autoplaySeed = null
            loadAutoplaySongs()
        }
    }
    LaunchedEffect(liveQueue.songs.size, liveQueue.index, partyState.queue.seq) {
        val currentId = selectedSong?.videoId
        val shouldRefresh = DesktopAutoplay.queueNeedsRefresh(
            enabled = DesktopAutoplay.enabled(partyState, autoplay),
            repeatAll = repeatMode == DesktopRepeatMode.ALL,
            currentIndex = liveQueue.index,
            itemCount = liveQueue.songs.size,
            loadInProgress = autoplayJob?.isActive == true,
        )
        // Only re-arm a seed that has already been attempted. The track-change effect above owns
        // the initial load; this effect owns later local or server queue edits that expose a tail.
        if (shouldRefresh && currentId != null && autoplaySeed == currentId) {
            autoplayJob = null
            autoplaySeed = null
            loadAutoplaySongs()
        }
    }
    LaunchedEffect(Unit) {
        while (currentCoroutineContext().isActive) {
            delay(1_000L)
            if (DesktopSleepTimer.isExpired()) {
                DesktopSleepTimer.cancel()
                playbackEngine.pause()
            }
        }
    }
    val playback by remember(playbackEngine) {
        playbackEngine.state
            .map { it.copy(positionMs = 0L, positionSampledAtNanos = 0L) }
            .distinctUntilChanged()
    }.collectAsState(initial = playbackEngine.state.value.copy(positionMs = 0L, positionSampledAtNanos = 0L))
    LaunchedEffect(playback.isPlaying, playback.error, playback.song?.videoId) {
        if (playback.isPlaying && playback.error == null) {
            autoAdvancePending = false
            consecutiveLosslessSkips = 0
        }
    }
    LaunchedEffect(playback.error, playback.errorIsSourceNotFound, playback.song?.videoId) {
        val err = playback.error?.takeIf(String::isNotBlank) ?: return@LaunchedEffect
        val failedId = playback.song?.videoId
        if (autoAdvancePending &&
            audioQuality == DesktopAudioQuality.LOSSLESS &&
            playback.errorIsSourceNotFound &&
            failedId != null
        ) {
            if (failedId !in unavailableLosslessIds) {
                unavailableLosslessIds += failedId
            }
            if (consecutiveLosslessSkips < 5 && nextUpcomingSong(skipUnavailableLossless = true) != null) {
                consecutiveLosslessSkips++
                DesktopTrackLog.log("lossless playlist: skipping '${playback.song?.title}' (not available in lossless)")
                advanceNext(autoAdvance = true)
                return@LaunchedEffect
            }
        }
        autoAdvancePending = false
        DesktopPlayerHost.messages.value = err
    }
    // Background sequential lookahead & stream pre-cache for the upcoming track (max 1 active
    // download at a time, gentle on server rate limits and concurrency caps).
    LaunchedEffect(
        audioQuality,
        selectedSong?.videoId,
        playback.isLoading,
        playback.error,
        liveQueue.index,
        queue,
        repeatMode,
        sourceConfigs,
        unavailableLosslessIds.size,
    ) {
        if (selectedSong == null || playback.isLoading || playback.error != null) return@LaunchedEffect
        if (repeatMode == DesktopRepeatMode.ONE) return@LaunchedEffect
        if (audioQuality != DesktopAudioQuality.LOSSLESS && audioQuality != DesktopAudioQuality.AUTO) return@LaunchedEffect

        // Let the active track settle before starting any background lookahead or pre-cache.
        delay(5_000L)
        if (playbackEngine.state.value.isLoading || playbackEngine.state.value.error != null) return@LaunchedEffect

        if (audioQuality == DesktopAudioQuality.LOSSLESS) {
            val songs = liveQueue.songs
            val currentId = selectedSong?.videoId ?: return@LaunchedEffect
            val startIdx = liveQueue.index.takeIf { it in songs.indices }
                ?: songs.indexOfFirst { it.videoId == currentId }.takeIf { it >= 0 }
                ?: return@LaunchedEffect
            val repeatAll = repeatMode == DesktopRepeatMode.ALL
            val maxLookahead = minOf(3, if (repeatAll) songs.size - 1 else (songs.lastIndex - startIdx))
            var nextPlayable: Pair<Song, Song>? = null
            for (step in 1..maxLookahead) {
                val idx = if (repeatAll) (startIdx + step) % songs.size else startIdx + step
                val candidate = songs[idx]
                if (candidate.videoId == currentId || candidate.videoId in unavailableLosslessIds) continue
                if (DesktopDownloadManager.savedFile(candidate) != null ||
                    DesktopStreamPreCache.isCached(candidate, DesktopAudioQuality.LOSSLESS)
                ) {
                    playbackEngine.prepareNext(candidate)
                    return@LaunchedEffect
                }
                val matched = DesktopMusicSources.findStrictLosslessMatch(candidate)
                if (matched == null) {
                    if (candidate.videoId !in unavailableLosslessIds) {
                        unavailableLosslessIds += candidate.videoId
                    }
                    continue
                }
                nextPlayable = candidate to matched
                break
            }
            val (candidate, matched) = nextPlayable ?: return@LaunchedEffect
            // Defer media pre-cache until the active track is safely past its initial pull (<= 40s
            // remaining or >= 65% played) so a cold Hi-Res active track never competes with prefetch.
            while (currentCoroutineContext().isActive) {
                val st = playbackEngine.state.value
                if (st.isLoading || st.error != null) return@LaunchedEffect
                val dur = st.durationMs
                val rem = dur - st.positionMs
                if (dur > 0L && (rem <= 40_000L || st.positionMs >= (dur * 65L) / 100L)) break
                delay(2_000L)
            }
            DesktopStreamPreCache.schedulePrefetch(
                song = candidate,
                quality = DesktopAudioQuality.LOSSLESS,
                resolver = {
                    DesktopMusicSources.resolve(matched, DesktopAudioQuality.LOSSLESS.name).getOrNull()
                },
                onReady = {
                    if (nextUpcomingSong(skipUnavailableLossless = true)?.videoId == candidate.videoId) {
                        playbackEngine.prepareNext(candidate)
                    }
                },
            )
        } else {
            val upcoming = nextUpcomingSong(skipUnavailableLossless = false) ?: return@LaunchedEffect
            if (DesktopDownloadManager.savedFile(upcoming) != null ||
                DesktopStreamPreCache.isCached(upcoming, DesktopAudioQuality.AUTO)
            ) {
                return@LaunchedEffect
            }
            // Wait until remaining playback is <= 45s before pre-caching in Auto mode.
            while (currentCoroutineContext().isActive) {
                val st = playbackEngine.state.value
                val rem = st.durationMs - st.positionMs
                if (st.durationMs > 0L && rem <= 45_000L) break
                delay(2_000L)
            }
            DesktopStreamPreCache.schedulePrefetch(
                song = upcoming,
                quality = DesktopAudioQuality.AUTO,
                resolver = {
                    DesktopMusicSources.resolve(upcoming, DesktopAudioQuality.AUTO.name)
                        .getOrNull()
                        ?.takeIf { it.sourceId != "youtube" }
                },
                onReady = {
                    if (nextUpcomingSong(skipUnavailableLossless = false)?.videoId == upcoming.videoId) {
                        playbackEngine.prepareNext(upcoming)
                    }
                },
            )
        }
    }
    val playbackPositionMs = remember(playbackEngine) {
        mutableLongStateOf(playbackEngine.state.value.positionMs)
    }

    // The shared player reads the playhead off this one object, and only where it
    // draws it — see PlaybackPosition — so a tick never recomposes the player.
    val playerPosition = remember { PlaybackPosition() }
    LaunchedEffect(playbackEngine) {
        DesktopMusicVideoEngine.attach(playbackEngine)
        playbackEngine.state.collect {
            // The audio thread's own timestamp, not this collector's: it runs on the UI thread and
            // gets to a reading as late as the UI is busy.
            playbackPositionMs.longValue = it.positionMs
            playerPosition.report(it.positionMs, it.positionSampledAtNanos)
            playerPosition.seeks = it.seeks
            playerPosition.advancing = !it.awaitingAudio
        }
    }

    // Lyrics and motion artwork follow whatever is *playing*, not whatever page happens to be open.
    // This is where Android keeps it — `MainActivity`, keyed on the player's own track — so the
    // lookup starts the moment a track does and the panel is already populated by the time anyone
    // opens the player. Run from the player page instead, nothing was fetched until it was opened,
    // and a track half a minute in then showed a skeleton and arrived mid-song.
    var lyrics by remember { mutableStateOf<DesktopLyrics?>(null) }
    // The provider picked for this track in the player's lyrics drawer, if any.
    var lyricsOnly by remember(selectedSong?.videoId) { mutableStateOf<String?>(null) }
    // A title and artist typed into the song menu's lyrics search, overriding the
    // track's own credits for the lookup — for a cover or a mislabelled upload.
    var lyricsQuery by remember(selectedSong?.videoId) { mutableStateOf<Pair<String, String>?>(null) }
    // Bumped on every search so re-running the same query still refetches.
    var lyricsSearchTick by remember(selectedSong?.videoId) { mutableStateOf(0) }
    // What each provider's most recent race turned up, so the song menu's
    // provider drawer can say "Found" or "Not found" per source, not just name
    // the winner. It is keyed on the track and is only ever added to, never
    // cleared mid-track: a repeat search a cache answers straight away fires no
    // callbacks, so clearing on start would blank the very states it should hold.
    val lyricsProviderResults = remember(selectedSong?.videoId) {
        mutableStateOf<Map<LyricsSource, LyricsProviderState>>(emptyMap())
    }
    var lyricsLoading by remember { mutableStateOf(false) }
    var lyricsError by remember { mutableStateOf<String?>(null) }
    var canvas by remember { mutableStateOf<DesktopCanvasArtwork?>(null) }

    // The length the lyrics are matched on, taken once per track. A better rendition swapped in
    // mid-song reports its own, slightly different length — or none, for a manifest — and keyed
    // on the live duration, every such upgrade threw away the lyrics on screen and fetched them
    // all over again. Only the playing track's own report counts: right after a skip, [playback]
    // still describes the track before.
    var lyricsLengthMs by remember(selectedSong?.videoId) { mutableStateOf(0L) }
    val playingLengthMs = playback.durationMs.takeIf { playback.song?.videoId == selectedSong?.videoId } ?: 0L
    LaunchedEffect(selectedSong?.videoId, playingLengthMs > 0L) {
        if (lyricsLengthMs <= 0L && playingLengthMs > 0L) lyricsLengthMs = playingLengthMs
    }

    // Keyed on the duration too: it lands a beat after the track, and a database match needs it,
    // so looking up against a length of zero would settle on the wrong recording.
    LaunchedEffect(
        selectedSong?.videoId,
        lyricsLengthMs,
        syncedLyrics,
        prioritizeSyllables,
        lyricsOn,
        lyricsOrder,
        lyricsOnly,
        lyricsQuery,
        lyricsSearchTick,
    ) {
        val current = selectedSong
        lyrics = null
        lyricsError = null
        if (current == null) {
            lyricsLoading = false
            return@LaunchedEffect
        }
        if (!syncedLyrics) {
            lyricsError = "Synced lyrics are switched off"
            lyricsLoading = false
            return@LaunchedEffect
        }
        // A length is what a database match is made on, and it lands a beat after the track. Looking
        // up without one would settle on whichever recording shares the name — so this waits, the
        // same way Android's `loadLyrics` turns the call away until a duration exists.
        val length = lyricsLengthMs.takeIf { it > 0L } ?: current.durationMillis()
        if (length <= 0L) {
            lyricsLoading = true
            return@LaunchedEffect
        }
        lyricsLoading = true
        // The manual search asks the same providers under the typed words rather
        // than the track's own credits; a provider switch keeps that query.
        val probe = lyricsQuery?.let { (title, artist) -> current.copy(title = title, artist = artist) } ?: current
        DesktopLyricsClient.lookup(
            probe,
            length,
            only = lyricsOnly,
            // Each provider reports itself as the race runs; the callback is on
            // the IO thread, so the map is updated back on the composition's own.
            onSourceResult = { source, found ->
                scope.launch {
                    lyricsProviderResults.value += source to
                        if (found) LyricsProviderState.FOUND else LyricsProviderState.NOT_FOUND
                }
            },
        ).fold(
            onSuccess = { lyrics = it },
            onFailure = { lyricsError = it.message ?: "Lyrics unavailable" },
        )
        lyricsLoading = false
    }

    // A manual ask from the song menu's lyrics drawer, for a track whose automatic
    // lookup came up empty and whose real title or artist the listener knows
    // better than the tag. It just sets the query and nudges the effect above,
    // which owns the loading state and the result — so the drawer's provider
    // list updates through the same path as the automatic lookup.
    fun searchLyrics(title: String, artist: String) {
        lyricsQuery = title to artist
        lyricsSearchTick++
    }

    // The song menu's lyrics offset nudges the whole synced lyric against the clock. It is a
    // per-track adjustment, so a new track starts back at zero; the desktop owns the reset so the
    // phone's sheet, which carries the offset across tracks, is left alone.
    val lyricsOffsetMs by DesktopPlayerSettings.lyricsOffsetMs.collectAsState()
    LaunchedEffect(selectedSong?.videoId) {
        DesktopPlayerSettings.setLyricsOffsetMs(0)
        selectedSong?.videoId?.let(TrackLog::onTrackStarted)
    }

    LaunchedEffect(selectedSong?.videoId, animatedCanvas) {
        val current = selectedSong
        if (current == null || !animatedCanvas) {
            canvas = null
            return@LaunchedEffect
        }
        // Paint what is already known before waiting on anything: re-opening the player on a track
        // resolved a minute ago should not go dark on its way back to the same clip.
        canvas = DesktopCanvasClient.cached(current)
        canvas = withContext(Dispatchers.IO) { DesktopCanvasClient.lookup(current) }
    }
    // Refetched on opening the page rather than cached for the session: the
    // point of it is that something played elsewhere shows up here.
    LaunchedEffect(destination, youtubeSignedIn, sessionRevision) {
        if (destination != DesktopDestination.HISTORY || !youtubeSignedIn) return@LaunchedEffect
        DesktopSearchClient.history().onSuccess { remoteHistory = it }
    }
    LaunchedEffect(selectedSong?.videoId) {
        trackLinks = null
        val current = selectedSong ?: return@LaunchedEffect
        val isNonYouTube = DesktopOpenSubsonic.parseTrack(current.videoId) != null ||
            DesktopExtensionSource.parseTrack(current.videoId) != null ||
            DesktopAddonSource.parseTrack(current.videoId) != null ||
            DesktopModuleSource.parseTrack(current.videoId) != null ||
            current.videoId.startsWith("jiosaavn:") ||
            current.videoId.startsWith("local:")
        if (isNonYouTube) return@LaunchedEffect
        if (current.artistId != null && current.albumId != null && current.artists.isNotEmpty() && !current.albumName.isNullOrBlank()) {
            return@LaunchedEffect
        }
        trackLinks = DesktopSearchClient.trackLinks(current.videoId).getOrNull()
    }
    val effectiveSong = remember(selectedSong, trackLinks) {
        val current = selectedSong ?: return@remember null
        trackLinks?.takeIf { it.videoId == current.videoId }?.let { extra ->
            current.copy(
                artistId = current.artistId ?: extra.artistId,
                artists = current.artists.ifEmpty { extra.artists },
                albumId = current.albumId ?: extra.albumId,
                albumName = current.albumName ?: extra.albumName,
            )
        } ?: current
    }
    val discordEnabled by DesktopDiscordRpc.enabled.collectAsState()
    val discordLocal by DesktopDiscordRpc.localClient.collectAsState()
    val discordToken by DesktopDiscordRpc.token.collectAsState()
    val discordUseDetails by DesktopDiscordSettings.useDetails.collectAsState()
    val discordStatus by DesktopDiscordSettings.status.collectAsState()
    val discordActivityType by DesktopDiscordSettings.activityType.collectAsState()
    val discordActivityName by DesktopDiscordSettings.activityName.collectAsState()
    val discordButton1Text by DesktopDiscordSettings.button1Text.collectAsState()
    val discordButton1Visible by DesktopDiscordSettings.button1Visible.collectAsState()
    val discordButton2Text by DesktopDiscordSettings.button2Text.collectAsState()
    val discordButton2Visible by DesktopDiscordSettings.button2Visible.collectAsState()
    val discordShowQuality by DesktopDiscordSettings.showAudioQuality.collectAsState()
    val bitPerfectStatus by DesktopBitPerfect.status.collectAsState()
    LaunchedEffect(Unit) {
        DesktopDiscordRpc.refreshLocalClient()
        DesktopDiscordRpc.refreshAccountInfo()
    }
    // Keyed on playback, connection state, and all customization toggles so Discord
    // updates immediately whenever the track, rate, or any Rich Presence option changes.
    LaunchedEffect(
        playback.song?.videoId,
        playback.isPlaying,
        playback.durationMs,
        playbackSpeed,
        playback.streamFormat,
        playback.streamSourceId,
        bitPerfectStatus,
        discordEnabled,
        discordLocal,
        discordToken,
        discordUseDetails,
        discordStatus,
        discordActivityType,
        discordActivityName,
        discordButton1Text,
        discordButton1Visible,
        discordButton2Text,
        discordButton2Visible,
        discordShowQuality,
    ) {
        DesktopDiscordRpc.onPlaybackStateChanged(playbackEngine.state.value, playbackSpeed, bitPerfectStatus)
    }
    // The account's own history on YouTube Music, which is what the home feed is built out of.
    DisposableEffect(playback.song?.videoId) {
        val previous = playbackEngine.state.value.positionMs / 1_000
        onDispose {
            DesktopPlaybackTracker.onTrackChanged(previous)
            DesktopListeningStats.flushAsync()
        }
    }
    LaunchedEffect(playback.song?.videoId, playback.isPlaying) {
        val songId = playback.song?.videoId ?: return@LaunchedEffect
        if (!playback.isPlaying) return@LaunchedEffect
        DesktopPlaybackTracker.onPlaying(songId)
        while (currentCoroutineContext().isActive) {
            delay(HISTORY_SAMPLE_MS)
            val snapshot = playbackEngine.state.value
            if (snapshot.song?.videoId != songId) break
            DesktopPlaybackTracker.onProgress(songId, snapshot.positionMs / 1_000)
        }
    }
    LaunchedEffect(playback.song?.videoId, playback.isPlaying) {
        val songId = playback.song?.videoId ?: return@LaunchedEffect
        if (!playback.isPlaying) return@LaunchedEffect
        var previousPosition = playbackEngine.state.value.positionMs
        var countedAsPlay = songId in statsCountedSongs
        while (currentCoroutineContext().isActive) {
            delay(STATS_SAMPLE_MS)
            val snapshot = playbackEngine.state.value
            if (!snapshot.isPlaying || snapshot.song?.videoId != songId) break
            val position = snapshot.positionMs
            val delta = (position - previousPosition).takeIf { it in 1L..STATS_MAX_DELTA_MS } ?: 0L
            if (delta > 0L) {
                val threshold = snapshot.durationMs.takeIf { it > 0L }?.let { minOf(it / 2L, SCROBBLE_THRESHOLD_MS) }
                    ?: SCROBBLE_THRESHOLD_MS
                val reachedThreshold = !countedAsPlay && position >= threshold
                DesktopListeningStats.record(snapshot.song, delta, reachedThreshold)
                if (reachedThreshold) {
                    countedAsPlay = true
                    statsCountedSongs = statsCountedSongs + songId
                }
                statsRevision++
            }
            previousPosition = position
        }
    }
    LaunchedEffect(statsRevision) {
        val storyYear = DesktopReplayYear.yearShown() ?: java.time.LocalDate.now().year
        replaySummary = withContext(Dispatchers.IO) { DesktopListeningStats.summary(replayPeriod) }
        replayYearData = withContext(Dispatchers.IO) { DesktopListeningStats.year(storyYear) }
    }
    DisposableEffect(playbackEngine) {
        onDispose { playbackEngine.release() }
    }

    /** Opens an artist's page, from a card, a search row or the player's credit. */
    fun openArtist(browseId: String, name: String) {
        val target = DesktopArtistTarget(browseId, name)
        if (openedArtist == target && artistState is UiState.Success) return
        openedCollection = null
        openedSubsonicLibrary = null
        homeMoodsAllOpen = false
        overlays.replay = false
        overlays.settingsPage = null
        openedArtist = target
        artistState = UiState.Loading
        artistReloads++
    }

    fun openSubsonicLibrary(sourceId: String, title: String) {
        val target = DesktopSubsonicLibraryTarget(sourceId, title)
        if (openedSubsonicLibrary?.sourceId != sourceId) subsonicLibraryFolderId = null
        val cacheKey = "$sourceId::${subsonicLibraryFolderId.orEmpty()}"
        val cached = subsonicLibraryCache[cacheKey]
        openedArtist = null
        openedCollection = null
        homeMoodsAllOpen = false
        overlays.replay = false
        overlays.settingsPage = null
        openedSubsonicLibrary = target
        subsonicLibraryState = if (cached != null) UiState.Success(cached) else UiState.Loading
        if (cached == null) subsonicLibraryReloads++
    }

    LaunchedEffect(openedSubsonicLibrary, subsonicLibraryFolderId, subsonicLibraryReloads) {
        val target = openedSubsonicLibrary ?: return@LaunchedEffect
        val cacheKey = "${target.sourceId}::${subsonicLibraryFolderId.orEmpty()}"
        subsonicLibraryCache[cacheKey]?.let { cached ->
            subsonicLibraryState = UiState.Success(cached)
            return@LaunchedEffect
        }
        val config = sourceConfigs.firstOrNull {
            it.id == target.sourceId && it.kind == DesktopSourceKind.OPENSUBSONIC
        }
        if (config == null || !config.isComplete) {
            subsonicLibraryState = UiState.Error("OpenSubsonic server not available: ${target.title}")
            return@LaunchedEffect
        }
        subsonicLibraryState = UiState.Loading
        DesktopOpenSubsonic.fetchServerLibrary(config, musicFolderId = subsonicLibraryFolderId).fold(
            onSuccess = { loaded ->
                subsonicLibraryCache[cacheKey] = loaded
                if (openedSubsonicLibrary == target) {
                    subsonicLibraryState = UiState.Success(loaded)
                }
            },
            onFailure = { err ->
                if (openedSubsonicLibrary == target) {
                    subsonicLibraryState = UiState.Error(
                        DesktopAddonClient.redactUrlsInText(
                            err.message ?: "Could not load ${target.title}",
                        ),
                    )
                }
            },
        )
    }

    /** Copies the diagnostic track log (including InnerTube playability reasons) for [song]. */
    fun copyTrackLog(song: Song) {
        scope.launch {
            runCatching {
                val stats = if (playback.song?.videoId == song.videoId) NerdStats.current.value else null
                val log = TrackLog.forTrack(song, stats)
                DesktopExternalLinks.copy(log).getOrThrow()
            }.onSuccess {
                DesktopTrackLog.log("copied playback log for '${song.title}'")
                DesktopPlayerHost.messages.value = DesktopStrings["d_log_copied", "Log copied to clipboard"]
            }.onFailure { failure ->
                DesktopTrackLog.log("failed to copy playback log for '${song.title}': ${failure.message}")
                DesktopPlayerHost.messages.value = failure.message ?: "Could not copy log"
            }
        }
    }

    /**
     * The "…" menu for one row, wherever it is drawn.
     *
     * Built once so a row on Downloads or Local Music offers what the player's own "…" offers —
     * Android opens the same `SongActionsSheet` from every one of them.
     */
    fun songActionsFor(song: Song) = DesktopSongActions(
        signedIn = youtubeSignedIn,
        disliked = song.videoId in dislikedIds,
        downloaded = downloads.any {
            it.videoId == song.videoId || (song.localPath != null && it.localPath == song.localPath)
        },
        downloadInProgress = song.videoId in downloadInProgress,
        sleepTimerMinutes = sleepTimerMinutes,
        sleepAfterTrack = sleepAfterTrack,
        onToggleDislike = ::toggleDislike,
        onAddToPlaylist = { playlistTarget = it },
        onDownload = ::downloadSong,
        onRemoveDownload = ::removeDownload,
        onStartRadio = ::startRadio,
        onPlayNext = ::playNext,
        onAddToQueue = ::addToQueue,
        onOpenAlbum = ::openAlbum,
        onOpenArtist = { id -> openArtist(id, song.artist) },
        onSleepTimer = { minutes ->
            if (minutes == null) DesktopSleepTimer.cancel() else DesktopSleepTimer.start(minutes)
        },
        onSleepAfterTrack = { DesktopSleepTimer.startAfterTrack() },
        onShare = ::shareSong,
        onOpenDetails = { overlays.songDetailTarget = it },
        onCopyLog = ::copyTrackLog,
    )

    /** The "…" a song row hangs off, built the same way on every page that offers one. */
    @Composable
    fun songMenu(song: Song) = DesktopSongMenuAnchor(
        song = song,
        liked = song.videoId in likedIds,
        actions = songActionsFor(song),
        onToggleLike = { toggleLike(song) },
        onRevertToOriginal = null,
        onUpgradeQuality = null,
        onInspectSpectrum = { overlays.spectrumTarget = song }
            .takeIf { song.localUri != null || song.localPath != null },
    )

    /** Replay counts artists by name, so the page has to be found from the name alone. */
    fun openArtistByName(name: String) {
        scope.launch {
            val match = DesktopSearchClient.search(name, SearchFilter.ARTISTS)
                .getOrDefault(emptyList())
                .filterIsInstance<SearchResult.Browse>()
                .map { it.item }
                .firstOrNull { it.browseId.isNotBlank() }
                ?: return@launch
            openArtist(match.browseId, match.title)
        }
    }

    LaunchedEffect(openedArtist, artistReloads) {
        val target = openedArtist ?: return@LaunchedEffect
        if (artistState !is UiState.Loading) return@LaunchedEffect
        val extRef = DesktopExtensionSource.parseBrowseId(target.browseId)
        if (extRef != null) {
            DesktopExtensionSource.installedExtension(extRef.extId)?.let {
                DesktopExtensionSource.verifyIfSessionMissing(it)
            }
            DesktopExtensionSource.loadArtistPage(extRef).fold(
                onSuccess = { artistState = UiState.Success(it) },
                onFailure = { artistState = UiState.Error(it.message ?: "Could not open ${target.name}") },
            )
            return@LaunchedEffect
        }
        val subsonicRef = DesktopOpenSubsonic.parseBrowseId(target.browseId)
        if (subsonicRef != null) {
            DesktopOpenSubsonic.loadArtistPage(subsonicRef).fold(
                onSuccess = { artistState = UiState.Success(it) },
                onFailure = {
                    artistState = UiState.Error(
                        DesktopAddonClient.redactUrlsInText(it.message ?: "Could not open ${target.name}"),
                    )
                },
            )
            return@LaunchedEffect
        }
        DesktopSearchClient.artistPage(target.browseId).fold(
            onSuccess = { artistState = UiState.Success(it) },
            onFailure = { artistState = UiState.Error(it.message ?: "Could not open ${target.name}") },
        )
    }

    fun toggleSubscription(subscription: SubscriptionState) {
        val target = openedArtist ?: return
        val next = !subscription.subscribed
        // Painted before the network answers and put back if it refuses.
        artistState = (artistState as? UiState.Success)?.let { current ->
            UiState.Success(current.data.copy(subscription = subscription.copy(subscribed = next)))
        } ?: artistState
        scope.launch {
            DesktopSearchClient.setSubscribed(subscription.channelId, next).onFailure { failure ->
                DesktopTrackLog.log("subscription: ${target.name} failed: ${failure.message}")
                artistState = (artistState as? UiState.Success)?.let { current ->
                    UiState.Success(current.data.copy(subscription = subscription))
                } ?: artistState
            }
        }
    }

    /** A search hit or a recent search that is a page: an artist's own, or a collection's. */
    fun openBrowseItem(item: BrowseItem) {
        if (item.type == BrowseType.ARTIST) {
            openArtist(item.browseId, item.title)
        } else {
            openCollection(item.browseId, item)
        }
    }

    fun openShelfItem(item: ShelfItem, shelfTitle: String? = null) {
        val videoId = item.videoId
        val browseId = item.browseId
        when {
            videoId != null -> {
                val source = shelfTitle?.let { DesktopQueueSource(it, PlaybackSourceType.HOME) }
                playSong(item.toSong(), source = source)
            }
            // An artist is a page of its own, not a list of tracks with a photograph on top.
            browseTypeOf(browseId.orEmpty()) == BrowseType.ARTIST ->
                openArtist(browseId!!, item.title)
            browseId != null -> openCollection(
                browseId = browseId,
                fallback = BrowseItem(
                    browseId = browseId,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = BrowseType.OTHER,
                ),
            )
        }
    }

    fun openMenu(song: Song) = pageMenu(song)

    /** What the phone records for a search hit: the thing picked, not the words typed to find it. */
    fun recordSongSearch(song: Song) = DesktopSearchHistory.record(
        SearchHistoryEntity(
            id = song.videoId,
            title = song.title,
            subtitle = song.artist,
            artworkUrl = song.thumbnailUrl,
            entityType = EntityType.TRACK,
        ),
    )

    fun recordBrowseSearch(item: BrowseItem) = DesktopSearchHistory.record(
        SearchHistoryEntity(
            id = item.browseId,
            title = item.title,
            subtitle = item.subtitle,
            artworkUrl = item.thumbnailUrl,
            entityType = when (item.type) {
                BrowseType.ALBUM -> EntityType.ALBUM
                BrowseType.ARTIST -> EntityType.ARTIST
                BrowseType.PLAYLIST -> EntityType.PLAYLIST
                else -> EntityType.TRACK
            },
        ),
    )

    /** Typing, from the page's field or the sidebar's: the typeahead follows, and an empty field goes back to recents. */
    fun editQuery(text: String) {
        query = text
        searchTyping = true
        if (text.isBlank()) {
            searchCommitted = false
            searchRows = emptyList()
            searchError = null
        }
    }

    fun search() {
        if (query.isBlank() || searchLoading) return
        overlays.settingsPage = null
        destination = DesktopDestination.SEARCH
        searchTyping = false
        searchSuggestions = emptyList()
        // Submitting is picking the first track the typeahead offered, as on the phone — or, with
        // none, the first the results bring back.
        val typedHit = searchTypeahead.firstNotNullOfOrNull { row ->
            when (row) {
                is SearchResult.TopTrack -> row.song
                is SearchResult.Track -> row.song
                else -> null
            }
        }
        typedHit?.let(::recordSongSearch)
        searchCommitted = true
        searchScrollReset++
        searchLoading = true
        searchError = null
        scope.launch {
            try {
                val handledUrl = DesktopExtensionSource.tryHandleUrl(query)
                if (handledUrl != null) {
                    when (handledUrl) {
                        is DesktopExtensionSource.ExtensionUrlOutcome.Collection -> {
                            openedArtist = null
                            homeMoodsAllOpen = false
                            overlays.settingsPage = null
                            collectionError = null
                            openedCollection = handledUrl.collection
                            searchCommitted = false
                        }
                        is DesktopExtensionSource.ExtensionUrlOutcome.Artist -> {
                            openedCollection = null
                            homeMoodsAllOpen = false
                            overlays.settingsPage = null
                            openedArtist = DesktopArtistTarget(handledUrl.browseId, handledUrl.name)
                            artistState = UiState.Success(handledUrl.page)
                            searchCommitted = false
                        }
                        is DesktopExtensionSource.ExtensionUrlOutcome.Track -> {
                            searchRows = listOf(SearchResult.TopTrack(handledUrl.song))
                            recordSongSearch(handledUrl.song)
                        }
                    }
                    return@launch
                }
                val outcome = when {
                    searchProviderId == "addons" -> {
                        val enabledAddons = sourceConfigs.inSourceOrder()
                            .filter {
                                it.enabled &&
                                    it.kind.needsServer &&
                                    it.kind != DesktopSourceKind.OPENSUBSONIC &&
                                    it.isComplete
                            }
                        if (enabledAddons.isEmpty()) {
                            Result.failure(
                                IllegalStateException(
                                    DesktopStrings[
                                        "d_search_addons_none_enabled",
                                        "No addons enabled. Add or enable an addon in Settings → Sources and extensions.",
                                    ],
                                ),
                            )
                        } else {
                            runCatching {
                                coroutineScope {
                                    enabledAddons.map { cfg ->
                                        async {
                                            when (cfg.kind) {
                                                DesktopSourceKind.ADDON -> DesktopAddonSource.search(cfg, query, limit = 25)
                                                else -> DesktopModuleSource.search(cfg, query, limit = 25)
                                            }.getOrDefault(emptyList())
                                        }
                                    }.awaitAll().flatten()
                                }.distinctBy { row ->
                                    when (row) {
                                        is SearchResult.Track -> row.song.videoId
                                        is SearchResult.TopTrack -> row.song.videoId
                                        else -> row.hashCode().toString()
                                    }
                                }
                            }
                        }
                    }
                    searchProviderId == "opensubsonic" -> {
                        val enabledServers = sourceConfigs.inSourceOrder()
                            .filter { it.enabled && it.kind == DesktopSourceKind.OPENSUBSONIC && it.isComplete }
                        if (enabledServers.isEmpty()) {
                            Result.failure(
                                IllegalStateException(
                                    DesktopStrings[
                                        "d_search_opensubsonic_none_enabled",
                                        "No OpenSubsonic servers enabled. Add or enable one in Settings → Sources and extensions.",
                                    ],
                                ),
                            )
                        } else {
                            runCatching {
                                val combined = coroutineScope {
                                    enabledServers.map { cfg ->
                                        async {
                                            DesktopOpenSubsonic.searchCatalog(cfg, query, searchFilter, limit = 25)
                                        }
                                    }.awaitAll()
                                }
                                val okRows = combined.mapNotNull { it.getOrNull() }.flatten()
                                if (okRows.isEmpty()) {
                                    combined.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
                                }
                                okRows.distinctBy { row ->
                                    when (row) {
                                        is SearchResult.TopTrack -> "top:${row.song.videoId}"
                                        is SearchResult.Track -> row.song.videoId
                                        is SearchResult.Browse -> row.item.browseId
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        val activeProvider = if (searchProviderId != "youtube") {
                            val activeSubsonic = sourceConfigs.inSourceOrder()
                                .firstOrNull {
                                    it.enabled &&
                                        it.kind == DesktopSourceKind.OPENSUBSONIC &&
                                        it.isComplete &&
                                        "opensubsonic:${it.id}" == searchProviderId
                                }
                            val activeAddon = if (activeSubsonic == null) {
                                sourceConfigs.inSourceOrder()
                                    .firstOrNull {
                                        it.enabled &&
                                            it.kind.needsServer &&
                                            it.kind != DesktopSourceKind.OPENSUBSONIC &&
                                            it.isComplete &&
                                            "addon:${it.id}" == searchProviderId
                                    }
                            } else {
                                null
                            }
                            when {
                                activeSubsonic != null -> DesktopSearchProviderOption(
                                    id = "opensubsonic:${activeSubsonic.id}",
                                    displayName = activeSubsonic.displayName,
                                    openSubsonic = activeSubsonic,
                                )
                                activeAddon != null -> DesktopSearchProviderOption(
                                    id = "addon:${activeAddon.id}",
                                    displayName = activeAddon.displayName,
                                    addon = activeAddon,
                                )
                                else -> DesktopExtensionSource.enabledSearchExtensions()
                                    .firstOrNull { it.id == searchProviderId }
                                    ?.let { DesktopSearchProviderOption(id = it.id, displayName = it.displayName, extension = it) }
                            }
                        } else {
                            null
                        }
                        when {
                            activeProvider?.openSubsonic != null ->
                                DesktopOpenSubsonic.searchCatalog(activeProvider.openSubsonic, query, searchFilter, limit = 25)
                            activeProvider?.addon != null -> when (activeProvider.addon.kind) {
                                DesktopSourceKind.ADDON -> DesktopAddonSource.search(activeProvider.addon, query, limit = 25)
                                else -> DesktopModuleSource.search(activeProvider.addon, query, limit = 25)
                            }
                            activeProvider?.extension != null -> DesktopExtensionSource.searchCatalog(activeProvider.extension, query, searchFilter)
                            else -> DesktopMusicSources.search(query, searchFilter)
                        }
                    }
                }
                outcome.fold(
                    onSuccess = { rows ->
                        searchRows = rows
                        if (typedHit == null) {
                            rows.firstNotNullOfOrNull { row ->
                                when (row) {
                                    is SearchResult.TopTrack -> row.song
                                    is SearchResult.Track -> row.song
                                    else -> null
                                }
                            }?.let(::recordSongSearch)
                        }
                    },
                    onFailure = { searchError = it.message ?: "Search failed" },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                searchError = failure.message ?: "Search failed"
            } finally {
                // OBS and other desktop capture tools can briefly interrupt focus/coroutines.
                searchLoading = false
            }
        }
    }

    /** The typeahead, one request behind the keystrokes rather than one per. */
    LaunchedEffect(query, searchTyping, searchProviderId) {
        if (!searchTyping || query.isBlank() || searchProviderId != "youtube") {
            searchSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(SUGGESTION_DEBOUNCE_MS)
        DesktopSearchClient.searchSuggestions(query)
            .onSuccess { if (searchTyping) searchSuggestions = it }
            .onFailure { searchSuggestions = emptyList() }
    }

    // Its own pass, on its own delay: a search costs far more than a completion, so it waits for a
    // longer pause in the typing rather than riding the same one.
    LaunchedEffect(query, searchTyping, searchProviderId) {
        if (!searchTyping || query.isBlank() || searchProviderId != "youtube") {
            searchTypeahead = emptyList()
            return@LaunchedEffect
        }
        delay(TYPEAHEAD_MEDIA_DEBOUNCE_MS)
        DesktopSearchClient.searchTypeahead(query)
            .onSuccess { if (searchTyping) searchTypeahead = it.take(TYPEAHEAD_MEDIA_LIMIT) }
            .onFailure { searchTypeahead = emptyList() }
    }

    fun runSearch(term: String) {
        query = term
        searchTyping = false
        searchSuggestions = emptyList()
        searchTypeahead = emptyList()
        search()
    }

    var homeAutoRefreshCount by remember { mutableStateOf(0) }

    fun preferredOfflineDestination(): DesktopDestination =
        if (downloads.isNotEmpty() || localSongs.isEmpty()) DesktopDestination.DOWNLOADS else DesktopDestination.LOCAL_MUSIC

    fun isOfflineCollection(collection: DesktopCollection?): Boolean =
        collection != null && visibleLocalPlaylists.any { it.id == collection.browseId }

    fun selectDestination(next: DesktopDestination) {
        val target = if (offlineMode && !next.offlineAvailable) preferredOfflineDestination() else next
        if (target == DesktopDestination.LIBRARY && libraryStale) {
            libraryStale = false
            reloadLibrary()
        }
        openedArtist = null
        openedCollection = null
        openedSubsonicLibrary = null
        homeMoodsAllOpen = false
        overlays.replay = false
        overlays.settingsPage = null
        selectedMoodGenre = null
        libraryShowAll = null
        if (target == DesktopDestination.SEARCH) searchFocusRequested = true
        if (target == DesktopDestination.LISTEN_NOW) {
            navHistory.clear()
            homeAutoRefreshCount++
        }
        destination = target
    }

    LaunchedEffect(offlineMode, visibleLocalPlaylists) {
        if (offlineMode) {
            val fallbackDest = preferredOfflineDestination()
            val activeCollection = openedCollection
            val offlineMatch = activeCollection?.let { col ->
                visibleLocalPlaylists.firstOrNull { it.id == col.browseId }
            }
            if (activeCollection != null && offlineMatch != null && activeCollection.songs != offlineMatch.songs) {
                openedCollection = activeCollection.copy(
                    subtitle = "Playlist • ${offlineMatch.songs.size} songs",
                    thumbnailUrl = offlineMatch.songs.firstOrNull()?.thumbnailUrl ?: activeCollection.thumbnailUrl,
                    songs = offlineMatch.songs,
                )
            }
            val onOnlineRoute = !destination.offlineAvailable ||
                openedArtist != null ||
                openedSubsonicLibrary != null ||
                (openedCollection != null && !isOfflineCollection(openedCollection)) ||
                homeMoodsAllOpen ||
                selectedMoodGenre != null ||
                libraryShowAll != null ||
                overlays.replay
            if (overlays.settingsPage != null) {
                if (!destination.offlineAvailable) destination = fallbackDest
            } else if (onOnlineRoute) {
                openedArtist = null
                openedCollection = null
                openedSubsonicLibrary = null
                homeMoodsAllOpen = false
                selectedMoodGenre = null
                libraryShowAll = null
                overlays.replay = false
                overlays.accounts = false
                destination = fallbackDest
            }
            navHistory.removeAll { entry ->
                !entry.destination.offlineAvailable ||
                    entry.artist != null ||
                    entry.subsonicLibrary != null ||
                    (entry.collection != null && !isOfflineCollection(entry.collection)) ||
                    entry.mood != null ||
                    entry.homeMoodsAll ||
                    entry.showAll != null ||
                    entry.replay
            }
        } else {
            val activeCollection = openedCollection
            if (activeCollection != null) {
                val fullLocal = playlists.firstOrNull { it.id == activeCollection.browseId }
                if (fullLocal != null && activeCollection.songs != fullLocal.songs) {
                    openedCollection = activeCollection.copy(
                        subtitle = "Playlist • ${fullLocal.songs.size} songs",
                        thumbnailUrl = fullLocal.songs.firstOrNull()?.thumbnailUrl ?: activeCollection.thumbnailUrl,
                        songs = fullLocal.songs,
                    )
                }
            }
            if (homeState is UiState.Error || homeState is UiState.Loading) {
                homeAutoRefreshCount++
            }
        }
    }

    LaunchedEffect(Unit) {
        DesktopExtensionAuth.completions.collect { verifiedId ->
            if (searchProviderId == verifiedId && query.isNotBlank()) {
                search()
            }
        }
    }

    fun selectSearchProvider(nextId: String) {
        val changed = searchProviderId != nextId
        searchProviderId = nextId
        if (destination != DesktopDestination.SEARCH || overlays.settingsPage != null) {
            selectDestination(DesktopDestination.SEARCH)
        } else {
            searchFocusRequested = true
        }
        if (changed) {
            if (query.isNotBlank()) {
                search()
            } else {
                searchCommitted = false
                searchError = null
                searchRows = emptyList()
            }
        }
    }

    val searchProviders = remember(sourceConfigs, searchExts) {
        val allAddonsOption = DesktopSearchProviderOption(
            id = "addons",
            displayName = DesktopStrings["d_search_addons", "Addons"],
            isAllAddons = true,
        )
        val addonProviders = sourceConfigs.inSourceOrder()
            .filter {
                it.enabled &&
                    it.kind.needsServer &&
                    it.kind != DesktopSourceKind.OPENSUBSONIC &&
                    it.isComplete
            }
            .map { config ->
                DesktopSearchProviderOption(
                    id = "addon:${config.id}",
                    displayName = config.displayName,
                    addon = config,
                )
            }
        val allOpenSubsonicLabel = DesktopStrings["d_search_opensubsonic", "OpenSubsonic"]
        val allOpenSubsonicOption = DesktopSearchProviderOption(
            id = "opensubsonic",
            displayName = allOpenSubsonicLabel,
            isAllOpenSubsonic = true,
        )
        val activeOpenSubsonic = sourceConfigs.inSourceOrder()
            .filter { it.enabled && it.kind == DesktopSourceKind.OPENSUBSONIC && it.isComplete }
        val openSubsonicProviders = if (
            activeOpenSubsonic.size == 1 &&
            activeOpenSubsonic.first().displayName.equals(allOpenSubsonicLabel, ignoreCase = true)
        ) {
            emptyList()
        } else {
            activeOpenSubsonic.map { config ->
                DesktopSearchProviderOption(
                    id = "opensubsonic:${config.id}",
                    displayName = config.displayName,
                    openSubsonic = config,
                )
            }
        }
        val extProviders = searchExts.map { ext ->
            DesktopSearchProviderOption(
                id = ext.id,
                displayName = ext.displayName,
                extension = ext,
            )
        }
        listOf(allAddonsOption) + addonProviders + listOf(allOpenSubsonicOption) + openSubsonicProviders + extProviders
    }
    LaunchedEffect(searchProviders) {
        if (searchProviderId != "youtube" && searchProviders.none { it.id == searchProviderId }) {
            searchProviderId = "youtube"
        }
    }
    LaunchedEffect(searchProviderId, searchProviders) {
        val selectedExt = searchProviders.firstOrNull { it.id == searchProviderId }?.extension ?: return@LaunchedEffect
        DesktopExtensionSource.verifyIfSessionMissing(selectedExt)
    }

    val activeSearchPlaceholder = remember(searchProviderId, searchProviders) {
        val providerName = searchProviders.firstOrNull { it.id == searchProviderId }?.displayName
        if (providerName != null) {
            "${DesktopStrings["search", "Search"]} · $providerName"
        } else {
            DesktopStrings["search", "Search"]
        }
    }

    // Settings' search and scroll outlive a visit to one of its pages, and start over each time
    // Settings itself is opened.
    var settingsSession by remember { mutableStateOf(0) }
    var settingsQuery by remember(settingsSession) { mutableStateOf("") }
    val settingsListState = remember(settingsSession) { LazyListState() }

    /** Settings in place of the page — from the sidebar, the account switcher or the tray. */
    fun openSettings() {
        overlays.nowPlaying = false
        if (overlays.settingsPage == null) settingsSession++
        overlays.settingsPage = DesktopSettingsPage.MAIN
    }

    /** The Library's folder rows: Liked Songs, the two folders this computer has, Spotify, and OpenSubsonic servers. */
    val libraryLinks = remember(spotifyCanvasCookie.isNotBlank(), sourceConfigs) {
        val subsonicLinks = sourceConfigs
            .filter { it.kind == DesktopSourceKind.OPENSUBSONIC && it.enabled && it.isComplete }
            .map { server ->
                val name = server.displayName
                val title = if (name.startsWith("Subsonic", ignoreCase = true) ||
                    name.startsWith("OpenSubsonic", ignoreCase = true)
                ) {
                    name
                } else {
                    "Subsonic · $name"
                }
                LibraryLink(
                    item = ShelfItem(
                        title = title,
                        subtitle = DesktopStrings["d_opensubsonic_source_subtitle", "OpenSubsonic server"],
                        thumbnailUrl = null,
                        videoId = null,
                        browseId = SUBSONIC_LIBRARY_PREFIX + server.id,
                    ),
                    icon = Icons.Rounded.Dns,
                )
            }
        listOfNotNull(
            LibraryLink(
                item = ShelfItem(
                    title = DesktopStrings["auto_liked", "Liked songs"],
                    subtitle = DesktopStrings["auto_playlist", "Auto playlist"],
                    thumbnailUrl = null,
                    videoId = null,
                    browseId = "VLLM",
                ),
                icon = Icons.Rounded.Favorite,
            ),
            LibraryLink(
                item = ShelfItem(
                    title = DesktopStrings["downloads", "Downloads"],
                    subtitle = DesktopStrings["downloaded_songs", "Downloaded songs"],
                    thumbnailUrl = null,
                    videoId = null,
                    browseId = LOCAL_DOWNLOADS_ID,
                ),
                icon = Icons.Rounded.Download,
            ),
            LibraryLink(
                item = ShelfItem(
                    title = DesktopStrings["local_music", "Local Music"],
                    subtitle = DesktopStrings["d_audio_files_on_this_computer", "Audio files on this computer"],
                    thumbnailUrl = null,
                    videoId = null,
                    browseId = LOCAL_MUSIC_ID,
                ),
                icon = Icons.Rounded.Folder,
            ),
            // As on the phone, only while signed in to Spotify in Account & integrations.
            LibraryLink(
                item = ShelfItem(
                    title = SPOTIFY_SHELF,
                    subtitle = DesktopStrings["spotify_library_subtitle", "Your playlists and Liked Songs"],
                    thumbnailUrl = null,
                    videoId = null,
                    browseId = SPOTIFY_LIBRARY_ID,
                ),
                icon = Icons.Rounded.Cloud,
                logo = SharedRes.drawable.spotify_logo,
            ).takeIf { spotifyCanvasCookie.isNotBlank() },
        ) + subsonicLinks
    }

    /** The Spotify account's playlists, as a Library grid; Liked Songs first, as on the phone. */
    fun openSpotifyLibrary() {
        libraryShowAll = HomeShelf(SPOTIFY_SHELF, emptyList())
        spotifyLibraryStatus = "Loading your Spotify playlists…"
        scope.launch {
            runCatching { SpotifyLibrary.playlists() }
                .onSuccess { found ->
                    spotifyLibraryStatus = null
                    if (libraryShowAll?.title == SPOTIFY_SHELF) {
                        libraryShowAll = HomeShelf(SPOTIFY_SHELF, found.map { it.toShelfItem() })
                    }
                }
                .onFailure {
                    DesktopTrackLog.log("spotify: playlists failed: ${it.message}")
                    spotifyLibraryStatus = "Could not load your Spotify playlists: ${it.message}"
                }
        }
    }

    /**
     * The Library's "On device" shelf: the playlists kept on this computer rather than on the
     * account — the desktop's counterpart of the phone's downloaded releases, and like them
     * reachable from nowhere else.
     */
    val libraryDeviceItems = remember(playlists) {
        playlists.map { playlist ->
            ShelfItem(
                title = playlist.title,
                subtitle = "Playlist • ${playlist.songs.size} songs",
                thumbnailUrl = playlist.songs.firstOrNull()?.thumbnailUrl,
                videoId = null,
                browseId = LOCAL_PLAYLIST_PREFIX + playlist.id,
            )
        }
    }

    /** A Library card: a folder is a page of this app's, a local playlist is opened from here. */
    fun openLibraryItem(item: ShelfItem) {
        val browseId = item.browseId.orEmpty()
        when {
            browseId == "VLLM" -> openLikedMusic()
            browseId == LOCAL_DOWNLOADS_ID -> selectDestination(DesktopDestination.DOWNLOADS)
            browseId == LOCAL_MUSIC_ID -> selectDestination(DesktopDestination.LOCAL_MUSIC)
            browseId == SPOTIFY_LIBRARY_ID -> openSpotifyLibrary()
            browseId.startsWith(SUBSONIC_LIBRARY_PREFIX) ->
                openSubsonicLibrary(browseId.removePrefix(SUBSONIC_LIBRARY_PREFIX), item.title)
            // Spotify's tracks fill in below, as they are read and matched.
            browseId.startsWith(SPOTIFY_PAGE_PREFIX) -> showCollection(
                DesktopCollection(
                    browseId = browseId,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = BrowseType.PLAYLIST,
                    songs = emptyList(),
                    loading = true,
                ),
            )
            browseId.startsWith(LOCAL_PLAYLIST_PREFIX) ->
                playlists.firstOrNull { it.id == browseId.removePrefix(LOCAL_PLAYLIST_PREFIX) }?.let(::openPlaylist)
            else -> openShelfItem(item)
        }
    }

    /**
     * Adds shelves to the page as they arrive, skipping any heading already on it and any shelf
     * that repeats one's releases — the phone's `publishHomeShelves`. Recently Played is
     * [prepend]ed and replaces any stale copy the core feed carried.
     */
    fun publishHomeShelves(shelves: List<HomeShelf>, prepend: Boolean = false) {
        val existing = (homeState as? UiState.Success)?.data.orEmpty()
        if (prepend) {
            val replacing = shelves.map { it.title.lowercase() }.toSet()
            homeSeenTitles.addAll(replacing)
            homeState = UiState.Success(shelves + existing.filterNot { it.title.lowercase() in replacing })
            return
        }
        val added = shelves.withoutRepeatsOf(existing)
            .filter { it.items.isNotEmpty() && homeSeenTitles.add(it.title.lowercase()) }
        if (added.isNotEmpty()) homeState = UiState.Success(existing + added)
    }

    /**
     * The phone's Home: the core feed, the account's own Recently Played at its head, and the
     * supplementary browse feeds, all asked for at once and laid down as each lands. Signed out
     * there is no Recently Played to ask for, which is also how the phone has it.
     */
    fun loadHome(chip: HomeChip? = selectedHomeChip) {
        val generation = ++homeGeneration
        val signedIn = DesktopYouTubeAuth.isSignedIn
        homeIdentity = "$signedIn/${DesktopAccounts.activeAccountId()}"
        selectedHomeChip = chip
        homeState = UiState.Loading
        homeContinuation = null
        homeSeenTitles.clear()
        homeLoadingMore = false
        homeRecentsLoading = youtubeSourceEnabled && signedIn && chip == null
        scope.launch {
            if (youtubeSourceEnabled) {
                launch {
                    DesktopSearchClient.home(chip?.params).fold(
                        onSuccess = { feed ->
                            if (generation != homeGeneration) return@fold
                            homeContinuation = feed.continuation
                            if (chip == null && feed.chips.isNotEmpty()) {
                                homeChips = feed.chips
                            }
                            publishHomeShelves(feed.shelves)
                        },
                        onFailure = {
                            if (generation == homeGeneration && homeState !is UiState.Success) {
                                homeState = UiState.Error(it.message ?: "Could not load Home")
                            }
                        },
                    )
                }
                if (signedIn && chip == null) {
                    launch {
                        YtMusicRepository.homeRecentlyPlayed()
                            .onSuccess { shelf ->
                                if (generation != homeGeneration) return@onSuccess
                                homeRecentsLoading = false
                                shelf?.let { publishHomeShelves(listOf(it), prepend = true) }
                            }
                            .onFailure { if (generation == homeGeneration) homeRecentsLoading = false }
                    }
                }
                if (chip == null) {
                    DesktopSearchClient.HOME_SUPPLEMENT_BROWSE_IDS.forEach { browseId ->
                        launch {
                            DesktopSearchClient.homeSupplement(browseId).onSuccess { shelves ->
                                if (generation == homeGeneration) publishHomeShelves(shelves)
                            }
                        }
                    }
                }
            }
            if (chip == null) {
                launch {
                    val extShelves = async { DesktopExtensionSource.fetchHomeShelves() }
                    val subsonicShelves = async { DesktopOpenSubsonic.fetchHomeShelves() }
                    val combined = subsonicShelves.await() + extShelves.await()
                    if (generation != homeGeneration) return@launch
                    if (combined.isNotEmpty()) {
                        publishHomeShelves(combined)
                    } else if (!youtubeSourceEnabled && homeState !is UiState.Success) {
                        homeState = UiState.Error("YouTube Music is disabled")
                    }
                }
            } else if (!youtubeSourceEnabled && homeState !is UiState.Success) {
                homeState = UiState.Error("YouTube Music is disabled")
            }
        }
    }

    /** The next page of the core feed, as the list nears its end; a no-op once it has run dry. */
    fun loadMoreHome() {
        val token = homeContinuation ?: return
        if (homeLoadingMore || homeState !is UiState.Success) return
        val generation = homeGeneration
        homeLoadingMore = true
        scope.launch {
            DesktopSearchClient.moreHome(token).fold(
                onSuccess = { feed ->
                    if (generation != homeGeneration) return@fold
                    val before = homeSeenTitles.size
                    publishHomeShelves(feed.shelves)
                    // A page with nothing new is the feed looping back on itself, not running dry.
                    homeContinuation = feed.continuation.takeIf { homeSeenTitles.size > before }
                },
                onFailure = { homeContinuation = null },
            )
            homeLoadingMore = false
        }
    }

    suspend fun loadMixes() {
        if (!youtubeSourceEnabled) {
            mixesState = UiState.Error("YouTube Music is disabled")
            return
        }
        val identity = "$youtubeSignedIn/${DesktopAccounts.activeAccountId()}/${DesktopAccounts.activeProfileId()}"
        mixesIdentity = identity
        if (!youtubeSignedIn) {
            mixesState = UiState.Success(emptyList())
            return
        }
        mixesState = UiState.Loading
        DesktopSearchClient.mixedForYouKeyed().fold(
            onSuccess = { mixes ->
                mixesState = UiState.Success(mixes)
            },
            onFailure = { err ->
                mixesState = UiState.Error(err.message ?: DesktopStrings["couldnt_load_tracks", "Could not load these tracks"])
            },
        )
    }

    LaunchedEffect(destination, mixesReloads, youtubeSignedIn, activeAccountId, activeProfileId) {
        val identity = "$youtubeSignedIn/$activeAccountId/$activeProfileId"
        if (mixesIdentity != null && mixesIdentity != identity) {
            mixesState = UiState.Loading
        }
        if (destination == DesktopDestination.RADIO &&
            (mixesState is UiState.Loading || mixesIdentity != identity || mixesReloads > 0)
        ) {
            loadMixes()
        }
    }

    fun currentTopPicksSlot(): String {
        val now = java.time.LocalDateTime.now()
        return "${now.toLocalDate()}T%02d".format(now.hour)
    }

    fun loadTopPicks(shelves: List<HomeShelf>, rebuild: Boolean = false) {
        val listenerKey = if (youtubeSignedIn) DesktopAccounts.activeAccountId() else null
        val identity = "$youtubeSignedIn/${DesktopAccounts.activeAccountId()}"
        val slot = currentTopPicksSlot()
        if (!rebuild && topPicksIdentity == identity && topPicksSlotShown == slot && topPicks != null) return
        topPicksJob?.cancel()
        topPicksIdentity = identity
        topPicksJob = scope.launch {
            val cacheFile = DesktopAnalysisRuntime.analysisHome().parentFile.resolve("top_picks.json")
            val stored = withContext(Dispatchers.IO) {
                runCatching { cacheFile.takeIf { it.exists() }?.readText() }.getOrNull()?.let(TopPicks::decode)
            }?.takeIf { it.listener == listenerKey && it.picks.isNotEmpty() }
            stored?.let { AppleArtistPhotos.seed(it.photos) }
            if (stored != null) {
                topPicks = stored.picks
                topPicksSlotShown = stored.day
            } else if (!rebuild) {
                topPicks = null
            }
            if (!rebuild && stored?.day == slot) {
                topPicksLoading = false
                return@launch
            }
            topPicksLoading = topPicks == null
            val month = withContext(Dispatchers.IO) {
                runCatching { DesktopListeningStats.summary(DesktopReplayPeriod.THIS_MONTH) }.getOrNull()
            }
            val localTaste = if (month != null) {
                TopPicks.LocalTaste(
                    artists = month.artists.take(10).map { ArtistRef(name = it.title, browseId = it.browseId) },
                    songs = month.songs.take(5).map { it.song },
                    genres = emptyList(),
                )
            } else {
                TopPicks.LocalTaste()
            }
            val built = runCatching {
                TopPicks.build(
                    homeShelves = shelves,
                    local = localTaste,
                    affinity = stored?.affinity.orEmpty(),
                    recent = stored?.recent.orEmpty(),
                )
            }.getOrNull()?.takeIf { it.picks.isNotEmpty() }
            topPicksLoading = false
            if (built == null) {
                if (topPicks == null) topPicks = emptyList()
                return@launch
            }
            topPicks = built.picks
            topPicksSlotShown = slot
            withContext(Dispatchers.IO) {
                runCatching {
                    cacheFile.parentFile?.mkdirs()
                    cacheFile.writeText(
                        TopPicks.encode(
                            TopPicks.Stored(
                                listener = listenerKey,
                                day = slot,
                                picks = built.picks,
                                photos = AppleArtistPhotos.snapshot(),
                                affinity = built.affinity,
                                recent = built.recent,
                            ),
                        ),
                    )
                }
            }
        }
    }

    LaunchedEffect(homeState, youtubeSignedIn, activeAccountId) {
        val shelves = (homeState as? UiState.Success)?.data ?: return@LaunchedEffect
        loadTopPicks(shelves)
    }

    fun openTopPick(pick: TopPick, label: String) {
        val browseId = pick.browseId
        if (pick.kind == TopPickKind.LATEST_RELEASE && browseId != null) {
            openCollection(
                browseId = browseId,
                fallback = BrowseItem(
                    browseId = browseId,
                    title = pick.title,
                    subtitle = pick.artistName.orEmpty(),
                    thumbnailUrl = pick.images.firstOrNull(),
                    type = BrowseType.ALBUM,
                ),
            )
            return
        }
        if (partyTrackChangeBlocked()) return
        scope.launch {
            val songs = TopPicks.queue(pick).getOrNull().orEmpty()
            if (songs.isEmpty()) {
                DesktopPlayerHost.showMessage(
                    DesktopStrings["couldnt_load_tracks", "Could not load these tracks"],
                )
                return@launch
            }
            if (partyTrackChangeBlocked()) return@launch
            val sourceId = pick.watch?.playlistId ?: pick.mood?.name
            val station = songs.map {
                canonicalSong(it).copy(
                    radioName = label,
                    playbackSource = label,
                    playbackSourceType = PlaybackSourceType.HOME,
                    playbackSourceId = sourceId,
                )
            }
            playSongs(station, 0, DesktopQueueSource(label, PlaybackSourceType.HOME, sourceId))
        }
    }

    fun playMood(mood: TopPickMood, title: String) {
        val hints = topPicks?.firstOrNull { it.kind == TopPickKind.MOOD }?.hints
        openTopPick(
            if (hints != null) TopPicks.moodStation(mood, hints) else TopPicks.moodStation(mood),
            title,
        )
    }

    // The tray icon speaks StatusNotifierItem rather than going through AWT, which only implements
    // the XEmbed tray a Wayland session does not have.
    val tray = remember {
        DesktopStatusNotifierController(
            // Clicking the icon is how the window comes back once it has been closed to the tray,
            // so it has to raise the window before it does anything inside it.
            onActivate = {
                DesktopWindowVisibility.show()
                overlays.nowPlaying = true
            },
            onPlayPause = { if (selectedSong != null) togglePlayPauseFromUser() },
        )
    }
    DisposableEffect(tray, trayIconEnabled) {
        if (trayIconEnabled) tray.start()
        onDispose { tray.stop() }
    }
    val miniPlayerOpen by DesktopMiniPlayer.open.collectAsState()
    // Deliberately not a key on the effect above.
    DisposableEffect(trayIconEnabled, closeToTray, miniPlayerOpen) {
        // Keep audio running when closing the main window if either close-to-tray is active
        // or the Compact Mini Player is open (it provides an expand button back to main).
        DesktopWindowVisibility.keepRunningWhenClosed = (trayIconEnabled && closeToTray) || miniPlayerOpen
        onDispose { DesktopWindowVisibility.keepRunningWhenClosed = false }
    }
    LaunchedEffect(tray, trayIconEnabled) {
        if (!trayIconEnabled) return@LaunchedEffect
        // The logo travels to the tray as pixels: a themed icon name would be whatever the user's
        // theme draws for a generic music player.
        runCatching { Res.readBytes("drawable/logo.svg") }.onSuccess(tray::setIcon)
    }
    LaunchedEffect(tray) {
        DesktopTrayMenu.bind(
            onPlayPause = { if (selectedSong != null) togglePlayPauseFromUser() },
            onNext = ::playNext,
            onPrevious = ::playPrevious,
            onOpenPlayer = {
                DesktopWindowVisibility.show()
                overlays.nowPlaying = true
            },
            onToggleMiniPlayer = DesktopMiniPlayer::toggle,
            onOpenSettings = {
                DesktopWindowVisibility.show()
                openSettings()
            },
            onQuit = {
                DesktopAppLifecycle.quit()
            },
        )
        DesktopSingleInstance.bindUiActions(
            onShow = { DesktopWindowVisibility.show() },
            onAction = { cmd ->
                DesktopSingleInstance.runOnUiThread {
                    when (cmd) {
                        "--play-pause" -> if (selectedSong != null) togglePlayPauseFromUser()
                        "--next" -> playNext()
                        "--previous" -> playPrevious()
                        else -> DesktopWindowVisibility.show()
                    }
                }
            },
            onDeepLink = { link ->
                DesktopSingleInstance.runOnUiThread {
                    DesktopWindowVisibility.show()
                    DesktopTrackLog.log("deep link received: $link")
                    when (link) {
                        is DesktopDeepLink.Track -> {
                            scope.launch {
                                val resolvedSong = if (!link.videoId.isNullOrBlank()) {
                                    val fetched = withContext(Dispatchers.IO) {
                                        DesktopSearchClient.trackLinks(link.videoId).getOrNull()
                                    }
                                    fetched ?: Song(
                                        videoId = link.videoId,
                                        title = link.title ?: "Shared Track",
                                        artist = link.artist.orEmpty(),
                                        thumbnailUrl = "https://i.ytimg.com/vi/${link.videoId}/hqdefault.jpg",
                                    )
                                } else {
                                    val q = listOfNotNull(link.artist, link.title).joinToString(" ").trim()
                                    val found = if (q.isNotEmpty()) {
                                        withContext(Dispatchers.IO) {
                                            DesktopSearchClient.search(q, SearchFilter.SONGS).getOrNull()
                                                ?.firstNotNullOfOrNull { (it as? SearchResult.Track)?.song }
                                        }
                                    } else {
                                        null
                                    }
                                    if (found == null && q.isNotEmpty()) {
                                        DesktopSingleInstance.runOnUiThread {
                                            overlays.nowPlaying = false
                                            overlays.settingsPage = null
                                            editQuery(q)
                                            selectDestination(DesktopDestination.SEARCH)
                                            search()
                                        }
                                        return@launch
                                    }
                                    found
                                } ?: return@launch
                                DesktopSingleInstance.runOnUiThread {
                                    overlays.settingsPage = null
                                    // Open track ready to play without auto-playing (Option A).
                                    playSong(resolvedSong, startPlaying = false)
                                    overlays.nowPlaying = true
                                }
                            }
                        }
                        is DesktopDeepLink.Playlist -> {
                            val browseId = "VL${link.playlistId.removePrefix("VL")}"
                            overlays.nowPlaying = false
                            overlays.settingsPage = null
                            openCollection(
                                browseId = browseId,
                                fallback = BrowseItem(
                                    browseId = browseId,
                                    title = link.title ?: DesktopStrings["playlist", "Playlist"],
                                    subtitle = "",
                                    thumbnailUrl = null,
                                    type = BrowseType.PLAYLIST,
                                ),
                            )
                        }
                        is DesktopDeepLink.Album -> {
                            overlays.nowPlaying = false
                            overlays.settingsPage = null
                            openCollection(
                                browseId = link.browseId,
                                fallback = BrowseItem(
                                    browseId = link.browseId,
                                    title = link.title ?: DesktopStrings["album", "Album"],
                                    subtitle = link.artist.orEmpty(),
                                    thumbnailUrl = null,
                                    type = BrowseType.ALBUM,
                                ),
                            )
                        }
                        is DesktopDeepLink.Artist -> {
                            overlays.nowPlaying = false
                            overlays.settingsPage = null
                            openArtist(link.browseId, link.name ?: DesktopStrings["artist", "Artist"])
                        }
                        is DesktopDeepLink.Party -> {
                            overlays.nowPlaying = false
                            overlays.settingsPage = null
                            overlays.listenTogether = true
                            scope.launch {
                                link.serverUrl?.let { srv ->
                                    val normalized = DesktopListenTogether.normalizeServerUrl(srv).getOrNull()
                                    if (!normalized.isNullOrBlank()) {
                                        if (normalized.equals(DesktopListenTogether.builtinServerUrl, ignoreCase = true)) {
                                            DesktopListenTogether.setPartyMode(DesktopListenTogether.PartyMode.QUICK)
                                        } else {
                                            DesktopListenTogether.setPartyMode(DesktopListenTogether.PartyMode.CUSTOM)
                                            DesktopListenTogether.setCustomSubMode(DesktopListenTogether.CustomSubMode.CLOUD)
                                            DesktopListenTogether.setCustomServerUrl(normalized)
                                        }
                                    }
                                }
                                DesktopListenTogether.joinParty(link.code).onFailure { err ->
                                    DesktopPlayerHost.messages.value = err.message ?: "Could not join party ${link.code}"
                                }
                            }
                        }
                    }
                }
            },
        )
    }
    // Publish OS media controls (MPRIS / Windows SMTC), scrobbling, and tray state directly from
    // playbackEngine.state so updates keep flowing even when the main window is closed to tray.
    val mediaOptionsFlow = remember { MutableStateFlow(Triple(shuffle, repeatMode, playbackSpeed)) }
    SideEffect { mediaOptionsHolder[0] = mediaOptionsFlow }
    val trayFallbackSongFlow = remember { MutableStateFlow(selectedSong) }
    SideEffect {
        mediaOptionsFlow.value = Triple(shuffle, repeatMode, playbackSpeed)
        trayFallbackSongFlow.value = selectedSong
    }
    DisposableEffect(playbackEngine, mprisController, tray) {
        DesktopAppLifecycle.bindCleanup {
            runCatching { DesktopNetworkMonitor.shutdown() }
            runCatching { tray.stop() }
            runCatching { mprisController.stop() }
            runCatching { playbackEngine.shutdown(timeoutMs = 450) }
            runCatching { DesktopWindowsMedia.stop() }
        }
        val syncSupervisor = SupervisorJob()
        val syncScope = CoroutineScope(syncSupervisor + Dispatchers.Default)
        syncScope.launch {
            var lastMprisKey: List<Any?>? = null
            var lastMediaKey: List<Any?>? = null
            var lastTrayKey: Pair<String?, Boolean>? = null
            combine(
                playbackEngine.state,
                mediaOptionsFlow,
                trayFallbackSongFlow,
            ) { state, options, fallbackSong ->
                Triple(state, options, fallbackSong)
            }.collect { (state, options, fallbackSong) ->
                val (curShuffle, curRepeat, curSpeed) = options
                val mprisKey = listOf(
                    state.song?.videoId,
                    state.song?.title,
                    state.song?.artist,
                    state.song?.albumName,
                    state.song?.thumbnailUrl,
                    state.isPlaying,
                    state.durationMs,
                    state.volume,
                    state.error,
                    curShuffle,
                    curRepeat,
                    curSpeed,
                )
                if (mprisKey != lastMprisKey) {
                    lastMprisKey = mprisKey
                    mprisController.update(
                        playback = state,
                        shuffle = curShuffle,
                        loopStatus = when (curRepeat) {
                            DesktopRepeatMode.OFF -> "None"
                            DesktopRepeatMode.ALL -> "Playlist"
                            DesktopRepeatMode.ONE -> "Track"
                        },
                        rate = curSpeed.toDouble(),
                    )
                }
                val mediaKey = listOf(
                    state.song?.videoId,
                    state.song?.title,
                    state.song?.artist,
                    state.song?.thumbnailUrl,
                    state.isPlaying,
                    state.durationMs,
                )
                if (mediaKey != lastMediaKey) {
                    lastMediaKey = mediaKey
                    DesktopScrobbling.onPlaybackStateChanged(state)
                    DesktopWindowsMedia.publish(state)
                }
                val traySong = state.song ?: fallbackSong
                val title = traySong?.let { "${it.title} — ${it.artist}" }
                val trayKey = title to state.isPlaying
                if (trayKey != lastTrayKey) {
                    lastTrayKey = trayKey
                    tray.update(title = title, isPlaying = state.isPlaying)
                    DesktopTrayMenu.publish(title = title, playing = state.isPlaying)
                }
            }
        }
        onDispose {
            DesktopAppLifecycle.unbindCleanup()
            syncSupervisor.cancel()
        }
    }

    // Warm up the Automix analyser only when Automix is actually turned on.
    LaunchedEffect(automix) {
        if (!automix) return@LaunchedEffect
        delay(1_500L)
        withContext(Dispatchers.IO) { DesktopAnalysisRuntime.ensureStarted() }
    }

    suspend fun syncDownloadsWithDisk(): List<Song> {
        val current = downloads
        val onDisk = withContext(Dispatchers.IO) { DesktopDownloadManager.verified(current) }
        if (onDisk != current) {
            if (onDisk.size != current.size) {
                DesktopTrackLog.log(
                    "downloads: ${current.size - onDisk.size} recorded file(s) are gone; forgetting them",
                )
            }
            downloads = onDisk
            withContext(Dispatchers.IO) { persistence.saveDownloads(onDisk) }
        }
        return onDisk
    }

    LaunchedEffect(Unit) {
        DesktopHorizontalScroll.install()
        // Start fetching Home immediately without blocking on disk download verification or local music scanning.
        loadHome()
        launch {
            val onDisk = syncDownloadsWithDisk()
            localSongs = withContext(Dispatchers.IO) { DesktopLocalMusic.scan(onDisk) }
            delay(1_500L)
            withContext(Dispatchers.IO) { DesktopDownloadManager.prefetchArtworkForDownloads(onDisk) }
        }
    }

    LaunchedEffect(homeAutoRefreshCount) {
        if (homeAutoRefreshCount == 0) return@LaunchedEffect
        homeListState.scrollToItem(0)
        loadHome()
    }

    // The feed is the account's: signing in, out or across to another channel is a different Home,
    // and Recently Played only exists with an account behind it.
    LaunchedEffect(youtubeSignedIn, activeAccountId) {
        val identity = "${DesktopYouTubeAuth.isSignedIn}/${DesktopAccounts.activeAccountId()}"
        if (homeIdentity != null && identity != homeIdentity) loadHome()
    }
    val openSubsonicHomeKey = remember(sourceConfigs) {
        sourceConfigs.filter { it.kind == DesktopSourceKind.OPENSUBSONIC }
            .joinToString("|") { "${it.id}:${it.enabled}:${it.baseUrl}:${it.username}:${it.useLegacyAuth}:${it.label}" }
    }
    var lastOpenSubsonicHomeKey by remember { mutableStateOf(openSubsonicHomeKey) }
    LaunchedEffect(openSubsonicHomeKey) {
        if (openSubsonicHomeKey != lastOpenSubsonicHomeKey) {
            lastOpenSubsonicHomeKey = openSubsonicHomeKey
            subsonicLibraryCache.clear()
            openedSubsonicLibrary?.let { open ->
                val stillActive = sourceConfigs.any {
                    it.id == open.sourceId &&
                        it.kind == DesktopSourceKind.OPENSUBSONIC &&
                        it.enabled &&
                        it.isComplete
                }
                if (stillActive) {
                    subsonicLibraryState = UiState.Loading
                    subsonicLibraryReloads++
                } else {
                    openedSubsonicLibrary = null
                }
            }
            loadHome()
        }
    }

    // The mark on a downloaded row, for the shared pages.
    LaunchedEffect(downloads) {
        DesktopAppUiHost.downloaded.value = downloads.mapTo(HashSet(), Song::videoId)
    }

    // What reached disk goes into the library's own record, which is what the Downloads page and
    // every row's tick read from.
    LaunchedEffect(Unit) {
        DesktopDownloadQueue.finished.collect { saved ->
            downloads = (listOf(saved) + downloads.filterNot { it.videoId == saved.videoId }).take(200)
            persistence.saveDownloadsAsync(downloads)
            localMusicRevision++
            launch(Dispatchers.IO) { DesktopDownloadManager.prefetchArtworkForDownloads(listOf(saved)) }
        }
    }

    // The charts are period-filtered at read time, so a different period is a different read.
    LaunchedEffect(replayPeriod) {
        replaySummary = withContext(Dispatchers.IO) { DesktopListeningStats.summary(replayPeriod) }
    }

    // Re-scanned when the filter or the folder changes, never on first composition.
    LaunchedEffect(localMusicRevision) {
        if (localMusicRevision == 0) return@LaunchedEffect
        val onDisk = syncDownloadsWithDisk()
        localSongs = withContext(Dispatchers.IO) { DesktopLocalMusic.scan(onDisk) }
        DesktopLocalMusicWatcher.restart()
    }

    // Re-sync Downloads whenever the Downloads or Local Music screen is opened.
    LaunchedEffect(destination) {
        if (destination == DesktopDestination.DOWNLOADS || destination == DesktopDestination.LOCAL_MUSIC) {
            val onDisk = syncDownloadsWithDisk()
            localSongs = withContext(Dispatchers.IO) { DesktopLocalMusic.scan(onDisk) }
        }
    }

    // A track dropped into or deleted from watched folders updates Downloads and Local Music live.
    LaunchedEffect(Unit) {
        DesktopLocalMusicWatcher.restart()
        DesktopLocalMusicWatcher.changes.collect {
            val onDisk = syncDownloadsWithDisk()
            localSongs = withContext(Dispatchers.IO) { DesktopLocalMusic.scan(onDisk) }
        }
    }

    suspend fun loadExplore() {
        if (!youtubeSourceEnabled) {
            exploreState = UiState.Error("YouTube Music is disabled")
            return
        }
        exploreState = UiState.Loading
        DesktopSearchClient.moodAndGenres().fold(
            onSuccess = { sections ->
                exploreState = if (sections.isEmpty()) {
                    UiState.Error("Nothing to explore right now")
                } else {
                    UiState.Success(sections)
                }
            },
            onFailure = { exploreState = UiState.Error(it.message ?: "Could not load Explore") },
        )
    }

    LaunchedEffect(destination, exploreReloads) {
        if (destination == DesktopDestination.EXPLORE &&
            (exploreState is UiState.Loading || exploreReloads > 0)
        ) {
            loadExplore()
        }
    }

    // Category buttons carry no artwork of their own, so a few are resolved at a time from the
    // shelves they open.
    LaunchedEffect(exploreState) {
        val sections = (exploreState as? UiState.Success)?.data ?: return@LaunchedEffect
        if (sections.all { section -> section.items.all { it.thumbnailUrl != null } }) return@LaunchedEffect
        val limiter = Semaphore(4)
        coroutineScope {
            sections.flatMap(MoodGenreSection::items)
                .filter { it.thumbnailUrl == null }
                .forEach { item ->
                    launch {
                        val artwork = limiter.withPermit {
                            DesktopSearchClient.moodGenreArtwork(item.browseId, item.params).getOrNull()
                        } ?: return@launch
                        val current = (exploreState as? UiState.Success)?.data ?: return@launch
                        exploreState = UiState.Success(
                            current.map { section ->
                                section.copy(
                                    items = section.items.map { entry ->
                                        if (entry.browseId == item.browseId && entry.params == item.params) {
                                            entry.copy(thumbnailUrl = artwork)
                                        } else {
                                            entry
                                        }
                                    },
                                )
                            },
                        )
                    }
                }
        }
    }

    /** The next page of the open collection, appended in place. */
    fun loadMoreCollectionSongs() {
        val collection = openedCollection ?: return
        val token = collection.continuation ?: return
        if (collectionLoadingMore) return
        collectionLoadingMore = true
        scope.launch {
            DesktopSearchClient.moreCollectionSongs(token, collection.songs.firstOrNull()?.artist)
                .onSuccess { (songs, next) ->
                    val current = openedCollection
                    if (current != null && current.browseId == collection.browseId) {
                        openedCollection = current.copy(
                            songs = (current.songs + songs).distinctBy(Song::videoId),
                            continuation = next,
                        )
                    }
                }
                .onFailure {
                    DesktopTrackLog.log("collection: no more rows for ${collection.browseId}: ${it.message}")
                    val current = openedCollection
                    if (current != null && current.browseId == collection.browseId) {
                        // Dropped rather than retried on scroll for ever: the trailing row is what
                        // asks, and leaving the token in place would have it ask again on every
                        // frame.
                        openedCollection = current.copy(continuation = null)
                    }
                }
            collectionLoadingMore = false
        }
    }

    fun renameOpenPlaylist(title: String) {
        val collection = openedCollection ?: return
        val local = playlists.firstOrNull { it.id == collection.browseId }
        if (local != null) {
            playlists = playlists.map { if (it.id == local.id) it.copy(title = title) else it }
            persistence.savePlaylistsAsync(playlists)
            openedCollection = openedCollection
                ?.takeIf { it.browseId == collection.browseId }
                ?.copy(title = title)
                ?: openedCollection
            closePlaylistDialogs()
            return
        }
        playlistBusy = true
        playlistError = null
        scope.launch {
            DesktopSearchClient.renamePlaylist(collection.playlistId, title)
                .onSuccess {
                    // Renamed in place as well as re-fetched: the page that ordered it is still on
                    // screen showing the old name, and the library reload behind it takes a moment.
                    openedCollection = openedCollection
                        ?.takeIf { it.browseId == collection.browseId }
                        ?.copy(title = title)
                        ?: openedCollection
                    editPlaylistShelf { items ->
                        items.map { if (it.browseId == collection.browseId) it.copy(title = title) else it }
                    }
                    closePlaylistDialogs()
                    libraryStale = true
                }
                .onFailure {
                    playlistBusy = false
                    playlistError = it.message ?: "Could not rename the playlist"
                }
        }
    }

    fun deleteOpenPlaylist() {
        val collection = openedCollection ?: return
        val local = playlists.firstOrNull { it.id == collection.browseId }
        if (local != null) {
            playlists = playlists.filterNot { it.id == local.id }
            persistence.savePlaylistsAsync(playlists)
            closePlaylistDialogs()
            if (openedCollection?.browseId == collection.browseId) {
                openedCollection = null
            }
            DesktopPlayerHost.showMessage(
                DesktopStrings.format("d_playlist_deleted", local.title),
            )
            return
        }
        playlistBusy = true
        playlistError = null
        scope.launch {
            DesktopSearchClient.deletePlaylist(collection.playlistId)
                .onSuccess {
                    val title = collection.title
                    closePlaylistDialogs()
                    // Its page is the one open, and a deleted playlist has nothing left to show.
                    if (openedCollection?.browseId == collection.browseId) openedCollection = null
                    editPlaylistShelf { items -> items.filterNot { it.browseId == collection.browseId } }
                    libraryStale = true
                    DesktopPlayerHost.showMessage(
                        DesktopStrings.format("d_playlist_deleted", title),
                    )
                }
                .onFailure {
                    playlistBusy = false
                    playlistError = it.message ?: "Could not delete the playlist"
                }
        }
    }

    /** Takes one row back out of the playlist it is being read in. */
    fun removeFromOpenPlaylist(song: Song, index: Int? = null) {
        val collection = openedCollection ?: return
        val local = playlists.firstOrNull { it.id == collection.browseId }
        if (local != null) {
            val removeIdx = when {
                index != null && index in local.songs.indices && local.songs[index].videoId == song.videoId -> index
                else -> local.songs.indexOfFirst { it.videoId == song.videoId }
            }
            if (removeIdx < 0) return
            val updatedSongs = local.songs.toMutableList().apply { removeAt(removeIdx) }
            playlists = playlists.map { if (it.id == local.id) it.copy(songs = updatedSongs) else it }
            persistence.savePlaylistsAsync(playlists)
            val current = openedCollection
            if (current != null && current.browseId == collection.browseId) {
                openedCollection = current.copy(
                    songs = updatedSongs,
                    subtitle = "Playlist • ${updatedSongs.size} songs",
                    thumbnailUrl = updatedSongs.firstOrNull()?.thumbnailUrl ?: current.thumbnailUrl,
                )
            }
            DesktopPlayerHost.showMessage(
                DesktopStrings.format(
                    "d_removed_from_playlist",
                    song.title,
                    fallback = "Removed \"%1\$s\" from playlist",
                ),
            )
            return
        }
        val setVideoId = song.setVideoId ?: return
        scope.launch {
            DesktopSearchClient.removeFromPlaylist(
                collection.playlistId,
                listOf(setVideoId to song.videoId),
            ).onSuccess {
                val current = openedCollection
                if (current != null && current.browseId == collection.browseId) {
                    val remaining = current.songs.filterNot { it.setVideoId == setVideoId }
                    openedCollection = current.copy(
                        songs = remaining,
                        subtitle = "Playlist • ${remaining.size} songs",
                    )
                }
                libraryStale = true
                DesktopPlayerHost.showMessage(
                    DesktopStrings.format(
                        "d_removed_from_playlist",
                        song.title,
                        fallback = "Removed \"%1\$s\" from playlist",
                    ),
                )
            }.onFailure {
                DesktopTrackLog.log("playlist: could not remove ${song.videoId}: ${it.message}")
            }
        }
    }

    /**
     * Sends a new order for the playlist being read. [original] and [reordered] are the same whole
     * list of entries — as it was and as the user left it — since a reorder is sent as moves relative
     * to neighbours and needs every entry to move against.
     */
    fun reorderOpenPlaylist(original: List<Song>, reordered: List<Song>) {
        val collection = openedCollection ?: return
        val local = playlists.firstOrNull { it.id == collection.browseId }
        if (local != null) {
            playlists = playlists.map { if (it.id == local.id) it.copy(songs = reordered) else it }
            persistence.savePlaylistsAsync(playlists)
            closePlaylistDialogs()
            val current = openedCollection
            if (current != null && current.browseId == collection.browseId) {
                openedCollection = current.copy(songs = reordered)
            }
            return
        }
        playlistBusy = true
        playlistError = null
        scope.launch {
            DesktopSearchClient.reorderPlaylist(
                collection.playlistId,
                current = original.mapNotNull { it.setVideoId },
                target = reordered.mapNotNull { it.setVideoId },
            ).onSuccess {
                val current = openedCollection
                if (current != null && current.browseId == collection.browseId) {
                    // The whole list arrived to be reordered, so the page now shows all of it and has
                    // no further page to ask for.
                    openedCollection = current.copy(songs = reordered, continuation = null)
                }
                closePlaylistDialogs()
                libraryStale = true
            }.onFailure {
                playlistBusy = false
                playlistError = it.message ?: "Could not reorder the playlist"
            }
        }
    }

    /**
     * The account's library, re-read whenever the session behind it changes — signing in, switching
     * channel, signing out.
     */
    LaunchedEffect(activeAccountId, activeProfileId, sessionRevision) {
        youtubeSignedIn = DesktopYouTubeAuth.isSignedIn
        if (!DesktopYouTubeAuth.isSignedIn) {
            libraryState = UiState.Success(LibraryPage(emptyList(), emptyList(), emptyList()))
            return@LaunchedEffect
        }
        libraryState = UiState.Loading
        DesktopSearchClient.library().fold(
            onSuccess = { page ->
                // The continuation is a job to run, not page state — it is consumed below.
                libraryState = UiState.Success(page.copy(likedContinuation = null))
                DesktopTrackLog.log(
                    "library: ${page.likedSongs.size} liked, ${page.librarySongs.size} added, " +
                        "shelves ${page.shelves.joinToString { "${it.title}=${it.items.size}" }}",
                )
                val fromAccount = page.likedSongs.mapTo(HashSet(), Song::videoId)
                if (!likedIds.containsAll(fromAccount)) {
                    likedIds = likedIds + fromAccount
                    // Off the drawing thread: an account with a long Liked Music writes a few tens
                    // of kilobytes through the preference store, and that is a disk flush.
                    withContext(Dispatchers.IO) { persistence.saveLikedIds(likedIds) }
                }
                // Liked Music is published to the tab a page budget deep; the rest is followed here
                // for its ids alone, so a liked track past the budget still reads as liked.
                // Tied to the account it was fetched for: the liked set is one shared map, and a
                // sync still running after a switch would seed it with a stranger's likes.
                val syncingFor = activeAccountId
                page.likedContinuation?.let { token ->
                    likedSyncJob?.cancel()
                    likedSyncJob = scope.launch {
                        val extra = HashSet<String>()
                        DesktopSearchClient.syncLikedIds(token, onIds = { ids -> extra += ids })
                        if (syncingFor != DesktopAccounts.activeAccountId()) return@launch
                        if (!likedIds.containsAll(extra)) {
                            likedIds = likedIds + extra
                            withContext(Dispatchers.IO) { persistence.saveLikedIds(likedIds) }
                            DesktopTrackLog.log("library: liked sync added ${extra.size} ids past the first pages")
                        }
                    }
                }
            },
            onFailure = { libraryState = UiState.Error(it.message ?: "Could not load your library") },
        )
        // A session refused mid-flight is dropped by the request itself, so the answer to "are we
        // signed in" is only settled once the call is over.
        val signedInAfter = DesktopYouTubeAuth.isSignedIn
        youtubeSignedIn = signedInAfter
        if (!signedInAfter && activeAccountId != null && autoResyncYouTube && !offlineMode) {
            scope.launch { resyncYouTubeAccount(reason = "library_auth_failure") }
        }
    }

    fun here() = DesktopNavEntry(
        destination = destination,
        artist = openedArtist,
        collection = openedCollection,
        subsonicLibrary = openedSubsonicLibrary,
        mood = selectedMoodGenre,
        homeMoodsAll = homeMoodsAllOpen,
        showAll = libraryShowAll,
        replay = overlays.replay,
        settings = overlays.settingsPage,
    )

    // Every move between places is a visit, however it was made — the sidebar, a card, a search
    // hit, the player's credits. The place left is what back returns to.
    LaunchedEffect(Unit) {
        var last: DesktopNavEntry? = null
        snapshotFlow { here() }.collect { now ->
            val before = last
            if (before != null && before.key != now.key) {
                if (navRestoring[0]) {
                    navRestoring[0] = false
                } else {
                    navHistory.add(before)
                    if (navHistory.size > NAV_HISTORY_LIMIT) navHistory.removeAt(0)
                }
            }
            // The newest copy of the same place, so an album that has paged in more tracks comes
            // back with them.
            last = now
        }
    }

    /** Back to the place before this one — the top bar's arrow, the mouse's back button, Alt+Left. */
    fun goBack() {
        var entry = navHistory.removeLastOrNull() ?: return
        while (offlineMode && (
                !entry.destination.offlineAvailable ||
                    entry.artist != null ||
                    entry.subsonicLibrary != null ||
                    (entry.collection != null && !isOfflineCollection(entry.collection)) ||
                    entry.mood != null ||
                    entry.homeMoodsAll ||
                    entry.showAll != null ||
                    entry.replay
                )
        ) {
            entry = navHistory.removeLastOrNull() ?: return
        }
        if (entry.key == here().key) return
        navRestoring[0] = true
        destination = entry.destination
        overlays.replay = entry.replay
        overlays.settingsPage = entry.settings
        homeMoodsAllOpen = entry.homeMoodsAll
        collectionError = null
        openedCollection = entry.collection
        libraryShowAll = entry.showAll
        if (entry.subsonicLibrary != openedSubsonicLibrary) {
            openedSubsonicLibrary = entry.subsonicLibrary
            val restored = entry.subsonicLibrary
            if (restored != null) {
                val cacheKey = "${restored.sourceId}::${subsonicLibraryFolderId.orEmpty()}"
                val cached = subsonicLibraryCache[cacheKey]
                if (cached != null) {
                    subsonicLibraryState = UiState.Success(cached)
                } else {
                    subsonicLibraryState = UiState.Loading
                    subsonicLibraryReloads++
                }
            }
        }
        if (entry.mood != selectedMoodGenre) {
            selectedMoodGenre = entry.mood
            moodGenreShelves = UiState.Loading
        }
        if (entry.artist != openedArtist) {
            openedArtist = entry.artist
            if (entry.artist != null) {
                artistState = UiState.Loading
                artistReloads++
            }
        }
        if (entry.destination == DesktopDestination.LISTEN_NOW &&
            entry.artist == null &&
            entry.collection == null &&
            entry.subsonicLibrary == null &&
            entry.mood == null &&
            !entry.homeMoodsAll &&
            entry.showAll == null &&
            entry.settings == null &&
            !entry.replay
        ) {
            navHistory.clear()
        }
    }

    /** Refreshes the content of the currently active view or page. */
    fun refreshCurrentPage() {
        when {
            openedArtist != null -> {
                artistState = UiState.Loading
                artistReloads++
            }
            openedCollection != null -> {
                openedCollection = openedCollection?.copy(loading = true)
                collectionError = null
                collectionReloads++
            }
            destination == DesktopDestination.EXPLORE && selectedMoodGenre != null -> {
                moodGenreShelves = UiState.Loading
                moodGenreReloads++
            }
            destination == DesktopDestination.EXPLORE -> {
                exploreState = UiState.Loading
                exploreReloads++
            }
            destination == DesktopDestination.RADIO -> {
                mixesState = UiState.Loading
                mixesReloads++
            }
            destination == DesktopDestination.LISTEN_NOW -> {
                loadHome()
            }
            destination == DesktopDestination.LIBRARY -> {
                reloadLibrary()
            }
            destination == DesktopDestination.SEARCH -> {
                if (query.isNotBlank()) search()
            }
            destination == DesktopDestination.HISTORY -> {
                history = persistence.history()
                if (youtubeSignedIn) {
                    scope.launch { DesktopSearchClient.history().onSuccess { remoteHistory = it } }
                }
            }
        }
    }

    fun openMoodGenre(item: MoodGenre) {
        selectedMoodGenre = item
        moodGenreShelves = UiState.Loading
    }

    LaunchedEffect(selectedMoodGenre, moodGenreReloads) {
        val item = selectedMoodGenre ?: return@LaunchedEffect
        if (moodGenreShelves !is UiState.Loading) return@LaunchedEffect
        DesktopSearchClient.moodGenreShelves(item.browseId, item.params).fold(
            onSuccess = { shelves ->
                moodGenreShelves = if (shelves.isEmpty()) {
                    UiState.Error("Nothing to explore here yet")
                } else {
                    UiState.Success(shelves)
                }
            },
            onFailure = { moodGenreShelves = UiState.Error(it.message ?: "Could not load this category") },
        )
    }

    // The menu the shared player's "…" opens.
    var playerMenuOpen by remember(selectedSong?.videoId) { mutableStateOf(false) }
    // The player's own overflow (volume, the lyrics/output/queue row, the lyric
    // footer), raised from the song menu's "More…" and drawn by the shared
    // player. Held here so the desktop song menu can open it.
    val playerOverflowOpen = remember(selectedSong?.videoId) { mutableStateOf(false) }
    // Requests the song menu sends the player (switch lyrics/queue, translate),
    // flipped here and consumed by it, and the player's state mirrored back so the
    // menu's rows say what is on screen. Not keyed to the track: the player's own
    // panel and translation state outlive a skip, so copies recreated per track
    // would contradict it until it next changed.
    val playerQueueToggle = remember { mutableStateOf(false) }
    val playerQueueShowing = remember { mutableStateOf(false) }
    val playerTranslateToggle = remember { mutableStateOf(false) }
    val playerShowingTranslation = remember { mutableStateOf(false) }
    // Where the player's "…" is, in window coordinates, so its menu hangs off it.
    val playerMenuAnchor = remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var sidebarMinimized by remember { mutableStateOf(false) }
    val playerHaze = remember { HazeState() }
    val playerBackdrop = rememberDesktopLayerBackdrop(
        onDraw = {
            drawRect(Color.Black)
            drawContent()
        },
    )
    val sheetOrigin = remember { mutableStateOf(Offset.Zero) }

    /** The song menu's verbs for [song], as the player sheet offers them. */
    fun playerSongActions(song: Song) = DesktopSongActions(
        signedIn = youtubeSignedIn,
        disliked = song.videoId in dislikedIds,
        downloaded = downloads.any { it.videoId == song.videoId },
        downloadInProgress = song.videoId in downloadInProgress,
        sleepTimerMinutes = sleepTimerMinutes,
        sleepAfterTrack = sleepAfterTrack,
        onToggleDislike = ::toggleDislike,
        onAddToPlaylist = { playlistTarget = it },
        onDownload = ::downloadSong,
        onRemoveDownload = ::removeDownload,
        onStartRadio = ::startRadio,
        onPlayNext = ::playNext,
        onAddToQueue = ::addToQueue,
        // Both leave the player, the way opening a page from Android's sheet collapses it.
        onOpenAlbum = { id ->
            overlays.nowPlaying = false
            openAlbum(id)
        },
        onOpenArtist = { id ->
            overlays.nowPlaying = false
            openArtist(id, song.artist)
        },
        onSleepTimer = { minutes ->
            if (minutes == null) DesktopSleepTimer.cancel() else DesktopSleepTimer.start(minutes)
        },
        onSleepAfterTrack = { DesktopSleepTimer.startAfterTrack() },
        onShare = ::shareSong,
        onOpenDetails = { target ->
            overlays.songDetailTarget = target
        },
        onCopyLog = ::copyTrackLog,
    )

    // What the shared player reads as settings, kept in step with the window's own.
    SideEffect {
        DesktopPlayerSettings.animatedCanvas.value = animatedCanvas && mainWindowVisible
        DesktopPlayerSettings.fullBleedArtwork.value = fullBleedArtwork
        DesktopPlayerSettings.legacyMeshGradient.value = legacyMeshGradient
        DesktopPlayerSettings.playerTheme.value = if (legacyMeshGradient) com.music.bitchord.data.settings.PlayerTheme.LEGACY else com.music.bitchord.data.settings.PlayerTheme.DEFAULT
        DesktopPlayerSettings.lyricsBlur.value = lyricsBlur
        DesktopPlayerSettings.syncedLyrics.value = syncedLyrics
        DesktopPlayerSettings.showNerdStats.value = showNerdStats
        DesktopPlayerSettings.showBestPart.value = showBestPart
        DesktopPlayerSettings.showTotalDuration.value = showTotalDuration
        DesktopPlayerSettings.autoMixArtwork.value = DesktopPlayerSettings.autoMixArtwork.value.copy(
            artTransition = autoMixArtTransition,
            miniPlayerTransition = autoMixMiniArtTransition,
        )
        DesktopPlayerSettings.smartFadeEnabled.value = automix
        DesktopPlayerSettings.smartAnalysis.value = playback.smartAnalysis
        DesktopPlayerSettings.smartMixInProgress.value = playback.mixing
        DesktopPlayerSettings.smartTransitionWindow.value = playback.transitionWindow
        DesktopPlayerSettings.lyricsSourceOrder.value =
            DesktopLyricsClient.enabledSources(lyricsOrder, lyricsOn).mapNotNull(::lyricsSourceNamed)
        DesktopPlayerHost.setSoftwareVolume(volume)
        DesktopPlayerHost.onSoftwareVolumeChange = {
            volume = it
            persistence.saveString("volume", it.toString())
        }
    }

    // Keep persisted history/playlists synced with freshly probed local audio metadata.
    LaunchedEffect(localSongs) {
        val refreshedHistory = DesktopLocalMetadata.enrichWithLocalCatalog(history, localSongs)
        if (refreshedHistory != history) {
            history = refreshedHistory
            persistence.saveHistoryAsync(refreshedHistory)
        }
        val refreshedPlaylists = playlists.map { playlist ->
            val updatedSongs = DesktopLocalMetadata.enrichWithLocalCatalog(playlist.songs, localSongs)
            if (updatedSongs == playlist.songs) playlist else playlist.copy(songs = updatedSongs)
        }
        if (refreshedPlaylists != playlists) {
            playlists = refreshedPlaylists
            persistence.savePlaylistsAsync(refreshedPlaylists)
        }
    }

    // The engine's measured stream, as the player's quality badge and stats line read it.
    LaunchedEffect(playback.streamFormat, playback.streamSourceId) {
        val format = playback.streamFormat
        NerdStats.current.value = format?.nerdSnapshot(playback.streamSourceId)
        val played = playback.song
        if (played != null && format != null && format.isLossless) {
            val resolvedQuality = format.codecLabel ?: played.sourceQuality ?: "LOSSLESS"
            val resolvedHiRes = format.isHiRes
            val refreshedHistory = history.map { item ->
                if (item.videoId == played.videoId && (item.sourceHiRes != resolvedHiRes || item.sourceQuality.isNullOrBlank())) {
                    item.copy(
                        sourceQuality = item.sourceQuality ?: resolvedQuality,
                        sourceHiRes = resolvedHiRes,
                    )
                } else {
                    item
                }
            }
            if (refreshedHistory != history) {
                history = refreshedHistory
                persistence.saveHistoryAsync(refreshedHistory)
            }
        }
    }
    LaunchedEffect(playback.searchingBetter, selectedSong?.videoId) {
        NerdStats.racingLossless.value = selectedSong?.videoId
            ?.takeIf { playback.searchingBetter }
            ?.let(::setOf)
            .orEmpty()
    }
    LaunchedEffect(playback.streamFormat, playback.isPlaying, bitPerfectStatus) {
        DesktopPlayerHost.pipeline.value = playbackEngine.pipeline()
    }
    DesktopPlayerHost.pipelineDialog = { hazeState, playing, onDismiss ->
        DesktopAudioPipelineDialog(
            format = playback.streamFormat,
            sourceName = playback.streamSourceId?.let { id ->
                sourceConfigs.firstOrNull { it.id == id }?.displayName
            },
            pipeline = playbackEngine.pipeline(),
            isPlaying = playing || playback.isPlaying,
            hazeState = hazeState,
            onDismiss = onDismiss,
        )
    }

    // What the player and the lyrics column beside the page both read, worked out once for the two.
    val sharedLyrics = lyrics?.lines
    val sharedLyricsSource = remember(lyrics) { lyrics?.source?.let(::lyricsSourceNamed) }
    val sharedLyricsUnavailable = !lyricsLoading && sharedLyrics.isNullOrEmpty()
    val dacVolumeLevel by DesktopDacVolume.level.collectAsState()
    LaunchedEffect(playbackEngine) {
        DesktopMiniPlayer.bindEngine(playbackEngine)
    }
    LaunchedEffect(selectedSong?.videoId, sharedLyrics, lyricsOffsetMs) {
        DesktopMiniPlayer.updateLyrics(
            videoId = selectedSong?.videoId,
            lines = sharedLyrics,
            offsetMs = lyricsOffsetMs,
        )
    }
    val miniHwVol = if (bitPerfectStatus.active) dacVolumeLevel else null
    val miniMuteAvailable = !(bitPerfectStatus.active && miniHwVol == null)
    val miniMuted = (miniHwVol ?: volume) <= 0.001f
    val miniOutputLabel = if (bitPerfectStatus.active) "BIT-PERFECT" else null
    val miniLastPlayedId = (liveQueue.current ?: history.firstOrNull() ?: remoteHistory.firstOrNull())?.videoId
    LaunchedEffect(
        likedIds,
        shuffle,
        repeatMode,
        miniMuted,
        miniMuteAvailable,
        miniOutputLabel,
        miniLastPlayedId,
    ) {
        DesktopMiniPlayer.updatePlaybackOptions(
            likedIds = likedIds,
            shuffle = shuffle,
            repeatMode = repeatMode,
            isMuted = miniMuted,
            muteAvailable = miniMuteAvailable,
            outputLabel = miniOutputLabel,
        )
    }
    val providerStates = remember(lyricsOrder, lyricsOn, sharedLyricsSource, lyricsLoading) {
        DesktopLyricsClient.enabledSources(lyricsOrder, lyricsOn)
            .mapNotNull(::lyricsSourceNamed)
            .associateWith { source ->
                when {
                    source == sharedLyricsSource -> LyricsProviderState.FOUND
                    lyricsProviderResults.value[source] != null -> lyricsProviderResults.value.getValue(source)
                    lyricsLoading -> LyricsProviderState.FETCHING
                    else -> LyricsProviderState.NOT_FETCHED
                }
            }
    }

    // Every provider the song menu's lyrics drawer lists — all of them, in the
    // saved order, not just the enabled ones — each carrying what its last race
    // turned up so the row can read "Found", "Not found" or "Searching…". The
    // winner is the one the sheet shows now.
    val menuLyricsProviders = remember(
        lyricsOrder,
        lyricsOn,
        lyricsOnly,
        lyricsLoading,
        lyrics?.source,
        lyricsProviderResults.value,
    ) {
        val currentLabel = lyrics?.source
        val asked = lyricsOnly?.let { listOf(it) } ?: DesktopLyricsClient.enabledSources(lyricsOrder, lyricsOn)
        lyricsOrder.map { label ->
            val source = lyricsSourceNamed(label)
            val state = when {
                label == currentLabel -> LyricsProviderState.FOUND
                source != null && lyricsProviderResults.value[source] != null -> lyricsProviderResults.value.getValue(source)
                lyricsLoading && label in asked -> LyricsProviderState.FETCHING
                else -> LyricsProviderState.NOT_FETCHED
            }
            DesktopLyricsProviderRow(label, state, label == currentLabel)
        }
    }

    // The queue's edits, for the player's queue and the queue column alike.
    fun removeFromQueue(at: Int) {
        if (DesktopListenTogether.state.value.controlsLocked) return
        val edited = liveQueue.removeAt(at)
        if (edited !== liveQueue) {
            liveQueue = edited
            saveQueue()
            partySyncHolder[0]?.onLocalIntent()
        }
    }

    fun removeEntriesFromQueue(identities: List<QueueEntryIdentity>) {
        if (DesktopListenTogether.state.value.controlsLocked || identities.isEmpty()) return
        val currentSongs = liveQueue.songs
        val currentIndex = liveQueue.index
        val toRemoveIndices = mutableSetOf<Int>()
        for (identity in identities) {
            var ordinalCount = 0
            for (i in currentSongs.indices) {
                if (i == currentIndex) continue
                val s = currentSongs[i]
                if (s.videoId == identity.mediaId && (identity.queueEntryId == null || s.queueEntryId == identity.queueEntryId)) {
                    if (ordinalCount == identity.occurrence) {
                        toRemoveIndices.add(i)
                        break
                    }
                    ordinalCount++
                }
            }
        }
        if (toRemoveIndices.isNotEmpty()) {
            val newSongs = currentSongs.filterIndexed { index, _ -> index !in toRemoveIndices }
            val newIndex = if (currentIndex in currentSongs.indices) {
                val removedBefore = toRemoveIndices.count { it < currentIndex }
                (currentIndex - removedBefore).coerceIn(0, (newSongs.size - 1).coerceAtLeast(0))
            } else 0
            liveQueue = liveQueue.copy(songs = newSongs, index = newIndex)
            saveQueue()
            partySyncHolder[0]?.onLocalIntent()
        }
    }

    fun moveInQueue(from: Int, to: Int) {
        if (DesktopListenTogether.state.value.controlsLocked) return
        val edited = liveQueue.move(from, to)
        if (edited !== liveQueue) {
            liveQueue = edited
            saveQueue()
            partySyncHolder[0]?.onLocalIntent()
        }
    }

    // Clears what the listener queued by hand, as the phone's Clear does; the album and AutoPlay
    // stay where they are.
    fun clearQueue() {
        if (DesktopListenTogether.state.value.controlsLocked) return
        val edited = liveQueue.withoutUserQueue()
        if (edited === liveQueue) return
        liveQueue = edited
        saveQueue()
        partySyncHolder[0]?.onLocalIntent()
    }

    fun seekPlayer(target: Long) {
        if (DesktopListenTogether.state.value.controlsLocked) return
        val duration = playback.durationMs
        playbackEngine.seekTo(
            if (duration > 0) target.coerceIn(0L, duration) else target.coerceAtLeast(0L),
        )
        partySyncHolder[0]?.onLocalIntent()
    }

    fun cycleRepeatMode() {
        val next = repeatMode.next()
        repeatMode = next
        persistence.saveString("repeat_mode", next.name)
        DesktopMiniPlayer.updatePlaybackOptions(repeatMode = next)
        mediaOptionsHolder[0]?.value = Triple(shuffle, next, playbackSpeed)
    }

    fun toggleMuteAudio() {
        val dacLevel = DesktopDacVolume.level.value
        if (dacLevel != null) {
            val next = DesktopDacVolume.toggleMute() ?: dacLevel
            DesktopMiniPlayer.updatePlaybackOptions(isMuted = next <= 0.001f)
        } else if (!DesktopBitPerfect.status.value.active) {
            val newVol = if (volume > 0.001f) {
                preMuteVolume = volume
                0f
            } else {
                preMuteVolume.coerceIn(0.05f, 1f)
            }
            volume = newVol
            persistence.saveString("volume", newVol.toString())
            playbackEngine.setVolume(newVol)
            DesktopMiniPlayer.updatePlaybackOptions(isMuted = newVol <= 0.001f)
        }
    }

    fun togglePlayPauseOrResumeLast() {
        if (selectedSong != null) {
            togglePlayPauseFromUser()
            return
        }
        val lastPlayed = liveQueue.current ?: history.firstOrNull() ?: remoteHistory.firstOrNull() ?: return
        if (liveQueue.current != null) {
            playCurrent(startPlaying = true)
        } else {
            playSong(lastPlayed, startPlaying = true)
        }
    }

    LaunchedEffect(Unit) {
        DesktopMiniPlayer.bindActions(
            onPlayPause = ::togglePlayPauseOrResumeLast,
            onPrevious = ::playPrevious,
            onNext = ::playNext,
            onSeek = { fraction ->
                val dur = playbackEngine.state.value.durationMs
                if (dur > 0L) {
                    seekPlayer((fraction * dur).toLong().coerceIn(0L, dur))
                }
            },
            onExpandMain = { DesktopWindowVisibility.show() },
            hasPrevious = { liveQueue.hasPrevious },
            canStayHiddenInBackground = { trayIconEnabled && closeToTray },
            hasLastPlayed = {
                liveQueue.current != null || history.isNotEmpty() || remoteHistory.isNotEmpty()
            },
            onToggleShuffle = { setShuffle(!shuffle) },
            onCycleRepeat = ::cycleRepeatMode,
            onToggleLike = ::toggleLike,
            onAddToPlaylist = { song ->
                playlistTarget = song
                DesktopWindowVisibility.show()
            },
            onShare = ::shareSong,
            onToggleMute = ::toggleMuteAudio,
        )
    }

    val themeMode by DesktopAppearanceSettings.themeMode.collectAsState()
    val seasonalThemeMode by DesktopAppearanceSettings.seasonalThemeMode.collectAsState()
    val snowfallIntensity by DesktopAppearanceSettings.snowfallIntensity.collectAsState()
    val seasonalVisualEffects by DesktopAppearanceSettings.seasonalVisualEffects.collectAsState()
    val resolvedSeasonalTheme = remember(seasonalThemeMode) {
        DesktopAppearanceSettings.resolveSeasonalTheme(seasonalThemeMode)
    }
    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = resolveDarkTheme(themeMode, systemDark)
    val activePalette = resolveDesktopPalette(isDarkTheme, resolvedSeasonalTheme)

    MaterialTheme(
        colorScheme = desktopColorSchemeFor(isDarkTheme, resolvedSeasonalTheme),
        typography = desktopTypography(),
    ) {
        val ambientBackdrop by DesktopAppearanceSettings.ambientBackdrop.collectAsState()
        val ambientBackdropStyle by DesktopAppearanceSettings.ambientBackdropStyle.collectAsState()
        val reduceAnimation by DesktopAppearanceSettings.reduceAnimation.collectAsState()
        val smoothTransitions by DesktopAppearanceSettings.smoothTransitions.collectAsState()
        val liquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
        val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
        val glassClickAnimations by DesktopAppearanceSettings.glassClickAnimations.collectAsState()
        val highPerformanceMode by DesktopAppearanceSettings.highPerformanceMode.collectAsState()
        val performanceRefreshRate by DesktopAppearanceSettings.performanceRefreshRate.collectAsState()
        LaunchedEffect(highPerformanceMode, performanceRefreshRate) {
            DesktopDisplayPerformance.applyFramePacing(highPerformanceMode, performanceRefreshRate)
        }
        val windowActions = LocalDesktopWindowActions.current
        val handleMainShortcut: (androidx.compose.ui.input.key.KeyEvent, Boolean) -> Boolean = { event, isRepeat ->
            val isModifierPressed = event.isCtrlPressed || event.isMetaPressed
            val isDialogTypingContext = overlays.playlistDialog ||
                overlays.localPlaylistDialog ||
                playlistTarget != null ||
                playlistTargets.isNotEmpty() ||
                overlays.rename ||
                overlays.delete ||
                overlays.reorder ||
                overlays.lastfmLogin ||
                overlays.listenBrainzToken ||
                overlays.discordToken ||
                overlays.signIn ||
                overlays.replayYearStory != null
            val isTypingContext = isDialogTypingContext || DesktopKeyboardShortcuts.isTextInputFocused()
            when {
                // Media keys from keyboard / OS
                !isRepeat && event.key == Key.MediaPlayPause -> {
                    if (selectedSong != null) togglePlayPauseFromUser()
                    true
                }
                !isRepeat && event.key == Key.MediaPlay -> {
                    playFromUser()
                    true
                }
                !isRepeat && (event.key == Key.MediaPause || event.key == Key.MediaStop) -> {
                    pauseFromUser()
                    true
                }
                !isRepeat && event.key == Key.MediaNext -> {
                    playNext()
                    true
                }
                !isRepeat && event.key == Key.MediaPrevious -> {
                    playPrevious()
                    true
                }
                // Spacebar: Play / Pause (disabled when typing in a text field or modal dialog)
                !isRepeat && event.key == Key.Spacebar && !isTypingContext -> {
                    if (selectedSong != null) togglePlayPauseFromUser()
                    true
                }
                // Next / Previous track with Ctrl/Cmd + Right/Left
                !isRepeat && (event.key == Key.DirectionRight && isModifierPressed) -> {
                    playNext()
                    true
                }
                !isRepeat && (event.key == Key.DirectionLeft && isModifierPressed) -> {
                    playPrevious()
                    true
                }
                // Seeking +/- 5 seconds with Arrow keys (allowed to repeat while held)
                (event.key == Key.DirectionRight && (event.isAltPressed || (overlays.nowPlaying && !isTypingContext))) -> {
                    val duration = playbackEngine.state.value.durationMs
                    val target = (playbackEngine.state.value.positionMs + 5_000L).coerceAtMost(if (duration > 0) duration else Long.MAX_VALUE)
                    seekPlayer(target)
                    true
                }
                (event.key == Key.DirectionLeft && (event.isAltPressed || (overlays.nowPlaying && !isTypingContext))) -> {
                    val target = (playbackEngine.state.value.positionMs - 5_000L).coerceAtLeast(0L)
                    seekPlayer(target)
                    true
                }
                // Volume +/- 5% with Arrow Up/Down (allowed to repeat while held)
                (event.key == Key.DirectionUp && (isModifierPressed || event.isAltPressed || (overlays.nowPlaying && !isTypingContext))) -> {
                    if (DesktopDacVolume.level.value != null) {
                        DesktopDacVolume.step(0.05f)
                    } else if (!DesktopBitPerfect.status.value.active) {
                        val newVol = (volume + 0.05f).coerceIn(0f, 1f)
                        volume = newVol
                        persistence.saveString("volume", newVol.toString())
                    }
                    true
                }
                (event.key == Key.DirectionDown && (isModifierPressed || event.isAltPressed || (overlays.nowPlaying && !isTypingContext))) -> {
                    if (DesktopDacVolume.level.value != null) {
                        DesktopDacVolume.step(-0.05f)
                    } else if (!DesktopBitPerfect.status.value.active) {
                        val newVol = (volume - 0.05f).coerceIn(0f, 1f)
                        volume = newVol
                        persistence.saveString("volume", newVol.toString())
                    }
                    true
                }
                // Mute toggle with M
                !isRepeat && (event.key == Key.M && !isModifierPressed && !isTypingContext) -> {
                    toggleMuteAudio()
                    true
                }
                // Fullscreen toggle via F11 or F
                !isRepeat && (event.key == Key.F11 || (event.key == Key.F && !isModifierPressed && overlays.nowPlaying && !isTypingContext)) -> {
                    DesktopWindowMode.toggle()
                    true
                }
                // Refresh page with F5 or Ctrl+R / Cmd+R
                !isRepeat && (event.key == Key.F5 || (event.key == Key.R && isModifierPressed)) -> {
                    refreshCurrentPage()
                    true
                }
                !isRepeat && ((event.key == Key.DirectionLeft && event.isAltPressed && !overlays.nowPlaying) ||
                    (DesktopKeyboardShortcuts.isBrowserBackKey(event) && !overlays.nowPlaying && !isTypingContext)) -> {
                    goBack()
                    true
                }
                !isRepeat && isModifierPressed && event.key == Key.Comma -> {
                    openSettings()
                    true
                }
                !isRepeat && isModifierPressed && event.key == Key.F && !offlineMode -> {
                    destination = DesktopDestination.SEARCH
                    searchFocusRequested = true
                    true
                }
                !isRepeat && isModifierPressed && event.key == Key.W -> {
                    windowActions?.close?.invoke()
                    true
                }
                !isRepeat && event.isShiftPressed && isModifierPressed && event.key == Key.M -> {
                    DesktopMiniPlayer.toggle()
                    true
                }
                !isRepeat && isModifierPressed && event.key == Key.M -> {
                    windowActions?.minimize?.invoke()
                    true
                }
                // One layer at a time, innermost first: dialogs, welcome modal, then player layers.
                !isRepeat && event.key == Key.Escape -> when {
                    playlistTarget != null || playlistTargets.isNotEmpty() || overlays.playlistDialog || overlays.localPlaylistDialog || overlays.rename || overlays.delete || overlays.reorder -> {
                        closePlaylistDialogs()
                        true
                    }
                    overlays.accounts -> {
                        overlays.accounts = false
                        true
                    }
                    overlays.replayYearStory != null -> {
                        overlays.replayYearStory = null
                        true
                    }
                    overlays.signIn -> {
                        overlays.signIn = false
                        true
                    }
                    showWelcomeMessage && !welcomeDismissedThisSession -> {
                        welcomeDismissedThisSession = true
                        true
                    }
                    overlays.spectrumTarget != null -> {
                        overlays.spectrumTarget = null
                        true
                    }
                    overlays.songDetailTarget != null -> {
                        overlays.songDetailTarget = null
                        true
                    }
                    overlays.nowPlaying && PlayerBack.dispatch() -> true
                    overlays.nowPlaying -> {
                        overlays.nowPlaying = false
                        true
                    }
                    overlays.sidePanel != null -> {
                        overlays.sidePanel = null
                        true
                    }
                    overlays.settingsPage != null &&
                        !overlays.lastfmLogin && !overlays.listenBrainzToken && !overlays.discordToken -> {
                        goBack()
                        true
                    }
                    else -> false
                }
                else -> false
            }
        }
        SideEffect {
            DesktopKeyboardShortcuts.setMainHandler(handleMainShortcut)
        }
        DisposableEffect(Unit) {
            onDispose { DesktopKeyboardShortcuts.setMainHandler(null) }
        }
        val glassSurfaceOn = liquidGlass && DesktopPlatform.supportsLiquidGlass && !reduceDynamicBlur
        val glassClickOn = glassSurfaceOn && glassClickAnimations && !reduceAnimation
        var wasMainWindowVisible by remember { mutableStateOf(mainWindowVisible) }
        LaunchedEffect(mainWindowVisible) {
            if (wasMainWindowVisible && !mainWindowVisible) {
                DesktopArtworkCache.trimMemory()
                DesktopAudioSpectrumAnalyzer.trimMemory()
            }
            wasMainWindowVisible = mainWindowVisible
        }
        CompositionLocalProvider(
            LocalDesktopPalette provides activePalette,
            LocalDesktopSeasonalTheme provides resolvedSeasonalTheme,
            LocalContentColor provides activePalette.ink,
            LocalNowPlaying provides selectedSong,
            LocalDesktopIsPlaying provides playback.isPlaying,
            LocalPlayingBarsMotion provides (mainWindowVisible && playback.isPlaying && !overlays.nowPlaying && !reduceAnimation),
            LocalUiAnimationsActive provides (mainWindowVisible && !reduceAnimation),
            LocalPillSegmentedGlassStyle provides PillSegmentedGlassStyle(
                enabled = glassSurfaceOn,
                clickAnimation = glassClickOn,
            ),
            LocalSearchFieldGlassStyle provides SearchFieldGlassStyle(
                enabled = glassSurfaceOn,
                clickAnimation = glassClickOn,
            ),
        ) {
            ProvideDesktopSeasonalClock(resolvedSeasonalTheme, seasonalVisualEffects) {
            DesktopFrame(
                // The phone's page is black, not the near-black of its cards.
                containerColor = DesktopBackground,
                // Only Replay dresses itself unless ambient backdrop is on; everywhere else the chrome sits on the plain surface.
                backdrop = { transparentBase ->
                    val ambientArtworkUrl = (replaySummary.songs.firstOrNull()?.song?.thumbnailUrl
                        .takeIf { overlays.replay }
                        ?: selectedSong?.thumbnailUrl.takeIf { ambientBackdrop })
                        .takeIf { mainWindowVisible }
                    DesktopPageBackdrop(
                        artworkUrl = ambientArtworkUrl,
                        transparentBase = transparentBase,
                        flatDominant = !overlays.replay && ambientBackdrop && ambientBackdropStyle == DesktopAmbientBackdropStyle.FLAT_DOMINANT,
                    )
                },
                modifier = Modifier,
                topBar = {},
                sidebar = { compact ->
                    val replayYearBadge = DesktopReplayYear.badgeFor(
                        data = replayYearData,
                        onOpen = { targetYear -> overlays.replayYearStory = targetYear },
                    )
                    DesktopSidebar(
                        compact = compact,
                        minimized = compact || sidebarMinimized,
                        onToggleMinimize = { sidebarMinimized = !sidebarMinimized },
                        destination = destination,
                        settingsOpen = overlays.settingsPage != null,
                        accountPlaylists = sidebarAccountPlaylists,
                        localPlaylists = visibleLocalPlaylists,
                        openedCollectionId = openedCollection?.browseId,
                        query = query,
                        onQueryChange = { text ->
                            editQuery(text)
                            if (destination != DesktopDestination.SEARCH || overlays.settingsPage != null) {
                                selectDestination(DesktopDestination.SEARCH)
                            }
                        },
                        onSearch = ::search,
                        onDestinationSelected = ::selectDestination,
                        onOpenAccountPlaylist = { openShelfItem(it, PLAYLISTS_SHELF) },
                        onOpenLocalPlaylist = ::openPlaylist,
                        onDeleteAccountPlaylist = { playlist ->
                            openShelfItem(playlist, PLAYLISTS_SHELF)
                            overlays.delete = true
                        },
                        onRenameLocalPlaylist = { playlist ->
                            openPlaylist(playlist)
                            overlays.rename = true
                        },
                        onDeleteLocalPlaylist = { playlist ->
                            openPlaylist(playlist)
                            overlays.delete = true
                        },
                        onOpenLikedMusic = ::openLikedMusic,
                        onOpenSettings = ::openSettings,
                        focusSearch = searchFocusRequested,
                        onSearchFocused = { searchFocusRequested = false },
                        canGoBack = navHistory.isNotEmpty() &&
                            !(destination == DesktopDestination.LISTEN_NOW &&
                                openedArtist == null &&
                                openedCollection == null &&
                                openedSubsonicLibrary == null &&
                                selectedMoodGenre == null &&
                                !homeMoodsAllOpen &&
                                libraryShowAll == null &&
                                overlays.settingsPage == null &&
                                !overlays.replay),
                        onBack = ::goBack,
                        accountAvatar = activeAccount?.profiles?.firstOrNull { it.profileId == activeProfileId }?.avatar?.takeIf { it.isNotBlank() }
                            ?: activeAccount?.avatar?.takeIf { it.isNotBlank() }
                            ?: activeAccount?.profiles?.firstOrNull()?.avatar?.takeIf { it.isNotBlank() },
                        accountName = activeAccount?.profiles?.firstOrNull { it.profileId == activeProfileId }?.name?.takeIf { it.isNotBlank() }
                            ?: activeAccount?.name?.takeIf { it.isNotBlank() },
                        onOpenAccounts = { DesktopTrackLog.log("accounts: opening the switcher"); overlays.accounts = true },
                        searchPlaceholder = activeSearchPlaceholder,
                        searchProviderPicker = if (searchProviders.isNotEmpty()) {
                            { onMenuOpenChange, refocusSearch ->
                                DesktopSearchProviderDropdown(
                                    selectedProviderId = searchProviderId,
                                    providers = searchProviders,
                                    onSelect = { nextId ->
                                        selectSearchProvider(nextId)
                                        refocusSearch()
                                    },
                                    onMenuOpenChange = onMenuOpenChange,
                                )
                            }
                        } else {
                            null
                        },
                        replayYear = replayYearBadge,
                        offlineMode = offlineMode,
                        checkingConnection = checkingConnection,
                        onRetryConnection = DesktopNetworkMonitor::refreshNow,
                    )
                },
                bottomBar = { _ ->
                    DesktopAppleMusicBottomBar(
                        song = effectiveSong,
                        isPlaying = playback.isPlaying,
                        isLoading = playback.isLoading,
                        hasQueuePrevious = liveQueue.hasPrevious,
                        positionMsProvider = { playbackPositionMs.longValue },
                        durationMs = playback.durationMs,
                        onSeek = { fraction ->
                            val duration = playbackEngine.state.value.durationMs
                            if (duration > 0L) {
                                seekPlayer((fraction * duration).toLong().coerceIn(0L, duration))
                            }
                        },
                        volume = playback.volume,
                        shuffle = shuffle,
                        repeatMode = repeatMode,
                        onPlayPause = { if (selectedSong != null) togglePlayPauseFromUser() },
                        onPrevious = ::playPrevious,
                        onNext = ::playNext,
                        onShuffleChange = ::setShuffle,
                        onRepeatModeChange = {
                            repeatMode = it
                            persistence.saveString("repeat_mode", it.name)
                        },
                        onOpenNowPlaying = { overlays.nowPlaying = true },
                        onOpenArtist = { id, name ->
                            if (!id.isNullOrBlank()) openArtist(id, name) else openArtistByName(name)
                        },
                        onOpenAlbum = { id, name ->
                            if (!id.isNullOrBlank()) {
                                openAlbum(id)
                            } else if (!name.isNullOrBlank()) {
                                openAlbumByName(name)
                            }
                        },
                        onVolumeChange = {
                            volume = it
                            persistence.saveString("volume", it.toString())
                        },
                        onOpenAudioOutput = { overlays.audioOutput = true },
                        onOpenLyrics = { overlays.toggleSidePanel(DesktopSidePanel.LYRICS) },
                        onOpenQueue = { overlays.toggleSidePanel(DesktopSidePanel.QUEUE) },
                        sidePanel = overlays.sidePanel,
                        menu = effectiveSong?.let { s ->
                            {
                                DesktopSongMenuAnchor(
                                    song = s,
                                    liked = s.videoId in likedIds,
                                    actions = songActionsFor(s),
                                    onToggleLike = { toggleLike(s) },
                                    onRevertToOriginal = null,
                                    onUpgradeQuality = null,
                                    onOpenLyrics = { overlays.toggleSidePanel(DesktopSidePanel.LYRICS) },
                                    onOpenQueue = { overlays.toggleSidePanel(DesktopSidePanel.QUEUE) },
                                    onToggleMiniPlayer = DesktopMiniPlayer::toggle,
                                    miniPlayerOpen = miniPlayerOpen,
                                    onInspectSpectrum = { overlays.spectrumTarget = s }
                                        .takeIf { s.localUri != null || s.localPath != null },
                                    moreButtonSize = 28.dp,
                                )
                            }
                        },
                    )
                },
                trailing = {
                    val current = selectedSong
                    DesktopSidePanelColumn(
                        panel = overlays.sidePanel.takeIf { current != null },
                        onClose = { overlays.sidePanel = null },
                    ) { which ->
                        if (current == null) return@DesktopSidePanelColumn
                        when (which) {
                            DesktopSidePanel.LYRICS -> LyricsSidePanel(
                                song = current,
                                isPlaying = playback.isPlaying,
                                position = playerPosition,
                                lyrics = sharedLyrics,
                                lyricsSource = sharedLyricsSource,
                                lyricsProviderStates = providerStates,
                                onSelectLyricsProvider = { source -> lyricsOnly = source.label },
                                lyricsUnavailable = sharedLyricsUnavailable,
                                onSeek = ::seekPlayer,
                                modifier = Modifier.fillMaxSize(),
                            )
                            DesktopSidePanel.QUEUE -> QueueSidePanel(
                                queue = liveQueue.songs,
                                queueIndex = liveQueue.index,
                                autoplayEnabled = DesktopAutoplay.enabled(partyState, autoplay),
                                onJumpTo = ::playQueueIndex,
                                onRemove = ::removeFromQueue,
                                onMove = ::moveInQueue,
                                onClear = ::clearQueue,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                },
                overlay = {
                    if (!overlays.nowPlaying) {
                        DesktopWindowSeasonalDecor(
                            theme = resolvedSeasonalTheme,
                            intensity = snowfallIntensity,
                            visualEffects = seasonalVisualEffects,
                        )
                    }
                    val playerSheetVisible = overlays.nowPlaying && selectedSong != null
                    val versionSwitching by DesktopVersionSwitcher.switching.collectAsState()
                    val audioOnlyVideos by DesktopVersionSwitcher.audioOnlyVideos.collectAsState()
                    val explicitVideos by DesktopVersionSwitcher.explicitlySwitchedVideosFlow.collectAsState()
                    val autoMusicVideo by DesktopAppearanceSettings.autoMusicVideo.collectAsState()
                    val missingAudioVideo by DesktopVersionSwitcher.missingVersions.collectAsState()
                    fun toggleCurrentAudioVideo(targetSong: Song) {
                        DesktopVersionSwitcher.toggleCurrentTrack(
                            song = targetSong,
                            engine = playbackEngine,
                            onReplaced = { oldVideoId, newSong ->
                                liveQueue = liveQueue.replaceCurrentVersion(oldVideoId, newSong)
                                if (selectedSong?.videoId == oldVideoId) selectedSong = newSong
                                saveQueue()
                                scope.launch { DesktopScrobbling.updateNowPlaying(newSong) }
                            },
                        )
                    }
                    val mainPlayerStyle by DesktopAppearanceSettings.mainPlayerStyle.collectAsState()
                    DesktopPlayerSheet(
                        visible = playerSheetVisible,
                        onDismiss = {
                            DesktopWindowMode.exit()
                            overlays.nowPlaying = false
                        },
                        showCloseButton = mainPlayerStyle != DesktopMainPlayerStyle.TURNTABLE,
                        mainPlayerStyle = mainPlayerStyle,
                        playerHaze = playerHaze,
                        playerBackdrop = playerBackdrop,
                    ) { windowWidth, windowHeight ->
                        val current = selectedSong ?: return@DesktopPlayerSheet
                        val playerSong = trackLinks?.takeIf { it.videoId == current.videoId }
                            ?.let { extra ->
                                current.copy(
                                    artistId = current.artistId ?: extra.artistId,
                                    // Same as on the phone: the watch-queue lookup
                                    // is what carries a channel per credited
                                    // artist, so it is what makes every name in
                                    // the credit line openable.
                                    artists = current.artists.ifEmpty { extra.artists },
                                    albumId = current.albumId ?: extra.albumId,
                                    albumName = current.albumName ?: extra.albumName,
                                )
                            }
                            ?: current
                        val playerLightTheme = !LocalDesktopPalette.current.isDark
                        val playerInk = if (playerLightTheme) Color(0xFF0A0A0C) else Color.White
                        val mainPlayerGlowIntensity by DesktopAppearanceSettings.mainPlayerGlowIntensity.collectAsState()
                        CompositionLocalProvider(
                            LocalContentColor provides playerInk,
                            com.music.bitchord.ui.player.LocalPlayerSurfaceInk provides playerInk,
                            com.music.bitchord.ui.player.LocalPlayerLightTheme provides playerLightTheme,
                            com.music.bitchord.ui.player.LocalPlayerBackdropIntensity provides mainPlayerGlowIntensity,
                        ) {
                        if (mainPlayerStyle == DesktopMainPlayerStyle.TURNTABLE) {
                            val selectedAudioId by DesktopAudioDevices.selected.collectAsState()
                            val audioChanges by DesktopAudioDevices.changes.collectAsState()
                            val audioDeviceLabel = remember(selectedAudioId, audioChanges, bitPerfectStatus) {
                                when {
                                    bitPerfectStatus.active && !bitPerfectStatus.deviceName.isNullOrBlank() ->
                                        buildString {
                                            append(bitPerfectStatus.deviceName)
                                            if (bitPerfectStatus.sampleRateHz > 0) {
                                                append(" · ")
                                                append(formatRateKhz(bitPerfectStatus.sampleRateHz))
                                            }
                                        }
                                    selectedAudioId != DesktopAudioDevices.SYSTEM_DEFAULT ->
                                        DesktopAudioDevices.available().firstOrNull { it.id == selectedAudioId }?.name
                                            ?: DesktopStrings["d_system_default", "System default"]
                                    else -> DesktopStrings["d_system_default", "System default"]
                                }
                            }
                            val originLabel = openedCollection?.title
                                ?: openedArtist?.name
                                ?: openedSubsonicLibrary?.title
                                ?: destination.label
                            val audioSpecLine = remember(playback.streamFormat, playback.streamSourceId, bitPerfectStatus) {
                                desktopAudioQualityLine(
                                    stats = playback.streamFormat?.nerdSnapshot(playback.streamSourceId),
                                    bitPerfect = bitPerfectStatus,
                                )
                            }
                            DesktopTurntablePlayerScreen(
                                song = playerSong,
                                playedBy = partyState.playback.startedByName?.takeIf { partyState.inParty },
                                isPlaying = playback.isPlaying,
                                isLoading = playback.isLoading,
                                position = playerPosition,
                                durationMs = playback.durationMs,
                                queue = liveQueue.songs,
                                queueIndex = liveQueue.index,
                                hasPrevious = liveQueue.hasPrevious,
                                hasNext = liveQueue.hasNext,
                                repeatMode = repeatMode,
                                shuffleEnabled = shuffle,
                                likeStatus = when (current.videoId) {
                                    in likedIds -> LikeStatus.LIKE
                                    in dislikedIds -> LikeStatus.DISLIKE
                                    else -> LikeStatus.INDIFFERENT
                                },
                                volume = playback.volume,
                                originLabel = originLabel,
                                streamFormat = playback.streamFormat,
                                streamSourceId = playback.streamSourceId,
                                audioSpecLine = audioSpecLine,
                                audioDeviceLabel = audioDeviceLabel,
                                miniPlayerOpen = miniPlayerOpen,
                                lyrics = sharedLyrics,
                                lyricsSource = sharedLyricsSource,
                                lyricsProviderStates = providerStates,
                                onSelectLyricsProvider = { source -> lyricsOnly = source.label },
                                lyricsUnavailable = sharedLyricsUnavailable,
                                onBack = {
                                    DesktopWindowMode.exit()
                                    overlays.nowPlaying = false
                                },
                                onToggleMiniPlayer = DesktopMiniPlayer::toggle,
                                onOpenAudioOutput = { overlays.audioOutput = true },
                                onOpenMenu = {
                                    playerMenuAnchor.value = com.music.bitchord.ui.components.MenuAnchor.consume()
                                    playerMenuOpen = true
                                },
                                onToggleLike = { toggleLike(current) },
                                onPlayPause = ::togglePlayPauseFromUser,
                                onNext = ::playNext,
                                onPrevious = ::playPrevious,
                                onSeek = ::seekPlayer,
                                onSeekFraction = { fraction ->
                                    val duration = playbackEngine.state.value.durationMs
                                    if (duration > 0) seekPlayer((fraction * duration).toLong())
                                },
                                onVolumeChange = { nextVol ->
                                    volume = nextVol
                                    persistence.saveString("volume", nextVol.toString())
                                    playbackEngine.setVolume(nextVol)
                                },
                                onToggleMute = ::toggleMuteAudio,
                                onToggleShuffle = { setShuffle(!shuffle) },
                                onCycleRepeat = ::cycleRepeatMode,
                                onJumpTo = ::playQueueIndex,
                                onRemoveFromQueue = ::removeFromQueue,
                                onOpenAlbum = { id ->
                                    overlays.nowPlaying = false
                                    openAlbum(id)
                                },
                                onOpenArtist = { id, name ->
                                    overlays.nowPlaying = false
                                    if (id != null) {
                                        openArtist(id, name)
                                    } else {
                                        scope.launch {
                                            YtMusicRepository.findArtistPageId(name).getOrNull()
                                                ?.let { found -> openArtist(found, name) }
                                        }
                                    }
                                },
                                onOpenListenTogether = {
                                    overlays.listenTogether = true
                                },
                            )
                        } else {
                        NowPlayingScreen(
                            song = playerSong,
                            isPlaying = playback.isPlaying,
                            isLoading = playback.isLoading,
                            position = playerPosition,
                            durationMs = playback.durationMs,
                            audioVersionSwitching = versionSwitching,
                            qualityUpgraded = false,
                            queue = liveQueue.songs,
                            queueIndex = liveQueue.index,
                            hasPrevious = liveQueue.hasPrevious,
                            hasNext = liveQueue.hasNext,
                            repeatMode = when (repeatMode) {
                                DesktopRepeatMode.OFF -> RepeatModes.OFF
                                DesktopRepeatMode.ONE -> RepeatModes.ONE
                                DesktopRepeatMode.ALL -> RepeatModes.ALL
                            },
                            shuffleEnabled = shuffle,
                            autoplayEnabled = DesktopAutoplay.enabled(partyState, autoplay),
                            signedIn = youtubeSignedIn,
                            accountName = activeAccount?.profiles?.firstOrNull { it.profileId == activeProfileId }?.name?.takeIf(String::isNotBlank)
                                ?: activeAccount?.name?.takeIf(String::isNotBlank),
                            likeStatus = when (current.videoId) {
                                in likedIds -> LikeStatus.LIKE
                                in dislikedIds -> LikeStatus.DISLIKE
                                else -> LikeStatus.INDIFFERENT
                            },
                            onToggleLike = { toggleLike(current) },
                            onPlayPause = ::togglePlayPauseFromUser,
                            onNext = ::playNext,
                            onPrevious = ::playPrevious,
                            previousRestarts = {
                                playbackEngine.state.value.positionMs > BACK_RESTARTS_AFTER_MS || !liveQueue.hasPrevious
                            },
                            currentPlaybackSong = { playbackEngine.state.value.song ?: current },
                            onBlockedControl = {
                                DesktopPlayerHost.showMessage("Only the party host can change playback")
                            },
                            onSeek = ::seekPlayer,
                            onSeekFraction = { fraction ->
                                val duration = playbackEngine.state.value.durationMs
                                if (duration > 0) seekPlayer((fraction * duration).toLong())
                            },
                            onToggleShuffle = { setShuffle(!shuffle) },
                            // The phone's order: off, all, one.
                            onCycleRepeat = ::cycleRepeatMode,
                            onToggleAutoplay = {
                                setAutoplay(!DesktopAutoplay.enabled(DesktopListenTogether.state.value, autoplay))
                            },
                            onJumpTo = ::playQueueIndex,
                            onRemoveFromQueue = ::removeFromQueue,
                            onMoveInQueue = ::moveInQueue,
                            onClearQueue = ::clearQueue,
                            onQueueBulkAction = { songs, action ->
                                when (action) {
                                    QueueBulkAction.PLAYLIST -> {
                                        playlistTargets = songs
                                        overlays.playlistDialog = true
                                        true
                                    }
                                    QueueBulkAction.DOWNLOAD -> {
                                        downloadAll(songs)
                                        true
                                    }
                                }
                            },
                            onQueueRemoveEntries = { identities ->
                                removeEntriesFromQueue(identities)
                            },
                            onQueueAddAllToPlaylist = { songs ->
                                playlistTargets = songs
                                overlays.playlistDialog = true
                            },
                            onOpenMenu = {
                                playerMenuAnchor.value = com.music.bitchord.ui.components.MenuAnchor.consume()
                                playerMenuOpen = true
                            },
                            onOpenAlbum = { id ->
                                overlays.nowPlaying = false
                                openAlbum(id)
                            },
                            // The lead credit carries the track's own channel
                            // id and opens straight away; anyone else on the
                            // line has no id, so the page is found from the
                            // name — and only when the answer is that name
                            // exactly, so a fragment like "2115" opens nothing
                            // rather than White 2115.
                            onOpenArtist = { id, name ->
                                overlays.nowPlaying = false
                                if (id != null) {
                                    openArtist(id, name)
                                } else {
                                    scope.launch {
                                        YtMusicRepository.findArtistPageId(name).getOrNull()
                                            ?.let { found -> openArtist(found, name) }
                                    }
                                }
                            },
                            onOpenPlaybackSource = {
                                val id = playerSong.playbackSourceId
                                overlays.nowPlaying = false
                                when {
                                    playerSong.playbackSourceType == PlaybackSourceType.HISTORY ->
                                        selectDestination(DesktopDestination.HISTORY)
                                    playerSong.playbackSourceType == PlaybackSourceType.BROWSE && id != null -> when {
                                        id.startsWith("local:") -> selectDestination(DesktopDestination.LOCAL_MUSIC)
                                        id.startsWith("downloaded:") -> selectDestination(DesktopDestination.DOWNLOADS)
                                        else -> playlists.firstOrNull { it.id == id }?.let(::openPlaylist) ?: openAlbum(id)
                                    }
                                }
                            },
                            onListenTogether = {
                                overlays.listenTogether = true
                            },
                            lyrics = sharedLyrics,
                            lyricsSource = sharedLyricsSource,
                            lyricsProviderStates = providerStates,
                            onSelectLyricsProvider = { source -> lyricsOnly = source.label },
                            lyricsUnavailable = sharedLyricsUnavailable,
                            lyricsOffsetOpen = false,
                            onDismissLyricsOffset = {},
                            windowWidth = windowWidth,
                            windowHeight = windowHeight,
                            menuOpen = { playerMenuOpen },
                        )
                        }
                        }
                        Spacer(
                            Modifier
                                .matchParentSize()
                                .onGloballyPositioned { sheetOrigin.value = it.positionInWindow() },
                        )
                        val message by DesktopPlayerHost.messages.collectAsState()
                        LaunchedEffect(message) {
                            if (message != null) {
                                delay(3_500)
                                DesktopPlayerHost.messages.value = null
                            }
                        }
                        message?.let { text ->
                            Text(
                                text = text,
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 36.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.Black.copy(alpha = 0.72f))
                                    .padding(horizontal = 18.dp, vertical = 10.dp),
                            )
                        }
                    }
                    val activeOverlayHaze = if (playerSheetVisible) playerHaze else LocalDesktopHaze.current
                    val activeOverlayBackdrop = if (playerSheetVisible) playerBackdrop else LocalDesktopBackdrop.current
                    CompositionLocalProvider(
                        LocalDesktopHaze provides activeOverlayHaze,
                        LocalDesktopBackdrop provides activeOverlayBackdrop,
                    ) {
                        if (playerSheetVisible && playerMenuOpen) {
                            val current = selectedSong
                            if (current != null) {
                                val playerSong = trackLinks?.takeIf { it.videoId == current.videoId }
                                    ?.let { extra ->
                                        current.copy(
                                            artistId = current.artistId ?: extra.artistId,
                                            artists = current.artists.ifEmpty { extra.artists },
                                            albumId = current.albumId ?: extra.albumId,
                                            albumName = current.albumName ?: extra.albumName,
                                        )
                                    }
                                    ?: current
                                var sheetSize by remember { mutableStateOf(IntSize.Zero) }
                                Box(Modifier.fillMaxSize().onSizeChanged { sheetSize = it }) {
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = {
                                                    playerMenuOpen = false
                                                    playerMenuAnchor.value = null
                                                },
                                            ),
                                    )
                                    val anchor = playerMenuAnchor.value
                                    var menuSize by remember { mutableStateOf(IntSize.Zero) }
                                    val density = LocalDensity.current
                                    Box(
                                        Modifier
                                            .onSizeChanged { menuSize = it }
                                            .offset {
                                                if (anchor == null) return@offset IntOffset(0, 0)
                                                val margin = 12
                                                val menuW = if (menuSize.width > 0) menuSize.width else with(density) { 260.dp.roundToPx() }
                                                val menuH = if (menuSize.height > 0) menuSize.height else with(density) { 360.dp.roundToPx() }
                                                val relRight = (anchor.right - sheetOrigin.value.x).roundToInt()
                                                val relBottom = (anchor.bottom - sheetOrigin.value.y).roundToInt()
                                                val relTop = (anchor.top - sheetOrigin.value.y).roundToInt()
                                                val maxX = if (sheetSize.width > 0) (sheetSize.width - menuW - margin).coerceAtLeast(margin) else Int.MAX_VALUE
                                                val targetX = (relRight - menuW).coerceIn(margin, maxX)
                                                val downY = relBottom + 6
                                                val targetY = if (sheetSize.height > 0 && downY + menuH > sheetSize.height - margin) {
                                                    (relTop - menuH - 6).coerceAtLeast(margin)
                                                } else {
                                                    downY.coerceAtLeast(margin)
                                                }
                                                IntOffset(targetX, targetY)
                                            },
                                    ) {
                                        val playerShowingVideo = current.isVideo &&
                                            current.videoId !in audioOnlyVideos &&
                                            (autoMusicVideo || current.videoId in explicitVideos)
                                        val playerVideoMissing = !playerShowingVideo && current.videoId in missingAudioVideo
                                        DesktopSongMenuFor(
                                            song = playerSong,
                                            liked = current.videoId in likedIds,
                                            actions = playerSongActions(current),
                                            onToggleLike = { toggleLike(current) },
                                            onRevertToOriginal = {
                                                DesktopOriginalVersion.pin(current.videoId)
                                                playbackEngine.reloadCurrent()
                                            }.takeIf {
                                                playback.streamSourceId != null &&
                                                    playback.streamSourceId != "youtube" &&
                                                    DesktopMusicSources.hasYouTubeOriginal(current) &&
                                                    !DesktopOriginalVersion.isPinned(current.videoId)
                                            },
                                            onUpgradeQuality = {
                                                DesktopOriginalVersion.clear(current.videoId)
                                                playbackEngine.reloadCurrent(forceSourceRefresh = true)
                                            }.takeIf { DesktopOriginalVersion.isPinned(current.videoId) },
                                            onToggleAudioVideo = { toggleCurrentAudioVideo(current) }
                                                .takeIf {
                                                    mainPlayerStyle != DesktopMainPlayerStyle.TURNTABLE &&
                                                        DesktopVersionSwitcher.canOfferSwitch(current)
                                                },
                                            isShowingVideo = playerShowingVideo,
                                            audioVersionMissing = playerVideoMissing,
                                            audioVersionSwitching = versionSwitching,
                                            onInspectSpectrum = { overlays.spectrumTarget = current }
                                                .takeIf { current.localUri != null || current.localPath != null },
                                            onToggleMiniPlayer = DesktopMiniPlayer::toggle,
                                            miniPlayerOpen = miniPlayerOpen,
                                            onOpenListenTogether = { overlays.listenTogether = true },
                                            listenTogetherActive = partyState.inParty,
                                            listenTogetherCode = partyState.code,
                                            onSwitchLyricsQueue = {
                                                playerMenuOpen = false
                                                playerQueueToggle.value = true
                                            },
                                            queueShowing = playerQueueShowing.value,
                                            onTranslate = {
                                                playerMenuOpen = false
                                                playerTranslateToggle.value = true
                                            },
                                            showingTranslation = playerShowingTranslation.value,
                                            translateEnabled = !sharedLyrics.isNullOrEmpty(),
                                            lyricsProviders = menuLyricsProviders,
                                            onSelectLyricsProvider = { label -> lyricsOnly = label },
                                            onSearchLyrics = { title, artist -> searchLyrics(title, artist) },
                                            lyricsOffsetMs = lyricsOffsetMs,
                                            onSetLyricsOffset = { DesktopPlayerSettings.setLyricsOffsetMs(it) },
                                            hideLyricsPreview = com.music.bitchord.ui.player.effectiveHideLyricsPreview(
                                                hideLyricsPreview = DesktopAppearanceSettings.hideLyricsPreview.collectAsState().value,
                                                autoHideLyricsInVideo = DesktopAppearanceSettings.autoHideLyricsInVideo.collectAsState().value,
                                                showingVideo = playerShowingVideo,
                                                revealedVideoId = DesktopAppearanceSettings.revealedVideoLyricsId.collectAsState().value,
                                                songVideoId = current.videoId,
                                            ),
                                            onToggleHideLyricsPreview = {
                                                val rawHidden = DesktopAppearanceSettings.hideLyricsPreview.value
                                                val autoHide = DesktopAppearanceSettings.autoHideLyricsInVideo.value
                                                val revealedId = DesktopAppearanceSettings.revealedVideoLyricsId.value
                                                if (playerShowingVideo && autoHide) {
                                                    val currentlyHidden = com.music.bitchord.ui.player.effectiveHideLyricsPreview(
                                                        hideLyricsPreview = rawHidden,
                                                        autoHideLyricsInVideo = true,
                                                        showingVideo = true,
                                                        revealedVideoId = revealedId,
                                                        songVideoId = current.videoId,
                                                    )
                                                    if (currentlyHidden) {
                                                        if (rawHidden) DesktopAppearanceSettings.setHideLyricsPreview(false)
                                                        DesktopAppearanceSettings.setVideoLyricsRevealed(current.videoId, true)
                                                    } else {
                                                        DesktopAppearanceSettings.setVideoLyricsRevealed(current.videoId, false)
                                                    }
                                                } else {
                                                    DesktopAppearanceSettings.setHideLyricsPreview(!rawHidden)
                                                }
                                            },
                                            usePopup = false,
                                            onDismiss = {
                                                playerMenuOpen = false
                                                playerMenuAnchor.value = null
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        if (overlays.accounts) {
                        DesktopAccountSelector(
                            accounts = accounts,
                            activeAccountId = activeAccountId,
                            activeProfileId = activeProfileId,
                            busy = signInBusy != null || youtubeResyncing,
                            onSelect = { account, profile ->
                                DesktopAccounts.select(account.accountId, profile.profileId)
                                activeAccountId = account.accountId
                                activeProfileId = profile.profileId
                            },
                            onAddAccount = { overlays.accounts = false; overlays.signIn = true },
                            onRemoveAccount = { account ->
                                scope.launch {
                                    accounts = withContext(Dispatchers.IO) {
                                        DesktopAccounts.remove(account.accountId)
                                        DesktopAccounts.accounts()
                                    }
                                    activeAccountId = DesktopAccounts.activeAccountId()
                                    activeProfileId = DesktopAccounts.activeProfileId()
                                }
                            },
                            onResyncAccount = {
                                scope.launch { resyncYouTubeAccount(reason = "account_menu", manual = true) }
                            },
                            onOpenSettings = { overlays.accounts = false; openSettings() },
                            onDismiss = { overlays.accounts = false },
                        )
                    }

                    if (spotifyImportOpen) {
                        DesktopSpotifyImportDialog(
                            signedIn = youtubeSignedIn,
                            onImported = ::importSpotifyPlaylist,
                            onDismiss = { spotifyImportOpen = false },
                        )
                    }

                    if (overlays.signIn) {
                        DesktopSignInDialog(
                            busy = signInBusy,
                            error = signInError,
                            webSignIn = DesktopWebSignIn.available,
                            onWebSignIn = {
                                webSignInJob?.cancel()
                                webSignInJob = scope.launch {
                                    signInError = null
                                    signInBusy = WEB_SIGN_IN
                                    try {
                                        val cookie = DesktopWebSignIn.captureYouTube()
                                        signIn(cookie, WEB_SIGN_IN)
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        DesktopTrackLog.log("sign-in: YouTube Music failed: ${failure.message}")
                                        signInError = failure.message ?: "Could not complete the sign-in."
                                    } finally {
                                        signInBusy = null
                                        webSignInJob = null
                                    }
                                }
                            },
                            onImport = { profile ->
                                scope.launch {
                                    when (val found = withContext(Dispatchers.IO) { DesktopBrowserCookies.read(profile) }) {
                                        is DesktopBrowserCookies.Result.Session ->
                            signIn(found.cookie, profile.label, profile.database.toString())
                                        DesktopBrowserCookies.Result.SignedOut ->
                                            signInError = "${profile.label} is not signed in."
                                        is DesktopBrowserCookies.Result.Unavailable ->
                                            signInError = "${profile.label}: ${found.reason}."
                                    }
                                }
                            },
                            onPaste = { pasted ->
                                scope.launch {
                                    if (!DesktopBrowserCookies.hasSigningSecret(pasted)) {
                                        signInError = "That cookie has no signing secret in it — copy the whole header."
                                    } else {
                                        signIn(pasted, "the cookie you pasted")
                                    }
                                }
                            },
                            onDismiss = {
                                webSignInJob?.cancel()
                                overlays.signIn = false
                                signInError = null
                            },
                        )
                    }
                    if (overlays.playlistDialog || overlays.localPlaylistDialog || playlistTarget != null || playlistTargets.isNotEmpty()) {
                        val targets = if (playlistTargets.isNotEmpty()) playlistTargets else listOfNotNull(playlistTarget)
                        DesktopPlaylistDialog(
                            song = playlistTarget,
                            songs = targets,
                            accountPlaylists = if (offlineMode) emptyList() else accountPlaylists,
                            localPlaylists = visibleLocalPlaylists,
                            signedIn = youtubeSignedIn && !offlineMode,
                            canUseAccount = !offlineMode && !overlays.localPlaylistDialog && targets.all { DesktopSearchClient.isVideoId(it.videoId) },
                            busy = playlistBusy,
                            error = playlistError,
                            onPickAccount = ::addToAccountPlaylist,
                            onPickLocal = ::addToPlaylist,
                            onCreate = ::createPlaylist,
                            onDismiss = ::closePlaylistDialogs,
                        )
                    }
                    if (overlays.rename) {
                        DesktopRenamePlaylistDialog(
                            current = openedCollection?.title.orEmpty(),
                            busy = playlistBusy,
                            error = playlistError,
                            onRename = ::renameOpenPlaylist,
                            onDismiss = ::closePlaylistDialogs,
                        )
                    }
                    if (overlays.delete) {
                        val isLocal = openedCollection?.let { c -> playlists.any { it.id == c.browseId } } == true
                        DesktopDeletePlaylistDialog(
                            title = openedCollection?.title.orEmpty(),
                            busy = playlistBusy,
                            error = playlistError,
                            isLocal = isLocal,
                            onDelete = ::deleteOpenPlaylist,
                            onDismiss = ::closePlaylistDialogs,
                        )
                    }
                    val reorderCollection = openedCollection?.takeIf { overlays.reorder }
                    if (reorderCollection != null) {
                        DesktopReorderPlaylistDialog(
                            browseId = reorderCollection.browseId,
                            busy = playlistBusy,
                            error = playlistError,
                            onSave = ::reorderOpenPlaylist,
                            onDismiss = ::closePlaylistDialogs,
                            songContextMenu = { song, onDismiss ->
                                DesktopSongMenuFor(
                                    song = song,
                                    liked = song.videoId in likedIds,
                                    actions = songActionsFor(song),
                                    onToggleLike = { toggleLike(song) },
                                    onRevertToOriginal = null,
                                    onUpgradeQuality = null,
                                    onInspectSpectrum = { overlays.spectrumTarget = song }
                                        .takeIf { song.localUri != null || song.localPath != null },
                                    onDismiss = onDismiss,
                                )
                            },
                        )
                    }
                    if (overlays.downloadManager) {
                        DesktopDownloadManagerDialog(onDismiss = { overlays.downloadManager = false })
                    }
                    overlays.downloadPickerSong?.let { target ->
                        DesktopDownloadPickerDialog(
                            song = target,
                            onDismiss = { overlays.downloadPickerSong = null },
                            onSelect = { sourceId, matchedSong, qualityKey ->
                                overlays.downloadPickerSong = null
                                DesktopDownloadQueue.enqueue(
                                    song = target,
                                    quality = qualityKey,
                                    preferredSourceId = sourceId,
                                    matchedSong = matchedSong,
                                )
                            },
                        )
                    }
                    overlays.downloadAllTargets?.let { batchSongs ->
                        DesktopDownloadAllPickerDialog(
                            songs = batchSongs,
                            downloadQuality = downloadQuality,
                            onDismiss = { overlays.downloadAllTargets = null },
                            onSelect = { chosenSourceId ->
                                overlays.downloadAllTargets = null
                                DesktopDownloadQueue.enqueueAll(
                                    songs = batchSongs,
                                    preferredSourceId = chosenSourceId,
                                )
                            },
                        )
                    }
                    if (overlays.lastfmLogin) {
                        DesktopLastfmLoginDialog(onDismiss = { overlays.lastfmLogin = false })
                    }
                    if (overlays.listenBrainzToken) {
                        DesktopListenBrainzTokenDialog(onDismiss = { overlays.listenBrainzToken = false })
                    }
                    if (overlays.discordToken) {
                        DesktopDiscordTokenDialog(onDismiss = { overlays.discordToken = false })
                    }
                    if (overlays.listenTogether) {
                        CompositionLocalProvider(
                            LocalDesktopHaze provides activeOverlayHaze,
                            LocalDesktopBackdrop provides activeOverlayBackdrop,
                        ) {
                            DesktopListenTogetherDialog(
                                autoplayEnabled = autoplay,
                                currentPlaybackSong = playback.song,
                                currentStreamSourceId = playback.streamSourceId,
                                onDismiss = { overlays.listenTogether = false },
                            )
                        }
                    }
                    if (overlays.audioOutput) {
                        DesktopAudioOutputDialog(
                            onDismiss = { overlays.audioOutput = false },
                            onOpenPipeline = { overlays.pipeline = true },
                        )
                    }
                    if (overlays.pipeline) {
                        DesktopAudioPipelineDialog(
                            format = playback.streamFormat,
                            sourceName = playback.streamSourceId?.let { id ->
                                sourceConfigs.firstOrNull { it.id == id }?.displayName
                            },
                            pipeline = playbackEngine.pipeline(),
                            isPlaying = playback.isPlaying,
                            onDismiss = { overlays.pipeline = false },
                        )
                    }
                    overlays.songDetailTarget?.let { target ->
                        val isCurrentPlaying = playback.song?.videoId == target.videoId
                        DesktopSongDetailDialog(
                            song = target,
                            activeFormat = playback.streamFormat.takeIf { isCurrentPlaying },
                            activeSourceId = playback.streamSourceId.takeIf { isCurrentPlaying },
                            activeLyricsSource = lyrics?.source.takeIf { isCurrentPlaying || selectedSong?.videoId == target.videoId },
                            activeLyricsText = lyrics?.plainText.takeIf { isCurrentPlaying || selectedSong?.videoId == target.videoId },
                            onPlay = { playSong(it) },
                            onAddToPlaylist = {
                                overlays.songDetailTarget = null
                                playlistTarget = it
                            },
                            onInspectSpectrum = if (target.localUri != null || target.localPath != null) {
                                { overlays.spectrumTarget = it }
                            } else {
                                null
                            },
                            onDismiss = { overlays.songDetailTarget = null },
                        )
                    }
                    overlays.spectrumTarget?.let { target ->
                        DesktopAudioSpectrumDialog(
                            initialSong = target,
                            availableLocalSongs = (localSongs + downloads).distinctBy { it.localPath ?: it.videoId },
                            onDismiss = { overlays.spectrumTarget = null },
                        )
                    }
                    overlays.replayYearStory?.let { targetYear ->
                        val storyData = remember(targetYear, replayYearData) {
                            if (replayYearData.year == targetYear) {
                                replayYearData
                            } else {
                                DesktopListeningStats.year(targetYear)
                            }
                        }
                        DesktopReplayYearStoryOverlay(
                            yearData = storyData,
                            holder = replayHolder,
                            isMainPlaying = playback.isPlaying,
                            onPauseMain = ::pauseFromUser,
                            onResumeMain = ::playFromUser,
                            onDismiss = { overlays.replayYearStory = null },
                        )
                    }
                    val readyUpdateForModal = (autoUpdateState as? DesktopAutoUpdateState.ReadyToApply)
                        ?.takeIf { ready ->
                            ready.version != dismissedReadyUpdateVersion &&
                                ready.isPrerelease == (DesktopUpdateSettings.channel() == DesktopUpdateChannel.PRERELEASE)
                        }
                    val availableUpdateForModal = availableUpdate?.takeIf {
                        readyUpdateForModal == null && DesktopUpdateChecker.matchesChannel(it)
                    }
                    if (readyUpdateForModal != null || availableUpdateForModal != null) {
                        DesktopUpdateNotificationModal(
                            readyUpdate = readyUpdateForModal,
                            availableUpdate = availableUpdateForModal,
                            onApplyAndRestart = { scope.launch { DesktopAutoUpdater.applyAndRestart() } },
                            onStartSelfDownload = { upd ->
                                DesktopAutoUpdater.startBackgroundDownload(upd)
                                availableUpdate = null
                            },
                            onOpenExternalDownload = { upd ->
                                DesktopExternalLinks.open(upd.downloadUrl ?: upd.releaseUrl)
                                availableUpdate = null
                            },
                            onDismiss = {
                                if (readyUpdateForModal != null) {
                                    dismissedReadyUpdateVersion = readyUpdateForModal.version
                                } else {
                                    availableUpdate = null
                                }
                            },
                        )
                    } else if (
                        showWelcomeMessage &&
                        !welcomeDismissedThisSession &&
                        !overlays.signIn &&
                        !overlays.accounts
                    ) {
                        val welcomeListenerName = activeAccount?.profiles
                            ?.firstOrNull { it.profileId == activeProfileId }
                            ?.name?.takeIf(String::isNotBlank)
                            ?: activeAccount?.name?.takeIf(String::isNotBlank)
                        DesktopWelcomeModal(
                            listenerName = welcomeListenerName,
                            onDismiss = { welcomeDismissedThisSession = true },
                            onDisableForever = {
                                DesktopAppearanceSettings.setShowWelcomeMessage(false)
                                welcomeDismissedThisSession = true
                            },
                        )
                    }
                    val extensionVerifyPrompt by DesktopExtensionAuth.activePrompt.collectAsState()
                    extensionVerifyPrompt?.let { prompt ->
                        DesktopExtensionVerificationDialog(prompt)
                    }
                    }
                    val globalMessage by DesktopPlayerHost.messages.collectAsState()
                    LaunchedEffect(globalMessage) {
                        if (globalMessage != null) {
                            delay(3_500)
                            DesktopPlayerHost.messages.value = null
                        }
                    }
                    if (!overlays.nowPlaying && !overlays.downloadManager) {
                        val hasDownloadAction = downloadQueue.values.any {
                            it.state is DesktopDownloadState.PausedVerification ||
                                it.state is DesktopDownloadState.AwaitingQualityConfirmation
                        }
                        if (hasDownloadAction) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 24.dp, vertical = 92.dp),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                DesktopDownloadActionBanner(
                                    active = downloadQueue,
                                    onOpenQueue = { overlays.downloadManager = true },
                                )
                            }
                        }
                    }
                    globalMessage?.let { text ->
                        if (!overlays.nowPlaying) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(bottom = 88.dp),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                Text(
                                    text = text,
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.Black.copy(alpha = 0.85f))
                                        .padding(horizontal = 18.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                },
            ) { contentPadding ->
                val inlineCaptionForPadding = rememberInlineCaptionEnabled()
                val sharedPageTopPadding = resolveSharedPageTopPadding(inlineCaptionForPadding)
                // Preserve clean top breathing room aligned with the floating sidebar and room for the
                // floating player/navigation bar at the bottom.
                val sharedPagePadding = PaddingValues(
                    top = sharedPageTopPadding,
                    bottom = contentPadding.calculateBottomPadding(),
                )
                CompositionLocalProvider(
                    LocalPullToRefreshEnabled provides false,
                    LocalShelfRowChrome provides DesktopShelfRowChrome,
                    LocalVerticalScrollChrome provides DesktopVerticalScrollChrome,
                    com.music.bitchord.ui.player.LocalPlayerLightTheme provides !DesktopIsDark,
                ) {
                DesktopPointerMenuHost<Song>(
                    menu = { song, onDismiss ->
                        val activeCol = openedCollection
                        val canRemoveFromPlaylist = activeCol != null &&
                            activeCol.owned == true &&
                            activeCol.type == BrowseType.PLAYLIST &&
                            (playlists.any { it.id == activeCol.browseId } || song.setVideoId != null)
                        DesktopSongMenuFor(
                            song = song,
                            liked = song.videoId in likedIds,
                            actions = songActionsFor(song),
                            onToggleLike = { toggleLike(song) },
                            onRevertToOriginal = null,
                            onUpgradeQuality = null,
                            onInspectSpectrum = { overlays.spectrumTarget = song }
                                .takeIf { song.localUri != null || song.localPath != null },
                            onRemoveFromPlaylist = if (canRemoveFromPlaylist) {
                                { removeFromOpenPlaylist(song) }
                            } else {
                                null
                            },
                            onDismiss = onDismiss,
                        )
                    },
                ) { openMenu ->
                pageMenu = openMenu
                CompositionLocalProvider(LocalDesktopContextMenu provides openMenu) {
                val swipeBackGesture by DesktopAppearanceSettings.swipeBackGesture.collectAsState()
                val swipeBackTracker = remember { DesktopSwipeBackTracker() }
                LaunchedEffect(swipeBackGesture) {
                    if (!swipeBackGesture) swipeBackTracker.reset()
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(swipeBackGesture) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (shouldHandleBackPointerGesture(
                                            gestureEnabled = swipeBackGesture,
                                            isBackPressed = event.type == PointerEventType.Press &&
                                                event.buttons.isBackPressed,
                                        )
                                    ) {
                                        goBack()
                                    }
                                }
                            }
                        }
                        .pointerInput(swipeBackGesture) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Final)
                                    if (event.type == PointerEventType.Scroll) {
                                        val delta = event.changes.fold(Offset.Zero) { acc, change ->
                                            acc + change.scrollDelta
                                        }
                                        val consumed = event.changes.any { it.isConsumed }
                                        if (swipeBackTracker.onScroll(
                                                gestureEnabled = swipeBackGesture,
                                                deltaX = delta.x,
                                                deltaY = delta.y,
                                                consumed = consumed,
                                                nowMs = System.currentTimeMillis(),
                                            )
                                        ) {
                                            goBack()
                                        }
                                    }
                                }
                            }
                        },
                ) {
                    val currentRoute: DesktopPageRoute = when {
                        overlays.settingsPage != null -> DesktopPageRoute.Settings(overlays.settingsPage!!)
                        overlays.replay -> DesktopPageRoute.Replay
                        openedArtist != null -> DesktopPageRoute.Artist(openedArtist!!)
                        openedCollection?.loading == true -> DesktopPageRoute.CollectionLoading(
                            browseId = openedCollection!!.browseId,
                            title = openedCollection!!.title,
                        )
                        openedCollection != null -> DesktopPageRoute.Collection(openedCollection!!)
                        openedSubsonicLibrary != null -> DesktopPageRoute.SubsonicLibrary(openedSubsonicLibrary!!)
                        destination == DesktopDestination.LISTEN_NOW && homeMoodsAllOpen -> DesktopPageRoute.HomeMoodsAll
                        destination == DesktopDestination.EXPLORE && selectedMoodGenre != null -> DesktopPageRoute.ExploreMood(selectedMoodGenre!!)
                        destination == DesktopDestination.LIBRARY && libraryShowAll != null -> DesktopPageRoute.LibraryShowAll(libraryShowAll!!)
                        else -> DesktopPageRoute.Destination(destination)
                    }
                    val animatePageTransitions = smoothTransitions && !reduceAnimation
                    AnimatedContent(
                        targetState = currentRoute,
                        contentKey = { it.transitionKey },
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            if (animatePageTransitions) {
                                (fadeIn(tween(durationMillis = 220, easing = FastOutSlowInEasing)) +
                                    scaleIn(
                                        initialScale = 0.986f,
                                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                                    ))
                                    .togetherWith(
                                        fadeOut(tween(durationMillis = 150, easing = FastOutLinearInEasing)),
                                    )
                                    .using(SizeTransform(clip = false))
                            } else {
                                EnterTransition.None togetherWith ExitTransition.None using SizeTransform(clip = false)
                            }
                        },
                        label = "desktop-page-transition",
                    ) { route ->
                    when (route) {
                        // Settings and its pages stand in for the page, held to the width the
                        // Settings card had. Its prompts are still cards, over the page.
                        is DesktopPageRoute.Settings -> Box(
                            Modifier.fillMaxSize().padding(bottom = contentPadding.calculateBottomPadding()),
                        ) {
                            fun applyRestoredBackupState() {
                                history = persistence.history()
                                likedIds = persistence.likedIds()
                                dislikedIds = persistence.dislikedIds()
                                playlists = persistence.playlists()
                                replayGenres = persistence.boolean("replay_genres", true)
                                replaySummary = DesktopListeningStats.summary(replayPeriod)
                                statsRevision++
                                autoplay = persistence.boolean("autoplay", true)
                                dontRepeatSuggestions = persistence.boolean(KEY_DONT_REPEAT_SUGGESTIONS, false)
                                filterNonMusicAudio = persistence.boolean(DesktopLocalMusic.KEY_FILTER_NON_MUSIC_AUDIO, false)
                                localMusicRevision++
                                automix = persistence.boolean("automix", false)
                                automixOnSkip = persistence.boolean("automix_on_skip", false)
                                automixPhraseBars = persistence.string("automix_phrase_bars", "0").toIntOrNull()?.let { if (it == 8 || it == 16) it else 0 } ?: 0
                                automixPerformance = DesktopAutomixPerformanceMode.stored(
                                    persistence.string("automix_performance", "BALANCED"),
                                )
                                autoMixArtTransition = persistence.boolean("automix_art_transition", false)
                                autoMixMiniArtTransition = persistence.boolean("automix_mini_art_transition", false)
                                showBestPart = persistence.boolean("show_best_part", true)
                                showTotalDuration = persistence.boolean("show_total_duration", false)
                                shuffle = persistence.boolean("shuffle", false)
                                repeatMode = runCatching {
                                    DesktopRepeatMode.valueOf(persistence.string("repeat_mode", "OFF"))
                                }.getOrDefault(DesktopRepeatMode.OFF)
                                playbackSpeed = persistence.string("playback_speed", "1.0").toFloatOrNull() ?: 1.0f
                                crossfadeSeconds = persistence.string("crossfade_seconds", "0").toIntOrNull()?.coerceIn(0, 12) ?: 0
                                downloadQuality = persistence.string("download_quality", "AUTO")
                                downloadAutoSwitch = persistence.downloadAutoSwitch()
                                downloadIncludeLyrics = persistence.downloadIncludeLyrics()
                                trayIconEnabled = persistence.boolean("tray_icon", true)
                                closeToTray = persistence.boolean("close_to_tray", true)
                                spatialAudio = persistence.boolean("spatial_audio", false)
                                dolbyAtmos = persistence.boolean("dolby_atmos", true)
                                skipSilence = persistence.boolean("skip_silence", false)
                                smartVersionAlignment = persistence.boolean("smart_version_alignment", true)
                                outputPrecision = persistence.string("output_precision", "PCM_16")
                                legacyMeshGradient = persistence.boolean("legacy_mesh_gradient", false)
                                animatedCanvas = persistence.boolean("animated_canvas", true)
                                animatedArtistBanner = persistence.boolean("animated_artist_banner", true)
                                showNerdStats = persistence.boolean("show_nerd_stats", false)
                                syncedLyrics = persistence.boolean(DesktopLyricsClient.KEY_SYNCED_LYRICS, true)
                                lyricsBlur = persistence.boolean(DesktopLyricsClient.KEY_LYRICS_BLUR, true)
                                prioritizeSyllables = persistence.boolean(DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES, false)
                                lyricsOrder = persistence.lyricsSourceOrder()
                                lyricsOn = persistence.lyricsEnabledSources()
                                fullBleedArtwork = persistence.boolean("full_bleed_artwork", false)
                            }
                            CompositionLocalProvider(LocalDesktopPanelIsPage provides true) {
                            when (route.page) {
                                DesktopSettingsPage.BACKUP_AND_RESTORE -> DesktopBackupRestorePage(
                                    replaySummary = replaySummary,
                                    replayGenres = replayGenres,
                                    onReplayGenresChange = {
                                        replayGenres = it
                                        persistence.saveBoolean("replay_genres", it)
                                    },
                                    onOpenReplay = {
                                        overlays.settingsPage = null
                                        overlays.replay = true
                                    },
                                    onOpenDriveBackup = { overlays.settingsPage = DesktopSettingsPage.GOOGLE_DRIVE_BACKUP },
                                    onRestored = ::applyRestoredBackupState,
                                    onBack = ::goBack,
                                )
                                DesktopSettingsPage.GOOGLE_DRIVE_BACKUP -> DesktopGoogleDriveBackupPage(
                                    onRestored = ::applyRestoredBackupState,
                                    onReplaySynced = { statsRevision++ },
                                    onBack = ::goBack,
                                )
                                DesktopSettingsPage.EQUALIZER -> DesktopEqualizerDialog(onDismiss = ::goBack)
                                DesktopSettingsPage.AUDIO_OUTPUT -> DesktopAudioOutputDialog(onDismiss = ::goBack)
                                DesktopSettingsPage.LISTEN_TOGETHER -> DesktopListenTogetherDialog(
                                    autoplayEnabled = autoplay,
                                    currentPlaybackSong = playback.song,
                                    currentStreamSourceId = playback.streamSourceId,
                                    onDismiss = ::goBack,
                                )
                                DesktopSettingsPage.LYRICS_SOURCES -> DesktopLyricsSourcesDialog(
                                    order = lyricsOrder,
                                    enabled = lyricsOn,
                                    prioritizeSyllables = prioritizeSyllables,
                                    onReorder = {
                                        lyricsOrder = it
                                        persistence.saveLyricsSourceOrder(it)
                                    },
                                    onToggle = { name ->
                                        lyricsOn = if (name in lyricsOn) lyricsOn - name else lyricsOn + name
                                        persistence.saveLyricsEnabledSources(lyricsOn)
                                    },
                                    onPrioritizeSyllables = {
                                        prioritizeSyllables = it
                                        persistence.saveBoolean(DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES, it)
                                    },
                                    onReset = {
                                        lyricsOrder = DesktopLyricsClient.allSources().map { it.name }
                                        lyricsOn = lyricsOrder.toSet()
                                        prioritizeSyllables = false
                                        persistence.saveLyricsSourceOrder(lyricsOrder)
                                        persistence.saveLyricsEnabledSources(lyricsOn)
                                        persistence.saveBoolean(DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES, false)
                                    },
                                    onDismiss = ::goBack,
                                )
                                DesktopSettingsPage.TRANSLATION_LANGUAGE -> DesktopTranslationLanguageDialog(onDismiss = ::goBack)
                                DesktopSettingsPage.SPOTIFY_CANVAS -> DesktopSpotifyCanvasDialog(
                                    onDismiss = ::goBack,
                                    onSaved = { spotifyCanvasCookie = it },
                                )
                                DesktopSettingsPage.EXTENSIONS -> DesktopExtensionsPage(
                                    onOpenRepo = { repoUrl ->
                                        overlays.extensionRepoUrl = repoUrl
                                        overlays.settingsPage = DesktopSettingsPage.EXTENSION_REPO
                                    },
                                    onBack = ::goBack,
                                )
                                DesktopSettingsPage.EXTENSION_REPO -> DesktopExtensionRepoPage(
                                    repoUrl = overlays.extensionRepoUrl.orEmpty(),
                                    onBack = ::goBack,
                                )
                                DesktopSettingsPage.DISCORD -> DesktopDiscordPage(
                                    song = playback.song,
                                    positionMs = playerPosition.positionMs,
                                    durationMs = playback.durationMs,
                                    playerPosition = playerPosition,
                                    isPlaying = playback.isPlaying,
                                    playbackSpeed = playbackSpeed,
                                    discord = DesktopDiscordConnection(
                                        canSignIn = DesktopWebSignIn.available,
                                        signingIn = discordSignInJob != null,
                                        error = discordSignInError,
                                        onSignIn = ::signInToDiscord,
                                        onEnterToken = { overlays.discordToken = true },
                                    ),
                                    onDismiss = ::goBack,
                                )
                                DesktopSettingsPage.INTEGRATIONS -> {
                                    val ytLabel = activeAccount?.profiles
                                        ?.firstOrNull { it.profileId == activeProfileId }?.name?.takeIf(String::isNotBlank)
                                        ?: activeAccount?.email?.takeIf(String::isNotBlank)
                                        ?: activeAccount?.name?.takeIf(String::isNotBlank)
                                    DesktopIntegrationsDialog(
                                        spotify = DesktopSpotifyConnection(
                                            connected = spotifyCanvasCookie.isNotBlank(),
                                            canSignIn = DesktopWebSignIn.available,
                                            signingIn = spotifySignInJob != null,
                                            error = spotifySignInError,
                                            onSignIn = ::signInToSpotify,
                                            onPasteCookie = { overlays.settingsPage = DesktopSettingsPage.SPOTIFY_CANVAS },
                                            onDisconnect = {
                                                DesktopSpotifyToken.setCookie("")
                                                spotifyCanvasCookie = ""
                                            },
                                        ),
                                        youtubeAccountLabel = ytLabel,
                                        youtubeSignedIn = youtubeSignedIn,
                                        onResyncYouTube = {
                                            scope.launch { resyncYouTubeAccount(reason = "settings_manual", manual = true) }
                                        },
                                        onOpenYouTubeAccounts = { overlays.accounts = true },
                                        onOpenDiscord = { overlays.settingsPage = DesktopSettingsPage.DISCORD },
                                        onOpenLastfm = { overlays.lastfmLogin = true },
                                        onOpenListenBrainz = { overlays.listenBrainzToken = true },
                                        onDismiss = ::goBack,
                                    )
                                }
                                DesktopSettingsPage.LICENSES -> DesktopLicensesPage(onDismiss = ::goBack)
                                DesktopSettingsPage.UPDATES -> DesktopUpdatesPage(onDismiss = ::goBack)
                                else -> {
                                    val accountAvatarUrl = activeAccount?.profiles
                                        ?.firstOrNull { it.profileId == activeProfileId }?.avatar?.takeIf(String::isNotBlank)
                                        ?: activeAccount?.avatar?.takeIf(String::isNotBlank)
                                        ?: activeAccount?.profiles?.firstOrNull()?.avatar?.takeIf(String::isNotBlank)
                                    val accountSub = activeAccount?.email?.takeIf(String::isNotBlank)
                                        ?: if (youtubeSignedIn) DesktopStrings["signed_in", "Signed in"]
                                        else DesktopStrings[
                                            "d_discord_rich_presence_last_fm_and_listenbrainz",
                                            "Discord rich presence, Last.fm and ListenBrainz",
                                        ]
                                    DesktopSettingsRouter(
                                        page = route.page,
                                        state = DesktopSettingsUiState(
                                            query = settingsQuery,
                                            onQueryChange = { settingsQuery = it },
                                            listState = settingsListState,
                                            accountAvatar = accountAvatarUrl,
                                            accountSubtitle = accountSub,
                                            autoplay = autoplay,
                                            onAutoplayChange = ::setAutoplay,
                                            automix = automix,
                                            onAutomixChange = {
                                                automix = it
                                                persistence.saveBoolean("automix", it)
                                            },
                                            automixOnSkip = automixOnSkip,
                                            onAutomixOnSkipChange = {
                                                automixOnSkip = it
                                                persistence.saveBoolean("automix_on_skip", it)
                                            },
                                            automixPerformance = automixPerformance,
                                            onAutomixPerformanceChange = {
                                                automixPerformance = it
                                                persistence.saveString("automix_performance", it.name)
                                            },
                                            automixPhraseBars = automixPhraseBars,
                                            onAutomixPhraseBarsChange = {
                                                automixPhraseBars = it
                                                persistence.saveString("automix_phrase_bars", it.toString())
                                            },
                                            autoMixArtTransition = autoMixArtTransition,
                                            onAutoMixArtTransitionChange = {
                                                autoMixArtTransition = it
                                                DesktopPlayerSettings.setAutoMixArtTransition(it)
                                            },
                                            autoMixMiniArtTransition = autoMixMiniArtTransition,
                                            onAutoMixMiniArtTransitionChange = {
                                                autoMixMiniArtTransition = it
                                                DesktopPlayerSettings.setAutoMixMiniPlayerTransition(it)
                                            },
                                            showBestPart = showBestPart,
                                            onShowBestPartChange = {
                                                showBestPart = it
                                                DesktopPlayerSettings.setShowBestPart(it)
                                            },
                                            showTotalDuration = showTotalDuration,
                                            onShowTotalDurationChange = {
                                                showTotalDuration = it
                                                DesktopPlayerSettings.setShowTotalDuration(it)
                                            },
                                            shuffle = shuffle,
                                            onShuffleChange = ::setShuffle,
                                            repeatMode = repeatMode,
                                            onRepeatModeChange = {
                                                repeatMode = it
                                                persistence.saveString("repeat_mode", it.name)
                                            },
                                            playbackSpeed = playbackSpeed,
                                            onPlaybackSpeedChange = {
                                                playbackSpeed = it
                                                persistence.saveString("playback_speed", it.toString())
                                            },
                                            crossfadeSeconds = crossfadeSeconds,
                                            onCrossfadeSecondsChange = {
                                                crossfadeSeconds = it
                                                persistence.saveString("crossfade_seconds", it.toString())
                                            },
                                            animatedCanvas = animatedCanvas,
                                            onAnimatedCanvasChange = {
                                                animatedCanvas = it
                                                persistence.saveBoolean("animated_canvas", it)
                                            },
                                            animatedArtistBanner = animatedArtistBanner,
                                            onAnimatedArtistBannerChange = {
                                                animatedArtistBanner = it
                                                persistence.saveBoolean("animated_artist_banner", it)
                                            },
                                            spotifyCanvasReady = spotifyCanvasCookie.isNotBlank(),
                                            dontRepeatSuggestions = dontRepeatSuggestions,
                                            onDontRepeatSuggestionsChange = {
                                                dontRepeatSuggestions = it
                                                persistence.saveBoolean(KEY_DONT_REPEAT_SUGGESTIONS, it)
                                            },
                                            filterNonMusicAudio = filterNonMusicAudio,
                                            onFilterNonMusicAudioChange = {
                                                filterNonMusicAudio = it
                                                persistence.saveBoolean(DesktopLocalMusic.KEY_FILTER_NON_MUSIC_AUDIO, it)
                                                localMusicRevision++
                                            },
                                            onChooseLocalMusicFolder = { onChosen ->
                                                DesktopLocalMusic.chooseFolder()?.let { chosen ->
                                                    DesktopLocalMusic.setFolder(chosen)
                                                    onChosen()
                                                    localMusicRevision++
                                                }
                                            },
                                            onLocalMusicFolderChanged = { localMusicRevision++ },
                                            syncedLyrics = syncedLyrics,
                                            onSyncedLyricsChange = {
                                                syncedLyrics = it
                                                persistence.saveBoolean(DesktopLyricsClient.KEY_SYNCED_LYRICS, it)
                                            },
                                            lyricsBlur = lyricsBlur,
                                            onLyricsBlurChange = {
                                                lyricsBlur = it
                                                persistence.saveBoolean(DesktopLyricsClient.KEY_LYRICS_BLUR, it)
                                            },
                                            enabledLyricsSources = DesktopLyricsClient.enabledSources(lyricsOrder, lyricsOn),
                                            showNerdStats = showNerdStats,
                                            onShowNerdStatsChange = {
                                                showNerdStats = it
                                                persistence.saveBoolean("show_nerd_stats", it)
                                            },
                                            fullBleedArtwork = fullBleedArtwork,
                                            onFullBleedArtworkChange = {
                                                fullBleedArtwork = it
                                                persistence.saveBoolean("full_bleed_artwork", it)
                                            },
                                            legacyMeshGradient = legacyMeshGradient,
                                            onLegacyMeshGradientChange = {
                                                legacyMeshGradient = it
                                                persistence.saveBoolean("legacy_mesh_gradient", it)
                                            },
                                            trayIconEnabled = trayIconEnabled,
                                            onTrayIconChange = {
                                                trayIconEnabled = it
                                                persistence.saveBoolean("tray_icon", it)
                                            },
                                            closeToTray = closeToTray,
                                            onCloseToTrayChange = {
                                                closeToTray = it
                                                persistence.saveBoolean("close_to_tray", it)
                                            },
                                            spatialAudio = spatialAudio,
                                            onSpatialAudioChange = {
                                                spatialAudio = it
                                                persistence.saveBoolean("spatial_audio", it)
                                            },
                                            dolbyAtmos = dolbyAtmos,
                                            onDolbyAtmosChange = {
                                                dolbyAtmos = it
                                                DesktopAddonSettings.dolbyAtmosEnabled = it
                                                persistence.saveBoolean("dolby_atmos", it)
                                                DesktopAddonSource.clearCompletedTrackCalls()
                                            },
                                            skipSilence = skipSilence,
                                            onSkipSilenceChange = {
                                                skipSilence = it
                                                persistence.saveBoolean("skip_silence", it)
                                            },
                                            smartVersionAlignment = smartVersionAlignment,
                                            onSmartVersionAlignmentChange = {
                                                smartVersionAlignment = it
                                                persistence.saveBoolean("smart_version_alignment", it)
                                            },
                                            outputPrecision = outputPrecision,
                                            onOutputPrecisionChange = {
                                                outputPrecision = it
                                                persistence.saveString("output_precision", it)
                                            },
                                            outputSummary = playbackEngine.outputSummary(),
                                            downloadQuality = downloadQuality,
                                            onDownloadQualityChange = {
                                                downloadQuality = it
                                                persistence.saveString("download_quality", it)
                                            },
                                            downloadAutoSwitch = downloadAutoSwitch,
                                            onDownloadAutoSwitchChange = {
                                                downloadAutoSwitch = it
                                                persistence.saveDownloadAutoSwitch(it)
                                            },
                                            downloadIncludeLyrics = downloadIncludeLyrics,
                                            onDownloadIncludeLyricsChange = {
                                                downloadIncludeLyrics = it
                                                persistence.saveDownloadIncludeLyrics(it)
                                            },
                                            autoDownloadLiked = autoDownloadLiked,
                                            onAutoDownloadLikedChange = {
                                                autoDownloadLiked = it
                                                persistence.saveAutoDownloadLiked(it)
                                            },
                                            audioQuality = audioQuality,
                                            onAudioQualityChange = {
                                                audioQuality = it
                                                persistence.saveAudioQuality(it)
                                            },
                                            sleepTimerMinutes = sleepTimerMinutes,
                                            sleepAfterTrack = sleepAfterTrack,
                                            sleepRemainingMs = sleepRemainingMs,
                                            sourceConfigs = sourceConfigs,
                                            sourceStatus = sourceStatus,
                                            onSourceEnabledChange = { config, enabled ->
                                                val next = sourceConfigs.map {
                                                    if (it.id == config.id && it.kind != DesktopSourceKind.YOUTUBE) {
                                                        it.copy(enabled = enabled)
                                                    } else {
                                                        it
                                                    }
                                                }
                                                persistence.saveSourceConfigs(next)
                                                sourceConfigs = persistence.sourceConfigs()
                                                DesktopModuleSource.reload()
                                            },
                                            onSaveSource = { saved ->
                                                val without = sourceConfigs.filterNot {
                                                    it.id == saved.id ||
                                                        (saved.kind == DesktopSourceKind.CUSTOM_MODULE &&
                                                            it.kind == DesktopSourceKind.CUSTOM_MODULE)
                                                }
                                                persistence.saveSourceConfigs((without + saved).inSourceOrder())
                                                sourceConfigs = persistence.sourceConfigs()
                                                DesktopAddonSource.forget(saved.id)
                                                DesktopModuleSource.reload()
                                            },
                                            onRemoveSource = { config ->
                                                if (config.isUserAdded) {
                                                    persistence.saveSourceConfigs(sourceConfigs.filterNot { it.id == config.id })
                                                    sourceConfigs = persistence.sourceConfigs()
                                                    DesktopAddonSource.forget(config.id)
                                                    DesktopModuleSource.reload()
                                                }
                                            },
                                            onMoveSource = { config, delta ->
                                                val next = moveUserSource(sourceConfigs, config.id, delta)
                                                persistence.saveSourceConfigs(next)
                                                sourceConfigs = persistence.sourceConfigs()
                                            },
                                            onTestSource = { candidate ->
                                                sourceStatus = sourceStatus + (candidate.id to "Checking source…")
                                                scope.launch {
                                                    val health = when (candidate.kind) {
                                                        DesktopSourceKind.OPENSUBSONIC ->
                                                            DesktopOpenSubsonic.healthSummary(candidate)
                                                        DesktopSourceKind.ADDON ->
                                                            DesktopAddonSource.health(candidate)
                                                        else ->
                                                            DesktopModuleSource.health(candidate)
                                                    }
                                                    health.fold(
                                                        onSuccess = { sourceStatus = sourceStatus + (candidate.id to it) },
                                                        onFailure = {
                                                            sourceStatus = sourceStatus +
                                                                (
                                                                    candidate.id to DesktopAddonClient.redactUrlsInText(
                                                                        it.message ?: "Source unavailable",
                                                                    )
                                                                )
                                                        },
                                                    )
                                                }
                                            },
                                            onNavigate = { target -> overlays.settingsPage = target },
                                            onBack = ::goBack,
                                        ),
                                    )
                                }
                            }
                            }
                        }
                        DesktopPageRoute.Replay -> DesktopReplayPage(
                            summary = replaySummary,
                            period = replayPeriod,
                            holder = replayHolder,
                            yearData = replayYearData,
                            onOpenYearStory = { overlays.replayYearStory = it },
                            onPeriodChange = { replayPeriod = it },
                            onPlaySong = { playSong(it) },
                            onOpenArtist = ::openArtistByName,
                            contentPadding = contentPadding,
                        )
                        is DesktopPageRoute.Artist -> DesktopArtistPage(
                            state = artistState,
                            fallbackName = route.target.name,
                            browseId = route.target.browseId,
                            animatedArtistBanner = animatedArtistBanner && mainWindowVisible,
                            isPlaying = playback.isPlaying,
                            onTogglePlayPause = { if (selectedSong != null) togglePlayPauseFromUser() },
                            onRetry = {
                                artistState = UiState.Loading
                                artistReloads++
                            },
                            onPlaySongs = { songs, index ->
                                playSongs(songs, index, artistSource(route.target))
                            },
                            onShuffle = { songs ->
                                playSongs(songs, 0, artistSource(route.target))
                            },
                            onOpenMenu = { song -> openMenu(song) },
                            onShelfItemClick = ::openShelfItem,
                            // A channel subscription is the account's, so a guest is never shown
                            // the button.
                            onToggleSubscription = if (youtubeSignedIn) ::toggleSubscription else null,
                            contentPadding = contentPadding,
                        )
                        is DesktopPageRoute.SubsonicLibrary -> DesktopSubsonicLibraryPage(
                            target = route.target,
                            state = subsonicLibraryState,
                            selectedFolderId = subsonicLibraryFolderId,
                            onSelectFolder = { folderId ->
                                subsonicLibraryFolderId = folderId
                                val cacheKey = "${route.target.sourceId}::${folderId.orEmpty()}"
                                val cached = subsonicLibraryCache[cacheKey]
                                if (cached != null) {
                                    subsonicLibraryState = UiState.Success(cached)
                                } else {
                                    subsonicLibraryState = UiState.Loading
                                    subsonicLibraryReloads++
                                }
                            },
                            onRefresh = {
                                subsonicLibraryCache.keys
                                    .filter { it.startsWith("${route.target.sourceId}::") }
                                    .forEach { subsonicLibraryCache.remove(it) }
                                subsonicLibraryState = UiState.Loading
                                subsonicLibraryReloads++
                            },
                            onRetry = {
                                val cacheKey = "${route.target.sourceId}::${subsonicLibraryFolderId.orEmpty()}"
                                subsonicLibraryCache.remove(cacheKey)
                                subsonicLibraryState = UiState.Loading
                                subsonicLibraryReloads++
                            },
                            onBrowseClick = ::openBrowseItem,
                            onPlaySongs = { list, index, source -> playSongs(list, index, source) },
                            onShuffleAll = { list, source -> playSongs(list.shuffled(), 0, source) },
                            onSongsAppended = { newSongs, reachedEnd ->
                                val current = (subsonicLibraryState as? UiState.Success)?.data
                                    ?: return@DesktopSubsonicLibraryPage
                                val merged = (current.songs + newSongs).distinctBy { it.videoId }
                                val updated = current.copy(songs = merged, hasMoreSongs = !reachedEnd)
                                val cacheKey = "${route.target.sourceId}::${subsonicLibraryFolderId.orEmpty()}"
                                subsonicLibraryCache[cacheKey] = updated
                                subsonicLibraryState = UiState.Success(updated)
                            },
                            likedIds = likedIds,
                            onToggleLike = ::toggleLike,
                            onDownload = ::downloadSong,
                            onAddToPlaylist = { playlistTarget = it },
                            downloadedIds = downloads.map(Song::videoId).toSet(),
                            downloadInProgress = downloadInProgress,
                            menu = { song -> songMenu(song) },
                            contentPadding = contentPadding,
                        )
                        is DesktopPageRoute.CollectionLoading -> DesktopPageScaffold(contentPadding) {
                            Box(Modifier.fillMaxSize()) {
                                val error = collectionError
                                if (error != null) {
                                    DesktopErrorPage(error) { collectionReloads++ }
                                } else {
                                    val title = route.title
                                    DesktopLoadingPage(if (title.isBlank()) "Loading…" else "Loading $title…")
                                }
                            }
                        }
                        is DesktopPageRoute.Collection -> DesktopCollectionPage(
                            collection = route.collection,
                            loadingMore = collectionLoadingMore,
                            onLoadMore = ::loadMoreCollectionSongs,
                            isPlaying = playback.isPlaying,
                            onTogglePlayPause = { if (selectedSong != null) togglePlayPauseFromUser() },
                            onRename = { overlays.rename = true }.takeIf { route.collection.owned == true },
                            onShare = route.collection
                                .takeIf { it.type == BrowseType.ALBUM || it.type == BrowseType.PLAYLIST }
                                ?.let { collection -> { shareCollection(collection) } },
                            onDelete = { overlays.delete = true }.takeIf { route.collection.owned == true },
                            onReorder = { overlays.reorder = true }.takeIf {
                                route.collection.owned == true && route.collection.type == BrowseType.PLAYLIST
                            },
                            onRemoveFromPlaylist = if (
                                route.collection.owned == true && route.collection.type == BrowseType.PLAYLIST
                            ) {
                                { index, song -> removeFromOpenPlaylist(song, index) }
                            } else {
                                null
                            },
                            likedIds = likedIds,
                            onPlaySongs = { songs, index ->
                                playSongs(songs, index, collectionSource(route.collection))
                            },
                            onShuffle = { songs ->
                                playSongs(songs.shuffled(), 0, collectionSource(route.collection))
                            },
                            onSavePlaylist = ::saveCollectionAsPlaylist,
                            onDownloadAll = ::downloadAll,
                            animatedCanvas = animatedCanvas && mainWindowVisible,
                            onToggleLike = { song ->
                                toggleLike(song)
                            },
                            onAddToPlaylist = { playlistTarget = it },
                            onDownload = ::downloadSong,
                            downloadedIds = downloads.map(Song::videoId).toSet(),
                            downloadInProgress = downloadInProgress,
                            contentPadding = contentPadding,
                        )
                        DesktopPageRoute.HomeMoodsAll -> Column(Modifier.fillMaxSize()) {
                            MoodGridPage(
                                gridState = moodsGridState,
                                onClick = ::playMood,
                                contentPadding = sharedPagePadding,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        is DesktopPageRoute.ExploreMood -> Column(Modifier.fillMaxSize()) {
                            MoodGenrePlaylistsScreen(
                                title = route.mood.title,
                                state = moodGenreShelves,
                                listState = moodGenreListState,
                                onItemClick = { item -> openShelfItem(item, route.mood.title) },
                                onRetry = {
                                    moodGenreShelves = UiState.Loading
                                    moodGenreReloads++
                                },
                                contentPadding = sharedPagePadding,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        is DesktopPageRoute.LibraryShowAll -> Column(Modifier.fillMaxSize()) {
                            // The phone keeps the grid's sort beside it, in the bar above; here it sits
                            // at the end of the row the way back is on.
                            Row(
                                Modifier.fillMaxWidth().padding(top = 8.dp, end = 12.dp),
                                horizontalArrangement = Arrangement.End,
                            ) { DesktopLibrarySortMenu() }
                            spotifyLibraryStatus?.takeIf { route.shelf.title == SPOTIFY_SHELF }?.let { status ->
                                Text(
                                    status,
                                    color = DesktopSecondary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 12.dp),
                                )
                            }
                            LibraryGridPage(
                                shelf = route.shelf,
                                gridState = libraryGridState,
                                onItemClick = ::openLibraryItem,
                                onItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                                contentPadding = sharedPagePadding,
                                modifier = Modifier.weight(1f),
                                onNewPlaylist = { overlays.playlistDialog = true }
                                    .takeIf { route.shelf.title == PLAYLISTS_SHELF },
                            )
                        }
                        is DesktopPageRoute.Destination -> when (route.destination) {
                        DesktopDestination.LISTEN_NOW -> HomeScreen(
                            state = homeState,
                            listState = homeListState,
                            onItemClick = { item, shelfTitle -> openShelfItem(item, shelfTitle) },
                            onRetry = { loadHome() },
                            refreshing = false,
                            onRefresh = { loadHome() },
                            pullState = rememberPullToRefreshState(),
                            contentPadding = sharedPagePadding,
                            title = DesktopStrings["home", "Home"],
                            showWordmark = false,
                            chips = if (youtubeSourceEnabled) homeChips else emptyList(),
                            selectedChip = selectedHomeChip,
                            onChipSelect = { chip -> loadHome(chip) },
                            signedIn = youtubeSignedIn,
                            onSignIn = { overlays.accounts = true },
                            onItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                            onLoadMore = ::loadMoreHome,
                            loadingMore = homeLoadingMore,
                            recentlyPlayedLoading = homeRecentsLoading,
                            currentSong = playback.song,
                            isPlaying = playback.isPlaying,
                            topPicks = topPicks,
                            topPicksLoading = topPicksLoading,
                            listenerName = activeAccount?.profiles?.firstOrNull { it.profileId == activeProfileId }?.name?.takeIf(String::isNotBlank)
                                ?: activeAccount?.name?.takeIf(String::isNotBlank),
                            onTopPickClick = ::openTopPick,
                            onTopPickLongPress = { pick ->
                                pick.browseId?.let { browseId ->
                                    openCollection(
                                        browseId = browseId,
                                        fallback = BrowseItem(
                                            browseId = browseId,
                                            title = pick.title,
                                            subtitle = pick.artistName.orEmpty(),
                                            thumbnailUrl = pick.images.firstOrNull(),
                                            type = BrowseType.ALBUM,
                                        ),
                                    )
                                }
                            },
                            onMoodClick = ::playMood,
                            onMoodsShowAll = { homeMoodsAllOpen = true },
                            artworkMotion = !reduceAnimation && mainWindowVisible && !overlays.nowPlaying,
                        )
                        DesktopDestination.RADIO -> MixesScreen(
                            title = DesktopStrings["radio", "Radio"],
                            state = mixesState,
                            signedIn = youtubeSignedIn,
                            listState = mixesListState,
                            onItemClick = { item -> openShelfItem(item, DesktopStrings["radio", "Radio"]) },
                            onRetry = {
                                mixesState = UiState.Loading
                                mixesReloads++
                            },
                            onSignIn = { overlays.accounts = true },
                            refreshing = false,
                            onRefresh = {
                                mixesState = UiState.Loading
                                mixesReloads++
                            },
                            pullState = rememberPullToRefreshState(),
                            contentPadding = sharedPagePadding,
                            onItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                        )
                        DesktopDestination.EXPLORE -> ExploreScreen(
                            state = exploreState,
                            listState = exploreListState,
                            onCategoryClick = ::openMoodGenre,
                            onRetry = { exploreReloads++ },
                            refreshing = false,
                            onRefresh = { exploreReloads++ },
                            pullState = rememberPullToRefreshState(),
                            contentPadding = sharedPagePadding,
                            showTitle = true,
                        )
                        DesktopDestination.SEARCH -> {
                            val isAddonSearch = searchProviderId == "addons" ||
                                searchProviders.firstOrNull { it.id == searchProviderId }?.addon != null
                            val addonSearchSongs = remember(searchRows) {
                                searchRows.mapNotNull { row ->
                                    when (row) {
                                        is SearchResult.Track -> row.song
                                        is SearchResult.TopTrack -> row.song
                                        else -> null
                                    }
                                }
                            }
                            SearchScreen(
                            title = DesktopStrings["search", "Search"],
                                query = query,
                                onQueryChange = ::editQuery,
                                filter = searchFilter,
                                // The playing row's indicator, as the phone passes it: the engine's
                                // live state, not the selection a track change publishes behind it.
                                currentSong = playback.song,
                                isPlaying = playback.isPlaying,
                                onFilterChange = {
                                    searchFilter = it
                                    if (query.isNotBlank()) search()
                                },
                                results = when {
                                    isAddonSearch -> null
                                    searchLoading -> UiState.Loading
                                    searchError != null -> UiState.Error(searchError!!)
                                    searchCommitted -> UiState.Success(searchRows)
                                    else -> null
                                },
                                searchingAddons = isAddonSearch,
                                addonResults = if (isAddonSearch) {
                                    when {
                                        searchLoading -> UiState.Loading
                                        searchError != null -> UiState.Error(searchError!!)
                                        searchCommitted -> UiState.Success(addonSearchSongs)
                                        else -> null
                                    }
                                } else {
                                    null
                                },
                                loadingMore = false,
                                onLoadMore = {},
                                listState = searchListState,
                                scrollResetTrigger = searchScrollReset,
                                focusRequested = searchFocusRequested,
                                onFocusHandled = { searchFocusRequested = false },
                                onSongClick = { songs, index ->
                                    songs.getOrNull(index)?.let { song ->
                                        recordSongSearch(song)
                                        playSong(song, source = DesktopQueueSource(DesktopStrings["search", "Search"], PlaybackSourceType.SEARCH))
                                    }
                                },
                                onSongLongPress = ::openMenu,
                                onSongSwipe = { song ->
                                    if (DesktopAppUiHost.swipeToPlayNext.value) playNext(song) else addToQueue(song)
                                },
                                onTopResultPlay = { song ->
                                    recordSongSearch(song)
                                    playSong(song, source = DesktopQueueSource(DesktopStrings["search", "Search"], PlaybackSourceType.SEARCH))
                                },
                                onTopResultPlaylist = { song ->
                                    recordSongSearch(song)
                                    playlistTarget = song
                                },
                                onBrowseClick = { item ->
                                    recordBrowseSearch(item)
                                    openBrowseItem(item)
                                },
                                history = searchHistory,
                                // The typed text leads the list, put there by the keystroke rather than
                                // taken from the response — the page drops it, as the phone's does.
                                suggestions = if (searchTyping && query.isNotBlank() && searchProviderId == "youtube") {
                                    listOf(query) +
                                        searchSuggestions.filterNot { it.equals(query, ignoreCase = true) }
                                } else {
                                    emptyList()
                                },
                                typeaheadResults = if (searchTyping && query.isNotBlank() && searchProviderId == "youtube") searchTypeahead else emptyList(),
                                onSubmit = ::search,
                                onSuggestionClick = ::runSearch,
                                onHistoryClick = { entity ->
                                    // Going back to a recent does not record it again, as on the phone.
                                    when (entity.entityType) {
                                        EntityType.TRACK -> playSong(
                                            Song(
                                                videoId = entity.id,
                                                title = entity.title,
                                                artist = entity.subtitle,
                                                thumbnailUrl = entity.artworkUrl,
                                            ),
                                            source = DesktopQueueSource(entity.title, PlaybackSourceType.SEARCH),
                                        )
                                        EntityType.ARTIST -> openArtist(entity.id, entity.title)
                                        EntityType.ALBUM, EntityType.PLAYLIST -> openBrowseItem(
                                            BrowseItem(
                                                browseId = entity.id,
                                                title = entity.title,
                                                subtitle = entity.subtitle,
                                                thumbnailUrl = entity.artworkUrl,
                                                type = if (entity.entityType == EntityType.ALBUM) BrowseType.ALBUM else BrowseType.PLAYLIST,
                                            ),
                                        )
                                        else -> {}
                                    }
                                },
                                onHistoryRemove = DesktopSearchHistory::remove,
                                onHistoryClear = DesktopSearchHistory::clear,
                                onTypeaheadLongPress = ::openMenu,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = sharedPagePadding,
                                topPadding = if (LocalDesktopCompact.current || sidebarMinimized) 12.dp else sharedPageTopPadding,
                                showField = LocalDesktopCompact.current || sidebarMinimized,
                                sourceSwitcher = if ((LocalDesktopCompact.current || sidebarMinimized) && searchProviders.isNotEmpty()) {
                                    {
                                        val options = listOf("YouTube Music") + searchProviders.map { it.displayName }
                                        val selectedIdx = searchProviders.indexOfFirst { it.id == searchProviderId }
                                            .let { if (it >= 0) it + 1 else 0 }
                                        PillSegmentedControl(
                                            options = options,
                                            selectedIndex = selectedIdx,
                                            onSelect = { idx ->
                                                val nextId = if (idx == 0) "youtube" else searchProviders[idx - 1].id
                                                selectSearchProvider(nextId)
                                            },
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                        DesktopDestination.LIBRARY -> LibraryScreen(
                            signedIn = youtubeSignedIn,
                            state = libraryState,
                            listState = libraryListState,
                            onShelfItemClick = ::openLibraryItem,
                            onShelfItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                            onNewPlaylist = { overlays.playlistDialog = true },
                            onImportSpotifyPlaylist = { spotifyImportOpen = true },
                            onShowAll = { shelf -> libraryShowAll = shelf },
                            replay = {
                                // The phone's wallet of Replay cards, or nothing until there is
                                // listening to deal them from.
                                val cards = remember(replaySummary) { replaySummary.heroCards() }
                                if (!replaySummary.isEmpty && cards.isNotEmpty()) {
                                    ShelfRow(
                                        modifier = Modifier.padding(vertical = 6.dp),
                                        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        items(cards, key = { it.label }) { card ->
                                            ReplayCreditCard(
                                                label = card.label,
                                                value = card.value,
                                                detail = card.detail,
                                                artworkUrl = card.artworkUrl,
                                                holder = replayHolder,
                                                memberSince = replaySummary.memberSince(),
                                                onClick = { overlays.replay = true },
                                                modifier = Modifier.width(300.dp),
                                            )
                                        }
                                    }
                                }
                            },
                            onSignIn = { overlays.accounts = true },
                            onRetry = ::reloadLibrary,
                            refreshing = false,
                            onRefresh = ::reloadLibrary,
                            pullState = rememberPullToRefreshState(),
                            contentPadding = sharedPagePadding,
                            links = libraryLinks,
                            deviceItems = libraryDeviceItems,
                            showTitle = true,
                        )
                        DesktopDestination.HISTORY -> {
                            val historySource = DesktopQueueSource(
                                title = DesktopStrings["history", "History"],
                                type = PlaybackSourceType.HISTORY,
                                id = "history:all",
                            )
                            DesktopHistoryPage(
                                // The account's history when there is one, and what
                                // this computer played when there is not.
                                history = remoteHistory.ifEmpty { history },
                                isPlaying = playback.isPlaying,
                                onTogglePlayPause = { if (selectedSong != null) togglePlayPauseFromUser() },
                                onSongClick = { playSong(it, source = historySource) },
                                onPlaySongs = { list, index -> playSongs(list, index, historySource) },
                                onShuffleAll = { list -> playSongs(list.shuffled(), 0, historySource) },
                                likedIds = likedIds,
                                onToggleLike = ::toggleLike,
                                onDownload = ::downloadSong,
                                onAddToPlaylist = { playlistTarget = it },
                                downloadedIds = downloads.map(Song::videoId).toSet(),
                                downloadInProgress = downloadInProgress,
                                contentPadding = contentPadding,
                                menu = { song -> songMenu(song) },
                            )
                        }
                        DesktopDestination.DOWNLOADS -> Box(Modifier.fillMaxSize()) {
                            val downloadsSource = DesktopQueueSource(
                                title = DesktopStrings["downloads", "Downloads"],
                                type = PlaybackSourceType.BROWSE,
                                id = "downloaded:all",
                            )
                            DesktopDownloadsPage(
                                downloads = downloads,
                                isPlaying = playback.isPlaying,
                                onTogglePlayPause = { if (selectedSong != null) togglePlayPauseFromUser() },
                                onSongClick = { playSong(it, source = downloadsSource) },
                                onPlaySongs = { list, index, src -> playSongs(list, index, src ?: downloadsSource) },
                                onShuffleAll = { list, src -> playSongs(list.shuffled(), 0, src ?: downloadsSource) },
                                likedIds = likedIds,
                                onToggleLike = ::toggleLike,
                                onAddToPlaylist = { playlistTarget = it },
                                contentPadding = contentPadding,
                                menu = { song -> songMenu(song) },
                            )
                        }
                        DesktopDestination.LOCAL_MUSIC -> {
                            val localSource = DesktopQueueSource(
                                title = DesktopStrings["local_music", "Local Music"],
                                type = PlaybackSourceType.BROWSE,
                                id = "local:all",
                            )
                            DesktopLocalMusicPage(
                                songs = localSongs,
                                isPlaying = playback.isPlaying,
                                onTogglePlayPause = { if (selectedSong != null) togglePlayPauseFromUser() },
                                onSongClick = { playSong(it, source = localSource) },
                                onPlaySongs = { list, index, src -> playSongs(list, index, src ?: localSource) },
                                onShuffleAll = { list, src -> playSongs(list.shuffled(), 0, src ?: localSource) },
                                likedIds = likedIds,
                                onToggleLike = ::toggleLike,
                                onAddToPlaylist = { playlistTarget = it },
                                localPlaylists = visibleLocalPlaylists,
                                onCreatePlaylist = { overlays.localPlaylistDialog = true },
                                onOpenPlaylist = ::openPlaylist,
                                showPlaylistsAndFolders = true,
                                contentPadding = contentPadding,
                                onOpenSpectrum = {
                                    val target = selectedSong?.takeIf { it.localUri != null || it.localPath != null }
                                        ?: localSongs.firstOrNull()
                                    if (target != null) overlays.spectrumTarget = target
                                }.takeIf { localSongs.isNotEmpty() },
                                menu = { song -> songMenu(song) },
                            )
                        }
                        DesktopDestination.SETTINGS -> Unit
                        }
                    }
                    }
                    // Accessible from every page whenever the download queue has active or failed items.
                    if (downloadInProgress.isNotEmpty() && !overlays.nowPlaying && !overlays.downloadManager) {
                        DesktopActionButton(
                            downloadQueueButtonLabel(downloadQueue),
                            BitChordIcons.Download,
                            onClick = { overlays.downloadManager = true },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 28.dp, bottom = 28.dp + contentPadding.calculateBottomPadding()),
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

