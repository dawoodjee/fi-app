package com.fi.app

import com.fi.app.core.FiAnalytics
import com.fi.app.core.FiQuickParser
import com.fi.app.core.RecognizedTextBox
import com.fi.app.core.ReportPeriod
import com.fi.app.model.CurrencyBudget
import com.fi.app.model.ExpenseScope
import com.fi.app.model.ImageFilterMode
import com.fi.app.model.LineItem
import com.fi.app.model.ReceiptAsset
import com.fi.app.model.ReceiptRecord
import com.fi.app.model.ReceiptStatus
import com.fi.app.sync.FiFrappeClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FiCoreTest {

    @Test
    fun coordinateOcrReconstructsRowsAndChecksMath() {
        val boxes = listOf(
            RecognizedTextBox("K50.00", 0.72, 0.30, 0.94, 0.34, 0.95),
            RecognizedTextBox("Double Espresso", 0.05, 0.305, 0.45, 0.342, 0.94),
            RecognizedTextBox("BREAD CAFE MUKUBA", 0.15, 0.05, 0.85, 0.10, 0.98),
            RecognizedTextBox("2026-10-30", 0.05, 0.15, 0.35, 0.19, 0.92),
            RecognizedTextBox("Subtotal K118.97", 0.05, 0.50, 0.90, 0.54, 0.96),
            RecognizedTextBox("VAT K19.03", 0.05, 0.56, 0.90, 0.60, 0.95),
            RecognizedTextBox("TOTAL K138.00", 0.05, 0.62, 0.90, 0.66, 0.98)
        )
        val parsed = FiQuickParser.parse(boxes, fallbackCurrency = "ZMW")
        assertTrue(parsed.cleanedTranscript.contains("Double Espresso   K50.00"))
        assertTrue(parsed.mathVerified)
        assertTrue(parsed.isGoodQuality)
        assertEquals(138.00, parsed.total!!, 0.01)
    }

    @Test
    fun handwrittenUncertaintyAndVendorRuleLearning() {
        val low = FiQuickParser.parse("Joe Garage\nCash\nK85.00", ocrConfidence = 0.45, fallbackCurrency = "ZMW")
        assertTrue(low.isHandwritten)
        assertTrue("handwritten" in low.uncertainFields)

        val orig = ReceiptRecord(merchant = "Joe Garage", currency = "ZMW", category = "Uncategorized")
        val fixed = orig.copy(merchant = "Joe's Auto", category = "Transport & Travel", scope = ExpenseScope.BUSINESS)
        val rules = FiQuickParser.learnRule(orig, fixed, emptyList())
        assertEquals(1, rules.size)

        val next = FiQuickParser.parse("Joe Garage\nOil change K120.00\nTOTAL K120.00", ocrConfidence = 0.86, fallbackCurrency = "ZMW", vendorRules = rules)
        assertEquals("Joe's Auto", next.merchant)
        assertEquals("Transport & Travel", next.category)
        assertNotNull(next.matchedVendorRule)
    }

    @Test
    fun multiCurrencyBudgetAndPhotoPriceComparison() {
        val r1 = ReceiptRecord(
            status = ReceiptStatus.EXTRACTED,
            merchant = "Shoprite",
            transactionDate = "2026-12-20T12:00:00Z",
            currency = "ZMW",
            total = 19.0,
            category = "Groceries",
            lineItems = listOf(LineItem(description = "Water 500ml", quantity = 2.0, unitPrice = 9.5, amount = 19.0))
        )
        val r2 = ReceiptRecord(
            status = ReceiptStatus.EXTRACTED,
            merchant = "Bread Cafe",
            transactionDate = "2026-12-21T12:00:00Z",
            currency = "ZMW",
            total = 24.0,
            category = "Meals & Supplies",
            lineItems = listOf(LineItem(description = "Water 500ml", quantity = 2.0, unitPrice = 12.0, amount = 24.0))
        )
        val rUsd = ReceiptRecord(
            status = ReceiptStatus.EXTRACTED,
            merchant = "Linear",
            transactionDate = "2026-12-21T12:00:00Z",
            currency = "USD",
            total = 16.0,
            category = "Software & Tools"
        )

        val report = FiAnalytics.buildReport(listOf(r1, r2, rUsd), ReportPeriod.ALL_TIME, null, "ZMW", now = LocalDate.of(2026, 12, 22))
        assertEquals("ZMW", report.activeCurrency)
        assertEquals(43.0, report.activeCurrencySummary.totalSpend, 0.01)

        val budget = CurrencyBudget("ZMW", monthlyLimit = 40.0, categoryLimits = mapOf("Groceries" to 25.0))
        val status = FiAnalytics.evaluateBudget(report.activeCurrencySummary, budget)!!
        assertTrue(status.isOverBudget)
        assertFalse(status.categoryStatuses.first().isOverBudget)

        val catalog = FiAnalytics.buildPriceCatalog(listOf(r1, r2), currency = "ZMW")
        assertEquals("Shoprite", catalog.first().lowestMerchant)
        assertEquals(9.5, catalog.first().lowestUnitPrice, 0.01)

        val scanned = FiQuickParser.parse("Water 500ml K11.40", fallbackCurrency = "ZMW")
        val matches = FiAnalytics.compareScannedPhoto(scanned, catalog, "ZMW")
        assertEquals(1, matches.size)
        assertEquals(20.0, matches.first().deltaPercent!!, 0.01)
    }

    @Test
    fun qrPayloadAndBackwardCompatibleReceiptJson() {
        val parsed = FiFrappeClient.parseDeviceLinkPayload("fi://link?site=https%3A%2F%2Ffi.bantoo.app&code=abc123456789")
        assertEquals("https://fi.bantoo.app", parsed?.first)
        assertEquals("abc123456789", parsed?.second)

        val legacy = JSONObject("""{"id":"TEST-1","merchant":"Old Cafe","total":25.0}""")
        val decoded = ReceiptRecord.fromJson(legacy)
        assertEquals("Old Cafe", decoded.merchant)
        assertFalse(decoded.isHandwritten)
        assertFalse(decoded.needsUpload)
    }

    @Test
    fun duplicateDetectionPaceWarningAndRecurringBills() {
        val asset = ReceiptAsset("a.jpg", "image/jpeg", 100, 50, 10, 10, ImageFilterMode.DOCUMENT_BW, "abc123")
        val r1 = ReceiptRecord(status = ReceiptStatus.EXTRACTED, merchant = "FiberNet", transactionDate = "2026-10-05T12:00:00Z", currency = "ZMW", total = 500.0, category = "Utilities & Internet", asset = asset)
        val r2 = ReceiptRecord(status = ReceiptStatus.EXTRACTED, merchant = "FiberNet", transactionDate = "2026-11-05T12:00:00Z", currency = "ZMW", total = 510.0, category = "Utilities & Internet")
        val r3 = ReceiptRecord(status = ReceiptStatus.EXTRACTED, merchant = "Bread Cafe", transactionDate = "2026-12-10T12:00:00Z", currency = "ZMW", total = 400.0, category = "Meals & Supplies")

        val shaDup = FiAnalytics.findDuplicate(ReceiptRecord(merchant = "Other", total = 99.0), "ABC123", listOf(r1))
        assertEquals("Same photo", shaDup?.reason)

        val fuzzyDup = FiAnalytics.findDuplicate(ReceiptRecord(merchant = "bread cafe", transactionDate = "2026-12-10T15:00:00Z", total = 402.0), null, listOf(r3))
        assertEquals("Same merchant, date & total", fuzzyDup?.reason)

        val report = FiAnalytics.buildReport(listOf(r3), ReportPeriod.THIS_MONTH, null, "ZMW", now = LocalDate.of(2026, 12, 10))
        val budget = FiAnalytics.evaluateBudget(report.activeCurrencySummary, CurrencyBudget("ZMW", 1000.0, mapOf("Meals & Supplies" to 600.0)), now = LocalDate.of(2026, 12, 10))!!
        assertTrue(budget.isPaceWarning)
        assertEquals(1240.0, budget.projectedMonthEnd, 0.01)
        assertTrue(budget.categoryStatuses.first().isPaceWarning)

        val bills = FiAnalytics.detectRecurringBills(listOf(r1, r2, r3), currency = "ZMW")
        assertEquals(1, bills.size)
        assertEquals("FiberNet", bills.first().merchant)
        assertEquals(2, bills.first().occurrences)
    }

    @Test
    fun defensiveMalformedInputs() {
        assertNull(com.fi.app.sync.FiFrappeClient.parseDeviceLinkPayload(""))
        assertNull(com.fi.app.sync.FiFrappeClient.parseDeviceLinkPayload("{broken-json"))
        assertNull(com.fi.app.sync.FiFrappeClient.parseDeviceLinkPayload("tiny"))
        val parsed = FiQuickParser.parse(emptyList(), "ZMW")
        assertNull(parsed.total)
        assertTrue(com.fi.shared.FiSharedAnalytics.suggestVendors("xyz", emptyList()).isEmpty())
    }
}
