import SwiftUI

struct EditorSnapshot: Codable, Equatable {
    let original: Drill
    let working: Drill
}

/// Live sessions open only after reconnecting to a running or paused machine.
struct NavigationSnapshot: Codable, Equatable {
    let sport: Sport
    let path: [Route]
    let editors: [String: EditorSnapshot]
    var wasLive: Bool? = nil
}

struct LibraryVisit {
    let id = UUID()
    let focusId: String?
    let created: Bool
}

/// Moves between screens, and runs the steps before a session: connecting, the danger warning and the upload.
@MainActor
@Observable
final class AppNavigation {
    let store: AdvancedStore
    let connection: Y1Connection
    var path: [Route] = [] {
        didSet {
            backHandlers.sync(path: path)
            dropClosedSessions()
            let open = Set(path.compactMap(\.editorId))
            editorModels = editorModels.filter { open.contains($0.key) }
            restoredEditors = restoredEditors.filter { open.contains($0.key) }
        }
    }
    var dialog: AppDialog?
    var historyNotice: HistoryNotice?
    /// The last request to open My Drills, and the drill to open it at.
    private(set) var libraryVisit: LibraryVisit?
    /// Changes when a recovered session opens over an editor, to build that editor again.
    private(set) var editorVisit = 0
    /// Counts calibration shots sent, so the calibration screen can mark its current shot as launched.
    private(set) var calibrationShotSent = 0
    /// Route-scoped back handlers consulted by the navigation controller's swipe-back delegates.
    @ObservationIgnored let backHandlers = BackHandlers()
    @ObservationIgnored private var sessions: [String: SessionDetails] = [:]
    private var editorModels: [String: EditorModel] = [:]
    private var restoredEditors: [String: EditorSnapshot] = [:]
    /// Playing a session without the Y1. Debug builds only: a release build always plays on the machine.
    #if DEBUG
    static let offlinePlayback = true
    #else
    static let offlinePlayback = false
    #endif

    init(store: AdvancedStore, connection: Y1Connection) {
        self.store = store
        self.connection = connection
    }

    var snapshot: NavigationSnapshot {
        let routes = Array(path.prefix { route in
            if case .session = route { return false }
            return true
        })
        let keys = Set(routes.compactMap(\.editorId))
        var editors = restoredEditors.filter { keys.contains($0.key) }
        for (id, model) in editorModels where keys.contains(id) && id != CUSTOM_ID {
            editors[id] = EditorSnapshot(original: model.original, working: model.drill)
        }
        let wasLive: Bool
        if case let .session(route) = path.last { wasLive = route.live } else { wasLive = false }
        return NavigationSnapshot(sport: store.sport, path: routes, editors: editors, wasLive: wasLive)
    }

    func restore(_ snapshot: NavigationSnapshot) {
        guard path.isEmpty, snapshot.sport == store.sport, store.welcome == .Done else { return }
        restoredEditors = snapshot.editors
        // On a fresh launch, leave Home visible until the machine confirms a live session.
        if !(snapshot.wasLive ?? (store.activeSession != nil)) { path = snapshot.path }
    }

    func makeEditor(id: String, original: @autoclosure () -> Drill) -> EditorModel {
        if let model = editorModels[id] { return model }
        if let restored = restoredEditors[id] {
            return EditorModel(original: restored.original, working: restored.working)
        }
        return EditorModel(original: original())
    }

    func rememberEditor(_ id: String, model: EditorModel) {
        if path.contains(where: { $0.editorId == id }) {
            editorModels[id] = model
            restoredEditors[id] = nil
        }
    }

    // MARK: Moving

    func navigate(_ route: Route, animated: Bool = true) {
        if animated && !route.instant {
            path.append(route)
        } else {
            var t = Transaction()
            t.disablesAnimations = true
            withTransaction(t) { path.append(route) }
        }
    }

    /// Android's `popUpTo<Home>`: everything above Home goes, then `route` opens.
    func navigateFromHome(_ route: Route) {
        path = [route]
    }

    func back() { if !path.isEmpty { path.removeLast() } }

    func library(focusId: String? = nil, created: Bool = false) {
        if let focusId { store.revealDrill(focusId) }
        libraryVisit = LibraryVisit(focusId: focusId, created: created)
        navigateFromHome(.drills(focusId: focusId, created: created))
    }

    /// Return from the editor to the open card, even if saving the drill moved it in the sort order.
    func closeEditor(_ id: String) {
        if path.count >= 2, case .drills = path[path.count - 2] { library(focusId: id) } else { back() }
    }

    func openDrill(_ drill: Drill) {
        if drill.shot != nil || drill.id == CUSTOM_ID {
            navigate(.custom(drillId: drill.id, instant: true))
        } else {
            navigate(.editor(drillId: drill.id, draft: false, dynamic: drill.graph != nil, instant: true))
        }
    }

