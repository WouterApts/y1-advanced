import SwiftUI
import UIKit

/// The app's root: the navigation stack and the screen for each route, with the panels that open over any screen.
struct AppRoot: View {
    @Bindable var app: AppNavigation
    @Environment(\.palette) private var palette
    @State private var autoReconnectTried = false
    @State private var recoveredFor: String?

    private var store: AdvancedStore { app.store }

    var body: some View {
        let link = app.connection.state
        let feedState = link.feedReport.state
        let idleConfirmed = feedState == .Idle && app.connection.control.idleCheckAt == nil
        let inSession = app.inSession
        NavigationStack(path: $app.path) {
            HomeDestination(app: app)
                .screen(wash: false)
                .navigationDestination(for: Route.self) { route in
                    destination(route)
                        .environment(\.currentRoute, route)
                        .screen(wash: !route.plainBackground)
                        // The screen on top while it slides away takes no taps, as Android blocks a leaving screen.
                        .allowsHitTesting(app.path.contains(route))
                }
        }
        .environment(\.backHandlers, app.backHandlers)
        .appDialogs(app)
        .onChange(of: AutoReconnectKey(radio: link.radio, welcome: store.welcome), initial: true) { _, _ in
            guard !autoReconnectTried, store.welcome == .Done else { return }
            if app.inSession { autoReconnectTried = true; return }
            store.expireActiveSession(epochMillis())
            guard let saved = store.activeSession else { autoReconnectTried = true; return }
            guard link.radio == .On else { return }
            autoReconnectTried = true
            if link.connected == nil && link.pending == nil {
                app.connection.connectSilently(NearbyY1(id: saved.machineAddress, name: saved.machineName))
            }
        }
        .onChange(of: RecoveryKey(connected: link.connected, connectedId: link.connectedId, feedState: feedState,
                                  idleConfirmed: idleConfirmed, inSession: inSession), initial: true) { _, key in
            guard let connected = key.connected else {
                recoveredFor = nil
                return
            }
            store.expireActiveSession(epochMillis())
            guard let saved = store.activeSession else { return }
            if key.idleConfirmed {
                if saved.matches(id: key.connectedId, name: connected) { store.clearActiveSession() }
                return
            }
            guard !key.inSession, let id = key.connectedId, recoveredFor != id else { return }
            if (key.feedState == .Active || key.feedState == .Paused) &&
                saved.matches(id: key.connectedId, name: connected) && store.welcome == .Done {
                recoveredFor = id
                app.recoverActiveSession(saved)
            }
        }
    }

    @ViewBuilder private func destination(_ route: Route) -> some View {
        switch route {
        case let .drills(focusId, created):
            DrillsDestination(app: app, store: store, focusId: focusId, created: created)
        case let .trainings(arrivingId):
            TrainingsScreen(store: store, selected: store.selected, arrivingId: arrivingId, back: app.back,
                            open: { app.navigate(.playlist(trainingId: $0.id)) },
                            create: { name in
                                let made = Training(name)
                                store.saveTraining(made)
                                app.navigate(.playlist(trainingId: made.id, mode: .New))
                            },
                            history: { app.navigate(.history) })
        case let .presetDetail(presetId):
            if let preset = store.preset(presetId) {
                PresetDetail(preset: preset, selected: preset.id == store.selected, close: app.back,
                             customize: { app.customize(preset) },
                             start: {
                                 store.select(preset.id)
                                 app.start(app.request(nil, presetId: preset.id))
                             })
            } else {
                Color.clear.onAppear { if case .presetDetail(presetId) = app.path.last { app.back() } }
            }
        case let .playlist(trainingId, mode):
            PlaylistDestination(app: app, trainingId: trainingId, mode: mode)
        case .editor:
            EditorDestination(app: app, route: route).id(app.editorVisit)
        case .custom:
            CustomDestination(app: app, route: route).id(app.editorVisit)
        case let .session(session):
            SessionDestination(app: app, route: session)
        case .settings:
            SettingsScreen(store: store, connected: app.connection.state.connected,
                           onCalibrate: { app.navigate(.calibration()) }, onAppearance: { app.navigate(.appearance) },
                           onTags: { app.navigate(.tags) },
                           onAbout: { app.navigate(.about) }, back: app.back)
        case .appearance:
            AppearanceScreen(store: store, back: app.back)
        case .tags:
            ManageTagsScreen(library: store.tagLibrary, back: app.back)
        case .about:
            AboutScreen(back: app.back) { app.navigate(.licence(name: $0)) }
        case let .licence(name):
            LicenceScreen(name: name, back: app.back)
        case .calibration:
            let machine = app.connection.state.connected
            CalibrationScreen(machineName: machine, sport: store.sport, existing: store.calibrationFor(machine, store.sport),
                              showIntroInitially: !store.calibrationGuideSeen, onDismissIntro: store.markCalibrationGuideSeen,
                              shotSent: app.calibrationShotSent,
                              onFireStep: { app.dialog = .confirmCalibrationShot($0.visit.with(count: 1)) },
                              onSave: store.saveCalibration, onReset: { store.clearCalibration(machine ?? "default", store.sport) },
                              back: app.back)
        case .history:
            HistoryScreen(records: store.shownHistory, sport: store.sport, notice: app.historyNotice,
                          noticeShown: { app.historyNotice = nil }, back: app.back,
                          open: { app.navigate(.summary(recordId: $0.id, fresh: false)) },
                          remove: store.removeRecords, addToTraining: store.addDrillsToTraining, restore: store.restoreHistory)
        case let .summary(recordId, fresh):
            SummaryDestination(app: app, recordId: recordId, fresh: fresh)
        }
    }
}

