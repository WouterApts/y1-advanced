package y1.advanced.app.ui.drill

import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.CustomBagPosition
import y1.advanced.app.data.Drill
import y1.advanced.app.data.PreviewSpeed
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.geometry.AfterBounce
import y1.advanced.app.geometry.CourtPoint
import y1.advanced.app.geometry.PadelCourt
import y1.advanced.app.geometry.PickleballCourt
import y1.advanced.app.geometry.ShotFlight
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.Court
import y1.advanced.app.ui.theme.CourtPalette
import y1.advanced.app.ui.theme.Ink
import y1.advanced.app.ui.theme.shotCourt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.*

// Seen from behind the receiving baseline, a little to the left, looking toward the bag.
private const val DefaultYaw = -2.90f
private const val DefaultTilt = .35f

private const val OverheadTilt = 1.54f

// Metres of padel glass that the small card preview fits in.
private const val InlineHeadroom = 1.6f

/**
 * Padel's near glass rises past the top of an editor's view into the title's space. Enlarged text fills that space, so
 * the view then fits the whole glass below the title. At normal text size it stays 0, as before.
 */
@Composable
private fun titleClearHeadroom() = if (LocalDensity.current.fontScale > 1f) PadelCourt.glassHeight else 0f

/** Playback speed for 3D ball previews. The app provides the choice from Settings. */
internal val LocalPreviewSpeed = compositionLocalOf { PreviewSpeed.Real }

/** Also shows the estimated flight after the bounce, from Settings › Developer. */
internal val LocalFlightAfterBounce = compositionLocalOf { false }

// Pauses before launch and after bounce, in milliseconds; flight plays at LocalPreviewSpeed × simulated time.
private const val LeadInMs = 160
private const val MinFlightMs = 100
private const val MultiPulseMs = 280
private const val SinglePulseMs = 360

private fun flightDurationMs(duration: Float, speed: Float) =
    (duration * 1000f / speed).roundToInt().coerceAtLeast(MinFlightMs)

private val courtCorners = listOf(-1f, 1f).flatMap { x ->
    listOf(-1f, 1f).map { z -> CourtPoint(x * 6.8f, 0f, z * 13.25f) }
}
private val padelCorners = listOf(-1f, 1f).flatMap { x ->
    listOf(-1f, 1f).map { z -> CourtPoint(x * (PadelCourt.halfWidth + .8f), 0f, z * (PadelCourt.half + .8f)) }
}
private const val PickleballSideRunOff = .9f
private const val PickleballBackRunOff = 1.3f
private val pickleballCorners = listOf(-1f, 1f).flatMap { x ->
    listOf(-1f, 1f).map { z ->
        CourtPoint(x * (PickleballCourt.halfWidth + PickleballSideRunOff), 0f, z * (PickleballCourt.half + PickleballBackRunOff))
    }
}
private fun corners(sport: Sport) = when (sport) {
    Sport.Tennis -> courtCorners
    Sport.Padel -> padelCorners
    Sport.Pickleball -> pickleballCorners
}

/** [spin] is the machine's spin level: positive is topspin, negative is backspin. */
internal data class PreviewShot(val flight: ShotFlight, val aim: Float, val label: String? = null,
    val visit: PreviewVisit? = null, val spin: Int = 0)

/** [headroom] is the height in metres that the view fits, for padel's walls. */
internal class CourtProjection(yaw: Float, tilt: Float, flights: List<ShotFlight>, sport: Sport, headroom: Float = 0f,
    afterBounces: List<AfterBounce> = emptyList()) {
    private val sinY = sin(yaw)
    private val cosY = cos(yaw)
    private val sinT = sin(tilt)
    private val cosT = cos(tilt)
    // Positive depth points away from the camera. Fit the court after the perspective divide. Court x is negated, so
    // negative aim is on the left seen from the receiving end.
    fun perspective(p: CourtPoint) = 36f / (36f + depth(p)).coerceAtLeast(1f)
    fun plane(p: CourtPoint): Offset {
        val factor = perspective(p)
        return Offset(-p.x * cosY - p.z * sinY,
            -(-p.x * sinY + p.z * cosY) * sinT - p.y * cosT) * factor
    }
    fun depth(p: CourtPoint) = (-p.x * sinY + p.z * cosY) * cosT - p.y * sinT
    private val walls = if (sport == Sport.Padel && headroom > 0f) listOf(-1f, 1f).flatMap { x ->
        listOf(-1f, 1f).map { z -> CourtPoint(x * PadelCourt.halfWidth, headroom, z * PadelCourt.half) }
    } else emptyList()
    private val paths = flights.flatMap { it.points } + afterBounces.flatMap { it.points }
    val bounds = (corners(sport) + walls + paths).map(::plane).let { points ->
        Rect(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y })
    }
}

internal class CourtCamera(size: Size, private val projection: CourtProjection, bounds: Rect = projection.bounds) {
    constructor(size: Size, yaw: Float, tilt: Float, flight: ShotFlight, sport: Sport = Sport.Tennis) :
        this(size, CourtProjection(yaw, tilt, listOf(flight), sport))

