// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "ReceiptCoreBridge",
    platforms: [
        .macOS(.v15),
        .iOS(.v17)
    ],
    products: [
        .library(
            name: "ReceiptCoreBridge",
            type: .dynamic,
            targets: ["ReceiptCoreBridge"]
        )
    ],
    dependencies: [
        .package(name: "Fi", path: "../.."),
        .package(url: "https://github.com/swiftlang/swift-java", from: "0.7.0")
    ],
    targets: [
        .target(
            name: "ReceiptCoreBridge",
            dependencies: [
                .product(name: "ReceiptCore", package: "Fi"),
                .product(name: "SwiftJava", package: "swift-java")
            ],
            plugins: [
                .plugin(name: "JExtractSwiftPlugin", package: "swift-java")
            ]
        )
    ]
)
