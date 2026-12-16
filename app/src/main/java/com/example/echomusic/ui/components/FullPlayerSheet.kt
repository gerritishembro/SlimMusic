package com.example.echomusic.ui.components

import android.app.Activity
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.media.audiofx.AudioEffect
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.AutoAwesome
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.echomusic.ui.theme.CadenceMotion
import com.example.echomusic.ui.theme.GlassDropdownMenu
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.theme.LocalSlimTheme
import com.example.echomusic.ui.theme.glassBackdropPanel
import com.example.echomusic.ui.theme.scrollMotionBlur
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.PI
import kotlin.math.sin

private enum class PlayerStageMode(val label: String) {
    SONG("Song"),
    VIDEO("Video"),
    FLOW("Flow")
}

@kotlin.OptIn(ExperimentalFoundationApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun FullPlayerSheet(
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    song: Song,
    isPlaying: Boolean,
    isAudioActivelyPlaying: Boolean = isPlaying,
    isBuffering: Boolean,
    positionFlow: StateFlow<Long>,
    durationFlow: StateFlow<Long>,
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
    playingFromLabel: String = "",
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
    onOpenSettings: () -> Unit = {},
    onOpenBenDance: () -> Unit = {}
) {
    BackHandler {
        if (showLyrics) onToggleLyrics(false) else onCollapse()
    }

    val sharedArtModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "player_art"),
                animatedVisibilityScope = animatedVisibilityScope
            )
        }
    } else Modifier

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

    LaunchedEffect(downloadRequested) {
        if (downloadRequested) {
            delay(4000L)
            downloadRequested = false
        }
    }

    val animatedSheetOffsetY by animateFloatAsState(
        targetValue = if (isDraggingSheet) verticalDragY.coerceAtLeast(0f) else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "sheet_vertical_offset"
    )

    val artworkScale by animateFloatAsState(
        targetValue = if (isAudioActivelyPlaying) 1f else 0.97f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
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

    val resolvedPlayingFrom = playingFromLabel.ifBlank {
        song.album.ifBlank { song.artist }
    }

    val glassPanelEnabled = slimTheme.liquidGlass
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = animatedSheetOffsetY }
            .glassBackdropPanel(accent = accent, enabled = glassPanelEnabled)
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
        color = if (glassPanelEnabled) Color.Transparent else MaterialTheme.colorScheme.background
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val glowAlpha = if (!slimTheme.pureAmoled && slimTheme.ambientGlowIntensity > 0.02f) {
                        (0.32f * slimTheme.ambientGlowIntensity).coerceIn(0.05f, 0.40f)
                    } else 0f
                    val brush = Brush.radialGradient(
                        colors = listOf(
                            slimTheme.ambientColor.copy(alpha = glowAlpha),
                            slimTheme.ambientColor.copy(alpha = glowAlpha * 0.30f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.28f),
                        radius = size.maxDimension * 0.68f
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
            val isLandscapeSplit = maxWidth > maxHeight && maxWidth >= 520.dp

            // Stitch Now Playing Header: borderless 44dp down chevron | Playing from + context | Ben in dot slot
            val topBar: @Composable () -> Unit = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val collapseInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(44.dp)
                            .tactilePress(collapseInteraction)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(
                                interactionSource = collapseInteraction,
                                indication = null,
                                role = Role.Button,
                                onClickLabel = "Minimize player"
                            ) {
                                haptics.tap()
                                onCollapse()
                            }
                            .testTag("collapse_player_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = "Minimize player",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Playing from",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = resolvedPlayingFrom,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .graphicsLayer { clip = false },
                        contentAlignment = Alignment.Center
                    ) {
                        BenTopRightBadge(
                            size = 26.dp,
                            accentColor = accent,
                            isPlaying = isAudioActivelyPlaying,
                            reportHomeAnchor = false,
                            onMascotClick = { overflowExpanded = true },
                            modifier = Modifier.testTag("player_overflow_button")
                        )

                        GlassDropdownMenu(
                            expanded = overflowExpanded,
                            onDismissRequest = { overflowExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Ben Dance Stage", color = MaterialTheme.colorScheme.onSurface) },
                                leadingIcon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = accent) },
                                onClick = {
                                    overflowExpanded = false
                                    onOpenBenDance()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (showLyrics) "Show Album Cover" else "Synced Lyrics",
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                leadingIcon = { Icon(Icons.Outlined.Lyrics, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                                onClick = {
                                    overflowExpanded = false
                                    onToggleLyrics(!showLyrics)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Flow Radio Queue (${queue.size})", color = MaterialTheme.colorScheme.onSurface) },
                                leadingIcon = { Icon(Icons.Outlined.Radio, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                                onClick = {
                                    overflowExpanded = false
                                    if (showLyrics) onToggleLyrics(false)
                                    activeMode = if (activeMode == PlayerStageMode.FLOW) PlayerStageMode.SONG else PlayerStageMode.FLOW
                                }
                            )
                            if (song.isVideo) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (activeMode == PlayerStageMode.VIDEO) "Show Album Cover" else "Watch Music Video",
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Outlined.OndemandVideo, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                                    onClick = {
                                        overflowExpanded = false
                                        if (showLyrics) onToggleLyrics(false)
                                        activeMode = if (activeMode == PlayerStageMode.VIDEO) PlayerStageMode.SONG else PlayerStageMode.VIDEO
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Sleep Timer", color = MaterialTheme.colorScheme.onSurface) },
                                leadingIcon = { Icon(Icons.Outlined.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                                onClick = {
                                    overflowExpanded = false
                                    sleepMenuExpanded = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Equalizer & Audio FX", color = MaterialTheme.colorScheme.onSurface) },
                                leadingIcon = { Icon(Icons.Outlined.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                                onClick = {
                                    overflowExpanded = false
                                    launchEqualizer()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("App & Audio Settings", color = MaterialTheme.colorScheme.onSurface) },
                                leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                                onClick = {
                                    overflowExpanded = false
                                    onCollapse()
                                    onOpenSettings()
                                }
                            )
                        }

                        GlassDropdownMenu(
                            expanded = sleepMenuExpanded,
                            onDismissRequest = { sleepMenuExpanded = false }
                        ) {
                            val timerActive = sleepTimerRemainingMs != null
                            listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "60 min").forEach { (mins, label) ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (mins == 0 && timerActive) "Cancel timer (${(sleepTimerRemainingMs ?: 0L) / 60_000L + 1}m left)" else label,
                                            color = MaterialTheme.colorScheme.onSurface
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
                }
            }

            val stageContent: @Composable (Modifier) -> Unit = { stageMod ->
                Box(
                    modifier = stageMod,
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
                            fadeIn(CadenceMotion.emphasized(240)) togetherWith
                                fadeOut(CadenceMotion.sheetExit())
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
                                        .clip(RoundedCornerShape(28.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.88f))
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(28.dp))
                                )
                            }

                            1 -> {
                                if (song.isVideo && sharedExoPlayer != null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(24.dp))
                                            .background(Color.Black)
                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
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
                                            .clip(RoundedCornerShape(24.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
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
                                        .clip(RoundedCornerShape(28.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.88f))
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(28.dp))
                                )
                            }

                            else -> {
                                val coverFraction = if (isLandscapeSplit) 1f else 0.94f
                                // Size the cover from the space that is really left above the controls,
                                // so it stays centered on tall phones with gesture navigation and
                                // never overflows toward the bottom of the screen.
                                BoxWithConstraints(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val coverSide = minOf(maxWidth * coverFraction, maxHeight)
                                    Box(
                                        modifier = Modifier
                                            .size(coverSide)
                                            .then(sharedArtModifier)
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
                                            shape = RoundedCornerShape(28.dp),
                                            highRes = true,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    scaleX = artworkScale
                                                    scaleY = artworkScale
                                                }
                                                .shadow(
                                                    elevation = 24.dp,
                                                    shape = RoundedCornerShape(28.dp),
                                                    ambientColor = slimTheme.ambientColor.copy(alpha = 0.35f),
                                                    spotColor = slimTheme.ambientColor.copy(alpha = 0.35f)
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val controlsContent: @Composable (Modifier) -> Unit = { ctrlMod ->
                Column(
                    modifier = ctrlMod,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (!playbackError.isNullOrBlank()) {
                        Text(
                            text = playbackError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }

                    // Stitch Title / Artist left + 48dp rounded-square Download & Favorite tonal buttons right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                style = if (isLandscapeSplit) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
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

                        Spacer(modifier = Modifier.width(12.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (song.sourceType == SourceType.STREAM) {
                                val isStarting = downloadRequested || (!song.downloaded && song.downloadProgress in 0.001f..0.12f)
                                val isDownloading = !song.downloaded && song.downloadProgress > 0.12f
                                val dlInteraction = remember { MutableInteractionSource() }
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(48.dp)
                                        .tactilePress(dlInteraction)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (song.downloaded) MaterialTheme.colorScheme.secondaryContainer
                                            else MaterialTheme.colorScheme.surfaceContainerHigh
                                        )
                                        .clickable(
                                            interactionSource = dlInteraction,
                                            indication = null,
                                            role = Role.Button,
                                            onClickLabel = "Download offline"
                                        ) {
                                            if (!song.downloaded && !isStarting && !isDownloading) {
                                                downloadRequested = true
                                            }
                                            haptics.confirm()
                                            onToggleDownload()
                                        }
                                        .testTag("player_download_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    when {
                                        song.downloaded -> Icon(
                                            imageVector = Icons.Outlined.CheckCircle,
                                            contentDescription = "Downloaded offline",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        isStarting -> CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = accent
                                        )
                                        isDownloading -> CircularProgressIndicator(
                                            progress = { song.downloadProgress.coerceIn(0.12f, 0.99f) },
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = accent,
                                            trackColor = MaterialTheme.colorScheme.surfaceContainerLow
                                        )
                                        else -> Icon(
                                            imageVector = Icons.Outlined.Download,
                                            contentDescription = "Download offline",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }

                            val likeInteraction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(48.dp)
                                    .tactilePress(likeInteraction)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (song.liked) MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh
                                    )
                                    .clickable(
                                        interactionSource = likeInteraction,
                                        indication = null,
                                        role = Role.Button,
                                        onClickLabel = if (song.liked) "Unlike" else "Like"
                                    ) {
                                        haptics.confirm()
                                        onToggleLike()
                                    }
                                    .testTag("player_like_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (song.liked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = if (song.liked) "Unlike" else "Like",
                                    tint = if (song.liked) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(if (isLandscapeSplit) 10.dp else 16.dp))

                    // Squiggly Progress Bar + Spline Sans Mono Timestamps
                    FullPlayerTimelineSection(
                        positionFlow = positionFlow,
                        durationFlow = durationFlow,
                        isPlaying = isAudioActivelyPlaying,
                        accentColor = accent,
                        onSeekTo = onSeekTo,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(if (isLandscapeSplit) 10.dp else 18.dp))

                    // Main Transport Row: Shuffle | Connected [Back 56x56 | Play/Pause 80x80 | Next 56x56] | Repeat
                    val prevShape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 8.dp, bottomEnd = 8.dp)
                    val nextShape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 20.dp, bottomEnd = 20.dp)
                    val playHeight = if (isLandscapeSplit) 64.dp else 80.dp
                    val playWidth = if (isLandscapeSplit) 64.dp else 80.dp
                    val sideWidth = if (isLandscapeSplit) 48.dp else 56.dp
                    val sideHeight = if (isLandscapeSplit) 50.dp else 56.dp

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val shuffleInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .tactilePress(shuffleInteraction)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (shuffleEnabled) MaterialTheme.colorScheme.secondaryContainer
                                    else Color.Transparent
                                )
                                .clickable(
                                    interactionSource = shuffleInteraction,
                                    indication = null,
                                    role = Role.Button,
                                    onClickLabel = "Shuffle"
                                ) {
                                    haptics.tick()
                                    onToggleShuffle()
                                }
                                .testTag("player_shuffle_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shuffle,
                                contentDescription = "Shuffle",
                                tint = if (shuffleEnabled) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val prevInteraction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(width = sideWidth, height = sideHeight)
                                    .tactilePress(prevInteraction)
                                    .clip(prevShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable(
                                        interactionSource = prevInteraction,
                                        indication = null,
                                        role = Role.Button,
                                        onClickLabel = "Previous track"
                                    ) {
                                        haptics.tap()
                                        onSkipPrevious()
                                    }
                                    .testTag("player_previous_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipPrevious,
                                    contentDescription = "Previous track",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(30.dp)
                                )
                            }

                            SlimPlayPauseButton(
                                isPlaying = isPlaying,
                                onClick = onTogglePlayPause,
                                size = playWidth,
                                iconSize = 36.dp,
                                accentColor = accent,
                                shape = RoundedCornerShape(20.dp),
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier
                                    .height(playHeight)
                                    .width(playWidth)
                                    .testTag("player_play_pause_button")
                            )

                            val nextInteraction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(width = sideWidth, height = sideHeight)
                                    .tactilePress(nextInteraction)
                                    .clip(nextShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable(
                                        interactionSource = nextInteraction,
                                        indication = null,
                                        role = Role.Button,
                                        onClickLabel = "Next track"
                                    ) {
                                        haptics.tap()
                                        onSkipNext()
                                    }
                                    .testTag("player_next_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = "Next track",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }

                        val repeatActive = repeatMode != Player.REPEAT_MODE_OFF
                        val repeatInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .tactilePress(repeatInteraction)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (repeatActive) MaterialTheme.colorScheme.secondaryContainer
                                    else Color.Transparent
                                )
                                .clickable(
                                    interactionSource = repeatInteraction,
                                    indication = null,
                                    role = Role.Button,
                                    onClickLabel = "Repeat mode"
                                ) {
                                    haptics.tick()
                                    onCycleRepeat()
                                }
                                .testTag("player_repeat_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat,
                                contentDescription = "Repeat mode",
                                tint = if (repeatActive) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(if (isLandscapeSplit) 10.dp else 18.dp))

                    // Stitch Bottom Utility Row: strictly Order · Playlist centered
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerUtilityPillButton(
                            icon = Icons.AutoMirrored.Outlined.QueueMusic,
                            label = "Order",
                            selected = false,
                            onClick = {
                                haptics.tap()
                                onOpenQueue()
                            },
                            modifier = Modifier.testTag("player_queue_button")
                        )

                        PlayerUtilityPillButton(
                            icon = Icons.AutoMirrored.Outlined.PlaylistAdd,
                            label = "Playlist",
                            selected = false,
                            onClick = {
                                haptics.tap()
                                onOpenAddToPlaylist()
                            },
                            modifier = Modifier.testTag("player_add_playlist_button")
                        )
                    }
                }
            }

            if (isLandscapeSplit) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 10.dp)
                ) {
                    topBar()
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        stageContent(
                            Modifier
                                .weight(0.95f)
                                .fillMaxSize()
                        )
                        controlsContent(
                            Modifier
                                .weight(1.05f)
                                .fillMaxSize()
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .align(Alignment.Center)
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    topBar()
                    Spacer(modifier = Modifier.height(16.dp))
                    stageContent(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    controlsContent(Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun PlayerUtilityPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = CadenceMotion.emphasized(200),
        label = "utility_bg_$label"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = CadenceMotion.emphasized(200),
        label = "utility_fg_$label"
    )

    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .tactileClickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fg,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
private fun SquigglyScrubber(
    progress: Float,
    isPlaying: Boolean,
    accentColor: Color,
    onScrubStart: () -> Unit,
    onScrubMove: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var dragging by remember { mutableStateOf(false) }
    var latestFrac by remember { mutableFloatStateOf(progress.coerceIn(0f, 1f)) }
    val clamped = progress.coerceIn(0f, 1f)

    val amplitudeFactor by animateFloatAsState(
        targetValue = when {
            dragging -> 0.50f
            isPlaying -> 1f
            else -> 0.34f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "squiggle_amp"
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (dragging) 22.dp else 18.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "scrubber_thumb_h"
    )

    var wavePhase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying, dragging) {
        if (!isPlaying && !dragging) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (lastNanos == 0L) 0.016f
                else ((now - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = now
                val speed = if (isPlaying) 3.8f else 0.9f
                wavePhase = (wavePhase + dt * speed) % (2f * PI.toFloat())
            }
        }
    }

    val trackUnplayed = MaterialTheme.colorScheme.outlineVariant

    Canvas(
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
            }
    ) {
        val w = size.width
        val centerY = size.height * 0.5f
        val thumbW = 5.dp.toPx()
        val thumbH = thumbHeight.toPx()
        val pad = thumbW * 0.5f
        val usableW = (w - pad * 2f).coerceAtLeast(1f)
        val thumbX = pad + usableW * clamped

        // Unplayed straight track to the right of the pill thumb
        if (thumbX + pad < w) {
            drawLine(
                color = trackUnplayed.copy(alpha = 0.65f),
                start = Offset(thumbX + pad, centerY),
                end = Offset(w, centerY),
                strokeWidth = 3.2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Played squiggly sine path up to the thumb
        val playedEnd = (thumbX - pad).coerceAtLeast(0f)
        if (playedEnd > 2f) {
            val wavelength = 36.dp.toPx()
            val maxAmp = 3.3.dp.toPx() * amplitudeFactor
            val path = Path().apply {
                val step = 2.5.dp.toPx()
                var x = 0f
                val y0 = centerY + sin(wavePhase) * maxAmp * 0.25f
                moveTo(0f, y0)
                while (x < playedEnd) {
                    x = (x + step).coerceAtMost(playedEnd)
                    val endFade = ((playedEnd - x) / 10.dp.toPx()).coerceIn(0f, 1f)
                    val startFade = (x / 8.dp.toPx()).coerceIn(0f, 1f)
                    val angle = (x / wavelength) * 2f * PI.toFloat() - wavePhase
                    val y = centerY + sin(angle) * maxAmp * endFade * startFade
                    lineTo(x, y)
                }
            }
            drawPath(
                path = path,
                color = accentColor,
                style = Stroke(width = 3.4.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // Stitch vertical rounded pill scrubber thumb
        drawRoundRect(
            color = accentColor,
            topLeft = Offset(thumbX - thumbW * 0.5f, centerY - thumbH * 0.5f),
            size = Size(thumbW, thumbH),
            cornerRadius = CornerRadius(thumbW * 0.5f, thumbW * 0.5f)
        )
    }
}

@Composable
private fun FullPlayerTimelineSection(
    positionFlow: StateFlow<Long>,
    durationFlow: StateFlow<Long>,
    isPlaying: Boolean,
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

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SquigglyScrubber(
            progress = sliderValue,
            isPlaying = isPlaying,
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
    val flowListState = rememberLazyListState()
    Column(
        modifier = modifier.padding(16.dp),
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
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenLyrics)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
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
                state = flowListState,
                modifier = Modifier
                    .fillMaxSize()
                    .scrollMotionBlur(flowListState),
                contentPadding = PaddingValues(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(
                    items = queue,
                    key = { idx, item -> "${idx}_${item.id}" },
                    contentType = { _, _ -> "flow_queue_item" }
                ) { idx, item ->
                    val isCurrent = idx == currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isCurrent) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f)
                            )
                            .tactileClickable { onSelectQueueIndex(idx) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ArtworkImage(
                            artworkUrl = item.artworkUrl,
                            contentDescription = item.title,
                            modifier = Modifier.size(40.dp),
                            shape = RoundedCornerShape(8.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isCurrent) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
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
