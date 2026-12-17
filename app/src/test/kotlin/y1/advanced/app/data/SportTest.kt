package y1.advanced.app.data

import y1.advanced.app.geometry.CalibrationProfile
import y1.advanced.app.geometry.CourtPosition
import y1.advanced.app.geometry.PadelCourt
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.heading
import y1.advanced.app.geometry.withBag
import y1.advanced.app.ui.drill.compactSummary
import y1.advanced.app.ui.drill.detailSummary
import y1.advanced.app.ui.editor.CourtAspect
import y1.advanced.app.ui.editor.courtAspect
import androidx.compose.ui.graphics.Color
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.tan

class SportTest {
    @Test fun eachSportOffersItsOwnBagPositionsFromTheBackToTheNet() {
        assertEquals(listOf(BagPosition.BASELINE, BagPosition.M1, BagPosition.M2, BagPosition.M3, BagPosition.M4, BagPosition.T),
            Sport.Tennis.bagPositions)
        assertEquals(listOf(BagPosition.GLASS, BagPosition.PADEL_M1, BagPosition.PADEL_M2, BagPosition.PADEL_T,
            BagPosition.PADEL_SERVICE_LEFT, BagPosition.PADEL_SERVICE_RIGHT), Sport.Padel.bagPositions)
        assertEquals(listOf("Back glass", "1 meter", "2 meters", "On the T", "Service line left", "Service line right"),
            Sport.Padel.bagPositions.map { it.description })
    }

    @Test fun padelPositionsPutTheBagsBackOnItsMark() {
        // The outlet is bagBack in front of the bag's back, which stands on the mark.
        fun back(bag: BagPosition) = ShotGeometry.bagZ(bag) - ShotGeometry.bagBack
        assertEquals(-PadelCourt.half, back(BagPosition.GLASS), .001f)
        assertEquals(-PadelCourt.half + 1f, back(BagPosition.PADEL_M1), .001f)
        assertEquals(-PadelCourt.half + 2f, back(BagPosition.PADEL_M2), .001f)
        assertEquals(-PadelCourt.service, back(BagPosition.PADEL_T), .001f)
        assertEquals(-PadelCourt.half, back(BagPosition.PADEL_LEFT), .001f)
        assertEquals(-PadelCourt.half, back(BagPosition.PADEL_RIGHT), .001f)
        assertEquals(-PadelCourt.service, back(BagPosition.PADEL_SERVICE_LEFT), .001f)
        assertEquals(-PadelCourt.service, back(BagPosition.PADEL_SERVICE_RIGHT), .001f)
    }

    @Test fun padelServiceLinePositionsStandHalfwayToTheSideAndFaceTheMiddleOfTheNet() {
        val left = ShotGeometry.bagPose(BagPosition.PADEL_SERVICE_LEFT)
        val right = ShotGeometry.bagPose(BagPosition.PADEL_SERVICE_RIGHT)
        assertEquals(-PadelCourt.serviceSideX, left.x, .0001f)
        assertEquals(PadelCourt.serviceSideX, right.x, .0001f)
        assertTrue(left.yaw > 0.0)
        assertEquals(-left.yaw, right.yaw, 1e-9)
        for (pose in listOf(left, right)) assertEquals(0.0, pose.x - pose.z * tan(pose.yaw), 1e-4)
    }

    @Test fun drillsSavedOnTheOldPadelCornersStillLoad() {
        val json = Json { ignoreUnknownKeys = true }
        for (corner in listOf(BagPosition.PADEL_LEFT, BagPosition.PADEL_RIGHT)) {
            assertTrue(corner !in Sport.Padel.bagPositions)
            val saved = json.encodeToString(Drill("Corner", "c", bagPosition = corner))
            assertEquals(corner, json.decodeFromString<Drill>(saved).bagPosition)
        }
    }

