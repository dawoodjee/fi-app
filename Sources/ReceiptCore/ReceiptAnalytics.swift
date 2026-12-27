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

    /// Prefix/substring vendor autocomplete over unique historical merchant names.
    public static func suggestVendors(query: String, merchants: [String], limit: Int = 6) -> [String] {
        let needle = query.lowercased()
            .components(separatedBy: CharacterSet.alphanumerics.inverted)
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        var seen = Set<String>()
        var unique: [(norm: String, display: String)] = []
        for raw in merchants {
            let clean = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            let norm = clean.lowercased()
                .components(separatedBy: CharacterSet.alphanumerics.inverted)
                .filter { !$0.isEmpty }
                .joined(separator: " ")
            if !norm.isEmpty && seen.insert(norm).inserted {
                unique.append((norm, clean))
            }
        }
        let filtered: [String]
        if needle.isEmpty {
            filtered = unique.map(\.display)
        } else {
            filtered = unique
                .filter { $0.norm.contains(needle) && $0.norm != needle }
                .sorted { lhs, rhs in
                    let lStart = lhs.norm.hasPrefix(needle)
                    let rStart = rhs.norm.hasPrefix(needle)
                    if lStart != rStart { return lStart }
                    return lhs.display.localizedCaseInsensitiveCompare(rhs.display) == .orderedAscending
                }
                .map(\.display)
        }
        return Array(filtered.prefix(limit))
    }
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

/// Budget progress snapshot for a single category within a currency.
public struct CategoryBudgetStatus: Sendable, Equatable, Codable, Identifiable {
    public let category: String
    public let limit: Double
    public let spent: Double
    public let projectedMonthEnd: Double
    public let isPaceWarning: Bool
    public let paceMessage: String?
    public var id: String { category }
    public var remaining: Double { limit - spent }
    public var usageRatio: Double { limit > 0 ? spent / limit : 0 }
    public var isOverBudget: Bool { limit > 0 && spent > limit }

    public init(
        category: String,
        limit: Double,
        spent: Double,
        projectedMonthEnd: Double = 0,
        isPaceWarning: Bool = false,
        paceMessage: String? = nil
    ) {
        self.category = category
        self.limit = limit
        self.spent = spent
        self.projectedMonthEnd = projectedMonthEnd
        self.isPaceWarning = isPaceWarning
        self.paceMessage = paceMessage
    }
}

/// Overall monthly budget evaluation for a single currency.
public struct BudgetStatus: Sendable, Equatable, Codable {
    public let currency: String
    public let monthlyLimit: Double
    public let spent: Double
    public let projectedMonthEnd: Double
    public let isPaceWarning: Bool
    public let paceMessage: String?
    public let categoryStatuses: [CategoryBudgetStatus]
    public var remaining: Double { monthlyLimit - spent }
    public var usageRatio: Double { monthlyLimit > 0 ? spent / monthlyLimit : 0 }
    public var isOverBudget: Bool { monthlyLimit > 0 && spent > monthlyLimit }

    public init(
        currency: String,
        monthlyLimit: Double,
        spent: Double,
        categoryStatuses: [CategoryBudgetStatus],
        projectedMonthEnd: Double = 0,
        isPaceWarning: Bool = false,
        paceMessage: String? = nil
    ) {
        self.currency = currency
        self.monthlyLimit = monthlyLimit
        self.spent = spent
        self.projectedMonthEnd = projectedMonthEnd
        self.isPaceWarning = isPaceWarning
        self.paceMessage = paceMessage
        self.categoryStatuses = categoryStatuses
    }
}

/// Match describing a likely duplicate receipt before uploading.
public struct DuplicateMatch: Sendable, Equatable, Identifiable {
    public var id: UUID { existingReceiptID }
    public let existingReceiptID: UUID
    public let merchant: String
    public let total: Double?
    public let date: Date
    public let reason: String

    public init(existingReceiptID: UUID, merchant: String, total: Double?, date: Date, reason: String) {
        self.existingReceiptID = existingReceiptID
        self.merchant = merchant
        self.total = total
        self.date = date
        self.reason = reason
    }
}

