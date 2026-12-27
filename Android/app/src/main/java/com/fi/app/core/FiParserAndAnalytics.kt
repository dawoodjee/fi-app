package com.fi.app.core

import com.fi.app.model.CurrencyBudget
import com.fi.app.model.DocumentType
import com.fi.app.model.ExpenseScope
import com.fi.app.model.FiDates
import com.fi.app.model.FiFormat
import com.fi.app.model.LineItem
import com.fi.app.model.ReceiptCategories
import com.fi.app.model.ReceiptRecord
import com.fi.app.model.ReceiptStatus
import com.fi.app.model.VendorRule
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

/**
 * Pure-Kotlin counterpart to `ReceiptCore.ReceiptQuickParser` & `ReceiptCore.ReceiptAnalytics`.
 * Zero JNI, zero NDK bloat, 100% deterministic & JVM unit-testable.
 */

data class RecognizedTextBox(
    val text: String,
    val minX: Double,
    val minY: Double,
    val maxX: Double,
    val maxY: Double,
    val confidence: Double = 0.85
) {
    val midY: Double get() = (minY + maxY) / 2.0
    val height: Double get() = maxOf(0.001, maxY - minY)
}

data class QuickParsedReceipt(
    val merchant: String = "",
    val total: Double? = null,
    val subtotal: Double? = null,
    val taxAmount: Double? = null,
    val currency: String? = null,
    val transactionDateIso: String? = null,
    val category: String? = null,
    val scope: ExpenseScope? = null,
    val documentType: DocumentType? = null,
    val cleanedTranscript: String = "",
    val mathVerified: Boolean = false,
    val qualityScore: Double = 0.0,
    val isHandwritten: Boolean = false,
    val uncertainFields: List<String> = emptyList(),
    val matchedVendorRule: VendorRule? = null,
    val detectedItems: List<LineItem> = emptyList()
) {
    val isGoodQuality: Boolean get() = qualityScore >= 0.55
}

object FiQuickParser {
    private val genericHeaders = listOf(
        "tax invoice", "invoice", "receipt", "welcome", "customer copy",
        "merchant copy", "original", "duplicate", "thank you", "captured for ai",
        "sales receipt", "cash receipt", "fiscal receipt", "official receipt",
        "bill to", "ship to", "invoice no", "receipt no", "pos ", "order #"
    )

    private val moneyRegex = Regex("""(?<!\d)(\d{1,3}(?:,\d{3})+|\d+)\.(\d{2})(?!\d)""")
    private val trailingMoneyRegex = Regex("""(?:ZMW|USD|ZAR|EUR|GBP|K|R|\$|€|£)?\s*(\d{1,3}(?:,\d{3})+|\d+)\.\d{2}\s*$""", RegexOption.IGNORE_CASE)
    private val qtyPrefixRegex = Regex("""^(\d+(?:\.\d+)?)\s*[xX×]\s+""")

    fun reconstructLines(boxes: List<RecognizedTextBox>): Pair<String, Double> {
        val valid = boxes
            .map { it.copy(text = it.text.trim()) }
            .filter { it.text.isNotEmpty() }
            .sortedWith { a, b ->
                if (abs(a.midY - b.midY) > 0.002) a.midY.compareTo(b.midY)
                else a.minX.compareTo(b.minX)
            }
        if (valid.isEmpty()) return "" to 0.0

        val rows = mutableListOf<MutableList<RecognizedTextBox>>()
        for (box in valid) {
            val lastRow = rows.lastOrNull()
            if (lastRow != null) {
                val rowMidY = lastRow.map { it.midY }.average()
                val rowAvgH = lastRow.map { it.height }.average()
                val tolerance = maxOf(rowAvgH * 0.58, 0.013)
                if (abs(box.midY - rowMidY) <= tolerance) {
                    lastRow.add(box)
                    continue
                }
            }
            rows.add(mutableListOf(box))
        }

        val lines = rows.map { row ->
            val sorted = row.sortedBy { it.minX }
            val sb = StringBuilder(sorted[0].text)
            var prevMaxX = sorted[0].maxX
            for (i in 1 until sorted.size) {
                val next = sorted[i]
                val gap = next.minX - prevMaxX
                sb.append(if (gap > 0.06) "   " else " ").append(next.text)
                prevMaxX = maxOf(prevMaxX, next.maxX)
            }
            sb.toString()
        }
        val avgConf = valid.map { it.confidence.coerceIn(0.0, 1.0) }.average()
        return lines.joinToString("\n") to avgConf
    }

    fun parse(
        boxes: List<RecognizedTextBox>,
        fallbackCurrency: String = "ZMW",
        vendorRules: List<VendorRule> = emptyList(),
        customCategories: List<String> = ReceiptCategories.defaultAll,
        forceHandwrittenHint: Boolean = false
    ): QuickParsedReceipt {
        val (transcript, avgConf) = reconstructLines(boxes)
        val heightVar = if (boxes.size >= 3) {
            val heights = boxes.map { it.height }
            val mean = heights.average()
            val maxRatio = if (mean > 0) heights.maxOf { abs(it - mean) / mean } else 0.0
            maxRatio > 1.35 && avgConf < 0.72
        } else false
        return parse(
            ocrText = transcript,
            ocrConfidence = avgConf,
            fallbackCurrency = fallbackCurrency,
            vendorRules = vendorRules,
            customCategories = customCategories,
            forceHandwrittenHint = forceHandwrittenHint || heightVar
        )
    }

