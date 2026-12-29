package com.fi.shared

import kotlin.math.abs
import kotlin.math.round

/**
 * Pure Kotlin Multiplatform core shared by Android (`JVM`) and Management Web App (`Kotlin/JS`).
 * Zero platform-specific dependencies (`java.time`, `org.json`, DOM, etc.).
 */
data class WhatsNewEntry(
    val version: String,
    val title: String,
    val items: List<String>
)

object FiSharedInfo {
    const val MINOR = 8
    const val IMPROVEMENT = 2
    const val DEBUG = 0
    val VERSION: String = if (DEBUG > 0) "0.$MINOR.$IMPROVEMENT.$DEBUG" else "0.$MINOR.$IMPROVEMENT"
    const val AUTHOR_NAME = "Adam Dawoodjee"
    const val AUTHOR_DOMAIN = "adam.dawoodjee.com"
    const val AUTHOR_URL = "https://adam.dawoodjee.com"
    const val GITHUB_URL = "https://github.com/dawoodjee/fi-app"
    const val LANDING_URL = "/"

    val whatsNew: List<WhatsNewEntry> = listOf(
        WhatsNewEntry(
            version = "0.8.2",
            title = "Auto-Refresh & Resumable AI",
            items = listOf(
                "Auto-refresh with spinning sync icon turning into a green checked cloud when synced",
                "Resumable HTTP-Range model downloads with pause/resume & auto-retry on weak networks",
                "First-scan prompt offering an offline AI model after preview closes",
                "Custom IP/server endpoint toggle moved below on-device models (Technical view only)"
            )
        ),
        WhatsNewEntry(
            version = "0.8.1",
            title = "Dark Mode, Guards & Bundle ID",
            items = listOf(
                "Full light & dark mode parity on Web, landing page, Apple & Android",
                "Global crash guard & malformed-input protection across all layers",
                "Tooltips and tighter copy across Local AI, Review & Splits",
                "Standardized bundle ID to com.dawoodjee.fi"
            )
        ),
        WhatsNewEntry(
            version = "0.8.0",
            title = "On-Device AI, Review & Splits",
            items = listOf(
                "On-device tiny LLM model manager (Qwen 0.5B, SmolLM2 360M, Llama 1B)",
                "Direct in-app Android APK update from the top-bar badge",
                "1-tap Needs Review queue mode across Apple, Android & Web",
                "Share-to-Fi PDF & image import (WhatsApp, Email, Files)",
                "Receipt split editor for mixed Business/Personal & categories",
                "Vendor autocomplete & merge tool",
                "Pre-scan blur & glare quality guard"
            )
        ),
        WhatsNewEntry(
            version = "0.7.3",
            title = "Refresh, Updates & Review",
            items = listOf(
                "Responsive Refresh with progress indicator and status feedback",
                "Minimal home-screen update badge when a new version is available",
                "Auto-verified complete scans and clearer 'Needs review' label",
                "Tap the version number in About to view What's New"
            )
        ),
        WhatsNewEntry(
            version = "0.7.2",
            title = "Polish & Docs",
            items = listOf(
                "Updated landing page with Local AI & Team Approvals cards",
                "Refreshed README & roadmap documentation"
            )
        ),
        WhatsNewEntry(
            version = "0.7.1",
            title = "Local AI & Tax Presets",
            items = listOf(
                "Wired offline Ollama / llama.cpp structuring into scan pipeline",
                "Automatic TPIN / Tax ID extraction with country presets",
                "Single-receipt Approve & Mark Reimbursed in web modal"
            )
        ),
        WhatsNewEntry(
            version = "0.7.0",
            title = "Zero-Cloud AI & Compliance",
            items = listOf(
                "Added LocalAIExtractor & FiLocalAI engines",
                "ZM, ZA, KE, GB & US tax compliance presets",
                "GitHub Actions CI workflow"
            )
        )
    )

    fun isNewerVersion(remote: String, current: String = VERSION): Boolean {
        val rParts = remote.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val cParts = current.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val cv = cParts.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }
}

