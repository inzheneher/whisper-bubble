package com.whisperbubble.stt

import com.whisperbubble.data.ModelCatalog
import com.whisperbubble.data.SttProvider
import com.whisperbubble.data.UserSettings

data class TranscriptionResult(
    val text: String,
    val engineLabel: String
)

class Transcriber(
    private val catalog: ModelCatalog,
    private val localEngine: LocalWhisperEngine,
    private val cloudClient: CloudSttClient
) {
    suspend fun transcribe(samples: FloatArray, settings: UserSettings): TranscriptionResult {
        if (samples.size < 1600) { // < 100ms
            return TranscriptionResult("", settings.sttProvider.label)
        }

        return when (settings.sttProvider) {
            SttProvider.LOCAL_WHISPER -> {
                val model = catalog.findById(settings.selectedModelId)
                    ?: error("Модель не выбрана")
                val file = catalog.modelFile(model)
                if (!catalog.isDownloaded(model)) {
                    error("Сначала скачай модель «${model.name}» во вкладке Модели")
                }
                val text = localEngine.transcribe(
                    modelFile = file,
                    samples = samples,
                    language = settings.language,
                    numThreads = settings.whisperThreads
                )
                TranscriptionResult(text, "Local (${model.id})")
            }

            SttProvider.OPENAI -> {
                val text = cloudClient.transcribeOpenAiCompatible(
                    baseUrl = "https://api.openai.com/v1",
                    apiKey = settings.openAiApiKey,
                    model = settings.openAiSttModel.ifBlank { "gpt-4o-mini-transcribe" },
                    language = settings.language,
                    samples = samples
                )
                TranscriptionResult(text, "OpenAI (${settings.openAiSttModel})")
            }

            SttProvider.GEMINI -> {
                val text = cloudClient.transcribeGemini(settings, samples)
                TranscriptionResult(text, "Gemini (${settings.geminiModel})")
            }

            SttProvider.OPENAI_COMPATIBLE -> {
                val text = cloudClient.transcribeOpenAiCompatible(
                    baseUrl = settings.customBaseUrl,
                    apiKey = settings.customApiKey,
                    model = settings.customSttModel,
                    language = settings.language,
                    samples = samples
                )
                TranscriptionResult(text, "Custom (${settings.customSttModel})")
            }
        }
    }
}
