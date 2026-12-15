package com.example.echomusic.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Lazily reveals list rows in chunks while the user scrolls, so very large lists (liked songs,
 * downloads, local files, long playlists) only compose and draw the visible part plus a small
 * look-ahead. Returns how many items of [totalCount] should be rendered right now.
 */
@Composable
fun rememberLazyLoadedCount(
    totalCount: Int,
    listState: LazyListState,
    headerItemCount: Int = 0,
    initialCount: Int = 40,
    step: Int = 40
): Int {
    val safeTotal = totalCount.coerceAtLeast(0)
    var loadedCount by remember { mutableIntStateOf(minOf(initialCount, safeTotal)) }

    LaunchedEffect(safeTotal) {
        loadedCount = if (safeTotal == 0) 0 else loadedCount.coerceIn(minOf(initialCount, safeTotal), safeTotal)
    }

    LaunchedEffect(listState, safeTotal, loadedCount) {
        if (safeTotal == 0 || loadedCount >= safeTotal) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { lastVisibleIndex ->
                if (lastVisibleIndex >= headerItemCount + loadedCount - 2 && loadedCount < safeTotal) {
                    loadedCount = (loadedCount + step).coerceAtMost(safeTotal)
                }
            }
    }

    return loadedCount.coerceIn(0, safeTotal)
}
