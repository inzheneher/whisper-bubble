import Foundation
import Testing
@testable import WhisperBubbleCore

@Suite struct UserSettingsTests {
    private func decode(_ json: String) throws -> UserSettings {
        try JSONDecoder().decode(UserSettings.self, from: Data(json.utf8))
    }

    @Test func emptyJsonDecodesToDefaults() throws {
        #expect(try decode("{}") == UserSettings())
    }

    @Test func unknownEnumValueFallsBackToDefault() throws {
        let s = try decode(#"{"postProcessLevel":"extreme","language":"en"}"#)
        #expect(s.postProcessLevel == UserSettings().postProcessLevel)
        #expect(s.language == "en")
    }

    @Test func decodesPersistedKeysAndRawValues() throws {
        let s = try decode(#"""
            {"postProcessLevel":"strong","postProcessProvider":"CLAUDE","whisperThreads":3,
             "liveStreamingPreview":false,"customDictionary":"Helm","unknownKey":1}
            """#)
        #expect(s.postProcessLevel == .strong)
        #expect(s.postProcessProvider == .claude)
        #expect(s.whisperThreads == 3)
        #expect(s.liveStreamingPreview == false)
        #expect(s.customDictionary == "Helm")
    }

    @Test func wrongTypeOrNullFallsBackWithoutDroppingOtherFields() throws {
        let s = try decode(#"{"whisperThreads":"six","language":null,"customDictionary":"Helm"}"#)
        #expect(s.whisperThreads == UserSettings().whisperThreads)
        #expect(s.language == UserSettings().language)
        #expect(s.customDictionary == "Helm")
    }

    @Test func encodeDecodeRoundTrip() throws {
        var s = UserSettings()
        s.sttProvider = .openaiCompatible
        s.selectedModelId = "tiny-q5_1"
        s.language = "en"
        s.whisperThreads = 2
        s.liveStreamingPreview = false
        s.postProcessLevel = .strong
        s.postProcessProvider = .claude
        s.allowProfanity = false
        s.customPostProcessPrompt = "rules"
        s.customDictionary = "Kubernetes"
        s.openAiApiKey = "o"
        s.geminiApiKey = "g"
        s.claudeApiKey = "c"
        s.customBaseUrl = "https://example.com/v1"
        s.customApiKey = "x"
        let data = try JSONEncoder().encode(s)
        #expect(try JSONDecoder().decode(UserSettings.self, from: data) == s)
    }

    @Test func defaultsHavePostProcessingInactive() {
        #expect(!UserSettings().isPostProcessingActive)
    }

    @Test func providerNoneIsInactiveEvenWithAllKeys() {
        var s = UserSettings()
        s.postProcessProvider = .none
        s.geminiApiKey = "k"; s.openAiApiKey = "k"; s.claudeApiKey = "k"; s.customApiKey = "k"
        #expect(!s.isPostProcessingActive)
    }

    @Test func geminiAndClaudeActiveWithOwnKey() {
        var s = UserSettings()
        s.postProcessProvider = .gemini
        s.geminiApiKey = "k"
        #expect(s.isPostProcessingActive)
        s.postProcessProvider = .claude
        #expect(!s.isPostProcessingActive)
        s.claudeApiKey = "k"
        #expect(s.isPostProcessingActive)
    }

    @Test func postProcessingInactiveWhenLevelOff() {
        var s = UserSettings()
        s.postProcessLevel = .off
        s.postProcessProvider = .gemini
        s.geminiApiKey = "k"
        #expect(!s.isPostProcessingActive)
    }

    @Test func postProcessingRequiresKeyOfSelectedProvider() {
        var s = UserSettings()
        s.postProcessLevel = .medium
        s.postProcessProvider = .openai
        s.openAiApiKey = "   "
        #expect(!s.isPostProcessingActive)
        s.geminiApiKey = "k"
        #expect(!s.isPostProcessingActive)
        s.openAiApiKey = "k"
        #expect(s.isPostProcessingActive)
    }

    @Test func openAiCompatibleRequiresBaseUrl() {
        var s = UserSettings()
        s.postProcessLevel = .medium
        s.postProcessProvider = .openaiCompatible
        s.customApiKey = "k"
        s.customBaseUrl = " "
        #expect(!s.isPostProcessingActive)
        s.customBaseUrl = "https://example.com/v1"
        #expect(s.isPostProcessingActive)
        s.customApiKey = ""
        #expect(!s.isPostProcessingActive)
    }

    @Test func initialPromptForOtherLanguageIsTrimmedDictionary() {
        var s = UserSettings()
        s.language = "en"
        #expect(s.whisperInitialPrompt == "")
        s.customDictionary = "  Kubernetes, Helm \n"
        #expect(s.whisperInitialPrompt == "Kubernetes, Helm")
    }

    @Test func initialPromptAppendsDictionaryAfterPrimer() {
        var s = UserSettings()
        s.language = "auto"
        let primer = s.whisperInitialPrompt
        #expect(!primer.isEmpty)
        s.language = "ru"
        #expect(s.whisperInitialPrompt == primer)
        s.customDictionary = " \n"
        #expect(s.whisperInitialPrompt == primer, "whitespace-only dictionary must not add a trailing space")
        s.customDictionary = " Kubernetes "
        #expect(s.whisperInitialPrompt == "\(primer) Kubernetes")
    }
}
