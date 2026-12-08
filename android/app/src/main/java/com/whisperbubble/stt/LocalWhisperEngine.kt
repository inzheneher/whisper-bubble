package com.whisperbubble.stt

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import com.whisperbubble.R
import com.whisperbubble.util.LocalizedException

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
        numThreads: Int,
        initialPrompt: String? = null
    ): String = withContext(Dispatchers.Default) {
        if (!modelFile.exists()) throw LocalizedException(R.string.err_model_file_missing, modelFile.name)

        mutex.withLock {
            if (loadedModelPath != modelFile.absolutePath || contextPtr == 0L) {
                if (contextPtr != 0L) {
                    WhisperNative.freeContext(contextPtr)
                    contextPtr = 0L
                }
                contextPtr = WhisperNative.initContext(modelFile.absolutePath)
                if (contextPtr == 0L) throw LocalizedException(R.string.err_model_load_failed, modelFile.name)
                loadedModelPath = modelFile.absolutePath
            }

            val langArg = language.takeIf { it.isNotBlank() && it != "auto" }
            val promptArg = initialPrompt?.trim()?.takeIf { it.isNotEmpty() }
            WhisperNative.transcribe(
                contextPtr = contextPtr,
                numThreads = numThreads,
                language = langArg,
                initialPrompt = promptArg,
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
