package com.fi.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fi.app.core.FiAnalytics
import com.fi.app.model.ExpenseScope
import com.fi.app.model.FiDates
import com.fi.app.model.FiFormat
import com.fi.app.model.LineItem
import com.fi.app.model.PostScanBehavior
import com.fi.app.model.ReceiptRecord
import com.fi.app.sync.FiStore
import com.fi.app.sync.QuickCaptureOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostScanPreviewSheet(
    store: FiStore,
    outcome: QuickCaptureOutcome,
    onScanNext: () -> Unit,
    onDismiss: () -> Unit
) {
    val current = store.receipts.firstOrNull { it.id == outcome.record.id } ?: outcome.record
    var bitmap by remember(current.id) { mutableStateOf<Bitmap?>(null) }
    var showZoom by remember { mutableStateOf(false) }
    var showTechnical by remember { mutableStateOf(false) }
    var merchantDraft by remember(current.id) { mutableStateOf(current.merchant) }
    var totalDraft by remember(current.id) { mutableStateOf(current.total?.let { String.format("%.2f", it) }.orEmpty()) }
    var savedTraining by remember { mutableStateOf(false) }
    var showAddCat by remember { mutableStateOf(false) }
    var newCatText by remember { mutableStateOf("") }

    LaunchedEffect(current.id) {
        bitmap = withContext(Dispatchers.IO) {
            store.imageFileFor(current)?.let { BitmapFactory.decodeFile(it.absolutePath) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = FiPalette.canvas()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Saved",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            // Zoomable preview card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 300.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(FiPalette.card())
                    .clickable(enabled = bitmap != null) { showZoom = true },
                contentAlignment = Alignment.Center
            ) {
                bitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = current.displayTitle,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)
                    )
                    Surface(
                        onClick = { showZoom = true },
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.62f),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.OpenInFull, null, tint = Color.White, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Zoom", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } ?: Text("Preview ready", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }

            // Financial summary + 1-tap scope + 1-tap category chips
            FiCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(current.displayTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(FiDates.mediumDisplay(current.transactionDate), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (current.total != null) {
                        Text(
                            text = FiFormat.money(current.total, current.currency),
                            fontFamily = SpaceMonoRegularFamily,
                            fontSize = 18.sp
                        )
                    } else {
                        StatusPill(current.status)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftChip(
                        text = "Business",
                        selected = current.scope == ExpenseScope.BUSINESS,
                        icon = Icons.Outlined.Business,
                        onClick = { store.recordUserAdjustment(current, current.copy(scope = ExpenseScope.BUSINESS)) },
                        modifier = Modifier.weight(1f)
                    )
                    SoftChip(
                        text = "Personal",
                        selected = current.scope == ExpenseScope.PERSONAL,
                        icon = Icons.Outlined.Person,
                        onClick = { store.recordUserAdjustment(current, current.copy(scope = ExpenseScope.PERSONAL)) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    store.activeCategories.forEach { cat ->
                        SoftChip(
                            text = cat,
                            selected = current.category.equals(cat, true),
                            icon = categoryIcon(cat),
                            onClick = {
                                store.recordUserAdjustment(current, current.copy(category = cat))
                                savedTraining = true
                            }
                        )
                    }
                    SoftChip(text = "Add", selected = false, icon = Icons.Outlined.Add, onClick = { showAddCat = true })
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.CheckCircle, null, tint = FiPalette.green, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (outcome.mathVerified) "Saved · Totals checked" else "Saved automatically",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (current.isHandwritten) {
                        Spacer(Modifier.width(8.dp))
                        Surface(shape = RoundedCornerShape(50), color = FiPalette.indigo.copy(alpha = 0.12f)) {
                            Row(Modifier.padding(horizontal = 7.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Draw, null, tint = FiPalette.indigo, modifier = Modifier.size(11.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("Handwritten", fontSize = 10.sp, color = FiPalette.indigo, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Optional quick check ONLY when uncertain or handwritten
            if (current.needsReview || current.isHandwritten) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = (if (savedTraining) FiPalette.green else FiPalette.orange).copy(alpha = 0.09f)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (savedTraining) Icons.Outlined.AutoAwesome else Icons.Outlined.WarningAmber,
                                null,
                                tint = if (savedTraining) FiPalette.green else FiPalette.orange,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (savedTraining) "Saved — Fi will remember this vendor" else "Quick check (optional)",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (savedTraining) FiPalette.green else FiPalette.orange,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = merchantDraft,
                                onValueChange = { merchantDraft = it },
                                label = { Text("Merchant") },
                                singleLine = true,
                                modifier = Modifier.weight(1.4f)
                            )
                            OutlinedTextField(
                                value = totalDraft,
                                onValueChange = { totalDraft = it },
                                label = { Text("Total") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                val next = current.copy(
                                    merchant = merchantDraft.trim().ifEmpty { current.merchant },
                                    total = totalDraft.trim().toDoubleOrNull() ?: current.total
                                )
                                store.recordUserAdjustment(current, next)
                                savedTraining = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save & Remember")
                        }
                    }
                }
            }

            // Sliding toggle: Preview <-> Batch
            FiCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("After scanning", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    FiInfoTip("Preview opens each good scan. Batch keeps the camera open.")
                    Spacer(Modifier.weight(1f))
                    SoftChip("Preview", store.postScanMode == PostScanBehavior.PREVIEW, { store.updatePostScanMode(PostScanBehavior.PREVIEW) })
                    Spacer(Modifier.width(6.dp))
                    SoftChip("Batch", store.postScanMode == PostScanBehavior.CONTINUOUS, { store.updatePostScanMode(PostScanBehavior.CONTINUOUS) })
                }
            }

            // Unchecked technical checkbox hiding image prep metadata
            FiCard(modifier = Modifier.fillMaxWidth(), padding = 8.dp) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { showTechnical = !showTechnical }
                ) {
                    Checkbox(checked = showTechnical, onCheckedChange = { showTechnical = it })
                    Icon(Icons.Outlined.Tune, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Technical options", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (showTechnical && current.asset != null) {
                    Text(
                        text = "${FiFormat.bytes(current.asset.compressedBytes)} (-${current.asset.savingsPercentage}%) · ${current.asset.width}×${current.asset.height} · ${current.asset.filter.displayName}",
                        fontFamily = SpaceMonoRegularFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 14.dp, bottom = 8.dp)
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Done")
                }
                Button(
                    onClick = onScanNext,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.CameraAlt, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan Next")
                }
            }
        }
    }

    if (showZoom && bitmap != null) {
        ZoomableImageDialog(bitmap = bitmap!!, title = current.displayTitle, onDismiss = { showZoom = false })
    }

    if (showAddCat) {
        AlertDialog(
            onDismissRequest = { showAddCat = false },
            title = { Text("New Category") },
            text = { OutlinedTextField(value = newCatText, onValueChange = { newCatText = it }, label = { Text("Category name") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = newCatText.trim()
                    if (trimmed.isNotEmpty()) {
                        store.addCustomCategory(trimmed)
                        store.recordUserAdjustment(current, current.copy(category = trimmed))
                    }
                    newCatText = ""
                    showAddCat = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddCat = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun ReceiptDetailPane(
    store: FiStore,
    receipt: ReceiptRecord,
    onDeleted: (() -> Unit)? = null
) {
    var bitmap by remember(receipt.id) { mutableStateOf<Bitmap?>(null) }
    var showZoom by remember { mutableStateOf(false) }
    var showEdit by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<LineItem?>(null) }
    var showAddItem by remember { mutableStateOf(false) }
    val catalog = remember(store.receipts, receipt.currency) {
        FiAnalytics.buildPriceCatalog(store.receipts, receipt.currency)
    }

    LaunchedEffect(receipt.id) {
        val file = store.ensureRemoteImage(receipt)
        bitmap = withContext(Dispatchers.IO) { file?.let { BitmapFactory.decodeFile(it.absolutePath) } }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Header Card
        FiCard(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InlineEditableText(
                        value = receipt.merchant,
                        placeholder = "Merchant name",
                        bold = true,
                        onCommit = { next -> store.recordUserAdjustment(receipt, receipt.copy(merchant = next.trim())) }
                    )
                    val vendorSuggestions = remember(receipt.merchant, store.receipts) {
                        com.fi.shared.FiSharedAnalytics.suggestVendors(receipt.merchant, store.knownMerchants, limit = 4)
                    }
                    if (receipt.merchant.length >= 2 && vendorSuggestions.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            vendorSuggestions.forEach { suggestion ->
                                SoftChip(suggestion, false, {
                                    store.recordUserAdjustment(receipt, receipt.copy(merchant = suggestion))
                                })
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusPill(receipt.status)
                        Surface(shape = RoundedCornerShape(50), color = FiPalette.subtleFill()) {
                            Text(receipt.scope.displayName, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                        }
                        if (receipt.isHandwritten) {
                            Surface(shape = RoundedCornerShape(50), color = FiPalette.indigo.copy(alpha = 0.12f)) {
                                Text("Handwritten", style = MaterialTheme.typography.labelSmall, color = FiPalette.indigo, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                            }
                        }
                        if (receipt.approvalStatus != com.fi.shared.SharedApprovalStatus.PENDING_REVIEW || store.activeSession?.isAdmin == true) {
                            val apColor = when (receipt.approvalStatus) {
                                com.fi.shared.SharedApprovalStatus.REIMBURSED -> FiPalette.green
                                com.fi.shared.SharedApprovalStatus.APPROVED -> FiPalette.indigo
                                com.fi.shared.SharedApprovalStatus.REJECTED -> FiPalette.red
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Surface(shape = RoundedCornerShape(50), color = apColor.copy(alpha = 0.12f)) {
                                Text(receipt.approvalStatus.displayName, style = MaterialTheme.typography.labelSmall, color = apColor, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                            }
                        }
                    }
                    Text(FiDates.mediumDisplay(receipt.transactionDate), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (receipt.total != null) {
                        Text(FiFormat.money(receipt.total, receipt.currency), fontFamily = SpaceMonoRegularFamily, fontSize = 22.sp)
                    } else {
                        Text("—", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    receipt.ownerFullName?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Zoomable Image Card
        if (bitmap != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(FiPalette.card())
                    .clickable { showZoom = true },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = receipt.displayTitle,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)
                )
                Surface(
                    onClick = { showZoom = true },
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.62f),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
                ) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.OpenInFull, null, tint = Color.White, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Zoom", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Quick 1-tap Category & Amounts Card
        FiCard(modifier = Modifier.fillMaxWidth()) {
            Text("Category", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                store.activeCategories.forEach { cat ->
                    SoftChip(
                        text = cat,
                        selected = receipt.category.equals(cat, true),
                        icon = categoryIcon(cat),
                        onClick = { store.recordUserAdjustment(receipt, receipt.copy(category = cat)) }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = FiPalette.hairline())
            Spacer(Modifier.height(10.dp))
            DetailRow("Type", receipt.documentType.displayName)
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Payment", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                InlineEditableText(
                    value = receipt.paymentMethod,
                    placeholder = "Add payment",
                    textAlign = TextAlign.End,
                    onCommit = { next -> store.recordUserAdjustment(receipt, receipt.copy(paymentMethod = next.trim())) }
                )
            }
            receipt.subtotal?.let { DetailRow("Subtotal", FiFormat.money(it, receipt.currency), mono = true) }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Tax / VAT", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                InlineEditableText(
                    value = receipt.taxAmount?.let { String.format(java.util.Locale.US, "%.2f", it) }.orEmpty(),
                    placeholder = "0.00",
                    mono = true,
                    textAlign = TextAlign.End,
                    onCommit = { next ->
                        val parsed = next.replace(",", "").trim().toDoubleOrNull()
                        store.recordUserAdjustment(receipt, receipt.copy(taxAmount = parsed))
                    }
                )
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Tax ID / TPIN", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                InlineEditableText(
                    value = receipt.taxId.orEmpty(),
                    placeholder = "Add TPIN",
                    mono = true,
                    textAlign = TextAlign.End,
                    onCommit = { next ->
                        val cleaned = next.trim().uppercase()
                        store.recordUserAdjustment(receipt, receipt.copy(taxId = cleaned.ifEmpty { null }))
                    }
                )
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                InlineEditableText(
                    value = receipt.total?.let { String.format(java.util.Locale.US, "%.2f", it) }.orEmpty(),
                    placeholder = "0.00",
                    mono = true,
                    bold = true,
                    textAlign = TextAlign.End,
                    onCommit = { next ->
                        val parsed = next.replace(",", "").trim().toDoubleOrNull()
                        store.recordUserAdjustment(receipt, receipt.copy(total = parsed))
                    }
                )
            }
            Spacer(Modifier.height(6.dp))
            InlineEditableText(
                value = receipt.notes,
                placeholder = "Add note",
                onCommit = { next -> store.recordUserAdjustment(receipt, receipt.copy(notes = next.trim())) }
            )
            if (store.activeSession?.isAdmin == true) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (receipt.approvalStatus != com.fi.shared.SharedApprovalStatus.APPROVED && receipt.approvalStatus != com.fi.shared.SharedApprovalStatus.REIMBURSED) {
                        Button(onClick = { store.setApprovalStatus(listOf(receipt.id), com.fi.shared.SharedApprovalStatus.APPROVED) }) {
                            Text("Approve", fontSize = 12.sp)
                        }
                    }
                    if (receipt.approvalStatus != com.fi.shared.SharedApprovalStatus.REIMBURSED) {
                        OutlinedButton(onClick = { store.setApprovalStatus(listOf(receipt.id), com.fi.shared.SharedApprovalStatus.REIMBURSED) }) {
                            Text("Mark Reimbursed", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Splits Card (mixed Business/Personal & multi-category)
        FiCard(modifier = Modifier.fillMaxWidth()) {
            val totalVal = receipt.total ?: 0.0
            val splitSum = receipt.splits.sumOf { it.amount }
            val remaining = totalVal - splitSum
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text("SPLITS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(6.dp))
                    FiInfoTip("Split across categories or Business/Personal.")
                }
                if (receipt.splits.isNotEmpty()) {
                    Text(
                        "Rem: ${FiFormat.money(remaining, receipt.currency)}",
                        fontFamily = SpaceMonoRegularFamily,
                        fontSize = 11.sp,
                        color = if (kotlin.math.abs(remaining) < 0.05) FiPalette.green else FiPalette.orange
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            receipt.splits.forEachIndexed { idx, split ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(split.category, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    SoftChip(split.scope.displayName, false, {
                        val nextScope = if (split.scope == ExpenseScope.BUSINESS) ExpenseScope.PERSONAL else ExpenseScope.BUSINESS
                        val next = receipt.splits.toMutableList().apply { set(idx, split.copy(scope = nextScope)) }
                        store.recordUserAdjustment(receipt, receipt.copy(splits = next))
                    })
                    Text(FiFormat.money(split.amount, receipt.currency), fontFamily = SpaceMonoRegularFamily, fontSize = 12.sp)
                    IconButton(
                        onClick = {
                            val next = receipt.splits.toMutableList().apply { removeAt(idx) }
                            store.recordUserAdjustment(receipt, receipt.copy(splits = next))
                        },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Remove split", modifier = Modifier.size(14.dp))
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = {
                    val defaultAmt = if (receipt.splits.isEmpty() && totalVal > 0.0) totalVal / 2.0 else maxOf(0.0, remaining)
                    val newSplit = com.fi.app.model.ReceiptSplit(
                        category = receipt.category.ifBlank { "Uncategorized" },
                        scope = if (receipt.splits.isEmpty()) ExpenseScope.PERSONAL else receipt.scope,
                        amount = kotlin.math.round(defaultAmt * 100.0) / 100.0,
                        percentage = if (totalVal > 0.0) kotlin.math.round((defaultAmt / totalVal) * 1000.0) / 10.0 else 0.0
                    )
                    store.recordUserAdjustment(receipt, receipt.copy(splits = receipt.splits + newSplit))
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("+ Add Split") }
        }

        // Line items with Price Comparison badges + tap-to-edit & + Add
        FiCard(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("ITEMS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(6.dp))
                FiInfoTip("Tap any item to edit or delete. Items power unit-price comparisons.")
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { showAddItem = true }) {
                    Icon(Icons.Outlined.Add, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add", fontSize = 12.sp)
                }
            }
            if (receipt.lineItems.isEmpty()) {
                Text("No items yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                receipt.lineItems.forEachIndexed { idx, item ->
                    val norm = FiAnalytics.normalizeItemName(item.description)
                    val match = catalog.firstOrNull { it.normalizedName == norm && it.observations.size >= 2 }
                    val unit = if (item.unitPrice > 0) item.unitPrice else item.amount
                    val dotColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.20f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editingItem = item }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.description,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.drawBehind {
                                    val y = size.height + 1.dp.toPx()
                                    drawLine(
                                        color = dotColor,
                                        start = Offset(0f, y),
                                        end = Offset(size.width, y),
                                        strokeWidth = 1.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 5f))
                                    )
                                }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "${FiFormat.qty(item.quantity)} × ${FiFormat.money(unit, receipt.currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = SpaceMonoRegularFamily
                                )
                                if (match != null) {
                                    if (unit <= match.lowestUnitPrice + 0.01) {
                                        Text("Best price", style = MaterialTheme.typography.labelSmall, color = FiPalette.green, fontWeight = FontWeight.SemiBold)
                                    } else {
                                        val pct = (((unit - match.lowestUnitPrice) / maxOf(0.01, match.lowestUnitPrice)) * 100).toInt()
                                        Text("+$pct% vs ${match.lowestMerchant}", style = MaterialTheme.typography.labelSmall, color = FiPalette.orange)
                                    }
                                }
                            }
                        }
                        Text(FiFormat.money(item.amount, receipt.currency), fontFamily = SpaceMonoRegularFamily, fontSize = 14.sp)
                    }
                    if (idx < receipt.lineItems.lastIndex) HorizontalDivider(color = FiPalette.hairline())
                }
            }
        }

        // System Manager-only Technical Details
        if (store.isSystemManager && store.showTechnicalDetails && receipt.asset != null) {
            FiCard(modifier = Modifier.fillMaxWidth()) {
                Text("TECHNICAL DETAILS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                DetailRow("Compressed", "${FiFormat.bytes(receipt.asset.compressedBytes)} (-${receipt.asset.savingsPercentage}%)", mono = true)
                DetailRow("Resolution", "${receipt.asset.width}×${receipt.asset.height}", mono = true)
                DetailRow("Filter", receipt.asset.filter.displayName, mono = true)
                receipt.frappeSync.remoteName?.let { DetailRow("Record", it, mono = true) }
            }
        }

        // Linked ERPNext badge (when promoted)
        if (receipt.frappeSync.isPromoted) {
            Surface(shape = RoundedCornerShape(10.dp), color = FiPalette.green.copy(alpha = 0.12f)) {
                Text(
                    "Linked: ${receipt.frappeSync.linkedDoctype} · ${receipt.frappeSync.linkedName}",
                    color = FiPalette.green,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Actions row
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { showEdit = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Edit")
            }
            if (store.isSignedIn && (receipt.needsUpload || !receipt.frappeSync.isSynced)) {
                Button(onClick = { store.enqueueBackgroundSync() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.CloudUpload, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Upload")
                }
            }
            IconButton(onClick = {
                store.deleteReceipt(receipt.id)
                onDeleted?.invoke()
            }) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = FiPalette.red)
            }
        }
        Spacer(Modifier.height(20.dp))
    }

    if (showZoom && bitmap != null) {
        ZoomableImageDialog(bitmap = bitmap!!, title = receipt.displayTitle, onDismiss = { showZoom = false })
    }

    if (showEdit) {
        EditReceiptDialog(
            receipt = receipt,
            categories = store.activeCategories,
            onDismiss = { showEdit = false },
            onSave = { updated ->
                store.recordUserAdjustment(receipt, updated)
                showEdit = false
            }
        )
    }

    editingItem?.let { item ->
        EditLineItemDialog(
            item = item,
            currency = receipt.currency,
            isNew = false,
            onDismiss = { editingItem = null },
            onSave = { updatedItem ->
                val list = receipt.lineItems.map { if (it.id == updatedItem.id) updatedItem else it }
                store.recordUserAdjustment(receipt, receipt.copy(lineItems = list))
                editingItem = null
            },
            onDelete = {
                val list = receipt.lineItems.filterNot { it.id == item.id }
                store.recordUserAdjustment(receipt, receipt.copy(lineItems = list))
                editingItem = null
            }
        )
    }

    if (showAddItem) {
        EditLineItemDialog(
            item = LineItem(description = "", quantity = 1.0, unitPrice = 0.0, amount = 0.0),
            currency = receipt.currency,
            isNew = true,
            onDismiss = { showAddItem = false },
            onSave = { newItem ->
                store.recordUserAdjustment(receipt, receipt.copy(lineItems = receipt.lineItems + newItem))
                showAddItem = false
            },
            onDelete = null
        )
    }
}

@Composable
private fun EditLineItemDialog(
    item: LineItem,
    currency: String,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (LineItem) -> Unit,
    onDelete: (() -> Unit)?
) {
    var desc by remember { mutableStateOf(item.description) }
    var qtyStr by remember { mutableStateOf(FiFormat.qty(item.quantity)) }
    var unitStr by remember { mutableStateOf(if (item.unitPrice > 0) String.format("%.2f", item.unitPrice) else "") }

    val qty = (qtyStr.trim().toDoubleOrNull() ?: 1.0).coerceAtLeast(0.01)
    val unit = (unitStr.trim().toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val amt = kotlin.math.round(qty * unit * 100.0) / 100.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add Item" else "Edit Item") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(desc, { desc = it }, label = { Text("Description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(qtyStr, { qtyStr = it }, label = { Text("Qty") }, singleLine = true, modifier = Modifier.weight(0.6f))
                    OutlinedTextField(unitStr, { unitStr = it }, label = { Text("Unit ($currency)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Total", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(FiFormat.money(amt, currency), fontFamily = SpaceMonoRegularFamily, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = desc.trim().isNotEmpty(),
                onClick = { onSave(item.copy(description = desc.trim(), quantity = qty, unitPrice = unit, amount = amt)) }
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (!isNew && onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Delete", color = FiPalette.red) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String, mono: Boolean = false, bold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (mono) SpaceMonoRegularFamily else null,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun EditReceiptDialog(
    receipt: ReceiptRecord,
    categories: List<String>,
    onDismiss: () -> Unit,
    onSave: (ReceiptRecord) -> Unit
) {
    var merchant by remember { mutableStateOf(receipt.merchant) }
    var category by remember { mutableStateOf(receipt.category) }
    var scope by remember { mutableStateOf(receipt.scope) }
    var currency by remember { mutableStateOf(receipt.currency) }
    var totalStr by remember { mutableStateOf(receipt.total?.let { String.format("%.2f", it) }.orEmpty()) }
    var taxStr by remember { mutableStateOf(receipt.taxAmount?.let { String.format("%.2f", it) }.orEmpty()) }
    var notes by remember { mutableStateOf(receipt.notes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Receipt") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(merchant, { merchant = it }, label = { Text("Merchant") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SoftChip("Business", scope == ExpenseScope.BUSINESS, { scope = ExpenseScope.BUSINESS })
                    SoftChip("Personal", scope == ExpenseScope.PERSONAL, { scope = ExpenseScope.PERSONAL })
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { cat ->
                        SoftChip(cat, category.equals(cat, true), { category = cat }, icon = categoryIcon(cat))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(currency, { currency = it.uppercase() }, label = { Text("Currency") }, singleLine = true, modifier = Modifier.weight(0.7f))
                    OutlinedTextField(totalStr, { totalStr = it }, label = { Text("Total") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(taxStr, { taxStr = it }, label = { Text("Tax / VAT") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    receipt.copy(
                        merchant = merchant.trim(),
                        category = category,
                        scope = scope,
                        currency = currency.trim().ifEmpty { receipt.currency }.uppercase(),
                        total = totalStr.trim().toDoubleOrNull(),
                        taxAmount = taxStr.trim().toDoubleOrNull(),
                        notes = notes.trim()
                    )
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/**
 * Seamless inline editable text: faint dotted underline at rest, smooth solid underline on focus,
 * zero box chrome and zero layout expansion.
 */
@Composable
fun InlineEditableText(
    value: String,
    placeholder: String,
    mono: Boolean = false,
    bold: Boolean = false,
    textAlign: TextAlign = TextAlign.Start,
    onCommit: (String) -> Unit
) {
    var draft by remember(value) { mutableStateOf(value) }
    var isFocused by remember { mutableStateOf(false) }
    var hadFocus by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val lineAlpha by animateFloatAsState(
        targetValue = if (isFocused) 0.55f else 0.22f,
        animationSpec = tween(durationMillis = 160),
        label = "inlineUnderlineAlpha"
    )
    val lineColor = MaterialTheme.colorScheme.onSurface.copy(alpha = lineAlpha)
    val baseStyle = if (bold && !mono) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium
    val style = TextStyle(
        fontFamily = if (mono) SpaceMonoRegularFamily else baseStyle.fontFamily,
        fontSize = baseStyle.fontSize,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = textAlign
    )

    BasicTextField(
        value = draft,
        onValueChange = { draft = it },
        textStyle = style,
        singleLine = true,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = Modifier
            .onFocusChanged { state ->
                if (state.isFocused) {
                    hadFocus = true
                } else if (hadFocus) {
                    hadFocus = false
                    if (draft != value) onCommit(draft)
                }
                isFocused = state.isFocused
            }
            .padding(bottom = 2.dp)
            .drawBehind {
                val y = size.height
                drawLine(
                    color = lineColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = if (isFocused) null else PathEffect.dashPathEffect(floatArrayOf(3f, 5f))
                )
            },
        decorationBox = { innerTextField ->
            Box(contentAlignment = if (textAlign == TextAlign.End) Alignment.CenterEnd else Alignment.CenterStart) {
                if (draft.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = style.copy(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f))
                    )
                }
                innerTextField()
            }
        }
    )
}
