package com.fi.app

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.QrCode
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.fi.core.FiBridge
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate

private object FiColors {
    val Bg = Color(0xFFF5F5F7)
    val Card = Color(0xFFFFFFFF)
    val Ink = Color(0xFF111113)
    val OffWhite = Color(0xFFFAF9F6)
    val Muted = Color(0xFF6E6E73)
    val Border = Color(0xFFE5E5EA)
    val Green = Color(0xFF1B8A4B)
    val GreenSoft = Color(0xFFE8F5EE)
    val Orange = Color(0xFFD97706)
    val OrangeSoft = Color(0xFFFEF3E2)
    val Danger = Color(0xFFDC2626)
    val SubtleFill = Color(0xFFEEEEF1)
}

private val SpaceMono = FontFamily(
    Font(R.font.space_mono_regular, FontWeight.Normal),
    Font(R.font.space_mono_bold, FontWeight.Bold),
)

private val FiColorScheme = lightColorScheme(
    primary = FiColors.Ink,
    onPrimary = FiColors.OffWhite,
    secondary = FiColors.Muted,
    onSecondary = Color.White,
    background = FiColors.Bg,
    onBackground = FiColors.Ink,
    surface = FiColors.Card,
    onSurface = FiColors.Ink,
    surfaceVariant = FiColors.SubtleFill,
    onSurfaceVariant = FiColors.Muted,
    outline = FiColors.Border,
    error = FiColors.Danger,
)

private const val PREFS_NAME = "fi_prefs"
private const val KEY_SESSION_JSON = "frappe_session_json"
private const val KEY_DEFAULT_SCOPE = "pref_default_scope"
private const val KEY_DEFAULT_FILTER = "pref_default_filter"
private const val KEY_POST_SCAN_MODE = "pref_post_scan_mode"
private const val KEY_SHOW_TECH = "pref_show_tech"

private enum class FiTab(val label: String) {
    Inbox("Receipts"),
    Insights("Insights"),
    Account("Account"),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ensureCABundleForSwiftNetworking()
        configureSwiftStore()
        restoreLegacySessionIfNeeded()

        val initialTab = when (intent?.getStringExtra("screen")) {
            "insights" -> FiTab.Insights
            "settings", "account" -> FiTab.Account
            else -> FiTab.Inbox
        }

