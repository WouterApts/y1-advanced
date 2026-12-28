import XCTest
@testable import Y1Core

final class DrillTests: XCTestCase {
    private func roundTrip<T: Codable>(_ value: T) throws -> T { try JSONDecoder().decode(T.self, from: JSONEncoder().encode(value)) }
    private func stat(_ stats: [Detail], _ name: String) -> String? { stats.first { $0.name == name }?.value }

    func testPreviewPlaysEveryBallInOrderWithTheSavedAimAndBag() {
        let first = Step(6, count: 2, feed: 1)
        let last = Step(6, speed: 9, angle: 30, spin: -1, aim: 5)
        let drill = Drill("Recovery", steps: [first, last], bagPosition: .T)
        var r = KotlinRandom(seed: 0)
        let shots = drillPreviewShots(drill, &r)
        XCTAssertEqual([PreviewVisit(stepIndex: 0, target: TargetPreview(target: 6, count: 2), ball: 1),
                        PreviewVisit(stepIndex: 0, target: TargetPreview(target: 6, count: 2), ball: 2),
                        PreviewVisit(stepIndex: 1, target: TargetPreview(target: 6, count: 1), ball: 1)], shots.map(\.visit))
        XCTAssertEqual([-10, -10, 5], shots.map(\.aim))
        XCTAssertEqual(ShotGeometry.flight(9, 30, 5, -1, .T), shots.last!.flight)
        var r2 = KotlinRandom(seed: 0)
        XCTAssertEqual(shots, drillPreviewShots(drill.with { $0.steps = [first.with { $0.feed = 9; $0.interval = 10 }, last] }, &r2))
    }

    func testOnlyConnectedTargetsAppearInTheDynamicSummary() {
        let start = DrillState(members: [Step(12)], x: 0, y: 0, id: "a", chances: [("a", 100), ("b", 0)])
        let other = DrillState(members: [Step(9)], x: 1, y: 0, id: "b")
        let graph = RandomGraph(states: [other, start], startId: "a")
        XCTAssertEqual(graph.playableTargets.map(\.target), [12])
        XCTAssertEqual(graph.targets.map(\.target), [9, 12])
        XCTAssertEqual(cardTargets(Drill("Test", graph: graph)).map(\.target), [12])
    }

    func testDynamicPreviewFollowsTheGeneratedRouteAndItsCounts() {
        let first = DrillState(members: [Step(1, count: 2)], x: 0, y: 0, id: "first", chances: [("next", 100)])
        let next = DrillState(members: [Step(15)], x: 0, y: 0, id: "next")
        let graph = RandomGraph(states: [next, first], startId: "first")
        var r = KotlinRandom(seed: 0)
        let preview = drillPreviewShots(Drill("Dynamic", graph: graph), &r)
        XCTAssertEqual([-10, -10] + Array(repeating: Float(10), count: RandomGraph.LoopLength - 1), preview.map(\.aim))
        XCTAssertEqual(PreviewVisit(stepIndex: RandomGraph.LoopLength - 1, target: TargetPreview(target: 15), ball: 1), preview.last!.visit)
    }

    func testStepDefaultsAndEveryBagPositionSurviveReload() throws {
        let stored = #"{"id":"r","name":"Recovery","steps":[{"target":13,"angle":15,"speed":9,"feed":3,"interval":3}]}"#
        let drill = try JSONDecoder().decode(Drill.self, from: Data(stored.utf8))
        XCTAssertNil(drill.bagPosition)
        XCTAssertEqual(.BASELINE, drill.placement)
        let saved = drill.steps[0]
        XCTAssertEqual([15, 9, 3, 3], [saved.angle, saved.speed, saved.feed, saved.interval])
        let fresh = Step(13)
        XCTAssertEqual([25, 10, 7, 1, 1, 0], [fresh.angle, fresh.speed, fresh.feed, fresh.interval, fresh.count, fresh.spin])
        for position in BagPosition.allCases {
            let updated = drill.with { $0.bagPosition = position }
            let restored = try roundTrip(updated)
            XCTAssertEqual(updated, restored)
            XCTAssertEqual(position, restored.placement)
        }
    }

    func testAndroidWrittenDrillsLoad() throws {
        // As kotlinx.serialization writes them: every default, explicit nulls, and floats with a decimal point.
        let android = #"{"name":"Mix","id":"m","steps":[{"target":3,"id":"s","count":1,"speed":10,"angle":25,"interval":1,"feed":7,"spin":0,"aim":-2.5}],"bagPosition":null,"customBag":{"id":"c","name":"Corner","x":-2.0,"fromBack":1.0,"angleDeg":20,"sport":"Tennis"},"shot":null,"graph":{"states":[{"members":[],"x":1.0,"y":2.0,"id":"a","chances":{"b":40,"a":60},"badgeNumber":0}],"startId":null},"tags":["A"],"updatedAt":1733900000000}"#
        let drill = try JSONDecoder().decode(Drill.self, from: Data(android.utf8))
        XCTAssertEqual(-2.5, drill.steps[0].aim)
        XCTAssertEqual("Corner", drill.customBag?.name)
        XCTAssertEqual(["b": 40, "a": 60], drill.graph?.states[0].chances)
        XCTAssertEqual(1733900000000, drill.updatedAt)
    }

