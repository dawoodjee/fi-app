import Foundation

/// Canonical release metadata shared across Apple apps and documentation.
/// Versioning format: `0.<minor>.<x>` for releases, `0.<minor>.<x>.<y>` only for debug versions (`y > 0`), no `v` prefix.
public struct WhatsNewEntry: Identifiable, Sendable {
    public let version: String
    public let title: String
    public let items: [String]
    public var id: String { version }

    public init(version: String, title: String, items: [String]) {
        self.version = version
        self.title = title
        self.items = items
    }
}

public enum FiAppInfo {
    public static let minor = 8
    public static let improvement = 2
    public static let debug = 0
    public static let version: String = debug > 0 ? "0.\(minor).\(improvement).\(debug)" : "0.\(minor).\(improvement)"
    public static let marketingVersion = "0.\(minor).\(improvement)"
    public static let buildNumber = minor * 1000 + improvement * 10 + debug
    public static let authorName = "Adam Dawoodjee"
    public static let authorDomain = "adam.dawoodjee.com"
    public static let authorURL = URL(string: "https://adam.dawoodjee.com")!
    public static let githubURL = URL(string: "https://github.com/dawoodjee/fi-app")!
    public static let webURL = URL(string: "https://fi.bantoo.app")!

    public static let whatsNew: [WhatsNewEntry] = [
        WhatsNewEntry(
            version: "0.8.2",
            title: "Auto-Refresh & Resumable AI",
            items: [
                "Auto-refresh with spinning sync icon turning into a green checked cloud when synced",
                "Resumable HTTP-Range model downloads with pause/resume & auto-retry on weak networks",
                "First-scan prompt offering an offline AI model after preview closes",
                "Custom IP/server endpoint toggle moved below on-device models (Technical view only)"
            ]
        ),
        WhatsNewEntry(
            version: "0.8.1",
            title: "Dark Mode, Guards & Bundle ID",
            items: [
                "Full light & dark mode parity on Web, landing page, Apple & Android",
                "Global crash guard & malformed-input protection across all layers",
                "Tooltips and tighter copy across Local AI, Review & Splits",
                "Standardized bundle ID to com.dawoodjee.fi"
            ]
        ),
        WhatsNewEntry(
            version: "0.8.0",
            title: "On-Device AI, Review & Splits",
            items: [
                "On-device tiny LLM model manager (Qwen 0.5B, SmolLM2 360M, Llama 1B)",
                "Direct in-app Android APK update from the top-bar badge",
                "1-tap Needs Review queue mode across Apple, Android & Web",
                "Share-to-Fi PDF & image import (WhatsApp, Email, Files)",
                "Receipt split editor for mixed Business/Personal & categories",
                "Vendor autocomplete & merge tool",
                "Pre-scan blur & glare quality guard"
            ]
        ),
        WhatsNewEntry(
            version: "0.7.3",
            title: "Refresh, Updates & Review",
            items: [
                "Responsive Refresh with progress indicator and status feedback",
                "Minimal home-screen update badge when a new version is available",
                "Auto-verified complete scans and clearer 'Needs review' label",
                "Tap the version number in About to view What's New"
            ]
        ),
        WhatsNewEntry(
            version: "0.7.2",
            title: "Polish & Docs",
            items: [
                "Updated landing page with Local AI & Team Approvals cards",
                "Refreshed README & roadmap documentation"
            ]
        ),
        WhatsNewEntry(
            version: "0.7.1",
            title: "Local AI & Tax Presets",
            items: [
                "Wired offline Ollama / llama.cpp structuring into scan pipeline",
                "Automatic TPIN / Tax ID extraction with country presets",
                "Single-receipt Approve & Mark Reimbursed in web modal"
            ]
        ),
        WhatsNewEntry(
            version: "0.7.0",
            title: "Zero-Cloud AI & Compliance",
            items: [
                "Added LocalAIExtractor & FiLocalAI engines",
                "ZM, ZA, KE, GB & US tax compliance presets",
                "GitHub Actions CI workflow"
            ]
        )
    ]

