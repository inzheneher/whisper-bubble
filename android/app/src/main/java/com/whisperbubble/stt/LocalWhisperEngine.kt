package com.whisperbubble.stt

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class LocalWhisperEngine {
    private val mutex = Mutex()
    private var contextPtr: Long = 0L
    private var loadedModelPath: String? = null

    suspend fun preload(modelFile: File) = withContext(Dispatchers.Default) {
        if (!modelFile.exists()) return@withContext
        mutex.withLock {
            if (loadedModelPath != modelFile.absolutePath || contextPtr == 0L) {
                if (contextPtr != 0L) {
                    WhisperNative.freeContext(contextPtr)
                    contextPtr = 0L
                }
                contextPtr = WhisperNative.initContext(modelFile.absolutePath)
                if (contextPtr != 0L) {
                    loadedModelPath = modelFile.absolutePath
                }
            }
        }
    }

    suspend fun transcribe(
        modelFile: File,
        samples: FloatArray,
        language: String,
        numThreads: Int
    ): String = withContext(Dispatchers.Default) {
        require(modelFile.exists()) { "Модель не скачана: ${modelFile.name}" }

        mutex.withLock {
            if (loadedModelPath != modelFile.absolutePath || contextPtr == 0L) {
                if (contextPtr != 0L) {
                    WhisperNative.freeContext(contextPtr)
                    contextPtr = 0L
                }
                contextPtr = WhisperNative.initContext(modelFile.absolutePath)
                check(contextPtr != 0L) { "Не удалось загрузить модель ${modelFile.name}" }
                loadedModelPath = modelFile.absolutePath
            }

            val langArg = language.takeIf { it.isNotBlank() && it != "auto" }
            WhisperNative.transcribe(
                contextPtr = contextPtr,
                numThreads = numThreads,
                language = langArg,
                initialPrompt = null,
                audioData = samples
            ).trim()
        }
    }

    suspend fun release() = mutex.withLock {
        if (contextPtr != 0L) {
            WhisperNative.freeContext(contextPtr)
            contextPtr = 0L
            loadedModelPath = null
        }
    }
}
