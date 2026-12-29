import Foundation
import Testing
@testable import ReceiptCore

@Suite("ReceiptCore Tests")
struct ReceiptCoreTests {
    @Test("Scaled dimensions preserve aspect ratio without upscaling")
    func scaledDimensionsBehavior() {
        let down = scaledDimensions(width: 3000, height: 4000, maxDimension: 1600)
        #expect(down.width == 1200)
        #expect(down.height == 1600)

        let small = scaledDimensions(width: 800, height: 1000, maxDimension: 1600)
        #expect(small.width == 800)
        #expect(small.height == 1000)
    }

    @Test("Receipt asset savings calculation")
    func assetSavings() {
        let asset = ReceiptAsset(
            filename: "test.jpg",
            originalBytes: 2_000_000,
            compressedBytes: 200_000,
            width: 1200,
            height: 1600
        )
        #expect(asset.bytesSaved == 1_800_000)
        #expect(asset.savingsPercentage == 90)
        #expect(asset.isWithinTargetRange == true)
    }

    @Test("MCP JSON round-trip preserves key fields")
    func jsonRoundTrip() throws {
        let original = SampleData.makeReceipts()[1]
        let jsonString = original.mcpJSONString()
        let data = try #require(jsonString.data(using: .utf8))

        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        let decoded = try decoder.decode(ReceiptRecord.self, from: data)

        #expect(decoded.id == original.id)
        #expect(decoded.merchant == original.merchant)
        #expect(decoded.total == original.total)
        #expect(decoded.lineItems.count == original.lineItems.count)
        #expect(decoded.frappeSync.remoteDocType == "Expense Request")
    }

    @Test("Analytics summarizes sample receipts accurately")
    func analyticsSummary() {
        let receipts = SampleData.makeReceipts()
        let summary = ReceiptAnalytics.summarize(receipts)

        #expect(summary.totalCount == 6)
        #expect(summary.readyForAICount == 1)
        #expect(summary.extractedCount == 3)
        #expect(summary.syncedCount == 2)
        #expect(summary.totalSpend > 0)
        #expect(summary.businessSpend > 0)
        #expect(summary.personalSpend > 0)
        #expect(summary.totalBytesSaved > 0)
        #expect(!summary.categoryTotals.isEmpty)
    }

    @Test("Filter by scope and search query")
    func filterReceipts() {
        let receipts = SampleData.makeReceipts()
        let personal = ReceiptAnalytics.filter(receipts, scope: .personal)
        #expect(personal.count == 2)

        let linear = ReceiptAnalytics.filter(receipts, query: "linear")
        #expect(linear.count == 1)
        #expect(linear.first?.merchant == "Linear Orbit Inc.")
    }

    @Test("Formatters output readable bytes and currency")
    func formatters() {
        #expect(ReceiptFormat.bytes(2_800_000) == "2.8 MB")
        #expect(ReceiptFormat.bytes(184_000) == "184 KB")
        #expect(ReceiptFormat.money(45.9, currency: "USD") == "$45.90")
    }

    @Test("Untitled receipt fallback title")
    func untitledTitle() {
        let receipt = ReceiptRecord(documentType: .invoice, merchant: "   ")
        #expect(receipt.displayTitle == "Untitled Invoice")
    }

    @Test("QuickParser extracts coffee receipt fields")
    func quickParseCoffeeReceipt() {
        let text = """
        BLUE BOTTLE ROASTERS
        21 Dec 2026
        2x Pour Over Single Origin $13.00
        1x Almond Croissant $4.10
        Subtotal $17.10
        Tax (7.6%) $1.30
        TOTAL $18.40
        THANK YOU
        """
        let parsed = ReceiptQuickParser.parse(ocrText: text)
        #expect(parsed.merchant == "Blue Bottle Roasters")
        #expect(parsed.currency == "USD")
        #expect(parsed.subtotal == 17.10)
        #expect(parsed.taxAmount == 1.30)
        #expect(parsed.total == 18.40)
        #expect(parsed.category == "Meals & Supplies")
        #expect(parsed.documentType == .receipt)
        #expect(parsed.transactionDate != nil)
    }

