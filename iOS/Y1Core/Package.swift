// swift-tools-version: 6.0
import PackageDescription

// The app's logic without UI: drills, the flight model, the Y1 packet and the session clock.
// It builds on Linux too, so `swift test` runs there.
let package = Package(
    name: "Y1Core",
    platforms: [.iOS(.v18), .macOS(.v14)],
    products: [.library(name: "Y1Core", targets: ["Y1Core"])],
    targets: [
        .target(name: "Y1Core", resources: [.copy("Resources/y1_presets.json"), .copy("Resources/y1_advanced_drills.json"),
                                          .copy("Resources/y1_padel_advanced_drills.json"), .copy("Resources/y1_pickleball_advanced_drills.json"),
                                          .copy("Resources/y1_legacy_drills.json"), .copy("Resources/licenses")]),
        .testTarget(name: "Y1CoreTests", dependencies: ["Y1Core"], resources: [.copy("Resources/neo-shot-settings.tsv")]),
    ]
)
