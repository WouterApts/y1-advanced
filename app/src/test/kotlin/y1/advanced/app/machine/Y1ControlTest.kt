package y1.advanced.app.machine

import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Drill
import y1.advanced.app.data.DrillState
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.RunMode
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.heading
import y1.advanced.app.ui.calibration.TrajectoryCalibration
import y1.advanced.app.ui.session.prepareTraining
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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
        BasicShot(step.speed, step.angle, step.spin, step.feed)
            .entry(ShotGeometry.pan(step.heading, neo = true), step.count, i, MachineModel.Y1, neo = true)
    }, MachineModel.Y1)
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

    @Test fun feedTenSendsTimingZeroAndFeedNineStillSendsOne() {
        val fast = compile(Drill("Fast", steps = listOf(Step(3, feed = 10), Step(4, feed = 9))))
        assertEquals(listOf(0, 1), fast.entries.map { it.timing })
        val hex = fast.payload().joinToString(" ") { "%02x".format(it) }
        assertTrue(hex, "38 01 40 00 48 00" in hex)
        assertTrue(hex, "38 01 40 01 48 00" in hex)
        assertEquals(listOf(0, 1), fast.withFeeds(intArrayOf(10, 9)).entries.map { it.timing })
        assertEquals(10, ProgramLevels.supported(Step(3, feed = 10)).feed)
        assertEquals(10, ProgramLevels.supported(Step(3, feed = 11)).feed)
    }

    @Test fun configurationMatchesThePhysicalCapture() {
        val captured = "1801221218930120930128b41030a113380140074800" +
            "221218930120930128ba0e30a113380140074800" +
            "221218930120930128b41030a1133803400748002800"
        assertEquals(captured, repeated.payload(compensateCount = false).joinToString("") { "%02x".format(it) })
        assertEquals(captured.replace("3803", "3804"), repeated.payload().joinToString("") { "%02x".format(it) })
    }

    @Test fun twoTargetProgramMatchesTheNeoCapture() {
        val captured = "1801221218930120930128b41030a113380140074800" +
            "2212189a01209a0128ba0e30a1133802400748002800"
        val program = compileNeo(listOf(neoStep(3, 1), neoStep(4, 2, 2)))
        assertEquals(captured, program.payload(compensateCount = false).joinToString("") { "%02x".format(it) })
        assertEquals(captured.replace("3802", "3803"), Y1Command.Apply.payload(program).joinToString("") { "%02x".format(it) })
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
        Y1Program(shot.positions(Random(42), MachineModel.Y1, neo = true)
            .map { (pan, count) -> shot.entry(pan, count, 0, MachineModel.Y1, neo = true) }, MachineModel.Y1)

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
        val program = Y1Program(listOf(1, 1, 3).mapIndexed { i, count -> MachineVisit(154, 154, 2100, 2465, count, 7, false, i) },
            MachineModel.Y1)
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
        assertEquals(5f, narrow.withMode(RunMode.OSCILLATE).width)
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
        val full = (0L until 20L).map { program(it, spread = 10f) }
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
                assertArrayEquals(row, session, testShotProgram(shot, Sport.Tennis).getOrThrow().payload())
            }
        }
    }

    @Test fun testShotProgramForcesSingleBallAndControlStatePermitsOnlyWhenIdle() {
        val step = Step(15, count = 5, speed = 3, angle = 15, feed = 4, spin = 1)
        val built = testShotProgram(step, Sport.Tennis).getOrThrow()
        assertTrue(built.testShot)
        assertEquals(1, built.entries.single().count)
        assertEquals(0.toByte(), built.payload()[1])
        assertTrue(testShotProgram(Step(0), Sport.Tennis).isFailure)

        assertTrue(capable.permits(Y1Command.TestShot, FeedState.Idle, false))
        assertFalse(capable.permits(Y1Command.TestShot, FeedState.Active, false))
        assertFalse(ready.permits(Y1Command.TestShot, FeedState.Idle, false))
        val queued = capable.begin(Y1Command.TestShot, FeedState.Idle, false).copy(program = built)
        assertTrue(queued.testingShot(FeedState.Idle))
        assertEquals(queued, queued.onReport(FeedState.Idle, FeedState.Unknown))
        assertEquals(capable, queued.beforeWrite())
        assertTrue(queued.beforeWrite().permits(Y1Command.TestShot, FeedState.Idle, false))
        assertFalse(queued.beforeWrite().permits(Y1Command.TestShot, FeedState.Paused, false))
        assertFalse(queued.beforeWrite().permits(Y1Command.TestShot, FeedState.Idle, true))
        assertFalse(queued.permits(Y1Command.TestShot, FeedState.Idle, false))
        assertArrayEquals(built.payload(), Y1Command.TestShot.payload(queued.program))
        val testing = queued.copy(sent = true)
        assertFalse(testing.configured)
        val start = testing.onWriteResponse(1000L)
        assertTrue(start.testingShot(FeedState.Idle))
        assertEquals(Y1Command.TestPlay, start.pending)
        assertFalse(start.configured)
        assertEquals(built, start.program)
        assertFalse(start.sent)
        assertEquals(500L, start.writeDelayMs(1000L))
        assertEquals(0L, start.writeDelayMs(1500L))
        assertEquals(start, start.onWriteResponse(1200L))
        assertEquals("fff1", Y1Command.TestPlay.channel)
        assertArrayEquals(byteArrayOf(0x18, 1), Y1Command.TestPlay.payload(start.program))
        val before = start.beforeWrite()
        assertTrue(before.permits(Y1Command.TestPlay, FeedState.Idle, false))
        assertFalse(before.permits(Y1Command.TestPlay, FeedState.Active, false))
        assertFalse(before.permits(Y1Command.TestPlay, FeedState.Paused, false))
        assertFalse(before.permits(Y1Command.TestPlay, FeedState.Idle, true))
        assertFalse(before.copy(leaving = true).permits(Y1Command.TestPlay, FeedState.Idle, false))
        val playing = start.copy(sent = true)
        val waiting = playing.onWriteResponse()
        assertTrue(waiting.testingShot(FeedState.Idle))
        assertEquals(Y1Command.TestPlay, waiting.pending)
        val settled = waiting.onReport(FeedState.Active, FeedState.Idle)
        assertTrue(settled.testingShot(FeedState.Active))
        assertFalse(settled.testingShot(FeedState.Idle))
        assertFalse(settled.testingShot(FeedState.Unknown))
        assertEquals(settled, playing.onReport(FeedState.Active, FeedState.Idle).onWriteResponse())
        assertNull(settled.program)
        assertNull(settled.pending)
        // The Y1 stops after the ball. Another shot is refused until a second report confirms it, so the button waits too.
        val idle = FeedReport(FeedState.Idle)
        val stopped = settled.onReport(idle, FeedReport(FeedState.Active), 5_000)
        assertFalse(stopped.permits(Y1Command.TestShot, FeedState.Idle, false))
        assertTrue(stopped.testingShot(FeedState.Idle))
        val confirmed = stopped.onReport(idle, idle, 6_000)
        assertTrue(confirmed.permits(Y1Command.TestShot, FeedState.Idle, false))
        assertFalse(confirmed.testingShot(FeedState.Idle))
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
        for (step in TrajectoryCalibration.steps + TrajectoryCalibration.padelSteps) {
            val entry = step.visit
            assertTrue(entry.wheelA in 140..250)
            assertTrue(entry.wheelB in 140..250)
            assertTrue(entry.pan in 1400..2700)
            assertTrue(entry.elevation in 1305..2900)
            assertTrue(entry.timing in 1..9)
            val once = entry.copy(count = 1)
            assertEquals(once, Json.decodeFromString<MachineVisit>(Json.encodeToString(once)))
            val program = Y1Program(listOf(once), MachineModel.Y1, testShot = true)
            assertEquals(0.toByte(), program.payload()[1])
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

    @Test fun untrackedMachineCanStopButCannotStartOrCreditBalls() {
        val eighth = FeedReport(FeedState.Active, programCount = 8, visitCount = 3, visitIndex = 0)
        val idle = eighth.update(FeedState.Idle, 100)
        val ninth = eighth.copy(programCount = 9)
        val lost = ready.copy(y1Count = 8).onReport(idle, eighth, 100).onReport(ninth, idle, 500)
        assertEquals(8L, lost.y1Count)
        assertFalse(lost.configured)
        for (c in listOf(lost, capable.onReport(ninth, FeedReport(), 500))) {
            for (feed in listOf(FeedState.Active, FeedState.Paused)) {
                assertTrue(c.mustStop(feed))
                for (command in Y1Command.entries)
                    assertEquals(command == c.stopCommand(feed), c.permits(command, feed, false))
            }
            val pause = c.begin(Y1Command.Pause, FeedState.Active, true)
            assertEquals(Y1Command.Pause, pause.pending)
            assertEquals(500L, pause.onReport(ninth, ninth, 1000).writeDelayMs(1000))
            assertEquals(0L, pause.onReport(ninth.copy(programCount = 10), ninth, 2450).writeDelayMs(2500, 500))
            val paused = pause.copy(sent = true).onWriteResponse().onReport(FeedState.Paused, FeedState.Active)
            val exit = paused.begin(Y1Command.Exit, FeedState.Paused, false).copy(sent = true)
            assertTrue(exit.onReport(FeedState.Idle, FeedState.Paused).mustStop(FeedState.Idle))
            val ended = exit.onReport(FeedState.Idle, FeedState.Paused).onWriteResponse()
            assertFalse(ended.mustStop(FeedState.Idle))
            assertFalse(ended.permits(Y1Command.Play, FeedState.Idle, false))
            assertTrue(ended.permits(Y1Command.Apply, FeedState.Idle, false))
            assertTrue(ended.permits(Y1Command.TestShot, FeedState.Idle, false))
        }
        assertFalse(ControlState().permits(Y1Command.Pause, FeedState.Active, false))
        assertArrayEquals(byteArrayOf(0x18, 3), Y1Command.Pause.payload(null))
        assertArrayEquals(byteArrayOf(0x18, 2), Y1Command.Exit.payload(null))
    }

    @Test fun unreadableStatusBlocksStartsButNeverStops() {
        val starts = listOf(Y1Command.Apply, Y1Command.TestShot, Y1Command.TestPlay, Y1Command.Play)
        for (known in listOf(capable, ready)) {
            val unclear = known.onUnreadable()
            for (feed in FeedState.entries) for (command in Y1Command.entries) assertEquals("$command while $feed",
                command !in starts && known.permits(command, feed, false), unclear.permits(command, feed, false))
            assertFalse(unclear.statusLost)
            assertTrue(unclear.onUnreadable().statusLost)
        }
        // A start that was still queued does not go out, and a stop does.
        val play = ready.begin(Y1Command.Play, FeedState.Paused, false).onUnreadable()
        assertFalse(play.beforeWrite().permits(Y1Command.Play, FeedState.Paused, false))
        val pause = ready.begin(Y1Command.Pause, FeedState.Active, false).onUnreadable()
        assertTrue(pause.beforeWrite().permits(Y1Command.Pause, FeedState.Active, false))
    }

    @Test fun nextReadableStatusCarriesOnWithTheSameDrillAndCount() {
        val first = FeedReport(FeedState.Active, visitIndex = 0, visitCount = 3, programCount = 1, countAtVisit = 1)
        val third = first.copy(visitIndex = 2, programCount = 3)
        val playing = ready.copy(y1Count = 1, lastBallAt = 100)
        val unclear = playing.onUnreadable().onUnreadable()
        assertEquals(playing.program, unclear.program)
        assertEquals(1L, unclear.y1Count)
        assertEquals(playing.onReport(third, first, 900), unclear.onReport(third, first, 900))
        // A command that was sent keeps waiting for its own answer.
        val sent = ready.begin(Y1Command.Play, FeedState.Idle, false).copy(sent = true).onWriteResponse()
        assertEquals(Y1Command.Play, sent.onUnreadable().pending)
        assertEquals(ready, sent.onUnreadable().onReport(first, FeedReport(FeedState.Idle)))
    }

    @Test fun droppedPauseWithoutProgramRetriesOnceAndIdleCancelsRetry() {
        val active = FeedReport(FeedState.Active, programCount = 9)
        val paused = active.copy(state = FeedState.Paused)
        val stopped = capable.begin(Y1Command.Pause, FeedState.Active, false).copy(sent = true)
            .onReport(paused, active).onWriteResponse()
        val retry = stopped.onReport(active, paused, 2000)
        assertTrue(retry.retryingPause)
        assertEquals(PauseGuardMs, retry.writeDelayMs(2000))
        val repeated = retry.copy(sent = true).onWriteResponse().onReport(paused, active).onReport(active, paused)
        assertNull(repeated.pending)
        assertTrue(repeated.permits(Y1Command.Pause, FeedState.Active, false))
        val ended = stopped.onReport(FeedState.Idle, FeedState.Paused)
        assertFalse(ended.canRetryPause)
        assertNull(ended.onReport(FeedState.Active, FeedState.Idle).pending)
    }

    @Test fun falsePausedBeforeWriteResponseWaitsThenRetriesOnlyOnce() {
        fun dropped(state: ControlState) = state.copy(sent = true)
            .onReport(FeedState.Paused, FeedState.Active)
            .onReport(FeedState.Active, FeedState.Paused)
        val waiting = dropped(capable.begin(Y1Command.Pause, FeedState.Active, false))
        assertTrue(waiting.sent)
        val retry = waiting.onWriteResponse()
        assertTrue(retry.retryingPause)
        assertFalse(retry.sent)
        val failed = dropped(retry).onWriteResponse()
        assertTrue(failed.stopFailed)
        assertTrue(failed.permits(Y1Command.Pause, FeedState.Active, false))
    }

    @Test fun firstBallBeforeTheDroppedPauseIsAcknowledgedStillHoldsTheRetry() {
        val stale = FeedReport(FeedState.Active, visitIndex = 0, visitCount = 3)
        val paused = stale.copy(state = FeedState.Paused)
        val ball = stale.copy(programCount = 1, countAtVisit = 1)
        val retry = ready.begin(Y1Command.Pause, FeedState.Active, false).copy(sent = true)
            .onReport(paused, stale, 900).onReport(ball, paused, 1000).onWriteResponse(1010)
        assertTrue(retry.retryingPause)
        assertEquals(1L, retry.y1Count)
        assertEquals(990L, retry.writeDelayMs(1010))
    }

    @Test fun idleAlsoConfirmsPauseAndStopTimeoutAllowsRetry() {
        val sent = ready.begin(Y1Command.Pause, FeedState.Active, false).copy(sent = true, leaving = true)
        val idle = sent.onReport(FeedState.Idle, FeedState.Active)
        assertEquals(Y1Command.Pause, idle.pending)
        assertEquals(capable.copy(leaving = true), idle.onWriteResponse())
        assertEquals(idle.onWriteResponse(), sent.onWriteResponse().onReport(FeedState.Idle, FeedState.Active))
        val failed = sent.onWriteResponse().stopUnconfirmed()
        assertTrue(failed.stopFailed)
        assertFalse(failed.leaving)
        assertTrue(failed.permits(Y1Command.Pause, FeedState.Active, false))
        assertFalse(failed.begin(Y1Command.Pause, FeedState.Active, false).stopFailed)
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

    @Test fun countWorkaroundWritesCountPlusOneForTwoOrMoreAndNextBallTracksFullCounts() {
        val drill = Drill("Court 2-1-2-3", steps = listOf(
            Step(3, speed = 1, angle = 5, count = 2, feed = 7),
            Step(3, speed = 1, angle = 15, count = 1, feed = 7),
            Step(3, speed = 1, angle = 30, count = 2, feed = 7),
            Step(13, speed = 1, angle = 45, count = 3, feed = 5),
        ))
        val program = compile(drill)
        assertEquals(listOf(2, 1, 2, 3), program.entries.map { it.count })
        val hex = program.payload().joinToString(" ") { "%02x".format(it) }
        val countBytes = Regex("38 [0-9a-f]{2}(?= 40)").findAll(hex).map { it.value }.toList()
        assertEquals(listOf("38 03", "38 01", "38 03", "38 04"), countBytes)

        fun next(reportHex: String) = program.nextBall(
            FeedReport().update(reportHex.split(" ").map { it.toInt(16).toByte() }.toByteArray(), 0)
        )
        assertEquals(NextBall(0, 0), next("18 01 28 04"))
        assertEquals(NextBall(0, 1), next("18 01 28 04 30 01 38 01"))
        assertEquals(NextBall(1, 0), next("18 01 28 04 30 02 38 02"))
        assertEquals(NextBall(2, 0), next("18 01 20 01 28 04 30 03 38 01"))
        assertEquals(NextBall(2, 1), next("18 01 20 02 28 04 30 04 38 01"))
        assertEquals(NextBall(3, 0), next("18 01 20 02 28 04 30 05 38 02"))
        assertEquals(NextBall(3, 1), next("18 01 20 03 28 04 30 06 38 01"))
        assertEquals(NextBall(3, 2), next("18 01 20 03 28 04 30 07 38 02"))
        assertEquals(NextBall(0, 0), next("18 01 20 03 28 04 30 08 38 03"))
    }

    @Test fun olderSavedDrillWithCountTwentyCoercesToNineteenAndStaysWithinWireLimit() {
        val legacy = Drill("Legacy 20", steps = listOf(Step(3, count = 20)))
        val program = machineProgram(legacy, null, 0L).getOrThrow()
        assertEquals(19, program.entries.single().count)
        val hex = program.payload().joinToString(" ") { "%02x".format(it) }
        assertTrue("Expected wire count 38 14 in $hex", "38 14 40" in hex)
        assertEquals(19, y1.advanced.app.data.selectionOf(legacy, null)!!.targets.single().count)
    }

    @Test fun pauseHoldsUntilOneSecondAfterLatestBallReportWithoutDelayingPlayOrExit() {
        fun report(hex: String, prev: FeedReport, now: Long) =
            prev.update(hex.split(" ").map { it.toInt(16).toByte() }.toByteArray(), now)

        var control = ready
        var prev = FeedReport(FeedState.Idle)
        val active = report("18 01 28 03", prev, 1_000L)
        control = control.onReport(active, prev, now = 1_000L)
        prev = active
        val earlyPause = control.begin(Y1Command.Pause, FeedState.Active, false)
        assertEquals(Y1Command.Pause, earlyPause.pending)
        assertEquals(0L, earlyPause.writeDelayMs(1_050L))

        val ball1 = report("18 01 28 03 30 01 38 01", prev, 5_000L)
        control = control.onReport(ball1, prev, now = 5_000L)
        prev = ball1
        val pausedTap = control.begin(Y1Command.Pause, FeedState.Active, false)
        assertEquals(Y1Command.Pause, pausedTap.pending)
        assertFalse(pausedTap.sent)
        assertEquals(720L, pausedTap.writeDelayMs(5_280L))
        assertEquals(0L, pausedTap.writeDelayMs(6_000L))
        assertEquals(0L, pausedTap.writeDelayMs(6_400L))

        val dup = report("18 01 28 03 30 01 38 01", prev, 5_700L)
        val afterDup = pausedTap.onReport(dup, prev, now = 5_700L)
        assertEquals(300L, afterDup.writeDelayMs(5_700L))

        val pausedReport = report("18 02 28 03 30 01 38 01", prev, 5_400L)
        val settledPause = pausedTap.copy(sent = true).onWriteResponse().onReport(pausedReport, prev, now = 5_400L)
        assertEquals(0L, settledPause.begin(Y1Command.Play, FeedState.Paused, false).writeDelayMs(5_450L))
        assertEquals(0L, settledPause.begin(Y1Command.Exit, FeedState.Paused, false).writeDelayMs(5_450L))
    }

    @Test fun unexpectedActiveAfterConfirmedPauseRetriesPauseOnceAndRespectsPlayExitAndNoBall() {
        fun report(hex: String, prev: FeedReport, now: Long) =
            prev.update(hex.split(" ").map { it.toInt(16).toByte() }.toByteArray(), now)

        var control = ready
        var prev = FeedReport(FeedState.Idle)
        val started = report("18 01 28 03", prev, 1_000L)
        control = control.onReport(started, prev, now = 1_000L)
        prev = started
        val ball1 = report("18 01 28 03 30 01 38 01", prev, 5_000L)
        control = control.onReport(ball1, prev, now = 5_000L)
        prev = ball1

        control = control.begin(Y1Command.Pause, FeedState.Active, false).copy(sent = true).onWriteResponse()
        val paused1 = report("18 02 28 03 30 01 38 01", prev, 5_300L)
        control = control.onReport(paused1, prev, now = 5_300L)
        prev = paused1
        assertNull(control.pending)
        assertTrue(control.canRetryPause)

        val ball2 = report("18 01 20 01 28 03 30 02 38 01", prev, 9_500L)
        control = control.onReport(ball2, prev, now = 9_500L)
        prev = ball2
        assertEquals(Y1Command.Pause, control.pending)
        assertTrue(control.retryingPause)
        assertFalse(control.canRetryPause)
        assertEquals(PauseGuardMs, control.writeDelayMs(9_500L))
        assertEquals(0L, control.writeDelayMs(10_500L))

        control = control.copy(sent = true).onWriteResponse()
        val paused2 = report("18 02 20 01 28 03 30 02 38 01", prev, 10_550L)
        control = control.onReport(paused2, prev, now = 10_550L)
        prev = paused2
        assertNull(control.pending)
        assertFalse(control.canRetryPause)
        assertFalse(control.retryingPause)

        val ball3 = report("18 01 20 02 28 03 30 03 38 01", prev, 14_500L)
        control = control.onReport(ball3, prev, now = 14_500L)
        prev = ball3
        assertNull(control.pending)

        var fresh = control.begin(Y1Command.Pause, FeedState.Active, false).copy(sent = true).onWriteResponse()
        val paused3 = report("18 02 20 02 28 03 30 03 38 01", prev, 15_600L)
        fresh = fresh.onReport(paused3, prev, now = 15_600L)
        assertTrue(fresh.canRetryPause)
        val playing = fresh.begin(Y1Command.Play, FeedState.Paused, false)
        assertFalse(playing.canRetryPause)

        val exiting = fresh.begin(Y1Command.Exit, FeedState.Paused, false)
        assertFalse(exiting.canRetryPause)
        val emptyHopper = fresh.onReport(FeedState.Idle, FeedState.Paused)
        assertFalse(emptyHopper.configured)
        assertFalse(emptyHopper.canRetryPause)
        assertTrue(emptyHopper.permits(Y1Command.Acknowledge, FeedState.Idle, true))
    }
}