    @Test fun padelCornersStandInsideTheSideGlassAndFaceTheFarT() {
        for (centre in listOf(BagPosition.GLASS, BagPosition.PADEL_M1, BagPosition.PADEL_M2, BagPosition.PADEL_T)) {
            val pose = ShotGeometry.bagPose(centre)
            assertEquals(0f, pose.x, 0f)
            assertEquals(0.0, pose.yaw, 0.0)
        }
        val left = ShotGeometry.bagPose(BagPosition.PADEL_LEFT)
        val right = ShotGeometry.bagPose(BagPosition.PADEL_RIGHT)
        assertEquals(-PadelCourt.cornerX, left.x, .0001f)
        assertEquals(PadelCourt.cornerX, right.x, .0001f)
        assertTrue(left.yaw > 0.0)
        assertEquals(-left.yaw, right.yaw, 1e-9)
        // Projecting along yaw to the far service line lands on the T (x = 0).
        for (pose in listOf(left, right)) {
            val xAtFarT = pose.x + (PadelCourt.service - pose.z) * tan(pose.yaw)
            assertEquals(0.0, xAtFarT, 1e-4)
        }
    }

    @Test fun padelWallHitStopsBeforeBounceAndKeepsRowOnFollow() {
        // Maximum speed from On the T sails into the back glass before bouncing.
        val deep = ShotGeometry.flight(12, 35, 0f, 0, BagPosition.PADEL_T)
        assertTrue(deep.wallHit)
        assertFalse(deep.netHit)
        assertFalse(deep.landsShortOfNet)
        assertEquals(PadelCourt.half, deep.points.last().z, .01f)
        assertTrue(deep.points.last().y > 0f)

        // A calibrated machine's ball also stops at the wall in padel.
        val profile = CalibrationProfile("NESP-CAL", speedScale = 1.05, angleOffsetDeg = 1.0)
        val calibrated = ShotGeometry.flight(12, 35, 0f, 0, BagPosition.PADEL_T, profile = profile)
        assertTrue(calibrated.wallHit)
        assertFalse(calibrated.netHit)
        assertEquals(PadelCourt.half, calibrated.points.last().z, .01f)

        // Following a wall-hit shot keeps its current target.
        val step = Step(8, speed = 12, angle = 35, aim = 5f)
        assertEquals(8, ShotGeometry.follow(step, BagPosition.PADEL_T).target)
    }

    @Test fun movingPadelDrillToCornerRenumbersByWhereShotsBounce() {
        val steps = CourtPosition.all.map { ShotGeometry.newShot(it, BagPosition.GLASS) }
        val drill = Drill("Padel", steps = steps, bagPosition = BagPosition.GLASS)
        for (corner in listOf(BagPosition.PADEL_LEFT, BagPosition.PADEL_RIGHT)) {
            val moved = drill.withBag(corner)
            assertEquals(corner, moved.bagPosition)
            steps.zip(moved.steps).forEach { (before, after) ->
                assertEquals(before.aim, after.aim)
                val flight = ShotGeometry.flight(after.speed, after.angle, after.heading, after.spin, corner)
                if (!flight.stopped && !flight.landsShortOfNet) {
                    val bounce = flight.points.last()
                    assertEquals(CourtPosition.of(bounce.x, bounce.z, Sport.Padel).target, after.target)
                }
            }
        }
    }

    @Test fun turnedPadelCustomBagNumbersShotsByBounceBandAndFlagsUnreachableTargets() {
        val custom = CustomBagPosition(name = "Custom Angle", x = 2.5f, fromBack = 3f, angleDeg = -20, sport = Sport.Padel)
        val midStraight = ShotGeometry.follow(Step(8, speed = 7, angle = 25, aim = 0f), BagPosition.GLASS, custom)
        val midLeft = ShotGeometry.follow(Step(7, speed = 7, angle = 25, aim = -5f), BagPosition.GLASS, custom)
        assertEquals(7, midStraight.target)
        assertEquals(6, midLeft.target)
        val reachable = ShotGeometry.reachableTargets(BagPosition.GLASS, custom)
        assertTrue(6 in reachable && 7 in reachable && 13 in reachable)
        assertFalse(10 in reachable || 15 in reachable)
    }

