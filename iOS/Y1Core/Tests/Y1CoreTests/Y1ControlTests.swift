import XCTest
@testable import Y1Core

func hex(_ bytes: [UInt8]) -> String { bytes.map { String(format: "%02x", $0) }.joined() }
func spaced(_ bytes: [UInt8]) -> String { bytes.map { String(format: "%02x", $0) }.joined(separator: " ") }
func bytes(_ hex: String) -> [UInt8] {
    let clean = hex.replacingOccurrences(of: " ", with: "")
    return stride(from: 0, to: clean.count, by: 2).map {
        let start = clean.index(clean.startIndex, offsetBy: $0)
        return UInt8(clean[start..<clean.index(start, offsetBy: 2)], radix: 16)!
    }
}

final class Y1ControlTests: XCTestCase {
    private let capable = ControlState(available: true)
    private func compile(_ drill: Drill) throws -> Y1Program { try machineProgram(drill, nil, seed: 42).get() }
    // Programs Neo sent on court, rebuilt with Neo's speeds and pans.
    private func neoStep(_ target: Int, _ speed: Int, count: Int = 1) -> Step {
        Step(target, count: count, speed: speed, angle: 45, interval: 3, feed: 3, spin: 0)
    }
    private func compileNeo(_ steps: [Step]) -> Y1Program {
        Y1Program(entries: steps.enumerated().map { i, step in
            try! BasicShot(speed: step.speed, angle: step.angle, spin: step.spin, feed: step.feed)
                .entry(pan: try! ShotGeometry.pan(step.heading, neo: true), count: step.count, index: i, neo: true)
        })
    }
    private var repeated: Y1Program { compileNeo([neoStep(3, 1), neoStep(4, 1), neoStep(3, 1, count: 3)]) }
    private var ready: ControlState { capable.with { $0.program = repeated } }

    func testReportedCountAdvancesAtTheSameTargetAndSurvivesPauseAndIdle() {
        var control = ready
        var previous = FeedReport(state: .Idle)
        func sample(_ value: String) -> Int? {
            let report = previous.update(bytes(value), 0)
            control = control.onReport(report, previous)
            previous = report
            return control.y1Count
        }
        XCTAssertNil(sample("180128033004"))
        XCTAssertNil(sample("180128033004"))
        XCTAssertEqual(1, sample("1801280330013801"))
        XCTAssertEqual(2, sample("18012001280330023801"))
        XCTAssertEqual(3, sample("18012002280330033801"))
        XCTAssertEqual(3, sample("18022002280330033801"))
        XCTAssertEqual(3, sample("18012002280330033801"))
        XCTAssertEqual(4, sample("18012002280330043802"))
        XCTAssertEqual(4, sample("18012002280330043802"))
        XCTAssertEqual(4, sample("180228033004"))
        XCTAssertEqual(4, sample("1803"))
    }

    func testConfigurationMatchesThePhysicalCapture() {
        let captured = "1801221218930120930128b41030a113380140074800" +
            "221218930120930128ba0e30a113380140074800" +
            "221218930120930128b41030a1133803400748002800"
        XCTAssertEqual(captured, hex(repeated.payload(compensateCount: false)))
    }

    func testTwoTargetProgramMatchesTheNeoCapture() {
        let captured = "1801221218930120930128b41030a113380140074800" +
            "2212189a01209a0128ba0e30a1133802400748002800"
        let program = compileNeo([neoStep(3, 1), neoStep(4, 2, count: 2)])
        XCTAssertEqual(captured, hex(program.payload(compensateCount: false)))
    }

    func testEditedAndRepeatedVisitsKeepTheirOrderAndSettings() throws {
        let steps = [Step(15, count: 4, speed: 4, angle: 15, feed: 4, spin: 1),
                     Step(15, count: 2, speed: 3, angle: 60, feed: 3, spin: -1)]
        let program = try compile(Drill("Backhand", steps: steps))
        XCTAssertEqual(MachineVisit(wheelA: 184, wheelB: 170, pan: 1400, elevation: 1630, count: 4, timing: 6, recovery: false,
                                    selectionIndex: 0), program.entries[0])
        XCTAssertEqual(MachineVisit(wheelA: 160, wheelB: 174, pan: 1400, elevation: 2900, count: 2, timing: 7, recovery: false,
                                    selectionIndex: 1), program.entries[1])
        let renamed = steps.map { s in s.with { $0.id = "new" } }
        XCTAssertEqual(program, try compile(Drill("Renamed", steps: renamed)))
        XCTAssertNotEqual(program, try compile(Drill("Reversed", steps: steps.reversed())))
        XCTAssertThrowsError(try machineProgram(Drill("Invalid", steps: [Step(16)]), nil, seed: 42).get())
    }

    private func compileNeo(_ shot: BasicShot) -> Y1Program {
        var random = KotlinRandom(seed: 42)
        return Y1Program(entries: try! shot.positions(&random, neo: true).map {
            try! shot.entry(pan: $0.pan, count: $0.count, index: 0, neo: true)
        })
    }

