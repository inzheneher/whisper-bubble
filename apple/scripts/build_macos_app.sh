#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
APPLE_DIR="$ROOT_DIR/apple"
WHISPER_BUILD="$APPLE_DIR/.build-whisper-macos"
APP_BUNDLE="$APPLE_DIR/dist/WhisperBubble.app"

# 1. Build whisper.cpp with Metal if needed
if [ ! -f "$WHISPER_BUILD/src/libwhisper.a" ]; then
  CMAKE_BIN="$(command -v cmake || echo "$HOME/Library/Android/sdk/cmake/3.22.1/bin/cmake")"
  "$CMAKE_BIN" -S "$ROOT_DIR/shared/whisper.cpp" -B "$WHISPER_BUILD" \
    -DCMAKE_BUILD_TYPE=Release \
    -DBUILD_SHARED_LIBS=OFF \
    -DWHISPER_BUILD_TESTS=OFF \
    -DWHISPER_BUILD_EXAMPLES=OFF \
    -DGGML_METAL=ON \
    -DGGML_METAL_EMBED_LIBRARY=ON \
    -DGGML_ACCELERATE=ON \
    -DGGML_OPENMP=OFF
  "$CMAKE_BIN" --build "$WHISPER_BUILD" --target whisper -j8
fi

# 2. Build Swift executable
cd "$APPLE_DIR"
swift build -c release --disable-sandbox

BIN_PATH="$APPLE_DIR/.build/release/WhisperBubbleMac"

# 3. Assemble .app bundle
rm -rf "$APP_BUNDLE"
mkdir -p "$APP_BUNDLE/Contents/MacOS" "$APP_BUNDLE/Contents/Resources"

cp "$BIN_PATH" "$APP_BUNDLE/Contents/MacOS/WhisperBubble"
cp "$ROOT_DIR/shared/models.json" "$APP_BUNDLE/Contents/Resources/models.json"
cp "$ROOT_DIR/shared/prompts.json" "$APP_BUNDLE/Contents/Resources/prompts.json"

# Generate .icns from shared/assets/app_icon_1024.png
ICON_SRC="$ROOT_DIR/shared/assets/app_icon_1024.png"
if [ -f "$ICON_SRC" ]; then
  sips -s format icns -z 512 512 "$ICON_SRC" --out "$APP_BUNDLE/Contents/Resources/AppIcon.icns" >/dev/null
fi

cat > "$APP_BUNDLE/Contents/Info.plist" << 'EOF'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleName</key>
    <string>WhisperBubble</string>
    <key>CFBundleDisplayName</key>
    <string>WhisperBubble</string>
    <key>CFBundleIdentifier</key>
    <string>com.whisperbubble.macos</string>
    <key>CFBundleVersion</key>
    <string>1</string>
    <key>CFBundleShortVersionString</key>
    <string>0.1.0</string>
    <key>CFBundleExecutable</key>
    <string>WhisperBubble</string>
    <key>CFBundleIconFile</key>
    <string>AppIcon</string>
    <key>CFBundlePackageType</key>
    <string>APPL</string>
    <key>LSMinimumSystemVersion</key>
    <string>14.0</string>
    <key>LSUIElement</key>
    <true/>
    <key>NSMicrophoneUsageDescription</key>
    <string>WhisperBubble needs microphone access to transcribe your voice locally or via your chosen API.</string>
</dict>
</plist>
EOF

# Ad-hoc sign so macOS permissions persist cleanly
codesign --force --deep --sign - "$APP_BUNDLE"

echo "Built: $APP_BUNDLE"
