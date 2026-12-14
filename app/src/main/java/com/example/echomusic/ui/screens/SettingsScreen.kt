package com.example.echomusic.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DensitySmall
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.echomusic.domain.model.AudioQuality
import com.example.echomusic.domain.model.StreamEngine
import com.example.echomusic.domain.model.ThemePreset
import com.example.echomusic.ui.authStateFlow
import com.example.echomusic.ui.components.FlatOutlinedButton
import com.example.echomusic.ui.components.FlatSolidButton
import com.example.echomusic.ui.components.HairlineDivider
import com.example.echomusic.ui.components.HapticIconButton
import com.example.echomusic.ui.components.formatDurationMs
import com.example.echomusic.ui.components.rememberAppHaptics
import com.example.echomusic.ui.components.tactileClickable
import com.example.echomusic.ui.theme.HairlineBorder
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
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val maxCacheSizeMb by viewModel.maxCacheSizeMb.collectAsStateWithLifecycle()
    val streamEngine by viewModel.streamEngine.collectAsStateWithLifecycle()
    val crossSourceFallback by viewModel.crossSourceFallback.collectAsStateWithLifecycle()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()
    val sleepTimerRemainingMs by viewModel.sleepTimerRemainingMs.collectAsStateWithLifecycle()
    val audioSessionId by viewModel.audioSessionId.collectAsStateWithLifecycle()
    val isSyncingYouTube by viewModel.isSyncingYouTube.collectAsStateWithLifecycle()
    val isImportingPlaylist by viewModel.isImportingPlaylist.collectAsStateWithLifecycle()
    val ytSyncMessage by viewModel.ytSyncMessage.collectAsStateWithLifecycle()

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
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
    var authLoading by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var showImportPlaylistDialog by remember { mutableStateOf(false) }
    var importPlaylistUrl by remember { mutableStateOf("") }
    var showDangerZoneDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("Settings", style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        HapticIconButton(
                            onClick = onBack,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
                HairlineDivider()
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .testTag("settings_screen"),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = bottomPadding + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Account & Cloud Sync
                item {
                    SettingsGroup(title = "Account & Cloud Sync") {
                        val signedInUser = currentUser
                        if (signedInUser == null) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Local library mode",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Sign in with Google to sync liked songs, playlists, and playback history across your devices.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!authError.isNullOrBlank()) {
                                    Text(
                                        text = authError!!,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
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
                                            }
                                        )
                                    },
                                    enabled = !authLoading,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .testTag("google_sign_in_button")
                                ) {
                                    if (authLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Text("Sign in with Google", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = signedInUser.displayName ?: "Signed in",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = signedInUser.email ?: "Synced with Google",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FlatOutlinedButton(
                                        onClick = {
                                            signOutUser(
                                                credentialManager = credentialManager,
                                                scope = scope,
                                                beforeSignOut = onBeforeSignOut,
                                                onSignOutComplete = {
                                                    scope.launch { snackbarHostState.showSnackbar("Signed out") }
                                                }
                                            )
                                        },
                                        modifier = Modifier.testTag("sign_out_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Sign Out")
                                    }
                                }
                                HairlineDivider()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "YouTube Music",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "Quietly sync or import a playlist",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FlatOutlinedButton(
                                            onClick = { showImportPlaylistDialog = true },
                                            enabled = !isImportingPlaylist,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .height(34.dp)
                                                .testTag("settings_import_playlist_button")
                                        ) {
                                            if (isImportingPlaylist) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(13.dp),
                                                    strokeWidth = 1.8.dp,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            } else {
                                                Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Link", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                        FlatOutlinedButton(
                                            onClick = {
                                                activity?.let { act ->
                                                    viewModel.syncYouTubeMusic(act) { pendingIntent ->
                                                        ytConsentLauncher.launch(
                                                            IntentSenderRequest.Builder(pendingIntent).build()
                                                        )
                                                    }
                                                }
                                            },
                                            enabled = !isSyncingYouTube,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .height(34.dp)
                                                .testTag("settings_sync_youtube_button")
                                        ) {
                                            if (isSyncingYouTube) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(13.dp),
                                                    strokeWidth = 1.8.dp,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Spacer(Modifier.width(5.dp))
                                                Text("Syncing", style = MaterialTheme.typography.labelMedium)
                                            } else {
                                                Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Sync", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Audio, Crossfade & Speed
                item {
                    SettingsGroup(title = "Audio & Playback") {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                        Icons.Outlined.CompareArrows,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text("Crossfade", style = MaterialTheme.typography.titleMedium)
                                }
                                Text(
                                    text = if (crossfadeSeconds == 0) "Off" else "${crossfadeSeconds}s",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = "Smoothly blend the end of one song into the start of the next.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = crossfadeSeconds.toFloat(),
                                onValueChange = { raw ->
                                    val sec = raw.roundToInt().coerceIn(0, 12)
                                    if (sec != crossfadeSeconds) {
                                        haptics.tick()
                                        viewModel.setCrossfadeSeconds(sec)
                                    }
                                },
                                valueRange = 0f..12f,
                                steps = 11,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                ),
                                modifier = Modifier.testTag("crossfade_slider")
                            )
                        }

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        SettingsSwitchRow(
                            icon = Icons.Outlined.GraphicEq,
                            title = "Gapless Playback",
                            subtitle = "Zero pause between back-to-back album tracks",
                            checked = gaplessPlayback,
                            testTag = "gapless_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setGaplessPlayback(it)
                            }
                        )

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Speed,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text("Playback speed", style = MaterialTheme.typography.titleMedium)
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val speeds = listOf(0.75f to "0.75x", 1.0f to "1.0x", 1.25f to "1.25x", 1.5f to "1.5x")
                                items(speeds) { (speedVal, label) ->
                                    val selected = kotlin.math.abs(playbackSpeed - speedVal) < 0.02f
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            haptics.tick()
                                            viewModel.setPlaybackSpeed(speedVal)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selected,
                                            borderColor = HairlineBorder,
                                            selectedBorderColor = MaterialTheme.colorScheme.primary
                                        )
                                    )
                                }
                            }
                        }

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.HighQuality,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Preferred stream bitrate",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AudioQuality.entries.forEach { quality ->
                                    val selected = quality == audioQuality
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            haptics.tick()
                                            viewModel.setAudioQuality(quality)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        label = { Text(quality.name.lowercase().replaceFirstChar { it.uppercase() }) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selected,
                                            borderColor = HairlineBorder,
                                            selectedBorderColor = MaterialTheme.colorScheme.primary
                                        ),
                                        modifier = Modifier.testTag("quality_chip_${quality.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Hub,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Stream Extraction Engine",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Text(
                                text = streamEngine.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(StreamEngine.entries) { engine ->
                                    val selected = engine == streamEngine
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            haptics.tick()
                                            viewModel.setStreamEngine(engine)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        label = { Text(engine.displayName) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selected,
                                            borderColor = HairlineBorder,
                                            selectedBorderColor = MaterialTheme.colorScheme.primary
                                        ),
                                        modifier = Modifier.testTag("stream_engine_chip_${engine.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        SettingsSwitchRow(
                            icon = Icons.Outlined.SwapHoriz,
                            title = "Cross-Source Fallback",
                            subtitle = "Automatically match unavailable tracks across BravePipe, eXtended InnerTube, SoundCloud, Audius & Bandcamp",
                            checked = crossSourceFallback,
                            testTag = "cross_source_fallback_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setCrossSourceFallback(it)
                            }
                        )

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        SettingsSwitchRow(
                            icon = Icons.Outlined.OndemandVideo,
                            title = "Auto-Open Video Mode",
                            subtitle = "Automatically display video surface for YouTube video tracks",
                            checked = autoPlayVideo,
                            testTag = "auto_video_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setAutoPlayVideo(it)
                            }
                        )
                    }
                }

                // Dynamic Tinting & SlimMusic Customization
                item {
                    SettingsGroup(title = "SlimMusic Appearance & Tinting") {
                        SettingsSwitchRow(
                            icon = Icons.Outlined.AutoAwesome,
                            title = "Dynamic Album-Art Tinting",
                            subtitle = "Adapt app accents & ambient surface tint to the current cover",
                            checked = dynamicArtworkAccent,
                            testTag = "dynamic_accent_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setDynamicArtworkAccent(it)
                            }
                        )

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                        Icons.Outlined.BlurOn,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text("Ambient Cover Glow", style = MaterialTheme.typography.titleMedium)
                                }
                                Text(
                                    text = "${(ambientGlowIntensity * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = ambientGlowIntensity,
                                onValueChange = { viewModel.setAmbientGlowIntensity(it) },
                                valueRange = 0f..1f,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                            )
                        }

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Palette,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text("Fallback Accent Preset", style = MaterialTheme.typography.titleMedium)
                            }
                            Spacer(Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    val matchSelected = dynamicArtworkAccent
                                    val matchColor = MaterialTheme.colorScheme.primary
                                    Column(
                                        modifier = Modifier
                                            .width(92.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (matchSelected) MaterialTheme.colorScheme.surfaceContainerHigh
                                                else MaterialTheme.colorScheme.background
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (matchSelected) matchColor else HairlineBorder,
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                            .tactileClickable { viewModel.setDynamicArtworkAccent(true) }
                                            .padding(horizontal = 8.dp, vertical = 10.dp)
                                            .testTag("theme_preset_dynamic"),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                                .border(1.5.dp, matchColor, RoundedCornerShape(8.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.AutoAwesome,
                                                contentDescription = "Match current song",
                                                tint = matchColor,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Text(
                                            text = "Match Cover",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (matchSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (matchSelected) matchColor else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                    }
                                }
                                items(ThemePreset.entries) { preset ->
                                    val selected = !dynamicArtworkAccent && preset == themePreset
                                    val swatchAccent = Color(preset.accentHex)
                                    Column(
                                        modifier = Modifier
                                            .width(92.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (selected) MaterialTheme.colorScheme.surfaceContainerHigh
                                                else MaterialTheme.colorScheme.background
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (selected) swatchAccent else HairlineBorder,
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                            .tactileClickable { viewModel.setThemePreset(preset) }
                                            .padding(horizontal = 8.dp, vertical = 10.dp)
                                            .testTag("theme_preset_${preset.name.lowercase()}"),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(swatchAccent),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (selected) {
                                                 Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = "Selected theme",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = preset.displayName,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selected) swatchAccent else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        SettingsSwitchRow(
                            icon = Icons.Outlined.Tune,
                            title = "Slim Line Corner Accents",
                            subtitle = "Precision geometric corner markers on active cards",
                            checked = slimLineAccents,
                            testTag = "slim_line_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setSlimLineAccents(it)
                            }
                        )

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        SettingsSwitchRow(
                            icon = Icons.Outlined.DensitySmall,
                            title = "Compact Track Rows",
                            subtitle = "Tighter vertical density for long playlists & search",
                            checked = compactRows,
                            testTag = "compact_rows_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setCompactRows(it)
                            }
                        )

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        SettingsSwitchRow(
                            icon = Icons.Outlined.Contrast,
                            title = "Pure AMOLED Black",
                            subtitle = "True #000000 canvas instead of #0B0C0E deep charcoal",
                            checked = pureAmoledBlack,
                            testTag = "amoled_switch",
                            onToggle = {
                                haptics.tick()
                                viewModel.setPureAmoledBlack(it)
                            }
                        )

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        SettingsSwitchRow(
                            icon = Icons.Outlined.TouchApp,
                            title = "Tactile Haptics",
                            subtitle = "Subtle vibration response on player & dock actions",
                            checked = hapticsEnabled,
                            testTag = "haptics_switch",
                            onToggle = {
                                viewModel.setHapticsEnabled(it)
                            }
                        )
                    }
                }

                // Sleep Timer
                item {
                    SettingsGroup(title = "Sleep Timer") {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Bedtime,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = sleepTimerRemainingMs?.let { "Pausing in ${formatDurationMs(it)}" }
                                        ?: "Automatically pause playback",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(0 to "Off", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m").forEach { (mins, label) ->
                                    val isActive = mins == 0 && sleepTimerRemainingMs == null
                                    FilterChip(
                                        selected = isActive,
                                        onClick = {
                                            haptics.tick()
                                            if (mins == 0) viewModel.cancelSleepTimer()
                                            else viewModel.startSleepTimer(mins)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = isActive,
                                            borderColor = HairlineBorder,
                                            selectedBorderColor = MaterialTheme.colorScheme.primary
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                // Equalizer & Cache
                item {
                    SettingsGroup(title = "Audio Effects & Storage") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tactileClickable {
                                    val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                                        putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
                                        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                                        putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                                    }
                                    try {
                                        context.startActivity(intent)
                                    } catch (_: ActivityNotFoundException) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("No system equalizer app found on this device.")
                                        }
                                    }
                                }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Equalizer,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text("System Equalizer", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Open device audio effects panel",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Cache Size Limit", style = MaterialTheme.typography.titleMedium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val limits = listOf(256 to "256 MB", 512 to "512 MB", 1024 to "1 GB", 2048 to "2 GB")
                                items(limits) { (mb, label) ->
                                    val selected = maxCacheSizeMb == mb
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            haptics.tick()
                                            viewModel.setMaxCacheSizeMb(mb)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selected,
                                            borderColor = HairlineBorder,
                                            selectedBorderColor = MaterialTheme.colorScheme.primary
                                        )
                                    )
                                }
                            }
                        }

                        HairlineDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Media Cache", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = formatBytes(cacheSizeBytes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FlatOutlinedButton(
                                onClick = {
                                    viewModel.clearCache()
                                    scope.launch { snackbarHostState.showSnackbar("Media cache cleared") }
                                },
                                modifier = Modifier.testTag("clear_cache_button")
                            ) {
                                Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Clear Cache")
                            }
                        }
                    }
                }

                // Danger Zone
                item {
                    SettingsGroup(
                        title = "Danger Zone",
                        headerColor = MaterialTheme.colorScheme.error
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Reset FYP & Suggested Discovery",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        text = "Clears all suggested tracks, mood feeds, swipe queue and artist preference scores. Your playlists and library stay completely safe.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                FlatOutlinedButton(
                                    onClick = { showDangerZoneDialog = true },
                                    borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                                    contentColor = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.testTag("reset_fyp_button")
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteSweep,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reset FYP")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDangerZoneDialog) {
        AlertDialog(
            onDismissRequest = { showDangerZoneDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Reset FYP & Recommendations?", color = MaterialTheme.colorScheme.error) },
            text = {
                Text(
                    text = "This will completely clear your For You recommendations, artist taste learning, and swipe discovery deck so they start fresh.\n\nYour playlists, created tracks, and downloaded files will NOT be touched.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.confirm()
                        viewModel.clearFypAndDiscovery {
                            scope.launch {
                                snackbarHostState.showSnackbar("FYP & Swipe recommendations have been reset")
                            }
                        }
                        showDangerZoneDialog = false
                    }
                ) {
                    Text("Reset", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDangerZoneDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showImportPlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showImportPlaylistDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Import Playlist Link") },
            text = {
                OutlinedTextField(
                    value = importPlaylistUrl,
                    onValueChange = { importPlaylistUrl = it },
                    label = { Text("YouTube or SoundCloud link / ID") },
                    placeholder = { Text("https://music.youtube.com/playlist?list=...") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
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
    headerColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = headerColor,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tactileClickable { onToggle(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            modifier = Modifier.testTag(testTag)
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB used"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) "%.2f GB used".format(mb / 1024.0) else "%.1f MB used".format(mb)
}
