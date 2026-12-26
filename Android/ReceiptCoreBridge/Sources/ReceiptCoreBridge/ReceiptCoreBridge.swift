import Foundation
import ReceiptCore
import SwiftJava
#if canImport(Android)
import Android
#elseif canImport(Darwin)
import Darwin
#endif

/// Thread-safe multi-account, disk-persisted store backing `FiBridge` on Android.
/// Starts empty (no sample/demo receipts) and purges legacy `SampleData.sampleIDs` automatically.
private final class FiStore: @unchecked Sendable {
    static let shared = FiStore()

    private let lock = NSLock()
    private var records: [ReceiptRecord] = []
    private var savedSessions: [FrappeSession] = []
    private var activeAccountID: String?
    private var storageDirURL: URL?
    private var legacyStorageFileURL: URL?

    private var accountsFileURL: URL? {
        storageDirURL?.appendingPathComponent("accounts.json")
    }

    private func receiptsFileURL(for accountID: String?) -> URL? {
        guard let dir = storageDirURL else { return legacyStorageFileURL }
        guard let accountID, !accountID.isEmpty else {
            return dir.appendingPathComponent("receipts_local.json")
        }
        let safe = accountID
            .lowercased()
            .replacingOccurrences(of: "https://", with: "")
            .replacingOccurrences(of: "http://", with: "")
            .map { $0.isLetter || $0.isNumber ? $0 : "_" }
        return dir.appendingPathComponent("receipts_\(String(safe)).json")
    }

    func configureStorage(filePath: String) {
        let url = URL(fileURLWithPath: filePath)
        legacyStorageFileURL = url
        configureStorageDir(dirPath: url.deletingLastPathComponent().path)
    }

    func configureStorageDir(dirPath: String) {
        lock.lock()
        defer { lock.unlock() }
        let dir = URL(fileURLWithPath: dirPath, isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        storageDirURL = dir

        // Load saved multi-account sessions
        if let acctURL = accountsFileURL,
           let data = try? Data(contentsOf: acctURL),
           let decoded = try? JSONDecoder().decode([FrappeSession].self, from: data) {
            savedSessions = decoded
            if activeAccountID == nil {
                activeAccountID = decoded.first?.accountID
            }
        }

        // Load active account's receipts (migrating legacy receipts_store.json if present)
        loadRecordsLocked(for: activeAccountID)
    }

    private func loadRecordsLocked(for accountID: String?) {
        let target = receiptsFileURL(for: accountID)
        let candidate: URL? = {
            if let t = target, FileManager.default.fileExists(atPath: t.path) { return t }
            if let l = legacyStorageFileURL, FileManager.default.fileExists(atPath: l.path) { return l }
            return nil
        }()
        if let url = candidate, let data = try? Data(contentsOf: url) {
            let decoder = JSONDecoder()
            decoder.dateDecodingStrategy = .iso8601
            if let decoded = try? decoder.decode([ReceiptRecord].self, from: data) {
                records = decoded.filter { !SampleData.isSample($0.id) }
                persistRecordsLocked()
                return
            }
        }
        records = []
    }

    private func persistAccountsLocked() {
        guard let url = accountsFileURL else { return }
        if let data = try? JSONEncoder().encode(savedSessions) {
            try? data.write(to: url, options: .atomic)
        }
    }

    private func persistRecordsLocked() {
        guard let url = receiptsFileURL(for: activeAccountID) else { return }
        let clean = records.filter { !SampleData.isSample($0.id) }
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        if let data = try? encoder.encode(clean) {
            let dir = url.deletingLastPathComponent()
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            try? data.write(to: url, options: .atomic)
        }
    }

    // MARK: - Accounts

    func activeSession() -> FrappeSession? {
        lock.lock()
        defer { lock.unlock() }
        if let id = activeAccountID, let found = savedSessions.first(where: { $0.accountID == id }) {
            return found
        }
        return savedSessions.first
    }

    func allSessions() -> (sessions: [FrappeSession], activeID: String?) {
        lock.lock()
        defer { lock.unlock() }
        let active = activeAccountID ?? savedSessions.first?.accountID
        return (savedSessions, active)
    }

    func activateSession(_ newSession: FrappeSession) {
        lock.lock()
        defer { lock.unlock() }
        let wasSignedOut = savedSessions.isEmpty
        let unsyncedLocal = wasSignedOut ? records.filter { !$0.frappeSync.isSynced } : []

        if let idx = savedSessions.firstIndex(where: { $0.accountID == newSession.accountID }) {
            savedSessions[idx] = newSession
        } else {
            savedSessions.append(newSession)
        }
        activeAccountID = newSession.accountID
        persistAccountsLocked()

        loadRecordsLocked(for: newSession.accountID)
        for rec in unsyncedLocal where !records.contains(where: { $0.id == rec.id }) {
            records.insert(rec, at: 0)
        }
        persistRecordsLocked()
    }

    func updateSessionOnly(_ updated: FrappeSession) {
        lock.lock()
        defer { lock.unlock() }
        if let idx = savedSessions.firstIndex(where: { $0.accountID == updated.accountID }) {
            savedSessions[idx] = updated
        } else {
            savedSessions.append(updated)
        }
        persistAccountsLocked()
    }

    func switchAccount(accountID: String) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        guard savedSessions.contains(where: { $0.accountID == accountID }) else { return false }
        activeAccountID = accountID
        persistAccountsLocked()
        loadRecordsLocked(for: accountID)
        return true
    }