    func testAdvancedSpeedsUseTwelveLevelsAndConvertFromNeo() {
        XCTAssertEqual([154, 164, 174, 184, 196, 206, 212, 218, 224, 232, 240, 250], ProgramLevels.speed.map { wheelPair($0, 0).a })
        XCTAssertEqual([147, 154, 168, 182, 196, 205, 224, 238, 250], ProgramLevels.neoSpeed.map { wheelPair($0, 0, neo: true).a })
        XCTAssertEqual([1, 1, 2, 4, 5, 6, 9, 11, 12], ProgramLevels.neoSpeed.map(advancedLevelForNeo))
        for level in ProgramLevels.speed {
            for spin in ProgramLevels.spin {
                let wheels = wheelPair(level, spin)
                XCTAssertTrue(max(wheels.a, wheels.b) <= 250 && min(wheels.a, wheels.b) >= 140)
            }
        }
    }

    func testNextBallFollowsTheReportsOfTheThreeFourThreeRun() {
        let program = Y1Program(entries: [1, 1, 3].enumerated().map {
            MachineVisit(wheelA: 154, wheelB: 154, pan: 2100, elevation: 2465, count: $0.element, timing: 7, recovery: false,
                         selectionIndex: $0.offset)
        })
        func next(_ value: String) -> NextBall? { program.nextBall(FeedReport().update(bytes(value), 0)) }
        XCTAssertEqual(NextBall(visit: 1), next("18 01 28 03 30 01 38 01"))
        XCTAssertEqual(NextBall(visit: 2), next("18 01 20 01 28 03 30 02 38 01"))
        XCTAssertEqual(NextBall(visit: 2, fed: 1), next("18 01 20 02 28 03 30 03 38 01"))
        XCTAssertEqual(NextBall(visit: 2, fed: 2), next("18 01 20 02 28 03 30 04 38 02"))
        XCTAssertEqual(NextBall(visit: 0), next("18 01 20 02 28 03 30 05 38 03"))
        XCTAssertEqual(NextBall(visit: 0), next("18 02 28 03 30 04"))
        XCTAssertNil(next("18 01 20 01 28 02 30 01"))
        XCTAssertNil(next("18 03"))
    }

    func testTossMatchesNeoAndATwoLineReportsOneSelectedShot() throws {
        func compileShot(_ shot: BasicShot) throws -> Y1Program { try compile(Drill("Shot", shot: shot)) }
        let toss = compileNeo(BasicShot(speed: 2))
        XCTAssertEqual("18012212189a01209a0128b41030d4163801400748002800", hex(toss.payload()))
        let wide = try compileShot(BasicShot(runMode: .TWO_LINE, recoveryCheck: true, spread: 10))
        XCTAssertEqual([2700, 1400], wide.entries.map(\.pan))
        XCTAssertTrue(wide.entries.allSatisfy(\.recovery))
        XCTAssertEqual(0, wide.selectionVisit(FeedReport(state: .Active, visitIndex: 1, visitCount: 2)))
        XCTAssertNil(wide.selectionVisit(FeedReport(state: .Active, visitIndex: 0, visitCount: 3)))
        let sweep = try compileShot(BasicShot(runMode: .SWEEP))
        XCTAssertEqual([2700, 2400, 2100, 1850, 1400, 1850, 2100, 2400], sweep.entries.map(\.pan))
    }

    func testTwoLineSendsBothSidesOfItsWidth() throws {
        func pans(_ shot: BasicShot) throws -> [Int] { try compile(Drill("Shot", shot: shot)).entries.map(\.pan) }
        XCTAssertEqual([2400, 1850], try pans(BasicShot(runMode: .TWO_LINE)))
        XCTAssertEqual([2250, 1975], try pans(BasicShot(runMode: .TWO_LINE, spread: 2.5)))
        XCTAssertEqual([2550, 1625], try pans(BasicShot(runMode: .TWO_LINE, spread: 7.5)))
        XCTAssertEqual([2700, 1400], try pans(BasicShot(runMode: .TWO_LINE, spread: 10)))
    }

    func testSwitchingPatternKeepsTheWidthOnlyBetweenTheTwo2Lines() {
        let narrow = BasicShot(runMode: .TWO_LINE, aim: -5, spread: 7.5)
        XCTAssertEqual(7.5, narrow.withMode(.TWO_LINE_RANDOM).width)
        XCTAssertEqual(5, narrow.withMode(.OSCILLATE).width)
        XCTAssertEqual(5, narrow.withMode(.OSCILLATE).withMode(.TWO_LINE).width)
        XCTAssertEqual(-5, narrow.withMode(.NORMAL).aim)
    }

    func testRandomTwoLineAlternatesRunsOfAtMostThreeAndLoopsCleanly() throws {
        let programs = try (0..<40).map { seed in
            try machineProgram(Drill("Shot", shot: BasicShot(runMode: .TWO_LINE_RANDOM)), nil, seed: seed).get()
        }
        for program in programs {
            let visits = program.entries
            XCTAssertTrue((2...RandomGraph.LoopLength).contains(visits.count))
            XCTAssertTrue(visits.allSatisfy { [2400, 1850].contains($0.pan) && (1...RandomAims.MaxRun).contains($0.count) })
            let loop = visits + [visits[0]]
            for i in 0..<(loop.count - 1) { XCTAssertNotEqual(loop[i].pan, loop[i + 1].pan) }
        }
        XCTAssertTrue(Set(programs.map { $0.entries.map { "\($0.pan)x\($0.count)" } }).count > 30)
        XCTAssertTrue(programs.contains { $0.entries.contains { $0.count == RandomAims.MaxRun } })
    }

