import Foundation
import Observation
import ReceiptCore

#if canImport(UIKit)
import UIKit
public typealias PlatformImage = UIImage
#elseif canImport(AppKit)
import AppKit
public typealias PlatformImage = NSImage
#endif

/// Result returned from the zero-prompt quick capture pipeline.
public struct QuickCaptureResult: Sendable {
    public let record: ReceiptRecord
    public let qualityScore: Double
    public let isGoodQuality: Bool
    public let mathVerified: Bool
    public let isHandwritten: Bool
    public let duplicateMatch: DuplicateMatch?
    public let pendingImageData: Data?
    public let qualityWarning: String?

    public init(
        record: ReceiptRecord,
        qualityScore: Double,
        isGoodQuality: Bool,
        mathVerified: Bool,
        isHandwritten: Bool,
        duplicateMatch: DuplicateMatch? = nil,
        pendingImageData: Data? = nil,
        qualityWarning: String? = nil
    ) {
        self.record = record
        self.qualityScore = qualityScore
        self.isGoodQuality = isGoodQuality
        self.mathVerified = mathVerified
        self.isHandwritten = isHandwritten
        self.duplicateMatch = duplicateMatch
        self.pendingImageData = pendingImageData
        self.qualityWarning = qualityWarning
    }
}

/// Central observable state for Fi supporting:
/// - Non-jamming single-flight background upload queue with dirty-edit protection
/// - Handwritten ink-preserving OCR fallback & uncertainty review flags
/// - User adjustments saved as training data (VendorRules locally + Frappe)
/// - Multi-account & multi-site switching with isolated per-account disk caches
/// - Custom categories, monthly budgets, Pilot → Go Live company lifecycle, and Photo Price Check
@Observable
@MainActor
public final class ReceiptStore {
    private static let accountsDefaultsKey = "fi.frappe.accounts.v2"
    private static let activeAccountDefaultsKey = "fi.frappe.activeAccount.v2"
    private static let legacySessionDefaultsKey = "fi.frappe.session.v1"
    private static let presetDefaultsKey = "fi.compression.preset.v1"
    private static let postScanModeDefaultsKey = "fi.capture.postScanMode.v1"
    private static let lastScopeDefaultsKey = "fi.capture.lastScope.v1"
    private static let lastCategoryDefaultsKey = "fi.capture.lastCategory.v1"
    private static let showTechnicalDefaultsKey = "fi.ui.showTechnical.v1"
    private static let localCategoriesKey = "fi.local.categories.v3"
    private static let localBudgetsKey = "fi.local.budgets.v3"
    private static let localVendorRulesKey = "fi.local.vendorRules.v3"
    private static let localAIConfigDefaultsKey = "fi.localAI.config.v1"
    private static let localModelOfferDefaultsKey = "fi.localAI.offeredAfterFirstScan.v1"

    public var receipts: [ReceiptRecord] = []
    public var imageStore: [UUID: Data] = [:]
    public var compressionPreset: CompressionPreset = .balanced
    public var compressionConfig: CompressionConfig = .balanced
    public var frappeConfig: FrappeServerConfig = FrappeServerConfig()

    public var savedSessions: [FrappeSession] = []
    public var activeAccountID: String?
    public var lastSyncError: String?
    public var isProcessingQuickCapture: Bool = false
    public var isSyncingBatch: Bool = false
    public var isRefreshing: Bool = false
    public var refreshStatusMessage: String? = nil
    public var availableUpdateVersion: String? = nil
    public var availableUpdateURL: URL = FiAppInfo.githubURL.appendingPathComponent("releases/latest")
    public var availableUpdateNotes: String? = nil
    public var lastScanQualityScore: Double? = nil
    public var lastRefreshAt: Date? = nil
    public var hasOfferedLocalModelDownload: Bool = UserDefaults.standard.bool(forKey: "fi.localAI.offeredAfterFirstScan.v1") {
        didSet { UserDefaults.standard.set(hasOfferedLocalModelDownload, forKey: Self.localModelOfferDefaultsKey) }
    }

    public var isFullySynced: Bool {
        isSignedIn && !isRefreshing && !isSyncingBatch && pendingSyncCount == 0 && lastSyncError == nil
    }

    public var localCategories: [String] = ReceiptCategories.all
    public var localBudgets: [String: CurrencyBudget] = [:]
    public var localVendorRules: [VendorRule] = []
    public var localAIConfig: LocalAIConfig = LocalAIConfig() {
        didSet {
            if let data = try? JSONEncoder().encode(localAIConfig) {
                UserDefaults.standard.set(data, forKey: Self.localAIConfigDefaultsKey)
            }
        }
    }

    private var isUploadWorkerRunning = false
    private var isPullingRemote = false
    private var syncQueuedAgain = false

    public var postScanMode: PostScanBehavior {
        didSet { UserDefaults.standard.set(postScanMode.rawValue, forKey: Self.postScanModeDefaultsKey) }
    }
    public var lastUsedScope: ExpenseScope {
        didSet { UserDefaults.standard.set(lastUsedScope.rawValue, forKey: Self.lastScopeDefaultsKey) }
    }
    public var lastUsedCategory: String {
        didSet { UserDefaults.standard.set(lastUsedCategory, forKey: Self.lastCategoryDefaultsKey) }
    }
    public var showTechnicalDetails: Bool {
        didSet { UserDefaults.standard.set(showTechnicalDetails, forKey: Self.showTechnicalDefaultsKey) }
    }

    public var selectedScopeFilter: ExpenseScope? = nil
    public var searchQuery: String = ""

