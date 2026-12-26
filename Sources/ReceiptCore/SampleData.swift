import Foundation

/// Realistic sample receipts for the UI/UX preview and unit tests.
/// Uses deterministic UUIDs so demo fixtures can be cleanly identified and cleared on both Apple and Android.
public enum SampleData {
    public static let sampleIDs: Set<UUID> = [
        UUID(uuidString: "00000000-0000-0000-0000-000000000001")!,
        UUID(uuidString: "00000000-0000-0000-0000-000000000002")!,
        UUID(uuidString: "00000000-0000-0000-0000-000000000003")!,
        UUID(uuidString: "00000000-0000-0000-0000-000000000004")!,
        UUID(uuidString: "00000000-0000-0000-0000-000000000005")!,
        UUID(uuidString: "00000000-0000-0000-0000-000000000006")!
    ]

    public static func isSample(_ id: UUID) -> Bool {
        sampleIDs.contains(id)
    }

    public static func makeReceipts(referenceDate: Date = Date()) -> [ReceiptRecord] {
        let cal = Calendar.current
        func daysAgo(_ days: Int) -> Date {
            cal.date(byAdding: .day, value: -days, to: referenceDate) ?? referenceDate
        }

        return [
            ReceiptRecord(
                id: UUID(uuidString: "00000000-0000-0000-0000-000000000001")!,
                documentType: .receipt,
                scope: .business,
                status: .readyForAI,
                merchant: "",
                transactionDate: referenceDate,
                currency: "USD",
                subtotal: nil,
                taxAmount: nil,
                total: nil,
                category: "Uncategorized",
                paymentMethod: "Corporate Card",
                notes: "Team coffee run after sprint review",
                lineItems: [],
                asset: ReceiptAsset(
                    filename: "receipt_20261221_001.jpg",
                    mimeType: "image/jpeg",
                    originalBytes: 3_140_000,
                    compressedBytes: 184_000,
                    width: 1200,
                    height: 1600,
                    filter: .documentBW,
                    sha256: "a4f8c2d910be7743"
                ),
                createdAt: referenceDate
            ),
            ReceiptRecord(
                id: UUID(uuidString: "00000000-0000-0000-0000-000000000002")!,
                documentType: .invoice,
                scope: .business,
                status: .extracted,
                merchant: "Linear Orbit Inc.",
                transactionDate: daysAgo(2),
                currency: "USD",
                subtotal: 48.00,
                taxAmount: 0.00,
                total: 48.00,
                category: "Software & Tools",
                paymentMethod: "Visa ••4242",
                notes: "Monthly workspace subscription",
                lineItems: [
                    LineItem(description: "Plus Plan — 6 seats", quantity: 6, unitPrice: 8.00, amount: 48.00)
                ],
                asset: ReceiptAsset(
                    filename: "invoice_20261219_linear.jpg",
                    mimeType: "image/jpeg",
                    originalBytes: 1_920_000,
                    compressedBytes: 142_000,
                    width: 1240,
                    height: 1600,
                    filter: .documentBW,
                    sha256: "b912e4f0a13d8821"
                ),
                createdAt: daysAgo(2)
            ),
            ReceiptRecord(
                id: UUID(uuidString: "00000000-0000-0000-0000-000000000003")!,
                documentType: .receipt,
                scope: .personal,
                status: .extracted,
                merchant: "Whole Foods Market",
                transactionDate: daysAgo(4),
                currency: "USD",
                subtotal: 64.20,
                taxAmount: 5.14,
                total: 69.34,
                category: "Groceries",
                paymentMethod: "Apple Pay",
                notes: "Weekly essentials",
                lineItems: [
                    LineItem(description: "Organic Oats 1kg", quantity: 1, unitPrice: 7.50),
                    LineItem(description: "Sparkling Water 12pk", quantity: 2, unitPrice: 6.50),
                    LineItem(description: "Fresh Produce Bundle", quantity: 1, unitPrice: 28.70),
                    LineItem(description: "Olive Oil 500ml", quantity: 1, unitPrice: 15.00)
                ],
                asset: ReceiptAsset(
                    filename: "receipt_20261217_wfm.jpg",
                    mimeType: "image/jpeg",
                    originalBytes: 2_840_000,
                    compressedBytes: 196_000,
                    width: 1120,
                    height: 1600,
                    filter: .enhanced,
                    sha256: "c7d01f98e2ab4510"
                ),
                createdAt: daysAgo(4)
            ),
            ReceiptRecord(
                id: UUID(uuidString: "00000000-0000-0000-0000-000000000004")!,
                documentType: .receipt,
                scope: .business,
                status: .synced,
                merchant: "Uber Business",
                transactionDate: daysAgo(6),
                currency: "USD",
                subtotal: 29.50,
                taxAmount: 2.36,
                total: 31.86,
                category: "Transport & Travel",
                paymentMethod: "Corporate Card",
                notes: "Airport transfer",
                lineItems: [
                    LineItem(description: "Comfort ride — Downtown to Airport", quantity: 1, unitPrice: 29.50)
                ],
                asset: ReceiptAsset(
                    filename: "receipt_20261215_uber.jpg",
                    mimeType: "image/jpeg",
                    originalBytes: 2_150_000,
                    compressedBytes: 158_000,
                    width: 1080,
                    height: 1600,
                    filter: .documentBW,
                    sha256: "d3e98120c4fa9902"
                ),
                frappeSync: FrappeSyncMeta(
                    remoteDocType: "Expense Request",
                    remoteName: "EXP-2026-00412",
                    syncedAt: daysAgo(5)
                ),
                createdAt: daysAgo(6)
            ),
            ReceiptRecord(
                id: UUID(uuidString: "00000000-0000-0000-0000-000000000005")!,
                documentType: .invoice,
                scope: .business,
                status: .extracted,
                merchant: "Blue Bottle Roasters",
                transactionDate: daysAgo(8),
                currency: "USD",
                subtotal: 34.00,
                taxAmount: 2.72,
                total: 36.72,
                category: "Meals & Supplies",
                paymentMethod: "Corporate Card",
                notes: "Client kickoff meeting",
                lineItems: [
                    LineItem(description: "Pour Over Coffee", quantity: 3, unitPrice: 6.50),
                    LineItem(description: "Almond Croissant", quantity: 3, unitPrice: 4.83, amount: 14.50)
                ],
                asset: ReceiptAsset(
                    filename: "receipt_20261213_coffee.jpg",
                    mimeType: "image/jpeg",
                    originalBytes: 2_610_000,
                    compressedBytes: 171_000,
                    width: 1180,
                    height: 1600,
                    filter: .documentBW,
                    sha256: "e8a10bc29f4d7761"
                ),
                createdAt: daysAgo(8)
            ),
            ReceiptRecord(
                id: UUID(uuidString: "00000000-0000-0000-0000-000000000006")!,
                documentType: .receipt,
                scope: .personal,
                status: .synced,
                merchant: "City Fiber Internet",
                transactionDate: daysAgo(11),
                currency: "USD",
                subtotal: 79.00,
                taxAmount: 0.00,
                total: 79.00,
                category: "Utilities & Internet",
                paymentMethod: "Bank Transfer",
                notes: "Home fiber monthly bill",
                lineItems: [
                    LineItem(description: "Gigabit Plan — Dec 2026", quantity: 1, unitPrice: 79.00)
                ],
                asset: ReceiptAsset(
                    filename: "invoice_20261210_fiber.jpg",
                    mimeType: "image/jpeg",
                    originalBytes: 1_480_000,
                    compressedBytes: 124_000,
                    width: 1240,
                    height: 1600,
                    filter: .documentBW,
                    sha256: "f0129ab84c7e1123"
                ),
                frappeSync: FrappeSyncMeta(
                    remoteDocType: "Flex Entry",
                    remoteName: "FLX-2026-00881",
                    syncedAt: daysAgo(10)
                ),
                createdAt: daysAgo(11)
            )
        ]
    }
}
