package y1.advanced.app.ui.drill

import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.CustomBagPosition
import y1.advanced.app.data.Sport
import y1.advanced.app.geometry.CourtPoint
import y1.advanced.app.geometry.PadelCourt
import y1.advanced.app.geometry.ShotFlight
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.Court
import y1.advanced.app.ui.theme.CourtPalette
import y1.advanced.app.ui.theme.Ink
import y1.advanced.app.ui.theme.shotCourt
import androidx.compose.animation.core.Animatable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.*

// Seen from behind the receiving baseline, a little to the left, looking toward the bag.
private const val DefaultYaw = -2.90f
private const val DefaultTilt = .35f

private const val OverheadTilt = 1.54f

// Metres of padel glass that the small card preview fits in.
private const val InlineHeadroom = 1.6f

private val courtCorners = listOf(-1f, 1f).flatMap { x ->
    listOf(-1f, 1f).map { z -> CourtPoint(x * 6.8f, 0f, z * 13.25f) }
}
private val padelCorners = listOf(-1f, 1f).flatMap { x ->
    listOf(-1f, 1f).map { z -> CourtPoint(x * (PadelCourt.halfWidth + .8f), 0f, z * (PadelCourt.half + .8f)) }
}
private fun corners(sport: Sport) = if (sport == Sport.Padel) padelCorners else courtCorners

internal data class PreviewShot(val flight: ShotFlight, val aim: Float, val label: String? = null,
    val visit: PreviewVisit? = null)

