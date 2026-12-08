import AppKit
import SwiftUI
import WhisperBubbleCore

@MainActor
final class SettingsUIState: ObservableObject {
    @Published var selectedTab: Int = 0
    @Published var sandboxText: String = ""
    @Published var axTrusted: Bool = TextInserter.isAccessibilityTrusted
    @Published var testStatus: String?
    @Published var testIsOk: Bool = false
    @Published var testIsErr: Bool = false
    @Published var testing: Bool = false
}

struct MainSettingsView: View {
    @ObservedObject var controller: DictationController
    @ObservedObject var settingsStore: SettingsStore
    @ObservedObject var downloader: ModelDownloader
    @ObservedObject var historyStore: HistoryStore
    @ObservedObject var uiState: SettingsUIState

    private let tabs: [(Int, String, String)] = [
        (0, L10n.t("Status", "Статус"), "waveform.circle.fill"),
        (1, L10n.t("Models", "Модели"), "arrow.down.circle"),
        (2, L10n.t("Settings", "Настройки"), "slider.horizontal.3"),
        (3, L10n.t("History", "История"), "clock.arrow.circlepath")
    ]

    var body: some View {
        ZStack {
            WindowGlassBackdrop()
                .ignoresSafeArea()

            // Subtle ambient emerald glow behind glass
            RadialGradient(
                colors: [MacTheme.greenCore.opacity(0.14), Color.clear],
                center: .topTrailing,
                startRadius: 20,
                endRadius: 420
            )
            .ignoresSafeArea()

            VStack(spacing: 0) {
                // Floating Liquid Glass Navigation Pill
                HStack(spacing: 6) {
                    ForEach(tabs, id: \.0) { idx, title, icon in
                        let active = uiState.selectedTab == idx
                        Button {
                            withAnimation(.spring(response: 0.22, dampingFraction: 0.85)) {
                                uiState.selectedTab = idx
                            }
                        } label: {
                            Label(title, systemImage: icon)
                                .font(.system(size: 13, weight: active ? .semibold : .medium))
                                .foregroundStyle(active ? .white : .white.opacity(0.76))
                                .padding(.horizontal, 14)
                                .padding(.vertical, 7)
                                .background(
                                    Capsule()
                                        .fill(active ? MacTheme.greenCore.opacity(0.36) : Color.clear)
                                )
                                .contentShape(Capsule())
                        }
                        .buttonStyle(.plain)
                        .focusable(false)
                        .focusEffectDisabled()
                    }
                }
                .padding(5)
                .liquidGlassPill(interactive: true)
                .padding(.top, 34)
                .padding(.bottom, 10)

                // Content
                Group {
                    switch uiState.selectedTab {
                    case 0:
                        StatusTabView(controller: controller, settingsStore: settingsStore, uiState: uiState)
                    case 1:
                        ModelsTabView(controller: controller, settingsStore: settingsStore, downloader: downloader)
                    case 2:
                        SettingsTabView(controller: controller, settingsStore: settingsStore, uiState: uiState)
                    default:
                        HistoryTabView(historyStore: historyStore)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .frame(minWidth: 640, minHeight: 560)
        .preferredColorScheme(.dark)
        .tint(MacTheme.greenCore)
    }
}

private struct GlassSection<Content: View>: View {
    let title: String
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(title)
                .font(.headline)
                .foregroundStyle(.white.opacity(0.92))
            content
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .liquidGlassCard(cornerRadius: 16)
    }
}

private struct StatusTabView: View {
    @ObservedObject var controller: DictationController
    @ObservedObject var settingsStore: SettingsStore
    @ObservedObject var uiState: SettingsUIState

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("WhisperBubble")
                            .font(.system(size: 24, weight: .bold))
                        Text("\(L10n.t("Hotkey", "Хоткей")): \(settingsStore.settings.hotkeyPreset.label) • \(settingsStore.settings.hotkeyMode.label)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button(action: { controller.toggleRecording() }) {
                        Label(
                            controller.phase == .recording ? L10n.t("Stop", "Стоп") : L10n.t("Dictate", "Диктовать"),
                            systemImage: controller.phase == .recording ? "stop.fill" : "mic.fill"
                        )
                        .padding(.horizontal, 12)
                        .padding(.vertical, 5)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(controller.phase == .recording ? .red : MacTheme.greenCore)
                }
                .padding(16)
                .liquidGlassCard(cornerRadius: 16, highlighted: controller.phase == .recording)

                if let err = controller.lastError {
                    Text("\(L10n.t("Error", "Ошибка")): \(err)")
                        .font(.caption)
                        .foregroundStyle(.red)
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .liquidGlassCard(cornerRadius: 12)
                }

                // Model readiness banner
                if settingsStore.settings.sttProvider == .localWhisper,
                   let model = controller.modelCatalog.find(id: settingsStore.settings.selectedModelId),
                   !controller.modelCatalog.isDownloaded(model) {
                    HStack {
                        Text(L10n.t("Local model not downloaded yet: \(model.name)", "Локальная модель ещё не скачана: \(model.name)"))
                            .font(.callout)
                        Spacer()
                        Button(L10n.t("Download…", "Скачать…")) { uiState.selectedTab = 1 }
                            .buttonStyle(.borderedProminent)
                    }
                    .padding(14)
                    .liquidGlassCard(cornerRadius: 14, highlighted: true)
                }

                // Permissions
                GlassSection(title: L10n.t("Permissions", "Разрешения")) {
                    VStack(spacing: 12) {
                        PermissionRowMac(
                            title: L10n.t("Microphone", "Микрофон"),
                            subtitle: L10n.t("Record voice for local/cloud transcription", "Запись голоса для распознавания"),
                            granted: controller.micAuthorized,
                            actionTitle: L10n.t("Grant", "Выдать")
                        ) {
                            controller.requestMicPermission()
                        }
                        Divider().opacity(0.25)
                        PermissionRowMac(
                            title: L10n.t("Accessibility", "Универсальный доступ (Accessibility)"),
                            subtitle: L10n.t("Required for global hotkey & pasting into any app", "Нужно для глобального хоткея и авто-вставки в любое приложение"),
                            granted: uiState.axTrusted,
                            actionTitle: L10n.t("Open Settings", "Открыть")
                        ) {
                            TextInserter.requestAccessibilityPrompt()
                            TextInserter.openAccessibilitySettings()
                        }
                    }
                }
                .onAppear {
                    controller.refreshMicStatus()
                    uiState.axTrusted = TextInserter.isAccessibilityTrusted
                }
                .onReceive(Timer.publish(every: 1.2, on: .main, in: .common).autoconnect()) { _ in
                    uiState.axTrusted = TextInserter.isAccessibilityTrusted
                }

                // Sandbox
                GlassSection(title: L10n.t("Dictation sandbox", "Проверка диктовки")) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(L10n.t(
                            "Click inside the box and press \(settingsStore.settings.hotkeyPreset.label) to test live transcription and auto-paste.",
                            "Кликни внутрь поля и нажми \(settingsStore.settings.hotkeyPreset.label), чтобы проверить живую расшифровку и вставку."
                        ))
                        .font(.caption)
                        .foregroundStyle(.secondary)

                        TextEditor(text: $uiState.sandboxText)
                            .font(.body)
                            .frame(height: 110)
                            .scrollContentBackground(.hidden)
                            .padding(8)
                            .background(RoundedRectangle(cornerRadius: 10).fill(Color.black.opacity(0.28)))
                            .overlay(RoundedRectangle(cornerRadius: 10).stroke(MacTheme.greenCore.opacity(0.45), lineWidth: 1))
                    }
                }
            }
            .padding(20)
        }
    }
}

