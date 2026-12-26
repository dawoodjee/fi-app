import Foundation

/// Single OCR text observation with normalized top-left coordinates (`0...1`) for row reconstruction.
public struct RecognizedTextBox: Sendable, Codable, Equatable {
    public var text: String
    public var minX: Double
    public var minY: Double
    public var maxX: Double
    public var maxY: Double
    public var confidence: Double

    public init(
        text: String,
        minX: Double,
        minY: Double,
        maxX: Double,
        maxY: Double,
        confidence: Double = 0.85
    ) {
        self.text = text
        self.minX = minX
        self.minY = minY
        self.maxX = maxX
        self.maxY = maxY
        self.confidence = confidence
    }

    public var midY: Double { (minY + maxY) / 2.0 }
    public var height: Double { max(0.001, maxY - minY) }
}

/// Result of fast, offline heuristic parsing over raw on-device OCR text.
/// Shared across iOS, iPadOS, macOS (Vision OCR) and Android (ML Kit OCR) via pure Swift.
public struct QuickParsedReceipt: Sendable, Equatable {
    public var merchant: String
    public var total: Double?
    public var subtotal: Double?
    public var taxAmount: Double?
    public var currency: String?
    public var transactionDate: Date?
    public var category: String?
    public var documentType: DocumentType?
    public var cleanedTranscript: String
    public var mathVerified: Bool
    public var qualityScore: Double

    public init(
        merchant: String = "",
        total: Double? = nil,
        subtotal: Double? = nil,
        taxAmount: Double? = nil,
        currency: String? = nil,
        transactionDate: Date? = nil,
        category: String? = nil,
        documentType: DocumentType? = nil,
        cleanedTranscript: String = "",
        mathVerified: Bool = false,
        qualityScore: Double = 0.0
    ) {
        self.merchant = merchant
        self.total = total
        self.subtotal = subtotal
        self.taxAmount = taxAmount
        self.currency = currency
        self.transactionDate = transactionDate
        self.category = category
        self.documentType = documentType
        self.cleanedTranscript = cleanedTranscript
        self.mathVerified = mathVerified
        self.qualityScore = qualityScore
    }

    public var hasKeyFields: Bool {
        !merchant.isEmpty || total != nil
    }

    public var isGoodQuality: Bool {
        qualityScore >= 0.55
    }
}

/// Fast, zero-dependency, pure-Foundation receipt parser for instant pre-fill on capture.
/// Reconstructs rows from `(x, y)` coordinates, checks receipt math, and computes a scan quality score.
public enum ReceiptQuickParser {
    private static let genericHeaderKeywords: [String] = [
        "tax invoice", "invoice", "receipt", "welcome", "customer copy",
        "merchant copy", "original", "duplicate", "thank you", "captured for ai",
        "sales receipt", "cash receipt", "fiscal receipt", "official receipt",
        "bill to", "ship to", "invoice no", "receipt no", "pos ", "order #"
    ]

    /// Groups OCR bounding boxes into horizontal rows sorted top-to-bottom (`Y`) and left-to-right (`X`).
    public static func reconstructLines(from boxes: [RecognizedTextBox]) -> (transcript: String, averageConfidence: Double) {
        let valid = boxes
            .map { box -> RecognizedTextBox in
                var copy = box
                copy.text = box.text.trimmingCharacters(in: .whitespacesAndNewlines)
                return copy
            }
            .filter { !$0.text.isEmpty }
            .sorted {
                if abs($0.midY - $1.midY) > 0.002 {
                    return $0.midY < $1.midY
                }
                return $0.minX < $1.minX
            }

        guard !valid.isEmpty else { return ("", 0.0) }

        var rows: [[RecognizedTextBox]] = []
        for box in valid {
            if let lastIdx = rows.indices.last {
                let row = rows[lastIdx]
                let rowMidY = row.map(\.midY).reduce(0, +) / Double(row.count)
                let rowAvgHeight = row.map(\.height).reduce(0, +) / Double(row.count)
                let tolerance = max(rowAvgHeight * 0.58, 0.013)
                if abs(box.midY - rowMidY) <= tolerance {
                    rows[lastIdx].append(box)
                    continue
                }
            }
            rows.append([box])
        }

        let reconstructedRows: [String] = rows.map { row in
            let sortedRow = row.sorted { $0.minX < $1.minX }
            var line = sortedRow[0].text
            var prevMaxX = sortedRow[0].maxX
            for next in sortedRow.dropFirst() {
                let gap = next.minX - prevMaxX
                line += (gap > 0.06 ? "   " : " ") + next.text
                prevMaxX = max(prevMaxX, next.maxX)
            }
            return line
        }

        let avgConf = valid.map { min(1.0, max(0.0, $0.confidence)) }.reduce(0, +) / Double(valid.count)
        return (reconstructedRows.joined(separator: "\n"), avgConf)
    }

