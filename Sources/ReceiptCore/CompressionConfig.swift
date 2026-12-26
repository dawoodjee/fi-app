import Foundation

/// Presets and parameters for preparing captured receipts for low-storage sync and AI reading.
public struct CompressionConfig: Codable, Hashable, Sendable {
    public var format: ImageExportFormat
    public var filter: ImageFilterMode
    public var maxDimension: Int
    public var quality: Double
    public var targetMaxBytes: Int
    public var adaptiveStepDown: Bool

    public init(
        format: ImageExportFormat = .jpeg,
        filter: ImageFilterMode = .documentBW,
        maxDimension: Int = 1600,
        quality: Double = 0.75,
        targetMaxBytes: Int = 300_000,
        adaptiveStepDown: Bool = true
    ) {
        self.format = format
        self.filter = filter
        self.maxDimension = max(600, maxDimension)
        self.quality = min(0.95, max(0.35, quality))
        self.targetMaxBytes = max(50_000, targetMaxBytes)
        self.adaptiveStepDown = adaptiveStepDown
    }

    public static let balanced = CompressionConfig(
        format: .jpeg,
        filter: .documentBW,
        maxDimension: 1600,
        quality: 0.75,
        targetMaxBytes: 300_000,
        adaptiveStepDown: true
    )

    public static let ultraLight = CompressionConfig(
        format: .jpeg,
        filter: .documentBW,
        maxDimension: 1280,
        quality: 0.62,
        targetMaxBytes: 150_000,
        adaptiveStepDown: true
    )

    public static let archive = CompressionConfig(
        format: .heic,
        filter: .original,
        maxDimension: 2048,
        quality: 0.85,
        targetMaxBytes: 600_000,
        adaptiveStepDown: false
    )
}

/// Named preset selector for Settings UI.
public enum CompressionPreset: String, CaseIterable, Identifiable, Sendable {
    case balanced
    case ultraLight
    case archive

    public var id: String { rawValue }

    public var title: String {
        switch self {
        case .balanced: "Balanced (150–300 KB)"
        case .ultraLight: "Ultra-light (<150 KB)"
        case .archive: "Archive (400+ KB)"
        }
    }

    public var subtitle: String {
        switch self {
        case .balanced: "1600px · JPEG 75% · Crisp for AI OCR"
        case .ultraLight: "1280px · JPEG 62% · Minimal storage"
        case .archive: "2048px · HEIC 85% · Original color"
        }
    }

    public var config: CompressionConfig {
        switch self {
        case .balanced: .balanced
        case .ultraLight: .ultraLight
        case .archive: .archive
        }
    }
}

/// Human-readable byte and currency formatting helpers (pure Swift, locale-safe).
public enum ReceiptFormat {
    public static func bytes(_ count: Int) -> String {
        if count >= 1_000_000 {
            let mb = Double(count) / 1_000_000.0
            return String(format: "%.1f MB", mb)
        }
        let kb = max(1, Int((Double(count) / 1_000.0).rounded()))
        return "\(kb) KB"
    }

    public static func money(_ amount: Double, currency: String = "USD") -> String {
        let symbol: String
        switch currency.uppercased() {
        case "USD": symbol = "$"
        case "EUR": symbol = "€"
        case "GBP": symbol = "£"
        case "ZMW": symbol = "K"
        case "ZAR": symbol = "R"
        default: symbol = "\(currency.uppercased()) "
        }
        return "\(symbol)\(String(format: "%.2f", amount))"
    }

    public static func shortDate(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.dateFormat = "d MMM"
        return formatter.string(from: date)
    }

    public static func mediumDate(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.dateStyle = .medium
        formatter.timeStyle = .none
        return formatter.string(from: date)
    }
}

/// Computes target pixel dimensions preserving aspect ratio without upscaling.
public func scaledDimensions(width: Int, height: Int, maxDimension: Int) -> (width: Int, height: Int) {
    guard width > 0, height > 0, maxDimension > 0 else {
        return (width, height)
    }
    let longest = max(width, height)
    guard longest > maxDimension else {
        return (width, height)
    }
    let scale = Double(maxDimension) / Double(longest)
    let newWidth = max(1, Int((Double(width) * scale).rounded()))
    let newHeight = max(1, Int((Double(height) * scale).rounded()))
    return (newWidth, newHeight)
}