        setContent {
            MaterialTheme(colorScheme = FiColorScheme) {
                FiApp(initialTab = initialTab)
            }
        }
    }

    private fun configureSwiftStore() {
        runCatching {
            FiBridge.configureStorage(File(filesDir, "receipts_store.json").absolutePath)
        }
    }

    private fun ensureCABundleForSwiftNetworking() {
        runCatching {
            val pemFile = File(filesDir, "cacert.pem")
            if (!pemFile.exists() || pemFile.length() == 0L) {
                val ks = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
                val sb = StringBuilder()
                val aliases = ks.aliases()
                while (aliases.hasMoreElements()) {
                    val cert = ks.getCertificate(aliases.nextElement()) as? X509Certificate ?: continue
                    val b64 = Base64.encodeToString(cert.encoded, Base64.DEFAULT)
                    sb.append("-----BEGIN CERTIFICATE-----\n")
                    sb.append(b64)
                    if (!b64.endsWith("\n")) sb.append("\n")
                    sb.append("-----END CERTIFICATE-----\n")
                }
                pemFile.writeText(sb.toString())
            }
            FiBridge.setSSLCertFile(pemFile.absolutePath)
        }
    }

    private fun restoreLegacySessionIfNeeded() {
        runCatching {
            if (!FiBridge.isSignedIn()) {
                val saved = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(KEY_SESSION_JSON, null)
                if (!saved.isNullOrBlank()) {
                    FiBridge.restoreSession(saved)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Data Models
// ---------------------------------------------------------------------------

private data class AccountUi(
    val accountID: String,
    val siteURL: String,
    val user: String,
    val fullName: String,
    val companyName: String,
    val suggestedCompanies: List<String>,
    val setupCompleted: Boolean,
    val isSystemManager: Boolean,
    val isAdmin: Boolean,
    val roleLabel: String,
    val defaultCurrency: String,
    val defaultScope: String,
    val teamVisibility: String,
    val aiMode: String,
    val aiProvider: String,
    val aiModel: String,
    val hasServerAIKey: Boolean,
    val isActive: Boolean,
)

private data class ReceiptUi(
    val index: Int,
    val id: String,
    val title: String,
    val documentType: String,
    val scope: String,
    val status: String,
    val merchant: String,
    val dateShort: String,
    val category: String,
    val paymentMethod: String,
    val notes: String,
    val ocrText: String,
    val ownerFullName: String,
    val currency: String,
    val total: Double?,
    val subtotal: Double?,
    val taxAmount: Double?,
    val filename: String,
    val compressedBytes: Int,
    val width: Int,
    val height: Int,
    val filter: String,
    val remoteName: String,
)

private data class CaptureOutcome(
    val receipt: ReceiptUi,
    val bitmap: Bitmap?,
    val qualityScore: Double,
    val isGoodQuality: Boolean,
    val mathVerified: Boolean,
)

private data class CurrencyPillUi(val currency: String, val formatted: String, val count: Int)
private data class CategoryReportUi(val category: String, val count: Int, val amount: Double, val formatted: String)
private data class MerchantTotalUi(val merchant: String, val count: Int, val amount: Double, val formatted: String)

private data class ReportSnapshotUi(
    val activeCurrency: String,
    val currencyPills: List<CurrencyPillUi>,
    val totalReceiptCount: Int,
    val extractedCount: Int,
    val readyForAICount: Int,
    val totalSpendFormatted: String,
    val taxTotalFormatted: String,
    val businessSpendFormatted: String,
    val personalSpendFormatted: String,
    val businessRatio: Float,
    val categories: List<CategoryReportUi>,
    val merchants: List<MerchantTotalUi>,
)

private data class AppSnapshot(
    val accounts: List<AccountUi>,
    val activeAccount: AccountUi?,
    val receipts: List<ReceiptUi>,
    val pendingSyncCount: Long,
    val readyCount: Long,
    val thisMonthReport: ReportSnapshotUi?,
)

private fun parseAccount(o: JSONObject): AccountUi {
    val suggArr = o.optJSONArray("suggestedCompanies") ?: JSONArray()
    val sugg = ArrayList<String>(suggArr.length())
    for (i in 0 until suggArr.length()) sugg.add(suggArr.optString(i))
    return AccountUi(
        accountID = o.optString("accountID"),
        siteURL = o.optString("siteURL"),
        user = o.optString("user"),
        fullName = o.optString("fullName").ifEmpty { o.optString("user") },
        companyName = o.optString("companyName").ifEmpty { "Workspace" },
        suggestedCompanies = sugg,
        setupCompleted = o.optBoolean("setupCompleted", false),
        isSystemManager = o.optBoolean("isSystemManager", false),
        isAdmin = o.optBoolean("isAdmin", false),
        roleLabel = o.optString("roleLabel", "Member"),
        defaultCurrency = o.optString("defaultCurrency", "ZMW"),
        defaultScope = o.optString("defaultScope", "business"),
        teamVisibility = o.optString("teamVisibility", "own_only"),
        aiMode = o.optString("aiMode", "shared_mcp"),
        aiProvider = o.optString("aiProvider", "gemini"),
        aiModel = o.optString("aiModel", "gemini-2.5-flash"),
        hasServerAIKey = o.optBoolean("hasServerAIKey", false),
        isActive = o.optBoolean("isActive", false),
    )
}

private fun loadReport(period: String, scope: String, currency: String): ReportSnapshotUi? = runCatching {
    val obj = JSONObject(FiBridge.reportJSON(period, scope, currency))
    val pillsArr = obj.optJSONArray("currencyPills") ?: JSONArray()
    val pills = (0 until pillsArr.length()).map { i ->
        val p = pillsArr.getJSONObject(i)
        CurrencyPillUi(p.optString("currency", "ZMW"), p.optString("formatted", "K0.00"), p.optInt("count", 0))
    }
    val catsArr = obj.optJSONArray("categoryTotals") ?: JSONArray()
    val cats = (0 until catsArr.length()).map { i ->
        val c = catsArr.getJSONObject(i)
        CategoryReportUi(c.optString("category", "Uncategorized"), c.optInt("count", 0), c.optDouble("amount", 0.0), c.optString("formatted", "K0.00"))
    }
    val merchArr = obj.optJSONArray("topMerchants") ?: JSONArray()
    val merchs = (0 until merchArr.length()).map { i ->
        val m = merchArr.getJSONObject(i)
        MerchantTotalUi(m.optString("merchant", "Unknown"), m.optInt("count", 0), m.optDouble("amount", 0.0), m.optString("formatted", "K0.00"))
    }
    ReportSnapshotUi(
        activeCurrency = obj.optString("activeCurrency", "ZMW"),
        currencyPills = pills,
        totalReceiptCount = obj.optInt("totalReceiptCount", 0),
        extractedCount = obj.optInt("extractedCount", 0),
        readyForAICount = obj.optInt("readyForAICount", 0),
        totalSpendFormatted = obj.optString("totalSpendFormatted", "K0.00"),
        taxTotalFormatted = obj.optString("taxTotalFormatted", "K0.00"),
        businessSpendFormatted = obj.optString("businessSpendFormatted", "K0.00"),
        personalSpendFormatted = obj.optString("personalSpendFormatted", "K0.00"),
        businessRatio = obj.optDouble("businessRatio", 0.5).toFloat().coerceIn(0f, 1f),
        categories = cats,
        merchants = merchs,
    )
}.getOrNull()

private fun loadSnapshot(): AppSnapshot {
    val acctArr = runCatching { JSONArray(FiBridge.accountsJSON()) }.getOrDefault(JSONArray())
    val accounts = (0 until acctArr.length()).map { parseAccount(acctArr.getJSONObject(it)) }
    val active = accounts.firstOrNull { it.isActive } ?: accounts.firstOrNull()

    val arr = runCatching { JSONArray(FiBridge.receiptsJSON()) }.getOrDefault(JSONArray())
    val receipts = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        val merchant = o.optString("merchant").trim()
        val docType = o.optString("documentType", "receipt")
        val asset = o.optJSONObject("asset")
        val sync = o.optJSONObject("frappeSync")
        val remoteRaw = sync?.optString("remoteName", "").orEmpty()
        val dateRaw = o.optString("transactionDate", "")
        val ownerRaw = o.optString("ownerFullName", "").let { if (it == "null") "" else it }
        val ocrRaw = o.optString("ocrText", "").let { if (it == "null") "" else it }
        ReceiptUi(
            index = i,
            id = o.optString("id"),
            title = merchant.ifEmpty { "Untitled ${docType.replaceFirstChar { it.uppercase() }}" },
            documentType = docType,
            scope = o.optString("scope", "business"),
            status = o.optString("status", "ready_for_ai"),
            merchant = merchant,
            dateShort = if (dateRaw.length >= 10) dateRaw.substring(0, 10) else "",
            category = o.optString("category", "Uncategorized"),
            paymentMethod = o.optString("paymentMethod", ""),
            notes = o.optString("notes", ""),
            ocrText = ocrRaw,
            ownerFullName = ownerRaw,
            currency = o.optString("currency", active?.defaultCurrency ?: "ZMW"),
            total = if (o.isNull("total")) null else o.optDouble("total"),
            subtotal = if (o.isNull("subtotal")) null else o.optDouble("subtotal"),
            taxAmount = if (o.isNull("taxAmount")) null else o.optDouble("taxAmount"),
            filename = asset?.optString("filename", "").orEmpty(),
            compressedBytes = asset?.optInt("compressedBytes", 0) ?: 0,
            width = asset?.optInt("width", 0) ?: 0,
            height = asset?.optInt("height", 0) ?: 0,
            filter = asset?.optString("filter", "").orEmpty(),
            remoteName = if (remoteRaw == "null") "" else remoteRaw,
        )
    }

    return AppSnapshot(
        accounts = accounts,
        activeAccount = active,
        receipts = receipts,
        pendingSyncCount = runCatching { FiBridge.pendingSyncCount() }.getOrDefault(0L),
        readyCount = runCatching { FiBridge.readyForAICount() }.getOrDefault(0L),
        thisMonthReport = loadReport("this_month", "all", ""),
    )
}

private fun formatMoney(amount: Double, currency: String): String {
    val sym = when (currency.uppercase()) {
        "ZMW" -> "K"
        "USD" -> "$"
        "EUR" -> "€"
        "GBP" -> "£"
        "ZAR" -> "R"
        else -> "${currency.uppercase()} "
    }
    return "$sym%.2f".format(amount)
}

// ---------------------------------------------------------------------------
// Root App (Adaptive Phone / Tablet 2-Pane Split Layout)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FiApp(initialTab: FiTab = FiTab.Inbox) {
    val context = LocalContext.current
    val activity = context as? Activity
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val isWideScreen = LocalConfiguration.current.screenWidthDp >= 700

    var activeTab by remember { mutableStateOf(initialTab) }
    var defaultScope by remember { mutableStateOf(prefs.getString(KEY_DEFAULT_SCOPE, "business") ?: "business") }
    var defaultFilter by remember { mutableStateOf(prefs.getString(KEY_DEFAULT_FILTER, "document_bw") ?: "document_bw") }
    var postScanMode by remember { mutableStateOf(prefs.getString(KEY_POST_SCAN_MODE, "preview") ?: "preview") }
    var showTechDetails by remember { mutableStateOf(prefs.getBoolean(KEY_SHOW_TECH, false)) }

    var refreshTick by remember { mutableIntStateOf(0) }
    val snapshot = remember(refreshTick) { loadSnapshot() }

    var scopeFilter by remember { mutableStateOf<String?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isProcessingScan by remember { mutableStateOf(false) }
    var lowQualityHint by remember { mutableStateOf<String?>(null) }
    var selectedReceipt by remember { mutableStateOf<ReceiptUi?>(null) }
    var postScanOutcome by remember { mutableStateOf<CaptureOutcome?>(null) }
    var zoomBitmap by remember { mutableStateOf<Pair<Bitmap, String>?>(null) }
    var showQRManualDialog by remember { mutableStateOf(false) }
    var showInviteDialog by remember { mutableStateOf(false) }
    var showSelfLinkDialog by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    // Background profile + receipt refresh on startup if signed in
    LaunchedEffect(Unit) {
        if (FiBridge.isSignedIn()) {
            withContext(Dispatchers.IO) {
                runCatching { FiBridge.refreshProfile() }
                runCatching { FiBridge.pullFromFrappe() }
            }
            refreshTick++
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            val bytes = ReceiptImagePrep.readBytes(context, uri)
            if (bytes != null && bytes.isNotEmpty()) {
                // Process single page
                scope.launch {
                    isProcessingScan = true
                    val res = processCapturedPages(
                        context = context,
                        pages = listOf(bytes),
                        defaultScope = defaultScope,
                        defaultCurrency = snapshot.activeAccount?.defaultCurrency ?: "ZMW",
                        defaultFilter = defaultFilter,
                        signedIn = snapshot.activeAccount != null,
                    )
                    isProcessingScan = false
                    refreshTick++
                    if (res != null) {
                        if (postScanMode == "preview" && res.isGoodQuality) {
                            lowQualityHint = null
                            postScanOutcome = res
                        } else if (!res.isGoodQuality) {
                            lowQualityHint = "Saved — image looked unclear. Try steadier light for sharper totals."
                            postScanOutcome = res
                        } else {
                            snackbarHostState.showSnackbar("Saved ${res.receipt.title}")
                        }
                    }
                }
            }
        }
    }

    fun startFallbackCamera() {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "fi_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    val camPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startFallbackCamera()
    }

    var launchScanAgainRef by remember { mutableStateOf<(() -> Unit)?>(null) }

    val docScannerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pages = scanResult?.pages.orEmpty().mapNotNull { page ->
                ReceiptImagePrep.readBytes(context, page.imageUri)
            }
            if (pages.isNotEmpty()) {
                scope.launch {
                    isProcessingScan = true
                    val res = processCapturedPages(
                        context = context,
                        pages = pages,
                        defaultScope = defaultScope,
                        defaultCurrency = snapshot.activeAccount?.defaultCurrency ?: "ZMW",
                        defaultFilter = defaultFilter,
                        signedIn = snapshot.activeAccount != null,
                    )
                    isProcessingScan = false
                    refreshTick++
                    if (res != null) {
                        if (postScanMode == "preview" && res.isGoodQuality) {
                            lowQualityHint = null
                            postScanOutcome = res
                        } else if (!res.isGoodQuality) {
                            lowQualityHint = "Saved — image looked unclear. Try steadier light."
                            launchScanAgainRef?.invoke()
                        } else {
                            snackbarHostState.showSnackbar("Saved ${res.receipt.title}")
                            launchScanAgainRef?.invoke()
                        }
                    }
                }
            }
        }
    }

    fun startDocumentScan() {
        lowQualityHint = null
        val act = activity ?: run { startFallbackCamera(); return }
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(6)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options)
            .getStartScanIntent(act)
            .addOnSuccessListener { intentSender ->
                docScannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            .addOnFailureListener {
                // Fallback to standard camera on emulators / devices without Play Services scanner
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                if (granted) startFallbackCamera() else camPermLauncher.launch(Manifest.permission.CAMERA)
            }
    }
    launchScanAgainRef = { startDocumentScan() }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val bytes = ReceiptImagePrep.readBytes(context, uri)
            if (bytes != null && bytes.isNotEmpty()) {
                scope.launch {
                    isProcessingScan = true
                    val res = processCapturedPages(
                        context = context,
                        pages = listOf(bytes),
                        defaultScope = defaultScope,
                        defaultCurrency = snapshot.activeAccount?.defaultCurrency ?: "ZMW",
                        defaultFilter = defaultFilter,
                        signedIn = snapshot.activeAccount != null,
                    )
                    isProcessingScan = false
                    refreshTick++
                    if (res != null) postScanOutcome = res
                }
            }
        }
    }

    fun startQRScan() {
        val opts = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(context, opts)
            .startScan()
            .addOnSuccessListener { barcode ->
                val raw = barcode.rawValue.orEmpty()
                if (raw.isNotBlank()) {
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching { JSONObject(FiBridge.signInWithQR(raw, "https://fi.bantoo.app")) }.getOrNull()
                        }
                        refreshTick++
                        if (res?.optBoolean("ok") == true) {
                            snackbarHostState.showSnackbar("Joined ${res.optString("companyName")}")
                        } else {
                            snackbarHostState.showSnackbar(res?.optString("error") ?: "Invalid QR code")
                        }
                    }
                }
            }
            .addOnFailureListener {
                showQRManualDialog = true
            }
    }

    val filteredReceipts = remember(snapshot, scopeFilter) {
        if (scopeFilter == null) snapshot.receipts else snapshot.receipts.filter { it.scope == scopeFilter }
    }

    val companyName = snapshot.activeAccount?.companyName ?: "Personal"
    val canSeeTech = snapshot.activeAccount?.isSystemManager == true && showTechDetails

    val mainContent: @Composable (Modifier) -> Unit = { mod ->
        Box(modifier = mod.fillMaxSize()) {
            when (activeTab) {
                FiTab.Inbox -> {
                    val inboxList: @Composable () -> Unit = {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            item { FinancialStrip(snapshot.thisMonthReport) }
                            item {
                                ScopeFilterRow(
                                    selected = scopeFilter,
                                    onSelect = { scopeFilter = it },
                                )
                            }
                            if (isProcessingScan) {
                                item { ActivityBanner("Reading receipt…") }
                            }
                            lowQualityHint?.let { msg ->
                                item { WarningBanner(msg) { lowQualityHint = null } }
                            }
                            if (snapshot.activeAccount != null && snapshot.pendingSyncCount > 0) {
                                item {
                                    PendingUploadBanner(snapshot.pendingSyncCount) {
                                        scope.launch {
                                            val dir = File(context.filesDir, "receipts").absolutePath
                                            withContext(Dispatchers.IO) { FiBridge.syncAllPending(dir) }
                                            refreshTick++
                                        }
                                    }
                                }
                            }
                            if (filteredReceipts.isEmpty()) {
                                item { EmptyReceiptsCard(onScan = ::startDocumentScan) }
                            } else {
                                item {
                                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
                                        Text("RECENT", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = FiColors.Muted, modifier = Modifier.weight(1f))
                                        if (snapshot.readyCount > 0) {
                                            Text("${snapshot.readyCount} processing", fontSize = 11.sp, color = FiColors.Orange, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                                items(filteredReceipts, key = { "${it.id}_${it.index}" }) { item ->
                                    ReceiptRowCard(
                                        item = item,
                                        showTechnical = canSeeTech,
                                        onClick = { selectedReceipt = item },
                                    )
                                }
                            }
                        }
                    }

                    if (snapshot.activeAccount != null) {
                        PullToRefreshBox(
                            isRefreshing = isRefreshing,
                            onRefresh = {
                                isRefreshing = true
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        runCatching { FiBridge.refreshProfile() }
                                        runCatching { FiBridge.pullFromFrappe() }
                                    }
                                    isRefreshing = false
                                    refreshTick++
                                }
                            },
                        ) { inboxList() }
                    } else {
                        inboxList()
                    }
                }

                FiTab.Insights -> {
                    InsightsTabView(
                        snapshot = snapshot,
                        onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                    )
                }

                FiTab.Account -> {
                    AccountTabView(
                        snapshot = snapshot,
                        defaultScope = defaultScope,
                        defaultFilter = defaultFilter,
                        postScanMode = postScanMode,
                        showTechDetails = showTechDetails,
                        onDefaultScopeChange = {
                            defaultScope = it
                            prefs.edit().putString(KEY_DEFAULT_SCOPE, it).apply()
                        },
                        onDefaultFilterChange = {
                            defaultFilter = it
                            prefs.edit().putString(KEY_DEFAULT_FILTER, it).apply()
                        },
                        onPostScanModeChange = {
                            postScanMode = it
                            prefs.edit().putString(KEY_POST_SCAN_MODE, it).apply()
                        },
                        onShowTechChange = {
                            showTechDetails = it
                            prefs.edit().putBoolean(KEY_SHOW_TECH, it).apply()
                        },
                        onStartQRScan = ::startQRScan,
                        onOpenInvite = { showInviteDialog = true },
                        onOpenSelfLink = { showSelfLinkDialog = true },
                        onRefresh = { refreshTick++ },
                        onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                    )
                }
            }
        }
    }

    if (isWideScreen) {
        // Adaptive iPad-style 2-pane split layout for Android tablets, foldables & landscape
        Row(modifier = Modifier.fillMaxSize().background(FiColors.Bg)) {
            Surface(
                color = FiColors.Card,
                modifier = Modifier.width(240.dp).fillMaxHeight(),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AccountSwitcherHeader(
                        companyName = companyName,
                        accounts = snapshot.accounts,
                        onSwitch = { id ->
                            FiBridge.switchAccount(id)
                            refreshTick++
                        },
                        onManage = { activeTab = FiTab.Account },
                    )
                    Spacer(Modifier.height(10.dp))
                    FiTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        Surface(
                            onClick = { activeTab = tab },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) FiColors.SubtleFill else Color.Transparent,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(tabIcon(tab), contentDescription = null, tint = if (selected) FiColors.Ink else FiColors.Muted, modifier = Modifier.size(20.dp))
                                Text(tab.label, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, color = if (selected) FiColors.Ink else FiColors.Muted)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = ::startDocumentScan,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = FiColors.Ink, contentColor = FiColors.OffWhite),
                    ) {
                        Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Scan", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { pickPhotoLauncher.launch("image/*") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, FiColors.Border),
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp), tint = FiColors.Ink)
                        Spacer(Modifier.width(8.dp))
                        Text("Import", color = FiColors.Ink, fontSize = 13.sp)
                    }
                }
            }
            VerticalDivider(color = FiColors.Border, thickness = 0.75.dp)
            Scaffold(
                containerColor = FiColors.Bg,
                snackbarHost = { SnackbarHost(snackbarHostState) },
            ) { inner ->
                mainContent(Modifier.padding(inner))
            }
        }
    } else {
        // Clean phone layout
        Scaffold(
            containerColor = FiColors.Bg,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                FiTopBar(
                    title = activeTab.label,
                    companyName = companyName,
                    accounts = snapshot.accounts,
                    onSwitchAccount = { id ->
                        FiBridge.switchAccount(id)
                        refreshTick++
                    },
                    onAccountClick = { activeTab = FiTab.Account },
                )
            },
            bottomBar = {
                Column {
                    if (activeTab == FiTab.Inbox) {
                        Surface(color = FiColors.Bg) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = ::startDocumentScan,
                                    modifier = Modifier.weight(1f).height(46.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = FiColors.Ink, contentColor = FiColors.OffWhite),
                                ) {
                                    Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Scan", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                }
                                OutlinedButton(
                                    onClick = { pickPhotoLauncher.launch("image/*") },
                                    modifier = Modifier.height(46.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, FiColors.Border),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = FiColors.Card, contentColor = FiColors.Ink),
                                ) {
                                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                    Column(modifier = Modifier.background(FiColors.Card)) {
                        HorizontalDivider(color = FiColors.Border, thickness = 0.75.dp)
                        NavigationBar(
                            containerColor = FiColors.Card,
                            tonalElevation = 0.dp,
                            modifier = Modifier.navigationBarsPadding(),
                        ) {
                            FiTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = activeTab == tab,
                                    onClick = { activeTab = tab },
                                    icon = { Icon(tabIcon(tab), contentDescription = tab.label) },
                                    label = { Text(tab.label, fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = FiColors.Ink,
                                        selectedTextColor = FiColors.Ink,
                                        unselectedIconColor = FiColors.Muted,
                                        unselectedTextColor = FiColors.Muted,
                                        indicatorColor = FiColors.SubtleFill,
                                    ),
                                )
                            }
                        }
                    }
                }
            },
        ) { inner ->
            mainContent(Modifier.padding(inner))
        }
    }

    // Post-Scan Preview Sheet (A on good quality + Preview mode)
    postScanOutcome?.let { outcome ->
        PostScanPreviewSheet(
            outcome = outcome,
            companyName = companyName,
            postScanMode = postScanMode,
            defaultFilter = defaultFilter,
            onPostScanModeChange = {
                postScanMode = it
                prefs.edit().putString(KEY_POST_SCAN_MODE, it).apply()
            },
            onFilterChange = {
                defaultFilter = it
                prefs.edit().putString(KEY_DEFAULT_FILTER, it).apply()
            },
            onScopeToggle = { newScope ->
                defaultScope = newScope
                prefs.edit().putString(KEY_DEFAULT_SCOPE, newScope).apply()
                FiBridge.updateReceiptFields(
                    outcome.receipt.index.toLong(),
                    outcome.receipt.merchant,
                    outcome.receipt.category,
                    newScope,
                    outcome.receipt.total?.toString().orEmpty(),
                    outcome.receipt.taxAmount?.toString().orEmpty(),
                    outcome.receipt.currency,
                    outcome.receipt.notes,
                )
                refreshTick++
            },
            onZoom = { bmp -> zoomBitmap = bmp to outcome.receipt.title },
            onScanNext = {
                postScanOutcome = null
                startDocumentScan()
            },
            onDone = { postScanOutcome = null },
        )
    }

    // Receipt Detail Sheet
    selectedReceipt?.let { rec ->
        ReceiptDetailSheet(
            item = rec,
            signedIn = snapshot.activeAccount != null,
            showTechnical = canSeeTech,
            onDismiss = { selectedReceipt = null },
            onZoom = { bmp -> zoomBitmap = bmp to rec.title },
            onUpdated = {
                refreshTick++
                selectedReceipt = loadSnapshot().receipts.firstOrNull { it.id == rec.id }
            },
            onDeleted = {
                selectedReceipt = null
                refreshTick++
            },
        )
    }

    // Full-screen Pinch-to-Zoom Viewer
    zoomBitmap?.let { (bmp, title) ->
        ZoomableImageDialog(
            bitmap = bmp,
            title = title,
            onDismiss = { zoomBitmap = null },
        )
    }

    if (showQRManualDialog) {
        ManualQRDialog(
            onDismiss = { showQRManualDialog = false },
            onSubmit = { payload ->
                showQRManualDialog = false
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        runCatching { JSONObject(FiBridge.signInWithQR(payload, "https://fi.bantoo.app")) }.getOrNull()
                    }
                    refreshTick++
                    snackbarHostState.showSnackbar(
                        if (res?.optBoolean("ok") == true) "Connected to ${res.optString("companyName")}"
                        else res?.optString("error") ?: "Invalid invite"
                    )
                }
            },
        )
    }

    if (showInviteDialog) {
        InviteTeamMemberDialog(onDismiss = { showInviteDialog = false })
    }

    if (showSelfLinkDialog) {
        SelfLinkQRDialog(onDismiss = { showSelfLinkDialog = false })
    }
}

private suspend fun processCapturedPages(
    context: Context,
    pages: List<ByteArray>,
    defaultScope: String,
    defaultCurrency: String,
    defaultFilter: String,
    signedIn: Boolean,
): CaptureOutcome? = withContext(Dispatchers.Default) {
    var lastOutcome: CaptureOutcome? = null
    for (raw in pages) {
        val prepared = ReceiptImagePrep.prepare(
            context = context,
            rawBytes = raw,
            filterMode = defaultFilter,
            autoCrop = true,
        ) ?: continue
        val boxesJSON = ReceiptImagePrep.recognizeTextBoxesBlocking(prepared.previewBitmap)
        val resObj = JSONObject(
            FiBridge.addCapturedReceiptWithOCRBoxes(
                "receipt",
                defaultScope,
                defaultCurrency,
                prepared.filename,
                prepared.originalBytes.toLong(),
                prepared.compressedBytes.toLong(),
                prepared.width.toLong(),
                prepared.height.toLong(),
                prepared.filter,
                prepared.sha256,
                "",
                boxesJSON,
            )
        )
        if (signedIn) {
            runCatching { FiBridge.syncReceipt(0, prepared.file.absolutePath) }
        }
        val latest = loadSnapshot().receipts.firstOrNull() ?: continue
        lastOutcome = CaptureOutcome(
            receipt = latest,
            bitmap = prepared.previewBitmap,
            qualityScore = resObj.optDouble("qualityScore", 0.0),
            isGoodQuality = resObj.optBoolean("isGoodQuality", false),
            mathVerified = resObj.optBoolean("mathVerified", false),
        )
    }
    lastOutcome
}

private fun tabIcon(tab: FiTab) = when (tab) {
    FiTab.Inbox -> Icons.Outlined.Description
    FiTab.Insights -> Icons.Outlined.PieChart
    FiTab.Account -> Icons.Outlined.AccountCircle
}

// ---------------------------------------------------------------------------
// Shared Components
// ---------------------------------------------------------------------------

@Composable
private fun FiLogo(size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.24f))
            .background(FiColors.Ink)
            .border(0.75.dp, Color(0x14000000), RoundedCornerShape(size * 0.24f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_fi_logo_glyph),
            contentDescription = "Fi",
            tint = FiColors.OffWhite,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun AccountSwitcherHeader(
    companyName: String,
    accounts: List<AccountUi>,
    onSwitch: (String) -> Unit,
    onManage: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { if (accounts.size > 1) expanded = true else onManage() }
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FiLogo(size = 34.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(companyName, fontFamily = SpaceMono, fontSize = 15.sp, color = FiColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    accounts.firstOrNull { it.isActive }?.roleLabel ?: "Sign in",
                    fontSize = 11.sp,
                    color = if (accounts.isNotEmpty()) FiColors.Green else FiColors.Muted,
                )
            }
            if (accounts.size > 1) {
                Icon(Icons.Outlined.SwapHoriz, contentDescription = "Switch account", tint = FiColors.Muted, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            accounts.forEach { a ->
                DropdownMenuItem(
                    text = { Text("${a.companyName} · ${a.fullName}") },
                    onClick = { expanded = false; onSwitch(a.accountID) },
                )
            }
        }
    }
}

@Composable
private fun FiTopBar(
    title: String,
    companyName: String,
    accounts: List<AccountUi>,
    onSwitchAccount: (String) -> Unit,
    onAccountClick: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Surface(color = FiColors.Bg, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FiLogo(size = 32.dp)
            Spacer(Modifier.width(10.dp))
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = FiColors.Ink, modifier = Modifier.weight(1f))

            Box {
                Surface(
                    onClick = { if (accounts.size > 1) menuExpanded = true else onAccountClick() },
                    shape = CircleShape,
                    color = if (accounts.isNotEmpty()) FiColors.GreenSoft else FiColors.Card,
                    border = if (accounts.isNotEmpty()) null else BorderStroke(0.75.dp, FiColors.Border),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Business,
                            contentDescription = null,
                            tint = if (accounts.isNotEmpty()) FiColors.Green else FiColors.Muted,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            companyName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (accounts.isNotEmpty()) FiColors.Green else FiColors.Ink,
                            maxLines = 1,
                        )
                    }
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    accounts.forEach { a ->
                        DropdownMenuItem(
                            text = { Text("${a.companyName} · ${a.fullName}") },
                            onClick = { menuExpanded = false; onSwitchAccount(a.accountID) },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Manage Accounts") },
                        onClick = { menuExpanded = false; onAccountClick() },
                    )
                }
            }
        }
    }
}

@Composable
private fun FinancialStrip(report: ReportSnapshotUi?) {
    val total = report?.totalSpendFormatted ?: "K0.00"
    val biz = report?.businessSpendFormatted ?: "K0.00"
    val pers = report?.personalSpendFormatted ?: "K0.00"
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FinancialTile(Icons.Outlined.CalendarToday, "This month", total, FiColors.Ink, Modifier.weight(1f))
        FinancialTile(Icons.Outlined.WorkOutline, "Business", biz, FiColors.Ink, Modifier.weight(1f))
        FinancialTile(Icons.Outlined.Person, "Personal", pers, FiColors.Muted, Modifier.weight(1f))
    }
}

@Composable
private fun FinancialTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = FiColors.Card,
        border = BorderStroke(0.75.dp, FiColors.Border),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(icon, contentDescription = null, tint = FiColors.Muted, modifier = Modifier.size(12.dp))
                Text(label, fontSize = 11.sp, color = FiColors.Muted, maxLines = 1)
            }
            Text(value, fontSize = 15.sp, fontFamily = SpaceMono, fontWeight = FontWeight.Bold, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ScopeFilterRow(selected: String?, onSelect: (String?) -> Unit) {
    val options = listOf(null to "All", "business" to "Business", "personal" to "Personal")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            val isSel = selected == value
            FilterChip(
                selected = isSel,
                onClick = { onSelect(value) },
                label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium) },
                shape = CircleShape,
                border = FilterChipDefaults.filterChipBorder(true, isSel, borderColor = FiColors.Border, selectedBorderColor = FiColors.Ink),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = FiColors.Card,
                    labelColor = FiColors.Ink,
                    selectedContainerColor = FiColors.Ink,
                    selectedLabelColor = FiColors.OffWhite,
                ),
            )
        }
    }
}

@Composable
private fun ReceiptRowCard(item: ReceiptUi, showTechnical: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = FiColors.Card,
        border = BorderStroke(0.75.dp, FiColors.Border),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(FiColors.SubtleFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (item.scope == "business") Icons.Outlined.WorkOutline else Icons.Outlined.Person,
                    contentDescription = null,
                    tint = FiColors.Ink,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = FiColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val subtitle = buildString {
                    append(item.dateShort)
                    append(" · ")
                    append(item.category)
                    if (item.ownerFullName.isNotBlank()) {
                        append(" · ")
                        append(item.ownerFullName.substringBefore(" "))
                    }
                }
                Text(subtitle, fontSize = 11.sp, color = FiColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val verified = item.status == "extracted" || item.status == "synced"
                    Icon(
                        if (verified) Icons.Outlined.CheckCircle else Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = if (verified) FiColors.Green else FiColors.Orange,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        if (verified) "Verified" else "Processing",
                        fontSize = 11.sp,
                        color = if (verified) FiColors.Green else FiColors.Orange,
                        fontWeight = FontWeight.Medium,
                    )
                    if (showTechnical && item.compressedBytes > 0) {
                        Text("· ${ReceiptImagePrep.formatBytes(item.compressedBytes)}", fontSize = 10.sp, fontFamily = SpaceMono, color = FiColors.Muted)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (item.total != null) formatMoney(item.total, item.currency) else "—",
                    fontSize = 14.sp,
                    fontFamily = SpaceMono,
                    fontWeight = FontWeight.Bold,
                    color = FiColors.Ink,
                )
                if (item.taxAmount != null && item.taxAmount > 0) {
                    Text("VAT ${formatMoney(item.taxAmount, item.currency)}", fontSize = 10.sp, color = FiColors.Muted)
                }
            }
        }
    }
}

@Composable
private fun EmptyReceiptsCard(onScan: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = FiColors.Card,
        border = BorderStroke(0.75.dp, FiColors.Border),
    ) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Outlined.DocumentScanner, contentDescription = null, tint = FiColors.Muted, modifier = Modifier.size(40.dp))
            Text("No receipts yet", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = FiColors.Ink)
            Text("Tap Scan to capture your first receipt or invoice.", fontSize = 13.sp, color = FiColors.Muted, textAlign = TextAlign.Center)
            Button(
                onClick = onScan,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = FiColors.Ink, contentColor = FiColors.OffWhite),
            ) {
                Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Scan")
            }
        }
    }
}

@Composable
private fun ActivityBanner(text: String) {
    Surface(shape = RoundedCornerShape(12.dp), color = FiColors.Card, border = BorderStroke(0.75.dp, FiColors.Border), modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = FiColors.Ink)
            Text(text, fontSize = 12.sp, color = FiColors.Ink)
        }
    }
}

@Composable
private fun WarningBanner(text: String, onDismiss: () -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), color = FiColors.OrangeSoft, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = FiColors.Orange, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(text, fontSize = 12.sp, color = FiColors.Ink, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = "Dismiss", modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun PendingUploadBanner(count: Long, onRetry: () -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), color = FiColors.OrangeSoft, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CloudUpload, contentDescription = null, tint = FiColors.Orange, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("$count waiting to upload", fontSize = 12.sp, color = FiColors.Orange, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            TextButton(onClick = onRetry) { Text("Retry", color = FiColors.Orange, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
        }
    }
}

// ---------------------------------------------------------------------------
// Post-Scan Preview Sheet + Pinch-to-Zoom Viewer
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostScanPreviewSheet(
    outcome: CaptureOutcome,
    companyName: String,
    postScanMode: String,
    defaultFilter: String,
    onPostScanModeChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onScopeToggle: (String) -> Unit,
    onZoom: (Bitmap) -> Unit,
    onScanNext: () -> Unit,
    onDone: () -> Unit,
) {
    var showTech by remember { mutableStateOf(false) }
    var currentScope by remember { mutableStateOf(outcome.receipt.scope) }
    val segColors = SegmentedButtonDefaults.colors(
        activeContainerColor = FiColors.Ink,
        activeContentColor = FiColors.OffWhite,
        inactiveContainerColor = FiColors.Card,
        inactiveContentColor = FiColors.Ink,
        activeBorderColor = FiColors.Ink,
        inactiveBorderColor = FiColors.Border,
    )

    ModalBottomSheet(
        onDismissRequest = onDone,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = FiColors.Card,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            outcome.bitmap?.let { bmp ->
                Box(modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(16.dp)).background(FiColors.SubtleFill).clickable { onZoom(bmp) }) {
                    Image(bitmap = bmp.asImageBitmap(), contentDescription = "Receipt preview", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    Surface(
                        shape = CircleShape,
                        color = Color(0x99000000),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Outlined.OpenInFull, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Text("Zoom", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(outcome.receipt.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = FiColors.Ink)
                    Text(
                        if (outcome.mathVerified) "Saved to $companyName · Totals checked" else "Saved to $companyName",
                        fontSize = 12.sp,
                        color = FiColors.Green,
                    )
                }
                Text(
                    if (outcome.receipt.total != null) formatMoney(outcome.receipt.total, outcome.receipt.currency) else "Processing",
                    fontFamily = SpaceMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = FiColors.Ink,
                )
            }

            val scopeOpts = listOf("business" to "Business", "personal" to "Personal")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                scopeOpts.forEachIndexed { idx, (key, label) ->
                    SegmentedButton(
                        selected = currentScope == key,
                        onClick = { currentScope = key; onScopeToggle(key) },
                        shape = SegmentedButtonDefaults.itemShape(idx, scopeOpts.size),
                        colors = segColors,
                    ) { Text(label, fontSize = 12.sp) }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("After scanning", fontSize = 12.sp, color = FiColors.Muted, modifier = Modifier.weight(1f))
                val modeOpts = listOf("preview" to "Preview", "continuous" to "Batch")
                SingleChoiceSegmentedButtonRow(modifier = Modifier.width(190.dp)) {
                    modeOpts.forEachIndexed { idx, (key, label) ->
                        SegmentedButton(
                            selected = postScanMode == key,
                            onClick = { onPostScanModeChange(key) },
                            shape = SegmentedButtonDefaults.itemShape(idx, modeOpts.size),
                            colors = segColors,
                        ) { Text(label, fontSize = 12.sp) }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { showTech = !showTech }) {
                Checkbox(checked = showTech, onCheckedChange = { showTech = it })
                Text("Technical options", fontSize = 12.sp, color = FiColors.Muted)
            }
            if (showTech) {
                val filterOpts = listOf("document_bw" to "B&W Doc", "enhanced" to "Enhanced", "original" to "Original")
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    filterOpts.forEachIndexed { idx, (key, label) ->
                        SegmentedButton(
                            selected = defaultFilter == key,
                            onClick = { onFilterChange(key) },
                            shape = SegmentedButtonDefaults.itemShape(idx, filterOpts.size),
                            colors = segColors,
                        ) { Text(label, fontSize = 11.sp) }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onDone, modifier = Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(12.dp)) {
                    Text("Done", color = FiColors.Ink)
                }
                Button(
                    onClick = onScanNext,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FiColors.Ink, contentColor = FiColors.OffWhite),
                ) {
                    Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan Next", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ZoomableImageDialog(bitmap: Bitmap, title: String, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = {
                            if (scale > 1.2f) { scale = 1f; offset = Offset.Zero } else { scale = 2.6f }
                        })
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 6f)
                            scale = newScale
                            offset = if (newScale > 1.02f) offset + pan else Offset.Zero
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            )
            Row(
                modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (title.isNotBlank()) {
                    Text(title, color = Color.White, fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f))
                } else {
                    Spacer(Modifier.weight(1f))
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0x44FFFFFF)),
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Color.White)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Receipt Detail Sheet
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReceiptDetailSheet(
    item: ReceiptUi,
    signedIn: Boolean,
    showTechnical: Boolean,
    onDismiss: () -> Unit,
    onZoom: (Bitmap) -> Unit,
    onUpdated: () -> Unit,
    onDeleted: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var previewBmp by remember(item.id) {
        val localFile = if (item.filename.isNotEmpty()) File(File(context.filesDir, "receipts"), item.filename) else null
        mutableStateOf(if (localFile != null && localFile.exists()) BitmapFactory.decodeFile(localFile.absolutePath) else null)
    }
    var showEdit by remember { mutableStateOf(false) }

    LaunchedEffect(item.id, previewBmp) {
        if (previewBmp == null && signedIn && item.remoteName.isNotEmpty()) {
            val b64 = withContext(Dispatchers.IO) { runCatching { FiBridge.fetchReceiptImageBase64(item.index.toLong()) }.getOrDefault("") }
            if (b64.isNotBlank()) {
                val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    previewBmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = FiColors.Card,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = FiColors.Ink)
                    Text("${item.dateShort} · ${item.category}", fontSize = 12.sp, color = FiColors.Muted)
                }
                Text(
                    if (item.total != null) formatMoney(item.total, item.currency) else "Processing",
                    fontFamily = SpaceMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = FiColors.Ink,
                )
            }

            previewBmp?.let { bmp ->
                Box(modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(14.dp)).background(FiColors.SubtleFill).clickable { onZoom(bmp) }) {
                    Image(bitmap = bmp.asImageBitmap(), contentDescription = item.title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    Surface(shape = CircleShape, color = Color(0x99000000), modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Outlined.OpenInFull, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Text("Zoom", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Surface(shape = RoundedCornerShape(14.dp), color = FiColors.Bg, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DetailKV("Scope", item.scope.replaceFirstChar { it.uppercase() })
                    if (item.ownerFullName.isNotBlank()) DetailKV("Submitted by", item.ownerFullName)
                    item.subtotal?.let { DetailKV("Subtotal", formatMoney(it, item.currency)) }
                    item.taxAmount?.let { DetailKV("Tax / VAT", formatMoney(it, item.currency)) }
                    if (item.paymentMethod.isNotBlank()) DetailKV("Payment", item.paymentMethod)
                    if (item.notes.isNotBlank()) Text(item.notes, fontSize = 12.sp, color = FiColors.Muted)
                    if (showTechnical) {
                        HorizontalDivider(color = FiColors.Border, thickness = 0.5.dp)
                        if (item.compressedBytes > 0) DetailKV("Size", ReceiptImagePrep.formatBytes(item.compressedBytes))
                        if (item.width > 0) DetailKV("Resolution", "${item.width}×${item.height}")
                        if (item.remoteName.isNotBlank()) DetailKV("Record", item.remoteName)
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { showEdit = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = FiColors.Ink)
                    Spacer(Modifier.width(6.dp))
                    Text("Edit", color = FiColors.Ink)
                }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { FiBridge.deleteReceipt(item.index.toLong(), true) }
                            onDeleted()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFFECACA)),
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = FiColors.Danger)
                    Spacer(Modifier.width(6.dp))
                    Text("Delete", color = FiColors.Danger)
                }
            }
        }
    }

    if (showEdit) {
        EditReceiptDialog(
            item = item,
            onDismiss = { showEdit = false },
            onSave = { merchant, cat, sc, tot, tax, cur, notes ->
                showEdit = false
                FiBridge.updateReceiptFields(item.index.toLong(), merchant, cat, sc, tot, tax, cur, notes)
                if (signedIn) {
                    scope.launch {
                        withContext(Dispatchers.IO) { FiBridge.syncReceipt(item.index.toLong(), "") }
                        onUpdated()
                    }
                } else {
                    onUpdated()
                }
            },
        )
    }
}

@Composable
private fun DetailKV(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, fontSize = 12.sp, color = FiColors.Muted, modifier = Modifier.weight(1f))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = FiColors.Ink)
    }
}

@Composable
private fun EditReceiptDialog(
    item: ReceiptUi,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String) -> Unit,
) {
    var merchant by remember { mutableStateOf(item.merchant) }
    var category by remember { mutableStateOf(item.category) }
    var sc by remember { mutableStateOf(item.scope) }
    var total by remember { mutableStateOf(item.total?.toString().orEmpty()) }
    var tax by remember { mutableStateOf(item.taxAmount?.toString().orEmpty()) }
    var currency by remember { mutableStateOf(item.currency) }
    var notes by remember { mutableStateOf(item.notes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit receipt") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(value = merchant, onValueChange = { merchant = it }, label = { Text("Merchant") }, singleLine = true)
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true)
                OutlinedTextField(value = total, onValueChange = { total = it }, label = { Text("Total") }, singleLine = true)
                OutlinedTextField(value = tax, onValueChange = { tax = it }, label = { Text("Tax / VAT") }, singleLine = true)
                OutlinedTextField(value = currency, onValueChange = { currency = it }, label = { Text("Currency") }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") })
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(merchant, category, sc, total, tax, currency, notes) }) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------------------
// Insights Tab (Financial-First Multi-Currency Reporting & Export)
// ---------------------------------------------------------------------------

@Composable
private fun InsightsTabView(snapshot: AppSnapshot, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedPeriod by remember { mutableStateOf("all_time") }
    var selectedScope by remember { mutableStateOf("all") }
    var selectedCurrency by remember { mutableStateOf("") }
    var pendingExportText by remember { mutableStateOf("") }

    val report = remember(snapshot, selectedPeriod, selectedScope, selectedCurrency) {
        loadReport(selectedPeriod, selectedScope, selectedCurrency)
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        if (uri != null && pendingExportText.isNotEmpty()) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(pendingExportText.toByteArray()) } }.isSuccess
                }
                onMessage(if (ok) "Exported" else "Export failed")
            }
        }
    }

    val periods = listOf("all_time" to "All Time", "this_month" to "This Month", "last_month" to "Last Month", "last_90_days" to "90 Days")
    val scopes = listOf("all" to "All", "business" to "Business", "personal" to "Personal")

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (report != null) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = FiColors.Card, border = BorderStroke(0.75.dp, FiColors.Border), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            periods.forEach { (k, label) ->
                                val sel = selectedPeriod == k
                                FilterChip(
                                    selected = sel,
                                    onClick = { selectedPeriod = k },
                                    label = { Text(label, fontSize = 12.sp) },
                                    shape = CircleShape,
                                    border = FilterChipDefaults.filterChipBorder(true, sel, borderColor = FiColors.Border, selectedBorderColor = FiColors.Ink),
                                    colors = FilterChipDefaults.filterChipColors(containerColor = FiColors.Card, selectedContainerColor = FiColors.Ink, selectedLabelColor = FiColors.OffWhite),
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            scopes.forEach { (k, label) ->
                                val sel = selectedScope == k
                                FilterChip(
                                    selected = sel,
                                    onClick = { selectedScope = k },
                                    label = { Text(label, fontSize = 12.sp) },
                                    shape = CircleShape,
                                    border = FilterChipDefaults.filterChipBorder(true, sel, borderColor = FiColors.Border, selectedBorderColor = FiColors.Ink),
                                    colors = FilterChipDefaults.filterChipColors(containerColor = FiColors.Card, selectedContainerColor = FiColors.Ink, selectedLabelColor = FiColors.OffWhite),
                                )
                            }
                        }
                        if (report.currencyPills.size > 1) {
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                report.currencyPills.forEach { p ->
                                    val sel = report.activeCurrency == p.currency
                                    FilterChip(
                                        selected = sel,
                                        onClick = { selectedCurrency = p.currency },
                                        label = { Text("${p.currency} · ${p.formatted}", fontFamily = SpaceMono, fontSize = 12.sp) },
                                        shape = CircleShape,
                                        border = FilterChipDefaults.filterChipBorder(true, sel, borderColor = FiColors.Border, selectedBorderColor = FiColors.Ink),
                                        colors = FilterChipDefaults.filterChipColors(containerColor = FiColors.Card, selectedContainerColor = FiColors.Ink, selectedLabelColor = FiColors.OffWhite),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Surface(shape = RoundedCornerShape(18.dp), color = FiColors.Card, border = BorderStroke(0.75.dp, FiColors.Border), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(report.activeCurrency, fontFamily = SpaceMono, fontSize = 11.sp, color = FiColors.Muted)
                        Text(report.totalSpendFormatted, fontFamily = SpaceMono, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = FiColors.Ink)
                        Text("VAT: ${report.taxTotalFormatted} · ${report.extractedCount} verified", fontSize = 12.sp, color = FiColors.Muted)
                        Row(modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(FiColors.SubtleFill), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(modifier = Modifier.fillMaxHeight().weight(report.businessRatio.coerceAtLeast(0.02f)).background(FiColors.Ink))
                            Box(modifier = Modifier.fillMaxHeight().weight((1f - report.businessRatio).coerceAtLeast(0.02f)).background(Color(0xFFC7C7CC)))
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text("Business ${report.businessSpendFormatted}", fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            Text("Personal ${report.personalSpendFormatted}", fontSize = 12.sp, color = FiColors.Muted)
                        }
                    }
                }
            }

            item {
                Surface(shape = RoundedCornerShape(18.dp), color = FiColors.Card, border = BorderStroke(0.75.dp, FiColors.Border), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("CATEGORIES", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = FiColors.Muted)
                        if (report.categories.isEmpty()) {
                            Text("No verified receipts yet.", fontSize = 13.sp, color = FiColors.Muted)
                        } else {
                            val maxAmt = report.categories.first().amount.coerceAtLeast(1.0)
                            report.categories.forEach { cat ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        Text("${cat.category} (${cat.count})", fontSize = 13.sp, modifier = Modifier.weight(1f))
                                        Text(cat.formatted, fontFamily = SpaceMono, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                    LinearProgressIndicator(
                                        progress = { (cat.amount / maxAmt).toFloat().coerceIn(0.05f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                                        color = FiColors.Ink,
                                        trackColor = FiColors.SubtleFill,
                                        gapSize = 0.dp,
                                        drawStopIndicator = {},
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Surface(shape = RoundedCornerShape(18.dp), color = FiColors.Card, border = BorderStroke(0.75.dp, FiColors.Border), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("TOP VENDORS", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = FiColors.Muted)
                        if (report.merchants.isEmpty()) {
                            Text("No vendor totals yet.", fontSize = 13.sp, color = FiColors.Muted)
                        } else {
                            report.merchants.forEach { m ->
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text("${m.merchant} (${m.count})", fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(m.formatted, fontFamily = SpaceMono, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            pendingExportText = FiBridge.exportCSV(selectedPeriod, selectedScope, report.activeCurrency)
                            saveLauncher.launch("fi-receipts-${selectedPeriod}.csv")
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = FiColors.Ink, contentColor = FiColors.OffWhite),
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("CSV")
                    }
                    OutlinedButton(
                        onClick = {
                            pendingExportText = FiBridge.exportReportBundleJSON(selectedPeriod, selectedScope, report.activeCurrency)
                            saveLauncher.launch("fi-report-${selectedPeriod}.json")
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(16.dp), tint = FiColors.Ink)
                        Spacer(Modifier.width(6.dp))
                        Text("JSON", color = FiColors.Ink)
                    }
                    OutlinedButton(
                        onClick = {
                            val csv = FiBridge.exportCSV(selectedPeriod, selectedScope, report.activeCurrency)
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, csv)
                            }, "Share CSV"))
                        },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp), tint = FiColors.Ink)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Account Tab (Multi-Site Switcher, QR Onboarding, First-Admin Company Setup)
// ---------------------------------------------------------------------------

@Composable
private fun AccountTabView(
    snapshot: AppSnapshot,
    defaultScope: String,
    defaultFilter: String,
    postScanMode: String,
    showTechDetails: Boolean,
    onDefaultScopeChange: (String) -> Unit,
    onDefaultFilterChange: (String) -> Unit,
    onPostScanModeChange: (String) -> Unit,
    onShowTechChange: (Boolean) -> Unit,
    onStartQRScan: () -> Unit,
    onOpenInvite: () -> Unit,
    onOpenSelfLink: () -> Unit,
    onRefresh: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val active = snapshot.activeAccount
    var showSignInForm by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var siteURL by remember { mutableStateOf("https://fi.bantoo.app") }
    var isWorking by remember { mutableStateOf(false) }

    var adminCompany by remember(active?.accountID, active?.companyName) { mutableStateOf(active?.companyName.orEmpty()) }
    var adminCurrency by remember(active?.accountID, active?.defaultCurrency) { mutableStateOf(active?.defaultCurrency ?: "ZMW") }
    var adminVisibility by remember(active?.accountID, active?.teamVisibility) { mutableStateOf(active?.teamVisibility ?: "own_only") }
    var adminAIMode by remember(active?.accountID, active?.aiMode) { mutableStateOf(active?.aiMode ?: "shared_mcp") }
    var adminAIKey by remember { mutableStateOf("") }

    val segColors = SegmentedButtonDefaults.colors(
        activeContainerColor = FiColors.Ink,
        activeContentColor = FiColors.OffWhite,
        inactiveContainerColor = FiColors.Card,
        inactiveContentColor = FiColors.Ink,
        activeBorderColor = FiColors.Ink,
        inactiveBorderColor = FiColors.Border,
    )

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // First-Admin Company Setup card
        if (active != null && active.isSystemManager && !active.setupCompleted) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = FiColors.Card, border = BorderStroke(1.dp, FiColors.Ink), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Confirm your company", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = FiColors.Ink)
                        Text("Shown across your team's app instead of server links.", fontSize = 12.sp, color = FiColors.Muted)
                        OutlinedTextField(value = adminCompany, onValueChange = { adminCompany = it }, label = { Text("Company name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        if (active.suggestedCompanies.isNotEmpty()) {
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                active.suggestedCompanies.forEach { s ->
                                    FilterChip(selected = adminCompany == s, onClick = { adminCompany = s }, label = { Text(s, fontSize = 12.sp) }, shape = CircleShape)
                                }
                            }
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        FiBridge.updateSiteConfig(adminCompany, adminCurrency, active.defaultScope, adminVisibility, adminAIMode, active.aiProvider, active.aiModel, "")
                                    }
                                    onRefresh()
                                    onMessage("Company saved")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = FiColors.Ink, contentColor = FiColors.OffWhite),
                        ) { Text("Save") }
                    }
                }
            }
        }

        // Accounts & Multi-Site Switcher
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = FiColors.Card, border = BorderStroke(0.75.dp, FiColors.Border), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ACCOUNTS", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = FiColors.Muted)
                    if (snapshot.accounts.isEmpty()) {
                        Button(
                            onClick = onStartQRScan,
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = FiColors.Ink, contentColor = FiColors.OffWhite),
                        ) {
                            Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Scan QR to Sign In", fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        snapshot.accounts.forEach { acct ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (acct.isActive) FiColors.SubtleFill else Color.Transparent)
                                    .clickable { FiBridge.switchAccount(acct.accountID); onRefresh() }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                FiLogo(size = 34.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(acct.companyName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = FiColors.Ink)
                                    Text("${acct.fullName} · ${acct.roleLabel}", fontSize = 11.sp, color = FiColors.Muted)
                                }
                                if (acct.isActive) Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = FiColors.Green, modifier = Modifier.size(18.dp))
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (active?.isSystemManager == true) {
                                Button(
                                    onClick = onOpenInvite,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = FiColors.Ink, contentColor = FiColors.OffWhite),
                                ) {
                                    Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Invite QR", fontSize = 12.sp)
                                }
                            } else {
                                OutlinedButton(onClick = onOpenSelfLink, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                                    Icon(Icons.Outlined.QrCode, contentDescription = null, modifier = Modifier.size(16.dp), tint = FiColors.Ink)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Link Device", fontSize = 12.sp, color = FiColors.Ink)
                                }
                            }
                            OutlinedButton(
                                onClick = { FiBridge.signOut(); onRefresh() },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Color(0xFFFECACA)),
                            ) { Text("Sign Out", fontSize = 12.sp, color = FiColors.Danger) }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = onStartQRScan) {
                                Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add via QR", fontSize = 12.sp)
                            }
                            TextButton(onClick = { showSignInForm = !showSignInForm }) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add email login", fontSize = 12.sp)
                            }
                        }
                    }

                    if (snapshot.accounts.isEmpty() || showSignInForm) {
                        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = siteURL, onValueChange = { siteURL = it }, label = { Text("Site address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                isWorking = true
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        runCatching { JSONObject(FiBridge.signIn(siteURL, email, password)) }.getOrNull()
                                    }
                                    isWorking = false
                                    if (res?.optBoolean("ok") == true) {
                                        password = ""
                                        showSignInForm = false
                                        onRefresh()
                                        onMessage("Connected to ${res.optString("companyName")}")
                                    } else {
                                        onMessage(res?.optString("error") ?: "Sign in failed")
                                    }
                                }
                            },
                            enabled = !isWorking && email.isNotBlank() && password.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = FiColors.Ink, contentColor = FiColors.OffWhite),
                        ) { Text(if (isWorking) "Signing in…" else "Sign In") }
                    }
                }
            }
        }

        // Scanning Defaults
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = FiColors.Card, border = BorderStroke(0.75.dp, FiColors.Border), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("SCANNING", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = FiColors.Muted)
                    val scopeOpts = listOf("business" to "Business", "personal" to "Personal")
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        scopeOpts.forEachIndexed { idx, (key, label) ->
                            SegmentedButton(selected = defaultScope == key, onClick = { onDefaultScopeChange(key) }, shape = SegmentedButtonDefaults.itemShape(idx, 2), colors = segColors) {
                                Text(label, fontSize = 12.sp)
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("After scanning", fontSize = 13.sp, color = FiColors.Ink, modifier = Modifier.weight(1f))
                        val modeOpts = listOf("preview" to "Preview", "continuous" to "Batch")
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.width(180.dp)) {
                            modeOpts.forEachIndexed { idx, (key, label) ->
                                SegmentedButton(selected = postScanMode == key, onClick = { onPostScanModeChange(key) }, shape = SegmentedButtonDefaults.itemShape(idx, 2), colors = segColors) {
                                    Text(label, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Admin Team & AI Settings (System Manager ONLY)
        if (active?.isSystemManager == true) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = FiColors.Card, border = BorderStroke(0.75.dp, FiColors.Border), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("TEAM & AI (ADMIN)", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = FiColors.Muted)
                        OutlinedTextField(value = adminCompany, onValueChange = { adminCompany = it }, label = { Text("Company name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = adminCurrency, onValueChange = { adminCurrency = it }, label = { Text("Default currency") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                        val visOpts = listOf("own_only" to "Own receipts", "everyone" to "Everyone sees all")
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            visOpts.forEachIndexed { idx, (k, l) ->
                                SegmentedButton(selected = adminVisibility == k, onClick = { adminVisibility = k }, shape = SegmentedButtonDefaults.itemShape(idx, 2), colors = segColors) {
                                    Text(l, fontSize = 11.sp)
                                }
                            }
                        }

                        val aiOpts = listOf("shared_mcp" to "Shared MCP", "server_api" to "Server AI API")
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            aiOpts.forEachIndexed { idx, (k, l) ->
                                SegmentedButton(selected = adminAIMode == k, onClick = { adminAIMode = k }, shape = SegmentedButtonDefaults.itemShape(idx, 2), colors = segColors) {
                                    Text(l, fontSize = 11.sp)
                                }
                            }
                        }

                        if (adminAIMode == "server_api") {
                            OutlinedTextField(value = adminAIKey, onValueChange = { adminAIKey = it }, label = { Text(if (active.hasServerAIKey) "API key (saved)" else "API key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        runCatching {
                                            JSONObject(FiBridge.updateSiteConfig(adminCompany, adminCurrency, active.defaultScope, adminVisibility, adminAIMode, active.aiProvider, active.aiModel, adminAIKey))
                                        }.getOrNull()
                                    }
                                    adminAIKey = ""
                                    onRefresh()
                                    onMessage(if (res?.optBoolean("ok") == true) "Team settings saved" else res?.optString("error") ?: "Failed")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = FiColors.Ink, contentColor = FiColors.OffWhite),
                        ) { Text("Save Team Settings") }

                        HorizontalDivider(color = FiColors.Border, thickness = 0.5.dp)

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp), tint = FiColors.Muted)
                            Spacer(Modifier.width(8.dp))
                            Text("Show technical details", fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Switch(checked = showTechDetails, onCheckedChange = onShowTechChange)
                        }

                        if (showTechDetails) {
                            DetailKV("Server URL", active.siteURL)
                            DetailKV("Role", "System Manager")
                            val filterOpts = listOf("document_bw" to "B&W Doc", "enhanced" to "Enhanced", "original" to "Original")
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                filterOpts.forEachIndexed { idx, (k, l) ->
                                    SegmentedButton(selected = defaultFilter == k, onClick = { onDefaultFilterChange(k) }, shape = SegmentedButtonDefaults.itemShape(idx, 3), colors = segColors) {
                                        Text(l, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// QR Dialogs (Manual Paste, Team Invite Generator, Self Link)
// ---------------------------------------------------------------------------

@Composable
private fun ManualQRDialog(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var payload by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Join via Invite Link") },
        text = { OutlinedTextField(value = payload, onValueChange = { payload = it }, label = { Text("fi://link?site=…&code=…") }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onSubmit(payload) }, enabled = payload.isNotBlank()) { Text("Join") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun InviteTeamMemberDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("user") }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    val segColors = SegmentedButtonDefaults.colors(
        activeContainerColor = FiColors.Ink,
        activeContentColor = FiColors.OffWhite,
        inactiveContainerColor = FiColors.Card,
        inactiveContentColor = FiColors.Ink,
        activeBorderColor = FiColors.Ink,
        inactiveBorderColor = FiColors.Border,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Invite Member") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (qrBitmap != null) {
                    Image(bitmap = qrBitmap!!.asImageBitmap(), contentDescription = "Invite QR", modifier = Modifier.size(210.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(8.dp))
                    Text(statusText ?: "Scan from Fi on their phone", fontSize = 12.sp, color = FiColors.Muted, textAlign = TextAlign.Center)
                } else {
                    OutlinedTextField(value = fullName, onValueChange = { fullName = it }, label = { Text("Full name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    val roleOpts = listOf("user" to "Member", "admin" to "Admin")
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        roleOpts.forEachIndexed { idx, (k, l) ->
                            SegmentedButton(selected = role == k, onClick = { role = k }, shape = SegmentedButtonDefaults.itemShape(idx, 2), colors = segColors) {
                                Text(l, fontSize = 12.sp)
                            }
                        }
                    }
                    statusText?.let { Text(it, fontSize = 12.sp, color = FiColors.Danger) }
                }
            }
        },
        confirmButton = {
            if (qrBitmap == null) {
                TextButton(
                    enabled = !isLoading && email.contains("@"),
                    onClick = {
                        isLoading = true
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                runCatching { JSONObject(FiBridge.createTeamInvite(email, fullName, role)) }.getOrNull()
                            }
                            isLoading = false
                            if (res?.optBoolean("ok") == true) {
                                val payload = res.optString("qrPayload")
                                qrBitmap = ReceiptImagePrep.generateQRBitmap(payload, 512)
                                statusText = "${res.optString("fullName")} (${res.optString("role")}) — expires in 15 min"
                            } else {
                                statusText = res?.optString("error") ?: "Could not create invite"
                            }
                        }
                    },
                ) { Text(if (isLoading) "Creating…" else "Create QR") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun SelfLinkQRDialog(onDismiss: () -> Unit) {
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(Unit) {
        val res = withContext(Dispatchers.IO) {
            runCatching { JSONObject(FiBridge.createSelfDeviceLink()) }.getOrNull()
        }
        if (res?.optBoolean("ok") == true) {
            qrBitmap = ReceiptImagePrep.generateQRBitmap(res.optString("qrPayload"), 512)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Link Device") },
        text = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (qrBitmap != null) {
                    Image(bitmap = qrBitmap!!.asImageBitmap(), contentDescription = "Link QR", modifier = Modifier.size(210.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(8.dp))
                } else {
                    CircularProgressIndicator(color = FiColors.Ink)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
