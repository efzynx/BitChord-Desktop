package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.components.PillSegmentedControl
import com.music.bitchord.ui.icons.BitChordIcons
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopSubsonicLibraryPage(
    target: DesktopSubsonicLibraryTarget,
    state: UiState<OpenSubsonicServerLibrary>,
    selectedFolderId: String?,
    onSelectFolder: (String?) -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onBrowseClick: (BrowseItem) -> Unit,
    onPlaySongs: (List<Song>, Int, DesktopQueueSource) -> Unit,
    onShuffleAll: (List<Song>, DesktopQueueSource) -> Unit,
    onSongsAppended: (List<Song>, Boolean) -> Unit,
    likedIds: Set<String>,
    onToggleLike: (Song) -> Unit,
    onDownload: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    downloadedIds: Set<String>,
    downloadInProgress: Set<String>,
    menu: (@Composable (Song) -> Unit),
    contentPadding: PaddingValues,
) {
    DesktopPageScaffold(contentPadding) {
        when (state) {
            UiState.Loading -> DesktopLoadingPage(
                DesktopStrings.format(
                    "d_subsonic_loading",
                    target.title,
                    fallback = "Loading %1\$s…",
                ),
            )
            is UiState.Error -> DesktopErrorPage(state.message, onRetry)
            is UiState.Success -> {
                val lib = state.data
                var selectedTab by remember(target.sourceId) { mutableIntStateOf(0) }
                var searchQuery by remember(target.sourceId) { mutableStateOf("") }
                var loadingMoreSongs by remember(target.sourceId) { mutableStateOf(false) }
                val scope = rememberCoroutineScope()

                val tabOptions = listOf(
                    DesktopStrings["albums", "Albums"],
                    DesktopStrings["artists", "Artists"],
                    DesktopStrings["playlists", "Playlists"],
                    DesktopStrings["songs", "Songs"],
                    DesktopStrings["d_subsonic_favorites", "Favorites"],
                )

                val q = searchQuery.trim()
                val filteredAlbums = remember(lib.albums, q) {
                    if (q.isEmpty()) lib.albums
                    else lib.albums.filter {
                        it.title.contains(q, true) || it.subtitle.contains(q, true)
                    }
                }
                val filteredArtists = remember(lib.artists, q) {
                    if (q.isEmpty()) lib.artists
                    else lib.artists.filter { it.title.contains(q, true) }
                }
                val filteredPlaylists = remember(lib.playlists, q) {
                    if (q.isEmpty()) lib.playlists
                    else lib.playlists.filter {
                        it.title.contains(q, true) || it.subtitle.contains(q, true)
                    }
                }
                val filteredSongs = remember(lib.songs, q) {
                    if (q.isEmpty()) lib.songs
                    else lib.songs.filter {
                        it.title.contains(q, true) ||
                            it.artist.contains(q, true) ||
                            it.albumName.orEmpty().contains(q, true)
                    }
                }
                val filteredStarredArtists = remember(lib.starredArtists, q) {
                    if (q.isEmpty()) lib.starredArtists
                    else lib.starredArtists.filter { it.title.contains(q, true) }
                }
                val filteredStarredAlbums = remember(lib.starredAlbums, q) {
                    if (q.isEmpty()) lib.starredAlbums
                    else lib.starredAlbums.filter {
                        it.title.contains(q, true) || it.subtitle.contains(q, true)
                    }
                }
                val filteredStarredSongs = remember(lib.starredSongs, q) {
                    if (q.isEmpty()) lib.starredSongs
                    else lib.starredSongs.filter {
                        it.title.contains(q, true) ||
                            it.artist.contains(q, true) ||
                            it.albumName.orEmpty().contains(q, true)
                    }
                }

                val queueSource = remember(target.sourceId, target.title) {
                    DesktopQueueSource(
                        title = target.title,
                        type = PlaybackSourceType.BROWSE,
                        id = "subsonic_library:${target.sourceId}",
                    )
                }

                val countSummary = buildList {
                    if (lib.albums.isNotEmpty()) add("${lib.albums.size} albums")
                    if (lib.artists.isNotEmpty()) add("${lib.artists.size} artists")
                    if (lib.playlists.isNotEmpty()) add("${lib.playlists.size} playlists")
                    if (lib.songs.isNotEmpty()) add("${lib.songs.size}${if (lib.hasMoreSongs) "+" else ""} songs")
                }.joinToString(" · ")

                Column(Modifier.fillMaxSize()) {
                    // Header + actions
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = DesktopPageGutter, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(DesktopAccent.copy(alpha = 0.16f))
                                        .border(1.dp, DesktopCardEdge, RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Rounded.Dns,
                                        contentDescription = null,
                                        tint = DesktopAccent,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = target.title,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            lib.serverLabel.takeIf { it.isNotBlank() },
                                            countSummary.takeIf { it.isNotBlank() },
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DesktopInk.copy(alpha = 0.72f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (filteredSongs.isNotEmpty()) {
                                    DesktopPlayPill(
                                        label = DesktopStrings["play", "Play"],
                                        isPlaying = false,
                                        onClick = { onPlaySongs(filteredSongs, 0, queueSource) },
                                    )
                                    DesktopCircleButton(
                                        BitChordIcons.Shuffle,
                                        DesktopStrings["shuffle", "Shuffle"],
                                        onClick = { onShuffleAll(filteredSongs, queueSource) },
                                    )
                                }
                                DesktopCircleButton(
                                    Icons.Rounded.Refresh,
                                    DesktopStrings["retry", "Refresh"],
                                    onClick = onRefresh,
                                )
                            }
                        }

                        if (lib.musicFolders.size > 1) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SubsonicFolderChip(
                                    label = DesktopStrings["d_subsonic_all_folders", "All folders"],
                                    selected = selectedFolderId == null,
                                    onClick = { onSelectFolder(null) },
                                )
                                lib.musicFolders.forEach { folder ->
                                    SubsonicFolderChip(
                                        label = folder.name,
                                        selected = selectedFolderId == folder.id,
                                        onClick = { onSelectFolder(folder.id) },
                                    )
                                }
                            }
                        }

                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(Modifier.weight(1f).widthIn(max = 520.dp)) {
                                PillSegmentedControl(
                                    options = tabOptions,
                                    selectedIndex = selectedTab.coerceIn(tabOptions.indices),
                                    onSelect = { selectedTab = it },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Box(Modifier.widthIn(min = 180.dp, max = 300.dp)) {
                                DesktopGlassTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = DesktopStrings["d_subsonic_filter_placeholder", "Filter library…"],
                                )
                            }
                        }
                    }

                    // Tab body
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when (selectedTab) {
                            0 -> SubsonicBrowseGrid(
                                items = filteredAlbums,
                                emptyIcon = Icons.Rounded.Album,
                                emptyTitle = DesktopStrings["d_subsonic_empty_library", "Nothing found on this server"],
                                onClick = onBrowseClick,
                            )
                            1 -> SubsonicBrowseGrid(
                                items = filteredArtists,
                                emptyIcon = Icons.Rounded.Person,
                                emptyTitle = DesktopStrings["d_subsonic_empty_library", "Nothing found on this server"],
                                onClick = onBrowseClick,
                                circularArtwork = true,
                            )
                            2 -> SubsonicBrowseGrid(
                                items = filteredPlaylists,
                                emptyIcon = BitChordIcons.MusicNote,
                                emptyTitle = DesktopStrings["d_subsonic_empty_library", "Nothing found on this server"],
                                onClick = onBrowseClick,
                            )
                            3 -> SubsonicSongList(
                                songs = filteredSongs,
                                hasMore = lib.hasMoreSongs && q.isEmpty(),
                                loadingMore = loadingMoreSongs,
                                onLoadMore = {
                                    if (!loadingMoreSongs) {
                                        loadingMoreSongs = true
                                        scope.launch {
                                            val more = DesktopOpenSubsonic.fetchLibrarySongsPage(
                                                config = lib.config,
                                                offset = lib.songs.size,
                                                limit = 500,
                                                musicFolderId = selectedFolderId,
                                            )
                                            loadingMoreSongs = false
                                            onSongsAppended(more, more.size >= 500)
                                        }
                                    }
                                },
                                queueSource = queueSource,
                                likedIds = likedIds,
                                downloadedIds = downloadedIds,
                                downloadInProgress = downloadInProgress,
                                onPlaySongs = onPlaySongs,
                                onToggleLike = onToggleLike,
                                onDownload = onDownload,
                                onAddToPlaylist = onAddToPlaylist,
                                menu = menu,
                            )
                            else -> SubsonicFavoritesView(
                                artists = filteredStarredArtists,
                                albums = filteredStarredAlbums,
                                songs = filteredStarredSongs,
                                queueSource = queueSource,
                                likedIds = likedIds,
                                downloadedIds = downloadedIds,
                                downloadInProgress = downloadInProgress,
                                onBrowseClick = onBrowseClick,
                                onPlaySongs = onPlaySongs,
                                onToggleLike = onToggleLike,
                                onDownload = onDownload,
                                onAddToPlaylist = onAddToPlaylist,
                                menu = menu,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubsonicFolderChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            )
        },
        colors = desktopChipColors(),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = DesktopCardEdge,
            selectedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
            borderWidth = 1.dp,
        ),
    )
}

