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
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.echomusic.service.AudioReactiveMetrics
import com.example.echomusic.ui.components.AddToPlaylistSheet
import com.example.echomusic.ui.components.BenDanceFullscreenStage
import com.example.echomusic.ui.components.BenMascotCanvas
import com.example.echomusic.ui.components.BenTopRightBadge
import com.example.echomusic.ui.components.FullPlayerSheet
import com.example.echomusic.ui.components.HairlineDivider
import com.example.echomusic.ui.components.LocalAudioMetricsSampler
import com.example.echomusic.ui.components.LocalBenHomeCenterReporter
import com.example.echomusic.ui.components.LocalBenSearchTrigger
import com.example.echomusic.ui.components.LocalHideInlineBen
import com.example.echomusic.ui.components.LocalMascotIsPlaying
import com.example.echomusic.ui.components.LocalMascotMood
import com.example.echomusic.ui.components.LocalPointerFocusHolder
import com.example.echomusic.ui.components.MascotMood
import com.example.echomusic.ui.components.MiniPlayer
import com.example.echomusic.ui.components.PointerFocusHolder
import com.example.echomusic.ui.components.QueueSheet
import com.example.echomusic.ui.components.SlimMusicWordmark
import com.example.echomusic.ui.components.UpdateDialog
import com.example.echomusic.ui.components.classifySongMood
import com.example.echomusic.ui.components.rememberAppHaptics
import com.example.echomusic.ui.components.tactileClickable
import com.example.echomusic.ui.components.tactilePress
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
import com.example.echomusic.ui.theme.CadenceMotion
import com.example.echomusic.ui.theme.EchoMusicTheme
import com.example.echomusic.ui.theme.EmphasizedAccelerateEasing
import com.example.echomusic.ui.theme.EmphasizedEasing
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.theme.LocalGlassBackdrop
import com.example.echomusic.ui.theme.LocalSlimTheme
import com.example.echomusic.ui.theme.TextPrimary
import com.example.echomusic.ui.theme.glassBackdropSource
import com.example.echomusic.ui.theme.glassRimOverlay
import com.example.echomusic.ui.theme.rememberGlassBackdropState
import com.example.echomusic.ui.viewmodel.MainViewModel
import com.example.echomusic.ui.viewmodel.PlayerViewModel
import com.example.echomusic.update.UpdateInfo
import com.example.echomusic.update.UpdateManager
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

private data class TopLevelDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any,
    val testTag: String
)

private enum class BenStageMode {
    DOCKED,
    SEARCH_ROAM,
    SEARCH_CLICK,
    SEARCH_TYPING,
    SEARCH_FLASH
}

private val headerNavDestinations = listOf(
    TopLevelDestination(
        label = "Home",
        selectedIcon = Icons.Rounded.Home,
        unselectedIcon = Icons.Outlined.Home,
        route = HomeRoute,
        testTag = "nav_home"
    ),
    TopLevelDestination(
        label = "Search",
        selectedIcon = Icons.Rounded.Search,
        unselectedIcon = Icons.Outlined.Search,
        route = SearchRoute,
        testTag = "nav_search"
    ),
    TopLevelDestination(
        label = "Playlists",
        selectedIcon = Icons.Rounded.LibraryMusic,
        unselectedIcon = Icons.Outlined.LibraryMusic,
        route = LibraryRoute,
        testTag = "nav_library"
    ),
    TopLevelDestination(
        label = "Settings",
        selectedIcon = Icons.Rounded.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        route = SettingsRoute,
        testTag = "nav_settings"
    )
)

private val railDestinations = headerNavDestinations + TopLevelDestination(
    label = "Swipe",
    selectedIcon = Icons.Rounded.Explore,
    unselectedIcon = Icons.Outlined.Explore,
    route = DiscoverRoute,
    testTag = "nav_discover"
)

private fun NavDestination?.topLevelIndex(): Int? = when {
    this == null -> null
    hasRoute<HomeRoute>() -> 0
    hasRoute<SearchRoute>() -> 1
    hasRoute<LibraryRoute>() -> 2
    hasRoute<SettingsRoute>() -> 3
    hasRoute<DiscoverRoute>() -> 4
    else -> null
}

fun safeCurrentFirebaseUser(): FirebaseUser? =
    runCatching { Firebase.auth.currentUser }.getOrNull()

fun authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val auth = runCatching { Firebase.auth }.getOrNull()
    if (auth == null) {
        trySend(null)
        awaitClose {}
        return@callbackFlow
    }
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    trySend(auth.currentUser)
    auth.addAuthStateListener(listener)
    awaitClose { auth.removeAuthStateListener(listener) }
}

