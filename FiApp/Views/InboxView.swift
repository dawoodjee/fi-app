import ReceiptCore
import SwiftUI

struct InboxView: View {
    @Bindable var store: ReceiptStore
    @Binding var selectedReceiptID: UUID?
    var onScanTap: () -> Void
    var onImportTap: () -> Void
    @Binding var lowQualityBanner: String?
    var showLeadingLogo: Bool = false

    @State private var isDropTargeted = false
    @State private var showUpdateSheet = false
    @State private var showReviewQueue = false

    private var report: ReceiptReport {
        ReceiptAnalytics.buildReport(store.receipts, period: .allTime, scope: store.selectedScopeFilter)
    }

    private var thisMonthReport: ReceiptReport {
        ReceiptAnalytics.buildReport(store.receipts, period: .thisMonth, scope: nil)
    }

    var body: some View {
        ZStack(alignment: .bottomTrailing) {
            List {
                // Financial-first summary strip (no storage bytes or technical metrics)
                Section {
                    financialSummaryStrip
                        .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 6, trailing: 16))
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                }

                // Scope filter + compact Preview/Batch slide toggle
                Section {
                    HStack(spacing: 8) {
                        scopePill(title: "All", icon: "tray.full", value: nil)
                        scopePill(title: "Business", icon: "briefcase", value: .business)
                        scopePill(title: "Personal", icon: "person", value: .personal)
                        if !store.needsReviewReceipts.isEmpty {
                            Button {
                                showReviewQueue = true
                            } label: {
                                Label("Review \(store.needsReviewReceipts.count)", systemImage: "exclamationmark.circle")
                                    .font(.caption.weight(.semibold))
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(Color.orange.opacity(0.14), in: Capsule())
                                    .foregroundStyle(.orange)
                            }
                            .buttonStyle(.plain)
                            .help("Quickly verify incomplete scans")
                        }
                        Spacer()
                    }
                    .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 6, trailing: 16))
                    .listRowBackground(Color.clear)
                    .listRowSeparator(.hidden)
                }

                // Live activity / clarity / pending upload banners
                if store.isProcessingQuickCapture || store.refreshStatusMessage != nil || store.lastSyncError != nil || lowQualityBanner != nil || (store.isSignedIn && store.pendingSyncCount > 0) {
                    Section {
                        VStack(spacing: 8) {
                            if let msg = store.refreshStatusMessage ?? store.lastSyncError {
                                let isErr = store.lastSyncError != nil && store.refreshStatusMessage == nil
                                HStack(spacing: 8) {
                                    Image(systemName: isErr ? "exclamationmark.triangle" : "checkmark.circle")
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(isErr ? Color.red : Color.green)
                                    Text(msg)
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(isErr ? Color.red : Color.green)
                                    Spacer()
                                }
                                .padding(.horizontal, 12)
                                .padding(.vertical, 7)
                                .background((isErr ? Color.red : Color.green).opacity(0.1), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }
                            if store.isProcessingQuickCapture {
                                HStack(spacing: 8) {
                                    ProgressView().controlSize(.small)
                                    Text("Reading receipt…")
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(.secondary)
                                    Spacer()
                                }
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }

                            if let lowQualityBanner {
                                HStack(spacing: 8) {
                                    Image(systemName: "exclamationmark.triangle.fill")
                                        .foregroundStyle(.orange)
                                    Text(lowQualityBanner)
                                        .font(.caption)
                                        .foregroundStyle(.primary)
                                    Spacer()
                                    Button {
                                        self.lowQualityBanner = nil
                                    } label: {
                                        Image(systemName: "xmark")
                                            .font(.caption2)
                                            .foregroundStyle(.secondary)
                                    }
                                    .buttonStyle(.plain)
                                }
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(Color.orange.opacity(0.09), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }

                            if store.isSignedIn && store.pendingSyncCount > 0 {
                                HStack {
                                    Label("\(store.pendingSyncCount) waiting to upload", systemImage: "icloud.and.arrow.up")
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(.orange)
                                    Spacer()
                                    Button(store.isSyncingBatch ? "Uploading…" : "Retry") {
                                        Task { await store.syncAllPending() }
                                    }
                                    .font(.caption.weight(.semibold))
                                    .disabled(store.isSyncingBatch)
                                }
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(Color.orange.opacity(0.08), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }
                        }
                        .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 6, trailing: 16))
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                    }
                }

                // Receipts list
                Section {
                    if store.filteredReceipts.isEmpty {
                        VStack(spacing: 14) {
                            Image(systemName: "camera.viewfinder")
                                .font(.system(size: 40, weight: .light))
                                .foregroundStyle(.secondary)
                            Text("No receipts yet")
                                .font(.headline)
                            Text("Tap Scan to start.")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                            Button(action: onScanTap) {
                                Label("Scan", systemImage: "camera.viewfinder")
                                    .font(.subheadline.weight(.semibold))
                                    .padding(.horizontal, 18)
                                    .padding(.vertical, 6)
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(.primary)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 44)
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                    } else {
                        ForEach(store.filteredReceipts) { receipt in
                            NavigationLink {
                                ReceiptDetailView(store: store, receiptID: receipt.id)
                            } label: {
                                ReceiptRowView(
                                    receipt: receipt,
                                    imageData: store.imageData(for: receipt),
                                    showTechnicalDetails: store.isSystemManager && store.showTechnicalDetails
                                )
                            }
                            .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                                Button(role: .destructive) {
                                    store.deleteReceipt(id: receipt.id)
                                } label: {
                                    Label("Delete", systemImage: "trash")
                                }
                            }
                            .swipeActions(edge: .leading, allowsFullSwipe: true) {
                                Button {
                                    store.toggleScope(for: receipt.id)
                                } label: {
                                    Label(
                                        receipt.scope == .business ? "Personal" : "Business",
                                        systemImage: receipt.scope == .business ? "person" : "briefcase"
                                    )
                                }
                                .tint(.indigo)
                            }
                        }
                    }
                } header: {
                    if !store.filteredReceipts.isEmpty {
                        HStack {
                            Text("Recent")
                            Spacer()
                            if report.readyForAICount > 0 {
                                Label("\(report.readyForAICount) needs review", systemImage: "clock")
                                    .font(.caption2.weight(.medium))
                                    .foregroundStyle(.orange)
                            }
                        }
                    }
                }
            }
            .listStyle(.plain)
            .searchable(text: $store.searchQuery, prompt: "Search merchant or category")
            .refreshable {
                await store.refreshAll()
            }
            .overlay {
                if isDropTargeted {
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .strokeBorder(Color.accentColor, style: StrokeStyle(lineWidth: 2, dash: [8, 6]))
                        .background(Color.accentColor.opacity(0.06), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                        .overlay {
                            Label("Drop receipt images", systemImage: "tray.and.arrow.down")
                                .font(.headline)
                                .padding(16)
                                .background(.regularMaterial, in: Capsule())
                        }
                        .padding(12)
                }
            }
            .dropDestination(for: Data.self) { items, _ in
                Task {
                    for data in items {
                        await store.ingestQuickCapture(rawData: data)
                    }
                }
                return !items.isEmpty
            } isTargeted: { targeted in
                isDropTargeted = targeted
            }

            #if !os(macOS)
            HStack(spacing: 10) {
                Button(action: onImportTap) {
                    Image(systemName: "photo.on.rectangle")
                        .font(.system(size: 16, weight: .medium))
                        .foregroundStyle(Color.primary)
                        .frame(width: 44, height: 44)
                        .background(.regularMaterial, in: Circle())
                        .overlay(Circle().strokeBorder(Color.primary.opacity(0.1), lineWidth: 0.75))
                        .shadow(color: .black.opacity(0.08), radius: 8, y: 4)
                }
                .accessibilityLabel("Import photo")
                .help("Import receipt image")

                Button(action: onScanTap) {
                    HStack(spacing: 8) {
                        Image(systemName: "camera.viewfinder")
                            .font(.system(size: 16, weight: .semibold))
                        Text("Scan")
                            .font(.subheadline.weight(.semibold))
                    }
                    .foregroundStyle(Color.fiBackground)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 12)
                    .background(Color.primary, in: Capsule())
                    .shadow(color: .black.opacity(0.14), radius: 12, y: 6)
                }
                .accessibilityLabel("Scan receipt")
                .help("Scan a receipt or invoice")
            }
            .padding(.trailing, 20)
            .padding(.bottom, 18)
            #endif
        }
        .navigationTitle("Receipts")
        .toolbar {
            if showLeadingLogo {
                #if os(macOS)
                ToolbarItem(placement: .navigation) {
                    FiLogoBadge(size: 26)
                }
                #else
                ToolbarItem(placement: .topBarLeading) {
                    FiLogoBadge(size: 28)
                }
                #endif
            }
            ToolbarItemGroup(placement: .primaryAction) {
                if let updateVer = store.availableUpdateVersion {
                    Button {
                        showUpdateSheet = true
                    } label: {
                        Text("↑ \(updateVer)")
                            .font(SpaceMonoFont.regular(size: 11))
                            .foregroundStyle(.green)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(Color.green.opacity(0.12), in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .help("Update available")
                }
                if store.isSignedIn {
                    SyncStatusButton(store: store)
                }
                Button(action: onImportTap) {
                    Label("Import", systemImage: "photo.on.rectangle")
                }
                .help("Import image from files")
                Button(action: onScanTap) {
                    Label("Scan", systemImage: "camera.viewfinder")
                }
                .help("Scan a receipt or invoice")
            }
        }
        .sheet(isPresented: $showUpdateSheet) {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 10) {
                    FiLogoBadge(size: 32)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Update Available")
                            .font(.headline)
                        Text("\(FiAppInfo.version)  →  \(store.availableUpdateVersion ?? "")")
                            .font(SpaceMonoFont.regular(size: 11))
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                }
                Text(store.availableUpdateNotes ?? "A newer version of Fi is available.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                HStack {
                    Button("Later") { showUpdateSheet = false }
                    Spacer()
                    Link(destination: store.availableUpdateURL) {
                        Text("Get Update")
                            .fontWeight(.semibold)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.primary)
                }
            }
            .padding(22)
            .presentationDetents([.height(220)])
            #if os(macOS)
            .frame(minWidth: 340)
            #endif
        }
        .sheet(isPresented: $showReviewQueue) {
            ReviewQueueSheet(store: store, initialQueue: store.needsReviewReceipts)
        }
    }

    private var financialSummaryStrip: some View {
        let activeCur = thisMonthReport.activeCurrency
        let active = thisMonthReport.activeCurrencySummary
        return HStack(spacing: 10) {
            metricTile(
                icon: "calendar",
                label: "This month",
                value: ReceiptFormat.money(active.totalSpend, currency: activeCur),
                accent: .primary
            )
            metricTile(
                icon: "briefcase",
                label: "Business",
                value: ReceiptFormat.money(active.businessSpend, currency: activeCur),
                accent: .primary
            )
            metricTile(
                icon: "person",
                label: "Personal",
                value: ReceiptFormat.money(active.personalSpend, currency: activeCur),
                accent: .secondary
            )
        }
    }

    private func metricTile(icon: String, label: String, value: String, accent: Color) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            HStack(spacing: 4) {
                Image(systemName: icon)
                    .font(.caption2)
                Text(label)
                    .font(.caption2.weight(.medium))
            }
            .foregroundStyle(.secondary)

            Text(value)
                .font(.subheadline.weight(.semibold))
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                .foregroundStyle(accent)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(Color.primary.opacity(0.06), lineWidth: 0.75)
        )
    }

    private func scopePill(title: String, icon: String, value: ExpenseScope?) -> some View {
        let selected = store.selectedScopeFilter == value
        return Button {
            store.selectedScopeFilter = value
        } label: {
            HStack(spacing: 5) {
                Image(systemName: icon)
                    .font(.caption2)
                Text(title)
                    .font(.caption.weight(.medium))
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .background(
                selected ? Color.primary : Color.primary.opacity(0.06),
                in: Capsule()
            )
            .foregroundStyle(selected ? Color.fiBackground : Color.primary)
        }
        .buttonStyle(.plain)
    }
}

