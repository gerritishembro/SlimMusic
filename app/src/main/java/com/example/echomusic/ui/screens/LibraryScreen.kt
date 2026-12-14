package com.example.echomusic.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.echomusic.domain.model.Playlist
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.ui.components.ArtworkImage
import com.example.echomusic.ui.components.FlatSolidButton
import com.example.echomusic.ui.components.HairlineDivider
import com.example.echomusic.ui.components.SongListItem
import com.example.echomusic.ui.components.TransparentIconButton
import com.example.echomusic.ui.components.rememberAppHaptics
import com.example.echomusic.ui.components.slimCornerAccents
import com.example.echomusic.ui.components.tactileClickable
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.viewmodel.LibraryViewModel

private enum class LibraryViewMode(val label: String) {
    PLAYLISTS("Playlists"),
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists")
}

private enum class LibraryFilter(val label: String) {
    IN_APP("In App Library"),
    DOWNLOADED("Downloaded"),
    LOCAL("Local"),
    FAVORITES("Favorites")
}

private enum class LibrarySort(val label: String) {
    CUSTOM("Custom Order"),
    RECENT("Recent"),
    TITLE("Title"),
    ARTIST("Artist"),
    MOST_PLAYED("Most Played")
}

private data class LibraryGroup(
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
    val songs: List<Song>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    currentSongId: String?,
    bottomPadding: Dp,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlaySingleSong: (Song) -> Unit = { song -> onPlaySong(song, listOf(song)) },
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onToggleLike: (Song) -> Unit,
    onToggleDownload: (Song) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val haptics = rememberAppHaptics()
    val snackbarHostState = remember { SnackbarHostState() }
    val accent = MaterialTheme.colorScheme.primary

    var viewMode by remember { mutableStateOf(LibraryViewMode.PLAYLISTS) }
    var activeFilter by remember { mutableStateOf(LibraryFilter.IN_APP) }
    var activeSort by remember { mutableStateOf(LibrarySort.CUSTOM) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf<LibraryGroup?>(null) }

    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val allLibrarySongs by viewModel.allLibrarySongs.collectAsStateWithLifecycle()
    val localSongs by viewModel.localSongs.collectAsStateWithLifecycle()
    val hasAudioPermission by viewModel.hasAudioPermission.collectAsStateWithLifecycle()
    val isScanningLocal by viewModel.isScanningLocal.collectAsStateWithLifecycle()
    val downloadingPlaylistIds by viewModel.downloadingPlaylistIds.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onPermissionResult(granted)
    }

    val filteredSongs = remember(allLibrarySongs, localSongs, activeFilter, activeSort) {
        val base = when (activeFilter) {
            LibraryFilter.IN_APP -> allLibrarySongs
            LibraryFilter.DOWNLOADED -> allLibrarySongs.filter { it.downloaded }
            LibraryFilter.LOCAL -> if (localSongs.isNotEmpty()) localSongs else allLibrarySongs.filter { it.sourceType == SourceType.LOCAL }
            LibraryFilter.FAVORITES -> allLibrarySongs.filter { it.liked }
        }
        when (activeSort) {
            LibrarySort.CUSTOM, LibrarySort.RECENT -> base
            LibrarySort.TITLE -> base.sortedBy { it.title.lowercase() }
            LibrarySort.ARTIST -> base.sortedBy { it.artist.lowercase() }
            LibrarySort.MOST_PLAYED -> base.sortedByDescending { it.playCount }
        }
    }

    val sortedPlaylists = remember(playlists, activeFilter, activeSort) {
        val filtered = when (activeFilter) {
            LibraryFilter.IN_APP -> playlists
            LibraryFilter.DOWNLOADED -> playlists
            LibraryFilter.LOCAL -> playlists.filter { it.source == Playlist.SOURCE_LOCAL }
            LibraryFilter.FAVORITES -> playlists
        }
        when (activeSort) {
            LibrarySort.CUSTOM -> filtered.sortedBy { it.sortOrder }
            LibrarySort.RECENT -> filtered.sortedByDescending { it.updatedAt }
            LibrarySort.TITLE, LibrarySort.ARTIST -> filtered.sortedBy { it.name.lowercase() }
            LibrarySort.MOST_PLAYED -> filtered.sortedByDescending { it.trackCount }
        }
    }

    val groupedAlbums = remember(filteredSongs, activeSort) {
        filteredSongs
            .groupBy { it.album.ifBlank { it.title } }
            .map { (albumTitle, tracks) ->
                LibraryGroup(
                    title = albumTitle,
                    subtitle = "${tracks.first().artist} · ${tracks.size} tracks",
                    artworkUrl = tracks.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl,
                    songs = tracks
                )
            }
            .let { list ->
                if (activeSort == LibrarySort.TITLE) list.sortedBy { it.title.lowercase() }
                else if (activeSort == LibrarySort.ARTIST) list.sortedBy { it.subtitle.lowercase() }
                else list
            }
    }

    val groupedArtists = remember(filteredSongs, activeSort) {
        filteredSongs
            .groupBy { it.artist.ifBlank { "Unknown Artist" } }
            .map { (artistName, tracks) ->
                LibraryGroup(
                    title = artistName,
                    subtitle = "${tracks.size} tracks",
                    artworkUrl = tracks.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl,
                    songs = tracks
                )
            }
            .let { list ->
                if (activeSort == LibrarySort.TITLE || activeSort == LibrarySort.ARTIST) {
                    list.sortedBy { it.title.lowercase() }
                } else {
                    list.sortedByDescending { it.songs.size }
                }
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 10.dp)
            ) {
                // Header + Sort selector + Rescan action
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Library",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (activeFilter == LibraryFilter.LOCAL && hasAudioPermission) {
                            TransparentIconButton(
                                onClick = viewModel::scanLocalAudio,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("rescan_local_button")
                            ) {
                                if (isScanningLocal) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                                } else {
                                    Icon(Icons.Outlined.Refresh, contentDescription = "Rescan local audio")
                                }
                            }
                        }

                        Box {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .tactileClickable { sortMenuExpanded = true }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Sort,
                                    contentDescription = "Sort library",
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = activeSort.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                LibrarySort.entries.forEach { sort ->
                                    DropdownMenuItem(
                                        text = { Text(sort.label) },
                                        onClick = {
                                            haptics.tick()
                                            activeSort = sort
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Top View-Mode Tabs: Playlists · Songs · Albums · Artists
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(LibraryViewMode.entries.size) { index ->
                        val mode = LibraryViewMode.entries[index]
                        val selected = viewMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptics.tick()
                                viewMode = mode
                            },
                            shape = RoundedCornerShape(12.dp),
                            label = {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                labelColor = MaterialTheme.colorScheme.onSurface
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = HairlineBorder,
                                selectedBorderColor = accent
                            ),
                            modifier = Modifier.testTag("library_tab_$index")
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Filter Pill Chips: In App Library · Downloaded · Local · Favorites
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(LibraryFilter.entries) { filter ->
                        val selected = activeFilter == filter
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptics.tick()
                                activeFilter = filter
                            },
                            shape = RoundedCornerShape(10.dp),
                            label = {
                                Text(
                                    text = filter.label,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent.copy(alpha = 0.22f),
                                selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                                containerColor = Color.Transparent,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = HairlineBorder,
                                selectedBorderColor = accent.copy(alpha = 0.6f)
                            )
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                HairlineDivider()

                AnimatedContent(
                    targetState = viewMode,
                    transitionSpec = {
                        fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith
                            fadeOut(tween(140, easing = FastOutSlowInEasing))
                    },
                    label = "library_view_content"
                ) { mode ->
                    when (mode) {
                        LibraryViewMode.PLAYLISTS -> PlaylistsGridTab(
                            playlists = sortedPlaylists,
                            bottomPadding = bottomPadding,
                            accentColor = accent,
                            downloadedCount = allLibrarySongs.count { it.downloaded },
                            favoritesCount = allLibrarySongs.count { it.liked },
                            localCount = localSongs.size,
                            onOpenPlaylist = onOpenPlaylist,
                            onMoveUp = { viewModel.movePlaylist(it.id, true) },
                            onMoveDown = { viewModel.movePlaylist(it.id, false) },
                            onMoveToTop = { viewModel.movePlaylistToTop(it.id) },
                            onOpenDownloaded = {
                                activeFilter = LibraryFilter.DOWNLOADED
                                viewMode = LibraryViewMode.SONGS
                            },
                            onOpenFavorites = {
                                activeFilter = LibraryFilter.FAVORITES
                                viewMode = LibraryViewMode.SONGS
                            },
                            onOpenLocal = {
                                activeFilter = LibraryFilter.LOCAL
                                viewMode = LibraryViewMode.SONGS
                            }
                        )

                        LibraryViewMode.SONGS -> {
                            if (activeFilter == LibraryFilter.LOCAL && !hasAudioPermission) {
                                LocalAudioPermissionCard(
                                    onRequest = { permissionLauncher.launch(audioPermission) }
                                )
                            } else {
                                SongListTab(
                                    songs = filteredSongs,
                                    currentSongId = currentSongId,
                                    bottomPadding = bottomPadding,
                                    emptyTitle = "No matching tracks",
                                    emptySubtitle = "Like, download, or play tracks to populate this view.",
                                    emptyIcon = Icons.Outlined.MusicNote,
                                    onPlaySingleSong = onPlaySingleSong,
                                    onPlayNext = onPlayNext,
                                    onAddToQueue = onAddToQueue,
                                    onAddToPlaylist = onAddToPlaylist,
                                    onToggleLike = onToggleLike,
                                    onToggleDownload = onToggleDownload
                                )
                            }
                        }

                        LibraryViewMode.ALBUMS -> GroupGridTab(
                            groups = groupedAlbums,
                            bottomPadding = bottomPadding,
                            accentColor = accent,
                            emptyTitle = "No albums yet",
                            emptySubtitle = "Saved and local tracks will group by album here.",
                            emptyIcon = Icons.Outlined.Album,
                            onGroupClick = { selectedGroup = it }
                        )

                        LibraryViewMode.ARTISTS -> GroupGridTab(
                            groups = groupedArtists,
                            bottomPadding = bottomPadding,
                            accentColor = accent,
                            emptyTitle = "No artists yet",
                            emptySubtitle = "Saved and local tracks will group by artist here.",
                            emptyIcon = Icons.Outlined.Person,
                            onGroupClick = { selectedGroup = it }
                        )
                    }
                }
            }

            if (viewMode == LibraryViewMode.PLAYLISTS) {
                FloatingActionButton(
                    onClick = {
                        haptics.tap()
                        showCreateDialog = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    containerColor = accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = bottomPadding + 16.dp)
                        .testTag("create_playlist_fab")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Create playlist")
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomPadding + 8.dp)
            )
        }
    }

    selectedGroup?.let { group ->
        ModalBottomSheet(
            onDismissRequest = { selectedGroup = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ArtworkImage(
                        artworkUrl = group.artworkUrl,
                        contentDescription = group.title,
                        modifier = Modifier.size(56.dp),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = group.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = group.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FlatSolidButton(
                        onClick = {
                            group.songs.firstOrNull()?.let { first ->
                                onPlaySong(first, group.songs)
                            }
                            selectedGroup = null
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Play")
                    }
                }
                HairlineDivider(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(group.songs, key = { "grp_${it.id}" }) { song ->
                        SongListItem(
                            song = song,
                            isCurrent = song.id == currentSongId,
                            onClick = {
                                onPlaySong(song, group.songs)
                                selectedGroup = null
                            },
                            onPlayNext = { onPlayNext(song) },
                            onAddToQueue = { onAddToQueue(song) },
                            onAddToPlaylist = { onAddToPlaylist(song) },
                            onToggleLike = { onToggleLike(song) },
                            onToggleDownload = { onToggleDownload(song) },
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("New Playlist") },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            haptics.confirm()
                            viewModel.createPlaylist(newPlaylistName.trim())
                            newPlaylistName = ""
                            showCreateDialog = false
                        }
                    }
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PlaylistsGridTab(
    playlists: List<Playlist>,
    bottomPadding: Dp,
    accentColor: Color,
    downloadedCount: Int,
    favoritesCount: Int,
    localCount: Int,
    onOpenPlaylist: (String) -> Unit,
    onMoveUp: (Playlist) -> Unit,
    onMoveDown: (Playlist) -> Unit,
    onMoveToTop: (Playlist) -> Unit,
    onOpenDownloaded: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenLocal: () -> Unit
) {
    val rows = remember(playlists) { playlists.chunked(2) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = bottomPadding + 88.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (playlists.isEmpty()) {
            item(key = "empty_playlists") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("No playlists yet", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Tap + to create a playlist or sync in Settings.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(rows.size, key = { idx -> "pl_row_$idx" }) { rowIdx ->
                val pair = rows[rowIdx]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { playlist ->
                        PlaylistGridCard(
                            playlist = playlist,
                            accentColor = accentColor,
                            onOpen = { onOpenPlaylist(playlist.id) },
                            onMoveUp = { onMoveUp(playlist) },
                            onMoveDown = { onMoveDown(playlist) },
                            onMoveToTop = { onMoveToTop(playlist) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        item(key = "bottom_collections_divider") {
            Spacer(Modifier.height(6.dp))
            HairlineDivider()
            Spacer(Modifier.height(4.dp))
            Text(
                text = "COLLECTIONS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        item(key = "bottom_collections_list") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickCollectionCard(
                    title = "Downloaded Music",
                    subtitle = "$downloadedCount tracks saved offline",
                    icon = Icons.Outlined.Download,
                    onClick = onOpenDownloaded
                )
                QuickCollectionCard(
                    title = "Favorites & Likes",
                    subtitle = "$favoritesCount liked tracks",
                    icon = Icons.Outlined.FavoriteBorder,
                    onClick = onOpenFavorites
                )
                QuickCollectionCard(
                    title = "Local Device Files",
                    subtitle = "$localCount audio files on device",
                    icon = Icons.Outlined.Folder,
                    onClick = onOpenLocal
                )
            }
        }
    }
}

@Composable
private fun PlaylistGridCard(
    playlist: Playlist,
    accentColor: Color,
    onOpen: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onMoveToTop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberAppHaptics()
    var reorderMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
            .slimCornerAccents(accentColor = accentColor, enabled = playlist.source == Playlist.SOURCE_YTMUSIC, length = 8.dp)
            .tactileClickable(onClick = onOpen)
            .padding(10.dp)
            .testTag("playlist_card_${playlist.id}")
    ) {
        Box {
            ArtworkImage(
                artworkUrl = playlist.artworkUrl,
                contentDescription = "${playlist.name} cover",
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                shape = RoundedCornerShape(12.dp)
            )
            if (playlist.source == Playlist.SOURCE_YTMUSIC) {
                Text(
                    text = "YT MUSIC",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = playlist.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${playlist.trackCount} tracks",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )

            Box {
                TransparentIconButton(
                    onClick = { reorderMenuExpanded = true },
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("reorder_playlist_${playlist.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "Reorder playlist",
                        modifier = Modifier.size(17.dp)
                    )
                }

                DropdownMenu(
                    expanded = reorderMenuExpanded,
                    onDismissRequest = { reorderMenuExpanded = false },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    DropdownMenuItem(
                        text = { Text("Move to Top") },
                        leadingIcon = {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            haptics.tick()
                            reorderMenuExpanded = false
                            onMoveToTop()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Move Up") },
                        leadingIcon = {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            haptics.tick()
                            reorderMenuExpanded = false
                            onMoveUp()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Move Down") },
                        leadingIcon = {
                            Icon(Icons.Outlined.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            haptics.tick()
                            reorderMenuExpanded = false
                            onMoveDown()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickCollectionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
            .tactileClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GroupGridTab(
    groups: List<LibraryGroup>,
    bottomPadding: Dp,
    accentColor: Color,
    emptyTitle: String,
    emptySubtitle: String,
    emptyIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onGroupClick: (LibraryGroup) -> Unit
) {
    if (groups.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = emptyIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(emptyTitle, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(
                text = emptySubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        val rows = remember(groups) { groups.chunked(2) }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = bottomPadding + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(rows.size, key = { idx -> "grp_row_$idx" }) { rowIdx ->
                val pair = rows[rowIdx]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { group ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
                                .slimCornerAccents(accentColor = accentColor, enabled = false)
                                .tactileClickable { onGroupClick(group) }
                                .padding(10.dp)
                        ) {
                            ArtworkImage(
                                artworkUrl = group.artworkUrl,
                                contentDescription = group.title,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = group.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = group.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalAudioPermissionCard(onRequest: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Access local audio files", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Grant audio permission to scan MP3, FLAC, M4A, and WAV files stored on your device.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        FlatSolidButton(
            onClick = onRequest,
            modifier = Modifier.testTag("grant_audio_permission_button")
        ) {
            Text("Grant Audio Permission")
        }
    }
}

@Composable
private fun SongListTab(
    songs: List<Song>,
    currentSongId: String?,
    bottomPadding: Dp,
    emptyTitle: String,
    emptySubtitle: String,
    emptyIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onPlaySingleSong: (Song) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onToggleLike: (Song) -> Unit,
    onToggleDownload: ((Song) -> Unit)?
) {
    if (songs.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = emptyIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(emptyTitle, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(
                text = emptySubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 6.dp, bottom = bottomPadding + 20.dp)
        ) {
            items(songs, key = { it.id }) { song ->
                SongListItem(
                    song = song,
                    isCurrent = song.id == currentSongId,
                    onClick = { onPlaySingleSong(song) },
                    onPlayNext = { onPlayNext(song) },
                    onAddToQueue = { onAddToQueue(song) },
                    onAddToPlaylist = { onAddToPlaylist(song) },
                    onToggleLike = { onToggleLike(song) },
                    onToggleDownload = onToggleDownload?.let { cb -> { cb(song) } },
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}
