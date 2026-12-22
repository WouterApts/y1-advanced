package y1.advanced.app.ui.home

import y1.advanced.app.ui.theme.easedHorizontalGradient
import y1.advanced.app.ui.theme.easedLinearGradient
import y1.advanced.app.ui.theme.easedRadialGradient
import y1.advanced.app.ui.theme.easedVerticalGradient
import y1.advanced.app.R
import y1.advanced.app.data.Sport
import y1.advanced.app.geometry.PadelCourt
import y1.advanced.app.geometry.PickleballCourt
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.ui.components.SceneCamera
import y1.advanced.app.ui.components.ScenePoint
import y1.advanced.app.ui.components.sceneRect
import y1.advanced.app.ui.components.sceneWall
import y1.advanced.app.ui.theme.glassRim
import y1.advanced.app.ui.theme.glassVeil
import y1.advanced.app.ui.theme.homeCourt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

private const val LineScale = 2f
// Both courts are seen from the same place, with the bag beside the centre mark.
private val Eye = ScenePoint(4.5f, -6.5f, 3f)
private val BagFoot = ScenePoint(1.6f, .45f)
/** A multiple of the bag's drawn height. */
private const val Focal = 2.5f
/** Stops as (share of the width, haze alpha). */
private val LeftHaze = listOf(0f to .5f, .22f to .2f, .42f to 0f)
/** The glass edges' alpha, as a share of the line colour's. */
private const val GlassRim = .9f

/**
 * Lengths are measured to the outer edges of the lines. Lines are drawn [LineScale] times their real width, growing
 * inwards, so they show at this size.
 */
private class CourtScene(val surface: List<ScenePoint>, val lines: List<List<ScenePoint>>,
    /** Metres from the near end over which the court fades into haze. */
    val fade: ClosedFloatingPointRange<Float>,
    val walls: List<List<ScenePoint>> = emptyList(),
    val zones: List<List<ScenePoint>> = emptyList())

private val TennisScene = run {
    val length = 2 * TennisCourt.half; val net = TennisCourt.half; val doubles = TennisCourt.halfWidth
    val singles = TennisCourt.singlesHalfWidth; val service = TennisCourt.service
    val w = .05f * LineScale; val base = .10f * LineScale; val mark = .10f * LineScale
    CourtScene(
        surface = sceneRect(-doubles, 0f, doubles, length),
        lines = listOf(
            sceneRect(-doubles, 0f, doubles, base), sceneRect(-doubles, length - base, doubles, length),
            sceneRect(-doubles, 0f, -doubles + w, length), sceneRect(doubles - w, 0f, doubles, length),
            sceneRect(-singles, 0f, -singles + w, length), sceneRect(singles - w, 0f, singles, length),
            sceneRect(-singles, net - service, singles, net - service + w),
            sceneRect(-singles, net + service - w, singles, net + service),
            sceneRect(-w / 2, net - service + w, w / 2, net + service - w),
            sceneRect(-w / 2, base, w / 2, base + mark), sceneRect(-w / 2, length - base - mark, w / 2, length - base)),
        fade = 5f..11f)
}

private val PadelScene = run {
    val half = PadelCourt.half; val side = PadelCourt.halfWidth; val service = PadelCourt.service
    val length = 2 * half; val w = .05f * LineScale
    val glass = PadelCourt.glassHeight
    // The side glass at each end, in two panels. The back glass is behind the camera or lost in the haze.
    val walls = listOf(0f, length).flatMap { end ->
        val dir = if (end == 0f) 1f else -1f
        listOf(-side, side).flatMap { x ->
            listOf(sceneWall(x, end, x, end + 2 * dir, glass), sceneWall(x, end + 2 * dir, x, end + 4 * dir, glass))
        }
    }
    CourtScene(
        surface = sceneRect(-side, 0f, side, length),
        lines = listOf(
            sceneRect(-side, half - service, side, half - service + w),
            sceneRect(-side, half + service - w, side, half + service),
            sceneRect(-w / 2, half - service - PadelCourt.centreLinePast, w / 2, half + service + PadelCourt.centreLinePast),
            sceneRect(-side, 0f, side, .05f), sceneRect(-side, length - .05f, side, length)),
        fade = 5f..10f, walls = walls)
}

