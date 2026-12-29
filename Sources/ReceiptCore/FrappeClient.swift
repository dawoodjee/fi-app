import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Authenticated session against a Frappe site running the `fi` app.
/// Supports multiple accounts/sites, Frappe roles, company setup suggestions, and team AI routing config.
public struct FrappeSession: Codable, Hashable, Sendable, Identifiable {
    public var siteURL: String
    public var user: String
    public var fullName: String
    public var apiKey: String
    public var apiSecret: String
    public var companyName: String
    public var workspaceStage: WorkspaceStage
    public var suggestedCompanies: [String]
    public var setupCompleted: Bool
    public var roles: [String]
    public var isSystemManager: Bool
    public var isAdmin: Bool
    public var defaultCurrency: String
    public var defaultScope: ExpenseScope
    public var teamVisibility: String
    public var aiMode: String
    public var aiProvider: String
    public var aiModel: String
    public var hasServerAIKey: Bool
    public var erpnextURL: String
    public var erpnextCompany: String
    public var hasERPNextCredentials: Bool
    public var categories: [String]
    public var budgets: [String: CurrencyBudget]
    public var vendorRules: [VendorRule]
    public var userCaps: [String: Double]

    public var id: String { accountID }

    public var accountID: String {
        "\(siteURL.lowercased())|\(user.lowercased())"
    }

    public var displayCompanyName: String {
        let trimmed = companyName.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmed.isEmpty { return trimmed }
        return FrappeClient.humanizedCompanyName(from: siteURL)
    }

    public var roleLabel: String {
        if isSystemManager { return "Admin" }
        if isAdmin { return "Manager" }
        return "Member"
    }

    public init(
        siteURL: String = "https://fi.bantoo.app",
        user: String,
        fullName: String,
        apiKey: String,
        apiSecret: String,
        companyName: String = "",
        workspaceStage: WorkspaceStage = .pilot,
        suggestedCompanies: [String] = [],
        setupCompleted: Bool = false,
        roles: [String] = [],
        isSystemManager: Bool = false,
        isAdmin: Bool = false,
        defaultCurrency: String = "ZMW",
        defaultScope: ExpenseScope = .business,
        teamVisibility: String = "own_only",
        aiMode: String = "shared_mcp",
        aiProvider: String = "gemini",
        aiModel: String = "gemini-2.5-flash",
        hasServerAIKey: Bool = false,
        erpnextURL: String = "",
        erpnextCompany: String = "",
        hasERPNextCredentials: Bool = false,
        categories: [String] = ReceiptCategories.all,
        budgets: [String: CurrencyBudget] = [:],
        vendorRules: [VendorRule] = [],
        userCaps: [String: Double] = [:]
    ) {
        self.siteURL = FrappeClient.normalizeSiteURL(siteURL)
        self.user = user
        self.fullName = fullName
        self.apiKey = apiKey
        self.apiSecret = apiSecret
        self.companyName = companyName
        self.workspaceStage = workspaceStage
        self.suggestedCompanies = suggestedCompanies
        self.setupCompleted = setupCompleted
        self.roles = roles
        self.isSystemManager = isSystemManager
        self.isAdmin = isAdmin || isSystemManager
        self.defaultCurrency = defaultCurrency.uppercased()
        self.defaultScope = defaultScope
        self.teamVisibility = teamVisibility
        self.aiMode = aiMode
        self.aiProvider = aiProvider
        self.aiModel = aiModel
        self.hasServerAIKey = hasServerAIKey
        self.erpnextURL = erpnextURL
        self.erpnextCompany = erpnextCompany
        self.hasERPNextCredentials = hasERPNextCredentials
        self.categories = categories.isEmpty ? ReceiptCategories.all : categories
        self.budgets = budgets
        self.vendorRules = vendorRules
        self.userCaps = userCaps
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let rawSite = try c.decodeIfPresent(String.self, forKey: .siteURL) ?? "https://fi.bantoo.app"
        self.siteURL = FrappeClient.normalizeSiteURL(rawSite)
        self.user = try c.decode(String.self, forKey: .user)
        self.fullName = try c.decodeIfPresent(String.self, forKey: .fullName) ?? self.user
        self.apiKey = try c.decode(String.self, forKey: .apiKey)
        self.apiSecret = try c.decode(String.self, forKey: .apiSecret)
        self.companyName = try c.decodeIfPresent(String.self, forKey: .companyName) ?? ""
        self.workspaceStage = try c.decodeIfPresent(WorkspaceStage.self, forKey: .workspaceStage) ?? .pilot
        self.suggestedCompanies = try c.decodeIfPresent([String].self, forKey: .suggestedCompanies) ?? []
        self.setupCompleted = try c.decodeIfPresent(Bool.self, forKey: .setupCompleted) ?? false
        self.roles = try c.decodeIfPresent([String].self, forKey: .roles) ?? []
        let sysMgr = try c.decodeIfPresent(Bool.self, forKey: .isSystemManager) ?? self.roles.contains("System Manager")
        self.isSystemManager = sysMgr
        let adm = try c.decodeIfPresent(Bool.self, forKey: .isAdmin) ?? (sysMgr || self.roles.contains("Accounts Manager"))
        self.isAdmin = adm
        self.defaultCurrency = (try c.decodeIfPresent(String.self, forKey: .defaultCurrency) ?? "ZMW").uppercased()
        self.defaultScope = try c.decodeIfPresent(ExpenseScope.self, forKey: .defaultScope) ?? .business
        self.teamVisibility = try c.decodeIfPresent(String.self, forKey: .teamVisibility) ?? "own_only"
        self.aiMode = try c.decodeIfPresent(String.self, forKey: .aiMode) ?? "shared_mcp"
        self.aiProvider = try c.decodeIfPresent(String.self, forKey: .aiProvider) ?? "gemini"
        self.aiModel = try c.decodeIfPresent(String.self, forKey: .aiModel) ?? "gemini-2.5-flash"
        self.hasServerAIKey = try c.decodeIfPresent(Bool.self, forKey: .hasServerAIKey) ?? false
        self.erpnextURL = try c.decodeIfPresent(String.self, forKey: .erpnextURL) ?? ""
        self.erpnextCompany = try c.decodeIfPresent(String.self, forKey: .erpnextCompany) ?? ""
        self.hasERPNextCredentials = try c.decodeIfPresent(Bool.self, forKey: .hasERPNextCredentials) ?? false
        let decodedCats = try c.decodeIfPresent([String].self, forKey: .categories) ?? []
        self.categories = decodedCats.isEmpty ? ReceiptCategories.all : decodedCats
        self.budgets = try c.decodeIfPresent([String: CurrencyBudget].self, forKey: .budgets) ?? [:]
        self.vendorRules = try c.decodeIfPresent([VendorRule].self, forKey: .vendorRules) ?? []
        self.userCaps = try c.decodeIfPresent([String: Double].self, forKey: .userCaps) ?? [:]
    }

