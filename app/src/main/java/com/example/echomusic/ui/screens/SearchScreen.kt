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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.echomusic.domain.model.CollectionType
import com.example.echomusic.domain.model.RemoteCollection
import com.example.echomusic.domain.model.SearchFilter
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.UiState
import com.example.echomusic.ui.components.ArtworkImage
import com.example.echomusic.ui.components.HairlineDivider
import com.example.echomusic.ui.components.SongListItem
import com.example.echomusic.ui.components.TransparentIconButton
import com.example.echomusic.ui.components.rememberAppHaptics
import com.example.echomusic.ui.components.slimCornerAccents
import com.example.echomusic.ui.components.tactileClickable
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.viewmodel.SearchViewModel
import kotlinx.coroutines.launch

private data class SlimCategoryTile(
    val title: String,
    val subtitle: String,
    val query: String,
    val icon: ImageVector
)

private val browseCategories = listOf(
    SlimCategoryTile("Top Hits", "Most streamed", "top hits music", Icons.Outlined.Bolt),
    SlimCategoryTile("Lo-Fi & Chill", "Focus beats", "lofi chill beats", Icons.Outlined.Headphones),
    SlimCategoryTile("Electronic", "Synth & club", "electronic dance mix", Icons.Outlined.Equalizer),
    SlimCategoryTile("Hip-Hop", "Bars & bass", "hip hop rap", Icons.Outlined.MusicNote),
    SlimCategoryTile("Late Night", "Ambient & R&B", "late night rnb", Icons.Outlined.Bedtime),
    SlimCategoryTile("Workout", "High tempo", "workout energy music", Icons.Outlined.FitnessCenter),
    SlimCategoryTile("Indie & Rock", "Alternative", "indie alternative rock", Icons.Outlined.Album),
    SlimCategoryTile("Acoustic", "Unplugged", "acoustic sessions", Icons.Outlined.Explore)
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
    viewModel: SearchViewModel = hiltViewModel()
) {
    val haptics = rememberAppHaptics()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val resultsListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val accent = MaterialTheme.colorScheme.primary

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .padding(top = 10.dp)
                .testTag("search_screen")
        ) {
            Text(
                text = "Search",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = query,
                onValueChange = viewModel::onQueryChange,
                placeholder = { Text("Songs, videos, albums, artists, playlists") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        TransparentIconButton(onClick = { viewModel.onQueryChange("") }) {
                            Icon(Icons.Outlined.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        haptics.tap()
                        viewModel.submitSearch()
                        keyboard?.hide()
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedBorderColor = accent,
                    unfocusedBorderColor = HairlineBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("search_input")
            )

            Spacer(Modifier.height(8.dp))

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(SearchFilter.entries) { filter ->
                    val selected = filter == selectedFilter
                    FilterChip(
                        selected = selected,
                        onClick = {
                            haptics.tick()
                            viewModel.selectFilter(filter)
                        },
                        shape = RoundedCornerShape(12.dp),
                        label = { Text(filter.label, style = MaterialTheme.typography.labelLarge) },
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
                        modifier = Modifier.testTag("search_filter_${filter.name.lowercase()}")
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            if (query.isBlank()) {
                val categoryRows = browseCategories.chunked(2)

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = bottomPadding + 20.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (searchHistory.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recent Searches",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                TextButton(
                                    onClick = {
                                        haptics.tap()
                                        viewModel.clearHistory()
                                    }
                                ) {
                                    Text("Clear all")
                                }
                            }
                            HairlineDivider()
                        }

                        items(searchHistory, key = { it }) { item ->
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .tactileClickable {
                                            viewModel.submitSearch(item)
                                            keyboard?.hide()
                                        }
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = item,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    TransparentIconButton(
                                        onClick = { viewModel.deleteHistoryItem(item) }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Clear,
                                            contentDescription = "Remove search history item",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                HairlineDivider()
                            }
                        }
                    }

                    item {
                        Text(
                            text = "Browse Soundscapes",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    // Monochrome charcoal/obsidian category tiles with single dynamic track accent + hairline border
                    items(categoryRows.size, key = { idx -> "cat_row_$idx" }) { rowIdx ->
                        val pair = categoryRows[rowIdx]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { cat ->
                                MonochromeCategoryTile(
                                    category = cat,
                                    accentColor = accent,
                                    onClick = {
                                        viewModel.submitSearch(cat.query)
                                        keyboard?.hide()
                                    },
                                    modifier = Modifier.weight(1f)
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
                                strokeWidth = 2.dp,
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
                        val albums = results.collections.filter { it.type == CollectionType.ALBUM }
                        val artists = results.collections.filter { it.type == CollectionType.ARTIST }
                        val playlists = results.collections.filter { it.type == CollectionType.PLAYLIST }

                        val sectionAnchors = mutableListOf<Pair<String, Int>>()
                        var runningIndex = if (selectedFilter == SearchFilter.ALL) 1 else 0
                        if (results.songs.isNotEmpty()) {
                            sectionAnchors += "Songs" to runningIndex
                            runningIndex += 1 + results.songs.size
                        }
                        if (albums.isNotEmpty()) {
                            sectionAnchors += "Albums" to runningIndex
                            runningIndex += 1 + albums.size
                        }
                        if (artists.isNotEmpty()) {
                            sectionAnchors += "Artists" to runningIndex
                            runningIndex += 1 + artists.size
                        }
                        if (playlists.isNotEmpty()) {
                            sectionAnchors += "Playlists" to runningIndex
                            runningIndex += 1 + playlists.size
                        }
                        if (results.videos.isNotEmpty()) {
                            sectionAnchors += "Videos" to runningIndex
                            runningIndex += 1 + results.videos.size
                        }

                        LazyColumn(
                            state = resultsListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                top = 4.dp,
                                bottom = bottomPadding + 20.dp
                            )
                        ) {
                            if (selectedFilter == SearchFilter.ALL && sectionAnchors.size > 1) {
                                item(key = "all_section_tabs") {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(sectionAnchors) { (label, targetIdx) ->
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                                    .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                                                    .tactileClickable {
                                                        scope.launch {
                                                            resultsListState.animateScrollToItem(targetIdx)
                                                        }
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (results.songs.isNotEmpty()) {
                                item(key = "header_songs") {
                                    SectionHeaderRow(
                                        title = "Songs",
                                        subtitle = "Most popular"
                                    )
                                }
                                items(results.songs, key = { "song_${it.id}" }) { song ->
                                    SongListItem(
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
                                        onToggleDownload = { onToggleDownload(song) },
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                            }

                            if (albums.isNotEmpty()) {
                                item(key = "header_albums") {
                                    SectionHeaderRow(title = "Albums", subtitle = "${albums.size}")
                                }
                                items(albums, key = { "album_${it.id}" }) { col ->
                                    SearchCollectionRow(col = col, onClick = { onOpenCollection(col) })
                                }
                            }

                            if (artists.isNotEmpty()) {
                                item(key = "header_artists") {
                                    SectionHeaderRow(title = "Artists", subtitle = "${artists.size}")
                                }
                                items(artists, key = { "artist_${it.id}" }) { col ->
                                    SearchCollectionRow(col = col, onClick = { onOpenCollection(col) })
                                }
                            }

                            if (playlists.isNotEmpty()) {
                                item(key = "header_playlists") {
                                    SectionHeaderRow(title = "Playlists", subtitle = "${playlists.size}")
                                }
                                items(playlists, key = { "playlist_${it.id}" }) { col ->
                                    SearchCollectionRow(col = col, onClick = { onOpenCollection(col) })
                                }
                            }

                            if (results.videos.isNotEmpty()) {
                                item(key = "header_videos") {
                                    SectionHeaderRow(
                                        title = "Videos",
                                        subtitle = "Watch or download"
                                    )
                                }
                                items(results.videos, key = { "video_${it.id}" }) { video ->
                                    SongListItem(
                                        song = video,
                                        isCurrent = video.id == currentSongId,
                                        onClick = {
                                            viewModel.submitSearch()
                                            onPlaySingleSong(video)
                                        },
                                        onPlayNext = { onPlayNext(video) },
                                        onAddToQueue = { onAddToQueue(video) },
                                        onAddToPlaylist = { onAddToPlaylist(video) },
                                        onToggleLike = { onToggleLike(video) },
                                        onToggleDownload = { onToggleDownload(video) },
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                            }

                            if (results.songs.isEmpty() && results.videos.isEmpty() && results.collections.isEmpty()) {
                                item {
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
private fun MonochromeCategoryTile(
    category: SlimCategoryTile,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF131418))
            .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
            .slimCornerAccents(accentColor = accentColor, enabled = true, length = 8.dp)
            .tactileClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = category.icon,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = category.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = category.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    subtitle: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))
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
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .tactileClickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArtworkImage(
            artworkUrl = col.artworkUrl,
            contentDescription = "${col.title} cover",
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(8.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = col.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${col.type.name.lowercase().replaceFirstChar { it.uppercase() }} · ${col.subtitle}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
