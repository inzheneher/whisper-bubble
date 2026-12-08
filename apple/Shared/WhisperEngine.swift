import CWhisper
import Foundation

public actor WhisperEngine {
    private var context: OpaquePointer?
    private var loadedModelPath: String?

    public init() {}

    deinit {
        if let ctx = context {
            whisper_free(ctx)
        }
    }

    public func preload(modelURL: URL) throws {
        guard FileManager.default.fileExists(atPath: modelURL.path) else {
            throw NSError(domain: "WhisperEngine", code: 1, userInfo: [NSLocalizedDescriptionKey: "Model file not found: \(modelURL.lastPathComponent)"])
        }
        if loadedModelPath == modelURL.path, context != nil { return }

        if let old = context {
            whisper_free(old)
            context = nil
            loadedModelPath = nil
        }

        var cparams = whisper_context_default_params()
        cparams.use_gpu = true
        cparams.flash_attn = true

        guard let ctx = whisper_init_from_file_with_params(modelURL.path, cparams) else {
            throw NSError(domain: "WhisperEngine", code: 2, userInfo: [NSLocalizedDescriptionKey: "Failed to initialize Whisper model"])
        }
        self.context = ctx
        self.loadedModelPath = modelURL.path
    }

    public func transcribe(
        modelURL: URL,
        samples: [Float],
        language: String,
        threads: Int,
        initialPrompt: String? = nil,
        isLivePreview: Bool = false
    ) throws -> String {
        guard samples.count >= 1600 else { return "" }
        try preload(modelURL: modelURL)
        guard let ctx = context else { return "" }

        var params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY)
        params.print_realtime = false
        params.print_progress = false
        params.print_timestamps = false
        params.print_special = false
        params.translate = false
        params.no_timestamps = false
        params.greedy.best_of = 1
        params.n_threads = Int32(max(1, threads))
        params.offset_ms = 0
        params.no_context = true
        params.single_segment = isLivePreview
        params.suppress_blank = true
        params.suppress_nst = true
        params.audio_ctx = computeDynamicAudioCtx(sampleCount: samples.count)

        let useLang = (!language.isEmpty && language != "auto")
        let cleanPrompt = initialPrompt?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""

        let rc: Int32 = samples.withUnsafeBufferPointer { buf in
            let runWithPrompt: (UnsafePointer<CChar>?) -> Int32 = { cPrompt in
                params.initial_prompt = cPrompt
                if useLang {
                    return language.withCString { cLang in
                        params.language = cLang
                        params.detect_language = false
                        return whisper_full(ctx, params, buf.baseAddress, Int32(buf.count))
                    }
                } else {
                    params.language = nil
                    params.detect_language = false
                    return whisper_full(ctx, params, buf.baseAddress, Int32(buf.count))
                }
            }

            if cleanPrompt.isEmpty {
                return runWithPrompt(nil)
            } else {
                return cleanPrompt.withCString { cPrompt in
                    runWithPrompt(cPrompt)
                }
            }
        }

        guard rc == 0 else {
            throw NSError(domain: "WhisperEngine", code: Int(rc), userInfo: [NSLocalizedDescriptionKey: "whisper_full failed (\(rc))"])
        }

        let nSeg = whisper_full_n_segments(ctx)
        var out = ""
        for i in 0..<nSeg {
            if let cStr = whisper_full_get_segment_text(ctx, i) {
                out += String(cString: cStr)
            }
        }
        return out.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private func computeDynamicAudioCtx(sampleCount: Int) -> Int32 {
        let seconds = Double(sampleCount) / 16000.0
        if seconds >= 22.0 { return 0 }
        let frames = Int(ceil((seconds + 2.5) * 50.0))
        let padded = ((frames + 63) / 64) * 64
        if padded < 384 { return 384 }
        if padded > 1500 { return 0 }
        return Int32(padded)
    }
}