    private val scale = min(size.width / (bounds.width + 1.5f), size.height / (bounds.height + 1.6f))
    private val origin = Offset(size.width / 2, size.height / 2) - bounds.center * scale
    fun depth(p: CourtPoint) = projection.depth(p)
    fun perspective(p: CourtPoint) = projection.perspective(p)
    fun screen(p: CourtPoint) = origin + projection.plane(p) * scale
}

// Read animated bounds at draw time to avoid recomposing the editor each frame.
@Composable
private fun rememberCourtCamera(yaw: Float, tilt: Float, flights: List<ShotFlight>, sport: Sport,
    headroom: Float, afterBounces: List<AfterBounce>): (Size) -> CourtCamera = key(yaw, tilt, sport) {
    val projection = remember(flights, headroom, afterBounces) {
        CourtProjection(yaw, tilt, flights, sport, headroom, afterBounces)
    }
    val bounds by animateRectAsState(projection.bounds, spring(dampingRatio = 1f, stiffness = 400f,
        visibilityThreshold = Rect(.002f, .002f, .002f, .002f)), label = "Court framing")
    return@key { size: Size -> CourtCamera(size, projection, bounds) }
}

private fun courtPath(camera: CourtCamera, points: List<CourtPoint>, closed: Boolean = true) = Path().apply {
    points.forEachIndexed { i, p ->
        val q = camera.screen(p)
        if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y)
    }
    if (closed) close()
}

private fun DrawScope.drawCourtFloor(camera: CourtCamera, sport: Sport, colours: CourtPalette) {
    if (sport == Sport.Padel) return drawPadelFloor(camera, colours)
    if (sport == Sport.Pickleball) return drawPickleballFloor(camera, colours)
    fun ground(x: Float, z: Float) = CourtPoint(x, 0f, z)
    fun slab(x: Float, z: Float) = courtPath(camera, listOf(ground(-x, -z), ground(x, -z), ground(x, z), ground(-x, z)))
    fun line(a: CourtPoint, b: CourtPoint, color: Color, pen: Float) =
        drawLine(color, camera.screen(a), camera.screen(b), pen, StrokeCap.Round)
    val pen = 1.dp.toPx()
    val base = TennisCourt.half
    val rim = listOf(ground(-6.8f, -13.25f), ground(6.8f, -13.25f), ground(6.8f, 13.25f), ground(-6.8f, 13.25f))
    for (i in rim.indices) {
        val a = rim[i]
        val b = rim[(i + 1) % rim.size]
        drawPath(courtPath(camera, listOf(a, b, b.copy(y = -.20f), a.copy(y = -.20f))), colours.rim)
    }
    drawPath(slab(6.8f, 13.25f), colours.deep)
    drawPath(slab(TennisCourt.halfWidth, base), colours.surface)
    drawPath(slab(TennisCourt.singlesHalfWidth, TennisCourt.service), colours.service)
    drawPath(slab(TennisCourt.halfWidth, base), colours.line, style = Stroke(pen))
    drawPath(slab(TennisCourt.singlesHalfWidth, TennisCourt.service), colours.line, style = Stroke(pen))
    for (side in listOf(-1f, 1f)) {
        line(ground(side * TennisCourt.singlesHalfWidth, -base), ground(side * TennisCourt.singlesHalfWidth, base), colours.line,
            pen)
        line(ground(0f, side * base), ground(0f, side * (base - .16f)), colours.line, pen)
    }
    line(ground(0f, -TennisCourt.service), ground(0f, TennisCourt.service), colours.line, pen)
}

private fun DrawScope.drawPadelFloor(camera: CourtCamera, colours: CourtPalette) {
    fun ground(x: Float, z: Float) = CourtPoint(x, 0f, z)
    fun slab(x: Float, z: Float) = courtPath(camera, listOf(ground(-x, -z), ground(x, -z), ground(x, z), ground(-x, z)))
    fun line(a: CourtPoint, b: CourtPoint, color: Color, pen: Float) =
        drawLine(color, camera.screen(a), camera.screen(b), pen, StrokeCap.Round)
    val pen = 1.dp.toPx()
    val half = PadelCourt.half
    val width = PadelCourt.halfWidth
    val service = PadelCourt.service
    val outer = width + .8f
    val outerHalf = half + .8f
    val rim = listOf(ground(-outer, -outerHalf), ground(outer, -outerHalf), ground(outer, outerHalf), ground(-outer, outerHalf))
    for (i in rim.indices) {
        val a = rim[i]
        val b = rim[(i + 1) % rim.size]
        drawPath(courtPath(camera, listOf(a, b, b.copy(y = -.20f), a.copy(y = -.20f))), colours.rim)
    }
    drawPath(slab(outer, outerHalf), colours.deep)
    drawPath(slab(width, half), colours.surface)
    drawPath(slab(width, service), colours.service)
    drawPath(slab(width, half), colours.line, style = Stroke(pen))
    for (side in listOf(-1f, 1f)) line(ground(-width, side * service), ground(width, side * service), colours.line, pen)
    val centreLine = service + PadelCourt.centreLinePast
    line(ground(0f, -centreLine), ground(0f, centreLine), colours.line, pen)
    val height = PadelCourt.glassHeight
    val glass = colours.glass
    fun panel(points: List<CourtPoint>) {
        drawPath(courtPath(camera, points), glass.copy(alpha = .16f))
        drawPath(courtPath(camera, points), glass.copy(alpha = .55f), style = Stroke(pen))
    }
    for (end in listOf(-1f, 1f)) {
        val z = end * half
        panel(listOf(ground(-width, z), ground(width, z), CourtPoint(width, height, z), CourtPoint(-width, height, z)))
        for (side in listOf(-1f, 1f)) {
            val x = side * width
            for (from in listOf(0f, 2f)) {
                val near = z - end * from
                val far = z - end * (from + 2f)
                panel(listOf(ground(x, near), ground(x, far), CourtPoint(x, height, far), CourtPoint(x, height, near)))
            }
        }
    }
}

