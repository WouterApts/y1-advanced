package y1.advanced.app.geometry

import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.CustomBagPosition
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.machine.MachineVisit
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.machine.elevationRaw
import y1.advanced.app.machine.wheelPair
import kotlinx.serialization.Serializable
import kotlin.math.*

/** Keeps the values the Y1 received, so the profile can be fitted again when the flight model changes. */
@Serializable
internal data class CalibrationSample(val stepIndex: Int, val actualX: Float, val actualZ: Float,
    val wheelA: Int, val wheelB: Int, val pan: Int, val elevation: Int) {
    val visit get() = MachineVisit(wheelA, wheelB, pan, elevation, 1, 6, false, stepIndex)
}

@Serializable
internal data class CalibrationProfile(
    val machineId: String,
    val speedScale: Double = 1.0,
    val angleOffsetDeg: Double = 0.0,
    val aimScale: Double = 1.0,
    /** Positive aims right. */
    val aimOffsetDeg: Double = 0.0,
    val spinScale: Double = 1.0,
    val samples: List<CalibrationSample> = emptyList(),
    /** The [ShotGeometry.modelVersion] the profile was fitted against. */
    val model: String = ""
)

internal data class CourtPoint(val x: Float, val y: Float, val z: Float)

/** Fitted to the logs in captures/shot-recorder. Refit with y1-simulator/fit_shots.py instead of editing by hand. */
private object Measured {
    // The bottom of the ball at the outlet: the centre is 0.15 m up, less the radius.
    const val launchHeight = .117
    // Air drag per metre (ρ·Cd·A / 2m), and lift per spin level. Positive spin flies longer.
    const val drag = .0221
    const val lift = .0132
    // Ball speed in m/s at each mean wheel value that has recorded bounces.
    private val wheels = doubleArrayOf(154.0, 196.0, 206.0, 212.0, 218.0, 224.0, 232.0, 240.0, 250.0)
    private val speeds = doubleArrayOf(6.24, 12.53, 13.86, 15.06, 16.10, 16.88, 17.76, 18.56, 18.98)

    // Launch angle in degrees at each raw elevation value.
    private val raws = doubleArrayOf(1305.0, 1500.0, 1630.0, 1745.0, 1890.0, 2025.0, 2215.0, 2320.0, 2465.0, 2590.0,
        2740.0, 2900.0)
    private val angles = doubleArrayOf(11.17, 13.84, 15.61, 17.86, 21.22, 24.67, 29.71, 32.53, 36.50, 39.86, 43.83, 47.96)
    // Faster wheels launch flatter, in degrees per 10 wheel values above 224.
    private const val flatter = -.5837
    // Wheel 250 launches this many degrees higher, fading in from 240.
    private const val top = 2.216

    fun speed(meanWheel: Double): Double {
        if (meanWheel < wheels.first()) {
            val slope = (speeds[1] - speeds[0]) / (wheels[1] - wheels[0])
            return (speeds[0] + slope * (meanWheel - wheels[0])).coerceAtLeast(2.0)
        }
        return interpolate(meanWheel, wheels, speeds)
    }

    // The launch angle follows the raw elevation, not the angle Neo displays.
    fun elevation(raw: Int, meanWheel: Double) = interpolate(raw.toDouble(), raws, angles) +
        flatter * (meanWheel - 224) / 10 + top * ((meanWheel - 240) / 10).coerceIn(0.0, 1.0)

    private fun interpolate(x: Double, xs: DoubleArray, ys: DoubleArray): Double {
        if (x <= xs.first()) return ys.first()
        if (x >= xs.last()) return ys.last()
        val i = xs.indexOfFirst { it >= x }
        return ys[i - 1] + (x - xs[i - 1]) / (xs[i] - xs[i - 1]) * (ys[i] - ys[i - 1])
    }

    // Direction at each pan value. The right mirrors the left, and on court 1400 mirrors 2700.
    private val pans = intArrayOf(2700, 2400, 2100, 1850, 1400)
    private val headings = doubleArrayOf(-11.01, -6.01, 0.0, 6.01, 11.01)

    fun heading(pan: Int): Double {
        val p = pan.coerceAtMost(pans.first())
        val i = (1 until pans.size).firstOrNull { p >= pans[it] } ?: pans.lastIndex
        return headings[i - 1] + (pans[i - 1] - p).toDouble() / (pans[i - 1] - pans[i]) * (headings[i] - headings[i - 1])
    }

