package com.example.echomusic.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.echomusic.domain.model.Playlist
import com.example.echomusic.domain.model.Song
import com.example.echomusic.ui.components.ArtworkImage
import com.example.echomusic.ui.components.FlatSolidButton
import com.example.echomusic.ui.components.SongListItem
import com.example.echomusic.ui.components.rememberAppHaptics
import com.example.echomusic.ui.components.rememberLazyLoadedCount
import com.example.echomusic.ui.components.rememberScrollTickHaptics
import com.example.echomusic.ui.components.tactileClickable
import com.example.echomusic.ui.theme.CadenceMotion
import com.example.echomusic.ui.theme.scrollMotionBlur
import com.example.echomusic.ui.viewmodel.LibraryViewModel

private enum class LibraryTab(val label: String, val testTag: String) {
    PLAYLISTS("Playlists", "library_tab_playlists"),
    DOWNLOADS("Downloads", "library_tab_downloads"),
    LIKED("Liked", "library_tab_liked"),
    LOCAL("Local", "library_tab_local")
}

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
    val listState = rememberLazyListState()
    rememberScrollTickHaptics(listState)

    var selectedTab by rememberSaveable { mutableStateOf(LibraryTab.PLAYLISTS) }
    var showInlineCreate by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val likedSongs by viewModel.likedSongs.collectAsStateWithLifecycle()
    val downloadedSongs by viewModel.downloadedSongs.collectAsStateWithLifecycle()
    val localSongs by viewModel.localSongs.collectAsStateWithLifecycle()
    val hasAudioPermission by viewModel.hasAudioPermission.collectAsStateWithLifecycle()
    val isScanningLocal by viewModel.isScanningLocal.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onPermissionResult(granted)
    }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    LaunchedEffect(selectedTab) {
        listState.scrollToItem(0)
    }

    val sortedPlaylists = remember(playlists) {
        playlists.sortedBy { it.sortOrder }
    }
    val playlistRows = remember(sortedPlaylists) { sortedPlaylists.chunked(2) }

    val activeSongs: List<Song> = when (selectedTab) {
        LibraryTab.DOWNLOADS -> downloadedSongs
        LibraryTab.LIKED -> likedSongs
        LibraryTab.LOCAL -> localSongs
        LibraryTab.PLAYLISTS -> emptyList()
    }
    val loadedCount = rememberLazyLoadedCount(
        totalCount = activeSongs.size,
        listState = listState,
        headerItemCount = 2,
        initialCount = 40,
        step = 40
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .scrollMotionBlur(listState),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = bottomPadding + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "library_tabs") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LibraryTab.entries.forEach { tab ->
                        val selected = tab == selectedTab
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerLow
                                )
                                .border(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(20.dp)
                                )
                                .tactileClickable {
                                    haptics.tap()
                                    selectedTab = tab
                                }
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                                .testTag(tab.testTag),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (selectedTab == LibraryTab.PLAYLISTS) {
                // Stitch Controls Row: count left + New playlist button right
                item(key = "playlists_controls_row") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${sortedPlaylists.size} playlists",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            FlatSolidButton(
                                onClick = {
                                    haptics.tap()
                                    showInlineCreate = !showInlineCreate
                                },
                                shape = RoundedCornerShape(20.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                modifier = Modifier.testTag("create_playlist_fab")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("New playlist", style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        // Stitch Inline "Playlist name..." / "Create" bar
                        AnimatedVisibility(
                            visible = showInlineCreate,
                            enter = fadeIn(CadenceMotion.emphasized(220)),
                            exit = fadeOut(CadenceMotion.sheetExit())
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BasicTextField(
                                    value = newPlaylistName,
                                    onValueChange = { newPlaylistName = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(accent),
                                    decorationBox = { inner ->
                                        if (newPlaylistName.isEmpty()) {
                                            Text(
                                                text = "Playlist name...",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        inner()
                                    },
                                    modifier = Modifier.weight(1f)
                                )

                                FlatSolidButton(
                                    onClick = {
                                        if (newPlaylistName.isNotBlank()) {
                                            haptics.confirm()
                                            viewModel.createPlaylist(newPlaylistName.trim())
                                            newPlaylistName = ""
                                            showInlineCreate = false
                                        }
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Text("Create", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }

                if (sortedPlaylists.isEmpty()) {
                    item(key = "empty_playlists") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "No playlists yet",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Tap New playlist above or sync in Settings.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(
                        count = playlistRows.size,
                        key = { idx -> "pl_row_${playlistRows[idx].first().id}" },
                        contentType = { "playlist_row" }
                    ) { rowIdx ->
                        val pair = playlistRows[rowIdx]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            pair.forEach { playlist ->
                                StitchPlaylistCard(
                                    playlist = playlist,
                                    onOpen = { onOpenPlaylist(playlist.id) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                item(key = "song_tab_header_${selectedTab.name}") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when (selectedTab) {
                                LibraryTab.DOWNLOADS -> "${downloadedSongs.size} downloaded tracks"
                                LibraryTab.LIKED -> "${likedSongs.size} liked tracks"
                                LibraryTab.LOCAL -> "${localSongs.size} local tracks"
                                LibraryTab.PLAYLISTS -> ""
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (selectedTab == LibraryTab.LOCAL && hasAudioPermission) {
                            FlatSolidButton(
                                onClick = {
                                    haptics.tap()
                                    viewModel.scanLocalAudio()
                                },
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("rescan_local_button")
                            ) {
                                Text(if (isScanningLocal) "Scanning..." else "Rescan", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }

                if (selectedTab == LibraryTab.LOCAL && !hasAudioPermission) {
                    item(key = "local_permission") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Show music on this device",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Allow access to audio files to see local songs here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlatSolidButton(
                                onClick = {
                                    haptics.tap()
                                    audioPermissionLauncher.launch(requiredAudioPermission())
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.testTag("local_permission_button")
                            ) {
                                Text("Allow access", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                } else if (selectedTab == LibraryTab.LOCAL && isScanningLocal && activeSongs.isEmpty()) {
                    item(key = "local_scanning") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        }
                    }
                } else if (activeSongs.isEmpty()) {
                    item(key = "empty_songs_${selectedTab.name}") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = when (selectedTab) {
                                    LibraryTab.DOWNLOADS -> "No downloads yet"
                                    LibraryTab.LIKED -> "No liked songs yet"
                                    LibraryTab.LOCAL -> "No local music found"
                                    LibraryTab.PLAYLISTS -> ""
                                },
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = when (selectedTab) {
                                    LibraryTab.DOWNLOADS -> "Download a track from the player or swipe screen to listen offline."
                                    LibraryTab.LIKED -> "Tap the heart on a song to save it here."
                                    LibraryTab.LOCAL -> "Audio files on your device will appear here."
                                    LibraryTab.PLAYLISTS -> ""
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    val visibleSongs = activeSongs.take(loadedCount)
                    items(
                        items = visibleSongs,
                        key = { song -> "${selectedTab.name}_${song.id}" },
                        contentType = { "library_song" }
                    ) { song ->
                        SongListItem(
                            song = song,
                            isCurrent = song.id == currentSongId,
                            onClick = {
                                val idx = activeSongs.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
                                onPlaySong(song, activeSongs.drop(idx))
                            },
                            onPlayNext = { onPlayNext(song) },
                            onAddToQueue = { onAddToQueue(song) },
                            onAddToPlaylist = { onAddToPlaylist(song) },
                            onToggleLike = { onToggleLike(song) },
                            onToggleDownload = if (song.sourceType == com.example.echomusic.domain.model.SourceType.STREAM) {
                                { onToggleDownload(song) }
                            } else null,
                            modifier = Modifier
                                .animateItem()
                                .testTag("library_song_${song.id}")
                        )
                    }
                    if (loadedCount < activeSongs.size) {
                        item(key = "loading_more_${selectedTab.name}") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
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

private fun requiredAudioPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

@Composable
private fun StitchPlaylistCard(
    playlist: Playlist,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .tactileClickable(onClick = onOpen)
            .padding(10.dp)
            .testTag("playlist_card_${playlist.id}")
    ) {
        ArtworkImage(
            artworkUrl = playlist.artworkUrl,
            contentDescription = "${playlist.name} cover",
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = RoundedCornerShape(20.dp)
        )

        Spacer(Modifier.height(10.dp))

        Text(
            text = playlist.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Text(
            text = "${playlist.trackCount} tracks",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
