package y1.advanced.app.machine

import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Drill
import y1.advanced.app.data.DrillState
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.RunMode
import y1.advanced.app.data.Step
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.heading
import y1.advanced.app.ui.calibration.TrajectoryCalibration
import y1.advanced.app.ui.session.prepareTraining
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class Y1ControlTest {
    private val capable = ControlState(available = true)
    private fun compile(drill: Drill) = machineProgram(drill, null, 42).getOrThrow()
    // Programs Neo sent on court, rebuilt with Neo's speeds and pans.
    private fun neoStep(target: Int, speed: Int, count: Int = 1) =
        Step(target, speed = speed, count = count, angle = 45, interval = 3, feed = 3, spin = 0)
    private fun compileNeo(steps: List<Step>) = Y1Program(steps.mapIndexed { i, step ->
        BasicShot(step.speed, step.angle, step.spin, step.feed).entry(ShotGeometry.pan(step.heading, neo = true), step.count, i, neo = true)
    })
    private val repeated = compileNeo(listOf(neoStep(3, 1), neoStep(4, 1), neoStep(3, 1, 3)))
    private val ready = capable.copy(program = repeated)

    @Test fun reportedCountAdvancesAtTheSameTargetAndSurvivesPauseAndIdle() {
        var control = ready
        var previous = FeedReport(FeedState.Idle)
        fun sample(value: String): Long? {
            val report = previous.update(value.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), 0)
            control = control.onReport(report, previous)
            previous = report
            return control.y1Count
        }
        assertNull(sample("180128033004")) // Retained counter in a new Play snapshot.
        assertNull(sample("180128033004"))
        assertEquals(1L, sample("1801280330013801"))
        assertEquals(2L, sample("18012001280330023801"))
        assertEquals(3L, sample("18012002280330033801"))
        assertEquals(3L, sample("18022002280330033801"))
        assertEquals(3L, sample("18012002280330033801"))
        assertEquals(4L, sample("18012002280330043802")) // Second ball progress at the same visit.
        assertEquals(4L, sample("18012002280330043802"))
        assertEquals(4L, sample("180228033004"))
        assertEquals(4L, sample("1803"))
    }

    @Test fun configurationMatchesThePhysicalCapture() {
        val captured = "1801221218930120930128b41030a113380140074800" +
            "221218930120930128ba0e30a113380140074800" +
            "221218930120930128b41030a1133803400748002800"
        assertEquals(captured, repeated.payload().joinToString("") { "%02x".format(it) })
    }

    @Test fun twoTargetProgramMatchesTheNeoCapture() {
        val captured = "1801221218930120930128b41030a113380140074800" +
            "2212189a01209a0128ba0e30a1133802400748002800"
        val program = compileNeo(listOf(neoStep(3, 1), neoStep(4, 2, 2)))
        assertEquals(captured, Y1Command.Apply.payload(program).joinToString("") { "%02x".format(it) })
    }

    @Test fun editedAndRepeatedVisitsKeepTheirOrderAndSettings() {
        val steps = listOf(Step(15, speed = 4, spin = 1, count = 4, angle = 15, feed = 4),
            Step(15, speed = 3, spin = -1, count = 2, angle = 60, feed = 3))
        val program = compile(Drill("Backhand", steps = steps))
        // Advanced's speeds 4 and 3 are wheels 184 and 174; spin takes 14 per level off the other wheel.
        assertEquals(MachineVisit(184, 170, 1400, 1630, 4, 6, false, 0), program.entries[0])
        assertEquals(MachineVisit(160, 174, 1400, 2900, 2, 7, false, 1), program.entries[1])
        val renamed = steps.map { it.copy(id = "new") }
        assertEquals(program, compile(Drill("Renamed", steps = renamed)))
        assertNotEquals(program, compile(Drill("Reversed", steps = steps.reversed())))
        assertTrue(machineProgram(Drill("Invalid", steps = listOf(Step(16))), null, 42).isFailure)
    }

    // Neo's speeds and order, to compare packets with Neo's byte for byte.
    private fun compileNeo(shot: BasicShot) =
        Y1Program(shot.positions(Random(42), neo = true).map { (pan, count) -> shot.entry(pan, count, 0, neo = true) })

    @Test fun advancedSpeedsUseTwelveLevelsAndConvertFromNeo() {
        assertEquals(listOf(154, 164, 174, 184, 196, 206, 212, 218, 224, 232, 240, 250),
            ProgramLevels.speed.map { wheelPair(it, 0).first })
        assertEquals(listOf(147, 154, 168, 182, 196, 205, 224, 238, 250),
            ProgramLevels.neoSpeed.map { wheelPair(it, 0, neo = true).first })
        assertEquals(listOf(1, 1, 2, 4, 5, 6, 9, 11, 12), ProgramLevels.neoSpeed.map(::advancedLevelForNeo))
        for (level in ProgramLevels.speed) for (spin in ProgramLevels.spin) {
            val (a, b) = wheelPair(level, spin)
            assertTrue("level $level spin $spin", maxOf(a, b) <= 250 && minOf(a, b) >= 140)
        }
    }

    @Test fun nextBallFollowsTheReportsOfTheThreeFourThreeRun() {
        // Targets 3, 4, 3 with counts 1, 1 and 3, as played on 20 November.
        val program = Y1Program(listOf(1, 1, 3).mapIndexed { i, count -> MachineVisit(154, 154, 2100, 2465, count, 7, false, i) })
        fun next(hex: String) = program.nextBall(FeedReport().update(hex.split(" ").map { it.toInt(16).toByte() }.toByteArray(), 0))
        assertEquals("Visit 0 had its one ball", NextBall(1), next("18 01 28 03 30 01 38 01"))
        assertEquals(NextBall(2), next("18 01 20 01 28 03 30 02 38 01"))
        assertEquals("One of three gone", NextBall(2, 1), next("18 01 20 02 28 03 30 03 38 01"))
        assertEquals(NextBall(2, 2), next("18 01 20 02 28 03 30 04 38 02"))
        assertEquals("The last visit done, the drill loops", NextBall(0), next("18 01 20 02 28 03 30 05 38 03"))
        assertEquals("Paused at the loop, with the zeros left out", NextBall(0), next("18 02 28 03 30 04"))
        assertNull("Another drill's report", next("18 01 20 01 28 02 30 01"))
        assertNull(next("18 03"))
    }

    @Test fun tossMatchesNeoAndATwoLineReportsOneSelectedShot() {
        fun compileShot(shot: BasicShot) = compile(Drill("Shot", shot = shot))
        val toss = compileNeo(BasicShot(speed = 2))
        assertEquals("18012212189a01209a0128b41030d4163801400748002800",
            toss.payload().joinToString("") { "%02x".format(it) })
        // 2-Line starts on the left, as the preview shows it.
        val wide = compileShot(BasicShot(runMode = RunMode.TWO_LINE, spread = 10f, recoveryCheck = true))
        assertEquals(listOf(2700, 1400), wide.entries.map { it.pan })
        assertTrue(wide.entries.all { it.recovery })
        assertEquals(0, wide.selectionVisit(FeedReport(FeedState.Active, visitIndex = 1, visitCount = 2)))
        assertNull(wide.selectionVisit(FeedReport(FeedState.Active, visitIndex = 0, visitCount = 3)))

        val sweep = compileShot(BasicShot(runMode = RunMode.SWEEP))
        assertEquals(listOf(2700, 2400, 2100, 1850, 1400, 1850, 2100, 2400), sweep.entries.map { it.pan })
    }

    @Test fun twoLineSendsBothSidesOfItsWidth() {
        fun pans(shot: BasicShot) = compile(Drill("Shot", shot = shot)).entries.map { it.pan }
        assertEquals(listOf(2400, 1850), pans(BasicShot(runMode = RunMode.TWO_LINE)))
        assertEquals(listOf(2250, 1975), pans(BasicShot(runMode = RunMode.TWO_LINE, spread = 2.5f)))
        assertEquals(listOf(2550, 1625), pans(BasicShot(runMode = RunMode.TWO_LINE, spread = 7.5f)))
        assertEquals(listOf(2700, 1400), pans(BasicShot(runMode = RunMode.TWO_LINE, spread = 10f)))
    }

    @Test fun switchingPatternKeepsTheWidthOnlyBetweenTheTwo2Lines() {
        val narrow = BasicShot(runMode = RunMode.TWO_LINE, spread = 7.5f, aim = -5f)
        assertEquals(7.5f, narrow.withMode(RunMode.TWO_LINE_RANDOM).width)
        assertEquals(10f, narrow.withMode(RunMode.OSCILLATE).width)
        assertEquals(5f, narrow.withMode(RunMode.OSCILLATE).withMode(RunMode.TWO_LINE).width)
        assertEquals(-5f, narrow.withMode(RunMode.NORMAL).aim)
    }

    @Test fun randomTwoLineAlternatesRunsOfAtMostThreeAndLoopsCleanly() {
        val programs = (0L until 40L).map { seed ->
            machineProgram(Drill("Shot", shot = BasicShot(runMode = RunMode.TWO_LINE_RANDOM)), null, seed).getOrThrow()
        }
        programs.forEach { program ->
            val visits = program.entries
            assertTrue(visits.size in 2..RandomGraph.LoopLength)
            assertTrue(visits.all { it.pan in setOf(2400, 1850) && it.count in 1..RandomAims.MaxRun })
            // Merged runs alternate sides, also where the Y1 starts the loop again.
            (visits + visits.first()).zipWithNext().forEach { (a, b) -> assertNotEquals(a.pan, b.pan) }
        }
        assertTrue(programs.map { p -> p.entries.map { it.pan to it.count } }.distinct().size > 30)
        assertTrue(programs.any { p -> p.entries.any { it.count == RandomAims.MaxRun } })
    }

    @Test fun randomDrawsAimLevelsWithinItsWidthAndDiffersEachStart() {
        fun program(seed: Long, spread: Float? = null) =
            machineProgram(Drill("Shot", shot = BasicShot(runMode = RunMode.OSCILLATE, spread = spread)), null, seed).getOrThrow()
        val full = (0L until 20L).map { program(it) }
        full.forEach { p ->
            assertTrue(p.entries.size in 20..RandomGraph.LoopLength)
            assertTrue(p.entries.all { it.pan in ProgramLevels.aim.map(ShotGeometry::pan) && it.count in 1..RandomAims.MaxRun })
            (p.entries + p.entries.first()).zipWithNext().forEach { (a, b) -> assertNotEquals(a.pan, b.pan) }
        }
        assertEquals(ProgramLevels.aim.map(ShotGeometry::pan).toSet(), full.flatMap { p -> p.entries.map { it.pan } }.toSet())
        assertEquals(20, full.map { p -> p.entries.map { it.pan } }.distinct().size)
        val narrow = program(3, spread = 2.5f).entries.map { it.pan }.toSet()
        assertEquals(setOf(2250, 2100, 1975), narrow)
    }

    @Test fun everyWheelAngleAndFeedLevelMatchesNeoOnTheVirtualY1() {
        val rows = requireNotNull(javaClass.getResourceAsStream("/neo-shot-settings.tsv"))
        rows.bufferedReader().useLines { lines ->
            lines.drop(1).forEach { row ->
                val (speed, spin, angle, feed, packet) = row.split('\t')
                val shot = BasicShot(speed.toInt(), angle.toInt(), spin.toInt(), feed.toInt())
                val bytes = compileNeo(shot).payload()
                // Neo's editor Test uses 0 here. Its session upload uses 1.
                assertEquals(1.toByte(), bytes[1])
                bytes[1] = 0
                assertEquals(row, packet, bytes.joinToString("") { "%02x".format(it) })
                // A test shot sends the same visit as the session upload of the same shot.
                val session = compile(Drill("Shot", shot = shot)).payload().also { it[1] = 0 }
                assertArrayEquals(row, session, testShotProgram(shot).getOrThrow().payload())
            }
        }
    }

    @Test fun testShotProgramForcesSingleBallAndControlStatePermitsOnlyWhenIdle() {
        val step = Step(15, count = 5, speed = 3, angle = 15, feed = 4, spin = 1)
        val built = testShotProgram(step).getOrThrow()
        assertTrue(built.testShot)
        assertEquals(1, built.entries.single().count)
        assertEquals(0.toByte(), built.payload()[1])
        assertTrue(testShotProgram(Step(0)).isFailure)

        assertTrue(capable.permits(Y1Command.TestShot, FeedState.Idle, false))
        assertFalse(capable.permits(Y1Command.TestShot, FeedState.Active, false))
        assertFalse(ready.permits(Y1Command.TestShot, FeedState.Idle, false))
        val testing = capable.begin(Y1Command.TestShot, FeedState.Idle, false).copy(program = built, sent = true)
        assertFalse(testing.configured)
        val settled = testing.onWriteResponse()
        assertNull(settled.program)
        assertNull(settled.pending)
    }

    @Test fun randomizedSessionUploadsTheDisplayedRouteAndRestoresFromItsSeed() {
        val group = DrillState(listOf(Step(1, feed = 4), Step(5, feed = 7)), 0f, 0f)
        val drill = Drill("Corners", graph = RandomGraph(listOf(group)))
        val plan = prepareTraining(drill, null, 42L)
        val steps = requireNotNull(plan.drill).steps
        val program = plan.program.getOrThrow()
        assertEquals(RandomGraph.LoopLength, steps.size)
        assertTrue(steps.sumOf { it.count } > RandomGraph.LoopLength)
        assertTrue(program.entries.all { it.count in ProgramLevels.count })
        assertEquals(steps.map { it.count }, program.entries.map { it.count })
        assertEquals(steps.map { if (it.target == 1) 2700 else 1400 }, program.entries.map { it.pan })
        assertEquals(program, prepareTraining(drill, null, 42L).program.getOrThrow())
        assertEquals(listOf("1", "5"), plan.nodes.map { it.label })
        assertEquals(listOf(4, 7), plan.nodes.map { it.feed })
        assertEquals(steps.map { if (it.target == 1) 0 else 1 }, plan.visitNodes)
    }

    @Test fun dynamicPlanListsEachShotOnceAndMapsReplicasToTheirSourceShot() {
        val rally = DrillState(listOf(Step(11, feed = 6), Step(15, feed = 4)), 0f, 0f, "rally",
            mapOf("rally" to 50, "short" to 50))
        val shortBall = DrillState(listOf(Step(2, feed = 5)), 1f, 0f, "short", mapOf("reset" to 100))
        val reset = DrillState(listOf(Step(2, speed = 2, feed = 2)), 2f, 0f, "reset", mapOf("rally" to 100))
        val drill = Drill("Attack", graph = RandomGraph(listOf(rally, shortBall, reset), startId = "rally"))
        val plan = prepareTraining(drill, null, 7L)

        assertEquals(listOf("11", "15", "2A", "2B"), plan.nodes.map { it.label })
        assertEquals(listOf(6, 4, 5, 2), plan.nodes.map { it.feed })
        assertEquals(25, plan.visitNodes.size)
        val steps = requireNotNull(plan.drill).steps
        steps.forEachIndexed { i, step ->
            when (plan.visitNodes[i]) {
                0 -> assertEquals(11 to 6, step.target to step.feed)
                1 -> assertEquals(15 to 4, step.target to step.feed)
                2 -> assertEquals(2 to 5, step.target to step.feed)
                3 -> assertEquals(2 to 2, step.target to step.feed)
                else -> fail("Unexpected shot index ${plan.visitNodes[i]}")
            }
        }
        assertTrue(setOf(0, 1, 2, 3).all { it in plan.visitNodes })
    }

    @Test fun calibrationShotsStayInsideNeoRanges() {
        for (step in TrajectoryCalibration.steps) {
            val entry = step.visit
            assertTrue(entry.wheelA in 140..250)
            assertTrue(entry.wheelB in 140..250)
            assertTrue(entry.pan in 1400..2700)
            assertTrue(entry.elevation in 1305..2900)
            assertTrue(entry.timing in 1..9)
        }
    }

    @Test fun playbackNeedsConfigurationAndBothConfirmationsInEitherOrder() {
        assertFalse(capable.permits(Y1Command.Play, FeedState.Idle, false))
        val applying = capable.begin(Y1Command.Apply, FeedState.Idle, false).copy(program = repeated)
        assertEquals(applying, applying.begin(Y1Command.Apply, FeedState.Idle, false))
        assertFalse(applying.configured)
        assertEquals(ready, applying.copy(sent = true).onWriteResponse())
        val play = ready.begin(Y1Command.Play, FeedState.Idle, false).copy(sent = true)
        assertEquals(Y1Command.Play, play.onWriteResponse().pending)
        assertEquals(Y1Command.Play, play.onReport(FeedState.Active, FeedState.Idle).pending)
        assertEquals(ready, play.onWriteResponse().onReport(FeedState.Active, FeedState.Idle))
        assertEquals(ready, play.onReport(FeedState.Active, FeedState.Idle).onWriteResponse())
        assertFalse(ready.permits(Y1Command.Play, FeedState.Active, false))
        assertFalse(ready.permits(Y1Command.Play, FeedState.Paused, true))
        assertFalse(ready.permits(Y1Command.Play, FeedState.Unknown, false))
    }

    @Test fun idleAfterPlaybackDisarmsButDuplicateIdleBeforePlayDoesNot() {
        assertTrue(ready.onReport(FeedState.Idle, FeedState.Idle).configured)
        val ended = ready.onReport(FeedState.Idle, FeedState.Active)
        assertFalse(ended.configured)
        assertFalse(ended.permits(Y1Command.Play, FeedState.Idle, false))
        assertTrue(ended.permits(Y1Command.Acknowledge, FeedState.Idle, true))
        assertFalse(ended.permits(Y1Command.Apply, FeedState.Idle, true))
    }

    @Test fun activeExitRequiresPauseAndIdleConfirmation() {
        val leaving = ready.copy(leaving = true)
        assertFalse(leaving.permits(Y1Command.Exit, FeedState.Active, false))
        assertFalse(leaving.permits(Y1Command.Play, FeedState.Paused, false))
        val pause = leaving.begin(Y1Command.Pause, FeedState.Active, false).copy(sent = true).onWriteResponse()
        assertEquals(pause, pause.onReport(FeedState.Active, FeedState.Idle))
        assertEquals(leaving, pause.onReport(FeedState.Paused, FeedState.Active))
        val exit = leaving.begin(Y1Command.Exit, FeedState.Paused, false).copy(sent = true)
        assertTrue(exit.onWriteResponse().configured)
        assertFalse(exit.onWriteResponse().onReport(FeedState.Idle, FeedState.Paused).configured)
        val superseded = exit.onReport(FeedState.Idle, FeedState.Paused).onReport(FeedState.Active, FeedState.Idle)
        assertEquals(Y1Command.Exit, superseded.onWriteResponse().pending)
    }
}