    // Aimed balls launch slower the more the head turns. This is the speed factor at each turn in degrees. It is half
    // the fitted slowdown, so the −10° balls at speed 12 and 15° clear the net, as they did on court.
    private val turns = doubleArrayOf(0.0, 6.01, 11.01)
    private val aimedSpeeds = doubleArrayOf(1.0, .9893, .9870)

    fun aimedSpeed(pan: Int) = interpolate(abs(heading(pan)), turns, aimedSpeeds)
}

internal class CourtPosition private constructor(val row: Int, val column: Int) {
    val target = 1 + row * columns + column
    val aim = (ProgramLevels.neoAim.first + column * ProgramLevels.neoAim.step).toFloat()
    val depthCentre = (row + .5f) * depth
    fun depthCentre(sport: Sport) = bounds(sport).let { (it[row] + it[row + 1]) / 2 }
    /** Metres from the centre line; negative is left. */
    fun sideCentre(sport: Sport) = columnBounds(sport, depthCentre(sport)).let { (it[column] + it[column + 1]) / 2 }
    val description = "${depthNames[row]} ${sideNames[column]}"

    companion object {
        const val columns = 5
        const val rows = 3
        const val depth = TennisCourt.half / rows
        private val depthNames = listOf("Short", "Midcourt", "Deep")
        private val sideNames = listOf("wide left", "left", "centre", "right", "wide right")
        private val tennisBounds = List(rows + 1) { it * depth }
        private val padelBounds = listOf(0f, 3.5f, PadelCourt.service, PadelCourt.half)
        // Column dividers fan out from the net to the back, because shots spread across the court.
        private val tennisNetColumns = listOf(-TennisCourt.halfWidth, -2.25f, -.75f, .75f, 2.25f, TennisCourt.halfWidth)
        private val tennisBaseColumns = listOf(-TennisCourt.halfWidth, -3.05f, -1f, 1f, 3.05f, TennisCourt.halfWidth)
        private val padelNetColumns = listOf(-PadelCourt.halfWidth, -2.1f, -.7f, .7f, 2.1f, PadelCourt.halfWidth)
        private val padelBaseColumns = listOf(-PadelCourt.halfWidth, -3.25f, -1.05f, 1.05f, 3.25f, PadelCourt.halfWidth)
        val all = List(rows * columns) { CourtPosition(it / columns, it % columns) }

        /** Metres from the net. */
        fun bounds(sport: Sport) = if (sport == Sport.Padel) padelBounds else tennisBounds
        fun row(z: Float, sport: Sport = Sport.Tennis) = bounds(sport).let { b -> (1 until rows).count { z >= b[it] } }
        /** Metres from the centre line, left to right, at depth [z] from the net. */
        fun columnBounds(sport: Sport, z: Float = ShotGeometry.courtHalf(sport)): List<Float> {
            val net = if (sport == Sport.Padel) padelNetColumns else tennisNetColumns
            val base = if (sport == Sport.Padel) padelBaseColumns else tennisBaseColumns
            val t = (z / ShotGeometry.courtHalf(sport)).coerceIn(0f, 1f)
            return List(columns + 1) { i -> net[i] + t * (base[i] - net[i]) }
        }
        fun column(x: Float, z: Float, sport: Sport) = columnBounds(sport, z).let { b -> (1 until columns).count { x >= b[it] } }
        // A half step takes the column nearer the centre.
        fun column(aim: Float) =
            (aim.coerceIn(ProgramLevels.aim.first(), ProgramLevels.aim.last()) / ProgramLevels.neoAim.step).toInt() + columns / 2
        fun of(x: Float, z: Float, sport: Sport = Sport.Tennis) = all[row(z, sport) * columns + column(x, z, sport)]
    }
}

internal data class ShotFlight(val points: List<CourtPoint>, val netHit: Boolean, val wallHit: Boolean = false) {
    val stopped: Boolean get() = netHit || wallHit
    val landsShortOfNet: Boolean get() = !stopped && points.last().z <= 0f
}

/** Launch point in court metres, and yaw in radians before the pan. */
internal data class BagPose(val x: Float, val z: Float, val yaw: Double)

