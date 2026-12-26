import Foundation

/// Summary metrics derived from a collection of receipts (used by Inbox and legacy callers).
public struct ReceiptSummary: Sendable, Equatable {
    public let totalCount: Int
    public let readyForAICount: Int
    public let extractedCount: Int
    public let syncedCount: Int
    public let totalSpend: Double
    public let businessSpend: Double
    public let personalSpend: Double
    public let totalOriginalBytes: Int
    public let totalCompressedBytes: Int
    public let categoryTotals: [(category: String, amount: Double)]

    public var totalBytesSaved: Int {
        max(0, totalOriginalBytes - totalCompressedBytes)
    }

    public var averageSavingsPercent: Int {
        guard totalOriginalBytes > 0 else { return 0 }
        return Int(((Double(totalBytesSaved) / Double(totalOriginalBytes)) * 100).rounded())
    }

    public var businessRatio: Double {
        guard totalSpend > 0 else { return 0 }
        return businessSpend / totalSpend
    }

    public static func == (lhs: ReceiptSummary, rhs: ReceiptSummary) -> Bool {
        lhs.totalCount == rhs.totalCount &&
        lhs.readyForAICount == rhs.readyForAICount &&
        lhs.totalSpend == rhs.totalSpend &&
        lhs.totalOriginalBytes == rhs.totalOriginalBytes &&
        lhs.totalCompressedBytes == rhs.totalCompressedBytes
    }
}

/// Date-period presets for Insights & report exports.
public enum ReportPeriod: String, CaseIterable, Identifiable, Codable, Sendable {
    case thisMonth = "this_month"
    case lastMonth = "last_month"
    case last90Days = "last_90_days"
    case allTime = "all_time"

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .thisMonth: "This Month"
        case .lastMonth: "Last Month"
        case .last90Days: "90 Days"
        case .allTime: "All Time"
        }
    }
}

/// Category spend total paired with receipt count for a single currency.
public struct CategorySpendEntry: Sendable, Equatable, Codable {
    public let category: String
    public let amount: Double
    public let count: Int

    public init(category: String, amount: Double, count: Int) {
        self.category = category
        self.amount = amount
        self.count = count
    }
}

/// Merchant spend total paired with receipt count for a single currency.
public struct MerchantSpendEntry: Sendable, Equatable, Codable {
    public let merchant: String
    public let amount: Double
    public let count: Int

    public init(merchant: String, amount: Double, count: Int) {
        self.merchant = merchant
        self.amount = amount
        self.count = count
    }
}

/// Strictly single-currency spending summary so mixed currencies are never summed together.
public struct CurrencySpendSummary: Sendable, Equatable, Codable {
    public let currency: String
    public let receiptCount: Int
    public let extractedCount: Int
    public let totalSpend: Double
    public let taxTotal: Double
    public let businessSpend: Double
    public let personalSpend: Double
    public let categoryTotals: [CategorySpendEntry]
    public let topMerchants: [MerchantSpendEntry]

    public var businessRatio: Double {
        guard totalSpend > 0 else { return 0 }
        return businessSpend / totalSpend
    }

    public init(
        currency: String,
        receiptCount: Int,
        extractedCount: Int,
        totalSpend: Double,
        taxTotal: Double,
        businessSpend: Double,
        personalSpend: Double,
        categoryTotals: [CategorySpendEntry],
        topMerchants: [MerchantSpendEntry]
    ) {
        self.currency = currency
        self.receiptCount = receiptCount
        self.extractedCount = extractedCount
        self.totalSpend = totalSpend
        self.taxTotal = taxTotal
        self.businessSpend = businessSpend
        self.personalSpend = personalSpend
        self.categoryTotals = categoryTotals
        self.topMerchants = topMerchants
    }

    public static func empty(currency: String) -> CurrencySpendSummary {
        CurrencySpendSummary(
            currency: currency,
            receiptCount: 0,
            extractedCount: 0,
            totalSpend: 0,
            taxTotal: 0,
            businessSpend: 0,
            personalSpend: 0,
            categoryTotals: [],
            topMerchants: []
        )
    }
}