object FiSharedFormat {
    fun currencySymbol(currency: String): String = when (currency.trim().uppercase()) {
        "ZMW" -> "K"
        "USD" -> "$"
        "ZAR" -> "R"
        "EUR" -> "€"
        "GBP" -> "£"
        else -> currency.trim().uppercase().ifEmpty { "$" } + " "
    }

    fun money(amount: Double, currency: String = "ZMW"): String {
        val sym = currencySymbol(currency)
        val sign = if (amount < 0) "-" else ""
        val absVal = abs(amount)
        val roundedCents = round(absVal * 100.0).toLong()
        val whole = roundedCents / 100L
        val cents = (roundedCents % 100L).toString().padStart(2, '0')
        val wholeStr = whole.toString().reversed().chunked(3).joinToString(",").reversed()
        return "$sign$sym$wholeStr.$cents"
    }
}

data class SharedReceiptInput(
    val id: String,
    val merchant: String,
    val category: String,
    val currency: String,
    val scope: String,
    val total: Double?,
    val taxAmount: Double? = null,
    val dateIso: String,
    val sha256: String? = null,
    val remoteName: String? = null,
    val taxId: String? = null
)

data class SharedDuplicateMatch(
    val existingReceiptId: String,
    val merchant: String,
    val total: Double?,
    val dateIso: String,
    val reason: String
)

data class SharedPaceProjection(
    val projectedMonthEnd: Double,
    val isPaceWarning: Boolean,
    val paceMessage: String?
)

data class SharedRecurringBill(
    val merchant: String,
    val category: String,
    val currency: String,
    val averageAmount: Double,
    val occurrences: Int,
    val lastDateIso: String,
    val cadenceDays: Int,
    val nextExpectedDateIso: String
)

object FiSharedAnalytics {
    fun normalizeName(raw: String): String =
        raw.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    fun suggestVendors(query: String, merchants: List<String>, limit: Int = 6): List<String> {
        val needle = normalizeName(query)
        val unique = LinkedHashMap<String, String>()
        for (m in merchants) {
            val clean = m.trim()
            val norm = normalizeName(clean)
            if (norm.isNotEmpty() && norm !in unique) {
                unique[norm] = clean
            }
        }
        val entries = if (needle.isEmpty()) {
            unique.values.toList()
        } else {
            unique.entries
                .filter { (norm, _) -> norm.contains(needle) && norm != needle }
                .sortedBy { (norm, _) -> if (norm.startsWith(needle)) 0 else 1 }
                .map { it.value }
        }
        return entries.take(limit)
    }

    fun normalizedCurrency(raw: String?): String =
        raw?.trim()?.uppercase()?.ifEmpty { "ZMW" } ?: "ZMW"

    fun findDuplicate(
        candidate: SharedReceiptInput,
        existing: List<SharedReceiptInput>
    ): SharedDuplicateMatch? {
        val digest = candidate.sha256.orEmpty().trim().lowercase()
        if (digest.isNotEmpty()) {
            val hit = existing.firstOrNull {
                it.id != candidate.id && it.sha256.orEmpty().trim().lowercase() == digest
            }
            if (hit != null) {
                return SharedDuplicateMatch(hit.id, hit.merchant.ifBlank { "Receipt" }, hit.total, hit.dateIso, "Same photo")
            }
        }

        val normMerchant = normalizeName(candidate.merchant)
        val candTotal = candidate.total ?: return null
        if (normMerchant.isEmpty() || candTotal <= 0.0) return null
        val candDay = candidate.dateIso.take(10)
        val tolerance = maxOf(0.01, candTotal * 0.01)

        val hit = existing.firstOrNull { other ->
            val otherTotal = other.total ?: return@firstOrNull false
            other.id != candidate.id &&
                otherTotal > 0.0 &&
                normalizeName(other.merchant) == normMerchant &&
                other.dateIso.take(10) == candDay &&
                abs(otherTotal - candTotal) <= tolerance
        } ?: return null

        return SharedDuplicateMatch(
            existingReceiptId = hit.id,
            merchant = hit.merchant.ifBlank { "Receipt" },
            total = hit.total,
            dateIso = hit.dateIso,
            reason = "Same merchant, date & total"
        )
    }

