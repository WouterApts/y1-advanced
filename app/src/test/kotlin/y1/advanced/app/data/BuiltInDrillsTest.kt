package y1.advanced.app.data

import y1.advanced.app.geometry.CourtPosition
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.geometry.withBag
import y1.advanced.app.machine.ProgramLevels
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
        assertEquals(BasicShot(4, 40, 0, 8), byName.getValue("Mini-Tennis").shots.single())
        assertEquals(BagPosition.T, byName.getValue("Mini-Tennis").placement)
        assertEquals(BasicShot(10, 30, 1, 8), byName.getValue("Baseline").shots.single())
        assertEquals(BagPosition.M2, byName.getValue("Baseline").placement)
        assertEquals(BasicShot(9, 23, 0, 9, RunMode.TWO_LINE, spread = 5f), byName.getValue("Volleys").shots.single())
        assertEquals(BagPosition.M2, byName.getValue("Volleys").placement)
        assertEquals(BasicShot(6, 60, 0, 6), byName.getValue("Overhead").shots.single())
        assertEquals(BasicShot(9, 55, 0, 7), byName.getValue("Moonball").shots.single())
        // 23° lies between the measured 20° and 25°.
        assertEquals(listOf(1832, 1832), machineProgram(null, byName.getValue("Volleys"), 1).getOrThrow().entries.map { it.elevation })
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

    @Test fun padelBasicsFeedTheTwoVolleyLanesGlassAndOverheads() {
        val store = AdvancedStore(ApplicationProvider.getApplicationContext())
        store.chooseSport(Sport.Padel)
        val items = store.itemsOf(store.builtInTrainings.single { it.name == "Basics" })
        val volleys = items.single { it.name == "Left-Right Volleys" }.cardDrill
        assertEquals(3, ProgramLevels.seconds(requireNotNull(volleys.shot).feed))
        val targets = items.associate { item ->
            val preset = requireNotNull(item.preset)
            assertEquals("Basic", preset.category)
            assertEquals(Sport.Padel, preset.placement.sport)
            preset.name to machineProgram(null, preset, 1).getOrThrow().entries.map { visit ->
                val flight = ShotGeometry.flight(visit, preset.placement)
                assertTrue(preset.name, !flight.stopped && !flight.landsShortOfNet)
                val bounce = flight.points.last()
                CourtPosition.of(bounce.x, bounce.z, Sport.Padel).target
            }
        }
        assertEquals(mapOf("Left-Right Volleys" to listOf(7, 9), "Left Side Glass" to listOf(6),
            "Right Side Glass" to listOf(10), "Back Glass" to listOf(13), "Smash" to listOf(8),
            "Deep Forehand Bandeja" to listOf(14)), targets)
    }

    @Test fun tennisRecoveryTimeOnlyAppliesAfterTheWideOrShortBall() {
        val presets = AdvancedStore(ApplicationProvider.getApplicationContext()).presets
        fun drill(id: String) = requireNotNull(presets.single { it.id == id }.drill)
        val corners = requireNotNull(drill("adv-wrong-foot").graph)
        val depth = requireNotNull(drill("adv-baseline-depth").graph)
        for ((target, shortTarget) in listOf(12 to 7, 14 to 9)) {
            val regular = corners.states.single { it.members.single().target == target && corners.badge(it) == "A" }
            val wide = corners.states.single { it.members.single().target == target && corners.badge(it) == "B" }
            val opposite = corners.states.single { it.members.single().target != target && corners.badge(it) == "A" }
            assertEquals(4, ProgramLevels.seconds(regular.members.single().feed))
            assertEquals(4, ProgramLevels.seconds(wide.members.single().feed))
            assertEquals(20, regular.exits.getValue(wide.id))
            assertTrue(regular.extraSeconds.isEmpty())
            assertEquals(mapOf(opposite.id to 100), wide.exits)
            assertEquals(mapOf(opposite.id to 1), wide.extraSeconds)

            val group = depth.states.single { it.members.map(Step::target) == listOf(target, target) }
            val short = depth.states.single { it.members.singleOrNull()?.target == shortTarget }
            assertEquals(10, group.exits.getValue(short.id))
            assertTrue(group.extraSeconds.isEmpty())
            assertEquals(mapOf(group.id to 100), short.exits)
            assertEquals(mapOf(group.id to 1), short.extraSeconds)
        }
        assertTrue(depth.targets.all { ProgramLevels.seconds(it.feed) == 4 })
        val first = drill("adv-four-texture").steps.first()
        assertEquals(14, first.target)
        assertEquals(7, ProgramLevels.seconds(first.feed))
    }

    @Test fun feedsLeaveTimeToReachTheNextBallWithoutStallingTheRally() {
        val store = AdvancedStore(ApplicationProvider.getApplicationContext())
        fun drill(sport: Sport, id: String): Drill {
            store.chooseSport(sport)
            return requireNotNull(store.presets.single { it.id == id }.drill)
        }
        fun seconds(steps: List<Step>) = steps.map { ProgramLevels.seconds(it.feed) }
        // The slice waits until the moonball has been played.
        assertEquals(listOf(7, 4, 5, 3), seconds(drill(Sport.Tennis, "adv-four-texture").steps))
        assertEquals(listOf(6, 4, 3, 3), seconds(drill(Sport.Padel, "padel-adv-bandeja").steps))
        assertEquals(listOf(6, 4, 3, 3), seconds(drill(Sport.Pickleball, "pb-adv-drop-ladder").steps))
        assertEquals(listOf(6, 3, 3), seconds(drill(Sport.Pickleball, "pb-adv-shake-bake").steps))
        assertEquals(listOf(6, 3, 3, 4), seconds(drill(Sport.Pickleball, "pb-adv-dink-lob").steps))
        val battle = requireNotNull(drill(Sport.Pickleball, "pb-adv-hands-battle").graph)
        assertEquals(listOf(3, 3, 3, 2, 4), seconds(battle.states.flatMap { it.members }))
        assertEquals(listOf(3, 3, 3), battle.states.flatMap { it.extraSeconds.values })
        val transition = requireNotNull(drill(Sport.Pickleball, "pb-adv-transition").graph)
        assertEquals(listOf(3, 3, 3, 3, 4), seconds(transition.states.flatMap { it.members }))
        store.chooseSport(Sport.Pickleball)
        val basics = store.presets.filter { it.category == "Basic" }.associate { it.name to ProgramLevels.seconds(it.shots.single().feed) }
        assertEquals(mapOf("Baseline Drive" to 6, "Serve Return" to 6, "Cross Dink" to 4, "Drop Shot" to 6, "Overhead" to 6,
            "Drip Shot" to 5), basics)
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
