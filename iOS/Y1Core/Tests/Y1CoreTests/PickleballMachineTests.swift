import XCTest
@testable import Y1Core

/// A port of Android's PickleballMachineTest: the Y1PB tables, the programs built for it and its reachable targets.
final class PickleballMachineTests: XCTestCase {
    private let y1pb = MachineModel.Y1PB.tables
    private let bag = BagPosition.PICKLEBALL_BASELINE

    func testModelNumbersChooseTheMachineAndEachSportItsOwn() {
        XCTAssertEqual(.Y1, MachineModel(rawValue: "Y1"))
        XCTAssertEqual(.Y1PB, MachineModel(rawValue: "Y1PB"))
        XCTAssertNil(MachineModel(rawValue: "N4"))
        XCTAssertNil(MachineModel(rawValue: ""))
        XCTAssertEqual([.Tennis, .Padel], MachineModel.Y1.sports)
        XCTAssertEqual([.Pickleball], MachineModel.Y1PB.sports)
        for sport in Sport.allCases { for position in sport.bagPositions { XCTAssertEqual(sport, position.sport) } }
        XCTAssertEqual(.PICKLEBALL_BASELINE, Sport.Pickleball.newDrillBag)
    }

    func testNeoSpeedsAndAnglesSendTheY1pbTable() {
        XCTAssertEqual([158, 162, 168, 175, 186, 196, 210, 224, 238],
                       ProgramLevels.neoSpeed.map { y1pb.wheelPair($0, 0, neo: true).a })
        for level in ProgramLevels.neoSpeed {
            XCTAssertEqual(y1pb.neoWheels[level - 1], y1pb.wheels[y1pb.levelForNeo(level) - 1])
        }
        XCTAssertEqual([1305, 1450, 1595, 1740, 1885, 2030, 2175, 2320, 2465, 2610, 2755, 2900],
                       ProgramLevels.angle.map(y1pb.elevation))
        XCTAssertEqual([3000, 2600, 2100, 1850, 1300], ProgramLevels.neoAim.map { y1pb.pan(Float($0)) })
        XCTAssertEqual([3000, 2800, 2600, 2350, 2100, 1975, 1850, 1575, 1300], ProgramLevels.aim.map { y1pb.pan($0) })
    }

    func testNoPickleballLevelLeavesNeosRange() {
        for speed in ProgramLevels.speed {
            for spin in ProgramLevels.spin {
                let (a, b) = y1pb.wheelPair(speed, spin)
                XCTAssertTrue(max(a, b) <= 238 && min(a, b) >= 140, "speed \(speed) spin \(spin)")
            }
        }
        for aim in ProgramLevels.aim { XCTAssertTrue((1300...3000).contains(y1pb.pan(aim))) }
    }

    func testPickleballDrillsBuildForTheY1pbAndTennisDrillsForTheY1() throws {
        let steps = CourtPosition.all.map { Step($0.target, speed: 12, angle: 60, spin: 2, aim: $0.aim) }
        let pickleball = try machineProgram(Drill("Pickleball", steps: steps, bagPosition: bag), nil, seed: 0).get()
        XCTAssertEqual(.Y1PB, pickleball.model)
        XCTAssertTrue(pickleball.entries.allSatisfy { max($0.wheelA, $0.wheelB) <= 238 })
        let tennis = try machineProgram(Drill("Tennis", steps: steps), nil, seed: 0).get()
        XCTAssertEqual(.Y1, tennis.model)
        XCTAssertNotEqual(tennis.entries.map { [$0.wheelA, $0.pan] }, pickleball.entries.map { [$0.wheelA, $0.pan] })
        let padel = try machineProgram(Drill("Padel", steps: steps, bagPosition: .GLASS), nil, seed: 0).get()
        XCTAssertEqual(.Y1, padel.model)
        let custom = CustomBagPosition(name: "Corner", sport: .Pickleball)
        XCTAssertEqual(.Y1PB, try machineProgram(Drill("Custom", steps: steps, bagPosition: bag, customBag: custom), nil, seed: 0).get().model)
        for mode in RunMode.selectable {
            let shot = BasicShot(speed: 12, angle: 60, runMode: mode)
            let program = try machineProgram(Drill("Quick", bagPosition: bag, shot: shot), nil, seed: 3).get()
            XCTAssertEqual(.Y1PB, program.model)
            XCTAssertTrue(program.entries.allSatisfy { (1300...3000).contains($0.pan) && $0.wheelA <= 238 })
        }
        let test = try testShotProgram(Step(13, speed: 6, angle: 30, aim: 10), sport: .Pickleball).get()
        XCTAssertEqual(.Y1PB, test.model)
        XCTAssertEqual(1300, test.entries.first?.pan)
        let sweep = try machineProgram(Drill("Sweep", bagPosition: bag, shot: BasicShot(speed: 8, angle: 30, runMode: .SWEEP)),
                                       nil, seed: 0).get()
        XCTAssertEqual([3000, 2600, 2100, 1850, 1300, 1850, 2100, 2600], sweep.entries.map(\.pan))
    }

