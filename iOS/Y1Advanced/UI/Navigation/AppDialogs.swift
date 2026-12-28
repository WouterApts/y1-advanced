import SwiftUI
import UIKit

/// What the connect panel needs from the Bluetooth layer beyond `Y1Connection`: the permission prompt.
struct BluetoothAccess {
    var request: @MainActor () -> Void = {}
    var denied: @MainActor () -> Bool = { false }
}

private struct BluetoothAccessKey: EnvironmentKey {
    static var defaultValue: BluetoothAccess { BluetoothAccess() }
}

extension EnvironmentValues {
    var bluetoothAccess: BluetoothAccess {
        get { self[BluetoothAccessKey.self] }
        set { self[BluetoothAccessKey.self] = newValue }
    }
}

extension View {
    /// The connection, calibration and training prompts that can open over any screen.
    func appDialogs(_ app: AppNavigation) -> some View { modifier(AppDialogs(app: app)) }
}

private struct AppDialogs: ViewModifier {
    let app: AppNavigation
    @State private var wasConnected: Bool?
    /// The machine, model and sport the mismatch panel last opened for, so it opens once for each.
    @State private var mismatchShown: String?
    /// Set when the user asked for Bluetooth access, so the search starts as soon as the answer is yes.
    @State private var searchWhenReady = false
    @Environment(\.bluetoothAccess) private var access
    @Environment(\.scenePhase) private var scenePhase