@Composable
private fun SubsonicBrowseGrid(
    items: List<BrowseItem>,
    emptyIcon: androidx.compose.ui.graphics.vector.ImageVector,
    emptyTitle: String,
    onClick: (BrowseItem) -> Unit,
    circularArtwork: Boolean = false,
) {
    if (items.isEmpty()) {
        DesktopEmptyPage(emptyIcon, emptyTitle, "")
        return
    }
    val gridState = rememberLazyGridState()
    val titles = remember(items) { items.map(BrowseItem::title) }
    val gridPadding = pagePadding(start = DesktopPageGutter, end = DesktopPageGutter, top = 6.dp, bottom = 32.dp)
    val alphabetical = remember(titles) { DesktopAlphabetIndex.isAlphabeticallyOrdered(titles) }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 164.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = gridPadding,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            items(items, key = { it.browseId }) { item ->
                val shape = if (circularArtwork) CircleShape else RoundedCornerShape(10.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .desktopHoverLift(RoundedCornerShape(10.dp))
                        .clickable { onClick(item) },
                    horizontalAlignment = if (circularArtwork) Alignment.CenterHorizontally else Alignment.Start,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .size(164.dp)
                            .clip(shape)
                            .background(DesktopGlass)
                            .border(1.dp, DesktopCardEdge, shape),
                    ) {
                        DesktopArtwork(item.thumbnailUrl, Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        item.title,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            item.subtitle,
                            color = DesktopSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        DesktopVerticalScrollbar(state = gridState, contentPadding = gridPadding)
        if (alphabetical) {
            DesktopGridAlphabetScrubber(
                state = gridState,
                titles = titles,
                contentPadding = gridPadding,
            )
        }
    }
}

@Composable
private fun SubsonicSongList(
    songs: List<Song>,
    hasMore: Boolean,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    queueSource: DesktopQueueSource,
    likedIds: Set<String>,
    downloadedIds: Set<String>,
    downloadInProgress: Set<String>,
    onPlaySongs: (List<Song>, Int, DesktopQueueSource) -> Unit,
    onToggleLike: (Song) -> Unit,
    onDownload: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    menu: (@Composable (Song) -> Unit),
) {
    if (songs.isEmpty()) {
        DesktopEmptyPage(
            BitChordIcons.MusicNote,
            DesktopStrings["d_subsonic_empty_library", "Nothing found on this server"],
            "",
        )
        return
    }
    val listState = rememberLazyListState()
    val listPadding = pagePadding(start = DesktopPageGutter, end = DesktopPageGutter, top = 6.dp, bottom = 32.dp)
    val songTitles = remember(songs) { songs.map(Song::title) }
    val alphabetical = remember(songTitles) { DesktopAlphabetIndex.isAlphabeticallyOrdered(songTitles) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = listPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(songs, key = { idx, s -> "${s.videoId}#$idx" }) { index, song ->
                DesktopSongRow(
                    song = song,
                    liked = song.videoId in likedIds,
                    onClick = { onPlaySongs(songs, index, queueSource) },
                    onToggleLike = onToggleLike,
                    onDownload = onDownload,
                    onAddToPlaylist = onAddToPlaylist,
                    downloaded = song.videoId in downloadedIds,
                    downloadInProgress = song.videoId in downloadInProgress,
                    number = index + 1,
                    menu = menu,
                )
            }
            if (hasMore) {
                item(key = "load-more-subsonic-songs") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                        DesktopGlassPillButton(
                            text = if (loadingMore) DesktopStrings["d_checking", "Checking…"] else DesktopStrings["d_subsonic_show_more", "Show more"],
                            enabled = !loadingMore,
                            onClick = onLoadMore,
                        )
                    }
                }
            }
        }
        DesktopVerticalScrollbar(state = listState, contentPadding = listPadding)
        if (alphabetical) {
            DesktopListAlphabetScrubber(
                state = listState,
                titles = songTitles,
                contentPadding = listPadding,
            )
        }
    }
}