    public var authorizationHeader: String {
        "token \(apiKey):\(apiSecret)"
    }
}

/// One-time QR pairing / team invite returned by Frappe.
public struct TeamInviteLink: Codable, Hashable, Sendable {
    public var site: String
    public var code: String
    public var qrPayload: String
    public var user: String
    public var fullName: String
    public var role: String
    public var companyName: String
    public var expiresIn: Int

    public init(
        site: String,
        code: String,
        qrPayload: String,
        user: String,
        fullName: String,
        role: String,
        companyName: String,
        expiresIn: Int
    ) {
        self.site = site
        self.code = code
        self.qrPayload = qrPayload
        self.user = user
        self.fullName = fullName
        self.role = role
        self.companyName = companyName
        self.expiresIn = expiresIn
    }
}

/// Errors surfaced by `FrappeClient`.
public enum FrappeClientError: LocalizedError, Sendable {
    case invalidURL(String)
    case httpError(statusCode: Int, message: String)
    case invalidResponse

    public var errorDescription: String? {
        switch self {
        case .invalidURL(let url):
            return "Invalid site address: \(url)"
        case .httpError(let code, let message):
            return message.isEmpty ? "Server error (HTTP \(code))" : message
        case .invalidResponse:
            return "Unexpected response from server."
        }
    }
}

/// Pure-Swift Frappe v16 client (`fi.api.*`) shared across iOS, iPadOS, macOS, and Android (`FoundationNetworking`).
public struct FrappeClient: ReceiptSyncClient, Sendable {
    public let session: FrappeSession
    public let deviceName: String

    public init(session: FrappeSession, deviceName: String = "Fi Mobile") {
        self.session = session
        self.deviceName = deviceName
    }

