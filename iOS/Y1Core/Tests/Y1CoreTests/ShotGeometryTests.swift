import XCTest
@testable import Y1Core

final class ShotGeometryTests: XCTestCase {
    func testWholeAimLevelsSendAdvancedPositionsAndHalfStepsLieHalfwayOnBothUploadPaths() throws {
        XCTAssertEqual([-10, -7.5, -5, -2.5, 0, 2.5, 5, 7.5, 10], ProgramLevels.aim)
        XCTAssertEqual([2700, 2550, 2400, 2250, 2100, 1975, 1850, 1625, 1400], try ProgramLevels.aim.map { try ShotGeometry.pan($0) })
        XCTAssertEqual([2700, 2550, 2400, 2250, 2100, 1975, 1850, 1675, 1500],
                       try ProgramLevels.aim.map { try ShotGeometry.pan($0, neo: true) })
        let narrow = Drill("Narrow", shot: BasicShot(runMode: .TWO_LINE, spread: 5))
        XCTAssertEqual([2400, 1850], try machineProgram(narrow, nil, seed: 0).get().entries.map(\.pan))
        for aim in ProgramLevels.aim {
            let shot = Step(3, aim: aim)
            let drill = Drill("Check", steps: [shot], bagPosition: .M3)
            XCTAssertEqual(drill, try JSONDecoder().decode(Drill.self, from: JSONEncoder().encode(drill)))
            let pan = try ShotGeometry.pan(aim)
            XCTAssertEqual(aim, ShotGeometry.approximateHeading(pan))
            let custom = BasicShot(aim: aim)
            XCTAssertEqual(pan, try testShotProgram(custom).get().entries[0].pan)
            XCTAssertEqual(pan, try machineProgram(Drill("Custom", shot: custom), nil, seed: 0).get().entries[0].pan)
            XCTAssertEqual(pan, try testShotProgram(shot).get().entries[0].pan)
            XCTAssertEqual(pan, try machineProgram(drill, nil, seed: 0).get().entries[0].pan)
        }
    }

    func testFineStepsLieInProportionBetweenTheUsualOnesOnBothMachines() throws {
        XCTAssertEqual(41, ProgramLevels.fineAim.count)
        XCTAssertTrue(ProgramLevels.aim.allSatisfy(ProgramLevels.fineAim.contains) &&
                      ProgramLevels.angle.allSatisfy(ProgramLevels.fineAngle.contains))
        XCTAssertEqual([2100, 2075, 2050, 2025, 2000, 1975], try [0, 0.5, 1, 1.5, 2, 2.5].map { try ShotGeometry.pan($0) })
        XCTAssertEqual([1890, 1917, 1944, 1971, 1998, 2025], (25...30).map(MachineTables.tennis.elevation))
        for model in MachineModel.allCases {
            let tables = model.tables
            let elevations = ProgramLevels.fineAngle.map(tables.elevation)
            let pans = ProgramLevels.fineAim.map { tables.pan($0) }
            XCTAssertEqual(tables.elevations, ProgramLevels.angle.map(tables.elevation))
            XCTAssertTrue(zip(elevations, elevations.dropFirst()).allSatisfy { $1 > $0 })
            XCTAssertTrue(zip(pans, pans.dropFirst()).allSatisfy { $1 < $0 })
            for (elevation, pan) in zip(elevations, pans) {
                XCTAssertTrue(tables.accepts(MachineVisit(wheelA: 200, wheelB: 200, pan: pan, elevation: elevation, count: 1,
                                                          timing: 3, recovery: false, selectionIndex: 0)))
            }
        }
        XCTAssertThrowsError(try ShotGeometry.pan(0.25))
        let step = Step(3, angle: 27, aim: -3.5)
        let sent = try machineProgram(Drill("Fine", steps: [step]), nil, seed: 0).get().entries[0]
        XCTAssertEqual([2310, 1944], [sent.pan, sent.elevation])
        XCTAssertEqual(sent, try testShotProgram(step).get().entries[0])
        let lines = Drill("Lines", shot: BasicShot(angle: 27, runMode: .TWO_LINE, spread: 5.5))
        XCTAssertEqual([2430, 1805], try machineProgram(lines, nil, seed: 0).get().entries.map(\.pan))
        // The drawn flight follows the fine values too.
        let ends = (25...30).map { ShotGeometry.flight(10, $0, 0, 0, .BASELINE).points.last!.z }
        XCTAssertTrue(zip(ends, ends.dropFirst()).allSatisfy { (0.15...0.6).contains($1 - $0) }, "\(ends)")
    }

