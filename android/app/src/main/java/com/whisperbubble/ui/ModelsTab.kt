package com.whisperbubble.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whisperbubble.WhisperBubbleApp
import com.whisperbubble.data.UserSettings
import com.whisperbubble.data.WhisperModelInfo
import kotlinx.coroutines.launch

@Composable
fun ModelsTab(
    app: WhisperBubbleApp,
    settings: UserSettings
) {
    val scope = rememberCoroutineScope()
    val downloadProgress by app.modelDownloader.activeDownload.collectAsStateWithLifecycle()
    var refreshTick by remember { mutableIntStateOf(0) }

    @Suppress("UNUSED_EXPRESSION")
    refreshTick

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Локальные модели", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Модели скачиваются напрямую с Hugging Face и работают 100% офлайн на телефоне.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(app.modelCatalog.models, key = { it.id }) { model ->
            val downloaded = app.modelCatalog.isDownloaded(model)
            val isSelected = settings.selectedModelId == model.id
            val isDownloadingThis = downloadProgress?.modelId == model.id

            ModelCard(
                model = model,
                downloaded = downloaded,
                selected = isSelected,
                progress = if (isDownloadingThis) downloadProgress?.fraction else null,
                error = if (isDownloadingThis) downloadProgress?.error else null,
                anyDownloading = downloadProgress != null,
                onSelect = {
                    scope.launch {
                        app.settingsRepository.update { it.copy(selectedModelId = model.id) }
                    }
                },
                onDownload = {
                    scope.launch {
                        app.modelDownloader.download(model)
                        if (app.modelCatalog.isDownloaded(model)) {
                            app.settingsRepository.update { it.copy(selectedModelId = model.id) }
                        }
                        refreshTick++
                    }
                },
                onCancel = { app.modelDownloader.cancelDownload() },
                onDelete = {
                    app.modelDownloader.delete(model)
                    refreshTick++
                }
            )
        }
    }
}

@Composable
private fun ModelCard(
    model: WhisperModelInfo,
    downloaded: Boolean,
    selected: Boolean,
    progress: Float?,
    error: String?,
    anyDownloading: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (selected && downloaded) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (downloaded) {
                    RadioButton(selected = selected, onClick = onSelect)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(model.name, style = MaterialTheme.typography.titleMedium)
                        if (model.recommended) {
                            AssistChip(
                                onClick = {},
                                label = { Text("Рекомендуется") }
                            )
                        }
                    }
                    Text(
                        text = "${model.sizeMb} МБ • ${model.description}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onCancel) {
                        Text("Отмена")
                    }
                }
            } else if (downloaded) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF34D399)
                        )
                        Text(
                            if (selected) "Выбрана" else "Скачана",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Удалить модель")
                    }
                }
            } else {
                Button(
                    onClick = onDownload,
                    enabled = !anyDownloading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Download, contentDescription = null)
                    Text("  Скачать (${model.sizeMb} МБ)")
                }
            }

            if (error != null) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