private fun DrawScope.drawPickleballFloor(camera: CourtCamera, colours: CourtPalette) {
    fun ground(x: Float, z: Float) = CourtPoint(x, 0f, z)
    fun slab(x: Float, z: Float) = courtPath(camera, listOf(ground(-x, -z), ground(x, -z), ground(x, z), ground(-x, z)))
    fun line(a: CourtPoint, b: CourtPoint) = drawLine(colours.line, camera.screen(a), camera.screen(b), 1.dp.toPx(),
        StrokeCap.Round)
    val pen = 1.dp.toPx()
    val half = PickleballCourt.half
    val width = PickleballCourt.halfWidth
    val kitchen = PickleballCourt.kitchen
    val outer = width + PickleballSideRunOff
    val outerHalf = half + PickleballBackRunOff
    val rim = listOf(ground(-outer, -outerHalf), ground(outer, -outerHalf), ground(outer, outerHalf), ground(-outer, outerHalf))
    for (i in rim.indices) {
        val a = rim[i]
        val b = rim[(i + 1) % rim.size]
        drawPath(courtPath(camera, listOf(a, b, b.copy(y = -.20f), a.copy(y = -.20f))), colours.rim)
    }
    drawPath(slab(outer, outerHalf), colours.deep)
    drawPath(slab(width, half), colours.surface)
    drawPath(slab(width, kitchen), colours.service)
    drawPath(slab(width, half), colours.line, style = Stroke(pen))
    for (side in listOf(-1f, 1f)) {
        line(ground(-width, side * kitchen), ground(width, side * kitchen))
        line(ground(0f, side * kitchen), ground(0f, side * half))
    }
}

private fun DrawScope.drawPickleballNet(camera: CourtCamera, colours: CourtPalette) {
    fun ground(x: Float, z: Float) = CourtPoint(x, 0f, z)
    fun line(a: CourtPoint, b: CourtPoint, color: Color, pen: Float) =
        drawLine(color, camera.screen(a), camera.screen(b), pen, StrokeCap.Round)
    val pen = 1.dp.toPx()
    val reach = PickleballCourt.netReach
    for (side in listOf(-1f, 1f)) {
        val foot = ground(side * reach, 0f)
        val tip = foot.copy(y = PickleballCourt.netPost)
        val mid = CourtPoint(0f, PickleballCourt.netCentre, 0f)
        drawPath(courtPath(camera, listOf(foot, tip, mid, ground(0f, 0f))), Ink.copy(alpha = .56f))
        line(foot, tip, colours.line, 1.5f * pen)
        line(tip, mid, Color.White, 1.3f * pen)
    }
    for (i in -6..6) {
        val x = i * .5f
        line(ground(x, 0f), CourtPoint(x, ShotGeometry.netHeight(x, Sport.Pickleball), 0f), colours.line.copy(alpha = .32f),
            pen * .55f)
    }
}

private fun DrawScope.drawCourtNet(camera: CourtCamera, sport: Sport, colours: CourtPalette) {
    if (sport == Sport.Padel) return drawPadelNet(camera, colours)
    if (sport == Sport.Pickleball) return drawPickleballNet(camera, colours)
    fun ground(x: Float, z: Float) = CourtPoint(x, 0f, z)
    fun line(a: CourtPoint, b: CourtPoint, color: Color, pen: Float) =
        drawLine(color, camera.screen(a), camera.screen(b), pen, StrokeCap.Round)
    val pen = 1.dp.toPx()
    for (side in listOf(-1f, 1f)) {
        val foot = ground(side * TennisCourt.netReach, 0f)
        val tip = foot.copy(y = TennisCourt.netPost)
        val mid = CourtPoint(0f, TennisCourt.netCentre, 0f)
        drawPath(courtPath(camera, listOf(foot, tip, mid, ground(0f, 0f))), Ink.copy(alpha = .56f))
        line(foot, tip, colours.line, 1.5f * pen)
        line(tip, mid, Color.White, 1.3f * pen)
    }
    for (i in -12..12) {
        val x = i * .5f
        line(ground(x, 0f), CourtPoint(x, ShotGeometry.netHeight(x), 0f), colours.line.copy(alpha = .32f), pen * .55f)
    }
}

