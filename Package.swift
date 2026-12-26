// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "Fi",
    platforms: [
        .iOS(.v17),
        .macOS(.v14)
    ],
    products: [
        .library(
            name: "ReceiptCore",
            targets: ["ReceiptCore"]
        ),
        .executable(
            name: "ReceiptCoreSmoke",
            targets: ["ReceiptCoreSmoke"]
        )
    ],
    targets: [
        .target(
            name: "ReceiptCore",
            path: "Sources/ReceiptCore"
        ),
        .executableTarget(
            name: "ReceiptCoreSmoke",
            dependencies: ["ReceiptCore"],
            path: "Sources/ReceiptCoreSmoke"
        ),
        .testTarget(
            name: "ReceiptCoreTests",
            dependencies: ["ReceiptCore"],
            path: "Tests/ReceiptCoreTests"
        )
    ]
)
