package com.whisperbubble.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class DictationRecord(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val rawText: String,
    val finalText: String,
    val sttEngine: String,
    val postProcessLevel: String,
    val durationMs: Long,
    val sttMs: Long = 0L
)

class HistoryStore(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val file = File(context.filesDir, "history.json")
    private val maxItems = 100

    private val _records = MutableStateFlow<List<DictationRecord>>(loadFromDisk())
    val records: StateFlow<List<DictationRecord>> = _records.asStateFlow()

    fun add(record: DictationRecord) {
        val updated = (listOf(record) + _records.value).take(maxItems)
        _records.value = updated
        saveToDisk(updated)
    }

    fun clear() {
        _records.value = emptyList()
        file.delete()
    }

    private fun loadFromDisk(): List<DictationRecord> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<DictationRecord>>(file.readText())
        }.getOrDefault(emptyList())
    }

    private fun saveToDisk(items: List<DictationRecord>) {
        runCatching {
            file.writeText(json.encodeToString(items))
        }
    }
}