    func body(content: Content) -> some View {
        let link = app.connection.state
        let machine = link.connected
        let dialog = app.dialog
        let panel = dialog.map(isPanel) ?? false
        let bottomSheet = dialog == .createDrill || dialog == .support
        let mismatchKey = machine.map { "\($0) \(link.model?.rawValue ?? "") \(app.store.sport.rawValue)" }
        let feedState = link.feedReport.state
        let machineRunning = feedState == .Active || feedState == .Paused
        let willRecover = machine != nil && machineRunning &&
            app.store.activeSession.map { saved in
                !saved.expired(epochMillis()) && saved.matches(id: link.connectedId, name: machine) &&
                    link.model == saved.sport.machine
            } == true
        let canAskForSupport = app.path.isEmpty && app.store.welcome == .Done && app.store.outing == nil &&
            !link.noBall && dialog == nil && app.store.supportPromptPending && scenePhase == .active
        content
            .onAppear {
                if wasConnected == nil { wasConnected = machine != nil }
            }
            // Follows the machine, the sport and a new calibration. Padel uses the tennis profile until it has its own.
            .onChange(of: app.store.predictionCalibration(machine, app.store.sport), initial: true) { _, calibration in
                ShotGeometry.calibration = calibration
                clearLandingCache()
            }
            // A machine for another sport asks to switch once per machine and sport, over nothing but the connect and
            // calibrate panels.
            .onChange(of: MismatchCheck(key: mismatchKey, dialog: dialog, willRecover: willRecover), initial: true) { _, check in
                if check.willRecover { return }
                guard let found = app.mismatch(), mismatchShown != check.key else { return }
                switch app.dialog {
                case nil, .connect, .calibrate:
                    mismatchShown = check.key
                    app.dialog = found
                default: break
                }
            }
            .onChange(of: machine) { _, now in
                clearLandingCache()
                if now == nil { mismatchShown = nil }
                if let now, wasConnected == false, !machineRunning, !app.store.seenMachines.contains(now), app.mismatch() == nil,
                   app.store.predictionCalibration(now, app.store.sport) == nil {
                    switch app.dialog {
                    case .connect: app.dialog = .connect(promptMachine: now)
                    case nil: app.dialog = .calibrate(machine: now)
                    default: break
                    }
                }
                wasConnected = now != nil
            }
            .onChange(of: link.radio) { _, radio in
                if radio == .On && searchWhenReady {
                    searchWhenReady = false
                    if app.dialog?.isConnection == true { app.connection.search() }
                }
            }
            .onChange(of: scenePhase) { _, phase in
                // Android refreshes in onResume: the user may have turned Bluetooth on in Settings.
                if phase == .active {
                    let now = epochMillis()
                    app.connection.refresh()
                    app.store.lapseOuting(now)
                    app.store.expireActiveSession(now)
                }
            }
            // The panels slide up from the foot of the screen.
            .actionPanel(isPresented: panel, dismiss: dismissPanel) {
                if let dialog { panelView(dialog) }
            }
            // The two Material dialogs and the full-screen warning.
            .materialDialog(item: alertBinding) { dialog in alertView(dialog) }
            .fullScreenCover(item: warningBinding) { warning in
                switch warning {
                case let .warning(request):
                    DangerWarning(onContinue: { app.afterWarning(request) }, onCancel: { app.dialog = nil })
                default:
                    DangerWarning(onContinue: {
                        if case .confirmCalibrationShot = warning { app.confirmCalibrationShot(warning) }
                        else { app.confirmTestShot(warning) }
                    }, onCancel: { app.dialog = nil }, message: TestShotWarning)
                }
            }
            // A test shot that could not be sent or confirmed says so once nothing else is open.
            .onChange(of: TestShotErrorKey(error: app.connection.testShotError, dialog: dialog), initial: true) { _, _ in
                if app.dialog == nil, let error = app.connection.takeTestShotError() { app.dialog = .testShot(message: error) }
            }
            .onChange(of: canAskForSupport, initial: true) { _, canAsk in
                if canAsk, app.dialog == nil {
                    app.store.markSupportPromptShown()
                    app.dialog = .support
                }
            }
            .sheet(isPresented: Binding(get: { bottomSheet }, set: { presented in
                if !presented, app.dialog == .createDrill || app.dialog == .support { app.dialog = nil }
            })) {
                if dialog == .support {
                    SupportSheet { app.dialog = nil }
                } else if dialog == .createDrill {
                    DrillTypeSheet(sequenceDraft: app.store.draft?.steps.isEmpty == false,
                                   randomDraft: app.store.randomDraft?.graph?.start != nil,
                                   dismiss: { app.dialog = nil }, sequence: { app.draft(dynamic: false) },
                                   randomized: { app.draft(dynamic: true) })
                }
            }
            .overlay {
                // Out of balls shows over whatever else is open, as its own Android dialog does.
                Color.clear.actionPanel(isPresented: link.noBall && machine != nil && !panel, dismiss: app.connection.dismissNoBall) {
                    NoBallPanel(dismiss: app.connection.dismissNoBall)
                }
                .allowsHitTesting(false)
            }
    }

    private func isPanel(_ dialog: AppDialog) -> Bool {
        switch dialog {
        case .calibrate, .connect, .reconnect, .connectToStart, .machineMismatch: true
        default: false
        }
    }

    private var alertBinding: Binding<AppDialog?> {
        Binding(get: {
            switch app.dialog {
            case .confirmEnd, .replaceOuting, .testShot: app.dialog
            default: nil
            }
        }, set: { if $0 == nil { app.dialog = nil } })
    }

    /// The full-screen warnings: before a live session and before each test shot.
    private var warningBinding: Binding<AppDialog?> {
        Binding(get: { app.dialog.flatMap { isWarning($0) ? $0 : nil } },
                set: { if $0 == nil, let dialog = app.dialog, isWarning(dialog) { app.dialog = nil } })
    }

    private func isWarning(_ dialog: AppDialog) -> Bool {
        switch dialog {
        case .warning, .confirmTestShot, .confirmCalibrationShot: true
        default: false
        }
    }

