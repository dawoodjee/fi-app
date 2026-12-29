package com.fi.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fi.app.core.FiAnalytics
import com.fi.app.core.FiCrashGuard
import com.fi.app.core.PhotoPriceMatch
import com.fi.app.core.ReportPeriod
import com.fi.app.model.ExpenseScope
import com.fi.app.model.FiAppInfo
import com.fi.app.model.FiDates
import com.fi.app.model.FiFormat
import com.fi.app.model.PostScanBehavior
import com.fi.app.model.ReceiptRecord
import com.fi.app.sync.FiApkUpdater
import com.fi.app.sync.FiStore
import com.fi.app.sync.QuickCaptureOutcome
import com.fi.app.ui.AccountScreen
import com.fi.app.ui.FiCard
import com.fi.app.ui.FiLogoBadge
import com.fi.app.ui.FiPalette
import com.fi.app.ui.FiTheme
import com.fi.app.ui.InsightsScreen
import com.fi.app.ui.MultiPageReviewDialog
import com.fi.app.ui.PostScanPreviewSheet
import com.fi.app.ui.ReceiptDetailPane
import com.fi.app.ui.ReviewQueueDialog
import com.fi.app.ui.SoftChip
import com.fi.app.ui.SpaceMonoRegularFamily
import com.fi.app.ui.StatusPill
import com.fi.app.ui.categoryIcon
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.launch

/**
 * Pure-Kotlin Android entry point (`Fi` v0.3) with adaptive iPad-parity UX:
 * - Tablets / foldables / landscape (>= 600dp): NavigationRail + Split Master-Detail layout
 * - Phones: Sleek bottom bar + floating `Scan` pill
 * - Zero-prompt ML Kit Document Scanner with quality-gated Preview/Batch loop
 */