    func testAtTheBaselineTheBagStandsInsideTheCourt() {
        XCTAssertEqual(-TennisCourt.half, ShotGeometry.bagZ(.BASELINE) - ShotGeometry.bagBack, accuracy: 0.0001)
        XCTAssertEqual([.BASELINE, .M1, .M2, .M3, .M4, .T], Sport.Tennis.bagPositions)
    }

    func testALowShotStopsAtTheNetAndAClearShotBounces() {
        let low = ShotGeometry.flight(11, 10, 0, 0, .BASELINE)
        XCTAssertTrue(low.netHit)
        XCTAssertFalse(low.landsShortOfNet)
        XCTAssertEqual(0, low.points.last!.z, accuracy: 0.0001)
        XCTAssertTrue((0...ShotGeometry.netHeight(0)).contains(low.points.last!.y))
        let clear = ShotGeometry.flight(12, 25, 0, 0, .M2)
        XCTAssertFalse(clear.netHit)
        XCTAssertFalse(clear.landsShortOfNet)
        XCTAssertEqual(ShotGeometry.bagZ(.M2), clear.points.first!.z, accuracy: 0.0001)
        XCTAssertEqual(0, clear.points.last!.y, accuracy: 0.0001)
    }

    func testEveryReachableGridPositionCanBePlayedFromEachBagPositionWithEachSpin() {
        XCTAssertEqual(Array(1...15), CourtPosition.all.map(\.target))
        for bag in Sport.Tennis.bagPositions {
            let reachable = ShotGeometry.reachableTargets(bag)
            XCTAssertFalse(reachable.isEmpty, bag.label)
            for position in CourtPosition.all {
                for spin in ProgramLevels.spin {
                    let shot = ShotGeometry.newShot(position, bag, previous: Step(3, spin: spin))
                    let flight = ShotGeometry.flight(shot.speed, shot.angle, shot.heading, shot.spin, bag)
                    let bounce = flight.points.last!
                    let label = "\(position.description), \(bag.label), spin \(spin)"
                    XCTAssertEqual(position.target, shot.target, label)
                    XCTAssertFalse(flight.netHit || flight.landsShortOfNet, label)
                    XCTAssertTrue(abs(bounce.x) <= TennisCourt.halfWidth && bounce.z <= TennisCourt.half, label)
                    XCTAssertEqual(position.row, CourtPosition.row(bounce.z, .Tennis), label)
                    if reachable.contains(position.target) {
                        XCTAssertEqual(position, CourtPosition.of(bounce.x, bounce.z, .Tennis), label)
                        XCTAssertEqual(position.target, ShotGeometry.follow(shot, bag).target, label)
                    }
                }
            }
        }
    }