    func removeAccount(accountID: String) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        savedSessions.removeAll { $0.accountID == accountID }
        if activeAccountID == accountID {
            activeAccountID = savedSessions.first?.accountID
            loadRecordsLocked(for: activeAccountID)
        }
        persistAccountsLocked()
        return true
    }

    func signOutActive() {
        lock.lock()
        let id = activeAccountID ?? savedSessions.first?.accountID
        lock.unlock()
        if let id { _ = removeAccount(accountID: id) }
    }

    func restoreLegacySession(_ session: FrappeSession) {
        lock.lock()
        defer { lock.unlock() }
        if let idx = savedSessions.firstIndex(where: { $0.accountID == session.accountID }) {
            savedSessions[idx] = session
        } else {
            savedSessions.append(session)
        }
        if activeAccountID == nil {
            activeAccountID = session.accountID
        }
        persistAccountsLocked()
        loadRecordsLocked(for: activeAccountID)
    }

    // MARK: - Receipts

    func all() -> [ReceiptRecord] {
        lock.lock()
        defer { lock.unlock() }
        return records
    }

    func prepend(_ record: ReceiptRecord) -> Int {
        lock.lock()
        defer { lock.unlock() }
        records.insert(record, at: 0)
        persistRecordsLocked()
        return 0
    }

    func update(_ record: ReceiptRecord) {
        lock.lock()
        defer { lock.unlock() }
        if let idx = records.firstIndex(where: { $0.id == record.id }) {
            records[idx] = record
        } else {
            records.insert(record, at: 0)
        }
        persistRecordsLocked()
    }

    func updateFields(
        at index: Int,
        merchant: String,
        category: String,
        scope: ExpenseScope,
        total: Double?,
        taxAmount: Double?,
        currency: String,
        notes: String
    ) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        guard records.indices.contains(index) else { return false }
        records[index].merchant = merchant.trimmingCharacters(in: .whitespacesAndNewlines)
        records[index].category = category.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "Uncategorized" : category
        records[index].scope = scope
        records[index].total = total
        records[index].taxAmount = taxAmount
        let cur = currency.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        if !cur.isEmpty { records[index].currency = cur }
        records[index].notes = notes.trimmingCharacters(in: .whitespacesAndNewlines)
        if total != nil && records[index].status == .readyForAI {
            records[index].status = .extracted
        }
        persistRecordsLocked()
        return true
    }

    func remove(at index: Int) -> ReceiptRecord? {
        lock.lock()
        defer { lock.unlock() }
        guard records.indices.contains(index) else { return nil }
        let removed = records.remove(at: index)
        persistRecordsLocked()
        return removed
    }

    func mergeRemote(_ remoteList: [ReceiptRecord]) {
        lock.lock()
        defer { lock.unlock() }
        for remote in remoteList {
            if let idx = records.firstIndex(where: { $0.id == remote.id }) {
                var merged = remote
                if merged.ocrText == nil { merged.ocrText = records[idx].ocrText }
                records[idx] = merged
            } else {
                records.insert(remote, at: 0)
            }
        }
        persistRecordsLocked()
    }

    func toggleScope(at index: Int) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        guard records.indices.contains(index) else { return false }
        records[index].scope = (records[index].scope == .business) ? .personal : .business
        persistRecordsLocked()
        return true
    }

    func pendingSyncTargets() -> [(ReceiptRecord, Int)] {
        lock.lock()
        defer { lock.unlock() }
        return records.enumerated().compactMap { idx, rec in
            !rec.frappeSync.isSynced ? (rec, idx) : nil
        }
    }

    func record(at index: Int) -> ReceiptRecord? {
        lock.lock()
        defer { lock.unlock() }
        guard records.indices.contains(index) else { return nil }
        return records[index]
    }
}

