import Foundation

struct MachineVisit: Hashable, Sendable {
    let wheelA: Int
    let wheelB: Int
    let pan: Int
    let elevation: Int
    let count: Int
    let timing: Int
    let recovery: Bool
    let selectionIndex: Int

    func with(count: Int? = nil, timing: Int? = nil) -> MachineVisit {
        MachineVisit(wheelA: wheelA, wheelB: wheelB, pan: pan, elevation: elevation, count: count ?? self.count,
                     timing: timing ?? self.timing, recovery: recovery, selectionIndex: selectionIndex)
    }
}

/// A drill as the Y1 receives it: one entry per visit.
struct Y1Program: Hashable, Sendable {
    let entries: [MachineVisit]
    var model: MachineModel = .Y1
    var testShot: Bool = false
    var valid: Bool { entries.allSatisfy(model.tables.accepts) }

    func payload(compensateCount: Bool = true) -> [UInt8] {
        var out: [UInt8] = [0x18, testShot ? 0 : 1]
        for entry in entries {
            var body: [UInt8] = []
            body.field(0x18, entry.wheelA)
            body.field(0x20, entry.wheelB)
            body.field(0x28, entry.pan)
            body.field(0x30, entry.elevation)
            body.field(0x38, compensateCount && entry.count >= 2 ? entry.count + 1 : entry.count)
            body.field(0x40, entry.timing)
            body.field(0x48, entry.recovery ? 1 : 0)
            out.field(0x22, body.count)
            out += body
        }
        out.field(0x28, 0)
        return out
    }

    func withFeeds(_ feeds: [Int]) -> Y1Program {
        Y1Program(entries: entries.map { entry in
            feeds.indices.contains(entry.selectionIndex) ? entry.with(timing: 10 - feeds[entry.selectionIndex]) : entry
        }, model: model, testShot: testShot)
    }

    func withExtraSeconds(_ extras: [Int]) -> Y1Program {
        Y1Program(entries: entries.enumerated().map { index, entry in
            guard let extra = extras.at(index), extra > 0 else { return entry }
            return entry.with(timing: ProgramLevels.timing(10 - entry.timing, extra: extra))
        }, model: model, testShot: testShot)
    }

    func selectionVisit(_ report: FeedReport) -> Int? { report.visitFor(entries.count).map { entries[$0].selectionIndex } }

    /// A report names the visit of the ball just fed and how many of its balls have gone. Nil when the report does not
    /// fit this program.
    func nextBall(_ report: FeedReport) -> NextBall? {
        guard let visit = report.visitFor(entries.count) else { return nil }
        let fed = (report.countAtVisit ?? 0).atLeast(0)
        return fed < entries[visit].count ? NextBall(visit: visit, fed: fed) : NextBall(visit: (visit + 1) % entries.count)
    }
}

struct NextBall: Hashable, Sendable {
    let visit: Int
    var fed: Int = 0
}

private extension Array where Element == UInt8 {
    mutating func field(_ tag: UInt8, _ value: Int) {
        append(tag)
        var rest = value
        while rest >= 128 {
            append(UInt8((rest & 127) | 128))
            rest >>= 7
        }
        append(UInt8(rest))
    }
}

/// A message for the user when a drill cannot become a program.
struct ProgramError: LocalizedError, Hashable, Sendable {
    let message: String
    var errorDescription: String? { message }
}

private func require(_ condition: Bool, _ message: @autoclosure () -> String) throws {
    if !condition { throw ProgramError(message: message()) }
}

let elevationRaw = MachineModel.Y1.tables.elevations

func advancedLevelForNeo(_ level: Int) -> Int { MachineModel.Y1.tables.levelForNeo(level) }

func wheelPair(_ speed: Int, _ spin: Int, neo: Bool = false) -> (a: Int, b: Int) {
    MachineModel.Y1.tables.wheelPair(speed, spin, neo: neo)
}

extension BasicShot {
    func randomAims() -> [Float] {
        switch runMode {
        case .TWO_LINE_RANDOM: [-width, width]
        default: ProgramLevels.aim.filter { abs($0) <= width + 1e-3 }
        }
    }
}

struct RandomAims {
    static let MaxRun = 3
    private let aims: [Float]
    private var last: Float? = nil
    private var run = 0

    init(_ aims: [Float]) { self.aims = aims }

    mutating func next(_ random: inout KotlinRandom) -> Float {
        let options = aims.filter { run < Self.MaxRun || $0 != last }
        let aim = random.element(of: options)
        run = aim == last ? run + 1 : 1
        last = aim
        return aim
    }
}

