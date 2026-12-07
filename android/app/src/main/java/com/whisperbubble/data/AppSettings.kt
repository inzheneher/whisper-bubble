package com.whisperbubble.data

import android.content.Context
import androidx.annotation.StringRes
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.whisperbubble.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "whisper_bubble_settings")

enum class SttProvider(@StringRes val labelRes: Int, val label: String) {
    LOCAL_WHISPER(R.string.stt_local, "Local (Whisper)"),
    OPENAI(R.string.stt_openai, "OpenAI API"),
    GEMINI(R.string.stt_gemini, "Google Gemini API"),
    OPENAI_COMPATIBLE(R.string.stt_custom, "OpenAI-compatible")
}

enum class PostProcessLevel(
    val key: String,
    @StringRes val labelRes: Int,
    @StringRes val descRes: Int,
    val label: String
) {
    OFF("off", R.string.pp_level_off, R.string.pp_desc_off, "Off"),
    LIGHT("light", R.string.pp_level_light, R.string.pp_desc_light, "Light"),
    MEDIUM("medium", R.string.pp_level_medium, R.string.pp_desc_medium, "Medium"),
    STRONG("strong", R.string.pp_level_strong, R.string.pp_desc_strong, "Strong")
}

enum class PostProcessProvider(@StringRes val labelRes: Int, val label: String) {
    NONE(R.string.pp_prov_none, "None"),
    GEMINI(R.string.pp_prov_gemini, "Google Gemini"),
    OPENAI(R.string.pp_prov_openai, "OpenAI"),
    CLAUDE(R.string.pp_prov_claude, "Anthropic Claude"),
    OPENAI_COMPATIBLE(R.string.pp_prov_custom, "OpenAI-compatible")
}

enum class BubbleAnimationStyle(
    @StringRes val labelRes: Int,
    @StringRes val descRes: Int
) {
    BARS(R.string.anim_bars, R.string.anim_bars_desc),
    WAVE(R.string.anim_wave, R.string.anim_wave_desc),
    PULSE(R.string.anim_pulse, R.string.anim_pulse_desc)
}

