# Fi — Engineering Handover Notes (for Claude)

**Updated:** 2026-12-22 · **Workspace:** `/Users/quan/Swift` · **Current Milestone:** **Fi v0.2** (Zero-Prompt Scan, Financial-First Team UX, QR Onboarding, Multi-Account Switcher, Live Frappe v16 Sync & Desktop MCP)

---

## 1. Product Vision & Current State

**Fi** is a minimal, zero-prompt, financial-first receipt and invoice scanner, low-storage compressor (`~100–300 KB/page`), team onboarding suite, and AI/MCP extraction pipeline built on a **single shared pure-Swift core (`ReceiptCore`)**.

All core components compile cleanly, pass automated tests, and are live against **`https://fi.bantoo.app`**:

### What Is Built, Tested & Live Today
- **Brand Identity (`SpaceMono-Regular`):**
  - Optically centered **`SpaceMono-Regular`** `"Fi"` mark (`#FAF9F6` on `#111113`).
  - Master assets: `Assets/Brand/fi-logo-1024.png`, `Assets/Brand/fi-logo.svg`, `Assets/Fonts/SpaceMono-{Regular,Bold}.ttf`.
  - Apple: Light/opaque RGB, Dark/transparent, and Tinted/B&W `AppIcon.appiconset` variants + `FiLogoGlyph.imageset` template asset + explicit `UIAppFonts` in `FiApp-Info.plist`.
  - Android: Exact `<vector>` drawables (`res/drawable/ic_launcher_foreground.xml`, `ic_fi_logo_glyph.xml`) + `<monochrome>` adaptive icon XMLs (`res/mipmap-anydpi-v26/ic_launcher*.xml`) + legacy mipmaps.
  - Frappe: `Frappe/fi/fi/public/logo.svg`, `favicon.png`, wired via `fi/setup.py` and `hooks.py` (`Navbar Settings.app_logo`, `Website Settings.app_logo`, `banner_image`, `favicon`).

- **Shared Pure-Swift Core (`Package.swift`, `Sources/ReceiptCore/`):**
  - `Models.swift`: `ReceiptRecord` (with `ocrText`, `owner`, `ownerFullName`), `ReceiptStatus` (non-technical labels: `Saved`, `Processing`, `Verified`), `PostScanBehavior` (`.preview` / `.continuous`).
  - `ReceiptQuickParser.swift`: Coordinate-sorted `(x, y)` `RecognizedTextBox` row reconstruction (`reconstructLines`), receipt math validation (`subtotal + tax ≈ total`), and **Scan Quality Score (`0.0–1.0`, `isGoodQuality >= 0.55`)**.
  - `ReceiptAnalytics.swift`: Strictly single-currency multi-currency reporting (`ReportPeriod`, `CurrencySpendSummary`, `ReceiptReport` — **never sums mixed currencies like `ZMW` + `USD`**) + `ReceiptExporter` (RFC-4180 CSV & JSON report bundle).
  - `FrappeClient.swift`: Multi-account `FrappeSession` (backward-compatible `init(from:)` decoding, `accountID`, `displayCompanyName`, `roles`, `isSystemManager`, `isAdmin`, `suggestedCompanies`, `setupCompleted`, `teamVisibility`, `aiMode`), `TeamInviteLink`, `parseDeviceLinkPayload` (`fi://link?...`, URL, JSON, bare code), `redeemQRPayload`, `fetchProfile`, `updateSiteConfig`, `createTeamInvite`, `createSelfDeviceLink`, plus `uploadReceipt`, `listReceipts`, `fetchReceiptImageData`, `deleteRemoteReceipt`.
  - `Tests/ReceiptCoreTests/ReceiptCoreTests.swift`: **`15/15` Swift Testing tests passing** (`0.010s`).

