struct SessionNode: Hashable, Sendable {
    let id: String
    let label: String
    let description: String
    let feed: Int
}

struct TrainingPlan: Sendable {
    let drill: Drill?
    let program: Result<Y1Program, Error>
    var graph: RandomGraph? = nil
    var nodes: [SessionNode] = []
    /// Maps each generated visit index in drill.steps to its index in nodes.
    var visitNodes: [Int] = []
    var extraSeconds: [Int] = []
}

func prepareTraining(_ chosen: Drill?, _ preset: Preset?, seed: Int) -> TrainingPlan {
    guard let chosen, let graph = chosen.graph else {
        return TrainingPlan(drill: chosen, program: machineProgram(chosen, preset, seed: seed))
    }
    let badged = graph.withBadges()
    var random = KotlinRandom(seed: seed)
    guard let generated = try? badged.generateCompressed(RandomGraph.LoopLength, maxCount: ProgramLevels.count.upperBound,
                                                          random: &random) else {
        return TrainingPlan(drill: chosen.with { $0.graph = nil; $0.steps = [] },
                            program: .failure(ProgramError(message: "Check the starting shot and connection percentages.")),
                            graph: badged)
    }
    let shots = badged.states.flatMap { state in state.members.map { (state, $0) } }
    var shotIndex: [RandomGraph.ShotKey: Int] = [:]
    for (i, pair) in shots.enumerated() {
        let key = RandomGraph.ShotKey(stateId: pair.0.id, memberId: pair.1.id)
        shotIndex[key] = i  // Kotlin's associate keeps the last index for a repeated key.
    }
    let letters = badged.shotLetters()
    let nodes = shots.map { state, member in
        let label = "\(member.target)\(letters[RandomGraph.ShotKey(stateId: state.id, memberId: member.id)] ?? "")"
        return SessionNode(id: member.id, label: label, description: "Target \(label)",
                           feed: member.feed.clamped(to: ProgramLevels.feed))
    }
    let route = generated.map(\.step)
    let visitNodes = generated.map { shotIndex[RandomGraph.ShotKey(stateId: $0.stateId, memberId: $0.memberId)]! }
    let sessionDrill = chosen.with { $0.graph = nil; $0.steps = route }
    let extras = generated.map(\.extraSeconds)
    let program = machineProgram(sessionDrill, preset, seed: seed).map { $0.withExtraSeconds(extras) }
    return TrainingPlan(drill: sessionDrill, program: program, graph: badged,
                        nodes: nodes, visitNodes: visitNodes, extraSeconds: extras)
}
