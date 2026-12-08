import AVFoundation
import AppKit
import Foundation
import WhisperBubbleCore

@MainActor
final class DictationController: ObservableObject {
    @Published var phase: DictationPhase = .idle
    @Published var lastError: String?
    @Published var micAuthorized: Bool = false

    let settingsStore: SettingsStore
    let modelCatalog: ModelCatalog
    let promptCatalog: PromptCatalog
    let modelDownloader: ModelDownloader
    let historyStore: HistoryStore
    let whisperEngine: WhisperEngine
    let cloudSttClient: CloudSttClient
    let postProcessor: PostProcessor

    let pillViewModel = PillViewModel()
    private lazy var pillPanel = FloatingPillPanelController(viewModel: pillViewModel)
    private let recorder = AudioRecorder()
    private let hotkeyMonitor = HotkeyMonitor()
    private var streamingTask: Task<Void, Never>?

    init() {
        self.settingsStore = SettingsStore()
        self.modelCatalog = ModelCatalog()
        self.promptCatalog = PromptCatalog()
        self.modelDownloader = ModelDownloader(catalog: modelCatalog)
        self.historyStore = HistoryStore()
        self.whisperEngine = WhisperEngine()
        self.cloudSttClient = CloudSttClient()
        self.postProcessor = PostProcessor(promptCatalog: promptCatalog)

        refreshMicStatus()
        wireCallbacks()
        hotkeyMonitor.start()
        preloadSelectedModel()
    }

    func refreshMicStatus() {
        micAuthorized = AVCaptureDevice.authorizationStatus(for: .audio) == .authorized
    }

    func requestMicPermission() {
        AVCaptureDevice.requestAccess(for: .audio) { [weak self] granted in
            Task { @MainActor in
                self?.micAuthorized = granted
            }
        }
    }

    func preloadSelectedModel() {
        let settings = settingsStore.settings
        guard settings.sttProvider == .localWhisper,
              let model = modelCatalog.find(id: settings.selectedModelId),
              modelCatalog.isDownloaded(model) else { return }
        let url = modelCatalog.modelURL(for: model)
        Task.detached(priority: .utility) { [whisperEngine] in
            try? await whisperEngine.preload(modelURL: url)
        }
    }

    private func wireCallbacks() {
        recorder.onAmplitude = { [weak self] amp in
            Task { @MainActor in
                self?.pillViewModel.pushAmplitude(amp)
            }
        }

        pillViewModel.onStopTapped = { [weak self] in self?.stopAndProcess() }
        pillViewModel.onCancelTapped = { [weak self] in self?.cancelRecording() }

        hotkeyMonitor.presetProvider = { [weak self] in self?.settingsStore.settings.hotkeyPreset ?? .rightShiftCommand }
        hotkeyMonitor.modeProvider = { [weak self] in self?.settingsStore.settings.hotkeyMode ?? .hybrid }
        hotkeyMonitor.isRecordingProvider = { [weak self] in self?.phase == .recording }
        hotkeyMonitor.onStartRecording = { [weak self] in self?.startRecording() }
        hotkeyMonitor.onStopRecording = { [weak self] in self?.stopAndProcess() }
        hotkeyMonitor.onCancelRecording = { [weak self] in self?.cancelRecording() }
    }

    func toggleRecording() {
        if phase == .recording {
            stopAndProcess()
        } else if phase == .idle {
            startRecording()
        }
    }

    func startRecording() {
        guard phase == .idle else { return }
        refreshMicStatus()
        if !micAuthorized {
            requestMicPermission()
            lastError = L10n.t("Grant Microphone permission first.", "Сначала выдай доступ к микрофону.")
            return
        }

        do {
            try recorder.start()
            lastError = nil
            phase = .recording
            pillViewModel.reset()
            pillViewModel.style = settingsStore.settings.bubbleAnimationStyle
            pillViewModel.phase = .recording
            pillPanel.show()
            startLiveStreamingLoop()
        } catch {
            lastError = error.localizedDescription
        }
    }

    func cancelRecording() {
        streamingTask?.cancel()
        streamingTask = nil
        recorder.cancel()
        phase = .idle
        pillViewModel.phase = .idle
        pillViewModel.reset()
        pillPanel.hide()
    }