    public init(receipts: [ReceiptRecord]? = nil) {
        if let rawPost = UserDefaults.standard.string(forKey: Self.postScanModeDefaultsKey),
           let parsedPost = PostScanBehavior(rawValue: rawPost) {
            self.postScanMode = parsedPost
        } else {
            self.postScanMode = .preview
        }

        if let rawScope = UserDefaults.standard.string(forKey: Self.lastScopeDefaultsKey),
           let parsedScope = ExpenseScope(rawValue: rawScope) {
            self.lastUsedScope = parsedScope
        } else {
            self.lastUsedScope = .business
        }

        self.lastUsedCategory = UserDefaults.standard.string(forKey: Self.lastCategoryDefaultsKey) ?? "Uncategorized"
        self.showTechnicalDetails = UserDefaults.standard.bool(forKey: Self.showTechnicalDefaultsKey)

        if let catsData = UserDefaults.standard.data(forKey: Self.localCategoriesKey),
           let cats = try? JSONDecoder().decode([String].self, from: catsData), !cats.isEmpty {
            self.localCategories = cats
        }
        if let budData = UserDefaults.standard.data(forKey: Self.localBudgetsKey),
           let buds = try? JSONDecoder().decode([String: CurrencyBudget].self, from: budData) {
            self.localBudgets = buds
        }
        if let rulesData = UserDefaults.standard.data(forKey: Self.localVendorRulesKey),
           let rules = try? JSONDecoder().decode([VendorRule].self, from: rulesData) {
            self.localVendorRules = rules
        }
        if let aiData = UserDefaults.standard.data(forKey: Self.localAIConfigDefaultsKey),
           let aiCfg = try? JSONDecoder().decode(LocalAIConfig.self, from: aiData) {
            self.localAIConfig = aiCfg
        }

        if let rawPreset = UserDefaults.standard.string(forKey: Self.presetDefaultsKey),
           let preset = CompressionPreset(rawValue: rawPreset) {
            self.compressionPreset = preset
            self.compressionConfig = preset.config
        }

        // Load multi-account sessions (migrating legacy single session automatically).
        if let data = UserDefaults.standard.data(forKey: Self.accountsDefaultsKey),
           let decoded = try? JSONDecoder().decode([FrappeSession].self, from: data) {
            self.savedSessions = decoded
            self.activeAccountID = UserDefaults.standard.string(forKey: Self.activeAccountDefaultsKey)
                ?? decoded.first?.accountID
        } else if let legacyData = UserDefaults.standard.data(forKey: Self.legacySessionDefaultsKey),
                  let legacy = try? JSONDecoder().decode(FrappeSession.self, from: legacyData) {
            self.savedSessions = [legacy]
            self.activeAccountID = legacy.accountID
            persistAccounts()
        }

        if let active = frappeSession {
            self.frappeConfig.baseURLString = active.siteURL
        }

        if let receipts {
            self.receipts = receipts.filter { !SampleData.isSample($0.id) }
        } else {
            self.receipts = Self.loadReceiptsForAccount(accountID: self.activeAccountID)
        }
        self.imageStore = Self.loadImagesFromDisk(for: self.receipts)

        if self.isSignedIn {
            Task { [weak self] in
                guard let self else { return }
                await self.refreshProfile()
                try? await self.pullFromFrappe()
                await self.checkForUpdate()
            }
        } else {
            Task { [weak self] in
                await self?.checkForUpdate()
            }
        }
    }

    // MARK: - Computed Properties

    public var frappeSession: FrappeSession? {
        guard let activeAccountID else { return savedSessions.first }
        return savedSessions.first(where: { $0.accountID == activeAccountID }) ?? savedSessions.first
    }

    public var isSignedIn: Bool {
        frappeSession != nil
    }

    public var isSystemManager: Bool {
        frappeSession?.isSystemManager ?? false
    }

    public var isAdmin: Bool {
        frappeSession?.isAdmin ?? false
    }

    public var activeCompanyName: String {
        frappeSession?.displayCompanyName ?? "Personal"
    }

    public var workspaceStage: WorkspaceStage {
        frappeSession?.workspaceStage ?? .pilot
    }

    public var activeCategories: [String] {
        let remote = frappeSession?.categories ?? []
        let source = !remote.isEmpty ? remote : localCategories
        var out: [String] = []
        var seen = Set<String>()
        for cat in source {
            let trimmed = cat.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty && seen.insert(trimmed.lowercased()).inserted {
                out.append(trimmed)
            }
        }
        if !seen.contains("uncategorized") { out.append("Uncategorized") }
        return out
    }

    public var activeBudgets: [String: CurrencyBudget] {
        if let remote = frappeSession?.budgets, !remote.isEmpty {
            return remote
        }
        return localBudgets
    }

    public var activeVendorRules: [VendorRule] {
        var merged = localVendorRules
        for rule in (frappeSession?.vendorRules ?? []) {
            if !merged.contains(where: { $0.pattern == rule.pattern }) {
                merged.append(rule)
            }
        }
        return merged
    }

    public var defaultCurrency: String {
        frappeSession?.defaultCurrency ?? "ZMW"
    }

    public var needsCompanySetup: Bool {
        guard let s = frappeSession else { return false }
        return s.isSystemManager && !s.setupCompleted
    }

    public var pendingSyncCount: Int {
        receipts.filter { $0.needsUpload || !$0.frappeSync.isSynced }.count
    }

    public var needsReviewReceipts: [ReceiptRecord] {
        receipts.filter { $0.status == .readyForAI || ($0.total ?? 0) <= 0 }
    }