    func testStepOutsideTheLevelsIsClampedWithoutChangingItsIdentity() {
        let older = Step(3, count: 99, angle: 63, spin: -4)
        XCTAssertEqual(older.with { $0.count = 19; $0.spin = -2; $0.angle = 60 }, ProgramLevels.supported(older))
        let fine = Step(3, angle: 27, aim: 3.5)
        XCTAssertEqual(fine, ProgramLevels.supported(fine))
        let limits = Step(15, count: 19, speed: 9, angle: 60, interval: 10, feed: 10, spin: 2)
        XCTAssertEqual(limits, ProgramLevels.supported(limits))
    }

    func testRepeatedTargetsKeepTheirSettingsAndIdentityAcrossMoveAndReload() throws {
        let first = Step(3, count: 1, feed: 2)
        let middle = Step(7)
        let last = Step(3, count: 4, feed: 6)
        let drill = Drill("Recovery", steps: [first, middle, last])
        let loaded = try roundTrip(drill.move(from: 2, to: 0))
        XCTAssertEqual([last, first, middle], loaded.steps)
        XCTAssertEqual([first, middle, last], drill.steps)
        XCTAssertEqual(6, loaded.balls)
    }

    func testNewNamesAvoidTakenOnes() {
        let names = ["New drill", "Recovery", "new drill 2", "New drill 3"]
        XCTAssertEqual("New drill 4", uniqueName("New drill", names))
        XCTAssertEqual("Serve", uniqueName(" Serve ", names))
    }

