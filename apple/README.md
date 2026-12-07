# WhisperBubble — Apple (iOS & macOS)

Stage 2 will add a unified SwiftUI Xcode project here:

- `Shared/`: Swift wrapper over `../shared/whisper.cpp` (with Metal / CoreML acceleration), model downloader reading `../shared/models.json`, cloud STT & LLM post-processing reading `../shared/prompts.json`.
- `iOS/`: Main app + Custom Keyboard Extension + Live Activity (Dynamic Island) for background recording on iPhone.
- `macOS/`: Menu bar app + global hotkey + floating HUD pill + Accessibility API text insertion.