private extension View {
    /// Every screen draws its own background, as the NavHost's screens draw over the app's wash. The system bar is
    /// hidden: each screen has its own `PageTitle`.
    func screen(wash: Bool) -> some View {
        modifier(ScreenChrome(wash: wash))
    }
}

private struct ScreenChrome: ViewModifier {
    let wash: Bool
    @Environment(\.palette) private var palette
    @Environment(\.backHandlers) private var backHandlers

    func body(content: Content) -> some View {
        content
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            .background(NavigationBackAnchor(handlers: backHandlers).allowsHitTesting(false))
            .warmNeutralWash(palette, enabled: wash)
            // No screen moves for the keyboard. Every text field is in a dialog or a sheet, which moves on its own,
            // and SwiftUI would otherwise push the screen behind the dialog up too. The Drills and Trainings
            // searches keep their floating button behind the keyboard; their lists make room for it themselves.
            .ignoresSafeArea(.keyboard, edges: .bottom)
            .toolbar(.hidden, for: .navigationBar)
    }
}

// MARK: - Destinations

private struct HomeDestination: View {
    let app: AppNavigation

    var body: some View {
        let store = app.store
        let selected = store.selected
        let drill = selected == CUSTOM_ID ? store.custom : store.drills.first { $0.id == selected }
        let training = drill == nil ? store.training(selected) : nil
        let preset = drill == nil && training == nil ? store.preset(selected) ?? store.presets.first : nil
        let selection: Selection? = training.map { training in
            let items = store.itemsOf(training)
            return trainingSelection(training, items, store.placeIn(training, items)?.current)
        } ?? selectionOf(drill, preset)
        HomeScreen(link: app.connection.state, selection: selection, drillCount: store.drills.count,
                   trainingCount: store.trainings.count,
                   hasDraft: store.draft?.steps.isEmpty == false || store.randomDraft?.graph?.start != nil,
                   onConnect: { app.connect() }, onSettings: { app.navigate(.settings) },
                   onSelection: {
                       // Slide in like the Quick Shot tile, rather than appearing at once as from a drill card.
                       if let drill, drill.id == CUSTOM_ID { app.navigate(.custom(drillId: CUSTOM_ID)) }
                       else if let drill { app.library(focusId: drill.id) }
                       else if let training { app.navigate(.playlist(trainingId: training.id)) }
                       else if let preset { app.path = [.trainings(), .presetDetail(presetId: preset.id)] }
                   },
                   onTrainings: { app.navigate(.trainings()) }, onDrills: { app.library() },
                   onProgram: { app.dialog = .createDrill }, onQuick: { app.navigate(.custom(drillId: CUSTOM_ID)) },
                   onStart: {
                       if let drill, !drill.runnable { app.openDrill(drill) }
                       else if let training {
                           if store.itemsOf(training).isEmpty { app.navigate(.playlist(trainingId: training.id)) }
                           else { app.startOuting(training, store.placeIn(training)?.current ?? 0) }
                       } else { app.start(app.request(drill, presetId: preset?.id)) }
                   },
                   sport: store.sport, onSport: app.switchSport, welcome: store.welcome, onWelcome: store.advanceWelcome)
    }
}

private struct PlaylistDestination: View {
    let app: AppNavigation
    let trainingId: String
    let mode: PlaylistMode
    /// Kept so the screen still draws while it slides away after the training was deleted.
    @State private var initial: Training?

    var body: some View {
        let store = app.store
        let current = store.training(trainingId)
        if let training = current ?? initial {
            let place = store.placeIn(training)
            PlaylistScreen(store: store, training: training, current: place?.current, done: place?.done ?? [], mode: mode,
                           back: app.back, start: { app.startOuting(training, $0) },
                           copy: { name in
                               let copied = store.copyTraining(training, name)
                               app.navigateFromHome(.trainings(arrivingId: copied.id))
                           },
                           customize: app.customize, edit: app.openDrill,
                           end: {
                               if (store.outing?.balls ?? 0) > 0 { app.dialog = .confirmEnd } else { app.finishOuting() }
                           },
                           delete: {
                               if store.outing?.trainingId == training.id { _ = store.endOuting(epochMillis()) }
                               store.removeTraining(training)
                               app.navigateFromHome(.trainings())
                           })
                .onAppear { if initial == nil { initial = current } }
        } else {
            Color.clear.onAppear {
                if case .playlist(trainingId, _) = app.path.last { app.back() }
            }
        }
    }
}

