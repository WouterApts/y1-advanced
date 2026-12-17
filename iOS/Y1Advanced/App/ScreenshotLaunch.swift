#if DEBUG
import Foundation

/// Debug builds only: `-screenshotScreen <name>` at launch opens one screen, so CI can check that it opens without a
/// crash and take a screenshot of it without tapping through the app. See `.github/workflows/ios.yml`.
@MainActor
enum ScreenshotLaunch {
    /// The screens CI opens, in the order it opens them.
    static let screens = ["home", "drills", "trainings", "history", "settings", "appearance", "editor", "dynamic-editor",
                          "quick-shot", "session", "calibration", "connect", "support", "about", "tags"]

    /// The screen named on the command line. Launch arguments such as `-screenshotScreen drills` land in UserDefaults.
    static var requested: String? { UserDefaults.standard.string(forKey: "screenshotScreen") }

    static func open(_ name: String, _ app: AppNavigation) {
        let store = app.store
        switch name {
        case "home": break
        case "drills": app.library()
        case "trainings": app.navigateFromHome(.trainings())
        case "history":
            store.showSampleHistory(true)
            app.navigateFromHome(.history)
        case "settings": app.navigateFromHome(.settings)
        case "appearance": app.navigateFromHome(.appearance)
        case "quick-shot": app.navigateFromHome(.custom(drillId: CUSTOM_ID))
        case "editor": app.draft(dynamic: false)
        case "dynamic-editor": app.draft(dynamic: true)
        case "session":
            // A built-in drill in Preview: it needs no Y1.
            if let preset = store.presets.first {
                app.openSession(app.request(nil, presetId: preset.id, seed: 1), live: false)
            }
        case "calibration": app.navigateFromHome(.calibration())
        case "connect": app.connect()
        case "support": app.dialog = .support
        case "about": app.navigateFromHome(.about)
        case "tags": app.navigateFromHome(.tags)
        default: print("ScreenshotLaunch: unknown screen \(name)")
        }
        print("ScreenshotLaunch: opened \(name)")
    }
}
#endif