- **Frappe v16 Backend (`Frappe/fi/`, live at `https://fi.bantoo.app`, version `0.2.0`):**
  - DocTypes: `Fi Receipt` (`FI-RCPT-.YYYY.-.#####`, unique `client_id`, `ocr_text`, private `Attach Image`, promotion fields `linked_doctype`/`linked_name`), child table `Fi Receipt Item`, and Single DocType **`Fi Settings`** (`company_name`, `setup_completed`, `default_currency` default `ZMW`, `default_scope`, `team_visibility` `own_only`|`everyone`, `ai_mode` `shared_mcp`|`server_api`, `ai_provider`, `ai_model`, `ai_api_key`).
  - Optional background worker `fi/server_ai.py`: When `ai_mode == "server_api"` and an API key is saved, `frappe.enqueue("fi.server_ai.extract_receipt_job", ...)` calls Gemini / OpenAI / Anthropic via Python stdlib `urllib.request`.
  - API (`fi/api.py`): `ping`, `login`, `me`, `update_site_config` (`System Manager` only), `create_device_link`, `create_team_invite` (creates Frappe `User` if missing, assigns `System Manager` or `Accounts User`, returns 15-min `fi://link?...` QR payload), `redeem_device_link`, `upload_receipt`, `list_receipts` (respects `team_visibility`), `get_receipt`, `update_extraction`, `delete_receipt`.
  - Live site state: `company_name: "Bantoo"`, `suggested_companies: ["Bantoo"]`, `setup_completed: false` (ready for first admin confirmation), `default_currency: "ZMW"`, `team_visibility: "own_only"`, `ai_mode: "shared_mcp"`. Previously had `1` extracted receipt (`FI-RCPT-2026-00001`: Bread Cafe Mukuba, `ZMW 138.00`, VAT `19.03`, `2026-10-30`) and `1` queued receipt (`ready_for_ai`).

- **Desktop MCP Server (`MCP/fi_mcp_server.py`, launcher `MCP/fi-mcp`):**
  - Zero-dependency Python 3 stdlib stdio JSON-RPC 2.0 server with `7` tools (`fi_status`, `fi_list_receipts`, `fi_get_receipt_for_extraction` returning multimodal JPEG `image` block + `on_device_ocr_transcript`, `fi_save_extraction`, `fi_upload_local_receipt`, `fi_spending_report`, `fi_export_csv` with `owner` column) and `2` prompts.
  - Reads local credentials from `~/.config/fi/config.json` (`chmod 600`, already populated on this Mac — **never read or print secrets from it**).
  - `MCP/test_mcp_server.py`: **`2/2` tests passing** (`0.814s`).

- **Apple App (`Fi.xcodeproj`, `FiApp/` — iPhone, iPad, macOS):**
  - Adaptive `TabView` (iPhone) / `NavigationSplitView` (iPad & macOS) with tabs **`Receipts`**, **`Insights`**, **`Account`** and direct zero-prompt **`Scan`** (`VNDocumentCameraViewController` on physical iOS/iPadOS; file import/drop on macOS/Simulator).
  - Removed all sample/demo fixtures (obsolete `CapturePrepView.swift` & `SampleReceiptRenderer.swift` deleted; legacy sample UUIDs auto-purged on load).
  - `PostScanPreviewSheet.swift`: Quality-gated routing (`>= 0.55` + `Preview` mode → Preview sheet with zoomable image, merchant/total, Business/Personal toggle, **`Preview | Batch` sliding toggle**, **`Scan Next`**, and unchecked *"Technical options"* checkbox; `< 0.55` or `Batch` mode → back into scanner with clarity hint).
  - `ZoomableImageViewer.swift`: Full-screen `1×–6×` pinch/pan/double-tap zoom + floating **`✕` Close**.
  - `QRScannerAndGeneratorViews.swift`: `QRLinkScannerSheet` (`DataScannerViewController`), `TeamInviteQRSheet` (`CIQRCodeGenerator`), `FirstAdminCompanySetupCard`.
  - `ReceiptStore.swift`: Multi-account switcher with isolated per-account disk caches (`receipts_<account>.json`), Frappe role gating (`System Manager` only sees technical details, Server URL, MCP config, raw OCR, JSON, Team/AI config).
  - Builds cleanly on macOS, iOS Simulator, and physical **`Adam’s iPad`** (`UDID 00008101-001945582E2BA01E` — **latest v0.2 is installed**).

- **Android App (`Android/ReceiptCoreBridge/` + `Android/app/`):**
  - `ReceiptCoreBridge`: `swift-java 0.7.0` JNI bridge (`38` exported symbols in `FiBridge`) cross-compiled with official Swift SDK for Android (`swift-6.4.4-RELEASE_android`) → `Android/app/src/main/jniLibs/arm64-v8a/libReceiptCoreBridge.so`.
  - `ReceiptImagePrep.kt`: Subsampled decode, luminance-grid auto-crop, 2-step JPEG compression, ML Kit `(x, y)` bounding-box OCR (`recognizeTextBoxesBlocking`), and ZXing QR generator (`generateQRBitmap`).
  - `MainActivity.kt`: Adaptive **2-pane iPad-style split layout** on wide screens (`>= 700dp`), Google **ML Kit Document Scanner** (`play-services-mlkit-document-scanner:16.0.0-beta1` with `TakePicture` fallback), Play Services **QR Code Scanner** (`play-services-code-scanner:16.1.0`), full-screen pinch-to-zoom dialog, multi-account switcher, financial-first Receipts & multi-currency Insights with CSV/JSON export & share, and `System Manager`-only technical controls.
  - Fresh APK built cleanly at `Android/app/build/outputs/apk/debug/app-debug.apk` (zero warnings), **waiting to be installed on Samsung Galaxy S21** (`SM-G991B`, serial `R5CR300LRDL`).