    @Test fun padelTestShotBouncesBehindTheServiceLine() {
        val flight = ShotGeometry.flight(11, 25, 0f, 0, BagPosition.GLASS)
        assertFalse(flight.netHit || flight.landsShortOfNet)
        assertTrue(flight.points.last().z in PadelCourt.service..PadelCourt.half)
    }

    @Test fun tennisKeepsItsKeysAndPadelHasItsOwn() {
        assertEquals("drills", Sport.Tennis.key("drills"))
        assertEquals("padel.drills", Sport.Padel.key("drills"))
        assertNull(Sport.Tennis.newDrillBag)
        assertEquals(BagPosition.GLASS, Sport.Padel.newDrillBag)
    }

    @Test fun tennisKeepsItsNetRowsAndCourt() {
        for (i in -70..70) {
            val x = i / 10f
            assertEquals(ShotGeometry.netHeight(x), ShotGeometry.netHeight(x, Sport.Tennis), 0f)
        }
        assertEquals(.914f, ShotGeometry.netHeight(0f), .0001f)
        assertEquals(1.07f, ShotGeometry.netHeight(6.4f), .0001f)
        assertEquals(6.4f, ShotGeometry.netReach(Sport.Tennis))
        assertEquals(List(4) { it * CourtPosition.depth }, CourtPosition.bounds(Sport.Tennis))
        for (z in listOf(0f, 3.9f, 4f, 7.9f, 8f, 11.8f)) assertEquals(CourtPosition.row(z), CourtPosition.row(z, Sport.Tennis))
        for (p in CourtPosition.all) assertEquals(p.depthCentre, p.depthCentre(Sport.Tennis))
        assertEquals(CourtAspect, courtAspect(Sport.Tennis))
    }

    @Test fun padelRowsEndAtThreeAndAHalfMetresAndTheServiceLine() {
        assertEquals(listOf(0f, 3.5f, PadelCourt.service, PadelCourt.half), CourtPosition.bounds(Sport.Padel))
        assertEquals(listOf(0, 1, 1, 2, 2), listOf(3.4f, 3.5f, 6.9f, 6.95f, 9.9f).map { CourtPosition.row(it, Sport.Padel) })
        assertEquals(1.75f, CourtPosition.all[0].depthCentre(Sport.Padel), .0001f)
    }

    @Test fun padelNetRunsWallToWall() {
        assertEquals(PadelCourt.netCentre, ShotGeometry.netHeight(0f, Sport.Padel), .0001f)
        assertEquals(PadelCourt.netPost, ShotGeometry.netHeight(PadelCourt.halfWidth, Sport.Padel), .0001f)
        assertEquals(PadelCourt.halfWidth, ShotGeometry.netReach(Sport.Padel))
    }

    @Test fun padelTargetsFollowThirdsOfTheTenMetreHalf() {
        // The test preset bounces in the deep third.
        val test = ShotGeometry.flight(11, 25, 0f, 0, BagPosition.GLASS).points.last()
        assertEquals(2, CourtPosition.row(test.z, Sport.Padel))
        for (bag in Sport.Padel.bagPositions) for (position in CourtPosition.all) {
            val shot = ShotGeometry.newShot(position, bag)
            val flight = ShotGeometry.flight(shot.speed, shot.angle, shot.heading, shot.spin, bag)
            val bounce = flight.points.last()
            assertFalse("${bag.description} target ${position.target}", flight.stopped || flight.landsShortOfNet)
            assertTrue("${bag.description} target ${position.target} at ${bounce.z}",
                bounce.z <= PadelCourt.half && abs(bounce.x) <= PadelCourt.halfWidth)
            assertEquals("${bag.description} target ${position.target}", position.target, shot.target)
        }
    }

