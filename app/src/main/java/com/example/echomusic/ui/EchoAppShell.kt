package com.example.echomusic.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.audiofx.AudioEffect
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.echomusic.domain.model.Song
import com.example.echomusic.ui.components.AddToPlaylistSheet
import com.example.echomusic.ui.components.FullPlayerSheet
import com.example.echomusic.ui.components.HairlineDivider
import com.example.echomusic.ui.components.LocalAudioMetricsSampler
import com.example.echomusic.ui.components.LocalMascotIsPlaying
import com.example.echomusic.ui.components.LocalMascotMood
import com.example.echomusic.ui.components.LocalPointerFocusOffset
import com.example.echomusic.ui.components.MiniPlayer
import com.example.echomusic.ui.components.QueueSheet
import com.example.echomusic.ui.components.SlimMusicWordmark
import com.example.echomusic.ui.components.classifySongMood
import com.example.echomusic.ui.components.rememberAppHaptics
import com.example.echomusic.ui.components.tactileClickable
import com.example.echomusic.ui.navigation.DiscoverRoute
import com.example.echomusic.ui.navigation.HomeRoute
import com.example.echomusic.ui.navigation.LibraryRoute
import com.example.echomusic.ui.navigation.PlaylistDetailRoute
import com.example.echomusic.ui.navigation.RemoteCollectionRoute
import com.example.echomusic.ui.navigation.SearchRoute
import com.example.echomusic.ui.navigation.SettingsRoute
import com.example.echomusic.ui.screens.DiscoverScreen
import com.example.echomusic.ui.screens.HomeScreen
import com.example.echomusic.ui.screens.LibraryScreen
import com.example.echomusic.ui.screens.PlaylistDetailScreen
import com.example.echomusic.ui.screens.RemoteCollectionScreen
import com.example.echomusic.ui.screens.SearchScreen
import com.example.echomusic.ui.screens.SettingsScreen
import com.example.echomusic.ui.theme.DockGlassSurface
import com.example.echomusic.ui.theme.EchoMusicTheme
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.theme.LocalSlimTheme
import com.example.echomusic.ui.viewmodel.MainViewModel
import com.example.echomusic.ui.viewmodel.PlayerViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

private data class TopLevelDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any,
    val testTag: String
)

private val topLevelDestinations = listOf(
    TopLevelDestination(
        label = "Home",
        selectedIcon = Icons.Rounded.Home,
        unselectedIcon = Icons.Outlined.Home,
        route = HomeRoute,
        testTag = "nav_home"
    ),
    TopLevelDestination(
        label = "Swipe",
        selectedIcon = Icons.Rounded.Explore,
        unselectedIcon = Icons.Outlined.Explore,
        route = DiscoverRoute,
        testTag = "nav_discover"
    ),
    TopLevelDestination(
        label = "Library",
        selectedIcon = Icons.Rounded.LibraryMusic,
        unselectedIcon = Icons.Outlined.LibraryMusic,
        route = LibraryRoute,
        testTag = "nav_library"
    ),
    TopLevelDestination(
        label = "Search",
        selectedIcon = Icons.Rounded.Search,
        unselectedIcon = Icons.Outlined.Search,
        route = SearchRoute,
        testTag = "nav_search"
    )
)

private fun NavDestination?.topLevelIndex(): Int? = when {
    this == null -> null
    hasRoute<HomeRoute>() -> 0
    hasRoute<DiscoverRoute>() -> 1
    hasRoute<LibraryRoute>() -> 2
    hasRoute<SearchRoute>() -> 3
    else -> null
}

fun authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val auth = Firebase.auth
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    auth.addAuthStateListener(listener)
    awaitClose { auth.removeAuthStateListener(listener) }
}

