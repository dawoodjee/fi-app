package com.fi.app.ui

import android.content.Intent
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fi.app.core.FiAnalytics
import com.fi.app.core.PhotoPriceMatch
import com.fi.app.core.ReportPeriod
import com.fi.app.model.CurrencyBudget
import com.fi.app.model.ExpenseScope
import com.fi.app.model.FiFormat
import com.fi.app.sync.FiStore

@Composable
fun InsightsScreen(
    store: FiStore,
    photoPriceMatches: List<PhotoPriceMatch>,
    onComparePhotoTap: () -> Unit,
    onSavePhotoAsReceipt: (() -> Unit)?,
    onClearPhotoMatches: () -> Unit
) {
    val context = LocalContext.current
    var period by remember { mutableStateOf(ReportPeriod.ALL_TIME) }
    var scopeFilter by remember { mutableStateOf<ExpenseScope?>(null) }
    var selectedCurrency by remember { mutableStateOf<String?>(null) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var priceQuery by remember { mutableStateOf("") }

    val report = remember(store.receipts, period, scopeFilter, selectedCurrency, store.defaultCurrency) {
        FiAnalytics.buildReport(store.receipts, period, scopeFilter, selectedCurrency, store.defaultCurrency)
    }
    val summary = report.activeCurrencySummary
    val monthReport = remember(store.receipts, scopeFilter, report.activeCurrency, store.defaultCurrency) {
        FiAnalytics.buildReport(store.receipts, ReportPeriod.THIS_MONTH, scopeFilter, report.activeCurrency, store.defaultCurrency)
    }
    val budgetStatus = FiAnalytics.evaluateBudget(monthReport.activeCurrencySummary, store.activeBudgets[report.activeCurrency])
    val catalog = remember(store.receipts, report.activeCurrency, priceQuery) {
        FiAnalytics.buildPriceCatalog(store.receipts, report.activeCurrency, priceQuery)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Period & Scope filters
        FiCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ReportPeriod.entries.forEach { p ->
                    SoftChip(p.displayName, period == p, { period = p })
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                SoftChip("All", scopeFilter == null, { scopeFilter = null })
                SoftChip("Business", scopeFilter == ExpenseScope.BUSINESS, { scopeFilter = ExpenseScope.BUSINESS })
                SoftChip("Personal", scopeFilter == ExpenseScope.PERSONAL, { scopeFilter = ExpenseScope.PERSONAL })
                Spacer(Modifier.weight(1f))
                Text("${report.totalReceiptCount} items", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (report.availableCurrencies.size > 1) {
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    report.currencySummaries.forEach { cs ->
                        SoftChip(
                            "${cs.currency} · ${FiFormat.money(cs.totalSpend, cs.currency)}",
                            cs.currency == report.activeCurrency,
                            { selectedCurrency = cs.currency }
                        )
                    }
                }
            }
        }

        // Hero spend card
        FiCard(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${period.displayName} Spend", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Surface(shape = RoundedCornerShape(50), color = FiPalette.subtleFill()) {
                    Text(report.activeCurrency, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(FiFormat.money(summary.totalSpend, report.activeCurrency), fontFamily = SpaceMonoRegularFamily, fontSize = 32.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                "Tax: ${FiFormat.money(summary.taxTotal, report.activeCurrency)}  ·  ${summary.extractedCount} verified  ·  ${report.readyForAICount} processing",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Monthly Budget card
        FiCard(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("BUDGET", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(6.dp))
                FiInfoTip("Set monthly caps per currency or category.")
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { showBudgetDialog = true }) {
                    Text(if (budgetStatus == null) "Set" else "Edit", fontSize = 12.sp)
                }
            }
            if (budgetStatus != null) {
                if (budgetStatus.monthlyLimit > 0) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(FiFormat.money(budgetStatus.spent, budgetStatus.currency), fontFamily = SpaceMonoRegularFamily, fontWeight = FontWeight.SemiBold)
                        Text(" of ${FiFormat.money(budgetStatus.monthlyLimit, budgetStatus.currency)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        Text(
                            if (budgetStatus.isOverBudget) "Over" else "${FiFormat.money(budgetStatus.remaining, budgetStatus.currency)} left",
                            color = if (budgetStatus.isOverBudget) FiPalette.red else FiPalette.green,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { budgetStatus.usageRatio.toFloat().coerceIn(0f, 1f) },
                        color = if (budgetStatus.isOverBudget) FiPalette.red else if (budgetStatus.isPaceWarning || budgetStatus.usageRatio > 0.8) FiPalette.orange else MaterialTheme.colorScheme.primary,
                        trackColor = FiPalette.subtleFill(),
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
                    )
                    if (budgetStatus.isPaceWarning && budgetStatus.paceMessage != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(budgetStatus.paceMessage, style = MaterialTheme.typography.labelSmall, color = FiPalette.orange, fontWeight = FontWeight.Medium)
                    }
                }
                budgetStatus.categoryStatuses.take(4).forEach { cs ->
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(categoryIcon(cs.category), null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text(cs.category, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Text(
                            "${FiFormat.money(cs.spent, budgetStatus.currency)} / ${FiFormat.money(cs.limit, budgetStatus.currency)}",
                            fontFamily = SpaceMonoRegularFamily,
                            fontSize = 11.sp,
                            color = if (cs.isOverBudget) FiPalette.red else if (cs.isPaceWarning) FiPalette.orange else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { cs.usageRatio.toFloat().coerceIn(0f, 1f) },
                        color = if (cs.isOverBudget) FiPalette.red else if (cs.isPaceWarning) FiPalette.orange else MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                        trackColor = FiPalette.subtleFill(),
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                    )
                    if (cs.isPaceWarning && cs.paceMessage != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(cs.paceMessage, style = MaterialTheme.typography.labelSmall, color = FiPalette.orange)
                    }
                }
            } else {
                Text("Set monthly limits.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Recurring Bills card
        val recurringBills = remember(store.receipts, report.activeCurrency) {
            FiAnalytics.detectRecurringBills(store.receipts, report.activeCurrency)
        }
        FiCard(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("RECURRING BILLS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(6.dp))
                FiInfoTip("Merchants billed in 2+ distinct months with similar totals (±15%).")
                Spacer(Modifier.weight(1f))
                if (recurringBills.isNotEmpty()) {
                    Text("${recurringBills.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (recurringBills.isEmpty()) {
                Text("No recurring bills detected yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                recurringBills.take(6).forEachIndexed { idx, bill ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(FiPalette.subtleFill()),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(categoryIcon(bill.category), null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(bill.merchant, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("~${bill.cadenceDays}d · ${bill.occurrences}x · Next ${bill.nextExpectedDateIso}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(FiFormat.money(bill.averageAmount, bill.currency), fontFamily = SpaceMonoRegularFamily, fontSize = 13.sp)
                    }
                    if (idx < minOf(5, recurringBills.lastIndex)) HorizontalDivider(color = FiPalette.hairline())
                }
            }
        }

        // Price Comparison & Compare from Photo card
        FiCard(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("PRICES", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(6.dp))
                FiInfoTip("Compare unit prices across stores or snap a price tag.")
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onComparePhotoTap) {
                    Icon(Icons.Outlined.CameraAlt, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Compare Photo", fontSize = 12.sp)
                }
            }

            if (photoPriceMatches.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(12.dp), color = FiPalette.subtleFill(), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Photo check", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            if (onSavePhotoAsReceipt != null) {
                                TextButton(onClick = onSavePhotoAsReceipt) { Text("Save Receipt", fontSize = 11.sp) }
                            }
                            TextButton(onClick = onClearPhotoMatches) { Text("Clear", fontSize = 11.sp) }
                        }
                        photoPriceMatches.forEach { m ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(m.scannedItem, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    Text(
                                        m.historical?.let { "Best: ${FiFormat.money(it.lowestUnitPrice, m.currency)} at ${it.lowestMerchant}" }
                                            ?: "No prior purchase found",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(FiFormat.money(m.scannedPrice, m.currency), fontFamily = SpaceMonoRegularFamily, fontSize = 12.sp)
                                    m.deltaPercent?.let { d ->
                                        Text(
                                            if (d <= 0) "Lowest!" else "+${d.toInt()}% vs best",
                                            color = if (d <= 0) FiPalette.green else FiPalette.orange,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            if (catalog.isNotEmpty()) {
                OutlinedTextField(
                    value = priceQuery,
                    onValueChange = { priceQuery = it },
                    label = { Text("Search item or store") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                catalog.take(6).forEachIndexed { idx, entry ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Best at ${entry.lowestMerchant} · ${entry.observations.size}x seen", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(FiFormat.money(entry.lowestUnitPrice, entry.currency), fontFamily = SpaceMonoRegularFamily, color = FiPalette.green, fontSize = 13.sp)
                            if (entry.hasSavingsOpportunity) {
                                Text("Last ${FiFormat.money(entry.latestUnitPrice, entry.currency)}", fontFamily = SpaceMonoRegularFamily, color = FiPalette.orange, fontSize = 11.sp)
                            }
                        }
                    }
                    if (idx < minOf(5, catalog.lastIndex)) HorizontalDivider(color = FiPalette.hairline())
                }
            } else {
                Text("No items tracked yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Business vs Personal split
        FiCard(modifier = Modifier.fillMaxWidth()) {
            Text("BUSINESS VS PERSONAL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            val ratio = (if (summary.totalSpend > 0) summary.businessRatio else 0.5).toFloat().coerceIn(0.05f, 0.95f)
            Row(modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp))) {
                Box(modifier = Modifier.fillMaxHeight().weight(ratio).background(MaterialTheme.colorScheme.primary))
                Spacer(Modifier.width(3.dp))
                Box(modifier = Modifier.fillMaxHeight().weight(1f - ratio).background(FiPalette.subtleFill()))
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("Business", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(FiFormat.money(summary.businessSpend, report.activeCurrency), fontFamily = SpaceMonoRegularFamily, fontSize = 15.sp)
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text("Personal", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(FiFormat.money(summary.personalSpend, report.activeCurrency), fontFamily = SpaceMonoRegularFamily, fontSize = 15.sp)
                }
            }
        }

        // Top Merchants
        if (summary.topMerchants.isNotEmpty()) {
            FiCard(modifier = Modifier.fillMaxWidth()) {
                Text("TOP MERCHANTS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                summary.topMerchants.forEachIndexed { idx, m ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(22.dp).clip(CircleShape).background(FiPalette.subtleFill()), contentAlignment = Alignment.Center) {
                            Text("${idx + 1}", style = MaterialTheme.typography.labelSmall, fontFamily = SpaceMonoRegularFamily)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(m.merchant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(FiFormat.money(m.amount, report.activeCurrency), fontFamily = SpaceMonoRegularFamily, fontSize = 14.sp)
                    }
                    if (idx < summary.topMerchants.lastIndex) HorizontalDivider(color = FiPalette.hairline())
                }
            }
        }

        // Export Report
        FiCard(modifier = Modifier.fillMaxWidth()) {
            Text("Export", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text("CSV or JSON.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        val items = FiAnalytics.filterForReport(store.receipts, period, scopeFilter, report.activeCurrency)
                        val csv = FiAnalytics.toCsv(items)
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"; putExtra(Intent.EXTRA_TEXT, csv)
                        }, "Export CSV"))
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("CSV")
                }
                OutlinedButton(
                    onClick = {
                        val items = FiAnalytics.filterForReport(store.receipts, period, scopeFilter, null)
                        val json = FiAnalytics.toReportJson(report, items)
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"; putExtra(Intent.EXTRA_TEXT, json)
                        }, "Export JSON"))
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("JSON")
                }
            }
        }
        Spacer(Modifier.height(72.dp))
    }

    if (showBudgetDialog) {
        BudgetDialog(
            currency = report.activeCurrency,
            categories = store.activeCategories,
            existing = store.activeBudgets[report.activeCurrency],
            onDismiss = { showBudgetDialog = false },
            onSave = { limit, cats ->
                store.setBudget(report.activeCurrency, limit, cats)
                showBudgetDialog = false
            }
        )
    }
}

@Composable
private fun BudgetDialog(
    currency: String,
    categories: List<String>,
    existing: CurrencyBudget?,
    onDismiss: () -> Unit,
    onSave: (Double, Map<String, Double>) -> Unit
) {
    var monthly by remember { mutableStateOf(existing?.monthlyLimit?.takeIf { it > 0 }?.let { String.format("%.0f", it) }.orEmpty()) }
    var catInputs by remember {
        mutableStateOf(
            categories.filterNot { it.equals("uncategorized", true) }.associateWith { cat ->
                existing?.categoryLimits?.get(cat)?.takeIf { it > 0 }?.let { String.format("%.0f", it) }.orEmpty()
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Budget ($currency)") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(monthly, { monthly = it }, label = { Text("Overall monthly limit") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                catInputs.forEach { (cat, value) ->
                    OutlinedTextField(
                        value = value,
                        onValueChange = { catInputs = catInputs.toMutableMap().apply { put(cat, it) } },
                        label = { Text(cat) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val lim = monthly.trim().toDoubleOrNull() ?: 0.0
                val cats = catInputs.mapNotNull { (k, v) -> v.trim().toDoubleOrNull()?.takeIf { it > 0 }?.let { k to it } }.toMap()
                onSave(lim, cats)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
