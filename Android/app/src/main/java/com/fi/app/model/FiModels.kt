package com.fi.app.model

import com.fi.shared.SharedApprovalStatus
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Canonical release metadata shared across Android UI.
 * Versioning format: `0.<minor>.<x>` for releases, `0.<minor>.<x>.<y>` only for debug versions (`y > 0`), no `v` prefix.
 */
object FiAppInfo {
    const val MINOR = 7
    const val IMPROVEMENT = 3
    const val DEBUG = 0
    val VERSION: String = if (DEBUG > 0) "0.$MINOR.$IMPROVEMENT.$DEBUG" else "0.$MINOR.$IMPROVEMENT"
    const val AUTHOR_NAME = "Adam Dawoodjee"
    const val AUTHOR_DOMAIN = "adam.dawoodjee.com"
    const val AUTHOR_URL = "https://adam.dawoodjee.com"
    const val GITHUB_URL = "https://github.com/dawoodjee/fi-app"
    const val WEB_URL = "https://fi.bantoo.app"
}

/**
 * Pure-Kotlin data models sharing the exact camelCase JSON wire contract with
 * Apple `ReceiptCore`, `fi-mcp`, and Frappe `fi.api.*` (v0.3.0).
 */

enum class DocumentType(val rawValue: String, val displayName: String) {
    RECEIPT("receipt", "Receipt"),
    INVOICE("invoice", "Invoice");

    companion object {
        fun fromRaw(raw: String?): DocumentType =
            if (raw.equals("invoice", ignoreCase = true)) INVOICE else RECEIPT
    }
}

enum class ExpenseScope(val rawValue: String, val displayName: String) {
    PERSONAL("personal", "Personal"),
    BUSINESS("business", "Business");

    companion object {
        fun fromRaw(raw: String?): ExpenseScope =
            if (raw.equals("personal", ignoreCase = true)) PERSONAL else BUSINESS
    }
}

enum class ReceiptStatus(val rawValue: String, val displayName: String) {
    CAPTURED("captured", "Saved"),
    READY_FOR_AI("ready_for_ai", "Needs review"),
    EXTRACTED("extracted", "Verified"),
    SYNCED("synced", "Verified");

    companion object {
        fun fromRaw(raw: String?): ReceiptStatus = when (raw?.lowercase(Locale.ROOT)) {
            "captured" -> CAPTURED
            "extracted" -> EXTRACTED
            "synced" -> SYNCED
            else -> READY_FOR_AI
        }
    }
}

enum class PostScanBehavior(val rawValue: String, val displayName: String) {
    PREVIEW("preview", "Preview"),
    CONTINUOUS("continuous", "Batch");

    companion object {
        fun fromRaw(raw: String?): PostScanBehavior =
            if (raw.equals("continuous", ignoreCase = true)) CONTINUOUS else PREVIEW
    }
}

enum class ImageFilterMode(val rawValue: String, val displayName: String) {
    DOCUMENT_BW("document_bw", "B&W Doc"),
    ENHANCED("enhanced", "Enhanced"),
    ORIGINAL("original", "Original");

    companion object {
        fun fromRaw(raw: String?): ImageFilterMode = when (raw?.lowercase(Locale.ROOT)) {
            "enhanced" -> ENHANCED
            "original" -> ORIGINAL
            else -> DOCUMENT_BW
        }
    }
}

enum class WorkspaceStage(val rawValue: String, val displayName: String) {
    PILOT("pilot", "Pilot"),
    LIVE("live", "Live");

    companion object {
        fun fromRaw(raw: String?): WorkspaceStage =
            if (raw.equals("live", ignoreCase = true)) LIVE else PILOT
    }
}

