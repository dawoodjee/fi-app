# Fi — Receipt Capture, Budgeting, Price Check, AI/MCP & Frappe Sync

Minimal, financial-first receipt and invoice capture suite across **iPhone, iPad, macOS (SwiftUI + `ReceiptCore`)** and **Android (100% pure Kotlin + Jetpack Compose)**, synced through a custom **Frappe v16** app (`fi v0.3.0`) and processed by a zero-dependency **desktop MCP server** (`fi-mcp v0.3.0`).

## What's New in v0.3
- **100% Pure-Kotlin Android:** Retired `swift-java` JNI / `libReceiptCoreBridge.so` and all 26 Swift runtime `.so` libraries in favor of native Kotlin + Coroutines + `HttpsURLConnection` (`AndroidCAStore`), eliminating JNI/NDK friction and shrinking the APK.
- **iPad-Caliber Android UX Parity:** Neutral `#F5F5F7` / `#0E0E11` canvas, crisp elevated `16dp` cards with subtle hairlines, `SpaceMono-Regular` badge and tabular numbers, adaptive **2-pane split layout on tablets/foldables/landscape (`>= 600dp`)**, and full-screen pinch-to-zoom image viewer with `Close`.
- **Zero Sync Jamming (Apple & Android):** Instant optimistic local persistence (`needsUpload = true`), single-flight serialized background upload queue (`Mutex` / worker loop) with retry backoff, ID-based post-`await` merging, and anti-clobber pulls that never overwrite unsynced local edits.
- **Handwritten Document Support:** Automatic colored-ink chroma detection + low-confidence OCR fallback switches from harsh `B&W Doc` to ink-preserving `Enhanced`, marks `isHandwritten`, enables Apple Vision `automaticallyDetectsLanguage`, and sends handwriting hints to Server AI & MCP.
- **Uncertainty & User Adjustments → Training Data:** Non-intrusive `"Quick check"` pill/card when fields are uncertain or handwritten; 1-tap category changes and field edits persist as learned **`VendorRule`** entries locally and on Frappe (`fi.api.record_correction`), auto-filling future scans and guiding `server_ai.py` + `fi-mcp`.
- **Budgets & Photo Price Comparison:** Monthly overall + per-category budgets (`BudgetStatus`) and unit-price tracking across vendors with **`Compare Photo`** (scan a shelf tag, quote, or receipt to compare against historical prices without adding an expense unless saved).
- **Company Lifecycle (`Pilot` → `Go Live`) & Custom Categories:** Admins can freely change Company selection (with Frappe suggestions) while in **Pilot** and lock it via **Go Live**, plus add/remove custom categories synced across all clients.

## Brand Identity
- Optically centered **`SpaceMono-Regular`** `"Fi"` mark (`#FAF9F6` on `#111113`).
- Master assets: `Assets/Brand/fi-logo-1024.png`, `Assets/Brand/fi-logo.svg`, and `Assets/Fonts/SpaceMono-*.ttf`.

## Repository Layout

| Path | Description |
|---|---|
| `Package.swift`, `Sources/ReceiptCore/` | Pure-Swift 6 core (`Models`, `ReceiptQuickParser`, `ReceiptAnalytics` w/ Budgets & Price Comparison, `FrappeClient` v0.3) |
| `Tests/ReceiptCoreTests/` | Swift Testing unit tests (`17/17` passing) |
| `Fi.xcodeproj`, `FiApp/` | SwiftUI app for iPhone, iPad, and macOS |
| `Android/app/src/main/java/com/fi/app/` | Pure-Kotlin Android app (`model/`, `core/`, `sync/`, `ui/`, `ReceiptImagePrep.kt`, `MainActivity.kt`) |
| `Android/app/src/test/java/com/fi/app/` | Kotlin JVM unit tests (`FiCoreTest.kt`) |
| `Frappe/fi/` | Frappe v16 app `fi v0.3.0` live at `https://fi.bantoo.app` |
| `MCP/` | Zero-dependency Python 3 stdio MCP server (`fi-mcp v0.3.0`) w/ `fi_price_comparison`, budgets & learned rules |

## Build & Test Commands

```bash
# Shared Swift Core
swift test

# Apple (run sequentially — never concurrently on same DerivedData)
xcodebuild -project Fi.xcodeproj -scheme Fi -destination "platform=macOS" build
xcodebuild -project Fi.xcodeproj -scheme Fi -destination "generic/platform=iOS Simulator" build

# Pure-Kotlin Android (requires JDK 17)
JAVA_HOME=/opt/homebrew/opt/openjdk@17 gradle -p Android testDebugUnitTest assembleDebug --no-daemon

# Desktop MCP Server
python3 -m unittest -v MCP/test_mcp_server.py
```
