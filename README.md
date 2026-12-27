# Fi — Receipt Capture, Budgeting, Price Check, Local AI & Frappe Sync

Minimal, financial-first receipt and invoice capture suite across **iPhone, iPad, macOS (SwiftUI + `ReceiptCore`)**, **Android (100% pure Kotlin + Jetpack Compose)**, and **Web (Kotlin Multiplatform)**, synced through a custom **Frappe v16** app (`fi 0.7.2`) and processed by a zero-dependency **desktop MCP server** (`fi-mcp 0.7.2`).

Free & open source — bring your own AI. Connects to **`fi.bantoo.app`** by default, then to your ERPNext site of choice, or self-host anywhere.

## Highlights (`0.7.2`)
- **Zero-Prompt Capture & Handwritten Support:** Instant edge-crop, compression, coordinate-sorted OCR, automatic colored-ink chroma detection with `Enhanced` fallback, and non-jamming single-flight background sync.
- **Local AI (Offline) & Country Tax Presets:** Optional zero-cloud text-LLM structuring (`LocalAIExtractor` / `FiLocalAI` over Ollama / llama.cpp OpenAI-compatible endpoints) paired with country-aware tax presets (`ZM · ZRA 16% TPIN`, `ZA · SARS 15%`, `KE · KRA 16%`, `GB · HMRC 20%`, `US`).
- **Seamless Inline Editing:** Click any name, total, Tax ID/TPIN, note, or line item to edit in place with faint dotted underlines that transition smoothly on focus.
- **Team Approvals & Reimbursements:** `Pending Review → Approved → Reimbursed` workflow with Admin batch checkboxes, modal approve/reimburse actions, per-user monthly spending caps, and CSV / Print-PDF summaries.
- **ERPNext Promotion:** Push receipts to `Purchase Invoice` or `Expense Claim` (or download ERPNext-ready CSV bundles) directly from Apple, Android, Web, or MCP.
- **Offline-First Web App (`/manage`):** Pure Kotlin/JS sharing `SharedKotlin/` (`fi-shared`), backed by a Service Worker (`fi-sw.js`) and IndexedDB upload queue.
- **Learns From You:** Manual edits auto-verify receipts and save learned `VendorRule` entries locally and on Frappe (`fi.api.record_correction`).

## Repository Layout

| Path | Description |
|---|---|
| `Package.swift`, `Sources/ReceiptCore/` | Pure-Swift 6 core (`Models`, `ReceiptQuickParser`, `ReceiptAnalytics`, `LocalAIExtractor`, `TaxCountryPreset`, `FrappeClient`) |
| `Tests/ReceiptCoreTests/` | Swift Testing unit tests (`19/19` passing) |
| `Fi.xcodeproj`, `FiApp/` | SwiftUI app for iPhone, iPad, and macOS |
| `SharedKotlin/` | Pure Kotlin Multiplatform core (`fi-shared`) shared by Android and Web |
| `Android/app/src/main/java/com/fi/app/` | Pure-Kotlin Android app (`model/`, `core/`, `sync/`, `ui/`, `ReceiptImagePrep.kt`, `MainActivity.kt`) |
| `Web/` | Kotlin/JS management web app served at `https://fi.bantoo.app/manage` |
| `Frappe/fi/` | Frappe v16 app `fi 0.7.2` live at `https://fi.bantoo.app` |
| `MCP/` | Zero-dependency Python 3 stdio MCP server (`fi-mcp 0.7.2`, `12` tools, `5/5` tests passing) |
| `.github/workflows/ci.yml` | GitHub Actions CI |

## Build & Test Commands

```bash
# Shared Swift Core
swift test

# Desktop MCP Server
python3 -m unittest -v MCP/test_mcp_server.py

# Shared Kotlin Multiplatform Core & Web App
JAVA_HOME=/opt/homebrew/opt/openjdk@17 gradle -p SharedKotlin jvmTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 gradle -p Web jsBrowserProductionWebpack

# Pure-Kotlin Android (requires JDK 17)
JAVA_HOME=/opt/homebrew/opt/openjdk@17 gradle -p Android testDebugUnitTest assembleDebug

# Apple (run sequentially — never concurrently on same DerivedData)
xcodebuild -project Fi.xcodeproj -scheme Fi -destination "platform=macOS" build
xcodebuild -project Fi.xcodeproj -scheme Fi -destination "generic/platform=iOS Simulator" build
```

## Credits
Made by [Adam Dawoodjee](https://adam.dawoodjee.com) · [GitHub](https://github.com/dawoodjee/fi-app)