@Composable
private fun SubsonicFavoritesView(
    artists: List<BrowseItem>,
    albums: List<BrowseItem>,
    songs: List<Song>,
    queueSource: DesktopQueueSource,
    likedIds: Set<String>,
    downloadedIds: Set<String>,
    downloadInProgress: Set<String>,
    onBrowseClick: (BrowseItem) -> Unit,
    onPlaySongs: (List<Song>, Int, DesktopQueueSource) -> Unit,
    onToggleLike: (Song) -> Unit,
    onDownload: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    menu: (@Composable (Song) -> Unit),
) {
    if (artists.isEmpty() && albums.isEmpty() && songs.isEmpty()) {
        DesktopEmptyPage(
            Icons.Rounded.Favorite,
            DesktopStrings["d_subsonic_empty_library", "Nothing found on this server"],
            "",
        )
        return
    }
    val byBrowseId = remember(artists, albums) {
        (artists + albums).associateBy { it.browseId }
    }
    val favListState = rememberLazyListState()
    val favPadding = pagePadding(top = 6.dp, bottom = 32.dp)
    DesktopScrollableListBox(
        state = favListState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = favPadding,
    ) {
    LazyColumn(
        state = favListState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = favPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (artists.isNotEmpty()) {
            item(key = "fav-artists") {
                DesktopShelf(
                    HomeShelf(
                        title = DesktopStrings["artists", "Artists"],
                        items = artists.map {
                            ShelfItem(it.title, it.subtitle, it.thumbnailUrl, videoId = null, browseId = it.browseId)
                        },
                        layout = ShelfLayout.CARDS,
                    ),
                    onItemClick = { item, _ -> item.browseId?.let { byBrowseId[it] }?.let(onBrowseClick) },
                )
            }
        }
        if (albums.isNotEmpty()) {
            item(key = "fav-albums") {
                DesktopShelf(
                    HomeShelf(
                        title = DesktopStrings["albums", "Albums"],
                        items = albums.map {
                            ShelfItem(it.title, it.subtitle, it.thumbnailUrl, videoId = null, browseId = it.browseId)
                        },
                        layout = ShelfLayout.CARDS,
                    ),
                    onItemClick = { item, _ -> item.browseId?.let { byBrowseId[it] }?.let(onBrowseClick) },
                )
            }
        }
        if (songs.isNotEmpty()) {
            item(key = "fav-songs-header") {
                SectionTitle(DesktopStrings["songs", "Songs"])
            }
            itemsIndexed(songs, key = { idx, s -> "fav:${s.videoId}#$idx" }) { index, song ->
                Box(Modifier.padding(horizontal = DesktopPageGutter)) {
                    DesktopSongRow(
                        song = song,
                        liked = song.videoId in likedIds,
                        onClick = { onPlaySongs(songs, index, queueSource) },
                        onToggleLike = onToggleLike,
                        onDownload = onDownload,
                        onAddToPlaylist = onAddToPlaylist,
                        downloaded = song.videoId in downloadedIds,
                        downloadInProgress = song.videoId in downloadInProgress,
                        number = index + 1,
                        menu = menu,
                    )
                }
            }
        }
    }
    }
}