    @Test("QuickParser extracts SaaS invoice and ZMW currency")
    func quickParseInvoiceAndCurrency() {
        let text = """
        TAX INVOICE
        LINEAR ORBIT INC.
        INV-2041
        2026-12-19
        Plus Plan 6 seats ZMW 950.00
        VAT 152.00
        AMOUNT DUE ZMW 1,102.00
        """
        let parsed = ReceiptQuickParser.parse(ocrText: text)
        #expect(parsed.documentType == .invoice)
        #expect(parsed.merchant == "Linear Orbit Inc.")
        #expect(parsed.currency == "ZMW")
        #expect(parsed.taxAmount == 152.00)
        #expect(parsed.total == 1102.00)
        #expect(parsed.category == "Software & Tools")
    }

    @Test("SampleData uses deterministic sampleIDs and ocrText round-trips")
    func sampleIDsAndOCRTextRoundTrip() throws {
        let samples = SampleData.makeReceipts()
        #expect(samples.allSatisfy { SampleData.isSample($0.id) })

        var record = ReceiptRecord(merchant: "", ocrText: "WHOLE FOODS\nTOTAL $69.34")
        let parsed = ReceiptQuickParser.parse(ocrText: record.ocrText!)
        ReceiptQuickParser.apply(parsed, to: &record)
        #expect(record.merchant == "Whole Foods")
        #expect(record.total == 69.34)
        #expect(record.status == .readyForAI)

        let data = try #require(record.mcpJSONString().data(using: .utf8))
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        let decoded = try decoder.decode(ReceiptRecord.self, from: data)
        #expect(decoded.ocrText == record.ocrText)
    }

    @Test("Multi-currency buildReport keeps USD and ZMW strictly separated")
    func multiCurrencyReport() {
        let calendar = Calendar(identifier: .gregorian)
        let oct30 = calendar.date(from: DateComponents(year: 2026, month: 10, day: 30))!
        let dec10 = calendar.date(from: DateComponents(year: 2026, month: 12, day: 10))!
        let dec20 = calendar.date(from: DateComponents(year: 2026, month: 12, day: 20))!

        let fixtures = [
            ReceiptRecord(
                documentType: .invoice,
                scope: .personal,
                status: .extracted,
                merchant: "Bread Cafe Mukuba",
                transactionDate: oct30,
                currency: "ZMW",
                subtotal: 118.97,
                taxAmount: 19.03,
                total: 138.00,
                category: "Meals & Supplies"
            ),
            ReceiptRecord(
                documentType: .receipt,
                scope: .business,
                status: .extracted,
                merchant: "Linear",
                transactionDate: dec10,
                currency: "USD",
                subtotal: 40.00,
                taxAmount: 4.00,
                total: 44.00,
                category: "Software & Tools"
            ),
            ReceiptRecord(
                documentType: .receipt,
                scope: .personal,
                status: .extracted,
                merchant: "Blue Bottle",
                transactionDate: dec20,
                currency: "USD",
                subtotal: 10.00,
                taxAmount: 1.00,
                total: 11.00,
                category: "Meals & Supplies"
            )
        ]

        let allReport = ReceiptAnalytics.buildReport(fixtures, period: .allTime, scope: nil, currency: nil, now: dec20, calendar: calendar)
        #expect(allReport.availableCurrencies == ["USD", "ZMW"])
        #expect(allReport.activeCurrency == "USD")
        #expect(allReport.activeCurrencySummary.totalSpend == 55.00)
        #expect(allReport.activeCurrencySummary.taxTotal == 5.00)
        #expect(allReport.activeCurrencySummary.businessSpend == 44.00)
        #expect(allReport.activeCurrencySummary.personalSpend == 11.00)
        #expect(allReport.activeCurrencySummary.topMerchants.first?.merchant == "Linear")

        let zmwReport = ReceiptAnalytics.buildReport(fixtures, period: .allTime, scope: nil, currency: "ZMW", now: dec20, calendar: calendar)
        #expect(zmwReport.activeCurrency == "ZMW")
        #expect(zmwReport.activeCurrencySummary.totalSpend == 138.00)
        #expect(zmwReport.activeCurrencySummary.taxTotal == 19.03)
        #expect(zmwReport.activeCurrencySummary.personalSpend == 138.00)
        #expect(zmwReport.activeCurrencySummary.businessSpend == 0.00)
        #expect(zmwReport.activeCurrencySummary.categoryTotals.first?.count == 1)
    }