private final class AsyncResultBox<T>: @unchecked Sendable {
    var result: Result<T, Error>?
}

private func runBlocking<T: Sendable>(_ operation: @escaping @Sendable () async throws -> T) throws -> T {
    let semaphore = DispatchSemaphore(value: 0)
    let box = AsyncResultBox<T>()
    Task.detached {
        do {
            let value = try await operation()
            box.result = .success(value)
        } catch {
            box.result = .failure(error)
        }
        semaphore.signal()
    }
    semaphore.wait()
    return try box.result!.get()
}

private func jsonStatus(ok: Bool, extra: [String: Any] = [:]) -> String {
    var dict: [String: Any] = ["ok": ok]
    for (k, v) in extra { dict[k] = v }
    guard let data = try? JSONSerialization.data(withJSONObject: dict),
          let str = String(data: data, encoding: .utf8) else {
        return ok ? "{\"ok\":true}" : "{\"ok\":false}"
    }
    return str
}

private func sessionDict(_ s: FrappeSession, isActive: Bool) -> [String: Any] {
    [
        "accountID": s.accountID,
        "siteURL": s.siteURL,
        "user": s.user,
        "fullName": s.fullName,
        "companyName": s.displayCompanyName,
        "suggestedCompanies": s.suggestedCompanies,
        "setupCompleted": s.setupCompleted,
        "isSystemManager": s.isSystemManager,
        "isAdmin": s.isAdmin,
        "roleLabel": s.roleLabel,
        "defaultCurrency": s.defaultCurrency,
        "defaultScope": s.defaultScope.rawValue,
        "teamVisibility": s.teamVisibility,
        "aiMode": s.aiMode,
        "aiProvider": s.aiProvider,
        "aiModel": s.aiModel,
        "hasServerAIKey": s.hasServerAIKey,
        "isActive": isActive
    ]
}

/// Flat JNI-friendly facade exposing `ReceiptCore`, `ReceiptQuickParser`, multi-account auth,
/// QR onboarding, and multi-currency reporting to Kotlin/Compose on Android via `swift-java`.
public enum FiBridge {
    private static func currentReceipts() -> [ReceiptRecord] {
        FiStore.shared.all()
    }

    public static func configureStorage(filePath: String) {
        FiStore.shared.configureStorage(filePath: filePath)
    }

    public static func configureStorageDir(dirPath: String) {
        FiStore.shared.configureStorageDir(dirPath: dirPath)
    }