private struct ReceiptRowView: View {
    let receipt: ReceiptRecord
    let imageData: Data?
    let showTechnicalDetails: Bool

    var body: some View {
        HStack(spacing: 12) {
            ReceiptThumbnail(receipt: receipt, imageData: imageData)

            VStack(alignment: .leading, spacing: 4) {
                Text(receipt.displayTitle)
                    .font(.subheadline.weight(.medium))
                    .lineLimit(1)

                HStack(spacing: 5) {
                    Text(ReceiptFormat.shortDate(receipt.transactionDate))
                    Text("·")
                    Text(receipt.category)
                        .lineLimit(1)
                    if let owner = receipt.ownerFullName, !owner.isEmpty {
                        Text("·")
                        Text(owner.split(separator: " ").first.map(String.init) ?? owner)
                            .lineLimit(1)
                    }
                }
                .font(.caption)
                .foregroundStyle(.secondary)

                HStack(spacing: 6) {
                    StatusBadge(status: receipt.status)
                    ScopeChip(scope: receipt.scope)
                    if receipt.isHandwritten {
                        Image(systemName: "pencil.line")
                            .font(.caption2)
                            .foregroundStyle(.indigo)
                    }
                    if receipt.needsReview {
                        Text("Check")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(.orange)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(Color.orange.opacity(0.12), in: Capsule())
                    }
                    if showTechnicalDetails, let asset = receipt.asset {
                        Text(ReceiptFormat.bytes(asset.compressedBytes))
                            .font(.caption2.monospaced())
                            .foregroundStyle(.secondary)
                    }
                }
            }

            Spacer(minLength: 8)

            VStack(alignment: .trailing, spacing: 4) {
                if let total = receipt.total {
                    Text(ReceiptFormat.money(total, currency: receipt.currency))
                        .font(.subheadline.weight(.semibold))
                        .monospacedDigit()
                } else {
                    Text("—")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }

                if let tax = receipt.taxAmount, tax > 0 {
                    Text("VAT \(ReceiptFormat.money(tax, currency: receipt.currency))")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                        .monospacedDigit()
                }
            }
        }
        .padding(.vertical, 4)
    }
}

/// Reusable animated sync button: spins while syncing, shows a green checked cloud when fully synced.
struct SyncStatusButton: View {
    @Bindable var store: ReceiptStore
    @State private var spin = false

    private var isBusy: Bool { store.isRefreshing || store.isSyncingBatch }

    var body: some View {
        Button {
            Task { await store.refreshAll() }
        } label: {
            if isBusy {
                Image(systemName: "arrow.triangle.2.circlepath")
                    .rotationEffect(.degrees(spin ? 360 : 0))
                    .animation(.linear(duration: 0.9).repeatForever(autoreverses: false), value: spin)
                    .onAppear { spin = true }
                    .onDisappear { spin = false }
            } else if store.isFullySynced {
                Image(systemName: "checkmark.icloud")
                    .foregroundStyle(.green)
            } else if store.lastSyncError != nil {
                Image(systemName: "exclamationmark.icloud")
                    .foregroundStyle(.red)
            } else {
                Label("Refresh", systemImage: "arrow.triangle.2.circlepath")
            }
        }
        .disabled(isBusy)
        .help(store.isFullySynced ? "All synced · click to refresh" : "Refresh synced receipts")
    }
}
