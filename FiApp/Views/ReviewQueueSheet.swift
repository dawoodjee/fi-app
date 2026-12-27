import ReceiptCore
import SwiftUI

struct ReviewQueueSheet: View {
    @Bindable var store: ReceiptStore
    let initialQueue: [ReceiptRecord]
    @Environment(\.dismiss) private var dismiss

    @State private var index = 0
    @State private var merchant = ""
    @State private var totalText = ""
    @State private var category = "Uncategorized"
    @State private var scope: ExpenseScope = .business

    private var current: ReceiptRecord? {
        guard index >= 0, index < initialQueue.count else { return nil }
        return initialQueue[index]
    }

    var body: some View {
        NavigationStack {
            Group {
                if let rec = current {
                    Form {
                        if let data = store.imageData(for: rec),
                           let img = ImagePrepPipeline.platformImage(from: data) {
                            Section {
                                #if canImport(UIKit)
                                Image(uiImage: img)
                                    .resizable()
                                    .scaledToFit()
                                    .frame(maxHeight: 220)
                                    .frame(maxWidth: .infinity)
                                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                #else
                                Image(nsImage: img)
                                    .resizable()
                                    .scaledToFit()
                                    .frame(maxHeight: 220)
                                    .frame(maxWidth: .infinity)
                                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                #endif
                            }
                        }

                        Section {
                            TextField("Merchant", text: $merchant)
                            TextField("Total (\(rec.currency))", text: $totalText)
                                #if os(iOS)
                                .keyboardType(.decimalPad)
                                #endif
                            Picker("Scope", selection: $scope) {
                                Text("Business").tag(ExpenseScope.business)
                                Text("Personal").tag(ExpenseScope.personal)
                            }
                            .pickerStyle(.segmented)
                            Picker("Category", selection: $category) {
                                ForEach(store.activeCategories, id: \.self) { cat in
                                    Text(cat).tag(cat)
                                }
                            }
                        }
                    }
                    .formStyle(.grouped)
                    .safeAreaInset(edge: .bottom) {
                        HStack(spacing: 12) {
                            Button("Skip") {
                                advance()
                            }
                            .buttonStyle(.bordered)
                            Spacer()
                            Button {
                                var updated = rec
                                updated.merchant = merchant.trimmingCharacters(in: .whitespacesAndNewlines)
                                if let t = Double(totalText.replacingOccurrences(of: ",", with: "").trimmingCharacters(in: .whitespaces)) {
                                    updated.total = t
                                }
                                updated.scope = scope
                                updated.category = category
                                if !updated.merchant.isEmpty, (updated.total ?? 0) > 0 {
                                    updated.status = .extracted
                                }
                                store.recordUserAdjustment(original: rec, updated: updated)
                                advance()
                            } label: {
                                Text(index + 1 < initialQueue.count ? "Save & Next" : "Save")
                                    .fontWeight(.semibold)
                                    .frame(minWidth: 110)
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(.primary)
                        }
                        .padding(16)
                        .background(.regularMaterial)
                    }
                } else {
                    VStack(spacing: 12) {
                        Image(systemName: "checkmark.circle.fill")
                            .font(.largeTitle)
                            .foregroundStyle(.green)
                        Text("All caught up")
                            .font(.headline)
                        Text("No more receipts need review.")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                        Button("Done") { dismiss() }
                            .buttonStyle(.borderedProminent)
                            .tint(.primary)
                            .padding(.top, 6)
                    }
                }
            }
            .navigationTitle(current != nil ? "Needs Review (\(index + 1)/\(initialQueue.count))" : "Needs Review")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
            .onAppear { loadCurrent() }
        }
        #if os(macOS)
        .frame(minWidth: 440, minHeight: 520)
        #endif
    }

    private func advance() {
        index += 1
        loadCurrent()
    }

    private func loadCurrent() {
        guard let rec = current else { return }
        merchant = rec.merchant
        totalText = rec.total.flatMap { $0 > 0 ? String(format: "%.2f", $0) : nil } ?? ""
        category = rec.category
        scope = rec.scope
    }
}
