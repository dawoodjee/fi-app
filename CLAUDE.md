# CLAUDE.md — Fi Project Guide

See [HANDOVER.md](HANDOVER.md) for full architecture, live site status, and next steps.

## Layout
- `Sources/ReceiptCore/` — Pure-Swift 6 core (models, `ReceiptQuickParser`, multi-currency `ReceiptAnalytics` & `ReceiptExporter`, `FrappeClient`).
- `Tests/ReceiptCoreTests/` — Swift Testing unit tests (`15/15` passing).
- `Fi.xcodeproj`, `FiApp/` — SwiftUI app for iPhone, iPad, macOS (`PBXFileSystemSynchronizedRootGroup`; keep `FiApp-Info.plist` outside `FiApp/`).
- `Android/ReceiptCoreBridge/` — `swift-java 0.7.0` JNI bridge (`38` symbols in `FiBridge`).
- `Android/app/` — Jetpack Compose Material 3 app (ML Kit Document Scanner, ML Kit OCR boxes, Play Services QR scanner, ZXing QR generator, adaptive 2-pane tablet layout).
- `Frappe/fi/` — Custom Frappe v16 app deployed at `https://fi.bantoo.app` (`ssh dev`, `/home/d/bench-casa`).
- `MCP/` — Zero-dependency Python 3 stdlib stdio JSON-RPC 2.0 MCP server (`fi-mcp`).

## Guardrails
- **Server (`ssh dev`):** Production server hosts multiple active benches. Touch **ONLY** `~/bench-casa` and site `fi.bantoo.app`. Reload gunicorn safely with `pkill -TERM -f "bench-casa/env/bin/[g]unicorn -b 127.0.0.1:8006"` (brackets prevent self-kill).
- **Pure-Swift Core:** Never import `UIKit`, `AppKit`, `SwiftUI`, `Vision`, `CoreImage`, `CryptoKit`, `Combine`, or `Observation` in `Sources/ReceiptCore/`.
- **Toolchains:** Always set `JAVA_HOME=/opt/homebrew/opt/openjdk@17` for `swift-java` & Gradle. Use `~/.swiftly/bin/swift` + `ANDROID_NDK_HOME="$HOME/Library/Android/sdk/ndk/android-ndk-r30"` when cross-compiling `ReceiptCoreBridge`.
- **Android Bridge Coupling:** Anytime `FiBridge` public signatures change, rebuild `ReceiptCoreBridge` and copy `libReceiptCoreBridge.so` to `Android/app/src/main/jniLibs/arm64-v8a/libReceiptCoreBridge.so` before running Gradle.
- **Apple Builds:** Run `xcodebuild` invocations sequentially (never concurrently) to avoid DerivedData `build.db` lock.
- **Secrets:** Never read, print, or commit `~/.config/fi/config.json` or any API keys/passwords.

## Key Commands
```bash
# Core & MCP tests
cd /Users/quan/Swift && ~/.swiftly/bin/swift test
python3 -m unittest -v /Users/quan/Swift/MCP/test_mcp_server.py

# Apple builds (sequential)
xcodebuild -project Fi.xcodeproj -scheme Fi -destination "platform=macOS" build
xcodebuild -project Fi.xcodeproj -scheme Fi -destination "generic/platform=iOS Simulator" build

# Android bridge + APK
cd /Users/quan/Swift/Android/ReceiptCoreBridge && ANDROID_NDK_HOME="$HOME/Library/Android/sdk/ndk/android-ndk-r30" JAVA_HOME=/opt/homebrew/opt/openjdk@17 ~/.swiftly/bin/swift build --swift-sdk aarch64-unknown-linux-android28 && cp .build/out/Products/Debug-android-aarch64/libReceiptCoreBridge.so /Users/quan/Swift/Android/app/src/main/jniLibs/arm64-v8a/libReceiptCoreBridge.so
cd /Users/quan/Swift/Android && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ~/.gradle/wrapper/dists/gradle-9.0.0-bin/d6wjpkvcgsg3oed0qlfss3wgl/gradle-9.0.0/bin/gradle assembleDebug --no-daemon

# Frappe deploy
rsync -avz --exclude '.git' --exclude '__pycache__' /Users/quan/Swift/Frappe/fi/ dev:/home/d/bench-casa/apps/fi/
ssh dev 'export PATH="$HOME/.local/bin:/usr/local/bin:$PATH"; cd ~/bench-casa && $(command -v bench || echo "/usr/local/bin/bench") --site fi.bantoo.app migrate && pkill -TERM -f "bench-casa/env/bin/[g]unicorn -b 127.0.0.1:8006"'
```
