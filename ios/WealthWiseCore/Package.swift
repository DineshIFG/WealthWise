// swift-tools-version:5.9
import PackageDescription

let package = Package(
    name: "WealthWiseCore",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [.library(name: "WealthWiseCore", targets: ["WealthWiseCore"])],
    targets: [
        .target(name: "WealthWiseCore"),
        .testTarget(
            name: "WealthWiseCoreTests",
            dependencies: ["WealthWiseCore"],
            resources: [.copy("Resources/sample-transactions.csv")]
        ),
    ]
)
