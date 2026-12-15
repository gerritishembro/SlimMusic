package com.example.echomusic.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.echomusic.domain.model.Song
import kotlinx.coroutines.flow.StateFlow
import com.example.echomusic.ui.components.ArtworkImage
import com.example.echomusic.ui.components.FlatOutlinedButton
import com.example.echomusic.ui.components.FlatSolidButton
import com.example.echomusic.ui.components.InlineVideoPlayer
import com.example.echomusic.ui.components.SlimLineProgressBar
import com.example.echomusic.ui.components.SlimPlayPauseButton
import com.example.echomusic.ui.components.TransparentIconButton
import com.example.echomusic.ui.components.formatDurationMs
import com.example.echomusic.ui.components.rememberAppHaptics
import com.example.echomusic.ui.components.slimCornerAccents
import com.example.echomusic.ui.theme.CadenceMotion
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.viewmodel.DiscoverViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun DiscoverScreen(
    bottomPadding: Dp,
    onAddToPlaylist: (Song) -> Unit,
    viewModel: DiscoverViewModel = hiltViewModel()
) {
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val accent = MaterialTheme.colorScheme.primary

    val cards by viewModel.cards.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val lastLikedSong by viewModel.lastLikedSong.collectAsStateWithLifecycle()
    val fypNotice by viewModel.fypAdaptedNotice.collectAsStateWithLifecycle()
    val startAtBestPart by viewModel.startAtBestPart.collectAsStateWithLifecycle()
    val showVideoWhenAvailable by viewModel.showVideoWhenAvailable.collectAsStateWithLifecycle()
    val hasActiveVideo by viewModel.hasActiveVideo.collectAsStateWithLifecycle()
    val sharedExoPlayer by viewModel.sharedExoPlayer.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val isBuffering by viewModel.isBuffering.collectAsStateWithLifecycle()
    val highlightMs by viewModel.previewHighlightMs.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.ensureDeckLoadedAndPlaying()
    }

    LaunchedEffect(fypNotice) {
        if (fypNotice != null) {
            delay(2800L)
            viewModel.dismissFypNotice()
        }
    }

    val topCard = cards.firstOrNull()
    val secondCard = cards.getOrNull(1)
    val swipeThresholdPx = with(density) { 108.dp.toPx() }
    val flyOutPx = with(density) { 460.dp.toPx() }
    val dragOffsetX = remember(topCard?.id) { Animatable(0f) }

    fun triggerSwipe(right: Boolean) {
        val song = topCard ?: return
        scope.launch {
            if (right) haptics.confirm() else haptics.tick()
            dragOffsetX.animateTo(
                targetValue = if (right) flyOutPx else -flyOutPx,
                animationSpec = CadenceMotion.emphasized(240)
            )
            if (right) viewModel.swipeRight(song) else viewModel.swipeLeft(song)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("discover_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = bottomPadding + 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Controls strip under CadenceTopHeader
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Swipe right = Like · left = Skip & adapt",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Spacer(Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (hasActiveVideo) {
                        DiscoverPill(
                            label = if (showVideoWhenAvailable) "Video" else "Cover",
                            icon = if (showVideoWhenAvailable) Icons.Outlined.OndemandVideo else Icons.Outlined.Image,
                            active = showVideoWhenAvailable,
                            accentColor = accent,
                            onClick = {
                                haptics.tick()
                                viewModel.toggleVideoOrCover()
                            }
                        )
                    }
                    DiscoverPill(
                        label = if (startAtBestPart) "Best Part" else "Start",
                        icon = Icons.Outlined.GraphicEq,
                        active = startAtBestPart,
                        accentColor = accent,
                        onClick = {
                            haptics.tick()
                            viewModel.toggleHighlightStartMode()
                        }
                    )
                    TransparentIconButton(
                        onClick = {
                            haptics.tap()
                            viewModel.reloadDeck(pivotFresh = true)
                        },
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("discover_refresh_button")
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh discovery deck")
                    }
                }
            }

            // Adaptive FYP Pill
            AnimatedVisibility(
                visible = fypNotice != null,
                enter = fadeIn(CadenceMotion.emphasized(200)) +
                    slideInVertically(CadenceMotion.emphasized(220)) { -it / 2 },
                exit = fadeOut(CadenceMotion.sheetExit()) +
                    slideOutVertically(CadenceMotion.sheetExit()) { -it / 2 }
            ) {
                fypNotice?.let { msg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.16f))
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Card Deck Stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                when {
                    topCard == null && isLoading -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(color = accent, strokeWidth = 2.5.dp)
                            Text(
                                text = "Nieuwe muziek laden...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    topCard == null -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), RoundedCornerShape(28.dp))
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Geen kaarten over",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = errorMessage ?: "Tik op nieuw laden voor verse tracks afgestemd op jouw smaak.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            FlatSolidButton(onClick = { viewModel.reloadDeck(pivotFresh = true) }) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Nieuwe Mix Laden")
                            }
                        }
                    }

                    else -> {
                        val dragFrac = (abs(dragOffsetX.value) / swipeThresholdPx).coerceIn(0f, 1f)

                        if (secondCard != null) {
                            SwipeSongCard(
                                song = secondCard,
                                accentColor = accent,
                                showVideo = false,
                                sharedExoPlayer = null,
                                isBuffering = false,
                                highlightMs = 0L,
                                positionFlow = viewModel.positionMs,
                                durationFlow = viewModel.durationMs,
                                startAtBestPart = startAtBestPart,
                                swipeFraction = 0f,
                                onDownload = {},
                                onAddToPlaylist = {},
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val s = 0.94f + (0.06f * dragFrac)
                                        scaleX = s
                                        scaleY = s
                                        alpha = 0.6f + (0.4f * dragFrac)
                                    }
                            )
                        }

                        key(topCard.id) {
                            SwipeSongCard(
                                song = topCard,
                                accentColor = accent,
                                showVideo = hasActiveVideo && showVideoWhenAvailable,
                                sharedExoPlayer = sharedExoPlayer,
                                isBuffering = isBuffering,
                                highlightMs = highlightMs,
                                positionFlow = viewModel.positionMs,
                                durationFlow = viewModel.durationMs,
                                startAtBestPart = startAtBestPart,
                                swipeFraction = (dragOffsetX.value / swipeThresholdPx).coerceIn(-1f, 1f),
                                onDownload = {
                                    haptics.confirm()
                                    viewModel.downloadSong(topCard)
                                },
                                onAddToPlaylist = {
                                    haptics.tap()
                                    onAddToPlaylist(topCard)
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("discover_top_card")
                                    .graphicsLayer {
                                        translationX = dragOffsetX.value
                                        rotationZ = (dragOffsetX.value / swipeThresholdPx) * 8.5f
                                    }
                                    .pointerInput(topCard.id) {
                                        detectHorizontalDragGestures(
                                            onDragEnd = {
                                                val current = dragOffsetX.value
                                                when {
                                                    current > swipeThresholdPx -> triggerSwipe(right = true)
                                                    current < -swipeThresholdPx -> triggerSwipe(right = false)
                                                    else -> {
                                                        scope.launch {
                                                            dragOffsetX.animateTo(
                                                                targetValue = 0f,
                                                                animationSpec = spring(
                                                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                                                    stiffness = Spring.StiffnessMedium
                                                                )
                                                            )
                                                        }
                                                    }
                                                }
                                            },
                                            onDragCancel = {
                                                scope.launch {
                                                    dragOffsetX.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = spring(
                                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                                            stiffness = Spring.StiffnessMedium
                                                        )
                                                    )
                                                }
                                            },
                                            onHorizontalDrag = { _, dragAmount ->
                                                scope.launch {
                                                    dragOffsetX.snapTo(dragOffsetX.value + dragAmount)
                                                }
                                            }
                                        )
                                    }
                            )
                        }
                    }
                }
            }

            // Immediate post-right-swipe action pill: Download or Add to Playlist for the liked track
            AnimatedVisibility(
                visible = lastLikedSong != null,
                enter = fadeIn(CadenceMotion.emphasized(200)) +
                    slideInVertically(CadenceMotion.emphasized(220)) { it / 2 },
                exit = fadeOut(CadenceMotion.sheetExit()) +
                    slideOutVertically(CadenceMotion.sheetExit()) { it / 2 }
            ) {
                lastLikedSong?.let { likedTrack ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Liked: ${likedTrack.title}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        FlatOutlinedButton(
                            onClick = {
                                haptics.confirm()
                                viewModel.downloadSong(likedTrack)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("liked_banner_download_button")
                        ) {
                            when {
                                likedTrack.downloaded -> {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Saved", style = MaterialTheme.typography.labelMedium)
                                }
                                likedTrack.downloadProgress > 0f -> {
                                    CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = accent)
                                    Spacer(Modifier.width(4.dp))
                                    Text("DL", style = MaterialTheme.typography.labelMedium)
                                }
                                else -> {
                                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Download", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        FlatSolidButton(
                            onClick = {
                                haptics.tap()
                                onAddToPlaylist(likedTrack)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("liked_banner_playlist_button")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.PlaylistAdd, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Playlist", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // Bottom Tinder Transport & Quick Actions Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircleDecisionButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Skip and adapt FYP",
                    tint = Color(0xFFFF453A),
                    borderColor = Color(0xFFFF453A).copy(alpha = 0.45f),
                    enabled = topCard != null,
                    onClick = { triggerSwipe(right = false) },
                    modifier = Modifier.testTag("discover_skip_button")
                )

                TransparentIconButton(
                    onClick = {
                        topCard?.let {
                            haptics.confirm()
                            viewModel.downloadSong(it)
                        }
                    },
                    enabled = topCard != null,
                    contentColor = if (topCard?.downloaded == true) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("discover_download_button")
                ) {
                    when {
                        topCard?.downloaded == true -> Icon(Icons.Rounded.Check, contentDescription = "Downloaded")
                        (topCard?.downloadProgress ?: 0f) in 0.001f..0.12f -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = accent
                        )
                        (topCard?.downloadProgress ?: 0f) > 0.12f -> CircularProgressIndicator(
                            progress = { (topCard?.downloadProgress ?: 0f).coerceIn(0.12f, 0.99f) },
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = accent,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                        else -> Icon(Icons.Outlined.Download, contentDescription = "Download track")
                    }
                }

                SlimPlayPauseButton(
                    isPlaying = isPlaying,
                    onClick = {
                        haptics.tap()
                        viewModel.togglePlayPause()
                    },
                    size = 62.dp,
                    iconSize = 30.dp,
                    accentColor = accent,
                    modifier = Modifier.testTag("discover_play_pause_button")
                )

                TransparentIconButton(
                    onClick = {
                        topCard?.let {
                            haptics.tap()
                            onAddToPlaylist(it)
                        }
                    },
                    enabled = topCard != null,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("discover_add_playlist_button")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.PlaylistAdd, contentDescription = "Add to playlist")
                }

                CircleDecisionButton(
                    icon = Icons.Rounded.Favorite,
                    contentDescription = "Like track",
                    tint = accent,
                    borderColor = accent.copy(alpha = 0.55f),
                    enabled = topCard != null,
                    onClick = { triggerSwipe(right = true) },
                    modifier = Modifier.testTag("discover_like_button")
                )
            }
        }
    }
}

