package com.whisperbubble.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whisperbubble.R
import com.whisperbubble.WhisperBubbleApp
import com.whisperbubble.data.SttProvider
import com.whisperbubble.data.UserSettings
import com.whisperbubble.service.BubbleOverlayService
import com.whisperbubble.service.BubbleStateHolder
import com.whisperbubble.service.DictationAccessibilityService

@Composable
fun HomeTab(
    app: WhisperBubbleApp,
    settings: UserSettings,
    onNavigateToModels: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val bubbleState by BubbleStateHolder.state.collectAsStateWithLifecycle()

    var refreshTick by remember { mutableIntStateOf(0) }
    var testInput by remember { mutableStateOf("") }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshTick++ }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshTick++ }

    @Suppress("UNUSED_EXPRESSION")
    refreshTick

    val hasMic = ContextCompat.checkSelfPermission(
        context, Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED
    val hasOverlay = Settings.canDrawOverlays(context)
    val hasAccessibility = DictationAccessibilityService.isConnected
    val hasNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else true

    val selectedModel = app.modelCatalog.findById(settings.selectedModelId)
    val modelReady = settings.sttProvider != SttProvider.LOCAL_WHISPER ||
        (selectedModel != null && app.modelCatalog.isDownloaded(selectedModel))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "WhisperBubble",
            style = MaterialTheme.typography.headlineMedium
        )

        // Main Launch Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(if (bubbleState.serviceRunning) R.string.bubble_active else R.string.bubble_inactive),
                    style = MaterialTheme.typography.titleMedium
                )
                val ppStatus = when {
                    settings.postProcessLevel == com.whisperbubble.data.PostProcessLevel.OFF -> stringResource(R.string.pp_off)
                    settings.isPostProcessingActive -> "${stringResource(settings.postProcessLevel.labelRes)} (${stringResource(settings.postProcessProvider.labelRes)})"
                    else -> stringResource(R.string.pp_no_key)
                }
                Text(
                    text = stringResource(R.string.status_summary, stringResource(settings.sttProvider.labelRes), ppStatus),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!modelReady) {
                    OutlinedButton(
                        onClick = onNavigateToModels,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.btn_download_local_model, selectedModel?.name ?: "Whisper"))
                    }
                }

                Button(
                    onClick = {
                        if (bubbleState.serviceRunning) {
                            BubbleOverlayService.stop(context)
                        } else {
                            BubbleOverlayService.start(context)
                        }
                    },
                    enabled = hasMic && hasOverlay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (bubbleState.serviceRunning) Color(0xFFEF4444) else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = if (bubbleState.serviceRunning) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (bubbleState.serviceRunning) R.string.btn_hide_bubble else R.string.btn_show_bubble))
                }

                bubbleState.lastError?.let { err ->
                    Text(
                        text = stringResource(R.string.error_prefix, err),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        // Permissions Checklist
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.permissions_title), style = MaterialTheme.typography.titleMedium)

                PermissionRow(
                    title = stringResource(R.string.perm_mic_title),
                    subtitle = stringResource(R.string.perm_mic_subtitle),
                    granted = hasMic,
                    onGrant = { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                )
                PermissionRow(
                    title = stringResource(R.string.perm_overlay_title),
                    subtitle = stringResource(R.string.perm_overlay_subtitle),
                    granted = hasOverlay,
                    onGrant = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    }
                )
                PermissionRow(
                    title = stringResource(R.string.perm_accessibility_title),
                    subtitle = stringResource(R.string.perm_accessibility_subtitle),
                    granted = hasAccessibility,
                    onGrant = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    PermissionRow(
                        title = stringResource(R.string.perm_notifications_title),
                        subtitle = stringResource(R.string.perm_notifications_subtitle),
                        granted = hasNotifications,
                        onGrant = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    )
                }
            }
        }

        // Quick Test Field
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(R.string.test_dictation_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(R.string.test_dictation_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = testInput,
                    onValueChange = { testInput = it },
                    placeholder = { Text(stringResource(R.string.test_dictation_placeholder)) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onGrant: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (granted) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (!granted) {
            OutlinedButton(onClick = onGrant) {
                Text(stringResource(R.string.btn_grant))
            }
        }
    }
}
