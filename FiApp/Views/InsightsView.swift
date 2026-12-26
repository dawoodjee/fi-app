import ReceiptCore
import SwiftUI
import UniformTypeIdentifiers
#if canImport(UIKit)
import UIKit
#elseif canImport(AppKit)
import AppKit
#endif

/// Simple UTF-8 text wrapper for native `.fileExporter` CSV & JSON report downloads.
private struct TextExportDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.plainText, .commaSeparatedText, .json] }

    var text: String

    init(text: String) {
        self.text = text
    }

    init(configuration: ReadConfiguration) throws {
        if let data = configuration.file.regularFileContents,
           let str = String(data: data, encoding: .utf8) {
            self.text = str
        } else {
            self.text = ""
        }
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: Data(text.utf8))
    }
}

/// Live multi-currency Insights, breakdown, and CSV/JSON export view.
struct InsightsView: View {
    @Bindable var store: ReceiptStore
    var showLeadingLogo: Bool = false

    @State private var selectedPeriod: ReportPeriod = .allTime
    @State private var selectedScope: ExpenseScope? = nil
    @State private var selectedCurrency: String? = nil

    @State private var exportDocument: TextExportDocument? = nil
    @State private var exportContentType: UTType = .commaSeparatedText
    @State private var exportFilename: String = "fi-receipts.csv"
    @State private var isExportingFile = false
    @State private var statusBanner: String? = nil
    @State private var isPulling = false

    private var report: ReceiptReport {
        ReceiptAnalytics.buildReport(
            store.receipts,
            period: selectedPeriod,
            scope: selectedScope,
            currency: selectedCurrency
        )
    }

    private var activeSummary: CurrencySpendSummary {
        report.activeCurrencySummary
    }

    private var filteredReceiptsForActiveCurrency: [ReceiptRecord] {
        ReceiptAnalytics.filterForReport(
            store.receipts,
            period: selectedPeriod,
            scope: selectedScope,
            currency: report.activeCurrency
        )
    }

