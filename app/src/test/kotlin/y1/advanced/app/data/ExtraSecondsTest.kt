package y1.advanced.app.data

import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.ui.session.prepareTraining
import y1.advanced.app.ui.session.sessionModel
import androidx.lifecycle.SavedStateHandle
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class ExtraSecondsTest {
    private val lob = DrillState(listOf(Step(13, feed = 9, id = "lob-shot")), 0f, 0f, "lob", mapOf("net" to 100),
        extraSeconds = mapOf("net" to 2))
    private val net = DrillState(listOf(Step(3, feed = 9, id = "net-shot")), 0f, 0f, "net", mapOf("net" to 50, "lob" to 50))
    private val graph = RandomGraph(listOf(lob, net), startId = "lob")

    @Test fun eachVisitCarriesTheExtraSecondsOfTheConnectionThatLedToIt() {
        val visits = graph.generateVisits(25, Random(3))
        assertEquals(0, visits.first().extraSeconds)
        visits.zipWithNext().forEach { (from, to) ->
            assertEquals(if (from.stateId == "lob" && to.stateId == "net") 2 else 0, to.extraSeconds)
        }
        assertTrue(visits.any { it.extraSeconds == 2 })
    }

    @Test fun extraSecondsDoNotChangeWhichShotsArePlayed() {
        val plain = graph.copy(states = graph.states.map { it.copy(extraSeconds = emptyMap()) })
        for (seed in 0L..50L) {
            assertEquals(plain.generateVisits(25, Random(seed)).map { it.stateId to it.memberId },
                graph.generateVisits(25, Random(seed)).map { it.stateId to it.memberId })
        }
    }

    private fun randomDrill(random: Random): RandomGraph {
        val ids = List(random.nextInt(1, 6)) { "s$it" }
        val states = ids.map { id ->
            val members = List(random.nextInt(1, 4)) { Step(random.nextInt(1, 16), count = random.nextInt(1, 5)) }
            val routes = ids.shuffled(random).take(random.nextInt(1, ids.size + 1))
            val cuts = (List(routes.size - 1) { random.nextInt(0, 101) } + listOf(0, 100)).sorted()
            val extras = routes.filter { random.nextBoolean() }.associateWith { random.nextInt(1, 4) }
            DrillState(members, 0f, 0f, id, routes.withIndex().associate { (i, to) -> to to cuts[i + 1] - cuts[i] }, extraSeconds = extras)
        }
        return RandomGraph(states, startId = ids.random(random))
    }

    @Test fun mergingRepeatsKeepsThePauseBeforeEveryBall() {
        val random = Random(2027)
        var merged = 0
        repeat(300) {
            val drill = randomDrill(random)
            val seed = random.nextLong()
            val slots = drill.generateCompressed(25, maxCount = 20, Random(seed))
            val balls = slots.flatMap { slot -> List(slot.step.count) { Triple(slot.stateId, slot.memberId, slot.extraSeconds) } }
            val walk = drill.generateVisits(25, Random(seed))
                .flatMap { visit -> List(visit.step.count) { Triple(visit.stateId, visit.memberId, visit.extraSeconds) } }
            val shared = minOf(balls.size, walk.size)
            assertEquals(walk.take(shared), balls.take(shared))
            merged += slots.count { slot -> slot.step.count > drill.states.first { it.id == slot.stateId }
                .members.first { it.id == slot.memberId }.count }
        }
        assertTrue("Expected some repeats to merge", merged > 0)
    }

    @Test fun aRepeatAfterExtraTimeStartsANewVisit() {
        val solo = RandomGraph(listOf(DrillState(listOf(Step(13, id = "l")), 0f, 0f, "lob", mapOf("lob" to 100),
            extraSeconds = mapOf("lob" to 1))), startId = "lob")
        val slots = solo.generateCompressed(3, maxCount = 19, Random(1))
        assertEquals(listOf(1, 19, 19), slots.map { it.step.count })
        assertEquals(listOf(0, 1, 1), slots.map { it.extraSeconds })
    }

    @Test fun theMachineGetsTheExtraSecondsInEachPauseUpToFeedOnes() {
        val plan = prepareTraining(Drill("Lob and net", graph = graph), null, 7)
        val entries = plan.program.getOrThrow().entries
        assertEquals(plan.extraSeconds.size, entries.size)
        entries.forEachIndexed { i, entry -> assertEquals(1 + plan.extraSeconds[i], entry.timing) }
        assertTrue(entries.any { it.timing == 3 })

        val slowNet = graph.replace(net.copy(members = listOf(Step(3, feed = 2, id = "net-shot"))))
        val slow = prepareTraining(Drill("Slow net", graph = slowNet), null, 7)
        slow.program.getOrThrow().entries.forEachIndexed { i, entry ->
            val expected = when {
                slow.drill!!.steps[i].target == 13 -> 1
                slow.extraSeconds[i] > 0 -> 9
                else -> 8
            }
            assertEquals(expected, entry.timing)
        }
        assertTrue(slow.extraSeconds.any { it > 0 })
    }

    @Test fun thePauseNeverPassesFeedOnes() {
        assertEquals(3, ProgramLevels.timing(9, 2))
        assertEquals(9, ProgramLevels.timing(9, 8))
        assertEquals(9, ProgramLevels.timing(2, 2))
        assertEquals(9, ProgramLevels.timing(1))
        assertEquals(0, ProgramLevels.timing(10))
        assertEquals(2, ProgramLevels.timing(10, 2))
    }

    @Test fun thePreviewClockWaitsTheExtraSecondsToo() {
        val plan = prepareTraining(Drill("Lob and net", graph = graph), null, 7)
        val model = plan.sessionModel(SavedStateHandle(), null, null)
        assertEquals(plan.extraSeconds, model.visits(model.state.value).map { it.extraSeconds })
        assertEquals(SessionVisit(9).waitMs(0) + 2_000, SessionVisit(9, extraSeconds = 2).waitMs(0))
        assertEquals(SessionVisit(9).waitMs(1) + 2_000, SessionVisit(9, extraSeconds = 2).waitMs(1))
        // The Y1's pause stops at Feed 1's, so the preview does too.
        assertEquals(SessionVisit(1).waitMs(0), SessionVisit(2, extraSeconds = 5).waitMs(0))
    }

    @Test fun savingConnectionsKeepsExtraSecondsOnlyForConnectionsThatRemain() {
        val edited = lob.withRoutes(mapOf("lob" to 50, "net" to 50), mapOf("net" to 3, "lob" to 0, "gone" to 2))!!
        assertEquals(mapOf("lob" to 50, "net" to 50), edited.chances)
        assertEquals(mapOf("net" to 3), edited.extraSeconds)
        assertNull(lob.withRoutes(mapOf("net" to 90), mapOf("net" to 1)))
        assertSame(lob, lob.withRoutes(lob.exits, lob.extraSeconds))
        assertEquals(mapOf("net" to 2), lob.withChances(mapOf("net" to 60, "lob" to 40))!!.extraSeconds)
        assertEquals(ProgramLevels.extraSeconds.last, lob.withRoutes(lob.exits, mapOf("net" to 20))!!.extraTo("net"))
        val fresh = DrillState(listOf(Step(5)), 0f, 0f, "fresh")
        assertEquals(mapOf("fresh" to 1), fresh.withRoutes(fresh.exits, mapOf("fresh" to 1))!!.extraSeconds)
    }

    @Test fun editingTheBoardKeepsEachConnectionsExtraSeconds() {
        val withoutNet = graph.removeMember(net, "net-shot")
        assertTrue(withoutNet.states.single().extraSeconds.isEmpty())

        val looping = lob.copy(chances = mapOf("lob" to 50, "net" to 50), extraSeconds = mapOf("lob" to 1, "net" to 2))
        val copied = looping.copyShot(looping.members.single(), 0f, 0f)
        assertEquals(mapOf(copied.id to 1, "net" to 2), copied.extraSeconds)

        val duplicate = graph.duplicate()
        val newLob = duplicate.states.first { it.members.single().target == 13 }
        val newNet = duplicate.states.first { it.members.single().target == 3 }
        assertEquals(mapOf(newNet.id to 2), newLob.extraSeconds)

        val start = DrillState(listOf(Step(8, id = "s")), 0f, 0f, "start", mapOf("a" to 50, "b" to 50),
            extraSeconds = mapOf("a" to 1, "b" to 3))
        val a = DrillState(listOf(Step(2, id = "a1")), 0f, 0f, "a", mapOf("start" to 100), extraSeconds = mapOf("start" to 2))
        val b = DrillState(listOf(Step(4, id = "b1")), 0f, 0f, "b", mapOf("start" to 100))
        val grouped = RandomGraph(listOf(start, a, b), startId = "start").group(listOf("a", "b"))
        assertEquals(mapOf("a" to 100), grouped.states.first { it.id == "start" }.chances)
        assertEquals(mapOf("a" to 3), grouped.states.first { it.id == "start" }.extraSeconds)
        val group = grouped.states.first { it.id == "a" }
        assertEquals(mapOf("start" to 2), group.extraSeconds)
        val ungrouped = grouped.ungroup(group)
        ungrouped.states.filter { it.id != "start" }.forEach { assertEquals(mapOf("start" to 2), it.extraSeconds) }
    }

    @Test fun drillsSavedBeforeExtraTimeStillLoad() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString<DrillState>("""{"members":[{"target":3}],"x":0,"y":0,"id":"a","chances":{"a":100}}""")
        assertTrue(old.extraSeconds.isEmpty())
        assertEquals(graph, json.decodeFromString<RandomGraph>(json.encodeToString(graph)))
    }

    @Test fun feedShowsAsTheWholeSecondsBetweenBalls() {
        assertEquals(3, ProgramLevels.seconds(9))
        assertEquals(11, ProgramLevels.seconds(1))
        assertEquals(2, ProgramLevels.seconds(10))
        assertEquals((11 downTo 2).toList(), ProgramLevels.feed.map(ProgramLevels::seconds))
        val stats = shotStats(listOf(BasicShot(feed = 7), BasicShot(feed = 9)))
        assertEquals("7–9", stats.toMap()["Feed"])
        assertEquals("3–5$SecondsUnit", stats.feedShown(true).toMap()["Feed"])
        assertEquals(stats, stats.feedShown(false))
        assertEquals(stats.filter { it.first != "Feed" }, stats.feedShown(true).filter { it.first != "Feed" })
        assertEquals("5$SecondsUnit", BasicShot(feed = 7).details().feedShown(true).toMap()["Feed"])
    }
}