    public static func isNewerVersion(_ remote: String, than current: String = version) -> Bool {
        let rParts = remote.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "^v", with: "", options: .regularExpression)
            .split(separator: ".").map { Int($0) ?? 0 }
        let cParts = current.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "^v", with: "", options: .regularExpression)
            .split(separator: ".").map { Int($0) ?? 0 }
        let maxLen = max(rParts.count, cParts.count)
        for i in 0..<maxLen {
            let rv = i < rParts.count ? rParts[i] : 0
            let cv = i < cParts.count ? cParts[i] : 0
            if rv != cv { return rv > cv }
        }
        return false
    }
}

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
        case .readyForAI: "Needs review"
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
    public var linkedDoctype: String?
    public var linkedName: String?

    public init(
        remoteDocType: String = "Expense Request",
        remoteName: String? = nil,
        syncedAt: Date? = nil,
        linkedDoctype: String? = nil,
        linkedName: String? = nil
    ) {
        self.remoteDocType = remoteDocType
        self.remoteName = remoteName
        self.syncedAt = syncedAt
        self.linkedDoctype = linkedDoctype
        self.linkedName = linkedName
    }

    public var isSynced: Bool {
        remoteName != nil && syncedAt != nil
    }

    public var isPromoted: Bool {
        !(linkedDoctype?.isEmpty ?? true) && !(linkedName?.isEmpty ?? true)
    }
}

/// Workspace lifecycle stage controlling whether company selection can be changed freely.
public enum WorkspaceStage: String, Codable, CaseIterable, Identifiable, Sendable {
    case pilot
    case live

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .pilot: "Pilot"
        case .live: "Live"
        }
    }
}

/// Learned vendor & user-correction rule fed back into on-device parsing, Server AI, and MCP prompts.
public struct VendorRule: Codable, Hashable, Sendable, Identifiable {
    public var pattern: String
    public var merchant: String
    public var category: String
    public var scope: ExpenseScope
    public var currency: String
    public var count: Int
    public var updatedAt: String

    public var id: String { pattern.lowercased() }

    public init(
        pattern: String,
        merchant: String,
        category: String = "Uncategorized",
        scope: ExpenseScope = .business,
        currency: String = "ZMW",
        count: Int = 1,
        updatedAt: String = ""
    ) {
        self.pattern = pattern.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        self.merchant = merchant
        self.category = category
        self.scope = scope
        self.currency = currency.uppercased()
        self.count = count
        self.updatedAt = updatedAt
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.pattern = (try c.decodeIfPresent(String.self, forKey: .pattern) ?? "").lowercased()
        self.merchant = try c.decodeIfPresent(String.self, forKey: .merchant) ?? ""
        self.category = try c.decodeIfPresent(String.self, forKey: .category) ?? "Uncategorized"
        let rawScope = (try c.decodeIfPresent(String.self, forKey: .scope) ?? "business").lowercased()
        self.scope = rawScope == "personal" ? .personal : .business
        self.currency = (try c.decodeIfPresent(String.self, forKey: .currency) ?? "ZMW").uppercased()
        self.count = try c.decodeIfPresent(Int.self, forKey: .count) ?? 1
        self.updatedAt = try c.decodeIfPresent(String.self, forKey: .updatedAt) ?? ""
    }
}

/// Monthly budget limits for a single currency (strictly never mixes currencies).
public struct CurrencyBudget: Codable, Hashable, Sendable {
    public var currency: String
    public var monthlyLimit: Double
    public var categoryLimits: [String: Double]