    public var knownMerchants: [String] {
        var seen = Set<String>()
        var out: [String] = []
        for r in receipts {
            let m = r.merchant.trimmingCharacters(in: .whitespacesAndNewlines)
            if !m.isEmpty && seen.insert(m.lowercased()).inserted {
                out.append(m)
            }
        }
        return out
    }

    public func mergeVendors(sources: [String], target: String) async -> Int {
        let cleanTarget = target.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanTarget.isEmpty, !sources.isEmpty else { return 0 }
        let normSources = Set(sources.map { $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() })
        var localCount = 0
        for i in receipts.indices {
            let m = receipts[i].merchant.trimmingCharacters(in: .whitespacesAndNewlines)
            if normSources.contains(m.lowercased()) && m != cleanTarget {
                receipts[i].merchant = cleanTarget
                receipts[i].needsUpload = true
                receipts[i].localUpdatedAt = Date()
                localCount += 1
            }
        }
        if localCount > 0 { persistReceipts() }
        var remoteCount = 0
        if let session = frappeSession {
            remoteCount = (try? await FrappeClient.mergeVendors(session: session, sourceMerchants: sources, targetMerchant: cleanTarget)) ?? 0
        }
        return max(localCount, remoteCount)
    }

    public var filteredReceipts: [ReceiptRecord] {
        ReceiptAnalytics.filter(
            receipts,
            scope: selectedScopeFilter,
            query: searchQuery
        )
    }

    public var summary: ReceiptSummary {
        ReceiptAnalytics.summarize(receipts)
    }

    public func applyPreset(_ preset: CompressionPreset) {
        compressionPreset = preset
        compressionConfig = preset.config
        UserDefaults.standard.set(preset.rawValue, forKey: Self.presetDefaultsKey)
    }

    // MARK: - Receipt CRUD & Zero-Prompt Capture

    public func addReceipt(_ receipt: ReceiptRecord, imageData: Data?) {
        var mutable = receipt
        mutable.needsUpload = true
        mutable.localUpdatedAt = Date()
        lastUsedScope = mutable.scope
        if mutable.category != "Uncategorized" && !mutable.category.isEmpty {
            lastUsedCategory = mutable.category
        }
        receipts.insert(mutable, at: 0)
        if let imageData {
            imageStore[mutable.id] = imageData
            Self.saveImageToDisk(id: mutable.id, data: imageData)
        }
        persistReceipts()
        enqueueBackgroundSync()
    }

