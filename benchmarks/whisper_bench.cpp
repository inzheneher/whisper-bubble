#include "whisper.h"

#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <iostream>
#include <string>
#include <vector>

static bool load_wav_pcm16_16khz(const std::string &path, std::vector<float> &samples, double max_seconds) {
    std::ifstream f(path, std::ios::binary);
    if (!f) {
        std::cerr << "Failed to open WAV: " << path << "\n";
        return false;
    }

    char riff[4];
    f.read(riff, 4);
    if (std::memcmp(riff, "RIFF", 4) != 0) return false;
    f.seekg(4, std::ios::cur);
    char wave[4];
    f.read(wave, 4);
    if (std::memcmp(wave, "WAVE", 4) != 0) return false;

    while (f) {
        char chunk_id[4];
        uint32_t chunk_size = 0;
        f.read(chunk_id, 4);
        f.read(reinterpret_cast<char *>(&chunk_size), 4);
        if (!f) break;

        if (std::memcmp(chunk_id, "data", 4) == 0) {
            size_t total_samples = chunk_size / 2;
            if (max_seconds > 0.0) {
                size_t cap = static_cast<size_t>(max_seconds * 16000.0);
                if (total_samples > cap) total_samples = cap;
            }
            std::vector<int16_t> pcm(total_samples);
            f.read(reinterpret_cast<char *>(pcm.data()), total_samples * 2);
            samples.resize(total_samples);
            for (size_t i = 0; i < total_samples; ++i) {
                samples[i] = static_cast<float>(pcm[i]) / 32768.0f;
            }
            return true;
        } else {
            f.seekg(chunk_size, std::ios::cur);
        }
    }
    return false;
}

static int compute_dynamic_audio_ctx(size_t num_samples) {
    double seconds = static_cast<double>(num_samples) / 16000.0;
    if (seconds >= 22.0) return 0; // Use full 1500 ctx
    int frames = static_cast<int>(std::ceil((seconds + 2.5) * 50.0));
    // Pad up to multiple of 64, clamp [384, 1500]
    int padded = ((frames + 63) / 64) * 64;
    if (padded < 384) padded = 384;
    if (padded > 1500) return 0;
    return padded;
}

int main(int argc, char **argv) {
    if (argc < 3) {
        std::cerr << "Usage: whisper_bench <model.bin> <audio.wav> [threads=4] [lang=auto] [audio_ctx=0|dynamic] [max_sec=0]\n";
        return 1;
    }

    const std::string model_path = argv[1];
    const std::string wav_path = argv[2];
    const int threads = argc > 3 ? std::atoi(argv[3]) : 4;
    const std::string lang = argc > 4 ? argv[4] : "auto";
    const std::string ctx_mode = argc > 5 ? argv[5] : "0";
    const double max_sec = argc > 6 ? std::atof(argv[6]) : 0.0;

    std::vector<float> samples;
    if (!load_wav_pcm16_16khz(wav_path, samples, max_sec)) {
        return 2;
    }
    double audio_sec = static_cast<double>(samples.size()) / 16000.0;

    auto t0 = std::chrono::steady_clock::now();
    struct whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    cparams.flash_attn = true;
    struct whisper_context *ctx = whisper_init_from_file_with_params(model_path.c_str(), cparams);
    auto t1 = std::chrono::steady_clock::now();
    if (!ctx) {
        std::cerr << "Failed to load model: " << model_path << "\n";
        return 3;
    }
    double load_ms = std::chrono::duration<double, std::milli>(t1 - t0).count();

    struct whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.print_realtime = false;
    params.print_progress = false;
    params.print_timestamps = false;
    params.print_special = false;
    params.translate = false;
    params.no_timestamps = false;
    params.greedy.best_of = 1;
    params.n_threads = threads;
    params.offset_ms = 0;
    params.no_context = true;
    params.single_segment = false;
    params.suppress_blank = true;
    params.suppress_nst = true;

    if (lang != "auto" && !lang.empty()) {
        params.language = lang.c_str();
        params.detect_language = false;
    } else {
        params.language = nullptr;
        params.detect_language = false;
    }

    int chosen_ctx = 0;
    if (ctx_mode == "dynamic") {
        chosen_ctx = compute_dynamic_audio_ctx(samples.size());
    } else {
        chosen_ctx = std::atoi(ctx_mode.c_str());
    }
    params.audio_ctx = chosen_ctx;

    whisper_reset_timings(ctx);
    auto t2 = std::chrono::steady_clock::now();
    int rc = whisper_full(ctx, params, samples.data(), static_cast<int>(samples.size()));
    auto t3 = std::chrono::steady_clock::now();
    if (rc != 0) {
        std::cerr << "whisper_full failed: " << rc << "\n";
        whisper_free(ctx);
        return 4;
    }

    double total_ms = std::chrono::duration<double, std::milli>(t3 - t2).count();
    struct whisper_timings *timings = whisper_get_timings(ctx);
    double encode_ms = timings ? timings->encode_ms : 0.0;
    double decode_ms = timings ? timings->decode_ms : 0.0;
    double rtf = audio_sec > 0.0 ? (total_ms / 1000.0) / audio_sec : 0.0;

    std::string text;
    int n_seg = whisper_full_n_segments(ctx);
    for (int i = 0; i < n_seg; ++i) {
        const char *seg = whisper_full_get_segment_text(ctx, i);
        if (seg) text += seg;
    }

    std::cout << "SYSINFO: " << whisper_print_system_info() << "\n";
    std::cout << "RESULT: audio_sec=" << audio_sec
              << " threads=" << threads
              << " audio_ctx=" << chosen_ctx
              << " load_ms=" << static_cast<int>(load_ms)
              << " encode_ms=" << static_cast<int>(encode_ms)
              << " decode_ms=" << static_cast<int>(decode_ms)
              << " total_ms=" << static_cast<int>(total_ms)
              << " rtf=" << rtf << "\n";
    std::cout << "TEXT: " << text << "\n";

    whisper_free(ctx);
    return 0;
}
