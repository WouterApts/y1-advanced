import SwiftUI
import UIKit

@main
struct Y1AdvancedApp: App {
    @State private var model = AppModel()

    var body: some Scene {
        WindowGroup {
            #if DEBUG
            if let screen = ScreenshotLaunch.requested, screen.hasPrefix("check-fling") {
                FlingCheck(owned: screen != "check-fling-old", fine: screen == "check-fling-fine").advancedTheme(mode: "Light", sport: .Tennis, kitchenStyle: .Light)
            } else { AppContent(model: model) }
            #else
            AppContent(model: model)
            #endif
        }
    }
}

/// The objects that live as long as the app: the store, the Bluetooth link and the navigation.
@MainActor
@Observable
final class AppModel {
    let store: AdvancedStore
    let transport: CoreBluetoothTransport
    let connection: Y1Connection
    let navigation: AppNavigation

    init() {
        #if DEBUG
        if let screen = ScreenshotLaunch.requested, screen.hasPrefix("check-") {
            for key in ["fineTipSeen", "history", "custom"] { UserDefaults.standard.removeObject(forKey: "advanced." + key) }
        }
        #endif
        store = AdvancedStore()
        transport = CoreBluetoothTransport()
        connection = Y1Connection(transport: transport)
        navigation = AppNavigation(store: store, connection: connection)
    }
}

private struct AppContent: View {
    let model: AppModel
    @SceneStorage("navigationSnapshot") private var savedNavigation: String?
    @State private var restored = false

    var body: some View {
        let store = model.store
        AppRoot(app: model.navigation)
            .environment(\.customBagPositions, CustomBagPositionsState(
                positions: store.customPositions, save: store.saveCustomPosition, remove: store.removeCustomPosition,
                usageCount: store.drillsUsingCustomPosition))
            .environment(\.cardSettings, CardSettings(bagStyle: store.bagStyle, previewSpeed: store.previewSpeed,
                                                      courtSide: store.courtSide))
            .environment(\.bluetoothAccess, BluetoothAccess(request: model.transport.requestAccess,
                                                            denied: { model.transport.accessDenied }))
            .environment(\.feedSeconds, store.feedSeconds)
            .environment(\.fineTip, FineTip(due: store.fineTipDue, seen: store.markFineTipSeen))
            // Android draws the app in its light theme only.
            .advancedTheme(mode: "Light", sport: store.sport, kitchenStyle: store.kitchenStyle)
            .preferredColorScheme(.light)
            .background(MenuTextSize().allowsHitTesting(false))
            .onChange(of: model.navigation.snapshot) { _, snapshot in
                guard restored, let data = try? JSONEncoder().encode(snapshot) else { return }
                savedNavigation = String(decoding: data, as: UTF8.self)
            }
            .task {
                guard !restored else { return }
                #if DEBUG
                if let screen = ScreenshotLaunch.requested {
                    ScreenshotLaunch.open(screen, model.navigation)
                    return
                }
                #endif
                if let savedNavigation,
                   let snapshot = try? JSONDecoder().decode(NavigationSnapshot.self, from: Data(savedNavigation.utf8)) {
                    model.navigation.restore(snapshot)
                }
                restored = true
            }
    }
}

/// Keeps the system menus at their normal size. The app's own text has fixed sizes, but iOS draws the menus of a long press
/// and of the ⋮ buttons at the phone's text size, and a large one makes them wrap and cover half the screen.
private struct MenuTextSize: UIViewRepresentable {
    func makeUIView(context: Context) -> UIView { Anchor() }
    func updateUIView(_ view: UIView, context: Context) {}

    private final class Anchor: UIView {
        override init(frame: CGRect) {
            super.init(frame: frame)
            NotificationCenter.default.addObserver(self, selector: #selector(apply),
                                                   name: UIContentSizeCategory.didChangeNotification, object: nil)
        }

        @available(*, unavailable) required init?(coder: NSCoder) { fatalError("init(coder:) is not used") }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            apply()
        }

        /// The application's category is the phone's setting; the override on the window does not change it.
        @objc private func apply() {
            let chosen = UIApplication.shared.preferredContentSizeCategory
            window?.traitOverrides.preferredContentSizeCategory = chosen > .large ? .large : chosen
        }
    }
}