internal val Step.heading: Float get() = aim ?: CourtPosition.all[target.coerceIn(1, 15) - 1].aim

/** Court geometry and the flight model. Distances are in metres, with the net at z = 0. */
internal object ShotGeometry {
    const val landingRadius = .5f
    // How far the bag reaches behind its launch point.
    const val bagBack = .3f
    private const val gravity = 9.81
    /** Increase when [Measured] is refitted, so saved calibrations are fitted again. */
    const val modelVersion = "2026-11-28b"
    // One pan value per 5° aim level, left to right. On court 1400 mirrors 2700.
    private val panAnchors = listOf(2700, 2400, 2100, 1850, 1400)
    // Neo sends 1500 for +10°.
    private val neoPanAnchors = listOf(2700, 2400, 2100, 1850, 1500)

    fun pan(heading: Float, neo: Boolean = false): Int {
        require(heading % 2.5f == 0f) { "Choose an aim in 2.5-degree steps." }
        return panFor(heading, neo)
    }

    fun approximateHeading(pan: Int): Float {
        val slot = (0..3).firstOrNull { pan >= panAnchors[it + 1] } ?: 3
        val fraction = (panAnchors[slot] - pan).toDouble() / (panAnchors[slot] - panAnchors[slot + 1])
        return (ProgramLevels.neoAim.first + ProgramLevels.neoAim.step * (slot + fraction)).toFloat()
    }

    fun bagZ(bag: BagPosition) = (bag.depth - 1f) * TennisCourt.half
    fun bagPose(bag: BagPosition, custom: CustomBagPosition? = null): BagPose {
        if (custom != null) {
            val half = courtHalf(custom.sport)
            val z = (-half + custom.fromBack + bagBack).coerceIn(-half + bagBack, half - .3f)
            return BagPose(custom.x, z, Math.toRadians(custom.angleDeg.toDouble()))
        }
        val z = bagZ(bag)
        val yaw = if (bag.x == 0f) 0.0 else atan2(-bag.x.toDouble(), (PadelCourt.service - z).toDouble())
        return BagPose(bag.x, z, yaw)
    }
    // The cord rises .156 m from the centre strap to the posts.
    fun netHeight(x: Float) = TennisCourt.netCentre + .156f * (abs(x) / TennisCourt.netReach).coerceAtMost(1f)
    fun netHeight(x: Float, sport: Sport) = if (sport == Sport.Padel)
        PadelCourt.netCentre + (PadelCourt.netPost - PadelCourt.netCentre) * (abs(x) / PadelCourt.netReach).coerceAtMost(1f)
        else netHeight(x)
    fun netReach(sport: Sport) = if (sport == Sport.Padel) PadelCourt.netReach else TennisCourt.netReach
    fun courtHalf(sport: Sport) = if (sport == Sport.Padel) PadelCourt.half else TennisCourt.half
    fun courtHalfWidth(sport: Sport) = if (sport == Sport.Padel) PadelCourt.halfWidth else TennisCourt.halfWidth

    var calibration: CalibrationProfile? = null

    private interface Trajectory {
        val hit: Boolean
        val wallHit: Boolean
        val endTime: Double
        // Metres above the tape where the ball crosses the net, or infinity if it never reaches the net.
        val clearance: Double
        fun point(t: Double): CourtPoint
    }

    private fun panFor(heading: Float, neo: Boolean = false): Int {
        val anchors = if (neo) neoPanAnchors else panAnchors
        val level = (heading.coerceIn(ProgramLevels.aim.first(), ProgramLevels.aim.last()) - ProgramLevels.neoAim.first) /
            ProgramLevels.neoAim.step.toDouble()
        val i = level.toInt().coerceAtMost(anchors.lastIndex - 1)
        return (anchors[i] + (level - i) * (anchors[i + 1] - anchors[i])).roundToInt()
    }

    private fun trajectory(speed: Int, elevation: Int, heading: Float, spin: Int, bag: BagPosition,
        profile: CalibrationProfile? = calibration, neo: Boolean = false, customBag: CustomBagPosition? = null): Trajectory {
        val wheels = wheelPair(speed.coerceIn(if (neo) ProgramLevels.neoSpeed else ProgramLevels.speed),
            spin.coerceIn(ProgramLevels.spin), neo)
        val raw = elevationRaw[ProgramLevels.angle.minBy { abs(it - elevation) } / 5 - 1]
        return MeasuredTrajectory(wheels.first, wheels.second, raw, panFor(heading, neo), bag, customBag, profile)
    }

