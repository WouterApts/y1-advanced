import XCTest
@testable import Y1Core

final class SportTests: XCTestCase {
    func testEachSportOffersItsOwnBagPositionsFromTheBackToTheNet() {
        XCTAssertEqual([.BASELINE, .M1, .M2, .M3, .M4, .T], Sport.Tennis.bagPositions)
        XCTAssertEqual([.GLASS, .PADEL_M1, .PADEL_M2, .PADEL_T, .PADEL_SERVICE_LEFT, .PADEL_SERVICE_RIGHT], Sport.Padel.bagPositions)
        XCTAssertEqual(["Back glass", "1 meter", "2 meters", "On the T", "Service line left", "Service line right"],
                       Sport.Padel.bagPositions.map(\.description))
    }

    func testPadelPositionsPutTheBagsBackOnItsMark() {
        func back(_ bag: BagPosition) -> Float { ShotGeometry.bagZ(bag) - ShotGeometry.bagBack }
        XCTAssertEqual(-PadelCourt.half, back(.GLASS), accuracy: 0.001)
        XCTAssertEqual(-PadelCourt.half + 1, back(.PADEL_M1), accuracy: 0.001)
        XCTAssertEqual(-PadelCourt.half + 2, back(.PADEL_M2), accuracy: 0.001)
        XCTAssertEqual(-PadelCourt.service, back(.PADEL_T), accuracy: 0.001)
        XCTAssertEqual(-PadelCourt.half, back(.PADEL_LEFT), accuracy: 0.001)
        XCTAssertEqual(-PadelCourt.half, back(.PADEL_RIGHT), accuracy: 0.001)
    }

    func testPadelCornersStandInsideTheSideGlassAndFaceTheFarT() {
        for centre in [BagPosition.GLASS, .PADEL_M1, .PADEL_M2, .PADEL_T] {
            let pose = ShotGeometry.bagPose(centre)
            XCTAssertEqual(0, pose.x)
            XCTAssertEqual(0, pose.yaw)
        }
        let left = ShotGeometry.bagPose(.PADEL_LEFT)
        let right = ShotGeometry.bagPose(.PADEL_RIGHT)
        XCTAssertEqual(-PadelCourt.cornerX, left.x, accuracy: 0.0001)
        XCTAssertEqual(PadelCourt.cornerX, right.x, accuracy: 0.0001)
        XCTAssertGreaterThan(left.yaw, 0)
        XCTAssertEqual(-left.yaw, right.yaw, accuracy: 1e-9)
        for pose in [left, right] {
            let xAtFarT = Double(pose.x) + Double(PadelCourt.service - pose.z) * tan(pose.yaw)
            XCTAssertEqual(0, xAtFarT, accuracy: 1e-4)
        }
    }

    func testPadelWallHitStopsBeforeBounceAndKeepsRowOnFollow() {
        let deep = ShotGeometry.flight(12, 35, 0, 0, .PADEL_T, profile: nil)
        XCTAssertTrue(deep.wallHit)
        XCTAssertFalse(deep.netHit)
        XCTAssertFalse(deep.landsShortOfNet)
        XCTAssertEqual(PadelCourt.half, deep.points.last!.z, accuracy: 0.01)
        XCTAssertGreaterThan(deep.points.last!.y, 0)

        let profile = CalibrationProfile(machineId: "NESP-CAL", speedScale: 1.05, angleOffsetDeg: 1.0)
        let calibrated = ShotGeometry.flight(12, 35, 0, 0, .PADEL_T, profile: profile)
        XCTAssertTrue(calibrated.wallHit)
        XCTAssertFalse(calibrated.netHit)
        XCTAssertEqual(PadelCourt.half, calibrated.points.last!.z, accuracy: 0.01)

        XCTAssertEqual(8, ShotGeometry.follow(Step(8, speed: 12, angle: 35, aim: 5), .PADEL_T).target)
    }