    fun parse(
        ocrText: String,
        ocrConfidence: Double = 0.80,
        fallbackCurrency: String = "ZMW",
        vendorRules: List<VendorRule> = emptyList(),
        customCategories: List<String> = ReceiptCategories.defaultAll,
        forceHandwrittenHint: Boolean = false
    ): QuickParsedReceipt {
        val lines = ocrText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            return QuickParsedReceipt(
                isHandwritten = forceHandwrittenHint,
                uncertainFields = if (forceHandwrittenHint) listOf("handwritten", "merchant", "total") else listOf("merchant", "total")
            )
        }

        val transcript = lines.joinToString("\n")
        val lowerFull = transcript.lowercase(Locale.ROOT)
        val docType = detectDocumentType(lowerFull)
        var merchant = detectMerchant(lines)
        var currency = detectCurrency(transcript) ?: fallbackCurrency
        val (subtotal, tax, total) = detectAmounts(lines)
        val dateIso = detectDateIso(lines)
        var category = detectCategory(merchant, lowerFull)
        var matchedRule: VendorRule? = null
        var matchedScope: ExpenseScope? = null

        val matchHaystack = "${merchant.lowercase(Locale.ROOT)}\n$lowerFull"
        val rule = vendorRules
            .filter { it.pattern.isNotEmpty() && matchHaystack.contains(it.pattern) }
            .maxByOrNull { it.pattern.length }
        if (rule != null) {
            matchedRule = rule
            if (rule.merchant.isNotBlank()) merchant = rule.merchant
            if (rule.category.isNotBlank() && rule.category != "Uncategorized") category = rule.category
            if (rule.currency.isNotBlank()) currency = rule.currency
            matchedScope = rule.scope
        }

        if (category != null && customCategories.isNotEmpty() &&
            customCategories.none { it.equals(category, ignoreCase = true) }
        ) {
            category = null
        }

        val mathVerified = subtotal != null && tax != null && total != null && abs((subtotal + tax) - total) <= 0.05
        val isHandwritten = forceHandwrittenHint || (ocrConfidence > 0 && ocrConfidence < 0.66)
        val detectedItems = detectLineItems(lines)

        val digitCount = transcript.count { it.isDigit() }
        var score = 0.0
        if (transcript.length >= 25 && digitCount >= 4) score += 0.25 * ocrConfidence.coerceIn(0.2, 1.0)
        else if (transcript.length >= 12) score += 0.12 * ocrConfidence.coerceIn(0.2, 1.0)
        if (total != null) score += 0.30
        if (merchant.isNotEmpty()) score += 0.20
        if (dateIso != null) score += 0.10
        if (mathVerified) score += 0.15
        else if (subtotal != null && tax != null && total != null) score -= 0.10
        if (matchedRule != null) score += 0.08
        score = score.coerceIn(0.0, 1.0)

        val uncertain = mutableListOf<String>()
        if (isHandwritten) uncertain.add("handwritten")
        if (merchant.isEmpty() || (ocrConfidence < 0.68 && matchedRule == null)) uncertain.add("merchant")
        if (total == null) uncertain.add("total")
        if (subtotal != null && tax != null && total != null && !mathVerified) uncertain.add("math_mismatch")
        if (category.isNullOrBlank() || category == "Uncategorized") uncertain.add("category")

