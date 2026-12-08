package com.whisperbubble.stt

import android.util.Base64
import com.whisperbubble.audio.WavEncoder
import com.whisperbubble.data.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import com.whisperbubble.R
import com.whisperbubble.util.LocalizedException

class CloudSttClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun transcribeOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        model: String,
        language: String,
        samples: FloatArray
    ): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) throw LocalizedException(R.string.err_api_key_missing)

        val wavBytes = WavEncoder.encodePcm16(samples)
        val multipartBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                "audio.wav",
                wavBytes.toRequestBody("audio/wav".toMediaType())
            )
            .addFormDataPart("model", model)
            .addFormDataPart("response_format", "json")

        if (language.isNotBlank() && language != "auto") {
            multipartBuilder.addFormDataPart("language", language)
        }

        val cleanBase = baseUrl.trimEnd('/')
        val request = Request.Builder()
            .url("$cleanBase/audio/transcriptions")
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .post(multipartBuilder.build())
            .build()

        client.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("STT API ${response.code}: ${bodyStr.take(200)}")
            }
            val parsed = json.parseToJsonElement(bodyStr).jsonObject
            parsed["text"]?.jsonPrimitive?.content?.trim().orEmpty()
        }
    }

    suspend fun transcribeGemini(
        settings: UserSettings,
        samples: FloatArray
    ): String = withContext(Dispatchers.IO) {
        val apiKey = settings.geminiApiKey.trim()
        if (apiKey.isBlank()) throw LocalizedException(R.string.err_gemini_api_key_missing)

        val wavBytes = WavEncoder.encodePcm16(samples)
        val b64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
        val langHint = when (settings.language) {
            "ru" -> "Основной язык: русский (возможны английские термины)."
            "en" -> "Primary language: English."
            else -> "Определи язык автоматически."
        }

        val payload = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject {
                            put("text", JsonPrimitive("Транскрибируй это аудио дословно в текст. $langHint Верни только расшифрованный текст без пояснений."))
                        })
                        add(buildJsonObject {
                            put("inline_data", buildJsonObject {
                                put("mime_type", JsonPrimitive("audio/wav"))
                                put("data", JsonPrimitive(b64))
                            })
                        })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", JsonPrimitive(0.0))
            })
        }

        val model = settings.geminiModel.trim().ifBlank { "gemini-3.5-flash-lite" }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("Gemini STT ${response.code}: ${bodyStr.take(200)}")
            }
            extractGeminiText(bodyStr)
        }
    }

    private fun extractGeminiText(bodyStr: String): String {
        val root = json.parseToJsonElement(bodyStr).jsonObject
        val candidates = root["candidates"]?.jsonArray ?: return ""
        val first = candidates.firstOrNull()?.jsonObject ?: return ""
        val parts = first["content"]?.jsonObject?.get("parts")?.jsonArray ?: return ""
        return parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }.joinToString("").trim()
    }
}