private val PickleballScene = run {
    val scale = 1.16f
    val shift = .58f
    val half = PickleballCourt.half * scale; val side = PickleballCourt.halfWidth * scale
    val kitchen = PickleballCourt.kitchen * scale
    val length = 2 * half; val w = .05f * LineScale
    val left = -side + shift; val right = side + shift
    CourtScene(
        surface = sceneRect(left, 0f, right, length),
        lines = listOf(
            sceneRect(left, 0f, right, w), sceneRect(left, length - w, right, length),
            sceneRect(left, 0f, left + w, length), sceneRect(right - w, 0f, right, length),
            sceneRect(left, half - kitchen, right, half - kitchen + w),
            sceneRect(left, half + kitchen - w, right, half + kitchen),
            sceneRect(shift - w / 2, 0f, shift + w / 2, half - kitchen),
            sceneRect(shift - w / 2, half + kitchen, shift + w / 2, length)),
        fade = 5f..10f,
        zones = listOf(sceneRect(left, half - kitchen, right, half + kitchen)))
}

/** A layer, so frosted glass above it can show the court blurred. */
internal class CourtBackdrop(val layer: GraphicsLayer) {
    var coordinates: LayoutCoordinates? = null
}

@Composable
internal fun rememberCourtBackdrop(): CourtBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { CourtBackdrop(layer) }
}

/** The tennis or padel court behind the machine on Home, drawn in perspective. */
@Composable
internal fun HomeCourt(backdrop: CourtBackdrop, sport: Sport, foot: Offset, bagHeight: Float, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val palette = colors.homeCourt(sport)
    val light = colors.background.luminance() > .5f
    val scene = when (sport) {
        Sport.Tennis -> TennisScene
        Sport.Padel -> PadelScene
        Sport.Pickleball -> PickleballScene
    }
    val grainTile = ImageBitmap.imageResource(R.drawable.court_grain)
    Spacer(modifier
        .onGloballyPositioned { backdrop.coordinates = it }
        .drawWithCache {
            val camera = SceneCamera(Eye, BagFoot, Focal * bagHeight, foot)
            val surface = camera.path(scene.surface)
            val zones = scene.zones.mapNotNull(camera::path)
            val lines = scene.lines.mapNotNull(camera::path)
            val walls = scene.walls.mapNotNull { wall ->
                val clear = 1f - depthFade(wall.map { it.y }.average().toFloat(), scene.fade)
                camera.path(wall)?.takeIf { clear > .02f }?.let { it to clear }
            }
            // Drawn without anti-aliasing, so neighbouring strips meet without gaps.
            val fadeStrips = scene.fade.let { range ->
                val steps = 28
                val step = (range.endInclusive - range.start) / steps
                (0..steps).mapNotNull { i ->
                    val near = range.start + i * step
                    val far = if (i == steps) 400f else near + step
                    val alpha = if (i == steps) 1f else depthFade(near + step / 2, range)
                    camera.path(sceneRect(-400f, near, 400f, far))?.let { it.asAndroidPath() to alpha }
                }
            }
            val stripPaint = android.graphics.Paint().apply { isAntiAlias = false }
            val grain = ShaderBrush(ImageShader(grainTile, TileMode.Repeated, TileMode.Repeated))
            val leftHaze = LeftHaze.map { (at, alpha) -> at to palette.haze.copy(alpha = alpha) }.toTypedArray()
            // Convert dp here. Reading the density inside record {} recurses until the stack overflows.
            val shadowTop = 6.dp.toPx()
            val wallRim = Stroke(1.5f.dp.toPx())
            val slant = BottomSlant.toPx()
            val feather = BottomFeather.toPx()
            val edgeMid = Offset(size.width / 2, size.height - slant / 2)
            val normal = Offset(-slant, size.width).let { it / hypot(it.x, it.y) }
            val fade = Brush.easedLinearGradient(listOf(Color.Black, Color.Transparent),
                start = edgeMid - normal * feather, end = edgeMid)
            backdrop.layer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
            // Recorded when the cache rebuilds, not each time Home redraws.
            backdrop.layer.record {
                drawRect(palette.surround)
                surface?.let { drawPath(it, palette.court) }
                zones.forEach { drawPath(it, palette.kitchen) }
                lines.forEach { drawPath(it, palette.line) }
                drawIntoCanvas { canvas ->
                    fadeStrips.forEach { (strip, alpha) ->
                        stripPaint.color = palette.haze.copy(alpha = alpha).toArgb()
                        canvas.nativeCanvas.drawPath(strip, stripPaint)
                    }
                }
                walls.forEach { (wall, clear) ->
                    drawPath(wall, palette.walls, alpha = clear)
                    drawPath(wall, palette.line.copy(alpha = palette.line.alpha * GlassRim), alpha = clear,
                        style = wallRim)
                }
                val radius = bagHeight * .5f
                val shadowAt = foot + Offset(0f, bagHeight * .03f)
                scale(1f, .12f, pivot = shadowAt) {
                    drawCircle(Brush.easedRadialGradient(listOf(Color.Black.copy(alpha = if (light) .34f else .5f),
                        Color.Transparent), shadowAt, radius), radius, shadowAt)
                }
                val haze = palette.haze
                drawRect(Brush.easedVerticalGradient(0f to haze.copy(alpha = .9f), .3f to haze.copy(alpha = .42f),
                    .58f to haze.copy(alpha = 0f), endY = size.height))
                drawRect(Brush.easedHorizontalGradient(*leftHaze, endX = size.width))
                scale(GrainScale, pivot = Offset.Zero) {
                    drawRect(grain, size = Size(size.width / GrainScale, size.height / GrainScale))
                }
                drawRect(Brush.easedVerticalGradient(listOf(Color.Black.copy(alpha = if (light) .05f else .2f),
                    Color.Transparent), endY = shadowTop), size = Size(size.width, shadowTop))
                drawRect(fade, blendMode = BlendMode.DstIn)
            }
            onDrawBehind { drawLayer(backdrop.layer) }
        })
}

