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

/// Configuration for optional offline tiny quantized LLM (Ollama / llama.cpp / MLX OpenAI-compatible endpoint).
public struct LocalAIConfig: Codable, Equatable, Sendable {
    public var enabled: Bool
    public var endpointURL: String
    public var model: String

    public static let presetModels = ["qwen2.5:1.5b", "llama3.2:1b", "gemma3:1b"]

    public init(
        enabled: Bool = false,
        endpointURL: String = "http://127.0.0.1:11434/v1/chat/completions",
        model: String = "qwen2.5:1.5b"
    ) {
        self.enabled = enabled
        self.endpointURL = endpointURL
        self.model = model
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
