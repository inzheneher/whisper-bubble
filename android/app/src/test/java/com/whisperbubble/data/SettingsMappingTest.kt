package com.whisperbubble.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Covers the Preferences <-> UserSettings mapping used by SettingsRepository.settingsFlow and update(). */
class SettingsMappingTest {

    /** Same steps as SettingsRepository.update(), without DataStore. */
    private fun MutablePreferences.update(transform: (UserSettings) -> UserSettings) {
        writeUserSettings(transform(toUserSettings()))
    }

    private fun nonDefaultSettings() = UserSettings(
        sttProvider = SttProvider.OPENAI_COMPATIBLE,
        selectedModelId = "tiny-q5_1",
        language = "en",
        whisperThreads = 2,
        postProcessLevel = PostProcessLevel.STRONG,
        postProcessProvider = PostProcessProvider.CLAUDE,
        allowProfanity = false,
        customPostProcessPrompt = "rules",
        customDictionary = "Kubernetes, Helm",
        openAiApiKey = "o",
        openAiSttModel = "o-stt",
        openAiLlmModel = "o-llm",
        geminiApiKey = "g",
        geminiModel = "g-model",
        claudeApiKey = "c",
        claudeModel = "c-model",
        customBaseUrl = "https://example.com/v1",
        customApiKey = "x",
        customSttModel = "x-stt",
        customLlmModel = "x-llm",
        copyToClipboardFallback = false,
        onlyShowInTextFields = false,
        bubbleAnimationStyle = BubbleAnimationStyle.PULSE
    )

    @Test
    fun emptyPreferencesMapToDefaults() {
        assertEquals(UserSettings(), mutablePreferencesOf().toUserSettings())
    }

    @Test
    fun nonDefaultSettingsHaveNoDefaultFields() {
        // Guards the round-trip test below: a field equal to its default would be checked vacuously.
        val d = UserSettings()
        val s = nonDefaultSettings()
        val sameAsDefault = UserSettings::class.java.declaredFields
            .filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .onEach { it.isAccessible = true }
            .filter { it.get(s) == it.get(d) }
            .map { it.name }
        assertEquals(emptyList<String>(), sameAsDefault)
    }

    @Test
    fun everyFieldSurvivesWriteAndRead() {
        val prefs = mutablePreferencesOf()
        prefs.writeUserSettings(nonDefaultSettings())
        assertEquals(nonDefaultSettings(), prefs.toUserSettings())
    }

    @Test
    fun updateOfOneFieldKeepsAllOthers() {
        val prefs = mutablePreferencesOf()
        prefs.writeUserSettings(nonDefaultSettings())

        prefs.update { it.copy(whisperThreads = 8) }

        assertEquals(nonDefaultSettings().copy(whisperThreads = 8), prefs.toUserSettings())
    }

    @Test
    fun updateKeepsDictionaryPromptAndProfanity() {
        // Regression: update() used to drop these three fields and reset them to defaults.
        val prefs = mutablePreferencesOf()
        prefs.update {
            it.copy(customDictionary = "Kubernetes", customPostProcessPrompt = "rules", allowProfanity = false)
        }

        prefs.update { it.copy(language = "en") }

        val s = prefs.toUserSettings()
        assertEquals("Kubernetes", s.customDictionary)
        assertEquals("rules", s.customPostProcessPrompt)
        assertFalse(s.allowProfanity)
    }

    @Test
    fun updateWithoutStoredLanguageKeepsDefaultLanguage() {
        // Regression: update() used "ru" as fallback while reading used "auto".
        val prefs = mutablePreferencesOf()
        prefs.update { it.copy(whisperThreads = 4) }
        assertEquals(UserSettings().language, prefs.toUserSettings().language)
    }

    @Test
    fun persistedKeyNamesAreUnchanged() {
        // Renaming a key silently resets that setting for every existing user.
        val prefs = mutablePreferencesOf()
        prefs.writeUserSettings(UserSettings())
        val expected = setOf(
            "stt_provider", "selected_model_id", "language", "whisper_threads", "post_process_level",
            "post_process_provider", "allow_profanity", "custom_pp_prompt", "custom_dictionary",
            "openai_api_key", "openai_stt_model", "openai_llm_model", "gemini_api_key", "gemini_model",
            "claude_api_key", "claude_model", "custom_base_url", "custom_api_key", "custom_stt_model",
            "custom_llm_model", "copy_fallback", "only_show_in_text_fields", "bubble_animation_style"
        )
        assertEquals(expected, prefs.asMap().keys.map { it.name }.toSet())
    }

    @Test
    fun unknownEnumValueFallsBackToDefault() {
        val prefs = mutablePreferencesOf(stringPreferencesKey("post_process_level") to "EXTREME")
        assertEquals(UserSettings().postProcessLevel, prefs.toUserSettings().postProcessLevel)
    }
}
