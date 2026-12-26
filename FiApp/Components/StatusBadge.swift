import ReceiptCore
import SwiftUI

/// Minimal tinted status pill for receipts.
struct StatusBadge: View {
    let status: ReceiptStatus

    private var tint: Color {
        switch status {
        case .captured: .secondary
        case .readyForAI: .orange
        case .extracted: .blue
        case .synced: .green
        }
    }

    var body: some View {
        HStack(spacing: 5) {
            Circle()
                .fill(tint)
                .frame(width: 6, height: 6)
            Text(status.displayName)
                .font(.caption2.weight(.medium))
                .foregroundStyle(tint)
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 3.5)
        .background(tint.opacity(0.11), in: Capsule())
    }
}

/// Compact Personal / Business scope tag.
struct ScopeChip: View {
    let scope: ExpenseScope

    var body: some View {
        Text(scope.displayName)
            .font(.caption2.weight(.medium))
            .foregroundStyle(scope == .business ? Color.primary : Color.secondary)
            .padding(.horizontal, 7)
            .padding(.vertical, 3)
            .background(.quaternary.opacity(0.6), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
    }
}

/// Storage size badge showing compressed KB and savings percentage.
struct StoragePill: View {
    let asset: ReceiptAsset

    var body: some View {
        Label {
            Text("\(ReceiptFormat.bytes(asset.compressedBytes)) · -\(asset.savingsPercentage)%")
                .monospacedDigit()
        } icon: {
            Image(systemName: asset.isWithinTargetRange ? "checkmark.circle.fill" : "exclamationmark.circle")
                .foregroundStyle(asset.isWithinTargetRange ? .green : .orange)
        }
        .font(.caption2.weight(.medium))
        .foregroundStyle(.secondary)
    }
}

/// Crisp thumbnail representing a captured receipt (uses real image data if available, otherwise a minimal paper placeholder).
struct ReceiptThumbnail: View {
    let receipt: ReceiptRecord
    let imageData: Data?
    var width: CGFloat = 46
    var height: CGFloat = 60

    var body: some View {
        Group {
            if let imageData, let platformImage = ImagePrepPipeline.platformImage(from: imageData) {
                platformSwiftUIImage(platformImage)
                    .resizable()
                    .scaledToFill()
            } else {
                ZStack {
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .fill(Color.primary.opacity(0.05))
                    VStack(spacing: 4) {
                        Image(systemName: receipt.documentType == .invoice ? "doc.text" : "receipt")
                            .font(.system(size: 16, weight: .medium))
                            .foregroundStyle(.secondary)
                        RoundedRectangle(cornerRadius: 1)
                            .fill(Color.secondary.opacity(0.25))
                            .frame(width: 22, height: 2)
                        RoundedRectangle(cornerRadius: 1)
                            .fill(Color.secondary.opacity(0.18))
                            .frame(width: 16, height: 2)
                    }
                }
            }
        }
        .frame(width: width, height: height)
        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.75)
        )
    }
}

/// Cross-platform helper to render `UIImage` / `NSImage` in SwiftUI.
func platformSwiftUIImage(_ image: PlatformImage) -> Image {
    #if canImport(UIKit)
    Image(uiImage: image)
    #elseif canImport(AppKit)
    Image(nsImage: image)
    #endif
}

extension Color {
    static var fiBackground: Color {
        #if canImport(UIKit)
        Color(UIColor.systemBackground)
        #elseif canImport(AppKit)
        Color(NSColor.windowBackgroundColor)
        #else
        Color.white
        #endif
    }
}