        return QuickParsedReceipt(
            merchant = merchant,
            total = total,
            subtotal = subtotal,
            taxAmount = tax,
            currency = currency,
            transactionDateIso = dateIso,
            category = category,
            scope = matchedScope,
            documentType = docType,
            cleanedTranscript = transcript,
            mathVerified = mathVerified,
            qualityScore = score,
            isHandwritten = isHandwritten,
            uncertainFields = uncertain,
            matchedVendorRule = matchedRule,
            detectedItems = detectedItems
        )
    }

    fun apply(parsed: QuickParsedReceipt, record: ReceiptRecord): ReceiptRecord = record.copy(
        ocrText = parsed.cleanedTranscript.ifBlank { record.ocrText },
        merchant = if (record.merchant.isBlank() && parsed.merchant.isNotBlank()) parsed.merchant else record.merchant,
        subtotal = record.subtotal ?: parsed.subtotal,
        taxAmount = record.taxAmount ?: parsed.taxAmount,
        total = record.total ?: parsed.total,
        currency = parsed.currency?.takeIf { it.isNotBlank() } ?: record.currency,
        scope = parsed.scope ?: record.scope,
        transactionDate = parsed.transactionDateIso ?: record.transactionDate,
        category = if (record.category == "Uncategorized" && !parsed.category.isNullOrBlank()) parsed.category else record.category,
        documentType = parsed.documentType ?: record.documentType,
        isHandwritten = record.isHandwritten || parsed.isHandwritten,
        confidenceScore = parsed.qualityScore,
        uncertainFields = parsed.uncertainFields,
        lineItems = if (record.lineItems.isEmpty() && parsed.detectedItems.isNotEmpty()) parsed.detectedItems else record.lineItems
    )

    fun learnRule(
        original: ReceiptRecord?,
        corrected: ReceiptRecord,
        existingRules: List<VendorRule>
    ): List<VendorRule> {
        val cleanMerch = corrected.merchant.trim()
        val rawSource = original?.merchant?.trim().orEmpty()
        val pattern = (rawSource.ifEmpty { cleanMerch }).lowercase(Locale.ROOT)
        if (pattern.length < 2) return existingRules

        val nowIso = FiDates.nowIso()
        val mutable = existingRules.toMutableList()
        val idx = mutable.indexOfFirst { it.pattern == pattern }
        if (idx >= 0) {
            val prev = mutable[idx]
            mutable[idx] = prev.copy(
                merchant = cleanMerch.ifEmpty { prev.merchant },
                category = if (corrected.category.isNotBlank() && corrected.category != "Uncategorized") corrected.category else prev.category,
                scope = corrected.scope,
                currency = corrected.currency.uppercase(Locale.ROOT),
                count = prev.count + 1,
                updatedAt = nowIso
            )
        } else {
            mutable.add(
                0,
                VendorRule(
                    pattern = pattern,
                    merchant = cleanMerch.ifEmpty { rawSource },
                    category = corrected.category,
                    scope = corrected.scope,
                    currency = corrected.currency.uppercase(Locale.ROOT),
                    count = 1,
                    updatedAt = nowIso
                )
            )
        }
        return mutable.take(200)
    }

    fun detectLineItems(lines: List<String>): List<LineItem> {
        val skip = listOf(
            "subtotal", "sub-total", "sub total", "total", "grand total",
            "vat", "tax", "gst", "cash", "change", "tendered", "balance", "amount due",
            "card", "visa", "mastercard"
        )
        val out = mutableListOf<LineItem>()
        for (line in lines) {
            val trimmed = line.trim()
            val lower = trimmed.lowercase(Locale.ROOT)
            if (trimmed.length < 4 || skip.any { lower.contains(it) }) continue
            val amount = lastMoneyValue(trimmed) ?: continue
            if (amount <= 0 || amount >= 500_000) continue
            val match = trailingMoneyRegex.find(trimmed) ?: continue
            var desc = trimmed.substring(0, match.range.first).trim(' ', '-', ':', '@', '•', '|')
            var qty = 1.0
            val qMatch = qtyPrefixRegex.find(desc)
            if (qMatch != null) {
                val parsedQty = qMatch.groupValues[1].toDoubleOrNull()
                if (parsedQty != null && parsedQty > 0) {
                    qty = parsedQty
                    desc = desc.substring(qMatch.range.last + 1).trim()
                }
            }
            if (desc.count { it.isLetter() } < 2 || desc.length > 60) continue
            out.add(LineItem(description = desc, quantity = qty, unitPrice = amount / qty, amount = amount))
        }
        return out.take(25)
    }

    private fun detectDocumentType(lowerFull: String): DocumentType {
        val signals = listOf("tax invoice", "invoice #", "invoice no", "inv-", "bill to", "amount due")
        return if (signals.any { lowerFull.contains(it) } || lowerFull.startsWith("invoice")) DocumentType.INVOICE else DocumentType.RECEIPT
    }

    private fun detectMerchant(lines: List<String>): String {
        for (line in lines.take(6)) {
            val trimmed = line.trim()
            if (trimmed.length !in 3..48) continue
            val lower = trimmed.lowercase(Locale.ROOT)
            if (genericHeaders.any { lower == it || lower.startsWith(it) }) continue
            if (lower.contains("@") || lower.contains("http") || lower.contains("www.")) continue
            val letters = trimmed.count { it.isLetter() }
            val digits = trimmed.count { it.isDigit() }
            if (letters < 3 || digits > letters) continue
            if (trimmed.contains("$") || trimmed.contains("€") || trimmed.contains("£")) continue
            val cleaned = trimmed.trim(':', '-', '•', '*', '|').trim()
            val alpha = cleaned.filter { it.isLetter() }
            if (alpha.isNotEmpty() && alpha.count { it.isUpperCase() }.toDouble() / alpha.length > 0.8) {
                return cleaned.lowercase(Locale.ROOT).split(' ').joinToString(" ") { w ->
                    w.replaceFirstChar { it.uppercaseChar() }
                }
            }
            return cleaned
        }
        return ""
    }

    private fun detectCurrency(text: String): String? {
        val upper = text.uppercase(Locale.ROOT)
        if (upper.contains("ZMW") || upper.contains("KWACHA") || Regex("""(?:^|\s)K\s?\d{1,6}(?:,\d{3})*\.\d{2}""").containsMatchIn(text)) return "ZMW"
        if (text.contains("€") || upper.contains("EUR")) return "EUR"
        if (text.contains("£") || upper.contains("GBP")) return "GBP"
        if (upper.contains("ZAR") || Regex("""(?:^|\s)R\s?\d{1,6}(?:,\d{3})*\.\d{2}""").containsMatchIn(text)) return "ZAR"
        if (text.contains("$") || upper.contains("USD")) return "USD"
        return null
    }

    private fun detectAmounts(lines: List<String>): Triple<Double?, Double?, Double?> {
        var subtotal: Double? = null
        var tax: Double? = null
        var total: Double? = null
        val labels = setOf("total", "grand total", "subtotal", "tax", "vat", "amount due")

        for (i in lines.indices.reversed()) {
            val line = lines[i]
            val lower = line.lowercase(Locale.ROOT)
            val amt = lastMoneyValue(line) ?: if (i + 1 < lines.size && lower in labels) lastMoneyValue(lines[i + 1]) else null
            if (amt == null || amt < 0) continue

            if (subtotal == null && (lower.contains("subtotal") || lower.contains("sub-total") || lower.contains("sub total"))) {
                subtotal = amt; continue
            }
            if (tax == null && (lower.contains("vat") || lower.contains("tax") || lower.contains("gst")) && !lower.contains("tax invoice")) {
                tax = amt; continue
            }
            if (total == null && (
                    lower.contains("grand total") || lower.contains("amount due") || lower.contains("balance due") ||
                        lower.contains("total due") || (lower.contains("total") && !lower.contains("subtotal") && !lower.contains("sub-total") && !lower.contains("sub total"))
                    )
            ) {
                total = amt
            }
        }
        if (total == null) {
            val start = lines.size / 2
            var best: Double? = null
            for (i in start until lines.size) {
                val lower = lines[i].lowercase(Locale.ROOT)
                if (lower.contains("cash") || lower.contains("change") || lower.contains("tendered")) continue
                val v = lastMoneyValue(lines[i])
                if (v != null && v > 0 && v < 1_000_000 && (best == null || v > best)) best = v
            }
            total = best
        }
        return Triple(subtotal, tax, total)
    }

    private fun lastMoneyValue(line: String): Double? {
        val m = moneyRegex.findAll(line).lastOrNull() ?: return null
        return m.value.replace(",", "").toDoubleOrNull()
    }

    private fun detectDateIso(lines: List<String>): String? {
        val isoRegex = Regex("""\b(\d{4}-\d{2}-\d{2})\b""")
        val dmyRegex = Regex("""\b(\d{1,2})[/-](\d{1,2})[/-](\d{4})\b""")
        val namedRegex = Regex("""\b(\d{1,2}\s+[A-Za-z]{3,9}\s+\d{4})\b""")
        val today = LocalDate.now()

        for (line in lines.take(12)) {
            isoRegex.find(line)?.let { m ->
                try {
                    val d = LocalDate.parse(m.groupValues[1])
                    if (d.year >= 2015 && !d.isAfter(today.plusDays(1))) return "${d}T12:00:00Z"
                } catch (_: Exception) {
                }
            }
            namedRegex.find(line)?.let { m ->
                for (fmt in listOf("d MMM yyyy", "d MMMM yyyy")) {
                    try {
                        val d = LocalDate.parse(m.groupValues[1], DateTimeFormatter.ofPattern(fmt, Locale.US))
                        if (d.year >= 2015 && !d.isAfter(today.plusDays(1))) return "${d}T12:00:00Z"
                    } catch (_: Exception) {
                    }
                }
            }
            dmyRegex.find(line)?.let { m ->
                for (fmt in listOf("dd/MM/yyyy", "MM/dd/yyyy", "dd-MM-yyyy")) {
                    try {
                        val d = LocalDate.parse(m.groupValues[0], DateTimeFormatter.ofPattern(fmt, Locale.US))
                        if (d.year >= 2015 && !d.isAfter(today.plusDays(1))) return "${d}T12:00:00Z"
                    } catch (_: Exception) {
                    }
                }
            }
        }
        return null
    }

    private fun detectCategory(merchant: String, fullLower: String): String? {
        val hay = "${merchant.lowercase(Locale.ROOT)} $fullLower"
        val rules = listOf(
            "Meals & Supplies" to listOf("coffee", "roaster", "cafe", "café", "espresso", "restaurant", "pizza", "burger", "grill", "bakery", "croissant", "bistro", "lunch", "dinner", "bar "),
            "Transport & Travel" to listOf("uber", "lyft", "taxi", "yango", "airline", "flight", "hotel", "fuel", "petrol", "diesel", "shell", "puma", "totalenergies", "parking", "airport"),
            "Utilities & Internet" to listOf("fiber", "internet", "airtel", "mtn", "zamtel", "zesco", "water", "utility", "electric", "broadband"),
            "Groceries" to listOf("whole foods", "market", "shoprite", "pick n pay", "grocery", "supermarket", "produce", "fresh"),
            "Software & Tools" to listOf("linear", "github", "openai", "anthropic", "adobe", "aws", "cloud", "software", "saas", "subscription", "figma", "notion", "apple.com/bill"),
            "Health" to listOf("pharmacy", "clinic", "hospital", "medical", "dental", "chemist")
        )
        return rules.firstOrNull { (_, keywords) -> keywords.any { hay.contains(it) } }?.first
    }
}

