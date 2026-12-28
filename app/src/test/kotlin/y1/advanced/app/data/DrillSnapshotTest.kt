package y1.advanced.app.data

import androidx.lifecycle.SavedStateHandle
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import y1.advanced.app.machine.FeedReport
import y1.advanced.app.machine.FeedState
import y1.advanced.app.machine.machineProgram
import y1.advanced.app.navigation.SessionDetails
import y1.advanced.app.ui.session.playedSnapshot
import y1.advanced.app.ui.session.prepareTraining

class DrillSnapshotTest {
    private val format = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val quick = firstQuickShot(Sport.Tennis)
    private val original = DrillSnapshot(quick).pack()
    private val edited = DrillSnapshot(quick.copy(shot = BasicShot(speed = 7))).pack()

    @Test fun noNewVersionUntilABallWasPlayedAndMergingPreservesBoth() {
        val session = Outing("", startedAt = 0)
            .add("", 20, 30_000, 50_000, original)
            .add("", 10, 15_000, 65_000, original)
            .add("", 0, 1000, 66_000, edited)
        assertEquals(listOf(PlayedVersion(original, 30, 46_000)), session.soloRecord()!!.versions)
        val record = session.add("", 20, 30_000, 120_000, edited).soloRecord()!!
        assertEquals(20_000L, record.startedAt)
        assertEquals(76_000L, record.ms)
        assertEquals(100_000L, record.totalMs)
        assertEquals(listOf(30, 20), record.versions.map { it.balls })
        val joined = SessionRecord("T", 10, 100, 1, 50).adding(record)
        val saved = format.decodeFromString<SessionRecord>(format.encodeToString(joined))
        val copies = saved.drills.single().versions.map { DrillSnapshot.unpack(it.snapshot)!!.drill }
        assertEquals(quick, copies.first())
        assertEquals(7, copies.last().shot!!.speed)
        assertNull(DrillSnapshot.unpack("damaged"))
    }

    @Test fun onlyBreaksWithinTheSameSessionCountAndDeletionCannotChangeTheSnapshot() {
        val active = Outing("t", startedAt = 0).add("a", 30, 45_000, 145_000, original)
            .add("b", 20, 35_000, 200_000, edited)
        val restored = format.decodeFromString<Outing>(format.encodeToString(active))
        val session = restored.copy(newSpan = true).add("b", 5, 8000, 4_000_000, edited)
        val saved = session.record(Training("T"), emptyList(), 8_000_000)!!
        assertEquals(100_000L, saved.startedAt)
        assertEquals(4_000_000L, saved.endedAt)
        assertEquals(88_000L, saved.ms)
        assertEquals(108_000L, saved.totalMs)
        assertEquals(2, saved.drillsPlayed)
        assertEquals(quick.name, saved.drills.first().name)
        assertEquals(25, saved.drills.last().versions.single().balls)
        assertEquals(118_000L, saved.adding(SessionRecord("D", 300_000, 310_000, 2, 4000, training = false)).totalMs)
    }

    @Test fun pauseTimeSurvivesALateExit() {
        val paused = FeedReport().update(FeedState.Active, 4000).update(FeedState.Paused, 8500)
        val idle = paused.update(FeedState.Idle, 60_000)
        assertEquals(8500L, idle.activeEnd(70_000))
        assertEquals(4500L, idle.elapsedAt(70_000))
        assertEquals(72_000L, idle.update(FeedState.Active, 71_000).activeEnd(72_000))
    }

    @Test fun theRandomLoopAndEffectivePaceReplayExactly() {
        val seed = 478L
        val graph = RandomGraph(listOf(DrillState(listOf(Step(1), Step(8), Step(13)), 0f, 0f,
            id = "s", chances = mapOf("s" to 35, "b" to 65), extraSeconds = mapOf("b" to 2)),
            DrillState(listOf(Step(10)), 1f, 1f, id = "b", chances = mapOf("s" to 100))), startId = "s")
        val dynamic = Drill("Random", graph = graph)
        val pattern = quick.copy(shot = BasicShot(runMode = RunMode.OSCILLATE))
        val sequence = Drill("Sequence", steps = listOf(Step(1, count = 3), Step(2, feed = 5, aim = 5f)))
        for (source in listOf(dynamic, pattern, sequence, quick)) {
            val session = SessionDetails(SavedStateHandle(), source, null, seed, null, null)
            val program = session.plan.program.getOrThrow().let { if (source.shot != null) it.withFeeds(intArrayOf(8)) else it }
            val packed = session.snapshot(program)!!
            session.addSoloProgress(100, 250_000, 260_000, packed)
            val record = session.soloRecord()!!
            val snapshot = DrillSnapshot.unpack(record.versions.single().snapshot)!!
            val copy = snapshot.drill.duplicate("Copy")
            if (source.graph != null) {
                assertEquals(source.graph, snapshot.drill.graph)
                assertEquals(seed, snapshot.seed)
                assertTrue(copy.steps.isEmpty())
                assertEquals(DrillType.Dynamic, copy.type)
            }
            val repeat = prepareTraining(copy, null, snapshot.seed).program.getOrThrow()
            assertArrayEquals(program.payload(), repeat.payload())
            val version = format.encodeToString(PlayedVersion(packed, 100, 250_000))
            println("${source.type} ${source.shot?.runMode} ${program.entries.size} visits, ${version.length} bytes")
        }
    }

    @Test fun aBuiltInUsesTheLiveFeedAndItsOwnTags() {
        val preset = padelPresets().first()
        val program = machineProgram(null, preset, 1).getOrThrow().withFeeds(intArrayOf(3))
        val snapshot = playedSnapshot(null, preset, program, 1)!!
        assertEquals(3, snapshot.drill.shot!!.feed)
        assertEquals(BuiltInTags.of(preset.id), snapshot.drill.tags)
    }

    @Test fun overviewTotalsRoundToWholeMinutes() {
        assertEquals("1 min", overviewDurationText(89_999))
        assertEquals("2 min", overviewDurationText(90_000))
        assertEquals("59 min", overviewDurationText(3_569_999))
        assertEquals("1h 00m", overviewDurationText(3_570_000))
        assertEquals("1h 01m", overviewDurationText(3_630_000))
        assertEquals("10h 06m", overviewDurationText(36_360_000))
        assertEquals("61 min", overviewDurationText(3_630_000, showHours = false))
    }

    @Test fun durationsKeepSecondsAndPadOnlyTheSmallerUnits() {
        assertEquals("0s", durationText(0))
        assertEquals("<1s", durationText(800))
        assertEquals("45s", durationText(45_900))
        assertEquals("1m 02s", durationText(62_000))
        assertEquals("1h 05m 09s", durationText(3_909_000))
    }
}