enum class CompressionPreset(
    val rawValue: String,
    val title: String,
    val subtitle: String,
    val maxDimension: Int,
    val targetMaxBytes: Int,
    val initialQuality: Int
) {
    COMPACT("compact", "Compact", "Smallest files (~120 KB) for tight data plans", 1280, 140_000, 68),
    BALANCED("balanced", "Balanced", "Crisp text & totals (~220 KB per page)", 1600, 240_000, 75),
    HIGH("high", "High Clarity", "Best for faint ink or dense invoices (~320 KB)", 1920, 340_000, 82);

    companion object {
        fun fromRaw(raw: String?): CompressionPreset =
            entries.firstOrNull { it.rawValue.equals(raw, ignoreCase = true) } ?: BALANCED
    }
}

object ReceiptCategories {
    val defaultAll: List<String> = listOf(
        "Meals & Supplies",
        "Transport & Travel",
        "Software & Tools",
        "Office & Equipment",
        "Groceries",
        "Utilities & Internet",
        "Professional Services",
        "Health",
        "Uncategorized"
    )
}

data class LineItem(
    val id: String = UUID.randomUUID().toString().uppercase(Locale.ROOT),
    val description: String,
    val quantity: Double = 1.0,
    val unitPrice: Double,
    val amount: Double = quantity * unitPrice
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("description", description)
        put("quantity", quantity)
        put("unitPrice", unitPrice)
        put("amount", amount)
    }

    companion object {
        fun fromJson(obj: JSONObject): LineItem {
            val qty = obj.optDouble("quantity", 1.0).takeIf { !it.isNaN() && it > 0 } ?: 1.0
            val unit = obj.optDouble("unitPrice", 0.0).takeIf { !it.isNaN() } ?: 0.0
            val amt = obj.optDouble("amount", qty * unit).takeIf { !it.isNaN() } ?: (qty * unit)
            return LineItem(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString().uppercase(Locale.ROOT) },
                description = obj.optString("description", ""),
                quantity = qty,
                unitPrice = if (unit > 0) unit else (if (qty > 0) amt / qty else 0.0),
                amount = amt
            )
        }
    }
}

data class ReceiptAsset(
    val filename: String,
    val mimeType: String = "image/jpeg",
    val originalBytes: Int,
    val compressedBytes: Int,
    val width: Int,
    val height: Int,
    val filter: ImageFilterMode = ImageFilterMode.DOCUMENT_BW,
    val sha256: String = ""
) {
    val bytesSaved: Int get() = maxOf(0, originalBytes - compressedBytes)
    val savingsPercentage: Int
        get() = if (originalBytes <= 0) 0 else ((bytesSaved.toDouble() / originalBytes.toDouble()) * 100.0).toInt()

    fun toJson(): JSONObject = JSONObject().apply {
        put("filename", filename)
        put("mimeType", mimeType)
        put("originalBytes", originalBytes)
        put("compressedBytes", compressedBytes)
        put("width", width)
        put("height", height)
        put("filter", filter.rawValue)
        put("sha256", sha256)
    }

    companion object {
        fun fromJson(obj: JSONObject): ReceiptAsset = ReceiptAsset(
            filename = obj.optString("filename", ""),
            mimeType = obj.optString("mimeType", "image/jpeg"),
            originalBytes = obj.optInt("originalBytes", 0),
            compressedBytes = obj.optInt("compressedBytes", 0),
            width = obj.optInt("width", 0),
            height = obj.optInt("height", 0),
            filter = ImageFilterMode.fromRaw(obj.optString("filter", "document_bw")),
            sha256 = obj.optString("sha256", "")
        )
    }
}

