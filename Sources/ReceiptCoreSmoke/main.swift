import Foundation
import ReceiptCore

func check(_ condition: @autoclosure () -> Bool, _ message: String) {
    if !condition() {
        print("FAIL: \(message)")
        exit(1)
    }
    print("PASS: \(message)")
}

print("=== ReceiptCore Live Android Smoke Test ===")

// 1. Sample data & analytics
let receipts = SampleData.makeReceipts()
let summary = ReceiptAnalytics.summarize(receipts)
check(summary.totalCount == 6, "Loaded \(summary.totalCount) sample receipts")
check(summary.readyForAICount == 1, "readyForAICount == \(summary.readyForAICount)")
check(summary.extractedCount == 3, "extractedCount == \(summary.extractedCount)")
check(summary.syncedCount == 2, "syncedCount == \(summary.syncedCount)")
check(summary.totalBytesSaved > 0, "Storage saved = \(ReceiptFormat.bytes(summary.totalBytesSaved)) (-\(summary.averageSavingsPercent)%)")
check(summary.totalSpend > 0, "Total spend = \(ReceiptFormat.money(summary.totalSpend, currency: "USD"))")

// 2. Filtering
let personal = ReceiptAnalytics.filter(receipts, scope: .personal)
let linear = ReceiptAnalytics.filter(receipts, query: "linear")
check(personal.count == 2, "Personal filter returned \(personal.count) receipts")
check(linear.first?.merchant == "Linear Orbit Inc.", "Query filter matched Linear Orbit Inc.")

// 3. Scaled dimensions
let scaled = scaledDimensions(width: 3000, height: 4000, maxDimension: 1600)
check(scaled.width == 1200 && scaled.height == 1600, "scaledDimensions(3000x4000, max:1600) -> \(scaled.width)x\(scaled.height)")

// 4. ISO-8601 MCP JSON round-trip
let target = receipts[1]
let jsonString = target.mcpJSONString()
let jsonData = jsonString.data(using: .utf8)!
let decoder = JSONDecoder()
decoder.dateDecodingStrategy = .iso8601
let decoded = try decoder.decode(ReceiptRecord.self, from: jsonData)
check(decoded.id == target.id && decoded.merchant == target.merchant && decoded.total == target.total,
      "MCP JSON round-trip preserved \(decoded.merchant) (\(ReceiptFormat.money(decoded.total ?? 0, currency: decoded.currency)))")

// 5. Formatters (including DateFormatter on Android)
let shortDate = ReceiptFormat.shortDate(target.transactionDate)
check(!shortDate.isEmpty, "DateFormatter.shortDate -> '\(shortDate)'")
check(ReceiptFormat.bytes(2_800_000) == "2.8 MB", "ReceiptFormat.bytes(2_800_000) == 2.8 MB")
check(ReceiptFormat.bytes(184_000) == "184 KB", "ReceiptFormat.bytes(184_000) == 184 KB")

print("=== ALL CHECKS PASSED ON ANDROID ===")
