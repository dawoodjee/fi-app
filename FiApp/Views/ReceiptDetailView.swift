import ReceiptCore
import SwiftUI

#if canImport(UIKit)
import UIKit
#elseif canImport(AppKit)
import AppKit
#endif

struct ReceiptDetailView: View {
    @Bindable var store: ReceiptStore
    let receiptID: UUID

    @State private var showJSONSheet = false
    @State private var showEditSheet = false
    @State private var editingLineItem: LineItem?
    @State private var showAddLineItem = false
    @State private var showOCRText = false
    @State private var showZoomViewer = false
    @State private var isSyncing = false
    @State private var isLoadingRemoteImage = false

    private var receipt: ReceiptRecord? {
        store.receipts.first(where: { $0.id == receiptID })
    }

    private var canSeeTechnical: Bool {
        store.isSystemManager && store.showTechnicalDetails
    }

    var body: some View {
        Group {
            if let receipt {
                ScrollView {
                    VStack(spacing: 20) {
                        headerCard(receipt)
                        imagePreviewCard(receipt)
                        fieldsCard(receipt)
                        splitsCard(receipt)
                        lineItemsCard(receipt)
                        if canSeeTechnical {
                            if let ocrText = receipt.ocrText, !ocrText.isEmpty {
                                ocrTranscriptCard(ocrText)
                            }
                            technicalAssetCard(receipt)
                        }
                        actionButtonsCard(receipt)
                    }
                    .frame(maxWidth: 700)
                    .frame(maxWidth: .infinity)
                    .padding(20)
                }
                .navigationTitle(receipt.displayTitle)
                #if os(iOS)
                .navigationBarTitleDisplayMode(.inline)
                #endif
                .toolbar {
                    ToolbarItemGroup(placement: .primaryAction) {
                        Button {
                            showEditSheet = true
                        } label: {
                            Label("Edit", systemImage: "pencil")
                        }
                        .help("Edit merchant, total, category, and notes")
                        if canSeeTechnical {
                            Button {
                                showJSONSheet = true
                            } label: {
                                Label("JSON", systemImage: "curlybraces")
                            }
                            .help("View raw receipt JSON")
                        }
                    }
                }
                .sheet(isPresented: $showJSONSheet) {
                    MCPJSONSheet(receipt: receipt)
                        #if os(macOS)
                        .frame(minWidth: 520, minHeight: 520)
                        #endif
                }
                .sheet(isPresented: $showEditSheet) {
                    EditReceiptSheet(receipt: receipt, categories: store.activeCategories) { updated in
                        store.recordUserAdjustment(original: receipt, updated: updated)
                    }
                    #if os(macOS)
                    .frame(minWidth: 460, minHeight: 500)
                    #endif
                }
                .sheet(item: $editingLineItem) { item in
                    EditLineItemSheet(
                        item: item,
                        currency: receipt.currency,
                        isNew: false,
                        onSave: { updatedItem in
                            var updated = receipt
                            if let idx = updated.lineItems.firstIndex(where: { $0.id == updatedItem.id }) {
                                updated.lineItems[idx] = updatedItem
                            }
                            store.recordUserAdjustment(original: receipt, updated: updated)
                        },
                        onDelete: {
                            var updated = receipt
                            updated.lineItems.removeAll { $0.id == item.id }
                            store.recordUserAdjustment(original: receipt, updated: updated)
                        }
                    )
                    #if os(macOS)
                    .frame(minWidth: 400, minHeight: 340)
                    #endif
                }
                .sheet(isPresented: $showAddLineItem) {
                    EditLineItemSheet(
                        item: LineItem(description: "", quantity: 1, unitPrice: 0, amount: 0),
                        currency: receipt.currency,
                        isNew: true,
                        onSave: { newItem in
                            var updated = receipt
                            updated.lineItems.append(newItem)
                            store.recordUserAdjustment(original: receipt, updated: updated)
                        },
                        onDelete: nil
                    )
                    #if os(macOS)
                    .frame(minWidth: 400, minHeight: 340)
                    #endif
                }
                #if os(iOS)
                .fullScreenCover(isPresented: $showZoomViewer) {
                    if let data = store.imageData(for: receipt),
                       let img = ImagePrepPipeline.platformImage(from: data) {
                        ZoomableImageViewer(image: img, title: receipt.displayTitle)
                    }
                }
                #else
                .sheet(isPresented: $showZoomViewer) {
                    if let data = store.imageData(for: receipt),
                       let img = ImagePrepPipeline.platformImage(from: data) {
                        ZoomableImageViewer(image: img, title: receipt.displayTitle)
                            .frame(minWidth: 760, minHeight: 640)
                    }
                }
                #endif
                .task(id: receipt.id) {
                    if store.imageData(for: receipt) == nil && receipt.frappeSync.isSynced {
                        isLoadingRemoteImage = true
                        await store.fetchRemoteImageIfNeeded(for: receipt.id)
                        isLoadingRemoteImage = false
                    }
                }
            } else {
                ContentUnavailableView("Receipt Removed", systemImage: "doc.questionmark")
            }
        }
    }

