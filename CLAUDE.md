# CLAUDE.md — Fi Project Guide

See [HANDOVER.md](HANDOVER.md) for full architecture, live site status, and next steps.

## Layout
- `Sources/ReceiptCore/` — Pure-Swift 6 core (models, `ReceiptQuickParser`, multi-currency `ReceiptAnalytics` & `ReceiptExporter`, `FrappeClient`).
- `Tests/ReceiptCoreTests/` — Swift Testing unit tests (`17/17` passing).
- `Fi.xcodeproj`, `FiApp/` — SwiftUI app for iPhone, iPad, macOS (`PBXFileSystemSynchronizedRootGroup`; keep `FiApp-Info.plist` outside `FiApp/`).
- `Android/app/` — 100% pure-Kotlin Jetpack Compose Material 3 app (zero JNI/Swift `.so` libs; ML Kit Document Scanner, ML Kit OCR, Play Services QR scanner, ZXing QR generator, adaptive 2-pane tablet layout).
- `Web/` — Pure Kotlin/JS management web app compiled to `Frappe/fi/fi/public/web/fi-web.js` (served at `/manage`).
- `Frappe/fi/` — Custom Frappe v16 app deployed at `https://fi.bantoo.app` (`ssh dev`, `/home/d/bench-casa`), including landing page at `/` and Kotlin/JS web app at `/manage`.
- `MCP/` — Zero-dependency Python 3 stdlib stdio JSON-RPC 2.0 MCP server (`fi-mcp`).
- `scripts/install-android-wifi.sh` — Builds and installs the latest Android APK over Wi-Fi/USB ADB on every release.

## Guardrails & Release Rules
- **Server (`ssh dev`):** Production server hosts multiple active benches. Touch **ONLY** `~/bench-casa` and site `fi.bantoo.app`. Reload gunicorn safely with `pkill -HUP -f "bench-casa/env/bin/[g]unicorn -b 127.0.0.1:8006"` (brackets prevent self-kill).
- **Versioning:** Use `0.<minor>.<x>` for releases (no `v` prefix, omit `.y` unless debug `y > 0`, e.g. `0.3.1` or `0.3.1.1`).
- **Android Wi-Fi Update on Every Release:** Always run `./scripts/install-android-wifi.sh` (`SKIP_BUILD=1` if APK was just built) on every release to push the latest APK to connected Wi-Fi Android device(s).
- **Pure-Swift Core:** Never import `UIKit`, `AppKit`, `SwiftUI`, `Vision`, `CoreImage`, `CryptoKit`, `Combine`, or `Observation` in `Sources/ReceiptCore/`.
- **Toolchains:** Always set `JAVA_HOME=/opt/homebrew/opt/openjdk@17` for Gradle (`Android` and `Web`).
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
