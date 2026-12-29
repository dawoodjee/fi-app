package com.fi.app.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fi.app.ReceiptImagePrep
import com.fi.app.core.FiLocalAI
import com.fi.app.core.FiLocalModelManager
import com.fi.app.core.LocalAIConfig
import com.fi.app.core.OnDeviceModelSpec
import com.fi.app.model.CompressionPreset
import com.fi.app.model.ExpenseScope
import com.fi.app.model.FiAppInfo
import com.fi.app.model.PostScanBehavior
import com.fi.app.model.TeamInviteLink
import com.fi.app.model.WorkspaceStage
import com.fi.app.ui.SpaceMonoRegularFamily
import com.fi.app.sync.FiStore
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch

@Composable
fun AccountScreen(store: FiStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var siteInput by remember { mutableStateOf(store.activeSession?.siteURL ?: "https://fi.bantoo.app") }
    var useSelfHosted by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var authStatus by remember { mutableStateOf<String?>(null) }
    var isWorking by remember { mutableStateOf(false) }

    var showAddAccount by remember { mutableStateOf(false) }
    var showInviteDialog by remember { mutableStateOf(false) }
    var selfLink by remember { mutableStateOf<TeamInviteLink?>(null) }
    var newCategory by remember { mutableStateOf("") }
    var showUnlockConfirm by remember { mutableStateOf(false) }

    // Admin config state
    var companyName by remember { mutableStateOf(store.activeCompanyName) }
    var defaultCurrency by remember { mutableStateOf(store.defaultCurrency) }
    var teamVisibility by remember { mutableStateOf(store.activeSession?.teamVisibility ?: "own_only") }
    var aiMode by remember { mutableStateOf(store.activeSession?.aiMode ?: "shared_mcp") }
    var aiProvider by remember { mutableStateOf(store.activeSession?.aiProvider ?: "gemini") }
    var aiModel by remember { mutableStateOf(store.activeSession?.aiModel ?: "gemini-2.5-flash") }
    var aiApiKey by remember { mutableStateOf("") }
    var erpnextUrl by remember { mutableStateOf(store.activeSession?.erpnextUrl ?: "") }
    var erpnextCompany by remember { mutableStateOf(store.activeSession?.erpnextCompany ?: "") }
    var erpnextApiKey by remember { mutableStateOf("") }
    var erpnextApiSecret by remember { mutableStateOf("") }
    var isTestingErp by remember { mutableStateOf(false) }
    var configMessage by remember { mutableStateOf<String?>(null) }
    var isTestingLocalAI by remember { mutableStateOf(false) }
    var localAIMessage by remember { mutableStateOf<String?>(null) }
    var showWhatsNew by remember { mutableStateOf(false) }
    var showMergeVendors by remember { mutableStateOf(false) }
    var downloadingModelId by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableStateOf(0f) }
    var downloadStatus by remember { mutableStateOf<String?>(null) }
    var downloadJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var modelTick by remember { mutableStateOf(0) }

    LaunchedEffect(store.activeAccountID, store.activeSession?.companyName, store.activeSession?.workspaceStage) {
        store.activeSession?.let { s ->
            siteInput = s.siteURL
            useSelfHosted = !s.siteURL.equals("https://fi.bantoo.app", ignoreCase = true)
            companyName = s.displayCompanyName
            defaultCurrency = s.defaultCurrency
            teamVisibility = s.teamVisibility
            aiMode = s.aiMode
            aiProvider = s.aiProvider
            aiModel = s.aiModel
            erpnextUrl = s.erpnextUrl
            erpnextCompany = s.erpnextCompany
        }
    }

    fun launchQRScanner() {
        try {
            GmsBarcodeScanning.getClient(context).startScan()
                .addOnSuccessListener { barcode ->
                    val raw = barcode.rawValue.orEmpty()
                    if (raw.isNotBlank()) {
                        scope.launch {
                            isWorking = true
                            try {
                                store.signInWithQR(raw, siteInput)
                                authStatus = "Connected to ${store.activeCompanyName}."
                            } catch (e: Exception) {
                                authStatus = e.message ?: "Could not pair account."
                            } finally {
                                isWorking = false
                            }
                        }
                    }
                }
        } catch (_: Exception) {
            authStatus = "QR scanner unavailable on this device."
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Accounts & Multi-site Switcher
        FiCard(modifier = Modifier.fillMaxWidth()) {
            if (store.savedSessions.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FiLogoBadge(size = 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Connect your team", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("Scan an invite QR code or sign in with email.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Button(onClick = ::launchQRScanner, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.QrCodeScanner, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Scan QR to Sign In")
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(password, { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Use self-hosted server", style = MaterialTheme.typography.labelMedium)
                        if (!useSelfHosted) {
                            Text("Default: fi.bantoo.app", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(checked = useSelfHosted, onCheckedChange = {
                        useSelfHosted = it
                        if (!it) siteInput = "https://fi.bantoo.app"
                    })
                }
                if (useSelfHosted) {
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(siteInput, { siteInput = it }, label = { Text("Self-hosted address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        scope.launch {
                            isWorking = true; authStatus = null
                            try {
                                store.signIn(siteInput, email, password)
                                password = ""
                                authStatus = "Signed in to ${store.activeCompanyName}."
                            } catch (e: Exception) {
                                authStatus = e.message ?: "Sign in failed."
                            } finally {
                                isWorking = false
                            }
                        }
                    },
                    enabled = !isWorking && email.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (isWorking) "Signing in…" else "Sign In") }
            } else {
                store.savedSessions.forEach { acc ->
                    val isActive = acc.accountID == store.activeAccountID
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { store.switchAccount(acc.accountID) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FiLogoBadge(size = 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(acc.displayCompanyName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = (if (acc.workspaceStage == WorkspaceStage.LIVE) FiPalette.green else FiPalette.orange).copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        acc.workspaceStage.displayName,
                                        color = if (acc.workspaceStage == WorkspaceStage.LIVE) FiPalette.green else FiPalette.orange,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text("${acc.fullName} · ${acc.roleLabel}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (isActive) Icon(Icons.Outlined.CheckCircle, null, tint = FiPalette.green, modifier = Modifier.size(20.dp))
                    }
                    HorizontalDivider(color = FiPalette.hairline())
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (store.isSystemManager) {
                        OutlinedButton(onClick = { showInviteDialog = true }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.PersonAdd, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Invite (QR)")
                        }
                    } else {
                        OutlinedButton(onClick = {
                            scope.launch {
                                try { selfLink = store.createSelfDeviceLink() }
                                catch (e: Exception) { authStatus = e.message }
                            }
                        }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.QrCode2, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Link Device")
                        }
                    }
                    val isBusy = store.isPulling || store.isSyncingBatch
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = {
                            scope.launch {
                                authStatus = store.refreshAll()
                            }
                        }
                    ) {
                        if (isBusy) {
                            androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { showAddAccount = !showAddAccount }) { Text("Add another account") }
                    TextButton(onClick = { store.signOut(); authStatus = null }) { Text("Sign Out", color = FiPalette.red) }
                }
                if (showAddAccount) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = ::launchQRScanner, modifier = Modifier.fillMaxWidth()) { Text("Scan QR Code") }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(password, { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Use self-hosted server", style = MaterialTheme.typography.labelMedium)
                            if (!useSelfHosted) Text("Default: fi.bantoo.app", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = useSelfHosted, onCheckedChange = {
                            useSelfHosted = it
                            if (!it) siteInput = "https://fi.bantoo.app"
                        })
                    }
                    if (useSelfHosted) {
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(siteInput, { siteInput = it }, label = { Text("Self-hosted address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            scope.launch {
                                isWorking = true
                                try {
                                    store.signIn(siteInput, email, password)
                                    password = ""; showAddAccount = false
                                } catch (e: Exception) { authStatus = e.message }
                                finally { isWorking = false }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Sign In") }
                }
            }
            authStatus?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Scanning defaults
        FiCard(modifier = Modifier.fillMaxWidth()) {
            Text("SCANNING", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Default scope", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                SoftChip("Business", store.lastUsedScope == ExpenseScope.BUSINESS, { store.updateLastUsedScope(ExpenseScope.BUSINESS) })
                Spacer(Modifier.width(6.dp))
                SoftChip("Personal", store.lastUsedScope == ExpenseScope.PERSONAL, { store.updateLastUsedScope(ExpenseScope.PERSONAL) })
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("After scanning", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                SoftChip("Preview", store.postScanMode == PostScanBehavior.PREVIEW, { store.updatePostScanMode(PostScanBehavior.PREVIEW) })
                Spacer(Modifier.width(6.dp))
                SoftChip("Batch", store.postScanMode == PostScanBehavior.CONTINUOUS, { store.updatePostScanMode(PostScanBehavior.CONTINUOUS) })
            }
        }

        // Local AI (Offline)
        FiCard(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text("LOCAL AI (OFFLINE)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(6.dp))
                    FiInfoTip("Runs over OCR text via Ollama or llama.cpp. Zero cloud.")
                }
                Switch(
                    checked = store.localAIConfig.enabled,
                    onCheckedChange = { store.updateLocalAIConfig(store.localAIConfig.copy(enabled = it)) }
                )
            }
            if (store.localAIConfig.enabled) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ON-DEVICE MODELS (GGUF)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(6.dp))
                    FiInfoTip("Cached locally. Downloads resume if interrupted.")
                }
                Spacer(Modifier.height(6.dp))
                OnDeviceModelSpec.catalog.forEach { spec ->
                    val installed = remember(spec.id, modelTick) { FiLocalModelManager.isInstalled(context, spec) }
                    val savedBytes = remember(spec.id, modelTick) { FiLocalModelManager.partialBytes(context, spec) }
                    val isDownloading = downloadingModelId == spec.id
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("${spec.name} · ${spec.sizeMB} MB", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            if (isDownloading) {
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { downloadProgress },
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                                )
                                Text(
                                    downloadStatus ?: "${(downloadProgress * 100).toInt()}% downloaded",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else if (!installed && savedBytes > 0L) {
                                Text(
                                    "Paused · ${savedBytes / (1024L * 1024L)} / ${spec.sizeMB} MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FiPalette.orange
                                )
                            } else {
                                Text(spec.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        if (installed) {
                            TextButton(onClick = {
                                FiLocalModelManager.delete(context, spec)
                                modelTick++
                            }) { Text("Delete", color = FiPalette.red) }
                        } else if (isDownloading) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedButton(onClick = {
                                    downloadJob?.cancel()
                                    downloadJob = null
                                    downloadingModelId = null
                                    downloadStatus = null
                                    modelTick++
                                }) { Text("Pause") }
                                TextButton(onClick = {
                                    downloadJob?.cancel()
                                    downloadJob = null
                                    FiLocalModelManager.cancelAndClear(context, spec)
                                    downloadingModelId = null
                                    downloadStatus = null
                                    modelTick++
                                }) { Text("Cancel", color = FiPalette.red) }
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedButton(
                                    enabled = downloadingModelId == null,
                                    onClick = {
                                        downloadingModelId = spec.id
                                        val startFrac = (savedBytes.toFloat() / (spec.sizeMB.toLong() * 1024L * 1024L).coerceAtLeast(1L).toFloat()).coerceIn(0f, 0.99f)
                                        downloadProgress = startFrac
                                        downloadStatus = if (savedBytes > 0L) "Resuming…" else "Starting…"
                                        downloadJob = scope.launch {
                                            try {
                                                FiLocalModelManager.download(context, spec) { p ->
                                                    downloadProgress = p.fraction
                                                    val recMB = p.bytesReceived / (1024L * 1024L)
                                                    val totMB = (p.totalBytes / (1024L * 1024L)).coerceAtLeast(1L)
                                                    downloadStatus = p.statusMessage ?: "$recMB / $totMB MB (${(p.fraction * 100).toInt()}%)"
                                                }
                                                store.updateLocalAIConfig(store.localAIConfig.copy(selectedLocalModelId = spec.id))
                                                localAIMessage = "Downloaded ${spec.name}"
                                            } catch (_: kotlinx.coroutines.CancellationException) {
                                                localAIMessage = "Paused ${spec.name}"
                                            } catch (e: Exception) {
                                                localAIMessage = "Paused — ${e.message ?: "network error"}"
                                            } finally {
                                                downloadingModelId = null
                                                downloadJob = null
                                                downloadStatus = null
                                                modelTick++
                                            }
                                        }
                                    }
                                ) { Text(if (savedBytes > 0L) "Resume" else "Get") }
                                if (savedBytes > 0L) {
                                    TextButton(onClick = {
                                        FiLocalModelManager.cancelAndClear(context, spec)
                                        modelTick++
                                    }) { Text("Clear", color = FiPalette.red) }
                                }
                            }
                        }
                    }
                }

                // Technical-only custom server / IP endpoint toggle below on-device models
                if (store.isSystemManager && store.showTechnicalDetails) {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = FiPalette.hairline())
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Text("Custom server / IP endpoint", style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.width(6.dp))
                            FiInfoTip("Connect to Ollama or llama.cpp on a LAN IP.")
                        }
                        Switch(
                            checked = store.localAIConfig.useCustomEndpoint,
                            onCheckedChange = { store.updateLocalAIConfig(store.localAIConfig.copy(useCustomEndpoint = it)) }
                        )
                    }
                    if (store.localAIConfig.useCustomEndpoint) {
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LocalAIConfig.presetModels.forEach { model ->
                                SoftChip(model, store.localAIConfig.model == model, {
                                    store.updateLocalAIConfig(store.localAIConfig.copy(model = model))
                                })
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = store.localAIConfig.endpointUrl,
                            onValueChange = { store.updateLocalAIConfig(store.localAIConfig.copy(endpointUrl = it)) },
                            label = { Text("Endpoint URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                enabled = !isTestingLocalAI,
                                onClick = {
                                    scope.launch {
                                        isTestingLocalAI = true
                                        localAIMessage = null
                                        try {
                                            localAIMessage = FiLocalAI.testConnection(store.localAIConfig)
                                        } catch (e: Exception) {
                                            localAIMessage = "Unreachable: ${e.message}"
                                        } finally {
                                            isTestingLocalAI = false
                                        }
                                    }
                                }
                            ) { Text(if (isTestingLocalAI) "Testing…" else "Test Local AI") }
                            localAIMessage?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = if (it.startsWith("Connected")) FiPalette.green else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // Categories & Vendor Merge
        FiCard(modifier = Modifier.fillMaxWidth()) {
            Text("CATEGORIES", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            store.activeCategories.forEach { cat ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(categoryIcon(cat), null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(10.dp))
                    Text(cat, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    if (!cat.equals("uncategorized", true)) {
                        IconButton(onClick = { store.removeCategory(cat) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Remove", modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(newCategory, { newCategory = it }, label = { Text("Add category") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = {
                    if (newCategory.isNotBlank()) { store.addCustomCategory(newCategory); newCategory = "" }
                }) {
                    Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                }
            }
            if (store.knownMerchants.size >= 2) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = FiPalette.hairline())
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { showMergeVendors = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Merge Duplicate Vendors")
                }
            }
        }

        // System Manager-only Admin & Pilot/Go Live
        if (store.isSystemManager) {
            FiCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("TEAM & AI", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(6.dp))
                    FiInfoTip("Pilot lets you change Company freely. Go Live locks it.")
                    Spacer(Modifier.weight(1f))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = (if (store.workspaceStage == WorkspaceStage.LIVE) FiPalette.green else FiPalette.orange).copy(alpha = 0.14f)
                    ) {
                        Text(
                            store.workspaceStage.displayName,
                            color = if (store.workspaceStage == WorkspaceStage.LIVE) FiPalette.green else FiPalette.orange,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))

                if (store.workspaceStage == WorkspaceStage.PILOT) {
                    val suggestions = store.activeSession?.suggestedCompanies.orEmpty()
                    if (suggestions.isNotEmpty()) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            suggestions.forEach { s -> SoftChip(s, companyName == s, { companyName = s }) }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    OutlinedTextField(companyName, { companyName = it }, label = { Text("Company name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                try {
                                    store.saveSiteConfig(companyName, WorkspaceStage.LIVE, defaultCurrency, teamVisibility, aiMode, aiProvider, aiModel, aiApiKey.ifBlank { null })
                                    aiApiKey = ""; configMessage = "Now Live!"
                                } catch (e: Exception) { configMessage = e.message }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.VerifiedUser, null, tint = FiPalette.green, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Go Live (Lock Company)", color = FiPalette.green)
                    }
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Company", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Text(store.activeCompanyName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { showUnlockConfirm = true }) {
                        Text("Switch back to Pilot…", color = FiPalette.orange, fontSize = 12.sp)
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(defaultCurrency, { defaultCurrency = it.uppercase() }, label = { Text("Default currency") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SoftChip("Own receipts", teamVisibility == "own_only", { teamVisibility = "own_only" }, modifier = Modifier.weight(1f))
                    SoftChip("Everyone sees all", teamVisibility == "everyone", { teamVisibility = "everyone" }, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SoftChip("Shared MCP", aiMode == "shared_mcp", { aiMode = "shared_mcp" }, modifier = Modifier.weight(1f))
                    SoftChip("Server AI API", aiMode == "server_api", { aiMode = "server_api" }, modifier = Modifier.weight(1f))
                }
                if (aiMode == "server_api") {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("gemini", "openai", "anthropic").forEach { p ->
                            SoftChip(p.replaceFirstChar { it.uppercaseChar() }, aiProvider == p, { aiProvider = p })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(aiModel, { aiModel = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(aiApiKey, { aiApiKey = it }, label = { Text("API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = FiPalette.hairline())
                Spacer(Modifier.height(10.dp))
                Text("ERPNEXT SITE OF CHOICE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(erpnextUrl, { erpnextUrl = it }, label = { Text("ERPNext URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(erpnextCompany, { erpnextCompany = it }, label = { Text("ERPNext Company") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(erpnextApiKey, { erpnextApiKey = it }, label = { Text("ERPNext API Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    erpnextApiSecret,
                    { erpnextApiSecret = it },
                    label = { Text(if (store.activeSession?.hasERPNextCredentials == true) "API Secret (saved — enter to replace)" else "API Secret") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (store.activeSession?.hasERPNextCredentials == true) {
                    TextButton(
                        enabled = !isTestingErp,
                        onClick = {
                            scope.launch {
                                isTestingErp = true
                                try {
                                    val res = store.testERPNextConnection()
                                    configMessage = "Connected to ${res.first} as ${res.second}"
                                } catch (e: Exception) { configMessage = e.message }
                                finally { isTestingErp = false }
                            }
                        }
                    ) { Text(if (isTestingErp) "Testing…" else "Test ERPNext Connection", fontSize = 12.sp) }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        scope.launch {
                            try {
                                store.saveSiteConfig(
                                    companyName, store.workspaceStage, defaultCurrency, teamVisibility,
                                    aiMode, aiProvider, aiModel, aiApiKey.ifBlank { null },
                                    erpnextUrl, erpnextCompany, erpnextApiKey.ifBlank { null }, erpnextApiSecret.ifBlank { null }
                                )
                                aiApiKey = ""; erpnextApiKey = ""; erpnextApiSecret = ""; configMessage = "Saved."
                            } catch (e: Exception) { configMessage = e.message }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save Team Settings") }
                configMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)) }
            }

            FiCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Show technical details", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = store.showTechnicalDetails, onCheckedChange = { store.updateShowTechnical(it) })
                }
                if (store.showTechnicalDetails) {
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = FiPalette.hairline())
                    Spacer(Modifier.height(8.dp))
                    Text("Server: ${store.activeSession?.siteURL.orEmpty()}", fontFamily = SpaceMonoRegularFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    CompressionPreset.entries.forEach { preset ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { store.updateCompressionPreset(preset) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(preset.title, style = MaterialTheme.typography.bodyMedium)
                                Text(preset.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (store.compressionPreset == preset) Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // About & Credits
        FiCard(modifier = Modifier.fillMaxWidth()) {
            Text("ABOUT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                FiLogoBadge(size = 34.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Fi", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .padding(vertical = 2.dp)
                            .clickable { showWhatsNew = true }
                    ) {
                        Text(
                            "Version ${FiAppInfo.VERSION}  ·  What's new",
                            fontFamily = SpaceMonoRegularFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text("Free & open source · Bring your own AI", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = FiPalette.hairline())
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FiAppInfo.AUTHOR_URL)))
                    }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Language, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Text("Made by ${FiAppInfo.AUTHOR_NAME}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(FiAppInfo.AUTHOR_DOMAIN, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = FiPalette.hairline())
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FiAppInfo.GITHUB_URL)))
                    }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Code, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Text("GitHub", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("dawoodjee/fi-app", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(72.dp))
    }

    if (showUnlockConfirm) {
        AlertDialog(
            onDismissRequest = { showUnlockConfirm = false },
            title = { Text("Switch to Pilot mode?") },
            text = { Text("This unlocks the Company name so you can change it.") },
            confirmButton = {
                TextButton(onClick = {
                    showUnlockConfirm = false
                    scope.launch {
                        try {
                            store.saveSiteConfig(companyName, WorkspaceStage.PILOT, defaultCurrency, teamVisibility, aiMode, aiProvider, aiModel, null)
                            configMessage = "Switched to Pilot."
                        } catch (e: Exception) { configMessage = e.message }
                    }
                }) { Text("Switch to Pilot") }
            },
            dismissButton = { TextButton(onClick = { showUnlockConfirm = false }) { Text("Cancel") } }
        )
    }

    if (showInviteDialog) {
        TeamInviteDialog(store = store, onDismiss = { showInviteDialog = false })
    }

    selfLink?.let { link ->
        QRDisplayDialog(title = "Link Another Device", link = link, onDismiss = { selfLink = null })
    }

    if (showMergeVendors) {
        var targetName by remember { mutableStateOf("") }
        val selected = remember { androidx.compose.runtime.mutableStateListOf<String>() }
        AlertDialog(
            onDismissRequest = { showMergeVendors = false },
            title = { Text("Merge Vendors", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Pick spellings to combine, then set the target name.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    store.knownMerchants.forEach { m ->
                        val isSel = m in selected
                        SoftChip(m, isSel, {
                            if (isSel) selected.remove(m) else {
                                selected.add(m)
                                if (targetName.isBlank()) targetName = m
                            }
                        })
                    }
                    OutlinedTextField(
                        value = targetName,
                        onValueChange = { targetName = it },
                        label = { Text("Target merchant name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = selected.isNotEmpty() && targetName.isNotBlank(),
                    onClick = {
                        scope.launch {
                            val count = store.mergeVendors(selected.toList(), targetName)
                            authStatus = "Merged $count receipt(s) into $targetName."
                            showMergeVendors = false
                        }
                    }
                ) { Text("Merge") }
            },
            dismissButton = { TextButton(onClick = { showMergeVendors = false }) { Text("Cancel") } }
        )
    }

    if (showWhatsNew) {
        AlertDialog(
            onDismissRequest = { showWhatsNew = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FiLogoBadge(size = 28.dp)
                    Column {
                        Text("What's New", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(FiAppInfo.VERSION, fontFamily = SpaceMonoRegularFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    com.fi.shared.FiSharedInfo.whatsNew.forEach { entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(entry.version, fontFamily = SpaceMonoRegularFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Text(entry.title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            entry.items.forEach { line ->
                                Text("•  $line", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showWhatsNew = false }) { Text("Done") } }
        )
    }
}

@Composable
private fun TeamInviteDialog(store: FiStore, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("user") }
    var link by remember { mutableStateOf<TeamInviteLink?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    if (link != null) {
        QRDisplayDialog(title = "Scan to Join", link = link!!, onDismiss = onDismiss)
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Invite Team Member") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(fullName, { fullName = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftChip("Member", role == "user", { role = "user" }, modifier = Modifier.weight(1f))
                    SoftChip("Admin", role == "admin", { role = "admin" }, modifier = Modifier.weight(1f))
                }
                error?.let { Text(it, color = FiPalette.red, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                enabled = email.contains("@"),
                onClick = {
                    scope.launch {
                        try { link = store.createTeamInvite(email, fullName, role) }
                        catch (e: Exception) { error = e.message }
                    }
                }
            ) { Text("Create QR") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun QRDisplayDialog(title: String, link: TeamInviteLink, onDismiss: () -> Unit) {
    val qrBitmap: Bitmap? = remember(link.qrPayload) { ReceiptImagePrep.generateQRBitmap(link.qrPayload, 512) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                qrBitmap?.let {
                    Surface(color = Color.White, shape = RoundedCornerShape(14.dp)) {
                        Image(bitmap = it.asImageBitmap(), contentDescription = "QR", modifier = Modifier.size(210.dp).padding(10.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("${link.fullName} · ${link.role.replaceFirstChar { it.uppercaseChar() }}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(link.companyName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Done") } }
    )
}