    public static func normalizeSiteURL(_ raw: String) -> String {
        var trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty {
            return "https://fi.bantoo.app"
        }
        if !trimmed.lowercased().hasPrefix("http://") && !trimmed.lowercased().hasPrefix("https://") {
            trimmed = "https://\(trimmed)"
        }
        while trimmed.hasSuffix("/") {
            trimmed.removeLast()
        }
        return trimmed
    }

    public static func humanizedCompanyName(from siteURL: String) -> String {
        guard let url = URL(string: normalizeSiteURL(siteURL)),
              let host = url.host?.lowercased(), !host.isEmpty else {
            return "Workspace"
        }
        var parts = host.split(separator: ".").map(String.init)
        while parts.count > 1 && ["fi", "app", "erp", "www", "receipts", "portal"].contains(parts[0]) {
            parts.removeFirst()
        }
        while parts.count > 1 && ["app", "com", "org", "net", "co", "zm", "io", "casa", "uk", "za"].contains(parts.last!) {
            parts.removeLast()
        }
        let stem = parts.first ?? host
        return stem
            .replacingOccurrences(of: "-", with: " ")
            .replacingOccurrences(of: "_", with: " ")
            .split(separator: " ")
            .map { $0.prefix(1).uppercased() + $0.dropFirst() }
            .joined(separator: " ")
    }