@Composable
fun EchoMusicRoot() {
    val currentUser by remember { authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = remember { safeCurrentFirebaseUser() })

    SlimMusicShell(currentUserId = currentUser?.uid)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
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
    val liquidGlass by mainViewModel.liquidGlass.collectAsStateWithLifecycle()
    val scrollMotionBlur by mainViewModel.scrollMotionBlur.collectAsStateWithLifecycle()
    val dynamicPalette by mainViewModel.dynamicPalette.collectAsStateWithLifecycle()
    val syncError by mainViewModel.syncError.collectAsStateWithLifecycle()

    val currentSong by playerViewModel.currentSong.collectAsStateWithLifecycle()
    val isPlaying by playerViewModel.isPlaying.collectAsStateWithLifecycle()
    val isActuallyPlaying by playerViewModel.isActuallyPlaying.collectAsStateWithLifecycle()
    val isBuffering by playerViewModel.isBuffering.collectAsStateWithLifecycle()
    val isAudioActivelyPlaying = isActuallyPlaying && !isBuffering && currentSong != null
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
    var showBenDanceMode by rememberSaveable { mutableStateOf(false) }
    var addToPlaylistTarget by remember { mutableStateOf<Song?>(null) }
    var askedNotificationPermission by rememberSaveable { mutableStateOf(false) }

    val updateManager = remember(context) { UpdateManager(context) }
    var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }

    // Check the latest GitHub release once on app open and offer the update when it is newer.
    LaunchedEffect(Unit) {
        val update = updateManager.checkForUpdate()
        if (update != null) availableUpdate = update
    }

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
        hapticsEnabled = hapticsEnabled,
        liquidGlass = liquidGlass,
        scrollMotionBlur = scrollMotionBlur
    ) {
        val haptics = rememberAppHaptics()
        val slimTheme = LocalSlimTheme.current
        val glassBackdrop = rememberGlassBackdropState()
        val shellScope = rememberCoroutineScope()
        val density = LocalDensity.current
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = navBackStackEntry?.destination
        val showPrimaryNav = currentDestination == null ||
            currentDestination.hasRoute<HomeRoute>() ||
            currentDestination.hasRoute<SearchRoute>() ||
            currentDestination.hasRoute<LibraryRoute>() ||
            currentDestination.hasRoute<SettingsRoute>() ||
            currentDestination.hasRoute<DiscoverRoute>()
        val isOnDiscover = currentDestination?.hasRoute<DiscoverRoute>() == true

        val (headerEyebrow, headerTitle) = when {
            currentDestination == null || currentDestination.hasRoute<HomeRoute>() -> "Good evening" to "Listen"
            currentDestination.hasRoute<SearchRoute>() -> "Discover music" to "Search"
            currentDestination.hasRoute<LibraryRoute>() -> "Your library" to "Playlists"
            currentDestination.hasRoute<SettingsRoute>() -> "Preferences" to "Settings"
            currentDestination.hasRoute<DiscoverRoute>() -> "Music Swipe" to "Discover"
            else -> "SlimMusic" to ""
        }

        val pointerFocusHolder = remember { PointerFocusHolder() }
        var shellOriginInRoot by remember { mutableStateOf(Offset.Zero) }
        var benHomeCenterInRoot by remember { mutableStateOf<Offset?>(null) }
        var searchButtonCenterInRoot by remember { mutableStateOf<Offset?>(null) }
        var keyboardBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
        var shellWidthPx by remember { mutableFloatStateOf(0f) }
        var shellHeightPx by remember { mutableFloatStateOf(0f) }

        var benStageMode by remember { mutableStateOf(BenStageMode.DOCKED) }
        var benPosLocal by remember { mutableStateOf(Offset.Zero) }
        var benWalkSpeed by remember { mutableFloatStateOf(0f) }
        var benWalkFacingX by remember { mutableFloatStateOf(0f) }
        var benOverrideLook by remember { mutableStateOf<Offset?>(null) }
        var benOverlayBurstSeq by remember { mutableIntStateOf(0) }
        var benTypingQuery by remember { mutableStateOf<String?>(null) }
        var benKeyboardVisible by remember { mutableStateOf(false) }
        var benHighlightedKey by remember { mutableStateOf<String?>(null) }
        var benFlashAlpha by remember { mutableFloatStateOf(0f) }
        var benClickRippleProgress by remember { mutableFloatStateOf(-1f) }
        var benClickRippleLocal by remember { mutableStateOf(Offset.Zero) }
        var benSequenceJob by remember { mutableStateOf<Job?>(null) }

        val mascotMood = remember(currentSong?.id, currentSong?.title, currentSong?.artist, isAudioActivelyPlaying) {
            classifySongMood(currentSong, isAudioActivelyPlaying)
        }

        fun navigateTopLevel(route: Any) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }

        fun triggerBenSearchSequence() {
            if (benStageMode != BenStageMode.DOCKED) {
                return
            }
            pointerFocusHolder.recordActivity()
            benSequenceJob?.cancel()
            benSequenceJob = shellScope.launch {
                val origin = shellOriginInRoot
                val startLocal = benHomeCenterInRoot?.let { it - origin }
                    ?: Offset(
                        x = (shellWidthPx - with(density) { 40.dp.toPx() }).coerceAtLeast(with(density) { 120.dp.toPx() }),
                        y = with(density) { 64.dp.toPx() }
                    )
                val fallbackSearchLocal = Offset(
                    x = (shellWidthPx - with(density) { 160.dp.toPx() }).coerceAtLeast(with(density) { 80.dp.toPx() }),
                    y = with(density) { 64.dp.toPx() }
                )
                val targetSearchLocal = searchButtonCenterInRoot?.let { it - origin } ?: fallbackSearchLocal

                // Pick the exact recommended track right away and start preloading its stream in parallel
                val pickedSong = playerViewModel.playerConnection.pickRecommendedSongForBen()
                if (pickedSong == null) {
                    benStageMode = BenStageMode.DOCKED
                    return@launch
                }
                val preloadJob = shellScope.launch {
                    playerViewModel.playerConnection.preloadSongForBen(pickedSong)
                }

                try {
                    benPosLocal = startLocal
                    benOverrideLook = null
                    benStageMode = BenStageMode.SEARCH_ROAM

                    // Phase 1: Smooth cubic-eased curved walk across top bar to Search button (zero linear curves)
                    val distPx = hypot(targetSearchLocal.x - startLocal.x, targetSearchLocal.y - startLocal.y)
                    val roamDurationSec = (distPx / with(density) { 420.dp.toPx() }).coerceIn(0.46f, 0.78f)
                    val controlOffsetY = with(density) { 28.dp.toPx() }
                    val midPoint = Offset(
                        x = (startLocal.x + targetSearchLocal.x) * 0.5f,
                        y = (startLocal.y + targetSearchLocal.y) * 0.5f + controlOffsetY
                    )
                    var roamElapsed = 0f
                    var lastNanos = 0L
                    while (roamElapsed < roamDurationSec) {
                        withFrameNanos { now ->
                            val dt = if (lastNanos == 0L) 0.016f
                            else ((now - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                            lastNanos = now
                            roamElapsed += dt
                            val u = (roamElapsed / roamDurationSec).coerceIn(0f, 1f)
                            val eased = EmphasizedEasing.transform(u)
                            val oneMinusT = 1f - eased
                            val nextX = oneMinusT * oneMinusT * startLocal.x +
                                2f * oneMinusT * eased * midPoint.x +
                                eased * eased * targetSearchLocal.x
                            val nextY = oneMinusT * oneMinusT * startLocal.y +
                                2f * oneMinusT * eased * midPoint.y +
                                eased * eased * targetSearchLocal.y
                            val dx = nextX - benPosLocal.x
                            benPosLocal = Offset(nextX, nextY)
                            benWalkFacingX = when {
                                dx > 0.3f -> 1f
                                dx < -0.3f -> -1f
                                else -> if (targetSearchLocal.x >= startLocal.x) 1f else -1f
                            }
                            benWalkSpeed = (sin(u * PI.toFloat()) * 2.0f).coerceAtLeast(0.45f)
                            benOverrideLook = Offset(benWalkFacingX * 0.85f, 0.25f)
                        }
                    }

                    // Phase 2: Click the Search button with quadratic-eased ripple burst & open SearchScreen
                    benPosLocal = targetSearchLocal
                    benWalkSpeed = 0f
                    benWalkFacingX = 0f
                    benStageMode = BenStageMode.SEARCH_CLICK
                    benOverlayBurstSeq++
                    haptics.confirm()
                    benClickRippleLocal = targetSearchLocal
                    benTypingQuery = ""
                    navigateTopLevel(SearchRoute)

                    var clickElapsed = 0f
                    lastNanos = 0L
                    while (clickElapsed < 0.28f) {
                        withFrameNanos { now ->
                            val dt = if (lastNanos == 0L) 0.016f
                            else ((now - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                            lastNanos = now
                            clickElapsed += dt
                            val u = (clickElapsed / 0.28f).coerceIn(0f, 1f)
                            benClickRippleProgress = EmphasizedEasing.transform(u)
                        }
                    }
                    benClickRippleProgress = -1f

                    // Phase 3: Open animated keyboard, glide onto it with non-linear Bezier arc, type track title
                    benStageMode = BenStageMode.SEARCH_TYPING
                    benKeyboardVisible = true
                    delay(180L)

                    val kbBounds = keyboardBoundsInRoot
                    val kbLocalLeft = if (kbBounds != null) kbBounds.left - origin.x else with(density) { 24.dp.toPx() }
                    val kbLocalRight = if (kbBounds != null) kbBounds.right - origin.x else (shellWidthPx - with(density) { 24.dp.toPx() })
                    val kbLocalTop = if (kbBounds != null) kbBounds.top - origin.y else (shellHeightPx - with(density) { 248.dp.toPx() })
                    val kbPerchY = (kbLocalTop - with(density) { 22.dp.toPx() }).coerceAtLeast(with(density) { 80.dp.toPx() })
                    val kbCenterX = (kbLocalLeft + kbLocalRight) * 0.5f

                    val perchStart = benPosLocal
                    val perchTarget = Offset(kbCenterX, kbPerchY)
                    var hopElapsed = 0f
                    lastNanos = 0L
                    while (hopElapsed < 0.30f) {
                        withFrameNanos { now ->
                            val dt = if (lastNanos == 0L) 0.016f
                            else ((now - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                            lastNanos = now
                            hopElapsed += dt
                            val u = (hopElapsed / 0.30f).coerceIn(0f, 1f)
                            val eased = EmphasizedEasing.transform(u)
                            val arcY = -sin(eased * PI.toFloat()) * with(density) { 32.dp.toPx() }
                            benPosLocal = Offset(
                                x = perchStart.x + (perchTarget.x - perchStart.x) * eased,
                                y = perchStart.y + (perchTarget.y - perchStart.y) * eased + arcY
                            )
                            benWalkFacingX = if (perchTarget.x >= perchStart.x) 1f else -1f
                            benWalkSpeed = 1.25f * sin(eased * PI.toFloat()).coerceAtLeast(0.2f)
                            benOverrideLook = Offset(0f, 0.6f)
                        }
                    }
                    benWalkSpeed = 0f
                    benWalkFacingX = 0f

                    // Wait briefly for preload only to speed up playback, never fall back to a random track
                    withTimeoutOrNull(1800L) {
                        if (preloadJob.isActive) {
                            preloadJob.join()
                        }
                    }

                    val targetText = pickedSong.title.trim().ifBlank { "Music" }.take(26)
                    val built = StringBuilder()
                    for (ch in targetText) {
                        val keyToken = benKeyTokenForChar(ch)
                        val keyFractionX = benKeyXFraction(keyToken)
                        val targetKeyX = kbLocalLeft + (kbLocalRight - kbLocalLeft) * keyFractionX
                        val prevX = benPosLocal.x
                        val keyMoveDist = targetKeyX - prevX
                        benWalkFacingX = when {
                            keyMoveDist > 8f -> 1f
                            keyMoveDist < -8f -> -1f
                            else -> 0f
                        }
                        benWalkSpeed = if (kotlin.math.abs(keyMoveDist) > 12f) 1.0f else 0f
                        benPosLocal = Offset(prevX + keyMoveDist * 0.65f, kbPerchY)
                        benHighlightedKey = keyToken
                        benOverrideLook = Offset(((keyFractionX - 0.5f) * 1.4f).coerceIn(-0.9f, 0.9f), 0.78f)
                        built.append(ch)
                        benTypingQuery = built.toString()
                        if (built.length % 3 == 1) {
                            haptics.tick()
                        }
                        delay(46L)
                    }

                    benWalkSpeed = 0f
                    benWalkFacingX = 0f
                    val enterX = kbLocalLeft + (kbLocalRight - kbLocalLeft) * 0.88f
                    benPosLocal = Offset(enterX, kbPerchY)
                    benHighlightedKey = "ENTER"
                    benOverrideLook = Offset(0.65f, 0.85f)
                    haptics.confirm()
                    benOverlayBurstSeq++
                    delay(170L)

                    // Phase 4: Emphasized white flash returns cleanly to Home playing the new preloaded song
                    benStageMode = BenStageMode.SEARCH_FLASH
                    var flashUpElapsed = 0f
                    lastNanos = 0L
                    while (flashUpElapsed < 0.16f) {
                        withFrameNanos { now ->
                            val dt = if (lastNanos == 0L) 0.016f
                            else ((now - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                            lastNanos = now
                            flashUpElapsed += dt
                            val u = (flashUpElapsed / 0.16f).coerceIn(0f, 1f)
                            benFlashAlpha = EmphasizedEasing.transform(u) * 0.95f
                        }
                    }

                    benKeyboardVisible = false
                    benHighlightedKey = null
                    benTypingQuery = null
                    benOverrideLook = null
                    navigateTopLevel(HomeRoute)
                    playerViewModel.playerConnection.playSingleSongWithSimilar(pickedSong)
                    benStageMode = BenStageMode.DOCKED

                    var flashDownElapsed = 0f
                    lastNanos = 0L
                    while (flashDownElapsed < 0.28f) {
                        withFrameNanos { now ->
                            val dt = if (lastNanos == 0L) 0.016f
                            else ((now - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                            lastNanos = now
                            flashDownElapsed += dt
                            val k = (flashDownElapsed / 0.28f).coerceIn(0f, 1f)
                            val easedOut = EmphasizedAccelerateEasing.transform(k)
                            benFlashAlpha = (1f - easedOut) * 0.95f
                        }
                    }
                    benFlashAlpha = 0f
                } finally {
                    benKeyboardVisible = false
                    benHighlightedKey = null
                    benTypingQuery = null
                    benOverrideLook = null
                    benWalkSpeed = 0f
                    benWalkFacingX = 0f
                    benClickRippleProgress = -1f
                    benFlashAlpha = 0f
                    benStageMode = BenStageMode.DOCKED
                }
            }
        }

        val playingFromContext = currentSong?.let { song ->
            song.album.ifBlank { song.artist }
        }.orEmpty()

        CompositionLocalProvider(
            LocalGlassBackdrop provides glassBackdrop,
            LocalPointerFocusHolder provides pointerFocusHolder,
            LocalMascotIsPlaying provides isAudioActivelyPlaying,
            LocalAudioMetricsSampler provides audioMetricsSampler,
            LocalMascotMood provides mascotMood,
            LocalBenSearchTrigger provides { triggerBenSearchSequence() },
            LocalBenHomeCenterReporter provides { center -> benHomeCenterInRoot = center },
            LocalHideInlineBen provides (benStageMode != BenStageMode.DOCKED)
        ) {
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = Color.Transparent,
            contentColor = TextPrimary,
            modifier = Modifier.fillMaxSize()
        ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    val bounds = coords.boundsInRoot()
                    shellOriginInRoot = bounds.topLeft
                    shellWidthPx = bounds.width
                    shellHeightPx = bounds.height
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val activeChange = event.changes.firstOrNull { it.pressed }
                                ?: event.changes.firstOrNull()
                            if (activeChange != null && event.changes.any { it.pressed }) {
                                pointerFocusHolder.recordPointer(activeChange.position)
                            }
                        }
                    }
                }
                .background(MaterialTheme.colorScheme.background)
                .drawWithCache {
                    val glowAlpha = if (!slimTheme.pureAmoled && slimTheme.ambientGlowIntensity > 0.02f) {
                        (0.18f * slimTheme.ambientGlowIntensity).coerceIn(0.03f, 0.24f)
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
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ) {
                        Spacer(modifier = Modifier.weight(1f))
                        railDestinations.forEach { dest ->
                            val selected = when (dest.route) {
                                HomeRoute -> currentDestination == null || currentDestination.hasRoute<HomeRoute>()
                                SearchRoute -> currentDestination?.hasRoute<SearchRoute>() == true
                                LibraryRoute -> currentDestination?.hasRoute<LibraryRoute>() == true
                                SettingsRoute -> currentDestination?.hasRoute<SettingsRoute>() == true
                                DiscoverRoute -> currentDestination?.hasRoute<DiscoverRoute>() == true
                                else -> false
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    haptics.tap()
                                    navigateTopLevel(dest.route)
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier
                                    .testTag(dest.testTag)
                                    .then(
                                        if (dest.route == SearchRoute) {
                                            Modifier.onGloballyPositioned { coords ->
                                                searchButtonCenterInRoot = coords.boundsInRoot().center
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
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
                    topBar = {
                        if (showPrimaryNav) {
                            CadenceTopHeader(
                                eyebrow = headerEyebrow,
                                title = headerTitle,
                                showInlineNavIcons = !useNavigationRail,
                                currentDestination = currentDestination,
                                isPlaying = isAudioActivelyPlaying,
                                onSearchIconPositioned = { searchButtonCenterInRoot = it },
                                onNavigate = { route ->
                                    haptics.tap()
                                    navigateTopLevel(route)
                                }
                            )
                        }
                    },
                    bottomBar = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AnimatedVisibility(
                                // Hide the mini player while the now-playing sheet is open: both use the
                                // same shared artwork key, and keeping both visible draws the cover again
                                // at the bottom of the screen.
                                visible = currentSong != null && !isOnDiscover && !isPlayerExpanded,
                                enter = slideInVertically(CadenceMotion.sheetEnter()) { it } +
                                    fadeIn(CadenceMotion.emphasized(200)),
                                exit = slideOutVertically(CadenceMotion.sheetExit()) { it } +
                                    fadeOut(CadenceMotion.sheetExit())
                            ) {
                                val miniVisibilityScope = this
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
                                            sharedTransitionScope = this@SharedTransitionLayout,
                                            animatedVisibilityScope = miniVisibilityScope
                                        )
                                    }
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    val topPadding = innerPadding.calculateTopPadding()
                    val bottomPadding = innerPadding.calculateBottomPadding()

                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute,
                        modifier = Modifier
                            .fillMaxSize()
                            .glassBackdropSource(glassBackdrop),
                        enterTransition = {
                            val fromTab = initialState.destination.topLevelIndex()
                            val toTab = targetState.destination.topLevelIndex()
                            if (fromTab != null && toTab != null) {
                                val dir = if (toTab >= fromTab) 1 else -1
                                fadeIn(CadenceMotion.emphasized(240)) +
                                    slideInHorizontally(CadenceMotion.emphasized(260)) { dir * it / 12 }
                            } else {
                                fadeIn(CadenceMotion.emphasized(240)) +
                                    slideInHorizontally(CadenceMotion.sheetEnter()) { it / 5 }
                            }
                        },
                        exitTransition = {
                            val fromTab = initialState.destination.topLevelIndex()
                            val toTab = targetState.destination.topLevelIndex()
                            if (fromTab != null && toTab != null) {
                                val dir = if (toTab >= fromTab) -1 else 1
                                fadeOut(CadenceMotion.sheetExit()) +
                                    slideOutHorizontally(CadenceMotion.sheetExit()) { dir * it / 14 }
                            } else {
                                fadeOut(CadenceMotion.sheetExit()) +
                                    slideOutHorizontally(CadenceMotion.sheetExit()) { -it / 12 }
                            }
                        },
                        popEnterTransition = {
                            val fromTab = initialState.destination.topLevelIndex()
                            val toTab = targetState.destination.topLevelIndex()
                            if (fromTab != null && toTab != null) {
                                val dir = if (toTab >= fromTab) 1 else -1
                                fadeIn(CadenceMotion.emphasized(240)) +
                                    slideInHorizontally(CadenceMotion.emphasized(260)) { dir * it / 12 }
                            } else {
                                fadeIn(CadenceMotion.emphasized(240)) +
                                    slideInHorizontally(CadenceMotion.emphasized(260)) { -it / 12 }
                            }
                        },
                        popExitTransition = {
                            val fromTab = initialState.destination.topLevelIndex()
                            val toTab = targetState.destination.topLevelIndex()
                            if (fromTab != null && toTab != null) {
                                val dir = if (toTab >= fromTab) -1 else 1
                                fadeOut(CadenceMotion.sheetExit()) +
                                    slideOutHorizontally(CadenceMotion.sheetExit()) { dir * it / 14 }
                            } else {
                                fadeOut(CadenceMotion.sheetExit()) +
                                    slideOutHorizontally(CadenceMotion.sheetExit()) { it / 5 }
                            }
                        }
                    ) {
                        composable<HomeRoute> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = topPadding)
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
                                        navigateTopLevel(SettingsRoute)
                                    },
                                    onOpenDiscover = {
                                        navigateTopLevel(DiscoverRoute)
                                    }
                                )
                            }
                        }

                        composable<DiscoverRoute> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = topPadding)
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
                                    .padding(top = topPadding)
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
                                    .padding(top = topPadding)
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
                                    },
                                    externalBenQuery = benTypingQuery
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
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = topPadding)
                            ) {
                                SettingsScreen(
                                    bottomPadding = bottomPadding,
                                    onBack = { navController.popBackStack() },
                                    onBeforeSignOut = {
                                        mainViewModel.stopCloudSync()
                                    },
                                    showStandaloneTopBar = false
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isPlayerExpanded && currentSong != null,
                enter = slideInVertically(CadenceMotion.sheetEnter()) { it } +
                    fadeIn(CadenceMotion.emphasized(240)),
                exit = slideOutVertically(CadenceMotion.sheetExit()) { it } +
                    fadeOut(CadenceMotion.sheetExit()),
                modifier = Modifier.align(Alignment.Center)
            ) {
                val fullVisibilityScope = this
                currentSong?.let { song ->
                    FullPlayerSheet(
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = fullVisibilityScope,
                        song = song,
                        isPlaying = isPlaying,
                        isAudioActivelyPlaying = isAudioActivelyPlaying,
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
                        playingFromLabel = playingFromContext,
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
                        onOpenSettings = { navigateTopLevel(SettingsRoute) },
                        onOpenBenDance = { showBenDanceMode = true }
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
                val quickSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                ModalBottomSheet(
                    onDismissRequest = { showQuickMenuSheet = false },
                    modifier = Modifier.glassRimOverlay(quickSheetShape),
                    shape = quickSheetShape,
                    containerColor = if (liquidGlass) {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.84f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    contentColor = TextPrimary,
                    tonalElevation = 0.dp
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
                            isPlaying = isAudioActivelyPlaying,
                            onMascotClick = {
                                showQuickMenuSheet = false
                                triggerBenSearchSequence()
                            }
                        )
                        Spacer(Modifier.height(4.dp))
                        HairlineDivider()

                        QuickMenuRow(
                            icon = Icons.Outlined.AutoAwesome,
                            title = "Ben Dance Mode",
                            subtitle = "Fullscreen 60fps dancing Ben stage (Portrait & Landscape)",
                            onClick = {
                                showQuickMenuSheet = false
                                showBenDanceMode = true
                            }
                        )
                        QuickMenuRow(
                            icon = Icons.Outlined.Settings,
                            title = "Settings & Customization",
                            subtitle = "Crossfade, speed, album-art tinting & battery protection",
                            onClick = {
                                showQuickMenuSheet = false
                                navigateTopLevel(SettingsRoute)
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

            availableUpdate?.let { update ->
                UpdateDialog(
                    update = update,
                    updateManager = updateManager,
                    onDismiss = { availableUpdate = null }
                )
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

            // Fullscreen Ben Dance Mode overlay (Portrait & Landscape)
            AnimatedVisibility(
                visible = showBenDanceMode,
                enter = fadeIn(CadenceMotion.emphasized(240)),
                exit = fadeOut(CadenceMotion.sheetExit())
            ) {
                BenDanceFullscreenStage(
                    song = currentSong,
                    isPlaying = isAudioActivelyPlaying,
                    accentColor = MaterialTheme.colorScheme.primary,
                    audioMetricsSampler = audioMetricsSampler,
                    mood = mascotMood,
                    onTogglePlayPause = { playerViewModel.playerConnection.togglePlayPause() },
                    onPrevious = { playerViewModel.playerConnection.seekToPrevious() },
                    onNext = { playerViewModel.playerConnection.seekToNext() },
                    onClose = { showBenDanceMode = false }
                )
            }

            // Ben Animated On-Screen Keyboard during SEARCH_TYPING
            AnimatedVisibility(
                visible = benKeyboardVisible,
                enter = slideInVertically(CadenceMotion.sheetEnter()) { it } + fadeIn(CadenceMotion.emphasized(200)),
                exit = slideOutVertically(CadenceMotion.sheetExit()) { it } + fadeOut(CadenceMotion.sheetExit()),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                BenAnimatedKeyboardOverlay(
                    highlightedKey = benHighlightedKey,
                    accentColor = MaterialTheme.colorScheme.primary,
                    typedPreview = benTypingQuery.orEmpty(),
                    onPositioned = { keyboardBoundsInRoot = it }
                )
            }

            // Search click ripple feedback ring
            if (benClickRippleProgress in 0f..1f) {
                val rippleCenter = benClickRippleLocal
                val rippleFraction = benClickRippleProgress
                val rippleAccent = MaterialTheme.colorScheme.primary
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = (14.dp.toPx() + 34.dp.toPx() * rippleFraction)
                    drawCircle(
                        color = rippleAccent.copy(alpha = (1f - rippleFraction) * 0.85f),
                        radius = radius,
                        center = rippleCenter,
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                }
            }

            // 60fps floating Ben Mascot overlay during Search-and-Play sequence
            if (benStageMode != BenStageMode.DOCKED && benStageMode != BenStageMode.SEARCH_FLASH) {
                BenFloatingOverlay(
                    positionProvider = { benPosLocal },
                    accentColor = MaterialTheme.colorScheme.primary,
                    isPlaying = isAudioActivelyPlaying,
                    audioMetricsSampler = audioMetricsSampler,
                    mood = mascotMood,
                    happyBurstKey = benOverlayBurstSeq,
                    walkSpeed = benWalkSpeed,
                    walkFacingX = benWalkFacingX,
                    overrideLookOffset = benOverrideLook
                )
            }

            // White transition flash overlay returning cleanly back to Home with new song
            if (benFlashAlpha > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = benFlashAlpha }
                        .background(Color.White)
                )
            }
        }
        }
        }
        }
    }
}

@Composable
private fun CadenceTopHeader(
    eyebrow: String,
    title: String,
    showInlineNavIcons: Boolean,
    currentDestination: NavDestination?,
    isPlaying: Boolean,
    onSearchIconPositioned: (Offset) -> Unit,
    onNavigate: (Any) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .graphicsLayer { clip = false },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        ) {
            Text(
                text = eyebrow,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.graphicsLayer { clip = false },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (showInlineNavIcons) {
                headerNavDestinations.forEach { dest ->
                    val selected = when (dest.route) {
                        HomeRoute -> currentDestination == null || currentDestination.hasRoute<HomeRoute>()
                        SearchRoute -> currentDestination?.hasRoute<SearchRoute>() == true
                        LibraryRoute -> currentDestination?.hasRoute<LibraryRoute>() == true
                        SettingsRoute -> currentDestination?.hasRoute<SettingsRoute>() == true
                        else -> false
                    }
                    TopHeaderNavButton(
                        icon = if (selected) dest.selectedIcon else dest.unselectedIcon,
                        contentDescription = dest.label,
                        selected = selected,
                        onClick = { onNavigate(dest.route) },
                        modifier = Modifier
                            .testTag(dest.testTag)
                            .then(
                                if (dest.route == SearchRoute) {
                                    Modifier.onGloballyPositioned { coords ->
                                        onSearchIconPositioned(coords.boundsInRoot().center)
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    )
                }
            }

            // Ben permanently anchored directly inside the Stitch top-right dot slot
            BenTopRightBadge(
                size = 26.dp,
                accentColor = MaterialTheme.colorScheme.primary,
                isPlaying = isPlaying,
                reportHomeAnchor = true
            )
        }
    }
}

@Composable
private fun TopHeaderNavButton(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        animationSpec = CadenceMotion.emphasized(200),
        label = "header_nav_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        animationSpec = CadenceMotion.emphasized(200),
        label = "header_nav_fg"
    )

    Box(
        modifier = modifier
            .size(40.dp)
            .tactilePress(interactionSource)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(20.dp)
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
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BenFloatingOverlay(
    positionProvider: () -> Offset,
    accentColor: Color,
    isPlaying: Boolean,
    audioMetricsSampler: () -> AudioReactiveMetrics,
    mood: MascotMood,
    happyBurstKey: Int,
    walkSpeed: Float,
    walkFacingX: Float,
    overrideLookOffset: Offset?
) {
    val sizeDp = 42.dp
    val halfPx = with(LocalDensity.current) { (sizeDp * 0.5f).toPx() }
    Box(
        modifier = Modifier.graphicsLayer {
            val p = positionProvider()
            translationX = p.x - halfPx
            translationY = p.y - halfPx
            clip = false
        }
    ) {
        BenMascotCanvas(
            size = sizeDp,
            accentColor = accentColor,
            isPlaying = isPlaying,
            audioMetricsSampler = audioMetricsSampler,
            mood = mood,
            happyBurstKey = happyBurstKey,
            walkSpeed = walkSpeed,
            walkFacingX = walkFacingX,
            overrideLookOffset = overrideLookOffset
        )
    }
}

private val BEN_KB_ROW_1 = listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P")
private val BEN_KB_ROW_2 = listOf("A", "S", "D", "F", "G", "H", "J", "K", "L")
private val BEN_KB_ROW_3 = listOf("Z", "X", "C", "V", "B", "N", "M")

private fun benKeyTokenForChar(ch: Char): String = when {
    ch == ' ' -> "SPACE"
    ch.isDigit() -> "123"
    ch.uppercaseChar().toString() in BEN_KB_ROW_1 ||
        ch.uppercaseChar().toString() in BEN_KB_ROW_2 ||
        ch.uppercaseChar().toString() in BEN_KB_ROW_3 -> ch.uppercaseChar().toString()
    else -> "SPACE"
}

private fun benKeyXFraction(token: String): Float {
    val r1 = BEN_KB_ROW_1.indexOf(token)
    if (r1 >= 0) return (r1 + 0.5f) / BEN_KB_ROW_1.size
    val r2 = BEN_KB_ROW_2.indexOf(token)
    if (r2 >= 0) return 0.05f + (r2 + 0.5f) / (BEN_KB_ROW_2.size + 1f)
    val r3 = BEN_KB_ROW_3.indexOf(token)
    if (r3 >= 0) return 0.14f + (r3 + 0.5f) / (BEN_KB_ROW_3.size + 3f)
    return when (token) {
        "123" -> 0.10f
        "ENTER" -> 0.88f
        else -> 0.50f
    }
}

@Composable
private fun BenAnimatedKeyboardOverlay(
    highlightedKey: String?,
    accentColor: Color,
    typedPreview: String,
    onPositioned: (Rect) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .navigationBarsPadding()
            .padding(bottom = 6.dp)
            .onGloballyPositioned { onPositioned(it.boundsInRoot()) }
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xF511141C))
            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "BEN SEARCH",
                style = MaterialTheme.typography.labelSmall,
                color = accentColor,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
            Text(
                text = if (typedPreview.isBlank()) "Choosing a track..." else "\"$typedPreview\"",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.82f),
                maxLines = 1
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BEN_KB_ROW_1.forEach { key ->
                BenKeyboardKey(
                    label = key,
                    isHighlighted = highlightedKey == key,
                    accentColor = accentColor,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BEN_KB_ROW_2.forEach { key ->
                BenKeyboardKey(
                    label = key,
                    isHighlighted = highlightedKey == key,
                    accentColor = accentColor,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.weight(1.1f))
            BEN_KB_ROW_3.forEach { key ->
                BenKeyboardKey(
                    label = key,
                    isHighlighted = highlightedKey == key,
                    accentColor = accentColor,
                    modifier = Modifier.weight(1f)
                )
            }
            Box(
                modifier = Modifier
                    .weight(1.4f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Backspace,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BenKeyboardKey(
                label = "123",
                isHighlighted = highlightedKey == "123",
                accentColor = accentColor,
                modifier = Modifier.weight(1.3f)
            )
            BenKeyboardKey(
                label = "SPACE",
                isHighlighted = highlightedKey == "SPACE",
                accentColor = accentColor,
                modifier = Modifier.weight(4.4f)
            )
            val enterLit = highlightedKey == "ENTER"
            val enterScale by animateFloatAsState(
                targetValue = if (enterLit) 1.07f else 1f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessHigh),
                label = "enter_scale"
            )
            Box(
                modifier = Modifier
                    .weight(1.8f)
                    .height(38.dp)
                    .graphicsLayer {
                        scaleX = enterScale
                        scaleY = enterScale
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (enterLit) accentColor else accentColor.copy(alpha = 0.28f))
                    .border(
                        1.dp,
                        if (enterLit) Color.White else accentColor.copy(alpha = 0.7f),
                        RoundedCornerShape(10.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardReturn,
                    contentDescription = "Enter",
                    tint = if (enterLit) Color.Black else Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun BenKeyboardKey(
    label: String,
    isHighlighted: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        targetValue = if (isHighlighted) 1.12f else 1f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = Spring.StiffnessHigh),
        label = "key_scale_$label"
    )
    val bgColor = if (isHighlighted) accentColor else Color.White.copy(alpha = 0.11f)
    val textColor = if (isHighlighted) Color.Black else Color.White

    Box(
        modifier = modifier
            .height(38.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(
                1.dp,
                if (isHighlighted) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.08f),
                RoundedCornerShape(8.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = if (label.length > 2) 11.sp else 14.sp,
            fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}