    func testRandomDrawsAimLevelsWithinItsWidthAndDiffersEachStart() throws {
        func program(_ seed: Int, spread: Float? = nil) throws -> Y1Program {
            try machineProgram(Drill("Shot", shot: BasicShot(runMode: .OSCILLATE, spread: spread)), nil, seed: seed).get()
        }
        let allPans = Set(ProgramLevels.aim.map { try! ShotGeometry.pan($0) })
        let full = try (0..<20).map { try program($0, spread: 10) }
        for p in full {
            XCTAssertTrue((20...RandomGraph.LoopLength).contains(p.entries.count))
            XCTAssertTrue(p.entries.allSatisfy { allPans.contains($0.pan) && (1...RandomAims.MaxRun).contains($0.count) })
            let loop = p.entries + [p.entries[0]]
            for i in 0..<(loop.count - 1) { XCTAssertNotEqual(loop[i].pan, loop[i + 1].pan) }
        }
        XCTAssertEqual(allPans, Set(full.flatMap { $0.entries.map(\.pan) }))
        XCTAssertEqual(20, Set(full.map { $0.entries.map(\.pan) }).count)
        XCTAssertEqual(Set([2250, 2100, 1975]), Set(try program(3, spread: 2.5).entries.map(\.pan)))
    }

    func testEveryWheelAngleAndFeedLevelMatchesNeoOnTheVirtualY1() throws {
        let url = try XCTUnwrap(Bundle.module.url(forResource: "neo-shot-settings", withExtension: "tsv"))
        let rows = try String(contentsOf: url, encoding: .utf8).split(separator: "\n").dropFirst()
        XCTAssertFalse(rows.isEmpty)
        for row in rows {
            let parts = row.split(separator: "\t").map(String.init)
            let shot = BasicShot(speed: Int(parts[0])!, angle: Int(parts[2])!, spin: Int(parts[1])!, feed: Int(parts[3])!)
            var payload = compileNeo(shot).payload()
            // Neo's editor Test uses 0 here. Its session upload uses 1.
            XCTAssertEqual(1, payload[1])
            payload[1] = 0
            XCTAssertEqual(parts[4], hex(payload), String(row))
            // A test shot sends the same visit as the session upload of the same shot.
            var session = try compile(Drill("Shot", shot: shot)).payload()
            session[1] = 0
            XCTAssertEqual(session, try testShotProgram(shot).get().payload(), String(row))
        }
    }

    func testTestShotProgramForcesSingleBallAndControlStatePermitsOnlyWhenIdle() throws {
        let step = Step(15, count: 5, speed: 3, angle: 15, feed: 4, spin: 1)
        let built = try testShotProgram(step).get()
        XCTAssertTrue(built.testShot)
        XCTAssertEqual(1, built.entries.count)
        XCTAssertEqual(1, built.entries[0].count)
        XCTAssertEqual(0, built.payload()[1])
        XCTAssertThrowsError(try testShotProgram(Step(0)).get())

        XCTAssertTrue(capable.permits(.TestShot, .Idle, false))
        XCTAssertFalse(capable.permits(.TestShot, .Active, false))
        XCTAssertFalse(ready.permits(.TestShot, .Idle, false))
        let queued = capable.begin(.TestShot, .Idle, false).with { $0.program = built }
        XCTAssertTrue(queued.testingShot(.Idle))
        XCTAssertEqual(queued, queued.onReport(.Idle, .Unknown))
        XCTAssertEqual(capable, queued.beforeWrite())
        XCTAssertTrue(queued.beforeWrite().permits(.TestShot, .Idle, false))
        XCTAssertFalse(queued.beforeWrite().permits(.TestShot, .Paused, false))
        XCTAssertFalse(queued.beforeWrite().permits(.TestShot, .Idle, true))
        XCTAssertFalse(queued.permits(.TestShot, .Idle, false))
        XCTAssertEqual(built.payload(), Y1Command.TestShot.payload(queued.program))
        let testing = queued.with { $0.sent = true }
        XCTAssertFalse(testing.configured)
        let start = testing.onWriteResponse(1000)
        XCTAssertTrue(start.testingShot(.Idle))
        XCTAssertEqual(.TestPlay, start.pending)
        XCTAssertFalse(start.configured)
        XCTAssertEqual(built, start.program)
        XCTAssertFalse(start.sent)
        XCTAssertEqual(500, start.writeDelayMs(1000))
        XCTAssertEqual(0, start.writeDelayMs(1500))
        XCTAssertEqual(start, start.onWriteResponse(1200))
        XCTAssertEqual("fff1", Y1Command.TestPlay.channel)
        XCTAssertEqual([0x18, 1], Y1Command.TestPlay.payload(start.program))
        let before = start.beforeWrite()
        XCTAssertTrue(before.permits(.TestPlay, .Idle, false))
        XCTAssertFalse(before.permits(.TestPlay, .Active, false))
        XCTAssertFalse(before.permits(.TestPlay, .Paused, false))
        XCTAssertFalse(before.permits(.TestPlay, .Idle, true))
        XCTAssertFalse(before.with { $0.leaving = true }.permits(.TestPlay, .Idle, false))
        let playing = start.with { $0.sent = true }
        let waiting = playing.onWriteResponse()
        XCTAssertTrue(waiting.testingShot(.Idle))
        XCTAssertEqual(.TestPlay, waiting.pending)
        let settled = waiting.onReport(.Active, .Idle)
        XCTAssertTrue(settled.testingShot(.Active))
        XCTAssertFalse(settled.testingShot(.Idle))
        XCTAssertFalse(settled.testingShot(.Unknown))
        XCTAssertEqual(settled, playing.onReport(.Active, .Idle).onWriteResponse())
        XCTAssertNil(settled.program)
        XCTAssertNil(settled.pending)
        // The Y1 stops after the ball. Another shot is refused until a second report confirms it, so the button waits too.
        let idle = FeedReport(state: .Idle)
        let stopped = settled.onReport(idle, FeedReport(state: .Active), 5_000)
        XCTAssertFalse(stopped.permits(.TestShot, .Idle, false))
        XCTAssertTrue(stopped.testingShot(.Idle))
        let confirmed = stopped.onReport(idle, idle, 6_000)
        XCTAssertTrue(confirmed.permits(.TestShot, .Idle, false))
        XCTAssertFalse(confirmed.testingShot(.Idle))
    }

