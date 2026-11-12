// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "MyonoHealth",
    platforms: [.iOS(.v15)],
    products: [.library(name: "MyonoHealth", targets: ["MyonoHealth"])],
    dependencies: [
        .package(url: "https://github.com/ionic-team/capacitor-swift-pm.git", from: "8.5.2")
    ],
    targets: [.target(name: "MyonoHealth", dependencies: [
        .product(name: "Capacitor", package: "capacitor-swift-pm"),
        .product(name: "Cordova", package: "capacitor-swift-pm")
    ], path: "ios/Sources/MyonoHealth")]
)
