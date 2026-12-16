package com.example.echomusic.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.echomusic.domain.model.Song
import com.example.echomusic.ui.theme.LocalSlimTheme
import com.example.echomusic.ui.theme.liquidGlass
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalFoundationApi::class, ExperimentalSharedTransitionApi::class)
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
    onOpenLyrics: () -> Unit = {},
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val haptics = rememberAppHaptics()
    val accent = MaterialTheme.colorScheme.primary
    val glassEnabled = LocalSlimTheme.current.liquidGlass
    var horizontalDragTotal by remember { mutableFloatStateOf(0f) }
    var verticalDragTotal by remember { mutableFloatStateOf(0f) }

    val glassFloatSpring = spring<Float>(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow)
    val glassColorSpring = spring<Color>(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow)
    val glassProgress by animateFloatAsState(
        targetValue = if (glassEnabled) 1f else 0f,
        animationSpec = glassFloatSpring,
        label = "liquid_glass_progress"
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (glassEnabled) 26.dp else 20.dp,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "liquid_glass_corner"
    )
    val baseContainer by animateColorAsState(
        targetValue = if (glassEnabled) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = glassColorSpring,
        label = "mini_player_base"
    )
    val hairlineColor by animateColorAsState(
        targetValue = if (glassEnabled) Color.Transparent else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = glassColorSpring,
        label = "mini_player_hairline"
    )
    val transportButtonColor by animateColorAsState(
        targetValue = if (glassEnabled) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = glassColorSpring,
        label = "mini_player_transport"
    )
    val cardShape = RoundedCornerShape(cornerRadius)
    val surfaceModifier = Modifier
        .liquidGlass(
            shape = cardShape,
            accent = accent,
            enabled = true,
            progress = { glassProgress }
        )
        .clip(cardShape)
        .background(baseContainer)
        .border(1.dp, hairlineColor, cardShape)
    val prevShape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp, topEnd = 8.dp, bottomEnd = 8.dp)
    val nextShape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 16.dp, bottomEnd = 16.dp)

    val sharedArtModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "player_art"),
                animatedVisibilityScope = animatedVisibilityScope
            )
        }
    } else Modifier

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .then(surfaceModifier)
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
            .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
            .testTag("mini_player"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArtworkImage(
            artworkUrl = song.artworkUrl,
            contentDescription = "${song.title} album art",
            modifier = Modifier
                .size(48.dp)
                .then(sharedArtModifier),
            shape = RoundedCornerShape(8.dp),
            highRes = false
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.basicMarquee()
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.basicMarquee()
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Stitch connected 3-button transport cluster: [Prev 36x40 | Play 40x40 | Next 36x40]
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val prevInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 40.dp)
                    .tactilePress(prevInteraction)
                    .clip(prevShape)
                    .background(transportButtonColor)
                    .clickable(
                        interactionSource = prevInteraction,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "Previous track"
                    ) {
                        haptics.tap()
                        onSkipPrevious()
                    }
                    .testTag("mini_player_prev"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous track",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }

            SlimPlayPauseButton(
                isPlaying = isPlaying,
                onClick = onTogglePlayPause,
                size = 40.dp,
                iconSize = 20.dp,
                accentColor = accent,
                shape = RoundedCornerShape(16.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("mini_player_play_pause")
            )

            val nextInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 40.dp)
                    .tactilePress(nextInteraction)
                    .clip(nextShape)
                    .background(transportButtonColor)
                    .clickable(
                        interactionSource = nextInteraction,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "Next track"
                    ) {
                        haptics.tap()
                        onSkipNext()
                    }
                    .testTag("mini_player_next"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next track",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
