package com.example.echomusic.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.echomusic.domain.model.Song
import com.example.echomusic.ui.theme.DockGlassSurface
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.theme.LocalSlimTheme
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MiniPlayer(
    song: Song,
    isPlaying: Boolean,
    isBuffering: Boolean,
    positionFlow: StateFlow<Long>,
    durationFlow: StateFlow<Long>,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onOpenLyrics: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberAppHaptics()
    val slimTheme = LocalSlimTheme.current
    val accent = MaterialTheme.colorScheme.primary
    var horizontalDragTotal by remember { mutableFloatStateOf(0f) }
    var verticalDragTotal by remember { mutableFloatStateOf(0f) }
    val glassBg = lerp(DockGlassSurface, slimTheme.ambientColor, if (slimTheme.pureAmoled) 0.03f else 0.08f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(glassBg)
            .border(1.dp, HairlineBorder, RoundedCornerShape(18.dp))
            .slimCornerAccents(accentColor = accent, enabled = true, length = 8.dp)
            .pointerInput(song.id) {
                detectHorizontalDragGestures(
                    onDragStart = { horizontalDragTotal = 0f },
                    onHorizontalDrag = { _, dragAmount -> horizontalDragTotal += dragAmount },
                    onDragEnd = {
                        if (horizontalDragTotal < -90f) {
                            haptics.tap()
                            onSkipNext()
                        } else if (horizontalDragTotal > 90f) {
                            haptics.tap()
                            onSkipPrevious()
                        }
                        horizontalDragTotal = 0f
                    }
                )
            }
            .pointerInput(song.id) {
                detectVerticalDragGestures(
                    onDragStart = { verticalDragTotal = 0f },
                    onVerticalDrag = { _, dragAmount -> verticalDragTotal += dragAmount },
                    onDragEnd = {
                        if (verticalDragTotal < -60f) {
                            haptics.tap()
                            onExpand()
                        }
                        verticalDragTotal = 0f
                    }
                )
            }
            .tactileClickable(onClick = onExpand)
            .testTag("mini_player")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ArtworkImage(
                artworkUrl = song.artworkUrl,
                contentDescription = "${song.title} album art",
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(10.dp),
                highRes = false
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee()
                )
            }

            TransparentIconButton(
                onClick = onOpenLyrics,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("mini_player_lyrics")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lyrics,
                    contentDescription = "View lyrics",
                    modifier = Modifier.size(20.dp)
                )
            }

            SlimPlayPauseButton(
                isPlaying = isPlaying,
                onClick = onTogglePlayPause,
                size = 40.dp,
                iconSize = 20.dp,
                accentColor = accent,
                modifier = Modifier.testTag("mini_player_play_pause")
            )

            TransparentIconButton(
                onClick = onSkipNext,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("mini_player_next")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next track",
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        MiniPlayerProgressSection(
            positionFlow = positionFlow,
            durationFlow = durationFlow,
            accentColor = accent
        )
    }
}

@Composable
private fun MiniPlayerProgressSection(
    positionFlow: StateFlow<Long>,
    durationFlow: StateFlow<Long>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    val durationMs by durationFlow.collectAsStateWithLifecycle()
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    SlimLineProgressBar(
        progress = progress,
        activeColor = accentColor,
        trackColor = Color.White.copy(alpha = 0.08f),
        modifier = modifier
    )
}
