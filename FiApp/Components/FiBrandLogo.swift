import CoreText
import SwiftUI

/// Registers bundled Space Mono fonts once per process and renders the centered Space Mono Regular `"Fi"` mark.
enum SpaceMonoFont {
    private static let registered: Bool = {
        for name in ["SpaceMono-Regular", "SpaceMono-Bold"] {
            if let url = Bundle.main.url(forResource: name, withExtension: "ttf")
                ?? Bundle.main.url(forResource: name, withExtension: "ttf", subdirectory: "Resources") {
                CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
            }
        }
        return true
    }()

    static func registerIfNeeded() {
        _ = registered
    }

    static func regular(size: CGFloat) -> Font {
        _ = registered
        return .custom("SpaceMono-Regular", size: size)
    }

    static func bold(size: CGFloat) -> Font {
        _ = registered
        return .custom("SpaceMono-Bold", size: size)
    }
}

/// Centered Space Mono Regular `"Fi"` brand icon badge used in headers, sidebars, and Settings.
/// Always uses the signature obsidian `#111113` background and warm paper `#FAF9F6` vector glyph
/// so it matches the app icon consistently across light and dark modes.
struct FiLogoBadge: View {
    var size: CGFloat = 32
    @Environment(\.colorScheme) private var colorScheme

    private let fill = Color(red: 0x11 / 255.0, green: 0x11 / 255.0, blue: 0x13 / 255.0)
    private let ink = Color(red: 0xFA / 255.0, green: 0xF9 / 255.0, blue: 0xF6 / 255.0)

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.24, style: .continuous)
                .fill(fill)
            Image("FiLogoGlyph")
                .renderingMode(.template)
                .resizable()
                .scaledToFit()
                .foregroundStyle(ink)
                .frame(width: size, height: size)
        }
        .frame(width: size, height: size)
        .overlay(
            RoundedRectangle(cornerRadius: size * 0.24, style: .continuous)
                .strokeBorder(
                    colorScheme == .dark ? Color.white.opacity(0.16) : Color.black.opacity(0.08),
                    lineWidth: 0.75
                )
        )
        .accessibilityHidden(true)
    }
}

/// Compact info tooltip icon that works via hover (`.help`) on macOS and tap popover on iOS/iPadOS.
struct FiInfoTip: View {
    let text: String
    @State private var isPresented = false

    var body: some View {
        Button {
            isPresented.toggle()
        } label: {
            Image(systemName: "info.circle")
                .font(.caption)
                .foregroundStyle(.tertiary)
        }
        .buttonStyle(.plain)
        .help(text)
        .accessibilityLabel(text)
        .popover(isPresented: $isPresented) {
            Text(text)
                .font(.caption)
                .foregroundStyle(.primary)
                .padding(12)
                .frame(maxWidth: 240, alignment: .leading)
                .presentationCompactAdaptation(.popover)
        }
    }
}
