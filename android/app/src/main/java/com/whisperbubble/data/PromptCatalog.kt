package com.whisperbubble.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class PromptCatalogFile(
    val version: Int = 1,
    val levels: Map<String, PromptLevelSpec> = emptyMap()
)

@Serializable
data class PromptLevelSpec(
    val label: String,
    val shortDescription: String,
    val systemPrompt: String
)

class PromptCatalog(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    private val catalog: PromptCatalogFile by lazy {
        val raw = context.assets.open("prompts.json").bufferedReader().use { it.readText() }
        json.decodeFromString<PromptCatalogFile>(raw)
    }

    fun specFor(level: PostProcessLevel): PromptLevelSpec? = catalog.levels[level.key]

    fun systemPromptFor(level: PostProcessLevel): String =
        catalog.levels[level.key]?.systemPrompt.orEmpty()
}