private struct PermissionRowMac: View {
    let title: String
    let subtitle: String
    let granted: Bool
    let actionTitle: String
    let action: () -> Void

    var body: some View {
        HStack {
            Image(systemName: granted ? "checkmark.circle.fill" : "circle")
                .foregroundStyle(granted ? MacTheme.greenCore : .secondary)
                .font(.title3)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.headline)
                Text(subtitle).font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
            if !granted {
                Button(actionTitle, action: action)
            }
        }
    }
}

private struct ModelsTabView: View {
    @ObservedObject var controller: DictationController
    @ObservedObject var settingsStore: SettingsStore
    @ObservedObject var downloader: ModelDownloader

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text(L10n.t("Local Models (Metal GPU)", "Локальные модели (Metal GPU)"))
                    .font(.title2.bold())
                Text(L10n.t("Downloaded directly from Hugging Face and accelerated on Apple Silicon.", "Скачиваются напрямую с Hugging Face и ускоряются на Apple Silicon (Metal)."))
                    .font(.caption)
                    .foregroundStyle(.secondary)

                let _ = downloader.catalogVersion
                ForEach(controller.modelCatalog.models) { model in
                    let downloaded = controller.modelCatalog.isDownloaded(model)
                    let selected = settingsStore.settings.selectedModelId == model.id
                    let isDownloading = downloader.activeDownload?.modelId == model.id && downloader.activeDownload?.error == nil
                    let errMsg = downloader.activeDownload?.modelId == model.id ? downloader.activeDownload?.error : nil

                    VStack(alignment: .leading, spacing: 10) {
                        HStack(alignment: .top) {
                            VStack(alignment: .leading, spacing: 4) {
                                HStack(spacing: 8) {
                                    Text(model.name).font(.headline)
                                    if model.recommended {
                                        Text(L10n.t("Recommended", "Рекомендуется"))
                                            .font(.caption2.bold())
                                            .foregroundStyle(MacTheme.greenBright)
                                            .padding(.horizontal, 8)
                                            .padding(.vertical, 2)
                                            .background(Capsule().fill(MacTheme.greenCore.opacity(0.22)))
                                    }
                                }
                                Text("\(model.sizeMb) MB • \(model.description)")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()

                            if isDownloading, let prog = downloader.activeDownload {
                                let dlMb = Int(prog.downloadedBytes / (1024 * 1024))
                                let totMb = Int(prog.totalBytes / (1024 * 1024))
                                HStack(spacing: 8) {
                                    Text("\(dlMb)/\(totMb) MB (\(Int(prog.fraction * 100))%)")
                                        .font(.caption.monospacedDigit())
                                    Button(L10n.t("Cancel", "Отмена")) { downloader.cancelDownload() }
                                }
                            } else if downloaded {
                                HStack(spacing: 8) {
                                    if selected {
                                        Label(L10n.t("Active", "Активна"), systemImage: "checkmark.circle.fill")
                                            .foregroundStyle(MacTheme.greenCore)
                                            .font(.callout)
                                    } else {
                                        Button(L10n.t("Select", "Выбрать")) {
                                            settingsStore.settings.selectedModelId = model.id
                                            controller.preloadSelectedModel()
                                        }
                                        .buttonStyle(.borderedProminent)
                                    }
                                    Button(role: .destructive) {
                                        downloader.delete(model: model)
                                    } label: {
                                        Image(systemName: "trash")
                                    }
                                }
                            } else {
                                Button(L10n.t("Download (\(model.sizeMb) MB)", "Скачать (\(model.sizeMb) МБ)")) {
                                    downloader.startDownload(model: model) {
                                        settingsStore.settings.selectedModelId = model.id
                                        controller.preloadSelectedModel()
                                    }
                                }
                                .buttonStyle(.borderedProminent)
                                .disabled(downloader.activeDownload != nil && downloader.activeDownload?.error == nil)
                            }
                        }

                        if isDownloading, let prog = downloader.activeDownload {
                            ProgressView(value: prog.fraction)
                                .tint(MacTheme.greenCore)
                        }
                        if let errMsg {
                            Text(errMsg).font(.caption).foregroundStyle(.red)
                        }
                    }
                    .padding(14)
                    .liquidGlassCard(cornerRadius: 16, highlighted: selected && downloaded)
                }
            }
            .padding(20)
        }
    }
}