    public init(currency: String, monthlyLimit: Double = 0, categoryLimits: [String: Double] = [:]) {
        self.currency = currency.uppercased()
        self.monthlyLimit = max(0, monthlyLimit)
        self.categoryLimits = categoryLimits.filter { $0.value > 0 }
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.currency = (try c.decodeIfPresent(String.self, forKey: .currency) ?? "ZMW").uppercased()
        self.monthlyLimit = max(0, try c.decodeIfPresent(Double.self, forKey: .monthlyLimit) ?? 0)
        self.categoryLimits = try c.decodeIfPresent([String: Double].self, forKey: .categoryLimits) ?? [:]
    }
}

/// Approval workflow state for team receipts.
public enum ApprovalStatus: String, Codable, CaseIterable, Identifiable, Sendable {
    case pendingReview = "pending_review"
    case approved
    case reimbursed
    case rejected

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .pendingReview: "Pending"
        case .approved: "Approved"
        case .reimbursed: "Reimbursed"
        case .rejected: "Rejected"
        }
    }
}

/// Optional split allocation of a receipt across categories / Business vs Personal percentages.
public struct ReceiptSplit: Identifiable, Codable, Hashable, Sendable {
    public var id: UUID
    public var category: String
    public var scope: ExpenseScope
    public var percentage: Double
    public var amount: Double

    public init(id: UUID = UUID(), category: String, scope: ExpenseScope = .business, percentage: Double, amount: Double) {
        self.id = id
        self.category = category
        self.scope = scope
        self.percentage = percentage
        self.amount = amount
    }
}

