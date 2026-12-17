package y1.advanced.app.machine

import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.BuiltInTrainings
import y1.advanced.app.data.CustomBagPosition
import y1.advanced.app.data.Drill
import y1.advanced.app.data.RunMode
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.data.pickleballPresets
import y1.advanced.app.geometry.CourtPosition
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.heading
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class PickleballMachineTest {
    private val y1pb = MachineModel.Y1PB.tables
    private val bag = BagPosition.PICKLEBALL_BASELINE

    @Test fun modelNumbersChooseTheMachineAndEachSportItsOwn() {
        assertEquals(MachineModel.Y1, MachineModel.of("Y1"))
        assertEquals(MachineModel.Y1PB, MachineModel.of("Y1PB"))
        assertNull(MachineModel.of("N4"))
        assertNull(MachineModel.of(""))
        assertEquals(listOf(Sport.Tennis, Sport.Padel), MachineModel.Y1.sports)
        assertEquals(listOf(Sport.Pickleball), MachineModel.Y1PB.sports)
        for (sport in Sport.entries) for (position in sport.bagPositions) assertEquals(sport, position.sport)
        assertEquals(BagPosition.PICKLEBALL_BASELINE, Sport.Pickleball.newDrillBag)
    }

    @Test fun neoSpeedsAndAnglesSendTheY1pbTable() {
        assertEquals(listOf(158, 162, 168, 175, 186, 196, 210, 224, 238),
            ProgramLevels.neoSpeed.map { y1pb.wheelPair(it, 0, neo = true).first })
        for (level in ProgramLevels.neoSpeed) {
            assertEquals(y1pb.neoWheels[level - 1], y1pb.wheels[y1pb.levelForNeo(level) - 1])
        }
        assertEquals(listOf(1305, 1450, 1595, 1740, 1885, 2030, 2175, 2320, 2465, 2610, 2755, 2900),
            ProgramLevels.angle.map(y1pb::elevation))
        assertEquals(listOf(3000, 2600, 2100, 1850, 1300), ProgramLevels.neoAim.map { y1pb.pan(it.toFloat()) })
        assertEquals(listOf(3000, 2800, 2600, 2350, 2100, 1975, 1850, 1575, 1300),
            ProgramLevels.aim.map { y1pb.pan(it) })
    }

    @Test fun noPickleballLevelLeavesNeosRange() {
        for (speed in ProgramLevels.speed) for (spin in ProgramLevels.spin) {
            val (a, b) = y1pb.wheelPair(speed, spin)
            assertTrue("speed $speed spin $spin", maxOf(a, b) <= 238 && minOf(a, b) >= 140)
        }
        for (aim in ProgramLevels.aim) assertTrue(y1pb.pan(aim) in 1300..3000)
    }

    @Test fun pickleballDrillsBuildForTheY1pbAndTennisDrillsForTheY1() {
        val steps = CourtPosition.all.map { Step(it.target, speed = 12, angle = 60, spin = 2, aim = it.aim) }
        val pickleball = machineProgram(Drill("Pickleball", steps = steps, bagPosition = bag), null, 0).getOrThrow()
        assertEquals(MachineModel.Y1PB, pickleball.model)
        assertTrue(pickleball.entries.all { maxOf(it.wheelA, it.wheelB) <= 238 })
        val tennis = machineProgram(Drill("Tennis", steps = steps), null, 0).getOrThrow()
        assertEquals(MachineModel.Y1, tennis.model)
        assertNotEquals(tennis.entries.map { it.wheelA to it.pan }, pickleball.entries.map { it.wheelA to it.pan })
        val padel = machineProgram(Drill("Padel", steps = steps, bagPosition = BagPosition.GLASS), null, 0).getOrThrow()
        assertEquals(MachineModel.Y1, padel.model)
        val custom = CustomBagPosition(name = "Corner", sport = Sport.Pickleball)
        assertEquals(MachineModel.Y1PB,
            machineProgram(Drill("Custom", steps = steps, bagPosition = bag, customBag = custom), null, 0).getOrThrow().model)
        for (mode in RunMode.selectable) {
            val shot = BasicShot(speed = 12, angle = 60, runMode = mode)
            val program = machineProgram(Drill("Quick", shot = shot, bagPosition = bag), null, 3).getOrThrow()
            assertEquals(MachineModel.Y1PB, program.model)
            assertTrue(program.entries.all { it.pan in 1300..3000 && it.wheelA <= 238 })
        }
        val test = testShotProgram(Step(13, speed = 6, angle = 30, aim = 10f), Sport.Pickleball).getOrThrow()
        assertEquals(MachineModel.Y1PB, test.model)
        assertEquals(1300, test.entries.single().pan)
        val sweep = machineProgram(
            Drill("Sweep", shot = BasicShot(speed = 8, angle = 30, runMode = RunMode.SWEEP), bagPosition = bag),
            null, 0).getOrThrow()
        assertEquals(listOf(3000, 2600, 2100, 1850, 1300, 1850, 2100, 2600), sweep.entries.map { it.pan })
    }

    @Test fun aProgramRefusesValuesItsMachineCantTake() {
        val tennisFast = MachineVisit(250, 250, 2100, 2465, 1, 6, false, 0)
        assertThrows(IllegalArgumentException::class.java) { Y1Program(listOf(tennisFast), MachineModel.Y1PB) }
        val pickleballWide = MachineVisit(186, 186, 3000, 2030, 1, 6, false, 0)
        assertThrows(IllegalArgumentException::class.java) { Y1Program(listOf(pickleballWide), MachineModel.Y1) }
        Y1Program(listOf(pickleballWide), MachineModel.Y1PB)
        Y1Program(listOf(tennisFast), MachineModel.Y1)
    }

    @Test fun basicsAreNeosY1pbDrills() {
        val presets = pickleballPresets().associateBy { it.name }
        fun visit(name: String) = machineProgram(null, presets.getValue(name), 0).getOrThrow().also {
            assertEquals(MachineModel.Y1PB, it.model)
        }.entries.single()
        assertEquals(MachineVisit(186, 172, 2100, 2175, 1, 4, false, 0), visit("Baseline Drive"))
        assertEquals(BagPosition.PICKLEBALL_KITCHEN, presets.getValue("Baseline Drive").placement)
        assertEquals(MachineVisit(210, 210, 2100, 1305, 1, 4, false, 0), visit("Serve Return"))
        assertEquals(MachineVisit(158, 158, 2100, 2610, 1, 5, false, 0), visit("Cross Dink"))
        val basics = BuiltInTrainings.forSport(Sport.Pickleball).first { it.name == "Basics" }
        assertEquals(listOf("PB1", "PB2", "PB3", "PB4", "PB5", "PB6"), basics.entries.map { it.drillId })
        assertEquals(Sport.Pickleball.firstPreset, basics.entries.first().drillId)
        assertTrue(presets.values.all { it.placement.sport == Sport.Pickleball })
    }

    @Test fun everyReachablePickleballTargetCanBeTappedAndFollowedAcrossSpins() {
        assertTrue(ShotGeometry.modelled(Sport.Pickleball))
        assertFalse(ShotGeometry.measured(Sport.Pickleball))
        assertTrue(ShotGeometry.measured(Sport.Tennis))
        assertTrue(ShotGeometry.measured(Sport.Padel))
        assertEquals((1..15).toSet(), ShotGeometry.reachableTargets(bag))
        for (position in Sport.Pickleball.bagPositions) {
            val reachable = ShotGeometry.reachableTargets(position)
            assertTrue(position.label, reachable.isNotEmpty())
            for (target in CourtPosition.all) for (spin in ProgramLevels.spin) {
                val shot = ShotGeometry.newShot(target, position, Step(3, spin = spin))
                val flight = ShotGeometry.flight(shot.speed, shot.angle, shot.heading, shot.spin, position)
                val bounce = flight.points.last()
                assertEquals(target.target, shot.target)
                assertFalse("${target.description} from ${position.label}", flight.netHit || flight.landsShortOfNet)
                assertTrue("${target.description} from ${position.label}: $bounce",
                    kotlin.math.abs(bounce.x) <= y1.advanced.app.geometry.PickleballCourt.halfWidth &&
                        bounce.z <= y1.advanced.app.geometry.PickleballCourt.half)
                if (target.target in reachable) {
                    assertEquals("${target.description}, ${position.label}, spin $spin",
                        target, CourtPosition.of(bounce.x, bounce.z, Sport.Pickleball))
                    assertEquals(target.target, ShotGeometry.follow(shot, position).target)
                }
            }
        }
    }

    @Test fun pickleballFlightsModelArcsAndIgnoreTennisCalibrations() {
        val step = ShotGeometry.newShot(CourtPosition.all[7], bag)
        val flight = ShotGeometry.flight(step, bag)
        assertTrue(flight.modelled)
        assertFalse(flight.stopped)
        assertTrue(flight.points.maxOf { it.y } > 1f)
        assertEquals(0f, flight.points.last().y, 1e-4f)
        val tennisCal = y1.advanced.app.geometry.CalibrationProfile("NESP-5101", speedScale = 1.15, angleOffsetDeg = 4.0,
            sport = Sport.Tennis)
        val plain = ShotGeometry.flight(5, 30, 0f, 0, bag, profile = null).points.last()
        val withTennis = ShotGeometry.flight(5, 30, 0f, 0, bag, profile = tennisCal).points.last()
        assertEquals(plain.z, withTennis.z, 1e-4f)
        val neoRows = listOf(4 to 40, 5 to 30, 6 to 25)
        neoRows.forEachIndexed { row, (speed, angle) ->
            val arc = ShotGeometry.flight(speed, angle, 0f, 0, bag, profile = null, neo = true)
            val end = arc.points.last()
            assertFalse("Neo row $row hit net", arc.stopped || arc.landsShortOfNet)
            assertEquals("Neo row $row bounce $end", row, CourtPosition.row(end.z, Sport.Pickleball))
        }
        val presets = pickleballPresets().associateBy { it.name }
        for ((name, preset) in presets) {
            val shot = preset.shots.single()
            val arc = ShotGeometry.flight(shot.speed, shot.angle, shot.aim, shot.spin, preset.placement, profile = null)
            val end = arc.points.last()
            assertFalse("$name hit net", arc.stopped || arc.landsShortOfNet)
            assertTrue("$name bounce $end", end.z in 0f..y1.advanced.app.geometry.PickleballCourt.half)
        }
    }
}