enum class ReportPeriod(val rawValue: String, val displayName: String) {
    THIS_MONTH("this_month", "This Month"),
    LAST_MONTH("last_month", "Last Month"),
    LAST_90_DAYS("last_90_days", "90 Days"),
    ALL_TIME("all_time", "All Time");
}

data class CategorySpendEntry(val category: String, val amount: Double, val count: Int)
data class MerchantSpendEntry(val merchant: String, val amount: Double, val count: Int)

data class CurrencySpendSummary(
    val currency: String,
    val receiptCount: Int,
    val extractedCount: Int,
    val totalSpend: Double,
    val taxTotal: Double,
    val businessSpend: Double,
    val personalSpend: Double,
    val categoryTotals: List<CategorySpendEntry>,
    val topMerchants: List<MerchantSpendEntry>
) {
    val businessRatio: Double get() = if (totalSpend > 0) businessSpend / totalSpend else 0.0

    companion object {
        fun empty(currency: String) = CurrencySpendSummary(currency, 0, 0, 0.0, 0.0, 0.0, 0.0, emptyList(), emptyList())
    }
}

data class ReceiptReport(
    val period: ReportPeriod,
    val scope: ExpenseScope?,
    val totalReceiptCount: Int,
    val extractedReceiptCount: Int,
    val readyForAICount: Int,
    val syncedCount: Int,
    val availableCurrencies: List<String>,
    val currencySummaries: List<CurrencySpendSummary>,
    val activeCurrency: String
) {
    val activeCurrencySummary: CurrencySpendSummary
        get() = currencySummaries.firstOrNull { it.currency == activeCurrency } ?: CurrencySpendSummary.empty(activeCurrency)
}

