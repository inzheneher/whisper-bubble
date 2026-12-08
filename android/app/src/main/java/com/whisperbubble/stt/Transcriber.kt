package com.whisperbubble.stt

import com.whisperbubble.data.ModelCatalog
import com.whisperbubble.data.SttProvider
import com.whisperbubble.data.UserSettings
import com.whisperbubble.R
import com.whisperbubble.util.LocalizedException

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
                    ?: throw LocalizedException(R.string.err_model_not_selected)
                val file = catalog.modelFile(model)
                if (!catalog.isDownloaded(model)) {
                    throw LocalizedException(R.string.err_model_not_downloaded, model.name)
                }
                val text = localEngine.transcribe(
                    modelFile = file,
                    samples = samples,
                    language = settings.language,
                    numThreads = settings.whisperThreads,
                    initialPrompt = settings.whisperInitialPrompt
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
