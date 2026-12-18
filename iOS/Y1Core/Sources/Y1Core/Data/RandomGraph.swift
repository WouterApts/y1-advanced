struct DrillState: Codable, Hashable, Sendable, Copyable, Identifiable {
    var members: [Step]
    var x: Float
    var y: Float
    var id: String = newId()
    /// Kotlin keeps this map in insertion order, and a visit's draw walks it in that order. `routeOrder` keeps that
    /// order here, so one seed always draws the same routes.
    var chances: [String: Int] = [:] { didSet { routeOrder = Self.order(routeOrder, for: chances) } }
    var badgeNumber: Int = 0
    var extraSeconds: [String: Int] = [:]
    private(set) var routeOrder: [String] = []

    init(members: [Step], x: Float, y: Float, id: String = newId(), chances: [(String, Int)] = [], badgeNumber: Int = 0,
         extraSeconds: [String: Int] = [:]) {
        self.members = members; self.x = x; self.y = y; self.id = id; self.badgeNumber = badgeNumber
        self.chances = Dictionary(chances, uniquingKeysWith: { _, last in last })
        self.routeOrder = chances.map(\.0).distinct()
        self.extraSeconds = extraSeconds
    }

    private static func order(_ previous: [String], for chances: [String: Int]) -> [String] {
        let kept = previous.filter { chances[$0] != nil }
        let added = chances.keys.filter { !kept.contains($0) }.sorted()
        return kept + added
    }

    /// The routes in the order they were added.
    var orderedChances: [(String, Int)] { routeOrder.compactMap { key in chances[key].map { (key, $0) } } }

    // A new state repeats itself until the user connects it.
    var exits: [(String, Int)] { chances.isEmpty ? [(id, 100)] : orderedChances }
    var exitMap: [String: Int] { chances.isEmpty ? [id: 100] : chances }
    var label: String { members.map { String($0.target) }.joined(separator: " · ") }

    func extraTo(_ id: String) -> Int { extraSeconds[id] ?? 0 }

    func memberLetter(_ member: Step) -> String {
        let groups = Dictionary(grouping: members, by: \.target)
        let ordered = members.map(\.target).distinct().map { groups[$0]! }
        return duplicateLetters(ordered, id: \.id)[member.id] ?? ""
    }
    func memberNumber(_ member: Step) -> String { "\(member.target)\(memberLetter(member))" }

    func copyShot(_ member: Step, x: Float, y: Float) -> DrillState {
        let shot = member.with { $0.id = newId() }
        var node = DrillState(members: [shot], x: x, y: y)
        node.setChances(orderedChances.map { ($0.0 == id ? node.id : $0.0, $0.1) })
        node.extraSeconds = remapExtras { $0 == id ? node.id : $0 }
        return node
    }

    func remapExtras(_ destination: (String) -> String) -> [String: Int] {
        Dictionary(extraSeconds.map { (destination($0.key), $0.value) }, uniquingKeysWith: max)
    }

    /// Replaces the routes, keeping the given order.
    mutating func setChances(_ routes: [(String, Int)]) {
        var merged: [String: Int] = [:]
        var order: [String] = []
        for (key, value) in routes {
            if merged[key] == nil { order.append(key) }
            merged[key] = value
        }
        routeOrder = order
        chances = merged
    }

    func connect(_ to: String) -> DrillState {
        if to == id || exitMap[to] != nil { return self }
        if exitMap == [id: 100] { return with { $0.setChances([(to, 100)]) } }
        return with { $0.setChances(exits + [(to, 0)]) }
    }

    func withChances(_ routes: [(String, Int)]) -> DrillState? {
        return withRoutes(routes, extraSeconds)
    }

    func withRoutes(_ routes: [(String, Int)], _ extras: [String: Int]) -> DrillState? {
        let map = Dictionary(routes, uniquingKeysWith: { _, last in last })
        if map.values.contains(where: { !(0...100).contains($0) }) || map.values.reduce(0, +) != 100 { return nil }
        let kept = extras.filter { map[$0.key] != nil && $0.value > 0 }
            .mapValues { min($0, ProgramLevels.extraSeconds.upperBound) }
        if map == exitMap && kept == extraSeconds { return self }
        return with {
            $0.setChances(routes)
            $0.extraSeconds = kept
        }
    }

    // MARK: JSON

    // `chanceOrder` is only for this app: Swift's JSONDecoder loses an object's key order, and Android ignores the field.
    private enum CodingKeys: String, CodingKey { case members, x, y, id, chances, badgeNumber, chanceOrder, extraSeconds }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        members = try c.decode([Step].self, forKey: .members)
        x = try c.decode(Float.self, forKey: .x)
        y = try c.decode(Float.self, forKey: .y)
        id = try c.value(.id, or: newId())
        badgeNumber = try c.value(.badgeNumber, or: 0)
        chances = try c.value(.chances, or: [:])
        extraSeconds = try c.value(.extraSeconds, or: [:])
        // A file from Android has no order, so its routes take a fixed one.
        let saved = try c.decodeIfPresent([String].self, forKey: .chanceOrder) ?? []
        routeOrder = Set(saved) == Set(chances.keys) && saved.count == chances.count ? saved : chances.keys.sorted()
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(members, forKey: .members)
        try c.encode(x, forKey: .x)
        try c.encode(y, forKey: .y)
        try c.encode(id, forKey: .id)
        try c.encode(chances, forKey: .chances)
        try c.encode(badgeNumber, forKey: .badgeNumber)
        try c.encode(routeOrder, forKey: .chanceOrder)
        if !extraSeconds.isEmpty { try c.encode(extraSeconds, forKey: .extraSeconds) }
    }

    static func == (a: DrillState, b: DrillState) -> Bool {
        a.members == b.members && a.x == b.x && a.y == b.y && a.id == b.id && a.chances == b.chances &&
            a.badgeNumber == b.badgeNumber && a.extraSeconds == b.extraSeconds
    }

    func hash(into hasher: inout Hasher) {
        hasher.combine(id)
        hasher.combine(members)
        hasher.combine(chances)
        hasher.combine(extraSeconds)
    }
}