    func testATargetIsAColumnBandAndADepthRow() {
        XCTAssertEqual([-10, -5, 0, 5, 10], CourtPosition.all.prefix(5).map(\.aim))
        func widths(_ b: [Float]) -> [Float] { (0..<(b.count - 1)).map { b[$0 + 1] - b[$0] } }
        for sport in Sport.allCases {
            let atNet = widths(CourtPosition.columnBounds(sport, 0))
            let atBack = widths(CourtPosition.columnBounds(sport, ShotGeometry.courtHalf(sport)))
            XCTAssertTrue(atBack[2] > atNet[2] && atBack[1] > atNet[1], sport.label)
        }
        let tennis = widths(CourtPosition.columnBounds(.Tennis))
        XCTAssertTrue(tennis.first! > tennis[2] && tennis.last! > tennis[2])
        let padel = widths(CourtPosition.columnBounds(.Padel))
        XCTAssertTrue(padel.first! < padel[2] && padel.last! < padel[2])
        // Halfway between two columns takes the one nearer the centre.
        XCTAssertEqual([0, 1, 1, 2, 2, 2, 3, 3, 4], ProgramLevels.aim.map { CourtPosition.column(aim: $0) })
        XCTAssertEqual([0, 1, 1, 2, 2, 3, 3, 4], [-8, -7, -3, -2, 2, 3, 7, 8].map { CourtPosition.column(aim: $0) })
        for sport in Sport.allCases {
            let rowBounds = CourtPosition.bounds(sport)
            for position in CourtPosition.all {
                let z0 = rowBounds[position.row], z1 = rowBounds[position.row + 1]
                for fz: Float in [0.05, 0.95] {
                    let z = z0 + (z1 - z0) * fz
                    let cols = CourtPosition.columnBounds(sport, z)
                    let x0 = cols[position.column], x1 = cols[position.column + 1]
                    for fx: Float in [0.05, 0.95] {
                        XCTAssertEqual(position, CourtPosition.of(x0 + (x1 - x0) * fx, z, sport))
                    }
                }
            }
        }
        XCTAssertEqual(1, CourtPosition.of(-TennisCourt.halfWidth, 0).target)
        XCTAssertEqual(15, CourtPosition.of(TennisCourt.halfWidth, TennisCourt.half).target)
        XCTAssertEqual(11, CourtPosition.of(-10, 20).target)
    }

    func testATapKeepsThePreviousSpeedAndElevationWhenTheyReachTheTarget() {
        let previous = Step(13, count: 4, speed: 12, angle: 35, interval: 6, feed: 2, aim: 0)
        for (target, aim) in [(11, Float(-10)), (12, -5), (14, 5), (15, 10)] {
            let shot = ShotGeometry.newShot(CourtPosition.all[target - 1], .BASELINE, previous: previous)
            XCTAssertEqual([target, 12, 35], [shot.target, shot.speed, shot.angle])
            XCTAssertEqual(aim, shot.aim)
            XCTAssertEqual([4, 0, 2, 6], [shot.count, shot.spin, shot.feed, shot.interval])
            XCTAssertNotEqual(previous.id, shot.id)
        }
    }

    func testTapsFromTheBaselineStayAtRallyHeightNearTheTargetCentre() {
        for position in CourtPosition.all {
            let shot = ShotGeometry.newShot(position, .BASELINE)
            let bounce = ShotGeometry.flight(shot.speed, shot.angle, shot.heading, shot.spin, .BASELINE).points.last!
            XCTAssertTrue(shot.angle <= 45, "Target \(position.target): \(shot.angle)°")
            XCTAssertEqual(position, CourtPosition.of(bounce.x, bounce.z, .Tennis), "Target \(position.target)")
            XCTAssertTrue(abs(bounce.z - position.depthCentre) <= ShotGeometry.nearCentre, "Target \(position.target)")
        }
    }

    func testTheNumberIsTheZoneOfTheBounceWhereverTheStepCameFrom() {
        let bag = BagPosition.BASELINE
        let deep = ShotGeometry.newShot(CourtPosition.all[12], bag)
        XCTAssertEqual([13, 11, 35], [deep.target, deep.speed, deep.angle])
        XCTAssertEqual(0, deep.aim)
        func follow(_ change: (inout Step) -> Void) -> Int { ShotGeometry.follow(deep.with(change), bag).target }
        for from in [3, 8, 13] {
            XCTAssertEqual(13, follow { $0.target = from; $0.speed = 12; $0.angle = 30 })
            XCTAssertEqual(8, follow { $0.target = from; $0.angle = 30 })
        }
        XCTAssertEqual(8, follow { $0.angle = 20 })
        XCTAssertEqual(3, follow { $0.speed = 6; $0.angle = 40 })
        XCTAssertEqual(14, follow { $0.aim = 5 })
        XCTAssertEqual(11, follow { $0.aim = -10 })
        XCTAssertEqual(15, follow { $0.aim = 7.5 })
        XCTAssertEqual(12, follow { $0.aim = -2.5 })
        for spin in ProgramLevels.spin {
            let wide = ShotGeometry.follow(Step(6, speed: 12, angle: 25, spin: spin, aim: -10), bag)
            XCTAssertEqual(0, (wide.target - 1) % CourtPosition.columns, "spin \(spin)")
        }
        XCTAssertTrue(ShotGeometry.flight(11, 10, 0, 0, bag).netHit)
        XCTAssertEqual(13, follow { $0.angle = 10 })
        XCTAssertTrue(ShotGeometry.flight(9, 5, 0, 0, bag).landsShortOfNet)
        XCTAssertEqual(13, follow { $0.speed = 9; $0.angle = 5 })
        XCTAssertEqual(13, follow { $0.speed = 9; $0.angle = 5; $0.aim = 10 })
    }