    @Test fun customBagPositionControlsPoseAndRoundTripsThroughJson() {
        val custom = CustomBagPosition(name = "Deuce corner", x = -2.4f, fromBack = 1.5f, angleDeg = 25, sport = Sport.Padel)
        val pose = ShotGeometry.bagPose(BagPosition.GLASS, custom)
        assertEquals(-2.4f, pose.x, .001f)
        assertEquals(-PadelCourt.half + 1.5f + ShotGeometry.bagBack, pose.z, .001f)
        assertEquals(Math.toRadians(25.0), pose.yaw, 1e-6)

        val drill = Drill("Corner volley", steps = listOf(ShotGeometry.newShot(CourtPosition.all[7], BagPosition.GLASS)),
            bagPosition = BagPosition.GLASS)
        val moved = drill.withBag(BagPosition.GLASS, custom)
        assertEquals(custom, moved.customBag)
        assertEquals("Deuce corner", moved.placementLabel)
        val json = Json { ignoreUnknownKeys = true }
        val decoded = json.decodeFromString<Drill>(json.encodeToString(moved))
        assertEquals(custom, decoded.customBag)
        assertEquals("Deuce corner", decoded.placementLabel)

        val restored = moved.withBag(BagPosition.PADEL_T)
        assertNull(restored.customBag)
        assertEquals(BagPosition.PADEL_T, restored.bagPosition)
        assertEquals("On the T", restored.placementLabel)
    }

    @Test fun customBagRotatedTowardWallOrBackHandlesFlightAndNewShotSafely() {
        val facingSideWall = CustomBagPosition(name = "Side wall", x = 3.5f, fromBack = 1.0f, angleDeg = 70, sport = Sport.Padel)
        val wallFlight = ShotGeometry.flight(8, 25, 0f, 0, BagPosition.GLASS, customBag = facingSideWall)
        assertTrue(wallFlight.wallHit)
        assertEquals(PadelCourt.halfWidth, wallFlight.points.last().x, .05f)

        val facingBack = CustomBagPosition(name = "Facing back", x = 0f, fromBack = 3.0f, angleDeg = 180, sport = Sport.Padel)
        val shot = ShotGeometry.newShot(CourtPosition.all[7], BagPosition.GLASS, customBag = facingBack)
        assertEquals(8, shot.target)
    }

    @Test fun customBagRangesFormattingAndSyncPropagation() {
        assertEquals(5f, customBagMaxX(Sport.Tennis), .001f)
        assertEquals(11f, customBagMaxDepth(Sport.Tennis), .001f)
        assertEquals(5f, customBagMaxX(Sport.Padel), .001f)
        assertEquals(10f, customBagMaxDepth(Sport.Padel), .001f)

        val pos = CustomBagPosition(id = "c1", name = "Ad wide", x = -2.5f, fromBack = 4f, angleDeg = 15, sport = Sport.Tennis)
        assertEquals("Left\u202F2.5m\u2002|\u20024m\u2002|\u2002+15°", pos.compactSummary(Color.Gray).text)
        assertEquals("Left 2.5 m · 4 m · +15°", pos.detailSummary())
        assertEquals("Centre\u2002|\u20020m\u2002|\u2002−20°",
            CustomBagPosition(name = "Zero", x = 0f, fromBack = 0f, angleDeg = -20).compactSummary(Color.Gray).text)

        val step = ShotGeometry.newShot(CourtPosition.all[7], BagPosition.BASELINE, customBag = pos)
        val using = Drill("Uses custom", steps = listOf(step), bagPosition = BagPosition.BASELINE, customBag = pos)
        val other = Drill("Uses baseline", steps = listOf(Step(8)), bagPosition = BagPosition.BASELINE)
        val edited = pos.copy(name = "Ad deeper", x = -3f, fromBack = 6f, angleDeg = 25)

        val synced = using.syncCustomBag(edited)
        assertEquals(edited, synced.customBag)
        assertEquals("Ad deeper", synced.placementLabel)
        assertEquals(other, other.syncCustomBag(edited))
    }
}