@Composable
fun EchoMusicRoot() {
    val currentUser by remember { authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    SlimMusicShell(currentUserId = currentUser?.uid)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlimMusicShell(
    currentUserId: String?,
    mainViewModel: MainViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val themePreset by mainViewModel.themePreset.collectAsStateWithLifecycle()
    val dynamicArtworkAccentEnabled by mainViewModel.dynamicArtworkAccentEnabled.collectAsStateWithLifecycle()
    val pureAmoled by mainViewModel.pureAmoledBlack.collectAsStateWithLifecycle()
    val ambientGlowIntensity by mainViewModel.ambientGlowIntensity.collectAsStateWithLifecycle()
    val slimLineAccents by mainViewModel.slimLineAccents.collectAsStateWithLifecycle()
    val compactRows by mainViewModel.compactRows.collectAsStateWithLifecycle()
    val autoPlayVideo by mainViewModel.autoPlayVideo.collectAsStateWithLifecycle()
    val hapticsEnabled by mainViewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val dynamicPalette by mainViewModel.dynamicPalette.collectAsStateWithLifecycle()
    val syncError by mainViewModel.syncError.collectAsStateWithLifecycle()

    val currentSong by playerViewModel.currentSong.collectAsStateWithLifecycle()
    val isPlaying by playerViewModel.isPlaying.collectAsStateWithLifecycle()
    val isBuffering by playerViewModel.isBuffering.collectAsStateWithLifecycle()
    val queue by playerViewModel.queue.collectAsStateWithLifecycle()
    val currentIndex by playerViewModel.currentIndex.collectAsStateWithLifecycle()
    val shuffleEnabled by playerViewModel.shuffleEnabled.collectAsStateWithLifecycle()
    val repeatMode by playerViewModel.repeatMode.collectAsStateWithLifecycle()
    val lyricsState by playerViewModel.lyricsState.collectAsStateWithLifecycle()
    val activeLyricIndex by playerViewModel.activeLyricIndex.collectAsStateWithLifecycle()
    val playbackError by playerViewModel.playbackError.collectAsStateWithLifecycle()
    val audioSessionId by playerViewModel.audioSessionId.collectAsStateWithLifecycle()
    val sleepTimerRemainingMs by playerViewModel.sleepTimerRemainingMs.collectAsStateWithLifecycle()
    val playlists by playerViewModel.playlists.collectAsStateWithLifecycle()
    val sharedExoPlayer by playerViewModel.sharedExoPlayer.collectAsStateWithLifecycle()
    val audioMetricsSampler = remember(playerViewModel) { { playerViewModel.sampleSyncedAudioMetrics() } }

    var isPlayerExpanded by rememberSaveable { mutableStateOf(false) }
    var showPlayerLyrics by rememberSaveable { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showQuickMenuSheet by remember { mutableStateOf(false) }
    var addToPlaylistTarget by remember { mutableStateOf<Song?>(null) }
    var askedNotificationPermission by rememberSaveable { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(currentUserId) {
        if (!currentUserId.isNullOrBlank()) {
            mainViewModel.startCloudSync(currentUserId)
        } else {
            mainViewModel.stopCloudSync()
        }
    }

    LaunchedEffect(Unit) {
        if (!askedNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askedNotificationPermission = true
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(syncError) {
        val msg = syncError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        mainViewModel.clearSyncError()
    }

    LaunchedEffect(playbackError, isPlayerExpanded) {
        val msg = playbackError ?: return@LaunchedEffect
        if (!isPlayerExpanded) {
            snackbarHostState.showSnackbar(msg)
            playerViewModel.playerConnection.dismissError()
        }
    }

    EchoMusicTheme(
        themePreset = themePreset,
        pureAmoledBlack = pureAmoled,
        songPalette = if (dynamicArtworkAccentEnabled) dynamicPalette else null,
        ambientGlowIntensity = ambientGlowIntensity,
        slimLineAccents = slimLineAccents,
        compactRows = compactRows,
        hapticsEnabled = hapticsEnabled
    ) {
        val haptics = rememberAppHaptics()
        val slimTheme = LocalSlimTheme.current
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = navBackStackEntry?.destination
        val showPrimaryNav = currentDestination == null ||
            currentDestination.hasRoute<HomeRoute>() ||
            currentDestination.hasRoute<DiscoverRoute>() ||
            currentDestination.hasRoute<LibraryRoute>() ||
            currentDestination.hasRoute<SearchRoute>()
        val isOnDiscover = currentDestination?.hasRoute<DiscoverRoute>() == true
        var lastPointerRootOffset by remember { mutableStateOf<Offset?>(null) }

        val mascotMood = remember(currentSong?.id, currentSong?.title, currentSong?.artist, isPlaying) {
            classifySongMood(currentSong, isPlaying)
        }

        CompositionLocalProvider(
            LocalPointerFocusOffset provides lastPointerRootOffset,
            LocalMascotIsPlaying provides isPlaying,
            LocalAudioMetricsSampler provides audioMetricsSampler,
            LocalMascotMood provides mascotMood
        ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val activeChange = event.changes.firstOrNull { it.pressed }
                                ?: event.changes.firstOrNull()
                            if (activeChange != null && event.changes.any { it.pressed }) {
                                lastPointerRootOffset = activeChange.position
                            }
                        }
                    }
                }
                .background(MaterialTheme.colorScheme.background)
                .drawWithCache {
                    val glowAlpha = if (!slimTheme.pureAmoled && slimTheme.ambientGlowIntensity > 0.02f) {
                        (0.20f * slimTheme.ambientGlowIntensity).coerceIn(0.03f, 0.25f)
                    } else 0f
                    val brush = Brush.radialGradient(
                        colors = listOf(
                            slimTheme.ambientColor.copy(alpha = glowAlpha),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.08f),
                        radius = size.maxDimension * 0.65f
                    )
                    onDrawBehind {
                        if (glowAlpha > 0f) {
                            drawRect(brush = brush)
                        }
                    }
                }
        ) {
            val useNavigationRail = maxWidth >= 840.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (useNavigationRail && showPrimaryNav) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.background,
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .border(1.dp, HairlineBorder)
                    ) {
                        Spacer(modifier = Modifier.weight(1f))
                        topLevelDestinations.forEach { dest ->
                            val selected = when (dest.route) {
                                HomeRoute -> currentDestination?.hasRoute<HomeRoute>() == true
                                DiscoverRoute -> currentDestination?.hasRoute<DiscoverRoute>() == true
                                LibraryRoute -> currentDestination?.hasRoute<LibraryRoute>() == true
                                SearchRoute -> currentDestination?.hasRoute<SearchRoute>() == true
                                else -> false
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    haptics.tap()
                                    navController.navigate(dest.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                Scaffold(
                    modifier = Modifier.weight(1f),
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets.navigationBars,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AnimatedVisibility(
                                visible = currentSong != null && !isOnDiscover,
                                enter = slideInVertically(tween(200, easing = FastOutSlowInEasing)) { it } +
                                    fadeIn(tween(150)),
                                exit = slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it } +
                                    fadeOut(tween(140))
                            ) {
                                currentSong?.let { activeSong ->
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = 560.dp)
                                            .fillMaxWidth()
                                    ) {
                                        MiniPlayer(
                                            song = activeSong,
                                            isPlaying = isPlaying,
                                            isBuffering = isBuffering,
                                            positionFlow = playerViewModel.positionMs,
                                            durationFlow = playerViewModel.durationMs,
                                            onTogglePlayPause = { playerViewModel.playerConnection.togglePlayPause() },
                                            onSkipNext = { playerViewModel.playerConnection.seekToNext() },
                                            onSkipPrevious = { playerViewModel.playerConnection.seekToPrevious() },
                                            onOpenLyrics = {
                                                showPlayerLyrics = true
                                                isPlayerExpanded = true
                                            },
                                            onExpand = {
                                                showPlayerLyrics = false
                                                isPlayerExpanded = true
                                            },
                                            modifier = if (!useNavigationRail && showPrimaryNav) {
                                                Modifier
                                            } else {
                                                Modifier.navigationBarsPadding()
                                            }
                                        )
                                    }
                                }
                            }

                            if (!useNavigationRail && showPrimaryNav) {
                                FloatingSlimDock(
                                    currentDestination = currentDestination,
                                    onNavigate = { route ->
                                        haptics.tap()
                                        navController.navigate(route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    onOpenMenu = {
                                        haptics.tap()
                                        showQuickMenuSheet = true
                                    }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    val bottomPadding = innerPadding.calculateBottomPadding()

                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute,
                        modifier = Modifier.fillMaxSize(),
                        enterTransition = {
                            val fromTab = initialState.destination.topLevelIndex()
                            val toTab = targetState.destination.topLevelIndex()
                            if (fromTab != null && toTab != null) {
                                val dir = if (toTab >= fromTab) 1 else -1
                                fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { dir * it / 10 }
                            } else {
                                fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 4 }
                            }
                        },
                        exitTransition = {
                            val fromTab = initialState.destination.topLevelIndex()
                            val toTab = targetState.destination.topLevelIndex()
                            if (fromTab != null && toTab != null) {
                                val dir = if (toTab >= fromTab) -1 else 1
                                fadeOut(tween(140, easing = FastOutSlowInEasing)) +
                                    slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { dir * it / 12 }
                            } else {
                                fadeOut(tween(140, easing = FastOutSlowInEasing)) +
                                    slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { -it / 10 }
                            }
                        },
                        popEnterTransition = {
                            val fromTab = initialState.destination.topLevelIndex()
                            val toTab = targetState.destination.topLevelIndex()
                            if (fromTab != null && toTab != null) {
                                val dir = if (toTab >= fromTab) 1 else -1
                                fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { dir * it / 10 }
                            } else {
                                fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { -it / 10 }
                            }
                        },
                        popExitTransition = {
                            val fromTab = initialState.destination.topLevelIndex()
                            val toTab = targetState.destination.topLevelIndex()
                            if (fromTab != null && toTab != null) {
                                val dir = if (toTab >= fromTab) -1 else 1
                                fadeOut(tween(140, easing = FastOutSlowInEasing)) +
                                    slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { dir * it / 12 }
                            } else {
                                fadeOut(tween(150, easing = FastOutSlowInEasing)) +
                                    slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 4 }
                            }
                        }
                    ) {
                        composable<HomeRoute> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                            ) {
                                HomeScreen(
                                    currentSongId = currentSong?.id,
                                    isPlaying = isPlaying,
                                    bottomPadding = bottomPadding,
                                    onPlaySong = { song, queueSongs ->
                                        playerViewModel.playerConnection.playSong(song, queueSongs)
                                    },
                                    onPlaySingleSong = { song ->
                                        playerViewModel.playerConnection.playSingleSongWithSimilar(song)
                                    },
                                    onTogglePlayPause = { playerViewModel.playerConnection.togglePlayPause() },
                                    onPlayNext = { song -> playerViewModel.playerConnection.playNext(song) },
                                    onAddToQueue = { song -> playerViewModel.playerConnection.addToQueue(song) },
                                    onAddToPlaylist = { song -> addToPlaylistTarget = song },
                                    onToggleLike = playerViewModel::toggleLike,
                                    onToggleDownload = playerViewModel::toggleDownload,
                                    onOpenCollection = { collection ->
                                        navController.navigate(
                                            RemoteCollectionRoute(
                                                title = collection.title,
                                                url = collection.url
                                            )
                                        )
                                    },
                                    onOpenSettings = {
                                        navController.navigate(SettingsRoute)
                                    },
                                    onOpenDiscover = {
                                        navController.navigate(DiscoverRoute) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                )
                            }
                        }

                        composable<DiscoverRoute> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                            ) {
                                DiscoverScreen(
                                    bottomPadding = bottomPadding,
                                    onAddToPlaylist = { song -> addToPlaylistTarget = song }
                                )
                            }
                        }

                        composable<LibraryRoute> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                            ) {
                                LibraryScreen(
                                    currentSongId = currentSong?.id,
                                    bottomPadding = bottomPadding,
                                    onPlaySong = { song, queueSongs ->
                                        playerViewModel.playerConnection.playSong(song, queueSongs)
                                    },
                                    onPlaySingleSong = { song ->
                                        playerViewModel.playerConnection.playSingleSongWithSimilar(song)
                                    },
                                    onPlayNext = { song -> playerViewModel.playerConnection.playNext(song) },
                                    onAddToQueue = { song -> playerViewModel.playerConnection.addToQueue(song) },
                                    onAddToPlaylist = { song -> addToPlaylistTarget = song },
                                    onToggleLike = playerViewModel::toggleLike,
                                    onToggleDownload = playerViewModel::toggleDownload,
                                    onOpenPlaylist = { playlistId ->
                                        navController.navigate(PlaylistDetailRoute(playlistId))
                                    }
                                )
                            }
                        }

                        composable<SearchRoute> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                            ) {
                                SearchScreen(
                                    currentSongId = currentSong?.id,
                                    bottomPadding = bottomPadding,
                                    onPlaySong = { song, queueSongs ->
                                        playerViewModel.playerConnection.playSong(song, queueSongs)
                                    },
                                    onPlaySingleSong = { song ->
                                        playerViewModel.playerConnection.playSingleSongWithSimilar(song)
                                    },
                                    onPlayNext = { song -> playerViewModel.playerConnection.playNext(song) },
                                    onAddToQueue = { song -> playerViewModel.playerConnection.addToQueue(song) },
                                    onAddToPlaylist = { song -> addToPlaylistTarget = song },
                                    onToggleLike = playerViewModel::toggleLike,
                                    onToggleDownload = playerViewModel::toggleDownload,
                                    onOpenCollection = { collection ->
                                        navController.navigate(
                                            RemoteCollectionRoute(
                                                title = collection.title,
                                                url = collection.url
                                            )
                                        )
                                    }
                                )
                            }
                        }

                        composable<PlaylistDetailRoute> {
                            PlaylistDetailScreen(
                                currentSongId = currentSong?.id,
                                bottomPadding = bottomPadding,
                                onBack = { navController.popBackStack() },
                                onPlayAll = { songs, startIdx ->
                                    playerViewModel.playerConnection.playQueue(songs, startIdx)
                                },
                                onPlayNext = { song -> playerViewModel.playerConnection.playNext(song) },
                                onAddToQueue = { song -> playerViewModel.playerConnection.addToQueue(song) },
                                onAddToPlaylist = { song -> addToPlaylistTarget = song },
                                onToggleLike = playerViewModel::toggleLike,
                                onToggleDownload = playerViewModel::toggleDownload
                            )
                        }

                        composable<RemoteCollectionRoute> {
                            RemoteCollectionScreen(
                                currentSongId = currentSong?.id,
                                bottomPadding = bottomPadding,
                                onBack = { navController.popBackStack() },
                                onPlayAll = { songs, startIdx ->
                                    playerViewModel.playerConnection.playQueue(songs, startIdx)
                                },
                                onPlayNext = { song -> playerViewModel.playerConnection.playNext(song) },
                                onAddToQueue = { song -> playerViewModel.playerConnection.addToQueue(song) },
                                onAddToPlaylist = { song -> addToPlaylistTarget = song },
                                onToggleLike = playerViewModel::toggleLike,
                                onToggleDownload = playerViewModel::toggleDownload
                            )
                        }

                        composable<SettingsRoute> {
                            SettingsScreen(
                                bottomPadding = bottomPadding,
                                onBack = { navController.popBackStack() },
                                onBeforeSignOut = {
                                    mainViewModel.stopCloudSync()
                                }
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isPlayerExpanded && currentSong != null,
                enter = slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it } +
                    fadeIn(tween(180, easing = FastOutSlowInEasing)),
                exit = slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { it } +
                    fadeOut(tween(140, easing = FastOutSlowInEasing)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                currentSong?.let { song ->
                    FullPlayerSheet(
                        song = song,
                        isPlaying = isPlaying,
                        isBuffering = isBuffering,
                        positionFlow = playerViewModel.positionMs,
                        durationFlow = playerViewModel.durationMs,
                        shuffleEnabled = shuffleEnabled,
                        repeatMode = repeatMode,
                        lyricsState = lyricsState,
                        activeLyricIndex = activeLyricIndex,
                        playbackError = playbackError,
                        queue = queue,
                        currentIndex = currentIndex,
                        showLyrics = showPlayerLyrics,
                        autoPlayVideo = autoPlayVideo,
                        audioSessionId = audioSessionId,
                        sleepTimerRemainingMs = sleepTimerRemainingMs,
                        sharedExoPlayer = sharedExoPlayer,
                        onToggleLyrics = { showPlayerLyrics = it },
                        onCollapse = { isPlayerExpanded = false },
                        onTogglePlayPause = { playerViewModel.playerConnection.togglePlayPause() },
                        onSeekTo = { playerViewModel.playerConnection.seekTo(it) },
                        onSkipNext = { playerViewModel.playerConnection.seekToNext() },
                        onSkipPrevious = { playerViewModel.playerConnection.seekToPrevious() },
                        onToggleShuffle = { playerViewModel.playerConnection.toggleShuffle() },
                        onCycleRepeat = { playerViewModel.playerConnection.cycleRepeatMode() },
                        onToggleLike = { playerViewModel.toggleLike(song) },
                        onToggleDownload = { playerViewModel.toggleDownload(song) },
                        onOpenQueue = { showQueueSheet = true },
                        onSelectQueueIndex = { idx -> playerViewModel.playerConnection.skipToQueueIndex(idx) },
                        onOpenAddToPlaylist = { addToPlaylistTarget = song },
                        onSetSleepTimer = { mins -> playerViewModel.playerConnection.startSleepTimer(mins) },
                        onOpenSettings = { navController.navigate(SettingsRoute) }
                    )
                }
            }

            if (showQueueSheet) {
                QueueSheet(
                    queue = queue,
                    currentIndex = currentIndex,
                    onSelectIndex = { idx -> playerViewModel.playerConnection.skipToQueueIndex(idx) },
                    onMoveItem = { from, to -> playerViewModel.playerConnection.moveQueueItem(from, to) },
                    onRemoveItem = { idx -> playerViewModel.playerConnection.removeQueueItem(idx) },
                    onClearQueue = {
                        playerViewModel.playerConnection.clearQueue()
                        isPlayerExpanded = false
                    },
                    onSaveAsPlaylist = { name ->
                        playerViewModel.createPlaylistWithSongs(name, queue)
                    },
                    onDismiss = { showQueueSheet = false }
                )
            }

            if (showQuickMenuSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showQuickMenuSheet = false },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SlimMusicWordmark(
                            accentColor = MaterialTheme.colorScheme.primary,
                            isPlaying = isPlaying,
                            onMascotClick = {
                                showQuickMenuSheet = false
                                playerViewModel.playerConnection.playRandomRecommended()
                            }
                        )
                        Spacer(Modifier.height(4.dp))
                        HairlineDivider()

                        QuickMenuRow(
                            icon = Icons.Outlined.Settings,
                            title = "Settings & Customization",
                            subtitle = "Crossfade, speed, album-art tinting & Google account",
                            onClick = {
                                showQuickMenuSheet = false
                                navController.navigate(SettingsRoute)
                            }
                        )
                        QuickMenuRow(
                            icon = Icons.AutoMirrored.Outlined.QueueMusic,
                            title = "Playback Queue",
                            subtitle = if (queue.isEmpty()) "Queue is empty" else "${queue.size} tracks queued",
                            onClick = {
                                showQuickMenuSheet = false
                                showQueueSheet = true
                            }
                        )
                        QuickMenuRow(
                            icon = Icons.Outlined.GraphicEq,
                            title = "Equalizer & Audio FX",
                            subtitle = "Launch device audio equalizer",
                            onClick = {
                                showQuickMenuSheet = false
                                val eqIntent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
                                    putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                                    putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                                    if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                if (eqIntent.resolveActivity(context.packageManager) != null) {
                                    runCatching { context.startActivity(eqIntent) }
                                } else {
                                    Toast.makeText(context, "System equalizer unavailable on this device", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        QuickMenuRow(
                            icon = Icons.Outlined.Bedtime,
                            title = "Sleep Timer",
                            subtitle = if (sleepTimerRemainingMs != null) {
                                "Active · ${(sleepTimerRemainingMs!! / 60_000L) + 1} min left (tap to cancel)"
                            } else {
                                "Tap to start 30 min sleep timer"
                            },
                            onClick = {
                                showQuickMenuSheet = false
                                if (sleepTimerRemainingMs != null) {
                                    playerViewModel.playerConnection.startSleepTimer(0)
                                } else {
                                    playerViewModel.playerConnection.startSleepTimer(30)
                                }
                            }
                        )
                    }
                }
            }

            addToPlaylistTarget?.let { target ->
                AddToPlaylistSheet(
                    song = target,
                    playlists = playlists,
                    onSelectPlaylist = { playlistId ->
                        playerViewModel.addSongToPlaylist(playlistId, target)
                    },
                    onCreateAndAdd = { name ->
                        playerViewModel.createPlaylistWithSongs(name, listOf(target))
                    },
                    onDismiss = { addToPlaylistTarget = null }
                )
            }
        }
        }
    }
}

