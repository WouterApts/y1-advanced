#if DEBUG
import Foundation

/// Debug builds only: `-screenshotScreen <name>` at launch opens one screen, so CI can check that it opens without a
/// crash and take a screenshot of it without tapping through the app. See `.github/workflows/ios.yml`.
@MainActor
enum ScreenshotLaunch {
    /// The screens CI opens, in the order it opens them.
    static let screens = ["welcome", "home", "drills", "trainings", "history", "settings", "appearance", "editor", "dynamic-editor",
                          "quick-shot", "session", "calibration", "connect", "support", "about", "tags",
                          "tennis-depth", "padel-basics", "padel-advanced", "pickleball-home", "pickleball-settings",
                          "pickleball-basics", "pickleball-advanced", "pickleball-preview", "pickleball-editor", "pickleball-calibration",
                          "pickleball-calibrate-prompt", "machine-mismatch",
                          "home-long-name", "home-longest-name", "padel-home-long-name"]

    /// The screen named on the command line. Launch arguments such as `-screenshotScreen drills` land in UserDefaults.
    static var requested: String? { UserDefaults.standard.string(forKey: "screenshotScreen") }

    static func open(_ name: String, _ app: AppNavigation) {
        let store = app.store
        if name != "welcome" {
            store.chooseSport(name.hasPrefix("padel-") ? .Padel : (name.hasPrefix("pickleball-") ? .Pickleball : .Tennis))
            store.advanceWelcome(.Done)
        }
        switch name {
        case "welcome", "home", "pickleball-home": break
        // Names that come close to the court on Home.
        case "home-long-name": store.select("adv-inside-out")
        case "home-longest-name": store.select("adv-approach-bh")
        case "padel-home-long-name": store.select("padel-adv-bandeja")
        case "drills": app.library()
        case "trainings": app.navigateFromHome(.trainings())
        case "history":
            store.showSampleHistory(true)
            app.navigateFromHome(.history)
        case "settings", "pickleball-settings": app.navigateFromHome(.settings)
        case "appearance": app.navigateFromHome(.appearance)
        case "quick-shot": app.navigateFromHome(.custom(drillId: CUSTOM_ID))
        case "editor", "pickleball-editor": app.draft(dynamic: false)
        case "dynamic-editor": app.draft(dynamic: true)
        case "session", "pickleball-preview":
            // A built-in drill in Preview: it needs no Y1.
            if let preset = store.presets.first {
                app.openSession(app.request(nil, presetId: preset.id, seed: 1), live: false)
            }
        case "calibration", "pickleball-calibration": app.navigateFromHome(.calibration())
        case "tennis-depth":
            if let preset = store.preset("adv-baseline-depth") { app.customize(preset) }
        case "padel-basics", "padel-advanced", "pickleball-basics", "pickleball-advanced":
            app.navigateFromHome(.playlist(trainingId: "training-\(name)"))
        case "connect": app.connect()
        case "support": app.dialog = .support
        case "about": app.navigateFromHome(.about)
        case "check-quick": app.navigateFromHome(.custom(drillId: CUSTOM_ID))
        case "check-single":
            store.saveCustom(store.custom.with { $0.shot = BasicShot(speed: 8, angle: 27, feed: 7, runMode: .NORMAL, aim: -3.5) })
            app.navigateFromHome(.custom(drillId: CUSTOM_ID))
        case "check-tip":
            store.saveCustom(firstQuickShot(.Tennis))
            store.addRecord(SessionRecord(name: "Quick Shot", startedAt: 0, endedAt: 60_000, balls: 20, ms: 60_000, training: false))
            app.navigateFromHome(.custom(drillId: CUSTOM_ID))
        case "check-sequence":
            UserDefaults.standard.set(false, forKey: "advanced.fineTipSeen")
            store.saveDraft(Drill("", steps: [Step(3, id: "one", angle: 27, aim: 0.5), Step(8, id: "two", angle: 45)], bagPosition: .BASELINE))
            store.addRecord(SessionRecord(name: "Quick Shot", startedAt: 0, endedAt: 60_000, balls: 20, ms: 60_000, training: false))
            app.draft(dynamic: false)
        case "check-recover-dialog", "check-recover-sheet":
            store.markFineTipSeen()
            let rally = Drill("My rally", id: "check-rally", steps: [Step(3, id: "one"), Step(8, id: "two")], bagPosition: .BASELINE)
            store.save(rally)
            app.openDrill(rally)
            Task { @MainActor in
                try? await Task.sleep(for: .seconds(25))
                app.openRecovered(ActiveSession(sport: .Tennis, machineAddress: "x", machineName: "NESP-5101", drillId: rally.id, updatedAt: epochMillis()))
            }
        case "check-dynamic":
            store.saveRandomDraft(Drill("", bagPosition: .BASELINE, graph: RandomGraph(states: [
                DrillState(members: [Step(3, id: "one", angle: 27, aim: 0.5)], x: 0, y: 0, id: "a", chances: [("a", 100)])], startId: "a").withBadges()))
            app.draft(dynamic: true)
        case "tags": app.navigateFromHome(.tags)
        // The machine panels, without a machine.
        case "pickleball-calibrate-prompt": app.dialog = .calibrate(machine: "NESP-5101")
        case "machine-mismatch": app.dialog = .machineMismatch(machine: "NESP-5101", model: .Y1PB)
        default: print("ScreenshotLaunch: unknown screen \(name)")
        }
        print("ScreenshotLaunch: opened \(name)")
    }
}
#endif
