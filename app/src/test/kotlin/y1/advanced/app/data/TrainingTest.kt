package y1.advanced.app.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class TrainingTest {
    private val training = Training("Saturday", "t", listOf(TrainingEntry("a", "1"), TrainingEntry("b", "2"),
        TrainingEntry("a", "3")))

    @Test fun reloadKeepsOrderAndRepeatedDrills() {
        val format = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val restored = format.decodeFromString<Training>(format.encodeToString(training))
        assertEquals(training, restored)
        assertEquals(listOf("a", "b", "a"), restored.entries.map { it.drillId })
    }

    @Test fun moveReordersAndIgnoresOutOfRange() {
        assertEquals(listOf("3", "1", "2"), training.move(2, 0).entries.map { it.id })
        assertSame(training, training.move(0, 5))
        assertSame(training, training.move(1, 1))
    }

    @Test fun builtInTrainingsAreBasicsAndAdvancedWithStableIds() {
        val tennis = BuiltInTrainings.forSport(Sport.Tennis)
        assertEquals(listOf("Basics", "Advanced"), tennis.map { it.name })
        assertEquals(listOf("D1", "mini-tennis", "D2", "D4", "D5", "D6"), tennis[0].entries.map { it.drillId })
        assertEquals("training-basics-1", tennis[0].entries[2].id)
        assertTrue(tennis.all { it.id.startsWith("training-") && it.entries.isNotEmpty() })
        val ids = tennis.flatMap { t -> t.entries.map { it.id } }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(tennis[0].entries.all { it.drillId in setOf("D1", "mini-tennis", "D2", "D4", "D5", "D6") })
        assertEquals(listOf("adv-touch-switch", "adv-baseline-depth", "adv-inside-out", "adv-wrong-foot",
            "adv-four-texture", "adv-approach-fh", "adv-approach-bh", "adv-ambush", "adv-volley-mix",
            "adv-match-chaos"), tennis[1].entries.map { it.drillId })
        assertTrue(tennis[1].entries.all { it.drillId.startsWith("adv-") })
        // Basics shows the court drawing, Advanced the forehand picture.
        assertEquals(Cover.Court, coverOf(tennis[0].cover))
        assertEquals(Cover.Art(CoverArt.ForehandMan), coverOf(tennis[1].cover))
        val padel = BuiltInTrainings.forSport(Sport.Padel)
        assertEquals(listOf("Basics", "Advanced"), padel.map { it.name })
        assertEquals(listOf("P1", "P2", "P3", "P4", "P5", "P6"), padel[0].entries.map { it.drillId })
        assertEquals(listOf("padel-adv-bandeja", "padel-adv-vibora-smash", "padel-adv-double-glass", "padel-adv-net-hold",
            "padel-adv-fh-return", "padel-adv-bh-return"), padel[1].entries.map { it.drillId })
        assertEquals(Cover.Art(CoverArt.PadelLungeMan), coverOf(padel[1].cover))
        val pickleball = BuiltInTrainings.forSport(Sport.Pickleball)
        assertEquals(listOf("Basics", "Advanced"), pickleball.map { it.name })
        assertEquals(listOf("pb-adv-drop-ladder", "pb-adv-shake-bake", "pb-adv-dink-lob", "pb-adv-hands-battle",
            "pb-adv-transition"), pickleball[1].entries.map { it.drillId })
        assertEquals(Cover.Art(CoverArt.PickleballForehandWoman), coverOf(pickleball[1].cover))
        val all = (tennis + padel + pickleball).flatMap { t -> t.entries.map { it.id } }
        assertEquals(all.size, all.toSet().size)
    }

    @Test fun tagsRankByDrillCountThenName() {
        val a = Drill("A", "a", tags = listOf("Forehand", "Footwork"))
        val b = Drill("B", "b", tags = listOf("forehand", "Backhand"))
        val items = listOf(TrainingItem(TrainingEntry("a"), a, null), TrainingItem(TrainingEntry("b"), b, null),
            TrainingItem(TrainingEntry("a"), a, null))
        // A drill that is in the training twice counts twice; case doesn't split a tag.
        assertEquals(listOf(TagCount("Forehand", 3), TagCount("Footwork", 2), TagCount("Backhand", 1)), rankTags(items))
        assertTrue(rankTags(emptyList()).isEmpty())
    }

    @Test fun builtInDrillsCarryTheirTags() {
        val volley = Preset("D4", "Volley", "Basic", emptyList(), emptyList())
        assertEquals(listOf("Net", "Volley"), TrainingItem(TrainingEntry("D4"), null, volley).tags)
        for (preset in padelPresets()) {
            assertTrue(preset.name, TrainingItem(TrainingEntry(preset.id), null, preset).tags.isNotEmpty())
        }
    }

    @Test fun coverKeysReadBackAndUnknownOnesShowTheCourt() {
        assertEquals(Cover.Court, coverOf(null))
        CoverArt.entries.forEach { assertEquals(Cover.Art(it), coverOf(it.key)) }
        assertEquals(Cover.Photo("x.jpg"), coverOf("photo:x.jpg"))
        assertEquals("photo:x.jpg", coverOf("photo:x.jpg").key)
        assertEquals(Cover.Court, coverOf("art:gone"))
        assertEquals(Cover.Court, coverOf("photo:../prefs.xml"))
        assertEquals(Cover.Court, coverOf("something"))
    }

    @Test fun aTrainingWithoutACoverHasNone() {
        val format = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val old = """{"name":"Saturday","id":"t","entries":[{"drillId":"a","id":"1"}]}"""
        assertNull(format.decodeFromString<Training>(old).cover)
    }

    @Test fun itemsReportTheirPlacesBallLimitAndTheirDrillsBag() {
        val dynamic = Drill("Recovery", "a", bagPosition = BagPosition.M2, graph = RandomGraph())
        val item = TrainingItem(TrainingEntry("a", balls = 75), dynamic, null)
        assertEquals(75, item.ballLimit)
        assertEquals(DrillType.Dynamic, item.type)
        assertEquals("builtin:M2", item.bagKey)
        assertNull(TrainingItem(TrainingEntry("b"), Drill("Seq", "b"), null).ballLimit)
    }

    @Test fun aPlaceKeepsItsBallLimitAcrossReload() {
        val format = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val place = TrainingEntry("a", "1", balls = 30)
        assertEquals(place, format.decodeFromString<TrainingEntry>(format.encodeToString(place)))
    }

    @Test fun trainingSelectionShowsCurrentDrillWithTrainingInfo() {
        val first = Drill("Warmup", "a", bagPosition = BagPosition.CLOSE, steps = listOf(Step(3)))
        val second = Drill("Cross court", "b", bagPosition = BagPosition.M2, steps = listOf(Step(1), Step(5)), tags = listOf("Footwork"))
        val items = listOf(TrainingItem(TrainingEntry("a", "1"), first, null), TrainingItem(TrainingEntry("b", "2"), second, null))

        val initial = trainingSelection(training, items, current = null)
        assertEquals("Warmup", initial.name)
        assertEquals(BagPosition.CLOSE, initial.placement)
        assertEquals(listOf(TargetPreview(3)), initial.targets)
        assertEquals(TrainingContext("Saturday", 2, current = null), initial.training)

        val mid = trainingSelection(training, items, current = 1)
        assertEquals("Cross court", mid.name)
        assertEquals(BagPosition.M2, mid.placement)
        assertEquals(listOf(TargetPreview(1), TargetPreview(5)), mid.targets)
        assertEquals(listOf("Footwork"), mid.tags)
        assertEquals(TrainingContext("Saturday", 2, current = 1), mid.training)

        val empty = trainingSelection(training, emptyList(), current = null)
        assertEquals("Saturday", empty.name)
        assertEquals(TrainingContext("Saturday", 0, current = null), empty.training)
    }
}