    func testMovingPadelDrillToCornerRenumbersByWhereShotsBounce() {
        let steps = CourtPosition.all.map { ShotGeometry.newShot($0, .GLASS) }
        let drill = Drill("Padel", steps: steps, bagPosition: .GLASS)
        for corner in [BagPosition.PADEL_LEFT, .PADEL_RIGHT] {
            let moved = drill.withBag(corner)
            XCTAssertEqual(corner, moved.bagPosition)
            for (before, after) in zip(steps, moved.steps) {
                XCTAssertEqual(before.aim, after.aim)
                let flight = ShotGeometry.flight(after.speed, after.angle, after.heading, after.spin, corner, profile: nil)
                if !flight.stopped && !flight.landsShortOfNet {
                    let bounce = flight.points.last!
                    XCTAssertEqual(CourtPosition.of(bounce.x, bounce.z, .Padel).target, after.target)
                }
            }
        }
    }

    func testTurnedPadelCustomBagNumbersShotsByBounceBandAndFlagsUnreachableTargets() {
        let custom = CustomBagPosition(name: "Custom Angle", x: 2.5, fromBack: 3, angleDeg: -20, sport: .Padel)
        XCTAssertEqual(7, ShotGeometry.follow(Step(8, speed: 7, angle: 25, aim: 0), .GLASS, custom).target)
        XCTAssertEqual(6, ShotGeometry.follow(Step(7, speed: 7, angle: 25, aim: -5), .GLASS, custom).target)
        let reachable = ShotGeometry.reachableTargets(.GLASS, custom)
        XCTAssertTrue(reachable.contains(6) && reachable.contains(7) && reachable.contains(13))
        XCTAssertFalse(reachable.contains(10) || reachable.contains(15))
    }

    func testPadelTestShotBouncesBehindTheServiceLine() {
        let flight = ShotGeometry.flight(11, 25, 0, 0, .GLASS, profile: nil)
        XCTAssertFalse(flight.netHit || flight.landsShortOfNet)
        XCTAssertTrue((PadelCourt.service...PadelCourt.half).contains(flight.points.last!.z))
    }

    func testTennisKeepsItsKeysAndPadelHasItsOwn() {
        XCTAssertEqual("drills", Sport.Tennis.key("drills"))
        XCTAssertEqual("padel.drills", Sport.Padel.key("drills"))
        XCTAssertNil(Sport.Tennis.newDrillBag)
        XCTAssertEqual(.GLASS, Sport.Padel.newDrillBag)
    }

    func testTennisKeepsItsNetRowsAndCourt() {
        for i in -70...70 {
            let x = Float(i) / 10
            XCTAssertEqual(ShotGeometry.netHeight(x), ShotGeometry.netHeight(x, .Tennis))
        }
        XCTAssertEqual(0.914, ShotGeometry.netHeight(0), accuracy: 0.0001)
        XCTAssertEqual(1.07, ShotGeometry.netHeight(6.4), accuracy: 0.0001)
        XCTAssertEqual(6.4, ShotGeometry.netReach(.Tennis))
        XCTAssertEqual((0..<4).map { Float($0) * CourtPosition.depth }, CourtPosition.bounds(.Tennis))
        for z: Float in [0, 3.9, 4, 7.9, 8, 11.8] { XCTAssertEqual(CourtPosition.row(z), CourtPosition.row(z, .Tennis)) }
        for p in CourtPosition.all { XCTAssertEqual(p.depthCentre, p.depthCentre(.Tennis)) }
    }

    func testPadelRowsEndAtThreeAndAHalfMetresAndTheServiceLine() {
        XCTAssertEqual([0, 3.5, PadelCourt.service, PadelCourt.half], CourtPosition.bounds(.Padel))
        XCTAssertEqual([0, 1, 1, 2, 2], [Float(3.4), 3.5, 6.9, 6.95, 9.9].map { CourtPosition.row($0, .Padel) })
        XCTAssertEqual(1.75, CourtPosition.all[0].depthCentre(.Padel), accuracy: 0.0001)
    }

    func testPadelNetRunsWallToWall() {
        XCTAssertEqual(PadelCourt.netCentre, ShotGeometry.netHeight(0, .Padel), accuracy: 0.0001)
        XCTAssertEqual(PadelCourt.netPost, ShotGeometry.netHeight(PadelCourt.halfWidth, .Padel), accuracy: 0.0001)
        XCTAssertEqual(PadelCourt.halfWidth, ShotGeometry.netReach(.Padel))
    }