    func draft(dynamic: Bool) {
        dialog = nil
        let existing = dynamic ? store.randomDraft : store.draft
        navigate(.editor(drillId: existing?.id ?? newId(), draft: true, dynamic: dynamic))
    }

    func customize(_ preset: Preset) {
        if let drill = preset.drill, drill.shot == nil {
            navigate(.editor(drillId: newId(), draft: false, dynamic: drill.graph != nil, instant: true, presetId: preset.id))
        } else if !preset.shots.isEmpty {
            navigate(.custom(drillId: newId(), presetId: preset.id, instant: true))
        }
    }

    func drill(_ id: String?) -> Drill? {
        guard let id else { return nil }
        if id == CUSTOM_ID { return store.custom }
        return store.drills.first { $0.id == id } ?? store.draft.flatMap { $0.id == id ? $0 : nil }
            ?? store.randomDraft.flatMap { $0.id == id ? $0 : nil }
    }

    func request(_ drill: Drill?, presetId: String? = nil, seed: Int = Int.random(in: .min ... .max)) -> SessionRequest {
        SessionRequest(drillId: drill?.id, presetId: presetId, seed: seed,
                       inlineDrill: drill.flatMap { $0 == self.drill($0.id) ? nil : $0 })
    }

    // MARK: Starting a session

    /// Show the connect panel first when no Y1 is connected. Preview offline skips the warning, because nothing moves.
    func start(_ request: SessionRequest) {
        if connection.state.connected == nil { dialog = .connectToStart(request) } else { startLive(request) }
    }

    func mismatch() -> AppDialog? {
        let link = connection.state
        guard let machine = link.connected, let model = link.model, model != store.sport.machine else { return nil }
        return .machineMismatch(machine: machine, model: model)
    }

    func switchSport(_ sport: Sport) {
        dialog = nil
        guard store.sport != sport else { return }
        store.chooseSport(sport)
        path = []
    }

    /// Opening the live session uploads the drill, which can move the Y1. Show the warning first.
    func startLive(_ request: SessionRequest) {
        if let mismatch = mismatch() { dialog = mismatch; return }
        if store.warning { dialog = .warning(request) } else { openSession(request, live: true) }
    }

    func afterWarning(_ request: SessionRequest) {
        // The link can drop while the warning is open. Connect again instead of opening a session without the Y1.
        if connection.state.connected == nil { dialog = .connectToStart(request) }
        else if let mismatch = mismatch() { dialog = mismatch }
        else { openSession(request, live: true) }
    }

    func connect(_ panel: AppDialog = .connect()) {
        dialog = panel
        connection.refresh()
        let link = connection.state
        if link.connected == nil && link.pending == nil && link.radio == .On { connection.search() }
    }

    /// Sends the test shot of this exact confirmation. Reconnecting never replays a shot.
    func confirmTestShot(_ warning: AppDialog) {
        guard dialog == warning, case let .confirmTestShot(step) = warning else { return }
        dialog = nil
        checkTestShot(testShotProgram(step, sport: store.sport)) { [connection] in connection.sendTestShot($0) }
    }

    func confirmCalibrationShot(_ warning: AppDialog) {
        guard dialog == warning, case let .confirmCalibrationShot(visit) = warning else { return }
        dialog = nil
        checkTestShot(.success(Y1Program(entries: [visit.with(count: 1)], model: store.sport.machine, testShot: true))) { [weak self] ready in
            self?.connection.sendTestShot(ready)
            self?.calibrationShotSent += 1
        }
    }

    private func checkTestShot(_ program: Result<Y1Program, Error>, ready: (Y1Program) -> Void) {
        if let mismatch = mismatch() { dialog = mismatch; return }
        switch connection.prepareTestShot(program) {
        case .disconnected: connect()
        case let .busy(reason), let .invalid(reason): dialog = .testShot(message: reason)
        case let .prepared(built): ready(built)
        }
    }

    func startOuting(_ training: Training, _ index: Int) {
        if let playing = store.outing, playing.trainingId != training.id, playing.balls > 0, store.training(playing.trainingId) != nil {
            dialog = .replaceOuting(trainingId: training.id, index: index)
            return
        }
        let items = store.itemsOf(training)
        let item = items.indices.contains(index) ? items[index] : items.first
        // `openSession` marks the training as being played. Cancel on the connect panel or the warning leaves the
        // training unchanged.
        var made = request(item?.drill, presetId: item?.preset?.id)
        made.trainingId = training.id
        made.entryId = item?.entry.id
        start(made)
    }

