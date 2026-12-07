package com.whisperbubble.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class ModelCatalogFile(
    val version: Int = 1,
    val models: List<WhisperModelInfo> = emptyList()
)

@Serializable
data class WhisperModelInfo(
    val id: String,
    val name: String,
    val filename: String,
    val url: String,
    val sizeBytes: Long,
    val recommended: Boolean = false,
    val description: String = ""
) {
    val sizeMb: Int get() = (sizeBytes / (1024 * 1024)).toInt()
}

class ModelCatalog(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    val models: List<WhisperModelInfo> by lazy {
        val raw = context.assets.open("models.json").bufferedReader().use { it.readText() }
        json.decodeFromString<ModelCatalogFile>(raw).models
    }

    fun modelsDir(): File = File(context.filesDir, "models").apply { mkdirs() }

    fun modelFile(model: WhisperModelInfo): File = File(modelsDir(), model.filename)

    fun modelFileById(id: String): File? = models.find { it.id == id }?.let { modelFile(it) }

    fun isDownloaded(model: WhisperModelInfo): Boolean {
        val f = modelFile(model)
        return f.exists() && f.length() > 1024 * 1024
    }

    fun findById(id: String): WhisperModelInfo? = models.find { it.id == id }
}