private fun DrawScope.drawPadelNet(camera: CourtCamera, colours: CourtPalette) {
    fun ground(x: Float, z: Float) = CourtPoint(x, 0f, z)
    fun line(a: CourtPoint, b: CourtPoint, color: Color, pen: Float) =
        drawLine(color, camera.screen(a), camera.screen(b), pen, StrokeCap.Round)
    val pen = 1.dp.toPx()
    val reach = PadelCourt.netReach
    for (side in listOf(-1f, 1f)) {
        val foot = ground(side * reach, 0f)
        val tip = foot.copy(y = PadelCourt.netPost)
        val mid = CourtPoint(0f, PadelCourt.netCentre, 0f)
        drawPath(courtPath(camera, listOf(foot, tip, mid, ground(0f, 0f))), Ink.copy(alpha = .56f))
        line(foot, tip, colours.line, 1.5f * pen)
        line(tip, mid, Color.White, 1.3f * pen)
    }
    for (i in -10..10) {
        val x = i * .5f
        line(ground(x, 0f), CourtPoint(x, ShotGeometry.netHeight(x, Sport.Padel), 0f), colours.line.copy(alpha = .32f), pen * .55f)
    }
}

private fun DrawScope.drawMachineBag(camera: CourtCamera, bag: BagPosition, customBag: CustomBagPosition? = null) {
    val sport = customBag?.sport ?: bag.sport
    // Scale bag down on the smaller pickleball court.
    val scale = if (sport == Sport.Pickleball) .66f else 1f
    val back = ShotGeometry.bagBack
    val pose = ShotGeometry.bagPose(bag, customBag)
    val turn = pose.yaw
    fun corner(x: Float, y: Float, d: Float) = CourtPoint(
        pose.x + (x * cos(turn) + d * sin(turn)).toFloat(), y, pose.z + (d * cos(turn) - x * sin(turn)).toFloat())
    fun ring(y: Float, front: Float) = listOf(corner(-.36f * scale, y, -back), corner(.36f * scale, y, -back),
        corner(.36f * scale, y, front), corner(-.36f * scale, y, front))
    val low = ring(0f, -back + (.52f + back) * scale)
    val high = ring(1.05f * scale, -back + (.12f + back) * scale)
    val faces = List(4) { i ->
        val j = (i + 1) % 4
        listOf(low[i], low[j], high[j], high[i]) to listOf(.28f, .18f, 0f, .10f)[i]
    } + listOf(high to .06f)
    for ((face, shade) in faces.sortedByDescending { it.first.map(camera::depth).average() }) {
        drawPath(courtPath(camera, face), androidx.compose.ui.graphics.lerp(AdvancedRed, Ink, shade))
    }
}

private fun landingDisc(camera: CourtCamera, end: CourtPoint) =
    courtPath(camera, List(40) { i ->
        val a = i * (2 * PI.toFloat() / 40)
        CourtPoint(end.x + ShotGeometry.landingRadius * cos(a), 0f, end.z + ShotGeometry.landingRadius * sin(a))
    })

private fun DrawScope.drawLandingDisc(disc: Path, trace: Color, fillAlpha: Float = .52f, strokeAlpha: Float = 1f) {
    drawPath(disc, trace.copy(alpha = fillAlpha))
    drawPath(disc, trace.copy(alpha = strokeAlpha), style = Stroke(1.8.dp.toPx()))
}

private fun splitAtNet(points: List<CourtPoint>): Pair<List<CourtPoint>, List<CourtPoint>> {
    val split = points.indexOfFirst { it.z >= 0f }
    if (split < 0) return points to emptyList()
    if (split == 0) return emptyList<CourtPoint>() to points
    val a = points[split - 1]
    val b = points[split]
    val dz = b.z - a.z
    if (dz <= 1e-6f || b.z <= 1e-6f) {
        return points.subList(0, split + 1) to points.subList(split, points.size)
    }
    val f = -a.z / dz
    val cross = CourtPoint(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f, 0f)
    return (points.subList(0, split) + cross) to (listOf(cross) + points.subList(split, points.size))
}

private fun DrawScope.drawAimGuide(camera: CourtCamera, points: List<CourtPoint>, trace: Color, alpha: Float = 1f) {
    if (points.size < 2) return
    val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
    drawPath(courtPath(camera, points.map { it.copy(y = .02f) }, false), trace.copy(alpha = .85f * alpha),
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, pathEffect = dash))
}

private fun DrawScope.drawArc(camera: CourtCamera, points: List<CourtPoint>, trace: Color, alpha: Float = 1f) {
    if (points.size < 2) return
    val arc = courtPath(camera, points, false)
    if (alpha > .5f) {
        drawPath(arc, Ink.copy(alpha = .33f * alpha),
            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Round))
    }
    drawPath(arc, trace.copy(alpha = alpha),
        style = Stroke(width = (if (alpha > .5f) 2.6f else 1.8f).dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Round))
}

private fun DrawScope.drawAfterBounce(camera: CourtCamera, bounce: AfterBounce, trace: Color) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
    drawPath(courtPath(camera, bounce.points, false), trace,
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Round, pathEffect = dash))
}

private fun bounceHeightText(bounce: AfterBounce) =
    "Estimated height after bounce: ${String.format(java.util.Locale.US, "%.1f", bounce.top.y)} m"

@Composable
private fun rememberBounceLabel(bounce: AfterBounce?): TextLayoutResult? {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(color = Ink)
    return remember(bounce, style, measurer) { bounce?.let { measurer.measure(bounceHeightText(it), style) } }
}