    fun computeBudgetPace(
        spent: Double,
        limit: Double,
        dayOfMonth: Int,
        daysInMonth: Int,
        currency: String,
        label: String = "total"
    ): SharedPaceProjection {
        val safeDay = maxOf(1, dayOfMonth)
        if (limit <= 0.0 || safeDay < 3) {
            return SharedPaceProjection(0.0, false, null)
        }
        val projected = (spent / safeDay.toDouble()) * maxOf(28, daysInMonth).toDouble()
        val isWarning = spent <= limit && projected > limit
        val roundedProj = round(projected * 100.0) / 100.0
        val msg = if (isWarning) {
            val suffix = if (label == "total") " by month end" else ""
            "At this pace, $label hits ${FiSharedFormat.money(round(projected), currency)}$suffix"
        } else null
        return SharedPaceProjection(roundedProj, isWarning, msg)
    }

    fun detectRecurringBills(
        receipts: List<SharedReceiptInput>,
        currency: String? = null
    ): List<SharedRecurringBill> {
        val targetCur = currency?.trim()?.uppercase()?.takeIf { it.isNotEmpty() && it != "ALL" }
        data class Entry(val epochDay: Long, val dayIso: String, val total: Double, val category: String)
        val buckets = mutableMapOf<String, Pair<String, MutableList<Entry>>>()

        for (r in receipts) {
            val tot = r.total ?: continue
            if (tot <= 0.0) continue
            val merch = r.merchant.trim()
            val norm = normalizeName(merch)
            if (norm.isEmpty()) continue
            val cur = normalizedCurrency(r.currency)
            if (targetCur != null && cur != targetCur) continue
            val dayIso = r.dateIso.take(10)
            val epoch = parseIsoDateToEpochDay(dayIso) ?: continue
            buckets.getOrPut("$cur|$norm") { merch to mutableListOf() }
                .second.add(Entry(epoch, dayIso, tot, r.category.ifBlank { "Uncategorized" }))
        }

        val out = mutableListOf<SharedRecurringBill>()
        for ((key, pair) in buckets) {
            val cur = key.substringBefore('|')
            val entries = pair.second.sortedBy { it.epochDay }
            val distinctMonths = entries.map { it.dayIso.take(7) }.toSet()
            if (distinctMonths.size < 2) continue
            val avg = entries.map { it.total }.average()
            if (avg <= 0.0 || entries.any { abs(it.total - avg) / avg > 0.15 }) continue
            val diffs = (1 until entries.size).map { maxOf(1L, entries[it].epochDay - entries[it - 1].epochDay) }
            val cadence = if (diffs.isEmpty()) 30 else round(diffs.average()).toInt()
            val last = entries.last()
            out.add(
                SharedRecurringBill(
                    merchant = pair.first,
                    category = last.category,
                    currency = cur,
                    averageAmount = round(avg * 100.0) / 100.0,
                    occurrences = entries.size,
                    lastDateIso = last.dayIso,
                    cadenceDays = cadence,
                    nextExpectedDateIso = epochDayToIsoDate(last.epochDay + cadence.toLong())
                )
            )
        }
        return out.sortedWith(compareByDescending<SharedRecurringBill> { it.occurrences }.thenByDescending { it.averageAmount })
    }

