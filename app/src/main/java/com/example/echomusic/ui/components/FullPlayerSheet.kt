package com.example.echomusic.ui.components

import android.app.Activity
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.media.audiofx.AudioEffect
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.echomusic.domain.model.LyricsResult
import com.example.echomusic.domain.model.Song
import com.example.echomusic.domain.model.SourceType
import com.example.echomusic.domain.model.UiState
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.theme.LocalSlimTheme
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

private enum class PlayerStageMode(val label: String) {
    SONG("Song"),
    VIDEO("Video"),
    FLOW("Flow")
}

@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
fun FullPlayerSheet(
    song: Song,
    isPlaying: Boolean,
    isBuffering: Boolean,
    positionFlow: kotlinx.coroutines.flow.StateFlow<Long>,
    durationFlow: kotlinx.coroutines.flow.StateFlow<Long>,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    lyricsState: UiState<LyricsResult>,
    activeLyricIndex: Int,
    playbackError: String?,
    queue: List<Song> = emptyList(),
    currentIndex: Int = -1,
    showLyrics: Boolean,
    autoPlayVideo: Boolean = true,
    audioSessionId: Int = 0,
    sleepTimerRemainingMs: Long? = null,
    sharedExoPlayer: ExoPlayer? = null,
    onToggleLyrics: (Boolean) -> Unit,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleDownload: () -> Unit,
    onOpenQueue: () -> Unit,
    onSelectQueueIndex: (Int) -> Unit = {},
    onOpenAddToPlaylist: () -> Unit,
    onSetSleepTimer: (Int) -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    BackHandler {
        if (showLyrics) onToggleLyrics(false) else onCollapse()
    }

    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    val slimTheme = LocalSlimTheme.current
    val accent = MaterialTheme.colorScheme.primary

    var activeMode by remember(song.id) {
        mutableStateOf(
            if (song.isVideo && autoPlayVideo) PlayerStageMode.VIDEO else PlayerStageMode.SONG
        )
    }
    var swipeDragTotal by remember { mutableFloatStateOf(0f) }
    var verticalDragY by remember { mutableFloatStateOf(0f) }
    var isDraggingSheet by remember { mutableStateOf(false) }
    var downloadRequested by remember(song.id) { mutableStateOf(false) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var sleepMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(song.downloaded, song.downloadProgress) {
        if (song.downloaded || song.downloadProgress > 0f) {
            downloadRequested = false
        }
    }

    val animatedSheetOffsetY by animateFloatAsState(
        targetValue = if (isDraggingSheet) verticalDragY.coerceAtLeast(0f) else 0f,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "sheet_vertical_offset"
    )

    val artworkScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.96f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "art_scale"
    )

    val launchEqualizer: () -> Unit = remember(context, audioSessionId) {
        {
            val eqIntent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val resolved = eqIntent.resolveActivity(context.packageManager)
            if (resolved != null) {
                runCatching { context.startActivity(eqIntent) }
            } else {
                Toast.makeText(context, "System equalizer unavailable on this device", Toast.LENGTH_SHORT).show()
            }
            Unit
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = animatedSheetOffsetY }
            .pointerInput(song.id) {
                detectVerticalDragGestures(
                    onDragStart = {
                        isDraggingSheet = true
                        verticalDragY = 0f
                    },
                    onVerticalDrag = { _, dragAmount ->
                        verticalDragY = (verticalDragY + dragAmount).coerceAtLeast(0f)
                    },
                    onDragEnd = {
                        val dragged = verticalDragY
                        isDraggingSheet = false
                        verticalDragY = 0f
                        if (dragged > 150f) {
                            haptics.tap()
                            onCollapse()
                        }
                    },
                    onDragCancel = {
                        isDraggingSheet = false
                        verticalDragY = 0f
                    }
                )
            }
            .testTag("full_player_sheet"),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val glowAlpha = if (!slimTheme.pureAmoled && slimTheme.ambientGlowIntensity > 0.02f) {
                        (0.34f * slimTheme.ambientGlowIntensity).coerceIn(0.05f, 0.42f)
                    } else 0f
                    val brush = Brush.radialGradient(
                        colors = listOf(
                            slimTheme.ambientColor.copy(alpha = glowAlpha),
                            slimTheme.ambientColor.copy(alpha = glowAlpha * 0.35f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.28f),
                        radius = size.maxDimension * 0.65f
                    )
                    onDrawBehind {
                        if (glowAlpha > 0f) {
                            drawRect(brush = brush)
                        }
                    }
                }
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .align(Alignment.Center)
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Drag indicator pill
                Box(
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .width(34.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.26f))
                )

                // Top Bar: Borderless Collapse + Centered Mode Switcher Pills + Borderless Overflow
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TransparentIconButton(
                        onClick = onCollapse,
                        modifier = Modifier.testTag("collapse_player_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = "Minimize player",
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    // Centered mode switcher pills: Song · Video · Flow
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(0.8.dp, HairlineBorder, RoundedCornerShape(14.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerStageMode.entries.forEach { mode ->
                            val selected = !showLyrics && activeMode == mode
                            val pillBg by animateColorAsState(
                                targetValue = if (selected) accent.copy(alpha = 0.24f) else Color.Transparent,
                                animationSpec = tween(160),
                                label = "mode_pill_bg"
                            )
                            val textColor by animateColorAsState(
                                targetValue = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                animationSpec = tween(160),
                                label = "mode_pill_text"
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(pillBg)
                                    .then(
                                        if (selected) Modifier.border(0.8.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(11.dp))
                                        else Modifier
                                    )
                                    .clickable {
                                        haptics.tap()
                                        if (showLyrics) onToggleLyrics(false)
                                        activeMode = mode
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .let { mod ->
                                        if (mode == PlayerStageMode.VIDEO) mod.testTag("toggle_video_button") else mod
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = textColor
                                )
                            }
                        }
                    }

                    Box {
                        TransparentIconButton(
                            onClick = { overflowExpanded = true },
                            modifier = Modifier.testTag("player_overflow_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "Player options",
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = overflowExpanded,
                            onDismissRequest = { overflowExpanded = false },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            DropdownMenuItem(
                                text = { Text("Add to playlist") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.PlaylistAdd, contentDescription = null) },
                                onClick = {
                                    overflowExpanded = false
                                    onOpenAddToPlaylist()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Open queue (${queue.size})") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.QueueMusic, contentDescription = null) },
                                onClick = {
                                    overflowExpanded = false
                                    onOpenQueue()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Equalizer & Audio FX") },
                                leadingIcon = { Icon(Icons.Outlined.GraphicEq, contentDescription = null) },
                                onClick = {
                                    overflowExpanded = false
                                    launchEqualizer()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("App & Audio Settings") },
                                leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                                onClick = {
                                    overflowExpanded = false
                                    onCollapse()
                                    onOpenSettings()
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Stage: Artwork / Video / Flow / Synced Lyrics
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val stageKey = when {
                        showLyrics -> 3
                        activeMode == PlayerStageMode.VIDEO -> 1
                        activeMode == PlayerStageMode.FLOW -> 2
                        else -> 0
                    }

                    AnimatedContent(
                        targetState = stageKey,
                        transitionSpec = {
                            fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith
                                fadeOut(tween(140, easing = FastOutSlowInEasing))
                        },
                        label = "player_stage"
                    ) { mode ->
                        when (mode) {
                            3 -> {
                                SyncedLyricsView(
                                    lyricsState = lyricsState,
                                    activeLineIndex = activeLyricIndex,
                                    onSeekToLine = { ts ->
                                        haptics.tick()
                                        onSeekTo(ts)
                                    },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f))
                                        .border(1.dp, HairlineBorder, RoundedCornerShape(20.dp))
                                )
                            }

                            1 -> {
                                if (song.isVideo && sharedExoPlayer != null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(Color.Black)
                                            .border(1.dp, HairlineBorder, RoundedCornerShape(20.dp))
                                            .testTag("video_player_surface"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        InlineVideoPlayer(
                                            exoPlayer = sharedExoPlayer,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (isBuffering) {
                                            CircularProgressIndicator(
                                                color = accent,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(26.dp)
                                            )
                                        }
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f))
                                            .border(1.dp, HairlineBorder, RoundedCornerShape(20.dp))
                                            .padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.OndemandVideo,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = "Audio-only stream",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Search in the Videos filter to play music videos.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }

                            2 -> {
                                FlowRadioStage(
                                    queue = queue,
                                    currentIndex = currentIndex,
                                    accentColor = accent,
                                    onSelectQueueIndex = onSelectQueueIndex,
                                    onOpenLyrics = { onToggleLyrics(true) },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f))
                                        .border(1.dp, HairlineBorder, RoundedCornerShape(20.dp))
                                )
                            }

                            else -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.88f)
                                        .aspectRatio(1f)
                                        .pointerInput(song.id) {
                                            detectHorizontalDragGestures(
                                                onDragStart = { swipeDragTotal = 0f },
                                                onHorizontalDrag = { _, dragAmount -> swipeDragTotal += dragAmount },
                                                onDragEnd = {
                                                    if (swipeDragTotal < -95f) {
                                                        haptics.tap()
                                                        onSkipNext()
                                                    } else if (swipeDragTotal > 95f) {
                                                        haptics.tap()
                                                        onSkipPrevious()
                                                    }
                                                    swipeDragTotal = 0f
                                                }
                                            )
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    ArtworkImage(
                                        artworkUrl = song.artworkUrl,
                                        contentDescription = "${song.title} album art",
                                        shape = RoundedCornerShape(20.dp),
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                scaleX = artworkScale
                                                scaleY = artworkScale
                                            }
                                            .shadow(
                                                elevation = 20.dp,
                                                shape = RoundedCornerShape(20.dp),
                                                ambientColor = slimTheme.ambientColor.copy(alpha = 0.35f),
                                                spotColor = slimTheme.ambientColor.copy(alpha = 0.35f)
                                            )
                                            .slimCornerAccents(accentColor = accent, enabled = true, length = 14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (!playbackError.isNullOrBlank()) {
                    Text(
                        text = playbackError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Title, Artist & Borderless Transparent Action Icons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.basicMarquee()
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    TransparentIconButton(
                        onClick = onOpenAddToPlaylist,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("player_add_playlist_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.PlaylistAdd,
                            contentDescription = "Add to playlist",
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    TransparentIconButton(
                        onClick = onToggleLike,
                        contentColor = if (song.liked) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("player_like_button")
                    ) {
                        Icon(
                            imageVector = if (song.liked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = if (song.liked) "Unlike" else "Like",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                FullPlayerTimelineSection(
                    positionFlow = positionFlow,
                    durationFlow = durationFlow,
                    accentColor = accent,
                    onSeekTo = onSeekTo,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Transport Row: Borderless Shuffle/Prev/Next/Repeat + Signature Chamfered SlimPlayPauseButton
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TransparentIconButton(
                        onClick = onToggleShuffle,
                        contentColor = if (shuffleEnabled) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("player_shuffle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shuffle,
                            contentDescription = "Shuffle",
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    TransparentIconButton(
                        onClick = onSkipPrevious,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("player_previous_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous track",
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    // Signature SlimMusic octagonal play/pause badge (NO spinner on seek/skip!)
                    SlimPlayPauseButton(
                        isPlaying = isPlaying,
                        onClick = onTogglePlayPause,
                        size = 68.dp,
                        iconSize = 32.dp,
                        accentColor = accent,
                        modifier = Modifier.testTag("player_play_pause_button")
                    )

                    TransparentIconButton(
                        onClick = onSkipNext,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("player_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next track",
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    TransparentIconButton(
                        onClick = onCycleRepeat,
                        contentColor = if (repeatMode != Player.REPEAT_MODE_OFF) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("player_repeat_button")
                    ) {
                        Icon(
                            imageVector = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat,
                            contentDescription = "Repeat mode",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Borderless Utility Row: Lyrics · Queue · Sleep Timer · Equalizer · Download
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TransparentIconButton(
                        onClick = { onToggleLyrics(!showLyrics) },
                        contentColor = if (showLyrics) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("toggle_lyrics_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lyrics,
                            contentDescription = "Lyrics",
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    TransparentIconButton(
                        onClick = onOpenQueue,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("player_queue_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                            contentDescription = "Queue",
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    Box {
                        val timerActive = sleepTimerRemainingMs != null
                        TransparentIconButton(
                            onClick = { sleepMenuExpanded = true },
                            contentColor = if (timerActive) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("player_sleep_timer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Bedtime,
                                contentDescription = "Sleep timer",
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = sleepMenuExpanded,
                            onDismissRequest = { sleepMenuExpanded = false },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "60 min").forEach { (mins, label) ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (mins == 0 && timerActive) "Cancel timer (${(sleepTimerRemainingMs ?: 0L) / 60_000L + 1}m left)"
                                            else label
                                        )
                                    },
                                    onClick = {
                                        haptics.tap()
                                        sleepMenuExpanded = false
                                        onSetSleepTimer(mins)
                                    }
                                )
                            }
                        }
                    }

                    TransparentIconButton(
                        onClick = launchEqualizer,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("player_equalizer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GraphicEq,
                            contentDescription = "Equalizer",
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    if (song.sourceType == SourceType.STREAM) {
                        val isStarting = downloadRequested || (!song.downloaded && song.downloadProgress in 0.01f..0.08f)
                        val isDownloading = !song.downloaded && song.downloadProgress > 0.08f
                        TransparentIconButton(
                            onClick = {
                                if (!song.downloaded && !isStarting && !isDownloading) {
                                    downloadRequested = true
                                }
                                haptics.confirm()
                                onToggleDownload()
                            },
                            contentColor = if (song.downloaded) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("player_download_button")
                        ) {
                            when {
                                song.downloaded -> Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = "Downloaded offline",
                                    modifier = Modifier.size(21.dp)
                                )
                                isStarting -> CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = accent
                                )
                                isDownloading -> CircularProgressIndicator(
                                    progress = { song.downloadProgress },
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = accent,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                                else -> Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = "Download offline",
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlimScrubber(
    progress: Float,
    accentColor: Color,
    onScrubStart: () -> Unit,
    onScrubMove: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var dragging by remember { mutableStateOf(false) }
    var latestFrac by remember { mutableFloatStateOf(progress.coerceIn(0f, 1f)) }
    val clamped = progress.coerceIn(0f, 1f)
    val thumbSize by animateDpAsState(
        targetValue = if (dragging) 14.dp else 10.dp,
        animationSpec = tween(100),
        label = "scrubber_thumb"
    )
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    onScrubEnd(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        latestFrac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        onScrubStart()
                        onScrubMove(latestFrac)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        latestFrac = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        onScrubMove(latestFrac)
                    },
                    onDragEnd = {
                        dragging = false
                        onScrubEnd(latestFrac)
                    },
                    onDragCancel = {
                        dragging = false
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val totalPx = with(density) { maxWidth.toPx() }
        val thumbHalfPx = with(density) { (thumbSize / 2).toPx() }
        val thumbOffsetX = ((totalPx - thumbHalfPx * 2f) * clamped).roundToInt().coerceAtLeast(0)

        SlimLineProgressBar(
            progress = clamped,
            activeColor = accentColor,
            trackColor = Color.White.copy(alpha = 0.14f)
        )

        Box(
            modifier = Modifier
                .graphicsLayer { translationX = thumbOffsetX.toFloat() }
                .size(thumbSize)
                .clip(CircleShape)
                .background(accentColor)
                .border(1.dp, Color.White.copy(alpha = 0.75f), CircleShape)
        )
    }
}

@Composable
private fun FullPlayerTimelineSection(
    positionFlow: StateFlow<Long>,
    durationFlow: StateFlow<Long>,
    accentColor: Color,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberAppHaptics()
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    val durationMs by durationFlow.collectAsStateWithLifecycle()

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubProgress by remember { mutableFloatStateOf(0f) }

    val actualProgress = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val sliderValue = if (isScrubbing) scrubProgress else actualProgress
    val displayPosMs = if (isScrubbing) (scrubProgress * durationMs).toLong() else positionMs

    Column(modifier = modifier) {
        SlimScrubber(
            progress = sliderValue,
            accentColor = accentColor,
            onScrubStart = {
                haptics.tick()
                isScrubbing = true
            },
            onScrubMove = { p ->
                isScrubbing = true
                scrubProgress = p
            },
            onScrubEnd = { p ->
                haptics.tap()
                onSeekTo((p * durationMs).toLong())
                isScrubbing = false
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("player_seekbar")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatDurationMs(displayPosMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = formatDurationMs(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FlowRadioStage(
    queue: List<Song>,
    currentIndex: Int,
    accentColor: Color,
    onSelectQueueIndex: (Int) -> Unit,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Radio,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Up Next Flow",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "Lyrics",
                style = MaterialTheme.typography.labelLarge,
                color = accentColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenLyrics)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        HairlineDivider()

        if (queue.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Queue more tracks to build a continuous flow",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(queue, key = { idx, item -> "${idx}_${item.id}" }) { idx, item ->
                    val isCurrent = idx == currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isCurrent) accentColor.copy(alpha = 0.14f) else Color.Transparent)
                            .tactileClickable { onSelectQueueIndex(idx) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ArtworkImage(
                            artworkUrl = item.artworkUrl,
                            contentDescription = item.title,
                            modifier = Modifier.size(38.dp),
                            shape = RoundedCornerShape(7.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isCurrent) accentColor else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.artist,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isCurrent) {
                            Icon(
                                imageVector = Icons.Outlined.GraphicEq,
                                contentDescription = "Now playing",
                                tint = accentColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun InlineVideoPlayer(
    exoPlayer: ExoPlayer?,
    modifier: Modifier = Modifier,
    resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT
) {
    val context = LocalContext.current
    val playerView = remember(context) {
        PlayerView(context).apply {
            useController = false
            this.resizeMode = resizeMode
            setBackgroundColor(AndroidColor.BLACK)
        }
    }
    DisposableEffect(playerView, exoPlayer, resizeMode) {
        playerView.resizeMode = resizeMode
        playerView.player = exoPlayer
        onDispose {
            playerView.player = null
        }
    }
    AndroidView(
        factory = { playerView },
        update = { view ->
            if (view.resizeMode != resizeMode) {
                view.resizeMode = resizeMode
            }
            if (view.player !== exoPlayer) {
                view.player = exoPlayer
            }
        },
        modifier = modifier
    )
}
