package com.whisperbubble.postprocess

import com.whisperbubble.data.PostProcessLevel
import com.whisperbubble.data.PostProcessProvider
import com.whisperbubble.data.PromptCatalog
import com.whisperbubble.data.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class PostProcessor(
    private val promptCatalog: PromptCatalog
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun process(rawText: String, settings: UserSettings): String {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return ""
        if (settings.postProcessLevel == PostProcessLevel.OFF) return trimmed
        if (settings.postProcessProvider == PostProcessProvider.NONE) return trimmed

        val systemPrompt = promptCatalog.systemPromptFor(settings.postProcessLevel)
        if (systemPrompt.isBlank()) return trimmed

        return runCatching {
            when (settings.postProcessProvider) {
                PostProcessProvider.NONE -> trimmed
                PostProcessProvider.GEMINI -> {
                    if (settings.geminiApiKey.isBlank()) return trimmed
                    callGemini(
                        apiKey = settings.geminiApiKey.trim(),
                        model = settings.geminiModel.trim().ifBlank { "gemini-2.5-flash" },
                        systemPrompt = systemPrompt,
                        userText = trimmed
                    )
                }
                PostProcessProvider.OPENAI -> {
                    if (settings.openAiApiKey.isBlank()) return trimmed
                    callOpenAiCompatible(
                        baseUrl = "https://api.openai.com/v1",
                        apiKey = settings.openAiApiKey.trim(),
                        model = settings.openAiLlmModel.trim().ifBlank { "gpt-4o-mini" },
                        systemPrompt = systemPrompt,
                        userText = trimmed
                    )
                }
                PostProcessProvider.CLAUDE -> {
                    if (settings.claudeApiKey.isBlank()) return trimmed
                    callClaude(
                        apiKey = settings.claudeApiKey.trim(),
                        model = settings.claudeModel.trim().ifBlank { "claude-3-5-haiku-latest" },
                        systemPrompt = systemPrompt,
                        userText = trimmed
                    )
                }
                PostProcessProvider.OPENAI_COMPATIBLE -> {
                    if (settings.customApiKey.isBlank() || settings.customBaseUrl.isBlank()) return trimmed
                    callOpenAiCompatible(
                        baseUrl = settings.customBaseUrl.trim(),
                        apiKey = settings.customApiKey.trim(),
                        model = settings.customLlmModel.trim(),
                        systemPrompt = systemPrompt,
                        userText = trimmed
                    )
                }
            }
        }.getOrElse {
            // Graceful fallback to raw transcription if offline or API fails
            trimmed
        }.ifBlank { trimmed }
    }

    private suspend fun callGemini(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userText: String
    ): String = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("system_instruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", JsonPrimitive(systemPrompt)) })
                })
            })
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", JsonPrimitive(userText)) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", JsonPrimitive(0.1))
            })
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val req = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Gemini HTTP ${resp.code}")
            val root = json.parseToJsonElement(body).jsonObject
            val parts = root["candidates"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray
                ?: return@withContext userText
            parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }.joinToString("").trim()
        }
    }

    private suspend fun callOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userText: String
    ): String = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("model", JsonPrimitive(model))
            put("temperature", JsonPrimitive(0.1))
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", JsonPrimitive("system"))
                    put("content", JsonPrimitive(systemPrompt))
                })
                add(buildJsonObject {
                    put("role", JsonPrimitive("user"))
                    put("content", JsonPrimitive(userText))
                })
            })
        }

        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("OpenAI HTTP ${resp.code}")
            val root = json.parseToJsonElement(body).jsonObject
            root["choices"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.content
                ?.trim().orEmpty()
        }
    }

    private suspend fun callClaude(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userText: String
    ): String = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("model", JsonPrimitive(model))
            put("max_tokens", JsonPrimitive(2048))
            put("temperature", JsonPrimitive(0.1))
            put("system", JsonPrimitive(systemPrompt))
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", JsonPrimitive("user"))
                    put("content", JsonPrimitive(userText))
                })
            })
        }

        val req = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Claude HTTP ${resp.code}")
            val root = json.parseToJsonElement(body).jsonObject
            root["content"]?.jsonArray
                ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }
                ?.joinToString("")?.trim().orEmpty()
        }
    }
}