    /** Howard Hinnant's civil-from-days / days-from-civil pure math (zero java.time dependency). */
    internal fun parseIsoDateToEpochDay(iso: String): Long? {
        if (iso.length < 10 || iso[4] != '-' || iso[7] != '-') return null
        val y = iso.substring(0, 4).toLongOrNull() ?: return null
        val m = iso.substring(5, 7).toLongOrNull() ?: return null
        val d = iso.substring(8, 10).toLongOrNull() ?: return null
        if (m !in 1..12 || d !in 1..31) return null
        val adjY = if (m <= 2) y - 1 else y
        val era = (if (adjY >= 0) adjY else adjY - 399) / 400
        val yoe = adjY - era * 400
        val mp = m + if (m > 2) -3 else 9
        val doy = (153 * mp + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    internal fun epochDayToIsoDate(zIn: Long): String {
        val z = zIn + 719468
        val era = (if (z >= 0) z else z - 146096) / 146097
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        var y = yoe + era * 400
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = mp + if (mp < 10) 3 else -9
        if (m <= 2) y += 1
        return "${y.toString().padStart(4, '0')}-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
    }
}

object FiSharedAccounting {
    /**
     * Generates an ERPNext Data Import-compatible CSV bundle for `Purchase Invoice` or `Expense Claim`.
     */
    fun buildErpNextCsv(
        rows: List<SharedReceiptInput>,
        targetDoctype: String = "Purchase Invoice"
    ): String {
        val isExpenseClaim = targetDoctype.equals("Expense Claim", ignoreCase = true)
        val sb = StringBuilder()
        if (isExpenseClaim) {
            sb.append("fi_receipt,posting_date,expense_type,description,amount,currency,sanctioned_amount,merchant\n")
            for (r in rows) {
                val amt = r.total ?: 0.0
                val fields = listOf(
                    r.remoteName ?: r.id,
                    r.dateIso.take(10),
                    r.category.ifBlank { "Uncategorized" },
                    "${r.merchant.ifBlank { "Expense" }} (${r.category})",
                    format2(amt),
                    FiSharedAnalytics.normalizedCurrency(r.currency),
                    format2(amt),
                    r.merchant
                )
                sb.append(fields.joinToString(",") { escCsv(it) }).append('\n')
            }
        } else {
            sb.append("fi_receipt,supplier,posting_date,bill_no,currency,expense_category,tax_id,tax_amount,grand_total,scope\n")
            for (r in rows) {
                val fields = listOf(
                    r.remoteName ?: r.id,
                    r.merchant.ifBlank { "Unknown Supplier" },
                    r.dateIso.take(10),
                    r.remoteName ?: r.id.take(12),
                    FiSharedAnalytics.normalizedCurrency(r.currency),
                    r.category.ifBlank { "Uncategorized" },
                    r.taxId.orEmpty(),
                    format2(r.taxAmount ?: 0.0),
                    format2(r.total ?: 0.0),
                    r.scope
                )
                sb.append(fields.joinToString(",") { escCsv(it) }).append('\n')
            }
        }
        return sb.toString()
    }

    private fun format2(v: Double): String {
        val cents = round(v * 100.0).toLong()
        val sign = if (cents < 0) "-" else ""
        val absCents = abs(cents)
        return "$sign${absCents / 100}.${(absCents % 100).toString().padStart(2, '0')}"
    }

    private fun escCsv(s: String): String =
        if (s.contains(',') || s.contains('"') || s.contains('\n') || s.contains('\r')) {
            "\"${s.replace("\"", "\"\"")}\""
        } else s

    fun buildReimbursementCsv(rows: List<SharedUserReimbursement>): String {
        val sb = StringBuilder("user,full_name,currency,pending_total,approved_total,reimbursed_total,monthly_cap,over_cap\n")
        for (r in rows) {
            val fields = listOf(
                r.user,
                r.fullName,
                r.currency,
                format2(r.pendingTotal),
                format2(r.approvedTotal),
                format2(r.reimbursedTotal),
                if (r.monthlyCap > 0.0) format2(r.monthlyCap) else "",
                if (r.isOverCap) "yes" else "no"
            )
            sb.append(fields.joinToString(",") { escCsv(it) }).append('\n')
        }
        return sb.toString()
    }
}