/// Multi-currency report scoped to a date period and optional Business/Personal filter.
public struct ReceiptReport: Sendable, Equatable, Codable {
    public let period: ReportPeriod
    public let scope: ExpenseScope?
    public let totalReceiptCount: Int
    public let extractedReceiptCount: Int
    public let readyForAICount: Int
    public let syncedCount: Int
    public let totalOriginalBytes: Int
    public let totalCompressedBytes: Int
    public let availableCurrencies: [String]
    public let currencySummaries: [CurrencySpendSummary]
    public let activeCurrency: String

    public var activeCurrencySummary: CurrencySpendSummary {
        currencySummaries.first(where: { $0.currency == activeCurrency })
            ?? .empty(currency: activeCurrency)
    }

    public var totalBytesSaved: Int {
        max(0, totalOriginalBytes - totalCompressedBytes)
    }

    public var averageSavingsPercent: Int {
        guard totalOriginalBytes > 0 else { return 0 }
        return Int(((Double(totalBytesSaved) / Double(totalOriginalBytes)) * 100).rounded())
    }
}

/// Pure-Swift helpers for filtering, aggregating, and summarizing receipts.
public enum ReceiptAnalytics {
    public static func normalizedCurrency(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        return trimmed.isEmpty ? "USD" : trimmed
    }

    public static func summarize(_ receipts: [ReceiptRecord]) -> ReceiptSummary {
        var readyForAI = 0
        var extracted = 0
        var synced = 0
        var totalSpend = 0.0
        var businessSpend = 0.0
        var personalSpend = 0.0
        var originalBytes = 0
        var compressedBytes = 0
        var byCategory: [String: Double] = [:]

        for receipt in receipts {
            switch receipt.status {
            case .captured, .readyForAI:
                readyForAI += 1
            case .extracted:
                extracted += 1
            case .synced:
                synced += 1
            }

            if let total = receipt.total {
                totalSpend += total
                if receipt.scope == .business {
                    businessSpend += total
                } else {
                    personalSpend += total
                }
                byCategory[receipt.category, default: 0] += total
            }

            if let asset = receipt.asset {
                originalBytes += asset.originalBytes
                compressedBytes += asset.compressedBytes
            }
        }

        let sortedCategories = byCategory
            .map { (category: $0.key, amount: $0.value) }
            .sorted { $0.amount > $1.amount }

        return ReceiptSummary(
            totalCount: receipts.count,
            readyForAICount: readyForAI,
            extractedCount: extracted,
            syncedCount: synced,
            totalSpend: totalSpend,
            businessSpend: businessSpend,
            personalSpend: personalSpend,
            totalOriginalBytes: originalBytes,
            totalCompressedBytes: compressedBytes,
            categoryTotals: sortedCategories
        )
    }

    public static func filter(
        _ receipts: [ReceiptRecord],
        scope: ExpenseScope? = nil,
        status: ReceiptStatus? = nil,
        query: String = ""
    ) -> [ReceiptRecord] {
        let needle = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return receipts.filter { receipt in
            if let scope, receipt.scope != scope { return false }
            if let status, receipt.status != status { return false }
            guard !needle.isEmpty else { return true }
            return receipt.displayTitle.lowercased().contains(needle)
                || receipt.category.lowercased().contains(needle)
                || receipt.notes.lowercased().contains(needle)
        }
    }

    /// Returns a half-open `[start, end)` date range for the given period preset, or `nil` for `.allTime`.
    public static func dateRange(
        for period: ReportPeriod,
        now: Date = Date(),
        calendar: Calendar = .current
    ) -> (start: Date, end: Date)? {
        switch period {
        case .allTime:
            return nil
        case .thisMonth:
            let comps = calendar.dateComponents([.year, .month], from: now)
            let start = calendar.date(from: comps) ?? now
            return (start: start, end: .distantFuture)
        case .lastMonth:
            let comps = calendar.dateComponents([.year, .month], from: now)
            let startOfThisMonth = calendar.date(from: comps) ?? now
            let startOfLastMonth = calendar.date(byAdding: .month, value: -1, to: startOfThisMonth) ?? startOfThisMonth
            return (start: startOfLastMonth, end: startOfThisMonth)
        case .last90Days:
            let start = calendar.date(byAdding: .day, value: -90, to: now) ?? now
            return (start: start, end: .distantFuture)
        }
    }