data class FrappeSyncMeta(
    val remoteDocType: String = "Fi Receipt",
    val remoteName: String? = null,
    val syncedAt: String? = null,
    val linkedDoctype: String? = null,
    val linkedName: String? = null
) {
    val isSynced: Boolean get() = !remoteName.isNullOrBlank() && !syncedAt.isNullOrBlank()
    val isPromoted: Boolean get() = !linkedDoctype.isNullOrBlank() && !linkedName.isNullOrBlank()

    fun toJson(): JSONObject = JSONObject().apply {
        put("remoteDocType", remoteDocType)
        if (!remoteName.isNullOrBlank()) put("remoteName", remoteName)
        if (!syncedAt.isNullOrBlank()) put("syncedAt", syncedAt)
        if (!linkedDoctype.isNullOrBlank()) put("linkedDoctype", linkedDoctype)
        if (!linkedName.isNullOrBlank()) put("linkedName", linkedName)
    }

    companion object {
        fun fromJson(obj: JSONObject?): FrappeSyncMeta {
            if (obj == null) return FrappeSyncMeta()
            return FrappeSyncMeta(
                remoteDocType = obj.optString("remoteDocType", "Fi Receipt"),
                remoteName = obj.optString("remoteName").takeIf { it.isNotBlank() && it != "null" },
                syncedAt = obj.optString("syncedAt").takeIf { it.isNotBlank() && it != "null" },
                linkedDoctype = obj.optString("linkedDoctype").takeIf { it.isNotBlank() && it != "null" },
                linkedName = obj.optString("linkedName").takeIf { it.isNotBlank() && it != "null" }
            )
        }
    }
}

data class VendorRule(
    val pattern: String,
    val merchant: String,
    val category: String = "Uncategorized",
    val scope: ExpenseScope = ExpenseScope.BUSINESS,
    val currency: String = "ZMW",
    val count: Int = 1,
    val updatedAt: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("pattern", pattern)
        put("merchant", merchant)
        put("category", category)
        put("scope", scope.rawValue)
        put("currency", currency.uppercase(Locale.ROOT))
        put("count", count)
        put("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(obj: JSONObject): VendorRule = VendorRule(
            pattern = obj.optString("pattern", "").trim().lowercase(Locale.ROOT),
            merchant = obj.optString("merchant", ""),
            category = obj.optString("category", "Uncategorized").ifBlank { "Uncategorized" },
            scope = ExpenseScope.fromRaw(obj.optString("scope", "business")),
            currency = obj.optString("currency", "ZMW").ifBlank { "ZMW" }.uppercase(Locale.ROOT),
            count = obj.optInt("count", 1),
            updatedAt = obj.optString("updatedAt", "")
        )
    }
}

data class CurrencyBudget(
    val currency: String,
    val monthlyLimit: Double = 0.0,
    val categoryLimits: Map<String, Double> = emptyMap()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("currency", currency.uppercase(Locale.ROOT))
        put("monthlyLimit", monthlyLimit)
        put("categoryLimits", JSONObject().apply {
            categoryLimits.filter { it.value > 0 }.forEach { (k, v) -> put(k, v) }
        })
    }

    companion object {
        fun fromJson(fallbackCurrency: String, obj: JSONObject): CurrencyBudget {
            val catObj = obj.optJSONObject("categoryLimits")
            val cats = mutableMapOf<String, Double>()
            if (catObj != null) {
                val keys = catObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = catObj.optDouble(k, 0.0)
                    if (!v.isNaN() && v > 0) cats[k] = v
                }
            }
            return CurrencyBudget(
                currency = obj.optString("currency", fallbackCurrency).ifBlank { fallbackCurrency }.uppercase(Locale.ROOT),
                monthlyLimit = maxOf(0.0, obj.optDouble("monthlyLimit", 0.0).takeIf { !it.isNaN() } ?: 0.0),
                categoryLimits = cats
            )
        }
    }
}

data class ReceiptSplit(
    val id: String = UUID.randomUUID().toString().uppercase(Locale.ROOT),
    val category: String,
    val scope: ExpenseScope = ExpenseScope.BUSINESS,
    val percentage: Double,
    val amount: Double
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("category", category)
        put("scope", scope.rawValue)
        put("percentage", percentage)
        put("amount", amount)
    }

    companion object {
        fun fromJson(obj: JSONObject): ReceiptSplit = ReceiptSplit(
            id = obj.optString("id").ifBlank { UUID.randomUUID().toString().uppercase(Locale.ROOT) },
            category = obj.optString("category", "Uncategorized"),
            scope = ExpenseScope.fromRaw(obj.optString("scope", "business")),
            percentage = obj.optDouble("percentage", 0.0),
            amount = obj.optDouble("amount", 0.0)
        )
    }
}

