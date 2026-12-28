package y1.advanced.app.data

import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.ui.drill.PreviewVisit
import y1.advanced.app.ui.drill.drillPreviewShots
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class DrillTest {
    @Test fun previewPlaysEveryBallInOrderWithTheSavedAimAndBag() {
        val first = Step(6, count = 2, feed = 1)
        val last = Step(6, speed = 9, angle = 30, spin = -1, aim = 5f)
        val drill = Drill("Recovery", steps = listOf(first, last), bagPosition = BagPosition.T)
        val shots = drillPreviewShots(drill, Random(0))

        assertEquals(listOf(PreviewVisit(0, TargetPreview(6, 2), 1), PreviewVisit(0, TargetPreview(6, 2), 2),
            PreviewVisit(1, TargetPreview(6, 1), 1)), shots.map { it.visit })
        assertEquals(listOf(-10f, -10f, 5f), shots.map { it.aim })
        assertEquals(ShotGeometry.flight(9, 30, 5f, -1, BagPosition.T), shots.last().flight)
        assertEquals(shots, drillPreviewShots(drill.copy(steps = listOf(first.copy(feed = 9, interval = 10), last)), Random(0)))
    }

    @Test fun dynamicPreviewFollowsTheGeneratedRouteAndItsCounts() {
        val first = DrillState(listOf(Step(1, count = 2)), 0f, 0f, id = "first", chances = mapOf("next" to 100))
        val next = DrillState(listOf(Step(15)), 0f, 0f, id = "next")
        val graph = RandomGraph(states = listOf(next, first), startId = "first")
        val preview = drillPreviewShots(Drill("Dynamic", graph = graph), Random(0))

        assertEquals(listOf(-10f, -10f) + List(RandomGraph.LoopLength - 1) { 10f }, preview.map { it.aim })
        assertEquals(PreviewVisit(RandomGraph.LoopLength - 1, TargetPreview(15), 1), preview.last().visit)
    }

    @Test fun stepDefaultsAndEveryBagPositionSurviveReload() {
        val stored = """{"id":"r","name":"Recovery","steps":[{"target":13,"angle":15,"speed":9,"feed":3,"interval":3}]}"""
        val drill = Json.decodeFromString<Drill>(stored)
        assertNull(drill.bagPosition)
        assertEquals(BagPosition.BASELINE, drill.placement)
        val saved = drill.steps.single()
        assertEquals(listOf(15, 9, 3, 3), listOf(saved.angle, saved.speed, saved.feed, saved.interval))
        val fresh = Step(13)
        assertEquals(listOf(25, 10, 7, 1, 1, 0), listOf(fresh.angle, fresh.speed, fresh.feed, fresh.interval, fresh.count, fresh.spin))
        for (position in BagPosition.entries) {
            val updated = drill.copy(bagPosition = position)
            val restored = Json.decodeFromString<Drill>(Json.encodeToString(updated))
            assertEquals(updated, restored)
            assertEquals(position, restored.placement)
        }
    }

    @Test fun stepOutsideTheLevelsIsClampedWithoutChangingItsIdentity() {
        val older = Step(3, count = 99, spin = -4, angle = 63)
        assertEquals(older.copy(count = 19, spin = -2, angle = 60), ProgramLevels.supported(older))
        val fine = Step(3, angle = 27, aim = 3.5f)
        assertEquals(fine, ProgramLevels.supported(fine))
        val legacyTop = Step(15, count = 20, spin = 2, speed = 9, angle = 60, interval = 10, feed = 9)
        assertEquals(legacyTop.copy(count = 19), ProgramLevels.supported(legacyTop))
        val limits = Step(15, count = 19, spin = 2, speed = 9, angle = 60, interval = 10, feed = 9)
        assertEquals(limits, ProgramLevels.supported(limits))
    }

    @Test fun repeatedTargetsKeepTheirSettingsAndIdentityAcrossMoveAndReload() {
        val first = Step(3, count = 1, feed = 2)
        val middle = Step(7)
        val last = Step(3, count = 4, feed = 6)
        val drill = Drill("Recovery", steps = listOf(first, middle, last))
        val moved = drill.move(2, 0)
        val format = Json { encodeDefaults = true }
        val loaded = format.decodeFromString<Drill>(format.encodeToString(moved))
        assertEquals(listOf(last, first, middle), loaded.steps)
        assertEquals(listOf(first, middle, last), drill.steps)
        assertEquals(6, loaded.balls)
    }

    @Test fun newNamesAvoidTakenOnes() {
        val names = listOf("New drill", "Recovery", "new drill 2", "New drill 3")
        assertEquals("New drill 4", uniqueName("New drill", names))
        assertEquals("Serve", uniqueName(" Serve ", names))
    }

    @Test fun customShotKeepsItsPatternAcrossReload() {
        val custom = Drill("Wide feed", shot = BasicShot(speed = 6, angle = 30, spin = -1, feed = 4, runMode = RunMode.TWO_LINE, recoveryCheck = true),
            bagPosition = BagPosition.T)
        val loaded = Json.decodeFromString<Drill>(Json.encodeToString(custom))
        assertEquals(custom, loaded)
        assertTrue(loaded.runnable)
        assertEquals(listOf(custom.shot), loaded.shots)
        assertEquals("Recovery Check", selectionOf(loaded, null)?.note)
        assertFalse(Json.decodeFromString<BasicShot>("""{"runMode":"TWO_LINE"}""").recoveryCheck)
        assertFalse(Drill("Empty").runnable)
    }

    @Test fun summaryShowsRangesAcrossSteps() {
        val drill = Drill("Mix", steps = listOf(Step(3, speed = 5, spin = -1, count = 2), Step(7, speed = 9, spin = 1)))
        val selection = selectionOf(drill, null, feeds = listOf(2, 2))!!
        val stats = selection.stats.toMap()
        assertEquals("5–9", stats["Speed"])
        assertEquals("−1 to 1", stats["Spin"])
        assertEquals("2", stats["Feed"])
        assertNull(selection.note)
        assertFalse(selection.randomized)
        assertEquals(listOf(TargetPreview(3, 2), TargetPreview(7, 1)), selection.targets)
        assertNull(stats["Aim"])
    }

    @Test fun quickShotStatsShowNumericAimForEveryMode() {
        fun stats(shot: BasicShot) = shotStats(listOf(shot))
        // Single is the default, so it has no column of its own and the aim keeps its own name.
        assertEquals(listOf("Speed", "Aim", "Angle", "Spin", "Feed"), stats(BasicShot(aim = -7.5f)).map { it.first })
        assertEquals("−7.5°", stats(BasicShot(aim = -7.5f)).toMap()["Aim"])
        assertEquals("5°", stats(BasicShot(aim = 5f)).toMap()["Aim"])
        assertEquals("0°", stats(BasicShot()).toMap()["Aim"])
        assertEquals("±5°", stats(BasicShot(runMode = RunMode.TWO_LINE)).toMap()["Aim"])
        assertEquals("±7.5°", stats(BasicShot(runMode = RunMode.TWO_LINE_RANDOM, spread = 7.5f)).toMap()["Aim"])
        assertEquals("±5°", stats(BasicShot(runMode = RunMode.OSCILLATE)).toMap()["Aim"])
        assertEquals("±10°", stats(BasicShot(runMode = RunMode.SWEEP)).toMap()["Aim"])
    }

    @Test fun duplicateClonesIdsAndSuggestsCopyNames() {
        val first = DrillState(listOf(Step(13, count = 2)), 10f, 20f, id = "s1", chances = mapOf("s1" to 40, "s2" to 60))
        val second = DrillState(listOf(Step(2)), 80f, 90f, id = "s2", chances = mapOf("s1" to 100))
        val original = Drill("Recovery", steps = listOf(Step(3, count = 3)), bagPosition = BagPosition.T,
            graph = RandomGraph(listOf(first, second), startId = "s1"), tags = listOf("Warmup", "Footwork"))
        val existing = listOf("Recovery", "Recovery - copy")
        assertEquals("Recovery - copy", copyName("Recovery", listOf("Recovery")))
        assertEquals("Recovery - copy 2", copyName("Recovery", existing))
        assertEquals("Untitled drill - copy", copyName("   ", emptyList()))

        val copy = original.duplicate("Recovery - copy")
        assertNotEquals(original.id, copy.id)
        assertEquals("Recovery - copy", copy.name)
        assertEquals(original.bagPosition, copy.bagPosition)
        assertEquals(listOf("Footwork", "Warmup"), copy.tags)
        assertNotEquals(original.steps.single().id, copy.steps.single().id)
        assertEquals(original.steps.single().count, copy.steps.single().count)
        val copyGraph = copy.graph!!
        assertNotEquals(original.graph!!.states[0].id, copyGraph.states[0].id)
        assertNotEquals(original.graph!!.states[0].members[0].id, copyGraph.states[0].members[0].id)
        assertEquals(copyGraph.states[0].id, copyGraph.startId)
        assertEquals(mapOf(copyGraph.states[0].id to 40, copyGraph.states[1].id to 60), copyGraph.states[0].chances)
        assertEquals(mapOf(copyGraph.states[0].id to 100), copyGraph.states[1].chances)
        val selection = selectionOf(original, null)!!
        assertTrue(selection.randomized)
        assertNull(selection.note)
        assertEquals(listOf(TargetPreview(2, 1), TargetPreview(13, 2)), selection.targets)
    }

    @Test fun sortingAndFilteringByTypeAndTags() {
        val seq = Drill("Zebra", steps = listOf(Step(1)), tags = listOf("Warmup", "Forehand"), updatedAt = 100L)
        val rnd = Drill("Alpha", graph = RandomGraph(listOf(DrillState(listOf(Step(13)), 0f, 0f))), tags = listOf("Footwork"), updatedAt = 300L)
        val custom = Drill("Middle", shot = BasicShot(), tags = listOf("warmup"), updatedAt = 200L)
        val all = listOf(seq, rnd, custom)

        assertEquals(listOf("Zebra", "Alpha", "Middle"), filterAndSortDrills(all, DrillSort.Type, emptySet(), emptySet()).map { it.name })
        assertEquals(listOf("Alpha", "Middle", "Zebra"), filterAndSortDrills(all, DrillSort.New, emptySet(), emptySet()).map { it.name })
        assertEquals(listOf("Alpha", "Middle", "Zebra"), filterAndSortDrills(all, DrillSort.NameAsc, emptySet(), emptySet()).map { it.name })
        assertEquals(listOf("Zebra", "Middle", "Alpha"), filterAndSortDrills(all, DrillSort.NameDesc, emptySet(), emptySet()).map { it.name })
        assertEquals(listOf("Alpha"), filterAndSortDrills(all, DrillSort.Type, setOf(DrillType.Dynamic), emptySet()).map { it.name })
        assertEquals(listOf("Zebra", "Middle"), filterAndSortDrills(all, DrillSort.Type, emptySet(), setOf("Warmup")).map { it.name })
        assertEquals(listOf("Zebra"), filterAndSortDrills(all, DrillSort.Type, setOf(DrillType.Sequence), setOf("Warmup")).map { it.name })
        assertEquals(listOf("Forehand", "Warmup"), cleanTags(listOf(" Warmup ", "warmup", "  ", "Forehand")))
    }

    @Test fun filteringByBagPositionIncludesBuiltInAndCustom() {
        val customA = CustomBagPosition(id = "pos-a", name = "Deuce corner", x = -2.5f, fromBack = 1f, angleDeg = 20)
        val customB = CustomBagPosition(id = "pos-b", name = "Net feed", x = 0f, fromBack = 9f, angleDeg = 0)
        val baseline = Drill("Base", steps = listOf(Step(1)), bagPosition = BagPosition.BASELINE)
        val onT = Drill("Mid", steps = listOf(Step(8)), bagPosition = BagPosition.T)
        val corner = Drill("Corner", steps = listOf(Step(3)), bagPosition = BagPosition.BASELINE, customBag = customA)
        val net = Drill("Volley", steps = listOf(Step(5)), bagPosition = BagPosition.BASELINE, customBag = customB)
        val all = listOf(onT, net, baseline, corner)

        val options = allBagFilterOptions(all, emptyList(), Sport.Tennis)
        assertEquals(listOf("Baseline", "1 meter", "2 meters", "3 meters", "4 meters", "On the T", "Deuce corner", "Net feed"),
            options.map { it.label })
        assertEquals(listOf("Base"), filterAndSortDrills(all, DrillSort.Type, emptySet(), emptySet(), setOf(baseline.bagFilterKey)).map { it.name })
        assertEquals(listOf("Corner"), filterAndSortDrills(all, DrillSort.Type, emptySet(), emptySet(), setOf(corner.bagFilterKey)).map { it.name })
        assertEquals(listOf("Corner", "Mid"), filterAndSortDrills(all, DrillSort.Type, emptySet(), emptySet(),
            setOf(onT.bagFilterKey, corner.bagFilterKey)).map { it.name })
    }
}
