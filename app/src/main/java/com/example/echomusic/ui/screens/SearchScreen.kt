package com.example.echomusic.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.echomusic.domain.model.RemoteCollection
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.UiState
import com.example.echomusic.ui.components.ArtworkImage
import com.example.echomusic.ui.components.TransparentIconButton
import com.example.echomusic.ui.components.formatDurationMs
import com.example.echomusic.ui.components.rememberAppHaptics
import com.example.echomusic.ui.components.rememberScrollTickHaptics
import com.example.echomusic.ui.components.tactileClickable
import com.example.echomusic.ui.theme.GlassDropdownMenu
import com.example.echomusic.ui.theme.scrollMotionBlur
import com.example.echomusic.ui.viewmodel.SearchViewModel

private data class SlimCategoryTile(
    val title: String,
    val query: String,
    val icon: ImageVector
)

private val browseCategories = listOf(
    SlimCategoryTile("Acoustic", "acoustic sessions", Icons.Outlined.MusicNote),
    SlimCategoryTile("Ambient", "ambient beats", Icons.Outlined.GraphicEq),
    SlimCategoryTile("Chill Night", "late night chill", Icons.Outlined.Bedtime),
    SlimCategoryTile("Deep Focus", "deep focus music", Icons.Outlined.Headphones)
)

