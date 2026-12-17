package y1.advanced.app.devtools

import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.Sport
import y1.advanced.app.machine.MachineModel
import y1.advanced.app.machine.ProgramLevels
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class RecorderPlanTest {
    @Test fun baselineAndTTogetherCoverEverySpeedAndSpinIsSeparate() {
        assertEquals(listOf(BagPosition.BASELINE, BagPosition.T, BagPosition.BASELINE, BagPosition.BASELINE),
            RecorderPlan.forSport(Sport.Tennis).map { it.bag })
        assertEquals((5..12).toList(), RecorderPlan.Baseline.speeds)
        assertEquals((1..7).toList(), RecorderPlan.T.speeds)
        assertEquals(ProgramLevels.speed.toList(), (RecorderPlan.Baseline.speeds + RecorderPlan.T.speeds).distinct().sorted())
        assertTrue(RecorderPlan.Baseline.shots.none { it.spin != 0 } && RecorderPlan.T.shots.none { it.spin != 0 })
        assertTrue(RecorderPlan.Spin.shots.all { it.block == "Spin" && it.spin != 0 && it.aim == 0 })
    }

    @Test fun pickleballPlansCoverEverySpeedAndSendY1pbPrograms() {
        val plans = RecorderPlan.forSport(Sport.Pickleball)
        assertEquals(listOf(BagPosition.PICKLEBALL_BASELINE, BagPosition.PICKLEBALL_KITCHEN,
            BagPosition.PICKLEBALL_BASELINE, BagPosition.PICKLEBALL_BASELINE), plans.map { it.bag })
        assertEquals(ProgramLevels.speed.toList(),
            (RecorderPlan.PickleballBaseline.speeds + RecorderPlan.PickleballKitchen.speeds).distinct().sorted())
        assertTrue(RecorderPlan.PickleballSpin.shots.all { it.block == "Spin" && it.spin != 0 && it.aim == 0 })
        for (plan in plans) for (shot in plan.shots) {
            val program = shot.program(1, 1).getOrThrow()
            assertEquals(MachineModel.Y1PB, program.model)
        }
        val rightPans = RecorderPlan.PickleballRightAim.shots.associate {
            it.aim to it.program(1, 1).getOrThrow().entries.single().pan
        }
        assertEquals(mapOf(5 to 1850, 10 to 1300), rightPans)
    }

    @Test fun eachTestSweepsFirstThenAims() {
        for (plan in listOf(RecorderPlan.Baseline, RecorderPlan.T)) {
            val shots = plan.shots
            assertEquals(listOf("Sweep", "Aim"), shots.map { it.block }.distinct())
            val sweep = shots.filter { it.block == "Sweep" }
            assertTrue(sweep.all { it.spin == 0 && it.aim == 0 })
            // Speeds 10 to 12 get every angle. Two neighbouring slower speeds together cover every angle from 10°.
            for (speed in plan.speeds) {
                val angles = sweep.filter { it.speed == speed }.map { it.angle }
                if (speed >= 10) assertEquals(ProgramLevels.angle.toList(), angles)
                else assertTrue("speed $speed", angles.size >= 6 && 60 in angles && angles == angles.sorted())
            }
            // Most shots go to distance straight on.
            assertTrue(sweep.size > shots.size / 2)
            val slower = sweep.filter { it.speed < 10 }.map { it.angle }.toSet()
            assertEquals(ProgramLevels.angle.drop(1).toSet(), slower)
            val aim = shots.filter { it.block == "Aim" }
            // Aim goes left only.
            assertTrue(aim.all { it.aim < 0 && it.speed in plan.speeds })
            // Faster speeds get more aim checks.
            val perSpeed = aim.groupingBy { it.speed }.eachCount().toSortedMap().values.toList()
            assertEquals(perSpeed.sorted(), perSpeed)
        }
        for (plan in RecorderPlan.entries) assertTrue(plan.shots.all { it.program(1, 1).isSuccess })
    }

    @Test fun rightAimSendsEveryAngleAtSpeeds12And10AtTheAppsOwnPans() {
        val plan = RecorderPlan.RightAim
        assertEquals(listOf(10, 12), plan.speeds)
        assertEquals("Right aim · Speed 10 & 12", plan.label)
        for (speed in plan.speeds) for (aim in listOf(5, 10)) assertEquals(ProgramLevels.angle.toList(),
            plan.shots.filter { it.speed == speed && it.aim == aim }.map { it.angle })
        assertTrue(plan.shots.all { it.block == "Aim" && it.spin == 0 && it.aim > 0 })
        val pans = plan.shots.associate { it.aim to it.program(1, 1).getOrThrow().entries.single().pan }
        assertEquals(mapOf(5 to 1850, 10 to 1400), pans)
    }

    @Test fun aSpinShotReadsItsNoSpinLandingsAndSkipPassesNettedOnes() {
        val plan = RecorderPlan.Spin
        val first = plan.shots.first()
        val session = RecorderSession(File("test.jsonl"), plan, 2, 1)
        val netted = mapOf((first.speed to first.angle) to listOf("net", "unseen"))
        assertEquals(1 to 1, session.noSpinNets(0, netted))
        assertNull(session.noSpinNets(0, emptyMap()))
        // The spin levels of that speed and angle are skipped together.
        val group = plan.shots.takeWhile { it.speed == first.speed && it.angle == first.angle }.size
        assertEquals(2, group)
        assertEquals(group, session.nextNotNetted(-1, netted))
        val mixed = mapOf((first.speed to first.angle) to listOf("net", "bounce"))
        assertEquals(1 to 2, session.noSpinNets(0, mixed))
        assertEquals(0, session.nextNotNetted(-1, mixed))
    }
}
