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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

data class PostProcessResult(
    val text: String,
    val applied: Boolean,
    val error: String? = null
)

class PostProcessor(
    private val promptCatalog: PromptCatalog
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun processDetailed(rawText: String, settings: UserSettings): PostProcessResult {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return PostProcessResult("", false)
        if (settings.postProcessLevel == PostProcessLevel.OFF) return PostProcessResult(trimmed, false)
        if (settings.postProcessProvider == PostProcessProvider.NONE) return PostProcessResult(trimmed, false)

        val basePrompt = promptCatalog.systemPromptFor(settings.postProcessLevel)
        if (basePrompt.isBlank()) return PostProcessResult(trimmed, false)
        val systemPrompt = buildEffectivePrompt(basePrompt, settings)

        return try {
            val cleaned = when (settings.postProcessProvider) {
                PostProcessProvider.NONE -> return PostProcessResult(trimmed, false)
                PostProcessProvider.GEMINI -> {
                    if (settings.geminiApiKey.isBlank()) return PostProcessResult(trimmed, false)
                    callGemini(
                        apiKey = settings.geminiApiKey.trim(),
                        model = settings.geminiModel.trim().ifBlank { "gemini-3.5-flash-lite" },
                        systemPrompt = systemPrompt,
                        userText = trimmed,
                        allowProfanity = settings.allowProfanity
                    )
                }
                PostProcessProvider.OPENAI -> {
                    if (settings.openAiApiKey.isBlank()) return PostProcessResult(trimmed, false)
                    callOpenAiCompatible(
                        baseUrl = "https://api.openai.com/v1",
                        apiKey = settings.openAiApiKey.trim(),
                        model = settings.openAiLlmModel.trim().ifBlank { "gpt-4o-mini" },
                        systemPrompt = systemPrompt,
                        userText = trimmed
                    )
                }
                PostProcessProvider.CLAUDE -> {
                    if (settings.claudeApiKey.isBlank()) return PostProcessResult(trimmed, false)
                    callClaude(
                        apiKey = settings.claudeApiKey.trim(),
                        model = settings.claudeModel.trim().ifBlank { "claude-3-5-haiku-latest" },
                        systemPrompt = systemPrompt,
                        userText = trimmed
                    )
                }
                PostProcessProvider.OPENAI_COMPATIBLE -> {
                    if (settings.customApiKey.isBlank() || settings.customBaseUrl.isBlank()) {
                        return PostProcessResult(trimmed, false)
                    }
                    callOpenAiCompatible(
                        baseUrl = settings.customBaseUrl.trim(),
                        apiKey = settings.customApiKey.trim(),
                        model = settings.customLlmModel.trim().ifBlank { UserSettings().customLlmModel },
                        systemPrompt = systemPrompt,
                        userText = trimmed
                    )
                }
            }
            // A blank answer (empty content, no candidates, safety block) means nothing was applied.
            if (cleaned.isBlank()) PostProcessResult(trimmed, applied = false)
            else PostProcessResult(cleaned, applied = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PostProcessResult(trimmed, applied = false, error = e.message ?: e.javaClass.simpleName)
        }
    }

    suspend fun process(rawText: String, settings: UserSettings): String =
        processDetailed(rawText, settings).text

    private fun buildEffectivePrompt(base: String, settings: UserSettings): String {
        val lines = mutableListOf(base)
        if (settings.allowProfanity) {
            lines.add("НЕ цензурируй и НЕ смягчай мат и ненормативную лексику — сохраняй их точно так, как сказал диктор, без звёздочек и эвфемизмов.")
        } else {
            lines.add("Аккуратно смягчай или убирай ненормативную лексику.")
        }
        val dict = settings.customDictionary.trim()
        if (dict.isNotEmpty()) {
            lines.add("Словарь терминов и имён (пиши их точно так): $dict")
        }
        val custom = settings.customPostProcessPrompt.trim()
        if (custom.isNotEmpty()) {
            lines.add("Дополнительные правила пользователя (строго соблюдай): $custom")
        }
        return lines.joinToString("\n")
    }

    private suspend fun callGemini(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userText: String,
        allowProfanity: Boolean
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
            if (allowProfanity) {
                put("safetySettings", buildJsonArray {
                    listOf(
                        "HARM_CATEGORY_HARASSMENT",
                        "HARM_CATEGORY_HATE_SPEECH",
                        "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                        "HARM_CATEGORY_DANGEROUS_CONTENT"
                    ).forEach { cat ->
                        add(buildJsonObject {
                            put("category", JsonPrimitive(cat))
                            put("threshold", JsonPrimitive("BLOCK_NONE"))
                        })
                    }
                })
            }
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val req = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Gemini HTTP ${resp.code}: ${body.take(180)}")
            val root = json.parseToJsonElement(body).jsonObject
            val parts = root["candidates"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray
                ?: return@withContext ""
            parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("").trim()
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
            if (!resp.isSuccessful) error("OpenAI HTTP ${resp.code}: ${body.take(180)}")
            val root = json.parseToJsonElement(body).jsonObject
            root["choices"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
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
            if (!resp.isSuccessful) error("Claude HTTP ${resp.code}: ${body.take(180)}")
            val root = json.parseToJsonElement(body).jsonObject
            root["content"]?.jsonArray
                ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                ?.joinToString("")?.trim().orEmpty()
        }
    }
}