    func testRandomizedSessionUploadsTheDisplayedRouteAndRestoresFromItsSeed() throws {
        let group = DrillState(members: [Step(1, feed: 4), Step(5, feed: 7)], x: 0, y: 0)
        let drill = Drill("Corners", graph: RandomGraph(states: [group]))
        let plan = prepareTraining(drill, nil, seed: 42)
        let steps = try XCTUnwrap(plan.drill).steps
        let program = try plan.program.get()
        XCTAssertEqual(RandomGraph.LoopLength, steps.count)
        XCTAssertTrue(steps.reduce(0) { $0 + $1.count } > RandomGraph.LoopLength)
        XCTAssertTrue(program.entries.allSatisfy { ProgramLevels.count.contains($0.count) })
        XCTAssertEqual(steps.map(\.count), program.entries.map(\.count))
        XCTAssertEqual(steps.map { $0.target == 1 ? 2700 : 1400 }, program.entries.map(\.pan))
        XCTAssertEqual(program, try prepareTraining(drill, nil, seed: 42).program.get())
        XCTAssertEqual(["1", "5"], plan.nodes.map(\.label))
        XCTAssertEqual([4, 7], plan.nodes.map(\.feed))
        XCTAssertEqual(steps.map { $0.target == 1 ? 0 : 1 }, plan.visitNodes)
    }

    func testDynamicPlanListsEachShotOnceAndMapsReplicasToTheirSourceShot() throws {
        let rally = DrillState(members: [Step(11, feed: 6), Step(15, feed: 4)], x: 0, y: 0, id: "rally",
                               chances: [("rally", 50), ("short", 50)])
        let shortBall = DrillState(members: [Step(2, feed: 5)], x: 1, y: 0, id: "short", chances: [("reset", 100)])
        let reset = DrillState(members: [Step(2, speed: 2, feed: 2)], x: 2, y: 0, id: "reset", chances: [("rally", 100)])
        let drill = Drill("Attack", graph: RandomGraph(states: [rally, shortBall, reset], startId: "rally"))
        let plan = prepareTraining(drill, nil, seed: 7)
        XCTAssertEqual(["11", "15", "2A", "2B"], plan.nodes.map(\.label))
        XCTAssertEqual([6, 4, 5, 2], plan.nodes.map(\.feed))
        XCTAssertEqual(25, plan.visitNodes.count)
        let steps = try XCTUnwrap(plan.drill).steps
        let expected = [0: (11, 6), 1: (15, 4), 2: (2, 5), 3: (2, 2)]
        for (i, step) in steps.enumerated() {
            let want = try XCTUnwrap(expected[plan.visitNodes[i]])
            XCTAssertEqual(want.0, step.target)
            XCTAssertEqual(want.1, step.feed)
        }
        XCTAssertTrue([0, 1, 2, 3].allSatisfy(plan.visitNodes.contains))
    }

    func testCalibrationShotsStayInsideNeoRanges() {
        for step in TrajectoryCalibration.steps + TrajectoryCalibration.padelSteps {
            let entry = step.visit
            XCTAssertTrue((140...250).contains(entry.wheelA))
            XCTAssertTrue((140...250).contains(entry.wheelB))
            XCTAssertTrue((1400...2700).contains(entry.pan))
            XCTAssertTrue((1305...2900).contains(entry.elevation))
            XCTAssertTrue((1...9).contains(entry.timing))
            let once = entry.with(count: 1)
            XCTAssertEqual(1, once.count)
            XCTAssertEqual(0, Y1Program(entries: [once], testShot: true).payload()[1])
        }
    }

