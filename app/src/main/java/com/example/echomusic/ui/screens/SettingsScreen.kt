package com.example.echomusic.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.echomusic.domain.model.AudioQuality
import com.example.echomusic.domain.model.StreamEngine
import com.example.echomusic.domain.model.ThemePreset
import com.example.echomusic.ui.authStateFlow
import com.example.echomusic.ui.safeCurrentFirebaseUser
import com.example.echomusic.ui.components.FlatSolidButton
import com.example.echomusic.ui.components.HapticIconButton
import com.example.echomusic.ui.components.StitchSwitch
import com.example.echomusic.ui.components.rememberAppHaptics
import com.example.echomusic.ui.components.rememberScrollTickHaptics
import com.example.echomusic.ui.components.tactileClickable
import com.example.echomusic.ui.theme.GlassDropdownMenu
import com.example.echomusic.ui.theme.HairlineBorder
import com.example.echomusic.ui.theme.LocalSlimTheme
import com.example.echomusic.ui.theme.glassDialogColor
import com.example.echomusic.ui.theme.glassDialogWindow
import com.example.echomusic.ui.theme.glassRimOverlay
import com.example.echomusic.ui.theme.liquidGlass
import com.example.echomusic.ui.theme.scrollMotionBlur
import com.example.echomusic.ui.viewmodel.SettingsViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    bottomPadding: Dp,
    onBack: () -> Unit,
    onBeforeSignOut: () -> Unit,
    showStandaloneTopBar: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val audioQuality by viewModel.audioQuality.collectAsStateWithLifecycle()
    val themePreset by viewModel.themePreset.collectAsStateWithLifecycle()
    val dynamicArtworkAccent by viewModel.dynamicArtworkAccent.collectAsStateWithLifecycle()
    val pureAmoledBlack by viewModel.pureAmoledBlack.collectAsStateWithLifecycle()
    val gaplessPlayback by viewModel.gaplessPlayback.collectAsStateWithLifecycle()
    val crossfadeSeconds by viewModel.crossfadeSeconds.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val ambientGlowIntensity by viewModel.ambientGlowIntensity.collectAsStateWithLifecycle()
    val slimLineAccents by viewModel.slimLineAccents.collectAsStateWithLifecycle()
    val compactRows by viewModel.compactRows.collectAsStateWithLifecycle()
    val autoPlayVideo by viewModel.autoPlayVideo.collectAsStateWithLifecycle()
    val maxCacheSizeMb by viewModel.maxCacheSizeMb.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val streamEngine by viewModel.streamEngine.collectAsStateWithLifecycle()
    val crossSourceFallback by viewModel.crossSourceFallback.collectAsStateWithLifecycle()
    val preventKilling by viewModel.preventKilling.collectAsStateWithLifecycle()
    val liquidGlass by viewModel.liquidGlass.collectAsStateWithLifecycle()
    val scrollMotionBlur by viewModel.scrollMotionBlur.collectAsStateWithLifecycle()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()
    val isSyncingYouTube by viewModel.isSyncingYouTube.collectAsStateWithLifecycle()
    val isImportingPlaylist by viewModel.isImportingPlaylist.collectAsStateWithLifecycle()
    val ytSyncMessage by viewModel.ytSyncMessage.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    rememberScrollTickHaptics(listState)

    val activity = context.findActivity()
    val ytConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        activity?.let { act -> viewModel.onYouTubeConsentResult(act, result.resultCode, result.data) }
    }

    LaunchedEffect(ytSyncMessage) {
        val msg = ytSyncMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearYtSyncMessage()
    }

    val currentUser by remember { authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = remember { safeCurrentFirebaseUser() })
    var authLoading by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var showImportPlaylistDialog by remember { mutableStateOf(false) }
    var importPlaylistUrl by remember { mutableStateOf("") }
    var engineMenuExpanded by remember { mutableStateOf(false) }
    var themeMenuExpanded by remember { mutableStateOf(false) }

    val legacyGoogleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        completeLegacyGoogleSignIn(
            context = context,
            resultCode = result.resultCode,
            data = result.data,
            onAuthSuccess = {
                haptics.confirm()
                authLoading = false
                scope.launch { snackbarHostState.showSnackbar("Signed in and syncing library") }
            },
            onAuthError = { msg ->
                authLoading = false
                authError = msg
            },
            onAuthCancelled = { authLoading = false },
            scope = scope
        )
    }

    Scaffold(
        topBar = {
            if (showStandaloneTopBar) {
                TopAppBar(
                    title = {
                        Text(
                            "Settings",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    navigationIcon = {
                        HapticIconButton(
                            onClick = onBack,
                            contentColor = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = if (showStandaloneTopBar) MaterialTheme.colorScheme.background else Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        contentWindowInsets = if (showStandaloneTopBar) ScaffoldDefaults.contentWindowInsets else WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .scrollMotionBlur(listState)
                    .testTag("settings_screen"),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = if (showStandaloneTopBar) 12.dp else 8.dp,
                    bottom = bottomPadding + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Section 1: Playback & audio (matches Stitch borderless xl group)
                item(key = "settings_playback") {
                    SettingsGroup(title = "Playback & audio") {
                        SettingsSwitchRow(
                            title = "Crossfade",
                            subtitle = if (crossfadeSeconds > 0) "Smooth ${crossfadeSeconds}-second transition" else "Direct track transition",
                            checked = crossfadeSeconds > 0,
                            testTag = "crossfade_switch",
                            onToggle = { enabled ->
                                haptics.tick()
                                viewModel.setCrossfadeSeconds(if (enabled) 3 else 0)
                            }
                        )

                        AnimatedVisibility(
                            visible = crossfadeSeconds > 0,
                            enter = fadeIn() + androidx.compose.animation.expandVertically(),
                            exit = fadeOut() + androidx.compose.animation.shrinkVertically()
                        ) {
                            SettingsSliderRow(
                                title = "Crossfade duration",
                                valueLabel = "${crossfadeSeconds}s",
                                value = crossfadeSeconds.toFloat(),
                                valueRange = 1f..12f,
                                steps = 10,
                                testTag = "crossfade_duration_slider",
                                onValueChange = { value ->
                                    val seconds = value.roundToInt().coerceIn(1, 12)
                                    if (seconds != crossfadeSeconds) {
                                        haptics.tick()
                                        viewModel.setCrossfadeSeconds(seconds)
                                    }
                                },
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }

                        SettingsSwitchRow(
                            title = "Gapless playback",
                            subtitle = "Continue seamlessly into the next track",
                            checked = gaplessPlayback,
                            testTag = "gapless_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setGaplessPlayback(it)
                            }
                        )

                        SettingsSliderRow(
                            title = "Playback speed",
                            valueLabel = "%.2fx".format(playbackSpeed),
                            value = playbackSpeed,
                            valueRange = 0.5f..2.0f,
                            steps = 14,
                            testTag = "playback_speed_slider",
                            onValueChange = { value ->
                                val speed = (value * 20f).roundToInt() / 20f
                                if (speed != playbackSpeed) {
                                    haptics.tick()
                                    viewModel.setPlaybackSpeed(speed)
                                }
                            },
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        SettingsSwitchRow(
                            title = "Autoplay video",
                            subtitle = "Show video automatically when a track has one",
                            checked = autoPlayVideo,
                            testTag = "autoplay_video_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setAutoPlayVideo(it)
                            }
                        )

                        SettingsSwitchRow(
                            title = "High audio quality",
                            subtitle = when (audioQuality) {
                                AudioQuality.HIGH -> "Stream in highest quality (320 kbps)"
                                AudioQuality.MEDIUM -> "Balanced data usage"
                                AudioQuality.LOW -> "Data saver bitrate"
                            },
                            checked = audioQuality == AudioQuality.HIGH,
                            testTag = "quality_high_switch",
                            onToggle = { high ->
                                haptics.tick()
                                viewModel.setAudioQuality(if (high) AudioQuality.HIGH else AudioQuality.MEDIUM)
                            }
                        )

                        Box {
                            SettingsActionRow(
                                title = "Stream engine",
                                subtitle = streamEngine.displayName,
                                buttonLabel = "Change",
                                onButtonClick = { engineMenuExpanded = true }
                            )
                            GlassDropdownMenu(
                                expanded = engineMenuExpanded,
                                onDismissRequest = { engineMenuExpanded = false }
                            ) {
                                StreamEngine.entries.forEach { engine ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = engine.displayName,
                                                color = if (engine == streamEngine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        onClick = {
                                            haptics.tick()
                                            engineMenuExpanded = false
                                            viewModel.setStreamEngine(engine)
                                        }
                                    )
                                }
                            }
                        }

                        SettingsSwitchRow(
                            title = "Backup stream mirrors",
                            subtitle = "Try backup mirrors for the same track when the main stream fails",
                            checked = crossSourceFallback,
                            testTag = "cross_source_fallback_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setCrossSourceFallback(it)
                            }
                        )
                    }
                }

                // Section 2: Appearance
                item(key = "settings_appearance") {
                    SettingsGroup(title = "Appearance") {
                        Box {
                            SettingsActionRow(
                                title = "Theme preset",
                                subtitle = themePreset.displayName,
                                buttonLabel = "Change",
                                onButtonClick = { themeMenuExpanded = true }
                            )
                            GlassDropdownMenu(
                                expanded = themeMenuExpanded,
                                onDismissRequest = { themeMenuExpanded = false }
                            ) {
                                ThemePreset.entries.forEach { preset ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = preset.displayName,
                                                color = if (preset == themePreset) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        onClick = {
                                            haptics.tick()
                                            themeMenuExpanded = false
                                            viewModel.setThemePreset(preset)
                                        }
                                    )
                                }
                            }
                        }

                        SettingsSwitchRow(
                            title = "Liquid Glass",
                            subtitle = "Frosted, see-through glass player bar and queue sheet",
                            checked = liquidGlass,
                            testTag = "liquid_glass_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setLiquidGlass(it)
                            }
                        )

                        if (liquidGlass) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .liquidGlass(
                                            shape = RoundedCornerShape(22.dp),
                                            accent = MaterialTheme.colorScheme.primary
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Liquid Glass preview",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        SettingsSwitchRow(
                            title = "Scroll motion blur",
                            subtitle = "Subtle blur when lists scroll fast (Android 12+, off in battery saver)",
                            checked = scrollMotionBlur,
                            testTag = "scroll_motion_blur_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setScrollMotionBlur(it)
                            }
                        )

                        SettingsSwitchRow(
                            title = "Dynamic cover tinting",
                            subtitle = "Adapt dark palette accent to album cover",
                            checked = dynamicArtworkAccent,
                            testTag = "dynamic_accent_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setDynamicArtworkAccent(it)
                            }
                        )

                        SettingsSliderRow(
                            title = "Ambient glow",
                            valueLabel = "${(ambientGlowIntensity * 100f).roundToInt()}%",
                            value = ambientGlowIntensity,
                            valueRange = 0f..1f,
                            steps = 9,
                            testTag = "ambient_glow_slider",
                            onValueChange = { value ->
                                val stepped = (value * 10f).roundToInt() / 10f
                                if (stepped != ambientGlowIntensity) {
                                    haptics.tick()
                                    viewModel.setAmbientGlowIntensity(stepped)
                                }
                            },
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        SettingsSwitchRow(
                            title = "Pure AMOLED black",
                            subtitle = "True #000000 canvas instead of deep slate",
                            checked = pureAmoledBlack,
                            testTag = "amoled_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setPureAmoledBlack(it)
                            }
                        )

                        SettingsSwitchRow(
                            title = "Slim line accents",
                            subtitle = "Thin hairline accents on cards and dividers",
                            checked = slimLineAccents,
                            testTag = "slim_line_accents_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setSlimLineAccents(it)
                            }
                        )

                        SettingsSwitchRow(
                            title = "Compact rows",
                            subtitle = "Fit more tracks on screen with tighter rows",
                            checked = compactRows,
                            testTag = "compact_rows_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setCompactRows(it)
                            }
                        )

                        SettingsSwitchRow(
                            title = "Tactile haptics",
                            subtitle = "Subtle vibration response on player & scroll",
                            checked = hapticsEnabled,
                            testTag = "haptics_switch",
                            onToggle = {
                                viewModel.setHapticsEnabled(it)
                            }
                        )
                    }
                }

                // Section 3: Downloads & protection
                item(key = "settings_storage") {
                    SettingsGroup(title = "Downloads & protection") {
                        SettingsSwitchRow(
                            title = "Prevent Android from Killing",
                            subtitle = "Keep background playback & lockscreen controls active",
                            checked = preventKilling,
                            testTag = "prevent_killing_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setPreventKilling(it)
                            }
                        )

                        SettingsActionRow(
                            title = "Battery optimization",
                            subtitle = "Set SlimMusic to Unrestricted if background skips stall",
                            buttonLabel = "Open",
                            onButtonClick = {
                                val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                try {
                                    context.startActivity(batteryIntent)
                                } catch (_: ActivityNotFoundException) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Open Android Settings -> Battery to set SlimMusic to Unrestricted")
                                    }
                                }
                            }
                        )

                        SettingsSliderRow(
                            title = "Offline cache limit",
                            valueLabel = "$maxCacheSizeMb MB",
                            value = maxCacheSizeMb.toFloat(),
                            valueRange = 128f..2048f,
                            steps = 14,
                            testTag = "cache_limit_slider",
                            onValueChange = { value ->
                                val sizeMb = ((value / 128f).roundToInt() * 128).coerceIn(128, 2048)
                                if (sizeMb != maxCacheSizeMb) {
                                    haptics.tick()
                                    viewModel.setMaxCacheSizeMb(sizeMb)
                                }
                            },
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        SettingsActionRow(
                            title = "Offline cache",
                            subtitle = formatBytes(cacheSizeBytes),
                            buttonLabel = "Clear",
                            buttonTestTag = "clear_cache_button",
                            onButtonClick = {
                                haptics.tap()
                                viewModel.clearCache()
                                scope.launch { snackbarHostState.showSnackbar("Media cache cleared") }
                            }
                        )
                    }
                }

                // Section 4: Account & sync
                item(key = "settings_account") {
                    SettingsGroup(title = "Account & sync") {
                        val signedInUser = currentUser
                        if (signedInUser == null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Google account",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = authError ?: "Sync playlists, likes, and playback history",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (!authError.isNullOrBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                FlatSolidButton(
                                    onClick = {
                                        authError = null
                                        authLoading = true
                                        onGoogleSignInClicked(
                                            context = context,
                                            credentialManager = credentialManager,
                                            onAuthSuccess = {
                                                haptics.confirm()
                                                authLoading = false
                                                scope.launch { snackbarHostState.showSnackbar("Signed in and syncing library") }
                                            },
                                            onAuthError = { msg ->
                                                authLoading = false
                                                authError = msg
                                            },
                                            scope = scope,
                                            onAuthCancelled = {
                                                authLoading = false
                                            },
                                            onFallbackToLegacy = {
                                                val intent = buildLegacyGoogleSignInIntent(context)
                                                if (intent == null) {
                                                    authLoading = false
                                                    authError = "Unable to launch Google Sign-In on this device"
                                                } else {
                                                    legacyGoogleLauncher.launch(intent)
                                                }
                                            }
                                        )
                                    },
                                    enabled = !authLoading,
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .height(38.dp)
                                        .testTag("google_sign_in_button")
                                ) {
                                    if (authLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Text("Sign in", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        } else {
                            SettingsActionRow(
                                title = signedInUser.displayName ?: "Signed in",
                                subtitle = signedInUser.email ?: "Synced with Google",
                                buttonLabel = "Sign out",
                                buttonTestTag = "sign_out_button",
                                onButtonClick = {
                                    signOutUser(
                                        context = context,
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        beforeSignOut = onBeforeSignOut,
                                        onSignOutComplete = {
                                            scope.launch { snackbarHostState.showSnackbar("Signed out") }
                                        }
                                    )
                                }
                            )

                            SettingsActionRow(
                                title = "YouTube Music",
                                subtitle = if (isSyncingYouTube) "Syncing library..." else "Sync library playlists",
                                buttonLabel = if (isSyncingYouTube) "Syncing" else "Sync",
                                buttonEnabled = !isSyncingYouTube,
                                buttonTestTag = "settings_sync_youtube_button",
                                onButtonClick = {
                                    activity?.let { act ->
                                        viewModel.syncYouTubeMusic(act) { pendingIntent ->
                                            ytConsentLauncher.launch(
                                                IntentSenderRequest.Builder(pendingIntent).build()
                                            )
                                        }
                                    }
                                }
                            )

                            SettingsActionRow(
                                title = "Import playlist",
                                subtitle = if (isImportingPlaylist) "Importing..." else "Import from YouTube or SoundCloud link",
                                buttonLabel = "Link",
                                buttonEnabled = !isImportingPlaylist,
                                buttonTestTag = "settings_import_playlist_button",
                                onButtonClick = { showImportPlaylistDialog = true }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showImportPlaylistDialog) {
        val importDialogShape = RoundedCornerShape(28.dp)
        AlertDialog(
            onDismissRequest = { showImportPlaylistDialog = false },
            modifier = Modifier
                .glassDialogWindow()
                .glassRimOverlay(importDialogShape),
            shape = importDialogShape,
            containerColor = glassDialogColor(),
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("Import Playlist Link") },
            text = {
                OutlinedTextField(
                    value = importPlaylistUrl,
                    onValueChange = { importPlaylistUrl = it },
                    label = { Text("YouTube or SoundCloud link / ID") },
                    placeholder = { Text("https://music.youtube.com/playlist?list=...") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        cursorColor = MaterialTheme.colorScheme.primary,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = HairlineBorder,
                        focusedLabelColor = MaterialTheme.colorScheme.primary,
                        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (importPlaylistUrl.isNotBlank()) {
                            haptics.confirm()
                            viewModel.importPlaylistByUrl(importPlaylistUrl)
                            importPlaylistUrl = ""
                            showImportPlaylistDialog = false
                        }
                    }
                ) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportPlaylistDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit
) {
    val glass = LocalSlimTheme.current.liquidGlass
    val glassFloatSpec = spring<Float>(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow)
    val glassColorSpec = spring<Color>(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow)
    val glassProgress by animateFloatAsState(
        targetValue = if (glass) 1f else 0f,
        animationSpec = glassFloatSpec,
        label = "settings_group_glass"
    )
    val baseColor by animateColorAsState(
        targetValue = if (glass) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = glassColorSpec,
        label = "settings_group_base"
    )
    val shape = RoundedCornerShape(28.dp)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(
                    shape = shape,
                    accent = MaterialTheme.colorScheme.primary,
                    enabled = true,
                    glow = 12.dp,
                    progress = { glassProgress }
                )
                .clip(shape)
                .background(baseColor)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .tactileClickable { onToggle(!checked) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        StitchSwitch(
            checked = checked,
            onCheckedChange = onToggle,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingsSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    testTag: String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    buttonLabel: String,
    buttonEnabled: Boolean = true,
    buttonTestTag: String? = null,
    onButtonClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .tactileClickable(enabled = buttonEnabled, onClick = onButtonClick)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .then(if (buttonTestTag != null) Modifier.testTag(buttonTestTag) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = buttonLabel,
                style = MaterialTheme.typography.labelLarge,
                color = if (buttonEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB used"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) "%.2f GB used".format(mb / 1024.0) else "%.1f MB used".format(mb)
}