private fun depthFade(y: Float, range: ClosedFloatingPointRange<Float>): Float {
    val t = ((y - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

private val BottomSlant = 30.dp
private val BottomFeather = 18.dp
internal val HeroFadeDepth = BottomSlant + BottomFeather + 8.dp
internal const val GrainScale = 1.6f

@Composable
internal fun FrostedPill(backdrop: CourtBackdrop?, modifier: Modifier = Modifier, minHeight: Dp = 34.dp,
    horizontalPadding: Dp = 12.dp, shape: Shape = CircleShape, content: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    var courtOffset by remember { mutableStateOf(Offset.Zero) }
    val rim = Brush.easedVerticalGradient(listOf(colors.glassRim, colors.glassRim.copy(alpha = colors.glassRim.alpha * .45f)))
    // Min constraints reach the pill, so a pill given a width fills it.
    Box(modifier.onGloballyPositioned { pill ->
        backdrop?.coordinates?.takeIf { it.isAttached }?.let { court ->
            courtOffset = pill.localPositionOf(court, Offset.Zero)
        }
    }, propagateMinConstraints = true) {
        if (backdrop != null) FrostedBackdrop(backdrop, shape) { courtOffset }
        Row(Modifier.background(colors.glassVeil, shape).border(1.dp, rim, shape)
            .heightIn(min = minHeight).padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
internal fun FrostedDisc(backdrop: CourtBackdrop?, size: Dp, modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val disc = remember { CourtBackdropPlace() }
    val rim = Brush.easedVerticalGradient(listOf(colors.glassRim, colors.glassRim.copy(alpha = colors.glassRim.alpha * .45f)))
    Box(modifier.size(size).onGloballyPositioned { disc.coordinates = it }) {
        // Measured at draw time, when the disc and the picture behind it are both placed.
        if (backdrop != null) FrostedBackdrop(backdrop) {
            val here = disc.coordinates?.takeIf { it.isAttached }
            val behind = backdrop.coordinates?.takeIf { it.isAttached }
            if (here != null && behind != null) here.localPositionOf(behind, Offset.Zero) else Offset.Zero
        }
        Box(Modifier.matchParentSize().background(colors.glassVeil, CircleShape).border(1.dp, rim, CircleShape),
            contentAlignment = Alignment.Center, content = content)
    }
}

private class CourtBackdropPlace {
    var coordinates: LayoutCoordinates? = null
}

@Composable
private fun BoxScope.FrostedBackdrop(backdrop: CourtBackdrop, outline: Shape = CircleShape, offset: () -> Offset) {
    Box(Modifier.matchParentSize()
        .graphicsLayer {
            val blur = GlassBlur.toPx()
            renderEffect = BlurEffect(blur, blur, TileMode.Clamp)
            shape = outline
            clip = true
        }
        .drawBehind {
            val shift = offset()
            translate(shift.x, shift.y) { drawLayer(backdrop.layer) }
        })
}

private val GlassBlur = 10.dp