    func testPadelTargetsFollowThirdsOfTheTenMetreHalf() {
        let test = ShotGeometry.flight(11, 25, 0, 0, .GLASS, profile: nil).points.last!
        XCTAssertEqual(2, CourtPosition.row(test.z, .Padel))
        for bag in Sport.Padel.bagPositions {
            for position in CourtPosition.all {
                let shot = ShotGeometry.newShot(position, bag)
                let flight = ShotGeometry.flight(shot.speed, shot.angle, shot.heading, shot.spin, bag, profile: nil)
                let bounce = flight.points.last!
                XCTAssertFalse(flight.stopped || flight.landsShortOfNet, "\(bag.description) target \(position.target)")
                XCTAssertTrue(bounce.z <= PadelCourt.half && abs(bounce.x) <= PadelCourt.halfWidth,
                              "\(bag.description) target \(position.target) at \(bounce.z)")
                XCTAssertEqual(position.target, shot.target, "\(bag.description) target \(position.target)")
            }
        }
    }

    func testCustomBagPositionControlsPoseAndRoundTripsThroughJson() throws {
        let custom = CustomBagPosition(name: "Deuce corner", x: -2.4, fromBack: 1.5, angleDeg: 25, sport: .Padel)
        let pose = ShotGeometry.bagPose(.GLASS, custom)
        XCTAssertEqual(-2.4, pose.x, accuracy: 0.001)
        XCTAssertEqual(-PadelCourt.half + 1.5 + ShotGeometry.bagBack, pose.z, accuracy: 0.001)
        XCTAssertEqual(25 * .pi / 180, pose.yaw, accuracy: 1e-6)

        let drill = Drill("Corner volley", steps: [ShotGeometry.newShot(CourtPosition.all[7], .GLASS)], bagPosition: .GLASS)
        let moved = drill.withBag(.GLASS, custom)
        XCTAssertEqual(custom, moved.customBag)
        XCTAssertEqual("Deuce corner", moved.placementLabel)
        let decoded = try JSONDecoder().decode(Drill.self, from: JSONEncoder().encode(moved))
        XCTAssertEqual(custom, decoded.customBag)
        XCTAssertEqual("Deuce corner", decoded.placementLabel)

        let restored = moved.withBag(.PADEL_T)
        XCTAssertNil(restored.customBag)
        XCTAssertEqual(.PADEL_T, restored.bagPosition)
        XCTAssertEqual("On the T", restored.placementLabel)
    }

    func testCustomBagRotatedTowardWallOrBackHandlesFlightAndNewShotSafely() {
        let facingSideWall = CustomBagPosition(name: "Side wall", x: 3.5, fromBack: 1.0, angleDeg: 70, sport: .Padel)
        let wallFlight = ShotGeometry.flight(8, 25, 0, 0, .GLASS, profile: nil, customBag: facingSideWall)
        XCTAssertTrue(wallFlight.wallHit)
        XCTAssertEqual(PadelCourt.halfWidth, wallFlight.points.last!.x, accuracy: 0.05)

        let facingBack = CustomBagPosition(name: "Facing back", x: 0, fromBack: 3.0, angleDeg: 180, sport: .Padel)
        XCTAssertEqual(8, ShotGeometry.newShot(CourtPosition.all[7], .GLASS, customBag: facingBack).target)
    }

    func testCustomBagRangesAndSyncPropagation() {
        XCTAssertEqual(5, customBagMaxX(.Tennis), accuracy: 0.001)
        XCTAssertEqual(11, customBagMaxDepth(.Tennis), accuracy: 0.001)
        XCTAssertEqual(5, customBagMaxX(.Padel), accuracy: 0.001)
        XCTAssertEqual(10, customBagMaxDepth(.Padel), accuracy: 0.001)

        let pos = CustomBagPosition(id: "c1", name: "Ad wide", x: -2.5, fromBack: 4, angleDeg: 15, sport: .Tennis)
        let step = ShotGeometry.newShot(CourtPosition.all[7], .BASELINE, customBag: pos)
        let using = Drill("Uses custom", steps: [step], bagPosition: .BASELINE, customBag: pos)
        let other = Drill("Uses baseline", steps: [Step(8)], bagPosition: .BASELINE)
        let edited = pos.with { $0.name = "Ad deeper"; $0.x = -3; $0.fromBack = 6; $0.angleDeg = 25 }

        let synced = using.syncCustomBag(edited)
        XCTAssertEqual(edited, synced.customBag)
        XCTAssertEqual("Ad deeper", synced.placementLabel)
        XCTAssertEqual(other, other.syncCustomBag(edited))
    }
}