    public static func filterForReport(
        _ receipts: [ReceiptRecord],
        period: ReportPeriod = .allTime,
        scope: ExpenseScope? = nil,
        currency: String? = nil,
        now: Date = Date(),
        calendar: Calendar = .current
    ) -> [ReceiptRecord] {
        let range = dateRange(for: period, now: now, calendar: calendar)
        let targetCurrency: String? = currency.flatMap { raw in
            let cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
            return (cleaned.isEmpty || cleaned == "ALL") ? nil : cleaned
        }

        return receipts.filter { receipt in
            if let range {
                if receipt.transactionDate < range.start || receipt.transactionDate >= range.end {
                    return false
                }
            }
            if let scope, receipt.scope != scope {
                return false
            }
            if let targetCurrency, normalizedCurrency(receipt.currency) != targetCurrency {
                return false
            }
            return true
        }
    }

    public static func buildReport(
        _ receipts: [ReceiptRecord],
        period: ReportPeriod = .allTime,
        scope: ExpenseScope? = nil,
        currency: String? = nil,
        now: Date = Date(),
        calendar: Calendar = .current
    ) -> ReceiptReport {
        let filtered = filterForReport(
            receipts,
            period: period,
            scope: scope,
            currency: nil,
            now: now,
            calendar: calendar
        )

        var readyForAI = 0
        var extracted = 0
        var synced = 0
        var originalBytes = 0
        var compressedBytes = 0

        var grouped: [String: [ReceiptRecord]] = [:]

        for receipt in filtered {
            switch receipt.status {
            case .captured, .readyForAI:
                readyForAI += 1
            case .extracted:
                extracted += 1
            case .synced:
                synced += 1
            }

            if let asset = receipt.asset {
                originalBytes += asset.originalBytes
                compressedBytes += asset.compressedBytes
            }

            let cur = normalizedCurrency(receipt.currency)
            grouped[cur, default: []].append(receipt)
        }

        let summaries: [CurrencySpendSummary] = grouped.map { cur, items in
            var extractedInCur = 0
            var totalSpend = 0.0
            var taxTotal = 0.0
            var businessSpend = 0.0
            var personalSpend = 0.0
            var byCategory: [String: (amount: Double, count: Int)] = [:]
            var byMerchant: [String: (amount: Double, count: Int)] = [:]

            for r in items {
                guard let total = r.total else { continue }
                extractedInCur += 1
                totalSpend += total
                if let tax = r.taxAmount {
                    taxTotal += tax
                }
                if r.scope == .business {
                    businessSpend += total
                } else {
                    personalSpend += total
                }
                let cat = r.category.trimmingCharacters(in: .whitespacesAndNewlines)
                let catKey = cat.isEmpty ? "Uncategorized" : cat
                let prevCat = byCategory[catKey] ?? (amount: 0, count: 0)
                byCategory[catKey] = (amount: prevCat.amount + total, count: prevCat.count + 1)

                let merch = r.merchant.trimmingCharacters(in: .whitespacesAndNewlines)
                let merchKey = merch.isEmpty ? r.displayTitle : merch
                let prevMerch = byMerchant[merchKey] ?? (amount: 0, count: 0)
                byMerchant[merchKey] = (amount: prevMerch.amount + total, count: prevMerch.count + 1)
            }

            let sortedCategories = byCategory
                .map { CategorySpendEntry(category: $0.key, amount: $0.value.amount, count: $0.value.count) }
                .sorted {
                    if $0.amount != $1.amount { return $0.amount > $1.amount }
                    return $0.category < $1.category
                }

            let sortedMerchants = Array(
                byMerchant
                    .map { MerchantSpendEntry(merchant: $0.key, amount: $0.value.amount, count: $0.value.count) }
                    .sorted {
                        if $0.amount != $1.amount { return $0.amount > $1.amount }
                        return $0.merchant < $1.merchant
                    }
                    .prefix(8)
            )

            return CurrencySpendSummary(
                currency: cur,
                receiptCount: items.count,
                extractedCount: extractedInCur,
                totalSpend: (totalSpend * 100).rounded() / 100,
                taxTotal: (taxTotal * 100).rounded() / 100,
                businessSpend: (businessSpend * 100).rounded() / 100,
                personalSpend: (personalSpend * 100).rounded() / 100,
                categoryTotals: sortedCategories,
                topMerchants: sortedMerchants
            )
        }.sorted { lhs, rhs in
            if lhs.extractedCount != rhs.extractedCount { return lhs.extractedCount > rhs.extractedCount }
            if lhs.totalSpend != rhs.totalSpend { return lhs.totalSpend > rhs.totalSpend }
            return lhs.currency < rhs.currency
        }

        let availableCurrencies = summaries.isEmpty ? ["USD"] : summaries.map(\.currency)
        let requested = currency?.trimmingCharacters(in: .whitespacesAndNewlines).uppercased() ?? ""
        let activeCurrency = (!requested.isEmpty && availableCurrencies.contains(requested))
            ? requested
            : (availableCurrencies.first ?? "USD")

        return ReceiptReport(
            period: period,
            scope: scope,
            totalReceiptCount: filtered.count,
            extractedReceiptCount: extracted,
            readyForAICount: readyForAI,
            syncedCount: synced,
            totalOriginalBytes: originalBytes,
            totalCompressedBytes: compressedBytes,
            availableCurrencies: availableCurrencies,
            currencySummaries: summaries,
            activeCurrency: activeCurrency
        )
    }
}

