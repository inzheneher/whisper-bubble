package com.whisperbubble.data

import android.content.Context
import androidx.annotation.StringRes
import androidx.datastore.preferences.core.MutablePreferences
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
    val language: String = "auto",
    val whisperThreads: Int = 6,
    val postProcessLevel: PostProcessLevel = PostProcessLevel.MEDIUM,
    val postProcessProvider: PostProcessProvider = PostProcessProvider.GEMINI,
    val allowProfanity: Boolean = true,
    val customPostProcessPrompt: String = "",
    val customDictionary: String = "",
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

    val whisperInitialPrompt: String
        get() {
            val parts = mutableListOf<String>()
            if (language == "auto" || language == "ru") {
                parts.add("Привет! Hello, API, Git, GitHub, macOS, Android, iOS, pull request.")
            }
            val dict = customDictionary.trim()
            if (dict.isNotEmpty()) parts.add(dict)
            return parts.joinToString(" ")
        }
}

class SettingsRepository(private val context: Context) {

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { it.toUserSettings() }

    suspend fun update(transform: (UserSettings) -> UserSettings) {
        context.dataStore.edit { prefs -> prefs.writeUserSettings(transform(prefs.toUserSettings())) }
    }
}

/** DataStore keys. Names are persisted on users' devices: never rename. */
internal object SettingsKeys {
    val STT_PROVIDER = stringPreferencesKey("stt_provider")
    val SELECTED_MODEL_ID = stringPreferencesKey("selected_model_id")
    val LANGUAGE = stringPreferencesKey("language")
    val WHISPER_THREADS = intPreferencesKey("whisper_threads")
    val POST_PROCESS_LEVEL = stringPreferencesKey("post_process_level")
    val POST_PROCESS_PROVIDER = stringPreferencesKey("post_process_provider")
    val ALLOW_PROFANITY = booleanPreferencesKey("allow_profanity")
    val CUSTOM_PP_PROMPT = stringPreferencesKey("custom_pp_prompt")
    val CUSTOM_DICTIONARY = stringPreferencesKey("custom_dictionary")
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

/**
 * Single mapping from stored preferences to [UserSettings], used for both reading and updating,
 * so a missing key always falls back to the [UserSettings] default.
 */
internal fun Preferences.toUserSettings(): UserSettings {
    val d = UserSettings()
    val k = SettingsKeys
    return UserSettings(
        sttProvider = enumOrDefault(k.STT_PROVIDER, d.sttProvider),
        selectedModelId = this[k.SELECTED_MODEL_ID] ?: d.selectedModelId,
        language = this[k.LANGUAGE] ?: d.language,
        whisperThreads = this[k.WHISPER_THREADS] ?: d.whisperThreads,
        postProcessLevel = enumOrDefault(k.POST_PROCESS_LEVEL, d.postProcessLevel),
        postProcessProvider = enumOrDefault(k.POST_PROCESS_PROVIDER, d.postProcessProvider),
        allowProfanity = this[k.ALLOW_PROFANITY] ?: d.allowProfanity,
        customPostProcessPrompt = this[k.CUSTOM_PP_PROMPT] ?: d.customPostProcessPrompt,
        customDictionary = this[k.CUSTOM_DICTIONARY] ?: d.customDictionary,
        openAiApiKey = this[k.OPENAI_API_KEY] ?: d.openAiApiKey,
        openAiSttModel = this[k.OPENAI_STT_MODEL] ?: d.openAiSttModel,
        openAiLlmModel = this[k.OPENAI_LLM_MODEL] ?: d.openAiLlmModel,
        geminiApiKey = this[k.GEMINI_API_KEY] ?: d.geminiApiKey,
        geminiModel = this[k.GEMINI_MODEL] ?: d.geminiModel,
        claudeApiKey = this[k.CLAUDE_API_KEY] ?: d.claudeApiKey,
        claudeModel = this[k.CLAUDE_MODEL] ?: d.claudeModel,
        customBaseUrl = this[k.CUSTOM_BASE_URL] ?: d.customBaseUrl,
        customApiKey = this[k.CUSTOM_API_KEY] ?: d.customApiKey,
        customSttModel = this[k.CUSTOM_STT_MODEL] ?: d.customSttModel,
        customLlmModel = this[k.CUSTOM_LLM_MODEL] ?: d.customLlmModel,
        copyToClipboardFallback = this[k.COPY_FALLBACK] ?: d.copyToClipboardFallback,
        onlyShowInTextFields = this[k.ONLY_SHOW_IN_TEXT_FIELDS] ?: d.onlyShowInTextFields,
        bubbleAnimationStyle = enumOrDefault(k.BUBBLE_ANIMATION_STYLE, d.bubbleAnimationStyle)
    )
}

internal fun MutablePreferences.writeUserSettings(s: UserSettings) {
    val k = SettingsKeys
    this[k.STT_PROVIDER] = s.sttProvider.name
    this[k.SELECTED_MODEL_ID] = s.selectedModelId
    this[k.LANGUAGE] = s.language
    this[k.WHISPER_THREADS] = s.whisperThreads
    this[k.POST_PROCESS_LEVEL] = s.postProcessLevel.name
    this[k.POST_PROCESS_PROVIDER] = s.postProcessProvider.name
    this[k.ALLOW_PROFANITY] = s.allowProfanity
    this[k.CUSTOM_PP_PROMPT] = s.customPostProcessPrompt
    this[k.CUSTOM_DICTIONARY] = s.customDictionary
    this[k.OPENAI_API_KEY] = s.openAiApiKey
    this[k.OPENAI_STT_MODEL] = s.openAiSttModel
    this[k.OPENAI_LLM_MODEL] = s.openAiLlmModel
    this[k.GEMINI_API_KEY] = s.geminiApiKey
    this[k.GEMINI_MODEL] = s.geminiModel
    this[k.CLAUDE_API_KEY] = s.claudeApiKey
    this[k.CLAUDE_MODEL] = s.claudeModel
    this[k.CUSTOM_BASE_URL] = s.customBaseUrl
    this[k.CUSTOM_API_KEY] = s.customApiKey
    this[k.CUSTOM_STT_MODEL] = s.customSttModel
    this[k.CUSTOM_LLM_MODEL] = s.customLlmModel
    this[k.COPY_FALLBACK] = s.copyToClipboardFallback
    this[k.ONLY_SHOW_IN_TEXT_FIELDS] = s.onlyShowInTextFields
    this[k.BUBBLE_ANIMATION_STYLE] = s.bubbleAnimationStyle.name
}

private inline fun <reified T : Enum<T>> Preferences.enumOrDefault(
    key: Preferences.Key<String>,
    default: T
): T {
    val raw = this[key] ?: return default
    return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
}
