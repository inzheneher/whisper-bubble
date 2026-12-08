package com.whisperbubble.stt

import com.whisperbubble.R
import com.whisperbubble.data.ModelCatalog
import com.whisperbubble.data.SttProvider
import com.whisperbubble.data.UserSettings
import com.whisperbubble.data.WhisperModelInfo
import com.whisperbubble.util.LocalizedException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock

/** User-facing errors must be LocalizedException so the text follows the app locale. */
class TranscriberErrorsTest {

    private val samples = FloatArray(16000)
    private val model = WhisperModelInfo(
        id = "tiny", name = "Tiny", filename = "tiny.bin", url = "https://example.com/tiny.bin", sizeBytes = 2L * 1024 * 1024
    )

    private fun expectLocalized(block: suspend () -> Unit): LocalizedException {
        try {
            runBlocking { block() }
        } catch (e: LocalizedException) {
            return e
        } catch (e: Throwable) {
            fail("expected LocalizedException, got $e")
        }
        fail("expected LocalizedException, nothing thrown")
        throw AssertionError()
    }

    @Test
    fun unknownModelIdIsLocalized() {
        val catalog = mock(ModelCatalog::class.java)
        doReturn(null).`when`(catalog).findById("missing")
        val transcriber = Transcriber(catalog, mock(LocalWhisperEngine::class.java), CloudSttClient())

        val e = expectLocalized {
            transcriber.transcribe(samples, UserSettings(sttProvider = SttProvider.LOCAL_WHISPER, selectedModelId = "missing"))
        }
        assertEquals(R.string.err_model_not_selected, e.messageRes)
    }

    @Test
    fun notDownloadedModelIsLocalizedWithModelName() {
        val catalog = mock(ModelCatalog::class.java)
        doReturn(model).`when`(catalog).findById("tiny")
        doReturn(java.io.File("/nonexistent/tiny.bin")).`when`(catalog).modelFile(model)
        doReturn(false).`when`(catalog).isDownloaded(model)
        val transcriber = Transcriber(catalog, mock(LocalWhisperEngine::class.java), CloudSttClient())

        val e = expectLocalized {
            transcriber.transcribe(samples, UserSettings(sttProvider = SttProvider.LOCAL_WHISPER, selectedModelId = "tiny"))
        }
        assertEquals(R.string.err_model_not_downloaded, e.messageRes)
        assertEquals(listOf<Any>("Tiny"), e.formatArgs.toList())
    }

    @Test
    fun missingCloudKeysAreLocalized() {
        val client = CloudSttClient()
        val openAi = expectLocalized {
            client.transcribeOpenAiCompatible(
                baseUrl = "https://example.invalid/v1", apiKey = " ", model = "m", language = "auto", samples = samples
            )
        }
        assertEquals(R.string.err_api_key_missing, openAi.messageRes)

        val gemini = expectLocalized { client.transcribeGemini(UserSettings(geminiApiKey = " "), samples) }
        assertEquals(R.string.err_gemini_api_key_missing, gemini.messageRes)
    }

    @Test
    fun localizedMessageIsEnglishForLogs() {
        val msg = LocalizedException(R.string.err_model_not_selected).message.orEmpty()
        assertTrue(msg.all { it.code < 128 })
    }
}