    public static func setSSLCertFile(path: String) {
        _ = setenv("SSL_CERT_FILE", path, 1)
    }

    // MARK: - Multi-Account Auth & Team Config

    public static func isSignedIn() -> Bool {
        FiStore.shared.activeSession() != nil
    }

    public static func currentSessionJSON() -> String {
        guard let session = FiStore.shared.activeSession(),
              let data = try? JSONSerialization.data(withJSONObject: sessionDict(session, isActive: true)),
              let json = String(data: data, encoding: .utf8) else {
            return ""
        }
        return json
    }

    public static func accountsJSON() -> String {
        let state = FiStore.shared.allSessions()
        let arr = state.sessions.map { sessionDict($0, isActive: $0.accountID == state.activeID) }
        guard let data = try? JSONSerialization.data(withJSONObject: arr),
              let str = String(data: data, encoding: .utf8) else {
            return "[]"
        }
        return str
    }

    public static func switchAccount(accountID: String) -> Bool {
        FiStore.shared.switchAccount(accountID: accountID)
    }

    public static func removeAccount(accountID: String) -> Bool {
        FiStore.shared.removeAccount(accountID: accountID)
    }

    public static func restoreSession(sessionJSON: String) -> Bool {
        guard let data = sessionJSON.data(using: .utf8),
              let session = try? JSONDecoder().decode(FrappeSession.self, from: data) else {
            return false
        }
        FiStore.shared.restoreLegacySession(session)
        return true
    }

    public static func signOut() {
        FiStore.shared.signOutActive()
    }

    public static func signIn(siteURL: String, username: String, password: String) -> String {
        do {
            let session = try runBlocking {
                try await FrappeClient.login(
                    siteURL: siteURL,
                    username: username,
                    password: password,
                    deviceName: "Fi Android"
                )
            }
            FiStore.shared.activateSession(session)
            if let remote = try? runBlocking({
                try await FrappeClient(session: session, deviceName: "Fi Android").listReceipts()
            }) {
                FiStore.shared.mergeRemote(remote)
            }
            return jsonStatus(ok: true, extra: sessionDict(session, isActive: true))
        } catch {
            return jsonStatus(ok: false, extra: ["error": error.localizedDescription])
        }
    }

    public static func signInWithQR(qrPayload: String, fallbackSiteURL: String) -> String {
        do {
            let session = try runBlocking {
                try await FrappeClient.redeemQRPayload(qrPayload, fallbackSiteURL: fallbackSiteURL)
            }
            FiStore.shared.activateSession(session)
            if let remote = try? runBlocking({
                try await FrappeClient(session: session, deviceName: "Fi Android").listReceipts()
            }) {
                FiStore.shared.mergeRemote(remote)
            }
            return jsonStatus(ok: true, extra: sessionDict(session, isActive: true))
        } catch {
            return jsonStatus(ok: false, extra: ["error": error.localizedDescription])
        }
    }

    public static func refreshProfile() -> String {
        guard let session = FiStore.shared.activeSession() else {
            return jsonStatus(ok: false, extra: ["error": "Not signed in."])
        }
        do {
            let updated = try runBlocking {
                try await FrappeClient(session: session, deviceName: "Fi Android").fetchProfile()
            }
            FiStore.shared.updateSessionOnly(updated)
            return jsonStatus(ok: true, extra: sessionDict(updated, isActive: true))
        } catch {
            return jsonStatus(ok: false, extra: ["error": error.localizedDescription])
        }
    }

