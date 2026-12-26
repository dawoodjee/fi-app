import Foundation

/// Distinguishes receipts from formal invoices.
public enum DocumentType: String, Codable, CaseIterable, Identifiable, Sendable {
    case receipt
    case invoice

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .receipt: "Receipt"
        case .invoice: "Invoice"
        }
    }
}

/// Personal vs. business classification for later reporting & Frappe routing.
public enum ExpenseScope: String, Codable, CaseIterable, Identifiable, Sendable {
    case personal
    case business

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .personal: "Personal"
        case .business: "Business"
        }
    }
}

/// Processing lifecycle of a captured receipt.
public enum ReceiptStatus: String, Codable, CaseIterable, Identifiable, Sendable {
    case captured
    case readyForAI = "ready_for_ai"
    case extracted
    case synced

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .captured: "Saved"
        case .readyForAI: "Processing"
        case .extracted: "Verified"
        case .synced: "Verified"
        }
    }
}

/// Post-scan navigation preference controlled by the Preview / Batch sliding toggle.
public enum PostScanBehavior: String, Codable, CaseIterable, Identifiable, Sendable {
    case preview
    case continuous

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .preview: "Preview"
        case .continuous: "Batch"
        }
    }
}

/// Image enhancement filter applied during the prep step.
public enum ImageFilterMode: String, Codable, CaseIterable, Identifiable, Sendable {
    case documentBW = "document_bw"
    case enhanced
    case original

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .documentBW: "B&W Doc"
        case .enhanced: "Enhanced"
        case .original: "Original"
        }
    }
}

/// Output image encoding format.
public enum ImageExportFormat: String, Codable, CaseIterable, Identifiable, Sendable {
    case jpeg
    case heic

    public var id: String { rawValue }

    public var displayName: String {
        rawValue.uppercased()
    }

    public var mimeType: String {
        switch self {
        case .jpeg: "image/jpeg"
        case .heic: "image/heic"
        }
    }

    public var fileExtension: String {
        switch self {
        case .jpeg: "jpg"
        case .heic: "heic"
        }
    }
}

/// Single extracted line item on a receipt or invoice.
public struct LineItem: Identifiable, Codable, Hashable, Sendable {
    public var id: UUID
    public var description: String
    public var quantity: Double
    public var unitPrice: Double
    public var amount: Double

    public init(
        id: UUID = UUID(),
        description: String,
        quantity: Double = 1,
        unitPrice: Double,
        amount: Double? = nil
    ) {
        self.id = id
        self.description = description
        self.quantity = quantity
        self.unitPrice = unitPrice
        self.amount = amount ?? (quantity * unitPrice)
    }
}

/// Metadata describing the compressed image asset stored for AI/MCP processing.
public struct ReceiptAsset: Codable, Hashable, Sendable {
    public var filename: String
    public var mimeType: String
    public var originalBytes: Int
    public var compressedBytes: Int
    public var width: Int
    public var height: Int
    public var filter: ImageFilterMode
    public var sha256: String

    public init(
        filename: String,
        mimeType: String = "image/jpeg",
        originalBytes: Int,
        compressedBytes: Int,
        width: Int,
        height: Int,
        filter: ImageFilterMode = .documentBW,
        sha256: String = ""
    ) {
        self.filename = filename
        self.mimeType = mimeType
        self.originalBytes = originalBytes
        self.compressedBytes = compressedBytes
        self.width = width
        self.height = height
        self.filter = filter
        self.sha256 = sha256
    }

    public var bytesSaved: Int {
        max(0, originalBytes - compressedBytes)
    }

    public var savingsPercentage: Int {
        guard originalBytes > 0 else { return 0 }
        let ratio = Double(bytesSaved) / Double(originalBytes)
        return Int((ratio * 100).rounded())
    }

    public var isWithinTargetRange: Bool {
        compressedBytes <= 300_000
    }
}

/// Sync metadata linking a local receipt to a future Frappe Expense Request / Flex record.
public struct FrappeSyncMeta: Codable, Hashable, Sendable {
    public var remoteDocType: String
    public var remoteName: String?
    public var syncedAt: Date?

    public init(
        remoteDocType: String = "Expense Request",
        remoteName: String? = nil,
        syncedAt: Date? = nil
    ) {
        self.remoteDocType = remoteDocType
        self.remoteName = remoteName
        self.syncedAt = syncedAt
    }

    public var isSynced: Bool {
        remoteName != nil && syncedAt != nil
    }
}

/// Core receipt/invoice record shared across Apple, Android (via Swift SDK for Android),
/// desktop MCP tooling, and the future Frappe backend.
public struct ReceiptRecord: Identifiable, Codable, Hashable, Sendable {
    public var id: UUID
    public var documentType: DocumentType
    public var scope: ExpenseScope
    public var status: ReceiptStatus
    public var merchant: String
    public var transactionDate: Date
    public var currency: String
    public var subtotal: Double?
    public var taxAmount: Double?
    public var total: Double?
    public var category: String
    public var paymentMethod: String
    public var notes: String
    public var ocrText: String?
    public var owner: String?
    public var ownerFullName: String?
    public var lineItems: [LineItem]
    public var asset: ReceiptAsset?
    public var frappeSync: FrappeSyncMeta
    public var createdAt: Date

    public init(
        id: UUID = UUID(),
        documentType: DocumentType = .receipt,
        scope: ExpenseScope = .business,
        status: ReceiptStatus = .readyForAI,
        merchant: String = "",
        transactionDate: Date = Date(),
        currency: String = "USD",
        subtotal: Double? = nil,
        taxAmount: Double? = nil,
        total: Double? = nil,
        category: String = "Uncategorized",
        paymentMethod: String = "",
        notes: String = "",
        ocrText: String? = nil,
        owner: String? = nil,
        ownerFullName: String? = nil,
        lineItems: [LineItem] = [],
        asset: ReceiptAsset? = nil,
        frappeSync: FrappeSyncMeta = FrappeSyncMeta(),
        createdAt: Date = Date()
    ) {
        self.id = id
        self.documentType = documentType
        self.scope = scope
        self.status = status
        self.merchant = merchant
        self.transactionDate = transactionDate
        self.currency = currency
        self.subtotal = subtotal
        self.taxAmount = taxAmount
        self.total = total
        self.category = category
        self.paymentMethod = paymentMethod
        self.notes = notes
        self.ocrText = ocrText
        self.owner = owner
        self.ownerFullName = ownerFullName
        self.lineItems = lineItems
        self.asset = asset
        self.frappeSync = frappeSync
        self.createdAt = createdAt
    }

    /// Display-friendly merchant title when AI extraction has not run yet.
    public var displayTitle: String {
        let trimmed = merchant.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? "Untitled \(documentType.displayName)" : trimmed
    }

    /// Sum of line item amounts if present.
    public var lineItemsTotal: Double {
        lineItems.reduce(0) { $0 + $1.amount }
    }

    /// Encodes the receipt as pretty-printed ISO-8601 JSON suitable for MCP handoff.
    public func mcpJSONString() -> String {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        encoder.dateEncodingStrategy = .iso8601
        guard let data = try? encoder.encode(self),
              let string = String(data: data, encoding: .utf8) else {
            return "{}"
        }
        return string
    }
}

/// Standard expense categories used for preview tagging and Insights grouping.
public enum ReceiptCategories {
    public static let all: [String] = [
        "Meals & Supplies",
        "Transport & Travel",
        "Software & Tools",
        "Office & Equipment",
        "Groceries",
        "Utilities & Internet",
        "Professional Services",
        "Health",
        "Uncategorized"
    ]
}
