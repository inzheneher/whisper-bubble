import Foundation

public enum SttProvider: String, Codable, CaseIterable, Identifiable, Sendable {
    case localWhisper = "LOCAL_WHISPER"
    case openai = "OPENAI"
    case gemini = "GEMINI"
    case openaiCompatible = "OPENAI_COMPATIBLE"

    public var id: String { rawValue }
    public var label: String {
        switch self {
        case .localWhisper: return L10n.t("Local (Whisper Metal)", "Локально (Whisper Metal)")
        case .openai: return "OpenAI API"
        case .gemini: return "Google Gemini API"
        case .openaiCompatible: return L10n.t("OpenAI-compatible (Groq, etc.)", "OpenAI-совместимый (Groq и др.)")
        }
    }
}

public enum PostProcessLevel: String, Codable, CaseIterable, Identifiable, Sendable {
    case off = "off"
    case light = "light"
    case medium = "medium"
    case strong = "strong"

    public var id: String { rawValue }
    public var label: String {
        switch self {
        case .off: return L10n.t("Off", "Выкл")
        case .light: return L10n.t("Light", "Лёгкая")
        case .medium: return L10n.t("Medium", "Средняя")
        case .strong: return L10n.t("Strong", "Сильная")
        }
    }
    public var shortDescription: String {
        switch self {
        case .off: return L10n.t("Raw transcription without edits", "Сырая расшифровка без изменений")
        case .light: return L10n.t("Punctuation, capitalization, and obvious typo fixes", "Пунктуация, заглавные буквы и исправление явных опечаток")
        case .medium: return L10n.t("Removes filler words, repeats, and self-corrections while keeping your tone", "Убирает слова-паразиты, повторы и оговорки, сохраняя твой стиль")
        case .strong: return L10n.t("Clean, concise, and structured text (paragraphs & lists)", "Чистый, лаконичный и структурированный текст (абзацы, списки)")
        }
    }
}

public enum PostProcessProvider: String, Codable, CaseIterable, Identifiable, Sendable {
    case none = "NONE"
    case gemini = "GEMINI"
    case openai = "OPENAI"
    case claude = "CLAUDE"
    case openaiCompatible = "OPENAI_COMPATIBLE"

    public var id: String { rawValue }
    public var label: String {
        switch self {
        case .none: return L10n.t("None", "Не выбрано")
        case .gemini: return "Google Gemini"
        case .openai: return "OpenAI"
        case .claude: return "Anthropic Claude"
        case .openaiCompatible: return L10n.t("OpenAI-compatible", "OpenAI-совместимый")
        }
    }
}

public enum BubbleAnimationStyle: String, Codable, CaseIterable, Identifiable, Sendable {
    case bars = "BARS"
    case wave = "WAVE"
    case pulse = "PULSE"

    public var id: String { rawValue }
    public var label: String {
        switch self {
        case .bars: return L10n.t("Bars", "Столбики")
        case .wave: return L10n.t("Wave", "Волна")
        case .pulse: return L10n.t("Pulse", "Пульсация")
        }
    }
    public var descriptionText: String {
        switch self {
        case .bars: return L10n.t("Equalizer histogram reacting to your voice", "Гистограмма эквалайзера в такт голосу")
        case .wave: return L10n.t("Smooth oscillating horizontal waveform", "Горизонтальная колеблющаяся линия")
        case .pulse: return L10n.t("Soft pulsing green ring", "Мягкое пульсирующее кольцо")
        }
    }
}

public enum HotkeyPreset: String, Codable, CaseIterable, Identifiable, Sendable {
    case rightShiftCommand = "RIGHT_SHIFT_CMD"
    case rightCommand = "RIGHT_CMD"
    case rightOption = "RIGHT_OPT"
    case rightShiftOption = "RIGHT_SHIFT_OPT"

    public var id: String { rawValue }
    public var label: String {
        switch self {
        case .rightShiftCommand: return "Right ⇧ + Right ⌘"
        case .rightCommand: return "Right ⌘"
        case .rightOption: return "Right ⌥"
        case .rightShiftOption: return "Right ⇧ + Right ⌥"
        }
    }
}

public enum HotkeyMode: String, Codable, CaseIterable, Identifiable, Sendable {
    case hybrid = "HYBRID"
    case hold = "HOLD"
    case toggle = "TOGGLE"

    public var id: String { rawValue }
    public var label: String {
        switch self {
        case .hybrid: return L10n.t("Smart (tap = toggle, hold = push-to-talk)", "Умный (тап = старт/стоп, удержание = запись)")
        case .hold: return L10n.t("Hold to talk", "Удержание")
        case .toggle: return L10n.t("Toggle (press to start/stop)", "Переключатель")
        }
    }
}

