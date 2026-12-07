package com.whisperbubble.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.whisperbubble.WhisperBubbleApp
import com.whisperbubble.data.PostProcessLevel
import com.whisperbubble.data.PostProcessProvider
import com.whisperbubble.data.SttProvider
import com.whisperbubble.data.UserSettings
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsTab(
    app: WhisperBubbleApp,
    settings: UserSettings
) {
    val scope = rememberCoroutineScope()
    fun save(transform: (UserSettings) -> UserSettings) {
        scope.launch { app.settingsRepository.update(transform) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Настройки", style = MaterialTheme.typography.headlineMedium)

        // 1. STT Engine
        SectionCard("Распознавание речи (STT)") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SttProvider.entries.forEach { provider ->
                    FilterChip(
                        selected = settings.sttProvider == provider,
                        onClick = { save { it.copy(sttProvider = provider) } },
                        label = { Text(provider.label) }
                    )
                }
            }

            Text("Язык", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ru" to "Русский", "en" to "English", "auto" to "Авто").forEach { (code, label) ->
                    FilterChip(
                        selected = settings.language == code,
                        onClick = { save { it.copy(language = code) } },
                        label = { Text(label) }
                    )
                }
            }

            if (settings.sttProvider == SttProvider.LOCAL_WHISPER) {
                Text(
                    "Потоки CPU для Whisper: ${settings.whisperThreads}",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = settings.whisperThreads.toFloat(),
                    onValueChange = { v -> save { it.copy(whisperThreads = v.roundToInt()) } },
                    valueRange = 2f..8f,
                    steps = 5
                )
            }
        }

        // 2. Post-processing (Wispr Flow style)
        SectionCard("Постобработка текста (как в Wispr Flow)") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PostProcessLevel.entries.forEach { level ->
                    FilterChip(
                        selected = settings.postProcessLevel == level,
                        onClick = { save { it.copy(postProcessLevel = level) } },
                        label = { Text(level.label) }
                    )
                }
            }

            val spec = app.promptCatalog.specFor(settings.postProcessLevel)
            if (spec != null) {
                Text(
                    text = spec.shortDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (settings.postProcessLevel != PostProcessLevel.OFF) {
                Spacer(Modifier.height(4.dp))
                Text("Провайдер постобработки", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PostProcessProvider.entries.forEach { provider ->
                        FilterChip(
                            selected = settings.postProcessProvider == provider,
                            onClick = { save { it.copy(postProcessProvider = provider) } },
                            label = { Text(provider.label) }
                        )
                    }
                }
                Text(
                    text = "Если нет сети или не указан ключ — автоматически вставится сырая расшифровка.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 3. API Keys
        SectionCard("API-ключи провайдеров") {
            SecretField(
                label = "Google Gemini API Key",
                value = settings.geminiApiKey,
                onValueChange = { v -> save { it.copy(geminiApiKey = v) } }
            )
            OutlinedTextField(
                value = settings.geminiModel,
                onValueChange = { v -> save { it.copy(geminiModel = v) } },
                label = { Text("Gemini Model") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(6.dp))
            SecretField(
                label = "OpenAI API Key",
                value = settings.openAiApiKey,
                onValueChange = { v -> save { it.copy(openAiApiKey = v) } }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = settings.openAiSttModel,
                    onValueChange = { v -> save { it.copy(openAiSttModel = v) } },
                    label = { Text("STT модель") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = settings.openAiLlmModel,
                    onValueChange = { v -> save { it.copy(openAiLlmModel = v) } },
                    label = { Text("LLM модель") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(6.dp))
            SecretField(
                label = "Anthropic Claude API Key (для постобработки)",
                value = settings.claudeApiKey,
                onValueChange = { v -> save { it.copy(claudeApiKey = v) } }
            )
            OutlinedTextField(
                value = settings.claudeModel,
                onValueChange = { v -> save { it.copy(claudeModel = v) } },
                label = { Text("Claude Model") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(6.dp))
            Text("OpenAI-совместимый (Groq, OpenRouter и др.)", style = MaterialTheme.typography.labelLarge)
            OutlinedTextField(
                value = settings.customBaseUrl,
                onValueChange = { v -> save { it.copy(customBaseUrl = v) } },
                label = { Text("Base URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            SecretField(
                label = "Custom API Key",
                value = settings.customApiKey,
                onValueChange = { v -> save { it.copy(customApiKey = v) } }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = settings.customSttModel,
                    onValueChange = { v -> save { it.copy(customSttModel = v) } },
                    label = { Text("STT модель") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = settings.customLlmModel,
                    onValueChange = { v -> save { it.copy(customLlmModel = v) } },
                    label = { Text("LLM модель") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 4. Behavior
        SectionCard("Поведение") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Только в текстовых полях", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Скрывать бабл, когда не выбрано поле ввода",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.onlyShowInTextFields,
                    onCheckedChange = { checked -> save { it.copy(onlyShowInTextFields = checked) } }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Копировать в буфер обмена", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Если активное поле ввода не найдено",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.copyToClipboardFallback,
                    onCheckedChange = { checked -> save { it.copy(copyToClipboardFallback = checked) } }
                )
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SecretField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}