    @Test("Period filtering handles thisMonth, lastMonth, and allTime")
    func reportPeriodFiltering() {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        let now = calendar.date(from: DateComponents(year: 2026, month: 12, day: 22))!
        let nov15 = calendar.date(from: DateComponents(year: 2026, month: 11, day: 15))!
        let dec05 = calendar.date(from: DateComponents(year: 2026, month: 12, day: 5))!
        let oct30 = calendar.date(from: DateComponents(year: 2026, month: 10, day: 30))!

        let fixtures = [
            ReceiptRecord(status: .extracted, merchant: "Oct", transactionDate: oct30, currency: "ZMW", total: 100),
            ReceiptRecord(status: .extracted, merchant: "Nov", transactionDate: nov15, currency: "USD", total: 50),
            ReceiptRecord(status: .extracted, merchant: "Dec", transactionDate: dec05, currency: "USD", total: 25)
        ]

        let thisMonth = ReceiptAnalytics.filterForReport(fixtures, period: .thisMonth, now: now, calendar: calendar)
        #expect(thisMonth.map(\.merchant) == ["Dec"])

        let lastMonth = ReceiptAnalytics.filterForReport(fixtures, period: .lastMonth, now: now, calendar: calendar)
        #expect(lastMonth.map(\.merchant) == ["Nov"])

        let all = ReceiptAnalytics.filterForReport(fixtures, period: .allTime, now: now, calendar: calendar)
        #expect(all.count == 3)
    }

    @Test("ReceiptExporter escapes CSV properly and emits decodable report JSON")
    func exporterCSVAndJSON() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        let date = calendar.date(from: DateComponents(year: 2026, month: 10, day: 30, hour: 12))!
        let rec = ReceiptRecord(
            documentType: .invoice,
            scope: .personal,
            status: .extracted,
            merchant: "Cafe, \"Mukuba\"",
            transactionDate: date,
            currency: "ZMW",
            subtotal: 118.97,
            taxAmount: 19.03,
            total: 138.00,
            category: "Meals & Supplies",
            paymentMethod: "Cash",
            notes: "Line 1\nLine 2",
            lineItems: [LineItem(description: "Espresso", quantity: 2, unitPrice: 32, amount: 64)],
            frappeSync: FrappeSyncMeta(remoteDocType: "Fi Receipt", remoteName: "FI-RCPT-2026-00001", syncedAt: date)
        )

        let csv = ReceiptExporter.csv(for: [rec])
        #expect(csv.hasPrefix("id,remote_name,date,type,scope,status,merchant,category,currency,subtotal,tax,total,payment_method,line_items_count,compressed_bytes,notes\n"))
        #expect(csv.contains("\"Cafe, \"\"Mukuba\"\"\""))
        #expect(csv.contains("\"Line 1\nLine 2\""))
        #expect(csv.contains(",2026-10-30,invoice,personal,extracted,"))
        #expect(csv.contains(",ZMW,118.97,19.03,138.00,Cash,1,"))

