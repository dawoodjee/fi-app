import ReceiptCore
import SwiftUI

/// Clean Post-Scan Preview shown when a capture scores well and `postScanMode == .preview`.
/// Image-prep controls stay hidden unless the user checks "Technical options".
struct PostScanPreviewSheet: View {
    @Bindable var store: ReceiptStore
    let result: QuickCaptureResult
    var onScanNext: () -> Void
    var onDone: () -> Void

    @State private var showZoom = false
    @State private var showTechnicalPrep = false
    @State private var filterMode: ImageFilterMode = .documentBW
    @State private var selectedScope: ExpenseScope = .business
    @State private var merchantDraft = ""
    @State private var totalDraft = ""
    @State private var newCategoryText = ""
    @State private var showAddCategory = false
    @State private var adjustmentSaved = false

    private var currentRecord: ReceiptRecord {
        store.receipts.first(where: { $0.id == result.record.id }) ?? result.record
    }

    private var imageData: Data? {
        store.imageData(for: currentRecord)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 20) {
                    // Zoomable preview card
                    ZStack(alignment: .bottomTrailing) {
                        if let data = imageData, let img = ImagePrepPipeline.platformImage(from: data) {
                            platformSwiftUIImage(img)
                                .resizable()
                                .scaledToFit()
                                .frame(maxWidth: .infinity, maxHeight: 340)
                                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                                .contentShape(Rectangle())
                                .onTapGesture { showZoom = true }
                                .gesture(
                                    MagnifyGesture().onChanged { val in
                                        if val.magnification > 1.08 { showZoom = true }
                                    }
                                )
                        } else {
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .fill(Color.primary.opacity(0.05))
                                .frame(height: 220)
                                .overlay {
                                    Image(systemName: "doc.text")
                                        .font(.largeTitle)
                                        .foregroundStyle(.secondary)
                                }
                        }

                        if imageData != nil {
                            Button {
                                showZoom = true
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
                        }
                    }

                    // Detected financial summary
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(alignment: .firstTextBaseline) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(currentRecord.displayTitle)
                                    .font(.headline)
                                    .lineLimit(1)
                                Text(ReceiptFormat.mediumDate(currentRecord.transactionDate))
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            if let total = currentRecord.total {
                                Text(ReceiptFormat.money(total, currency: currentRecord.currency))
                                    .font(.title3.weight(.semibold))
                                    .monospacedDigit()
                            } else {
                                Label("Processing", systemImage: "clock")
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(.orange)
                            }
                        }

                        HStack(spacing: 8) {
                            Picker("Scope", selection: $selectedScope) {
                                Label("Business", systemImage: "briefcase").tag(ExpenseScope.business)
                                Label("Personal", systemImage: "person").tag(ExpenseScope.personal)
                            }
                            .pickerStyle(.segmented)
                            .onChange(of: selectedScope) { _, newValue in
                                var updated = currentRecord
                                updated.scope = newValue
                                store.lastUsedScope = newValue
                                store.updateReceipt(updated)
                                if store.isSignedIn {
                                    Task { try? await store.syncReceipt(id: updated.id) }
                                }
                            }
                        }

                        HStack(spacing: 6) {
                            Image(systemName: result.mathVerified ? "checkmark.seal.fill" : "checkmark.circle.fill")
                                .foregroundStyle(.green)
                            Text(result.mathVerified ? "Saved · Totals checked" : "Saved automatically")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                            if currentRecord.isHandwritten {
                                Label("Handwritten", systemImage: "pencil.line")
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(.indigo)
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 2)
                                    .background(Color.indigo.opacity(0.10), in: Capsule())
                            }
                            Spacer()
                            if store.isSignedIn {
                                Label(store.activeCompanyName, systemImage: "building.2")
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                            }
                        }

