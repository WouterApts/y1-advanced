struct Step: Codable, Hashable, Sendable, Copyable, Identifiable {
    var target: Int
    var id: String = newId()
    var count: Int = 1
    var speed: Int = 10
    var angle: Int = 25
    var interval: Int = 1
    var feed: Int = 7
    var spin: Int = 0
    var aim: Float? = nil

    init(_ target: Int, id: String = newId(), count: Int = 1, speed: Int = 10, angle: Int = 25, interval: Int = 1,
         feed: Int = 7, spin: Int = 0, aim: Float? = nil) {
        self.target = target; self.id = id; self.count = count; self.speed = speed; self.angle = angle
        self.interval = interval; self.feed = feed; self.spin = spin; self.aim = aim
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        target = try c.decode(Int.self, forKey: .target)
        id = try c.value(.id, or: newId())
        count = try c.value(.count, or: 1)
        speed = try c.value(.speed, or: 10)
        angle = try c.value(.angle, or: 25)
        interval = try c.value(.interval, or: 1)
        feed = try c.value(.feed, or: 7)
        spin = try c.value(.spin, or: 0)
        aim = try c.decodeIfPresent(Float.self, forKey: .aim)
    }

}

enum DrillType: String, Codable, CaseIterable, Sendable {
    case Sequence, Dynamic, Custom

    var label: String {
        switch self {
        case .Sequence: "Sequence"
        case .Dynamic: "Dynamic"
        case .Custom: "Quick Shot"
        }
    }

    var ordinal: Int { Self.allCases.firstIndex(of: self)! }
}

/// The longest name the name fields take. About this many characters fit in two lines of the selected drill on Home, at
/// its smallest title size, on a 411 pt wide phone.
let DrillNameMaxLength = 60

struct Drill: Codable, Hashable, Sendable, Copyable, Identifiable {
    var name: String
    var id: String = newId()
    var steps: [Step] = []
    var bagPosition: BagPosition? = nil
    var customBag: CustomBagPosition? = nil
    /// Set for a quick shot, which repeats one shot. Other drills use steps.
    var shot: BasicShot? = nil
    var graph: RandomGraph? = nil
    var tags: [String] = []
    /// Epoch milliseconds.
    var updatedAt: Int = 0
    var note: String = ""

    init(_ name: String, id: String = newId(), steps: [Step] = [], bagPosition: BagPosition? = nil,
         customBag: CustomBagPosition? = nil, shot: BasicShot? = nil, graph: RandomGraph? = nil, tags: [String] = [],
         updatedAt: Int = 0, note: String = "") {
        self.name = name; self.id = id; self.steps = steps; self.bagPosition = bagPosition; self.customBag = customBag
        self.shot = shot; self.graph = graph; self.tags = tags; self.updatedAt = updatedAt; self.note = note
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = try c.decode(String.self, forKey: .name)
        id = try c.value(.id, or: newId())
        steps = try c.value(.steps, or: [])
        bagPosition = try c.decodeIfPresent(BagPosition.self, forKey: .bagPosition)
        customBag = try c.decodeIfPresent(CustomBagPosition.self, forKey: .customBag)
        shot = try c.decodeIfPresent(BasicShot.self, forKey: .shot)
        graph = try c.decodeIfPresent(RandomGraph.self, forKey: .graph)
        tags = try c.value(.tags, or: [])
        updatedAt = try c.value(.updatedAt, or: 0)
        note = try c.value(.note, or: "")
    }


    var placement: BagPosition { bagPosition ?? .BASELINE }
    var placementLabel: String { customBag?.name ?? placement.description }
    var balls: Int { steps.reduce(0) { $0 + $1.count } }
    var runnable: Bool { shot != nil || !steps.isEmpty || graph?.start != nil }
    var type: DrillType {
        if graph != nil { return .Dynamic }
        if shot != nil { return .Custom }
        return .Sequence
    }
    var shots: [BasicShot] {
        if let shot { return [shot] }
        return steps.map { BasicShot(speed: $0.speed, angle: $0.angle, spin: $0.spin, feed: $0.feed) }
    }

    func move(from: Int, to: Int) -> Drill {
        guard steps.indices.contains(from), steps.indices.contains(to), from != to else { return self }
        return with { $0.steps = steps.moving(from: from, to: to) }
    }

    func duplicate(_ newName: String) -> Drill {
        with {
            $0.name = newName.trimmed.ifBlank("Untitled drill")
            $0.id = newId()
            $0.steps = steps.map { step in step.with { $0.id = newId() } }
            $0.graph = graph?.duplicate()
            $0.tags = cleanTags(tags)
        }
    }
}