/** Marks the highest point after the bounce, with its height above the ground. */
private fun DrawScope.drawBounceHeight(camera: CourtCamera, bounce: AfterBounce, label: TextLayoutResult) {
    val top = camera.screen(bounce.top)
    drawLine(Ink.copy(alpha = .6f), camera.screen(bounce.top.copy(y = 0f)), top, 1.dp.toPx())
    drawCircle(Ink, 3.dp.toPx(), top)
    val pad = Offset(6.dp.toPx(), 2.dp.toPx())
    val box = Size(label.size.width + 2 * pad.x, label.size.height + 2 * pad.y)
    val edge = 4.dp.toPx()
    val gap = 10.dp.toPx()
    // Beside the point, on the side with more room, so it doesn't cover the ball and where it lands.
    val left = if (top.x < size.width / 2) top.x + gap else top.x - gap - box.width
    val corner = Offset(left.coerceIn(edge, (size.width - box.width - edge).coerceAtLeast(edge)),
        (top.y - box.height / 2).coerceAtLeast(edge))
    drawRoundRect(Color.White.copy(alpha = .9f), corner, box, CornerRadius(box.height / 2))
    drawText(label, topLeft = corner + pad)
}

private fun samplePath(points: List<CourtPoint>, fraction: Float): CourtPoint {
    if (points.size <= 1) return points.first()
    val scaled = fraction.coerceIn(0f, 1f) * (points.size - 1)
    val index = scaled.toInt().coerceIn(0, points.size - 2)
    val t = scaled - index
    val a = points[index]
    val b = points[index + 1]
    return CourtPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)
}

/** A clearing arc for built-in previews, because low Neo elevations fall short in the [ShotGeometry] model. */
internal fun previewClearingFlight(aim: Float, bag: BagPosition, landingZ: Float, netClearance: Float): ShotFlight {
    val pose = ShotGeometry.bagPose(bag)
    val startZ = pose.z
    val startY = .58f
    val dist = landingZ - startZ
    val slope = tan(pose.yaw + Math.toRadians(aim.toDouble())).toFloat()
    val uNet = (-startZ / dist).coerceIn(.1f, .9f)
    val netX = pose.x + (-startZ) * slope
    val netY = ShotGeometry.netHeight(netX, bag.sport) + netClearance
    val b = (netY - startY * (1f - uNet * uNet)) / (uNet * (1f - uNet))
    val points = List(49) { i ->
        val u = i / 48f
        val d = u * dist
        val y = (startY * (1f - u * u) + b * u * (1f - u)).coerceAtLeast(0f)
        CourtPoint(pose.x + d * slope, y, startZ + d)
    }
    val duration = sqrt(2f * (startY + b).coerceAtLeast(.1f) / 9.81f)
    return ShotFlight(points, netHit = false, duration = duration)
}

/**
 * The 3D court with the estimated flight of each shot. Pass [moveBag] only for a Quick Shot: in a drill the bag
 * belongs to the whole drill.
 */