/// Serializable JSON report export bundle combining summary metrics with backing receipts.
public struct ExportedReceiptReportBundle: Codable, Sendable {
    public let generatedAt: Date
    public let report: ReceiptReport
    public let receipts: [ReceiptRecord]

    public init(generatedAt: Date, report: ReceiptReport, receipts: [ReceiptRecord]) {
        self.generatedAt = generatedAt
        self.report = report
        self.receipts = receipts
    }
}

/// Pure-Swift CSV and JSON exporters for receipts and multi-currency reports.
public enum ReceiptExporter {
    public static func csv(for receipts: [ReceiptRecord]) -> String {
        let header = "id,remote_name,date,type,scope,status,merchant,category,currency,subtotal,tax,total,payment_method,line_items_count,compressed_bytes,notes"
        let dateFormatter = DateFormatter()
        dateFormatter.locale = Locale(identifier: "en_US_POSIX")
        dateFormatter.timeZone = TimeZone(secondsFromGMT: 0)
        dateFormatter.dateFormat = "yyyy-MM-dd"

        var lines: [String] = [header]
        lines.reserveCapacity(receipts.count + 1)

        for r in receipts {
            let fields: [String] = [
                r.id.uuidString,
                r.frappeSync.remoteName ?? "",
                dateFormatter.string(from: r.transactionDate),
                r.documentType.rawValue,
                r.scope.rawValue,
                r.status.rawValue,
                r.merchant,
                r.category,
                ReceiptAnalytics.normalizedCurrency(r.currency),
                r.subtotal.map { String(format: "%.2f", $0) } ?? "",
                r.taxAmount.map { String(format: "%.2f", $0) } ?? "",
                r.total.map { String(format: "%.2f", $0) } ?? "",
                r.paymentMethod,
                String(r.lineItems.count),
                r.asset.map { String($0.compressedBytes) } ?? "",
                r.notes
            ]
            lines.append(fields.map(escapeCSV).joined(separator: ","))
        }
        return lines.joined(separator: "\n") + "\n"
    }

    public static func reportJSON(
        report: ReceiptReport,
        receipts: [ReceiptRecord],
        generatedAt: Date = Date()
    ) -> String {
        let bundle = ExportedReceiptReportBundle(
            generatedAt: generatedAt,
            report: report,
            receipts: receipts
        )
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        encoder.dateEncodingStrategy = .iso8601
        guard let data = try? encoder.encode(bundle),
              let str = String(data: data, encoding: .utf8) else {
            return "{}"
        }
        return str
    }

    private static func escapeCSV(_ value: String) -> String {
        if value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r") {
            return "\"" + value.replacingOccurrences(of: "\"", with: "\"\"") + "\""
        }
        return value
    }
}