    /** Heights are the bottom of the ball, so the bounce is at y = 0. */
    private class MeasuredTrajectory(wheelA: Int, wheelB: Int, elevation: Int, pan: Int, bag: BagPosition,
        customBag: CustomBagPosition? = null, profile: CalibrationProfile? = null) : Trajectory {
        private val samples = ArrayList<CourtPoint>(400)
        override val hit: Boolean
        override val wallHit: Boolean
        override val endTime: Double
        override var clearance = Double.POSITIVE_INFINITY
            private set

        init {
            val sport = customBag?.sport ?: bag.sport
            val pose = bagPose(bag, customBag)
            val meanWheel = (wheelA + wheelB) / 2.0
            val degrees = Measured.elevation(elevation, meanWheel) + (profile?.angleOffsetDeg ?: 0.0)
            val launch = Measured.speed(meanWheel) * Measured.aimedSpeed(pan) * (profile?.speedScale ?: 1.0)
            val angle = Math.toRadians(degrees)
            val heading = Measured.heading(pan) * (profile?.aimScale ?: 1.0) + (profile?.aimOffsetDeg ?: 0.0)
            val aim = pose.yaw + Math.toRadians(heading)
            val lift = Measured.lift * (profile?.spinScale ?: 1.0) * (wheelA - wheelB) / 14.0
            val startX = pose.x.toDouble()
            val start = pose.z.toDouble()
            val side = sin(aim)
            val ahead = cos(aim)
            // Distance along the aim, height, and their speeds.
            var d = 0.0
            var y = Measured.launchHeight
            var vd = launch * cos(angle)
            var vy = launch * sin(angle)
            fun ad(vd: Double, vy: Double) = -Measured.drag * hypot(vd, vy) * vd - lift * vy
            fun ay(vd: Double, vy: Double) = -gravity - Measured.drag * hypot(vd, vy) * vy + lift * vd
            fun at(d: Double, y: Double) = CourtPoint((startX + d * side).toFloat(), y.toFloat(), (start + d * ahead).toFloat())
            samples += at(d, y)
            var netHit = false
            var hitWall = false
            var t = 0.0
            val padel = sport == Sport.Padel
            while (t < maxTime) {
                val k1d = ad(vd, vy); val k1y = ay(vd, vy)
                val k2d = ad(vd + k1d * step / 2, vy + k1y * step / 2); val k2y = ay(vd + k1d * step / 2, vy + k1y * step / 2)
                val k3d = ad(vd + k2d * step / 2, vy + k2y * step / 2); val k3y = ay(vd + k2d * step / 2, vy + k2y * step / 2)
                val k4d = ad(vd + k3d * step, vy + k3y * step); val k4y = ay(vd + k3d * step, vy + k3y * step)
                val nd = d + step * vd + step * step / 6 * (k1d + k2d + k3d)
                val ny = y + step * vy + step * step / 6 * (k1y + k2y + k3y)
                vd += step / 6 * (k1d + 2 * k2d + 2 * k3d + k4d)
                vy += step / 6 * (k1y + 2 * k2y + 2 * k3y + k4y)
                val x = startX + d * side
                val nx = startX + nd * side
                val z = start + d * ahead
                val nz = start + nd * ahead
                val ground = if (ny <= 0) y / (y - ny) else Double.POSITIVE_INFINITY
                val wall = if (!padel) Double.POSITIVE_INFINITY else minOf(
                    if (nx >= PadelCourt.halfWidth && nx > x) (PadelCourt.halfWidth - x) / (nx - x) else Double.POSITIVE_INFINITY,
                    if (nx <= -PadelCourt.halfWidth && nx < x) (-PadelCourt.halfWidth - x) / (nx - x) else Double.POSITIVE_INFINITY,
                    if (nz >= PadelCourt.half && nz > z) (PadelCourt.half - z) / (nz - z) else Double.POSITIVE_INFINITY,
                    if (nz <= -PadelCourt.half && nz < z) (-PadelCourt.half - z) / (nz - z) else Double.POSITIVE_INFINITY
                )
                if ((z < 0 && nz >= 0) || (z > 0 && nz <= 0)) {
                    val f = -z / (nz - z)
                    if (f <= ground && f <= wall) {
                        val net = at(d + f * (nd - d), y + f * (ny - y))
                        if (abs(net.x) <= netReach(sport)) clearance = net.y - netHeight(net.x, sport).toDouble()
                        if (clearance <= 0) {
                            samples += net
                            t += f * step
                            netHit = true
                            break
                        }
                    }
                }
                if (wall <= ground && wall <= 1.0) {
                    samples += at(d + wall * (nd - d), (y + wall * (ny - y)).coerceAtLeast(0.0))
                    t += wall * step
                    hitWall = true
                    break
                }
                if (ny <= 0) {
                    val f = ground
                    samples += at(d + f * (nd - d), 0.0)
                    t += f * step
                    break
                }
                d = nd
                y = ny
                t += step
                samples += at(d, y)
            }
            hit = netHit
            wallHit = hitWall
            endTime = t
        }

        override fun point(t: Double): CourtPoint {
            val last = samples.lastIndex
            val i = (t / step).coerceIn(0.0, last.toDouble())
            val below = i.toInt().coerceAtMost(last - 1).coerceAtLeast(0)
            if (last == 0 || t >= endTime) return samples[last]
            // The last sample lands part of a step after the one before it.
            val span = if (below + 1 == last) (endTime - below * step).coerceAtLeast(1e-9) else step
            val f = ((t - below * step) / span).coerceIn(0.0, 1.0).toFloat()
            val a = samples[below]
            val b = samples[below + 1]
            return CourtPoint(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f, a.z + (b.z - a.z) * f)
        }

        private companion object {
            const val step = .01
            const val maxTime = 8.0
        }
    }

