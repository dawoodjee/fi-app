# Fi Roadmap & Versioning

## Versioning Scheme: `0.<minor>.<x>` (debug: `0.<minor>.<x>.<y>`)
- **`0.<minor>`** (`1`–`999`): Feature milestone (e.g. `0.3` = Pure-Kotlin Android + Kotlin/JS Web + Budgets + Photo Price Check + Handwritten Support).
- **`<x>`**: Small improvements & polish within the milestone (e.g. `0.3.1`).
- **`<y>`**: Shown **only** on debug/hotfix versions (`y > 0`, e.g. `0.3.1.1`). Regular releases omit `.0`.
- Displayed without a `v` prefix (e.g. `0.3.0`, not `v0.3.0`).
- *(Note: Xcode `MARKETING_VERSION` uses `0.<minor>.<x>` and `CURRENT_PROJECT_VERSION` encodes `<minor>*1000 + <x>*10 + <y>`.)*

## Completed Milestones
- **`0.1.0`** — Core Swift `ReceiptCore`, Apple SwiftUI capture MVP, Frappe v16 `fi` backend, initial MCP server.
- **`0.2.0`** — `SpaceMono-Regular` branding, zero-prompt capture, pinch-to-zoom viewer, QR team onboarding, Frappe roles, multi-account switcher, Server AI API mode, multi-currency Insights.
- **`0.3.0`** — 100% pure-Kotlin Android with iPad UX parity, non-jamming single-flight sync queue, handwritten ink-preserving pipeline, uncertainty flags + learned `VendorRule` training data, monthly budgets & photo price comparison, Pilot → Go Live company lifecycle, custom categories, About credits, **`fi.bantoo.app` landing page + Kotlin/JS management web app**.
- **`0.3.1`** — Minimal UI polish, generous whitespace, interactive tooltips, editable line items, Wi-Fi Android install script.
- **`0.4.0`** — Removed redundant second splash screen; duplicate-receipt detection (`SHA-256` + merchant/date/total ±1%) on backend, Apple, Android & Web; budget pace warnings & recurring bill detection across all clients + MCP; multi-page scan review/reorder/stitching on Apple & Android; inline pure-Kotlin QR code SVG + drag-and-drop batch upload on `/manage`.
- **`0.5.0`** — **Kotlin Multiplatform** shared core (`SharedKotlin/`) powering both Android and Web (`kotlin("multiplatform")`), offline-first `/manage` Web app with **Service Worker + IndexedDB** upload queue, and **ERPNext / Frappe accounting promotion** (`Purchase Invoice` / `Expense Claim` + ERPNext-ready CSV export bundles) across Frappe, MCP, Web, Apple, and Android.
- **`0.5.1`** — Inline click-to-edit UX with subtle editable cues across Apple, Android & Web; **free & open source · bring your own AI** messaging; default multi-tenant `fi.bantoo.app` with self-hosted toggle in Settings; Admin-configurable external **ERPNext site connection & remote promotion**.
- **`0.5.2`** — Seamless faint dotted-underline inline editing across Apple, Android & Web (zero box chrome, smooth transition).
- **`0.6.0`** — Team approval workflow (`Pending Review → Approved → Reimbursed`) with Admin batch actions, receipt splits & per-user monthly spending caps, reimbursement summary export (CSV & Print/PDF), auto-verify on manual edits, and MCP tools `fi_set_approval_status` & `fi_reimbursement_summary`.
- **`0.7.0`** — **Local AI extraction engine** (`LocalAIExtractor` / `FiLocalAI` over OpenAI-compatible/Ollama endpoints, zero cloud), **country-aware tax compliance presets** (`ZM · ZRA 16% TPIN`, `ZA · SARS 15%`, `KE · KRA 16%`, `GB · HMRC 20%`, `US`), inline-editable `Tax ID / TPIN` across Apple/Android/Web, and **GitHub Actions CI** (`.github/workflows/ci.yml`).
- **`0.7.1`** — Wired Local AI & automatic Tax ID/TPIN extraction into Apple & Android capture pipelines, added **Local AI (Offline)** settings UI on Apple & Android, added Web **Tax Preset** selector and single-receipt **Approve / Mark Reimbursed** buttons in the modal, and eliminated the last Swift compiler warning.
- **`0.7.2`** — Final UX & docs cleanup: updated landing page (`fi.bantoo.app`) with Local AI & Team Approvals cards, refreshed `README.md` & `ROADMAP.md`, Python syntax audit, and full regression verification across all targets.
- **`0.7.3`** — Responsive Refresh with live spinner & status feedback across Apple & Android, auto-verified complete scans + clearer **`Needs review`** status label, minimal home-screen **Update available** badge (`↑ <version>`) powered by `/api/method/fi.api.ping`, and tappable **About → What's New** modal on Apple, Android & Web.
- **`0.8.0`** — **On-device tiny LLM model manager** (`SmolLM2 360M`, `Qwen 2.5 0.5B`, `Llama 3.2 1B` GGUF download/delete), **direct in-app Android APK update** (`FiApkUpdater` + `FileProvider` + GitHub Release APK asset), **1-tap Needs Review queue mode** across Apple/Android/Web, **Share-to-Fi PDF & image import** (`ACTION_SEND` + `PdfRenderer` / `PDFKit`), **Receipt Split editor** (`splits_json`), **Vendor autocomplete & merge** (`fi.api.merge_vendors`), and **Pre-scan blur & glare guard**.
- **`0.8.1`** — Standardized bundle ID (`com.dawoodjee.fi`), global crash guards & defensive malformed-input handling/tests across all layers, full light & dark mode parity (Web, landing page, Apple, Android), tooltips, and tighter copy.
- **`0.8.2`** — Auto-refresh with spinning sync → green checked-cloud icon across Apple/Android/Web, HTTP-Range resumable local model downloads with auto-retry & pause/resume, first-scan offline AI model offer after preview closes, and Technical-gated custom IP/endpoint toggle below on-device models.

## Later (`0.9+`)
- **Bank & Mobile Money Auto-Reconciliation** — Import Airtel Money / MTN MoMo / bank CSV statements and auto-match against scanned receipts (flagging unmatched transactions).
- **Monthly Tax Compliance Pack** — One-tap ZIP export formatted for ZRA / SARS / KRA VAT filing (summary CSV + PDF + linked receipt images).
- **Scheduled Spend Digests & Cap Alerts** — Weekly email/push spend digests and automatic threshold alerts at 80% and 100% of monthly budgets and user caps.
