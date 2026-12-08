#include <jni.h>
#include <android/log.h>
#include <math.h>
#include <stdlib.h>
#include <string.h>
#include "whisper.h"
#include "ggml.h"

static int compute_dynamic_audio_ctx(int audio_len) {
    double seconds = (double) audio_len / 16000.0;
    if (seconds >= 22.0) return 0; // Full 1500 frames (30s)
    int frames = (int) ceil((seconds + 2.5) * 50.0);
    int padded = ((frames + 63) / 64) * 64;
    if (padded < 384) padded = 384;
    if (padded > 1500) return 0;
    return padded;
}

#define UNUSED(x) (void)(x)
#define TAG "WhisperBubbleJNI"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

JNIEXPORT jlong JNICALL
Java_com_whisperbubble_stt_WhisperNative_initContext(
        JNIEnv *env, jobject thiz, jstring model_path_str) {
    UNUSED(thiz);
    const char *model_path = (*env)->GetStringUTFChars(env, model_path_str, NULL);
    if (!model_path) return 0;

    struct whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    cparams.flash_attn = true;

    LOGI("Loading Whisper model from: %s", model_path);
    struct whisper_context *context = whisper_init_from_file_with_params(model_path, cparams);
    (*env)->ReleaseStringUTFChars(env, model_path_str, model_path);

    if (!context) {
        LOGE("Failed to initialize whisper_context");
        return 0;
    }
    return (jlong) context;
}

JNIEXPORT void JNICALL
Java_com_whisperbubble_stt_WhisperNative_freeContext(
        JNIEnv *env, jobject thiz, jlong context_ptr) {
    UNUSED(env);
    UNUSED(thiz);
    if (context_ptr != 0) {
        struct whisper_context *context = (struct whisper_context *) context_ptr;
        whisper_free(context);
    }
}

JNIEXPORT jstring JNICALL
Java_com_whisperbubble_stt_WhisperNative_transcribe(
        JNIEnv *env,
        jobject thiz,
        jlong context_ptr,
        jint num_threads,
        jstring language_str,
        jstring initial_prompt_str,
        jfloatArray audio_data) {
    UNUSED(thiz);
    if (context_ptr == 0) {
        return (*env)->NewStringUTF(env, "");
    }

    struct whisper_context *context = (struct whisper_context *) context_ptr;
    jfloat *audio_arr = (*env)->GetFloatArrayElements(env, audio_data, NULL);
    const jsize audio_len = (*env)->GetArrayLength(env, audio_data);

    const char *lang_chars = NULL;
    if (language_str != NULL) {
        lang_chars = (*env)->GetStringUTFChars(env, language_str, NULL);
    }

    const char *prompt_chars = NULL;
    if (initial_prompt_str != NULL) {
        prompt_chars = (*env)->GetStringUTFChars(env, initial_prompt_str, NULL);
    }

    struct whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.print_realtime = false;
    params.print_progress = false;
    params.print_timestamps = false;
    params.print_special = false;
    params.translate = false;
    params.no_timestamps = false;
    params.greedy.best_of = 1;
    params.audio_ctx = compute_dynamic_audio_ctx((int) audio_len);
    params.n_threads = num_threads > 0 ? num_threads : 4;
    params.offset_ms = 0;
    params.no_context = true;
    params.single_segment = false;
    params.suppress_blank = true;
    params.suppress_nst = true;

    if (lang_chars != NULL && strlen(lang_chars) > 0 && strcmp(lang_chars, "auto") != 0) {
        params.language = lang_chars;
        params.detect_language = false;
    } else {
        params.language = NULL;
        params.detect_language = false;
    }

    if (prompt_chars != NULL && strlen(prompt_chars) > 0) {
        params.initial_prompt = prompt_chars;
    }

    whisper_reset_timings(context);
    int rc = whisper_full(context, params, audio_arr, audio_len);

    (*env)->ReleaseFloatArrayElements(env, audio_data, audio_arr, JNI_ABORT);
    if (lang_chars != NULL) {
        (*env)->ReleaseStringUTFChars(env, language_str, lang_chars);
    }
    if (prompt_chars != NULL) {
        (*env)->ReleaseStringUTFChars(env, initial_prompt_str, prompt_chars);
    }

    if (rc != 0) {
        LOGE("whisper_full failed with code %d", rc);
        return (*env)->NewStringUTF(env, "");
    }

    int n_segments = whisper_full_n_segments(context);
    size_t total_len = 1;
    for (int i = 0; i < n_segments; i++) {
        const char *seg = whisper_full_get_segment_text(context, i);
        if (seg) total_len += strlen(seg);
    }

    char *result = (char *) malloc(total_len);
    if (!result) {
        return (*env)->NewStringUTF(env, "");
    }
    result[0] = '\0';
    for (int i = 0; i < n_segments; i++) {
        const char *seg = whisper_full_get_segment_text(context, i);
        if (seg) strcat(result, seg);
    }

    jstring jresult = (*env)->NewStringUTF(env, result);
    free(result);
    return jresult;
}

JNIEXPORT jstring JNICALL
Java_com_whisperbubble_stt_WhisperNative_getSystemInfo(
        JNIEnv *env, jobject thiz) {
    UNUSED(thiz);
    return (*env)->NewStringUTF(env, whisper_print_system_info());
}
