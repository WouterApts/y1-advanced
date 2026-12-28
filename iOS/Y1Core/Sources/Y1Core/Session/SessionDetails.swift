import Foundation
import Observation

/// One open session screen: the drill it plays, its plan, and the clocks of its Preview and Y1 modes.
/// Android keeps this in a ViewModel scoped to the back stack entry; here `AppNavigation` keeps one per session route
/// and drops it when the route leaves the path.
@MainActor
@Observable
final class SessionDetails {
    let drill: Drill?
    let preset: Preset?
    let plan: TrainingPlan
    let seed: Int
    let workingCopy: Drill?
    private let recovered: SessionProgress?
    /// The sequence as Quick Edit changed it, and its plan. Nil while the drill is as it was.
    private(set) var edited: Drill?
    private(set) var editedPlan: TrainingPlan?
    var ballLimit: Int?
    var live: Bool
    @ObservationIgnored private var models: [Bool: TrainingSessionModel] = [:]
    @ObservationIgnored private var solo: Outing?
    @ObservationIgnored private var cachedSnapshot: (program: Y1Program, data: Data)?

    init(drill: Drill?, preset: Preset?, seed: Int, workingCopy: Drill? = nil, balls: Int?, live: Bool,
         recovered: SessionProgress? = nil) {
        self.drill = drill
        self.preset = preset
        plan = prepareTraining(drill, preset, seed: seed)
        self.seed = seed
        self.workingCopy = workingCopy
        self.live = live
        self.recovered = recovered
        ballLimit = recovered == nil ? balls : recovered?.ballLimit
        solo = recovered?.solo
        if let edit = recovered?.edited, edit.id == drill?.id, edit.steps.map(\.id) == drill?.steps.map(\.id) {
            edited = edit
            editedPlan = prepareTraining(edit, preset, seed: seed)
        }
    }

    /// The plan the screen plays: the edited sequence once Quick Edit changed it.
    var currentPlan: TrainingPlan { editedPlan ?? plan }

    func editStep(_ index: Int, _ step: Step) {
        guard let source = drill else { return }
        let current = edited ?? source
        guard source.graph == nil, source.shot == nil, current.steps.indices.contains(index),
              current.steps[index].id == step.id else { return }
        // Returning to the original flight also restores an implicit aim and the original target.
        let initial = source.steps[index]
        let replacement = step.speed == initial.speed && step.heading == initial.heading && step.angle == initial.angle &&
            step.spin == initial.spin ? initial.with { $0.count = step.count; $0.feed = step.feed } : step
        var steps = current.steps
        steps[index] = replacement
        edited = steps == source.steps ? nil : source.with { $0.steps = steps }
        cachedSnapshot = nil
        editedPlan = edited.map { prepareTraining($0, preset, seed: seed) }
    }

    /// Preview and Y1 mode each keep their own clock and screen state.
    func model(live: Bool, connection: Y1Connection) -> TrainingSessionModel {
        if let made = models[live] { return made }
        let machineTime: (() -> Int)? = live ? { [weak connection] in
            connection?.state.feedReport.elapsedAt(monotonicMillis()) ?? 0
        } : nil
        let made = plan.sessionModel(preset, machineTime: machineTime, recovered: live ? recovered : nil)
        models[live] = made
        return made
    }

    func snapshot(_ program: Y1Program) -> Data? {
        if let cachedSnapshot, cachedSnapshot.program == program { return cachedSnapshot.data }
        guard let data = DrillSnapshot.played(edited ?? drill, preset, program: program, seed: seed)?.pack() else { return nil }
        cachedSnapshot = (program, data)
        return data
    }

    func addSoloProgress(_ count: Int, _ ms: Int, _ at: Int, _ snapshot: Data) {
        solo = (solo ?? Outing(trainingId: "", startedAt: at)).add("", balls: count, ms: ms, now: at, snapshot: snapshot)
    }

    func progress(_ state: SessionState) -> SessionProgress {
        SessionProgress(ballLimit: ballLimit, balls: state.toldBalls, ms: state.toldMs,
                        pausedAtLimit: state.pausedAtLimit, solo: solo, edited: edited)
    }

    func soloRecord() -> SessionRecord? { solo?.soloRecord() }
}