    public static func updateSiteConfig(
        companyName: String,
        defaultCurrency: String,
        defaultScope: String,
        teamVisibility: String,
        aiMode: String,
        aiProvider: String,
        aiModel: String,
        aiAPIKey: String
    ) -> String {
        guard let session = FiStore.shared.activeSession() else {
            return jsonStatus(ok: false, extra: ["error": "Not signed in."])
        }
        let scopeEnum: ExpenseScope = (defaultScope.lowercased() == "personal") ? .personal : .business
        do {
            let updated = try runBlocking {
                try await FrappeClient(session: session, deviceName: "Fi Android").updateSiteConfig(
                    companyName: companyName,
                    defaultCurrency: defaultCurrency,
                    defaultScope: scopeEnum,
                    teamVisibility: teamVisibility,
                    aiMode: aiMode,
                    aiProvider: aiProvider,
                    aiModel: aiModel,
                    aiAPIKey: aiAPIKey.isEmpty ? nil : aiAPIKey
                )
            }
            FiStore.shared.updateSessionOnly(updated)
            return jsonStatus(ok: true, extra: sessionDict(updated, isActive: true))
        } catch {
            return jsonStatus(ok: false, extra: ["error": error.localizedDescription])
        }
    }

    public static func createTeamInvite(email: String, fullName: String, role: String) -> String {
        guard let session = FiStore.shared.activeSession() else {
            return jsonStatus(ok: false, extra: ["error": "Not signed in."])
        }
        do {
            let link = try runBlocking {
                try await FrappeClient(session: session, deviceName: "Fi Android")
                    .createTeamInvite(email: email, fullName: fullName, role: role)
            }
            return jsonStatus(ok: true, extra: [
                "site": link.site,
                "code": link.code,
                "qrPayload": link.qrPayload,
                "user": link.user,
                "fullName": link.fullName,
                "role": link.role,
                "companyName": link.companyName,
                "expiresIn": link.expiresIn
            ])
        } catch {
            return jsonStatus(ok: false, extra: ["error": error.localizedDescription])
        }
    }

    public static func createSelfDeviceLink() -> String {
        guard let session = FiStore.shared.activeSession() else {
            return jsonStatus(ok: false, extra: ["error": "Not signed in."])
        }
        do {
            let link = try runBlocking {
                try await FrappeClient(session: session, deviceName: "Fi Android")
                    .createSelfDeviceLink()
            }
            return jsonStatus(ok: true, extra: [
                "site": link.site,
                "code": link.code,
                "qrPayload": link.qrPayload,
                "user": link.user,
                "fullName": link.fullName,
                "role": link.role,
                "companyName": link.companyName,
                "expiresIn": link.expiresIn
            ])
        } catch {
            return jsonStatus(ok: false, extra: ["error": error.localizedDescription])
        }
    }

    // MARK: - Sync

    public static func syncReceipt(index: Int64, imagePath: String) -> String {
        guard let session = FiStore.shared.activeSession() else {
            return jsonStatus(ok: false, extra: ["error": "Not signed in."])
        }
        guard let record = FiStore.shared.record(at: Int(index)) else {
            return jsonStatus(ok: false, extra: ["error": "Receipt not found."])
        }
        let imageData: Data? = imagePath.isEmpty ? nil : (try? Data(contentsOf: URL(fileURLWithPath: imagePath)))
        do {
            let remote = try runBlocking {
                try await FrappeClient(session: session, deviceName: "Fi Android")
                    .uploadReceipt(record, imageData: imageData)
            }
            var updated = record
            updated.frappeSync = remote.frappeSync
            if remote.status == .extracted || remote.status == .synced {
                var merged = remote
                if merged.ocrText == nil { merged.ocrText = record.ocrText }
                updated = merged
            }
            FiStore.shared.update(updated)
            return jsonStatus(ok: true, extra: ["remoteName": remote.frappeSync.remoteName ?? ""])
        } catch {
            return jsonStatus(ok: false, extra: ["error": error.localizedDescription])
        }
    }