private struct SessionDestination: View {
    let app: AppNavigation
    let route: SessionRoute

    var body: some View {
        let session = app.session(route)
        // A release build never plays without the Y1, also not for a Preview route that comes back.
        if !session.live && !AppNavigation.offlinePlayback {
            Color.clear.onAppear { if app.isTop(.session(route)) { app.back() } }
        } else {
            screen(session)
        }
    }

    @ViewBuilder
    private func screen(_ session: SessionDetails) -> some View {
        let store = app.store
        let me = Route.session(route)
        let training = route.trainingId.flatMap(store.training)
        let valid = route.trainingId == nil || store.outing.map { $0.trainingId == route.trainingId && $0.entryId == route.entryId } == true
        let active = app.isTop(me) && valid
        let items = training.map(store.itemsOf) ?? []
        let index = (items.firstIndex { $0.entry.id == route.entryId } ?? -1).atLeast(0)
        let item = items.indices.contains(index) ? items[index] : nil
        let following = items.indices.contains(index + 1) ? items[index + 1] : nil
        let previous = items.indices.contains(index - 1) ? items[index - 1] : nil
        let live = session.live
        let model = session.model(live: live, connection: app.connection)
        let onTop = { app.isTop(me) }
        let plan = session.currentPlan
        TrainingSessionScreen(
            model: model, drill: plan.drill, preset: session.preset, machine: live ? app.connection : nil,
            back: {
                guard onTop() else { return }
                if route.trainingId == nil, let record = session.soloRecord() {
                    // Back after a disconnect commits the solo record. Keep the link for a later reconnect.
                    if let saved = store.activeSession, saved.seed == route.seed {
                        store.rememberActiveSession(saved.with { $0.progress = nil })
                    }
                    store.addRecord(record)
                    store.queueSupportPrompt()
                }
                app.back()
            },
            active: active, randomized: session.drill?.graph != nil, compiled: plan.program,
            switchMode: AppNavigation.offlinePlayback && (live || app.connection.state.connected != nil)
                ? { session.live.toggle() } : nil,
            ballLimit: session.ballLimit, changeBallLimit: { session.ballLimit = $0 }, graph: plan.graph,
            reconnect: { app.connect(.reconnect) },
            editStep: { session.editStep($0, $1) },
            saveChanges: session.edited.map { saveChanges($0, onTop: onTop) },
            training: training.map { training in
                SessionTraining(name: training.name, index: index, size: items.count, next: following,
                                nextMovesBag: following != nil && following?.bagKey != item?.bagKey,
                                done: store.placeIn(training, items)?.done ?? [], previous: previous)
            },
            // These stay set while the screen slides away, so its buttons do not change. Each action checks that this
            // session is still on top.
            next: training != nil && following != nil ? { if onTop() { app.turnDrill(route, live: live, by: 1) } } : nil,
            previous: training != nil && previous != nil ? { if onTop() { app.turnDrill(route, live: live, by: -1) } } : nil,
            finish: training != nil && index == items.count - 1 ? { if onTop() { app.finishOuting() } } : nil,
            progress: !active || !live ? nil : { count, ms, at, program in
                guard let snapshot = session.snapshot(program) else { return }
                if let training, let item {
                    store.addOutingProgress(training.id, entryId: item.entry.id, balls: count, ms: ms, now: at, snapshot: snapshot)
                } else {
                    session.addSoloProgress(count, ms, at, snapshot)
                }
            })
            // Next and Previous slide the new drill in from their side.
            .id(route.key + (live ? "machine" : "preview"))
            .transition(route.turn == 0 ? .identity : .asymmetric(
                insertion: .move(edge: route.turn > 0 ? .trailing : .leading),
                removal: .move(edge: route.turn > 0 ? .leading : .trailing)))
            .onChange(of: valid) { _, ok in if !ok && app.isTop(me) { app.back() } }
            .onChange(of: ActiveSessionKey(
                active: active, live: live, connected: app.connection.state.connected,
                connectedId: app.connection.state.connectedId, feedState: app.connection.state.feedReport.state,
                idleConfirmed: app.connection.state.feedReport.state == .Idle && app.connection.control.idleCheckAt == nil,
                progress: session.progress(model.state)
            ), initial: true) { _, key in
                guard key.active, key.live, let name = key.connected, let address = key.connectedId else { return }
                if key.feedState == .Active || key.feedState == .Paused {
                    store.rememberActiveSession(ActiveSession(
                        sport: store.sport,
                        machineAddress: address,
                        machineName: name,
                        drillId: route.drillId,
                        presetId: route.presetId,
                        seed: route.seed,
                        inlineDrill: session.workingCopy ?? (key.progress.edited == nil ? nil : session.drill),
                        trainingId: route.trainingId,
                        entryId: route.entryId,
                        updatedAt: epochMillis(),
                        progress: key.progress
                    ))
                } else if key.idleConfirmed {
                    store.clearActiveSession()
                }
            }
    }
}