    func testPlaybackNeedsConfigurationAndBothConfirmationsInEitherOrder() {
        XCTAssertFalse(capable.permits(.Play, .Idle, false))
        let applying = capable.begin(.Apply, .Idle, false).with { $0.program = repeated }
        XCTAssertEqual(applying, applying.begin(.Apply, .Idle, false))
        XCTAssertFalse(applying.configured)
        XCTAssertEqual(ready, applying.with { $0.sent = true }.onWriteResponse())
        let play = ready.begin(.Play, .Idle, false).with { $0.sent = true }
        XCTAssertEqual(.Play, play.onWriteResponse().pending)
        XCTAssertEqual(.Play, play.onReport(.Active, .Idle).pending)
        XCTAssertEqual(ready, play.onWriteResponse().onReport(.Active, .Idle))
        XCTAssertEqual(ready, play.onReport(.Active, .Idle).onWriteResponse())
        XCTAssertFalse(ready.permits(.Play, .Active, false))
        XCTAssertFalse(ready.permits(.Play, .Paused, true))
        XCTAssertFalse(ready.permits(.Play, .Unknown, false))
    }

    func testIdleAfterPlaybackDisarmsButDuplicateIdleBeforePlayDoesNot() {
        XCTAssertTrue(ready.onReport(.Idle, .Idle).configured)
        let ended = ready.onReport(.Idle, .Active)
        XCTAssertFalse(ended.configured)
        XCTAssertFalse(ended.permits(.Play, .Idle, false))
        XCTAssertTrue(ended.permits(.Acknowledge, .Idle, true))
        XCTAssertFalse(ended.permits(.Apply, .Idle, true))
    }

    func testUntrackedMachineCanStopButCannotStartOrCreditBalls() {
        let eighth = FeedReport(state: .Active, visitIndex: 0, visitCount: 3, programCount: 8)
        let idle = eighth.update(.Idle, 100)
        let ninth = eighth.with { $0.programCount = 9 }
        let lost = ready.with { $0.y1Count = 8 }.onReport(idle, eighth, 100).onReport(ninth, idle, 500)
        XCTAssertEqual(lost.y1Count, 8)
        XCTAssertFalse(lost.configured)
        for c in [lost, capable.onReport(ninth, FeedReport(), 500)] {
            for feed in [FeedState.Active, .Paused] {
                XCTAssertTrue(c.mustStop(feed))
                for command in [Y1Command.Pause, .Play, .Exit, .Apply, .TestShot, .TestPlay, .Acknowledge] {
                    XCTAssertEqual(command == c.stopCommand(feed), c.permits(command, feed, false))
                }
            }
            let pause = c.begin(.Pause, .Active, true)
            XCTAssertEqual(pause.pending, .Pause)
            XCTAssertEqual(pause.onReport(ninth, ninth, 1000).writeDelayMs(1000), 500)
            let later = pause.onReport(ninth.with { $0.programCount = 10 }, ninth, 2450)
            XCTAssertEqual(later.writeDelayMs(2500, waitingSince: 500), 0)
            let paused = pause.with { $0.sent = true }.onWriteResponse().onReport(.Paused, .Active)
            let exit = paused.begin(.Exit, .Paused, false).with { $0.sent = true }
            XCTAssertTrue(exit.onReport(.Idle, .Paused).mustStop(.Idle))
            let ended = exit.onReport(.Idle, .Paused).onWriteResponse()
            XCTAssertFalse(ended.mustStop(.Idle))
            XCTAssertFalse(ended.permits(.Play, .Idle, false))
            XCTAssertTrue(ended.permits(.Apply, .Idle, false))
            XCTAssertTrue(ended.permits(.TestShot, .Idle, false))
        }
        XCTAssertFalse(ControlState().permits(.Pause, .Active, false))
        XCTAssertEqual(Y1Command.Pause.payload(nil), [0x18, 3])
        XCTAssertEqual(Y1Command.Exit.payload(nil), [0x18, 2])
    }

    func testUnreadableStatusBlocksStartsButNeverStops() {
        let commands: [Y1Command] = [.Apply, .TestShot, .TestPlay, .Play, .Pause, .Exit, .Acknowledge]
        let starts = commands.prefix(4)
        for known in [capable, ready] {
            let unclear = known.onUnreadable()
            for feed in [FeedState.Unknown, .Idle, .Active, .Paused] {
                for command in commands {
                    XCTAssertEqual(!starts.contains(command) && known.permits(command, feed, false),
                                   unclear.permits(command, feed, false), "\(command) while \(feed)")
                }
            }
            XCTAssertFalse(unclear.statusLost)
            XCTAssertTrue(unclear.onUnreadable().statusLost)
        }
        // A start that was still queued does not go out, and a stop does.
        let play = ready.begin(.Play, .Paused, false).onUnreadable()
        XCTAssertFalse(play.beforeWrite().permits(.Play, .Paused, false))
        let pause = ready.begin(.Pause, .Active, false).onUnreadable()
        XCTAssertTrue(pause.beforeWrite().permits(.Pause, .Active, false))
    }

