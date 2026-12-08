package com.whisperbubble.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.whisperbubble.R
import com.whisperbubble.WhisperBubbleApp
import com.whisperbubble.data.BubbleAnimationStyle
import com.whisperbubble.data.PostProcessLevel
import com.whisperbubble.data.PostProcessProvider
import com.whisperbubble.data.SttProvider
import com.whisperbubble.data.UserSettings
import com.whisperbubble.ui.theme.MacGreenBright
import com.whisperbubble.ui.theme.MacGreenCore
import com.whisperbubble.ui.theme.MacGreenDeep
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsTab(
    app: WhisperBubbleApp,
    settings: UserSettings
) {
    val context = LocalContext.current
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
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)

        // 0. Bubble Appearance & Animation
        SectionCard(stringResource(R.string.section_bubble_anim)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                BubbleAnimationStyle.entries.forEach { style ->
                    FilterChip(
                        selected = settings.bubbleAnimationStyle == style,
                        onClick = { save { it.copy(bubbleAnimationStyle = style) } },
                        label = { Text(stringResource(style.labelRes)) }
                    )
                }
            }
            Text(
                text = stringResource(settings.bubbleAnimationStyle.descRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                BubbleAnimationPreview(style = settings.bubbleAnimationStyle)
            }
        }

        // 1. STT Engine
        SectionCard(stringResource(R.string.section_stt)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SttProvider.entries.forEach { provider ->
                    FilterChip(
                        selected = settings.sttProvider == provider,
                        onClick = { save { it.copy(sttProvider = provider) } },
                        label = { Text(stringResource(provider.labelRes)) }
                    )
                }
            }

            Text(stringResource(R.string.label_language), style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "auto" to R.string.lang_auto,
                    "ru" to R.string.lang_ru,
                    "en" to R.string.lang_en
                ).forEach { (code, labelRes) ->
                    FilterChip(
                        selected = settings.language == code,
                        onClick = { save { it.copy(language = code) } },
                        label = { Text(stringResource(labelRes)) }
                    )
                }
            }

            SettingsTextField(
                label = stringResource(R.string.label_dictionary),
                value = settings.customDictionary,
                onValueChange = { v -> save { it.copy(customDictionary = v) } }
            )

            if (settings.sttProvider == SttProvider.LOCAL_WHISPER) {
                Text(
                    stringResource(R.string.label_whisper_threads, settings.whisperThreads),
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

        // 2. Unified Post-processing & API Keys (Wispr Flow style)
        SectionCard(stringResource(R.string.section_postprocess)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PostProcessLevel.entries.forEach { level ->
                    FilterChip(
                        selected = settings.postProcessLevel == level,
                        onClick = { save { it.copy(postProcessLevel = level) } },
                        label = { Text(stringResource(level.labelRes)) }
                    )
                }
            }

            Text(
                text = stringResource(settings.postProcessLevel.descRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (settings.postProcessLevel != PostProcessLevel.OFF) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.label_allow_profanity), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.subtitle_allow_profanity),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.allowProfanity,
                        onCheckedChange = { checked -> save { it.copy(allowProfanity = checked) } }
                    )
                }

                SettingsTextField(
                    label = stringResource(R.string.label_custom_pp_prompt),
                    value = settings.customPostProcessPrompt,
                    onValueChange = { v -> save { it.copy(customPostProcessPrompt = v) } }
                )
            }

            if (settings.postProcessLevel != PostProcessLevel.OFF || settings.sttProvider != SttProvider.LOCAL_WHISPER) {
                val activeProvider = if (settings.postProcessProvider == PostProcessProvider.NONE) {
                    PostProcessProvider.GEMINI
                } else {
                    settings.postProcessProvider
                }

                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.section_api_keys), style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        PostProcessProvider.GEMINI to (if (settings.geminiApiKey.isNotBlank()) "● Gemini" else "Gemini"),
                        PostProcessProvider.OPENAI to (if (settings.openAiApiKey.isNotBlank()) "● OpenAI" else "OpenAI"),
                        PostProcessProvider.CLAUDE to (if (settings.claudeApiKey.isNotBlank()) "● Claude" else "Claude"),
                        PostProcessProvider.OPENAI_COMPATIBLE to (if (settings.customApiKey.isNotBlank()) "● Custom" else "Custom")
                    ).forEach { (provider, label) ->
                        FilterChip(
                            selected = activeProvider == provider,
                            onClick = { save { it.copy(postProcessProvider = provider) } },
                            label = { Text(label) }
                        )
                    }
                }

                when (activeProvider) {
                    PostProcessProvider.GEMINI, PostProcessProvider.NONE -> {
                        SecretField(
                            label = stringResource(R.string.label_gemini_key),
                            value = settings.geminiApiKey,
                            onValueChange = { v -> save { it.copy(geminiApiKey = v) } }
                        )
                        SettingsTextField(
                            label = stringResource(R.string.label_gemini_model),
                            value = settings.geminiModel,
                            onValueChange = { v -> save { it.copy(geminiModel = v) } }
                        )
                    }
                    PostProcessProvider.OPENAI -> {
                        SecretField(
                            label = stringResource(R.string.label_openai_key),
                            value = settings.openAiApiKey,
                            onValueChange = { v -> save { it.copy(openAiApiKey = v) } }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SettingsTextField(
                                label = stringResource(R.string.label_stt_model),
                                value = settings.openAiSttModel,
                                onValueChange = { v -> save { it.copy(openAiSttModel = v) } },
                                modifier = Modifier.weight(1f)
                            )
                            SettingsTextField(
                                label = stringResource(R.string.label_llm_model),
                                value = settings.openAiLlmModel,
                                onValueChange = { v -> save { it.copy(openAiLlmModel = v) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    PostProcessProvider.CLAUDE -> {
                        SecretField(
                            label = stringResource(R.string.label_claude_key),
                            value = settings.claudeApiKey,
                            onValueChange = { v -> save { it.copy(claudeApiKey = v) } }
                        )
                        SettingsTextField(
                            label = stringResource(R.string.label_claude_model),
                            value = settings.claudeModel,
                            onValueChange = { v -> save { it.copy(claudeModel = v) } }
                        )
                    }
                    PostProcessProvider.OPENAI_COMPATIBLE -> {
                        Text(stringResource(R.string.label_custom_section), style = MaterialTheme.typography.labelLarge)
                        SettingsTextField(
                            label = stringResource(R.string.label_base_url),
                            value = settings.customBaseUrl,
                            onValueChange = { v -> save { it.copy(customBaseUrl = v) } }
                        )
                        SecretField(
                            label = stringResource(R.string.label_custom_key),
                            value = settings.customApiKey,
                            onValueChange = { v -> save { it.copy(customApiKey = v) } }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SettingsTextField(
                                label = stringResource(R.string.label_stt_model),
                                value = settings.customSttModel,
                                onValueChange = { v -> save { it.copy(customSttModel = v) } },
                                modifier = Modifier.weight(1f)
                            )
                            SettingsTextField(
                                label = stringResource(R.string.label_llm_model),
                                value = settings.customLlmModel,
                                onValueChange = { v -> save { it.copy(customLlmModel = v) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (settings.postProcessLevel != PostProcessLevel.OFF) {
                    val providerName = stringResource(activeProvider.labelRes)
                    Text(
                        text = if (settings.isPostProcessingActive) {
                            stringResource(R.string.pp_active_hint, providerName)
                        } else {
                            stringResource(R.string.pp_inactive_hint, providerName)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (settings.isPostProcessingActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )

                    var testStatus by remember { mutableStateOf<String?>(null) }
                    var testIsOk by remember { mutableStateOf(false) }
                    var testIsErr by remember { mutableStateOf(false) }
                    var testing by remember { mutableStateOf(false) }

                    OutlinedButton(
                        onClick = {
                            testing = true
                            testIsOk = false
                            testIsErr = false
                            testStatus = context.getString(R.string.pp_test_sending)
                            scope.launch {
                                val t0 = System.currentTimeMillis()
                                val res = app.postProcessor.processDetailed(
                                    "ну короче вот завтра в два нет в три созвон по api",
                                    settings
                                )
                                val dt = System.currentTimeMillis() - t0
                                when {
                                    res.error != null -> {
                                        testIsErr = true
                                        testStatus = context.getString(R.string.pp_test_err, res.error)
                                    }
                                    res.applied -> {
                                        testIsOk = true
                                        testStatus = context.getString(R.string.pp_test_ok, dt, res.text)
                                    }
                                    else -> {
                                        testStatus = context.getString(R.string.pp_test_skipped)
                                    }
                                }
                                testing = false
                            }
                        },
                        enabled = !testing && settings.isPostProcessingActive,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(if (testing) R.string.btn_testing_pp else R.string.btn_test_pp))
                    }

                    testStatus?.let { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                testIsOk -> MaterialTheme.colorScheme.primary
                                testIsErr -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }

        // 4. Behavior
        SectionCard(stringResource(R.string.section_behavior)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.label_only_text_fields), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.subtitle_only_text_fields),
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
                    Text(stringResource(R.string.label_clipboard_fallback), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.subtitle_clipboard_fallback),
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
private fun SettingsTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth()
) {
    var localValue by remember { mutableStateOf(value) }
    var lastSaved by remember { mutableStateOf(value) }

    LaunchedEffect(value) {
        if (value != lastSaved && value != localValue) {
            localValue = value
            lastSaved = value
        }
    }

    LaunchedEffect(localValue) {
        if (localValue != lastSaved) {
            delay(300)
            lastSaved = localValue
            onValueChange(localValue)
        }
    }

    OutlinedTextField(
        value = localValue,
        onValueChange = { localValue = it },
        label = { Text(label) },
        singleLine = true,
        modifier = modifier
    )
}

@Composable
private fun SecretField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    var localValue by remember { mutableStateOf(value) }
    var lastSaved by remember { mutableStateOf(value) }

    LaunchedEffect(value) {
        if (value != lastSaved && value != localValue) {
            localValue = value
            lastSaved = value
        }
    }

    LaunchedEffect(localValue) {
        if (localValue != lastSaved) {
            delay(300)
            lastSaved = localValue
            onValueChange(localValue)
        }
    }

    OutlinedTextField(
        value = localValue,
        onValueChange = { localValue = it },
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun BubbleAnimationPreview(style: BubbleAnimationStyle) {
    val transition = rememberInfiniteTransition(label = "bubblePreview")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    Canvas(
        modifier = Modifier
            .width(156.dp)
            .height(54.dp)
    ) {
        val pad = 3.dp.toPx()
        val pillH = size.height - pad * 2f
        val radius = pillH / 2f

        // Dark pill background + macOS green rim
        drawRoundRect(
            color = Color(0xFF0D1410),
            topLeft = Offset(pad, pad),
            size = Size(size.width - pad * 2f, pillH),
            cornerRadius = CornerRadius(radius, radius)
        )
        drawRoundRect(
            color = MacGreenCore,
            topLeft = Offset(pad, pad),
            size = Size(size.width - pad * 2f, pillH),
            cornerRadius = CornerRadius(radius, radius),
            style = Stroke(width = 2.dp.toPx())
        )

        val cy = size.height / 2f
        when (style) {
            BubbleAnimationStyle.BARS -> {
                val barCount = 7
                val weights = floatArrayOf(0.55f, 0.78f, 0.95f, 1.0f, 0.95f, 0.78f, 0.55f)
                val leftPad = 18.dp.toPx()
                val rightPad = 36.dp.toPx()
                val usableW = size.width - leftPad - rightPad
                val barW = 4.8.dp.toPx()
                val maxH = size.height * 0.56f
                val step = usableW / barCount

                for (i in 0 until barCount) {
                    val v = (0.35f + 0.55f * ((sin(phase + i * 0.85f) + 1f) / 2f)) * weights[i]
                    val h = maxH * v
                    val x = leftPad + step * i + (step - barW) / 2f
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(MacGreenBright, MacGreenCore)),
                        topLeft = Offset(x, cy - h / 2f),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
                val stopCx = size.width - 21.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(MacGreenBright, MacGreenCore, MacGreenDeep),
                        center = Offset(stopCx, cy - 3.dp.toPx()),
                        radius = 12.dp.toPx()
                    ),
                    radius = 10.dp.toPx(),
                    center = Offset(stopCx, cy)
                )
            }
            BubbleAnimationStyle.WAVE -> {
                val leftPad = 16.dp.toPx()
                val rightPad = 36.dp.toPx()
                val usableW = size.width - leftPad - rightPad
                val amp = size.height * 0.25f

                val path = Path()
                val steps = 36
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val x = leftPad + t * usableW
                    val env = sin(t * PI).toFloat()
                    val y = cy + sin(t * 3f * 2f * PI + phase).toFloat() * amp * env
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = MacGreenBright,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                )

                val stopCx = size.width - 21.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(MacGreenBright, MacGreenCore, MacGreenDeep),
                        center = Offset(stopCx, cy - 3.dp.toPx()),
                        radius = 12.dp.toPx()
                    ),
                    radius = 10.dp.toPx(),
                    center = Offset(stopCx, cy)
                )
            }
            BubbleAnimationStyle.PULSE -> {
                val cx = size.width / 2f
                val pulse = (sin(phase) + 1f) / 2f
                drawCircle(
                    color = MacGreenBright.copy(alpha = 0.25f),
                    radius = (15 + pulse * 7).dp.toPx(),
                    center = Offset(cx, cy)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(MacGreenBright, MacGreenCore, MacGreenDeep),
                        center = Offset(cx, cy - 4.dp.toPx()),
                        radius = 16.dp.toPx()
                    ),
                    radius = 13.dp.toPx(),
                    center = Offset(cx, cy)
                )
            }
        }
    }
}