data class CategoryBudgetStatus(
    val category: String,
    val limit: Double,
    val spent: Double,
    val projectedMonthEnd: Double = 0.0,
    val isPaceWarning: Boolean = false,
    val paceMessage: String? = null
) {
    val remaining: Double get() = limit - spent
    val usageRatio: Double get() = if (limit > 0) spent / limit else 0.0
    val isOverBudget: Boolean get() = limit > 0 && spent > limit
}

data class BudgetStatus(
    val currency: String,
    val monthlyLimit: Double,
    val spent: Double,
    val categoryStatuses: List<CategoryBudgetStatus>,
    val projectedMonthEnd: Double = 0.0,
    val isPaceWarning: Boolean = false,
    val paceMessage: String? = null
) {
    val remaining: Double get() = monthlyLimit - spent
    val usageRatio: Double get() = if (monthlyLimit > 0) spent / monthlyLimit else 0.0
    val isOverBudget: Boolean get() = monthlyLimit > 0 && spent > monthlyLimit
}

data class DuplicateMatch(
    val existingReceiptId: String,
    val merchant: String,
    val total: Double?,
    val dateIso: String,
    val reason: String
)

data class RecurringBill(
    val merchant: String,
    val category: String,
    val currency: String,
    val averageAmount: Double,
    val occurrences: Int,
    val lastDateIso: String,
    val cadenceDays: Int,
    val nextExpectedDateIso: String
)

data class PriceObservation(
    val merchant: String,
    val unitPrice: Double,
    val quantity: Double,
    val currency: String,
    val dateIso: String,
    val receiptId: String
)

data class ItemPriceSummary(
    val normalizedName: String,
    val displayName: String,
    val currency: String,
    val lowestUnitPrice: Double,
    val lowestMerchant: String,
    val highestUnitPrice: Double,
    val latestUnitPrice: Double,
    val latestMerchant: String,
    val averageUnitPrice: Double,
    val observations: List<PriceObservation>
) {
    val hasSavingsOpportunity: Boolean get() = observations.size >= 2 && latestUnitPrice > lowestUnitPrice + 0.01
}

data class PhotoPriceMatch(
    val scannedItem: String,
    val scannedPrice: Double,
    val currency: String,
    val historical: ItemPriceSummary?,
    val deltaPercent: Double?
)

object FiAnalytics {
    fun normalizedCurrency(raw: String): String =
        raw.trim().ifEmpty { "ZMW" }.uppercase(Locale.ROOT)

    fun filterForReport(
        receipts: List<ReceiptRecord>,
        period: ReportPeriod = ReportPeriod.ALL_TIME,
        scope: ExpenseScope? = null,
        currency: String? = null,
        now: LocalDate = LocalDate.now()
    ): List<ReceiptRecord> {
        val targetCur = currency?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() && it != "ALL" }
        val startOfMonth = now.withDayOfMonth(1)
        val startOfLastMonth = startOfMonth.minusMonths(1)
        val ninetyDaysAgo = now.minusDays(90)