    private func headerCard(_ receipt: ReceiptRecord) -> some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 6) {
                    StatusBadge(status: receipt.status)
                    ScopeChip(scope: receipt.scope)
                    if receipt.isHandwritten {
                        Label("Handwritten", systemImage: "pencil.line")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(.indigo)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(Color.indigo.opacity(0.10), in: Capsule())
                    }
                    if let ldt = receipt.frappeSync.linkedDoctype, let lname = receipt.frappeSync.linkedName, !lname.isEmpty {
                        Label("\(ldt) · \(lname)", systemImage: "checkmark.seal.fill")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(.green)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(Color.green.opacity(0.10), in: Capsule())
                    }
                    if receipt.approvalStatus != .pendingReview || store.frappeSession?.isAdmin == true {
                        Text(receipt.approvalStatus.displayName)
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(receipt.approvalStatus == .reimbursed ? .green : (receipt.approvalStatus == .approved ? .blue : (receipt.approvalStatus == .rejected ? .red : .secondary)))
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(Color.primary.opacity(0.06), in: Capsule())
                    }
                    if receipt.needsReview {
                        Button {
                            showEditSheet = true
                        } label: {
                            Label("Review", systemImage: "exclamationmark.triangle.fill")
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(.orange)
                                .padding(.horizontal, 7)
                                .padding(.vertical, 2)
                                .background(Color.orange.opacity(0.12), in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
                Text(ReceiptFormat.mediumDate(receipt.transactionDate))
                    .font(.caption)
                    .foregroundStyle(.secondary)
                InlineEditableValue(
                    value: receipt.merchant,
                    placeholder: "Merchant name",
                    bold: true,
                    alignment: .leading
                ) { next in
                    var updated = receipt
                    updated.merchant = next.trimmingCharacters(in: .whitespacesAndNewlines)
                    store.recordUserAdjustment(original: receipt, updated: updated)
                }
            }

            Spacer()

            VStack(alignment: .trailing, spacing: 2) {
                if let total = receipt.total {
                    Text(ReceiptFormat.money(total, currency: receipt.currency))
                        .font(.title2.weight(.semibold))
                        .monospacedDigit()
                } else {
                    Label("Processing", systemImage: "clock")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(.orange)
                }
                if let owner = receipt.ownerFullName, !owner.isEmpty {
                    Label(owner, systemImage: "person")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
            }
        }
        .padding(16)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private func imagePreviewCard(_ receipt: ReceiptRecord) -> some View {
        ZStack(alignment: .bottomTrailing) {
            if let data = store.imageData(for: receipt),
               let img = ImagePrepPipeline.platformImage(from: data) {
                platformSwiftUIImage(img)
                    .resizable()
                    .scaledToFit()
                    .frame(maxWidth: .infinity, maxHeight: 340)
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .contentShape(Rectangle())
                    .onTapGesture { showZoomViewer = true }
                    .gesture(
                        MagnifyGesture().onChanged { val in
                            if val.magnification > 1.08 { showZoomViewer = true }
                        }
                    )

                Button {
                    showZoomViewer = true
                } label: {
                    Label("Zoom", systemImage: "arrow.up.left.and.arrow.down.right")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(Color.black.opacity(0.6), in: Capsule())
                }
                .buttonStyle(.plain)
                .padding(12)
            } else if isLoadingRemoteImage {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(Color.primary.opacity(0.04))
                    .frame(height: 180)
                    .overlay {
                        ProgressView("Loading image…")
                            .font(.caption)
                    }
            } else {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(Color.primary.opacity(0.04))
                    .frame(height: 140)
                    .overlay {
                        Label("Image not available offline", systemImage: "photo")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
            }
        }
    }

    private func fieldsCard(_ receipt: ReceiptRecord) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            // 1-tap category picker (saves correction as training data)
            VStack(alignment: .leading, spacing: 6) {
                Label("Category", systemImage: "tag")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(store.activeCategories, id: \.self) { cat in
                            let selected = receipt.category.caseInsensitiveCompare(cat) == .orderedSame
                            Button {
                                var updated = receipt
                                updated.category = cat
                                store.recordUserAdjustment(original: receipt, updated: updated)
                            } label: {
                                Label(cat, systemImage: ReceiptCategories.iconName(for: cat))
                                    .font(.caption2.weight(.medium))
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 5)
                                    .background(selected ? Color.primary : Color.primary.opacity(0.06), in: Capsule())
                                    .foregroundStyle(selected ? Color.fiBackground : Color.primary)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            fieldRow(icon: "doc.text", label: "Type", value: receipt.documentType.displayName)
            HStack {
                Label("Payment", systemImage: "creditcard")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                Spacer()
                InlineEditableValue(value: receipt.paymentMethod, placeholder: "Add payment", alignment: .trailing) { next in
                    var updated = receipt
                    updated.paymentMethod = next.trimmingCharacters(in: .whitespacesAndNewlines)
                    store.recordUserAdjustment(original: receipt, updated: updated)
                }
            }
            if let sub = receipt.subtotal {
                fieldRow(icon: "sum", label: "Subtotal", value: ReceiptFormat.money(sub, currency: receipt.currency), mono: true)
            }
            HStack {
                Label("Tax / VAT", systemImage: "percent")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                Spacer()
                InlineEditableValue(
                    value: receipt.taxAmount.map { String(format: "%.2f", $0) } ?? "",
                    placeholder: "0.00",
                    mono: true,
                    alignment: .trailing
                ) { next in
                    var updated = receipt
                    updated.taxAmount = Double(next.replacingOccurrences(of: ",", with: "").trimmingCharacters(in: .whitespaces))
                    store.recordUserAdjustment(original: receipt, updated: updated)
                }
            }
            HStack {
                Label("Tax ID / TPIN", systemImage: "number")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                Spacer()
                InlineEditableValue(
                    value: receipt.taxId ?? "",
                    placeholder: "Add TPIN",
                    mono: true,
                    alignment: .trailing
                ) { next in
                    var updated = receipt
                    let trimmed = next.trimmingCharacters(in: .whitespacesAndNewlines)
                    updated.taxId = trimmed.isEmpty ? nil : trimmed.uppercased()
                    store.recordUserAdjustment(original: receipt, updated: updated)
                }
            }
            HStack {
                Label("Total", systemImage: "banknote")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                Spacer()
                InlineEditableValue(
                    value: receipt.total.map { String(format: "%.2f", $0) } ?? "",
                    placeholder: "0.00",
                    mono: true,
                    bold: true,
                    alignment: .trailing
                ) { next in
                    var updated = receipt
                    updated.total = Double(next.replacingOccurrences(of: ",", with: "").trimmingCharacters(in: .whitespaces))
                    store.recordUserAdjustment(original: receipt, updated: updated)
                }
            }
            Divider().opacity(0.5)
            InlineEditableValue(value: receipt.notes, placeholder: "Add note") { next in
                var updated = receipt
                updated.notes = next.trimmingCharacters(in: .whitespacesAndNewlines)
                store.recordUserAdjustment(original: receipt, updated: updated)
            }
            if store.frappeSession?.isAdmin == true {
                Divider().opacity(0.5)
                HStack(spacing: 8) {
                    if receipt.approvalStatus != .approved && receipt.approvalStatus != .reimbursed {
                        Button("Approve") {
                            Task { await store.setApprovalStatus(for: [receipt.id], status: .approved) }
                        }
                        .buttonStyle(.borderedProminent)
                        .controlSize(.small)
                    }
                    if receipt.approvalStatus != .reimbursed {
                        Button("Mark Reimbursed") {
                            Task { await store.setApprovalStatus(for: [receipt.id], status: .reimbursed) }
                        }
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                    }
                    Spacer()
                }
            }
        }
        .padding(16)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private func splitsCard(_ receipt: ReceiptRecord) -> some View {
        let totalVal = receipt.total ?? 0
        let splitSum = receipt.splits.reduce(0) { $0 + $1.amount }
        let remaining = totalVal - splitSum
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                HStack(spacing: 6) {
                    Text("SPLITS")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(.secondary)
                    FiInfoTip(text: "Split across categories or Business/Personal.")
                }
                Spacer()
                if !receipt.splits.isEmpty {
                    Text("Rem: \(ReceiptFormat.money(remaining, currency: receipt.currency))")
                        .font(SpaceMonoFont.regular(size: 11))
                        .foregroundStyle(abs(remaining) < 0.05 ? Color.green : Color.orange)
                }
            }
            ForEach(Array(receipt.splits.enumerated()), id: \.offset) { idx, split in
                HStack(spacing: 8) {
                    Text(split.category)
                        .font(.subheadline)
                    Spacer()
                    Button(split.scope.displayName) {
                        var updated = receipt
                        updated.splits[idx].scope = split.scope == .business ? .personal : .business
                        store.recordUserAdjustment(original: receipt, updated: updated)
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.mini)
                    Text(ReceiptFormat.money(split.amount, currency: receipt.currency))
                        .font(SpaceMonoFont.regular(size: 12))
                    Button {
                        var updated = receipt
                        updated.splits.remove(at: idx)
                        store.recordUserAdjustment(original: receipt, updated: updated)
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                }
            }
            Button {
                var updated = receipt
                let amt = (receipt.splits.isEmpty && totalVal > 0) ? totalVal / 2.0 : max(0, remaining)
                updated.splits.append(ReceiptSplit(
                    category: receipt.category.isEmpty ? "Uncategorized" : receipt.category,
                    scope: receipt.splits.isEmpty ? .personal : receipt.scope,
                    percentage: totalVal > 0 ? ((amt / totalVal) * 1000).rounded() / 10 : 0,
                    amount: (amt * 100).rounded() / 100
                ))
                store.recordUserAdjustment(original: receipt, updated: updated)
            } label: {
                Label("Add Split", systemImage: "plus")
                    .font(.caption.weight(.semibold))
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
            .help("Add a split row for this receipt")
        }
        .padding(16)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private func fieldRow(icon: String, label: String, value: String, mono: Bool = false, bold: Bool = false) -> some View {
        HStack {
            Label(label, systemImage: icon)
                .font(.subheadline)
                .foregroundStyle(.secondary)
            Spacer()
            Text(value)
                .font(mono ? .subheadline.monospacedDigit() : .subheadline)
                .fontWeight(bold ? .semibold : .regular)
        }
    }

    private func lineItemsCard(_ receipt: ReceiptRecord) -> some View {
        let catalog = ReceiptAnalytics.buildPriceCatalog(from: store.receipts, currency: receipt.currency)
        return VStack(alignment: .leading, spacing: 14) {
            HStack {
                Label("Items", systemImage: "list.bullet")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)
                    .textCase(.uppercase)
                FiInfoTip(text: "Tap any item to edit or delete. Items power unit-price comparisons.")
                Spacer()
                Button {
                    showAddLineItem = true
                } label: {
                    Label("Add", systemImage: "plus")
                        .font(.caption.weight(.semibold))
                }
                .buttonStyle(.plain)
                .help("Add a line item")
            }

            if receipt.lineItems.isEmpty {
                Text("No items yet.")
                    .font(.caption)
                    .foregroundStyle(.tertiary)
                    .padding(.vertical, 4)
            } else {
                ForEach(Array(receipt.lineItems.enumerated()), id: \.element.id) { idx, item in
                    let norm = ReceiptAnalytics.normalizeItemName(item.description)
                    let match = catalog.first(where: { $0.normalizedName == norm && $0.observations.count >= 2 })
                    Button {
                        editingLineItem = item
                    } label: {
                        HStack(alignment: .center, spacing: 10) {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(item.description)
                                    .font(.subheadline)
                                    .foregroundStyle(.primary)
                                    .overlay(alignment: .bottom) {
                                        Rectangle()
                                            .stroke(style: StrokeStyle(lineWidth: 0.75, dash: [1.5, 3]))
                                            .foregroundStyle(Color.primary.opacity(0.18))
                                            .frame(height: 0.75)
                                    }
                                HStack(spacing: 6) {
                                    Text("\(formatQty(item.quantity)) × \(ReceiptFormat.money(item.unitPrice, currency: receipt.currency))")
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                        .monospacedDigit()
                                    if let match {
                                        let unit = item.unitPrice > 0 ? item.unitPrice : item.amount
                                        if unit <= match.lowestUnitPrice + 0.01 {
                                            Text("Best price")
                                                .font(.caption2.weight(.semibold))
                                                .foregroundStyle(.green)
                                        } else {
                                            let pct = Int((((unit - match.lowestUnitPrice) / max(0.01, match.lowestUnitPrice)) * 100).rounded())
                                            Text("+\(pct)% vs \(match.lowestMerchant)")
                                                .font(.caption2.weight(.medium))
                                                .foregroundStyle(.orange)
                                        }
                                    }
                                }
                            }
                            Spacer()
                            Text(ReceiptFormat.money(item.amount, currency: receipt.currency))
                                .font(.subheadline.weight(.medium))
                                .foregroundStyle(.primary)
                                .monospacedDigit()
                        }
                        .padding(.vertical, 6)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .help("Click to edit item")

                    if idx < receipt.lineItems.count - 1 {
                        Divider().opacity(0.45)
                    }
                }
            }
        }
        .padding(18)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private func ocrTranscriptCard(_ text: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Button {
                showOCRText.toggle()
            } label: {
                HStack {
                    Label("Raw OCR Text", systemImage: "text.viewfinder")
                        .font(.caption.weight(.semibold))
                    Spacer()
                    Image(systemName: showOCRText ? "chevron.up" : "chevron.down")
                        .font(.caption2)
                }
                .foregroundStyle(.secondary)
            }
            .buttonStyle(.plain)

            if showOCRText {
                Text(text)
                    .font(.caption.monospaced())
                    .textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(10)
                    .background(Color.primary.opacity(0.04), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
        }
        .padding(14)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private func technicalAssetCard(_ receipt: ReceiptRecord) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Technical Details")
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
                .textCase(.uppercase)
            if let asset = receipt.asset {
                fieldRow(icon: "internaldrive", label: "Compressed", value: "\(ReceiptFormat.bytes(asset.compressedBytes)) (-\(asset.savingsPercentage)%)", mono: true)
                fieldRow(icon: "aspectratio", label: "Resolution", value: "\(asset.width)×\(asset.height)", mono: true)
                fieldRow(icon: "number", label: "SHA-256", value: asset.sha256, mono: true)
            }
            if let remote = receipt.frappeSync.remoteName {
                fieldRow(icon: "link", label: "Record", value: remote, mono: true)
            }
        }
        .padding(14)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private func actionButtonsCard(_ receipt: ReceiptRecord) -> some View {
        HStack(spacing: 10) {
            Button {
                showEditSheet = true
            } label: {
                Label("Edit", systemImage: "pencil")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)

            if store.isSignedIn && !receipt.frappeSync.isSynced {
                Button {
                    isSyncing = true
                    Task {
                        try? await store.syncReceipt(id: receipt.id)
                        isSyncing = false
                    }
                } label: {
                    Label(isSyncing ? "Uploading…" : "Upload", systemImage: "icloud.and.arrow.up")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .tint(.primary)
                .disabled(isSyncing)
            }
        }
    }

    private func formatQty(_ qty: Double) -> String {
        qty.truncatingRemainder(dividingBy: 1) == 0 ? "\(Int(qty))" : String(format: "%.2f", qty)
    }
}

private struct EditReceiptSheet: View {
    let receipt: ReceiptRecord
    let categories: [String]
    var onSave: (ReceiptRecord) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var merchant: String = ""
    @State private var category: String = "Uncategorized"
    @State private var scope: ExpenseScope = .business
    @State private var currency: String = "ZMW"
    @State private var totalString: String = ""
    @State private var taxString: String = ""
    @State private var notes: String = ""

    var body: some View {
        NavigationStack {
            Form {
                TextField("Merchant", text: $merchant)
                Picker("Category", selection: $category) {
                    ForEach(categories, id: \.self) { Text($0).tag($0) }
                }
                Picker("Scope", selection: $scope) {
                    ForEach(ExpenseScope.allCases) { Text($0.displayName).tag($0) }
                }
                .pickerStyle(.segmented)
                TextField("Currency (e.g. ZMW, USD)", text: $currency)
                TextField("Total", text: $totalString)
                    #if os(iOS)
                    .keyboardType(.decimalPad)
                    #endif
                TextField("Tax / VAT", text: $taxString)
                    #if os(iOS)
                    .keyboardType(.decimalPad)
                    #endif
                TextField("Notes", text: $notes, axis: .vertical)
            }
            .formStyle(.grouped)
            .navigationTitle("Edit")
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        var copy = receipt
                        copy.merchant = merchant.trimmingCharacters(in: .whitespacesAndNewlines)
                        copy.category = category
                        copy.scope = scope
                        let cur = currency.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
                        if !cur.isEmpty { copy.currency = cur }
                        copy.total = Double(totalString.trimmingCharacters(in: .whitespaces))
                        copy.taxAmount = Double(taxString.trimmingCharacters(in: .whitespaces))
                        copy.notes = notes.trimmingCharacters(in: .whitespacesAndNewlines)
                        if copy.total != nil && copy.status == .readyForAI {
                            copy.status = .extracted
                        }
                        onSave(copy)
                        dismiss()
                    }
                    .fontWeight(.semibold)
                }
            }
            .onAppear {
                merchant = receipt.merchant
                category = receipt.category
                scope = receipt.scope
                currency = receipt.currency
                totalString = receipt.total.map { String(format: "%.2f", $0) } ?? ""
                taxString = receipt.taxAmount.map { String(format: "%.2f", $0) } ?? ""
                notes = receipt.notes
            }
        }
    }
}

private struct MCPJSONSheet: View {
    let receipt: ReceiptRecord
    @Environment(\.dismiss) private var dismiss
    @State private var copied = false

    var body: some View {
        NavigationStack {
            ScrollView {
                Text(receipt.mcpJSONString())
                    .font(.caption.monospaced())
                    .textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding()
            }
            .navigationTitle("Receipt JSON")
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(copied ? "Copied" : "Copy") {
                        #if canImport(UIKit)
                        UIPasteboard.general.string = receipt.mcpJSONString()
                        #elseif canImport(AppKit)
                        NSPasteboard.general.clearContents()
                        NSPasteboard.general.setString(receipt.mcpJSONString(), forType: .string)
                        #endif
                        copied = true
                    }
                }
            }
        }
    }
}

private struct EditLineItemSheet: View {
    let item: LineItem
    let currency: String
    let isNew: Bool
    var onSave: (LineItem) -> Void
    var onDelete: (() -> Void)?
    @Environment(\.dismiss) private var dismiss

    @State private var descriptionText = ""
    @State private var qtyText = "1"
    @State private var unitPriceText = ""

    private var computedQty: Double {
        max(0.01, Double(qtyText.trimmingCharacters(in: .whitespaces)) ?? 1)
    }

    private var computedUnit: Double {
        max(0, Double(unitPriceText.trimmingCharacters(in: .whitespaces)) ?? 0)
    }

    private var computedAmount: Double {
        computedQty * computedUnit
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Description", text: $descriptionText)
                    TextField("Quantity", text: $qtyText)
                        #if os(iOS)
                        .keyboardType(.decimalPad)
                        #endif
                    TextField("Unit Price (\(currency))", text: $unitPriceText)
                        #if os(iOS)
                        .keyboardType(.decimalPad)
                        #endif
                    LabeledContent("Total") {
                        Text(ReceiptFormat.money(computedAmount, currency: currency))
                            .font(.subheadline.weight(.semibold))
                            .monospacedDigit()
                    }
                }

                if !isNew, let onDelete {
                    Section {
                        Button("Delete Item", role: .destructive) {
                            onDelete()
                            dismiss()
                        }
                    }
                }
            }
            .formStyle(.grouped)
            .navigationTitle(isNew ? "Add Item" : "Edit Item")
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        let cleanDesc = descriptionText.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !cleanDesc.isEmpty else { return }
                        var updated = item
                        updated.description = cleanDesc
                        updated.quantity = computedQty
                        updated.unitPrice = computedUnit
                        updated.amount = (computedAmount * 100).rounded() / 100
                        onSave(updated)
                        dismiss()
                    }
                    .fontWeight(.semibold)
                    .disabled(descriptionText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .onAppear {
                descriptionText = item.description
                qtyText = item.quantity.truncatingRemainder(dividingBy: 1) == 0 ? "\(Int(item.quantity))" : String(format: "%.2f", item.quantity)
                unitPriceText = item.unitPrice > 0 ? String(format: "%.2f", item.unitPrice) : ""
            }
        }
    }
}