/** [headroom] is the height in metres that the view fits, for padel's walls. */
internal class CourtCamera(size: Size, yaw: Float, tilt: Float, flights: List<ShotFlight>, sport: Sport = Sport.Tennis,
    headroom: Float = 0f) {
    constructor(size: Size, yaw: Float, tilt: Float, flight: ShotFlight, sport: Sport = Sport.Tennis) :
        this(size, yaw, tilt, listOf(flight), sport)
    private val sinY = sin(yaw)
    private val cosY = cos(yaw)
    private val sinT = sin(tilt)
    private val cosT = cos(tilt)
    // Positive depth points away from the camera. Fit the court after the perspective divide. Court x is negated, so
    // negative aim is on the left seen from the receiving end.
    private fun plane(p: CourtPoint): Offset {
        val cameraDistance = 36f
        val perspective = cameraDistance / (cameraDistance + depth(p)).coerceAtLeast(1f)
        return Offset(-p.x * cosY - p.z * sinY,
            -(-p.x * sinY + p.z * cosY) * sinT - p.y * cosT) * perspective
    }
    fun depth(p: CourtPoint) = (-p.x * sinY + p.z * cosY) * cosT - p.y * sinT
    private val walls = if (sport == Sport.Padel && headroom > 0f) listOf(-1f, 1f).flatMap { x ->
        listOf(-1f, 1f).map { z -> CourtPoint(x * PadelCourt.halfWidth, headroom, z * PadelCourt.half) }
    } else emptyList()
    private val bounds = (corners(sport) + walls + flights.flatMap { it.points }).map(::plane)
    private val left = bounds.minOf { it.x }
    private val right = bounds.maxOf { it.x }
    private val top = bounds.minOf { it.y }
    private val bottom = bounds.maxOf { it.y }
    private val scale = min(size.width / (right-left+1.5f), size.height / (bottom-top+1.6f))
    private val origin = Offset(size.width / 2 - (left+right)*scale/2, size.height/2 - (top+bottom)*scale/2)
    fun screen(p: CourtPoint) = origin + plane(p) * scale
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

private fun DrawScope.drawCourtNet(camera: CourtCamera, sport: Sport, colours: CourtPalette) {
    if (sport == Sport.Padel) return drawPadelNet(camera, colours)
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
    val pose = ShotGeometry.bagPose(bag, customBag)
    val turn = pose.yaw
    fun corner(x: Float, y: Float, d: Float) = CourtPoint(
        pose.x + (x * cos(turn) + d * sin(turn)).toFloat(), y, pose.z + (d * cos(turn) - x * sin(turn)).toFloat())
    fun ring(y: Float, front: Float) = listOf(corner(-.36f, y, -ShotGeometry.bagBack), corner(.36f, y, -ShotGeometry.bagBack),
        corner(.36f, y, front), corner(-.36f, y, front))
    val low = ring(0f, .52f)
    val high = ring(1.05f, .12f)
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

private fun DrawScope.drawArc(camera: CourtCamera, points: List<CourtPoint>, trace: Color, alpha: Float = 1f) {
    if (points.size < 2) return
    val arc = courtPath(camera, points, false)
    if (alpha > .5f) {
        drawPath(arc, Ink.copy(alpha = .33f * alpha), style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round))
    }
    drawPath(arc, trace.copy(alpha = alpha), style = Stroke(width = (if (alpha > .5f) 2.6f else 1.8f).dp.toPx(), cap = StrokeCap.Round))
}

private fun sampleFlight(flight: ShotFlight, fraction: Float): CourtPoint {
    val points = flight.points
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
    return ShotFlight(points, netHit = false)
}

/**
 * The 3D court with the estimated flight of each shot. Pass [moveBag] only for a Quick Shot: in a drill the bag
 * belongs to the whole drill.
 */
@Composable
internal fun FlightCourt(speed: Int, angle: Int, aim: Float, spin: Int, bag: BagPosition,
    modifier: Modifier = Modifier, customBag: CustomBagPosition? = null,
    moveBag: ((BagPosition) -> Unit)? = null, label: String? = null) {
    val colors = MaterialTheme.colorScheme
    val sport = customBag?.sport ?: bag.sport
    val court = sport.shotCourt()
    val flight = remember(speed, angle, aim, spin, bag, customBag) {
        ShotGeometry.flight(speed, angle, aim, spin, bag, customBag = customBag)
    }
    var yaw by rememberSaveable { mutableFloatStateOf(DefaultYaw) }
    var tilt by rememberSaveable { mutableFloatStateOf(DefaultTilt) }
    val previewHeight = (LocalConfiguration.current.screenHeightDp * .255f).dp.coerceIn(112.dp, 265.dp)
    val trace = if (flight.stopped || flight.landsShortOfNet) Court.Grey else AdvancedRed
    val miss = missStatus(flight)
    val status = miss ?: label
    Box(modifier.fillMaxWidth().background(colors.surfaceContainerLow)) {
        val currentFlight by rememberUpdatedState(flight)
        val currentBag by rememberUpdatedState(bag)
        val currentCustom by rememberUpdatedState(customBag)
        val changeBag by rememberUpdatedState(moveBag)
        Canvas(Modifier.fillMaxWidth().height(previewHeight).semantics {
            contentDescription = "Rotatable ${sport.label.lowercase()} court, ${status ?: "Estimated flight"}, aim ${levelText(aim, " degrees")}"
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
                val activeSport = currentCustom?.sport ?: currentBag.sport
                val view = CourtCamera(Size(size.width.toFloat(), size.height.toFloat()), yaw, tilt, currentFlight, activeSport)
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
            val camera = CourtCamera(size, yaw, tilt, flight, sport)
            drawCourtFloor(camera, sport, court)
            drawPath(courtPath(camera, flight.points.map { it.copy(y = 0f) }, false), Ink.copy(alpha = .26f),
                style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round))
            val end = flight.points.last()
            if (!flight.stopped) drawLandingDisc(landingDisc(camera, end), trace)
            val split = flight.points.indexOfFirst { it.z >= 0f }
            val near = if (split < 0) flight.points else flight.points.take(split + 1)
            val far = if (split < 0) emptyList() else flight.points.drop(split)
            val bagNear = ShotGeometry.bagPose(bag, customBag).z <= 0f
            fun half(points: List<CourtPoint>, hasBag: Boolean) {
                drawArc(camera, points, trace)
                if (hasBag) drawMachineBag(camera, bag, customBag)
            }
            if (cos(yaw) >= 0f) {
                half(far, !bagNear); drawCourtNet(camera, sport, court); half(near, bagNear)
            } else {
                half(near, bagNear); drawCourtNet(camera, sport, court); half(far, !bagNear)
            }
            if (flight.stopped) drawCircle(trace, 3.dp.toPx(), camera.screen(end))
        }
        Box(Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 12.dp)) {
            if (miss != null) MissStatus(miss)
            else label?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant) }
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
    val guideLength = if (sport == Sport.Padel) 13f else 15f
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
            val camera = CourtCamera(size, yaw, tilt, emptyList(), sport)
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

/** [next] picks the shot after the one shown, for a pattern without a fixed order. Otherwise the shots play in turn. */
@Composable
internal fun PresetFlightCourt(shots: List<PreviewShot>, bag: BagPosition, modifier: Modifier = Modifier,
    customBag: CustomBagPosition? = null, compactHeight: Boolean = false, horizontalOnly: Boolean = false,
    next: ((Int) -> Int)? = null, onShot: ((PreviewShot) -> Unit)? = null,
    header: (@Composable (PreviewShot) -> Unit)? = null, shape: Shape = RectangleShape) {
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
    val phase = remember(shots) { Animatable(0f) }
    val cycleMs = if (shots.size > 1) 1450 else 1700
    val choose by rememberUpdatedState(next)
    LaunchedEffect(shots) {
        index = 0
        while (true) {
            phase.snapTo(0f)
            phase.animateTo(1f, tween(cycleMs, easing = LinearEasing))
            index = choose?.invoke(index)?.takeIf { it in shots.indices } ?: ((index + 1) % shots.size)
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

    Column(modifier.fillMaxWidth().height(previewHeight)) {
        header?.invoke(active)
        // Not clipped: padel's near glass rises past the top of the view, as in the editors.
        Box(Modifier.fillMaxSize().background(colors.surfaceContainerLow, shape)) {
            Spacer(Modifier.matchParentSize().semantics {
                contentDescription = listOfNotNull("Animated 3D court preview", active.label, status).joinToString(", ")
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
                val camera = CourtCamera(size, yaw, tilt, allFlights, sport, if (horizontalOnly) InlineHeadroom else 0f)
                val end = active.flight.points.last()
                val landing = if (active.flight.stopped) null else landingDisc(camera, end)
                val ghosts = uniqueGhosts.filter { it.flight != active.flight }
                val floor = obtainGraphicsLayer().apply {
                    record {
                        drawCourtFloor(camera, sport, court)
                        for (ghost in ghosts) {
                            if (ghost.flight.stopped) continue
                            val trace = if (ghost.flight.landsShortOfNet) Court.Grey else AdvancedRed
                            drawLandingDisc(landingDisc(camera, ghost.flight.points.last()), trace, .14f, .32f)
                        }
                        drawPath(courtPath(camera, active.flight.points.map { it.copy(y = 0f) }, false), Ink.copy(alpha = .24f),
                            style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
                val bagNear = ShotGeometry.bagPose(bag, customBag).z <= 0f
                fun DrawScope.drawHalf(flight: ShotFlight, near: Boolean, trace: Color, alpha: Float) {
                    val split = flight.points.indexOfFirst { it.z >= 0f }
                    val points = when {
                        split < 0 -> if (near) flight.points else emptyList()
                        near -> flight.points.subList(0, split + 1)
                        else -> flight.points.subList(split, flight.points.size)
                    }
                    drawArc(camera, points, trace, alpha)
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
                        if (bagNear == near) drawMachineBag(camera, bag, customBag)
                    }
                }
                // The ball passes behind the net, then in front of it, as it crosses the court.
                val back = half(backIsNear)
                val front = half(!backIsNear)
                fun DrawScope.drawBall(ball: CourtPoint) {
                    val pos = camera.screen(ball)
                    drawCircle(Court.Ball, 4.8.dp.toPx(), pos)
                    drawCircle(Ink, 4.8.dp.toPx(), pos, style = Stroke(1.2.dp.toPx()))
                }
                onDrawBehind {
                    val p = phase.value
                    val ball = if (p in .16f..0.78f) sampleFlight(active.flight, (p - .16f) / .62f) else null
                    val ballBehind = ball != null && (ball.z <= 0f) == backIsNear
                    drawLayer(floor)
                    if (landing != null) {
                        val pulse = if (p > .78f) 1f - ((p - .78f) / .22f) else 0f
                        drawLandingDisc(landing, activeTrace, .42f + .26f * pulse)
                    }
                    if (ball != null) drawCircle(Ink.copy(alpha = .32f), 3.6.dp.toPx(), camera.screen(ball.copy(y = 0f)))
                    drawLayer(back)
                    if (ball != null && ballBehind) drawBall(ball)
                    drawLayer(front)
                    if (ball != null && !ballBehind) drawBall(ball)
                    if (active.flight.stopped) drawCircle(activeTrace, 3.dp.toPx(), camera.screen(end))
                }
            })
            Column(Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 12.dp), horizontalAlignment = Alignment.End) {
                active.label?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant) }
                status?.let { MissStatus(it) }
            }
        }
    }
}

private fun missStatus(flight: ShotFlight) = when {
    flight.netHit -> "Estimated net hit"
    flight.wallHit -> "Estimated wall hit"
    flight.landsShortOfNet -> "Short of net"
    else -> null
}

@Composable
private fun MissStatus(text: String) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.background(colors.errorContainer, CircleShape).padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Warning, null, Modifier.size(16.dp), tint = colors.onErrorContainer)
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.titleSmall, color = colors.onErrorContainer)
    }
}