    /// Parses a scanned QR string or pasted pairing link into `(siteURL, code)`.
    /// Supports `fi://link?site=...&code=...`, `https://...?code=...`, JSON `{"site":...,"code":...}`, or a raw code.
    public static func parseDeviceLinkPayload(
        _ raw: String,
        fallbackSiteURL: String = "https://fi.bantoo.app"
    ) -> (siteURL: String, code: String)? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }

        // 1. JSON format
        if trimmed.hasPrefix("{"),
           let data = trimmed.data(using: .utf8),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let code = (obj["code"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines),
           !code.isEmpty {
            let site = (obj["site"] as? String) ?? (obj["site_url"] as? String) ?? fallbackSiteURL
            return (normalizeSiteURL(site), code)
        }

        // 2. URL format (`fi://link?site=...&code=...` or `https://site/...?code=...`)
        if let comps = URLComponents(string: trimmed),
           let queryItems = comps.queryItems,
           let code = queryItems.first(where: { $0.name == "code" })?.value?.trimmingCharacters(in: .whitespacesAndNewlines),
           !code.isEmpty {
            if let siteParam = queryItems.first(where: { $0.name == "site" })?.value, !siteParam.isEmpty {
                return (normalizeSiteURL(siteParam), code)
            }
            if let scheme = comps.scheme?.lowercased(), (scheme == "http" || scheme == "https"),
               let host = comps.host, !host.isEmpty {
                let port = comps.port.map { ":\($0)" } ?? ""
                return (normalizeSiteURL("\(scheme)://\(host)\(port)"), code)
            }
            return (normalizeSiteURL(fallbackSiteURL), code)
        }

        // 3. Bare pairing code (never accept broken JSON or URLs as bare codes)
        if !trimmed.contains(" ") && !trimmed.hasPrefix("{") && !trimmed.contains("://") && trimmed.count >= 8 {
            return (normalizeSiteURL(fallbackSiteURL), trimmed)
        }
        return nil
    }

    // MARK: - Auth & Profile

    public static func mergeVendors(
        session: FrappeSession,
        sourceMerchants: [String],
        targetMerchant: String
    ) async throws -> Int {
        let data = try await performJSONRequest(
            urlString: "\(session.siteURL)/api/method/fi.api.merge_vendors",
            method: "POST",
            authHeader: session.authorizationHeader,
            jsonObject: [
                "source_merchants_json": (try? String(data: JSONSerialization.data(withJSONObject: sourceMerchants), encoding: .utf8)) ?? "[]",
                "target_merchant": targetMerchant.trimmingCharacters(in: .whitespacesAndNewlines)
            ]
        )
        let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any]
        let msg = obj?["message"] as? [String: Any]
        return msg?["updated"] as? Int ?? 0
    }

    public static func login(
        siteURL: String = "https://fi.bantoo.app",
        username: String,
        password: String,
        deviceName: String = "Fi Mobile"
    ) async throws -> FrappeSession {
        let base = normalizeSiteURL(siteURL)
        let body: [String: String] = [
            "usr": username.trimmingCharacters(in: .whitespacesAndNewlines),
            "pwd": password,
            "device": deviceName
        ]
        let data = try await performJSONRequest(
            urlString: "\(base)/api/method/fi.api.login",
            method: "POST",
            authHeader: nil,
            jsonObject: body
        )
        let envelope = try makeDecoder().decode(Envelope<ProfilePayload>.self, from: data)
        return envelope.message.toSession(
            fallbackSite: base,
            fallbackAPIKey: "",
            fallbackAPISecret: ""
        )
    }

    public static func redeemDeviceLink(
        siteURL: String,
        code: String
    ) async throws -> FrappeSession {
        let base = normalizeSiteURL(siteURL)
        let data = try await performJSONRequest(
            urlString: "\(base)/api/method/fi.api.redeem_device_link",
            method: "POST",
            authHeader: nil,
            jsonObject: ["code": code.trimmingCharacters(in: .whitespacesAndNewlines)]
        )
        let envelope = try makeDecoder().decode(Envelope<ProfilePayload>.self, from: data)
        return envelope.message.toSession(
            fallbackSite: base,
            fallbackAPIKey: "",
            fallbackAPISecret: ""
        )
    }

    public static func redeemQRPayload(
        _ raw: String,
        fallbackSiteURL: String = "https://fi.bantoo.app"
    ) async throws -> FrappeSession {
        guard let parsed = parseDeviceLinkPayload(raw, fallbackSiteURL: fallbackSiteURL) else {
            throw FrappeClientError.httpError(statusCode: 400, message: "That QR code isn't a valid Fi invite.")
        }
        return try await redeemDeviceLink(siteURL: parsed.siteURL, code: parsed.code)
    }

    public func fetchProfile() async throws -> FrappeSession {
        let data = try await Self.performJSONRequest(
            urlString: "\(session.siteURL)/api/method/fi.api.me",
            method: "GET",
            authHeader: session.authorizationHeader,
            jsonObject: nil
        )
        let envelope = try Self.makeDecoder().decode(Envelope<ProfilePayload>.self, from: data)
        return envelope.message.toSession(
            fallbackSite: session.siteURL,
            fallbackAPIKey: session.apiKey,
            fallbackAPISecret: session.apiSecret
        )
    }

    public func updateSiteConfig(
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
        erpnextAPISecret: String? = nil,
        categories: [String]? = nil,
        budgets: [String: CurrencyBudget]? = nil
    ) async throws -> FrappeSession {
        var body: [String: String] = [
            "company_name": companyName.trimmingCharacters(in: .whitespacesAndNewlines),
            "default_currency": defaultCurrency.trimmingCharacters(in: .whitespacesAndNewlines).uppercased(),
            "default_scope": defaultScope.rawValue,
            "team_visibility": teamVisibility,
            "ai_mode": aiMode,
            "ai_provider": aiProvider,
            "ai_model": aiModel
        ]
        if let workspaceStage {
            body["workspace_stage"] = workspaceStage.rawValue
        }
        if let aiAPIKey, !aiAPIKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            body["ai_api_key"] = aiAPIKey.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        if let erpnextURL {
            body["erpnext_url"] = erpnextURL.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        if let erpnextCompany {
            body["erpnext_company"] = erpnextCompany.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        if let erpnextAPIKey, !erpnextAPIKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            body["erpnext_api_key"] = erpnextAPIKey.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        if let erpnextAPISecret, !erpnextAPISecret.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            body["erpnext_api_secret"] = erpnextAPISecret.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        if let categories, let data = try? JSONEncoder().encode(categories), let str = String(data: data, encoding: .utf8) {
            body["categories_json"] = str
        }
        if let budgets, let data = try? JSONEncoder().encode(budgets), let str = String(data: data, encoding: .utf8) {
            body["budgets_json"] = str
        }
        let data = try await Self.performJSONRequest(
            urlString: "\(session.siteURL)/api/method/fi.api.update_site_config",
            method: "POST",
            authHeader: session.authorizationHeader,
            jsonObject: body
        )
        let envelope = try Self.makeDecoder().decode(Envelope<ProfilePayload>.self, from: data)
        return envelope.message.toSession(
            fallbackSite: session.siteURL,
            fallbackAPIKey: session.apiKey,
            fallbackAPISecret: session.apiSecret
        )
    }

    public func saveBudgetsAndCategories(
        categories: [String]? = nil,
        budgets: [String: CurrencyBudget]? = nil
    ) async throws -> FrappeSession {
        var body: [String: String] = [:]
        if let categories, let data = try? JSONEncoder().encode(categories), let str = String(data: data, encoding: .utf8) {
            body["categories_json"] = str
        }
        if let budgets, let data = try? JSONEncoder().encode(budgets), let str = String(data: data, encoding: .utf8) {
            body["budgets_json"] = str
        }
        let data = try await Self.performJSONRequest(
            urlString: "\(session.siteURL)/api/method/fi.api.save_budgets_and_categories",
            method: "POST",
            authHeader: session.authorizationHeader,
            jsonObject: body
        )
        let envelope = try Self.makeDecoder().decode(Envelope<ProfilePayload>.self, from: data)
        return envelope.message.toSession(
            fallbackSite: session.siteURL,
            fallbackAPIKey: session.apiKey,
            fallbackAPISecret: session.apiSecret
        )
    }

    public func recordCorrection(
        rawMerchant: String,
        corrected: ReceiptRecord
    ) async throws -> [VendorRule] {
        let body: [String: String] = [
            "raw_merchant": rawMerchant,
            "corrected_merchant": corrected.merchant,
            "category": corrected.category,
            "scope": corrected.scope.rawValue,
            "currency": corrected.currency,
            "ocr_snippet": String((corrected.ocrText ?? "").prefix(240)),
            "receipt_id": corrected.id.uuidString
        ]
        let data = try await Self.performJSONRequest(
            urlString: "\(session.siteURL)/api/method/fi.api.record_correction",
            method: "POST",
            authHeader: session.authorizationHeader,
            jsonObject: body
        )
        struct Resp: Decodable { let vendor_rules: [VendorRule]? }
        let envelope = try Self.makeDecoder().decode(Envelope<Resp>.self, from: data)
        return envelope.message.vendor_rules ?? []
    }

    public func createTeamInvite(
        email: String,
        fullName: String,
        role: String
    ) async throws -> TeamInviteLink {
        let data = try await Self.performJSONRequest(
            urlString: "\(session.siteURL)/api/method/fi.api.create_team_invite",
            method: "POST",
            authHeader: session.authorizationHeader,
            jsonObject: [
                "email": email.trimmingCharacters(in: .whitespacesAndNewlines),
                "full_name": fullName.trimmingCharacters(in: .whitespacesAndNewlines),
                "role": role
            ]
        )
        let envelope = try Self.makeDecoder().decode(Envelope<InvitePayload>.self, from: data)
        return envelope.message.toLink()
    }

    public func createSelfDeviceLink() async throws -> TeamInviteLink {
        let data = try await Self.performJSONRequest(
            urlString: "\(session.siteURL)/api/method/fi.api.create_device_link",
            method: "POST",
            authHeader: session.authorizationHeader,
            jsonObject: [:]
        )
        let envelope = try Self.makeDecoder().decode(Envelope<InvitePayload>.self, from: data)
        return envelope.message.toLink()
    }

    // MARK: - Receipts

    public func uploadReceipt(_ receipt: ReceiptRecord, imageData: Data?) async throws -> ReceiptRecord {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        let payloadData = try encoder.encode(receipt)
        guard let payloadString = String(data: payloadData, encoding: .utf8) else {
            throw FrappeClientError.invalidResponse
        }

        var body: [String: String] = [
            "payload": payloadString,
            "device": deviceName
        ]
        if let imageData, !imageData.isEmpty {
            body["image_base64"] = imageData.base64EncodedString()
        }

        let data = try await Self.performJSONRequest(
            urlString: "\(session.siteURL)/api/method/fi.api.upload_receipt",
            method: "POST",
            authHeader: session.authorizationHeader,
            jsonObject: body
        )
        let envelope = try Self.makeDecoder().decode(Envelope<ReceiptRecord>.self, from: data)
        return envelope.message
    }

    public func listReceipts(status: ReceiptStatus? = nil, limit: Int = 100) async throws -> [ReceiptRecord] {
        var components = URLComponents(string: "\(session.siteURL)/api/method/fi.api.list_receipts")
        var items: [URLQueryItem] = [URLQueryItem(name: "limit", value: "\(limit)")]
        if let status {
            items.append(URLQueryItem(name: "status", value: status.rawValue))
        }
        components?.queryItems = items
        guard let urlString = components?.url?.absoluteString else {
            throw FrappeClientError.invalidURL(session.siteURL)
        }

        let data = try await Self.performJSONRequest(
            urlString: urlString,
            method: "GET",
            authHeader: session.authorizationHeader,
            jsonObject: nil
        )
        let envelope = try Self.makeDecoder().decode(Envelope<[ReceiptRecord]>.self, from: data)
        return envelope.message
    }

    public func fetchReceiptImageData(remoteName: String) async throws -> Data? {
        var components = URLComponents(string: "\(session.siteURL)/api/method/fi.api.get_receipt")
        components?.queryItems = [
            URLQueryItem(name: "name", value: remoteName),
            URLQueryItem(name: "include_image", value: "1")
        ]
        guard let urlString = components?.url?.absoluteString else {
            throw FrappeClientError.invalidURL(session.siteURL)
        }
        let data = try await Self.performJSONRequest(
            urlString: urlString,
            method: "GET",
            authHeader: session.authorizationHeader,
            jsonObject: nil
        )
        let envelope = try Self.makeDecoder().decode(Envelope<ReceiptImagePayload>.self, from: data)
        guard let b64 = envelope.message.imageBase64, !b64.isEmpty else {
            return nil
        }
        return Data(base64Encoded: b64, options: .ignoreUnknownCharacters)
    }

    public func testERPNextConnection() async throws -> (url: String, user: String) {
        let data = try await Self.performJSONRequest(
            urlString: "\(session.siteURL)/api/method/fi.api.test_erpnext_connection",
            method: "POST",
            authHeader: session.authorizationHeader,
            jsonObject: [:]
        )
        struct Resp: Decodable {
            let erpnext_url: String?
            let user: String?
        }
        let env = try Self.makeDecoder().decode(Envelope<Resp>.self, from: data)
        return (env.message.erpnext_url ?? session.erpnextURL, env.message.user ?? "")
    }

    public func setApprovalStatus(remoteNames: [String], status: ApprovalStatus) async throws {
        guard !remoteNames.isEmpty else { return }
        let namesData = try JSONEncoder().encode(remoteNames)
        let namesJSON = String(data: namesData, encoding: .utf8) ?? "[]"
        _ = try await Self.performJSONRequest(
            urlString: "\(session.siteURL)/api/method/fi.api.set_approval_status",
            method: "POST",
            authHeader: session.authorizationHeader,
            jsonObject: [
                "names_json": namesJSON,
                "approval_status": status.rawValue
            ]
        )
    }

    public func deleteRemoteReceipt(remoteName: String) async throws {
        _ = try await Self.performJSONRequest(
            urlString: "\(session.siteURL)/api/method/fi.api.delete_receipt",
            method: "POST",
            authHeader: session.authorizationHeader,
            jsonObject: ["name": remoteName]
        )
    }

    // MARK: - ReceiptSyncClient Conformance

    public func upload(receipt: ReceiptRecord, imageData: Data) async throws -> FrappeSyncMeta {
        let remote = try await uploadReceipt(receipt, imageData: imageData.isEmpty ? nil : imageData)
        return remote.frappeSync
    }

    public func fetchPending() async throws -> [ReceiptRecord] {
        try await listReceipts()
    }

    // MARK: - Networking Helpers

    private struct Envelope<T: Decodable>: Decodable {
        let message: T
    }

    private struct ReceiptImagePayload: Decodable {
        let imageBase64: String?
    }

    private struct InvitePayload: Decodable {
        let site: String
        let code: String
        let qr_payload: String?
        let user: String?
        let full_name: String?
        let role: String?
        let company_name: String?
        let expires_in: Int?

        func toLink() -> TeamInviteLink {
            let encoded = site.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? site
            return TeamInviteLink(
                site: site,
                code: code,
                qrPayload: qr_payload ?? "fi://link?site=\(encoded)&code=\(code)",
                user: user ?? "",
                fullName: full_name ?? user ?? "",
                role: role ?? "user",
                companyName: company_name ?? FrappeClient.humanizedCompanyName(from: site),
                expiresIn: expires_in ?? 600
            )
        }
    }

    private struct ProfilePayload: Decodable {
        let user: String
        let full_name: String
        let site: String?
        let api_key: String?
        let api_secret: String?
        let roles: [String]?
        let is_system_manager: Bool?
        let is_admin: Bool?
        let company_name: String?
        let workspace_stage: String?
        let suggested_companies: [String]?
        let setup_completed: Bool?
        let default_currency: String?
        let default_scope: String?
        let team_visibility: String?
        let ai_mode: String?
        let ai_provider: String?
        let ai_model: String?
        let has_server_ai_key: Bool?
        let erpnext_url: String?
        let erpnext_company: String?
        let has_erpnext_credentials: Bool?
        let categories: [String]?
        let budgets: [String: CurrencyBudget]?
        let vendor_rules: [VendorRule]?
        let user_caps: [String: Double]?

        func toSession(fallbackSite: String, fallbackAPIKey: String, fallbackAPISecret: String) -> FrappeSession {
            let resolvedRoles = roles ?? []
            let sysMgr = is_system_manager ?? resolvedRoles.contains("System Manager")
            let adm = is_admin ?? (sysMgr || resolvedRoles.contains("Accounts Manager"))
            let scopeVal: ExpenseScope = (default_scope?.lowercased() == "personal") ? .personal : .business
            let stageVal: WorkspaceStage = (workspace_stage?.lowercased() == "live") ? .live : .pilot
            return FrappeSession(
                siteURL: site ?? fallbackSite,
                user: user,
                fullName: full_name,
                apiKey: api_key ?? fallbackAPIKey,
                apiSecret: api_secret ?? fallbackAPISecret,
                companyName: company_name ?? "",
                workspaceStage: stageVal,
                suggestedCompanies: suggested_companies ?? [],
                setupCompleted: setup_completed ?? false,
                roles: resolvedRoles,
                isSystemManager: sysMgr,
                isAdmin: adm,
                defaultCurrency: default_currency ?? "ZMW",
                defaultScope: scopeVal,
                teamVisibility: team_visibility ?? "own_only",
                aiMode: ai_mode ?? "shared_mcp",
                aiProvider: ai_provider ?? "gemini",
                aiModel: ai_model ?? "gemini-2.5-flash",
                hasServerAIKey: has_server_ai_key ?? false,
                erpnextURL: erpnext_url ?? "",
                erpnextCompany: erpnext_company ?? "",
                hasERPNextCredentials: has_erpnext_credentials ?? false,
                categories: (categories?.isEmpty == false) ? categories! : ReceiptCategories.all,
                budgets: budgets ?? [:],
                vendorRules: vendor_rules ?? [],
                userCaps: user_caps ?? [:]
            )
        }
    }

    private static func makeDecoder() -> JSONDecoder {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        return decoder
    }

    private static func performJSONRequest(
        urlString: String,
        method: String,
        authHeader: String?,
        jsonObject: [String: String]?
    ) async throws -> Data {
        guard let url = URL(string: urlString) else {
            throw FrappeClientError.invalidURL(urlString)
        }

        var request = URLRequest(url: url)
        request.httpMethod = method
        request.timeoutInterval = 30
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        // Prevent libcurl on Android/Linux FoundationNetworking from sending `Expect: 100-continue` (HTTP 417 on gunicorn).
        request.setValue("", forHTTPHeaderField: "Expect")

        if let authHeader {
            request.setValue(authHeader, forHTTPHeaderField: "Authorization")
        }

        if let jsonObject {
            request.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
            request.httpBody = try JSONSerialization.data(withJSONObject: jsonObject, options: [])
        }

        let (data, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw FrappeClientError.invalidResponse
        }

        guard (200...299).contains(http.statusCode) else {
            let errMsg = extractErrorMessage(from: data) ?? "HTTP \(http.statusCode)"
            throw FrappeClientError.httpError(statusCode: http.statusCode, message: errMsg)
        }
        return data
    }

    private static func extractErrorMessage(from data: Data) -> String? {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return nil
        }
        if let serverMsgs = obj["_server_messages"] as? String,
           let arrData = serverMsgs.data(using: .utf8),
           let arr = try? JSONSerialization.jsonObject(with: arrData) as? [String],
           let first = arr.first,
           let firstData = first.data(using: .utf8),
           let inner = try? JSONSerialization.jsonObject(with: firstData) as? [String: Any],
           let msg = inner["message"] as? String {
            return msg
        }
        if let excType = obj["exc_type"] as? String, excType == "AuthenticationError" {
            return "Invalid email or password."
        }
        if let message = obj["message"] as? String {
            return message
        }
        if let exception = obj["exception"] as? String {
            return exception
        }
        return nil
    }
}