    /// Zero-prompt capture pipeline: downsampled decode, edge-crop, adaptive ink-preserving filter,
    /// coordinate-sorted OCR + learned vendor rules + math validation + quality scoring,
    /// instant local save, and non-jamming background upload.
    @discardableResult
    public func ingestQuickCapture(
        rawData: Data,
        scope: ExpenseScope? = nil,
        documentType: DocumentType = .receipt,
        note: String = "",
        allowDuplicate: Bool = false
    ) async -> QuickCaptureResult? {
        guard !rawData.isEmpty, rawData.count <= 40 * 1024 * 1024 else {
            lastSyncError = "File is empty or too large to scan."
            return nil
        }
        isProcessingQuickCapture = true
        defer { isProcessingQuickCapture = false }

        let targetConfig = compressionConfig
        let targetScope = scope ?? lastUsedScope
        let fallbackCur = defaultCurrency
        let rules = activeVendorRules
        let cats = activeCategories

        let outcome = await Task.detached(priority: .userInitiated) { () -> (PreparedReceiptImage, QuickParsedReceipt)? in
            guard var prepared = ImagePrepPipeline.prepare(
                rawData: rawData,
                config: targetConfig,
                autoDetectDocumentCrop: true
            ) else { return nil }
            var boxes = await ImagePrepPipeline.recognizeTextBoxes(in: prepared.data)
            var parsed = ReceiptQuickParser.parse(
                boxes: boxes,
                fallbackCurrency: fallbackCur,
                vendorRules: rules,
                customCategories: cats,
                forceHandwrittenHint: prepared.isLikelyHandwritten
            )

            // Handwritten / faint-ink fallback: if B&W washout produced low confidence or very sparse text,
            // re-encode once with ink-preserving `.enhanced` filter and re-run Vision OCR.
            let avgConf = boxes.isEmpty ? 0.0 : (boxes.map(\.confidence).reduce(0, +) / Double(boxes.count))
            if prepared.filter == .documentBW && (parsed.cleanedTranscript.count < 24 || avgConf < 0.62) {
                var enhancedConfig = targetConfig
                enhancedConfig.filter = .enhanced
                if let retryPrepared = ImagePrepPipeline.prepare(
                    rawData: rawData,
                    config: enhancedConfig,
                    autoDetectDocumentCrop: true
                ) {
                    let retryBoxes = await ImagePrepPipeline.recognizeTextBoxes(in: retryPrepared.data)
                    let retryParsed = ReceiptQuickParser.parse(
                        boxes: retryBoxes,
                        fallbackCurrency: fallbackCur,
                        vendorRules: rules,
                        customCategories: cats,
                        forceHandwrittenHint: true
                    )
                    if retryParsed.cleanedTranscript.count >= parsed.cleanedTranscript.count || retryParsed.qualityScore >= parsed.qualityScore {
                        prepared = retryPrepared
                        boxes = retryBoxes
                        parsed = retryParsed
                    }
                }
            }
            return (prepared, parsed)
        }.value

        guard let (prepared, parsed) = outcome else { return nil }
        lastScanQualityScore = parsed.qualityScore

        let id = UUID()
        let filename = "\(documentType.rawValue)_\(String(id.uuidString.prefix(8)).lowercased()).\(prepared.format.fileExtension)"
        let asset = ReceiptAsset(
            filename: filename,
            mimeType: prepared.format.mimeType,
            originalBytes: prepared.originalBytes,
            compressedBytes: prepared.compressedBytes,
            width: prepared.width,
            height: prepared.height,
            filter: prepared.filter,
            sha256: prepared.sha256
        )

        var record = ReceiptRecord(
            id: id,
            documentType: documentType,
            scope: targetScope,
            status: .readyForAI,
            merchant: "",
            transactionDate: Date(),
            currency: fallbackCur,
            category: "Uncategorized",
            notes: note.trimmingCharacters(in: .whitespacesAndNewlines),
            owner: frappeSession?.user,
            ownerFullName: frappeSession?.fullName,
            isHandwritten: parsed.isHandwritten || prepared.isLikelyHandwritten,
            confidenceScore: parsed.qualityScore,
            uncertainFields: parsed.uncertainFields,
            needsUpload: true,
            localUpdatedAt: Date(),
            asset: asset,
            createdAt: Date()
        )
        ReceiptQuickParser.apply(parsed, to: &record)
        if (record.taxId ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
           let extractedTaxId = TaxCountryPreset.zm.extractTaxId(from: parsed.cleanedTranscript) {
            record.taxId = extractedTaxId
        }
        if localAIConfig.enabled, !parsed.cleanedTranscript.isEmpty {
            let cfg = localAIConfig
            let transcript = parsed.cleanedTranscript
            if let ai = try? await LocalAIExtractor.structure(
                ocrText: transcript,
                config: cfg,
                categories: cats,
                taxPreset: .zm
            ) {
                if let m = ai.merchant, !m.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { record.merchant = m }
                if let c = ai.currency, !c.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { record.currency = c.uppercased() }
                if let s = ai.subtotal, s > 0 { record.subtotal = s }
                if let t = ai.taxAmount, t >= 0 { record.taxAmount = t }
                if let tid = ai.taxId, !tid.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { record.taxId = tid.uppercased() }
                if let tot = ai.total, tot > 0 { record.total = tot }
                if let cat = ai.category, !cat.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { record.category = cat }
                if let pm = ai.paymentMethod, !pm.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { record.paymentMethod = pm }
                if let items = ai.lineItems, !items.isEmpty { record.lineItems = items }
            }
        }
        if !record.merchant.isEmpty, (record.total ?? 0) > 0, (parsed.isGoodQuality || parsed.mathVerified) {
            record.status = .extracted
        }

        if !allowDuplicate, let dup = ReceiptAnalytics.findDuplicate(candidate: record, imageSha256: prepared.sha256, existing: receipts) {
            return QuickCaptureResult(
                record: record,
                qualityScore: parsed.qualityScore,
                isGoodQuality: parsed.isGoodQuality,
                mathVerified: parsed.mathVerified,
                isHandwritten: record.isHandwritten,
                duplicateMatch: dup,
                pendingImageData: prepared.data,
                qualityWarning: prepared.qualityWarning
            )
        }

        addReceipt(record, imageData: prepared.data)

        return QuickCaptureResult(
            record: record,
            qualityScore: parsed.qualityScore,
            isGoodQuality: parsed.isGoodQuality,
            mathVerified: parsed.mathVerified,
            isHandwritten: record.isHandwritten,
            qualityWarning: prepared.qualityWarning
        )
    }

    /// Commits a previously held duplicate scan when the user chooses "Keep Anyway".
    public func commitPendingCapture(_ result: QuickCaptureResult) {
        guard let imageData = result.pendingImageData else { return }
        addReceipt(result.record, imageData: imageData)
    }

    /// Analyze a shelf-tag / quote / receipt photo for instant price comparison without cluttering expenses.
    public func analyzePhotoForPriceCheck(rawData: Data) async -> (parsed: QuickParsedReceipt, matches: [PhotoPriceMatch], preparedData: Data)? {
        let fallbackCur = defaultCurrency
        let rules = activeVendorRules
        let cats = activeCategories
        let catalog = ReceiptAnalytics.buildPriceCatalog(from: receipts, currency: fallbackCur)

        var cfg = compressionConfig
        cfg.filter = .enhanced
        return await Task.detached(priority: .userInitiated) {
            guard let prepared = ImagePrepPipeline.prepare(rawData: rawData, config: cfg, autoDetectDocumentCrop: false) else {
                return nil
            }
            let boxes = await ImagePrepPipeline.recognizeTextBoxes(in: prepared.data)
            let parsed = ReceiptQuickParser.parse(
                boxes: boxes,
                fallbackCurrency: fallbackCur,
                vendorRules: rules,
                customCategories: cats,
                forceHandwrittenHint: prepared.isLikelyHandwritten
            )
            let matches = ReceiptAnalytics.compareScannedPhoto(parsed: parsed, catalog: catalog, currency: fallbackCur)
            return (parsed, matches, prepared.data)
        }.value
    }

    public func updateReceipt(_ receipt: ReceiptRecord) {
        guard let index = receipts.firstIndex(where: { $0.id == receipt.id }) else { return }
        var mutable = receipt
        mutable.needsUpload = true
        mutable.localUpdatedAt = Date()
        receipts[index] = mutable
        persistReceipts()
        enqueueBackgroundSync()
    }

    /// Applies a user adjustment/correction, learns a local + remote VendorRule as training data,
    /// clears resolved uncertainty flags, and queues a non-blocking background upload.
    public func recordUserAdjustment(original: ReceiptRecord, updated: ReceiptRecord) {
        var copy = updated
        copy.userCorrected = true
        copy.uncertainFields = []
        if !copy.merchant.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
           (copy.total ?? 0) > 0,
           (copy.status == .captured || copy.status == .readyForAI) {
            copy.status = .extracted
        }
        copy.needsUpload = true
        copy.localUpdatedAt = Date()
        lastUsedScope = copy.scope
        if !copy.category.isEmpty && copy.category != "Uncategorized" {
            lastUsedCategory = copy.category
        }

        if let index = receipts.firstIndex(where: { $0.id == copy.id }) {
            receipts[index] = copy
            persistReceipts()
        }

        localVendorRules = ReceiptQuickParser.learnRule(
            original: original,
            corrected: copy,
            existingRules: localVendorRules
        )
        persistLocalCustomizations()
        enqueueBackgroundSync()

        if let session = frappeSession {
            let client = FrappeClient(session: session, deviceName: Self.deviceLabel)
            let origMerchant = original.merchant
            Task { [weak self] in
                if let remoteRules = try? await client.recordCorrection(rawMerchant: origMerchant, corrected: copy), !remoteRules.isEmpty {
                    await MainActor.run {
                        self?.localVendorRules = remoteRules
                        self?.persistLocalCustomizations()
                    }
                }
            }
        }
    }

    // MARK: - Categories, Budgets & Pilot → Go Live

    public func addCustomCategory(_ rawName: String) {
        let name = rawName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else { return }
        var list = activeCategories.filter { $0.lowercased() != "uncategorized" }
        if !list.contains(where: { $0.caseInsensitiveCompare(name) == .orderedSame }) {
            list.append(name)
        }
        list.append("Uncategorized")
        localCategories = list
        persistLocalCustomizations()
        pushBudgetsAndCategoriesIfSignedIn(categories: list, budgets: nil)
    }

    public func removeCategory(_ name: String) {
        guard name.lowercased() != "uncategorized" else { return }
        let list = activeCategories.filter { $0.caseInsensitiveCompare(name) != .orderedSame }
        localCategories = list.isEmpty ? ReceiptCategories.all : list
        persistLocalCustomizations()
        pushBudgetsAndCategoriesIfSignedIn(categories: localCategories, budgets: nil)
    }

    public func setBudget(currency: String, monthlyLimit: Double, categoryLimits: [String: Double]) {
        let cur = currency.uppercased()
        var buds = activeBudgets
        if monthlyLimit <= 0 && categoryLimits.values.allSatisfy({ $0 <= 0 }) {
            buds.removeValue(forKey: cur)
        } else {
            buds[cur] = CurrencyBudget(currency: cur, monthlyLimit: monthlyLimit, categoryLimits: categoryLimits)
        }
        localBudgets = buds
        persistLocalCustomizations()
        pushBudgetsAndCategoriesIfSignedIn(categories: nil, budgets: buds)
    }

    private func pushBudgetsAndCategoriesIfSignedIn(categories: [String]?, budgets: [String: CurrencyBudget]?) {
        guard let session = frappeSession else { return }
        let client = FrappeClient(session: session, deviceName: Self.deviceLabel)
        Task { [weak self] in
            if let updated = try? await client.saveBudgetsAndCategories(categories: categories, budgets: budgets) {
                await MainActor.run { self?.upsertSession(updated) }
            }
        }
    }

    public func deleteReceipts(at offsets: IndexSet) {
        let targets = offsets.compactMap { filteredReceipts.indices.contains($0) ? filteredReceipts[$0].id : nil }
        for id in targets {
            deleteReceipt(id: id)
        }
    }

    public func deleteReceipt(id: UUID) {
        let remoteToDelete: String? = receipts.first(where: { $0.id == id })?.frappeSync.remoteName
        receipts.removeAll { $0.id == id }
        imageStore.removeValue(forKey: id)
        Self.removeImageFromDisk(id: id)
        persistReceipts()

        if let remoteToDelete, !remoteToDelete.isEmpty, let session = frappeSession {
            Task {
                try? await FrappeClient(session: session, deviceName: Self.deviceLabel)
                    .deleteRemoteReceipt(remoteName: remoteToDelete)
            }
        }
    }

    public func toggleScope(for id: UUID) {
        guard let index = receipts.firstIndex(where: { $0.id == id }) else { return }
        receipts[index].scope = receipts[index].scope == .business ? .personal : .business
        receipts[index].needsUpload = true
        receipts[index].localUpdatedAt = Date()
        persistReceipts()
        enqueueBackgroundSync()
    }

    // MARK: - Multi-Account & Team Auth

    public func signIn(siteURL: String, username: String, password: String) async throws {
        lastSyncError = nil
        let session = try await FrappeClient.login(
            siteURL: siteURL,
            username: username,
            password: password,
            deviceName: Self.deviceLabel
        )
        await activateNewSession(session)
    }

    public func signInWithQR(_ payload: String, fallbackSiteURL: String = "https://fi.bantoo.app") async throws {
        lastSyncError = nil
        let session = try await FrappeClient.redeemQRPayload(payload, fallbackSiteURL: fallbackSiteURL)
        await activateNewSession(session)
    }

    private func activateNewSession(_ session: FrappeSession) async {
        let wasSignedOut = !isSignedIn
        let unsyncedLocal = wasSignedOut ? receipts.filter { !$0.frappeSync.isSynced } : []

        if let existingIdx = savedSessions.firstIndex(where: { $0.accountID == session.accountID }) {
            savedSessions[existingIdx] = session
        } else {
            savedSessions.append(session)
        }
        activeAccountID = session.accountID
        frappeConfig.baseURLString = session.siteURL
        if !session.isSystemManager {
            showTechnicalDetails = false
        }
        persistAccounts()

        #if os(macOS)
        if session.isSystemManager {
            _ = try? writeDesktopMCPConfig(session: session)
        }
        #endif

        var loaded = Self.loadReceiptsForAccount(accountID: session.accountID)
        for localRec in unsyncedLocal where !loaded.contains(where: { $0.id == localRec.id }) {
            loaded.insert(localRec, at: 0)
        }
        receipts = loaded
        imageStore = Self.loadImagesFromDisk(for: receipts)
        persistReceipts()

        if UserDefaults.standard.string(forKey: Self.lastScopeDefaultsKey) == nil {
            lastUsedScope = session.defaultScope
        }

        if !unsyncedLocal.isEmpty {
            await syncAllPending()
        }
        try? await pullFromFrappe()
    }

    public func checkForUpdate() async {
        let base = (frappeSession?.siteURL ?? "https://fi.bantoo.app")
            .trimmingCharacters(in: CharacterSet(charactersIn: "/ "))
        guard let url = URL(string: "\(base)/api/method/fi.api.ping") else { return }
        do {
            let (data, resp) = try await URLSession.shared.data(from: url)
            guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
                  let json = try JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let msg = json["message"] as? [String: Any],
                  let remoteVer = msg["version"] as? String else { return }
            if FiAppInfo.isNewerVersion(remoteVer, than: FiAppInfo.version) {
                availableUpdateVersion = remoteVer
                if let urlStr = msg["release_url"] as? String, let parsedURL = URL(string: urlStr) {
                    availableUpdateURL = parsedURL
                }
                availableUpdateNotes = msg["release_notes"] as? String
            } else {
                availableUpdateVersion = nil
                availableUpdateNotes = nil
            }
        } catch {
            // Silent on offline launch
        }
    }

    public func refreshAll() async {
        guard !isRefreshing else { return }
        isRefreshing = true
        refreshStatusMessage = nil
        lastSyncError = nil
        if isSignedIn {
            await refreshProfile()
            await syncAllPending()
            try? await pullFromFrappe()
        }
        await checkForUpdate()
        isRefreshing = false
        lastRefreshAt = Date()
        refreshStatusMessage = lastSyncError ?? (isSignedIn ? "Synced · \(receipts.count) receipts" : "Sign in to sync")
        let captured = refreshStatusMessage
        Task { [weak self] in
            try? await Task.sleep(for: .seconds(2.5))
            if self?.refreshStatusMessage == captured {
                self?.refreshStatusMessage = nil
            }
        }
    }

    public func autoRefreshIfNeeded(minIntervalSeconds: TimeInterval = 45) async {
        guard isSignedIn, !isRefreshing, !isSyncingBatch else { return }
        if let last = lastRefreshAt, Date().timeIntervalSince(last) < minIntervalSeconds {
            return
        }
        isRefreshing = true
        lastSyncError = nil
        await refreshProfile()
        await syncAllPending()
        try? await pullFromFrappe()
        await checkForUpdate()
        isRefreshing = false
        lastRefreshAt = Date()
    }

    public func switchAccount(to accountID: String) {
        guard let target = savedSessions.first(where: { $0.accountID == accountID }) else { return }
        activeAccountID = target.accountID
        frappeConfig.baseURLString = target.siteURL
        lastSyncError = nil
        if !target.isSystemManager {
            showTechnicalDetails = false
        }
        persistAccounts()

        receipts = Self.loadReceiptsForAccount(accountID: target.accountID)
        imageStore = Self.loadImagesFromDisk(for: receipts)

        Task {
            await refreshProfile()
            try? await pullFromFrappe()
        }
    }

    public func removeAccount(accountID: String) {
        savedSessions.removeAll { $0.accountID == accountID }
        if activeAccountID == accountID {
            activeAccountID = savedSessions.first?.accountID
            receipts = Self.loadReceiptsForAccount(accountID: activeAccountID)
            imageStore = Self.loadImagesFromDisk(for: receipts)
        }
        lastSyncError = nil
        persistAccounts()
    }

    public func signOut() {
        guard let id = activeAccountID ?? savedSessions.first?.accountID else { return }
        removeAccount(accountID: id)
    }

    public func refreshProfile() async {
        guard let current = frappeSession else { return }
        let client = FrappeClient(session: current, deviceName: Self.deviceLabel)
        if let updated = try? await client.fetchProfile() {
            upsertSession(updated)
        }
    }

    public func saveCompanySetup(
        companyName: String,
        workspaceStage: WorkspaceStage? = nil,
        defaultCurrency: String,
        defaultScope: ExpenseScope,
        teamVisibility: String,
        aiMode: String,
        aiProvider: String = "gemini",
        aiModel: String = "gemini-2.5-flash",
        aiAPIKey: String? = nil,
        erpnextURL: String? = nil,
        erpnextCompany: String? = nil,
        erpnextAPIKey: String? = nil,
        erpnextAPISecret: String? = nil
    ) async throws {
        guard let current = frappeSession else { return }
        let client = FrappeClient(session: current, deviceName: Self.deviceLabel)
        let updated = try await client.updateSiteConfig(
            companyName: companyName,
            workspaceStage: workspaceStage,
            defaultCurrency: defaultCurrency,
            defaultScope: defaultScope,
            teamVisibility: teamVisibility,
            aiMode: aiMode,
            aiProvider: aiProvider,
            aiModel: aiModel,
            aiAPIKey: aiAPIKey,
            erpnextURL: erpnextURL,
            erpnextCompany: erpnextCompany,
            erpnextAPIKey: erpnextAPIKey,
            erpnextAPISecret: erpnextAPISecret
        )
        upsertSession(updated)
        lastUsedScope = updated.defaultScope
    }

    public func setApprovalStatus(for receiptIDs: [UUID], status: ApprovalStatus) async {
        let now = Date()
        let actor = frappeSession?.user
        var remoteNames: [String] = []
        for idx in receipts.indices where receiptIDs.contains(receipts[idx].id) {
            receipts[idx].approvalStatus = status
            if status == .approved || status == .reimbursed {
                receipts[idx].approvedBy = actor
                receipts[idx].approvedAt = now
            } else if status == .pendingReview {
                receipts[idx].approvedBy = nil
                receipts[idx].approvedAt = nil
            }
            if let remote = receipts[idx].frappeSync.remoteName, !remote.isEmpty {
                remoteNames.append(remote)
            }
        }
        persistReceipts()
        if let session = frappeSession, !remoteNames.isEmpty {
            try? await FrappeClient(session: session, deviceName: Self.deviceLabel).setApprovalStatus(remoteNames: remoteNames, status: status)
        }
    }

    public func testERPNextConnection() async throws -> (url: String, user: String) {
        guard let current = frappeSession else {
            throw FrappeClientError.httpError(statusCode: 401, message: "Sign in first.")
        }
        return try await FrappeClient(session: current, deviceName: Self.deviceLabel).testERPNextConnection()
    }

    public func generateTeamInvite(email: String, fullName: String, role: String) async throws -> TeamInviteLink {
        guard let current = frappeSession else {
            throw FrappeClientError.httpError(statusCode: 401, message: "Sign in first.")
        }
        return try await FrappeClient(session: current, deviceName: Self.deviceLabel)
            .createTeamInvite(email: email, fullName: fullName, role: role)
    }

    public func generateSelfDeviceLink() async throws -> TeamInviteLink {
        guard let current = frappeSession else {
            throw FrappeClientError.httpError(statusCode: 401, message: "Sign in first.")
        }
        return try await FrappeClient(session: current, deviceName: Self.deviceLabel)
            .createSelfDeviceLink()
    }

    private func upsertSession(_ updated: FrappeSession) {
        if let idx = savedSessions.firstIndex(where: { $0.accountID == updated.accountID }) {
            savedSessions[idx] = updated
        } else {
            savedSessions.append(updated)
        }
        persistAccounts()
    }

    // MARK: - Non-Jamming Serialized Sync Queue

    public func enqueueBackgroundSync() {
        guard isSignedIn else { return }
        if isUploadWorkerRunning {
            syncQueuedAgain = true
            return
        }
        Task { [weak self] in
            await self?.drainUploadQueue()
        }
    }

    public func syncReceipt(id: UUID) async throws {
        guard let session = frappeSession,
              let snapshot = receipts.first(where: { $0.id == id }) else { return }
        let snapshotUpdatedAt = snapshot.localUpdatedAt
        lastSyncError = nil
        let client = FrappeClient(session: session, deviceName: Self.deviceLabel)
        do {
            let remote = try await client.uploadReceipt(snapshot, imageData: imageStore[id])
            // Always re-lookup by UUID after await so concurrent inserts/deletes never corrupt indices.
            guard let liveIdx = receipts.firstIndex(where: { $0.id == id }) else { return }
            let editedDuringUpload = (receipts[liveIdx].localUpdatedAt != snapshotUpdatedAt)
            receipts[liveIdx].frappeSync = remote.frappeSync
            if !editedDuringUpload {
                receipts[liveIdx].needsUpload = false
                if remote.status == .extracted || remote.status == .synced {
                    var merged = remote
                    if merged.ocrText == nil { merged.ocrText = receipts[liveIdx].ocrText }
                    merged.needsUpload = false
                    receipts[liveIdx] = merged
                }
            }
            persistReceipts()
        } catch {
            lastSyncError = error.localizedDescription
            throw error
        }
    }

    public func syncAllPending() async {
        await drainUploadQueue()
    }

    private func drainUploadQueue() async {
        guard isSignedIn, !isUploadWorkerRunning else {
            syncQueuedAgain = true
            return
        }
        isUploadWorkerRunning = true
        isSyncingBatch = true
        defer {
            isUploadWorkerRunning = false
            isSyncingBatch = false
        }

        var pass = 0
        repeat {
            syncQueuedAgain = false
            pass += 1
            let targets = receipts.filter { $0.needsUpload || !$0.frappeSync.isSynced }.map(\.id)
            var hadFailure = false
            for id in targets {
                guard isSignedIn else { break }
                do {
                    try await syncReceipt(id: id)
                } catch {
                    hadFailure = true
                    // Short backoff so flaky connections never jam the loop.
                    try? await Task.sleep(for: .milliseconds(pass == 1 ? 1200 : 3000))
                }
            }
            if hadFailure && pass >= 2 { break }
        } while syncQueuedAgain && pass < 3
    }

    public func pullFromFrappe() async throws {
        guard let session = frappeSession, !isPullingRemote else { return }
        isPullingRemote = true
        defer { isPullingRemote = false }

        let client = FrappeClient(session: session, deviceName: Self.deviceLabel)
        let remoteList = try await client.listReceipts()
        for remote in remoteList {
            if let idx = receipts.firstIndex(where: { $0.id == remote.id }) {
                // Anti-clobber: never overwrite unsynced local user edits during a background pull.
                if receipts[idx].needsUpload {
                    receipts[idx].frappeSync = remote.frappeSync
                    continue
                }
                var merged = remote
                if merged.ocrText == nil { merged.ocrText = receipts[idx].ocrText }
                merged.needsUpload = false
                receipts[idx] = merged
            } else {
                var cleanRemote = remote
                cleanRemote.needsUpload = false
                receipts.insert(cleanRemote, at: 0)
            }
        }
        persistReceipts()
    }

    public func fetchRemoteImageIfNeeded(for receiptID: UUID) async {
        guard imageStore[receiptID] == nil,
              let session = frappeSession,
              let receipt = receipts.first(where: { $0.id == receiptID }),
              let remoteName = receipt.frappeSync.remoteName,
              !remoteName.isEmpty else {
            return
        }
        let client = FrappeClient(session: session, deviceName: Self.deviceLabel)
        if let data = try? await client.fetchReceiptImageData(remoteName: remoteName), !data.isEmpty {
            imageStore[receiptID] = data
            Self.saveImageToDisk(id: receiptID, data: data)
        }
    }

    public func imageData(for receipt: ReceiptRecord) -> Data? {
        imageStore[receipt.id]
    }

    // MARK: - Desktop MCP Config Helper

    #if os(macOS)
    public static var desktopMCPConfigURL: URL {
        FileManager.default.homeDirectoryForCurrentUser
            .appendingPathComponent(".config/fi/config.json")
    }

    @discardableResult
    public func writeDesktopMCPConfig(session: FrappeSession? = nil) throws -> URL {
        guard let target = session ?? frappeSession else {
            throw FrappeClientError.httpError(statusCode: 401, message: "Sign in first.")
        }
        let url = Self.desktopMCPConfigURL
        let dir = url.deletingLastPathComponent()
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let payload: [String: String] = [
            "site_url": target.siteURL,
            "user": target.user,
            "full_name": target.fullName,
            "api_key": target.apiKey,
            "api_secret": target.apiSecret
        ]
        let data = try JSONSerialization.data(withJSONObject: payload, options: [.prettyPrinted, .sortedKeys])
        try data.write(to: url, options: .atomic)
        try? FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: url.path)
        return url
    }
    #endif