@Composable
internal fun FlightCourt(speed: Int, angle: Int, aim: Float, spin: Int, bag: BagPosition,
    modifier: Modifier = Modifier, customBag: CustomBagPosition? = null,
    moveBag: ((BagPosition) -> Unit)? = null, label: String? = null, target: Int? = null) {
    val colors = MaterialTheme.colorScheme
    val sport = customBag?.sport ?: bag.sport
    val court = sport.shotCourt()
    val flight = remember(speed, angle, aim, spin, bag, customBag, target) {
        if (target != null) ShotGeometry.flight(Step(target, speed = speed, angle = angle, spin = spin, aim = aim), bag, customBag)
        else ShotGeometry.flight(speed, angle, aim, spin, bag, customBag = customBag)
    }
    var yaw by rememberSaveable { mutableFloatStateOf(DefaultYaw) }
    var tilt by rememberSaveable { mutableFloatStateOf(DefaultTilt) }
    val previewHeight = (LocalConfiguration.current.screenHeightDp * .255f).dp.coerceIn(112.dp, 265.dp)
    val trace = if (flight.stopped || flight.landsShortOfNet) Court.Grey else AdvancedRed
    val miss = missStatus(flight)
    val status = miss ?: label
    val showBounce = LocalFlightAfterBounce.current
    val bounce = remember(flight, sport, showBounce) { if (showBounce) ShotGeometry.afterBounce(flight, sport) else null }
    val bounceLabel = rememberBounceLabel(bounce)
    val cameraFor = rememberCourtCamera(yaw, tilt, listOf(flight), sport, titleClearHeadroom(), listOfNotNull(bounce))
    Box(modifier.fillMaxWidth().background(colors.surfaceContainerLow)) {
        val currentCameraFor by rememberUpdatedState(cameraFor)
        val currentBag by rememberUpdatedState(bag)
        val currentCustom by rememberUpdatedState(customBag)
        val changeBag by rememberUpdatedState(moveBag)
        Canvas(Modifier.fillMaxWidth().height(previewHeight).semantics {
            val shown = status ?: if (flight.modelled) "Estimated flight" else "Aim without a flight estimate"
            contentDescription = listOfNotNull("Rotatable ${sport.label.lowercase()} court, $shown, aim ${levelText(aim, " degrees")}",
                bounce?.let(::bounceHeightText)).joinToString(", ")
            customActions = listOf(
                CustomAccessibilityAction("Rotate left") { yaw -= .3f; true },
                CustomAccessibilityAction("Rotate right") { yaw += .3f; true },
                CustomAccessibilityAction("Overhead view") { yaw = 0f; tilt = 1.54f; true },
                CustomAccessibilityAction("Starting view") { yaw = DefaultYaw; tilt = DefaultTilt; true })
        }.pointerInput(Unit) {
            var dragBag = false
            var grabOffset = Offset.Zero
            var camera: CourtCamera? = null
            detectDragGestures(onDragStart = { touch ->
                val view = currentCameraFor(Size(size.width.toFloat(), size.height.toFloat()))
                camera = view
                val pose = ShotGeometry.bagPose(currentBag, currentCustom)
                val marker = view.screen(CourtPoint(pose.x, .45f, pose.z))
                grabOffset = marker - touch
                dragBag = changeBag != null && currentCustom == null && grabOffset.getDistance() < 24.dp.toPx()
            }) { change, delta ->
                change.consume()
                if (dragBag) {
                    val view = camera ?: return@detectDragGestures
                    val closest = currentBag.sport.bagPositions.minBy { position ->
                        val pose = ShotGeometry.bagPose(position)
                        (view.screen(CourtPoint(pose.x, .45f, pose.z)) - change.position - grabOffset).getDistanceSquared()
                    }
                    if (closest != currentBag) changeBag?.invoke(closest)
                } else {
                    yaw = (yaw + delta.x / size.width * 4f) % (2 * PI.toFloat())
                    tilt = (tilt + delta.y / size.height * 1.7f).coerceIn(.22f, 1.54f)
                }
            }
        }) {
            val camera = cameraFor(size)
            drawCourtFloor(camera, sport, court)
            if (flight.modelled) drawPath(courtPath(camera, flight.points.map { it.copy(y = 0f) }, false),
                Ink.copy(alpha = .26f), style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round))
            val end = flight.points.last()
            when {
                !flight.modelled -> flight.target?.let { drawLandingDisc(landingDisc(camera, it), trace, .3f) }
                !flight.stopped -> drawLandingDisc(landingDisc(camera, end), trace)
            }
            val (near, far) = splitAtNet(flight.points)
            val bagNear = ShotGeometry.bagPose(bag, customBag).z <= 0f
            fun half(points: List<CourtPoint>, hasBag: Boolean) {
                if (flight.modelled) drawArc(camera, points, trace) else drawAimGuide(camera, points, trace)
                if (bounce != null && (end.z < 0f) == (points === near)) drawAfterBounce(camera, bounce, trace)
                if (hasBag) drawMachineBag(camera, bag, customBag)
            }
            if (cos(yaw) >= 0f) {
                half(far, !bagNear); drawCourtNet(camera, sport, court); half(near, bagNear)
            } else {
                half(near, bagNear); drawCourtNet(camera, sport, court); half(far, !bagNear)
            }
            if (flight.stopped) drawCircle(trace, 3.dp.toPx(), camera.screen(end))
            if (bounce != null && bounceLabel != null) drawBounceHeight(camera, bounce, bounceLabel)
        }
    }
}

