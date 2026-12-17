package y1.advanced.app.geometry

import y1.advanced.app.data.BagPosition
import y1.advanced.app.machine.MachineVisit
import y1.advanced.app.machine.ProgramLevels
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** The default flight model against the shot recorder logs. Straight balls check distance, aimed balls direction. */
class RecordedShotsTest {
    private class Ball(val day: String, val id: Int, val bag: BagPosition, val spin: Int, val landing: String,
        val x: Double, val z: Double, val visit: MachineVisit)

    // The checks skip on a checkout without the logs.
    private val logs: File? = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { File(it, "captures/shot-recorder") }.firstOrNull { File(it, "2026-11-27").isDirectory }

    private val balls: List<Ball> by lazy {
        assumeTrue("No shot recorder logs", logs != null)
        listOf("2026-11-23", "2026-11-27").flatMap { day ->
            File(logs, day).listFiles { f -> f.extension == "jsonl" }!!.sorted().flatMap { file ->
                val records = file.readLines().filter { it.isNotBlank() }.map { Json.parseToJsonElement(it).jsonObject }
                val bag = BagPosition.valueOf(records.first()["bag"]!!.jsonPrimitive.content)
                val undone = records.filter { it.string("type") == "undo" }.map { it.int("id") }.toSet()
                records.filter { it.string("type") == "ball" && it.int("id") !in undone }.map {
                    Ball(day, it.int("id"), bag, it.int("spin"), it.string("landing"), it.double("x"), it.double("z"),
                        MachineVisit(it.int("wheelA"), it.int("wheelB"), it.int("pan"), it.int("elevation"), 1, 9, false, 0))
                }
            }
        }
    }

    private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.contentOrNull ?: ""
    private fun JsonObject.int(key: String) = this[key]!!.jsonPrimitive.int
    private fun JsonObject.double(key: String) = this[key]?.jsonPrimitive?.doubleOrNull ?: Double.NaN

    // The logs hold the values the Y1 received, so the check does not depend on the current speed levels.
    private fun flight(b: Ball) = ShotGeometry.flight(b.visit, b.bag)

    private fun bearing(x: Double, z: Double, b: Ball) = atan2(x, z - ShotGeometry.bagZ(b.bag))
    private fun modelBearing(b: Ball) = flight(b).points.last().let { bearing(it.x.toDouble(), it.z.toDouble(), b) }

    // How far the bounce lies beside the model's line, which a net hit also gives.
    private fun sideways(b: Ball) =
        hypot(b.x, b.z - ShotGeometry.bagZ(b.bag)) * (sin(bearing(b.x, b.z, b)) - sin(modelBearing(b)))

    // A bounce more than a metre beside the model's line was tapped for another shot.
    private fun onItsLine(b: Ball) = abs(sideways(b)) < 1

    // fit_shots.py fits the flight to straight balls only, and replaces 23 November's Baseline shots without spin
    // from wheel 196 up with the newer sweep.
    private fun fitted(b: Ball) = b.visit.pan == 2100 && !(b.day == "2026-11-23" && b.bag == BagPosition.BASELINE &&
        b.spin == 0 && (b.visit.wheelA + b.visit.wheelB) / 2 >= 196)

    private fun rms(errors: List<Double>) = sqrt(errors.sumOf { it * it } / errors.size)

    @Test fun bouncesFollowTheRecordedBalls() {
        val bounces = balls.filter { it.landing == "bounce" && fitted(it) && onItsLine(it) }
        val report = StringBuilder()
        val errors = bounces.associateWith { b ->
            val start = ShotGeometry.bagZ(b.bag)
            val end = flight(b).points.last()
            report.appendLine("${b.day} ${b.bag} ball ${b.id}, wheels ${b.visit.wheelA}/${b.visit.wheelB} raw " +
                "${b.visit.elevation} pan ${b.visit.pan}: recorded %.2f, model %.2f".format(b.z, end.z))
            hypot(end.x.toDouble(), end.z - start.toDouble()) - hypot(b.x, b.z - start)
        }
        val newer = rms(errors.filterKeys { it.day == "2026-11-27" }.values.toList())
        val older = rms(errors.filterKeys { it.day == "2026-11-23" }.values.toList())
        File("build/recorded-shots.txt").writeText(report.appendLine("rms %.2f m on 27 November, %.2f m on 23 November"
            .format(newer, older)).toString())
        assertTrue("rms $newer m on 27 November", newer < .4)
        assertTrue("rms $older m on 23 November", older < .8)
        assertTrue("worst ${errors.values.maxOf { abs(it) }} m", errors.values.all { abs(it) < 2 })
    }

    @Test fun leftAimedBouncesFollowTheirPan() {
        // The right mirrors the left, so 23 November's narrower right (1800 and 1500) is left out.
        val aimed = balls.filter { it.landing == "bounce" && it.visit.pan > 2100 && onItsLine(it) }
        assertTrue(aimed.size >= 20)
        for ((pan, group) in aimed.groupBy { it.visit.pan }) {
            val beside = group.map { sideways(it) }.sorted()
            assertTrue("pan $pan: median ${beside[beside.size / 2]} m", abs(beside[beside.size / 2]) < .3)
        }
        // Two balls tapped for −5° that flew where −10° flies.
        assertEquals(2, balls.count { it.day == "2026-11-27" && it.landing == "bounce" && !onItsLine(it) })
    }

    @Test fun aimedBallsLaunchALittleSlowerTheMoreTheHeadTurns() {
        val bag = BagPosition.BASELINE
        fun bounce(aim: Float) = ShotGeometry.flight(12, 25, aim, 0, bag).points.last()
        fun along(aim: Float) = bounce(aim).let { hypot(it.x.toDouble(), it.z - ShotGeometry.bagZ(bag).toDouble()) }
        assertTrue(along(0f) > along(-5f) && along(-5f) > along(-7.5f) && along(-7.5f) > along(-10f))
        assertEquals(along(-10f), along(10f), .01)
        // On 27 November the straight balls at speed 12 and 25° landed past the service line.
        assertTrue(bounce(0f).z > 6.4f)
        // All four −10° balls at speed 12 and 15° cleared the net that day.
        assertTrue(ShotGeometry.flight(12, 15, -10f, 0, bag).let { !it.stopped && !it.landsShortOfNet })
    }

    @Test fun netsMostlyStayInTheNet() {
        // A Net tap, also one made before the Y1 fired a ball, says only that the ball did not clear the tape.
        val nets = balls.filter { it.landing == "net" && fitted(it) }
        val agree = nets.count { flight(it).let { f -> f.netHit || f.landsShortOfNet } }
        assertTrue("$agree of ${nets.size}", agree >= nets.size * .9)
    }

    @Test fun straightShotsStayStraightAndTheRightMirrorsTheLeft() {
        for (speed in ProgramLevels.speed) for (spin in ProgramLevels.spin) {
            assertTrue(ShotGeometry.flight(speed, 30, 0f, spin, BagPosition.BASELINE).points.all { it.x == 0f })
        }
        for (aim in listOf(2.5f, 5f, 7.5f, 10f)) {
            val left = ShotGeometry.flight(9, 25, -aim, 0, BagPosition.BASELINE).points.last()
            val right = ShotGeometry.flight(9, 25, aim, 0, BagPosition.BASELINE).points.last()
            assertTrue(left.x < 0)
            assertEquals(-left.x, right.x, .01f)
            assertEquals(left.z, right.z, .01f)
        }
    }
}
