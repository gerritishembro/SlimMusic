package com.example.echomusic.ui.screens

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
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import com.example.echomusic.ui.components.FlatOutlinedButton
import com.example.echomusic.ui.components.FlatSolidButton
import com.example.echomusic.ui.components.HairlineDivider
import com.example.echomusic.ui.components.SlimMusicWordmark
import com.example.echomusic.ui.components.SlimPlayPauseButton
import com.example.echomusic.ui.components.SongListItem
import com.example.echomusic.ui.components.TransparentIconButton
import com.example.echomusic.ui.components.rememberAppHaptics
import com.example.echomusic.ui.components.slimCornerAccents
import com.example.echomusic.ui.components.tactileClickable
import com.example.echomusic.ui.theme.HairlineBorder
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
    val haptics = rememberAppHaptics()
    val snackbarHostState = remember { SnackbarHostState() }
    val selectedMood by viewModel.selectedMood.collectAsStateWithLifecycle()
    val feedState by viewModel.feedState.collectAsStateWithLifecycle()
    val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
    val surpriseLoading by viewModel.surpriseLoading.collectAsStateWithLifecycle()
    val surpriseMessage by viewModel.surpriseMessage.collectAsStateWithLifecycle()
    val accent = MaterialTheme.colorScheme.primary

    LaunchedEffect(surpriseMessage) {
        val msg = surpriseMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSurpriseMessage()
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .testTag("home_screen"),
            contentPadding = PaddingValues(top = 18.dp, bottom = bottomPadding + 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top Header: SlimMusic monogram + borderless transparent settings button
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { clip = false }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SlimMusicWordmark(
                        accentColor = accent,
                        isPlaying = isPlaying,
                        onMascotClick = {
                            viewModel.playRandomRecommended { picked ->
                                onPlaySingleSong(picked)
                            }
                        }
                    )

                    TransparentIconButton(
                        onClick = onOpenSettings,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("home_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Settings",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Mood / Vibe Filter Chips
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(viewModel.moods) { mood ->
                        val selected = mood == selectedMood
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptics.tick()
                                viewModel.selectMood(mood)
                            },
                            shape = RoundedCornerShape(12.dp),
                            label = {
                                Text(
                                    text = mood,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent.copy(alpha = 0.22f),
                                selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = HairlineBorder,
                                selectedBorderColor = accent.copy(alpha = 0.65f)
                            ),
                            modifier = Modifier.testTag("mood_chip_$mood")
                        )
                    }
                }
            }

            // Surprise Unheard Mix & Music Swipe Discovery Bar
            item(key = "home_discovery_actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FlatSolidButton(
                        onClick = {
                            haptics.confirm()
                            viewModel.playSurpriseMix { first, queue ->
                                onPlaySong(first, queue)
                            }
                        },
                        enabled = !surpriseLoading,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .testTag("surprise_mix_button")
                    ) {
                        if (surpriseLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Finding Mix...")
                        } else {
                            Icon(Icons.Outlined.Casino, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Surprise Mix", maxLines = 1)
                        }
                    }

                    FlatOutlinedButton(
                        onClick = {
                            haptics.tap()
                            onOpenDiscover()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .testTag("open_music_swipe_button")
                    ) {
                        Icon(Icons.Outlined.Swipe, contentDescription = null, modifier = Modifier.size(18.dp), tint = accent)
                        Spacer(Modifier.width(6.dp))
                        Text("Music Swipe", maxLines = 1)
                    }
                }
            }

            // Featured Hero Cover Card (picked from taste mixes, quick picks, or recent play)
            val successFeed = (feedState as? UiState.Success)?.data
            val featuredList = when {
                successFeed != null && successFeed.forYouSongs.isNotEmpty() -> successFeed.forYouSongs
                successFeed != null && successFeed.quickPicks.isNotEmpty() -> successFeed.quickPicks
                recentHistory.isNotEmpty() -> recentHistory
                else -> emptyList()
            }
            val featuredSong = featuredList.firstOrNull()
            if (featuredSong != null) {
                item(key = "featured_hero_card") {
                    val isFeaturedCurrent = featuredSong.id == currentSongId
                    val featuredEyebrow = when {
                        successFeed != null && successFeed.tasteReason.isNotBlank() -> successFeed.tasteReason.uppercase()
                        selectedMood != "All" -> "${selectedMood.uppercase()} FEATURED"
                        else -> "RECOMMENDED PICK"
                    }
                    FeaturedHeroCard(
                        song = featuredSong,
                        eyebrow = featuredEyebrow,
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

            when (val state = feedState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                is UiState.Error -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
                                .padding(18.dp),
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
                                style = MaterialTheme.typography.titleMedium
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
                    val feed = state.data

                    // Personalized Mixes ("Made For You") 2-column grid
                    if (feed.forYouSongs.isNotEmpty()) {
                        item(key = "made_for_you_header") {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Made For You",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                if (feed.tasteReason.isNotBlank()) {
                                    Text(
                                        text = feed.tasteReason,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        val mixRows = feed.forYouSongs.take(6).chunked(2)
                        items(mixRows.size, key = { idx -> "mix_row_$idx" }) { rowIdx ->
                            val pair = mixRows[rowIdx]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                pair.forEach { song ->
                                    MadeForYouTile(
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

                    // Recommended Playlists
                    if (feed.recommendedPlaylists.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Recommended Playlists",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )

                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(feed.recommendedPlaylists, key = { it.id }) { collection ->
                                        CollectionCard(
                                            collection = collection,
                                            accentColor = accent,
                                            onClick = { onOpenCollection(collection) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Recently Played (below Recommended so recommendations appear right at the top on login)
                    if (recentHistory.isNotEmpty()) {
                        item(key = "recently_played_carousel") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Recently Played",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )

                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(recentHistory, key = { it.id }) { song ->
                                        RecentHistoryCard(
                                            song = song,
                                            isCurrent = song.id == currentSongId,
                                            accentColor = accent,
                                            onClick = { onPlaySingleSong(song) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Quick Picks
                    if (feed.quickPicks.isNotEmpty()) {
                        item {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Quick Picks",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${feed.quickPicks.size} tracks",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }

                        items(feed.quickPicks, key = { it.id }) { song ->
                            SongListItem(
                                song = song,
                                isCurrent = song.id == currentSongId,
                                onClick = { onPlaySingleSong(song) },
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

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomPadding + 8.dp)
        )
    }
}

@Composable
private fun FeaturedHeroCard(
    song: Song,
    eyebrow: String,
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
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        MaterialTheme.colorScheme.surfaceContainer
                    )
                )
            )
            .border(
                width = 1.dp,
                color = if (isCurrent) accentColor.copy(alpha = 0.55f) else HairlineBorder,
                shape = RoundedCornerShape(20.dp)
            )
            .slimCornerAccents(accentColor = accentColor, enabled = true, length = 12.dp)
            .tactileClickable(onClick = onCardClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ArtworkImage(
            artworkUrl = song.artworkUrl,
            contentDescription = "${song.title} featured artwork",
            modifier = Modifier.size(86.dp),
            shape = RoundedCornerShape(14.dp),
            highRes = true
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = eyebrow,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        SlimPlayPauseButton(
            isPlaying = isPlaying,
            onClick = onPlayToggle,
            size = 48.dp,
            iconSize = 24.dp,
            accentColor = accentColor
        )
    }
}

@Composable
private fun MadeForYouTile(
    song: Song,
    isCurrent: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(
                width = 1.dp,
                color = if (isCurrent) accentColor.copy(alpha = 0.6f) else HairlineBorder,
                shape = RoundedCornerShape(14.dp)
            )
            .slimCornerAccents(accentColor = accentColor, enabled = isCurrent, length = 8.dp)
            .tactileClickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ArtworkImage(
            artworkUrl = song.artworkUrl,
            contentDescription = "${song.title} artwork",
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(10.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (isCurrent) accentColor else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecentHistoryCard(
    song: Song,
    isCurrent: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(124.dp)
            .clip(RoundedCornerShape(14.dp))
            .tactileClickable(onClick = onClick)
    ) {
        Box {
            ArtworkImage(
                artworkUrl = song.artworkUrl,
                contentDescription = "${song.title} artwork",
                modifier = Modifier
                    .size(124.dp)
                    .slimCornerAccents(accentColor = accentColor, enabled = isCurrent, length = 10.dp),
                shape = RoundedCornerShape(14.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = song.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (isCurrent) accentColor else MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = song.artist,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CollectionCard(
    collection: RemoteCollection,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(148.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
            .tactileClickable(onClick = onClick)
            .padding(9.dp)
    ) {
        ArtworkImage(
            artworkUrl = collection.artworkUrl,
            contentDescription = "${collection.title} cover",
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = RoundedCornerShape(11.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = collection.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = collection.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