    fun flight(speed: Int, elevation: Int, heading: Float, spin: Int, bag: BagPosition,
        profile: CalibrationProfile? = calibration, neo: Boolean = false, customBag: CustomBagPosition? = null): ShotFlight =
        sampled(trajectory(speed, elevation, heading, spin, bag, profile, neo, customBag))

    fun flight(visit: MachineVisit, bag: BagPosition, customBag: CustomBagPosition? = null,
        profile: CalibrationProfile? = null): ShotFlight =
        sampled(MeasuredTrajectory(visit.wheelA, visit.wheelB, visit.elevation, visit.pan, bag, customBag, profile))

    private fun sampled(path: Trajectory) = ShotFlight(List(49) { i -> path.point(path.endTime * i / 48) }, path.hit, path.wallHit)

    // Speed scale, angle offset, aim scale, aim offset and spin scale, at no change. The fit holds each one near these
    // values.
    private val calibrationPrior = doubleArrayOf(1.0, 0.0, 1.0, 0.0, 1.0)
    private val calibrationSpread = doubleArrayOf(.04, 2.0, .1, 1.0, .5)
    private val calibrationLow = doubleArrayOf(.85, -5.0, .7, -4.0, 0.0)
    private val calibrationHigh = doubleArrayOf(1.15, 5.0, 1.3, 4.0, 2.5)
    // Metres. Beyond this distance from the model's bounce, a mark's pull stops growing.
    private const val markSpread = .4

    private fun calibrationProfile(machineId: String, p: DoubleArray, samples: List<CalibrationSample>) =
        CalibrationProfile(machineId, p[0], p[1], p[2], p[3], p[4], samples, modelVersion)

    fun calibrationBounce(sample: CalibrationSample, profile: CalibrationProfile?): CourtPoint =
        flight(sample.visit, BagPosition.BASELINE, profile = profile).points.last()

    fun calibrationMiss(profile: CalibrationProfile?, samples: List<CalibrationSample>): Double {
        if (samples.isEmpty()) return 0.0
        return samples.sumOf { s ->
            val end = calibrationBounce(s, profile)
            hypot((end.x - s.actualX).toDouble(), (end.z - s.actualZ).toDouble())
        } / samples.size
    }

