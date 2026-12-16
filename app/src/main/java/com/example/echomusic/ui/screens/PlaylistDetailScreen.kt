package com.example.echomusic.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material.icons.outlined.PhotoLibrary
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.domain.model.UiState
import com.example.echomusic.service.BatchDownloadSummary
import com.example.echomusic.service.TrackDownloadStatus
import com.example.echomusic.ui.components.ArtworkImage
import com.example.echomusic.ui.components.FlatOutlinedButton
import com.example.echomusic.ui.components.FlatSolidButton
import com.example.echomusic.ui.components.HairlineDivider
import com.example.echomusic.ui.components.HapticIconButton
import com.example.echomusic.ui.components.SlimLineProgressBar
import com.example.echomusic.ui.components.SongListItem
import com.example.echomusic.ui.components.TransparentIconButton
import com.example.echomusic.ui.components.rememberAppHaptics
import com.example.echomusic.ui.components.rememberLazyLoadedCount
import com.example.echomusic.ui.components.rememberScrollTickHaptics
import com.example.echomusic.ui.components.tactileClickable
import com.example.echomusic.ui.theme.GlassDropdownMenu
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.theme.LocalSlimTheme
import com.example.echomusic.ui.theme.glassDialogColor
import com.example.echomusic.ui.theme.glassDialogWindow
import com.example.echomusic.ui.theme.glassRimOverlay
import com.example.echomusic.ui.theme.liquidGlass
import com.example.echomusic.ui.theme.scrollMotionBlur
import com.example.echomusic.ui.viewmodel.PlaylistDetailViewModel
import com.example.echomusic.ui.viewmodel.RemoteCollectionViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberAppHaptics()
    val listState = rememberLazyListState()
    rememberScrollTickHaptics(listState)

    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val loadedSongCount = rememberLazyLoadedCount(
        totalCount = songs.size,
        listState = listState,
        headerItemCount = 1,
        initialCount = 40,
        step = 40
    )
    val visibleSongs = remember(songs, loadedSongCount) { songs.take(loadedSongCount) }
    val batchSummary by viewModel.batchDownloadSummary.collectAsStateWithLifecycle()
    val downloadTrackStates by viewModel.downloadTrackStates.collectAsStateWithLifecycle()

    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember(playlist?.name) { mutableStateOf(playlist?.name.orEmpty()) }
    var showCoverDialog by remember { mutableStateOf(false) }
    var coverUrlInput by remember(playlist?.artworkUrl) { mutableStateOf(playlist?.artworkUrl.orEmpty()) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var overflowMenuExpanded by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { pickedUri ->
        if (pickedUri != null) {
            scope.launch {
                val savedUri = withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = File(context.filesDir, "playlist_covers").apply { mkdirs() }
                        val destFile = File(dir, "cover_${viewModel.playlistId}_${System.currentTimeMillis()}.jpg")
                        context.contentResolver.openInputStream(pickedUri)?.use { input ->
                            destFile.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }
                        if (destFile.exists() && destFile.length() > 0L) {
                            Uri.fromFile(destFile).toString()
                        } else null
                    }.getOrNull()
                }
                if (!savedUri.isNullOrBlank()) {
                    haptics.confirm()
                    coverUrlInput = savedUri
                    viewModel.updateArtwork(savedUri)
                    showCoverDialog = false
                } else {
                    Toast.makeText(context, "Could not load selected image", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val streamSongs = songs.filter { it.sourceType == SourceType.STREAM }
    val pendingDownloadCount = streamSongs.count { !it.downloaded }
    val allDownloaded = streamSongs.isNotEmpty() && pendingDownloadCount == 0
    val hasActivePlaylistWork = streamSongs.any { song ->
        val st = downloadTrackStates[song.id]?.status
        st == TrackDownloadStatus.QUEUED ||
            st == TrackDownloadStatus.DOWNLOADING ||
            st == TrackDownloadStatus.PAUSED
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .testTag("playlist_detail_screen")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HapticIconButton(
                    onClick = onBack,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Playlist",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Text(
                        text = playlist?.name ?: "Playlist",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box {
                    HapticIconButton(
                        onClick = { overflowMenuExpanded = true },
                        contentColor = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("playlist_overflow_menu_button")
                    ) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                    }
                    GlassDropdownMenu(
                        expanded = overflowMenuExpanded,
                        onDismissRequest = { overflowMenuExpanded = false }
                    ) {
                            if (streamSongs.isNotEmpty()) {
                                when {
                                    allDownloaded -> {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    "All Tracks Downloaded",
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Outlined.CheckCircle,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            },
                                            enabled = false,
                                            onClick = { overflowMenuExpanded = false }
                                        )
                                    }
                                    hasActivePlaylistWork -> {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    "Cancel Playlist Download",
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Outlined.Close,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            onClick = {
                                                overflowMenuExpanded = false
                                                haptics.tap()
                                                viewModel.cancelAllDownloads()
                                            }
                                        )
                                    }
                                    else -> {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    "Download Playlist ($pendingDownloadCount)",
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Outlined.Download,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            onClick = {
                                                overflowMenuExpanded = false
                                                haptics.confirm()
                                                viewModel.downloadAll()
                                            }
                                        )
                                    }
                                }
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Change Cover Artwork",
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Image,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    overflowMenuExpanded = false
                                    showCoverDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Rename Playlist",
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Edit,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    overflowMenuExpanded = false
                                    showRenameDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Delete Playlist",
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    overflowMenuExpanded = false
                                    showDeleteDialog = true
                                }
                            )
                        }
                    }
                }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .scrollMotionBlur(listState),
                contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding + 24.dp)
            ) {
                item(key = "playlist_header", contentType = "playlist_header") {
                    val glass = LocalSlimTheme.current.liquidGlass
                    val glassProgress by animateFloatAsState(
                        targetValue = if (glass) 1f else 0f,
                        animationSpec = spring<Float>(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow),
                        label = "playlist_hero_glass"
                    )
                    val baseColor by animateColorAsState(
                        targetValue = if (glass) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
                        animationSpec = spring<Color>(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow),
                        label = "playlist_hero_base"
                    )
                    val heroShape = RoundedCornerShape(28.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .liquidGlass(
                                shape = heroShape,
                                accent = MaterialTheme.colorScheme.primary,
                                enabled = true,
                                glow = 12.dp,
                                progress = { glassProgress }
                            )
                            .clip(heroShape)
                            .background(baseColor)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .tactileClickable { showCoverDialog = true }
                                    .testTag("playlist_cover_touch")
                            ) {
                                ArtworkImage(
                                    artworkUrl = playlist?.artworkUrl ?: songs.firstOrNull()?.artworkUrl,
                                    contentDescription = "Playlist artwork",
                                    modifier = Modifier.size(96.dp),
                                    shape = RoundedCornerShape(20.dp),
                                    highRes = true
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(6.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black.copy(alpha = 0.72f))
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Edit,
                                        contentDescription = "Edit cover",
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = playlist?.name ?: "Playlist",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append("${songs.size} tracks")
                                        if (streamSongs.isNotEmpty() && pendingDownloadCount > 0) {
                                            append(" · $pendingDownloadCount to download")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FlatSolidButton(
                                onClick = { if (songs.isNotEmpty()) onPlayAll(songs, 0) },
                                enabled = songs.isNotEmpty(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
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
                                    .height(46.dp)
                            ) {
                                Icon(Icons.Outlined.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Shuffle")
                            }
                        }
                    }
                    if (streamSongs.isNotEmpty() &&
                        hasActivePlaylistWork &&
                        batchSummary != null &&
                        batchSummary!!.hasWorkRemaining
                    ) {
                        Spacer(Modifier.height(10.dp))
                        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            BatchDownloadProgressCard(
                                summary = batchSummary!!,
                                onPauseAll = viewModel::pauseAllDownloads,
                                onResumeAll = viewModel::resumeAllDownloads,
                                onCancelAll = viewModel::cancelAllDownloads
                            )
                        }
                    }
                }

                items(
                    items = visibleSongs,
                    key = { it.id },
                    contentType = { "playlist_song" }
                ) { song ->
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
                        modifier = Modifier
                            .animateItem()
                            .padding(horizontal = 16.dp)
                    )
                }
                if (loadedSongCount < songs.size) {
                    item(key = "playlist_loading_more") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        val renameDialogShape = RoundedCornerShape(28.dp)
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            modifier = Modifier
                .glassDialogWindow()
                .glassRimOverlay(renameDialogShape),
            shape = renameDialogShape,
            containerColor = glassDialogColor(),
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("Rename playlist") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        cursorColor = MaterialTheme.colorScheme.primary,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = HairlineBorder
                    ),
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
        val coverDialogShape = RoundedCornerShape(28.dp)
        AlertDialog(
            onDismissRequest = { showCoverDialog = false },
            modifier = Modifier
                .glassDialogWindow()
                .glassRimOverlay(coverDialogShape),
            shape = coverDialogShape,
            containerColor = glassDialogColor(),
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("Change Playlist Cover") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FlatOutlinedButton(
                        onClick = {
                            haptics.tap()
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .testTag("choose_cover_gallery_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Choose from Gallery")
                    }

                    Text(
                        text = "Or enter a direct image URL / select from songs below:",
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
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            cursorColor = MaterialTheme.colorScheme.primary,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = HairlineBorder,
                            focusedLabelColor = MaterialTheme.colorScheme.primary,
                            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (tracksWithArt.isNotEmpty()) {
                        Text(
                            text = "From playlist songs:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(
                                items = tracksWithArt,
                                key = { "art_${it.id}" },
                                contentType = { "cover_art" }
                            ) { track ->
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
        val deleteDialogShape = RoundedCornerShape(28.dp)
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            modifier = Modifier
                .glassDialogWindow()
                .glassRimOverlay(deleteDialogShape),
            shape = deleteDialogShape,
            containerColor = glassDialogColor(),
            titleContentColor = MaterialTheme.colorScheme.error,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("Delete playlist?", color = MaterialTheme.colorScheme.error) },
            text = {
                Text(
                    text = "Are you sure you want to delete \"${playlist?.name}\"? This removes the playlist from your library. Songs will stay in your library and downloads.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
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
    val context = LocalContext.current
    val tracksState by viewModel.tracksState.collectAsStateWithLifecycle()
    val batchSummary by viewModel.batchDownloadSummary.collectAsStateWithLifecycle()
    val downloadTrackStates by viewModel.downloadTrackStates.collectAsStateWithLifecycle()
    var overflowExpanded by remember { mutableStateOf(false) }

    val loadedTracks = (tracksState as? UiState.Success)?.data.orEmpty()
    val loadedStreamTracks = loadedTracks.filter { it.sourceType == SourceType.STREAM }
    val pendingDownloadCount = loadedStreamTracks.count { !it.downloaded }
    val allDownloaded = loadedStreamTracks.isNotEmpty() && pendingDownloadCount == 0
    val hasActivePlaylistWork = loadedStreamTracks.any { song ->
        val st = downloadTrackStates[song.id]?.status
        st == TrackDownloadStatus.QUEUED ||
            st == TrackDownloadStatus.DOWNLOADING ||
            st == TrackDownloadStatus.PAUSED
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
        ) {
            TopAppBar(
                title = {
                    Text(
                        viewModel.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                },
                navigationIcon = {
                    HapticIconButton(
                        onClick = onBack,
                        contentColor = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (loadedTracks.isNotEmpty()) {
                        Box {
                            HapticIconButton(
                                onClick = { overflowExpanded = true },
                                contentColor = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("remote_overflow_menu_button")
                            ) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                            }
                            GlassDropdownMenu(
                                expanded = overflowExpanded,
                                onDismissRequest = { overflowExpanded = false }
                            ) {
                                if (loadedStreamTracks.isNotEmpty()) {
                                    when {
                                        allDownloaded -> {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        "All Tracks Downloaded",
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Outlined.CheckCircle,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                },
                                                enabled = false,
                                                onClick = { overflowExpanded = false }
                                            )
                                        }
                                        hasActivePlaylistWork -> {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        "Cancel Playlist Download",
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Outlined.Close,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurface
                                                    )
                                                },
                                                onClick = {
                                                    overflowExpanded = false
                                                    haptics.tap()
                                                    viewModel.cancelAllDownloads()
                                                }
                                            )
                                        }
                                        else -> {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        "Download Playlist ($pendingDownloadCount)",
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Outlined.Download,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurface
                                                    )
                                                },
                                                onClick = {
                                                    overflowExpanded = false
                                                    haptics.confirm()
                                                    viewModel.downloadAll()
                                                }
                                            )
                                        }
                                    }
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "Save to Library",
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.PlaylistAdd,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    onClick = {
                                        overflowExpanded = false
                                        haptics.confirm()
                                        viewModel.saveAsLocalPlaylist(loadedTracks)
                                        Toast.makeText(context, "Saved \"${viewModel.title}\" to Library", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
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
                    val listState = rememberLazyListState()
                    rememberScrollTickHaptics(listState)
                    val loadedCount = rememberLazyLoadedCount(
                        totalCount = songs.size,
                        listState = listState,
                        headerItemCount = 1,
                        initialCount = 40,
                        step = 40
                    )
                    val visibleLoadedSongs = remember(songs, loadedCount) { songs.take(loadedCount) }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .scrollMotionBlur(listState),
                        contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)
                    ) {
                        if (songs.isNotEmpty()) {
                            item(key = "remote_header", contentType = "remote_header") {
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
                                    if (loadedStreamTracks.isNotEmpty() &&
                                        hasActivePlaylistWork &&
                                        batchSummary != null &&
                                        batchSummary!!.hasWorkRemaining
                                    ) {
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
                                    }
                                    HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }

                        items(
                            items = visibleLoadedSongs,
                            key = { it.id },
                            contentType = { "remote_song" }
                        ) { song ->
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
                                modifier = Modifier
                                    .animateItem()
                                    .padding(horizontal = 4.dp)
                            )
                        }
                        if (loadedCount < songs.size) {
                            item(key = "remote_loading_more") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.primary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(22.dp)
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
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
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