private struct SettingsTabView: View {
    @ObservedObject var controller: DictationController
    @ObservedObject var settingsStore: SettingsStore
    @ObservedObject var uiState: SettingsUIState

    private var activeProvider: PostProcessProvider {
        let p = settingsStore.settings.postProcessProvider
        return p == .none ? .gemini : p
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                // 1. Hotkey & Floating Pill
                GlassSection(title: L10n.t("Hotkey & Floating Pill", "Хоткей и пилюля")) {
                    VStack(alignment: .leading, spacing: 12) {
                        HStack(alignment: .top, spacing: 16) {
                            VStack(alignment: .leading, spacing: 6) {
                                Text(L10n.t("Hotkey (Right side)", "Клавиша (правая)"))
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                LiquidGlassSegmentedControl(
                                    options: [
                                        (HotkeyPreset.rightShiftCommand, "⇧⌘"),
                                        (HotkeyPreset.rightCommand, "⌘"),
                                        (HotkeyPreset.rightOption, "⌥"),
                                        (HotkeyPreset.rightShiftOption, "⇧⌥")
                                    ],
                                    selection: $settingsStore.settings.hotkeyPreset
                                )
                            }

                            Spacer(minLength: 8)

                            VStack(alignment: .leading, spacing: 6) {
                                Text(L10n.t("Trigger mode", "Режим нажатия"))
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                LiquidGlassSegmentedControl(
                                    options: [
                                        (HotkeyMode.hybrid, L10n.t("Smart", "Умный")),
                                        (HotkeyMode.hold, L10n.t("Hold", "Удержать")),
                                        (HotkeyMode.toggle, L10n.t("Toggle", "Нажать"))
                                    ],
                                    selection: $settingsStore.settings.hotkeyMode
                                )
                            }
                        }

                        Text("\(settingsStore.settings.hotkeyPreset.label) • \(settingsStore.settings.hotkeyMode.label)")
                            .font(.caption)
                            .foregroundStyle(.secondary)

                        Toggle(L10n.t("Live streaming preview while speaking", "Показывать распознаваемый текст в реальном времени"), isOn: $settingsStore.settings.liveStreamingPreview)
                        Toggle(L10n.t("Restore previous clipboard after paste", "Возвращать старый буфер обмена после вставки"), isOn: $settingsStore.settings.restoreClipboardAfterPaste)

                        Divider().opacity(0.25)
                        LabeledCentered(L10n.t("Pill animation", "Анимация пилюли")) {
                            LiquidGlassSegmentedControl(
                                options: BubbleAnimationStyle.allCases.map { ($0, $0.label) },
                                selection: $settingsStore.settings.bubbleAnimationStyle
                            )
                        }

                        HStack {
                            Spacer()
                            VisualizerView(
                                style: settingsStore.settings.bubbleAnimationStyle,
                                bars: [0.35, 0.65, 0.9, 0.75, 0.95, 0.6, 0.4],
                                amplitude: 0.65
                            )
                            .frame(width: 120, height: 32)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 8)
                            .liquidGlassPill(interactive: false, tintGreen: true)
                            Spacer()
                        }
                    }
                }

