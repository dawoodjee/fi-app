package com.fi.app.sync

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fi.app.core.DuplicateMatch
import com.fi.app.core.FiAnalytics
import com.fi.app.core.FiLocalAI
import com.fi.app.core.FiQuickParser
import com.fi.app.core.LocalAIConfig
import com.fi.app.core.PhotoPriceMatch
import com.fi.app.core.QuickParsedReceipt
import com.fi.shared.FiSharedAnalytics
import com.fi.shared.FiSharedInfo
import com.fi.shared.FiSharedTax
import com.fi.shared.TaxPreset
import com.fi.app.model.FiAppInfo
import com.fi.app.model.CompressionPreset
import com.fi.app.model.CurrencyBudget
import com.fi.app.model.DocumentType
import com.fi.app.model.ExpenseScope
import com.fi.app.model.FrappeSession
import com.fi.app.model.ImageFilterMode
import com.fi.app.model.PostScanBehavior
import com.fi.app.model.ReceiptAsset
import com.fi.app.model.ReceiptCategories
import com.fi.app.model.ReceiptRecord
import com.fi.app.model.ReceiptStatus
import com.fi.app.model.TeamInviteLink
import com.fi.app.model.VendorRule
import com.fi.app.model.WorkspaceStage
import com.fi.app.ReceiptImagePrep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Pure-Kotlin reactive store with a non-jamming single-flight Coroutine `SyncQueue`:
 * - Instant optimistic local writes (<20ms) — capture & edits NEVER block on network
 * - Serialized background upload worker (`uploadMutex`) with retry backoff
 * - Anti-clobber remote pulls (`pullMutex`): unsynced local edits (`needsUpload = true`) never overwritten
 * - Per-account isolated JSON persistence, learned vendor rules, custom categories, budgets, Pilot → Go Live
 */
data class QuickCaptureOutcome(
    val record: ReceiptRecord,
    val qualityScore: Double,
    val isGoodQuality: Boolean,
    val mathVerified: Boolean,
    val isHandwritten: Boolean,
    val duplicateMatch: DuplicateMatch? = null,
    val pendingFile: File? = null,
    val qualityWarning: String? = null
)

