import SwiftUI

/// Review, reorder, remove, or stitch multi-page scans into one continuous document before saving.
struct MultiPageReviewSheet: View {
    @State var pages: [Data]
    let onAddPage: () -> Void
    let onStitch: ([Data]) -> Void
    let onSaveSeparately: ([Data]) -> Void
    let onCancel: () -> Void

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                ScrollView {
                    LazyVStack(spacing: 12) {
                        ForEach(Array(pages.enumerated()), id: \.offset) { idx, data in
                            HStack(spacing: 12) {
                                Text("\(idx + 1)")
                                    .font(.caption.weight(.bold))
                                    .monospacedDigit()
                                    .frame(width: 24, height: 24)
                                    .background(Color.primary.opacity(0.08), in: Circle())

                                if let img = ImagePrepPipeline.platformImage(from: data) {
                                    #if canImport(UIKit)
                                    Image(uiImage: img)
                                        .resizable()
                                        .scaledToFill()
                                        .frame(width: 56, height: 74)
                                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                    #elseif canImport(AppKit)
                                    Image(nsImage: img)
                                        .resizable()
                                        .scaledToFill()
                                        .frame(width: 56, height: 74)
                                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                    #endif
                                }

                                VStack(alignment: .leading, spacing: 2) {
                                    Text("Page \(idx + 1)")
                                        .font(.subheadline.weight(.semibold))
                                    Text(ByteCountFormatter.string(fromByteCount: Int64(data.count), countStyle: .file))
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }

                                Spacer()

                                HStack(spacing: 4) {
                                    Button {
                                        guard idx > 0 else { return }
                                        pages.swapAt(idx, idx - 1)
                                    } label: {
                                        Image(systemName: "chevron.up")
                                            .frame(width: 28, height: 28)
                                    }
                                    .buttonStyle(.borderless)
                                    .disabled(idx == 0)
                                    .help("Move page up")

                                    Button {
                                        guard idx < pages.count - 1 else { return }
                                        pages.swapAt(idx, idx + 1)
                                    } label: {
                                        Image(systemName: "chevron.down")
                                            .frame(width: 28, height: 28)
                                    }
                                    .buttonStyle(.borderless)
                                    .disabled(idx == pages.count - 1)
                                    .help("Move page down")

                                    Button(role: .destructive) {
                                        pages.remove(at: idx)
                                    } label: {
                                        Image(systemName: "trash")
                                            .frame(width: 28, height: 28)
                                    }
                                    .buttonStyle(.borderless)
                                    .disabled(pages.count <= 1)
                                    .help("Remove page")
                                }
                            }
                            .padding(12)
                            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .strokeBorder(Color.primary.opacity(0.06), lineWidth: 0.75)
                            )
                        }

                        Button(action: onAddPage) {
                            Label("Add Page", systemImage: "plus.rectangle.on.rectangle")
                                .font(.subheadline.weight(.medium))
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                        }
                        .buttonStyle(.bordered)
                    }
                    .padding(20)
                }

                Divider()

                VStack(spacing: 10) {
                    Button {
                        onStitch(pages)
                    } label: {
                        Label("Stitch as 1 Document", systemImage: "rectangle.stack.badge.plus")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.large)

                    Button {
                        onSaveSeparately(pages)
                    } label: {
                        Text("Save Separately (\(pages.count))")
                            .font(.subheadline.weight(.medium))
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.regular)
                }
                .padding(16)
            }
            .navigationTitle("\(pages.count) Pages")
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel", action: onCancel)
                }
            }
        }
        #if os(macOS)
        .frame(minWidth: 420, minHeight: 460)
        #endif
    }
}