    @ViewBuilder private func alertView(_ dialog: AppDialog) -> some View {
        let dismiss = { app.dialog = nil }
        switch dialog {
        case .testShot(let message):
            AlertDialog(title: "Test shot", text: { Text(message) }) { TextButton("OK", action: dismiss) }
        case .confirmEnd, .replaceOuting:
            if let outing = app.store.outing, let current = app.store.training(outing.trainingId) {
                let items = app.store.itemsOf(current)
                let played = items.filter { outing.played.contains($0.entry.id) }.count
                let replace: (String, Int)? = if case let .replaceOuting(id, index) = dialog { (id, index) } else { nil }
                AlertDialog(title: replace != nil ? "End \(current.name)?" : "End training?",
                            text: { Text("\(played) of \(items.count) drills played") }) {
                    DialogDismissButton(replace != nil ? "Cancel" : "Keep training", action: dismiss)
                    TextButton(replace != nil ? "End and start" : "End training") {
                        dismiss()
                        if let replace {
                            _ = app.store.endOuting(epochMillis())
                            if let next = app.store.training(replace.0) { app.startOuting(next, replace.1) }
                        } else {
                            app.finishOuting()
                        }
                    }
                }
            } else {
                Color.clear.onAppear(perform: dismiss)
            }
        default:
            EmptyView()
        }
    }

    @ViewBuilder private func panelView(_ dialog: AppDialog) -> some View {
        switch dialog {
        case .calibrate(let machine):
            let close = {
                app.store.markMachineSeen(machine)
                app.dialog = nil
            }
            CalibrationPrompt(machine: machine, dismiss: close, estimated: !ShotGeometry.measured(app.store.sport)) {
                close()
                app.navigate(.calibration())
            }
        case let .machineMismatch(machine, model):
            MachineMismatchDialog(machine: machine, model: model, sport: app.store.sport, dismiss: { app.dialog = nil },
                                  switchSport: app.switchSport)
        default:
            connectionPanel(dialog)
        }
    }

    private func dismissPanel() {
        switch app.dialog {
        case .calibrate(let machine):
            app.store.markMachineSeen(machine)
            app.dialog = nil
        case .some(let dialog) where dialog.isConnection:
            dismissConnection()
        default:
            app.dialog = nil
        }
    }

    private func dismissConnection() {
        app.connection.stopSearch()
        if case let .connect(machine?) = app.dialog, machine == app.connection.state.connected {
            app.dialog = .calibrate(machine: machine)
        } else {
            app.dialog = nil
        }
    }

    private func connectionPanel(_ dialog: AppDialog) -> some View {
        let connection = app.connection
        let link = connection.state
        let request: SessionRequest? = if case let .connectToStart(request) = dialog { request } else { nil }
        let needsSettings = link.radio == .Permission && access.denied()
        return ConnectionPanel(
            link: link, startLabel: request.map { $0.trainingId != nil ? "Start training" : "Start" }, needsSettings: needsSettings,
            dismiss: dismissConnection,
            close: {
                if link.pending != nil { connection.disconnect() }
                dismissConnection()
            },
            search: {
                connection.refresh()
                switch connection.state.radio {
                case .Permission:
                    if access.denied() { openSettings() } else {
                        searchWhenReady = true
                        access.request()
                    }
                // iOS has no prompt that turns Bluetooth on for an app. Settings is the closest.
                case .Off: openSettings()
                case .On: connection.search()
                case .Missing: break
                }
            },
            connect: connection.connect,
            start: { if let request { app.startLive(request) } },
            offline: AppNavigation.offlinePlayback ? {
                connection.stopSearch()
                if let request { app.openSession(request, live: false) }
            } : nil,
            disconnect: {
                connection.disconnect()
                app.dialog = nil
            })
    }

    private func openSettings() {
        if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
    }
}

private let TestShotWarning = "Continue sends one test ball. Keep the launch path clear and stand away from the ball outlet."

private struct MismatchCheck: Equatable {
    let key: String?
    let dialog: AppDialog?
    let willRecover: Bool
}

private struct TestShotErrorKey: Equatable {
    let error: String?
    let dialog: AppDialog?
}