    fun fitCalibration(machineId: String, samples: List<CalibrationSample>): CalibrationProfile {
        if (samples.isEmpty()) return calibrationProfile(machineId, calibrationPrior, samples)
        fun residuals(p: DoubleArray): DoubleArray {
            val profile = calibrationProfile(machineId, p, samples)
            val out = DoubleArray(samples.size * 2 + p.size)
            samples.forEachIndexed { i, s ->
                val end = calibrationBounce(s, profile)
                listOf(end.x - s.actualX, end.z - s.actualZ).forEachIndexed { k, miss ->
                    val z = miss / markSpread
                    out[i * 2 + k] = sign(z) * sqrt(2 * (sqrt(1 + z * z) - 1))
                }
            }
            for (k in p.indices) out[samples.size * 2 + k] = (p[k] - calibrationPrior[k]) / calibrationSpread[k]
            return out
        }
        fun cost(r: DoubleArray) = r.sumOf { it * it }
        // Levenberg-Marquardt with forward differences.
        var p = calibrationPrior.copyOf()
        var r = residuals(p)
        var lambda = 1e-2
        repeat(40) {
            val n = p.size
            val jacobian = Array(n) { k ->
                val h = calibrationSpread[k] * 1e-3
                val moved = p.copyOf().also { it[k] += h }
                val rk = residuals(moved)
                DoubleArray(r.size) { (rk[it] - r[it]) / h }
            }
            val normal = Array(n) { a -> DoubleArray(n) { b -> (r.indices).sumOf { jacobian[a][it] * jacobian[b][it] } } }
            val gradient = DoubleArray(n) { a -> r.indices.sumOf { jacobian[a][it] * r[it] } }
            var improved = false
            while (!improved && lambda < 1e6) {
                val damped = Array(n) { a -> DoubleArray(n) { b -> normal[a][b] * (if (a == b) 1 + lambda else 1.0) } }
                val step = solve(damped, DoubleArray(n) { -gradient[it] })
                val next = DoubleArray(n) { (p[it] + step[it]).coerceIn(calibrationLow[it], calibrationHigh[it]) }
                val rn = residuals(next)
                if (cost(rn) < cost(r) - 1e-9) {
                    val gain = cost(r) - cost(rn)
                    p = next; r = rn; lambda = maxOf(lambda * .3, 1e-6); improved = true
                    if (gain < 1e-6) return calibrationProfile(machineId, p, samples)
                } else lambda *= 10
            }
            if (!improved) return calibrationProfile(machineId, p, samples)
        }
        return calibrationProfile(machineId, p, samples)
    }

    // Gaussian elimination with partial pivoting, for the small normal equations above.
    private fun solve(a: Array<DoubleArray>, b: DoubleArray): DoubleArray {
        val n = b.size
        val m = Array(n) { a[it].copyOf() }
        val v = b.copyOf()
        for (col in 0 until n) {
            val pivot = (col until n).maxBy { abs(m[it][col]) }
            m[col] = m[pivot].also { m[pivot] = m[col] }
            v[col] = v[pivot].also { v[pivot] = v[col] }
            if (abs(m[col][col]) < 1e-12) continue
            for (row in col + 1 until n) {
                val f = m[row][col] / m[col][col]
                for (k in col until n) m[row][k] -= f * m[col][k]
                v[row] -= f * v[col]
            }
        }
        val x = DoubleArray(n)
        for (row in n - 1 downTo 0) {
            if (abs(m[row][row]) < 1e-12) continue
            x[row] = (v[row] - (row + 1 until n).sumOf { m[row][it] * x[it] }) / m[row][row]
        }
        return x
    }

    /** Refits [profile] if it was fitted to another [modelVersion]. */
    fun current(profile: CalibrationProfile): CalibrationProfile =
        if (profile.model == modelVersion) profile else fitCalibration(profile.machineId, profile.samples)

    // How far from the middle of its row a tapped shot aims to bounce, in metres.
    const val nearCentre = 1f
    // Low shots near the limit went into the net on court.
    private const val netMargin = .3

    private class Option(val step: Step, val inTarget: Boolean, val inCourt: Boolean, val inRow: Boolean,
        val central: Boolean, val levels: Int, val distance: Float)