    func testNextReadableStatusCarriesOnWithTheSameDrillAndCount() {
        let first = FeedReport(state: .Active, visitIndex: 0, visitCount: 3, programCount: 1, countAtVisit: 1)
        let third = first.with { $0.visitIndex = 2; $0.programCount = 3 }
        let playing = ready.with { $0.y1Count = 1; $0.lastBallAt = 100 }
        let unclear = playing.onUnreadable().onUnreadable()
        XCTAssertEqual(playing.program, unclear.program)
        XCTAssertEqual(1, unclear.y1Count)
        XCTAssertEqual(playing.onReport(third, first, 900), unclear.onReport(third, first, 900))
        // A command that was sent keeps waiting for its own answer.
        let sent = ready.begin(.Play, .Idle, false).with { $0.sent = true }.onWriteResponse()
        XCTAssertEqual(.Play, sent.onUnreadable().pending)
        XCTAssertEqual(ready, sent.onUnreadable().onReport(first, FeedReport(state: .Idle)))
    }

    func testDroppedPauseWithoutProgramRetriesOnceAndIdleCancelsRetry() {
        let active = FeedReport(state: .Active, programCount: 9)
        let paused = active.with { $0.state = .Paused }
        let stopped = capable.begin(.Pause, .Active, false).with { $0.sent = true }
            .onReport(paused, active).onWriteResponse()
        let retry = stopped.onReport(active, paused, 2000)
        XCTAssertTrue(retry.retryingPause)
        XCTAssertEqual(retry.writeDelayMs(2000), PauseGuardMs)
        let repeated = retry.with { $0.sent = true }.onWriteResponse().onReport(paused, active).onReport(active, paused)
        XCTAssertNil(repeated.pending)
        XCTAssertTrue(repeated.permits(.Pause, .Active, false))
        let ended = stopped.onReport(.Idle, .Paused)
        XCTAssertFalse(ended.canRetryPause)
        XCTAssertNil(ended.onReport(.Active, .Idle).pending)
    }

    func testFalsePausedBeforeWriteResponseWaitsThenRetriesOnlyOnce() {
        func dropped(_ state: ControlState) -> ControlState {
            state.with { $0.sent = true }.onReport(.Paused, .Active).onReport(.Active, .Paused)
        }
        let waiting = dropped(capable.begin(.Pause, .Active, false))
        XCTAssertTrue(waiting.sent)
        let retry = waiting.onWriteResponse()
        XCTAssertTrue(retry.retryingPause)
        XCTAssertFalse(retry.sent)
        let failed = dropped(retry).onWriteResponse()
        XCTAssertTrue(failed.stopFailed)
        XCTAssertTrue(failed.permits(.Pause, .Active, false))
    }

    func testFirstBallBeforeTheDroppedPauseIsAcknowledgedStillHoldsTheRetry() {
        let stale = FeedReport(state: .Active, visitIndex: 0, visitCount: 3)
        let paused = stale.with { $0.state = .Paused }
        let ball = stale.with { $0.programCount = 1; $0.countAtVisit = 1 }
        let retry = ready.begin(.Pause, .Active, false).with { $0.sent = true }
            .onReport(paused, stale, 900).onReport(ball, paused, 1000).onWriteResponse(1010)
        XCTAssertTrue(retry.retryingPause)
        XCTAssertEqual(1, retry.y1Count)
        XCTAssertEqual(990, retry.writeDelayMs(1010))
    }

    func testIdleAlsoConfirmsPauseAndStopTimeoutAllowsRetry() {
        let sent = ready.begin(.Pause, .Active, false).with { $0.sent = true; $0.leaving = true }
        let idle = sent.onReport(.Idle, .Active)
        XCTAssertEqual(idle.pending, .Pause)
        XCTAssertEqual(idle.onWriteResponse(), capable.with { $0.leaving = true })
        XCTAssertEqual(idle.onWriteResponse(), sent.onWriteResponse().onReport(.Idle, .Active))
        let failed = sent.onWriteResponse().stopUnconfirmed()
        XCTAssertTrue(failed.stopFailed)
        XCTAssertFalse(failed.leaving)
        XCTAssertTrue(failed.permits(.Pause, .Active, false))
        XCTAssertFalse(failed.begin(.Pause, .Active, false).stopFailed)
    }

    func testActiveExitRequiresPauseAndIdleConfirmation() {
        let leaving = ready.with { $0.leaving = true }
        XCTAssertFalse(leaving.permits(.Exit, .Active, false))
        XCTAssertFalse(leaving.permits(.Play, .Paused, false))
        let pause = leaving.begin(.Pause, .Active, false).with { $0.sent = true }.onWriteResponse()
        XCTAssertEqual(pause, pause.onReport(.Active, .Idle))
        XCTAssertEqual(leaving, pause.onReport(.Paused, .Active))
        let exit = leaving.begin(.Exit, .Paused, false).with { $0.sent = true }
        XCTAssertTrue(exit.onWriteResponse().configured)
        XCTAssertFalse(exit.onWriteResponse().onReport(.Idle, .Paused).configured)
        let superseded = exit.onReport(.Idle, .Paused).onReport(.Active, .Idle)
        XCTAssertEqual(.Exit, superseded.onWriteResponse().pending)
    }

