package y1.advanced.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class TagsTest {
    @Test fun cleanTagsCapitalizeSortAndKeepOneOfEach() {
        assertEquals(listOf("Backhand", "Drop shot", "Footwork", "Offense"),
            cleanTags(listOf("offense", "  drop   shot ", "Footwork", "backhand", "OFFENSE", "")))
    }

    @Test fun sortedTagsIgnoreCaseAndKeepAccentsBesideTheirLetters() {
        assertEquals(listOf("approach", "Baseline", "Échauffement", "Footwork"),
            sortedTags(listOf("Footwork", "Échauffement", "Baseline", "approach")))
    }

    @Test fun renamedTagsRenameMergeAndRemove() {
        val tags = listOf("Backhands", "Footwork", "Lob")
        assertEquals(listOf("Backhand", "Footwork", "Lob"), renamedTags(tags, "backhands", "Backhand"))
        // Renaming onto a tag the drill already has leaves one of them.
        assertEquals(listOf("Footwork", "Lob"), renamedTags(tags, "Backhands", "Lob"))
        assertEquals(listOf("Footwork", "Lob"), renamedTags(tags, "Backhands", ""))
        // A drill without the tag is left as it was.
        assertSame(tags, renamedTags(tags, "Volley", "Net"))
    }

    @Test fun tagMatchCountsCountWhatTheFilterWouldShow() {
        val rally = Drill("Rally", steps = listOf(Step(7)), tags = listOf("Footwork", "Topspin"))
        val net = Drill("Net rush", steps = listOf(Step(12)), tags = listOf("Footwork", "Net"))
        val lob = Drill("Lob", graph = RandomGraph(listOf(DrillState(listOf(Step(13)), 0f, 0f))), tags = listOf("Lob", "Net"))
        val drills = listOf(rally, net, lob)
        val tags = listOf("Footwork", "Lob", "Net", "Topspin")

        assertEquals(mapOf("Footwork" to 2, "Lob" to 1, "Net" to 2, "Topspin" to 1),
            tagMatchCounts(drills, emptySet(), emptySet(), emptySet(), tags))
        // With Footwork chosen, each count is what adding that tag would leave; the chosen tag counts what shows.
        assertEquals(mapOf("Footwork" to 2, "Lob" to 0, "Net" to 1, "Topspin" to 1),
            tagMatchCounts(drills, emptySet(), setOf("Footwork"), emptySet(), tags))
        assertEquals(mapOf("Footwork" to 0, "Lob" to 1, "Net" to 1, "Topspin" to 0),
            tagMatchCounts(drills, setOf(DrillType.Dynamic), emptySet(), emptySet(), tags))
    }
}
