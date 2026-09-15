// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "HybrxHealth",
    platforms: [.iOS(.v15)],
    products: [.library(name: "HybrxHealth", targets: ["HybrxHealth"])],
    dependencies: [
        .package(url: "https://github.com/ionic-team/capacitor-swift-pm.git", exact: "8.5.2")
    ],
    targets: [.target(name: "HybrxHealth", dependencies: [
        .product(name: "Capacitor", package: "capacitor-swift-pm"),
        .product(name: "Cordova", package: "capacitor-swift-pm")
    ], path: "ios/Sources/HybrxHealth")]
)