    private func startLiveStreamingLoop() {
        streamingTask?.cancel()
        let settings = settingsStore.settings
        guard settings.liveStreamingPreview,
              settings.sttProvider == .localWhisper,
              let model = modelCatalog.find(id: settings.selectedModelId),
              modelCatalog.isDownloaded(model) else { return }

        let modelURL = modelCatalog.modelURL(for: model)
        streamingTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 950_000_000) // ~0.95s
                guard !Task.isCancelled, let self, self.phase == .recording else { break }
                let snap = self.recorder.snapshotSamples()
                guard snap.count >= 12000 else { continue } // >= 0.75s audio
                if let partial = try? await self.whisperEngine.transcribe(
                    modelURL: modelURL,
                    samples: snap,
                    language: settings.language,
                    threads: settings.whisperThreads,
                    initialPrompt: settings.whisperInitialPrompt,
                    isLivePreview: true
                ), !partial.isEmpty, self.phase == .recording {
                    self.pillViewModel.liveText = partial
                }
            }
        }
    }

    func stopAndProcess() {
        guard phase == .recording else { return }
        streamingTask?.cancel()
        streamingTask = nil

        let audio = recorder.stop()
        guard audio.samples.count >= 3200 else {
            phase = .idle
            pillViewModel.phase = .idle
            pillPanel.hide()
            return
        }

        phase = .transcribing
        pillViewModel.phase = .transcribing
        let settings = settingsStore.settings

        Task { [weak self] in
            guard let self else { return }
            do {
                let sttStart = Date()
                let (rawText, engineLabel) = try await self.runStt(samples: audio.samples, settings: settings)
                let sttMs = Int64(Date().timeIntervalSince(sttStart) * 1000)
                let cleanedRaw = Self.capitalizeFirstLetter(rawText.trimmingCharacters(in: .whitespacesAndNewlines))

                guard !cleanedRaw.isEmpty else {
                    self.finishIdle()
                    return
                }

                self.pillViewModel.liveText = cleanedRaw
                self.phase = .postProcessing
                self.pillViewModel.phase = .postProcessing

                let ppRes = await self.postProcessor.processDetailed(rawText: cleanedRaw, settings: settings)
                let finalText = ppRes.text
                if let err = ppRes.error {
                    self.lastError = err
                }

                let ppLabel: String = if ppRes.applied {
                    "\(settings.postProcessLevel.label) (\(settings.postProcessProvider.label))"
                } else if ppRes.error != nil {
                    L10n.t("LLM error", "Ошибка LLM")
                } else {
                    L10n.t("Raw", "Без чистки")
                }

                self.historyStore.add(
                    DictationRecord(
                        rawText: cleanedRaw,
                        finalText: finalText,
                        sttEngine: engineLabel,
                        postProcessLevel: ppLabel,
                        durationMs: audio.durationMs,
                        sttMs: sttMs
                    )
                )

                self.finishIdle()
                TextInserter.insert(text: finalText, restoreClipboard: settings.restoreClipboardAfterPaste)
            } catch {
                self.lastError = error.localizedDescription
                self.finishIdle()
            }
        }
    }

    private static func capitalizeFirstLetter(_ text: String) -> String {
        guard let idx = text.firstIndex(where: { $0.isLetter }) else { return text }
        var result = text
        result.replaceSubrange(idx...idx, with: String(text[idx]).uppercased())
        return result
    }

    private func finishIdle() {
        phase = .idle
        pillViewModel.phase = .idle
        pillViewModel.reset()
        pillPanel.hide()
    }

    private func runStt(samples: [Float], settings: UserSettings) async throws -> (String, String) {
        switch settings.sttProvider {
        case .localWhisper:
            guard let model = modelCatalog.find(id: settings.selectedModelId) else {
                throw NSError(domain: "STT", code: 1, userInfo: [NSLocalizedDescriptionKey: "No model selected"])
            }
            guard modelCatalog.isDownloaded(model) else {
                throw NSError(domain: "STT", code: 2, userInfo: [NSLocalizedDescriptionKey: L10n.t("Download model \(model.name) in Models tab first.", "Сначала скачай модель \(model.name) во вкладке Модели.")])
            }
            let text = try await whisperEngine.transcribe(
                modelURL: modelCatalog.modelURL(for: model),
                samples: samples,
                language: settings.language,
                threads: settings.whisperThreads,
                initialPrompt: settings.whisperInitialPrompt,
                isLivePreview: false
            )
            return (text, "Metal (\(model.id))")
        case .openai:
            let model = settings.openAiSttModel.isEmpty ? "gpt-4o-mini-transcribe" : settings.openAiSttModel
            let text = try await cloudSttClient.transcribeOpenAICompatible(
                baseUrl: "https://api.openai.com/v1",
                apiKey: settings.openAiApiKey,
                model: model,
                language: settings.language,
                samples: samples
            )
            return (text, "OpenAI (\(model))")
        case .gemini:
            let text = try await cloudSttClient.transcribeGemini(settings: settings, samples: samples)
            return (text, "Gemini (\(settings.geminiModel))")
        case .openaiCompatible:
            let text = try await cloudSttClient.transcribeOpenAICompatible(
                baseUrl: settings.customBaseUrl,
                apiKey: settings.customApiKey,
                model: settings.customSttModel,
                language: settings.language,
                samples: samples
            )
            return (text, "Custom (\(settings.customSttModel))")
        }
    }
}
