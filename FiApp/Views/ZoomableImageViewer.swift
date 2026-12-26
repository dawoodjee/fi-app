import SwiftUI

/// Full-screen pinch-to-zoom, pan, and double-tap image viewer with a floating close button.
struct ZoomableImageViewer: View {
    let image: PlatformImage
    var title: String = ""
    @Environment(\.dismiss) private var dismiss

    @State private var scale: CGFloat = 1.0
    @State private var lastScale: CGFloat = 1.0
    @State private var offset: CGSize = .zero
    @State private var lastOffset: CGSize = .zero

    var body: some View {
        ZStack(alignment: .topTrailing) {
            Color.black.ignoresSafeArea()

            platformSwiftUIImage(image)
                .resizable()
                .scaledToFit()
                .scaleEffect(scale)
                .offset(offset)
                .gesture(
                    MagnifyGesture()
                        .onChanged { value in
                            let next = lastScale * value.magnification
                            scale = min(6.0, max(1.0, next))
                        }
                        .onEnded { _ in
                            lastScale = scale
                            if scale <= 1.02 {
                                withAnimation(.spring(duration: 0.22)) {
                                    resetZoom()
                                }
                            }
                        }
                        .simultaneously(with:
                            DragGesture()
                                .onChanged { value in
                                    guard scale > 1.02 else { return }
                                    offset = CGSize(
                                        width: lastOffset.width + value.translation.width,
                                        height: lastOffset.height + value.translation.height
                                    )
                                }
                                .onEnded { _ in
                                    lastOffset = offset
                                }
                        )
                )
                .onTapGesture(count: 2) {
                    withAnimation(.spring(duration: 0.24)) {
                        if scale > 1.2 {
                            resetZoom()
                        } else {
                            scale = 2.6
                            lastScale = 2.6
                        }
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)

            // Floating top bar with title and Close button
            HStack {
                if !title.isEmpty {
                    Text(title)
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(.white.opacity(0.9))
                        .lineLimit(1)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(.ultraThinMaterial.opacity(0.4), in: Capsule())
                }
                Spacer()
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundStyle(.white)
                        .frame(width: 38, height: 38)
                        .background(Color.white.opacity(0.2), in: Circle())
                }
                .buttonStyle(.plain)
                .keyboardShortcut(.escape, modifiers: [])
                .accessibilityLabel("Close viewer")
            }
            .padding(18)

            // Bottom zoom controls (especially handy on macOS / trackpad)
            VStack {
                Spacer()
                HStack(spacing: 14) {
                    Button {
                        withAnimation(.spring(duration: 0.2)) {
                            scale = max(1.0, scale - 0.5)
                            lastScale = scale
                            if scale == 1.0 { offset = .zero; lastOffset = .zero }
                        }
                    } label: {
                        Image(systemName: "minus.magnifyingglass")
                    }
                    .disabled(scale <= 1.01)

                    Text("\(Int((scale * 100).rounded()))%")
                        .font(.caption.monospacedDigit())
                        .frame(width: 48)

                    Button {
                        withAnimation(.spring(duration: 0.2)) {
                            scale = min(6.0, scale + 0.5)
                            lastScale = scale
                        }
                    } label: {
                        Image(systemName: "plus.magnifyingglass")
                    }

                    if scale > 1.05 {
                        Button("Reset") {
                            withAnimation(.spring(duration: 0.2)) {
                                resetZoom()
                            }
                        }
                        .font(.caption.weight(.semibold))
                    }
                }
                .foregroundStyle(.white)
                .buttonStyle(.plain)
                .padding(.horizontal, 16)
                .padding(.vertical, 9)
                .background(Color.black.opacity(0.55), in: Capsule())
                .overlay(Capsule().strokeBorder(Color.white.opacity(0.18), lineWidth: 0.75))
                .padding(.bottom, 22)
            }
        }
    }

    private func resetZoom() {
        scale = 1.0
        lastScale = 1.0
        offset = .zero
        lastOffset = .zero
    }
}