                // 2. Speech Recognition (STT)
                GlassSection(title: L10n.t("Speech Recognition (STT)", "Распознавание речи (STT)")) {
                    VStack(alignment: .leading, spacing: 12) {
                        LabeledCentered(L10n.t("Engine", "Движок")) {
                            LiquidGlassSegmentedControl(
                                options: [
                                    (SttProvider.localWhisper, L10n.t("Local", "Локально")),
                                    (SttProvider.openai, "OpenAI"),
                                    (SttProvider.gemini, "Gemini"),
                                    (SttProvider.openaiCompatible, "Custom")
                                ],
                                selection: $settingsStore.settings.sttProvider
                            )
                        }

                        LabeledCentered(L10n.t("Dictation language", "Язык диктовки")) {
                            LiquidGlassSegmentedControl(
                                options: [
                                    ("auto", L10n.t("Auto (RU + EN)", "Авто (RU + EN)")),
                                    ("ru", L10n.t("Russian", "Русский")),
                                    ("en", "English")
                                ],
                                selection: $settingsStore.settings.language
                            )
                        }

                        LabeledField(L10n.t("Personal dictionary", "Словарь терминов")) {
                            TextField(
                                L10n.t("WhisperBubble, Jira, Kubernetes, API…", "WhisperBubble, Jira, Kubernetes, API…"),
                                text: $settingsStore.settings.customDictionary
                            )
                            .textFieldStyle(.roundedBorder)
                        }
                    }
                }