    func testAStepWithoutAimKeepsItsDirectionOnceItIsEdited() throws {
        let older = Step(11, speed: 9, angle: 30)
        let edited = ShotGeometry.follow(older, .BASELINE)
        XCTAssertEqual(-10, edited.aim)
        XCTAssertEqual(older.heading, edited.heading)
        XCTAssertEqual(2700, try ShotGeometry.pan(older.heading))
    }

    func testMovingTheBagRenumbersAimedShotsOnly() {
        let aimed = ShotGeometry.newShot(CourtPosition.all[7], .BASELINE)
        let older = Step(3)
        let moved = Drill("Move", steps: [aimed, older]).withBag(.T)
        XCTAssertEqual(.T, moved.bagPosition)
        XCTAssertEqual(13, moved.steps[0].target)
        XCTAssertEqual(aimed.with { $0.target = 13 }, moved.steps[0])
        XCTAssertEqual(older, moved.steps[1])
        let pattern = Drill("Pattern", graph: RandomGraph(states: [DrillState(members: [aimed], x: 0, y: 0)]))
        XCTAssertEqual([moved.steps[0]], pattern.withBag(.T).graph!.targets)
    }

    func testAShotBouncingBeforeTheNetIsShortEvenWithoutNetContact() {
        let short = ShotGeometry.flight(1, 5, 0, 0, .BASELINE)
        XCTAssertFalse(short.netHit)
        XCTAssertTrue(short.landsShortOfNet)
        XCTAssertEqual(0, short.points.last!.y, accuracy: 0.0001)
    }

    private func calibrationTaps(_ profile: CalibrationProfile?) -> [CalibrationSample] {
        TrajectoryCalibration.steps.enumerated().map { i, step in
            let end = ShotGeometry.flight(step.visit, .BASELINE, profile: profile).points.last!
            return CalibrationSample(stepIndex: i, actualX: end.x, actualZ: end.z, wheelA: step.visit.wheelA,
                                     wheelB: step.visit.wheelB, pan: step.visit.pan, elevation: step.visit.elevation)
        }
    }

    func testCalibrationShotsLandWellInsideTheReceivingHalf() {
        for step in TrajectoryCalibration.steps {
            let flight = ShotGeometry.flight(step.visit, .BASELINE)
            let end = flight.points.last!
            XCTAssertFalse(flight.stopped, step.label)
            XCTAssertTrue((4...11).contains(end.z) && abs(end.x) < TennisCourt.singlesHalfWidth, step.label)
        }
    }