@Composable
fun SearchScreen(
    currentSongId: String?,
    bottomPadding: Dp,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlaySingleSong: (Song) -> Unit = { song -> onPlaySong(song, listOf(song)) },
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onToggleLike: (Song) -> Unit,
    onToggleDownload: (Song) -> Unit,
    onOpenCollection: (RemoteCollection) -> Unit,
    externalBenQuery: String? = null,
    viewModel: SearchViewModel = hiltViewModel()
) {
    val haptics = rememberAppHaptics()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val quickResults by viewModel.quickResults.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val browseListState = rememberLazyListState()
    val resultsListState = rememberLazyListState()
    rememberScrollTickHaptics(browseListState)
    rememberScrollTickHaptics(resultsListState)
    val accent = MaterialTheme.colorScheme.primary

    LaunchedEffect(externalBenQuery) {
        if (externalBenQuery != null) {
            viewModel.onQueryChange(externalBenQuery)
            keyboard?.hide()
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .padding(top = 6.dp)
                .testTag("search_screen")
        ) {
            // Stitch Search Bar: 20dp surfaceContainerLow with 1dp outlineVariant border
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                BasicTextField(
                    value = query,
                    onValueChange = viewModel::onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            haptics.tap()
                            viewModel.submitSearch()
                            keyboard?.hide()
                        }
                    ),
                    decorationBox = { inner ->
                        if (query.isEmpty()) {
                            Text(
                                text = "Songs, artists, or playlists...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        inner()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("search_input")
                )
                if (query.isNotEmpty()) {
                    TransparentIconButton(
                        onClick = { viewModel.onQueryChange("") },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Clear,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            if (query.isBlank()) {
                val categoryRows = browseCategories.chunked(2)

                LazyColumn(
                    state = browseListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollMotionBlur(browseListState),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = bottomPadding + 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "moods_title") {
                        Text(
                            text = "Moods & genres",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    items(
                        count = categoryRows.size,
                        key = { idx -> "cat_row_$idx" },
                        contentType = { "category_row" }
                    ) { rowIdx ->
                        val pair = categoryRows[rowIdx]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            pair.forEach { cat ->
                                StitchCategoryTile(
                                    category = cat,
                                    onClick = {
                                        viewModel.submitSearch(cat.query)
                                        keyboard?.hide()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    if (quickResults.isNotEmpty()) {
                        item(key = "quick_results_idle_title") {
                            Text(
                                text = "Quick results",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }

                        items(
                            items = quickResults,
                            key = { "idle_quick_${it.id}" },
                            contentType = { "search_song" }
                        ) { song ->
                            Box(modifier = Modifier.animateItem()) {
                                StitchSearchSongRow(
                                    song = song,
                                    isCurrent = song.id == currentSongId,
                                    onClick = { onPlaySingleSong(song) },
                                    onPlayNext = { onPlayNext(song) },
                                    onAddToQueue = { onAddToQueue(song) },
                                    onAddToPlaylist = { onAddToPlaylist(song) },
                                    onToggleLike = { onToggleLike(song) },
                                    onToggleDownload = { onToggleDownload(song) }
                                )
                            }
                        }
                    }
                }
            } else {
                when (val state = searchState) {
                    is UiState.Loading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = accent,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    is UiState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    is UiState.Success -> {
                        val results = state.data
                        val allTracks = (results.songs + results.videos).distinctBy { it.id }

                        LazyColumn(
                            state = resultsListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .scrollMotionBlur(resultsListState),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 4.dp,
                                bottom = bottomPadding + 24.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (allTracks.isNotEmpty()) {
                                item(key = "quick_results_title") {
                                    Text(
                                        text = "Quick results",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                items(
                                    items = allTracks,
                                    key = { "search_song_${it.id}" },
                                    contentType = { "search_song" }
                                ) { song ->
                                    Box(modifier = Modifier.animateItem()) {
                                        StitchSearchSongRow(
                                            song = song,
                                            isCurrent = song.id == currentSongId,
                                            onClick = {
                                                viewModel.submitSearch()
                                                onPlaySingleSong(song)
                                            },
                                            onPlayNext = { onPlayNext(song) },
                                            onAddToQueue = { onAddToQueue(song) },
                                            onAddToPlaylist = { onAddToPlaylist(song) },
                                            onToggleLike = { onToggleLike(song) },
                                            onToggleDownload = { onToggleDownload(song) }
                                        )
                                    }
                                }
                            }

                            if (results.collections.isNotEmpty()) {
                                item(key = "collections_title") {
                                    Text(
                                        text = "Playlists & albums",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                }
                                items(
                                    items = results.collections,
                                    key = { "col_${it.id}" },
                                    contentType = { "search_collection" }
                                ) { col ->
                                    Box(modifier = Modifier.animateItem()) {
                                        SearchCollectionRow(col = col, onClick = { onOpenCollection(col) })
                                    }
                                }
                            }

                            if (allTracks.isEmpty() && results.collections.isEmpty()) {
                                item(key = "no_search_results") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(48.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "No results found for \"$query\"",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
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

@Composable
private fun StitchCategoryTile(
    category: SlimCategoryTile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .tactileClickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = category.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = category.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StitchSearchSongRow(
    song: Song,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleDownload: () -> Unit
) {
    val haptics = rememberAppHaptics()
    var menuExpanded by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    if (isCurrent) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow
                )
                .combinedClickable(
                    onClick = {
                        haptics.tap()
                        onClick()
                    },
                    onLongClick = {
                        haptics.tick()
                        menuExpanded = true
                    }
                )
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
        }

        GlassDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false }
        ) {
            DropdownMenuItem(
                text = { Text("Play Next", color = MaterialTheme.colorScheme.onSurface) },
                onClick = {
                    menuExpanded = false
                    onPlayNext()
                }
            )
            DropdownMenuItem(
                text = { Text("Add to Queue", color = MaterialTheme.colorScheme.onSurface) },
                onClick = {
                    menuExpanded = false
                    onAddToQueue()
                }
            )
            DropdownMenuItem(
                text = { Text("Add to Playlist", color = MaterialTheme.colorScheme.onSurface) },
                onClick = {
                    menuExpanded = false
                    onAddToPlaylist()
                }
            )
            DropdownMenuItem(
                text = { Text(if (song.liked) "Unlike" else "Like", color = MaterialTheme.colorScheme.onSurface) },
                onClick = {
                    menuExpanded = false
                    onToggleLike()
                }
            )
            DropdownMenuItem(
                text = { Text(if (song.downloaded) "Remove Download" else "Download", color = MaterialTheme.colorScheme.onSurface) },
                onClick = {
                    menuExpanded = false
                    onToggleDownload()
                }
            )
        }
    }
}

@Composable
private fun SearchCollectionRow(
    col: RemoteCollection,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .tactileClickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArtworkImage(
            artworkUrl = col.artworkUrl,
            contentDescription = "${col.title} cover",
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(16.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = col.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${col.type.name.lowercase().replaceFirstChar { it.uppercase() }} · ${col.subtitle}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
