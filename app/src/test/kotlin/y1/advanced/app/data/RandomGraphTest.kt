package y1.advanced.app.data

import y1.advanced.app.ui.drill.endlessPreview
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class RandomGraphTest {
    private val group = DrillState(listOf(Step(13, feed = 3), Step(14, count = 2), Step(15, angle = 55)),
        140f, 60f, "baseline", mapOf("baseline" to 80, "left" to 15, "right" to 5))
    private val left = DrillState(listOf(Step(2)), 80f, 150f, "left", mapOf("middle" to 100))
    private val right = DrillState(listOf(Step(4)), 200f, 150f, "right", mapOf("middle" to 100))
    private val middle = DrillState(listOf(Step(3)), 140f, 240f, "middle", mapOf("back" to 100))
    private val back = DrillState(listOf(Step(13, speed = 9, feed = 2)), 40f, 180f, "back", mapOf("baseline" to 100))
    private val graph = RandomGraph(listOf(group, left, right, middle, back), startId = "baseline")

    @Test fun onlyPlayableShotsAppearOnCardsAndInThePreview() {
        val first = group.copy(chances = mapOf("left" to 100, "right" to 0))
        val pattern = graph.copy(states = listOf(right, left, middle, back, first))
        val drill = Drill("Reachable", graph = pattern)
        assertEquals(listOf(2, 3, 13, 14, 15), cardTargets(drill).map { it.target })
        assertTrue(endlessPreview(drill)!!.shots.none { it.visit!!.target.target == 4 })
        assertTrue(pattern.targets.any { it.target == 4 })
        assertTrue(pattern.copy(startId = right.id).playableTargets.any { it.target == 4 })
        assertTrue(RandomGraph().playableStates.isEmpty())
    }

    @Test fun reloadPreservesGraphAndExactlyReproducesSessionFromSeed() {
        val format = Json { encodeDefaults = true }
        val drill = Drill("Random recovery", graph = graph)
        val restored = format.decodeFromString<Drill>(format.encodeToString(drill))
        assertEquals(drill, restored)
        assertTrue(restored.runnable)
        val visits = restored.graph!!.generate(25, Random(9))
        assertEquals(25, visits.size)
        assertEquals(25, visits.distinctBy { it.id }.size)
        assertEquals(visits, graph.generate(25, Random(9)))
        assertNotEquals(visits, graph.generate(25, Random(11)))
        assertTrue(visits.all { step -> graph.targets.any { it.copy(id = step.id) == step } })
        assertEquals("Dynamic drill", selectionOf(drill, null)!!.kind)
    }

    @Test fun generatingMoreThanOneProgramHoldsIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { graph.generate(26, Random(1)) }
    }

    @Test fun ballLimitsStartUnlimitedAndGoUpInFivesTo200() {
        assertEquals(listOf(null, 5, 10, 15), BallLimit.choices.take(4))
        assertEquals(200, BallLimit.choices.last())
        assertEquals(41, BallLimit.choices.size)
        assertEquals(0, BallLimit.indexOf(null))
        assertEquals(10, BallLimit.indexOf(50))
        // A limit between steps sits on the step above it, and one past the top on the top.
        assertEquals(BallLimit.indexOf(10), BallLimit.indexOf(7))
        assertEquals(BallLimit.choices.lastIndex, BallLimit.indexOf(250))
    }

    @Test fun ballLimitStepsStayAboveTheBallsAlreadyShot() {
        assertEquals(5, BallLimit.more(null))
        assertEquals(55, BallLimit.more(50))
        assertNull(BallLimit.more(200))
        assertEquals(45, BallLimit.fewer(50))
        assertNull(BallLimit.fewer(5))
        assertNull(BallLimit.fewer(null))
        // With 23 balls shot, the lowest limit is 25, and below it unlimited.
        assertEquals(25, BallLimit.more(null, floor = 23))
        assertEquals(25, BallLimit.more(10, floor = 23))
        assertEquals(30, BallLimit.more(25, floor = 23))
        assertNull(BallLimit.fewer(25, floor = 23))
        // At the limit, one more step continues past it.
        assertEquals(55, BallLimit.more(50, floor = 50))
        assertNull(BallLimit.more(null, floor = 200))
        // A limit saved between steps moves to the steps either side of it.
        assertEquals(10, BallLimit.more(7))
        assertEquals(5, BallLimit.fewer(7))
    }

    @Test fun groupMembersAreUniformAndOutgoingRoutesFollowPercentages() {
        val rng = Random(7)
        val memberCounts = mutableMapOf<Int, Int>()
        val exitCounts = mutableMapOf<Int, Int>()
        repeat(20_000) {
            val (first, second) = graph.generate(2, rng)
            memberCounts[first.target] = memberCounts.getOrDefault(first.target, 0) + 1
            val dest = if (second.target >= 13) 0 else second.target
            exitCounts[dest] = exitCounts.getOrDefault(dest, 0) + 1
        }
        listOf(13, 14, 15).forEach { assertTrue(memberCounts.getValue(it) in 6300..7000) }
        assertTrue(exitCounts.getValue(0) in 15500..16500)
        assertTrue(exitCounts.getValue(2) in 2700..3300)
        assertTrue(exitCounts.getValue(4) in 850..1150)
    }

    @Test fun startsAtChosenNodeAndHonorsDeterministicPathsAndSelfLoops() {
        val repeat = graph.copy(states = listOf(back.copy(chances = emptyMap())), startId = null)
        assertEquals(List(25) { 13 }, repeat.generate(25, Random(1)).map { it.target })
        val visits = graph.copy(startId = "right").generate(4, Random(12))
        assertEquals(listOf(4, 3, 13), visits.take(3).map { it.target })
        assertTrue(visits.last().target in 13..15)
        assertFalse(Drill("Empty", graph = RandomGraph()).runnable)
    }

    @Test fun groupingAndDeletingRedirectEdgesAndPreserveStartAndSettings() {
        val grouped = graph.copy(startId = right.id).group(listOf(left.id, right.id))
        assertEquals(left.id, grouped.start!!.id)
        val state = grouped.start!!
        assertEquals(left.members + right.members, state.members)
        assertEquals(mapOf("baseline" to 80, "left" to 20), grouped.states.first().chances)
        assertEquals(left.exits, state.exits)
        val split = grouped.ungroup(state)
        assertEquals(graph.targets.toSet(), split.targets.toSet())
        assertEquals(state.exits, split.states.single { it.members == right.members }.exits)
        val reduced = grouped.removeMember(state, left.members.single().id)
        val removed = reduced.removeMember(reduced.start!!, right.members.single().id)
        assertEquals(group.id, removed.start!!.id)
        assertEquals(mapOf(group.id to 100), removed.start!!.exits)
        assertEquals(25, removed.generate(25, Random(20)).size)
    }

    @Test fun copyingAGroupMemberCreatesAnIndependentNodeAndRemapsItsRepeatChance() {
        val member = group.members[1]
        val node = group.copyShot(member, 280f, 60f)
        val pattern = graph.copy(states = graph.states + node).withBadges()

        assertNotEquals(group.id, node.id)
        assertNotEquals(member.id, node.members.single().id)
        assertEquals(listOf(member.copy(id = node.members.single().id)), node.members)
        assertEquals(mapOf(node.id to 80, left.id to 15, right.id to 5), node.exits)
        assertEquals(group.exits, pattern.start!!.exits)
        assertTrue(pattern.states.dropLast(1).none { node.id in it.exits })
    }

    @Test fun firstConnectionTakesOneHundredAndExtraConnectionsStartAtZero() {
        val first = left.copy(chances = emptyMap()).connect(back.id)
        assertEquals(mapOf(back.id to 100), first.exits)
        assertEquals(first, first.connect(left.id))

        val linked = back.connect(left.id)
        assertEquals(mapOf(group.id to 100, left.id to 0), linked.exits)
        assertEquals(linked, linked.connect(left.id))
        val saved = graph.replace(linked)
        val restored = Json.decodeFromString<RandomGraph>(Json.encodeToString(saved))
        assertEquals(saved, restored)
        assertEquals(graph.generate(25, Random(7)), restored.generate(25, Random(7)))
    }

    @Test fun connectionEditsCommitOnlyTheExactDistributionAtOneHundred() {
        val source = group.connect(back.id)
        val draft = source.exits.toMutableMap()
        draft[left.id] = 30
        assertNull(source.withChances(draft))
        draft[group.id] = 50
        assertNull(source.withChances(draft))
        draft[group.id] = 65
        val saved = source.withChances(draft)!!
        assertEquals(mapOf(group.id to 65, left.id to 30, right.id to 5, back.id to 0), saved.exits)
        draft.remove(left.id)
        assertNull(saved.withChances(draft))
        assertEquals(30, saved.exits[left.id])
        assertEquals(15, source.exits[left.id])
    }

    @Test fun eachTargetStartsAtAInCreationOrderAndClosesGapsAfterRemoval() {
        val first = left.copy(badgeNumber = 8)
        val second = left.copy(id = "second", badgeNumber = 12)
        val third = left.copy(id = "third", badgeNumber = 35)
        val other = right.copy(id = "other")
        val pattern = RandomGraph(listOf(third, right, first, other, second)).withBadges()
        assertEquals(listOf("C", "A", "A", "B", "B"), pattern.states.map(pattern::badge))
        val removed = pattern.removeMember(first, first.members.single().id)
        assertEquals(listOf("B", "A", "B", "A"), removed.states.map(removed::badge))

        val many = RandomGraph((1..27).map { left.copy(id = it.toString()) }).withBadges()
        assertEquals("AA", many.badge(many.states.last()))
    }

    @Test fun onlyMatchingTargetsAndGroupsShowLetters() {
        val sameTarget = left.copy(id = "fast", members = listOf(Step(2, speed = 9)))
        val pair = RandomGraph(listOf(left, sameTarget)).withBadges()
        assertEquals(listOf("Target 2A", "Target 2B"), pair.states.map { pair.shotName(it) })

        val reversed = group.copy(id = "reversed", members = group.members.reversed())
        val extraMember = group.copy(id = "extra", members = group.members + Step(13))
        val mixed = pair.copy(states = pair.states + listOf(group, right, reversed, extraMember)).withBadges()
        assertEquals(listOf("A", "B", "A", "", "B", ""), mixed.states.map { mixed.badge(it) })

        val remaining = mixed.copy(states = mixed.states.filterNot { it.id in listOf("fast", "reversed") })
        assertTrue(remaining.states.all { remaining.badge(it).isEmpty() })
    }

    @Test fun memberNumbersOnlyAddALetterForRepeatedTargetsInTheGroup() {
        val mixed = group.copy(members = listOf(Step(1), Step(13), Step(1), Step(4), Step(13)))
        assertEquals(listOf("1A", "13A", "1B", "4", "13B"), mixed.members.map(mixed::memberNumber))
        assertEquals(listOf("13", "14", "15"), group.members.map(group::memberNumber))
    }

    @Test fun repeatedTargetRetainsTheCountOfEachVisit() {
        val first = Step(3, count = 1, speed = 1, angle = 45, interval = 3, feed = 3)
        val middle = first.copy(target = 4, id = "middle-shot")
        val last = first.copy(count = 3, id = "last-shot")
        val route = RandomGraph(listOf(
            DrillState(listOf(first), 0f, 0f, "first", mapOf("middle" to 100)),
            DrillState(listOf(middle), 1f, 0f, "middle", mapOf("last" to 100)),
            DrillState(listOf(last), 2f, 0f, "last")
        ))
        val visits = route.generate(3, Random(1))
        assertEquals(listOf(3 to 1, 4 to 1, 3 to 3), visits.map { it.target to it.count })
        assertTrue(visits.all { it.speed == 1 })
    }

    @Test fun endlessPreviewPlaysEachShotsBallsThenFollowsTheConnectionsWithoutEnd() {
        val drill = Drill("Random recovery", graph = graph)
        val preview = endlessPreview(drill, Random(3))!!
        // Every ball of every shot once: the group's three shots (one with two balls) and the four single shots.
        assertEquals(8, preview.shots.size)
        assertEquals(13, preview.shots.first().visit!!.target.target)
        var index = 0
        val played = mutableListOf(preview.shots[0].visit!!)
        repeat(300) {
            index = preview.next(index)
            played += preview.shots[index].visit!!
        }
        // Both balls of target 14 play back to back, and left, right and middle always lead where they connect.
        played.zipWithNext().forEach { (now, after) ->
            if (now.target.target == 14 && now.ball == 1) assertEquals(14 to 2, after.target.target to after.ball)
            if (now.target.target in listOf(2, 4)) assertEquals(3, after.target.target)
            if (now.target.target == 3) assertEquals(13 to 1, after.target.target to after.ball)
        }
        assertTrue(played.map { it.target.target }.toSet().containsAll(listOf(2, 3, 4, 13, 14, 15)))
        assertNull(endlessPreview(Drill("Sequence", steps = listOf(Step(3)))))
    }

    @Test fun compressedGenerationMergesConsecutiveIdenticalShotsUpToMaxCount() {
        // An 80 % self-loop on one shot makes runs much longer than 25 balls in 25 slots.
        val baseline = DrillState(listOf(Step(13, count = 1)), 0f, 0f, "base", mapOf("base" to 80, "short" to 20))
        val shortBall = DrillState(listOf(Step(2, count = 1)), 1f, 0f, "short", mapOf("base" to 100))
        val drillGraph = RandomGraph(listOf(baseline, shortBall), startId = "base")
        val compressed = drillGraph.generateCompressed(25, maxCount = 20, Random(9))
        assertEquals(25, compressed.size)
        assertTrue("Expected > 25 total balls, got ${compressed.sumOf { it.step.count }}",
            compressed.sumOf { it.step.count } > 45)
        assertTrue(compressed.all { it.step.count in 1..20 })
        // Neighbours never repeat the same shot unless merging would pass maxCount.
        compressed.zipWithNext().forEach { (a, b) ->
            if (a.stateId == b.stateId && a.memberId == b.memberId) {
                assertTrue(a.step.count + b.step.count > 20)
            }
        }
        assertEquals(compressed, drillGraph.generateCompressed(25, maxCount = 20, Random(9)))

        // A single shot looping to itself at 100 % fills each slot to maxCount (20) and still ends.
        val solo = RandomGraph(listOf(DrillState(listOf(Step(7, count = 3)), 0f, 0f, "solo")), startId = "solo")
        val capped = solo.generateCompressed(4, maxCount = 20, Random(1))
        assertEquals(listOf(18, 18, 18, 18), capped.map { it.step.count })

        // Two distinct nodes with the same target number never merge into each other.
        val a = DrillState(listOf(Step(13, feed = 6)), 0f, 0f, "a", mapOf("b" to 100))
        val b = DrillState(listOf(Step(13, feed = 2)), 1f, 0f, "b", mapOf("a" to 100))
        val alternating = RandomGraph(listOf(a, b), startId = "a").generateCompressed(6, maxCount = 20, Random(1))
        assertEquals(listOf("a", "b", "a", "b", "a", "b"), alternating.map { it.stateId })
        assertEquals(List(6) { 1 }, alternating.map { it.step.count })
    }

    /** A drill with 1 to 5 shots or groups, each sending its 100 % to a few of them, some at 0 %. */
    private fun randomDrill(random: Random): RandomGraph {
        val ids = List(random.nextInt(1, 6)) { "s$it" }
        val states = ids.map { id ->
            val members = List(random.nextInt(1, 4)) { Step(random.nextInt(1, 16), count = random.nextInt(1, 5)) }
            val routes = ids.shuffled(random).take(random.nextInt(1, ids.size + 1))
            val cuts = (List(routes.size - 1) { random.nextInt(0, 101) } + listOf(0, 100)).sorted()
            DrillState(members, 0f, 0f, id, routes.withIndex().associate { (i, to) -> to to cuts[i + 1] - cuts[i] })
        }
        return RandomGraph(states, startId = ids.random(random))
    }

    @Test fun everyGeneratedMoveFollowsAConnectionWithAChance() {
        val random = Random(2026)
        repeat(500) {
            val drill = randomDrill(random)
            val seed = random.nextLong()
            val visits = drill.generateVisits(25, Random(seed))
            val slots = drill.generateCompressed(25, maxCount = 20, Random(seed))
            for (run in listOf(visits, slots)) {
                assertEquals(drill.start!!.id, run.first().stateId)
                run.zipWithNext().forEach { (from, to) ->
                    val chance = drill.states.first { it.id == from.stateId }.exits[to.stateId] ?: 0
                    assertTrue("${from.stateId} to ${to.stateId} has no chance in $drill", chance > 0)
                }
                run.forEach { visit ->
                    assertTrue(drill.states.first { it.id == visit.stateId }.members.any { it.id == visit.memberId })
                }
            }
        }
    }

    @Test fun mergingRepeatsKeepsTheOrderOfEveryBall() {
        val random = Random(77)
        repeat(300) {
            val drill = randomDrill(random)
            val seed = random.nextLong()
            val slots = drill.generateCompressed(25, maxCount = 20, Random(seed))
            val balls = slots.flatMap { slot -> List(slot.step.count) { slot.stateId to slot.memberId } }
            // The plain walk from the same seed, one visit at a time with each shot's own count.
            val walk = drill.generateVisits(25, Random(seed))
                .flatMap { visit -> List(visit.step.count) { visit.stateId to visit.memberId } }
            val shared = minOf(balls.size, walk.size)
            assertEquals(walk.take(shared), balls.take(shared))
        }
    }
}
