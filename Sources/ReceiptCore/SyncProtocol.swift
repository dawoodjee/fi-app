import Foundation

/// Configuration for connecting `Fi` to the Frappe v16 `fi` app (e.g. `https://fi.bantoo.app`).
public struct FrappeServerConfig: Codable, Hashable, Sendable {
    public var baseURLString: String
    public var defaultDocType: String
    public var autoUploadOnWiFiOnly: Bool

    public init(
        baseURLString: String = "https://fi.bantoo.app",
        defaultDocType: String = "Fi Receipt",
        autoUploadOnWiFiOnly: Bool = false
    ) {
        self.baseURLString = baseURLString
        self.defaultDocType = defaultDocType
        self.autoUploadOnWiFiOnly = autoUploadOnWiFiOnly
    }

    public var isConfigured: Bool {
        !baseURLString.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
}

/// Platform-agnostic sync contract implemented by `FrappeClient`.
public protocol ReceiptSyncClient: Sendable {
    func upload(receipt: ReceiptRecord, imageData: Data) async throws -> FrappeSyncMeta
    func fetchPending() async throws -> [ReceiptRecord]
}

/// Offline preview stub used when not signed in to a Frappe server yet.
public struct PreviewSyncClient: ReceiptSyncClient {
    public init() {}

    public func upload(receipt: ReceiptRecord, imageData: Data) async throws -> FrappeSyncMeta {
        FrappeSyncMeta(
            remoteDocType: "Fi Receipt",
            remoteName: "PREVIEW-\(String(receipt.id.uuidString.prefix(6)))",
            syncedAt: Date()
        )
    }

    public func fetchPending() async throws -> [ReceiptRecord] {
        []
    }
}
