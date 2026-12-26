# Fi — Receipt Capture, AI/MCP Prep & Frappe Sync

Minimal receipt and invoice capture suite built on a **shared pure-Swift core (`ReceiptCore`)** that runs natively on iOS, iPadOS, macOS, and Android (via the official Swift SDK for Android + `swift-java` JNI), synced through a custom **Frappe v16** app (`fi`) and processed by a zero-dependency **desktop MCP server** (`fi-mcp`).

## Brand Identity
- Centered **Space Mono Regular** `"Fi"` mark on obsidian (`#111113`) / warm paper (`#FAF9F6`).
- Master assets: `Assets/Brand/fi-logo-1024.png`, `Assets/Brand/fi-logo.svg`, and `Assets/Fonts/SpaceMono-*.ttf`.
- Installed across Apple (`FiApp/Assets.xcassets/AppIcon.appiconset`), Android (`mipmap-*/ic_launcher*` + adaptive foreground), and Frappe (`/assets/fi/logo.svg`).

## Repository Layout

| Path | Description |
|---|---|
| `Package.swift`, `Sources/ReceiptCore/` | Pure-Swift 6 core (`Foundation` + `FoundationNetworking` only): models (`ocrText`), `ReceiptQuickParser` (offline regex/keyword pre-fill), compression presets, multi-currency `ReceiptAnalytics` (`ReportPeriod`, tax, categories, top merchants) & `ReceiptExporter` (CSV/JSON), `FrappeClient` (login, upload, list, remote image fetch, delete), deterministic `SampleData` |
| `Tests/ReceiptCoreTests/` | Swift Testing unit tests for `ReceiptCore` (parsing, multi-currency reports, period filters, CSV/JSON export) |
| `Fi.xcodeproj`, `FiApp/` | SwiftUI app for iPhone, iPad, and macOS (hardware-subsampled decode, Vision edge-crop, offline Vision OCR, 1-tap Quick Capture, drag-and-drop, Files import, multi-currency Insights with CSV/JSON export, native `Settings` scene `⌘,`, local disk persistence, edit sheet, remote image fetch, Frappe sync, MCP config export) |
| `Android/ReceiptCoreBridge/` | Thin `swift-java 0.7.0` JNI bridge exposing `ReceiptCore`, `ReceiptQuickParser`, multi-currency reports/exporters, disk persistence & `FrappeClient` to Kotlin (`42` exported symbols) |
| `Android/app/` | 3-tab Jetpack Compose Material 3 Android app (`Inbox` · `Insights` · `Settings`, subsampled decode, bright-paper auto-crop, 2-step JPEG compression, offline Play Services ML Kit OCR, 1-tap Quick Capture, multi-currency Insights & CSV/JSON save/share, inline edit/delete, remote image fetch, Frappe sign-in) |
| `Frappe/fi/` | Custom Frappe v16 app deployed at `https://fi.bantoo.app` (`Fi Receipt` with `ocr_text` + `Fi Receipt Item`, `fi.api.*` including `delete_receipt` & QR device-link pairing) |
| `MCP/` | Zero-dependency Python 3 stdio MCP server (`fi-mcp`), tests, and setup guide (`MCP/README.md`) |

## Build & Test Commands

### Pure-Swift Core
```bash
swift test
```

### Apple (iOS / iPadOS / macOS)
Open `Fi.xcodeproj` in Xcode, or build from the shell:
```bash
xcodebuild -project Fi.xcodeproj -scheme Fi -destination "platform=macOS" build
xcodebuild -project Fi.xcodeproj -scheme Fi -destination "generic/platform=iOS Simulator" build
```

### Android (Swift-Java + Jetpack Compose)
```bash
cd Android
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" gradle assembleDebug --no-daemon
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
*(Rebuild `Android/ReceiptCoreBridge` only when changing `FiBridge` signatures.)*

### Desktop MCP Server
```bash
python3 -m unittest -v MCP/test_mcp_server.py
```
See [MCP/README.md](MCP/README.md) for Claude Desktop / Cursor / Antigravity setup.