@Composable
internal fun CustomBagPreviewCourt(bag: BagPosition, customBag: CustomBagPosition? = null, modifier: Modifier = Modifier) {
    val sport = customBag?.sport ?: bag.sport
    val court = sport.shotCourt()
    var yaw by rememberSaveable { mutableFloatStateOf(DefaultYaw) }
    var tilt by rememberSaveable { mutableFloatStateOf(.56f) }
    val pose = ShotGeometry.bagPose(bag, customBag)
    val guideLength = when (sport) {
        Sport.Tennis -> 15f
        Sport.Padel -> 13f
        Sport.Pickleball -> 9f
    }
    val guideEnd = CourtPoint(
        pose.x + (guideLength * sin(pose.yaw)).toFloat(),
        .02f,
        pose.z + (guideLength * cos(pose.yaw)).toFloat()
    )
    Box(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Canvas(Modifier.fillMaxWidth().height(210.dp).pointerInput(Unit) {
            detectDragGestures { change, delta ->
                change.consume()
                yaw = (yaw + delta.x / size.width * 4f) % (2 * PI.toFloat())
                tilt = (tilt + delta.y / size.height * 1.7f).coerceIn(.22f, 1.54f)
            }
        }) {
            val camera = CourtCamera(size, CourtProjection(yaw, tilt, emptyList(), sport))
            drawCourtFloor(camera, sport, court)
            val startPt = CourtPoint(pose.x, .02f, pose.z)
            drawLine(AdvancedRed.copy(alpha = .75f), camera.screen(startPt), camera.screen(guideEnd),
                strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(AdvancedRed, 4.dp.toPx(), camera.screen(guideEnd))
            val bagNear = pose.z <= 0f
            if (cos(yaw) >= 0f) {
                if (!bagNear) drawMachineBag(camera, bag, customBag)
                drawCourtNet(camera, sport, court)
                if (bagNear) drawMachineBag(camera, bag, customBag)
            } else {
                if (bagNear) drawMachineBag(camera, bag, customBag)
                drawCourtNet(camera, sport, court)
                if (!bagNear) drawMachineBag(camera, bag, customBag)
            }
        }
    }
}

/**
 * [next] picks the shot after the one shown, for a pattern without a fixed order. Otherwise the shots play in turn.
 * [belowTitle] is for a view right under a screen title, which padel's glass must not cover at enlarged text.
 */
@Composable
internal fun PresetFlightCourt(shots: List<PreviewShot>, bag: BagPosition, modifier: Modifier = Modifier,
    customBag: CustomBagPosition? = null, compactHeight: Boolean = false, horizontalOnly: Boolean = false,
    next: ((Int) -> Int)? = null, onShot: ((PreviewShot) -> Unit)? = null,
    header: (@Composable (PreviewShot) -> Unit)? = null, shape: Shape = RectangleShape, noteDrill: Drill? = null,
    belowTitle: Boolean = false) {
    if (shots.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val sport = customBag?.sport ?: bag.sport
    val court = sport.shotCourt()
    val startYaw = DefaultYaw
    val startTilt = DefaultTilt
    var yaw by rememberSaveable(horizontalOnly) { mutableFloatStateOf(startYaw) }
    var tilt by rememberSaveable(horizontalOnly) { mutableFloatStateOf(startTilt) }
    val previewHeight = if (compactHeight) (LocalConfiguration.current.screenHeightDp * .255f).dp.coerceIn(112.dp, 265.dp)
        else (LocalConfiguration.current.screenHeightDp * .28f).dp.coerceIn(148.dp, 285.dp)
    var index by remember(shots) { mutableIntStateOf(0) }
    val elapsedMs = remember(shots) { Animatable(0f) }
    val playbackSpeed = LocalPreviewSpeed.current.multiplier
    val pulseMs = if (shots.size > 1) MultiPulseMs else SinglePulseMs
    val choose by rememberUpdatedState(next)
    val showBounce = LocalFlightAfterBounce.current
    val bounces = remember(shots, sport, showBounce) {
        if (showBounce) shots.map { ShotGeometry.afterBounce(it.flight, sport) } else shots.map { null }
    }
    fun bounceMs(shot: Int) = bounces[shot]?.let { flightDurationMs(it.duration, playbackSpeed) } ?: 0
    LaunchedEffect(shots, playbackSpeed, bounces) {
        index = 0
        while (true) {
            val totalMs = LeadInMs + flightDurationMs(shots[index].flight.duration, playbackSpeed) + bounceMs(index) + pulseMs
            elapsedMs.snapTo(0f)
            elapsedMs.animateTo(totalMs.toFloat(), tween(totalMs, easing = LinearEasing))
            val nextIndex = choose?.invoke(index)?.takeIf { it in shots.indices } ?: ((index + 1) % shots.size)
            elapsedMs.snapTo(0f)
            index = nextIndex
        }
    }
    val active = shots[index]
    val shotStarted by rememberUpdatedState(onShot)
    LaunchedEffect(shots, index) { shotStarted?.invoke(shots[index]) }
    val activeTrace = if (active.flight.stopped || active.flight.landsShortOfNet) Court.Grey else AdvancedRed
    val status = missStatus(active.flight)
    // A sweep shares its return paths.
    val uniqueGhosts = remember(shots) { shots.distinctBy { it.flight } }
    val allFlights = remember(uniqueGhosts) { uniqueGhosts.map { it.flight } }
    val headroom = if (horizontalOnly) InlineHeadroom else if (belowTitle) titleClearHeadroom() else 0f
    val shownBounces = remember(bounces) { bounces.filterNotNull().distinct() }
    val cameraFor = rememberCourtCamera(yaw, tilt, allFlights, sport, headroom, shownBounces)
    val bounce = bounces[index]
    val bounceLabel = rememberBounceLabel(bounce)

    Column(modifier.fillMaxWidth().height(previewHeight)) {
        header?.invoke(active)
        // Not clipped: padel's near glass rises past the top of the view, as in the editors.
        Box(Modifier.fillMaxSize().background(colors.surfaceContainerLow, shape)) {
            Spacer(Modifier.matchParentSize().semantics {
                contentDescription = listOfNotNull("Animated 3D court preview", active.label, status,
                    bounce?.let(::bounceHeightText)).joinToString(", ")
                customActions = listOf(
                    CustomAccessibilityAction("Rotate left") { yaw -= .3f; true },
                    CustomAccessibilityAction("Rotate right") { yaw += .3f; true },
                    CustomAccessibilityAction("Overhead view") { yaw = 0f; tilt = OverheadTilt; true },
                    CustomAccessibilityAction("Starting view") { yaw = startYaw; tilt = startTilt; true })
            }.pointerInput(horizontalOnly) {
                if (horizontalOnly) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        yaw = (yaw + dragAmount / size.width * 4f) % (2 * PI.toFloat())
                    }
                } else {
                    detectDragGestures { change, delta ->
                        change.consume()
                        yaw = (yaw + delta.x / size.width * 4f) % (2 * PI.toFloat())
                        tilt = (tilt + delta.y / size.height * 1.7f).coerceIn(.22f, 1.54f)
                    }
                }
            }.graphicsLayer().drawWithCache {
                // On its own layer, so each frame redraws only the court.
                val camera = cameraFor(size)
                val end = active.flight.points.last()
                val landing = (if (active.flight.modelled) end.takeIf { !active.flight.stopped } else active.flight.target)
                    ?.let { landingDisc(camera, it) }
                val ghosts = uniqueGhosts.filter { it.flight != active.flight }
                val floor = obtainGraphicsLayer().apply {
                    record {
                        drawCourtFloor(camera, sport, court)
                        for (ghost in ghosts) {
                            val spot = if (ghost.flight.modelled) ghost.flight.points.last().takeIf { !ghost.flight.stopped }
                                else ghost.flight.target
                            if (spot == null) continue
                            val trace = if (ghost.flight.landsShortOfNet) Court.Grey else AdvancedRed
                            drawLandingDisc(landingDisc(camera, spot), trace, .14f, .32f)
                        }
                        if (active.flight.modelled) {
                            drawPath(courtPath(camera, active.flight.points.map { it.copy(y = 0f) }, false),
                                Ink.copy(alpha = .24f), style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round))
                        }
                    }
                }
                val bagNear = ShotGeometry.bagPose(bag, customBag).z <= 0f
                fun DrawScope.drawHalf(flight: ShotFlight, near: Boolean, trace: Color, alpha: Float) {
                    val (nearPts, farPts) = splitAtNet(flight.points)
                    if (flight.modelled) drawArc(camera, if (near) nearPts else farPts, trace, alpha)
                    else drawAimGuide(camera, if (near) nearPts else farPts, trace, alpha)
                }
                val backIsNear = cos(yaw) < 0f
                fun half(near: Boolean) = obtainGraphicsLayer().apply {
                    record {
                        if (near != backIsNear) drawCourtNet(camera, sport, court)
                        for (ghost in ghosts) {
                            val trace = if (ghost.flight.stopped || ghost.flight.landsShortOfNet) Court.Grey else AdvancedRed
                            drawHalf(ghost.flight, near, trace, .22f)
                        }
                        drawHalf(active.flight, near, activeTrace, 1f)
                        if (bounce != null && (end.z < 0f) == near) drawAfterBounce(camera, bounce, activeTrace)
                        if (bagNear == near) drawMachineBag(camera, bag, customBag)
                    }
                }
                // The ball passes behind the net, then in front of it, as it crosses the court.
                val back = half(backIsNear)
                val front = half(!backIsNear)
                val flightMs = flightDurationMs(active.flight.duration, playbackSpeed).toFloat()
                val launchEndMs = LeadInMs + flightMs
                val bounceMs = bounceMs(index).toFloat()
                fun DrawScope.drawBall(ball: CourtPoint) {
                    val pos = camera.screen(ball)
                    val scale = camera.perspective(ball).coerceIn(.65f, 1.5f)
                    val radius = 4.8.dp.toPx() * scale
                    drawCircle(Court.Ball, radius, pos)
                    drawCircle(Ink, radius, pos, style = Stroke(1.2.dp.toPx() * scale.coerceIn(.8f, 1.25f)))
                }
                onDrawBehind {
                    val t = elapsedMs.value
                    val ball = when {
                        active.flight.modelled && t in LeadInMs.toFloat()..launchEndMs ->
                            samplePath(active.flight.points, (t - LeadInMs) / flightMs)
                        bounce != null && t > launchEndMs && t <= launchEndMs + bounceMs ->
                            samplePath(bounce.points, (t - launchEndMs) / bounceMs)
                        else -> null
                    }
                    val ballBehind = ball != null && (ball.z <= 0f) == backIsNear
                    drawLayer(floor)
                    if (landing != null) {
                        val pulse = if (t > launchEndMs) (1f - (t - launchEndMs) / pulseMs).coerceIn(0f, 1f) else 0f
                        drawLandingDisc(landing, activeTrace, .42f + .26f * pulse)
                    }
                    if (ball != null) {
                        val ground = ball.copy(y = 0f)
                        val shadowScale = camera.perspective(ground).coerceIn(.65f, 1.5f)
                        val shadowAlpha = .34f / (1f + ball.y * .15f)
                        drawCircle(Ink.copy(alpha = shadowAlpha), 3.6.dp.toPx() * shadowScale, camera.screen(ground))
                    }
                    drawLayer(back)
                    if (ball != null && ballBehind) drawBall(ball)
                    drawLayer(front)
                    if (ball != null && !ballBehind) drawBall(ball)
                    if (active.flight.stopped) drawCircle(activeTrace, 3.dp.toPx(), camera.screen(end))
                    if (bounce != null && bounceLabel != null) drawBounceHeight(camera, bounce, bounceLabel)
                }
            })
            val annotated = noteDrill?.takeIf { it.note.isNotBlank() }
            if (annotated != null) {
                DrillNoteButton(annotated.name.ifBlank { "Untitled drill" }, annotated.note,
                    Modifier.align(Alignment.TopEnd).padding(8.dp), floating = true)
            }
        }
    }
}

// The grey trace shows a miss on screen; this text is for screen readers.
private fun missStatus(flight: ShotFlight) = when {
    flight.netHit -> "Estimated net hit"
    flight.wallHit -> "Estimated wall hit"
    flight.landsShortOfNet -> "Short of net"
    else -> null
}

