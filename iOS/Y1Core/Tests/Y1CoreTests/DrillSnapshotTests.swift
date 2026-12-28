import XCTest
@testable import Y1Core

final class DrillSnapshotTests: XCTestCase {
    func testSnapshotReplaysTheUploadedProgram() throws {
        let state = DrillState(members: [Step(1), Step(8), Step(13)], x: 0, y: 0, id: "s",
                               chances: [("s", 35), ("b", 65)], extraSeconds: ["b": 2])
        let other = DrillState(members: [Step(10)], x: 1, y: 1, id: "b", chances: [("s", 100)])
        let dynamic = Drill("Dynamic", graph: RandomGraph(states: [state, other], startId: "s"))
        let pattern = Drill("Pattern", shot: BasicShot(runMode: .OSCILLATE))
        for source in [dynamic, pattern, firstQuickShot(.Tennis), Drill("Sequence", steps: [Step(4), Step(12)])] {
            let plan = prepareTraining(source, nil, seed: 912)
            var program = try plan.program.get()
            if source.shot != nil { program = program.withFeeds([8]) }
            let packed = try XCTUnwrap(DrillSnapshot.played(source, nil, program: program, seed: 912)?.pack())
            let decoded = try XCTUnwrap(DrillSnapshot.unpack(packed))
            let copy = decoded.drill.duplicate("Copy")
            if source.graph != nil {
                XCTAssertEqual(source.graph, decoded.drill.graph)
                XCTAssertEqual(decoded.seed, 912)
                XCTAssertTrue(copy.steps.isEmpty)
                XCTAssertEqual(copy.type, .Dynamic)
            }
            let replay = try prepareTraining(copy, nil, seed: decoded.seed).program.get()
            XCTAssertEqual(program.payload(), replay.payload())
        }
    }

    func testVersionsRemainAfterMergingAndReloading() throws {
        let drill = firstQuickShot(.Tennis)
        let a = try XCTUnwrap(DrillSnapshot(drill: drill, seed: 0).pack())
        let b = try XCTUnwrap(DrillSnapshot(drill: drill.with { $0.shot?.speed = 7 }, seed: 0).pack())
        let first = Outing(trainingId: "", startedAt: 0)
            .add("", balls: 20, ms: 40_000, now: 50_000, snapshot: a)
            .add("", balls: 10, ms: 20_000, now: 70_000, snapshot: a)
            .add("", balls: 0, ms: 1000, now: 71_000, snapshot: b)
        XCTAssertEqual(first.soloRecord()?.versions.count, 1)
        let record = try XCTUnwrap(first.add("", balls: 20, ms: 40_000, now: 120_000, snapshot: b).soloRecord())
        XCTAssertEqual(record.versions.map(\.balls), [30, 20])
        XCTAssertEqual(record.ms, 101_000)
        XCTAssertEqual(record.totalMs, 110_000)
        let joined = SessionRecord(name: "T", startedAt: 0, endedAt: 10, balls: 1, ms: 10).adding(record)
        let restored = try JSONDecoder().decode(SessionRecord.self, from: JSONEncoder().encode(joined))
        XCTAssertEqual(restored.drills.first?.versions, record.versions)
    }

    func testReopeningExcludesTimeAwayAndKeepsDeletedDrills() throws {
        let quick = firstQuickShot(.Tennis)
        let shot = try XCTUnwrap(DrillSnapshot(drill: quick, seed: 0).pack())
        var outing = Outing(trainingId: "t", startedAt: 0)
            .add("a", balls: 10, ms: 20_000, now: 30_000, snapshot: shot)
            .add("b", balls: 20, ms: 40_000, now: 90_000, snapshot: shot)
        outing.newSpan = true
        let record = try XCTUnwrap(outing.add("a", balls: 10, ms: 20_000, now: 800_000, snapshot: shot)
            .record(Training("T"), [], endedAt: 900_000))
        XCTAssertEqual(record.drills.first?.name, quick.name)
        XCTAssertEqual(record.startedAt, 10_000)
        XCTAssertEqual(record.endedAt, 800_000)
        XCTAssertEqual(record.totalMs, 100_000)
        XCTAssertEqual(record.ms, 80_000)
        XCTAssertEqual(overviewDurationText(89_999), "1 min")
        XCTAssertEqual(overviewDurationText(90_000), "2 min")
        XCTAssertEqual(overviewDurationText(3_569_999), "59 min")
        XCTAssertEqual(overviewDurationText(3_570_000), "1h 00m")
        XCTAssertEqual(overviewDurationText(3_630_000), "1h 01m")
        XCTAssertEqual(overviewDurationText(36_360_000), "10h 06m")
        XCTAssertEqual(overviewDurationText(3_630_000, showHours: false), "61 min")
        XCTAssertEqual(durationText(62_000), "1m 02s")
        XCTAssertEqual(durationText(3_909_000), "1h 05m 09s")
        XCTAssertEqual(durationText(4500), "4s")
        let feed = FeedReport().update(.Active, 500).update(.Paused, 1200).update(.Idle, 7000)
        XCTAssertEqual(feed.activeEnd(8000), 1200)
    }
}