data class ReceiptRecord(
    val id: String = UUID.randomUUID().toString().uppercase(Locale.ROOT),
    val documentType: DocumentType = DocumentType.RECEIPT,
    val scope: ExpenseScope = ExpenseScope.BUSINESS,
    val status: ReceiptStatus = ReceiptStatus.READY_FOR_AI,
    val merchant: String = "",
    val transactionDate: String = FiDates.nowIso(),
    val currency: String = "ZMW",
    val subtotal: Double? = null,
    val taxAmount: Double? = null,
    val taxId: String? = null,
    val total: Double? = null,
    val category: String = "Uncategorized",
    val paymentMethod: String = "",
    val notes: String = "",
    val ocrText: String? = null,
    val owner: String? = null,
    val ownerFullName: String? = null,
    val isHandwritten: Boolean = false,
    val confidenceScore: Double? = null,
    val uncertainFields: List<String> = emptyList(),
    val userCorrected: Boolean = false,
    val approvalStatus: SharedApprovalStatus = SharedApprovalStatus.PENDING_REVIEW,
    val approvedBy: String? = null,
    val approvedAt: String? = null,
    val splits: List<ReceiptSplit> = emptyList(),
    val needsUpload: Boolean = false,
    val localUpdatedAt: Long = 0L,
    val lineItems: List<LineItem> = emptyList(),
    val asset: ReceiptAsset? = null,
    val frappeSync: FrappeSyncMeta = FrappeSyncMeta(),
    val createdAt: String = FiDates.nowIso()
) {
    val displayTitle: String
        get() = merchant.trim().ifEmpty { "Untitled ${documentType.displayName}" }

    val needsReview: Boolean
        get() = uncertainFields.isNotEmpty() && !userCorrected &&
            status != ReceiptStatus.EXTRACTED && status != ReceiptStatus.SYNCED

    fun toJson(pretty: Boolean = false): String {
        val obj = toJsonObject()
        return if (pretty) obj.toString(2) else obj.toString()
    }

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("documentType", documentType.rawValue)
        put("scope", scope.rawValue)
        put("status", status.rawValue)
        put("merchant", merchant)
        put("transactionDate", transactionDate)
        put("currency", currency.uppercase(Locale.ROOT))
        if (subtotal != null) put("subtotal", subtotal) else put("subtotal", JSONObject.NULL)
        if (taxAmount != null) put("taxAmount", taxAmount) else put("taxAmount", JSONObject.NULL)
        if (!taxId.isNullOrBlank()) put("taxId", taxId)
        if (total != null) put("total", total) else put("total", JSONObject.NULL)
        put("category", category)
        put("paymentMethod", paymentMethod)
        put("notes", notes)
        if (!ocrText.isNullOrBlank()) put("ocrText", ocrText)
        if (!owner.isNullOrBlank()) put("owner", owner)
        if (!ownerFullName.isNullOrBlank()) put("ownerFullName", ownerFullName)
        put("isHandwritten", isHandwritten)
        if (confidenceScore != null) put("confidenceScore", confidenceScore)
        put("uncertainFields", JSONArray(uncertainFields))
        put("userCorrected", userCorrected)
        put("approvalStatus", approvalStatus.rawValue)
        if (!approvedBy.isNullOrBlank()) put("approvedBy", approvedBy)
        if (!approvedAt.isNullOrBlank()) put("approvedAt", approvedAt)
        put("splits", JSONArray().apply { splits.forEach { put(it.toJson()) } })
        put("needsUpload", needsUpload)
        put("localUpdatedAt", localUpdatedAt)
        put("lineItems", JSONArray().apply { lineItems.forEach { put(it.toJson()) } })
        if (asset != null) put("asset", asset.toJson())
        put("frappeSync", frappeSync.toJson())
        put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(obj: JSONObject): ReceiptRecord {
            val itemsArr = obj.optJSONArray("lineItems")
            val items = mutableListOf<LineItem>()
            if (itemsArr != null) {
                for (i in 0 until itemsArr.length()) {
                    itemsArr.optJSONObject(i)?.let { items.add(LineItem.fromJson(it)) }
                }
            }
            val uncArr = obj.optJSONArray("uncertainFields")
            val unc = mutableListOf<String>()
            if (uncArr != null) {
                for (i in 0 until uncArr.length()) {
                    val s = uncArr.optString(i, "")
                    if (s.isNotBlank()) unc.add(s)
                }
            }
            val assetObj = obj.optJSONObject("asset")
            return ReceiptRecord(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString().uppercase(Locale.ROOT) },
                documentType = DocumentType.fromRaw(obj.optString("documentType")),
                scope = ExpenseScope.fromRaw(obj.optString("scope")),
                status = ReceiptStatus.fromRaw(obj.optString("status")),
                merchant = obj.optString("merchant", ""),
                transactionDate = obj.optString("transactionDate").ifBlank { FiDates.nowIso() },
                currency = obj.optString("currency", "ZMW").ifBlank { "ZMW" }.uppercase(Locale.ROOT),
                subtotal = obj.optNullableDouble("subtotal"),
                taxAmount = obj.optNullableDouble("taxAmount"),
                taxId = obj.optString("taxId").takeIf { it.isNotBlank() && it != "null" },
                total = obj.optNullableDouble("total"),
                category = obj.optString("category", "Uncategorized").ifBlank { "Uncategorized" },
                paymentMethod = obj.optString("paymentMethod", ""),
                notes = obj.optString("notes", ""),
                ocrText = obj.optString("ocrText").takeIf { it.isNotBlank() && it != "null" },
                owner = obj.optString("owner").takeIf { it.isNotBlank() && it != "null" },
                ownerFullName = obj.optString("ownerFullName").takeIf { it.isNotBlank() && it != "null" },
                isHandwritten = obj.optBoolean("isHandwritten", false),
                confidenceScore = obj.optNullableDouble("confidenceScore"),
                uncertainFields = unc,
                userCorrected = obj.optBoolean("userCorrected", false),
                approvalStatus = SharedApprovalStatus.fromRaw(obj.optString("approvalStatus")),
                approvedBy = obj.optString("approvedBy").takeIf { it.isNotBlank() && it != "null" },
                approvedAt = obj.optString("approvedAt").takeIf { it.isNotBlank() && it != "null" },
                splits = obj.optJSONArray("splits")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(ReceiptSplit::fromJson) }
                }.orEmpty(),
                needsUpload = obj.optBoolean("needsUpload", false),
                localUpdatedAt = obj.optLong("localUpdatedAt", 0L),
                lineItems = items,
                asset = if (assetObj != null) ReceiptAsset.fromJson(assetObj) else null,
                frappeSync = FrappeSyncMeta.fromJson(obj.optJSONObject("frappeSync")),
                createdAt = obj.optString("createdAt").ifBlank { FiDates.nowIso() }
            )
        }
    }
}

