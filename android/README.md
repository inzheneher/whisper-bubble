# WhisperBubble — Android

## Prerequisites
- JDK 17+ (e.g. `~/TOOLS/JAVA/17` or `21`)
- Android SDK (API 35) + NDK + CMake 3.22.1
- Submodule initialized: `git submodule update --init --recursive`

## Build Debug APK
```bash
cd android
./gradlew assembleDebug
```

Output APK: `android/app/build/outputs/apk/debug/app-debug.apk`

## Install on S25 Ultra (via USB/ADB)
```bash
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```