    public static func syncAllPending(receiptsDirPath: String) -> String {
        guard let session = FiStore.shared.activeSession() else {
            return jsonStatus(ok: false, extra: ["error": "Not signed in."])
        }
        let targets = FiStore.shared.pendingSyncTargets()
        var synced = 0
        var lastError = ""
        let client = FrappeClient(session: session, deviceName: "Fi Android")

        for (record, _) in targets {
            let imagePath: String
            if let filename = record.asset?.filename, !filename.isEmpty, !receiptsDirPath.isEmpty {
                imagePath = URL(fileURLWithPath: receiptsDirPath).appendingPathComponent(filename).path
            } else {
                imagePath = ""
            }
            let imageData: Data? = imagePath.isEmpty ? nil : (try? Data(contentsOf: URL(fileURLWithPath: imagePath)))
            do {
                let remote = try runBlocking {
                    try await client.uploadReceipt(record, imageData: imageData)
                }
                var updated = record
                updated.frappeSync = remote.frappeSync
                if remote.status == .extracted || remote.status == .synced {
                    var merged = remote
                    if merged.ocrText == nil { merged.ocrText = record.ocrText }
                    updated = merged
                }
                FiStore.shared.update(updated)
                synced += 1
            } catch {
                lastError = error.localizedDescription
            }
        }
        if synced == 0 && !lastError.isEmpty {
            return jsonStatus(ok: false, extra: ["error": lastError, "synced": 0])
        }
        return jsonStatus(ok: true, extra: ["synced": synced, "total": targets.count])
    }

    public static func pullFromFrappe() -> String {
        guard let session = FiStore.shared.activeSession() else {
            return jsonStatus(ok: false, extra: ["error": "Not signed in."])
        }
        do {
            let remoteList = try runBlocking {
                try await FrappeClient(session: session, deviceName: "Fi Android").listReceipts()
            }
            FiStore.shared.mergeRemote(remoteList)
            return jsonStatus(ok: true, extra: ["count": remoteList.count])
        } catch {
            return jsonStatus(ok: false, extra: ["error": error.localizedDescription])
        }
    }

    public static func fetchReceiptImageBase64(index: Int64) -> String {
        guard let session = FiStore.shared.activeSession(),
              let record = FiStore.shared.record(at: Int(index)),
              let remoteName = record.frappeSync.remoteName,
              !remoteName.isEmpty else {
            return ""
        }
        let client = FrappeClient(session: session, deviceName: "Fi Android")
        guard let imageData = (try? runBlocking({ try await client.fetchReceiptImageData(remoteName: remoteName) })) ?? nil,
              !imageData.isEmpty else {
            return ""
        }
        return imageData.base64EncodedString()
    }

    // MARK: - Analytics & Multi-Currency Reporting

    public static func receiptCount() -> Int64 {
        Int64(ReceiptAnalytics.summarize(currentReceipts()).totalCount)
    }

    public static func readyForAICount() -> Int64 {
        Int64(ReceiptAnalytics.summarize(currentReceipts()).readyForAICount)
    }

    public static func pendingSyncCount() -> Int64 {
        Int64(FiStore.shared.pendingSyncTargets().count)
    }

