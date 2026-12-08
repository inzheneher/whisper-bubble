# AGENTS.md — shared rules for all coding agents

Read by Codex, Google Antigravity and Claude Code (via `CLAUDE.md` import).
Keep this file the single source of truth. Tool-specific additions go in `CLAUDE.md` only.

## Project

WhisperBubble: privacy-first voice dictation, on-device whisper.cpp + optional cloud STT/LLM.

- `android/` — Kotlin + Jetpack Compose + NDK. MVP works. Package `com.whisperbubble`.
- `apple/` — SwiftPM package (`apple/Package.swift`), macOS menu bar app. iOS not started.
- `shared/whisper.cpp/` — git submodule. Do not edit.
- `shared/models.json`, `shared/prompts.json` — shared by both platforms. A change here affects Android and macOS.
- `benchmarks/` — whisper.cpp benchmark. CI: `.github/workflows/android.yml`, `benchmark.yml`.

## Build and test commands

Android (no Gradle wrapper in repo; CI uses Gradle 8.13):
```bash
cd android
gradle testDebugUnitTest      # JVM unit tests, android/app/src/test
gradle assembleDebug          # debug APK
```
On the owner's Mac: `JAVA_HOME=~/Library/Java/JavaVirtualMachines/jbr-21.0.11/Contents/Home` and
`~/.gradle/wrapper/dists/gradle-8.13-bin/*/gradle-8.13/bin/gradle`. Android Studio's bundled JBR (Java 25) breaks Gradle 8.13.

macOS:
```bash
apple/scripts/build_macos_app.sh   # builds whisper.cpp (Metal) + swift build -c release + .app bundle
```
macOS unit tests (swift-testing; with Command Line Tools only the macro plugin path must be passed explicitly):
```bash
cd apple
swift test --disable-sandbox -Xswiftc -plugin-path -Xswiftc /Library/Developer/CommandLineTools/usr/lib/swift/host/plugins/testing
```
Tests live in `apple/Tests/WhisperBubbleCoreTests`.

Output: `apple/dist/WhisperBubble.app`. Sign with the "WhisperBubble Dev" identity, not ad-hoc: ad-hoc re-signing resets the Accessibility (TCC) grant.

## Mandatory loop after every development iteration

An iteration = any change to code, build files or `shared/*.json`. Before reporting the iteration as done:

1. **Build** every platform the change touches. A change in `shared/` touches both.
2. **Run unit tests** (`gradle testDebugUnitTest` for Android, `swift test ...` above for macOS). All must pass. Never skip, disable or weaken a test to get green.
3. **Write unit tests — mandatory.** Every change to logic gets a new or updated test for the changed behavior (parsers, encoders, state machines, settings, prompt/model catalogs, text post-processing, timing/animation decisions). If logic sits inside Android/UI code (overlay, AccessibilityService, audio capture, Compose), extract the decision into a pure function or class and test that. Only what truly needs a device gets a manual test checklist in the report instead, in addition to tests for the extracted logic. Swift: use swift-testing (`import Testing`); XCTest is not available with Command Line Tools only.
4. **Bug review** of the full diff (`git diff` + new files), **test code included**: check that tests assert the changed behavior, would fail without the fix, cover edge cases, and are not tautological or flaky. Also check production code for: logic errors, null/edge cases, threading and lifecycle (services, coroutines, JNI), resource leaks, permission handling, secrets in code or logs, regressions on the other platform.
   - Use a second model if your tool can run one; otherwise do a separate self-review pass that only looks for bugs.
5. **Fix** confirmed bugs, then repeat steps 1–4 for the fixed code.
6. **Report** to the user: what was built, test results (pass/fail counts), review findings (fixed / not fixed / false positive), manual test steps.

## Git rules

- Ask the user before every `git commit` and `git push`. Show the proposed commit message.
- Work on `main` and push straight to `origin main`. Do not create feature branches unless the user asks for one.
- If a branch was created anyway, delete it locally and on `origin` as soon as its commits are on `main`.
- Conventional Commits: `feat(android): ...`, `fix(macos): ...`, `chore: ...`.
- Never commit API keys, `local.properties`, model files (`*.bin`, `*.gguf`), build outputs (`apple/dist/`, `apple/.build*`).
- Do not rewrite history, do not touch the `shared/whisper.cpp` submodule pointer unless asked.

## Handoff between agents

The user switches between Claude Code, Antigravity and Codex when usage limits run out.

- At session start: read `HANDOFF.md`.
- At session end, or when the user says limits are running out: update `HANDOFF.md` — current task, state (done / in progress / broken), uncommitted files and why, next step, open questions. Keep it under 60 lines; replace stale content, do not append forever.

## Language

- Everything committed to the repo is English only: code, comments, identifiers, log and exception messages, commit messages, docs, `HANDOFF.md`, test names.
- User-facing text goes to localized resources, English by default: Android `res/values/strings.xml` + `res/values-ru/strings.xml`; macOS `L10n.t("English", "Russian")`. Errors thrown from code without a `Context` use `LocalizedException` (Android) and are resolved in UI with `userMessage(context)`.
- Exception: Russian text that is input to a model and affects recognition or post-processing quality stays as is. Do not translate it without the owner's approval:
  - Whisper initial prompt (`UserSettings.whisperInitialPrompt`, both platforms);
  - LLM prompts: `shared/prompts.json`, `PostProcessor.buildEffectivePrompt` (both platforms);
  - Gemini STT instruction in `CloudSttClient`;
  - the sample dictation phrase used by the post-processing test button.

## Communication

- Chat replies to the user: Russian, terse. Technical terms in English.
- Ask before destructive or irreversible actions (deleting files, resetting state, uninstalling, changing signing identity).