/// Core receipt/invoice record shared across Apple, Android (pure Kotlin mirror),
/// desktop MCP tooling, and the Frappe backend.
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
    public var taxId: String?
    public var total: Double?
    public var category: String
    public var paymentMethod: String
    public var notes: String
    public var ocrText: String?
    public var owner: String?
    public var ownerFullName: String?
    public var isHandwritten: Bool
    public var confidenceScore: Double?
    public var uncertainFields: [String]
    public var userCorrected: Bool
    public var approvalStatus: ApprovalStatus
    public var approvedBy: String?
    public var approvedAt: Date?
    public var splits: [ReceiptSplit]
    public var needsUpload: Bool
    public var localUpdatedAt: Date?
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
        taxId: String? = nil,
        total: Double? = nil,
        category: String = "Uncategorized",
        paymentMethod: String = "",
        notes: String = "",
        ocrText: String? = nil,
        owner: String? = nil,
        ownerFullName: String? = nil,
        isHandwritten: Bool = false,
        confidenceScore: Double? = nil,
        uncertainFields: [String] = [],
        userCorrected: Bool = false,
        approvalStatus: ApprovalStatus = .pendingReview,
        approvedBy: String? = nil,
        approvedAt: Date? = nil,
        splits: [ReceiptSplit] = [],
        needsUpload: Bool = false,
        localUpdatedAt: Date? = nil,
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
        self.taxId = taxId
        self.total = total
        self.category = category
        self.paymentMethod = paymentMethod
        self.notes = notes
        self.ocrText = ocrText
        self.owner = owner
        self.ownerFullName = ownerFullName
        self.isHandwritten = isHandwritten
        self.confidenceScore = confidenceScore
        self.uncertainFields = uncertainFields
        self.userCorrected = userCorrected
        self.approvalStatus = approvalStatus
        self.approvedBy = approvedBy
        self.approvedAt = approvedAt
        self.splits = splits
        self.needsUpload = needsUpload
        self.localUpdatedAt = localUpdatedAt
        self.lineItems = lineItems
        self.asset = asset
        self.frappeSync = frappeSync
        self.createdAt = createdAt
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = try c.decode(UUID.self, forKey: .id)
        self.documentType = try c.decodeIfPresent(DocumentType.self, forKey: .documentType) ?? .receipt
        self.scope = try c.decodeIfPresent(ExpenseScope.self, forKey: .scope) ?? .business
        self.status = try c.decodeIfPresent(ReceiptStatus.self, forKey: .status) ?? .readyForAI
        self.merchant = try c.decodeIfPresent(String.self, forKey: .merchant) ?? ""
        self.transactionDate = try c.decodeIfPresent(Date.self, forKey: .transactionDate) ?? Date()
        self.currency = try c.decodeIfPresent(String.self, forKey: .currency) ?? "USD"
        self.subtotal = try c.decodeIfPresent(Double.self, forKey: .subtotal)
        self.taxAmount = try c.decodeIfPresent(Double.self, forKey: .taxAmount)
        self.taxId = try c.decodeIfPresent(String.self, forKey: .taxId)
        self.total = try c.decodeIfPresent(Double.self, forKey: .total)
        self.category = try c.decodeIfPresent(String.self, forKey: .category) ?? "Uncategorized"
        self.paymentMethod = try c.decodeIfPresent(String.self, forKey: .paymentMethod) ?? ""
        self.notes = try c.decodeIfPresent(String.self, forKey: .notes) ?? ""
        self.ocrText = try c.decodeIfPresent(String.self, forKey: .ocrText)
        self.owner = try c.decodeIfPresent(String.self, forKey: .owner)
        self.ownerFullName = try c.decodeIfPresent(String.self, forKey: .ownerFullName)
        self.isHandwritten = try c.decodeIfPresent(Bool.self, forKey: .isHandwritten) ?? false
        self.confidenceScore = try c.decodeIfPresent(Double.self, forKey: .confidenceScore)
        self.uncertainFields = try c.decodeIfPresent([String].self, forKey: .uncertainFields) ?? []
        self.userCorrected = try c.decodeIfPresent(Bool.self, forKey: .userCorrected) ?? false
        self.approvalStatus = try c.decodeIfPresent(ApprovalStatus.self, forKey: .approvalStatus) ?? .pendingReview
        self.approvedBy = try c.decodeIfPresent(String.self, forKey: .approvedBy)
        self.approvedAt = try c.decodeIfPresent(Date.self, forKey: .approvedAt)
        self.splits = try c.decodeIfPresent([ReceiptSplit].self, forKey: .splits) ?? []
        self.needsUpload = try c.decodeIfPresent(Bool.self, forKey: .needsUpload) ?? false
        self.localUpdatedAt = try c.decodeIfPresent(Date.self, forKey: .localUpdatedAt)
        self.lineItems = try c.decodeIfPresent([LineItem].self, forKey: .lineItems) ?? []
        self.asset = try c.decodeIfPresent(ReceiptAsset.self, forKey: .asset)
        self.frappeSync = try c.decodeIfPresent(FrappeSyncMeta.self, forKey: .frappeSync) ?? FrappeSyncMeta()
        self.createdAt = try c.decodeIfPresent(Date.self, forKey: .createdAt) ?? Date()
    }

    /// True when the scan has uncertain fields that benefit from a quick user check.
    public var needsReview: Bool {
        !uncertainFields.isEmpty && !userCorrected && status != .extracted && status != .synced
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

    public static func iconName(for category: String) -> String {
        let lower = category.lowercased()
        if lower.contains("meal") || lower.contains("food") || lower.contains("cafe") || lower.contains("coffee") {
            return "fork.knife"
        }
        if lower.contains("transport") || lower.contains("travel") || lower.contains("fuel") {
            return "car"
        }
        if lower.contains("software") || lower.contains("tool") || lower.contains("cloud") {
            return "laptopcomputer"
        }
        if lower.contains("office") || lower.contains("equip") {
            return "desktopcomputer"
        }
        if lower.contains("grocer") || lower.contains("market") {
            return "cart"
        }
        if lower.contains("util") || lower.contains("internet") || lower.contains("power") {
            return "bolt"
        }
        if lower.contains("service") || lower.contains("consult") || lower.contains("legal") {
            return "briefcase"
        }
        if lower.contains("health") || lower.contains("med") || lower.contains("pharm") {
            return "cross.case"
        }
        return "tag"
    }
}
