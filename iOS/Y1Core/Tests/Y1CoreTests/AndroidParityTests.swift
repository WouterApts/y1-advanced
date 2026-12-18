import XCTest
@testable import Y1Core

final class AndroidParityTests: XCTestCase {
    func testEveryBuiltInTrainingResolvesAndGeneratesProgramsForItsMachine() throws {
        for sport in Sport.allCases {
            let playlists = MainActor.assumeIsolated {
                let store = AdvancedStore(prefs: MemoryStore())
                store.chooseSport(sport)
                return store.builtInTrainings.map { ($0.entries.count, store.itemsOf($0)) }
            }
            XCTAssertEqual(2, playlists.count)
            for (count, items) in playlists {
                XCTAssertEqual(count, items.count)
                for item in items {
                    let preset = try XCTUnwrap(item.preset)
                    XCTAssertEqual(sport, preset.placement.sport)
                    let plan = prepareTraining(preset.drill, preset, seed: 1)
                    let program = try plan.program.get()
                    XCTAssertEqual(sport.machine, program.model, preset.name)
                    XCTAssertTrue(program.valid, preset.name)
                }
            }
        }
    }

    func testVolleyPresetsUseTwoLanesAtTwoSeconds() throws {
        for preset in [try loadTennisPresets().first { $0.id == "D4" }, try loadPadelPresets().first { $0.id == "P2" }] {
            let preset = try XCTUnwrap(preset)
            let shot = try XCTUnwrap(preset.shots.first)
            XCTAssertEqual(2, ProgramLevels.seconds(shot.feed))
            XCTAssertEqual(.TWO_LINE, shot.runMode)
            let program = try machineProgram(nil, preset, seed: 1).get()
            XCTAssertEqual([2400, 1850], program.entries.map(\.pan))
            XCTAssertEqual([0, 0], program.entries.map(\.timing))
        }
    }

    func testDynamicDrillsApplyRecoveryTimeAndKeepThePauseWithTheDestination() throws {
        let tennis = try loadTennisPresets()
        let depth = try XCTUnwrap(tennis.first { $0.id == "adv-baseline-depth" }?.drill)
        let corners = try XCTUnwrap(tennis.first { $0.id == "adv-wrong-foot" }?.drill)
        for (drill, extra) in [(depth, 2), (corners, 1)] {
            let plan = prepareTraining(drill, nil, seed: 2)
            let program = try plan.program.get()
            XCTAssertTrue(plan.extraSeconds.contains(extra), drill.name)
            let steps = try XCTUnwrap(plan.drill?.steps)
            for (index, entry) in program.entries.enumerated() {
                XCTAssertEqual(ProgramLevels.timing(steps[index].feed, extra: plan.extraSeconds[index]), entry.timing)
            }
        }
        let fourType = try XCTUnwrap(tennis.first { $0.id == "adv-four-texture" }?.drill)
        XCTAssertEqual(14, fourType.steps.first?.target)
        XCTAssertEqual(6, fourType.steps.first.map { ProgramLevels.seconds($0.feed) })
    }

    func testPickleballUsesItsOwnTablesAndDefaultKitchen() throws {
        let volley = BasicShot(speed: 12, angle: 25, feed: 10, runMode: .TWO_LINE, spread: 10)
        let program = try machineProgram(Drill("Volley", bagPosition: .PICKLEBALL_KITCHEN, shot: volley), nil, seed: 1).get()
        XCTAssertEqual(.Y1PB, program.model)
        XCTAssertEqual([238, 238], program.entries.map(\.wheelA))
        XCTAssertEqual([3000, 1300], program.entries.map(\.pan))
        XCTAssertEqual([1885, 1885], program.entries.map(\.elevation))
        XCTAssertEqual("pb-est-4", ShotGeometry.modelVersion(.Pickleball))
        MainActor.assumeIsolated {
            let prefs = MemoryStore()
            let store = AdvancedStore(prefs: prefs)
            XCTAssertEqual(.Light, store.kitchenStyle)
            store.changeKitchenStyle(.Dark)
            XCTAssertEqual(.Dark, AdvancedStore(prefs: prefs).kitchenStyle)
        }
    }

    func testOlderIOSTrainingCanStillFindRetiredDrill() {
        MainActor.assumeIsolated {
            let store = AdvancedStore(prefs: MemoryStore())
            let old = Training("Old training", entries: [TrainingEntry(drillId: "adv-drop-chase")])
            XCTAssertEqual("adv-drop-chase", store.itemsOf(old).first?.preset?.id)
            XCTAssertFalse(store.presets.contains { $0.id == "adv-drop-chase" })
        }
    }
}