@Composable
private fun SwipeSongCard(
    song: Song,
    accentColor: Color,
    showVideo: Boolean,
    sharedExoPlayer: androidx.media3.exoplayer.ExoPlayer?,
    isBuffering: Boolean,
    highlightMs: Long,
    positionFlow: StateFlow<Long>,
    durationFlow: StateFlow<Long>,
    startAtBestPart: Boolean,
    swipeFraction: Float,
    onDownload: () -> Unit,
    onAddToPlaylist: () -> Unit,
    modifier: Modifier = Modifier
) {
    val likeAlpha = swipeFraction.coerceIn(0f, 1f)
    val skipAlpha = (-swipeFraction).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(
                width = 1.dp,
                color = when {
                    likeAlpha > 0.2f -> accentColor.copy(alpha = 0.7f)
                    skipAlpha > 0.2f -> Color(0xFFFF453A).copy(alpha = 0.7f)
                    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                },
                shape = RoundedCornerShape(28.dp)
            )
            .slimCornerAccents(accentColor = accentColor, enabled = true, length = 14.dp)
    ) {
        if (showVideo && sharedExoPlayer != null) {
            InlineVideoPlayer(
                exoPlayer = sharedExoPlayer,
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            ArtworkImage(
                artworkUrl = song.artworkUrl,
                contentDescription = "${song.title} cover",
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(28.dp),
                highRes = true
            )
        }

        // Subtle readability scrim at bottom & top
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.42f),
                        0.32f to Color.Transparent,
                        0.62f to Color.Black.copy(alpha = 0.35f),
                        1.0f to Color.Black.copy(alpha = 0.92f)
                    )
                )
        )

        // Top badges & card utility icons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val previewTagText = buildString {
                if (startAtBestPart) {
                    append("BEST PART")
                    if (highlightMs > 0L) append(" · ${formatDurationMs(highlightMs)}")
                } else {
                    append("FULL INTRO")
                }
                if (showVideo) append(" · VIDEO")
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(11.dp),
                        strokeWidth = 1.6.dp,
                        color = accentColor
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                }
                Text(
                    text = previewTagText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TransparentIconButton(
                    onClick = onDownload,
                    contentColor = if (song.downloaded) accentColor else Color.White
                ) {
                    Icon(
                        imageVector = if (song.downloaded) Icons.Rounded.Check else Icons.Outlined.Download,
                        contentDescription = "Download",
                        modifier = Modifier.size(20.dp)
                    )
                }
                TransparentIconButton(
                    onClick = onAddToPlaylist,
                    contentColor = Color.White
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.PlaylistAdd,
                        contentDescription = "Add to playlist",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Swipe Right LIKE Stamp
        if (likeAlpha > 0.08f) {
            Text(
                text = "LIKE",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = accentColor,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 24.dp, top = 70.dp)
                    .graphicsLayer {
                        alpha = likeAlpha
                        rotationZ = -14f
                    }
                    .border(2.5.dp, accentColor, RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        // Swipe Left SKIP Stamp
        if (skipAlpha > 0.08f) {
            val skipColor = Color(0xFFFF453A)
            Text(
                text = "SKIP",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = skipColor,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 24.dp, top = 70.dp)
                    .graphicsLayer {
                        alpha = skipAlpha
                        rotationZ = 14f
                    }
                    .border(2.5.dp, skipColor, RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        // Bottom Track Info + Slim Progress Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            DiscoverCardTimeline(
                positionFlow = positionFlow,
                durationFlow = durationFlow,
                accentColor = accentColor,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DiscoverCardTimeline(
    positionFlow: StateFlow<Long>,
    durationFlow: StateFlow<Long>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    val durationMs by durationFlow.collectAsStateWithLifecycle()
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SlimLineProgressBar(
            progress = progress,
            activeColor = accentColor,
            trackColor = Color.White.copy(alpha = 0.18f),
            modifier = Modifier.padding(top = 4.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatDurationMs(positionMs),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.65f)
            )
            Text(
                text = if (durationMs > 0L) formatDurationMs(durationMs) else "--:--",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.65f)
            )
        }
    }
}

@Composable
private fun DiscoverPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (active) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow
            )
            .border(
                width = 1.dp,
                color = if (active) accentColor.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun CircleDecisionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    borderColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(54.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, borderColor, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.4f),
            modifier = Modifier.size(26.dp)
        )
    }
}