data class FrappeSession(
    val siteURL: String = "https://fi.bantoo.app",
    val user: String,
    val fullName: String,
    val apiKey: String,
    val apiSecret: String,
    val companyName: String = "",
    val workspaceStage: WorkspaceStage = WorkspaceStage.PILOT,
    val suggestedCompanies: List<String> = emptyList(),
    val setupCompleted: Boolean = false,
    val roles: List<String> = emptyList(),
    val isSystemManager: Boolean = false,
    val isAdmin: Boolean = false,
    val defaultCurrency: String = "ZMW",
    val defaultScope: ExpenseScope = ExpenseScope.BUSINESS,
    val teamVisibility: String = "own_only",
    val aiMode: String = "shared_mcp",
    val aiProvider: String = "gemini",
    val aiModel: String = "gemini-2.5-flash",
    val hasServerAIKey: Boolean = false,
    val erpnextUrl: String = "",
    val erpnextCompany: String = "",
    val hasERPNextCredentials: Boolean = false,
    val categories: List<String> = ReceiptCategories.defaultAll,
    val budgets: Map<String, CurrencyBudget> = emptyMap(),
    val vendorRules: List<VendorRule> = emptyList()
) {
    val accountID: String get() = "${siteURL.lowercase(Locale.ROOT)}|${user.lowercase(Locale.ROOT)}"
    val authorizationHeader: String get() = "token $apiKey:$apiSecret"

    val displayCompanyName: String
        get() = companyName.trim().ifEmpty { humanizedCompanyName(siteURL) }

    val roleLabel: String
        get() = when {
            isSystemManager -> "Admin"
            isAdmin -> "Manager"
            else -> "Member"
        }

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("siteURL", siteURL)
        put("user", user)
        put("fullName", fullName)
        put("apiKey", apiKey)
        put("apiSecret", apiSecret)
        put("companyName", companyName)
        put("workspaceStage", workspaceStage.rawValue)
        put("suggestedCompanies", JSONArray(suggestedCompanies))
        put("setupCompleted", setupCompleted)
        put("roles", JSONArray(roles))
        put("isSystemManager", isSystemManager)
        put("isAdmin", isAdmin)
        put("defaultCurrency", defaultCurrency)
        put("defaultScope", defaultScope.rawValue)
        put("teamVisibility", teamVisibility)
        put("aiMode", aiMode)
        put("aiProvider", aiProvider)
        put("aiModel", aiModel)
        put("hasServerAIKey", hasServerAIKey)
        put("erpnextUrl", erpnextUrl)
        put("erpnextCompany", erpnextCompany)
        put("hasERPNextCredentials", hasERPNextCredentials)
        put("categories", JSONArray(categories))
        put("budgets", JSONObject().apply { budgets.forEach { (k, v) -> put(k, v.toJson()) } })
        put("vendorRules", JSONArray().apply { vendorRules.forEach { put(it.toJson()) } })
    }

    companion object {
        fun normalizeSiteURL(raw: String): String {
            var trimmed = raw.trim()
            if (trimmed.isEmpty()) return "https://fi.bantoo.app"
            if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
                trimmed = "https://$trimmed"
            }
            return trimmed.trimEnd('/')
        }

        fun humanizedCompanyName(siteURL: String): String {
            val host = try {
                java.net.URI(normalizeSiteURL(siteURL)).host?.lowercase(Locale.ROOT) ?: ""
            } catch (_: Exception) {
                ""
            }
            if (host.isEmpty()) return "Workspace"
            val parts = host.split('.').toMutableList()
            val prefixes = setOf("fi", "app", "erp", "www", "receipts", "portal")
            val suffixes = setOf("app", "com", "org", "net", "co", "zm", "io", "casa", "uk", "za")
            while (parts.size > 1 && parts.first() in prefixes) parts.removeAt(0)
            while (parts.size > 1 && parts.last() in suffixes) parts.removeAt(parts.size - 1)
            val stem = parts.firstOrNull() ?: host
            return stem.replace('-', ' ').replace('_', ' ').split(' ')
                .filter { it.isNotBlank() }
                .joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
        }

        fun fromProfileJson(
            obj: JSONObject,
            fallbackSite: String,
            fallbackApiKey: String = "",
            fallbackApiSecret: String = ""
        ): FrappeSession {
            val roles = obj.optStringList("roles")
            val sysMgr = obj.optBoolean("is_system_manager", "System Manager" in roles)
            val adm = obj.optBoolean("is_admin", sysMgr || "Accounts Manager" in roles)
            val cats = obj.optStringList("categories").ifEmpty { ReceiptCategories.defaultAll }
            val budsObj = obj.optJSONObject("budgets")
            val buds = mutableMapOf<String, CurrencyBudget>()
            if (budsObj != null) {
                val keys = budsObj.keys()
                while (keys.hasNext()) {
                    val cur = keys.next()
                    budsObj.optJSONObject(cur)?.let { buds[cur.uppercase(Locale.ROOT)] = CurrencyBudget.fromJson(cur, it) }
                }
            }
            val rulesArr = obj.optJSONArray("vendor_rules")
            val rules = mutableListOf<VendorRule>()
            if (rulesArr != null) {
                for (i in 0 until rulesArr.length()) {
                    rulesArr.optJSONObject(i)?.let { rules.add(VendorRule.fromJson(it)) }
                }
            }
            val user = obj.optString("user", "")
            return FrappeSession(
                siteURL = normalizeSiteURL(obj.optString("site").ifBlank { fallbackSite }),
                user = user,
                fullName = obj.optString("full_name").ifBlank { user },
                apiKey = obj.optString("api_key").ifBlank { fallbackApiKey },
                apiSecret = obj.optString("api_secret").ifBlank { fallbackApiSecret },
                companyName = obj.optString("company_name", ""),
                workspaceStage = WorkspaceStage.fromRaw(obj.optString("workspace_stage", "pilot")),
                suggestedCompanies = obj.optStringList("suggested_companies"),
                setupCompleted = obj.optBoolean("setup_completed", false),
                roles = roles,
                isSystemManager = sysMgr,
                isAdmin = adm,
                defaultCurrency = obj.optString("default_currency", "ZMW").ifBlank { "ZMW" }.uppercase(Locale.ROOT),
                defaultScope = ExpenseScope.fromRaw(obj.optString("default_scope", "business")),
                teamVisibility = obj.optString("team_visibility", "own_only").ifBlank { "own_only" },
                aiMode = obj.optString("ai_mode", "shared_mcp").ifBlank { "shared_mcp" },
                aiProvider = obj.optString("ai_provider", "gemini").ifBlank { "gemini" },
                aiModel = obj.optString("ai_model", "gemini-2.5-flash").ifBlank { "gemini-2.5-flash" },
                hasServerAIKey = obj.optBoolean("has_server_ai_key", false),
                erpnextUrl = obj.optString("erpnext_url", ""),
                erpnextCompany = obj.optString("erpnext_company", ""),
                hasERPNextCredentials = obj.optBoolean("has_erpnext_credentials", false),
                categories = cats,
                budgets = buds,
                vendorRules = rules
            )
        }

        fun fromStorageJson(obj: JSONObject): FrappeSession {
            val roles = obj.optStringList("roles")
            val sysMgr = obj.optBoolean("isSystemManager", "System Manager" in roles)
            val cats = obj.optStringList("categories").ifEmpty { ReceiptCategories.defaultAll }
            val budsObj = obj.optJSONObject("budgets")
            val buds = mutableMapOf<String, CurrencyBudget>()
            if (budsObj != null) {
                val keys = budsObj.keys()
                while (keys.hasNext()) {
                    val cur = keys.next()
                    budsObj.optJSONObject(cur)?.let { buds[cur.uppercase(Locale.ROOT)] = CurrencyBudget.fromJson(cur, it) }
                }
            }
            val rulesArr = obj.optJSONArray("vendorRules")
            val rules = mutableListOf<VendorRule>()
            if (rulesArr != null) {
                for (i in 0 until rulesArr.length()) {
                    rulesArr.optJSONObject(i)?.let { rules.add(VendorRule.fromJson(it)) }
                }
            }
            val user = obj.optString("user", "")
            return FrappeSession(
                siteURL = normalizeSiteURL(obj.optString("siteURL", "https://fi.bantoo.app")),
                user = user,
                fullName = obj.optString("fullName").ifBlank { user },
                apiKey = obj.optString("apiKey", ""),
                apiSecret = obj.optString("apiSecret", ""),
                companyName = obj.optString("companyName", ""),
                workspaceStage = WorkspaceStage.fromRaw(obj.optString("workspaceStage", "pilot")),
                suggestedCompanies = obj.optStringList("suggestedCompanies"),
                setupCompleted = obj.optBoolean("setupCompleted", false),
                roles = roles,
                isSystemManager = sysMgr,
                isAdmin = obj.optBoolean("isAdmin", sysMgr || "Accounts Manager" in roles),
                defaultCurrency = obj.optString("defaultCurrency", "ZMW").ifBlank { "ZMW" }.uppercase(Locale.ROOT),
                defaultScope = ExpenseScope.fromRaw(obj.optString("defaultScope", "business")),
                teamVisibility = obj.optString("teamVisibility", "own_only").ifBlank { "own_only" },
                aiMode = obj.optString("aiMode", "shared_mcp").ifBlank { "shared_mcp" },
                aiProvider = obj.optString("aiProvider", "gemini").ifBlank { "gemini" },
                aiModel = obj.optString("aiModel", "gemini-2.5-flash").ifBlank { "gemini-2.5-flash" },
                hasServerAIKey = obj.optBoolean("hasServerAIKey", false),
                erpnextUrl = obj.optString("erpnextUrl", ""),
                erpnextCompany = obj.optString("erpnextCompany", ""),
                hasERPNextCredentials = obj.optBoolean("hasERPNextCredentials", false),
                categories = cats,
                budgets = buds,
                vendorRules = rules
            )
        }
    }
}