    func testCalibrationKeepsTheModelForMarksOnItsBouncesAndRecoversAMachinesCorrections() {
        let plain = ShotGeometry.fitCalibration("NESP-TEST", calibrationTaps(nil))
        XCTAssertEqual(1, plain.speedScale, accuracy: 0.002)
        XCTAssertEqual(0, plain.angleOffsetDeg, accuracy: 0.05)
        XCTAssertEqual(1, plain.aimScale, accuracy: 0.005)
        XCTAssertEqual(0, plain.aimOffsetDeg, accuracy: 0.05)
        XCTAssertEqual(1, plain.spinScale, accuracy: 0.02)
        XCTAssertEqual(ShotGeometry.modelVersion, plain.model)

        let machine = CalibrationProfile(machineId: "x", speedScale: 1.03, angleOffsetDeg: 1, aimScale: 1.08, aimOffsetDeg: 0.6,
                                         spinScale: 1.4)
        let taps = calibrationTaps(machine)
        let fitted = ShotGeometry.fitCalibration("NESP-TEST", taps)
        XCTAssertEqual(1.03, fitted.speedScale, accuracy: 0.01)
        XCTAssertEqual(1, fitted.angleOffsetDeg, accuracy: 0.5)
        XCTAssertEqual(1.08, fitted.aimScale, accuracy: 0.03)
        XCTAssertEqual(0.6, fitted.aimOffsetDeg, accuracy: 0.25)
        XCTAssertEqual(1.4, fitted.spinScale, accuracy: 0.25)
        XCTAssertTrue(ShotGeometry.calibrationMiss(fitted, taps) < 0.15)
        XCTAssertTrue(ShotGeometry.calibrationMiss(nil, taps) > 0.5)
    }

    func testCalibrationIgnoresAMistapAndAppliesToEveryShot() {
        var taps = calibrationTaps(nil)
        taps[1].actualZ += 4
        let fitted = ShotGeometry.fitCalibration("NESP-TEST", taps)
        XCTAssertEqual(1, fitted.speedScale, accuracy: 0.015)
        let off = CalibrationProfile(machineId: "x", speedScale: 1.05, aimOffsetDeg: 2)
        let straight = ShotGeometry.flight(9, 45, 0, 0, .BASELINE, profile: off).points.last!
        let plain = ShotGeometry.flight(9, 45, 0, 0, .BASELINE).points.last!
        XCTAssertTrue(straight.x > 0.5 && straight.z > plain.z)
    }

    func testACalibrationFittedToAnotherModelIsFittedAgain() {
        let fitted = ShotGeometry.fitCalibration("NESP-NEW", calibrationTaps(CalibrationProfile(machineId: "x", speedScale: 1.03)))
        XCTAssertEqual(fitted, ShotGeometry.current(fitted))
        let refitted = ShotGeometry.current(fitted.with { $0.model = "2026-11-23"; $0.speedScale = 1 })
        XCTAssertEqual(ShotGeometry.modelVersion, refitted.model)
        XCTAssertEqual(fitted.speedScale, refitted.speedScale, accuracy: 1e-6)
    }

    private func padelTaps(_ profile: CalibrationProfile?) -> [CalibrationSample] {
        TrajectoryCalibration.padelSteps.enumerated().map { i, step in
            let end = ShotGeometry.flight(step.visit, .GLASS, profile: profile).points.last!
            return CalibrationSample(stepIndex: i, actualX: end.x, actualZ: end.z, wheelA: step.visit.wheelA,
                                     wheelB: step.visit.wheelB, pan: step.visit.pan, elevation: step.visit.elevation,
                                     sport: .Padel)
        }
    }