        let report = ReceiptAnalytics.buildReport([rec], period: .allTime, now: date, calendar: calendar)
        let jsonStr = ReceiptExporter.reportJSON(report: report, receipts: [rec], generatedAt: date)
        let data = try #require(jsonStr.data(using: .utf8))
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        let decoded = try decoder.decode(ExportedReceiptReportBundle.self, from: data)
        #expect(decoded.report.activeCurrency == "ZMW")
        #expect(decoded.report.activeCurrencySummary.totalSpend == 138.00)
        #expect(decoded.receipts.count == 1)
    }

    @Test("Coordinate-sorted OCR reconstructs rows, checks math, and scores quality")
    func ocrBoxesMathAndQuality() {
        let boxes = [
            RecognizedTextBox(text: "K50.00", minX: 0.72, minY: 0.30, maxX: 0.94, maxY: 0.34, confidence: 0.95),
            RecognizedTextBox(text: "Double Espresso", minX: 0.05, minY: 0.305, maxX: 0.45, maxY: 0.342, confidence: 0.94),
            RecognizedTextBox(text: "BREAD CAFE MUKUBA", minX: 0.15, minY: 0.05, maxX: 0.85, maxY: 0.10, confidence: 0.98),
            RecognizedTextBox(text: "2026-10-30", minX: 0.05, minY: 0.15, maxX: 0.35, maxY: 0.19, confidence: 0.92),
            RecognizedTextBox(text: "Subtotal K118.97", minX: 0.05, minY: 0.50, maxX: 0.90, maxY: 0.54, confidence: 0.96),
            RecognizedTextBox(text: "VAT K19.03", minX: 0.05, minY: 0.56, maxX: 0.90, maxY: 0.60, confidence: 0.95),
            RecognizedTextBox(text: "TOTAL K138.00", minX: 0.05, minY: 0.62, maxX: 0.90, maxY: 0.66, confidence: 0.98)
        ]
        let parsedGood = ReceiptQuickParser.parse(boxes: boxes, fallbackCurrency: "ZMW")
        #expect(parsedGood.cleanedTranscript.contains("Double Espresso   K50.00"))
        #expect(parsedGood.mathVerified == true)
        #expect(parsedGood.isGoodQuality == true)
        #expect(parsedGood.total == 138.00)

        let parsedPoor = ReceiptQuickParser.parse(ocrText: "blry", ocrConfidence: 0.25, fallbackCurrency: "ZMW")
        #expect(parsedPoor.mathVerified == false)
        #expect(parsedPoor.isGoodQuality == false)
    }

    @Test("QR invite parsing and backward-compatible FrappeSession decoding")
    func qrPayloadAndSessionCompat() throws {
        let qr = FrappeClient.parseDeviceLinkPayload("fi://link?site=https%3A%2F%2Ffi.bantoo.app&code=abc123456789")
        #expect(qr?.siteURL == "https://fi.bantoo.app")
        #expect(qr?.code == "abc123456789")

        let legacyJSON = """
        {"siteURL":"https://fi.bantoo.app","user":"a@b.com","fullName":"A","apiKey":"k","apiSecret":"s"}
        """.data(using: .utf8)!
        let decoded = try JSONDecoder().decode(FrappeSession.self, from: legacyJSON)
        #expect(decoded.displayCompanyName == "Bantoo")
        #expect(decoded.defaultCurrency == "ZMW")
        #expect(decoded.accountID == "https://fi.bantoo.app|a@b.com")
        #expect(ReceiptStatus.readyForAI.displayName == "Needs review")
        #expect(ReceiptStatus.extracted.displayName == "Verified")
        #expect(decoded.workspaceStage == .pilot)
        #expect(!decoded.categories.isEmpty)
    }

    @Test("Handwritten detection, uncertainty flags, and learned vendor rules")
    func handwrittenAndVendorRuleLearning() {
        let lowConf = ReceiptQuickParser.parse(
            ocrText: "Joe Garage\nCash\nK85.00",
            ocrConfidence: 0.48,
            fallbackCurrency: "ZMW"
        )
        #expect(lowConf.isHandwritten == true)
        #expect(lowConf.uncertainFields.contains("handwritten"))

        let original = ReceiptRecord(merchant: "Joe Garage", currency: "ZMW", category: "Uncategorized")
        var corrected = original
        corrected.merchant = "Joe's Auto Service"
        corrected.category = "Transport & Travel"
        corrected.scope = .business
        let rules = ReceiptQuickParser.learnRule(original: original, corrected: corrected, existingRules: [])
        #expect(rules.count == 1)

        let nextScan = ReceiptQuickParser.parse(
            ocrText: "Joe Garage\nOil change K120.00\nTOTAL K120.00",
            ocrConfidence: 0.85,
            fallbackCurrency: "ZMW",
            vendorRules: rules
        )
        #expect(nextScan.merchant == "Joe's Auto Service")
        #expect(nextScan.category == "Transport & Travel")
        #expect(nextScan.scope == .business)
        #expect(nextScan.matchedVendorRule != nil)
    }

    @Test("Budget evaluation and price comparison from photo")
    func budgetsAndPriceComparison() {
        let now = Date()
        let r1 = ReceiptRecord(
            status: .extracted,
            merchant: "Shoprite",
            transactionDate: now.addingTimeInterval(-86400),
            currency: "ZMW",
            total: 19.00,
            category: "Groceries",
            lineItems: [LineItem(description: "Water 500ml", quantity: 2, unitPrice: 9.50, amount: 19.00)]
        )
        let r2 = ReceiptRecord(
            status: .extracted,
            merchant: "Bread Cafe",
            transactionDate: now,
            currency: "ZMW",
            total: 24.00,
            category: "Meals & Supplies",
            lineItems: [LineItem(description: "Water 500ml", quantity: 2, unitPrice: 12.00, amount: 24.00)]
        )

        let report = ReceiptAnalytics.buildReport([r1, r2], period: .allTime, currency: "ZMW", now: now)
        let budget = CurrencyBudget(currency: "ZMW", monthlyLimit: 40.0, categoryLimits: ["Groceries": 25.0])
        let status = ReceiptAnalytics.evaluateBudget(summary: report.activeCurrencySummary, budget: budget)
        #expect(status?.isOverBudget == true)
        #expect(status?.spent == 43.0)
        #expect(status?.categoryStatuses.first?.category == "Groceries")

        let catalog = ReceiptAnalytics.buildPriceCatalog(from: [r1, r2], currency: "ZMW")
        #expect(catalog.count == 1)
        #expect(catalog[0].lowestMerchant == "Shoprite")
        #expect(catalog[0].lowestUnitPrice == 9.50)

        let scanned = ReceiptQuickParser.parse(ocrText: "Water 500ml K11.40", fallbackCurrency: "ZMW")
        let matches = ReceiptAnalytics.compareScannedPhoto(parsed: scanned, catalog: catalog, currency: "ZMW")
        #expect(matches.count == 1)
        #expect(matches[0].historical?.lowestMerchant == "Shoprite")
        #expect(matches[0].deltaPercent == 20.0)
    }

    @Test("Duplicate detection, budget pace warnings, and recurring bills")
    func duplicatePaceAndRecurring() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!
        let d1 = cal.date(from: DateComponents(year: 2026, month: 10, day: 5, hour: 12))!
        let d2 = cal.date(from: DateComponents(year: 2026, month: 11, day: 5, hour: 12))!
        let dNow = cal.date(from: DateComponents(year: 2026, month: 12, day: 10, hour: 12))!

        let a1 = ReceiptAsset(filename: "a.jpg", mimeType: "image/jpeg", originalBytes: 100, compressedBytes: 50, width: 10, height: 10, filter: .documentBW, sha256: "abc123")
        let r1 = ReceiptRecord(status: .extracted, merchant: "FiberNet", transactionDate: d1, currency: "ZMW", total: 500.0, category: "Utilities & Internet", asset: a1)
        let r2 = ReceiptRecord(status: .extracted, merchant: "FiberNet", transactionDate: d2, currency: "ZMW", total: 510.0, category: "Utilities & Internet")
        let r3 = ReceiptRecord(status: .extracted, merchant: "Bread Cafe", transactionDate: dNow, currency: "ZMW", total: 400.0, category: "Meals & Supplies")

        // Exact SHA-256 duplicate
        let dupSha = ReceiptRecord(merchant: "Other", transactionDate: dNow, currency: "ZMW", total: 99.0)
        #expect(ReceiptAnalytics.findDuplicate(candidate: dupSha, imageSha256: "ABC123", existing: [r1], calendar: cal)?.reason == "Same photo")

        // Merchant + same day + total within ±1%
        let dupFuzzy = ReceiptRecord(merchant: "bread cafe", transactionDate: dNow, currency: "ZMW", total: 402.0)
        #expect(ReceiptAnalytics.findDuplicate(candidate: dupFuzzy, existing: [r3], calendar: cal)?.reason == "Same merchant, date & total")

        // Non-duplicate (5% off)
        let notDup = ReceiptRecord(merchant: "bread cafe", transactionDate: dNow, currency: "ZMW", total: 425.0)
        #expect(ReceiptAnalytics.findDuplicate(candidate: notDup, existing: [r3], calendar: cal) == nil)

        // Pace warning on day 10 (400 / 10 * 31 = 1240 > 1000)
        let report = ReceiptAnalytics.buildReport([r3], period: .thisMonth, currency: "ZMW", now: dNow, calendar: cal)
        let status = ReceiptAnalytics.evaluateBudget(
            summary: report.activeCurrencySummary,
            budget: CurrencyBudget(currency: "ZMW", monthlyLimit: 1000.0, categoryLimits: ["Meals & Supplies": 600.0]),
            now: dNow,
            calendar: cal
        )
        #expect(status?.isPaceWarning == true)
        #expect(status?.projectedMonthEnd == 1240.0)
        #expect(status?.categoryStatuses.first?.isPaceWarning == true)

        // Recurring bill detected across Oct & Nov
        let bills = ReceiptAnalytics.detectRecurringBills(from: [r1, r2, r3], currency: "ZMW", calendar: cal)
        #expect(bills.count == 1)
        #expect(bills[0].merchant == "FiberNet")
        #expect(bills[0].occurrences == 2)
    }

    @Test("Country tax presets extract TPIN / KRA PIN and validate VAT")
    func taxPresetsAndTpin() {
        #expect(TaxCountryPreset.zm.extractTaxId(from: "Lusaka Pharmacy\nTPIN: 1001234567\nTotal K116.00") == "1001234567")
        #expect(TaxCountryPreset.ke.extractTaxId(from: "Nairobi Mart\nKRA PIN: P051234567A") == "P051234567A")
        #expect(TaxCountryPreset.zm.validateTax(subtotal: 100, tax: 16, total: 116) == true)
        #expect(TaxCountryPreset.zm.validateTax(subtotal: 100, tax: 5, total: 105) == false)
    }

    @Test("Version comparison and What's New entries")
    func versionComparisonAndWhatsNew() {
        #expect(FiAppInfo.isNewerVersion("0.7.4", than: "0.7.3") == true)
        #expect(FiAppInfo.isNewerVersion("0.8.0", than: "0.7.9") == true)
        #expect(FiAppInfo.isNewerVersion("0.7.3", than: "0.7.3") == false)
        #expect(FiAppInfo.isNewerVersion("0.7.2", than: "0.7.3") == false)
        #expect(!FiAppInfo.whatsNew.isEmpty)
        #expect(ReceiptAnalytics.suggestVendors(query: "lup", merchants: ["Lupharm Pharmacy", "Bread Cafe", "lupharm pharmacy"]) == ["Lupharm Pharmacy"])
    }

    @Test("Defensive handling for malformed QR, empty OCR and invalid inputs")
    func defensiveMalformedInputs() {
        #expect(FrappeClient.parseDeviceLinkPayload("", fallbackSiteURL: "https://fi.bantoo.app") == nil)
        #expect(FrappeClient.parseDeviceLinkPayload("{not-valid-json", fallbackSiteURL: "https://fi.bantoo.app") == nil)
        #expect(FrappeClient.parseDeviceLinkPayload("short", fallbackSiteURL: "https://fi.bantoo.app") == nil)
        let parsed = ReceiptQuickParser.parse(boxes: [], fallbackCurrency: "ZMW")
        #expect(parsed.total == nil)
        #expect(TaxCountryPreset.zm.extractTaxId(from: "") == nil)
        #expect(ReceiptAnalytics.suggestVendors(query: "xyz", merchants: []) == [])
    }
}
