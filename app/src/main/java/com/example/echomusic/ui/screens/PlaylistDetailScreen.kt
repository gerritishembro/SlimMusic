package com.example.echomusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.echomusic.ui.components.tactileClickable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.domain.model.UiState
import com.example.echomusic.service.BatchDownloadSummary
import com.example.echomusic.ui.components.ArtworkImage
import com.example.echomusic.ui.components.FlatOutlinedButton
import com.example.echomusic.ui.components.FlatSolidButton
import com.example.echomusic.ui.components.HairlineDivider
import com.example.echomusic.ui.components.HapticIconButton
import com.example.echomusic.ui.components.SlimLineProgressBar
import com.example.echomusic.ui.components.SongListItem
import com.example.echomusic.ui.components.TransparentIconButton
import com.example.echomusic.ui.components.rememberAppHaptics
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.viewmodel.PlaylistDetailViewModel
import com.example.echomusic.ui.viewmodel.RemoteCollectionViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    currentSongId: String?,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onPlayAll: (List<Song>, Int) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onToggleLike: (Song) -> Unit,
    onToggleDownload: (Song) -> Unit,
    viewModel: PlaylistDetailViewModel = hiltViewModel()
) {
    val haptics = rememberAppHaptics()
    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val batchSummary by viewModel.batchDownloadSummary.collectAsStateWithLifecycle()
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember(playlist?.name) { mutableStateOf(playlist?.name.orEmpty()) }
    var showCoverDialog by remember { mutableStateOf(false) }
    var coverUrlInput by remember(playlist?.artworkUrl) { mutableStateOf(playlist?.artworkUrl.orEmpty()) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var overflowMenuExpanded by remember { mutableStateOf(false) }

    val streamSongs = songs.filter { it.sourceType == SourceType.STREAM }
    val allDownloaded = streamSongs.isNotEmpty() && streamSongs.all { it.downloaded }
    val isDownloadingAny = (batchSummary?.hasWorkRemaining == true) ||
        streamSongs.any { !it.downloaded && it.downloadProgress > 0f }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .testTag("playlist_detail_screen")
        ) {
            TopAppBar(
                title = { Text(playlist?.name ?: "Playlist", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    HapticIconButton(
                        onClick = onBack,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    HapticIconButton(
                        onClick = { showCoverDialog = true },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Outlined.Image, contentDescription = "Change cover")
                    }
                    HapticIconButton(
                        onClick = { showRenameDialog = true },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Rename playlist")
                    }
                    Box {
                        HapticIconButton(
                            onClick = { overflowMenuExpanded = true },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(
                            expanded = overflowMenuExpanded,
                            onDismissRequest = { overflowMenuExpanded = false },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            DropdownMenuItem(
                                text = { Text("Change Cover Artwork") },
                                leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null) },
                                onClick = {
                                    overflowMenuExpanded = false
                                    showCoverDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Rename Playlist") },
                                leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                onClick = {
                                    overflowMenuExpanded = false
                                    showRenameDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete Playlist", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    overflowMenuExpanded = false
                                    showDeleteDialog = true
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
            HairlineDivider()

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .tactileClickable { showCoverDialog = true }
                                .testTag("playlist_cover_touch")
                        ) {
                            ArtworkImage(
                                artworkUrl = playlist?.artworkUrl ?: songs.firstOrNull()?.artworkUrl,
                                contentDescription = "Playlist artwork",
                                modifier = Modifier.size(152.dp),
                                shape = RoundedCornerShape(16.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.72f))
                                    .padding(horizontal = 7.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Edit,
                                        contentDescription = "Edit cover",
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        "Cover",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = playlist?.name ?: "Playlist",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = "${songs.size} tracks",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FlatSolidButton(
                                onClick = { if (songs.isNotEmpty()) onPlayAll(songs, 0) },
                                enabled = songs.isNotEmpty(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Play All")
                            }
                            FlatOutlinedButton(
                                onClick = {
                                    if (songs.isNotEmpty()) {
                                        onPlayAll(songs.shuffled(), 0)
                                    }
                                },
                                enabled = songs.isNotEmpty(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                            ) {
                                Icon(Icons.Outlined.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Shuffle")
                            }
                        }
                        if (streamSongs.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            if (batchSummary != null && batchSummary!!.hasWorkRemaining) {
                                BatchDownloadProgressCard(
                                    summary = batchSummary!!,
                                    onPauseAll = viewModel::pauseAllDownloads,
                                    onResumeAll = viewModel::resumeAllDownloads,
                                    onCancelAll = viewModel::cancelAllDownloads
                                )
                            } else {
                                FlatOutlinedButton(
                                    onClick = {
                                        haptics.confirm()
                                        viewModel.downloadAll()
                                    },
                                    enabled = !allDownloaded && !isDownloadingAny,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp)
                                        .testTag("playlist_download_all_button")
                                ) {
                                    when {
                                        allDownloaded -> {
                                            Icon(
                                                Icons.Outlined.CheckCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text("All Downloaded")
                                        }
                                        isDownloadingAny -> {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text("Downloading Playlist...")
                                        }
                                        else -> {
                                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Download All (${streamSongs.count { !it.downloaded }})")
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        HairlineDivider()
                    }
                }

                items(songs, key = { it.id }) { song ->
                    SongListItem(
                        song = song,
                        isCurrent = song.id == currentSongId,
                        onClick = {
                            val idx = songs.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
                            onPlayAll(songs, idx)
                        },
                        onPlayNext = { onPlayNext(song) },
                        onAddToQueue = { onAddToQueue(song) },
                        onAddToPlaylist = { onAddToPlaylist(song) },
                        onToggleLike = { onToggleLike(song) },
                        onToggleDownload = { onToggleDownload(song) },
                        onRemoveFromPlaylist = { viewModel.removeSong(song.id) },
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Rename playlist") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (renameText.isNotBlank()) {
                            haptics.confirm()
                            viewModel.renamePlaylist(renameText.trim())
                            showRenameDialog = false
                        }
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showCoverDialog) {
        val tracksWithArt = remember(songs) {
            songs.filter { !it.artworkUrl.isNullOrBlank() }.distinctBy { it.artworkUrl }
        }
        AlertDialog(
            onDismissRequest = { showCoverDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Change Playlist Cover") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Enter a direct image URL or select from songs in this playlist.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = coverUrlInput,
                        onValueChange = { coverUrlInput = it },
                        label = { Text("Image URL") },
                        placeholder = { Text("https://example.com/art.jpg") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (tracksWithArt.isNotEmpty()) {
                        Text(
                            text = "Or choose album art from playlist:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(tracksWithArt, key = { "art_${it.id}" }) { track ->
                                val isSelected = coverUrlInput == track.artworkUrl
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else HairlineBorder,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .tactileClickable {
                                            haptics.tick()
                                            coverUrlInput = track.artworkUrl.orEmpty()
                                        }
                                ) {
                                    ArtworkImage(
                                        artworkUrl = track.artworkUrl,
                                        contentDescription = track.title,
                                        modifier = Modifier.fillMaxSize(),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (!playlist?.artworkUrl.isNullOrBlank()) {
                        TextButton(
                            onClick = {
                                haptics.tick()
                                coverUrlInput = ""
                            },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Reset to default")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.confirm()
                        viewModel.updateArtwork(coverUrlInput.trim().ifBlank { null })
                        showCoverDialog = false
                    }
                ) {
                    Text("Apply Cover")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCoverDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Delete playlist?", color = MaterialTheme.colorScheme.error) },
            text = {
                Text(
                    text = "Are you sure you want to delete \"${playlist?.name}\"? This removes the playlist from your library. Songs will stay in your library and downloads.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.confirm()
                        showDeleteDialog = false
                        viewModel.deletePlaylist(onDeleted = onBack)
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteCollectionScreen(
    currentSongId: String?,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onPlayAll: (List<Song>, Int) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onToggleLike: (Song) -> Unit,
    onToggleDownload: (Song) -> Unit,
    viewModel: RemoteCollectionViewModel = hiltViewModel()
) {
    val haptics = rememberAppHaptics()
    val tracksState by viewModel.tracksState.collectAsStateWithLifecycle()
    val batchSummary by viewModel.batchDownloadSummary.collectAsStateWithLifecycle()

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
        ) {
            TopAppBar(
                title = { Text(viewModel.title, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    HapticIconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    val tracks = (tracksState as? UiState.Success)?.data.orEmpty()
                    if (tracks.isNotEmpty()) {
                        HapticIconButton(
                            onClick = { viewModel.saveAsLocalPlaylist(tracks) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.PlaylistAdd,
                                contentDescription = "Save collection to library"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
            HairlineDivider()

            when (val state = tracksState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                is UiState.Error -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(state.message, color = MaterialTheme.colorScheme.error)
                            FlatSolidButton(onClick = viewModel::load) { Text("Retry") }
                        }
                    }
                }
                is UiState.Success -> {
                    val songs = state.data
                    val streamSongs = songs.filter { it.sourceType == SourceType.STREAM }
                    val allDownloaded = streamSongs.isNotEmpty() && streamSongs.all { it.downloaded }
                    val isDownloadingAny = (batchSummary?.hasWorkRemaining == true) ||
                        streamSongs.any { !it.downloaded && it.downloadProgress > 0f }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)
                    ) {
                        if (songs.isNotEmpty()) {
                            item {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FlatSolidButton(
                                            onClick = { onPlayAll(songs, 0) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp)
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Play All")
                                        }
                                        FlatOutlinedButton(
                                            onClick = { onPlayAll(songs.shuffled(), 0) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp)
                                        ) {
                                            Icon(Icons.Outlined.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Shuffle")
                                        }
                                    }
                                    if (streamSongs.isNotEmpty()) {
                                        if (batchSummary != null && batchSummary!!.hasWorkRemaining) {
                                            Box(
                                                modifier = Modifier
                                                    .padding(horizontal = 16.dp)
                                                    .padding(bottom = 12.dp)
                                            ) {
                                                BatchDownloadProgressCard(
                                                    summary = batchSummary!!,
                                                    onPauseAll = viewModel::pauseAllDownloads,
                                                    onResumeAll = viewModel::resumeAllDownloads,
                                                    onCancelAll = viewModel::cancelAllDownloads
                                                )
                                            }
                                        } else {
                                            FlatOutlinedButton(
                                                onClick = {
                                                    haptics.confirm()
                                                    viewModel.downloadAll()
                                                },
                                                enabled = !allDownloaded && !isDownloadingAny,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp)
                                                    .padding(bottom = 12.dp)
                                                    .height(42.dp)
                                                    .testTag("remote_download_all_button")
                                            ) {
                                                when {
                                                    allDownloaded -> {
                                                        Icon(
                                                            Icons.Outlined.CheckCircle,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Spacer(Modifier.width(6.dp))
                                                        Text("All Downloaded")
                                                    }
                                                    isDownloadingAny -> {
                                                        CircularProgressIndicator(
                                                            modifier = Modifier.size(16.dp),
                                                            strokeWidth = 2.dp,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                        Text("Downloading...")
                                                    }
                                                    else -> {
                                                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text("Download All (${streamSongs.count { !it.downloaded }})")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }

                        items(songs, key = { it.id }) { song ->
                            SongListItem(
                                song = song,
                                isCurrent = song.id == currentSongId,
                                onClick = {
                                    val idx = songs.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
                                    onPlayAll(songs, idx)
                                },
                                onPlayNext = { onPlayNext(song) },
                                onAddToQueue = { onAddToQueue(song) },
                                onAddToPlaylist = { onAddToPlaylist(song) },
                                onToggleLike = { onToggleLike(song) },
                                onToggleDownload = { onToggleDownload(song) },
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchDownloadProgressCard(
    summary: BatchDownloadSummary,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onCancelAll: () -> Unit
) {
    val allPaused = summary.activeCount == 0 && summary.queuedCount == 0 && summary.pausedCount > 0
    val pct = (summary.overallProgress * 100).roundToInt().coerceIn(0, 100)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("batch_download_progress_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (allPaused) {
                        "Downloads paused (${summary.completedCount}/${summary.totalCount})"
                    } else {
                        "Downloading ${summary.completedCount}/${summary.totalCount} · $pct%"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${summary.activeCount} active · ${summary.queuedCount} queued",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TransparentIconButton(
                    onClick = if (allPaused) onResumeAll else onPauseAll,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("batch_download_pause_resume_button")
                ) {
                    Icon(
                        imageVector = if (allPaused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                        contentDescription = if (allPaused) "Resume all downloads" else "Pause all downloads",
                        modifier = Modifier.size(20.dp)
                    )
                }
                TransparentIconButton(
                    onClick = onCancelAll,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("batch_download_cancel_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Cancel all downloads",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        SlimLineProgressBar(progress = summary.overallProgress)
    }
}
