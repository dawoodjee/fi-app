package com.fi.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FiSharedCoreTest {
    @Test
    fun formatAndDuplicateDetection() {
        assertEquals("K1,234.50", FiSharedFormat.money(1234.5, "ZMW"))
        assertEquals("$49.99", FiSharedFormat.money(49.99, "USD"))

        val r1 = SharedReceiptInput("1", "FiberNet", "Utilities & Internet", "ZMW", "business", 500.0, 68.97, "2026-10-05T10:00:00Z", sha256 = "abc123")
        val dupSha = SharedReceiptInput("2", "Other", "Other", "ZMW", "business", 99.0, 0.0, "2026-12-01T10:00:00Z", sha256 = "ABC123")
        assertEquals("Same photo", FiSharedAnalytics.findDuplicate(dupSha, listOf(r1))?.reason)

        val dupFuzzy = SharedReceiptInput("3", "fibernet", "Utilities & Internet", "ZMW", "business", 503.0, 0.0, "2026-10-05T16:00:00Z")
        assertEquals("Same merchant, date & total", FiSharedAnalytics.findDuplicate(dupFuzzy, listOf(r1))?.reason)

        val notDup = SharedReceiptInput("4", "fibernet", "Utilities & Internet", "ZMW", "business", 530.0, 0.0, "2026-10-05T16:00:00Z")
        assertNull(FiSharedAnalytics.findDuplicate(notDup, listOf(r1)))
    }

    @Test
    fun paceRecurringAccountingAndQr() {
        val pace = FiSharedAnalytics.computeBudgetPace(400.0, 1000.0, dayOfMonth = 10, daysInMonth = 31, currency = "ZMW")
        assertTrue(pace.isPaceWarning)
        assertEquals(1240.0, pace.projectedMonthEnd)
        assertNotNull(pace.paceMessage)

        val r1 = SharedReceiptInput("1", "Cloud Co", "Software & Tools", "USD", "business", 45.0, 0.0, "2026-10-05", remoteName = "FI-1")
        val r2 = SharedReceiptInput("2", "Cloud Co", "Software & Tools", "USD", "business", 47.0, 0.0, "2026-11-05", remoteName = "FI-2")
        val bills = FiSharedAnalytics.detectRecurringBills(listOf(r1, r2), "USD")
        assertEquals(1, bills.size)
        assertEquals("2026-12-06", bills.first().nextExpectedDateIso)

        val piCsv = FiSharedAccounting.buildErpNextCsv(listOf(r1), "Purchase Invoice")
        assertTrue(piCsv.contains("fi_receipt,supplier,posting_date"))
        assertTrue(piCsv.contains("Cloud Co"))

        val ecCsv = FiSharedAccounting.buildErpNextCsv(listOf(r1), "Expense Claim")
        assertTrue(ecCsv.contains("expense_type"))

        val svg = QrSvg.encodeToSvg("fi://link?site=https%3A%2F%2Ffi.bantoo.app&code=abc123456789012345678901")
        assertTrue(svg.startsWith("<svg") && svg.contains("path d=\"M"))

        val reimb = SharedUserReimbursement("ada@co.com", "Ada", "ZMW", 100.0, 500.0, 200.0, monthlyCap = 600.0)
        assertTrue(reimb.isOverCap)
        val reimbCsv = FiSharedAccounting.buildReimbursementCsv(listOf(reimb))
        assertTrue(reimbCsv.contains("ada@co.com"))
        assertTrue(reimbCsv.contains(",yes"))

        assertEquals("1001234567", FiSharedTax.extractTaxId("Lusaka Shop\nTPIN: 1001234567\nTotal K116.00", TaxPreset.ZM))
        assertEquals("P051234567A", FiSharedTax.extractTaxId("KRA PIN: P051234567A", TaxPreset.KE))
        assertTrue(FiSharedTax.validateTaxAmount(100.0, 16.0, 116.0, TaxPreset.ZM))

        assertTrue(FiSharedInfo.isNewerVersion("0.7.4", "0.7.3"))
        assertTrue(FiSharedInfo.isNewerVersion("0.8.0", "0.7.9"))
        assertTrue(!FiSharedInfo.isNewerVersion("0.7.3", "0.7.3"))
        assertTrue(!FiSharedInfo.isNewerVersion("0.7.2", "0.7.3"))
        assertTrue(FiSharedInfo.whatsNew.isNotEmpty())

        val suggestions = FiSharedAnalytics.suggestVendors(
            "lup",
            listOf("Lupharm Pharmacy", "Bread Cafe", "lupharm pharmacy", "Lusaka Mart")
        )
        assertEquals(listOf("Lupharm Pharmacy"), suggestions)
    }
}
