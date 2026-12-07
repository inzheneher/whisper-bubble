package com.whisperbubble.stt

object WhisperNative {
    init {
        System.loadLibrary("whisper_bubble")
    }

    external fun initContext(modelPath: String): Long
    external fun freeContext(contextPtr: Long)
    external fun transcribe(
        contextPtr: Long,
        numThreads: Int,
        language: String?,
        initialPrompt: String?,
        audioData: FloatArray
    ): String
    external fun getSystemInfo(): String
}