enum class SharedApprovalStatus(val rawValue: String, val displayName: String) {
    PENDING_REVIEW("pending_review", "Pending"),
    APPROVED("approved", "Approved"),
    REIMBURSED("reimbursed", "Reimbursed"),
    REJECTED("rejected", "Rejected");

    companion object {
        fun fromRaw(raw: String?): SharedApprovalStatus = when (raw?.trim()?.lowercase()) {
            "approved" -> APPROVED
            "reimbursed" -> REIMBURSED
            "rejected" -> REJECTED
            else -> PENDING_REVIEW
        }
    }
}

data class SharedReceiptSplit(
    val category: String,
    val scope: String,
    val percentage: Double,
    val amount: Double
)

data class SharedUserReimbursement(
    val user: String,
    val fullName: String,
    val currency: String,
    val pendingTotal: Double,
    val approvedTotal: Double,
    val reimbursedTotal: Double,
    val monthlyCap: Double = 0.0
) {
    val totalClaimed: Double get() = pendingTotal + approvedTotal + reimbursedTotal
    val isOverCap: Boolean get() = monthlyCap > 0.0 && totalClaimed > monthlyCap
}

enum class TaxPreset(val code: String, val displayName: String, val vatRatePercent: Double, val taxIdLabel: String) {
    ZM("ZM", "Zambia · ZRA (16%)", 16.0, "TPIN"),
    ZA("ZA", "South Africa · SARS (15%)", 15.0, "VAT Reg"),
    KE("KE", "Kenya · KRA (16%)", 16.0, "KRA PIN"),
    GB("GB", "UK · HMRC (20%)", 20.0, "VAT No"),
    US("US", "US · Sales Tax", 0.0, "EIN"),
    NONE("NONE", "None / Custom", 0.0, "Tax ID");

    companion object {
        fun fromCode(raw: String?): TaxPreset =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: ZM
    }
}

object FiSharedTax {
    private val zmTpinRegex = Regex("""(?i)\b(?:TPIN|T\.?P\.?I\.?N\.?)\s*[:#\-]?\s*(\d{10})\b""")
    private val zaVatRegex = Regex("""(?i)\b(?:VAT(?:\s*NO|\s*REG)?)\s*[:#\-]?\s*(\d{10})\b""")
    private val kePinRegex = Regex("""(?i)\b(?:PIN|KRA)\s*[:#\-]?\s*([AP]\d{9}[A-Z])\b""")
    private val gbVatRegex = Regex("""(?i)\b(GB\s?\d{9})\b""")
    private val genericTaxIdRegex = Regex("""(?i)\b(?:TAX\s*ID|TIN|VAT\s*NO|EIN)\s*[:#\-]?\s*([A-Z0-9\-]{6,15})\b""")

    fun extractTaxId(ocrText: String, preset: TaxPreset = TaxPreset.ZM): String? {
        if (ocrText.isBlank()) return null
        val match = when (preset) {
            TaxPreset.ZM -> zmTpinRegex.find(ocrText) ?: genericTaxIdRegex.find(ocrText)
            TaxPreset.ZA -> zaVatRegex.find(ocrText) ?: genericTaxIdRegex.find(ocrText)
            TaxPreset.KE -> kePinRegex.find(ocrText) ?: genericTaxIdRegex.find(ocrText)
            TaxPreset.GB -> gbVatRegex.find(ocrText) ?: genericTaxIdRegex.find(ocrText)
            TaxPreset.US, TaxPreset.NONE -> genericTaxIdRegex.find(ocrText)
        }
        return match?.groupValues?.getOrNull(1)?.replace(" ", "")?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
    }

    fun validateTaxAmount(subtotal: Double?, tax: Double?, total: Double?, preset: TaxPreset): Boolean {
        if (preset.vatRatePercent <= 0.0 || tax == null || tax <= 0.0) return true
        val base = subtotal ?: total?.let { it - tax } ?: return true
        if (base <= 0.0) return true
        val rate = (tax / base) * 100.0
        return abs(rate - preset.vatRatePercent) <= 2.5
    }
}