class FiStore(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val uploadMutex = Mutex()
    private val pullMutex = Mutex()
    private var uploadPendingAgain = false

    private val prefs = context.getSharedPreferences("fi_app_v3", Context.MODE_PRIVATE)
    private val imagesDir = File(context.filesDir, "receipts").apply { mkdirs() }
    private val deviceLabel = "Fi ${Build.MANUFACTURER.replaceFirstChar { it.uppercaseChar() }} ${Build.MODEL}"

    var receipts by mutableStateOf<List<ReceiptRecord>>(emptyList())
        private set
    var savedSessions by mutableStateOf<List<FrappeSession>>(emptyList())
        private set
    var activeAccountID by mutableStateOf<String?>(null)
        private set

    var isProcessingCapture by mutableStateOf(false)
        private set
    var isSyncingBatch by mutableStateOf(false)
        private set
    var isPulling by mutableStateOf(false)
        private set
    var lastSyncError by mutableStateOf<String?>(null)
    var availableUpdateVersion by mutableStateOf<String?>(null)
        private set
    var availableUpdateUrl by mutableStateOf("https://github.com/dawoodjee/fi-app/releases/latest")
        private set
    var availableUpdateApkUrl by mutableStateOf("https://github.com/dawoodjee/fi-app/releases/latest/download/fi-android.apk")
        private set
    var availableUpdateNotes by mutableStateOf<String?>(null)
        private set
    var lastRefreshAtMs by mutableStateOf(0L)
        private set
    var hasOfferedLocalModelDownload by mutableStateOf(prefs.getBoolean("local_ai_offered_v1", false))
        private set

    val isFullySynced: Boolean
        get() = isSignedIn && !isPulling && !isSyncingBatch && pendingSyncCount == 0 && lastSyncError == null

    var postScanMode by mutableStateOf(PostScanBehavior.fromRaw(prefs.getString("post_scan_mode", "preview")))
        private set
    var lastUsedScope by mutableStateOf(ExpenseScope.fromRaw(prefs.getString("last_scope", "business")))
        private set
    var lastUsedCategory by mutableStateOf(prefs.getString("last_category", "Uncategorized") ?: "Uncategorized")
        private set
    var compressionPreset by mutableStateOf(CompressionPreset.fromRaw(prefs.getString("compression_preset", "balanced")))
        private set
    var showTechnicalDetails by mutableStateOf(prefs.getBoolean("show_technical", false))
        private set
    var localAIConfig by mutableStateOf(
        LocalAIConfig(
            enabled = prefs.getBoolean("local_ai_enabled", false),
            endpointUrl = prefs.getString("local_ai_url", "http://127.0.0.1:11434/v1/chat/completions")
                ?: "http://127.0.0.1:11434/v1/chat/completions",
            model = prefs.getString("local_ai_model", "qwen2.5:1.5b") ?: "qwen2.5:1.5b",
            selectedLocalModelId = prefs.getString("local_ai_model_id", null),
            useCustomEndpoint = prefs.getBoolean("local_ai_custom_endpoint", false)
        )
    )
        private set

    val needsReviewReceipts: List<ReceiptRecord>
        get() = receipts.filter { it.status == ReceiptStatus.READY_FOR_AI || (it.total ?: 0.0) <= 0.0 }

    val knownMerchants: List<String>
        get() = receipts.mapNotNull { it.merchant.trim().takeIf { m -> m.isNotEmpty() } }.distinct()

    var localCategories by mutableStateOf<List<String>>(loadLocalCategories())
        private set
    var localBudgets by mutableStateOf<Map<String, CurrencyBudget>>(loadLocalBudgets())
        private set
    var localVendorRules by mutableStateOf<List<VendorRule>>(loadLocalVendorRules())
        private set

    val activeSession: FrappeSession?
        get() = savedSessions.firstOrNull { it.accountID == activeAccountID } ?: savedSessions.firstOrNull()

    val isSignedIn: Boolean get() = activeSession != null
    val isSystemManager: Boolean get() = activeSession?.isSystemManager == true
    val activeCompanyName: String get() = activeSession?.displayCompanyName ?: "Personal"
    val workspaceStage: WorkspaceStage get() = activeSession?.workspaceStage ?: WorkspaceStage.PILOT
    val defaultCurrency: String get() = activeSession?.defaultCurrency ?: "ZMW"
    val pendingSyncCount: Int get() = receipts.count { it.needsUpload || !it.frappeSync.isSynced }

    val activeCategories: List<String>
        get() {
            val source = activeSession?.categories?.takeIf { it.isNotEmpty() } ?: localCategories
            val seen = mutableSetOf<String>()
            val out = mutableListOf<String>()
            for (c in source) {
                val t = c.trim()
                if (t.isNotEmpty() && seen.add(t.lowercase(Locale.ROOT))) out.add(t)
            }
            if ("uncategorized" !in seen) out.add("Uncategorized")
            return out
        }

    val activeBudgets: Map<String, CurrencyBudget>
        get() = activeSession?.budgets?.takeIf { it.isNotEmpty() } ?: localBudgets

    val activeVendorRules: List<VendorRule>
        get() {
            val merged = localVendorRules.toMutableList()
            activeSession?.vendorRules?.forEach { r ->
                if (merged.none { it.pattern == r.pattern }) merged.add(r)
            }
            return merged
        }

    init {
        loadSessionsAndReceipts()
        if (isSignedIn) {
            scope.launch {
                refreshProfile()
                pullFromFrappe()
                enqueueBackgroundSync()
                checkForUpdate()
            }
        } else {
            scope.launch { checkForUpdate() }
        }
    }

    // MARK: - Preferences

    fun updatePostScanMode(mode: PostScanBehavior) {
        postScanMode = mode
        prefs.edit().putString("post_scan_mode", mode.rawValue).apply()
    }

    fun updateLastUsedScope(s: ExpenseScope) {
        lastUsedScope = s
        prefs.edit().putString("last_scope", s.rawValue).apply()
    }

    fun updateShowTechnical(show: Boolean) {
        showTechnicalDetails = show && isSystemManager
        prefs.edit().putBoolean("show_technical", showTechnicalDetails).apply()
    }

    fun updateCompressionPreset(preset: CompressionPreset) {
        compressionPreset = preset
        prefs.edit().putString("compression_preset", preset.rawValue).apply()
    }

    fun updateLocalAIConfig(config: LocalAIConfig) {
        localAIConfig = config
        prefs.edit()
            .putBoolean("local_ai_enabled", config.enabled)
            .putString("local_ai_url", config.endpointUrl)
            .putString("local_ai_model", config.model)
            .putString("local_ai_model_id", config.selectedLocalModelId)
            .putBoolean("local_ai_custom_endpoint", config.useCustomEndpoint)
            .apply()
    }

    fun markLocalModelOfferHandled() {
        hasOfferedLocalModelDownload = true
        prefs.edit().putBoolean("local_ai_offered_v1", true).apply()
    }

    // MARK: - Zero-Prompt Capture & Handwritten Ink Fallback

    suspend fun ingestQuickCapture(
        rawBytes: ByteArray,
        overrideScope: ExpenseScope? = null,
        documentType: DocumentType = DocumentType.RECEIPT,
        filterOverride: ImageFilterMode? = null,
        allowDuplicate: Boolean = false
    ): QuickCaptureOutcome? {
        isProcessingCapture = true
        return try {
            val targetScope = overrideScope ?: lastUsedScope
            val fallbackCur = defaultCurrency
            val preset = compressionPreset
            val rules = activeVendorRules
            val cats = activeCategories
            val desiredFilter = filterOverride ?: ImageFilterMode.DOCUMENT_BW

            val outcome = withContext(Dispatchers.Default) {
                var prep = ReceiptImagePrep.prepare(
                    context = context,
                    rawBytes = rawBytes,
                    filterMode = desiredFilter.rawValue,
                    preset = preset,
                    autoCrop = true
                ) ?: return@withContext null

                var boxes = ReceiptImagePrep.recognizeTextBoxesBlocking(prep.previewBitmap)
                var parsed = FiQuickParser.parse(
                    boxes = boxes,
                    fallbackCurrency = fallbackCur,
                    vendorRules = rules,
                    customCategories = cats,
                    forceHandwrittenHint = prep.isLikelyHandwritten
                )

                // Handwritten / faint-ink fallback: if B&W washed out strokes, retry once with ink-preserving `enhanced`.
                val avgConf = if (boxes.isEmpty()) 0.0 else boxes.map { it.confidence }.average()
                if (prep.filter == ImageFilterMode.DOCUMENT_BW.rawValue && (parsed.cleanedTranscript.length < 24 || avgConf < 0.62)) {
                    val retryPrep = ReceiptImagePrep.prepare(
                        context = context,
                        rawBytes = rawBytes,
                        filterMode = ImageFilterMode.ENHANCED.rawValue,
                        preset = preset,
                        autoCrop = true
                    )
                    if (retryPrep != null) {
                        val retryBoxes = ReceiptImagePrep.recognizeTextBoxesBlocking(retryPrep.previewBitmap)
                        val retryParsed = FiQuickParser.parse(
                            boxes = retryBoxes,
                            fallbackCurrency = fallbackCur,
                            vendorRules = rules,
                            customCategories = cats,
                            forceHandwrittenHint = true
                        )
                        if (retryParsed.cleanedTranscript.length >= parsed.cleanedTranscript.length || retryParsed.qualityScore >= parsed.qualityScore) {
                            prep = retryPrep
                            parsed = retryParsed
                        }
                    }
                }
                prep to parsed
            } ?: return null

            val (prep, parsed) = outcome
            val id = UUID.randomUUID().toString().uppercase(Locale.ROOT)
            val savedFile = File(imagesDir, "$id.jpg")
            prep.file.copyTo(savedFile, overwrite = true)
            if (prep.file.absolutePath != savedFile.absolutePath) prep.file.delete()

            val asset = ReceiptAsset(
                filename = savedFile.name,
                mimeType = "image/jpeg",
                originalBytes = prep.originalBytes,
                compressedBytes = prep.compressedBytes,
                width = prep.width,
                height = prep.height,
                filter = ImageFilterMode.fromRaw(prep.filter),
                sha256 = prep.sha256
            )
            var record = ReceiptRecord(
                id = id,
                documentType = documentType,
                scope = targetScope,
                status = ReceiptStatus.READY_FOR_AI,
                currency = fallbackCur,
                owner = activeSession?.user,
                ownerFullName = activeSession?.fullName,
                isHandwritten = parsed.isHandwritten || prep.isLikelyHandwritten,
                confidenceScore = parsed.qualityScore,
                uncertainFields = parsed.uncertainFields,
                needsUpload = true,
                localUpdatedAt = System.currentTimeMillis(),
                asset = asset
            )
            record = FiQuickParser.apply(parsed, record)
            if (record.taxId.isNullOrBlank()) {
                FiSharedTax.extractTaxId(parsed.cleanedTranscript, TaxPreset.ZM)?.let { extracted ->
                    record = record.copy(taxId = extracted)
                }
            }
            if (localAIConfig.enabled && parsed.cleanedTranscript.isNotBlank()) {
                val ai = FiLocalAI.structure(
                    ocrText = parsed.cleanedTranscript,
                    config = localAIConfig,
                    categories = cats,
                    taxPreset = TaxPreset.ZM
                )
                if (ai != null) {
                    record = record.copy(
                        merchant = ai.merchant ?: record.merchant,
                        currency = ai.currency?.uppercase(Locale.ROOT) ?: record.currency,
                        subtotal = ai.subtotal?.takeIf { it > 0.0 } ?: record.subtotal,
                        taxAmount = ai.taxAmount?.takeIf { it >= 0.0 } ?: record.taxAmount,
                        taxId = ai.taxId?.uppercase(Locale.ROOT) ?: record.taxId,
                        total = ai.total?.takeIf { it > 0.0 } ?: record.total,
                        category = ai.category ?: record.category,
                        paymentMethod = ai.paymentMethod ?: record.paymentMethod,
                        lineItems = ai.lineItems.ifEmpty { record.lineItems }
                    )
                }
            }
            if (record.merchant.isNotBlank() && (record.total ?: 0.0) > 0.0 && (parsed.isGoodQuality || parsed.mathVerified)) {
                record = record.copy(status = ReceiptStatus.EXTRACTED)
            }

            if (!allowDuplicate) {
                val dup = FiAnalytics.findDuplicate(record, prep.sha256, receipts)
                if (dup != null) {
                    return QuickCaptureOutcome(
                        record = record,
                        qualityScore = parsed.qualityScore,
                        isGoodQuality = parsed.isGoodQuality,
                        mathVerified = parsed.mathVerified,
                        isHandwritten = record.isHandwritten,
                        duplicateMatch = dup,
                        pendingFile = savedFile,
                        qualityWarning = prep.qualityWarning
                    )
                }
            }

            addReceipt(record)

            QuickCaptureOutcome(
                record = record,
                qualityScore = parsed.qualityScore,
                isGoodQuality = parsed.isGoodQuality,
                mathVerified = parsed.mathVerified,
                isHandwritten = record.isHandwritten,
                qualityWarning = prep.qualityWarning
            )
        } catch (t: Throwable) {
            lastSyncError = "Could not process image: ${t.message ?: t.javaClass.simpleName}"
            null
        } finally {
            isProcessingCapture = false
        }
    }

    fun commitPendingCapture(outcome: QuickCaptureOutcome) {
        addReceipt(outcome.record)
    }

    fun discardPendingCapture(outcome: QuickCaptureOutcome) {
        outcome.pendingFile?.delete()
    }

    suspend fun analyzePhotoForPriceCheck(rawBytes: ByteArray): Pair<QuickParsedReceipt, List<PhotoPriceMatch>>? {
        val fallbackCur = defaultCurrency
        val rules = activeVendorRules
        val cats = activeCategories
        val catalog = FiAnalytics.buildPriceCatalog(receipts, fallbackCur)
        val preset = compressionPreset

        return withContext(Dispatchers.Default) {
            val prep = ReceiptImagePrep.prepare(
                context = context,
                rawBytes = rawBytes,
                filterMode = ImageFilterMode.ENHANCED.rawValue,
                preset = preset,
                autoCrop = false
            ) ?: return@withContext null
            val boxes = ReceiptImagePrep.recognizeTextBoxesBlocking(prep.previewBitmap)
            prep.file.delete()
            val parsed = FiQuickParser.parse(boxes, fallbackCur, rules, cats, prep.isLikelyHandwritten)
            val matches = FiAnalytics.compareScannedPhoto(parsed, catalog, fallbackCur)
            parsed to matches
        }
    }

    fun imageFileFor(record: ReceiptRecord): File? {
        val f = File(imagesDir, "${record.id}.jpg")
        return if (f.exists() && f.length() > 0) f else null
    }

    suspend fun ensureRemoteImage(record: ReceiptRecord): File? {
        imageFileFor(record)?.let { return it }
        val session = activeSession ?: return null
        val remoteName = record.frappeSync.remoteName ?: return null
        return try {
            val bytes = FiFrappeClient.fetchReceiptImage(session, remoteName) ?: return null
            val f = File(imagesDir, "${record.id}.jpg")
            f.writeBytes(bytes)
            f
        } catch (_: Exception) {
            null
        }
    }

    // MARK: - Receipt CRUD & Training Data Corrections

    private fun addReceipt(record: ReceiptRecord) {
        updateLastUsedScope(record.scope)
        if (record.category.isNotBlank() && record.category != "Uncategorized") {
            lastUsedCategory = record.category
            prefs.edit().putString("last_category", lastUsedCategory).apply()
        }
        receipts = listOf(record) + receipts
        persistReceipts()
        enqueueBackgroundSync()
    }

    fun recordUserAdjustment(original: ReceiptRecord, updated: ReceiptRecord) {
        val autoVerify = updated.merchant.isNotBlank() && (updated.total ?: 0.0) > 0.0 &&
            (updated.status == ReceiptStatus.CAPTURED || updated.status == ReceiptStatus.READY_FOR_AI)
        val copy = updated.copy(
            status = if (autoVerify) ReceiptStatus.EXTRACTED else updated.status,
            userCorrected = true,
            uncertainFields = emptyList(),
            needsUpload = true,
            localUpdatedAt = System.currentTimeMillis()
        )
        updateLastUsedScope(copy.scope)
        if (copy.category.isNotBlank() && copy.category != "Uncategorized") {
            lastUsedCategory = copy.category
            prefs.edit().putString("last_category", lastUsedCategory).apply()
        }
        receipts = receipts.map { if (it.id == copy.id) copy else it }
        persistReceipts()

        localVendorRules = FiQuickParser.learnRule(original, copy, localVendorRules)
        persistLocalVendorRules()
        enqueueBackgroundSync()

        val session = activeSession
        if (session != null) {
            scope.launch {
                try {
                    val rules = FiFrappeClient.recordCorrection(session, original.merchant, copy)
                    if (rules.isNotEmpty()) {
                        localVendorRules = rules
                        persistLocalVendorRules()
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    fun toggleScope(id: String) {
        val target = receipts.firstOrNull { it.id == id } ?: return
        val next = if (target.scope == ExpenseScope.BUSINESS) ExpenseScope.PERSONAL else ExpenseScope.BUSINESS
        recordUserAdjustment(target, target.copy(scope = next))
    }

    fun deleteReceipt(id: String) {
        val remoteName = receipts.firstOrNull { it.id == id }?.frappeSync?.remoteName
        receipts = receipts.filterNot { it.id == id }
        File(imagesDir, "$id.jpg").delete()
        persistReceipts()

        val session = activeSession
        if (session != null && !remoteName.isNullOrBlank()) {
            scope.launch {
                try {
                    FiFrappeClient.deleteRemoteReceipt(session, remoteName)
                } catch (_: Exception) {
                }
            }
        }
    }

    // MARK: - Categories & Budgets

    fun addCustomCategory(rawName: String) {
        val name = rawName.trim()
        if (name.isEmpty()) return
        val list = activeCategories.filterNot { it.equals("uncategorized", true) }.toMutableList()
        if (list.none { it.equals(name, true) }) list.add(name)
        list.add("Uncategorized")
        localCategories = list
        persistLocalCategories()
        pushCustomizations(categories = list, budgets = null)
    }

    fun removeCategory(name: String) {
        if (name.equals("uncategorized", true)) return
        val list = activeCategories.filterNot { it.equals(name, true) }
        localCategories = list.ifEmpty { ReceiptCategories.defaultAll }
        persistLocalCategories()
        pushCustomizations(categories = localCategories, budgets = null)
    }

    fun setBudget(currency: String, monthlyLimit: Double, categoryLimits: Map<String, Double>) {
        val cur = currency.uppercase(Locale.ROOT)
        val mutable = activeBudgets.toMutableMap()
        if (monthlyLimit <= 0 && categoryLimits.values.all { it <= 0 }) mutable.remove(cur)
        else mutable[cur] = CurrencyBudget(cur, monthlyLimit, categoryLimits)
        localBudgets = mutable
        persistLocalBudgets()
        pushCustomizations(categories = null, budgets = mutable)
    }

    private fun pushCustomizations(categories: List<String>?, budgets: Map<String, CurrencyBudget>?) {
        val session = activeSession ?: return
        scope.launch {
            try {
                upsertSession(FiFrappeClient.saveBudgetsAndCategories(session, categories, budgets))
            } catch (_: Exception) {
            }
        }
    }

    // MARK: - Multi-Account & Workspace Config

    suspend fun signIn(siteURL: String, email: String, password: String) {
        lastSyncError = null
        val session = FiFrappeClient.login(siteURL, email, password, deviceLabel)
        activateSession(session)
    }

    suspend fun signInWithQR(payload: String, fallbackSiteURL: String = "https://fi.bantoo.app") {
        lastSyncError = null
        val session = FiFrappeClient.redeemQRPayload(payload, fallbackSiteURL)
        activateSession(session)
    }

    private suspend fun activateSession(session: FrappeSession) {
        val unsyncedLocal = if (!isSignedIn) receipts.filter { !it.frappeSync.isSynced } else emptyList()
        upsertSession(session)
        activeAccountID = session.accountID
        if (!session.isSystemManager) updateShowTechnical(false)
        persistSessions()

        val loaded = loadReceiptsForAccount(session.accountID).toMutableList()
        for (local in unsyncedLocal) {
            if (loaded.none { it.id == local.id }) loaded.add(0, local)
        }
        receipts = loaded
        persistReceipts()
        enqueueBackgroundSync()
        pullFromFrappe()
    }

    fun switchAccount(accountID: String) {
        val target = savedSessions.firstOrNull { it.accountID == accountID } ?: return
        activeAccountID = target.accountID
        lastSyncError = null
        if (!target.isSystemManager) updateShowTechnical(false)
        persistSessions()
        receipts = loadReceiptsForAccount(target.accountID)
        scope.launch {
            refreshProfile()
            pullFromFrappe()
            enqueueBackgroundSync()
        }
    }

    fun signOut() {
        val id = activeAccountID ?: return
        savedSessions = savedSessions.filterNot { it.accountID == id }
        activeAccountID = savedSessions.firstOrNull()?.accountID
        persistSessions()
        receipts = loadReceiptsForAccount(activeAccountID)
        lastSyncError = null
    }

    suspend fun refreshProfile() {
        val session = activeSession ?: return
        try {
            upsertSession(FiFrappeClient.fetchProfile(session))
        } catch (_: Exception) {
        }
    }

    suspend fun checkForUpdate() {
        val site = activeSession?.siteURL ?: "https://fi.bantoo.app"
        val ping = FiFrappeClient.fetchServerPing(site) ?: return
        if (FiSharedInfo.isNewerVersion(ping.version, FiAppInfo.VERSION)) {
            availableUpdateVersion = ping.version
            availableUpdateUrl = ping.releaseUrl
            availableUpdateApkUrl = ping.apkUrl
            availableUpdateNotes = ping.notes
        } else {
            availableUpdateVersion = null
            availableUpdateNotes = null
        }
    }

    suspend fun mergeVendors(sourceMerchants: List<String>, targetMerchant: String): Int {
        val target = targetMerchant.trim()
        if (target.isEmpty() || sourceMerchants.isEmpty()) return 0
        val normSources = sourceMerchants.map { FiSharedAnalytics.normalizeName(it) }.toSet()
        var localCount = 0
        receipts = receipts.map { r ->
            if (FiSharedAnalytics.normalizeName(r.merchant) in normSources && r.merchant.trim() != target) {
                localCount++
                r.copy(merchant = target, needsUpload = true, localUpdatedAt = System.currentTimeMillis())
            } else r
        }
        persistReceipts()
        val session = activeSession
        val remoteCount = if (session != null) {
            runCatching { FiFrappeClient.mergeVendors(session, sourceMerchants, target) }.getOrDefault(0)
        } else 0
        return maxOf(localCount, remoteCount)
    }

    suspend fun refreshAll(): String {
        if (!isSignedIn) {
            checkForUpdate()
            return "Sign in to sync"
        }
        lastSyncError = null
        refreshProfile()
        drainUploadQueue()
        pullFromFrappe()
        checkForUpdate()
        lastRefreshAtMs = System.currentTimeMillis()
        return lastSyncError ?: "Synced · ${receipts.size} receipts"
    }

    suspend fun autoRefreshIfNeeded(minIntervalMs: Long = 45_000L) {
        if (!isSignedIn || isPulling || isSyncingBatch) return
        val now = System.currentTimeMillis()
        if (lastRefreshAtMs > 0L && (now - lastRefreshAtMs) < minIntervalMs) return
        lastSyncError = null
        refreshProfile()
        drainUploadQueue()
        pullFromFrappe()
        checkForUpdate()
        lastRefreshAtMs = System.currentTimeMillis()
    }

    suspend fun saveSiteConfig(
        companyName: String,
        workspaceStage: WorkspaceStage?,
        defaultCurrency: String,
        teamVisibility: String,
        aiMode: String,
        aiProvider: String,
        aiModel: String,
        aiApiKey: String?,
        erpnextUrl: String? = null,
        erpnextCompany: String? = null,
        erpnextApiKey: String? = null,
        erpnextApiSecret: String? = null
    ) {
        val session = activeSession ?: return
        val updated = FiFrappeClient.updateSiteConfig(
            session = session,
            companyName = companyName,
            workspaceStage = workspaceStage,
            defaultCurrency = defaultCurrency,
            defaultScope = session.defaultScope,
            teamVisibility = teamVisibility,
            aiMode = aiMode,
            aiProvider = aiProvider,
            aiModel = aiModel,
            aiApiKey = aiApiKey,
            erpnextUrl = erpnextUrl,
            erpnextCompany = erpnextCompany,
            erpnextApiKey = erpnextApiKey,
            erpnextApiSecret = erpnextApiSecret
        )
        upsertSession(updated)
    }

    suspend fun testERPNextConnection(): Pair<String, String> {
        val session = activeSession ?: throw FiApiException(401, "Sign in first.")
        return FiFrappeClient.testERPNextConnection(session)
    }

    fun setApprovalStatus(receiptIds: List<String>, status: com.fi.shared.SharedApprovalStatus) {
        val actor = activeSession?.user
        val remoteNames = mutableListOf<String>()
        receipts = receipts.map { r ->
            if (r.id !in receiptIds) r
            else {
                r.frappeSync.remoteName?.takeIf { it.isNotBlank() }?.let { remoteNames.add(it) }
                r.copy(
                    approvalStatus = status,
                    approvedBy = if (status == com.fi.shared.SharedApprovalStatus.APPROVED || status == com.fi.shared.SharedApprovalStatus.REIMBURSED) actor else null
                )
            }
        }
        persistReceipts()
        val session = activeSession
        if (session != null && remoteNames.isNotEmpty()) {
            scope.launch {
                runCatching { FiFrappeClient.setApprovalStatus(session, remoteNames, status.rawValue) }
            }
        }
    }

    suspend fun createTeamInvite(email: String, fullName: String, role: String): TeamInviteLink {
        val session = activeSession ?: throw FiApiException(401, "Sign in first.")
        return FiFrappeClient.createTeamInvite(session, email, fullName, role)
    }

    suspend fun createSelfDeviceLink(): TeamInviteLink {
        val session = activeSession ?: throw FiApiException(401, "Sign in first.")
        return FiFrappeClient.createSelfDeviceLink(session)
    }

    private fun upsertSession(session: FrappeSession) {
        val list = savedSessions.toMutableList()
        val idx = list.indexOfFirst { it.accountID == session.accountID }
        if (idx >= 0) list[idx] = session else list.add(session)
        savedSessions = list
        persistSessions()
    }

    // MARK: - Non-Jamming Serialized Sync Queue

    fun enqueueBackgroundSync() {
        if (!isSignedIn) return
        if (uploadMutex.isLocked) {
            uploadPendingAgain = true
            return
        }
        scope.launch { drainUploadQueue() }
    }

    private suspend fun drainUploadQueue() {
        if (!isSignedIn) return
        if (!uploadMutex.tryLock()) {
            uploadPendingAgain = true
            return
        }
        isSyncingBatch = true
        try {
            var pass = 0
            do {
                uploadPendingAgain = false
                pass++
                val targets = receipts.filter { it.needsUpload || !it.frappeSync.isSynced }.map { it.id }
                var hadFailure = false
                for (id in targets) {
                    val session = activeSession ?: break
                    val snapshot = receipts.firstOrNull { it.id == id } ?: continue
                    val snapStamp = snapshot.localUpdatedAt
                    try {
                        val imgBytes = withContext(Dispatchers.IO) { imageFileFor(snapshot)?.readBytes() }
                        val remote = FiFrappeClient.uploadReceipt(session, snapshot, imgBytes, deviceLabel)
                        // Always re-merge by ID (never by stale pre-await index).
                        receipts = receipts.map { cur ->
                            if (cur.id != id) cur
                            else {
                                val editedDuringUpload = cur.localUpdatedAt != snapStamp
                                if (editedDuringUpload) cur.copy(frappeSync = remote.frappeSync)
                                else if (remote.status == ReceiptStatus.EXTRACTED || remote.status == ReceiptStatus.SYNCED) {
                                    remote.copy(
                                        ocrText = remote.ocrText ?: cur.ocrText,
                                        needsUpload = false,
                                        localUpdatedAt = cur.localUpdatedAt
                                    )
                                } else {
                                    cur.copy(frappeSync = remote.frappeSync, needsUpload = false)
                                }
                            }
                        }
                        persistReceipts()
                        lastSyncError = null
                    } catch (e: Exception) {
                        hadFailure = true
                        lastSyncError = e.message ?: "Upload delayed — will retry automatically."
                        delay(if (pass == 1) 1500L else 4000L)
                    }
                }
                if (hadFailure && pass >= 2) break
            } while (uploadPendingAgain && pass < 3)
        } finally {
            isSyncingBatch = false
            uploadMutex.unlock()
        }
    }

    suspend fun pullFromFrappe() {
        val session = activeSession ?: return
        if (!pullMutex.tryLock()) return
        isPulling = true
        try {
            val remoteList = FiFrappeClient.listReceipts(session)
            val currentMap = receipts.associateBy { it.id }.toMutableMap()
            val ordered = receipts.toMutableList()
            for (remote in remoteList) {
                val local = currentMap[remote.id]
                if (local != null) {
                    // Anti-clobber: keep unsynced local user edits untouched until upload completes.
                    val merged = if (local.needsUpload) {
                        local.copy(frappeSync = remote.frappeSync)
                    } else {
                        remote.copy(ocrText = remote.ocrText ?: local.ocrText, needsUpload = false)
                    }
                    val idx = ordered.indexOfFirst { it.id == remote.id }
                    if (idx >= 0) ordered[idx] = merged
                } else {
                    ordered.add(0, remote.copy(needsUpload = false))
                }
            }
            receipts = ordered
            persistReceipts()
        } catch (e: Exception) {
            lastSyncError = e.message
        } finally {
            isPulling = false
            pullMutex.unlock()
        }
    }

    // MARK: - Persistence Helpers

    private fun receiptsFile(accountID: String?): File {
        if (accountID.isNullOrBlank()) return File(context.filesDir, "receipts_local.json")
        val safe = accountID.lowercase(Locale.ROOT)
            .replace("https://", "")
            .replace("http://", "")
            .map { if (it.isLetterOrDigit()) it else '_' }
            .joinToString("")
        return File(context.filesDir, "receipts_$safe.json")
    }

    private fun persistReceipts() {
        runCatching {
            val arr = JSONArray()
            receipts.forEach { arr.put(it.toJsonObject()) }
            val file = receiptsFile(activeAccountID)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }.onFailure { err ->
            lastSyncError = "Could not save locally: ${err.message ?: "storage error"}"
        }
    }

    private fun loadReceiptsForAccount(accountID: String?): List<ReceiptRecord> {
        val target = receiptsFile(accountID)
        if (!target.exists()) return emptyList()
        return try {
            val arr = JSONArray(target.readText())
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { ReceiptRecord.fromJson(it) } }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistSessions() {
        runCatching {
            val arr = JSONArray()
            savedSessions.forEach { arr.put(it.toJsonObject()) }
            prefs.edit()
                .putString("sessions_v3", arr.toString())
                .putString("active_account_v3", activeAccountID)
                .apply()
        }.onFailure { err ->
            lastSyncError = "Could not save account state: ${err.message ?: "storage error"}"
        }
    }

    private fun loadSessionsAndReceipts() {
        try {
            val raw = prefs.getString("sessions_v3", null)
            if (!raw.isNullOrBlank()) {
                val arr = JSONArray(raw)
                savedSessions = (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { FrappeSession.fromStorageJson(it) }
                }
                activeAccountID = prefs.getString("active_account_v3", null) ?: savedSessions.firstOrNull()?.accountID
            }
        } catch (_: Exception) {
        }
        receipts = loadReceiptsForAccount(activeAccountID)
    }

    private fun persistLocalCategories() {
        prefs.edit().putString("categories_v3", JSONArray(localCategories).toString()).apply()
    }

    private fun loadLocalCategories(): List<String> = try {
        val raw = prefs.getString("categories_v3", null) ?: return ReceiptCategories.defaultAll
        val arr = JSONArray(raw)
        (0 until arr.length()).map { arr.getString(it) }.ifEmpty { ReceiptCategories.defaultAll }
    } catch (_: Exception) {
        ReceiptCategories.defaultAll
    }

    private fun persistLocalBudgets() {
        val obj = JSONObject()
        localBudgets.forEach { (k, v) -> obj.put(k, v.toJson()) }
        prefs.edit().putString("budgets_v3", obj.toString()).apply()
    }

    private fun loadLocalBudgets(): Map<String, CurrencyBudget> = try {
        val raw = prefs.getString("budgets_v3", null) ?: return emptyMap()
        val obj = JSONObject(raw)
        val out = mutableMapOf<String, CurrencyBudget>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            obj.optJSONObject(k)?.let { out[k] = CurrencyBudget.fromJson(k, it) }
        }
        out
    } catch (_: Exception) {
        emptyMap()
    }

    private fun persistLocalVendorRules() {
        val arr = JSONArray()
        localVendorRules.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("vendor_rules_v3", arr.toString()).apply()
    }

    private fun loadLocalVendorRules(): List<VendorRule> = try {
        val raw = prefs.getString("vendor_rules_v3", null) ?: return emptyList()
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { VendorRule.fromJson(it) } }
    } catch (_: Exception) {
        emptyList()
    }
}
