package com.example.echomusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.theme.LocalSlimTheme
import kotlinx.coroutines.delay

@Composable
fun SongListItem(
    song: Song,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleDownload: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    showBottomDivider: Boolean = true,
    modifier: Modifier = Modifier
) {
    val haptics = rememberAppHaptics()
    val slimTheme = LocalSlimTheme.current
    var menuExpanded by remember { mutableStateOf(false) }
    var downloadRequested by remember(song.id) { mutableStateOf(false) }

    LaunchedEffect(song.downloaded, song.downloadProgress) {
        if (song.downloaded || song.downloadProgress > 0f) {
            downloadRequested = false
        }
    }

    LaunchedEffect(downloadRequested) {
        if (downloadRequested) {
            delay(4000L)
            downloadRequested = false
        }
    }

    val rowBackground = if (isCurrent) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    } else {
        Color.Transparent
    }
    val verticalPadding = if (slimTheme.compactRows) 5.dp else 8.dp
    val thumbSize = if (slimTheme.compactRows) 42.dp else 48.dp

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(rowBackground)
                .clickable {
                    haptics.tap()
                    onClick()
                }
                .padding(horizontal = 10.dp, vertical = verticalPadding)
                .testTag("song_item_${song.id}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(thumbSize * 0.68f)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            ArtworkImage(
                artworkUrl = song.artworkUrl,
                contentDescription = "${song.title} cover art",
                modifier = Modifier.size(thumbSize),
                shape = RoundedCornerShape(10.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (song.isVideo) {
                        Text(
                            text = "VIDEO",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(0.5.dp, HairlineBorder, RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                    if (song.sourceType == SourceType.LOCAL) {
                        Icon(
                            imageVector = Icons.Outlined.Folder,
                            contentDescription = "Local audio",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                    } else if (song.downloaded) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "Downloaded offline",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                    }

                    Text(
                        text = buildString {
                            append(song.artist)
                            if (song.durationMs > 0L) {
                                append(" · ")
                                append(formatDurationMs(song.durationMs))
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (song.liked) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptics.tap()
                            onToggleLike()
                        }
                        .testTag("like_button_${song.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = "Unlike song",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (onToggleDownload != null && song.sourceType == SourceType.STREAM) {
                val isStarting = downloadRequested || (!song.downloaded && song.downloadProgress in 0.001f..0.12f)
                val isDownloading = !song.downloaded && song.downloadProgress > 0.12f
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (!song.downloaded && !isStarting && !isDownloading) {
                                downloadRequested = true
                            }
                            haptics.confirm()
                            onToggleDownload()
                        }
                        .testTag("download_button_${song.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        song.downloaded -> Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "Downloaded offline",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        isStarting -> CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        isDownloading -> CircularProgressIndicator(
                            progress = { song.downloadProgress.coerceIn(0.12f, 0.99f) },
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                        else -> Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = "Download offline",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Box {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptics.tap()
                            menuExpanded = true
                        }
                        .testTag("song_menu_${song.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "Track options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    DropdownMenuItem(
                        text = { Text("Play next", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.PlaylistPlay, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                        onClick = {
                            haptics.tap()
                            menuExpanded = false
                            onPlayNext()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to queue", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.QueueMusic, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                        onClick = {
                            haptics.tap()
                            menuExpanded = false
                            onAddToQueue()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to playlist", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.PlaylistAdd, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                        onClick = {
                            haptics.tap()
                            menuExpanded = false
                            onAddToPlaylist()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (song.liked) "Remove from liked" else "Like song", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (song.liked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = {
                            haptics.tap()
                            menuExpanded = false
                            onToggleLike()
                        }
                    )
                    if (onToggleDownload != null && song.sourceType == SourceType.STREAM) {
                        DropdownMenuItem(
                            text = { Text(if (song.downloaded) "Remove download" else "Download offline", color = MaterialTheme.colorScheme.onSurface) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (song.downloaded) Icons.Outlined.DeleteOutline else Icons.Outlined.Download,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                haptics.tap()
                                menuExpanded = false
                                onToggleDownload()
                            }
                        )
                    }
                    if (onRemoveFromPlaylist != null) {
                        DropdownMenuItem(
                            text = { Text("Remove from playlist", color = MaterialTheme.colorScheme.onSurface) },
                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                            onClick = {
                                haptics.tap()
                                menuExpanded = false
                                onRemoveFromPlaylist()
                            }
                        )
                    }
                }
            }
        }
        if (showBottomDivider) {
            HairlineDivider(modifier = Modifier.padding(start = thumbSize + 24.dp, end = 12.dp))
        }
    }
}
