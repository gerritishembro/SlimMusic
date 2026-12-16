package com.example.echomusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import com.example.echomusic.domain.model.upgradeArtworkUrl
import com.example.echomusic.ui.theme.HairlineBorder

@Composable
fun ArtworkImage(
    artworkUrl: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    highRes: Boolean = false
) {
    val context = LocalContext.current
    val highResUrl = remember(artworkUrl) { upgradeArtworkUrl(artworkUrl) }
    val isYtLetterboxThumb = remember(highResUrl) {
        highResUrl != null && (
            highResUrl.contains("i.ytimg.com/vi/", ignoreCase = true) ||
                highResUrl.contains("img.youtube.com/vi/", ignoreCase = true)
            )
    }
    val request = remember(highResUrl, highRes, context) {
        highResUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .apply {
                    if (!highRes) {
                        size(192)
                    } else {
                        size(512)
                    }
                    crossfade(120)
                }
                .allowHardware(true)
                .precision(Precision.INEXACT)
                .build()
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, HairlineBorder, shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxSize(0.42f)
        )
        if (request != null) {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                filterQuality = if (highRes) FilterQuality.High else FilterQuality.Low,
                modifier = if (isYtLetterboxThumb) {
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.35f
                            scaleY = 1.35f
                        }
                } else {
                    Modifier.fillMaxSize()
                }
            )
        }
    }
}

fun formatDurationMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