@Composable
private fun FloatingSlimDock(
    currentDestination: NavDestination?,
    onNavigate: (Any) -> Unit,
    onOpenMenu: () -> Unit
) {
    val slimTheme = LocalSlimTheme.current
    val accent = MaterialTheme.colorScheme.primary
    val glassBg = lerp(DockGlassSurface, slimTheme.ambientColor, if (slimTheme.pureAmoled) 0.03f else 0.08f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(glassBg)
                .border(1.dp, HairlineBorder, RoundedCornerShape(24.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            topLevelDestinations.forEach { dest ->
                val selected = when (dest.route) {
                    HomeRoute -> currentDestination?.hasRoute<HomeRoute>() == true
                    DiscoverRoute -> currentDestination?.hasRoute<DiscoverRoute>() == true
                    LibraryRoute -> currentDestination?.hasRoute<LibraryRoute>() == true
                    SearchRoute -> currentDestination?.hasRoute<SearchRoute>() == true
                    else -> false
                }
                DockItem(
                    label = dest.label,
                    icon = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    selected = selected,
                    accentColor = accent,
                    onClick = { onNavigate(dest.route) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag(dest.testTag)
                )
            }

            DockItem(
                label = "Menu",
                icon = Icons.Outlined.Tune,
                selected = false,
                accentColor = accent,
                onClick = onOpenMenu,
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_menu")
            )
        }
    }
}

@Composable
private fun DockItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillBg by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.18f) else Color.Transparent,
        animationSpec = tween(160),
        label = "dock_bg"
    )
    val tint by animateColorAsState(
        targetValue = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(160),
        label = "dock_tint"
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(pillBg)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = tint
        )
    }
}

@Composable
private fun QuickMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .tactileClickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