    public static func parse(
        boxes: [RecognizedTextBox],
        fallbackCurrency: String = "ZMW"
    ) -> QuickParsedReceipt {
        let (transcript, avgConfidence) = reconstructLines(from: boxes)
        return parse(ocrText: transcript, ocrConfidence: avgConfidence, fallbackCurrency: fallbackCurrency)
    }

    public static func parse(
        ocrText: String,
        ocrConfidence: Double = 0.80,
        fallbackCurrency: String = "USD"
    ) -> QuickParsedReceipt {
        let lines = ocrText
            .components(separatedBy: .newlines)
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }

        guard !lines.isEmpty else {
            return QuickParsedReceipt(cleanedTranscript: "", mathVerified: false, qualityScore: 0.0)
        }

        let transcript = lines.joined(separator: "\n")
        let lowerFull = transcript.lowercased()

        let docType = detectDocumentType(lowerText: lowerFull)
        let merchant = detectMerchant(in: lines)
        let currency = detectCurrency(in: transcript) ?? fallbackCurrency
        let (subtotal, tax, total) = detectAmounts(in: lines)
        let parsedDate = detectDate(in: lines)
        let category = detectCategory(merchant: merchant, fullLowerText: lowerFull)

        let mathVerified: Bool = {
            guard let sub = subtotal, let vat = tax, let tot = total else { return false }
            return abs((sub + vat) - tot) <= 0.05
        }()

        let digitCount = transcript.unicodeScalars.filter { CharacterSet.decimalDigits.contains($0) }.count
        var score = 0.0
        if transcript.count >= 25 && digitCount >= 4 {
            score += 0.25 * min(1.0, max(0.2, ocrConfidence))
        } else if transcript.count >= 12 {
            score += 0.12 * min(1.0, max(0.2, ocrConfidence))
        }
        if total != nil { score += 0.30 }
        if !merchant.isEmpty { score += 0.20 }
        if parsedDate != nil { score += 0.10 }
        if mathVerified {
            score += 0.15
        } else if subtotal != nil && tax != nil && total != nil {
            // Penalize slightly if all three amounts were read but don't sum cleanly.
            score -= 0.10
        }
        let clampedScore = min(1.0, max(0.0, score))