/// Detected recurring bill/subscription across distinct calendar months.
public struct RecurringBill: Sendable, Equatable, Codable, Identifiable {
    public var id: String { "\(currency)|\(merchant.lowercased())" }
    public let merchant: String
    public let category: String
    public let currency: String
    public let averageAmount: Double
    public let occurrences: Int
    public let lastDate: Date
    public let cadenceDays: Int
    public let nextExpectedDate: Date

    public init(
        merchant: String,
        category: String,
        currency: String,
        averageAmount: Double,
        occurrences: Int,
        lastDate: Date,
        cadenceDays: Int,
        nextExpectedDate: Date
    ) {
        self.merchant = merchant
        self.category = category
        self.currency = currency
        self.averageAmount = averageAmount
        self.occurrences = occurrences
        self.lastDate = lastDate
        self.cadenceDays = cadenceDays
        self.nextExpectedDate = nextExpectedDate
    }
}

/// Single observed unit price for an item on a receipt or invoice.
public struct PriceObservation: Sendable, Equatable, Codable, Identifiable {
    public var id: String { "\(receiptID.uuidString)-\(unitPrice)-\(date.timeIntervalSince1970)" }
    public let merchant: String
    public let unitPrice: Double
    public let quantity: Double
    public let currency: String
    public let date: Date
    public let receiptID: UUID

    public init(merchant: String, unitPrice: Double, quantity: Double, currency: String, date: Date, receiptID: UUID) {
        self.merchant = merchant
        self.unitPrice = unitPrice
        self.quantity = quantity
        self.currency = currency
        self.date = date
        self.receiptID = receiptID
    }
}

/// Aggregated unit-price comparison history for a normalized item within a single currency.
public struct ItemPriceSummary: Sendable, Equatable, Codable, Identifiable {
    public var id: String { "\(currency)|\(normalizedName)" }
    public let normalizedName: String
    public let displayName: String
    public let currency: String
    public let lowestUnitPrice: Double
    public let lowestMerchant: String
    public let highestUnitPrice: Double
    public let latestUnitPrice: Double
    public let latestMerchant: String
    public let averageUnitPrice: Double
    public let observations: [PriceObservation]

    public var hasSavingsOpportunity: Bool {
        observations.count >= 2 && latestUnitPrice > lowestUnitPrice + 0.01
    }

    public init(
        normalizedName: String,
        displayName: String,
        currency: String,
        lowestUnitPrice: Double,
        lowestMerchant: String,
        highestUnitPrice: Double,
        latestUnitPrice: Double,
        latestMerchant: String,
        averageUnitPrice: Double,
        observations: [PriceObservation]
    ) {
        self.normalizedName = normalizedName
        self.displayName = displayName
        self.currency = currency
        self.lowestUnitPrice = lowestUnitPrice
        self.lowestMerchant = lowestMerchant
        self.highestUnitPrice = highestUnitPrice
        self.latestUnitPrice = latestUnitPrice
        self.latestMerchant = latestMerchant
        self.averageUnitPrice = averageUnitPrice
        self.observations = observations
    }
}

/// Result of comparing an item photographed on a shelf tag, quote, or receipt against past purchases.
public struct PhotoPriceMatch: Sendable, Equatable, Identifiable {
    public var id: String { "\(scannedItem)-\(scannedPrice)" }
    public let scannedItem: String
    public let scannedPrice: Double
    public let currency: String
    public let historical: ItemPriceSummary?
    public let deltaPercent: Double?

    public init(scannedItem: String, scannedPrice: Double, currency: String, historical: ItemPriceSummary?, deltaPercent: Double?) {
        self.scannedItem = scannedItem
        self.scannedPrice = scannedPrice
        self.currency = currency
        self.historical = historical
        self.deltaPercent = deltaPercent
    }
}