    func testAProgramRefusesValuesItsMachineCantTake() {
        let tennisFast = MachineVisit(wheelA: 250, wheelB: 250, pan: 2100, elevation: 2465, count: 1, timing: 6,
                                      recovery: false, selectionIndex: 0)
        XCTAssertFalse(Y1Program(entries: [tennisFast], model: .Y1PB).valid)
        let pickleballWide = MachineVisit(wheelA: 186, wheelB: 186, pan: 3000, elevation: 2030, count: 1, timing: 6,
                                          recovery: false, selectionIndex: 0)
        XCTAssertFalse(Y1Program(entries: [pickleballWide], model: .Y1).valid)
        XCTAssertTrue(Y1Program(entries: [pickleballWide], model: .Y1PB).valid)
        XCTAssertTrue(Y1Program(entries: [tennisFast], model: .Y1).valid)
    }

    func testBasicsAreNeosY1pbDrills() throws {
        let presets = Dictionary(uniqueKeysWithValues: try loadPickleballPresets().map { ($0.name, $0) })
        func visit(_ name: String) throws -> MachineVisit {
            let program = try machineProgram(nil, try XCTUnwrap(presets[name]), seed: 0).get()
            XCTAssertEqual(.Y1PB, program.model)
            XCTAssertEqual(1, program.entries.count)
            return try XCTUnwrap(program.entries.first)
        }
        XCTAssertEqual(MachineVisit(wheelA: 186, wheelB: 172, pan: 2100, elevation: 2175, count: 1, timing: 4, recovery: false,
                                    selectionIndex: 0), try visit("Baseline Drive"))
        XCTAssertEqual(.PICKLEBALL_KITCHEN, presets["Baseline Drive"]?.placement)
        XCTAssertEqual(MachineVisit(wheelA: 210, wheelB: 210, pan: 2100, elevation: 1305, count: 1, timing: 4, recovery: false,
                                    selectionIndex: 0), try visit("Serve Return"))
        XCTAssertEqual(MachineVisit(wheelA: 158, wheelB: 158, pan: 2100, elevation: 2610, count: 1, timing: 5, recovery: false,
                                    selectionIndex: 0), try visit("Cross Dink"))
        let basics = try XCTUnwrap(BuiltInTrainings.forSport(.Pickleball).first { $0.name == "Basics" })
        XCTAssertEqual(["PB1", "PB2", "PB3", "PB4", "PB5", "PB6"], basics.entries.map(\.drillId))
        XCTAssertEqual(Sport.Pickleball.firstPreset, basics.entries.first?.drillId)
        XCTAssertTrue(presets.values.allSatisfy { $0.placement.sport == .Pickleball })
    }

    func testEveryReachablePickleballTargetCanBeTappedAndFollowedAcrossSpins() {
        XCTAssertFalse(ShotGeometry.measured(.Pickleball))
        XCTAssertTrue(ShotGeometry.measured(.Tennis))
        XCTAssertTrue(ShotGeometry.measured(.Padel))
        XCTAssertEqual(Set(1...15), ShotGeometry.reachableTargets(bag))
        for position in Sport.Pickleball.bagPositions {
            let reachable = ShotGeometry.reachableTargets(position)
            XCTAssertFalse(reachable.isEmpty, position.label)
            for target in CourtPosition.all {
                for spin in ProgramLevels.spin {
                    let shot = ShotGeometry.newShot(target, position, previous: Step(3, spin: spin))
                    let flight = ShotGeometry.flight(shot.speed, shot.angle, shot.heading, shot.spin, position)
                    let bounce = flight.points.last!
                    XCTAssertEqual(target.target, shot.target)
                    XCTAssertFalse(flight.netHit || flight.landsShortOfNet, "\(target.target) from \(position.label)")
                    XCTAssertTrue(abs(bounce.x) <= PickleballCourt.halfWidth && bounce.z <= PickleballCourt.half,
                                  "\(target.target) from \(position.label): \(bounce)")
                    if reachable.contains(target.target) {
                        XCTAssertEqual(target, CourtPosition.of(bounce.x, bounce.z, .Pickleball),
                                       "\(target.target), \(position.label), spin \(spin)")
                        XCTAssertEqual(target.target, ShotGeometry.follow(shot, position).target)
                    }
                }
            }
        }
    }
}