        return QuickParsedReceipt(
            merchant: merchant,
            total: total,
            subtotal: subtotal,
            taxAmount: tax,
            currency: currency,
            transactionDate: parsedDate,
            category: category,
            documentType: docType,
            cleanedTranscript: transcript,
            mathVerified: mathVerified,
            qualityScore: clampedScore
        )
    }

    /// Applies parsed hints to a `ReceiptRecord` without overwriting existing user/AI values.
    /// Keeps status as `.readyForAI` so Desktop MCP can still perform full line-item extraction.
    public static func apply(_ parsed: QuickParsedReceipt, to record: inout ReceiptRecord) {
        if !parsed.cleanedTranscript.isEmpty {
            record.ocrText = parsed.cleanedTranscript
        }
        if record.merchant.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !parsed.merchant.isEmpty {
            record.merchant = parsed.merchant
        }
        if record.subtotal == nil, let sub = parsed.subtotal {
            record.subtotal = sub
        }
        if record.taxAmount == nil, let tax = parsed.taxAmount {
            record.taxAmount = tax
        }
        if record.total == nil, let total = parsed.total {
            record.total = total
        }
        if let cur = parsed.currency, !cur.isEmpty {
            record.currency = cur
        }
        if let date = parsed.transactionDate {
            record.transactionDate = date
        }
        if record.category == "Uncategorized", let cat = parsed.category, !cat.isEmpty {
            record.category = cat
        }
        if let dt = parsed.documentType {
            record.documentType = dt
        }
    }

    // MARK: - Document Type

    private static func detectDocumentType(lowerText: String) -> DocumentType {
        let invoiceSignals = ["tax invoice", "invoice #", "invoice no", "inv-", "bill to", "amount due"]
        if invoiceSignals.contains(where: { lowerText.contains($0) }) || lowerText.hasPrefix("invoice") {
            return .invoice
        }
        return .receipt
    }

    // MARK: - Merchant

    private static func detectMerchant(in lines: [String]) -> String {
        for line in lines.prefix(6) {
            let trimmed = line.trimmingCharacters(in: .whitespacesAndNewlines)
            guard trimmed.count >= 3 && trimmed.count <= 48 else { continue }

            let lower = trimmed.lowercased()
            if genericHeaderKeywords.contains(where: { lower == $0 || lower.hasPrefix($0) }) {
                continue
            }
            // Skip lines that look like dates, phone numbers, URLs, emails, or pure numbers/symbols.
            if lower.contains("@") || lower.contains("http") || lower.contains("www.") { continue }
            let letterCount = trimmed.unicodeScalars.filter { CharacterSet.letters.contains($0) }.count
            let digitCount = trimmed.unicodeScalars.filter { CharacterSet.decimalDigits.contains($0) }.count
            if letterCount < 3 || digitCount > letterCount { continue }
            if trimmed.contains("$") || trimmed.contains("€") || trimmed.contains("£") { continue }

            return formatMerchantName(trimmed)
        }
        return ""
    }

    private static func formatMerchantName(_ raw: String) -> String {
        // Strip trailing punctuation often picked up from logos/boxes.
        let cleaned = raw.trimmingCharacters(in: CharacterSet(charactersIn: ":-•*|"))
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let letters = cleaned.filter { $0.isLetter }
        guard !letters.isEmpty else { return cleaned }
        let upperCount = letters.filter { $0.isUppercase }.count
        if Double(upperCount) / Double(letters.count) > 0.8 {
            return cleaned
                .lowercased()
                .split(separator: " ")
                .map { word in
                    let s = String(word)
                    if ["inc.", "inc", "ltd.", "ltd", "llc", "plc"].contains(s) {
                        return s.prefix(1).uppercased() + s.dropFirst()
                    }
                    return s.prefix(1).uppercased() + s.dropFirst()
                }
                .joined(separator: " ")
        }
        return cleaned
    }

    // MARK: - Currency

    private static func detectCurrency(in text: String) -> String? {
        let upper = text.uppercased()
        if upper.contains("ZMW") || upper.contains("KWACHA") || matchesRegex(text, pattern: #"(?:^|\s)K\s?\d{1,6}(?:,\d{3})*\.\d{2}"#) {
            return "ZMW"
        }
        if text.contains("€") || upper.contains("EUR") { return "EUR" }
        if text.contains("£") || upper.contains("GBP") { return "GBP" }
        if upper.contains("ZAR") || matchesRegex(text, pattern: #"(?:^|\s)R\s?\d{1,6}(?:,\d{3})*\.\d{2}"#) {
            return "ZAR"
        }
        if text.contains("$") || upper.contains("USD") { return "USD" }
        return nil
    }

    // MARK: - Amounts

    private static func detectAmounts(in lines: [String]) -> (subtotal: Double?, tax: Double?, total: Double?) {
        var subtotal: Double?
        var tax: Double?
        var total: Double?

        // Scan bottom-up so final summary lines win over line items containing words like "total".
        for (idx, line) in lines.enumerated().reversed() {
            let lower = line.lowercased()
            let amount = lastMoneyValue(in: line) ?? (idx + 1 < lines.count && isLabelOnly(lower) ? lastMoneyValue(in: lines[idx + 1]) : nil)
            guard let value = amount, value >= 0 else { continue }

            if subtotal == nil && (lower.contains("subtotal") || lower.contains("sub-total") || lower.contains("sub total")) {
                subtotal = value
                continue
            }
            if tax == nil && (lower.contains("vat") || lower.contains("tax") || lower.contains("gst")) && !lower.contains("tax invoice") {
                tax = value
                continue
            }
            if total == nil && (
                lower.contains("grand total")
                    || lower.contains("amount due")
                    || lower.contains("balance due")
                    || lower.contains("total due")
                    || (lower.contains("total") && !lower.contains("subtotal") && !lower.contains("sub-total") && !lower.contains("sub total"))
            ) {
                total = value
            }
        }

        // Fallback: pick largest monetary decimal in the lower half of the receipt.
        if total == nil {
            let start = max(0, lines.count / 2)
            var best: Double?
            for line in lines[start...] {
                let lower = line.lowercased()
                if lower.contains("cash") || lower.contains("change") || lower.contains("tendered") {
                    continue
                }
                if let val = lastMoneyValue(in: line), val > 0, val < 1_000_000 {
                    if best == nil || val > best! {
                        best = val
                    }
                }
            }
            total = best
        }

        return (subtotal, tax, total)
    }

    private static func isLabelOnly(_ lower: String) -> Bool {
        lower == "total" || lower == "grand total" || lower == "subtotal" || lower == "tax" || lower == "vat" || lower == "amount due"
    }

    private static func lastMoneyValue(in line: String) -> Double? {
        guard let regex = try? NSRegularExpression(pattern: #"(?<!\d)(\d{1,3}(?:,\d{3})+|\d+)\.(\d{2})(?!\d)"#) else {
            return nil
        }
        let range = NSRange(line.startIndex..., in: line)
        let matches = regex.matches(in: line, range: range)
        guard let last = matches.last, let swiftRange = Range(last.range, in: line) else {
            return nil
        }
        let numeric = line[swiftRange].replacingOccurrences(of: ",", with: "")
        return Double(numeric)
    }

    // MARK: - Date

    private static func detectDate(in lines: [String]) -> Date? {
        let patterns: [(pattern: String, formats: [String])] = [
            (#"\b(\d{4}-\d{2}-\d{2})\b"#, ["yyyy-MM-dd"]),
            (#"\b(\d{1,2}\s+[A-Za-z]{3,9}\s+\d{4})\b"#, ["d MMM yyyy", "d MMMM yyyy"]),
            (#"\b([A-Za-z]{3,9}\s+\d{1,2},?\s+\d{4})\b"#, ["MMM d, yyyy", "MMM d yyyy", "MMMM d, yyyy"]),
            (#"\b(\d{1,2}[/-]\d{1,2}[/-]\d{4})\b"#, ["dd/MM/yyyy", "MM/dd/yyyy", "dd-MM-yyyy", "MM-dd-yyyy"]),
            (#"\b(\d{1,2}[/-]\d{1,2}[/-]\d{2})\b"#, ["dd/MM/yy", "MM/dd/yy"])
        ]

        let cal = Calendar.current
        let minDate = cal.date(from: DateComponents(year: 2015, month: 1, day: 1)) ?? .distantPast
        let maxDate = cal.date(byAdding: .day, value: 1, to: Date()) ?? .distantFuture

        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: 0)

        for line in lines.prefix(12) {
            for (pattern, formats) in patterns {
                guard let regex = try? NSRegularExpression(pattern: pattern),
                      let match = regex.firstMatch(in: line, range: NSRange(line.startIndex..., in: line)),
                      let range = Range(match.range(at: 1), in: line) else {
                    continue
                }
                let raw = String(line[range])
                for fmt in formats {
                    formatter.dateFormat = fmt
                    if let parsed = formatter.date(from: raw), parsed >= minDate && parsed <= maxDate {
                        return parsed
                    }
                }
            }
        }
        return nil
    }

    // MARK: - Category

    private static func detectCategory(merchant: String, fullLowerText: String) -> String? {
        let haystack = "\(merchant.lowercased()) \(fullLowerText)"
        let rules: [(category: String, keywords: [String])] = [
            ("Meals & Supplies", ["coffee", "roaster", "cafe", "café", "espresso", "restaurant", "pizza", "burger", "grill", "bakery", "croissant", "bistro", "lunch", "dinner", "bar "]),
            ("Transport & Travel", ["uber", "lyft", "taxi", "yango", "airline", "flight", "hotel", "fuel", "petrol", "diesel", "shell", "puma", "totalenergies", "parking", "airport"]),
            ("Utilities & Internet", ["fiber", "internet", "airtel", "mtn", "zamtel", "zesco", "water", "utility", "electric", "broadband"]),
            ("Groceries", ["whole foods", "market", "shoprite", "pick n pay", "grocery", "supermarket", "produce", "fresh"]),
            ("Software & Tools", ["linear", "github", "openai", "anthropic", "adobe", "aws", "cloud", "software", "saas", "subscription", "figma", "notion", "apple.com/bill"]),
            ("Health", ["pharmacy", "clinic", "hospital", "medical", "dental", "chemist"])
        ]
        for rule in rules where rule.keywords.contains(where: { haystack.contains($0) }) {
            return rule.category
        }
        return nil
    }

    private static func matchesRegex(_ text: String, pattern: String) -> Bool {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: []) else { return false }
        return regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) != nil
    }
}