enum RunMode: String, Codable, CaseIterable, Sendable {
    case NORMAL, OSCILLATE, SWEEP, TWO_LINE, TWO_LINE_RANDOM

    var label: String {
        switch self {
        case .NORMAL: "Single"
        case .OSCILLATE: "Random"
        case .SWEEP: "Sweep"
        case .TWO_LINE: "2-Line"
        case .TWO_LINE_RANDOM: "2-Line Random"
        }
    }

    var symmetric: Bool { self == .TWO_LINE || self == .TWO_LINE_RANDOM || self == .OSCILLATE }
    var random: Bool { self == .TWO_LINE_RANDOM || self == .OSCILLATE }
    var defaultWidth: Float { 5 }

    static let selectable: [RunMode] = [.NORMAL, .TWO_LINE, .TWO_LINE_RANDOM, .SWEEP, .OSCILLATE]
    static let widths: [Float] = ProgramLevels.aim.filter { $0 > 0 }
    /// Two lines can stand at any fine width. Random keeps to `widths`, because it draws its aims from the usual steps.
    static let fineWidths: [Float] = ProgramLevels.fineAim.filter { $0 >= widths[0] }
}

struct BasicShot: Codable, Hashable, Sendable, Copyable {
    var speed: Int = 3
    var angle: Int = 60
    var spin: Int = 0
    var feed: Int = 3
    var runMode: RunMode = .NORMAL
    var recoveryCheck: Bool = false
    var aim: Float = 0
    /// The ± width of a two-sided pattern. Single uses `aim` instead. Nil gives the pattern's default width.
    var spread: Float? = nil

    init(speed: Int = 3, angle: Int = 60, spin: Int = 0, feed: Int = 3, runMode: RunMode = .NORMAL,
         recoveryCheck: Bool = false, aim: Float = 0, spread: Float? = nil) {
        self.speed = speed; self.angle = angle; self.spin = spin; self.feed = feed; self.runMode = runMode
        self.recoveryCheck = recoveryCheck; self.aim = aim; self.spread = spread
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        speed = try c.value(.speed, or: 3)
        angle = try c.value(.angle, or: 60)
        spin = try c.value(.spin, or: 0)
        feed = try c.value(.feed, or: 3)
        runMode = try c.value(.runMode, or: .NORMAL)
        recoveryCheck = try c.value(.recoveryCheck, or: false)
        aim = try c.value(.aim, or: 0)
        spread = try c.decodeIfPresent(Float.self, forKey: .spread)
    }


    func details() -> [(String, String)] {
        [("Speed", "\(speed)"), ("Feed", "\(feed)"), ("Angle", "\(angle)°"), ("Spin", "\(spin)")]
    }

    var width: Float { (spread ?? runMode.defaultWidth).clamped(RunMode.widths.first!, RunMode.widths.last!) }

    func withMode(_ mode: RunMode) -> BasicShot {
        let twoLine: Set<RunMode> = [.TWO_LINE, .TWO_LINE_RANDOM]
        return with {
            $0.runMode = mode
            $0.spread = (twoLine.contains(mode) && twoLine.contains(runMode)) ? spread : nil
        }
    }
}

let CUSTOM_ID = "custom"

/// The Quick Shot a sport starts with until one is saved. Drills read from JSON still use BasicShot's defaults for
/// missing fields.
func firstQuickShot(_ sport: Sport) -> Drill {
    Drill("Quick Shot", id: CUSTOM_ID, bagPosition: sport.newDrillBag,
          shot: BasicShot(speed: sport == .Pickleball ? 8 : 10, angle: 30, spin: 0, feed: 7, runMode: .TWO_LINE, aim: 0))
}

func uniqueName(_ base: String, _ taken: [String]) -> String {
    let used = Set(taken.map { $0.trimmed.lowercased() })
    let clean = base.trimmed.ifBlank("Untitled drill")
    if !used.contains(clean.lowercased()) { return clean }
    var n = 2
    while used.contains("\(clean) \(n)".lowercased()) { n += 1 }
    return "\(clean) \(n)"
}

func copyName(_ base: String, _ taken: [String]) -> String {
    let clean = base.trimmed.ifBlank("Untitled drill")
    return uniqueName("\(clean) - copy", taken)
}

extension Drill {
    var sport: Sport { customBag?.sport ?? placement.sport }

    func syncCustomBag(_ updated: CustomBagPosition) -> Drill {
        customBag?.id == updated.id ? withBag(placement, updated) : self
    }
}