    func testFeedTenSendsTimingZeroAndFeedNineStillSendsOne() throws {
        let fast = try compile(Drill("Fast", steps: [Step(3, feed: 10), Step(4, feed: 9)]))
        XCTAssertEqual([0, 1], fast.entries.map(\.timing))
        let text = spaced(fast.payload())
        XCTAssertTrue(text.contains("38 01 40 00 48 00"), text)
        XCTAssertTrue(text.contains("38 01 40 01 48 00"), text)
        XCTAssertEqual([0, 1], fast.withFeeds([10, 9]).entries.map(\.timing))
        XCTAssertEqual(10, ProgramLevels.supported(Step(3, feed: 10)).feed)
        XCTAssertEqual(10, ProgramLevels.supported(Step(3, feed: 11)).feed)
    }

    func testCountWorkaroundWritesCountPlusOneForTwoOrMoreAndNextBallTracksFullCounts() throws {
        let drill = Drill("Court 2-1-2-3", steps: [
            Step(3, count: 2, speed: 1, angle: 5, feed: 7),
            Step(3, count: 1, speed: 1, angle: 15, feed: 7),
            Step(3, count: 2, speed: 1, angle: 30, feed: 7),
            Step(13, count: 3, speed: 1, angle: 45, feed: 5),
        ])
        let program = try compile(drill)
        XCTAssertEqual([2, 1, 2, 3], program.entries.map(\.count))
        let text = spaced(program.payload())
        let countBytes = text.matches(of: /38 [0-9a-f]{2}(?= 40)/).map { String($0.output) }
        XCTAssertEqual(["38 03", "38 01", "38 03", "38 04"], countBytes)

        func next(_ report: String) -> NextBall? { program.nextBall(FeedReport().update(bytes(report), 0)) }
        XCTAssertEqual(NextBall(visit: 0, fed: 0), next("18 01 28 04"))
        XCTAssertEqual(NextBall(visit: 0, fed: 1), next("18 01 28 04 30 01 38 01"))
        XCTAssertEqual(NextBall(visit: 1, fed: 0), next("18 01 28 04 30 02 38 02"))
        XCTAssertEqual(NextBall(visit: 2, fed: 0), next("18 01 20 01 28 04 30 03 38 01"))
        XCTAssertEqual(NextBall(visit: 2, fed: 1), next("18 01 20 02 28 04 30 04 38 01"))
        XCTAssertEqual(NextBall(visit: 3, fed: 0), next("18 01 20 02 28 04 30 05 38 02"))
        XCTAssertEqual(NextBall(visit: 3, fed: 1), next("18 01 20 03 28 04 30 06 38 01"))
        XCTAssertEqual(NextBall(visit: 3, fed: 2), next("18 01 20 03 28 04 30 07 38 02"))
        XCTAssertEqual(NextBall(visit: 0, fed: 0), next("18 01 20 03 28 04 30 08 38 03"))
    }

    func testOlderSavedDrillWithCountTwentyCoercesToNineteenAndStaysWithinWireLimit() throws {
        let legacy = Drill("Legacy 20", steps: [Step(3, count: 20)])
        let program = try machineProgram(legacy, nil, seed: 0).get()
        XCTAssertEqual(19, program.entries.first?.count)
        let text = spaced(program.payload())
        XCTAssertTrue(text.contains("38 14 40"), "Expected wire count 38 14 in \(text)")
        XCTAssertEqual(19, selectionOf(legacy, nil)?.targets.first?.count)
    }

    func testPauseHoldsUntilOneSecondAfterLatestBallReportWithoutDelayingPlayOrExit() {
        func report(_ value: String, _ previous: FeedReport, _ now: Int) -> FeedReport { previous.update(bytes(value), now) }

        var control = ready
        var previous = FeedReport(state: .Idle)
        let active = report("18 01 28 03", previous, 1_000)
        control = control.onReport(active, previous, 1_000)
        previous = active
        let earlyPause = control.begin(.Pause, .Active, false)
        XCTAssertEqual(.Pause, earlyPause.pending)
        XCTAssertEqual(0, earlyPause.writeDelayMs(1_050))

        let ball1 = report("18 01 28 03 30 01 38 01", previous, 5_000)
        control = control.onReport(ball1, previous, 5_000)
        previous = ball1
        let pausedTap = control.begin(.Pause, .Active, false)
        XCTAssertEqual(.Pause, pausedTap.pending)
        XCTAssertFalse(pausedTap.sent)
        XCTAssertEqual(720, pausedTap.writeDelayMs(5_280))
        XCTAssertEqual(0, pausedTap.writeDelayMs(6_000))
        XCTAssertEqual(0, pausedTap.writeDelayMs(6_400))

        let duplicate = report("18 01 28 03 30 01 38 01", previous, 5_700)
        let afterDuplicate = pausedTap.onReport(duplicate, previous, 5_700)
        XCTAssertEqual(300, afterDuplicate.writeDelayMs(5_700))

        let pausedReport = report("18 02 28 03 30 01 38 01", previous, 5_400)
        let settledPause = pausedTap.with { $0.sent = true }.onWriteResponse().onReport(pausedReport, previous, 5_400)
        XCTAssertEqual(0, settledPause.begin(.Play, .Paused, false).writeDelayMs(5_450))
        XCTAssertEqual(0, settledPause.begin(.Exit, .Paused, false).writeDelayMs(5_450))
    }

