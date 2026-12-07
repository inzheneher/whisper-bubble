package com.whisperbubble

import android.app.Application
import com.whisperbubble.data.HistoryStore
import com.whisperbubble.data.ModelCatalog
import com.whisperbubble.data.ModelDownloader
import com.whisperbubble.data.PromptCatalog
import com.whisperbubble.data.SettingsRepository
import com.whisperbubble.postprocess.PostProcessor
import com.whisperbubble.stt.CloudSttClient
import com.whisperbubble.stt.LocalWhisperEngine
import com.whisperbubble.stt.Transcriber

class WhisperBubbleApp : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var modelCatalog: ModelCatalog
        private set
    lateinit var promptCatalog: PromptCatalog
        private set
    lateinit var modelDownloader: ModelDownloader
        private set
    lateinit var historyStore: HistoryStore
        private set
    lateinit var localWhisperEngine: LocalWhisperEngine
        private set
    lateinit var transcriber: Transcriber
        private set
    lateinit var postProcessor: PostProcessor
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        modelCatalog = ModelCatalog(this)
        promptCatalog = PromptCatalog(this)
        modelDownloader = ModelDownloader(modelCatalog)
        historyStore = HistoryStore(this)
        localWhisperEngine = LocalWhisperEngine()
        transcriber = Transcriber(modelCatalog, localWhisperEngine, CloudSttClient())
        postProcessor = PostProcessor(promptCatalog)
    }
}