                // 3. Unified Text Post-Processing & Provider API Keys
                GlassSection(title: L10n.t("Text Post-Processing & API Keys", "Постобработка текста и API-ключи")) {
                    VStack(alignment: .leading, spacing: 12) {
                        LabeledCentered(L10n.t("Strength", "Уровень")) {
                            LiquidGlassSegmentedControl(
                                options: PostProcessLevel.allCases.map { ($0, $0.label) },
                                selection: $settingsStore.settings.postProcessLevel
                            )
                        }

                        Text(settingsStore.settings.postProcessLevel.shortDescription)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .frame(maxWidth: .infinity, alignment: .center)

                        if settingsStore.settings.postProcessLevel != .off {
                            Toggle(
                                L10n.t("Allow profanity (no censorship)", "Не цензурировать мат и сленг"),
                                isOn: $settingsStore.settings.allowProfanity
                            )

                            LabeledField(L10n.t("Custom cleanup instructions (optional)", "Свои правила чистки (необязательно)")) {
                                TextField(
                                    L10n.t("e.g. Keep words like 'короче', stay casual", "напр. Не удаляй «короче», сохраняй разговорный стиль"),
                                    text: $settingsStore.settings.customPostProcessPrompt
                                )
                                .textFieldStyle(.roundedBorder)
                            }
                        }

                        if settingsStore.settings.postProcessLevel != .off || settingsStore.settings.sttProvider != .localWhisper {
                            Divider().opacity(0.25)

                            LabeledCentered(L10n.t("Provider & API Key", "Провайдер и API-ключ")) {
                                HStack(spacing: 4) {
                                    providerTabButton(.gemini, "Gemini", hasKey: !settingsStore.settings.geminiApiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                                    providerTabButton(.openai, "OpenAI", hasKey: !settingsStore.settings.openAiApiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                                    providerTabButton(.claude, "Claude", hasKey: !settingsStore.settings.claudeApiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                                    providerTabButton(.openaiCompatible, "Custom", hasKey: !settingsStore.settings.customApiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                                }
                                .padding(4)
                                .liquidGlassPill(interactive: true)
                            }

                            switch activeProvider {
                            case .gemini, .none:
                                LabeledField("Google Gemini API Key") {
                                    SecureField("AIza…", text: $settingsStore.settings.geminiApiKey)
                                        .textFieldStyle(.roundedBorder)
                                }
                                LabeledField(L10n.t("Model", "Модель")) {
                                    TextField("gemini-3.5-flash-lite", text: $settingsStore.settings.geminiModel)
                                        .textFieldStyle(.roundedBorder)
                                }
                            case .openai:
                                LabeledField("OpenAI API Key") {
                                    SecureField("sk-…", text: $settingsStore.settings.openAiApiKey)
                                        .textFieldStyle(.roundedBorder)
                                }
                                HStack(spacing: 10) {
                                    LabeledField(L10n.t("STT Model", "STT модель")) {
                                        TextField("gpt-4o-mini-transcribe", text: $settingsStore.settings.openAiSttModel)
                                            .textFieldStyle(.roundedBorder)
                                    }
                                    LabeledField(L10n.t("LLM Model", "LLM модель")) {
                                        TextField("gpt-4o-mini", text: $settingsStore.settings.openAiLlmModel)
                                            .textFieldStyle(.roundedBorder)
                                    }
                                }
                            case .claude:
                                LabeledField(L10n.t("Anthropic Claude API Key (post-processing)", "Anthropic Claude API Key (постобработка)")) {
                                    SecureField("sk-ant-…", text: $settingsStore.settings.claudeApiKey)
                                        .textFieldStyle(.roundedBorder)
                                }
                                LabeledField(L10n.t("Model", "Модель")) {
                                    TextField("claude-3-5-haiku-latest", text: $settingsStore.settings.claudeModel)
                                        .textFieldStyle(.roundedBorder)
                                }
                            case .openaiCompatible:
                                LabeledField(L10n.t("Base URL (Groq, OpenRouter, etc.)", "Base URL (Groq, OpenRouter и др.)")) {
                                    TextField("https://api.groq.com/openai/v1", text: $settingsStore.settings.customBaseUrl)
                                        .textFieldStyle(.roundedBorder)
                                }
                                LabeledField(L10n.t("API Key", "API-ключ")) {
                                    SecureField("gsk_…", text: $settingsStore.settings.customApiKey)
                                        .textFieldStyle(.roundedBorder)
                                }
                                HStack(spacing: 10) {
                                    LabeledField(L10n.t("STT Model", "STT модель")) {
                                        TextField("whisper-large-v3-turbo", text: $settingsStore.settings.customSttModel)
                                            .textFieldStyle(.roundedBorder)
                                    }
                                    LabeledField(L10n.t("LLM Model", "LLM модель")) {
                                        TextField("llama-3.3-70b-versatile", text: $settingsStore.settings.customLlmModel)
                                            .textFieldStyle(.roundedBorder)
                                    }
                                }
                            }

                            if settingsStore.settings.postProcessLevel != .off {
                                HStack(spacing: 10) {
                                    Button {
                                        runPostProcessTest()
                                    } label: {
                                        Text(uiState.testing ? L10n.t("Testing…", "Проверяю…") : L10n.t("Test post-processing", "Проверить постобработку"))
                                            .font(.system(size: 12, weight: .semibold))
                                            .foregroundStyle(.white)
                                            .padding(.horizontal, 16)
                                            .padding(.vertical, 7)
                                            .liquidGlassPill(interactive: true, tintGreen: settingsStore.settings.isPostProcessingActive)
                                            .contentShape(Capsule())
                                    }
                                    .buttonStyle(.plain)
                                    .focusable(false)
                                    .focusEffectDisabled()
                                    .disabled(uiState.testing || !settingsStore.settings.isPostProcessingActive)
                                    .opacity(settingsStore.settings.isPostProcessingActive ? 1.0 : 0.45)

                                    if !settingsStore.settings.isPostProcessingActive {
                                        Text(L10n.t("Enter API key above to test", "Введи API-ключ выше для проверки"))
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                    }
                                }
                                .padding(.top, 2)

                                if let testStatus = uiState.testStatus {
                                    Text(testStatus)
                                        .font(.caption)
                                        .foregroundStyle(uiState.testIsOk ? MacTheme.greenBright : (uiState.testIsErr ? .red : .secondary))
                                        .textSelection(.enabled)
                                }
                            }
                        }
                    }
                }
            }
            .padding(20)
        }
    }

    @ViewBuilder
    private func providerTabButton(_ provider: PostProcessProvider, _ title: String, hasKey: Bool) -> some View {
        let active = activeProvider == provider
        Button {
            withAnimation(.spring(response: 0.22, dampingFraction: 0.85)) {
                settingsStore.settings.postProcessProvider = provider
            }
        } label: {
            HStack(spacing: 5) {
                if hasKey {
                    Circle()
                        .fill(MacTheme.greenBright)
                        .frame(width: 6, height: 6)
                }
                Text(title)
                    .font(.system(size: 12, weight: active ? .semibold : .medium))
                    .foregroundStyle(active ? .white : .white.opacity(0.74))
            }
            .padding(.horizontal, 13)
            .padding(.vertical, 6)
            .background(Capsule().fill(active ? MacTheme.greenCore.opacity(0.38) : Color.clear))
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .focusable(false)
        .focusEffectDisabled()
    }

    private func runPostProcessTest() {
        uiState.testing = true
        uiState.testIsOk = false
        uiState.testIsErr = false
        uiState.testStatus = L10n.t("Sending test phrase…", "Отправляю тестовую фразу…")
        let settings = settingsStore.settings
        Task {
            let t0 = Date()
            let res = await controller.postProcessor.processDetailed(
                rawText: "ну короче вот завтра в два нет в три созвон по api",
                settings: settings
            )
            let dt = Int(Date().timeIntervalSince(t0) * 1000)
            if let err = res.error {
                uiState.testIsErr = true
                uiState.testStatus = "\(L10n.t("Error", "Ошибка")): \(err)"
            } else if res.applied {
                uiState.testIsOk = true
                uiState.testStatus = "OK (\(dt) ms): \(res.text)"
            } else {
                uiState.testStatus = L10n.t("Not applied (check key & level)", "Не сработала (проверь ключ)")
            }
            uiState.testing = false
        }
    }
}

private struct LiquidGlassSegmentedControl<T: Hashable>: View {
    let options: [(T, String)]
    @Binding var selection: T

    var body: some View {
        HStack(spacing: 4) {
            ForEach(Array(options.enumerated()), id: \.offset) { _, pair in
                let value = pair.0
                let title = pair.1
                let active = selection == value
                Button {
                    withAnimation(.spring(response: 0.22, dampingFraction: 0.85)) {
                        selection = value
                    }
                } label: {
                    Text(title)
                        .font(.system(size: 12, weight: active ? .semibold : .medium))
                        .foregroundStyle(active ? .white : .white.opacity(0.74))
                        .padding(.horizontal, 14)
                        .padding(.vertical, 6)
                        .background(Capsule().fill(active ? MacTheme.greenCore.opacity(0.38) : Color.clear))
                        .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                .focusable(false)
                .focusEffectDisabled()
            }
        }
        .padding(4)
        .liquidGlassPill(interactive: true)
    }
}

private struct LabeledCentered<Content: View>: View {
    let label: String
    @ViewBuilder let content: Content

    init(_ label: String, @ViewBuilder content: () -> Content) {
        self.label = label
        self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.caption)
                .foregroundStyle(.secondary)
            HStack {
                Spacer()
                content
                Spacer()
            }
        }
    }
}

private struct LabeledField<Content: View>: View {
    let label: String
    @ViewBuilder let content: Content