data class UserSettings(
    val sttProvider: SttProvider = SttProvider.LOCAL_WHISPER,
    val selectedModelId: String = "large-v3-turbo-q5_0",
    val language: String = "ru",
    val whisperThreads: Int = 6,
    val postProcessLevel: PostProcessLevel = PostProcessLevel.MEDIUM,
    val postProcessProvider: PostProcessProvider = PostProcessProvider.GEMINI,
    val openAiApiKey: String = "",
    val openAiSttModel: String = "gpt-4o-mini-transcribe",
    val openAiLlmModel: String = "gpt-4o-mini",
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-3.5-flash-lite",
    val claudeApiKey: String = "",
    val claudeModel: String = "claude-3-5-haiku-latest",
    val customBaseUrl: String = "https://api.groq.com/openai/v1",
    val customApiKey: String = "",
    val customSttModel: String = "whisper-large-v3-turbo",
    val customLlmModel: String = "llama-3.3-70b-versatile",
    val copyToClipboardFallback: Boolean = true,
    val onlyShowInTextFields: Boolean = true,
    val bubbleAnimationStyle: BubbleAnimationStyle = BubbleAnimationStyle.BARS
) {
    val isPostProcessingActive: Boolean
        get() {
            if (postProcessLevel == PostProcessLevel.OFF) return false
            return when (postProcessProvider) {
                PostProcessProvider.NONE -> false
                PostProcessProvider.GEMINI -> geminiApiKey.isNotBlank()
                PostProcessProvider.OPENAI -> openAiApiKey.isNotBlank()
                PostProcessProvider.CLAUDE -> claudeApiKey.isNotBlank()
                PostProcessProvider.OPENAI_COMPATIBLE -> customApiKey.isNotBlank() && customBaseUrl.isNotBlank()
            }
        }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val STT_PROVIDER = stringPreferencesKey("stt_provider")
        val SELECTED_MODEL_ID = stringPreferencesKey("selected_model_id")
        val LANGUAGE = stringPreferencesKey("language")
        val WHISPER_THREADS = intPreferencesKey("whisper_threads")
        val POST_PROCESS_LEVEL = stringPreferencesKey("post_process_level")
        val POST_PROCESS_PROVIDER = stringPreferencesKey("post_process_provider")
        val OPENAI_API_KEY = stringPreferencesKey("openai_api_key")
        val OPENAI_STT_MODEL = stringPreferencesKey("openai_stt_model")
        val OPENAI_LLM_MODEL = stringPreferencesKey("openai_llm_model")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val CLAUDE_API_KEY = stringPreferencesKey("claude_api_key")
        val CLAUDE_MODEL = stringPreferencesKey("claude_model")
        val CUSTOM_BASE_URL = stringPreferencesKey("custom_base_url")
        val CUSTOM_API_KEY = stringPreferencesKey("custom_api_key")
        val CUSTOM_STT_MODEL = stringPreferencesKey("custom_stt_model")
        val CUSTOM_LLM_MODEL = stringPreferencesKey("custom_llm_model")
        val COPY_FALLBACK = booleanPreferencesKey("copy_fallback")
        val ONLY_SHOW_IN_TEXT_FIELDS = booleanPreferencesKey("only_show_in_text_fields")
        val BUBBLE_ANIMATION_STYLE = stringPreferencesKey("bubble_animation_style")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            sttProvider = prefs.enumOrDefault(Keys.STT_PROVIDER, SttProvider.LOCAL_WHISPER),
            selectedModelId = prefs[Keys.SELECTED_MODEL_ID] ?: "large-v3-turbo-q5_0",
            language = prefs[Keys.LANGUAGE] ?: "ru",
            whisperThreads = prefs[Keys.WHISPER_THREADS] ?: 6,
            postProcessLevel = prefs.enumOrDefault(Keys.POST_PROCESS_LEVEL, PostProcessLevel.MEDIUM),
            postProcessProvider = prefs.enumOrDefault(Keys.POST_PROCESS_PROVIDER, PostProcessProvider.GEMINI),
            openAiApiKey = prefs[Keys.OPENAI_API_KEY] ?: "",
            openAiSttModel = prefs[Keys.OPENAI_STT_MODEL] ?: "gpt-4o-mini-transcribe",
            openAiLlmModel = prefs[Keys.OPENAI_LLM_MODEL] ?: "gpt-4o-mini",
            geminiApiKey = prefs[Keys.GEMINI_API_KEY] ?: "",
            geminiModel = prefs[Keys.GEMINI_MODEL] ?: "gemini-3.5-flash-lite",
            claudeApiKey = prefs[Keys.CLAUDE_API_KEY] ?: "",
            claudeModel = prefs[Keys.CLAUDE_MODEL] ?: "claude-3-5-haiku-latest",
            customBaseUrl = prefs[Keys.CUSTOM_BASE_URL] ?: "https://api.groq.com/openai/v1",
            customApiKey = prefs[Keys.CUSTOM_API_KEY] ?: "",
            customSttModel = prefs[Keys.CUSTOM_STT_MODEL] ?: "whisper-large-v3-turbo",
            customLlmModel = prefs[Keys.CUSTOM_LLM_MODEL] ?: "llama-3.3-70b-versatile",
            copyToClipboardFallback = prefs[Keys.COPY_FALLBACK] ?: true,
            onlyShowInTextFields = prefs[Keys.ONLY_SHOW_IN_TEXT_FIELDS] ?: true,
            bubbleAnimationStyle = prefs.enumOrDefault(Keys.BUBBLE_ANIMATION_STYLE, BubbleAnimationStyle.BARS)
        )
    }

    suspend fun update(transform: (UserSettings) -> UserSettings) {
        context.dataStore.edit { prefs ->
            val current = UserSettings(
                sttProvider = prefs.enumOrDefault(Keys.STT_PROVIDER, SttProvider.LOCAL_WHISPER),
                selectedModelId = prefs[Keys.SELECTED_MODEL_ID] ?: "large-v3-turbo-q5_0",
                language = prefs[Keys.LANGUAGE] ?: "ru",
                whisperThreads = prefs[Keys.WHISPER_THREADS] ?: 6,
                postProcessLevel = prefs.enumOrDefault(Keys.POST_PROCESS_LEVEL, PostProcessLevel.MEDIUM),
                postProcessProvider = prefs.enumOrDefault(Keys.POST_PROCESS_PROVIDER, PostProcessProvider.GEMINI),
                openAiApiKey = prefs[Keys.OPENAI_API_KEY] ?: "",
                openAiSttModel = prefs[Keys.OPENAI_STT_MODEL] ?: "gpt-4o-mini-transcribe",
                openAiLlmModel = prefs[Keys.OPENAI_LLM_MODEL] ?: "gpt-4o-mini",
                geminiApiKey = prefs[Keys.GEMINI_API_KEY] ?: "",
                geminiModel = prefs[Keys.GEMINI_MODEL] ?: "gemini-3.5-flash-lite",
                claudeApiKey = prefs[Keys.CLAUDE_API_KEY] ?: "",
                claudeModel = prefs[Keys.CLAUDE_MODEL] ?: "claude-3-5-haiku-latest",
                customBaseUrl = prefs[Keys.CUSTOM_BASE_URL] ?: "https://api.groq.com/openai/v1",
                customApiKey = prefs[Keys.CUSTOM_API_KEY] ?: "",
                customSttModel = prefs[Keys.CUSTOM_STT_MODEL] ?: "whisper-large-v3-turbo",
                customLlmModel = prefs[Keys.CUSTOM_LLM_MODEL] ?: "llama-3.3-70b-versatile",
                copyToClipboardFallback = prefs[Keys.COPY_FALLBACK] ?: true,
                onlyShowInTextFields = prefs[Keys.ONLY_SHOW_IN_TEXT_FIELDS] ?: true,
                bubbleAnimationStyle = prefs.enumOrDefault(Keys.BUBBLE_ANIMATION_STYLE, BubbleAnimationStyle.BARS)
            )
            val next = transform(current)
            prefs[Keys.STT_PROVIDER] = next.sttProvider.name
            prefs[Keys.SELECTED_MODEL_ID] = next.selectedModelId
            prefs[Keys.LANGUAGE] = next.language
            prefs[Keys.WHISPER_THREADS] = next.whisperThreads
            prefs[Keys.POST_PROCESS_LEVEL] = next.postProcessLevel.name
            prefs[Keys.POST_PROCESS_PROVIDER] = next.postProcessProvider.name
            prefs[Keys.OPENAI_API_KEY] = next.openAiApiKey
            prefs[Keys.OPENAI_STT_MODEL] = next.openAiSttModel
            prefs[Keys.OPENAI_LLM_MODEL] = next.openAiLlmModel
            prefs[Keys.GEMINI_API_KEY] = next.geminiApiKey
            prefs[Keys.GEMINI_MODEL] = next.geminiModel
            prefs[Keys.CLAUDE_API_KEY] = next.claudeApiKey
            prefs[Keys.CLAUDE_MODEL] = next.claudeModel
            prefs[Keys.CUSTOM_BASE_URL] = next.customBaseUrl
            prefs[Keys.CUSTOM_API_KEY] = next.customApiKey
            prefs[Keys.CUSTOM_STT_MODEL] = next.customSttModel
            prefs[Keys.CUSTOM_LLM_MODEL] = next.customLlmModel
            prefs[Keys.COPY_FALLBACK] = next.copyToClipboardFallback
            prefs[Keys.ONLY_SHOW_IN_TEXT_FIELDS] = next.onlyShowInTextFields
            prefs[Keys.BUBBLE_ANIMATION_STYLE] = next.bubbleAnimationStyle.name
        }
    }

    private inline fun <reified T : Enum<T>> Preferences.enumOrDefault(
        key: Preferences.Key<String>,
        default: T
    ): T {
        val raw = this[key] ?: return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }
}
