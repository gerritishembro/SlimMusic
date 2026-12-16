package com.example.echomusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.echomusic.domain.model.RemoteCollection
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.UiState
import com.example.echomusic.ui.components.ArtworkImage
import com.example.echomusic.ui.components.FlatSolidButton
import com.example.echomusic.ui.components.SlimPlayPauseButton
import com.example.echomusic.ui.components.formatDurationMs
import com.example.echomusic.ui.components.rememberScrollTickHaptics
import com.example.echomusic.ui.components.tactileClickable
import com.example.echomusic.ui.theme.scrollMotionBlur
import com.example.echomusic.ui.viewmodel.HomeViewModel

@Composable
fun HomeScreen(
    currentSongId: String?,
    isPlaying: Boolean = false,
    bottomPadding: Dp,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlaySingleSong: (Song) -> Unit = { song -> onPlaySong(song, listOf(song)) },
    onTogglePlayPause: () -> Unit = {},
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onToggleLike: (Song) -> Unit,
    onToggleDownload: (Song) -> Unit,
    onOpenCollection: (RemoteCollection) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiscover: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    val listState = rememberLazyListState()
    rememberScrollTickHaptics(listState)
    val snackbarHostState = remember { SnackbarHostState() }
    val feedState by viewModel.feedState.collectAsStateWithLifecycle()
    val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
    val surpriseMessage by viewModel.surpriseMessage.collectAsStateWithLifecycle()
    val accent = MaterialTheme.colorScheme.primary

    LaunchedEffect(surpriseMessage) {
        val msg = surpriseMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSurpriseMessage()
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .scrollMotionBlur(listState)
                .testTag("home_screen"),
            contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Stitch Section 1: Recently played 2-Column Compact Cards (borderless)
            if (recentHistory.isNotEmpty()) {
                item(key = "recently_played_header") {
                    Text(
                        text = "Recently played",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                    )
                }

                val recentRows = recentHistory.filterNot { it.isVideo }.take(4).chunked(2)
                items(
                    count = recentRows.size,
                    key = { idx -> "recent_row_$idx" },
                    contentType = { "recent_row" }
                ) { rowIdx ->
                    val pair = recentRows[rowIdx]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { song ->
                            RecentCompactCard(
                                song = song,
                                isCurrent = song.id == currentSongId,
                                accentColor = accent,
                                onClick = { onPlaySingleSong(song) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // Stitch Section 2: Suggested (Featured Mix Card + Suggested Audio Track Rows)
            when (val state = feedState) {
                is UiState.Loading -> {
                    item(key = "feed_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = accent,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                is UiState.Error -> {
                    item(key = "feed_error") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WifiOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "Discovery feed unavailable",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlatSolidButton(onClick = { viewModel.refreshFeed() }) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                    }
                }

                is UiState.Success -> {
                    val audioForYou = state.data.forYouSongs.filterNot { it.isVideo }
                    val featuredSong = audioForYou.firstOrNull()
                    val suggestedTracks = audioForYou.drop(1).take(12)

                    if (audioForYou.isNotEmpty()) {
                        item(key = "suggested_header") {
                            Text(
                                text = "Suggested",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = if (recentHistory.isNotEmpty()) 8.dp else 2.dp
                                )
                            )
                        }
                    }

                    // Stitch Featured Mix Card (28dp radius, 64dp cover, 48dp rounded-16 play button, borderless)
                    if (featuredSong != null) {
                        item(key = "featured_hero_card") {
                            val isFeaturedCurrent = featuredSong.id == currentSongId
                            StitchFeaturedMixCard(
                                song = featuredSong,
                                isCurrent = isFeaturedCurrent,
                                isPlaying = isFeaturedCurrent && isPlaying,
                                accentColor = accent,
                                onCardClick = { onPlaySingleSong(featuredSong) },
                                onPlayToggle = {
                                    if (isFeaturedCurrent) onTogglePlayPause()
                                    else onPlaySingleSong(featuredSong)
                                },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }

                    // Stitch Suggested Audio Track Rows (20dp surfaceContainerLow cards, borderless)
                    items(
                        items = suggestedTracks,
                        key = { "suggested_${it.id}" },
                        contentType = { "suggested_song" }
                    ) { song ->
                        val isCurrent = song.id == currentSongId
                        StitchSuggestedSongRow(
                            song = song,
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && isPlaying,
                            accentColor = accent,
                            onRowClick = { onPlaySingleSong(song) },
                            onPlayToggle = {
                                if (isCurrent) onTogglePlayPause()
                                else onPlaySingleSong(song)
                            },
                            modifier = Modifier
                                .animateItem()
                                .padding(horizontal = 16.dp)
                        )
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

@Composable
private fun RecentCompactCard(
    song: Song,
    isCurrent: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (isCurrent) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow
            )
            .tactileClickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ArtworkImage(
            artworkUrl = song.artworkUrl,
            contentDescription = "${song.title} artwork",
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(16.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.labelLarge,
                color = if (isCurrent) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.labelSmall,
                color = if (isCurrent) MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StitchFeaturedMixCard(
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    accentColor: Color,
    onCardClick: () -> Unit,
    onPlayToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .tactileClickable(onClick = onCardClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ArtworkImage(
            artworkUrl = song.artworkUrl,
            contentDescription = "${song.title} featured artwork",
            modifier = Modifier.size(64.dp),
            shape = RoundedCornerShape(20.dp),
            highRes = true
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isCurrent) accentColor else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        SlimPlayPauseButton(
            isPlaying = isPlaying,
            onClick = onPlayToggle,
            size = 48.dp,
            iconSize = 24.dp,
            accentColor = accentColor,
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    }
}

@Composable
private fun StitchSuggestedSongRow(
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    accentColor: Color,
    onRowClick: () -> Unit,
    onPlayToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (isCurrent) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow
            )
            .tactileClickable(onClick = onRowClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ArtworkImage(
            artworkUrl = song.artworkUrl,
            contentDescription = "${song.title} cover",
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(16.dp)
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.labelSmall,
                color = if (isCurrent) MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (song.durationMs > 0L) {
            Text(
                text = formatDurationMs(song.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    if (isCurrent) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                )
                .tactileClickable(onClick = onPlayToggle),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isCurrent && isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isCurrent && isPlaying) "Pause" else "Play",
                tint = if (isCurrent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