struct GeneratedVisit: Hashable, Sendable, Copyable {
    var step: Step
    var stateId: String
    var memberId: String
    var extraSeconds: Int = 0
}

/// A dynamic drill: shots as states, with the chance that each shot follows another.
struct RandomGraph: Codable, Hashable, Sendable, Copyable {
    var states: [DrillState] = []
    var startId: String? = nil

    init(states: [DrillState] = [], startId: String? = nil) {
        self.states = states; self.startId = startId
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        states = try c.value(.states, or: [])
        startId = try c.decodeIfPresent(String.self, forKey: .startId)
    }


    /// The most visits one Y1 program holds on a full-size Bluetooth packet.
    static let LoopLength = 25
    static let lengths = 1...LoopLength

    var start: DrillState? { states.first { $0.id == startId } ?? states.first }
    var targets: [Step] { states.flatMap(\.members) }
    // Keep disconnected shots on the board for editing. Only positive chances can lead to a shot.
    var playableStates: [DrillState] {
        guard let start else { return [] }
        let byId = Dictionary(states.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        var pending = [start.id]
        var seen: Set<String> = [start.id]
        while let id = pending.popLast() {
            guard let state = byId[id] else { continue }
            for (to, chance) in state.exits where chance > 0 && seen.insert(to).inserted {
                pending.append(to)
            }
        }
        return states.filter { seen.contains($0.id) }
    }

    var playableTargets: [Step] { playableStates.flatMap(\.members) }

    func replace(_ state: DrillState) -> RandomGraph { with { $0.states = states.map { $0.id == state.id ? state : $0 } } }

    func withBadges() -> RandomGraph {
        if !states.contains(where: { $0.badgeNumber == 0 }) { return self }
        var next = states.map(\.badgeNumber).max()! + 1
        return with {
            $0.states = states.map { state in
                guard state.badgeNumber == 0 else { return state }
                defer { next += 1 }
                return state.with { $0.badgeNumber = next }
            }
        }
    }

    private var lettersById: [String: String] {
        // Kotlin's sortedBy is stable and groupBy keeps first-seen order.
        let sorted = states.enumerated().sorted { ($0.element.badgeNumber, $0.offset) < ($1.element.badgeNumber, $1.offset) }
            .map(\.element)
        var groups: [[Int]: [DrillState]] = [:]
        var order: [[Int]] = []
        for state in sorted {
            let key = state.members.map(\.target).sorted()
            if groups[key] == nil { order.append(key) }
            groups[key, default: []].append(state)
        }
        return duplicateLetters(order.map { groups[$0]! }, id: \.id)
    }

    func badge(_ state: DrillState) -> String { lettersById[state.id] ?? "" }

    func shotName(_ state: DrillState) -> String {
        if state.members.count == 1 { return "Target \(state.label)\(badge(state))" }
        return ["Group \(state.label)", badge(state)].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    struct ShotKey: Hashable, Sendable { let stateId: String; let memberId: String }

    func shotLetters() -> [ShotKey: String] {
        let shots = states.flatMap { state in state.members.map { (state.id, $0) } }
        var groups: [Int: [(String, Step)]] = [:]
        var order: [Int] = []
        for shot in shots {
            if groups[shot.1.target] == nil { order.append(shot.1.target) }
            groups[shot.1.target, default: []].append(shot)
        }
        return duplicateLetters(order.map { groups[$0]! }, id: { ShotKey(stateId: $0.0, memberId: $0.1.id) })
    }

    enum GenerateError: Error { case invalid }

    private static func destination(of source: DrillState, random: inout KotlinRandom) throws -> String {
        var draw = random.nextInt(100)
        for (key, chance) in source.exits {
            draw -= chance
            if draw < 0 { return key }
        }
        throw GenerateError.invalid
    }

    /// Throws where Kotlin would throw: too many visits, a route to a missing state, or chances that miss a draw.
    func generateVisits(_ visits: Int, random: inout KotlinRandom) throws -> [GeneratedVisit] {
        guard Self.lengths.contains(visits) else { throw GenerateError.invalid }
        guard var state = start else { return [] }
        let byId = Dictionary(states.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        var out: [GeneratedVisit] = []
        var arrival = 0
        for index in 0..<visits {
            let source = state
            guard !source.members.isEmpty else { throw GenerateError.invalid }
            let shot = random.element(of: source.members)
            out.append(GeneratedVisit(step: shot.with { $0.id = "visit-\(index)" }, stateId: source.id,
                                      memberId: shot.id, extraSeconds: arrival))
            if index + 1 < visits {
                let destination = try Self.destination(of: source, random: &random)
                guard let next = byId[destination] else { throw GenerateError.invalid }
                arrival = source.extraTo(destination)
                state = next
            }
        }
        return out
    }

    func generate(_ visits: Int, random: inout KotlinRandom) throws -> [Step] {
        try generateVisits(visits, random: &random).map(\.step)
    }

    /// Merges repeats of the same shot into one visit's count, up to `maxCount`, so 25 visits hold a longer run.
    /// Throws where Kotlin would throw: a route to a missing state, or chances that do not cover a draw.
    func generateCompressed(_ slots: Int, maxCount: Int, random: inout KotlinRandom) throws -> [GeneratedVisit] {
        guard Self.lengths.contains(slots), maxCount >= 1 else { throw GenerateError.invalid }
        guard var state = start else { return [] }
        let byId = Dictionary(states.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        var out: [GeneratedVisit] = []
        var arrival = 0
        while true {
            let source = state
            guard !source.members.isEmpty else { throw GenerateError.invalid }
            let shot = random.element(of: source.members)
            let shotCount = shot.count.clamped(1, maxCount)
            if let last = out.last, last.stateId == source.id, last.memberId == shot.id,
               last.extraSeconds == arrival, last.step.count + shotCount <= maxCount {
                out[out.count - 1] = last.with { $0.step.count = last.step.count + shotCount }
            } else {
                if out.count == slots { break }
                out.append(GeneratedVisit(step: shot.with { $0.id = "visit-\(out.count)"; $0.count = shotCount },
                                          stateId: source.id, memberId: shot.id, extraSeconds: arrival))
            }
            let destination = try Self.destination(of: source, random: &random)
            guard let next = byId[destination] else { throw GenerateError.invalid }
            arrival = source.extraTo(destination)
            state = next
        }
        return out
    }

    // Keep the routes of the first chosen state, and point all incoming routes to it.
    func group(_ ids: [String]) -> RandomGraph {
        let selected = ids.distinct().compactMap { id in states.first { $0.id == id } }
        if selected.count < 2 { return self }
        let first = selected[0]
        let absorbed = Set(selected.dropFirst().map(\.id))
        return with {
            $0.startId = start.map { absorbed.contains($0.id) } == true ? first.id : start?.id
            $0.states = states.filter { !absorbed.contains($0.id) }.map { state in
                var routes: [(String, Int)] = []
                for (id, chance) in state.orderedChances {
                    let to = absorbed.contains(id) ? first.id : id
                    if let i = routes.firstIndex(where: { $0.0 == to }) { routes[i].1 += chance }
                    else { routes.append((to, chance)) }
                }
                return state.with {
                    $0.setChances(routes)
                    $0.extraSeconds = state.remapExtras { absorbed.contains($0) ? first.id : $0 }
                    $0.members = state.id == first.id ? selected.flatMap(\.members) : state.members
                }
            }
        }
    }

    func ungroup(_ state: DrillState) -> RandomGraph {
        if state.members.count < 2 { return self }
        let singles: [DrillState] = state.members.enumerated().map { index, step in
            if index == 0 { return state.with { $0.members = [step] } }
            var single = DrillState(members: [step], x: state.x + Float(76 * (index % 3)), y: state.y + Float(80 * (1 + index / 3)))
            single.setChances(state.orderedChances.map { ($0.0 == state.id ? single.id : $0.0, $0.1) })
            single.extraSeconds = state.remapExtras { $0 == state.id ? single.id : $0 }
            return single
        }
        return with { $0.states = states.flatMap { $0.id == state.id ? singles : [$0] } }
    }

    func removeMember(_ state: DrillState, memberId: String) -> RandomGraph {
        let kept = state.members.filter { $0.id != memberId }
        if !kept.isEmpty { return replace(state.with { $0.members = kept }) }
        // When a destination is deleted, its chance returns to its source's self-loop.
        let remaining: [DrillState] = states.filter { $0.id != state.id }.map { source in
            guard let removed = source.chances[state.id] else { return source }
            var routes = source.orderedChances.filter { $0.0 != state.id }
            if removed != 0 {
                let own = source.chances[source.id] ?? 0
                if let i = routes.firstIndex(where: { $0.0 == source.id }) { routes[i].1 = own + removed }
                else { routes.append((source.id, own + removed)) }
            }
            return source.with { $0.setChances(routes); $0.extraSeconds.removeValue(forKey: state.id) }
        }
        return with {
            $0.states = remaining
            $0.startId = start?.id == state.id ? remaining.first?.id : startId
        }
    }

    func duplicate() -> RandomGraph {
        let idMap = Dictionary(states.map { ($0.id, newId()) }, uniquingKeysWith: { first, _ in first })
        return with {
            $0.startId = startId.flatMap { idMap[$0] }
            $0.states = states.map { state in
                state.with {
                    $0.id = idMap[state.id]!
                    $0.members = state.members.map { member in member.with { $0.id = newId() } }
                    $0.setChances(state.orderedChances.map { (idMap[$0.0] ?? $0.0, $0.1) })
                    $0.extraSeconds = state.remapExtras { idMap[$0] ?? $0 }
                }
            }
        }
    }
}

private func duplicateLetters<T, K: Hashable>(_ groups: [[T]], id: (T) -> K) -> [K: String] {
    var out: [K: String] = [:]
    for matches in groups where matches.count > 1 {
        for (index, item) in matches.enumerated() { out[id(item)] = badgeLetter(index + 1) }
    }
    return out
}

private func badgeLetter(_ ordinal: Int) -> String {
    var number = ordinal
    var letters: [Character] = []
    while number > 0 {
        number -= 1
        letters.append(Character(UnicodeScalar(UInt8(65 + number % 26))))
        number /= 26
    }
    return String(letters.reversed())
}