/// Seamless inline editable text: faint dotted underline at rest, smooth solid underline when focused, zero box chrome.
private struct InlineEditableValue: View {
    let value: String
    let placeholder: String
    var mono: Bool = false
    var bold: Bool = false
    var alignment: TextAlignment = .leading
    let onCommit: (String) -> Void

    @State private var draft = ""
    @FocusState private var isFocused: Bool

    var body: some View {
        TextField(placeholder, text: $draft)
            .font(mono ? .subheadline.monospacedDigit() : .subheadline)
            .fontWeight(bold ? .semibold : .regular)
            .multilineTextAlignment(alignment)
            .textFieldStyle(.plain)
            .focused($isFocused)
            .padding(.bottom, 2)
            .fixedSize(horizontal: false, vertical: true)
            .overlay(alignment: .bottom) {
                Rectangle()
                    .stroke(
                        style: StrokeStyle(
                            lineWidth: isFocused ? 1.0 : 0.9,
                            dash: isFocused ? [] : [1.5, 3]
                        )
                    )
                    .foregroundStyle(Color.primary.opacity(isFocused ? 0.50 : 0.20))
                    .frame(height: 1)
                    .animation(.easeInOut(duration: 0.16), value: isFocused)
            }
            .onAppear { draft = value }
            .onChange(of: value) { _, newValue in
                if !isFocused { draft = newValue }
            }
            .onSubmit(commit)
            .onChange(of: isFocused) { wasFocused, nowFocused in
                if wasFocused && !nowFocused { commit() }
            }
    }

    private func commit() {
        if draft != value {
            onCommit(draft)
        }
    }
}
