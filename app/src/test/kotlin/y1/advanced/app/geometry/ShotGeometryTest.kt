package y1.advanced.app.geometry

import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Drill
import y1.advanced.app.data.DrillState
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.RunMode
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.machine.machineProgram
import y1.advanced.app.machine.testShotProgram
import y1.advanced.app.ui.calibration.TrajectoryCalibration
import y1.advanced.app.ui.drill.CourtCamera
import androidx.compose.ui.geometry.Size
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ShotGeometryTest {
    @Test fun wholeAimLevelsSendAdvancedPositionsAndHalfStepsLieHalfwayOnBothUploadPaths() {
        assertEquals(listOf(-10f, -7.5f, -5f, -2.5f, 0f, 2.5f, 5f, 7.5f, 10f), ProgramLevels.aim)
        assertEquals(listOf(2700, 2550, 2400, 2250, 2100, 1975, 1850, 1625, 1400), ProgramLevels.aim.map { ShotGeometry.pan(it) })
        // Neo's pans, used when comparing packets with Neo's.
        assertEquals(listOf(2700, 2550, 2400, 2250, 2100, 1975, 1850, 1675, 1500), ProgramLevels.aim.map { ShotGeometry.pan(it, neo = true) })
        val narrow = Drill("Narrow", shot = BasicShot(runMode = RunMode.TWO_LINE, spread = 5f))
        assertEquals(listOf(2400, 1850), machineProgram(narrow, null, 0).getOrThrow().entries.map { it.pan })
        for (aim in ProgramLevels.aim) {
            val shot = Step(3, aim = aim)
            val drill = Drill("Check", steps = listOf(shot), bagPosition = BagPosition.M3)
            assertEquals(drill, Json.decodeFromString<Drill>(Json.encodeToString(drill)))
            val pan = ShotGeometry.pan(aim)
            assertEquals(aim, ShotGeometry.approximateHeading(pan))
            val custom = BasicShot(aim = aim)
            assertEquals(pan, testShotProgram(custom).getOrThrow().entries.single().pan)
            assertEquals(pan, machineProgram(Drill("Custom", shot = custom), null, 0).getOrThrow().entries.single().pan)
            assertEquals(pan, testShotProgram(shot).getOrThrow().entries.single().pan)
            assertEquals(pan, machineProgram(drill, null, 0).getOrThrow().entries.single().pan)
        }
    }

    @Test fun atTheBaselineTheBagStandsInsideTheCourt() {
        assertEquals(-TennisCourt.half, ShotGeometry.bagZ(BagPosition.BASELINE) - ShotGeometry.bagBack, .0001f)
        assertEquals(listOf(BagPosition.BASELINE, BagPosition.M1, BagPosition.M2, BagPosition.M3, BagPosition.M4, BagPosition.T),
            Sport.Tennis.bagPositions)
    }

    @Test fun aLowShotStopsAtTheNetAndAClearShotBounces() {
        // Wheel 240 at 10° went into the net on court.
        val low = ShotGeometry.flight(11, 10, 0f, 0, BagPosition.BASELINE)
        assertTrue(low.netHit)
        assertFalse(low.landsShortOfNet)
        assertEquals(0f, low.points.last().z, .0001f)
        assertTrue(low.points.last().y in 0f..ShotGeometry.netHeight(0f))
        val clear = ShotGeometry.flight(12, 25, 0f, 0, BagPosition.M2)
        assertFalse(clear.netHit)
        assertFalse(clear.landsShortOfNet)
        assertEquals(ShotGeometry.bagZ(BagPosition.M2), clear.points.first().z, .0001f)
        assertEquals(0f, clear.points.last().y, .0001f)
    }

    @Test fun everyReachableGridPositionCanBePlayedFromEachBagPositionWithEachSpin() {
        assertEquals((1..15).toList(), CourtPosition.all.map { it.target })
        for (bag in Sport.Tennis.bagPositions) {
            val reachable = ShotGeometry.reachableTargets(bag)
            assertTrue(bag.label, reachable.isNotEmpty())
            for (position in CourtPosition.all) for (spin in ProgramLevels.spin) {
                val shot = ShotGeometry.newShot(position, bag, Step(3, spin = spin))
                val flight = ShotGeometry.flight(shot.speed, shot.angle, shot.heading, shot.spin, bag)
                val bounce = flight.points.last()
                assertEquals(position.target, shot.target)
                assertFalse(flight.netHit || flight.landsShortOfNet)
                assertTrue(kotlin.math.abs(bounce.x) <= TennisCourt.halfWidth && bounce.z <= TennisCourt.half)
                assertEquals("${position.description}, ${bag.label}, spin $spin", position.row, CourtPosition.row(bounce.z, Sport.Tennis))
                if (position.target in reachable) {
                    assertEquals("${position.description}, ${bag.label}, spin $spin",
                        position, CourtPosition.of(bounce.x, bounce.z, Sport.Tennis))
                    assertEquals(position.target, ShotGeometry.follow(shot, bag).target)
                }
            }
        }
    }

    @Test fun aTargetIsAColumnBandAndADepthRow() {
        assertEquals(listOf(-10f, -5f, 0f, 5f, 10f), CourtPosition.all.take(5).map { it.aim })
        // Middle columns widen from the net to the back; at the back, tennis's outer bands are wider and padel's narrower.
        for (sport in Sport.entries) {
            val atNet = CourtPosition.columnBounds(sport, 0f).zipWithNext { a, b -> b - a }
            val atBack = CourtPosition.columnBounds(sport, ShotGeometry.courtHalf(sport)).zipWithNext { a, b -> b - a }
            assertTrue(sport.label, atBack[2] > atNet[2] && atBack[1] > atNet[1])
        }
        val tennisWidths = CourtPosition.columnBounds(Sport.Tennis).zipWithNext { a, b -> b - a }
        assertTrue(tennisWidths.first() > tennisWidths[2] && tennisWidths.last() > tennisWidths[2])
        val padelWidths = CourtPosition.columnBounds(Sport.Padel).zipWithNext { a, b -> b - a }
        assertTrue(padelWidths.first() < padelWidths[2] && padelWidths.last() < padelWidths[2])
        // A half step takes the column nearer the centre.
        assertEquals(listOf(0, 1, 1, 2, 2, 2, 3, 3, 4), ProgramLevels.aim.map(CourtPosition::column))
        for (sport in Sport.entries) {
            val rowBounds = CourtPosition.bounds(sport)
            for (position in CourtPosition.all) {
                val z0 = rowBounds[position.row]; val z1 = rowBounds[position.row + 1]
                for (fz in listOf(.05f, .95f)) {
                    val z = z0 + (z1 - z0) * fz
                    val colBounds = CourtPosition.columnBounds(sport, z)
                    val x0 = colBounds[position.column]; val x1 = colBounds[position.column + 1]
                    for (fx in listOf(.05f, .95f)) {
                        assertEquals(position, CourtPosition.of(x0 + (x1 - x0) * fx, z, sport))
                    }
                }
            }
        }
        assertEquals(1, CourtPosition.of(-TennisCourt.halfWidth, 0f).target)
        assertEquals(15, CourtPosition.of(TennisCourt.halfWidth, TennisCourt.half).target)
        assertEquals(11, CourtPosition.of(-10f, 20f).target)
    }

    @Test fun aTapKeepsThePreviousSpeedAndElevationWhenTheyReachTheTarget() {
        val previous = Step(13, count = 4, speed = 12, angle = 35, feed = 2, interval = 6, aim = 0f)
        for ((target, aim) in listOf(11 to -10f, 12 to -5f, 14 to 5f, 15 to 10f)) {
            val shot = ShotGeometry.newShot(CourtPosition.all[target - 1], BagPosition.BASELINE, previous)
            assertEquals(listOf(target, 12, 35, aim), listOf(shot.target, shot.speed, shot.angle, shot.aim))
            assertEquals(listOf(4, 0, 2, 6), listOf(shot.count, shot.spin, shot.feed, shot.interval))
            assertNotEquals(previous.id, shot.id)
        }
    }

    @Test fun tapsFromTheBaselineStayAtRallyHeightNearTheTargetCentre() {
        for (position in CourtPosition.all) {
            val shot = ShotGeometry.newShot(position, BagPosition.BASELINE)
            val bounce = ShotGeometry.flight(shot.speed, shot.angle, shot.heading, shot.spin, BagPosition.BASELINE).points.last()
            // Neo's displayed 45° is about 37° in flight. The short row needs 40° to 45° at speed 6.
            assertTrue("Target ${position.target}: ${shot.angle}°", shot.angle <= 45)
            assertEquals("Target ${position.target}: $bounce", position, CourtPosition.of(bounce.x, bounce.z, Sport.Tennis))
            assertTrue("Target ${position.target}: $bounce", kotlin.math.abs(bounce.z - position.depthCentre) <= ShotGeometry.nearCentre)
        }
    }

    @Test fun theNumberIsTheZoneOfTheBounceWhereverTheStepCameFrom() {
        val bag = BagPosition.BASELINE
        val deep = ShotGeometry.newShot(CourtPosition.all[12], bag)
        assertEquals(listOf(13, 11, 35, 0f), listOf(deep.target, deep.speed, deep.angle, deep.aim))
        // Wheel 250 at 30° lands just past the line into 13, and wheel 240 at 30° just short of it.
        for (from in listOf(3, 8, 13)) {
            assertEquals(13, ShotGeometry.follow(deep.copy(target = from, speed = 12, angle = 30), bag).target)
            assertEquals(8, ShotGeometry.follow(deep.copy(target = from, angle = 30), bag).target)
        }
        assertEquals(8, ShotGeometry.follow(deep.copy(angle = 20), bag).target)
        assertEquals(3, ShotGeometry.follow(deep.copy(speed = 6, angle = 40), bag).target)
        // Column follows where the ball bounces laterally.
        assertEquals(14, ShotGeometry.follow(deep.copy(aim = 5f), bag).target)
        assertEquals(11, ShotGeometry.follow(deep.copy(aim = -10f), bag).target)
        assertEquals(15, ShotGeometry.follow(deep.copy(aim = 7.5f), bag).target)
        // At deep court, -2.5° bounces past -0.95 m into column 2 (target 12).
        assertEquals(12, ShotGeometry.follow(deep.copy(aim = -2.5f), bag).target)
        // Speed 12, angle 25, aim -10° lands in the outer band for every spin.
        for (spin in ProgramLevels.spin) {
            val wide = ShotGeometry.follow(Step(6, speed = 12, angle = 25, spin = spin, aim = -10f), bag)
            assertEquals("spin $spin", 0, (wide.target - 1) % CourtPosition.columns)
        }
        // A net hit or a short ball keeps its target number.
        assertTrue(ShotGeometry.flight(11, 10, 0f, 0, bag).netHit)
        assertEquals(13, ShotGeometry.follow(deep.copy(angle = 10), bag).target)
        assertTrue(ShotGeometry.flight(9, 5, 0f, 0, bag).landsShortOfNet)
        assertEquals(13, ShotGeometry.follow(deep.copy(speed = 9, angle = 5), bag).target)
        assertEquals(13, ShotGeometry.follow(deep.copy(speed = 9, angle = 5, aim = 10f), bag).target)
    }

    @Test fun aStepWithoutAimKeepsItsDirectionOnceItIsEdited() {
        val older = Step(11, speed = 9, angle = 30)
        val edited = ShotGeometry.follow(older, BagPosition.BASELINE)
        assertEquals(-10f, edited.aim)
        assertEquals(older.heading, edited.heading)
        assertEquals(2700, ShotGeometry.pan(older.heading))
    }

    @Test fun movingTheBagRenumbersAimedShotsOnly() {
        val aimed = ShotGeometry.newShot(CourtPosition.all[7], BagPosition.BASELINE)
        val older = Step(3)
        val moved = Drill("Move", steps = listOf(aimed, older)).withBag(BagPosition.T)
        assertEquals(BagPosition.T, moved.bagPosition)
        // From the T the same shot lands in the deep row.
        assertEquals(13, moved.steps[0].target)
        assertEquals(aimed.copy(target = 13), moved.steps[0])
        assertEquals(older, moved.steps[1])
        val pattern = Drill("Pattern", graph = RandomGraph(listOf(DrillState(listOf(aimed), 0f, 0f))))
        assertEquals(moved.steps[0], pattern.withBag(BagPosition.T).graph!!.targets.single())
    }

    @Test fun aShotBouncingBeforeTheNetIsShortEvenWithoutNetContact() {
        val short = ShotGeometry.flight(1, 5, 0f, 0, BagPosition.BASELINE)
        assertFalse(short.netHit)
        assertTrue(short.landsShortOfNet)
        assertEquals(0f, short.points.last().y, .0001f)
    }

    @Test fun theReceivingEndOfThe3DViewShowsTheTargetColumnsInTheCourtOrder() {
        val flight = ShotGeometry.flight(9, 25, CourtPosition.all[10].aim, 0, BagPosition.BASELINE)
        val bounce = flight.points.last()
        assertTrue(bounce.x < 0f)
        val receivingEnd = CourtCamera(Size(400f, 240f), Math.PI.toFloat(), .4f, flight)
        assertTrue(receivingEnd.screen(bounce).x < receivingEnd.screen(bounce.copy(x = -bounce.x)).x)
    }

    @Test fun theNearBaselineAppearsWiderFromEitherEnd() {
        val flight = ShotGeometry.flight(9, 25, 0f, 0, BagPosition.BASELINE)
        for (yaw in listOf(0f, Math.PI.toFloat())) {
            val view = CourtCamera(Size(400f, 240f), yaw, .71f, flight)
            fun width(z: Float) = (view.screen(CourtPoint(TennisCourt.halfWidth, 0f, z)) -
                view.screen(CourtPoint(-TennisCourt.halfWidth, 0f, z))).getDistance()
            val near = if (yaw == 0f) -TennisCourt.half else TennisCourt.half
            assertTrue(width(near) > width(-near))
        }
    }

    private fun calibrationTaps(profile: CalibrationProfile?) = TrajectoryCalibration.steps.mapIndexed { i, step ->
        val end = ShotGeometry.flight(step.visit, BagPosition.BASELINE, profile = profile).points.last()
        CalibrationSample(i, end.x, end.z, step.visit.wheelA, step.visit.wheelB, step.visit.pan, step.visit.elevation)
    }

    @Test fun calibrationShotsLandWellInsideTheReceivingHalf() {
        for (step in TrajectoryCalibration.steps) {
            val flight = ShotGeometry.flight(step.visit, BagPosition.BASELINE)
            val end = flight.points.last()
            assertFalse(step.label, flight.stopped)
            assertTrue("${step.label}: $end", end.z in 4f..11f && kotlin.math.abs(end.x) < TennisCourt.singlesHalfWidth)
        }
    }

    @Test fun calibrationKeepsTheModelForMarksOnItsBouncesAndRecoversAMachinesCorrections() {
        val plain = ShotGeometry.fitCalibration("NESP-TEST", calibrationTaps(null))
        assertEquals(1.0, plain.speedScale, .002)
        assertEquals(0.0, plain.angleOffsetDeg, .05)
        assertEquals(1.0, plain.aimScale, .005)
        assertEquals(0.0, plain.aimOffsetDeg, .05)
        assertEquals(1.0, plain.spinScale, .02)
        assertEquals(ShotGeometry.modelVersion, plain.model)

        val machine = CalibrationProfile("x", speedScale = 1.03, angleOffsetDeg = 1.0, aimScale = 1.08, aimOffsetDeg = .6,
            spinScale = 1.4)
        val taps = calibrationTaps(machine)
        val fitted = ShotGeometry.fitCalibration("NESP-TEST", taps)
        // The priors hold each correction back a little.
        assertEquals(1.03, fitted.speedScale, .01)
        assertEquals(1.0, fitted.angleOffsetDeg, .5)
        assertEquals(1.08, fitted.aimScale, .03)
        assertEquals(.6, fitted.aimOffsetDeg, .25)
        assertEquals(1.4, fitted.spinScale, .25)
        assertTrue(ShotGeometry.calibrationMiss(fitted, taps) < .15)
        assertTrue(ShotGeometry.calibrationMiss(null, taps) > .5)
    }

    @Test fun calibrationIgnoresAMistapAndAppliesToEveryShot() {
        val taps = calibrationTaps(null).toMutableList()
        taps[1] = taps[1].copy(actualZ = taps[1].actualZ + 4f)
        val fitted = ShotGeometry.fitCalibration("NESP-TEST", taps)
        assertEquals(1.0, fitted.speedScale, .015)
        // Aim offset moves straight shots too, and the corrections reach the editor's flights.
        val off = CalibrationProfile("x", aimOffsetDeg = 2.0, speedScale = 1.05)
        val straight = ShotGeometry.flight(9, 45, 0f, 0, BagPosition.BASELINE, profile = off).points.last()
        val plain = ShotGeometry.flight(9, 45, 0f, 0, BagPosition.BASELINE).points.last()
        assertTrue(straight.x > .5f && straight.z > plain.z)
    }

    @Test fun aCalibrationFittedToAnotherModelIsFittedAgain() {
        val fitted = ShotGeometry.fitCalibration("NESP-NEW", calibrationTaps(CalibrationProfile("x", speedScale = 1.03)))
        assertSame(fitted, ShotGeometry.current(fitted))
        val refitted = ShotGeometry.current(fitted.copy(model = "2026-11-23", speedScale = 1.0))
        assertEquals(ShotGeometry.modelVersion, refitted.model)
        assertEquals(fitted.speedScale, refitted.speedScale, 1e-6)
    }
}
