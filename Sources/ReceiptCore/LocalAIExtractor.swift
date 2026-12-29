import Foundation

/// Country-aware tax compliance presets for automatic Tax ID / TPIN extraction & VAT validation.
public enum TaxCountryPreset: String, Codable, CaseIterable, Identifiable, Sendable {
    case zm = "ZM"
    case za = "ZA"
    case ke = "KE"
    case gb = "GB"
    case us = "US"
    case none = "NONE"

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .zm: "Zambia · ZRA (16%)"
        case .za: "South Africa · SARS (15%)"
        case .ke: "Kenya · KRA (16%)"
        case .gb: "UK · HMRC (20%)"
        case .us: "US · Sales Tax"
        case .none: "None / Custom"
        }
    }

    public var vatRatePercent: Double {
        switch self {
        case .zm, .ke: 16.0
        case .za: 15.0
        case .gb: 20.0
        case .us, .none: 0.0
        }
    }

    public var taxIdLabel: String {
        switch self {
        case .zm: "TPIN"
        case .za: "VAT Reg"
        case .ke: "KRA PIN"
        case .gb: "VAT No"
        case .us: "EIN"
        case .none: "Tax ID"
        }
    }

    public func extractTaxId(from ocrText: String) -> String? {
        guard !ocrText.isEmpty else { return nil }
        let patterns: [String]
        switch self {
        case .zm:
            patterns = [#"(?i)\b(?:TPIN|T\.?P\.?I\.?N\.?)\s*[:#\-]?\s*(\d{10})\b"#, #"(?i)\b(?:TAX\s*ID|TIN|VAT\s*NO)\s*[:#\-]?\s*([A-Z0-9\-]{6,15})\b"#]
        case .za:
            patterns = [#"(?i)\b(?:VAT(?:\s*NO|\s*REG)?)\s*[:#\-]?\s*(\d{10})\b"#, #"(?i)\b(?:TAX\s*ID|TIN)\s*[:#\-]?\s*([A-Z0-9\-]{6,15})\b"#]
        case .ke:
            patterns = [#"(?i)\b(?:PIN|KRA)\s*[:#\-]?\s*([AP]\d{9}[A-Z])\b"#, #"(?i)\b(?:TAX\s*ID|TIN)\s*[:#\-]?\s*([A-Z0-9\-]{6,15})\b"#]
        case .gb:
            patterns = [#"(?i)\b(GB\s?\d{9})\b"#, #"(?i)\b(?:VAT\s*NO|TAX\s*ID)\s*[:#\-]?\s*([A-Z0-9\-]{6,15})\b"#]
        case .us, .none:
            patterns = [#"(?i)\b(?:TAX\s*ID|TIN|VAT\s*NO|EIN)\s*[:#\-]?\s*([A-Z0-9\-]{6,15})\b"#]
        }
        for pat in patterns {
            if let regex = try? NSRegularExpression(pattern: pat),
               let match = regex.firstMatch(in: ocrText, range: NSRange(ocrText.startIndex..., in: ocrText)),
               match.numberOfRanges >= 2,
               let range = Range(match.range(at: 1), in: ocrText) {
                return ocrText[range].replacingOccurrences(of: " ", with: "").uppercased()
            }
        }
        return nil
    }

    public func validateTax(subtotal: Double?, tax: Double?, total: Double?) -> Bool {
        guard vatRatePercent > 0, let tax, tax > 0 else { return true }
        let base = subtotal ?? total.map { $0 - tax }
        guard let b = base, b > 0 else { return true }
        let rate = (tax / b) * 100.0
        return abs(rate - vatRatePercent) <= 2.5
    }
}

public struct OnDeviceModelSpec: Identifiable, Codable, Equatable, Sendable {
    public let id: String
    public let name: String
    public let filename: String
    public let sizeMB: Int
    public let downloadURL: URL
    public let note: String

    public static let catalog: [OnDeviceModelSpec] = [
        OnDeviceModelSpec(
            id: "smollm2-360m-q4",
            name: "SmolLM2 360M (Q4_K_M)",
            filename: "smollm2-360m-instruct-q4_k_m.gguf",
            sizeMB: 270,
            downloadURL: URL(string: "https://huggingface.co/HuggingFaceTB/SmolLM2-360M-Instruct-GGUF/resolve/main/smollm2-360m-instruct-q4_k_m.gguf")!,
            note: "Fastest · ideal for low-storage phones"
        ),
        OnDeviceModelSpec(
            id: "qwen2.5-0.5b-q4",
            name: "Qwen 2.5 0.5B (Q4_K_M)",
            filename: "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            sizeMB: 490,
            downloadURL: URL(string: "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf")!,
            note: "Recommended balance for invoices"
        ),
        OnDeviceModelSpec(
            id: "llama-3.2-1b-q4",
            name: "Llama 3.2 1B (Q4_K_M)",
            filename: "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            sizeMB: 810,
            downloadURL: URL(string: "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf")!,
            note: "Highest accuracy for complex tables"
        )
    ]
}

public struct ModelDownloadProgress: Sendable, Equatable {
    public let bytesReceived: Int64
    public let totalBytes: Int64
    public let fraction: Double
    public let statusMessage: String?

    public init(bytesReceived: Int64, totalBytes: Int64, fraction: Double, statusMessage: String? = nil) {
        self.bytesReceived = bytesReceived
        self.totalBytes = totalBytes
        self.fraction = fraction
        self.statusMessage = statusMessage
    }
}

public enum OnDeviceModelManager {
    public static var modelsDirectory: URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        let dir = base.appendingPathComponent("Fi/models", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    public static func fileURL(for spec: OnDeviceModelSpec) -> URL {
        modelsDirectory.appendingPathComponent(spec.filename)
    }

    public static func partURL(for spec: OnDeviceModelSpec) -> URL {
        fileURL(for: spec).appendingPathExtension("part")
    }

    public static func isInstalled(_ spec: OnDeviceModelSpec) -> Bool {
        let url = fileURL(for: spec)
        guard let attrs = try? FileManager.default.attributesOfItem(atPath: url.path),
              let size = attrs[.size] as? Int64 else { return false }
        return size > 1_000_000
    }

    public static func hasAnyInstalledModel() -> Bool {
        OnDeviceModelSpec.catalog.contains(where: { isInstalled($0) })
    }

    public static func partialBytes(for spec: OnDeviceModelSpec) -> Int64 {
        let url = partURL(for: spec)
        guard let attrs = try? FileManager.default.attributesOfItem(atPath: url.path),
              let size = attrs[.size] as? Int64 else { return 0 }
        return max(0, size)
    }

    public static func delete(_ spec: OnDeviceModelSpec) {
        try? FileManager.default.removeItem(at: fileURL(for: spec))
        try? FileManager.default.removeItem(at: partURL(for: spec))
    }

    public static func cancelAndClear(_ spec: OnDeviceModelSpec) {
        try? FileManager.default.removeItem(at: partURL(for: spec))
    }

    /// Resilient resumable download using HTTP Range requests and exponential-backoff retries.
    /// Keeps `.part` on pause/cancellation or network drop so the user can resume seamlessly.
    public static func download(
        _ spec: OnDeviceModelSpec,
        maxRetries: Int = 4,
        onProgress: @escaping @Sendable (ModelDownloadProgress) -> Void
    ) async throws -> URL {
        let dest = fileURL(for: spec)
        let tmp = partURL(for: spec)
        let backoffs: [UInt64] = [2, 4, 8, 15]
        let fallbackTotal = Int64(spec.sizeMB) * 1_024 * 1_024

        var attempt = 0
        while true {
            try Task.checkCancellation()
            var existing = partialBytes(for: spec)
            var req = URLRequest(url: spec.downloadURL)
            req.timeoutInterval = 30
            if existing > 0 {
                req.setValue("bytes=\(existing)-", forHTTPHeaderField: "Range")
            }

            do {
                let (asyncBytes, response) = try await URLSession.shared.bytes(for: req)
                guard let http = response as? HTTPURLResponse else {
                    throw URLError(.badServerResponse)
                }

                if http.statusCode == 416 && existing > 1_000_000 {
                    try? FileManager.default.removeItem(at: dest)
                    try FileManager.default.moveItem(at: tmp, to: dest)
                    onProgress(ModelDownloadProgress(bytesReceived: existing, totalBytes: existing, fraction: 1.0, statusMessage: nil))
                    return dest
                }

                let totalBytes: Int64
                if http.statusCode == 206 {
                    totalBytes = http.expectedContentLength > 0 ? (existing + http.expectedContentLength) : fallbackTotal
                } else if (200...299).contains(http.statusCode) {
                    existing = 0
                    try? FileManager.default.removeItem(at: tmp)
                    FileManager.default.createFile(atPath: tmp.path, contents: nil)
                    totalBytes = http.expectedContentLength > 0 ? http.expectedContentLength : fallbackTotal
                } else {
                    throw URLError(.badServerResponse)
                }

                if !FileManager.default.fileExists(atPath: tmp.path) {
                    FileManager.default.createFile(atPath: tmp.path, contents: nil)
                }
                let handle = try FileHandle(forWritingTo: tmp)
                if existing > 0 { try handle.seekToEnd() }

                var buffer = Data()
                var received = existing
                var lastPct = -1
                do {
                    for try await byte in asyncBytes {
                        try Task.checkCancellation()
                        buffer.append(byte)
                        if buffer.count >= 65_536 {
                            try handle.write(contentsOf: buffer)
                            received += Int64(buffer.count)
                            buffer.removeAll(keepingCapacity: true)
                            let pct = Int((Double(received) / Double(max(1, totalBytes))) * 100)
                            if pct != lastPct {
                                lastPct = pct
                                onProgress(ModelDownloadProgress(
                                    bytesReceived: received,
                                    totalBytes: totalBytes,
                                    fraction: min(1.0, Double(received) / Double(max(1, totalBytes)))
                                ))
                            }
                        }
                    }
                    if !buffer.isEmpty {
                        try handle.write(contentsOf: buffer)
                        received += Int64(buffer.count)
                    }
                    try handle.close()
                    try? FileManager.default.removeItem(at: dest)
                    try FileManager.default.moveItem(at: tmp, to: dest)
                    onProgress(ModelDownloadProgress(bytesReceived: received, totalBytes: received, fraction: 1.0))
                    return dest
                } catch is CancellationError {
                    if !buffer.isEmpty { try? handle.write(contentsOf: buffer) }
                    try? handle.close()
                    throw CancellationError()
                } catch {
                    if !buffer.isEmpty { try? handle.write(contentsOf: buffer) }
                    try? handle.close()
                    throw error
                }
            } catch is CancellationError {
                throw CancellationError()
            } catch {
                if attempt >= maxRetries { throw error }
                let delaySec = backoffs[min(attempt, backoffs.count - 1)]
                attempt += 1
                let savedMB = max(0, partialBytes(for: spec) / (1024 * 1024))
                onProgress(ModelDownloadProgress(
                    bytesReceived: partialBytes(for: spec),
                    totalBytes: fallbackTotal,
                    fraction: min(0.99, Double(partialBytes(for: spec)) / Double(max(1, fallbackTotal))),
                    statusMessage: "Retrying in \(delaySec)s… (saved \(savedMB) MB)"
                ))
                try await Task.sleep(for: .seconds(delaySec))
            }
        }
    }
}

/// Configuration for optional offline tiny quantized LLM (Ollama / llama.cpp / MLX OpenAI-compatible endpoint).
public struct LocalAIConfig: Codable, Equatable, Sendable {
    public var enabled: Bool
    public var endpointURL: String
    public var model: String
    public var selectedLocalModelId: String?
    public var useCustomEndpoint: Bool

    public static let presetModels = ["qwen2.5:1.5b", "llama3.2:1b", "gemma3:1b"]

    public init(
        enabled: Bool = false,
        endpointURL: String = "http://127.0.0.1:11434/v1/chat/completions",
        model: String = "qwen2.5:1.5b",
        selectedLocalModelId: String? = nil,
        useCustomEndpoint: Bool = false
    ) {
        self.enabled = enabled
        self.endpointURL = endpointURL
        self.model = model
        self.selectedLocalModelId = selectedLocalModelId
        self.useCustomEndpoint = useCustomEndpoint
    }
}

/// Structured output returned by `LocalAIExtractor`.
public struct LocalAIStructuredResult: Codable, Sendable {
    public var merchant: String?
    public var currency: String?
    public var subtotal: Double?
    public var taxAmount: Double?
    public var taxId: String?
    public var total: Double?
    public var category: String?
    public var paymentMethod: String?
    public var lineItems: [LineItem]?
}

/// Zero-cloud local text-LLM structurer running over coordinate-sorted OCR transcripts (never raw images).
public enum LocalAIExtractor {
    public static func structure(
        ocrText: String,
        config: LocalAIConfig,
        categories: [String] = ReceiptCategories.all,
        taxPreset: TaxCountryPreset = .zm
    ) async throws -> LocalAIStructuredResult {
        guard config.enabled, !ocrText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
              let url = URL(string: config.endpointURL.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            throw URLError(.badURL)
        }

        let prompt = """
        Extract strict JSON from this receipt OCR text. Return ONLY a JSON object with keys:
        merchant, currency, subtotal, taxAmount, taxId (\(taxPreset.taxIdLabel)), total, category (one of: \(categories.joined(separator: ", "))), paymentMethod, lineItems (array of {description, quantity, unitPrice, amount}).
        OCR TEXT:
        \(ocrText.prefix(3500))
        """

        let body: [String: Any] = [
            "model": config.model,
            "temperature": 0,
            "messages": [
                ["role": "system", "content": "You output only valid compact JSON matching the requested receipt schema."],
                ["role": "user", "content": prompt]
            ]
        ]

        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 8
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: body)

        let (data, resp) = try await URLSession.shared.data(for: req)
        guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            throw URLError(.badServerResponse)
        }

        guard let top = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let choices = top["choices"] as? [[String: Any]],
              let message = choices.first?["message"] as? [String: Any],
              let rawContent = message["content"] as? String else {
            throw URLError(.cannotParseResponse)
        }

        let cleaned = stripMarkdownFences(rawContent)
        guard let jsonData = cleaned.data(using: .utf8) else {
            throw URLError(.cannotParseResponse)
        }
        return try JSONDecoder().decode(LocalAIStructuredResult.self, from: jsonData)
    }

    public static func testConnection(config: LocalAIConfig) async throws -> String {
        guard let url = URL(string: config.endpointURL.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            throw URLError(.badURL)
        }
        let body: [String: Any] = [
            "model": config.model,
            "max_tokens": 12,
            "messages": [["role": "user", "content": "Reply OK"]]
        ]
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 6
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (_, resp) = try await URLSession.shared.data(for: req)
        guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            throw URLError(.badServerResponse)
        }
        return "Connected to \(config.model)"
    }

    private static func stripMarkdownFences(_ raw: String) -> String {
        var s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.hasPrefix("```") {
            if let firstNewline = s.firstIndex(of: "\n") {
                s = String(s[s.index(after: firstNewline)...])
            }
            if let lastFence = s.range(of: "```", options: .backwards) {
                s = String(s[..<lastFence.lowerBound])
            }
        }
        return s.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