    private var filteredReceiptsAllCurrencies: [ReceiptRecord] {
        ReceiptAnalytics.filterForReport(
            store.receipts,
            period: selectedPeriod,
            scope: selectedScope,
            currency: nil
        )
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                if let statusBanner {
                    HStack(spacing: 8) {
                        Image(systemName: "checkmark.circle.fill")
                            .foregroundStyle(.green)
                        Text(statusBanner)
                            .font(.caption.weight(.medium))
                        Spacer()
                        Button {
                            self.statusBanner = nil
                        } label: {
                            Image(systemName: "xmark")
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(.secondary)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 9)
                    .background(Color.green.opacity(0.08), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }

                filterControlsCard
                heroSpendCard
                scopeSplitCard
                categoriesCard
                topMerchantsCard
                exportCard
            }
            .frame(maxWidth: 720)
            .frame(maxWidth: .infinity)
            .padding(16)
        }
        .navigationTitle("Insights")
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
                if store.isSignedIn {
                    Button {
                        Task {
                            isPulling = true
                            try? await store.pullFromFrappe()
                            isPulling = false
                            showBanner("Synced latest receipts from Frappe")
                        }
                    } label: {
                        if isPulling {
                            ProgressView().controlSize(.small)
                        } else {
                            Label("Refresh", systemImage: "arrow.triangle.2.circlepath")
                        }
                    }
                    .disabled(isPulling)
                }

                Menu {
                    Button {
                        triggerCSVExport(allCurrencies: false)
                    } label: {
                        Label("Export \(report.activeCurrency) CSV…", systemImage: "tablecells")
                    }

                    if report.availableCurrencies.count > 1 {
                        Button {
                            triggerCSVExport(allCurrencies: true)
                        } label: {
                            Label("Export All Currencies CSV…", systemImage: "square.stack.3d.up")
                        }
                    }

                    Button {
                        triggerJSONExport()
                    } label: {
                        Label("Export JSON Report…", systemImage: "curlybraces")
                    }

                    Divider()

                    Button {
                        copyCSVToClipboard()
                    } label: {
                        Label("Copy CSV", systemImage: "doc.on.doc")
                    }
                } label: {
                    Label("Export", systemImage: "square.and.arrow.up")
                }
            }
        }
        .fileExporter(
            isPresented: $isExportingFile,
            document: exportDocument,
            contentType: exportContentType,
            defaultFilename: exportFilename
        ) { result in
            switch result {
            case .success(let url):
                showBanner("Saved \(url.lastPathComponent)")
            case .failure(let err):
                showBanner("Export failed: \(err.localizedDescription)")
            }
        }
    }

    // MARK: - Sections

    private var filterControlsCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            // Period selector
            Picker("Period", selection: $selectedPeriod) {
                ForEach(ReportPeriod.allCases) { period in
                    Text(period.displayName).tag(period)
                }
            }
            .pickerStyle(.segmented)

            // Scope chips
            HStack(spacing: 8) {
                scopePill(label: "All", scope: nil)
                scopePill(label: "Business", scope: .business)
                scopePill(label: "Personal", scope: .personal)
                Spacer()
                Text("\(report.totalReceiptCount) items")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .monospacedDigit()
            }

            // Currency switcher pills when multiple currencies are present
            if report.availableCurrencies.count > 1 {
                Divider().opacity(0.5)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(report.currencySummaries, id: \.currency) { item in
                            let isActive = item.currency == report.activeCurrency
                            Button {
                                selectedCurrency = item.currency
                            } label: {
                                HStack(spacing: 6) {
                                    Text(item.currency)
                                        .font(.caption.weight(.semibold))
                                    Text(ReceiptFormat.money(item.totalSpend, currency: item.currency))
                                        .font(.caption)
                                        .monospacedDigit()
                                }
                                .padding(.horizontal, 12)
                                .padding(.vertical, 6)
                                .foregroundStyle(isActive ? Color.fiBackground : Color.primary)
                                .background(
                                    isActive ? Color.primary : Color.primary.opacity(0.06),
                                    in: Capsule()
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }
        .padding(14)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(Color.primary.opacity(0.06), lineWidth: 0.75)
        )
    }

    private func scopePill(label: String, scope: ExpenseScope?) -> some View {
        let isSelected = selectedScope == scope
        return Button {
            selectedScope = scope
        } label: {
            Text(label)
                .font(.caption.weight(.medium))
                .padding(.horizontal, 12)
                .padding(.vertical, 5)
                .foregroundStyle(isSelected ? Color.fiBackground : Color.primary)
                .background(
                    isSelected ? Color.primary : Color.primary.opacity(0.06),
                    in: Capsule()
                )
        }
        .buttonStyle(.plain)
    }

    private var heroSpendCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("\(selectedPeriod.displayName) Spend")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(.secondary)
                Spacer()
                Text(report.activeCurrency)
                    .font(.caption2.weight(.semibold))
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(Color.primary.opacity(0.08), in: Capsule())
            }

            Text(ReceiptFormat.money(activeSummary.totalSpend, currency: report.activeCurrency))
                .font(.system(size: 36, weight: .semibold))
                .monospacedDigit()

            HStack(spacing: 14) {
                Label(
                    "Tax: \(ReceiptFormat.money(activeSummary.taxTotal, currency: report.activeCurrency))",
                    systemImage: "percent"
                )
                Label("\(activeSummary.extractedCount) extracted", systemImage: "checkmark.circle")
                Label("\(report.readyForAICount) awaiting AI", systemImage: "clock")
            }
            .font(.caption)
            .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(18)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(Color.primary.opacity(0.06), lineWidth: 0.75)
        )
    }

    private var scopeSplitCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Business vs. Personal (\(report.activeCurrency))")
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
                .textCase(.uppercase)

            GeometryReader { geo in
                let totalWidth = geo.size.width
                let ratio = activeSummary.totalSpend > 0 ? activeSummary.businessRatio : 0.5
                let businessWidth = totalWidth * CGFloat(ratio)
                HStack(spacing: 3) {
                    RoundedRectangle(cornerRadius: 5, style: .continuous)
                        .fill(Color.primary)
                        .frame(width: max(6, businessWidth))
                    RoundedRectangle(cornerRadius: 5, style: .continuous)
                        .fill(Color.primary.opacity(0.18))
                }
            }
            .frame(height: 12)

            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Business")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text(ReceiptFormat.money(activeSummary.businessSpend, currency: report.activeCurrency))
                        .font(.subheadline.weight(.semibold))
                        .monospacedDigit()
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 2) {
                    Text("Personal")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text(ReceiptFormat.money(activeSummary.personalSpend, currency: report.activeCurrency))
                        .font(.subheadline.weight(.semibold))
                        .monospacedDigit()
                }
            }
        }
        .padding(16)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(Color.primary.opacity(0.06), lineWidth: 0.75)
        )
    }

    private var categoriesCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Top Categories")
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
                .textCase(.uppercase)

            if activeSummary.categoryTotals.isEmpty {
                Text("No extracted \(report.activeCurrency) receipts in this period.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            } else {
                let maxAmount = activeSummary.categoryTotals.first?.amount ?? 1
                ForEach(activeSummary.categoryTotals, id: \.category) { entry in
                    VStack(alignment: .leading, spacing: 5) {
                        HStack(alignment: .firstTextBaseline) {
                            Text(entry.category)
                                .font(.subheadline)
                            Text("\(entry.count) \(entry.count == 1 ? "item" : "items")")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                            Spacer()
                            Text(ReceiptFormat.money(entry.amount, currency: report.activeCurrency))
                                .font(.subheadline.weight(.medium))
                                .monospacedDigit()
                        }
                        GeometryReader { geo in
                            let width = geo.size.width * CGFloat(entry.amount / max(1, maxAmount))
                            RoundedRectangle(cornerRadius: 4, style: .continuous)
                                .fill(Color.primary.opacity(0.12))
                                .overlay(alignment: .leading) {
                                    RoundedRectangle(cornerRadius: 4, style: .continuous)
                                        .fill(Color.primary.opacity(0.82))
                                        .frame(width: max(8, width))
                                }
                        }
                        .frame(height: 6)
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(Color.primary.opacity(0.06), lineWidth: 0.75)
        )
    }

    private var topMerchantsCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Top Merchants")
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
                .textCase(.uppercase)

            if activeSummary.topMerchants.isEmpty {
                Text("No merchant totals yet.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            } else {
                ForEach(Array(activeSummary.topMerchants.enumerated()), id: \.element.merchant) { idx, entry in
                    HStack(spacing: 10) {
                        Text("\(idx + 1)")
                            .font(.caption2.weight(.semibold))
                            .monospacedDigit()
                            .foregroundStyle(.secondary)
                            .frame(width: 20, height: 20)
                            .background(Color.primary.opacity(0.06), in: Circle())
                        VStack(alignment: .leading, spacing: 1) {
                            Text(entry.merchant)
                                .font(.subheadline.weight(.medium))
                                .lineLimit(1)
                            Text("\(entry.count) \(entry.count == 1 ? "receipt" : "receipts")")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text(ReceiptFormat.money(entry.amount, currency: report.activeCurrency))
                            .font(.subheadline.weight(.semibold))
                            .monospacedDigit()
                    }
                    if idx < activeSummary.topMerchants.count - 1 {
                        Divider().opacity(0.45)
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(Color.primary.opacity(0.06), lineWidth: 0.75)
        )
    }

    private var exportCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Export Report")
                        .font(.subheadline.weight(.semibold))
                    Text("Save filtered \(selectedPeriod.displayName.lowercased()) receipts for spreadsheets, accounting, or AI analysis.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Spacer()
            }

            HStack(spacing: 10) {
                Button {
                    triggerCSVExport(allCurrencies: false)
                } label: {
                    Label("Export CSV", systemImage: "tablecells")
                        .font(.subheadline.weight(.medium))
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .tint(.primary)

                Button {
                    triggerJSONExport()
                } label: {
                    Label("Export JSON", systemImage: "curlybraces")
                        .font(.subheadline.weight(.medium))
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
            }

            Button {
                copyCSVToClipboard()
            } label: {
                Label("Copy CSV to Clipboard", systemImage: "doc.on.doc")
                    .font(.caption.weight(.medium))
            }
            .buttonStyle(.plain)
            .foregroundStyle(.secondary)
        }
        .padding(16)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(Color.primary.opacity(0.06), lineWidth: 0.75)
        )
    }

    // MARK: - Export Helpers

    private func triggerCSVExport(allCurrencies: Bool) {
        let items = allCurrencies ? filteredReceiptsAllCurrencies : filteredReceiptsForActiveCurrency
        let csv = ReceiptExporter.csv(for: items)
        let suffix = allCurrencies ? "all" : report.activeCurrency.lowercased()
        exportDocument = TextExportDocument(text: csv)
        exportContentType = .commaSeparatedText
        exportFilename = "fi-receipts-\(selectedPeriod.rawValue)-\(suffix).csv"
        isExportingFile = true
    }

    private func triggerJSONExport() {
        let json = ReceiptExporter.reportJSON(report: report, receipts: filteredReceiptsAllCurrencies)
        exportDocument = TextExportDocument(text: json)
        exportContentType = .json
        exportFilename = "fi-report-\(selectedPeriod.rawValue).json"
        isExportingFile = true
    }

    private func copyCSVToClipboard() {
        let csv = ReceiptExporter.csv(for: filteredReceiptsForActiveCurrency)
        #if canImport(UIKit)
        UIPasteboard.general.string = csv
        #elseif canImport(AppKit)
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(csv, forType: .string)
        #endif
        showBanner("Copied \(filteredReceiptsForActiveCurrency.count) rows as CSV")
    }

    private func showBanner(_ message: String) {
        statusBanner = message
    }
}

#Preview("Insights") {
    NavigationStack {
        InsightsView(store: ReceiptStore())
    }
}
