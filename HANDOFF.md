# HANDOFF

Updated: 2026-12-08 by Claude Code.

## Current state
- Android: MVP works. Bubble overlay rework, settings fixes and localized errors are committed.
- macOS: `apple/` SwiftPM package is committed. Build: `apple/scripts/build_macos_app.sh`. Sign with "WhisperBubble Dev".
- Tests: Android JVM tests in `android/app/src/test`, macOS swift-testing tests in `apple/Tests/WhisperBubbleCoreTests`. Commands in `AGENTS.md`.

## Next step
- None in progress.

## Open questions
- Russian model-facing text (prompts, whisper primer) stays by owner decision; see `AGENTS.md` > Language.