    func testUnexpectedActiveAfterConfirmedPauseRetriesPauseOnceAndRespectsPlayExitAndNoBall() {
        func report(_ value: String, _ previous: FeedReport, _ now: Int) -> FeedReport { previous.update(bytes(value), now) }

        var control = ready
        var previous = FeedReport(state: .Idle)
        let started = report("18 01 28 03", previous, 1_000)
        control = control.onReport(started, previous, 1_000)
        previous = started
        let ball1 = report("18 01 28 03 30 01 38 01", previous, 5_000)
        control = control.onReport(ball1, previous, 5_000)
        previous = ball1

        control = control.begin(.Pause, .Active, false).with { $0.sent = true }.onWriteResponse()
        let paused1 = report("18 02 28 03 30 01 38 01", previous, 5_300)
        control = control.onReport(paused1, previous, 5_300)
        previous = paused1
        XCTAssertNil(control.pending)
        XCTAssertTrue(control.canRetryPause)

        let ball2 = report("18 01 20 01 28 03 30 02 38 01", previous, 9_500)
        control = control.onReport(ball2, previous, 9_500)
        previous = ball2
        XCTAssertEqual(.Pause, control.pending)
        XCTAssertTrue(control.retryingPause)
        XCTAssertFalse(control.canRetryPause)
        XCTAssertEqual(PauseGuardMs, control.writeDelayMs(9_500))
        XCTAssertEqual(0, control.writeDelayMs(10_500))

        control = control.with { $0.sent = true }.onWriteResponse()
        let paused2 = report("18 02 20 01 28 03 30 02 38 01", previous, 10_550)
        control = control.onReport(paused2, previous, 10_550)
        previous = paused2
        XCTAssertNil(control.pending)
        XCTAssertFalse(control.canRetryPause)
        XCTAssertFalse(control.retryingPause)

        let ball3 = report("18 01 20 02 28 03 30 03 38 01", previous, 14_500)
        control = control.onReport(ball3, previous, 14_500)
        previous = ball3
        XCTAssertNil(control.pending)

        var fresh = control.begin(.Pause, .Active, false).with { $0.sent = true }.onWriteResponse()
        let paused3 = report("18 02 20 02 28 03 30 03 38 01", previous, 15_600)
        fresh = fresh.onReport(paused3, previous, 15_600)
        XCTAssertTrue(fresh.canRetryPause)
        let playing = fresh.begin(.Play, .Paused, false)
        XCTAssertFalse(playing.canRetryPause)

        let exiting = fresh.begin(.Exit, .Paused, false)
        XCTAssertFalse(exiting.canRetryPause)
        let emptyHopper = fresh.onReport(.Idle, .Paused)
        XCTAssertFalse(emptyHopper.configured)
        XCTAssertFalse(emptyHopper.canRetryPause)
        XCTAssertTrue(emptyHopper.permits(.Acknowledge, .Idle, true))
    }

    func testKotlinRandomMatchesKotlinsOutput() {
        // Values printed by kotlin.random.Random(seed) from kotlin-stdlib 2.0.21.
        let expected: [(Int64, Int32, Int, Int, Int, Int, Int64, Int64, Int64, Double)] = [
            (0, -1934310868, 48, 0, 42, 67, 3444264047133556563, 3154, 4338395072, 0.06279980442785305),
            (42, 972016666, 40, 6, 62, 111, 2791574398328506690, 3009, 2545287705, 0.6725628270857553),
            (123456789012345, 2024811512, 88, 2, 8, 90, 6972652242046070042, 2861, 2282706747, 0.5918996394188275),
            (-7, 493578350, 63, 4, 37, 127, -5337944920744406492, 3274, 5390434782, 0.37558206903212454),
        ]
        for row in expected {
            var r = KotlinRandom(seed: row.0)
            XCTAssertEqual(row.1, r.nextInt())
            XCTAssertEqual(row.2, r.nextInt(100))
            XCTAssertEqual(row.3, r.nextInt(7))
            XCTAssertEqual(row.4, r.nextInt(64))
            XCTAssertEqual(row.5, r.nextInt(from: 45, until: 130))
            XCTAssertEqual(row.6, r.nextLong())
            XCTAssertEqual(row.7, r.nextLong(from: 2500, until: 3500))
            XCTAssertEqual(row.8, r.nextLong(from: 0, until: 1 << 33))
            XCTAssertEqual(row.9, r.nextDouble(), accuracy: 1e-15)
        }
    }
}
