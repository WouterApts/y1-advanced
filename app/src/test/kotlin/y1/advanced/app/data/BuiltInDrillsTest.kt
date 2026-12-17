package y1.advanced.app.data

import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.geometry.withBag
import y1.advanced.app.machine.machineProgram
import y1.advanced.app.ui.session.prepareTraining
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BuiltInDrillsTest {
    private val basics by lazy {
        AdvancedStore(ApplicationProvider.getApplicationContext()).presets.filter { it.category == "Basic" }
    }

    @Test fun basicsUseTheAppsOwnSpeedLevels() {
        val byName = basics.associateBy { it.name }
        assertEquals(BasicShot(2, 60, 0, 7), byName.getValue("Toss").shots.single())
        assertEquals(BasicShot(4, 40, 0, 7), byName.getValue("Mini-Tennis").shots.single())
        assertEquals(BagPosition.T, byName.getValue("Mini-Tennis").placement)
        assertEquals(BasicShot(10, 30, 1, 8), byName.getValue("Baseline").shots.single())
        assertEquals(BagPosition.M2, byName.getValue("Baseline").placement)
        assertEquals(BasicShot(9, 25, 0, 9, RunMode.TWO_LINE, spread = 5f), byName.getValue("Volleys").shots.single())
        assertEquals(BagPosition.M2, byName.getValue("Volleys").placement)
        assertEquals(BasicShot(6, 60, 0, 6), byName.getValue("Overhead").shots.single())
        assertEquals(BasicShot(9, 55, 0, 9), byName.getValue("Moonball").shots.single())
        // Speed 10 is wheel 232, as in the app's own drills.
        assertEquals(232, machineProgram(null, byName.getValue("Baseline"), 1).getOrThrow().entries.single().wheelA)
    }

    @Test fun everyBasicsShotBouncesInTheCourt() {
        for (preset in basics) {
            val shot = preset.shots.single()
            for (aim in if (shot.runMode.symmetric) listOf(-shot.width, shot.width) else listOf(shot.aim)) {
                val flight = ShotGeometry.flight(shot.speed, shot.angle, aim, shot.spin, preset.placement)
                val bounce = flight.points.last()
                assertTrue(preset.name, !flight.stopped && bounce.z in 0f..TennisCourt.half && abs(bounce.x) < TennisCourt.halfWidth)
            }
        }
    }

    @Test fun advancedTrainingsPlayTheirSportsBuiltInDrills() {
        val store = AdvancedStore(ApplicationProvider.getApplicationContext())
        for ((sport, size) in listOf(Sport.Tennis to 10, Sport.Padel to 6, Sport.Pickleball to 5)) {
            store.chooseSport(sport)
            val items = store.itemsOf(BuiltInTrainings.forSport(sport).single { it.name == "Advanced" })
            assertEquals(sport.name, size, items.size)
            for (item in items) {
                val drill = requireNotNull(item.preset?.drill) { item.entry.drillId }
                assertEquals(drill, item.cardDrill)
                assertEquals(drill.name, sport, drill.placement.sport)
                assertTrue(drill.name, drill.tags.isNotEmpty() && drill.tags == cleanTags(drill.tags))
                assertTrue(drill.name, drill.note.isNotBlank())
                assertEquals(drill.name, drill, drill.withBag(drill.placement, drill.customBag))
                assertTrue(drill.name, drill.customBag == null || drill.customBag?.sport == sport)
                for (step in drill.steps + drill.graph?.targets.orEmpty()) {
                    val flight = ShotGeometry.flight(step, drill.placement, drill.customBag)
                    assertTrue(drill.name, !flight.stopped && !flight.landsShortOfNet)
                    val bounce = flight.points.last()
                    assertTrue("${drill.name}: $bounce", bounce.z <= ShotGeometry.courtHalf(sport) &&
                        abs(bounce.x) <= ShotGeometry.courtHalfWidth(sport))
                }
                drill.graph?.let { graph ->
                    assertEquals(drill.name, graph.states, graph.playableStates)
                    assertTrue(drill.name, graph.states.all { state ->
                        state.exits.values.sum() == 100 && state.exits.values.all { it % 5 == 0 } })
                }
                drill.shot?.let { shot ->
                    for (aim in listOf(-10f, -5f, 0f, 5f, 10f)) {
                        val bounce = ShotGeometry.flight(shot.speed, shot.angle, aim, shot.spin, drill.placement).points.last()
                        assertTrue(drill.name, bounce.z in 0f..TennisCourt.half && abs(bounce.x) < TennisCourt.halfWidth)
                    }
                }
                assertTrue(drill.name, prepareTraining(drill, item.preset, 1).program.isSuccess)
            }
            if (sport == Sport.Tennis) {
                assertEquals(BagPosition.T, items.first().placement)
                assertTrue(items.drop(1).all { it.placement == BagPosition.M2 })
            }
            if (sport == Sport.Pickleball) assertEquals(sport.name, 1, items.map { it.bagKey }.distinct().size)
            if (sport == Sport.Padel) assertEquals(sport.name, 3, items.map { it.bagKey }.distinct().size)
        }
    }
}