        return receipts.filter { r ->
            val d = FiDates.toLocalDate(r.transactionDate)
            val inPeriod = when (period) {
                ReportPeriod.ALL_TIME -> true
                ReportPeriod.THIS_MONTH -> !d.isBefore(startOfMonth)
                ReportPeriod.LAST_MONTH -> !d.isBefore(startOfLastMonth) && d.isBefore(startOfMonth)
                ReportPeriod.LAST_90_DAYS -> !d.isBefore(ninetyDaysAgo)
            }
            if (!inPeriod) return@filter false
            if (scope != null && r.scope != scope) return@filter false
            if (targetCur != null && normalizedCurrency(r.currency) != targetCur) return@filter false
            true
        }
    }

    fun buildReport(
        receipts: List<ReceiptRecord>,
        period: ReportPeriod = ReportPeriod.ALL_TIME,
        scope: ExpenseScope? = null,
        currency: String? = null,
        fallbackCurrency: String = "ZMW",
        now: LocalDate = LocalDate.now()
    ): ReceiptReport {
        val filtered = filterForReport(receipts, period, scope, null, now)
        var readyCount = 0
        var extractedCount = 0
        var syncedCount = 0
        val grouped = mutableMapOf<String, MutableList<ReceiptRecord>>()

        for (r in filtered) {
            when (r.status) {
                ReceiptStatus.CAPTURED, ReceiptStatus.READY_FOR_AI -> readyCount++
                ReceiptStatus.EXTRACTED -> extractedCount++
                ReceiptStatus.SYNCED -> syncedCount++
            }
            val cur = normalizedCurrency(r.currency)
            grouped.getOrPut(cur) { mutableListOf() }.add(r)
        }

        val summaries = grouped.map { (cur, items) ->
            var extInCur = 0
            var totalSpend = 0.0
            var taxTotal = 0.0
            var bizSpend = 0.0
            var perSpend = 0.0
            val byCat = mutableMapOf<String, Pair<Double, Int>>()
            val byMerch = mutableMapOf<String, Pair<Double, Int>>()

            for (r in items) {
                val tot = r.total ?: continue
                extInCur++
                totalSpend += tot
                if (r.taxAmount != null) taxTotal += r.taxAmount
                if (r.scope == ExpenseScope.BUSINESS) bizSpend += tot else perSpend += tot
                val cat = r.category.trim().ifEmpty { "Uncategorized" }
                val prevC = byCat[cat] ?: (0.0 to 0)
                byCat[cat] = (prevC.first + tot) to (prevC.second + 1)
                val merch = r.merchant.trim().ifEmpty { r.displayTitle }
                val prevM = byMerch[merch] ?: (0.0 to 0)
                byMerch[merch] = (prevM.first + tot) to (prevM.second + 1)
            }

            CurrencySpendSummary(
                currency = cur,
                receiptCount = items.size,
                extractedCount = extInCur,
                totalSpend = round2(totalSpend),
                taxTotal = round2(taxTotal),
                businessSpend = round2(bizSpend),
                personalSpend = round2(perSpend),
                categoryTotals = byCat.map { CategorySpendEntry(it.key, round2(it.value.first), it.value.second) }
                    .sortedWith(compareByDescending<CategorySpendEntry> { it.amount }.thenBy { it.category }),
                topMerchants = byMerch.map { MerchantSpendEntry(it.key, round2(it.value.first), it.value.second) }
                    .sortedWith(compareByDescending<MerchantSpendEntry> { it.amount }.thenBy { it.merchant })
                    .take(8)
            )
        }.sortedWith(compareByDescending<CurrencySpendSummary> { it.extractedCount }.thenByDescending { it.totalSpend }.thenBy { it.currency })

        val currencies = if (summaries.isEmpty()) listOf(fallbackCurrency) else summaries.map { it.currency }
        val req = currency?.trim()?.uppercase(Locale.ROOT).orEmpty()
        val active = if (req.isNotEmpty() && req in currencies) req else currencies.first()

        return ReceiptReport(
            period = period,
            scope = scope,
            totalReceiptCount = filtered.size,
            extractedReceiptCount = extractedCount,
            readyForAICount = readyCount,
            syncedCount = syncedCount,
            availableCurrencies = currencies,
            currencySummaries = summaries,
            activeCurrency = active
        )
    }

    fun findDuplicate(
        candidate: ReceiptRecord,
        imageSha256: String? = null,
        existing: List<ReceiptRecord>
    ): DuplicateMatch? {
        val digest = (imageSha256 ?: candidate.asset?.sha256).orEmpty().trim().lowercase(Locale.ROOT)
        if (digest.isNotEmpty()) {
            val hit = existing.firstOrNull {
                it.id != candidate.id && it.asset?.sha256?.trim()?.lowercase(Locale.ROOT) == digest
            }
            if (hit != null) {
                return DuplicateMatch(hit.id, hit.displayTitle, hit.total, hit.transactionDate, "Same photo")
            }
        }
        val normMerchant = normalizeItemName(candidate.merchant)
        val candTotal = candidate.total ?: return null
        if (normMerchant.isEmpty() || candTotal <= 0) return null
        val candDay = candidate.transactionDate.take(10)
        val tolerance = maxOf(0.01, candTotal * 0.01)

        val hit = existing.firstOrNull { other ->
            val otherTotal = other.total ?: return@firstOrNull false
            other.id != candidate.id &&
                otherTotal > 0 &&
                normalizeItemName(other.merchant) == normMerchant &&
                other.transactionDate.take(10) == candDay &&
                abs(otherTotal - candTotal) <= tolerance
        } ?: return null
        return DuplicateMatch(hit.id, hit.displayTitle, hit.total, hit.transactionDate, "Same merchant, date & total")
    }

    fun evaluateBudget(
        summary: CurrencySpendSummary,
        budget: CurrencyBudget?,
        now: LocalDate = LocalDate.now()
    ): BudgetStatus? {
        if (budget == null) return null
        val activeCats = budget.categoryLimits.filter { it.value > 0 }
        if (budget.monthlyLimit <= 0 && activeCats.isEmpty()) return null

        val dayOfMonth = maxOf(1, now.dayOfMonth)
        val daysInMonth = now.lengthOfMonth()

        val spentMap = summary.categoryTotals.associate { it.category.lowercase(Locale.ROOT) to it.amount }
        val catStatuses = activeCats.map { (cat, limit) ->
            val spent = spentMap[cat.lowercase(Locale.ROOT)] ?: 0.0
            val proj = if (dayOfMonth >= 3) (spent / dayOfMonth.toDouble()) * daysInMonth.toDouble() else 0.0
            val isPace = dayOfMonth >= 3 && spent <= limit && proj > limit
            val msg = if (isPace) "At this pace, $cat hits ${FiFormat.money(round(proj), summary.currency)}" else null
            CategoryBudgetStatus(cat, limit, spent, round2(proj), isPace, msg)
        }.sortedByDescending { it.usageRatio }

        val totalProj = if (budget.monthlyLimit > 0 && dayOfMonth >= 3) {
            (summary.totalSpend / dayOfMonth.toDouble()) * daysInMonth.toDouble()
        } else 0.0
        val isTotalPace = budget.monthlyLimit > 0 && dayOfMonth >= 3 && summary.totalSpend <= budget.monthlyLimit && totalProj > budget.monthlyLimit
        val totalMsg = if (isTotalPace) "At this pace, total hits ${FiFormat.money(round(totalProj), summary.currency)} by month end" else null

        return BudgetStatus(
            currency = summary.currency,
            monthlyLimit = budget.monthlyLimit,
            spent = summary.totalSpend,
            categoryStatuses = catStatuses,
            projectedMonthEnd = round2(totalProj),
            isPaceWarning = isTotalPace,
            paceMessage = totalMsg
        )
    }

    fun detectRecurringBills(
        receipts: List<ReceiptRecord>,
        currency: String? = null
    ): List<RecurringBill> {
        val targetCur = currency?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() && it != "ALL" }
        data class Entry(val date: LocalDate, val total: Double, val category: String)
        val buckets = mutableMapOf<String, Pair<String, MutableList<Entry>>>()

        for (r in receipts) {
            val tot = r.total ?: continue
            if (tot <= 0) continue
            val merch = r.merchant.trim()
            val norm = normalizeItemName(merch)
            if (norm.isEmpty()) continue
            val cur = normalizedCurrency(r.currency)
            if (targetCur != null && cur != targetCur) continue
            val date = try {
                LocalDate.parse(r.transactionDate.take(10))
            } catch (_: Throwable) { continue }
            buckets.getOrPut("$cur|$norm") { merch to mutableListOf() }.second.add(Entry(date, tot, r.category))
        }

        val out = mutableListOf<RecurringBill>()
        for ((key, pair) in buckets) {
            val cur = key.substringBefore('|')
            val entries = pair.second.sortedBy { it.date }
            val distinctMonths = entries.map { it.date.year * 100 + it.date.monthValue }.toSet()
            if (distinctMonths.size < 2) continue
            val avg = entries.map { it.total }.average()
            if (avg <= 0 || entries.any { abs(it.total - avg) / avg > 0.15 }) continue
            val diffs = (1 until entries.size).map {
                maxOf(1L, java.time.temporal.ChronoUnit.DAYS.between(entries[it - 1].date, entries[it].date))
            }
            val cadence = if (diffs.isEmpty()) 30 else round(diffs.average()).toInt()
            val last = entries.last()
            val nextDate = last.date.plusDays(cadence.toLong())
            out.add(
                RecurringBill(
                    merchant = pair.first,
                    category = last.category,
                    currency = cur,
                    averageAmount = round2(avg),
                    occurrences = entries.size,
                    lastDateIso = last.date.toString(),
                    cadenceDays = cadence,
                    nextExpectedDateIso = nextDate.toString()
                )
            )
        }
        return out.sortedWith(compareByDescending<RecurringBill> { it.occurrences }.thenByDescending { it.averageAmount })
    }

    fun normalizeItemName(raw: String): String =
        raw.lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    fun buildPriceCatalog(
        receipts: List<ReceiptRecord>,
        currency: String? = null,
        query: String = ""
    ): List<ItemPriceSummary> {
        val targetCur = currency?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() && it != "ALL" }
        val needle = query.trim().lowercase(Locale.ROOT)
        val buckets = mutableMapOf<String, Pair<String, MutableList<PriceObservation>>>()

        for (r in receipts) {
            val cur = normalizedCurrency(r.currency)
            if (targetCur != null && cur != targetCur) continue
            val merch = r.displayTitle
            for (item in r.lineItems) {
                val desc = item.description.trim()
                val norm = normalizeItemName(desc)
                if (norm.isEmpty()) continue
                if (needle.isNotEmpty() && !norm.contains(needle) && !merch.lowercase(Locale.ROOT).contains(needle)) continue
                val qty = if (item.quantity > 0) item.quantity else 1.0
                val unit = if (item.unitPrice > 0) item.unitPrice else item.amount / qty
                if (unit <= 0) continue
                val key = "$cur|$norm"
                val obs = PriceObservation(merch, round2(unit), qty, cur, r.transactionDate, r.id)
                buckets.getOrPut(key) { desc to mutableListOf() }.second.add(obs)
            }
        }

        return buckets.map { (key, pair) ->
            val (cur, norm) = key.split('|', limit = 2)
            val obs = pair.second.sortedByDescending { it.dateIso }
            val lowest = obs.minBy { it.unitPrice }
            val highest = obs.maxOf { it.unitPrice }
            val latest = obs.first()
            val avg = round2(obs.map { it.unitPrice }.average())
            ItemPriceSummary(norm, pair.first, cur, lowest.unitPrice, lowest.merchant, highest, latest.unitPrice, latest.merchant, avg, obs)
        }.sortedWith(compareByDescending<ItemPriceSummary> { it.observations.size }.thenBy { it.displayName })
    }

    fun compareScannedPhoto(
        parsed: QuickParsedReceipt,
        catalog: List<ItemPriceSummary>,
        fallbackCurrency: String
    ): List<PhotoPriceMatch> {
        val cur = normalizedCurrency(parsed.currency ?: fallbackCurrency)
        val scoped = catalog.filter { it.currency == cur }
        val candidates: List<Pair<String, Double>> = if (parsed.detectedItems.isNotEmpty()) {
            parsed.detectedItems.map { it.description to (if (it.unitPrice > 0) it.unitPrice else it.amount) }
        } else {
            parsed.total?.let { listOf((parsed.merchant.ifEmpty { "Scanned item" }) to it) } ?: emptyList()
        }

        return candidates.map { (name, price) ->
            val norm = normalizeItemName(name)
            val tokens = norm.split(' ').filter { it.length >= 3 }.toSet()
            val best = scoped.map { entry ->
                val score = when {
                    entry.normalizedName == norm -> 1.0
                    entry.normalizedName.contains(norm) || norm.contains(entry.normalizedName) -> 0.85
                    else -> {
                        val eTokens = entry.normalizedName.split(' ').filter { it.length >= 3 }.toSet()
                        if (tokens.isEmpty() || eTokens.isEmpty()) 0.0
                        else tokens.intersect(eTokens).size.toDouble() / maxOf(tokens.size, eTokens.size).toDouble()
                    }
                }
                entry to score
            }.filter { it.second >= 0.45 }.maxByOrNull { it.second }?.first

            val delta = best?.takeIf { it.lowestUnitPrice > 0 }?.let {
                round(((price - it.lowestUnitPrice) / it.lowestUnitPrice) * 100.0)
            }
            PhotoPriceMatch(name, price, cur, best, delta)
        }
    }

    fun toCsv(receipts: List<ReceiptRecord>): String {
        val header = "id,remote_name,date,type,scope,status,merchant,category,currency,subtotal,tax,total,payment_method,line_items_count,notes"
        val sb = StringBuilder(header).append('\n')
        for (r in receipts) {
            val fields = listOf(
                r.id,
                r.frappeSync.remoteName.orEmpty(),
                r.transactionDate.take(10),
                r.documentType.rawValue,
                r.scope.rawValue,
                r.status.rawValue,
                r.merchant,
                r.category,
                normalizedCurrency(r.currency),
                r.subtotal?.let { String.format(Locale.US, "%.2f", it) }.orEmpty(),
                r.taxAmount?.let { String.format(Locale.US, "%.2f", it) }.orEmpty(),
                r.total?.let { String.format(Locale.US, "%.2f", it) }.orEmpty(),
                r.paymentMethod,
                r.lineItems.size.toString(),
                r.notes
            )
            sb.append(fields.joinToString(",") { escapeCsv(it) }).append('\n')
        }
        return sb.toString()
    }

    fun toReportJson(report: ReceiptReport, receipts: List<ReceiptRecord>): String = JSONObject().apply {
        put("generatedAt", FiDates.nowIso())
        put("period", report.period.rawValue)
        put("activeCurrency", report.activeCurrency)
        put("totalSpend", report.activeCurrencySummary.totalSpend)
        put("taxTotal", report.activeCurrencySummary.taxTotal)
        put("receipts", JSONArray().apply { receipts.forEach { put(it.toJsonObject()) } })
    }.toString(2)

    private fun escapeCsv(value: String): String =
        if (value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')) {
            "\"${value.replace("\"", "\"\"")}\""
        } else value

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}
