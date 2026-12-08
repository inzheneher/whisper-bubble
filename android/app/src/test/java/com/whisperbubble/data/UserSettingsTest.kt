package com.whisperbubble.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserSettingsTest {

    @Test
    fun postProcessingInactiveWhenLevelOff() {
        val s = UserSettings(
            postProcessLevel = PostProcessLevel.OFF,
            postProcessProvider = PostProcessProvider.GEMINI,
            geminiApiKey = "key"
        )
        assertFalse(s.isPostProcessingActive)
    }

    @Test
    fun postProcessingInactiveWhenProviderNone() {
        val s = UserSettings(postProcessLevel = PostProcessLevel.MEDIUM, postProcessProvider = PostProcessProvider.NONE)
        assertFalse(s.isPostProcessingActive)
    }

    @Test
    fun postProcessingRequiresKeyOfSelectedProvider() {
        val base = UserSettings(postProcessLevel = PostProcessLevel.MEDIUM)
        val cases = mapOf(
            PostProcessProvider.GEMINI to base.copy(postProcessProvider = PostProcessProvider.GEMINI, geminiApiKey = "k"),
            PostProcessProvider.OPENAI to base.copy(postProcessProvider = PostProcessProvider.OPENAI, openAiApiKey = "k"),
            PostProcessProvider.CLAUDE to base.copy(postProcessProvider = PostProcessProvider.CLAUDE, claudeApiKey = "k"),
            PostProcessProvider.OPENAI_COMPATIBLE to base.copy(
                postProcessProvider = PostProcessProvider.OPENAI_COMPATIBLE,
                customApiKey = "k",
                customBaseUrl = "https://example.com/v1"
            )
        )
        cases.forEach { (provider, withKey) ->
            assertTrue("$provider with key", withKey.isPostProcessingActive)
            val withoutKey = base.copy(postProcessProvider = provider)
            assertFalse("$provider without key", withoutKey.isPostProcessingActive)
        }
    }

    @Test
    fun blankApiKeyCountsAsMissing() {
        val s = UserSettings(
            postProcessLevel = PostProcessLevel.MEDIUM,
            postProcessProvider = PostProcessProvider.OPENAI,
            openAiApiKey = "   "
        )
        assertFalse(s.isPostProcessingActive)
    }

    @Test
    fun keyOfAnotherProviderDoesNotActivate() {
        val s = UserSettings(
            postProcessLevel = PostProcessLevel.MEDIUM,
            postProcessProvider = PostProcessProvider.CLAUDE,
            geminiApiKey = "k"
        )
        assertFalse(s.isPostProcessingActive)
    }

    @Test
    fun openAiCompatibleRequiresBaseUrl() {
        val s = UserSettings(
            postProcessLevel = PostProcessLevel.MEDIUM,
            postProcessProvider = PostProcessProvider.OPENAI_COMPATIBLE,
            customApiKey = "k",
            customBaseUrl = " "
        )
        assertFalse(s.isPostProcessingActive)
    }

    @Test
    fun initialPromptEmptyForOtherLanguageWithoutDictionary() {
        assertEquals("", UserSettings(language = "en", customDictionary = "").whisperInitialPrompt)
    }

    @Test
    fun initialPromptIsTrimmedDictionaryForOtherLanguage() {
        val s = UserSettings(language = "en", customDictionary = "  Kubernetes, Helm  ")
        assertEquals("Kubernetes, Helm", s.whisperInitialPrompt)
    }

    @Test
    fun initialPromptHasPrimerForAutoAndRussian() {
        val auto = UserSettings(language = "auto", customDictionary = "").whisperInitialPrompt
        val ru = UserSettings(language = "ru", customDictionary = "").whisperInitialPrompt
        assertTrue(auto.isNotBlank())
        assertEquals(auto, ru)
    }

    @Test
    fun initialPromptAppendsDictionaryAfterPrimer() {
        val primer = UserSettings(language = "auto", customDictionary = "").whisperInitialPrompt
        val s = UserSettings(language = "auto", customDictionary = " Kubernetes ")
        assertEquals("$primer Kubernetes", s.whisperInitialPrompt)
    }
}