---

## 2. Exact Build, Test & Deploy Commands

### Pure-Swift Core (`ReceiptCore`)
```bash
cd /Users/quan/Swift && ~/.swiftly/bin/swift test
```

### Desktop MCP Server
```bash
python3 -m unittest -v /Users/quan/Swift/MCP/test_mcp_server.py
```

### Apple (`macOS`, `iOS Simulator`, Physical `Adam’s iPad`)
> **Run sequentially, NOT concurrently** — parallel `xcodebuild` invocations collide on DerivedData `build.db` lock.
```bash
# macOS
cd /Users/quan/Swift && xcodebuild -project Fi.xcodeproj -scheme Fi -destination "platform=macOS" build

# iOS Simulator
cd /Users/quan/Swift && xcodebuild -project Fi.xcodeproj -scheme Fi -destination "generic/platform=iOS Simulator" build

# Physical iPad (Adam’s iPad)
cd /Users/quan/Swift && \
  xcodebuild -project Fi.xcodeproj -scheme Fi -destination "id=00008101-001945582E2BA01E" -allowProvisioningUpdates build && \
  xcrun devicectl device install app --device 00008101-001945582E2BA01E \
    "$HOME/Library/Developer/Xcode/DerivedData/Fi-ecrcmypfkukzafdqhbssouuzafed/Build/Products/Debug-iphoneos/Fi.app"
```

### Android (`ReceiptCoreBridge` + Jetpack Compose APK)
> **Mandatory Coupling Rule:** Whenever public method signatures on `FiBridge` change in `ReceiptCoreBridge.swift`, you MUST rebuild `ReceiptCoreBridge` AND copy `libReceiptCoreBridge.so` before running Gradle.
```bash
# 1. Cross-compile Swift-Java JNI bridge (arm64-v8a)
cd /Users/quan/Swift/Android/ReceiptCoreBridge && \
  ANDROID_NDK_HOME="$HOME/Library/Android/sdk/ndk/android-ndk-r30" \
  JAVA_HOME=/opt/homebrew/opt/openjdk@17 \
  ~/.swiftly/bin/swift build --swift-sdk aarch64-unknown-linux-android28 && \
  cp .build/out/Products/Debug-android-aarch64/libReceiptCoreBridge.so \
     /Users/quan/Swift/Android/app/src/main/jniLibs/arm64-v8a/libReceiptCoreBridge.so

# 2. Build debug APK (no ./gradlew wrapper in repo)
cd /Users/quan/Swift/Android && \
  JAVA_HOME=/opt/homebrew/opt/openjdk@17 \
  ANDROID_HOME="$HOME/Library/Android/sdk" \
  ~/.gradle/wrapper/dists/gradle-9.0.0-bin/d6wjpkvcgsg3oed0qlfss3wgl/gradle-9.0.0/bin/gradle assembleDebug --no-daemon

# 3. Install onto Galaxy S21 when connected
~/Library/Android/sdk/platform-tools/adb install -r /Users/quan/Swift/Android/app/build/outputs/apk/debug/app-debug.apk
```

### Frappe Remote Deploy (`ssh dev` → `/home/d/bench-casa`, site `fi.bantoo.app`)
```bash
rsync -avz --exclude '.git' --exclude '__pycache__' /Users/quan/Swift/Frappe/fi/ dev:/home/d/bench-casa/apps/fi/
ssh dev 'export PATH="$HOME/.local/bin:/usr/local/bin:$PATH"; cd ~/bench-casa && $(command -v bench || echo "/usr/local/bin/bench") --site fi.bantoo.app migrate && pkill -TERM -f "bench-casa/env/bin/[g]unicorn -b 127.0.0.1:8006"'
```

---

## 3. Critical Toolchain & Production Server Guardrails

