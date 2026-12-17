package com.example.echomusic.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.echomusic.ui.theme.glassDialogColor
import com.example.echomusic.ui.theme.glassDialogWindow
import com.example.echomusic.ui.theme.glassRimOverlay
import com.example.echomusic.update.UpdateInfo
import com.example.echomusic.update.UpdateManager
import kotlinx.coroutines.launch
import java.io.File

private enum class UpdatePhase { IDLE, DOWNLOADING, DOWNLOADED }

@Composable
fun UpdateDialog(
    update: UpdateInfo,
    updateManager: UpdateManager,
    onDismiss: () -> Unit
) {
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var phase by remember { mutableStateOf(UpdatePhase.IDLE) }
    var progress by remember { mutableFloatStateOf(0f) }
    var apkFile by remember { mutableStateOf<File?>(null) }
    var pendingInstall by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun tryInstall(file: File) {
        if (updateManager.canInstallPackages()) {
            pendingInstall = false
            if (!updateManager.installApk(file)) {
                errorMessage = "Could not open the installer."
            }
        } else {
            pendingInstall = true
            updateManager.openInstallPermissionSettings()
        }
    }

    // After the user allows installs from this app, continue the install on return.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && pendingInstall) {
                val file = apkFile
                if (file != null && updateManager.canInstallPackages()) {
                    pendingInstall = false
                    updateManager.installApk(file)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val dialogShape = RoundedCornerShape(28.dp)
    AlertDialog(
        onDismissRequest = { if (phase != UpdatePhase.DOWNLOADING) onDismiss() },
        modifier = Modifier
            .glassDialogWindow()
            .glassRimOverlay(dialogShape),
        shape = dialogShape,
        containerColor = glassDialogColor(),
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Update available", fontWeight = FontWeight.Bold)
                Text(
                    text = "SlimMusic ${update.versionName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "What's new",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = update.notes.ifBlank { "Bug fixes and improvements." },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                )
                if (phase == UpdatePhase.DOWNLOADING) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Downloading... ${(progress * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (phase == UpdatePhase.DOWNLOADED) {
                    Text(
                        text = "Download complete. Tap Install to finish.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                errorMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            when (phase) {
                UpdatePhase.IDLE -> TextButton(
                    onClick = {
                        haptics.confirm()
                        errorMessage = null
                        phase = UpdatePhase.DOWNLOADING
                        progress = 0f
                        scope.launch {
                            val file = updateManager.downloadApk(update) { p -> progress = p }
                            if (file != null) {
                                apkFile = file
                                phase = UpdatePhase.DOWNLOADED
                                tryInstall(file)
                            } else {
                                phase = UpdatePhase.IDLE
                                errorMessage = "Download failed. Check your connection and try again."
                            }
                        }
                    }
                ) {
                    Text("Download")
                }
                UpdatePhase.DOWNLOADING -> TextButton(onClick = {}, enabled = false) {
                    Text("Downloading...")
                }
                UpdatePhase.DOWNLOADED -> TextButton(
                    onClick = {
                        haptics.confirm()
                        errorMessage = null
                        apkFile?.let { tryInstall(it) }
                    }
                ) {
                    Text("Install")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (phase != UpdatePhase.DOWNLOADING) onDismiss() },
                enabled = phase != UpdatePhase.DOWNLOADING
            ) {
                Text("Later")
            }
        }
    )
}
