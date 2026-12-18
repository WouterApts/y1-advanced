import SwiftUI

@main
struct Y1AdvancedApp: App {
    @State private var model = AppModel()

    var body: some Scene {
        WindowGroup {
            AppContent(model: model)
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

    private var swipeBlocked: Bool {
        if case .session = model.navigation.path.last { return true }
        return model.navigation.blockSwipeBack
    }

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
            // Android draws the app in its light theme only.
            .advancedTheme(mode: "Light", sport: store.sport, kitchenStyle: store.kitchenStyle)
            .preferredColorScheme(.light)
            // A session leaves through its own Back, which waits for the Y1 to go idle, so it takes no swipe back.
            .onChange(of: swipeBlocked, initial: true) { _, blocked in SwipeBack.blocked = blocked }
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