class MainActivity : ComponentActivity() {
    private var sharedUrisState by mutableStateOf<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FiCrashGuard.install(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        )
        handleShareIntent(intent)
        val store = FiStore(applicationContext)
        setContent {
            FiTheme {
                FiRootApp(
                    store = store,
                    sharedUris = sharedUrisState,
                    onConsumeShared = { sharedUrisState = emptyList() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        runCatching {
            val uris = mutableListOf<Uri>()
            when (intent.action) {
                Intent.ACTION_SEND -> {
                    @Suppress("DEPRECATION")
                    val u = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                    if (u != null) uris.add(u)
                }
                Intent.ACTION_SEND_MULTIPLE -> {
                    @Suppress("DEPRECATION")
                    val list = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                    if (list != null) uris.addAll(list)
                }
            }
            if (uris.isNotEmpty()) sharedUrisState = uris
        }
    }
}

private enum class FiTab(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    RECEIPTS("Receipts", Icons.Outlined.Description),
    INSIGHTS("Insights", Icons.Outlined.PieChart),
    ACCOUNT("Account", Icons.Outlined.Person)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FiRootApp(
    store: FiStore,
    sharedUris: List<Uri> = emptyList(),
    onConsumeShared: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val isExpanded = config.screenWidthDp >= 600

    var currentTab by remember { mutableStateOf(FiTab.RECEIPTS) }
    var selectedReceiptId by remember { mutableStateOf<String?>(null) }
    var postScanOutcome by remember { mutableStateOf<QuickCaptureOutcome?>(null) }
    var duplicateOutcome by remember { mutableStateOf<QuickCaptureOutcome?>(null) }
    var multiPageDraft by remember { mutableStateOf<List<ByteArray>?>(null) }
    var lowQualityBanner by remember { mutableStateOf<String?>(null) }
    var photoPriceMatches by remember { mutableStateOf<List<PhotoPriceMatch>>(emptyList()) }
    var photoPriceRawBytes by remember { mutableStateOf<ByteArray?>(null) }
    var priceCheckMode by remember { mutableStateOf(false) }
    var refreshToast by remember { mutableStateOf<String?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf<Float?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }
    var showReviewQueue by remember { mutableStateOf(false) }
    var showFirstScanModelOffer by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch { store.autoRefreshIfNeeded() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(store.isSignedIn) {
        if (store.isSignedIn) {
            while (true) {
                kotlinx.coroutines.delay(60_000L)
                store.autoRefreshIfNeeded()
            }
        }
    }

    val scannerClient = remember {
        val opts = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(5)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(opts)
    }

    lateinit var launchScanner: (forPriceCheck: Boolean) -> Unit

    suspend fun ingestSinglePage(raw: ByteArray) {
        val final = store.ingestQuickCapture(raw) ?: return
        if (final.duplicateMatch != null) {
            duplicateOutcome = final
            return
        }
        selectedReceiptId = final.record.id
        if (store.postScanMode == PostScanBehavior.PREVIEW && final.isGoodQuality) {
            lowQualityBanner = final.qualityWarning
            postScanOutcome = final
        } else if (!final.isGoodQuality || final.qualityWarning != null) {
            lowQualityBanner = final.qualityWarning ?: "Saved — image looked unclear. Try steadier light for sharper totals."
            postScanOutcome = final
        } else {
            // Batch mode: immediately ready for next scan.
            launchScanner(false)
        }
    }

    fun handleBytesList(pages: List<ByteArray>, forPriceCheck: Boolean) {
        if (pages.isEmpty()) return
        if (forPriceCheck) {
            scope.launch {
                val first = pages.first()
                photoPriceRawBytes = first
                val outcome = store.analyzePhotoForPriceCheck(first)
                photoPriceMatches = outcome?.second.orEmpty()
            }
            return
        }
        if (pages.size > 1) {
            multiPageDraft = pages
            return
        }
        scope.launch {
            ingestSinglePage(pages.first())
        }
    }

    val scannerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            runCatching {
                val result = GmsDocumentScanningResult.fromActivityResultIntent(res.data)
                val bytesList = result?.pages?.mapNotNull {
                    runCatching { ReceiptImagePrep.readBytes(context, it.imageUri) }.getOrNull()
                }.orEmpty()
                if (bytesList.isNotEmpty()) handleBytesList(bytesList, priceCheckMode)
            }.onFailure { err ->
                refreshToast = "Could not read scan: ${err.message ?: "unexpected error"}"
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        runCatching {
            val bytesList = uris.mapNotNull {
                runCatching { ReceiptImagePrep.readBytes(context, it) }.getOrNull()
            }
            if (bytesList.isNotEmpty()) handleBytesList(bytesList, priceCheckMode)
        }.onFailure { err ->
            refreshToast = "Could not import photo: ${err.message ?: "unexpected error"}"
        }
    }

    launchScanner = { forPriceCheck ->
        priceCheckMode = forPriceCheck
        val act = context as? Activity
        if (act != null) {
            runCatching {
                scannerClient.getStartScanIntent(act)
                    .addOnSuccessListener { intentSender ->
                        runCatching {
                            scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                        }.onFailure {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    }
                    .addOnFailureListener {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
            }.onFailure {
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        } else {
            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    LaunchedEffect(Unit) {
        FiCrashGuard.consumeLastCrashNotice(context)?.let { notice ->
            refreshToast = notice
        }
    }

    val activeReceipt = store.receipts.firstOrNull { it.id == selectedReceiptId }

    val scaffoldContent: @Composable () -> Unit = {
        when (currentTab) {
            FiTab.RECEIPTS -> {
                if (isExpanded) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        ReceiptsListPane(
                            store = store,
                            selectedReceiptId = selectedReceiptId,
                            lowQualityBanner = lowQualityBanner,
                            onDismissBanner = { lowQualityBanner = null },
                            onSelect = { selectedReceiptId = it },
                            onImportTap = {
                                priceCheckMode = false
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onScanTap = { launchScanner(false) },
                            onReviewQueueTap = { showReviewQueue = true },
                            modifier = Modifier.weight(0.45f).fillMaxHeight()
                        )
                        VerticalDivider(color = FiPalette.hairline())
                        Box(modifier = Modifier.weight(0.55f).fillMaxHeight().background(FiPalette.canvas())) {
                            if (activeReceipt != null) {
                                ReceiptDetailPane(store = store, receipt = activeReceipt, onDeleted = { selectedReceiptId = null })
                            } else {
                                Column(
                                    modifier = Modifier.align(Alignment.Center),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    FiLogoBadge(size = 44.dp)
                                    Spacer(Modifier.height(10.dp))
                                    Text("Select a receipt to inspect", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                } else {
                    ReceiptsListPane(
                        store = store,
                        selectedReceiptId = selectedReceiptId,
                        lowQualityBanner = lowQualityBanner,
                        onDismissBanner = { lowQualityBanner = null },
                        onSelect = { selectedReceiptId = it },
                        onImportTap = {
                            priceCheckMode = false
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onScanTap = { launchScanner(false) },
                        onReviewQueueTap = { showReviewQueue = true },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            FiTab.INSIGHTS -> InsightsScreen(
                store = store,
                photoPriceMatches = photoPriceMatches,
                onComparePhotoTap = { launchScanner(true) },
                onSavePhotoAsReceipt = photoPriceRawBytes?.let { raw ->
                    {
                        scope.launch {
                            store.ingestQuickCapture(raw)
                            photoPriceMatches = emptyList()
                            photoPriceRawBytes = null
                            currentTab = FiTab.RECEIPTS
                        }
                    }
                },
                onClearPhotoMatches = { photoPriceMatches = emptyList(); photoPriceRawBytes = null }
            )
            FiTab.ACCOUNT -> AccountScreen(store = store)
        }
    }

    Scaffold(
        containerColor = FiPalette.canvas(),
        topBar = {
            val isBusyRefreshing = store.isPulling || store.isSyncingBatch
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = FiPalette.canvas()),
                navigationIcon = {
                    if (!isExpanded) FiLogoBadge(size = 28.dp, modifier = Modifier.padding(start = 16.dp, end = 8.dp))
                },
                title = {
                    Text(currentTab.title, fontWeight = FontWeight.SemiBold)
                },
                actions = {
                    store.availableUpdateVersion?.let { ver ->
                        Surface(
                            shape = CircleShape,
                            color = FiPalette.green.copy(alpha = 0.14f),
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .clickable { showUpdateDialog = true }
                        ) {
                            Text(
                                "↑ $ver",
                                color = FiPalette.green,
                                fontFamily = SpaceMonoRegularFamily,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (store.isSignedIn) {
                        val spinTransition = rememberInfiniteTransition(label = "sync_spin")
                        val spinAngle by spinTransition.animateFloat(
                            initialValue = 0f,
                            targetValue = 360f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 900, easing = LinearEasing),
                                repeatMode = RepeatMode.Restart
                            ),
                            label = "sync_angle"
                        )
                        IconButton(
                            enabled = !isBusyRefreshing,
                            onClick = {
                                scope.launch {
                                    refreshToast = store.refreshAll()
                                    kotlinx.coroutines.delay(2500)
                                    refreshToast = null
                                }
                            }
                        ) {
                            when {
                                isBusyRefreshing -> Icon(
                                    Icons.Outlined.Refresh,
                                    contentDescription = "Syncing",
                                    modifier = Modifier.graphicsLayer { rotationZ = spinAngle }
                                )
                                store.isFullySynced -> Icon(
                                    Icons.Outlined.CloudDone,
                                    contentDescription = "All synced",
                                    tint = FiPalette.green
                                )
                                store.lastSyncError != null -> Icon(
                                    Icons.Outlined.CloudOff,
                                    contentDescription = "Sync issue",
                                    tint = FiPalette.red
                                )
                                else -> Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                            }
                        }
                    }
                    if (currentTab == FiTab.RECEIPTS) {
                        IconButton(onClick = {
                            priceCheckMode = false
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Import")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (!isExpanded && currentTab == FiTab.RECEIPTS) {
                ExtendedFloatingActionButton(
                    onClick = { launchScanner(false) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = CircleShape,
                    icon = { Icon(Icons.Outlined.CameraAlt, contentDescription = null) },
                    text = { Text("Scan", fontWeight = FontWeight.SemiBold) }
                )
            }
        },
        bottomBar = {
            if (!isExpanded) {
                NavigationBar(containerColor = FiPalette.card(), tonalElevation = 0.dp) {
                    FiTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentTab == tab,
                            onClick = { currentTab = tab },
                            icon = { Icon(tab.icon, contentDescription = tab.title) },
                            label = { Text(tab.title) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            val bannerMsg = refreshToast ?: store.lastSyncError
            if (bannerMsg != null) {
                val isErr = store.lastSyncError != null && refreshToast == null
                Surface(
                    color = (if (isErr) FiPalette.red else FiPalette.green).copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Text(
                        bannerMsg,
                        color = if (isErr) FiPalette.red else FiPalette.green,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        if (isExpanded) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(containerColor = FiPalette.card()) {
                    Spacer(Modifier.height(8.dp))
                    FiLogoBadge(size = 34.dp)
                    Spacer(Modifier.height(16.dp))
                    FiTab.entries.forEach { tab ->
                        NavigationRailItem(
                            selected = currentTab == tab,
                            onClick = { currentTab = tab },
                            icon = { Icon(tab.icon, contentDescription = tab.title) },
                            label = { Text(tab.title) }
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Surface(
                        onClick = { launchScanner(false) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Outlined.CameraAlt, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                            Text("Scan", color = MaterialTheme.colorScheme.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                VerticalDivider(color = FiPalette.hairline())
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) { scaffoldContent() }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) { scaffoldContent() }
        }
            }
        }
    }

    LaunchedEffect(sharedUris) {
        if (sharedUris.isNotEmpty()) {
            onConsumeShared()
            for (uri in sharedUris) {
                runCatching {
                    val mime = context.contentResolver.getType(uri).orEmpty()
                    val bytes = if (mime.contains("pdf", true) || uri.toString().lowercase().endsWith(".pdf")) {
                        ReceiptImagePrep.renderPdfToJpegBytes(context, uri)
                    } else {
                        ReceiptImagePrep.readBytes(context, uri)
                    }
                    if (bytes != null) {
                        ingestSinglePage(bytes)
                    } else {
                        refreshToast = "Could not read shared file."
                    }
                }.onFailure { err ->
                    refreshToast = "Share import failed: ${err.message ?: "invalid file"}"
                }
            }
            currentTab = FiTab.RECEIPTS
        }
    }

    if (showUpdateDialog) {
        val ver = store.availableUpdateVersion ?: ""
        AlertDialog(
            onDismissRequest = { if (updateProgress == null) { showUpdateDialog = false; updateError = null } },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FiLogoBadge(size = 28.dp)
                    Column {
                        Text("Update Available", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${FiAppInfo.VERSION}  →  $ver", fontFamily = SpaceMonoRegularFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        store.availableUpdateNotes ?: "A newer version of Fi is ready.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    updateProgress?.let { p ->
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { p },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("${(p * 100).toInt()}%", fontFamily = SpaceMonoRegularFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    updateError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = FiPalette.red)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = updateProgress == null,
                    onClick = {
                        updateError = null
                        updateProgress = 0.01f
                        scope.launch {
                            try {
                                FiApkUpdater.downloadAndInstall(context, store.availableUpdateApkUrl) { p ->
                                    updateProgress = p
                                }
                                updateProgress = null
                                showUpdateDialog = false
                            } catch (e: Exception) {
                                updateProgress = null
                                updateError = "Direct install failed — opening release page."
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(store.availableUpdateUrl)))
                            }
                        }
                    }
                ) { Text(if (updateProgress != null) "Downloading…" else "Update") }
            },
            dismissButton = {
                TextButton(enabled = updateProgress == null, onClick = { showUpdateDialog = false; updateError = null }) { Text("Later") }
            }
        )
    }

    if (showReviewQueue) {
        ReviewQueueDialog(
            store = store,
            initialQueue = remember { store.needsReviewReceipts },
            onDismiss = { showReviewQueue = false }
        )
    }

    // Multi-page reorder/stitch dialog
    multiPageDraft?.let { draft ->
        MultiPageReviewDialog(
            initialPages = draft,
            onAddPage = {
                multiPageDraft = null
                launchScanner(false)
            },
            onStitch = { ordered ->
                multiPageDraft = null
                scope.launch {
                    val stitched = ReceiptImagePrep.stitchPagesVertically(ordered)
                    if (stitched != null) ingestSinglePage(stitched)
                }
            },
            onSaveSeparately = { ordered ->
                multiPageDraft = null
                scope.launch {
                    for (page in ordered) ingestSinglePage(page)
                }
            },
            onDismiss = { multiPageDraft = null }
        )
    }

    // Duplicate warning dialog
    duplicateOutcome?.let { dupRes ->
        val dup = dupRes.duplicateMatch
        AlertDialog(
            onDismissRequest = {
                store.discardPendingCapture(dupRes)
                duplicateOutcome = null
            },
            title = { Text("Possible Duplicate", fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    if (dup != null) {
                        "${dup.reason}: matches ${dup.merchant}${dup.total?.let { " (${FiFormat.money(it, dupRes.record.currency)})" }.orEmpty()}."
                    } else {
                        "This photo looks like an existing receipt."
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    store.commitPendingCapture(dupRes)
                    selectedReceiptId = dupRes.record.id
                    duplicateOutcome = null
                }) {
                    Text("Keep Anyway")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    store.discardPendingCapture(dupRes)
                    duplicateOutcome = null
                }) {
                    Text("Discard")
                }
            }
        )
    }

    // Post-scan preview modal
    postScanOutcome?.let { outcome ->
        PostScanPreviewSheet(
            store = store,
            outcome = outcome,
            onScanNext = {
                postScanOutcome = null
                launchScanner(false)
            },
            onDismiss = {
                postScanOutcome = null
                if (store.receipts.isNotEmpty() && !store.hasOfferedLocalModelDownload && !com.fi.app.core.FiLocalModelManager.hasAnyInstalledModel(context)) {
                    store.markLocalModelOfferHandled()
                    showFirstScanModelOffer = true
                }
            }
        )
    }

    if (showFirstScanModelOffer) {
        AlertDialog(
            onDismissRequest = { showFirstScanModelOffer = false },
            title = { Text("Download offline AI model?", fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "Improve receipt reading offline with a tiny on-device model. Downloads pause and resume automatically on slow networks.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(onClick = {
                    showFirstScanModelOffer = false
                    val spec = com.fi.app.core.OnDeviceModelSpec.catalog.first()
                    store.updateLocalAIConfig(store.localAIConfig.copy(enabled = true, selectedLocalModelId = spec.id))
                    scope.launch {
                        runCatching { com.fi.app.core.FiLocalModelManager.download(context, spec) {} }
                    }
                }) { Text("Download SmolLM2 (270 MB)") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { showFirstScanModelOffer = false }) { Text("Not now") }
                    TextButton(onClick = {
                        showFirstScanModelOffer = false
                        store.updateLocalAIConfig(store.localAIConfig.copy(enabled = true))
                        currentTab = FiTab.ACCOUNT
                    }) { Text("Settings") }
                }
            }
        )
    }

    // Compact phone detail sheet
    if (!isExpanded && activeReceipt != null && currentTab == FiTab.RECEIPTS && postScanOutcome == null) {
        ModalBottomSheet(
            onDismissRequest = { selectedReceiptId = null },
            containerColor = FiPalette.canvas()
        ) {
            Box(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
                ReceiptDetailPane(store = store, receipt = activeReceipt, onDeleted = { selectedReceiptId = null })
            }
        }
    }
}

@Composable
private fun ReceiptsListPane(
    store: FiStore,
    selectedReceiptId: String?,
    lowQualityBanner: String?,
    onDismissBanner: () -> Unit,
    onSelect: (String) -> Unit,
    onImportTap: () -> Unit,
    onScanTap: () -> Unit,
    onReviewQueueTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    var scopeFilter by remember { mutableStateOf<ExpenseScope?>(null) }
    var search by remember { mutableStateOf("") }

    val monthReport = remember(store.receipts, store.defaultCurrency) {
        FiAnalytics.buildReport(store.receipts, ReportPeriod.THIS_MONTH, null, null, store.defaultCurrency)
    }
    val activeMonth = monthReport.activeCurrencySummary

    val filtered = remember(store.receipts, scopeFilter, search) {
        val needle = search.trim().lowercase()
        store.receipts.filter { r ->
            if (scopeFilter != null && r.scope != scopeFilter) return@filter false
            if (needle.isEmpty()) true
            else r.displayTitle.lowercase().contains(needle) || r.category.lowercase().contains(needle) || r.notes.lowercase().contains(needle)
        }
    }

    LazyColumn(
        modifier = modifier.padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Financial summary strip (no storage bytes)
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile("This month", FiFormat.money(activeMonth.totalSpend, monthReport.activeCurrency), Modifier.weight(1f))
                MetricTile("Business", FiFormat.money(activeMonth.businessSpend, monthReport.activeCurrency), Modifier.weight(1f))
                MetricTile("Personal", FiFormat.money(activeMonth.personalSpend, monthReport.activeCurrency), Modifier.weight(1f))
            }
        }

        // Scope filter chips + 1-tap Review N pill
        item {
            val reviewCount = store.needsReviewReceipts.size
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftChip("All", scopeFilter == null, { scopeFilter = null })
                SoftChip("Business", scopeFilter == ExpenseScope.BUSINESS, { scopeFilter = ExpenseScope.BUSINESS }, icon = Icons.Outlined.Business)
                SoftChip("Personal", scopeFilter == ExpenseScope.PERSONAL, { scopeFilter = ExpenseScope.PERSONAL }, icon = Icons.Outlined.Person)
                if (reviewCount > 0) {
                    SoftChip("Review $reviewCount", false, onReviewQueueTap, icon = Icons.Outlined.WarningAmber)
                }
            }
        }

        // Search
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Search merchant or category") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Processing / Quality / Pending upload banners
        if (store.isProcessingCapture || lowQualityBanner != null || (store.isSignedIn && store.pendingSyncCount > 0)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (store.isProcessingCapture) {
                        Surface(shape = RoundedCornerShape(12.dp), color = FiPalette.card(), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("Reading receipt…", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    lowQualityBanner?.let { msg ->
                        Surface(shape = RoundedCornerShape(12.dp), color = FiPalette.orange.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth().clickable { onDismissBanner() }) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.WarningAmber, null, tint = FiPalette.orange, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    if (store.isSignedIn && store.pendingSyncCount > 0) {
                        Surface(shape = RoundedCornerShape(12.dp), color = FiPalette.orange.copy(alpha = 0.10f), modifier = Modifier.fillMaxWidth().clickable { store.enqueueBackgroundSync() }) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.CloudUpload, null, tint = FiPalette.orange, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("${store.pendingSyncCount} waiting to upload", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                Text(if (store.isSyncingBatch) "Uploading…" else "Retry", style = MaterialTheme.typography.labelMedium, color = FiPalette.orange, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                FiCard(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), padding = 28.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.CameraAlt, null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        Text("No receipts yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text("Tap Scan to start.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = onScanTap) { Text("Scan") }
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { receipt ->
                val isSelected = receipt.id == selectedReceiptId
                FiCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(receipt.id) },
                    padding = 14.dp
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) MaterialTheme.colorScheme.primary else FiPalette.subtleFill()),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                categoryIcon(receipt.category),
                                null,
                                tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(receipt.displayTitle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${FiDates.shortDisplay(receipt.transactionDate)} · ${receipt.category}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                StatusPill(receipt.status)
                                if (receipt.isHandwritten) {
                                    Icon(Icons.Outlined.Draw, null, tint = FiPalette.indigo, modifier = Modifier.size(12.dp))
                                }
                                if (receipt.needsReview) {
                                    Text("Check", style = MaterialTheme.typography.labelSmall, color = FiPalette.orange, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                receipt.total?.let { FiFormat.money(it, receipt.currency) } ?: "—",
                                fontFamily = SpaceMonoRegularFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Normal
                            )
                            receipt.taxAmount?.takeIf { it > 0 }?.let {
                                Text("VAT ${FiFormat.money(it, receipt.currency)}", fontFamily = SpaceMonoRegularFamily, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(84.dp)) }
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    FiCard(modifier = modifier, padding = 12.dp) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(value, fontFamily = SpaceMonoRegularFamily, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