extension ReceiptAnalytics {
    /// Detects duplicate receipts by exact image SHA-256 first, then normalized merchant + same day + total (±1%).
    public static func findDuplicate(
        candidate: ReceiptRecord,
        imageSha256: String? = nil,
        existing: [ReceiptRecord],
        calendar: Calendar = .current
    ) -> DuplicateMatch? {
        let digest = (imageSha256 ?? candidate.asset?.sha256 ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if !digest.isEmpty {
            if let hit = existing.first(where: {
                $0.id != candidate.id && ($0.asset?.sha256.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == digest)
            }) {
                return DuplicateMatch(
                    existingReceiptID: hit.id,
                    merchant: hit.displayTitle,
                    total: hit.total,
                    date: hit.transactionDate,
                    reason: "Same photo"
                )
            }
        }

        let normMerchant = normalizeItemName(candidate.merchant)
        guard !normMerchant.isEmpty, let candTotal = candidate.total, candTotal > 0 else { return nil }
        let tolerance = max(0.01, candTotal * 0.01)

        if let hit = existing.first(where: { other in
            guard other.id != candidate.id,
                  let otherTotal = other.total, otherTotal > 0,
                  normalizeItemName(other.merchant) == normMerchant,
                  calendar.isDate(other.transactionDate, inSameDayAs: candidate.transactionDate)
            else { return false }
            return abs(otherTotal - candTotal) <= tolerance
        }) {
            return DuplicateMatch(
                existingReceiptID: hit.id,
                merchant: hit.displayTitle,
                total: hit.total,
                date: hit.transactionDate,
                reason: "Same merchant, date & total"
            )
        }
        return nil
    }

    /// Evaluates monthly overall & per-category budgets against a single-currency spend summary,
    /// including month-end pace projections when `dayOfMonth >= 3`.
    public static func evaluateBudget(
        summary: CurrencySpendSummary,
        budget: CurrencyBudget?,
        now: Date = Date(),
        calendar: Calendar = .current
    ) -> BudgetStatus? {
        guard let budget else { return nil }
        let hasOverall = budget.monthlyLimit > 0
        let activeCats = budget.categoryLimits.filter { $0.value > 0 }
        guard hasOverall || !activeCats.isEmpty else { return nil }

        let dayOfMonth = max(1, calendar.component(.day, from: now))
        let daysInMonth = calendar.range(of: .day, in: .month, for: now)?.count ?? 30

        let spentByCategory = Dictionary(uniqueKeysWithValues: summary.categoryTotals.map { ($0.category.lowercased(), $0.amount) })
        let catStatuses = activeCats
            .map { cat, limit -> CategoryBudgetStatus in
                let spent = spentByCategory[cat.lowercased()] ?? 0
                let projected = dayOfMonth >= 3 ? (spent / Double(dayOfMonth)) * Double(daysInMonth) : 0
                let isPace = dayOfMonth >= 3 && spent <= limit && projected > limit
                let msg = isPace ? "At this pace, \(cat) hits \(ReceiptFormat.money(projected.rounded(), currency: summary.currency))" : nil
                return CategoryBudgetStatus(
                    category: cat,
                    limit: limit,
                    spent: spent,
                    projectedMonthEnd: (projected * 100).rounded() / 100,
                    isPaceWarning: isPace,
                    paceMessage: msg
                )
            }
            .sorted { $0.usageRatio > $1.usageRatio }

        let totalProj = (budget.monthlyLimit > 0 && dayOfMonth >= 3)
            ? (summary.totalSpend / Double(dayOfMonth)) * Double(daysInMonth)
            : 0
        let isTotalPace = budget.monthlyLimit > 0 && dayOfMonth >= 3 && summary.totalSpend <= budget.monthlyLimit && totalProj > budget.monthlyLimit
        let totalMsg = isTotalPace ? "At this pace, total hits \(ReceiptFormat.money(totalProj.rounded(), currency: summary.currency)) by month end" : nil

        return BudgetStatus(
            currency: summary.currency,
            monthlyLimit: budget.monthlyLimit,
            spent: summary.totalSpend,
            categoryStatuses: catStatuses,
            projectedMonthEnd: (totalProj * 100).rounded() / 100,
            isPaceWarning: isTotalPace,
            paceMessage: totalMsg
        )
    }

    /// Detects recurring bills/subscriptions (same merchant appearing in ≥2 distinct months with totals within ±15%).
    public static func detectRecurringBills(
        from receipts: [ReceiptRecord],
        currency: String? = nil,
        calendar: Calendar = .current
    ) -> [RecurringBill] {
        let targetCur = currency.flatMap { raw -> String? in
            let cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
            return (cleaned.isEmpty || cleaned == "ALL") ? nil : cleaned
        }

        struct Bucket {
            var displayMerchant: String
            var category: String
            var currency: String
            var entries: [(date: Date, total: Double)]
        }

        var buckets: [String: Bucket] = [:]
        for r in receipts {
            guard let total = r.total, total > 0 else { continue }
            let merchant = r.merchant.trimmingCharacters(in: .whitespacesAndNewlines)
            let norm = normalizeItemName(merchant)
            guard !norm.isEmpty else { continue }
            let cur = normalizedCurrency(r.currency)
            if let targetCur, cur != targetCur { continue }
            let key = "\(cur)|\(norm)"
            if var b = buckets[key] {
                b.entries.append((r.transactionDate, total))
                b.category = r.category
                buckets[key] = b
            } else {
                buckets[key] = Bucket(displayMerchant: merchant, category: r.category, currency: cur, entries: [(r.transactionDate, total)])
            }
        }

        var bills: [RecurringBill] = []
        for bucket in buckets.values {
            let distinctMonths = Set(bucket.entries.map {
                calendar.component(.year, from: $0.date) * 100 + calendar.component(.month, from: $0.date)
            })
            guard distinctMonths.count >= 2 else { continue }
            let amounts = bucket.entries.map(\.total)
            let avg = amounts.reduce(0, +) / Double(amounts.count)
            guard avg > 0, amounts.allSatisfy({ abs($0 - avg) / avg <= 0.15 }) else { continue }

            let sorted = bucket.entries.sorted { $0.date < $1.date }
            var diffs: [Int] = []
            for idx in 1..<sorted.count {
                let d = calendar.dateComponents([.day], from: sorted[idx - 1].date, to: sorted[idx].date).day ?? 30
                diffs.append(max(1, d))
            }
            let cadence = diffs.isEmpty ? 30 : Int((Double(diffs.reduce(0, +)) / Double(diffs.count)).rounded())
            let lastDate = sorted.last!.date
            let nextDate = calendar.date(byAdding: .day, value: cadence, to: lastDate) ?? lastDate.addingTimeInterval(Double(cadence) * 86_400)
            bills.append(RecurringBill(
                merchant: bucket.displayMerchant,
                category: bucket.category,
                currency: bucket.currency,
                averageAmount: (avg * 100).rounded() / 100,
                occurrences: sorted.count,
                lastDate: lastDate,
                cadenceDays: cadence,
                nextExpectedDate: nextDate
            ))
        }

        return bills.sorted {
            if $0.occurrences != $1.occurrences { return $0.occurrences > $1.occurrences }
            return $0.averageAmount > $1.averageAmount
        }
    }

    public static func normalizeItemName(_ raw: String) -> String {
        raw.lowercased()
            .components(separatedBy: CharacterSet.alphanumerics.inverted)
            .filter { !$0.isEmpty }
            .joined(separator: " ")
    }

    /// Builds a unit-price catalog from line items across receipts, strictly grouped per currency.
    public static func buildPriceCatalog(
        from receipts: [ReceiptRecord],
        currency: String? = nil,
        query: String = ""
    ) -> [ItemPriceSummary] {
        let targetCur = currency.flatMap { raw -> String? in
            let cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
            return (cleaned.isEmpty || cleaned == "ALL") ? nil : cleaned
        }
        let needle = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()

        struct Bucket {
            var displayName: String
            var normalizedName: String
            var currency: String
            var observations: [PriceObservation]
        }

        var buckets: [String: Bucket] = [:]

        for receipt in receipts {
            let cur = normalizedCurrency(receipt.currency)
            if let targetCur, cur != targetCur { continue }
            let merchant = receipt.displayTitle

            for item in receipt.lineItems {
                let desc = item.description.trimmingCharacters(in: .whitespacesAndNewlines)
                let norm = normalizeItemName(desc)
                guard !norm.isEmpty else { continue }
                if !needle.isEmpty && !norm.contains(needle) && !merchant.lowercased().contains(needle) {
                    continue
                }
                let qty = item.quantity > 0 ? item.quantity : 1.0
                let unitPrice = item.unitPrice > 0 ? item.unitPrice : (item.amount / qty)
                guard unitPrice > 0 else { continue }

                let key = "\(cur)|\(norm)"
                let obs = PriceObservation(
                    merchant: merchant,
                    unitPrice: (unitPrice * 100).rounded() / 100,
                    quantity: qty,
                    currency: cur,
                    date: receipt.transactionDate,
                    receiptID: receipt.id
                )
                if var existing = buckets[key] {
                    existing.observations.append(obs)
                    buckets[key] = existing
                } else {
                    buckets[key] = Bucket(displayName: desc, normalizedName: norm, currency: cur, observations: [obs])
                }
            }
        }

        return buckets.values.compactMap { bucket -> ItemPriceSummary? in
            guard !bucket.observations.isEmpty else { return nil }
            let sortedByDate = bucket.observations.sorted { $0.date > $1.date }
            guard let lowest = bucket.observations.min(by: { $0.unitPrice < $1.unitPrice }),
                  let highest = bucket.observations.max(by: { $0.unitPrice < $1.unitPrice }),
                  let latest = sortedByDate.first else {
                return nil
            }
            let avg = bucket.observations.map(\.unitPrice).reduce(0, +) / Double(bucket.observations.count)
            return ItemPriceSummary(
                normalizedName: bucket.normalizedName,
                displayName: bucket.displayName,
                currency: bucket.currency,
                lowestUnitPrice: lowest.unitPrice,
                lowestMerchant: lowest.merchant,
                highestUnitPrice: highest.unitPrice,
                latestUnitPrice: latest.unitPrice,
                latestMerchant: latest.merchant,
                averageUnitPrice: (avg * 100).rounded() / 100,
                observations: sortedByDate
            )
        }.sorted { lhs, rhs in
            if lhs.observations.count != rhs.observations.count {
                return lhs.observations.count > rhs.observations.count
            }
            return lhs.displayName < rhs.displayName
        }
    }

    /// Finds historical unit-price matches for items read from a shelf-tag / quote / receipt photo.
    public static func compareScannedPhoto(
        parsed: QuickParsedReceipt,
        catalog: [ItemPriceSummary],
        currency: String
    ) -> [PhotoPriceMatch] {
        let cur = normalizedCurrency(parsed.currency ?? currency)
        let scopedCatalog = catalog.filter { $0.currency == cur }
        let candidates: [(name: String, price: Double)] = !parsed.detectedItems.isEmpty
            ? parsed.detectedItems.map { ($0.description, $0.unitPrice > 0 ? $0.unitPrice : $0.amount) }
            : (parsed.total.map { [(parsed.merchant.isEmpty ? "Scanned item" : parsed.merchant, $0)] } ?? [])

        return candidates.map { item in
            let norm = normalizeItemName(item.name)
            let tokens = Set(norm.split(separator: " ").map(String.init).filter { $0.count >= 3 })
            let bestMatch = scopedCatalog
                .map { entry -> (entry: ItemPriceSummary, score: Double) in
                    if entry.normalizedName == norm { return (entry, 1.0) }
                    if entry.normalizedName.contains(norm) || norm.contains(entry.normalizedName) { return (entry, 0.85) }
                    let entryTokens = Set(entry.normalizedName.split(separator: " ").map(String.init).filter { $0.count >= 3 })
                    guard !tokens.isEmpty && !entryTokens.isEmpty else { return (entry, 0.0) }
                    let overlap = Double(tokens.intersection(entryTokens).count)
                    return (entry, overlap / Double(max(tokens.count, entryTokens.count)))
                }
                .filter { $0.score >= 0.45 }
                .max(by: { $0.score < $1.score })?
                .entry

            let delta: Double? = bestMatch.flatMap { match in
                guard match.lowestUnitPrice > 0 else { return nil }
                return (((item.price - match.lowestUnitPrice) / match.lowestUnitPrice) * 100.0).rounded()
            }

            return PhotoPriceMatch(
                scannedItem: item.name,
                scannedPrice: item.price,
                currency: cur,
                historical: bestMatch,
                deltaPercent: delta
            )
        }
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