data class TeamInviteLink(
    val site: String,
    val code: String,
    val qrPayload: String,
    val user: String,
    val fullName: String,
    val role: String,
    val companyName: String,
    val expiresIn: Int
)

object FiDates {
    private val isoFmt: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT

    fun nowIso(): String = isoFmt.format(Instant.now().atOffset(ZoneOffset.UTC))

    fun toLocalDate(iso: String): LocalDate {
        val clean = iso.trim()
        if (clean.length >= 10) {
            try {
                return LocalDate.parse(clean.substring(0, 10))
            } catch (_: Exception) {
            }
        }
        return LocalDate.now(ZoneOffset.UTC)
    }

    fun shortDisplay(iso: String): String {
        val d = toLocalDate(iso)
        return d.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
    }

    fun mediumDisplay(iso: String): String {
        val d = toLocalDate(iso)
        return d.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
    }
}

object FiFormat {
    fun money(amount: Double, currency: String = "ZMW"): String {
        val cur = currency.trim().ifEmpty { "ZMW" }.uppercase(Locale.ROOT)
        val formatted = String.format(Locale.US, "%,.2f", amount)
        return when (cur) {
            "USD" -> "$$formatted"
            "EUR" -> "€$formatted"
            "GBP" -> "£$formatted"
            "ZMW" -> "K$formatted"
            "ZAR" -> "R$formatted"
            else -> "$cur $formatted"
        }
    }

    fun bytes(bytes: Int): String =
        if (bytes >= 1_000_000) String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
        else "${maxOf(1, bytes / 1_000)} KB"

    fun qty(qty: Double): String =
        if (qty % 1.0 == 0.0) qty.toInt().toString() else String.format(Locale.US, "%.2f", qty)
}

internal fun JSONObject.optNullableDouble(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    val v = optDouble(key, Double.NaN)
    return if (v.isNaN()) null else v
}

internal fun JSONObject.optStringList(key: String): List<String> {
    val arr = optJSONArray(key) ?: return emptyList()
    val out = mutableListOf<String>()
    for (i in 0 until arr.length()) {
        val s = arr.optString(i, "").trim()
        if (s.isNotEmpty()) out.add(s)
    }
    return out
}