public struct UserSettings: Codable, Equatable, Sendable {
    public var sttProvider: SttProvider = .localWhisper
    public var selectedModelId: String = "large-v3-turbo-q5_0"
    public var language: String = "auto"
    public var whisperThreads: Int = 6
    public var liveStreamingPreview: Bool = true
    public var postProcessLevel: PostProcessLevel = .medium
    public var postProcessProvider: PostProcessProvider = .gemini
    public var allowProfanity: Bool = true
    public var customPostProcessPrompt: String = ""
    public var customDictionary: String = ""
    public var openAiApiKey: String = ""
    public var openAiSttModel: String = "gpt-4o-mini-transcribe"
    public var openAiLlmModel: String = "gpt-4o-mini"
    public var geminiApiKey: String = ""
    public var geminiModel: String = "gemini-3.5-flash-lite"
    public var claudeApiKey: String = ""
    public var claudeModel: String = "claude-3-5-haiku-latest"
    public var customBaseUrl: String = "https://api.groq.com/openai/v1"
    public var customApiKey: String = ""
    public var customSttModel: String = "whisper-large-v3-turbo"
    public var customLlmModel: String = "llama-3.3-70b-versatile"
    public var bubbleAnimationStyle: BubbleAnimationStyle = .bars
    public var hotkeyPreset: HotkeyPreset = .rightShiftCommand
    public var hotkeyMode: HotkeyMode = .hybrid
    public var restoreClipboardAfterPaste: Bool = true

    public init() {}

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        sttProvider = (try? c.decode(SttProvider.self, forKey: .sttProvider)) ?? .localWhisper
        selectedModelId = (try? c.decode(String.self, forKey: .selectedModelId)) ?? "large-v3-turbo-q5_0"
        language = (try? c.decode(String.self, forKey: .language)) ?? "auto"
        whisperThreads = (try? c.decode(Int.self, forKey: .whisperThreads)) ?? 6
        liveStreamingPreview = (try? c.decode(Bool.self, forKey: .liveStreamingPreview)) ?? true
        postProcessLevel = (try? c.decode(PostProcessLevel.self, forKey: .postProcessLevel)) ?? .medium
        postProcessProvider = (try? c.decode(PostProcessProvider.self, forKey: .postProcessProvider)) ?? .gemini
        allowProfanity = (try? c.decode(Bool.self, forKey: .allowProfanity)) ?? true
        customPostProcessPrompt = (try? c.decode(String.self, forKey: .customPostProcessPrompt)) ?? ""
        customDictionary = (try? c.decode(String.self, forKey: .customDictionary)) ?? ""
        openAiApiKey = (try? c.decode(String.self, forKey: .openAiApiKey)) ?? ""
        openAiSttModel = (try? c.decode(String.self, forKey: .openAiSttModel)) ?? "gpt-4o-mini-transcribe"
        openAiLlmModel = (try? c.decode(String.self, forKey: .openAiLlmModel)) ?? "gpt-4o-mini"
        geminiApiKey = (try? c.decode(String.self, forKey: .geminiApiKey)) ?? ""
        geminiModel = (try? c.decode(String.self, forKey: .geminiModel)) ?? "gemini-3.5-flash-lite"
        claudeApiKey = (try? c.decode(String.self, forKey: .claudeApiKey)) ?? ""
        claudeModel = (try? c.decode(String.self, forKey: .claudeModel)) ?? "claude-3-5-haiku-latest"
        customBaseUrl = (try? c.decode(String.self, forKey: .customBaseUrl)) ?? "https://api.groq.com/openai/v1"
        customApiKey = (try? c.decode(String.self, forKey: .customApiKey)) ?? ""
        customSttModel = (try? c.decode(String.self, forKey: .customSttModel)) ?? "whisper-large-v3-turbo"
        customLlmModel = (try? c.decode(String.self, forKey: .customLlmModel)) ?? "llama-3.3-70b-versatile"
        bubbleAnimationStyle = (try? c.decode(BubbleAnimationStyle.self, forKey: .bubbleAnimationStyle)) ?? .bars
        hotkeyPreset = (try? c.decode(HotkeyPreset.self, forKey: .hotkeyPreset)) ?? .rightShiftCommand
        hotkeyMode = (try? c.decode(HotkeyMode.self, forKey: .hotkeyMode)) ?? .hybrid
        restoreClipboardAfterPaste = (try? c.decode(Bool.self, forKey: .restoreClipboardAfterPaste)) ?? true
    }

    public var whisperInitialPrompt: String {
        var parts: [String] = []
        if language == "auto" || language == "ru" {
            parts.append("Привет! Hello, API, Git, GitHub, macOS, Android, iOS, pull request.")
        }
        let dict = customDictionary.trimmingCharacters(in: .whitespacesAndNewlines)
        if !dict.isEmpty {
            parts.append(dict)
        }
        return parts.joined(separator: " ")
    }

    public var isPostProcessingActive: Bool {
        guard postProcessLevel != .off else { return false }
        switch postProcessProvider {
        case .none: return false
        case .gemini: return !geminiApiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        case .openai: return !openAiApiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        case .claude: return !claudeApiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        case .openaiCompatible:
            return !customApiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
                !customBaseUrl.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        }
    }
}

@MainActor
public final class SettingsStore: ObservableObject {
    @Published public var settings: UserSettings {
        didSet { save() }
    }

    private let fileURL: URL

    public init() {
        let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!
        let dir = appSupport.appendingPathComponent("WhisperBubble", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        self.fileURL = dir.appendingPathComponent("settings.json")
        if let data = try? Data(contentsOf: fileURL),
           let decoded = try? JSONDecoder().decode(UserSettings.self, from: data) {
            self.settings = decoded
        } else {
            self.settings = UserSettings()
        }
    }

    private func save() {
        guard let data = try? JSONEncoder().encode(settings) else { return }
        try? data.write(to: fileURL, options: .atomic)
    }
}