                        // 1-tap category picker (remembers & trains on change)
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 6) {
                                ForEach(store.activeCategories, id: \.self) { cat in
                                    let isSelected = currentRecord.category.caseInsensitiveCompare(cat) == .orderedSame
                                    Button {
                                        var updated = currentRecord
                                        updated.category = cat
                                        store.recordUserAdjustment(original: currentRecord, updated: updated)
                                        adjustmentSaved = true
                                    } label: {
                                        Label(cat, systemImage: ReceiptCategories.iconName(for: cat))
                                            .font(.caption2.weight(.medium))
                                            .padding(.horizontal, 10)
                                            .padding(.vertical, 5)
                                            .background(isSelected ? Color.primary : Color.primary.opacity(0.06), in: Capsule())
                                            .foregroundStyle(isSelected ? Color.fiBackground : Color.primary)
                                    }
                                    .buttonStyle(.plain)
                                }
                                Button {
                                    showAddCategory = true
                                } label: {
                                    Label("Add", systemImage: "plus")
                                        .font(.caption2.weight(.medium))
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 5)
                                        .background(Color.primary.opacity(0.05), in: Capsule())
                                        .foregroundStyle(.secondary)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    .padding(14)
                    .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))

                    // Uncertainty quick-adjustment card (shown only when needed, never forces a prompt)
                    if currentRecord.needsReview || currentRecord.isHandwritten {
                        VStack(alignment: .leading, spacing: 10) {
                            HStack {
                                Label(
                                    adjustmentSaved ? "Thanks — saved to improve future scans" : "Quick check (optional)",
                                    systemImage: adjustmentSaved ? "sparkles" : "exclamationmark.triangle"
                                )
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(adjustmentSaved ? .green : .orange)
                                Spacer()
                            }

                            HStack(spacing: 8) {
                                TextField("Merchant", text: $merchantDraft)
                                    .textFieldStyle(.roundedBorder)
                                    .font(.caption)
                                TextField("Total", text: $totalDraft)
                                    .textFieldStyle(.roundedBorder)
                                    .font(.caption.monospacedDigit())
                                    .frame(maxWidth: 110)
                                    #if os(iOS)
                                    .keyboardType(.decimalPad)
                                    #endif
                            }

                            Button {
                                var updated = currentRecord
                                let m = merchantDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                                if !m.isEmpty { updated.merchant = m }
                                if let t = Double(totalDraft.trimmingCharacters(in: .whitespaces)) {
                                    updated.total = t
                                }
                                updated.scope = selectedScope
                                store.recordUserAdjustment(original: currentRecord, updated: updated)
                                adjustmentSaved = true
                            } label: {
                                Label("Save & Remember", systemImage: "checkmark")
                                    .font(.caption.weight(.semibold))
                                    .frame(maxWidth: .infinity)
                            }
                            .buttonStyle(.bordered)
                        }
                        .padding(12)
                        .background(
                            (adjustmentSaved ? Color.green : Color.orange).opacity(0.08),
                            in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                        )
                    }

                    // Sliding toggle: Preview <-> Batch
                    VStack(alignment: .leading, spacing: 6) {
                        HStack(spacing: 6) {
                            Image(systemName: "rectangle.stack")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                            Text("After scanning")
                                .font(.caption.weight(.medium))
                                .foregroundStyle(.secondary)
                            FiInfoTip(text: "Preview opens each good scan. Batch keeps the camera open.")
                            Spacer()
                            Picker("After scanning", selection: $store.postScanMode) {
                                Text("Preview").tag(PostScanBehavior.preview)
                                Text("Batch").tag(PostScanBehavior.continuous)
                            }
                            .pickerStyle(.segmented)
                            .frame(maxWidth: 190)
                        }
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(Color.primary.opacity(0.04), in: RoundedRectangle(cornerRadius: 12, style: .continuous))

                    // Technical options checkbox (unchecked by default — hides image prep!)
                    VStack(alignment: .leading, spacing: 10) {
                        Toggle(isOn: $showTechnicalPrep) {
                            Label("Technical options", systemImage: "slider.horizontal.3")
                                .font(.caption.weight(.medium))
                                .foregroundStyle(.secondary)
                        }
                        #if os(macOS)
                        .toggleStyle(.checkbox)
                        #endif

                        if showTechnicalPrep {
                            VStack(alignment: .leading, spacing: 10) {
                                Picker("Image filter", selection: $filterMode) {
                                    ForEach(ImageFilterMode.allCases) { mode in
                                        Text(mode.displayName).tag(mode)
                                    }
                                }
                                .pickerStyle(.segmented)
                                .onChange(of: filterMode) { _, newFilter in
                                    store.compressionConfig.filter = newFilter
                                }

                                if let asset = currentRecord.asset {
                                    HStack {
                                        Text("Size: \(ReceiptFormat.bytes(asset.compressedBytes)) (-\(asset.savingsPercentage)%)")
                                        Spacer()
                                        Text("\(asset.width)×\(asset.height)")
                                    }
                                    .font(.caption2.monospaced())
                                    .foregroundStyle(.secondary)
                                }
                            }
                            .padding(.top, 4)
                        }
                    }
                    .padding(12)
                    .background(Color.primary.opacity(0.03), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .padding(16)
            }
            .navigationTitle("Saved")
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done", action: onDone)
                }
            }
            .safeAreaInset(edge: .bottom) {
                HStack(spacing: 10) {
                    Button(action: onDone) {
                        Text("Done")
                            .font(.subheadline.weight(.medium))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(.bordered)

                    Button(action: onScanNext) {
                        Label("Scan Next", systemImage: "camera.viewfinder")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.primary)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .background(.ultraThinMaterial)
            }
            .onAppear {
                selectedScope = currentRecord.scope
                filterMode = currentRecord.asset?.filter ?? store.compressionConfig.filter
                merchantDraft = currentRecord.merchant
                totalDraft = currentRecord.total.map { String(format: "%.2f", $0) } ?? ""
            }
            .alert("New Category", isPresented: $showAddCategory) {
                TextField("Category name", text: $newCategoryText)
                Button("Cancel", role: .cancel) { newCategoryText = "" }
                Button("Add") {
                    let trimmed = newCategoryText.trimmingCharacters(in: .whitespacesAndNewlines)
                    if !trimmed.isEmpty {
                        store.addCustomCategory(trimmed)
                        var updated = currentRecord
                        updated.category = trimmed
                        store.recordUserAdjustment(original: currentRecord, updated: updated)
                    }
                    newCategoryText = ""
                }
            }
            #if os(iOS)
            .fullScreenCover(isPresented: $showZoom) {
                if let data = imageData, let img = ImagePrepPipeline.platformImage(from: data) {
                    ZoomableImageViewer(image: img, title: currentRecord.displayTitle)
                }
            }
            #else
            .sheet(isPresented: $showZoom) {
                if let data = imageData, let img = ImagePrepPipeline.platformImage(from: data) {
                    ZoomableImageViewer(image: img, title: currentRecord.displayTitle)
                        .frame(minWidth: 720, minHeight: 620)
                }
            }
            #endif
        }
    }
}
