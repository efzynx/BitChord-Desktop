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
import com.music.bitchord.ui.components.SourceQuality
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


internal enum class LocalCodecFilter { ALL, LOSSLESS, HIRES }

internal data class LocalDrillDownState(
    val id: String,
    val fallbackTitle: String,
    val subtitle: String? = null,
    val artworkUrl: String? = null,
    val placeholder: ImageVector = BitChordIcons.MusicNote,
    val circularArt: Boolean = false,
    val showTrackNumbers: Boolean = false,
    val likedOnly: Boolean = false,
)

@Composable
internal fun DesktopLocalMusicPage(
    songs: List<Song>,
    isPlaying: Boolean = false,
    onTogglePlayPause: () -> Unit = {},
    onSongClick: (Song) -> Unit,
    onPlaySongs: (List<Song>, Int, DesktopQueueSource?) -> Unit = { list, idx, _ -> list.getOrNull(idx)?.let(onSongClick) },
    onShuffleAll: (List<Song>, DesktopQueueSource?) -> Unit = { list, _ -> list.shuffled().firstOrNull()?.let(onSongClick) },
    likedIds: Set<String> = emptySet(),
    onToggleLike: ((Song) -> Unit)? = null,
    onAddToPlaylist: ((Song) -> Unit)? = null,
    localPlaylists: List<DesktopPlaylist> = emptyList(),
    onCreatePlaylist: (() -> Unit)? = null,
    onOpenPlaylist: ((DesktopPlaylist) -> Unit)? = null,
    showPlaylistsAndFolders: Boolean = true,
    contentPadding: PaddingValues,
    title: String = DesktopStrings["local_music", "Local Music"],
    subtitle: String = DesktopStrings["d_audio_files_on_this_computer", "Audio files on this computer"],
    heroIcon: ImageVector = Icons.Rounded.Folder,
    heroColors: List<Color> = HERO_LOCAL_MUSIC_COLORS,
    emptyIcon: ImageVector = BitChordIcons.MusicNote,
    emptyTitle: String = DesktopStrings["d_no_local_music", "No local music"],
    emptyDescription: String = DesktopStrings["d_local_music_empty_hint", "Put audio files in your Music folder and reopen this page."],
    persistenceKey: String = "local",
    onOpenSpectrum: (() -> Unit)? = null,
    menu: (@Composable (Song) -> Unit)? = null,
) {
    val persistence = remember { DesktopPersistence() }
    val tabCount = if (showPlaylistsAndFolders) 5 else 3
    var selectedTab by remember(persistenceKey) {
        mutableStateOf(persistence.int("${persistenceKey}_tab", 0).coerceIn(0, tabCount - 1))
    }
    var searchQuery by remember(persistenceKey) { mutableStateOf("") }
    var view by remember(persistenceKey) {
        mutableStateOf(
            if (persistence.string("${persistenceKey}_view", "LIST") == "GRID") {
                DesktopLibraryView.GRID
            } else {
                DesktopLibraryView.LIST
            },
        )
    }
    var sort by remember(persistenceKey) {
        mutableStateOf(
            runCatching {
                DesktopLibrarySort.valueOf(persistence.string("${persistenceKey}_sort", "TITLE_ASC"))
            }.getOrDefault(DesktopLibrarySort.TITLE_ASC),
        )
    }
    var drillDownState by remember(persistenceKey) { mutableStateOf<LocalDrillDownState?>(null) }
    var codecFilter by remember(persistenceKey) { mutableStateOf(LocalCodecFilter.ALL) }

    val unknownArtist = DesktopStrings["unknown_artist", "Unknown artist"]
    val formatSongCount = remember { { count: Int -> formatDesktopSongCount(count) } }

    val totalSeconds = remember(songs) {
        songs.sumOf { it.durationText.durationMillis() / 1_000L }
    }
    val losslessCount = remember(songs) {
        songs.count {
            val quality = it.sourceQualityBadge()
            quality == SourceQuality.LOSSLESS || quality == SourceQuality.HI_RES_LOSSLESS
        }
    }
    val hasHiRes = remember(songs) {
        songs.any { it.sourceQualityBadge() == SourceQuality.HI_RES_LOSSLESS }
    }
    val summaryChips = remember(totalSeconds, losslessCount) {
        buildList {
            if (totalSeconds > 0L) add(formatCollectionDuration(totalSeconds))
            if (losslessCount > 0) {
                add(DesktopStrings.format("d_local_lossless_count", losslessCount, fallback = "$losslessCount lossless"))
            }
        }
    }
    val quickPicks = remember(songs, likedIds) {
        (songs.filter { it.videoId in likedIds } + songs).distinctBy(Song::videoId).take(4)
    }

    val filteredSongs = remember(songs, sort, searchQuery) {
        songs.sortedForDesktopLibrary(sort).filter { song ->
            searchQuery.isBlank() ||
                song.title.contains(searchQuery, true) ||
                song.artist.contains(searchQuery, true) ||
                song.albumName.orEmpty().contains(searchQuery, true)
        }
    }
    val displayedSongs = remember(filteredSongs, codecFilter) {
        when (codecFilter) {
            LocalCodecFilter.ALL -> filteredSongs
            LocalCodecFilter.LOSSLESS -> filteredSongs.filter {
                val quality = it.sourceQualityBadge()
                quality == SourceQuality.LOSSLESS || quality == SourceQuality.HI_RES_LOSSLESS
            }
            LocalCodecFilter.HIRES -> filteredSongs.filter {
                it.sourceQualityBadge() == SourceQuality.HI_RES_LOSSLESS
            }
        }
    }
    val likedSongs = remember(filteredSongs, likedIds) {
        filteredSongs.filter { it.videoId in likedIds }
    }
    val artists = remember(filteredSongs, unknownArtist) {
        DesktopLocalGroups.artistsOf(filteredSongs, formatSongCount, unknownArtist)
    }
    val albums = remember(filteredSongs) {
        DesktopLocalGroups.albumsOf(filteredSongs, formatSongCount)
    }
    val folders = remember(filteredSongs) {
        DesktopLocalGroups.foldersOf(filteredSongs, formatSongCount)
    }
    val filteredPlaylists = remember(localPlaylists, searchQuery) {
        if (searchQuery.isBlank()) {
            localPlaylists
        } else {
            localPlaylists.filter { it.title.contains(searchQuery, ignoreCase = true) }
        }
    }

    val activeGroup: DesktopLocalGroup? = remember(drillDownState, artists, albums, folders) {
        val state = drillDownState ?: return@remember null
        if (state.likedOnly) return@remember null
        (artists + albums + folders).firstOrNull { it.id == state.id }
    }
    val drillDownSongs: List<Song>? = remember(drillDownState, activeGroup, likedSongs) {
        val state = drillDownState ?: return@remember null
        when {
            state.likedOnly -> likedSongs
            else -> activeGroup?.tracks ?: emptyList()
        }
    }
    val playableTracks = drillDownSongs ?: if (selectedTab == 0) displayedSongs else filteredSongs
    val currentSong = LocalNowPlaying.current
    val localPlaylistIds = remember(localPlaylists) { localPlaylists.mapTo(HashSet(), DesktopPlaylist::id) }
    val globalSource = remember(persistenceKey, title) {
        DesktopQueueSource(title = title, type = PlaybackSourceType.BROWSE, id = "$persistenceKey:all")
    }
    val isGlobalActive = isGlobalLocalMusicMatch(
        currentSong = currentSong,
        librarySongs = songs,
        localPlaylistIds = localPlaylistIds,
        persistenceKey = persistenceKey,
        includePlaylists = showPlaylistsAndFolders,
    )
    val isGlobalPlaying = isPlaying && isGlobalActive

    val tabOptions = if (showPlaylistsAndFolders) {
        listOf(
            DesktopStrings["songs", "Songs"],
            DesktopStrings["artists", "Artists"],
            DesktopStrings["albums", "Albums"],
            DesktopStrings["playlists", "Playlists"],
            DesktopStrings["folders", "Folders"],
        )
    } else {
        listOf(
            DesktopStrings["songs", "Songs"],
            DesktopStrings["artists", "Artists"],
            DesktopStrings["albums", "Albums"],
        )
    }

    DesktopPageScaffold(contentPadding) {
        val density = LocalDensity.current
        val openDrillDown = drillDownState
        val smoothTransitions by DesktopAppearanceSettings.smoothTransitions.collectAsState()
        val reduceAnimation by DesktopAppearanceSettings.reduceAnimation.collectAsState()
        val animateTabs = smoothTransitions && !reduceAnimation
        var tabDirection by remember(persistenceKey) { mutableStateOf(1f) }
        val tabReveal = remember(persistenceKey) { Animatable(1f) }
        val hasMountedTab = remember(persistenceKey) { booleanArrayOf(false) }
        LaunchedEffect(selectedTab, view, animateTabs) {
            if (!hasMountedTab[0] || !animateTabs) {
                hasMountedTab[0] = true
                tabReveal.snapTo(1f)
            } else {
                tabReveal.snapTo(0f)
                tabReveal.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 230, easing = FastOutSlowInEasing),
                )
            }
        }
        val tabItemModifier = if (animateTabs) {
            Modifier.graphicsLayer {
                val t = tabReveal.value
                alpha = t
                translationX = (1f - t) * 26.dp.toPx() * tabDirection
            }
        } else {
            Modifier
        }

        AnimatedContent(
            targetState = openDrillDown,
            contentKey = { it?.id ?: "root" },
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                if (!animateTabs) {
                    EnterTransition.None togetherWith ExitTransition.None using SizeTransform(clip = false)
                } else {
                    val forward = targetState != null
                    val sign = if (forward) 1 else -1
                    (fadeIn(tween(durationMillis = 210, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(tween(durationMillis = 210, easing = FastOutSlowInEasing)) {
                            sign * (it * 0.06f).roundToInt()
                        })
                        .togetherWith(
                            fadeOut(tween(durationMillis = 150, easing = FastOutLinearInEasing)) +
                                slideOutHorizontally(tween(durationMillis = 150, easing = FastOutLinearInEasing)) {
                                    -sign * (it * 0.04f).roundToInt()
                                },
                        )
                        .using(SizeTransform(clip = false))
                }
            },
            label = "local-drilldown-transition",
        ) { activeDrill ->
        if (activeDrill != null) {
            val drillGroup = remember(activeDrill, artists, albums, folders) {
                if (activeDrill.likedOnly) null else (artists + albums + folders).firstOrNull { it.id == activeDrill.id }
            }
            val tracks = remember(activeDrill, drillGroup, likedSongs) {
                if (activeDrill.likedOnly) likedSongs else drillGroup?.tracks ?: emptyList()
            }
            val headerTitle = drillGroup?.title ?: activeDrill.fallbackTitle
            val headerSubtitle = drillGroup?.subtitle ?: formatSongCount(tracks.size)
            val headerArt = drillGroup?.artworkUrl ?: activeDrill.artworkUrl
            val drillDownSourceId = "$persistenceKey:${activeDrill.id}"
            val drillDownSource = DesktopQueueSource(
                title = headerTitle,
                type = PlaybackSourceType.BROWSE,
                id = drillDownSourceId,
            )
            val isCurrentDrillRow = rememberPlayingRowMatcher(tracks)
            val isDrillDownActive = isContextSourceMatch(
                currentSong = currentSong,
                sourceId = drillDownSourceId,
                tracks = tracks,
                isCurrentRow = isCurrentDrillRow,
            )
            val isDrillDownPlaying = isPlaying && isDrillDownActive
            val drillHaze = remember(activeDrill.id) { HazeState() }
            val drillBackdrop = rememberDesktopLayerBackdrop()
            val liquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
            val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
            val drillGlassActive = liquidGlass && DesktopPlatform.supportsLiquidGlass && !reduceDynamicBlur
            var drillHeaderPx by remember(activeDrill.id) { mutableStateOf(0) }
            val drillHeaderDp = with(density) {
                (drillHeaderPx.takeIf { it > 0 } ?: with(density) { 126.dp.roundToPx() }).toDp()
            }
            val emptyDrillTitle = if (activeDrill.likedOnly) {
                DesktopStrings["auto_liked", "Liked songs"]
            } else {
                DesktopStrings["d_no_matching_music", "No matching music"]
            }
            val emptyDrillSubtitle = if (activeDrill.likedOnly) {
                DesktopStrings["d_liked_local_songs_empty", "Like local songs to find them quickly here."]
            } else {
                DesktopStrings["d_try_different_search", "Try a different search."]
            }
            val openContextMenu = LocalDesktopContextMenu.current
            val drillGridState = rememberLazyGridState()
            val drillPadding = pagePadding(
                start = DesktopPageGutter,
                end = DesktopPageGutter,
                top = drillHeaderDp + 16.dp,
                bottom = 32.dp,
            )
            val drillTitles = remember(tracks) { tracks.map(Song::title) }
            val drillDesc = sort == DesktopLibrarySort.TITLE_DESC
            val drillAlphabetical = !activeDrill.showTrackNumbers &&
                (sort == DesktopLibrarySort.TITLE_ASC || sort == DesktopLibrarySort.TITLE_DESC) &&
                DesktopAlphabetIndex.isAlphabeticallyOrdered(drillTitles, descending = drillDesc)

            Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = drillGridState,
                    columns = GridCells.Adaptive(minSize = 164.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(drillHaze)
                        .desktopLayerBackdrop(drillBackdrop, enabled = drillGlassActive)
                        .desktopStickyTopMask(strength = 1f),
                    contentPadding = drillPadding,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    localSongGridItems(
                        songs = tracks,
                        view = view,
                        isCurrentRow = isCurrentDrillRow,
                        isPlaying = isPlaying,
                        likedIds = likedIds,
                        onSongClick = { tapped ->
                            val idx = tracks.indexOf(tapped).coerceAtLeast(0)
                            onPlaySongs(tracks, idx, drillDownSource)
                        },
                        onToggleLike = onToggleLike,
                        onAddToPlaylist = onAddToPlaylist,
                        showTrackNumbers = activeDrill.showTrackNumbers,
                        emptyTitle = emptyDrillTitle,
                        emptySubtitle = emptyDrillSubtitle,
                        openContextMenu = openContextMenu,
                        menu = menu,
                    )
                }
                DesktopVerticalScrollbar(
                    state = drillGridState,
                    contentPadding = drillPadding,
                )
                if (drillAlphabetical) {
                    DesktopGridAlphabetScrubber(
                        state = drillGridState,
                        titles = drillTitles,
                        descending = drillDesc,
                        contentPadding = drillPadding,
                        headerClearance = drillHeaderDp + 20.dp,
                    )
                }
                val drillShape = RoundedCornerShape(20.dp)
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 8.dp),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .shadow(14.dp, drillShape)
                            .desktopStickyBarGlass(drillHaze, 1f, drillBackdrop, drillShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            )
                            .onSizeChanged { drillHeaderPx = it.height },
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            DesktopLocalControlsRow(
                                searchQuery = searchQuery,
                                onSearchChange = { searchQuery = it },
                                sort = sort,
                                onCycleSort = {
                                    sort = sort.next()
                                    persistence.saveString("${persistenceKey}_sort", sort.name)
                                },
                                view = view,
                                onToggleView = {
                                    view = if (view == DesktopLibraryView.LIST) DesktopLibraryView.GRID else DesktopLibraryView.LIST
                                    persistence.saveString("${persistenceKey}_view", view.name)
                                },
                                onOpenSpectrum = onOpenSpectrum,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                DesktopToolbarButton(onClick = { drillDownState = null }) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, DesktopStrings["back", "Back"], tint = DesktopInk)
                                }
                                Spacer(Modifier.width(6.dp))
                                val drillArtShape = if (activeDrill.circularArt) CircleShape else RoundedCornerShape(10.dp)
                                Box(Modifier.size(52.dp)) {
                                    DesktopArtwork(
                                        url = headerArt,
                                        modifier = Modifier.fillMaxSize().clip(drillArtShape),
                                        placeholder = activeDrill.placeholder,
                                    )
                                    DesktopCoverPlayingIndicator(
                                        isCurrent = isDrillDownActive,
                                        isPlaying = isPlaying,
                                        shape = drillArtShape,
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = headerTitle,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = headerSubtitle,
                                        color = DesktopSecondary,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (tracks.isNotEmpty()) {
                                    Spacer(Modifier.width(10.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        DesktopCircleButton(
                                            icon = BitChordIcons.Shuffle,
                                            contentDescription = DesktopStrings["shuffle", "Shuffle"],
                                            onClick = { onShuffleAll(tracks, drillDownSource) },
                                            size = 38.dp,
                                        )
                                        DesktopPlayPill(
                                            label = if (isDrillDownPlaying) DesktopStrings["pause", "Pause"] else DesktopStrings["play", "Play"],
                                            isPlaying = isDrillDownPlaying,
                                            onClick = {
                                                if (isDrillDownActive) {
                                                    onTogglePlayPause()
                                                } else {
                                                    onPlaySongs(tracks, 0, drillDownSource)
                                                }
                                            },
                                            size = 38.dp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val isCurrentRow = rememberPlayingRowMatcher(filteredSongs)
            val openContextMenu = LocalDesktopContextMenu.current
            val scope = rememberCoroutineScope()
            val gridState = rememberLazyGridState()
            var pendingPinScrollOnTabSwitch by remember(persistenceKey) { mutableStateOf(false) }
            val stickyHaze = remember(persistenceKey) { HazeState() }
            val stickyBackdrop = rememberDesktopLayerBackdrop()
            val liquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
            val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
            val stickyGlassActive = liquidGlass && DesktopPlatform.supportsLiquidGlass && !reduceDynamicBlur
            var controlsHeightPx by remember { mutableStateOf(0) }
            val controlsHeightDp = with(density) {
                (controlsHeightPx.takeIf { it > 0 } ?: with(density) { 60.dp.roundToPx() }).toDp()
            }
            val stickyTopPx by remember {
                derivedStateOf {
                    val layout = gridState.layoutInfo
                    val placeholder = layout.visibleItemsInfo.firstOrNull { it.key == "local:controls-placeholder" }
                    when {
                        placeholder != null -> placeholder.offset.y.coerceAtLeast(0)
                        gridState.firstVisibleItemIndex >= 2 -> 0
                        else -> {
                            val hero = layout.visibleItemsInfo.firstOrNull { it.key == "local:hero" }
                            hero?.let { (it.offset.y + it.size.height).coerceAtLeast(0) } ?: 0
                        }
                    }
                }
            }
            val isPinned by remember {
                derivedStateOf {
                    val layout = gridState.layoutInfo
                    val placeholder = layout.visibleItemsInfo.firstOrNull { it.key == "local:controls-placeholder" }
                    when {
                        placeholder != null -> placeholder.offset.y <= 1
                        else -> gridState.firstVisibleItemIndex >= 2
                    }
                }
            }
            LaunchedEffect(selectedTab) {
                if (pendingPinScrollOnTabSwitch) {
                    pendingPinScrollOnTabSwitch = false
                    // Keep local:hero at index 0 and schedule the scroll via requestScrollToItem so
                    // LazyVerticalGrid lays out the new tab cleanly without re-entrant forceRemeasure.
                    gridState.requestScrollToItem(1, 0)
                }
            }
            val glassAlpha by animateFloatAsState(
                targetValue = if (isPinned) 1f else 0f,
                animationSpec = tween(durationMillis = 180),
                label = "local-sticky-glass",
            )
            val heroSubtitle = if (songs.isNotEmpty()) "$subtitle · ${formatSongCount(songs.size)}" else subtitle

            Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 164.dp),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(stickyHaze)
                        .desktopLayerBackdrop(stickyBackdrop, enabled = stickyGlassActive && glassAlpha > 0.01f)
                        .desktopStickyTopMask(strength = glassAlpha),
                    contentPadding = pagePadding(start = DesktopPageGutter, end = DesktopPageGutter, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item(key = "local:hero", span = { GridItemSpan(maxLineSpan) }) {
                        DesktopSectionHeroHeader(
                            heroKey = "hero:$persistenceKey",
                            gradientColors = heroColors,
                            icon = heroIcon,
                            title = title,
                            subtitle = heroSubtitle,
                            showActions = playableTracks.isNotEmpty(),
                            isPlaying = isGlobalPlaying,
                            onShuffle = { onShuffleAll(playableTracks, globalSource) },
                            onPlayPause = {
                                if (isGlobalActive) {
                                    onTogglePlayPause()
                                } else if (playableTracks.isNotEmpty()) {
                                    onPlaySongs(playableTracks, 0, globalSource)
                                }
                            },
                            summaryChips = summaryChips,
                        )
                    }
                    // Reserve exact space of the floating/sticky controls so scrolling up to the
                    // hero tracks 1:1 with zero layout jump and pins seamlessly to the top as Liquid Glass.
                    item(key = "local:controls-placeholder", span = { GridItemSpan(maxLineSpan) }) {
                        Spacer(Modifier.fillMaxWidth().height(controlsHeightDp))
                    }
                    if (songs.isEmpty() && (!showPlaylistsAndFolders || selectedTab != 3)) {
                        item(key = "local:empty", span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp).then(tabItemModifier)) {
                                DesktopEmptyPage(emptyIcon, emptyTitle, emptyDescription)
                            }
                        }
                    } else {
                        when (selectedTab) {
                            0 -> {
                                if (searchQuery.isBlank() && codecFilter == LocalCodecFilter.ALL && quickPicks.size >= 4) {
                                    item(key = "local:quick_picks", span = { GridItemSpan(maxLineSpan) }) {
                                        DesktopLocalQuickPicksStrip(
                                            picks = quickPicks,
                                            isCurrentRow = isCurrentRow,
                                            isPlaying = isPlaying,
                                            onPickClick = { tapped ->
                                                val idx = songs.indexOf(tapped).coerceAtLeast(0)
                                                onPlaySongs(songs, idx, globalSource)
                                            },
                                            onContextClick = openContextMenu,
                                            modifier = tabItemModifier,
                                        )
                                    }
                                }
                                if (losslessCount > 0) {
                                    item(key = "local:codec_filters", span = { GridItemSpan(maxLineSpan) }) {
                                        DesktopLocalCodecFilterRow(
                                            selected = codecFilter,
                                            totalCount = filteredSongs.size,
                                            hasHiRes = hasHiRes,
                                            onSelect = { codecFilter = it },
                                            modifier = tabItemModifier,
                                        )
                                    }
                                }
                                localSongGridItems(
                                    songs = displayedSongs,
                                    view = view,
                                    isCurrentRow = isCurrentRow,
                                    isPlaying = isPlaying,
                                    likedIds = likedIds,
                                    onSongClick = { tapped ->
                                        val idx = displayedSongs.indexOf(tapped).coerceAtLeast(0)
                                        onPlaySongs(displayedSongs, idx, globalSource)
                                    },
                                    onToggleLike = onToggleLike,
                                    onAddToPlaylist = onAddToPlaylist,
                                    showTrackNumbers = false,
                                    emptyTitle = DesktopStrings["d_no_matching_music", "No matching music"],
                                    emptySubtitle = DesktopStrings["d_try_different_search", "Try a different search."],
                                    openContextMenu = openContextMenu,
                                    menu = menu,
                                    itemModifier = tabItemModifier,
                                )
                            }
                            1 -> localGroupGridItems(
                                groups = artists,
                                currentSong = currentSong,
                                isPlaying = isPlaying,
                                persistenceKey = persistenceKey,
                                view = view,
                                circularArt = true,
                                placeholder = Icons.Rounded.Person,
                                showFolderBadge = false,
                                emptyIcon = Icons.Rounded.Person,
                                emptyTitle = DesktopStrings["artists", "Artists"],
                                emptyDescription = DesktopStrings["d_try_different_search", "Try a different search."],
                                onGroupClick = { group ->
                                    drillDownState = LocalDrillDownState(
                                        id = group.id,
                                        fallbackTitle = group.title,
                                        subtitle = group.subtitle,
                                        artworkUrl = group.artworkUrl,
                                        placeholder = Icons.Rounded.Person,
                                        circularArt = true,
                                    )
                                },
                                itemModifier = tabItemModifier,
                            )
                            2 -> localGroupGridItems(
                                groups = albums,
                                currentSong = currentSong,
                                isPlaying = isPlaying,
                                persistenceKey = persistenceKey,
                                view = view,
                                circularArt = false,
                                placeholder = Icons.Rounded.Album,
                                showFolderBadge = false,
                                emptyIcon = Icons.Rounded.Album,
                                emptyTitle = DesktopStrings["albums", "Albums"],
                                emptyDescription = if (searchQuery.isNotBlank()) {
                                    DesktopStrings["d_try_different_search", "Try a different search."]
                                } else {
                                    DesktopStrings[
                                        "no_local_albums",
                                        "Nothing here belongs to an album or playlist yet. Download a complete album or playlist and it will appear here.",
                                    ]
                                },
                                onGroupClick = { group ->
                                    drillDownState = LocalDrillDownState(
                                        id = group.id,
                                        fallbackTitle = group.title,
                                        subtitle = group.subtitle,
                                        artworkUrl = group.artworkUrl,
                                        placeholder = Icons.Rounded.Album,
                                        showTrackNumbers = true,
                                    )
                                },
                                itemModifier = tabItemModifier,
                            )
                            3 -> localPlaylistsGridItems(
                                view = view,
                                currentSong = currentSong,
                                isPlaying = isPlaying,
                                persistenceKey = persistenceKey,
                                likedSongs = likedSongs,
                                playlists = filteredPlaylists,
                                songCountLabel = formatSongCount,
                                onCreatePlaylist = onCreatePlaylist,
                                onOpenLiked = {
                                    drillDownState = LocalDrillDownState(
                                        id = LOCAL_LIKED_GROUP_ID,
                                        fallbackTitle = DesktopStrings["auto_liked", "Liked songs"],
                                        placeholder = Icons.Rounded.Favorite,
                                        likedOnly = true,
                                    )
                                },
                                onOpenPlaylist = onOpenPlaylist,
                                itemModifier = tabItemModifier,
                            )
                            else -> localGroupGridItems(
                                groups = folders,
                                currentSong = currentSong,
                                isPlaying = isPlaying,
                                persistenceKey = persistenceKey,
                                view = view,
                                circularArt = false,
                                placeholder = Icons.Rounded.Folder,
                                showFolderBadge = true,
                                emptyIcon = Icons.Rounded.Folder,
                                emptyTitle = DesktopStrings["folders", "Folders"],
                                emptyDescription = if (searchQuery.isNotBlank()) {
                                    DesktopStrings["d_try_different_search", "Try a different search."]
                                } else {
                                    DesktopStrings["no_local_folders", "No folders with music in them"]
                                },
                                onGroupClick = { group ->
                                    drillDownState = LocalDrillDownState(
                                        id = group.id,
                                        fallbackTitle = group.title,
                                        subtitle = group.subtitle,
                                        artworkUrl = group.artworkUrl,
                                        placeholder = Icons.Rounded.Folder,
                                    )
                                },
                                itemModifier = tabItemModifier,
                            )
                        }
                    }
                }
                val mainScrollPadding = PaddingValues(top = controlsHeightDp, bottom = 32.dp)
                DesktopVerticalScrollbar(
                    state = gridState,
                    contentPadding = mainScrollPadding,
                )
                val scrubberSpec = when (selectedTab) {
                    0 -> if (sort == DesktopLibrarySort.TITLE_ASC || sort == DesktopLibrarySort.TITLE_DESC) {
                        val quickOffset = if (searchQuery.isBlank() && codecFilter == LocalCodecFilter.ALL && quickPicks.size >= 4) 1 else 0
                        val codecOffset = if (losslessCount > 0) 1 else 0
                        Triple(displayedSongs.map(Song::title), 2 + quickOffset + codecOffset, sort == DesktopLibrarySort.TITLE_DESC)
                    } else null
                    1 -> Triple(artists.map(DesktopLocalGroup::title), 2, false)
                    2 -> Triple(albums.map(DesktopLocalGroup::title), 2, false)
                    4 -> if (showPlaylistsAndFolders) Triple(folders.map(DesktopLocalGroup::title), 2, false) else null
                    else -> null
                }
                if (scrubberSpec != null) {
                    DesktopGridAlphabetScrubber(
                        state = gridState,
                        titles = scrubberSpec.first,
                        indexOffset = scrubberSpec.second,
                        descending = scrubberSpec.third,
                        contentPadding = mainScrollPadding,
                        headerClearance = controlsHeightDp + 20.dp,
                    )
                }
                val stickyShape = RoundedCornerShape(20.dp)
                val restingFill = if (DesktopIsDark) Color.White.copy(alpha = 0.06f * (1f - glassAlpha)) else Color.White.copy(alpha = 0.72f * (1f - glassAlpha))
                val restingBorder = if (DesktopIsDark) Color.White.copy(alpha = 0.12f * (1f - glassAlpha)) else DesktopInk.copy(alpha = 0.09f * (1f - glassAlpha))
                val barOuterHorizontal = DesktopPageGutter + (12.dp - DesktopPageGutter) * glassAlpha
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .offset { IntOffset(0, stickyTopPx) }
                        .padding(
                            start = barOuterHorizontal,
                            end = barOuterHorizontal,
                            top = 8.dp * glassAlpha,
                        ),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .then(
                                if (glassAlpha > 0.01f) {
                                    Modifier.shadow(14.dp * glassAlpha, stickyShape)
                                } else {
                                    Modifier
                                },
                            )
                            .clip(stickyShape)
                            .background(restingFill, stickyShape)
                            .border(0.8.dp, restingBorder, stickyShape)
                            .desktopStickyBarGlass(stickyHaze, glassAlpha, stickyBackdrop, stickyShape)
                            .then(
                                if (isPinned) {
                                    Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = {},
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .onSizeChanged { controlsHeightPx = it.height },
                    ) {
                        BoxWithConstraints(
                            Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = 14.dp,
                                    vertical = 8.dp,
                                ),
                        ) {
                            val selectTab: (Int) -> Unit = { index ->
                                val switched = index != selectedTab
                                val wasPinned = shouldKeepLocalHeaderPinnedOnTabSwitch(
                                    isPinned = isPinned,
                                    alreadyLocked = false,
                                )
                                tabDirection = if (index >= selectedTab) 1f else -1f
                                selectedTab = index
                                drillDownState = null
                                persistence.saveInt("${persistenceKey}_tab", index)
                                if (switched && wasPinned) {
                                    pendingPinScrollOnTabSwitch = true
                                }
                            }
                            if (maxWidth >= 820.dp) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier.widthIn(
                                            min = if (showPlaylistsAndFolders) 340.dp else 230.dp,
                                            max = if (showPlaylistsAndFolders) 420.dp else 290.dp,
                                        ),
                                    ) {
                                        PillSegmentedControl(
                                            options = tabOptions,
                                            selectedIndex = selectedTab.coerceIn(tabOptions.indices),
                                            onSelect = selectTab,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    DesktopLocalControlsRow(
                                        searchQuery = searchQuery,
                                        onSearchChange = { searchQuery = it },
                                        sort = sort,
                                        onCycleSort = {
                                            sort = sort.next()
                                            persistence.saveString("${persistenceKey}_sort", sort.name)
                                        },
                                        view = view,
                                        onToggleView = {
                                            view = if (view == DesktopLibraryView.LIST) DesktopLibraryView.GRID else DesktopLibraryView.LIST
                                            persistence.saveString("${persistenceKey}_view", view.name)
                                        },
                                        onOpenSpectrum = onOpenSpectrum,
                                        modifier = Modifier.weight(1f),
                                        maxSearchWidth = 340.dp,
                                    )
                                }
                            } else {
                                Column(Modifier.fillMaxWidth()) {
                                    DesktopLocalControlsRow(
                                        searchQuery = searchQuery,
                                        onSearchChange = { searchQuery = it },
                                        sort = sort,
                                        onCycleSort = {
                                            sort = sort.next()
                                            persistence.saveString("${persistenceKey}_sort", sort.name)
                                        },
                                        view = view,
                                        onToggleView = {
                                            view = if (view == DesktopLibraryView.LIST) DesktopLibraryView.GRID else DesktopLibraryView.LIST
                                            persistence.saveString("${persistenceKey}_view", view.name)
                                        },
                                        onOpenSpectrum = onOpenSpectrum,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        PillSegmentedControl(
                                            options = tabOptions,
                                            selectedIndex = selectedTab.coerceIn(tabOptions.indices),
                                            onSelect = selectTab,
                                            modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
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

@Composable
internal fun DesktopLocalControlsRow(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    sort: DesktopLibrarySort,
    onCycleSort: () -> Unit,
    view: DesktopLibraryView,
    onToggleView: () -> Unit,
    onOpenSpectrum: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    maxSearchWidth: Dp = Dp.Unspecified,
) {
    val liquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
    val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
    val glassSurface = liquidGlass && DesktopPlatform.supportsLiquidGlass && !reduceDynamicBlur
    val sortInteraction = remember { MutableInteractionSource() }
    val sortShape = CircleShape
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (maxSearchWidth != Dp.Unspecified) {
            Spacer(Modifier.weight(1f, fill = true))
        }
        DesktopSearchField(
            query = searchQuery,
            onQueryChange = onSearchChange,
            onSearch = {},
            modifier = if (maxSearchWidth != Dp.Unspecified) {
                Modifier.weight(2f, fill = true).widthIn(min = 140.dp, max = maxSearchWidth)
            } else {
                Modifier.weight(1f)
            },
            placeholder = DesktopStrings["d_search_your_music", "Search your music"],
        )
        Spacer(Modifier.width(10.dp))
        Row(
            modifier = Modifier
                .height(34.dp)
                .desktopGlassPress(sortShape, interactionSource = sortInteraction, pressScale = 0.94f)
                .clip(sortShape)
                .desktopHoverFill(corner = 17.dp)
                .then(
                    if (glassSurface) {
                        Modifier
                            .background(DesktopInk.copy(alpha = if (DesktopIsDark) 0.08f else 0.06f))
                            .border(0.75.dp, DesktopCardEdge, sortShape)
                    } else {
                        Modifier
                    },
                )
                .clickable(interactionSource = sortInteraction, indication = null, onClick = onCycleSort)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, tint = DesktopInk, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(sort.label(), color = DesktopInk, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.width(6.dp))
        DesktopToolbarButton(onClick = onToggleView, size = 34.dp) {
            Icon(
                if (view == DesktopLibraryView.LIST) BitChordIcons.GridView else BitChordIcons.ListView,
                DesktopStrings["d_change_view", "Change view"],
                tint = DesktopInk,
                modifier = Modifier.size(18.dp),
            )
        }
        if (onOpenSpectrum != null) {
            Spacer(Modifier.width(6.dp))
            DesktopToolbarButton(onClick = onOpenSpectrum, size = 34.dp) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    DesktopStrings["d_spectrum_menu_inspect", "Inspect audio spectrum"],
                    tint = DesktopInk,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun DesktopLocalQuickPicksStrip(
    picks: List<Song>,
    isCurrentRow: (Song) -> Boolean,
    isPlaying: Boolean,
    onPickClick: (Song) -> Unit,
    onContextClick: (Song) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = DesktopIsDark
    val cardShape = RoundedCornerShape(12.dp)
    val artShape = RoundedCornerShape(8.dp)
    Column(modifier = modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp)) {
        Text(
            text = DesktopStrings["d_local_quick_picks", "Quick picks"],
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = DesktopSecondary,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = when {
                maxWidth >= 720.dp -> 4
                maxWidth >= 460.dp -> 2
                else -> 1
            }
            val rows = picks.chunked(columns)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowItems.forEach { song ->
                            val current = isCurrentRow(song)
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(cardShape)
                                    .background(
                                        if (current) {
                                            DesktopAccent.copy(alpha = if (isDark) 0.14f else 0.10f)
                                        } else {
                                            DesktopGlass.copy(alpha = if (isDark) 0.42f else 0.72f)
                                        },
                                    )
                                    .border(
                                        0.75.dp,
                                        if (current) DesktopAccent.copy(alpha = 0.40f) else DesktopCardEdge,
                                        cardShape,
                                    )
                                    .desktopHoverFill(corner = 12.dp)
                                    .contextClick { onContextClick(song) }
                                    .clickable { onPickClick(song) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(44.dp)) {
                                    DesktopArtwork(
                                        url = song.thumbnailUrl,
                                        modifier = Modifier.fillMaxSize().clip(artShape),
                                        px = ROW_ART_PX,
                                        placeholder = BitChordIcons.MusicNote,
                                    )
                                    DesktopCoverPlayingIndicator(
                                        isCurrent = current,
                                        isPlaying = isPlaying,
                                        shape = artShape,
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (current) DesktopAccent else DesktopInk,
                                    )
                                    Text(
                                        text = song.artist.ifBlank { DesktopStrings["unknown_artist", "Unknown artist"] },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DesktopSecondary,
                                    )
                                }
                            }
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopLocalCodecFilterRow(
    selected: LocalCodecFilter,
    totalCount: Int,
    hasHiRes: Boolean,
    onSelect: (LocalCodecFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chips = buildList {
        add(LocalCodecFilter.ALL to DesktopStrings.format("d_local_all_formats", totalCount, fallback = "All formats ($totalCount)"))
        add(LocalCodecFilter.LOSSLESS to DesktopStrings["quality_lossless", "Lossless"])
        if (hasHiRes) {
            add(LocalCodecFilter.HIRES to DesktopStrings["hi_res_lossless", "Hi-Res Lossless"])
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        chips.forEach { (filter, label) ->
            val active = selected == filter
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (active) {
                            DesktopInk.copy(alpha = if (DesktopIsDark) 0.16f else 0.10f)
                        } else {
                            Color.Transparent
                        },
                    )
                    .border(
                        0.75.dp,
                        if (active) DesktopInk.copy(alpha = 0.28f) else DesktopCardEdge,
                        CircleShape,
                    )
                    .desktopHoverFill(corner = 16.dp)
                    .clickable { onSelect(filter) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) DesktopInk else DesktopSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

internal fun DesktopLibrarySort.next(): DesktopLibrarySort = when (this) {
    DesktopLibrarySort.TITLE_ASC -> DesktopLibrarySort.TITLE_DESC
    DesktopLibrarySort.TITLE_DESC -> DesktopLibrarySort.DATE_ADDED
    DesktopLibrarySort.DATE_ADDED -> DesktopLibrarySort.DATE_MODIFIED
    DesktopLibrarySort.DATE_MODIFIED -> DesktopLibrarySort.TITLE_ASC
}

internal fun DesktopLibrarySort.label(): String = when (this) {
    DesktopLibrarySort.TITLE_ASC -> "A–Z"
    DesktopLibrarySort.TITLE_DESC -> "Z–A"
    DesktopLibrarySort.DATE_ADDED -> DesktopStrings["d_sort_added", "Added"]
    DesktopLibrarySort.DATE_MODIFIED -> DesktopStrings["d_sort_modified", "Modified"]
}

@Composable
internal fun BoxScope.DesktopCoverPlayingIndicator(
    isCurrent: Boolean,
    isPlaying: Boolean,
    shape: Shape = RoundedCornerShape(12.dp),
) {
    if (!isCurrent) return
    Box(
        modifier = Modifier
            .matchParentSize()
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.28f)),
        contentAlignment = Alignment.Center,
    ) {
        if (isPlaying) {
            SearchPlayingBars()
        } else {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.52f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = DesktopStrings["now_playing", "Now playing"],
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

internal fun LazyGridScope.localSongGridItems(
    songs: List<Song>,
    view: DesktopLibraryView,
    isCurrentRow: (Song) -> Boolean,
    isPlaying: Boolean,
    likedIds: Set<String>,
    onSongClick: (Song) -> Unit,
    onToggleLike: ((Song) -> Unit)?,
    onAddToPlaylist: ((Song) -> Unit)?,
    showTrackNumbers: Boolean,
    emptyTitle: String,
    emptySubtitle: String,
    openContextMenu: (Song) -> Unit,
    menu: (@Composable (Song) -> Unit)?,
    itemModifier: Modifier = Modifier,
) {
    if (songs.isEmpty()) {
        item(key = "songs:empty", span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp).then(itemModifier)) {
                DesktopEmptyPage(BitChordIcons.Search, emptyTitle, emptySubtitle)
            }
        }
        return
    }
    if (view == DesktopLibraryView.GRID) {
        val cardShape = RoundedCornerShape(12.dp)
        gridItems(songs, key = Song::videoId) { song ->
            val current = isCurrentRow(song)
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(itemModifier)
                    .padding(bottom = 12.dp)
                    .clip(cardShape)
                    .contextClick { openContextMenu(song) }
                    .clickable { onSongClick(song) },
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                    DesktopArtwork(
                        url = song.thumbnailUrl,
                        modifier = Modifier.fillMaxSize().clip(cardShape),
                        px = CARD_ART_PX,
                        placeholder = BitChordIcons.MusicNote,
                    )
                    DesktopCoverPlayingIndicator(
                        isCurrent = current,
                        isPlaying = isPlaying,
                        shape = cardShape,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = song.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium,
                    color = if (current) DesktopAccent else DesktopInk,
                )
                Text(
                    text = listOfNotNull(song.artist.takeIf(String::isNotBlank), song.durationText).joinToString(" · "),
                    color = DesktopSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else {
        items(
            count = songs.size,
            key = { songs[it].videoId },
            span = { GridItemSpan(maxLineSpan) },
        ) { index ->
            val song = songs[index]
            Box(itemModifier) {
                DesktopSongRow(
                    song = song,
                    isCurrent = isCurrentRow(song),
                    liked = song.videoId in likedIds,
                    onClick = onSongClick,
                    onToggleLike = onToggleLike,
                    onAddToPlaylist = onAddToPlaylist,
                    downloaded = song.localPath != null,
                    number = song.trackNumber.takeIf { showTrackNumbers },
                    menu = menu,
                )
            }
        }
    }
}

internal fun LazyGridScope.localGroupGridItems(
    groups: List<DesktopLocalGroup>,
    currentSong: Song?,
    isPlaying: Boolean,
    persistenceKey: String,
    view: DesktopLibraryView,
    circularArt: Boolean,
    placeholder: ImageVector,
    showFolderBadge: Boolean,
    emptyIcon: ImageVector,
    emptyTitle: String,
    emptyDescription: String,
    onGroupClick: (DesktopLocalGroup) -> Unit,
    itemModifier: Modifier = Modifier,
) {
    if (groups.isEmpty()) {
        item(key = "groups:empty", span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp).then(itemModifier)) {
                DesktopEmptyPage(emptyIcon, emptyTitle, emptyDescription)
            }
        }
        return
    }
    if (view == DesktopLibraryView.GRID) {
        val artShape = if (circularArt) CircleShape else RoundedCornerShape(12.dp)
        gridItems(groups, key = DesktopLocalGroup::id) { group ->
            val isActive = isGroupActiveInLocalTab(currentSong, group, persistenceKey)
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(itemModifier)
                    .padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onGroupClick(group) },
                horizontalAlignment = if (circularArt) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                    DesktopArtwork(
                        url = group.artworkUrl,
                        modifier = Modifier.fillMaxSize().clip(artShape),
                        px = CARD_ART_PX,
                        placeholder = placeholder,
                    )
                    DesktopCoverPlayingIndicator(
                        isCurrent = isActive,
                        isPlaying = isPlaying,
                        shape = artShape,
                    )
                    if (showFolderBadge && group.artworkUrl != null) {
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black.copy(alpha = 0.65f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = group.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium,
                    color = if (isActive) DesktopAccent else DesktopInk,
                    textAlign = if (circularArt) TextAlign.Center else TextAlign.Start,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = group.subtitle,
                    color = DesktopSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (circularArt) TextAlign.Center else TextAlign.Start,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    } else {
        val artShape = if (circularArt) CircleShape else RoundedCornerShape(10.dp)
        items(
            count = groups.size,
            key = { groups[it].id },
            span = { GridItemSpan(maxLineSpan) },
        ) { index ->
            val group = groups[index]
            val isActive = isGroupActiveInLocalTab(currentSong, group, persistenceKey)
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(itemModifier)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DesktopGlass.copy(alpha = 0.38f))
                    .desktopHoverFill(corner = 10.dp)
                    .clickable { onGroupClick(group) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(54.dp)) {
                    DesktopArtwork(
                        url = group.artworkUrl,
                        modifier = Modifier.fillMaxSize().clip(artShape),
                        px = ROW_ART_PX,
                        placeholder = placeholder,
                    )
                    DesktopCoverPlayingIndicator(
                        isCurrent = isActive,
                        isPlaying = isPlaying,
                        shape = artShape,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = group.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Medium,
                        color = if (isActive) DesktopAccent else DesktopInk,
                    )
                    Text(
                        group.subtitle,
                        color = DesktopSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(BitChordIcons.Play, DesktopStrings["open", "Open"], tint = DesktopSecondary)
            }
        }
    }
}

internal fun LazyGridScope.localPlaylistsGridItems(
    view: DesktopLibraryView,
    currentSong: Song?,
    isPlaying: Boolean,
    persistenceKey: String,
    likedSongs: List<Song>,
    playlists: List<DesktopPlaylist>,
    songCountLabel: (Int) -> String,
    onCreatePlaylist: (() -> Unit)?,
    onOpenLiked: () -> Unit,
    onOpenPlaylist: ((DesktopPlaylist) -> Unit)?,
    itemModifier: Modifier = Modifier,
) {
    val likedSourceId = "$persistenceKey:$LOCAL_LIKED_GROUP_ID"
    val isLikedActive = isContextSourceMatch(
        currentSong = currentSong,
        sourceId = likedSourceId,
        tracks = likedSongs,
    )
    if (view == DesktopLibraryView.GRID) {
        if (onCreatePlaylist != null) {
            item(key = "local:new_playlist") {
                val newPlaylistLabel = DesktopStrings["new_playlist", "New playlist"]
                Column(
                    Modifier
                        .fillMaxWidth()
                        .then(itemModifier)
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onCreatePlaylist),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(DesktopGlass.copy(alpha = 0.7f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            BitChordIcons.Plus,
                            contentDescription = newPlaylistLabel,
                            tint = DesktopAccent,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(newPlaylistLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text(
                        DesktopStrings["d_playlists_on_this_computer", "Playlists on this computer"],
                        color = DesktopSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        item(key = LOCAL_LIKED_GROUP_ID) {
            val likedLabel = DesktopStrings["auto_liked", "Liked songs"]
            val cardShape = RoundedCornerShape(12.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(itemModifier)
                    .padding(bottom = 12.dp)
                    .clip(cardShape)
                    .clickable(onClick = onOpenLiked),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(cardShape)
                        .background(Color(0xFF6B2D52)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Favorite,
                        contentDescription = likedLabel,
                        tint = Color.White,
                        modifier = Modifier.size(42.dp),
                    )
                    DesktopCoverPlayingIndicator(
                        isCurrent = isLikedActive,
                        isPlaying = isPlaying,
                        shape = cardShape,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = likedLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium,
                    color = if (isLikedActive) DesktopAccent else DesktopInk,
                )
                Text(
                    songCountLabel(likedSongs.size),
                    color = DesktopSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        gridItems(playlists, key = DesktopPlaylist::id) { playlist ->
            val art = playlist.songs.firstNotNullOfOrNull { it.thumbnailUrl }
            val isPlaylistActive = isContextSourceMatch(
                currentSong = currentSong,
                sourceId = playlist.id,
                tracks = playlist.songs,
            )
            val cardShape = RoundedCornerShape(12.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(itemModifier)
                    .padding(bottom = 12.dp)
                    .clip(cardShape)
                    .clickable { onOpenPlaylist?.invoke(playlist) },
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                    DesktopArtwork(
                        url = art,
                        modifier = Modifier.fillMaxSize().clip(cardShape),
                        px = CARD_ART_PX,
                        placeholder = BitChordIcons.Queue,
                    )
                    DesktopCoverPlayingIndicator(
                        isCurrent = isPlaylistActive,
                        isPlaying = isPlaying,
                        shape = cardShape,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = playlist.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium,
                    color = if (isPlaylistActive) DesktopAccent else DesktopInk,
                )
                Text(
                    songCountLabel(playlist.songs.size),
                    color = DesktopSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else {
        if (onCreatePlaylist != null) {
            item(key = "local:new_playlist", span = { GridItemSpan(maxLineSpan) }) {
                val newPlaylistLabel = DesktopStrings["new_playlist", "New playlist"]
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(itemModifier)
                        .clip(RoundedCornerShape(10.dp))
                        .background(DesktopGlass.copy(alpha = 0.55f))
                        .desktopHoverFill(corner = 10.dp)
                        .clickable(onClick = onCreatePlaylist)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(DesktopAccent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(BitChordIcons.Plus, contentDescription = newPlaylistLabel, tint = DesktopAccent)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(newPlaylistLabel, fontWeight = FontWeight.Medium, color = DesktopAccent)
                        Text(
                            DesktopStrings["d_playlists_on_this_computer", "Playlists on this computer"],
                            color = DesktopSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        item(key = LOCAL_LIKED_GROUP_ID, span = { GridItemSpan(maxLineSpan) }) {
            val likedLabel = DesktopStrings["auto_liked", "Liked songs"]
            val thumbShape = RoundedCornerShape(10.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(itemModifier)
                    .clip(thumbShape)
                    .background(DesktopGlass.copy(alpha = 0.38f))
                    .desktopHoverFill(corner = 10.dp)
                    .clickable(onClick = onOpenLiked)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(54.dp)
                        .clip(thumbShape)
                        .background(Color(0xFF6B2D52)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Favorite, contentDescription = likedLabel, tint = Color.White)
                    DesktopCoverPlayingIndicator(
                        isCurrent = isLikedActive,
                        isPlaying = isPlaying,
                        shape = thumbShape,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = likedLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Medium,
                        color = if (isLikedActive) DesktopAccent else DesktopInk,
                    )
                    Text(songCountLabel(likedSongs.size), color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
                }
                Icon(BitChordIcons.Play, DesktopStrings["open", "Open"], tint = DesktopSecondary)
            }
        }
        items(
            count = playlists.size,
            key = { playlists[it].id },
            span = { GridItemSpan(maxLineSpan) },
        ) { index ->
            val playlist = playlists[index]
            val art = playlist.songs.firstNotNullOfOrNull { it.thumbnailUrl }
            val isPlaylistActive = isContextSourceMatch(
                currentSong = currentSong,
                sourceId = playlist.id,
                tracks = playlist.songs,
            )
            val thumbShape = RoundedCornerShape(10.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(itemModifier)
                    .clip(thumbShape)
                    .background(DesktopGlass.copy(alpha = 0.38f))
                    .desktopHoverFill(corner = 10.dp)
                    .clickable { onOpenPlaylist?.invoke(playlist) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(54.dp)) {
                    DesktopArtwork(
                        url = art,
                        modifier = Modifier.fillMaxSize().clip(thumbShape),
                        px = ROW_ART_PX,
                        placeholder = BitChordIcons.Queue,
                    )
                    DesktopCoverPlayingIndicator(
                        isCurrent = isPlaylistActive,
                        isPlaying = isPlaying,
                        shape = thumbShape,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = playlist.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Medium,
                        color = if (isPlaylistActive) DesktopAccent else DesktopInk,
                    )
                    Text(songCountLabel(playlist.songs.size), color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
                }
                Icon(BitChordIcons.Play, DesktopStrings["open", "Open"], tint = DesktopSecondary)
            }
        }
    }
}

/** Everything this build is assembled from, and the terms each part came under. A page of Settings. */
