package com.whisperbubble.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whisperbubble.R
import com.whisperbubble.WhisperBubbleApp
import com.whisperbubble.data.UserSettings
import com.whisperbubble.data.WhisperModelInfo
import com.whisperbubble.service.ModelDownloadService
import kotlinx.coroutines.launch

@Composable
fun ModelsTab(
    app: WhisperBubbleApp,
    settings: UserSettings
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val downloadProgress by app.modelDownloader.activeDownload.collectAsStateWithLifecycle()
    val catalogVersion by app.modelDownloader.catalogVersion.collectAsStateWithLifecycle()

    @Suppress("UNUSED_EXPRESSION")
    catalogVersion

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(stringResource(R.string.models_title), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.models_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(app.modelCatalog.models, key = { it.id }) { model ->
            val downloaded = app.modelCatalog.isDownloaded(model)
            val isSelected = settings.selectedModelId == model.id
            val isDownloadingThis = downloadProgress?.modelId == model.id && downloadProgress?.error == null
            val errorForThis = if (downloadProgress?.modelId == model.id) downloadProgress?.error else null

            ModelCard(
                model = model,
                downloaded = downloaded,
                selected = isSelected,
                progress = if (isDownloadingThis) downloadProgress?.fraction else null,
                error = errorForThis,
                anyDownloading = downloadProgress != null && downloadProgress?.error == null,
                onSelect = {
                    scope.launch {
                        app.settingsRepository.update { it.copy(selectedModelId = model.id) }
                    }
                },
                onDownload = {
                    ModelDownloadService.startDownload(context, model.id)
                },
                onCancel = { ModelDownloadService.cancelDownload(context) },
                onDelete = {
                    app.modelDownloader.delete(model)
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
        onClick = { if (downloaded) onSelect() },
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (downloaded) {
                    RadioButton(
                        selected = selected,
                        onClick = onSelect
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (model.recommended) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.badge_recommended),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = model.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.model_size_desc, model.sizeMb, model.description),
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
                        Text(stringResource(R.string.btn_cancel))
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
                            text = stringResource(if (selected) R.string.model_active else R.string.model_downloaded_tap),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete_model))
                    }
                }
            } else {
                Button(
                    onClick = onDownload,
                    enabled = !anyDownloading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Download, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.btn_download_size, model.sizeMb))
                }
            }

            if (error != null) {
                Text(
                    text = stringResource(R.string.err_download_failed_resume, error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