    init(_ label: String, @ViewBuilder content: () -> Content) {
        self.label = label
        self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label)
                .font(.caption)
                .foregroundStyle(.secondary)
            content
        }
    }
}

private struct HistoryTabView: View {
    @ObservedObject var historyStore: HistoryStore

    private let df: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "dd.MM HH:mm"
        return f
    }()

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text(L10n.t("History", "История")).font(.title2.bold())
                Spacer()
                if !historyStore.records.isEmpty {
                    Button(L10n.t("Clear", "Очистить"), role: .destructive) {
                        historyStore.clear()
                    }
                }
            }

            if historyStore.records.isEmpty {
                Spacer()
                Text(L10n.t("No dictations yet.", "Пока нет расшифровок."))
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity)
                Spacer()
            } else {
                ScrollView {
                    LazyVStack(spacing: 10) {
                        ForEach(historyStore.records) { rec in
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    let sec = String(format: "%.1fs", Double(rec.sttMs) / 1000.0)
                                    let ts = df.string(from: Date(timeIntervalSince1970: Double(rec.timestampMs) / 1000.0))
                                    Text("\(ts) • \(rec.sttEngine) • \(rec.postProcessLevel) • \(sec)")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                    Spacer()
                                    Button {
                                        NSPasteboard.general.clearContents()
                                        NSPasteboard.general.setString(rec.finalText, forType: .string)
                                    } label: {
                                        Image(systemName: "doc.on.doc")
                                    }
                                    .buttonStyle(.borderless)
                                }
                                Text(rec.finalText).font(.body).textSelection(.enabled)
                                if rec.rawText != rec.finalText {
                                    Text("\(L10n.t("Raw", "Сырой текст")): \(rec.rawText)")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                            .padding(14)
                            .liquidGlassCard(cornerRadius: 14)
                        }
                    }
                }
            }
        }
        .padding(20)
    }
}