    func testCustomShotKeepsItsPatternAcrossReload() throws {
        let custom = Drill("Wide feed", bagPosition: .T,
                           shot: BasicShot(speed: 6, angle: 30, spin: -1, feed: 4, runMode: .TWO_LINE, recoveryCheck: true))
        let loaded = try roundTrip(custom)
        XCTAssertEqual(custom, loaded)
        XCTAssertTrue(loaded.runnable)
        XCTAssertEqual([custom.shot!], loaded.shots)
        XCTAssertEqual("Recovery Check", selectionOf(loaded, nil)?.note)
        XCTAssertFalse(try JSONDecoder().decode(BasicShot.self, from: Data(#"{"runMode":"TWO_LINE"}"#.utf8)).recoveryCheck)
        XCTAssertFalse(Drill("Empty").runnable)
    }

    func testSummaryShowsRangesAcrossSteps() {
        let drill = Drill("Mix", steps: [Step(3, count: 2, speed: 5, spin: -1), Step(7, speed: 9, spin: 1)])
        let selection = selectionOf(drill, nil, feeds: [2, 2])!
        XCTAssertEqual("5–9", stat(selection.stats, "Speed"))
        XCTAssertEqual("−1 to 1", stat(selection.stats, "Spin"))
        XCTAssertEqual("2", stat(selection.stats, "Feed"))
        XCTAssertNil(selection.note)
        XCTAssertFalse(selection.randomized)
        XCTAssertEqual([TargetPreview(target: 3, count: 2), TargetPreview(target: 7, count: 1)], selection.targets)
        XCTAssertNil(stat(selection.stats, "Aim"))
    }

    func testQuickShotStatsShowNumericAimForEveryMode() {
        func stats(_ shot: BasicShot) -> [Detail] { shotStats([shot]) }
        XCTAssertEqual(["Speed", "Aim", "Angle", "Spin", "Feed"], stats(BasicShot(aim: -7.5)).map(\.name))
        XCTAssertEqual("−7.5°", stat(stats(BasicShot(aim: -7.5)), "Aim"))
        XCTAssertEqual("5°", stat(stats(BasicShot(aim: 5)), "Aim"))
        XCTAssertEqual("0°", stat(stats(BasicShot()), "Aim"))
        XCTAssertEqual("±5°", stat(stats(BasicShot(runMode: .TWO_LINE)), "Aim"))
        XCTAssertEqual("±7.5°", stat(stats(BasicShot(runMode: .TWO_LINE_RANDOM, spread: 7.5)), "Aim"))
        XCTAssertEqual("±5°", stat(stats(BasicShot(runMode: .OSCILLATE)), "Aim"))
        XCTAssertEqual("±10°", stat(stats(BasicShot(runMode: .SWEEP)), "Aim"))
    }

    func testDuplicateClonesIdsAndSuggestsCopyNames() {
        let first = DrillState(members: [Step(13, count: 2)], x: 10, y: 20, id: "s1", chances: [("s1", 40), ("s2", 60)])
        let second = DrillState(members: [Step(2)], x: 80, y: 90, id: "s2", chances: [("s1", 100)])
        let original = Drill("Recovery", steps: [Step(3, count: 3)], bagPosition: .T,
                             graph: RandomGraph(states: [first, second], startId: "s1"), tags: ["Warmup", "Footwork"])
        XCTAssertEqual("Recovery - copy", copyName("Recovery", ["Recovery"]))
        XCTAssertEqual("Recovery - copy 2", copyName("Recovery", ["Recovery", "Recovery - copy"]))
        XCTAssertEqual("Untitled drill - copy", copyName("   ", []))
        let copy = original.duplicate("Recovery - copy")
        XCTAssertNotEqual(original.id, copy.id)
        XCTAssertEqual("Recovery - copy", copy.name)
        XCTAssertEqual(original.bagPosition, copy.bagPosition)
        XCTAssertEqual(["Footwork", "Warmup"], copy.tags)
        XCTAssertNotEqual(original.steps[0].id, copy.steps[0].id)
        XCTAssertEqual(original.steps[0].count, copy.steps[0].count)
        let g = copy.graph!
        XCTAssertNotEqual(original.graph!.states[0].id, g.states[0].id)
        XCTAssertNotEqual(original.graph!.states[0].members[0].id, g.states[0].members[0].id)
        XCTAssertEqual(g.states[0].id, g.startId)
        XCTAssertEqual([g.states[0].id: 40, g.states[1].id: 60], g.states[0].chances)
        XCTAssertEqual([g.states[0].id: 100], g.states[1].chances)
        let selection = selectionOf(original, nil)!
        XCTAssertTrue(selection.randomized)
        XCTAssertNil(selection.note)
        XCTAssertEqual([TargetPreview(target: 2, count: 1), TargetPreview(target: 13, count: 2)], selection.targets)
    }

    func testSortingAndFilteringByTypeAndTags() {
        let seq = Drill("Zebra", steps: [Step(1)], tags: ["Warmup", "Forehand"], updatedAt: 100)
        let rnd = Drill("Alpha", graph: RandomGraph(states: [DrillState(members: [Step(13)], x: 0, y: 0)]), tags: ["Footwork"], updatedAt: 300)
        let custom = Drill("Middle", shot: BasicShot(), tags: ["warmup"], updatedAt: 200)
        let all = [seq, rnd, custom]
        func names(_ sort: DrillSort, _ types: Set<DrillType> = [], _ tags: Set<String> = []) -> [String] {
            filterAndSortDrills(all, sort, types, tags).map(\.name)
        }
        XCTAssertEqual(["Zebra", "Alpha", "Middle"], names(.Type))
        XCTAssertEqual(["Alpha", "Middle", "Zebra"], names(.New))
        XCTAssertEqual(["Alpha", "Middle", "Zebra"], names(.NameAsc))
        XCTAssertEqual(["Zebra", "Middle", "Alpha"], names(.NameDesc))
        XCTAssertEqual(["Alpha"], names(.Type, [.Dynamic]))
        XCTAssertEqual(["Zebra", "Middle"], names(.Type, [], ["Warmup"]))
        XCTAssertEqual(["Zebra"], names(.Type, [.Sequence], ["Warmup"]))
        XCTAssertEqual(["Forehand", "Warmup"], cleanTags([" Warmup ", "warmup", "  ", "Forehand"]))
    }

    func testFilteringByBagPositionIncludesBuiltInAndCustom() {
        let customA = CustomBagPosition(id: "pos-a", name: "Deuce corner", x: -2.5, fromBack: 1, angleDeg: 20)
        let customB = CustomBagPosition(id: "pos-b", name: "Net feed", x: 0, fromBack: 9, angleDeg: 0)
        let baseline = Drill("Base", steps: [Step(1)], bagPosition: .BASELINE)
        let onT = Drill("Mid", steps: [Step(8)], bagPosition: .T)
        let corner = Drill("Corner", steps: [Step(3)], bagPosition: .BASELINE, customBag: customA)
        let net = Drill("Volley", steps: [Step(5)], bagPosition: .BASELINE, customBag: customB)
        let all = [onT, net, baseline, corner]
        XCTAssertEqual(["Baseline", "1 meter", "2 meters", "3 meters", "4 meters", "On the T", "Deuce corner", "Net feed"],
                       allBagFilterOptions(all, [], .Tennis).map(\.label))
        XCTAssertEqual(["Base"], filterAndSortDrills(all, .Type, [], [], [baseline.bagFilterKey]).map(\.name))
        XCTAssertEqual(["Corner"], filterAndSortDrills(all, .Type, [], [], [corner.bagFilterKey]).map(\.name))
        XCTAssertEqual(["Corner", "Mid"], filterAndSortDrills(all, .Type, [], [], [onT.bagFilterKey, corner.bagFilterKey]).map(\.name))
    }

    func testNamesSortWithoutCaseOrSpacesAndEqualNamesKeepTheirOrder() {
        let drills = ["beta", " Alpha", "alpha", "Beta "].map { Drill($0, steps: [Step(1)]) }
        func names(_ sort: DrillSort) -> [String] { filterAndSortDrills(drills, sort, [], []).map(\.name) }
        XCTAssertEqual([" Alpha", "alpha", "beta", "Beta "], names(.NameAsc))
        XCTAssertEqual(["beta", "Beta ", " Alpha", "alpha"], names(.NameDesc))
        XCTAssertEqual([" Alpha", "alpha", "beta", "Beta "], names(.Type))
    }
}
