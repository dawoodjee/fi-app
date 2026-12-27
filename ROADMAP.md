# Fi Roadmap & Versioning

## Versioning Scheme: `0.<minor>.<x>.<y>`
- **`0.<minor>`** (`1`–`999`): Feature milestone (e.g. `0.3` = Pure-Kotlin Android + Kotlin/JS Web + Budgets + Photo Price Check + Handwritten Support).
- **`<x>`**: Small improvements & polish within the milestone (e.g. `0.3.1.0`).
- **`<y>`**: Debugging, crash fixes, & hotfixes (e.g. `0.3.1.1`).
- *(Note: Xcode `MARKETING_VERSION` uses 3-part SemVer `0.<minor>.<x>` and `CURRENT_PROJECT_VERSION` encodes `<minor>*1000 + <x>*10 + <y>`, while all app UIs, Frappe, MCP, Web, and GitHub tags display the full 4-part `0.<minor>.<x>.<y>`.)*

## Completed Milestones
- **`v0.1.0.0`** — Core Swift `ReceiptCore`, Apple SwiftUI capture MVP, Frappe v16 `fi` backend, initial MCP server.
- **`v0.2.0.0`** — `SpaceMono-Regular` branding, zero-prompt capture, pinch-to-zoom viewer, QR team onboarding, Frappe roles, multi-account switcher, Server AI API mode, multi-currency Insights.
- **`v0.3.0.0`** — 100% pure-Kotlin Android with iPad UX parity, non-jamming single-flight sync queue, handwritten ink-preserving pipeline, uncertainty flags + learned `VendorRule` training data, monthly budgets & photo price comparison, Pilot → Go Live company lifecycle, custom categories, splash screen + About credits, **`fi.bantoo.app` landing page + Kotlin/JS management web app**.

## Planned Iterations

### `v0.4.0.0` — Live Budgets, Price Alerts & Duplicate Detection
- Automatic duplicate-receipt detection (`merchant + date + total ± 1% + SHA-256`) before uploading.
- Smart budget pace warnings (e.g. *"At your current pace, Meals will hit K2,400 by month end"*) and recurring bill detection (utilities, SaaS, rent).
- Multi-page stitched receipt/invoice capture with page reordering on Android & iOS.
- Web App: inline QR code SVG rendering inside **Invite Team Member** + drag-and-drop batch upload.

### `v0.5.0.0` — Kotlin Multiplatform Core & Offline-First Web
- Share `FiModels`, `FiQuickParser`, and `FiAnalytics` between **Android** and **Web (`Kotlin/JS`)** via **Kotlin Multiplatform** (removing any duplicated logic between `Android/` and `Web/`).
- Optional Service Worker + IndexedDB offline queue on `/manage` so the Web app works smoothly on flaky connections.
- Export accounting-ready bundles (ERPNext/Frappe **Expense Claim** & **Purchase Invoice** promotion directly from verified `Fi Receipt` records).

### `v0.6.0.0` — Team Workflows, Approvals & Audit Trail
- Lightweight approval flow (`Pending Review → Approved → Reimbursed`) with `Accounts Manager` / `System Manager` batch actions on iPad, Android, and Web.
- Split receipts across multiple categories / cost centers / Business vs Personal percentages.
- Per-user spending caps & reimbursement summary export (PDF + CSV).

### `v0.7.0.0` — Smart On-Device AI & Tax Compliance
- Optional downloadable tiny quantized parser (`PP-OCR` + 0.5B–1B local model) for completely offline arbitrary-layout invoice parsing.
- Country-aware tax presets (Zambia ZRA TPIN/VAT 16%, South Africa VAT 15%, US sales tax) with automatic TPIN/tax-ID extraction for Business invoices.
- Public release polish: automated GitHub Actions CI building Kotlin/JS bundle, Android APK, Swift tests, and MCP tests on every tag.
