package com.fi.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fi.app.model.ExpenseScope
import com.fi.app.model.ReceiptRecord
import com.fi.app.model.ReceiptStatus
import com.fi.app.sync.FiStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun ReviewQueueDialog(
    store: FiStore,
    initialQueue: List<ReceiptRecord>,
    onDismiss: () -> Unit
) {
    var index by remember { mutableIntStateOf(0) }
    val current = initialQueue.getOrNull(index)

    if (current == null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("All caught up", fontWeight = FontWeight.SemiBold) },
            text = { Text("No more receipts need review.") },
            confirmButton = { Button(onClick = onDismiss) { Text("Done") } }
        )
        return
    }

    var merchant by remember(current.id) { mutableStateOf(current.merchant) }
    var totalText by remember(current.id) {
        mutableStateOf(current.total?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.2f", it) }.orEmpty())
    }
    var category by remember(current.id) { mutableStateOf(current.category) }
    var scope by remember(current.id) { mutableStateOf(current.scope) }
    var bitmap by remember(current.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(current.id) {
        val file = store.ensureRemoteImage(current)
        bitmap = withContext(Dispatchers.IO) { file?.let { BitmapFactory.decodeFile(it.absolutePath) } }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Needs Review", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("${index + 1} / ${initialQueue.size}", fontFamily = SpaceMonoRegularFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (bitmap != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(FiPalette.subtleFill()),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = bitmap!!.asImageBitmap(),
                            contentDescription = current.displayTitle,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = merchant,
                    onValueChange = { merchant = it },
                    label = { Text("Merchant") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = totalText,
                    onValueChange = { totalText = it },
                    label = { Text("Total (${current.currency})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SoftChip("Business", scope == ExpenseScope.BUSINESS, { scope = ExpenseScope.BUSINESS })
                    SoftChip("Personal", scope == ExpenseScope.PERSONAL, { scope = ExpenseScope.PERSONAL })
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    store.activeCategories.forEach { cat ->
                        SoftChip(cat, category.equals(cat, true), { category = cat })
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedTotal = totalText.replace(",", "").trim().toDoubleOrNull()
                    val updated = current.copy(
                        merchant = merchant.trim(),
                        total = parsedTotal ?: current.total,
                        category = category,
                        scope = scope,
                        status = if (merchant.isNotBlank() && (parsedTotal ?: 0.0) > 0.0) ReceiptStatus.EXTRACTED else current.status
                    )
                    store.recordUserAdjustment(current, updated)
                    index++
                }
            ) {
                Text(if (index + 1 < initialQueue.size) "Save & Next" else "Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDismiss) { Text("Close") }
                OutlinedButton(onClick = { index++ }) { Text("Skip") }
            }
        }
    )
}