    // MARK: - Local Disk Persistence (Per-Account)

    private static var deviceLabel: String {
        #if os(macOS)
        return "Fi Mac"
        #else
        return "Fi iOS"
        #endif
    }

    private static var storageDir: URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        let dir = base.appendingPathComponent("Fi", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private static var imagesDirURL: URL {
        let dir = storageDir.appendingPathComponent("images", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private static func receiptsFileURL(for accountID: String?) -> URL {
        guard let accountID, !accountID.isEmpty else {
            return storageDir.appendingPathComponent("receipts_local.json")
        }
        let safe = accountID
            .lowercased()
            .replacingOccurrences(of: "https://", with: "")
            .replacingOccurrences(of: "http://", with: "")
            .map { $0.isLetter || $0.isNumber ? $0 : "_" }
        return storageDir.appendingPathComponent("receipts_\(String(safe)).json")
    }

    private func persistAccounts() {
        if let data = try? JSONEncoder().encode(savedSessions) {
            UserDefaults.standard.set(data, forKey: Self.accountsDefaultsKey)
        }
        if let activeAccountID {
            UserDefaults.standard.set(activeAccountID, forKey: Self.activeAccountDefaultsKey)
        } else {
            UserDefaults.standard.removeObject(forKey: Self.activeAccountDefaultsKey)
        }
    }

    private func persistLocalCustomizations() {
        if let d = try? JSONEncoder().encode(localCategories) {
            UserDefaults.standard.set(d, forKey: Self.localCategoriesKey)
        }
        if let d = try? JSONEncoder().encode(localBudgets) {
            UserDefaults.standard.set(d, forKey: Self.localBudgetsKey)
        }
        if let d = try? JSONEncoder().encode(localVendorRules) {
            UserDefaults.standard.set(d, forKey: Self.localVendorRulesKey)
        }
    }

    private func persistReceipts() {
        let clean = receipts.filter { !SampleData.isSample($0.id) }
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        do {
            let data = try encoder.encode(clean)
            try data.write(to: Self.receiptsFileURL(for: activeAccountID), options: .atomic)
        } catch {
            lastSyncError = "Could not save locally: \(error.localizedDescription)"
        }
    }

    private static func loadReceiptsForAccount(accountID: String?) -> [ReceiptRecord] {
        let targetURL = receiptsFileURL(for: accountID)
        let legacyURL = storageDir.appendingPathComponent("receipts.json")
        let candidateURL = FileManager.default.fileExists(atPath: targetURL.path) ? targetURL : legacyURL
        guard let data = try? Data(contentsOf: candidateURL) else { return [] }
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        guard let decoded = try? decoder.decode([ReceiptRecord].self, from: data) else { return [] }
        return decoded.filter { !SampleData.isSample($0.id) }
    }

    private static func loadImagesFromDisk(for receipts: [ReceiptRecord]) -> [UUID: Data] {
        var map: [UUID: Data] = [:]
        for r in receipts {
            let url = imagesDirURL.appendingPathComponent("\(r.id.uuidString).img")
            if let data = try? Data(contentsOf: url) {
                map[r.id] = data
            }
        }
        return map
    }

    private static func saveImageToDisk(id: UUID, data: Data) {
        let url = imagesDirURL.appendingPathComponent("\(id.uuidString).img")
        try? data.write(to: url, options: .atomic)
    }

    private static func removeImageFromDisk(id: UUID) {
        let url = imagesDirURL.appendingPathComponent("\(id.uuidString).img")
        try? FileManager.default.removeItem(at: url)
    }
}