extension SessionDestination {
    /// The prompt for leaving a session whose sequence Quick Edit changed: save it as a new drill, overwrite the saved
    /// drill, or discard the changes.
    func saveChanges(_ edited: Drill, onTop: @escaping () -> Bool)
        -> (_ cancel: @escaping () -> Void, _ leave: @escaping () -> Void) -> AnyView {
        let store = app.store
        let overwrite = app.session(route).preset == nil && store.drills.contains { $0.id == edited.id }
        return { (cancel: @escaping () -> Void, leave: @escaping () -> Void) -> AnyView in
            AnyView(SaveSessionChanges(
                drill: edited, canOverwrite: overwrite,
                suggested: overwrite ? store.suggestCopyName(edited) : store.suggestName(edited),
                taken: { store.nameTaken($0, exceptId: "") }, tagLibrary: store.tagLibrary, cancel: cancel, discard: leave,
                save: { saved in
                    guard onTop() else { return }
                    store.save(saved)
                    leave()
                }))
        }
    }
}

private struct SummaryDestination: View {
    let app: AppNavigation
    let recordId: String
    let fresh: Bool
    @State private var saving: Drill?

    var body: some View {
        let store = app.store
        // Sessions played while the sample history shows still go to the real history.
        let record = store.shownHistory.first { $0.id == recordId } ?? store.history.first { $0.id == recordId }
        if let record {
            TrainingSummaryScreen(record: record, sport: store.sport, fresh: fresh, done: app.back,
                                  delete: { store.removeRecord(record.id); app.back() },
                                  trainings: fresh ? [] : store.shownHistory.trainingsFor(record),
                                  addTo: { training in
                                      let before = store.shownHistory
                                      store.addDrillsToTraining([record.id], training.id)
                                      app.historyNotice = HistoryNotice(message: "\(record.name) added to \(training.name)", before: before)
                                      app.back()
                                  },
                                  inlinePreview: store.inlineDrillPreview,
                                  replay: { snapshot in
                                      let copy = snapshot.drill.duplicate(snapshot.drill.name)
                                      app.start(app.request(copy, seed: snapshot.seed))
                                  }, save: { saving = $0 },
                                  // History replaces the summary, so Back from History goes Home, as Done does.
                                  history: { app.navigateFromHome(.history) })
                .materialDialog(item: $saving) { drill in
                    SaveDrillDialog(drill: drill, suggested: uniqueName(drill.name, store.drills.map(\.name)),
                                    taken: { store.nameTaken($0, exceptId: "") }, tagLibrary: store.tagLibrary,
                                    title: "Save as new drill", close: { saving = nil }, save: { saved in
                                        store.save(saved.duplicate(saved.name))
                                        saving = nil
                                    })
                }
        } else {
            Color.clear.onAppear { if case .summary(recordId, _) = app.path.last { app.back() } }
        }
    }
}

/// My Drills, as a new screen for every visit, like Android's new back stack entry. When the editor closes over an open My
/// Drills, SwiftUI keeps the screen it already had, so the visit and the drill to open at are read from `app` here.
private struct DrillsDestination: View {
    let app: AppNavigation
    let store: AdvancedStore
    let focusId: String?
    let created: Bool

    var body: some View {
        let visit = app.libraryVisit
        DrillsScreen(store: store, selected: store.selected, focusId: visit.map(\.focusId) ?? focusId,
                     created: visit?.created ?? created, back: app.back,
                     edit: app.openDrill, create: { app.dialog = .createDrill },
                     start: { chosen, seed in
                         store.select(chosen.id)
                         app.start(app.request(chosen, seed: seed))
                     })
            .id(visit?.id)
    }
}

private struct AutoReconnectKey: Equatable {
    let radio: Radio
    let welcome: Welcome
}

private struct RecoveryKey: Equatable {
    let connected: String?
    let connectedId: String?
    let feedState: FeedState
    let idleConfirmed: Bool
    let inSession: Bool
}

private struct ActiveSessionKey: Equatable {
    let active: Bool
    let live: Bool
    let connected: String?
    let connectedId: String?
    let feedState: FeedState
    let idleConfirmed: Bool
    let progress: SessionProgress
}