    func testTennisCalibrationStandsOnTheBaselineAndReadsOldSamples() throws {
        XCTAssertEqual(TrajectoryCalibration.steps, TrajectoryCalibration.steps(.Tennis))
        XCTAssertEqual(["Speed 7 · 35°", "Speed 12 · 30°", "Speed 11 · 30° · Aim −10°", "Speed 11 · 30° · Aim +10°",
                        "Speed 10 · 30° · Aim −10°", "Speed 10 · 30° · Aim +10°", "Speed 8 · 60° · Aim −10°",
                        "Speed 8 · 60° · Aim +10°", "Speed 12 · 30° · Spin +2", "Speed 12 · 30° · Spin −2"],
                       TrajectoryCalibration.steps.map(\.label))
        XCTAssertEqual(.BASELINE, ShotGeometry.calibrationBag(.Tennis))
        // Samples and profiles saved before padel calibration existed read as tennis.
        let old = try JSONDecoder().decode(CalibrationSample.self, from: Data(
            #"{"stepIndex":0,"actualX":0.1,"actualZ":5.2,"wheelA":212,"wheelB":212,"pan":2100,"elevation":2465}"#.utf8))
        XCTAssertEqual(.Tennis, old.sport)
        let profile = try JSONDecoder().decode(CalibrationProfile.self, from: Data(#"{"machineId":"NESP-5101"}"#.utf8))
        XCTAssertEqual(.Tennis, profile.sport)
    }

    // A machine 6 % off in speed, 2° off in launch angle, with its aim 10 % off in width and 2° off centre, and up to
    // twice the spin.
    private var likelyMachines: [CalibrationProfile] {
        var machines: [CalibrationProfile] = []
        for speed in [0.94, 1, 1.06] { for angle in [-2.0, 0, 2] { for width in [0.9, 1, 1.1] {
            for centre in [-2.0, 0, 2] { for spin in [0.0, 1, 2] {
                machines.append(CalibrationProfile(machineId: "x", speedScale: speed, angleOffsetDeg: angle, aimScale: width,
                                                   aimOffsetDeg: centre, spinScale: spin))
            } }
        } } }
        return machines
    }

    func testTennisCalibrationShotsBounceInsideTheDoublesCourtOnAnyLikelyMachine() {
        let machines = likelyMachines
        for step in TrajectoryCalibration.steps {
            let flight = ShotGeometry.flight(step.visit, .BASELINE)
            // Low enough for an indoor hall.
            XCTAssertTrue(flight.points.map(\.y).max()! < 6, step.label)
            for machine in machines {
                let other = ShotGeometry.flight(step.visit, .BASELINE, profile: machine)
                let end = other.points.last!
                XCTAssertFalse(other.stopped, "\(step.label) on \(machine)")
                XCTAssertTrue((2...TennisCourt.half).contains(end.z) && abs(end.x) < TennisCourt.halfWidth,
                              "\(step.label) on \(machine): \(end)")
            }
        }
        // The short straight ball stays in the service box.
        let short = TrajectoryCalibration.steps[0]
        for machine in machines {
            let end = ShotGeometry.flight(short.visit, .BASELINE, profile: machine).points.last!
            XCTAssertTrue(end.z < TennisCourt.service, "\(short.label) on \(machine): \(end)")
        }
    }

    func testPadelCalibrationShotsBounceInsideTheGlassOnAnyLikelyMachine() {
        XCTAssertEqual(.GLASS, ShotGeometry.calibrationBag(.Padel))
        XCTAssertEqual(TrajectoryCalibration.padelSteps, TrajectoryCalibration.steps(.Padel))
        // The Y1's back is against the back glass, so it launches 30 cm in front of it.
        XCTAssertEqual(-PadelCourt.half + ShotGeometry.bagBack, ShotGeometry.bagZ(.GLASS), accuracy: 1e-4)
        for step in TrajectoryCalibration.padelSteps {
            let flight = ShotGeometry.flight(step.visit, .GLASS)
            let end = flight.points.last!
            XCTAssertFalse(flight.stopped, step.label)
            XCTAssertTrue((3...8).contains(end.z) && abs(end.x) < 3.5, "\(step.label): \(end)")
            XCTAssertTrue(flight.points.map(\.y).max()! < 5, step.label)
        }
        // Every ball still clears the net and bounces before it reaches any glass.
        let machines = likelyMachines
        for step in TrajectoryCalibration.padelSteps {
            for machine in machines {
                let flight = ShotGeometry.flight(step.visit, .GLASS, profile: machine)
                let end = flight.points.last!
                XCTAssertFalse(flight.stopped, "\(step.label) on \(machine)")
                XCTAssertTrue((1.5...9.65).contains(end.z) && abs(end.x) < 4.5, "\(step.label) on \(machine): \(end)")
            }
        }
        // The short straight ball stays in the service zone.
        let short = TrajectoryCalibration.padelSteps[0]
        for machine in machines {
            let end = ShotGeometry.flight(short.visit, .GLASS, profile: machine).points.last!
            XCTAssertTrue(end.z < PadelCourt.service, "\(short.label) on \(machine): \(end)")
        }
    }

    func testPadelCalibrationRecoversAMachinesCorrections() {
        let plain = ShotGeometry.fitCalibration("NESP-TEST", padelTaps(nil), .Padel)
        XCTAssertEqual(.Padel, plain.sport)
        XCTAssertEqual(1, plain.speedScale, accuracy: 0.002)
        XCTAssertEqual(0, plain.angleOffsetDeg, accuracy: 0.05)
        XCTAssertEqual(1, plain.aimScale, accuracy: 0.005)
        XCTAssertEqual(0, plain.aimOffsetDeg, accuracy: 0.05)
        XCTAssertEqual(1, plain.spinScale, accuracy: 0.02)

        let machine = CalibrationProfile(machineId: "x", speedScale: 1.03, angleOffsetDeg: 1, aimScale: 1.08, aimOffsetDeg: 0.6,
                                         spinScale: 1.4)
        let taps = padelTaps(machine)
        let fitted = ShotGeometry.fitCalibration("NESP-TEST", taps, .Padel)
        XCTAssertEqual(1.03, fitted.speedScale, accuracy: 0.01)
        XCTAssertEqual(1, fitted.angleOffsetDeg, accuracy: 0.5)
        // The aimed balls fly shorter than in tennis, so the prior holds the aim width back a little more.
        XCTAssertEqual(1.08, fitted.aimScale, accuracy: 0.04)
        XCTAssertEqual(0.6, fitted.aimOffsetDeg, accuracy: 0.25)
        XCTAssertEqual(1.4, fitted.spinScale, accuracy: 0.3)
        XCTAssertTrue(ShotGeometry.calibrationMiss(fitted, taps) < 0.15)
        XCTAssertTrue(ShotGeometry.calibrationMiss(nil, taps) > 0.4)
        // Refitting a padel profile keeps it on the padel court.
        let refitted = ShotGeometry.current(fitted.with { $0.model = "2026-11-23" })
        XCTAssertEqual(.Padel, refitted.sport)
        XCTAssertEqual(fitted.speedScale, refitted.speedScale, accuracy: 1e-6)
    }

    func testPadelFitMeasuresABallTheModelSendsIntoTheGlass() {
        // A fast machine: the default model's speed 10 ball at 30° with topspin bounces 3.4 m short of the glass, but on
        // this machine it flies into the glass. The fit ignores the walls, so it still sees how far the ball would fly.
        let step = TrajectoryCalibration.padelSteps[8]
        let fast = CalibrationProfile(machineId: "x", speedScale: 1.14)
        XCTAssertTrue(ShotGeometry.flight(step.visit, .GLASS, profile: fast).wallHit)
        let beyond = ShotGeometry.calibrationBounce(padelTaps(nil)[8], fast)
        XCTAssertTrue(beyond.z > PadelCourt.half, "\(beyond)")
        XCTAssertEqual(0, beyond.y, accuracy: 1e-4)
    }

    func testTennisAndPadelProfilesAreKeptApart() {
        XCTAssertEqual("NESP-5101", Sport.Tennis.key("NESP-5101"))
        XCTAssertEqual("padel.NESP-5101", Sport.Padel.key("NESP-5101"))
    }

    func testFlightDurationFollowsPhysicsAndPerspectiveGrowsNearTheCamera() {
        let netHit = ShotGeometry.flight(11, 10, 0, 0, .BASELINE)
        let drive = ShotGeometry.flight(12, 20, 0, 0, .BASELINE)
        let lob = ShotGeometry.flight(12, 55, 0, 0, .BASELINE)
        XCTAssertTrue((0.5...1.0).contains(netHit.duration))
        XCTAssertTrue((1.0...1.4).contains(drive.duration))
        XCTAssertTrue((2.0...2.8).contains(lob.duration))
        XCTAssertTrue(netHit.duration < drive.duration && drive.duration < lob.duration)

        let fallback = previewClearingFlight(0, .BASELINE, 8, 0.85)
        XCTAssertTrue((0.8...1.5).contains(fallback.duration))

        let view = CourtCamera(width: 400, height: 240, yaw: -2.90, tilt: 0.35, flight: drive)
        let far = view.perspective(drive.points.first!)
        let near = view.perspective(drive.points.last!)
        XCTAssertTrue(near > far)
    }
}

final class BuiltInDrillsTests: XCTestCase {
    private var presets: [Preset] { MainActor.assumeIsolated { AdvancedStore(prefs: MemoryStore()).presets } }

    func testBasicsUseTheAppsOwnSpeedLevels() throws {
        let byName = Dictionary(presets.filter { $0.category == "Basic" }.map { ($0.name, $0) }, uniquingKeysWith: { a, _ in a })
        XCTAssertEqual([BasicShot(speed: 2, angle: 60, spin: 0, feed: 7)], byName["Toss"]!.shots)
        XCTAssertEqual([BasicShot(speed: 4, angle: 40, spin: 0, feed: 8)], byName["Mini-Tennis"]!.shots)
        XCTAssertEqual(.T, byName["Mini-Tennis"]!.placement)
        XCTAssertEqual([BasicShot(speed: 10, angle: 30, spin: 1, feed: 8)], byName["Baseline"]!.shots)
        XCTAssertEqual(.M2, byName["Baseline"]!.placement)
        XCTAssertEqual([BasicShot(speed: 9, angle: 23, spin: 0, feed: 9, runMode: .TWO_LINE, spread: 5)], byName["Volleys"]!.shots)
        XCTAssertEqual(.M2, byName["Volleys"]!.placement)
        XCTAssertEqual([BasicShot(speed: 6, angle: 60, spin: 0, feed: 6)], byName["Overhead"]!.shots)
        XCTAssertEqual([BasicShot(speed: 9, angle: 55, spin: 0, feed: 7)], byName["Moonball"]!.shots)
        // 23° lies between the measured 20° and 25°.
        XCTAssertEqual([1832, 1832], try machineProgram(nil, byName["Volleys"], seed: 1).get().entries.map(\.elevation))
        XCTAssertEqual(232, try machineProgram(nil, byName["Baseline"], seed: 1).get().entries[0].wheelA)
    }

    func testEveryBasicsShotBouncesInTheCourt() {
        for preset in presets where preset.category == "Basic" {
            let shot = preset.shots[0]
            for aim in shot.runMode.symmetric ? [-shot.width, shot.width] : [shot.aim] {
                let flight = ShotGeometry.flight(shot.speed, shot.angle, aim, shot.spin, preset.placement)
                let bounce = flight.points.last!
                XCTAssertTrue(!flight.stopped && (0...TennisCourt.half).contains(bounce.z) && abs(bounce.x) < TennisCourt.halfWidth,
                              preset.name)
            }
        }
    }

    func testAdvancedTrainingPlaysTenBuiltInDrills() throws {
        let items = MainActor.assumeIsolated { AdvancedStore(prefs: MemoryStore()).itemsOf(BuiltInTrainings.forSport(.Tennis).first { $0.name == "Advanced" }!) }
        XCTAssertEqual(10, items.count)
        for item in items {
            let drill = try XCTUnwrap(item.preset?.drill, item.entry.drillId)
            XCTAssertEqual(drill, item.cardDrill)
            XCTAssertTrue(!drill.tags.isEmpty && drill.tags == cleanTags(drill.tags), drill.name)
            XCTAssertEqual(drill, drill.withBag(drill.placement), drill.name)
            for step in drill.steps + (drill.graph?.targets ?? []) {
                let flight = ShotGeometry.flight(step.speed, step.angle, step.heading, step.spin, drill.placement)
                XCTAssertTrue(!flight.stopped && !flight.landsShortOfNet, drill.name)
            }
            if let shot = drill.shot {
                for aim: Float in [-10, -5, 0, 5, 10] {
                    let bounce = ShotGeometry.flight(shot.speed, shot.angle, aim, shot.spin, drill.placement).points.last!
                    XCTAssertTrue((0...TennisCourt.half).contains(bounce.z) && abs(bounce.x) < TennisCourt.halfWidth, drill.name)
                }
            }
            XCTAssertNoThrow(try prepareTraining(drill, item.preset, seed: 1).program.get(), drill.name)
        }
    }
}