    fun reachableTargets(bag: BagPosition, customBag: CustomBagPosition? = null): Set<Int> {
        val sport = customBag?.sport ?: bag.sport
        val reached = HashSet<Int>(15)
        for (spin in listOf(0, 2, -2, 1, -1)) {
            if (reached.size == CourtPosition.all.size) break
            for (aim in ProgramLevels.aim) for (angle in ProgramLevels.angle) for (speed in ProgramLevels.speed) {
                val path = trajectory(speed, angle, aim, spin, bag, customBag = customBag)
                if (path.hit || path.wallHit || path.clearance < netMargin) continue
                val end = path.point(path.endTime)
                if (end.z <= 0f || end.z > courtHalf(sport) || abs(end.x) > courtHalfWidth(sport)) continue
                reached += 1 + CourtPosition.row(end.z, sport) * CourtPosition.columns + CourtPosition.column(end.x, end.z, sport)
            }
        }
        return reached
    }

    /** Changes [previous]'s speed and elevation as little as possible. */
    fun newShot(position: CourtPosition, bag: BagPosition, previous: Step? = null, customBag: CustomBagPosition? = null): Step {
        val step = Step(position.target, count = previous?.count ?: 1, feed = previous?.feed ?: 7,
            interval = previous?.interval ?: 1, spin = (previous?.spin ?: 0).coerceIn(ProgramLevels.spin), aim = position.aim)
        val reference = ProgramLevels.supported(previous ?: step)
        for (spin in ProgramLevels.spin.sortedBy { abs(it - step.spin) }) {
            best(position, bag, step.copy(spin = spin), reference, customBag)?.takeIf { it.inTarget }?.let { return it.step }
        }
        return best(position, bag, step, reference, customBag)?.step ?: step
    }

    private fun best(position: CourtPosition, bag: BagPosition, step: Step, reference: Step,
        customBag: CustomBagPosition? = null): Option? {
        val sport = customBag?.sport ?: bag.sport
        val options = mutableListOf<Option>()
        val side = position.sideCentre(sport)
        for (aim in ProgramLevels.aim) for (angle in ProgramLevels.angle) for (speed in ProgramLevels.speed) {
            val path = trajectory(speed, angle, aim, step.spin, bag, customBag = customBag)
            if (path.hit || path.wallHit || path.clearance < netMargin) continue
            val end = path.point(path.endTime)
            if (end.z <= 0f) continue
            val inCourt = end.z <= courtHalf(sport) && abs(end.x) <= courtHalfWidth(sport)
            val inRow = CourtPosition.row(end.z, sport) == position.row
            val inTarget = inCourt && inRow && CourtPosition.column(end.x, end.z, sport) == position.column
            val depth = abs(end.z - position.depthCentre(sport))
            val levels = abs(speed - reference.speed) + abs(angle - reference.angle) / 5
            options += Option(step.copy(speed = speed, angle = angle, aim = aim), inTarget, inCourt, inRow,
                depth <= nearCentre, levels, hypot(depth, end.x - side))
        }
        return options.minWithOrNull(
            compareBy<Option>({ !it.inTarget }, { !it.inCourt }, { !it.inRow }, { !it.central }, { it.levels }, { it.distance }))
    }

    /** A net hit, wall hit or short ball keeps its number, or takes its aim's column if it has no number. */
    fun follow(step: Step, bag: BagPosition, customBag: CustomBagPosition? = null): Step {
        val sport = customBag?.sport ?: bag.sport
        val aimed = if (step.aim == null) step.copy(aim = step.heading) else step
        val shot = ProgramLevels.supported(aimed)
        val flight = flight(shot.speed, shot.angle, shot.heading, shot.spin, bag, customBag = customBag)
        val bounce = flight.points.last()
        val current = CourtPosition.all.getOrNull(aimed.target - 1)
        val missed = flight.stopped || flight.landsShortOfNet
        val row = if (missed) current?.row ?: CourtPosition.row(bounce.z, sport) else CourtPosition.row(bounce.z, sport)
        val column = if (missed) current?.column ?: CourtPosition.column(shot.heading)
            else CourtPosition.column(bounce.x, bounce.z, sport)
        return aimed.copy(target = 1 + row * CourtPosition.columns + column)
    }
}

internal fun Drill.withBag(bag: BagPosition, custom: CustomBagPosition? = null): Drill {
    fun moved(step: Step) = if (step.aim == null) step else ShotGeometry.follow(step, bag, custom)
    return copy(bagPosition = bag, customBag = custom, steps = steps.map(::moved), graph = graph?.let { pattern ->
        pattern.copy(states = pattern.states.map { state -> state.copy(members = state.members.map(::moved)) })
    })
}