    public static func reportJSON(period: String, scope: String, currency: String) -> String {
        let periodEnum = ReportPeriod(rawValue: period) ?? .allTime
        let trimmedScope = scope.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let scopeEnum: ExpenseScope? = (trimmedScope.isEmpty || trimmedScope == "all") ? nil : ExpenseScope(rawValue: trimmedScope)
        let curOpt: String? = {
            let trimmed = currency.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
            return (trimmed.isEmpty || trimmed == "ALL") ? nil : trimmed
        }()

        let report = ReceiptAnalytics.buildReport(currentReceipts(), period: periodEnum, scope: scopeEnum, currency: curOpt)
        let active = report.activeCurrencySummary
        let activeCur = report.activeCurrency

        let currencyPills: [[String: Any]] = report.currencySummaries.map { item in
            [
                "currency": item.currency,
                "formatted": ReceiptFormat.money(item.totalSpend, currency: item.currency),
                "count": item.receiptCount,
                "extractedCount": item.extractedCount
            ]
        }

        let categories: [[String: Any]] = active.categoryTotals.map { item in
            [
                "category": item.category,
                "count": item.count,
                "amount": item.amount,
                "formatted": ReceiptFormat.money(item.amount, currency: activeCur)
            ]
        }

        let merchants: [[String: Any]] = active.topMerchants.map { item in
            [
                "merchant": item.merchant,
                "count": item.count,
                "amount": item.amount,
                "formatted": ReceiptFormat.money(item.amount, currency: activeCur)
            ]
        }

        let payload: [String: Any] = [
            "activeCurrency": activeCur,
            "availableCurrencies": report.availableCurrencies,
            "currencyPills": currencyPills,
            "totalReceiptCount": report.totalReceiptCount,
            "extractedCount": active.extractedCount,
            "readyForAICount": report.readyForAICount,
            "totalSpend": active.totalSpend,
            "totalSpendFormatted": ReceiptFormat.money(active.totalSpend, currency: activeCur),
            "taxTotalFormatted": ReceiptFormat.money(active.taxTotal, currency: activeCur),
            "businessSpendFormatted": ReceiptFormat.money(active.businessSpend, currency: activeCur),
            "personalSpendFormatted": ReceiptFormat.money(active.personalSpend, currency: activeCur),
            "businessRatio": active.totalSpend > 0 ? active.businessRatio : 0.5,
            "categoryTotals": categories,
            "topMerchants": merchants
        ]

        guard let data = try? JSONSerialization.data(withJSONObject: payload),
              let str = String(data: data, encoding: .utf8) else {
            return "{}"
        }
        return str
    }

    public static func exportCSV(period: String, scope: String, currency: String) -> String {
        let periodEnum = ReportPeriod(rawValue: period) ?? .allTime
        let trimmedScope = scope.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let scopeEnum: ExpenseScope? = (trimmedScope.isEmpty || trimmedScope == "all") ? nil : ExpenseScope(rawValue: trimmedScope)
        let curOpt: String? = {
            let trimmed = currency.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
            return (trimmed.isEmpty || trimmed == "ALL") ? nil : trimmed
        }()
        let items = ReceiptAnalytics.filterForReport(currentReceipts(), period: periodEnum, scope: scopeEnum, currency: curOpt)
        return ReceiptExporter.csv(for: items)
    }

    public static func exportReportBundleJSON(period: String, scope: String, currency: String) -> String {
        let periodEnum = ReportPeriod(rawValue: period) ?? .allTime
        let trimmedScope = scope.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let scopeEnum: ExpenseScope? = (trimmedScope.isEmpty || trimmedScope == "all") ? nil : ExpenseScope(rawValue: trimmedScope)
        let curOpt: String? = {
            let trimmed = currency.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
            return (trimmed.isEmpty || trimmed == "ALL") ? nil : trimmed
        }()
        let all = currentReceipts()
        let report = ReceiptAnalytics.buildReport(all, period: periodEnum, scope: scopeEnum, currency: curOpt)
        let items = ReceiptAnalytics.filterForReport(all, period: periodEnum, scope: scopeEnum, currency: nil)
        return ReceiptExporter.reportJSON(report: report, receipts: items)
    }

    public static func recommendedMaxDimension() -> Int64 {
        Int64(CompressionConfig.balanced.maxDimension)
    }

    public static func recommendedTargetMaxBytes() -> Int64 {
        Int64(CompressionConfig.balanced.targetMaxBytes)
    }

    public static func scaledWidth(width: Int64, height: Int64, maxDimension: Int64) -> Int64 {
        Int64(scaledDimensions(width: Int(width), height: Int(height), maxDimension: Int(maxDimension)).width)
    }

    public static func scaledHeight(width: Int64, height: Int64, maxDimension: Int64) -> Int64 {
        Int64(scaledDimensions(width: Int(width), height: Int(height), maxDimension: Int(maxDimension)).height)
    }

    // MARK: - Capture & Edit