    func openSession(_ request: SessionRequest, live: Bool, turn: Int = 0, recovery: ActiveSession? = nil) {
        if !live && !Self.offlinePlayback { return }
        let replace = turn != 0
        dialog = nil
        if let trainingId = request.trainingId, !replace {
            store.playOuting(trainingId, entryId: request.entryId, now: epochMillis(), resume: true)
            store.select(trainingId)
            if case .playlist = path.last {} else { path.append(.playlist(trainingId: trainingId)) }
        }
        let route = SessionRoute(drillId: request.drillId, presetId: request.presetId, seed: request.seed, live: live,
                                 trainingId: request.trainingId, entryId: request.entryId, turn: turn)
        let details = makeSession(route, inline: request.inlineDrill, recovered: recovery?.progress)
        sessions[route.key] = details
        if replace, case .session = path.last {
            path[path.count - 1] = .session(route)
        } else {
            path.append(.session(route))
        }
        if live && recovery == nil, case let .success(program) = details.plan.program { connection.apply(program) }
    }

    var inSession: Bool {
        if case .session = path.last { return true }
        return false
    }

    /// Jumps back into a session that was left running on the Y1, without applying or warning again.
    func recoverActiveSession(_ saved: ActiveSession) {
        guard let model = connection.state.model, model == saved.sport.machine else { return }
        if inSession { return }
        openRecovered(saved)
    }

    func openRecovered(_ saved: ActiveSession) {
        dialog = nil
        // An editor can hold unsaved edits, so it stays open under the session. It only works in the sport it was opened in.
        if store.sport == saved.sport, path.last?.editorId != nil {
            // Building the screen again closes its dialogs and sheets, which would cover Pause. Its edits are kept by drill.
            editorVisit += 1
        } else {
            if store.sport != saved.sport { store.chooseSport(saved.sport) }
            if !path.isEmpty { path = [] }
        }
        let training = saved.trainingId.flatMap(store.training)
        let entry = training.flatMap { store.itemsOf($0).first { $0.entry.id == saved.entryId } }
        let request: SessionRequest
        if let training, let entry {
            request = SessionRequest(
                drillId: entry.drill?.id,
                presetId: entry.preset?.id,
                seed: saved.seed,
                inlineDrill: saved.inlineDrill,
                trainingId: training.id,
                entryId: entry.entry.id
            )
        } else {
            let savedDrill = saved.inlineDrill ?? drill(saved.drillId)
            let savedPreset = saved.presetId.flatMap(store.preset)
            request = SessionRequest(
                drillId: savedDrill?.id ?? (savedPreset == nil ? CUSTOM_ID : nil),
                presetId: savedPreset?.id,
                seed: saved.seed,
                inlineDrill: saved.inlineDrill
            )
        }
        openSession(request, live: true, recovery: saved)
    }

    private func makeSession(_ route: SessionRoute, inline: Drill?, recovered: SessionProgress? = nil) -> SessionDetails {
        let preset = route.presetId.flatMap(store.preset)
        let balls = store.training(route.trainingId)?.entries.first { $0.id == route.entryId }?.balls
        return SessionDetails(drill: inline ?? drill(route.drillId) ?? preset?.drill, preset: preset, seed: route.seed,
                              workingCopy: inline, balls: balls, live: route.live, recovered: recovered)
    }

    func session(_ route: SessionRoute) -> SessionDetails {
        if let made = sessions[route.key] { return made }
        let made = makeSession(route, inline: nil)
        sessions[route.key] = made
        return made
    }

    private func dropClosedSessions() {
        let open = Set(path.compactMap { if case let .session(route) = $0 { route.key } else { nil } })
        sessions = sessions.filter { open.contains($0.key) }
    }

    func turnDrill(_ route: SessionRoute, live: Bool, by: Int) {
        guard let playing = store.outing, playing.trainingId == route.trainingId else { return back() }
        let items = store.training(playing.trainingId).map(store.itemsOf) ?? []
        let at = (items.firstIndex { $0.entry.id == playing.entryId } ?? -1) + by
        guard items.indices.contains(at) else { return }
        let target = items[at]
        store.playOuting(playing.trainingId, entryId: target.entry.id, now: epochMillis())
        var made = request(target.drill, presetId: target.preset?.id)
        made.trainingId = playing.trainingId
        made.entryId = target.entry.id
        openSession(made, live: live, turn: by)
    }

    func finishOuting() {
        if let record = store.endOuting(epochMillis()) {
            store.queueSupportPrompt()
            navigateFromHome(.summary(recordId: record.id, fresh: true))
        } else if case .session = path.last {
            back()
        }
    }

    /// Whether `route` is the screen on top.
    func isTop(_ route: Route) -> Bool { path.last == route }
}