/// The last visit never has the same aim as the first, so the loop keeps to RandomAims.MaxRun where it starts again.
func randomVisits(_ aims: [Float], _ random: inout KotlinRandom, limit: Int = RandomGraph.LoopLength) -> [(aim: Float, count: Int)] {
    var draw = RandomAims(aims)
    var visits: [(aim: Float, count: Int)] = []
    while true {
        let aim = draw.next(&random)
        if let last = visits.last, last.aim == aim {
            visits[visits.count - 1] = (aim, last.count + 1)
        } else if visits.count < limit {
            visits.append((aim, 1))
        } else {
            break
        }
    }
    while visits.count > 1 && visits.last!.aim == visits.first!.aim { visits.removeLast() }
    return visits
}

extension BasicShot {
    func positions(_ random: inout KotlinRandom, model: MachineModel = .Y1, neo: Bool = false) throws -> [(pan: Int, count: Int)] {
        let pan = { (aim: Float) in try ShotGeometry.pan(aim, neo: neo, model: model) }
        switch runMode {
        case .TWO_LINE:
            return [(try pan(-width), 1), (try pan(width), 1)]
        case .SWEEP:
            let side = neo ? model.tables.neoPans : model.tables.pans
            return (side + side.dropFirst().dropLast().reversed()).map { ($0, 1) }
        case .TWO_LINE_RANDOM, .OSCILLATE:
            return try randomVisits(randomAims(), &random).map { (try pan($0.aim), $0.count) }
        default:
            return [(try pan(aim), 1)]
        }
    }

    func entry(pan: Int, count: Int, index: Int, model: MachineModel = .Y1, neo: Bool = false) throws -> MachineVisit {
        try require((neo ? ProgramLevels.neoSpeed : ProgramLevels.speed).contains(speed) && ProgramLevels.spin.contains(spin) &&
                    ProgramLevels.angle.contains(angle) && ProgramLevels.feed.contains(feed) &&
                    (neo ? 1...20 : ProgramLevels.count).contains(count),
                    "Check the settings for shot \(index + 1).")
        let wheels = model.tables.wheelPair(speed, spin, neo: neo)
        return MachineVisit(wheelA: wheels.a, wheelB: wheels.b, pan: pan, elevation: model.tables.elevation(angle), count: count,
                            timing: 10 - feed, recovery: recoveryCheck && runMode != .NORMAL, selectionIndex: index)
    }

    func testPan(_ model: MachineModel = .Y1) throws -> Int {
        var random = KotlinRandom(seed: 0)
        return try positions(&random, model: model)[0].pan
    }
}

func testShotProgram(_ step: Step, sport: Sport = .Tennis) -> Result<Y1Program, Error> {
    Result {
        try require((1...15).contains(step.target), "Choose a court target before testing.")
        let shot = BasicShot(speed: step.speed, angle: step.angle, spin: step.spin, feed: step.feed)
        let model = sport.machine
        let pan = try ShotGeometry.pan(step.heading, model: model)
        return Y1Program(entries: [try shot.entry(pan: pan, count: 1, index: 0, model: model)], model: model, testShot: true)
    }
}

func testShotProgram(_ shot: BasicShot, sport: Sport = .Tennis) -> Result<Y1Program, Error> {
    Result {
        let model = sport.machine
        let pan = try shot.testPan(model)
        let entry = try shot.with { $0.recoveryCheck = false }.entry(pan: pan, count: 1, index: 0, model: model)
        return Y1Program(entries: [entry], model: model, testShot: true)
    }
}

func machineProgram(_ drill: Drill?, _ preset: Preset?, seed: Int) -> Result<Y1Program, Error> {
    Result {
        var random = KotlinRandom(seed: seed)
        let sport = drill?.customBag?.sport ?? drill?.placement.sport ?? preset?.placement.sport ?? .Tennis
        let model = sport.machine
        var entries: [MachineVisit] = []
        if let shot = drill?.shot {
            entries = try shot.positions(&random, model: model).map {
                try shot.entry(pan: $0.pan, count: $0.count, index: 0, model: model)
            }
        } else if let drill {
            entries = try drill.steps.enumerated().map { index, step in
                try require((1...15).contains(step.target), "Choose a court target for shot \(index + 1).")
                let pan = try ShotGeometry.pan(step.heading, model: model)
                return try BasicShot(speed: step.speed, angle: step.angle, spin: step.spin, feed: step.feed)
                    .entry(pan: pan, count: step.count.clamped(to: ProgramLevels.count), index: index, model: model)
            }
        } else if let preset {
            for (index, shot) in preset.shots.enumerated() {
                for position in try shot.positions(&random, model: model) {
                    let count = min(preset.visits[index].count * position.count, ProgramLevels.count.upperBound)
                    entries.append(try shot.entry(pan: position.pan, count: count, index: index, model: model))
                }
            }
        }
        try require(!entries.isEmpty, "Add a shot to this drill before starting.")
        let program = Y1Program(entries: entries, model: model)
        try require(program.valid, "This drill has values the \(model.label) can't take.")
        return program
    }
}