    public static func addCapturedReceiptWithOCRBoxes(
        documentType: String,
        scope: String,
        currency: String,
        filename: String,
        originalBytes: Int64,
        compressedBytes: Int64,
        width: Int64,
        height: Int64,
        filter: String,
        sha256: String,
        note: String,
        boxesJSON: String
    ) -> String {
        let docType = DocumentType(rawValue: documentType) ?? .receipt
        let expScope = ExpenseScope(rawValue: scope) ?? .business
        let filterMode = ImageFilterMode(rawValue: filter) ?? .documentBW
        let fallbackCur = currency.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "ZMW" : currency.uppercased()
        let session = FiStore.shared.activeSession()

        let asset = ReceiptAsset(
            filename: filename,
            mimeType: "image/jpeg",
            originalBytes: Int(originalBytes),
            compressedBytes: Int(compressedBytes),
            width: Int(width),
            height: Int(height),
            filter: filterMode,
            sha256: sha256
        )

        var record = ReceiptRecord(
            documentType: docType,
            scope: expScope,
            status: .readyForAI,
            merchant: "",
            transactionDate: Date(),
            currency: fallbackCur,
            category: "Uncategorized",
            notes: note,
            owner: session?.user,
            ownerFullName: session?.fullName,
            asset: asset,
            createdAt: Date()
        )

        let boxes: [RecognizedTextBox] = {
            guard let data = boxesJSON.data(using: .utf8),
                  let decoded = try? JSONDecoder().decode([RecognizedTextBox].self, from: data) else {
                return []
            }
            return decoded
        }()

        let parsed = ReceiptQuickParser.parse(boxes: boxes, fallbackCurrency: fallbackCur)
        ReceiptQuickParser.apply(parsed, to: &record)
        _ = FiStore.shared.prepend(record)

        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        let recObj: Any = (try? encoder.encode(record)).flatMap { try? JSONSerialization.jsonObject(with: $0) } ?? [:]

        return jsonStatus(ok: true, extra: [
            "record": recObj,
            "qualityScore": parsed.qualityScore,
            "isGoodQuality": parsed.isGoodQuality,
            "mathVerified": parsed.mathVerified
        ])
    }

    public static func updateReceiptFields(
        index: Int64,
        merchant: String,
        category: String,
        scope: String,
        totalString: String,
        taxString: String,
        currency: String,
        notes: String
    ) -> Bool {
        let expScope = ExpenseScope(rawValue: scope) ?? .business
        let total = Double(totalString.trimmingCharacters(in: .whitespaces))
        let tax = Double(taxString.trimmingCharacters(in: .whitespaces))
        return FiStore.shared.updateFields(
            at: Int(index),
            merchant: merchant,
            category: category,
            scope: expScope,
            total: total,
            taxAmount: tax,
            currency: currency,
            notes: notes
        )
    }

    public static func deleteReceipt(index: Int64, deleteRemote: Bool) -> Bool {
        guard let removed = FiStore.shared.remove(at: Int(index)) else { return false }
        if deleteRemote,
           let remoteName = removed.frappeSync.remoteName,
           !remoteName.isEmpty,
           let session = FiStore.shared.activeSession() {
            let client = FrappeClient(session: session, deviceName: "Fi Android")
            _ = try? runBlocking { try await client.deleteRemoteReceipt(remoteName: remoteName) }
        }
        return true
    }

    public static func toggleScope(index: Int64) -> Bool {
        FiStore.shared.toggleScope(at: Int(index))
    }

    public static func sampleMCPJSON(index: Int64) -> String {
        guard let record = FiStore.shared.record(at: Int(index)) else { return "{}" }
        return record.mcpJSONString()
    }

    public static func receiptsJSON() -> String {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        guard let data = try? encoder.encode(currentReceipts()),
              let json = String(data: data, encoding: .utf8) else {
            return "[]"
        }
        return json
    }
}