1. **Multi-Tenant Server Safety (`ssh dev`):** `dev` hosts **multiple active production benches** under `supervisord` (`bench-14` `:8005`, `bench-e` `:8004`, `bench-live` `:8001`, `bench-zra` `:8000`, and our `bench-casa` `:8006`). User `d` does not have passwordless `sudo`. **NEVER touch any bench outside `~/bench-casa`**, and always bracket `[g]unicorn` in `pkill -TERM -f "bench-casa/env/bin/[g]unicorn -b 127.0.0.1:8006"` so `supervisord` respawns only `bench-casa` without killing the SSH command itself.
2. **Pure-Swift `ReceiptCore` Boundary:** Keep `Sources/ReceiptCore/` strictly `Foundation` + `#if canImport(FoundationNetworking)`. Zero `UIKit`, `AppKit`, `SwiftUI`, `Vision`, `CoreImage`, `CryptoKit`, `Combine`, or `Observation` imports so Android cross-compilation stays green.
3. **Host Java & Swift Toolchains:**
   - Default `java` on macOS is Oracle `1.8`; always set `JAVA_HOME=/opt/homebrew/opt/openjdk@17` for `swift-java` and Gradle.
   - Default `/usr/bin/swift` is Apple Xcode Swift (cannot cross-compile to Android); always use `~/.swiftly/bin/swift` with `--swift-sdk aarch64-unknown-linux-android28` and `ANDROID_NDK_HOME="$HOME/Library/Android/sdk/ndk/android-ndk-r30"` (NDK r30's `libc++_shared.so` is required on Android 15 / Galaxy S21).
4. **Android 16 KB Page Alignment & TLS:** Use Google Play Services ML Kit artifacts (zero extra native `.so` files in APK) to preserve 16 KB page alignment. Android 14/15 system CAs are exported to `filesDir/cacert.pem` by `MainActivity.ensureCABundleForSwiftNetworking()` and passed to `FiBridge.setSSLCertFile(...)`. `FrappeClient` sets an empty `Expect` header to prevent libcurl `HTTP 417` errors on gunicorn.
5. **Xcode File Sync & Info.plist:** `Fi.xcodeproj` uses `PBXFileSystemSynchronizedRootGroup` on `FiApp/`. Any `.swift` file placed inside `FiApp/` compiles automatically. Keep `FiApp-Info.plist` at repo root (outside `FiApp/`) so Xcode merges `UIAppFonts` cleanly instead of copying it as a resource.
6. **Secrets Hygiene:** Never print, commit, or log contents of `~/.config/fi/config.json`, API keys, or passwords.
7. **OCR Architecture Decision:** Skip 2-bit VLMs like Mirage for invoice digits (they hallucinate dense numbers). Use OS-native **Apple Vision** / **Google ML Kit** for coordinate-sorted `(x, y)` boxes + deterministic math check (`subtotal + tax ≈ total`), with Desktop MCP (`shared_mcp`) or Server AI API (`server_api`) for full line-item extraction.

---

## 4. Immediate Next Steps / Backlog

1. **Install v0.2 APK onto Samsung Galaxy S21:** As soon as connected over USB or wireless ADB, install `Android/app/build/outputs/apk/debug/app-debug.apk` and live-test Google ML Kit Document Scanner (auto-shutter/deskew), QR onboarding, pinch-to-zoom, and quality-gated `Preview | Batch` routing on physical Samsung hardware.
2. **Process the 2nd queued receipt on `fi.bantoo.app`:** `fi_status` last reported `ready_for_ai: 1, extracted: 1`. Run `fi_list_receipts(status="ready_for_ai")` via `fi-mcp` to inspect and extract it; optionally add a `--watch` background daemon mode to `MCP/fi_mcp_server.py` for zero-prompt desktop extraction.
3. **Multi-Page / PDF Invoice Support:** Bundle multi-page scans from VisionKit and ML Kit Document Scanner as multi-page attachments under a single `Fi Receipt` record instead of creating separate single-page records.
4. **Frappe `expense_request` & `flex` Integration:** Connect `Fi Receipt` (fields `linked_doctype` / `linked_name` are already defined in `fi_receipt.json`) to Adam's modernized Frappe apps: `https://github.com/the-bantoo/expense_request` and `https://github.com/fabricverse/flex`.
5. **Frappe Web Desk UI Polish:** Add an `"Invite Team Member (QR)"` action button on the Frappe Desk `Fi Settings` / `Fi Receipt` list toolbar so admins can also generate team QR codes from a web browser.
6. **Hand Back Summary:** When handing control back to Antigravity later, note any modified files, new `FiBridge` signatures, Frappe migrations run, and device test results at the bottom of this file.
