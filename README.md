# WhisperBubble

Open-source, privacy-first voice dictation app for **Android**, **iOS**, and **macOS** with on-device Whisper transcription, optional cloud STT/LLM providers (by API key), and Wispr Flow–style adjustable text post-processing.

## Repository Structure

```text
whisper-bubble/
├── shared/
│   ├── whisper.cpp/     # Shared C++ Whisper inference engine (git submodule)
│   ├── models.json      # Curated open-source Hugging Face GGML model catalog
│   └── prompts.json     # Post-processing system prompts (Off / Light / Medium / Strong)
├── android/             # Native Kotlin + Jetpack Compose + NDK (Android)
└── apple/               # Native SwiftUI (iOS + macOS) — Stage 2
```

## Features (Stage 1 — Android)

- **Floating Bubble Overlay**: Draggable bubble over any app (`SYSTEM_ALERT_WINDOW`) with live audio level animation and quick cancel.
- **Direct Text Insertion**: Inserts transcribed text straight into the focused input field via Android `AccessibilityService` (with automatic clipboard fallback).
- **Local On-Device STT (`whisper.cpp`)**: Built-in Model Manager downloads quantized GGML models directly from Hugging Face (e.g. `large-v3-turbo-q5_0` for fast RU+EN dictation on modern ARM64 phones).
- **Cloud STT (Optional, Bring Your Own API Key)**: OpenAI (`gpt-4o-mini-transcribe`, `whisper-1`), Google Gemini (`gemini-2.5-flash`), or any OpenAI-compatible endpoint (e.g. Groq).
- **Adjustable LLM Post-Processing**: 4 levels (`Off`, `Light`, `Medium`, `Strong`) powered by Gemini, OpenAI, or Anthropic Claude.
- **History**: Local dictation history with quick copy and raw vs. cleaned comparison.

## Building Android

See [android/README.md](android/README.md) for prerequisites and build commands.

## License

MIT
