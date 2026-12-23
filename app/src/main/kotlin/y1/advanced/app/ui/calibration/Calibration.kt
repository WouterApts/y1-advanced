package y1.advanced.app.ui.calibration

import y1.advanced.app.ui.components.AppAlertDialog
import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.Sport
import y1.advanced.app.geometry.CalibrationProfile
import y1.advanced.app.geometry.CalibrationSample
import y1.advanced.app.geometry.PadelCourt
import y1.advanced.app.geometry.PickleballCourt
import y1.advanced.app.geometry.ShotFlight
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.machine.MachineVisit
import y1.advanced.app.ui.components.ColouredButton
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.CourtPalette
import y1.advanced.app.ui.theme.Ink
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.shotCourt
import y1.advanced.app.ui.theme.success
import y1.advanced.app.ui.theme.successContainer
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** Trajectory Calibration. It changes only the app's predictions, never the Y1. */
@Composable
internal fun CalibrationScreen(
    machineName: String?,
    sport: Sport = Sport.Tennis,
    existing: CalibrationProfile?,
    showIntroInitially: Boolean = false,
    onDismissIntro: () -> Unit = {},
    shotSent: Int = 0,
    onFireStep: (CalibrationStep) -> Unit,
    onSave: (CalibrationProfile) -> Unit,
    onReset: (() -> Unit)? = null,
    back: () -> Unit
) {
    val steps = TrajectoryCalibration.steps(sport)
    val bag = ShotGeometry.calibrationBag(sport)
    val colors = MaterialTheme.colorScheme
    var index by rememberSaveable { mutableIntStateOf(0) }
    var showHelp by rememberSaveable { mutableStateOf(showIntroInitially) }
    var confirmReset by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<CalibrationProfile?>(null) }
    val expected = remember(existing, sport) { steps.map { ShotGeometry.flight(it.visit, bag, profile = existing) } }
    val marks = remember(existing, sport) {
        mutableStateListOf<Offset?>().apply {
            steps.forEach { step ->
                add(existing?.samples?.firstOrNull { it.sport == sport && it.matches(step.visit) }
                    ?.let { Offset(it.actualX, it.actualZ) })
            }
        }
    }
    val launched = remember { mutableStateListOf(*Array(steps.size) { false }) }
    var lastSent by rememberSaveable { mutableIntStateOf(shotSent) }
    LaunchedEffect(shotSent) {
        if (shotSent != lastSent) {
            lastSent = shotSent
            launched[index] = true
        }
    }

    BackHandler(enabled = saved == null && index > 0) { index-- }

    saved?.let { profile ->
        CalibrationSummary(profile, machineName, steps.size, redo = { saved = null; index = 0 }, done = back)
        return
    }

    val step = steps[index]
    val mark = marks[index]
    val last = index == steps.lastIndex
    val save = {
        val samples = marks.mapIndexedNotNull { i, at ->
            at?.let { steps[i].visit.let { v -> CalibrationSample(i, it.x, it.y, v.wheelA, v.wheelB, v.pan, v.elevation, sport) } }
        }
        val profile = ShotGeometry.fitCalibration(machineName ?: "default", samples, sport)
        onSave(profile)
        saved = profile
    }

    Column(Modifier.fillMaxSize()) {
        PageTitle(TrajectoryCalibration.title, back, section = machineName) {
            IconButton({ showHelp = true }) { Icon(Icons.Outlined.Info, "How to calibrate", tint = colors.onSurfaceVariant) }
            if (onReset != null && existing != null) {
                IconButton({ confirmReset = true }) {
                    Icon(Icons.Rounded.RestartAlt, "Reset calibration", tint = colors.onSurfaceVariant)
                }
            }
        }
        CalibrationCourt(sport, expected[index], mark, { marks[index] = it }, Modifier.weight(1f).fillMaxWidth())
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(step.label, style = MaterialTheme.typography.titleMedium)
                Text(mark?.let(::bounceText) ?: " ", style = NumberStyle.Small, color = colors.onSurfaceVariant)
            }
            Text("${index + 1} / ${steps.size}",
                Modifier.background(colors.primaryContainer, MaterialTheme.shapes.extraSmall)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                style = NumberStyle.Small, color = colors.onPrimaryContainer)
        }
        HorizontalDivider(color = colors.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton({ index-- }, enabled = index > 0) { Icon(Icons.Rounded.ChevronLeft, "Previous shot") }
            val fire = { onFireStep(step) }
            if (!launched[index] && mark == null) {
                ColouredButton(fire, colors.primary, colors.onPrimary, Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    ButtonLabel("Launch", style = MaterialTheme.typography.labelLarge)
                }
            } else {
                SecondaryButton("Launch", fire, Modifier.weight(1f), minHeight = 56.dp,
                    icon = { Icon(Icons.Rounded.Replay, null, Modifier.size(18.dp)) })
            }
            val next: () -> Unit = { if (last) save() else index++ }
            when {
                mark != null -> ColouredButton(next, colors.primary, colors.onPrimary, Modifier.weight(1f).heightIn(min = 56.dp)) {
                    ButtonLabel(if (last) "Save" else "Next", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(6.dp))
                    Icon(if (last) Icons.Rounded.Check else Icons.Rounded.ChevronRight, null)
                }
                last -> SecondaryButton("Save", next, Modifier.weight(1f), enabled = marks.any { it != null }, minHeight = 56.dp)
                else -> SecondaryButton("Skip", next, Modifier.weight(1f), minHeight = 56.dp)
            }
        }
    }
    if (confirmReset && onReset != null) {
        AppAlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset trajectory calibration?") },
            confirmButton = { TextButton({ confirmReset = false; onReset() }) { ButtonLabel("Reset") } },
            dismissButton = { DialogDismissButton("Cancel") { confirmReset = false } }
        )
    }
    if (showHelp) {
        val dismiss = {
            showHelp = false
            onDismissIntro()
        }
        AppAlertDialog(
            onDismissRequest = dismiss,
            title = { Text("How to calibrate") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    CalibrationDemo(sport, Modifier.fillMaxWidth().height(180.dp).clip(MaterialTheme.shapes.small))
                    if (sport == Sport.Padel) {
                        GuideRow(1, "Stand the Y1 in the middle of the back glass, its back against the glass, facing the net.")
                        GuideRow(2, "Tap Launch and watch where the ball first bounces.")
                        GuideRow(3, "Tap that spot on the court, then Next. Skip a ball you missed or one that hit the glass before it bounced.")
                    } else {
                        GuideRow(1, "Stand the Y1 in the middle of the baseline, its back on the line, facing the net.")
                        GuideRow(2, "Tap Launch and watch where the ball bounces.")
                        GuideRow(3, "Tap that spot on the court, then Next. Skip a ball you missed.")
                    }
                }
            },
            confirmButton = { TextButton(dismiss) { ButtonLabel("Got it") } }
        )
    }
}

private fun CalibrationSample.matches(visit: MachineVisit) =
    wheelA == visit.wheelA && wheelB == visit.wheelB && pan == visit.pan && elevation == visit.elevation

private fun metres(value: Float) = String.format(Locale.US, "%.1f m", abs(value))

private fun bounceText(at: Offset) = metres(at.y) + (if (at.y < 0) " short" else "") + " · " + when {
    abs(at.x) < .05f -> "centre"
    at.x < 0 -> "${metres(at.x)} left"
    else -> "${metres(at.x)} right"
}

@Composable
private fun GuideRow(number: Int, text: String) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(26.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Text("$number", style = NumberStyle.Small, color = colors.onPrimaryContainer)
        }
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
}

private class CourtFrame(val sport: Sport) {
    val padel = sport == Sport.Padel
    val pickleball = sport == Sport.Pickleball
    val halfWidth = ShotGeometry.courtHalfWidth(sport)
    val half = ShotGeometry.courtHalf(sport)
    private val side = when (sport) {
        Sport.Padel -> PadelGlassRoom
        Sport.Pickleball -> PickleballRunOffSide
        Sport.Tennis -> RunOffSide
    }
    private val behind = when (sport) {
        Sport.Padel -> PadelGlassRoom
        Sport.Pickleball -> PickleballRunOffBack
        Sport.Tennis -> RunOffBack
    }
    private val behindBag = when (sport) {
        Sport.Padel -> PadelGlassRoom
        Sport.Pickleball -> PickleballBehindBag
        Sport.Tennis -> BehindBag
    }
    val span = 2 * (halfWidth + side)
    val far = half + behindBag
    val near = half + behind
    private val markHalfWidth = if (padel) halfWidth else span / 2
    private val markFar = if (padel) half else far
    private val markNear = if (padel) half else near
    fun clamp(at: Offset) = Offset(at.x.coerceIn(-markHalfWidth, markHalfWidth), at.y.coerceIn(-markFar, markNear))
}

private const val RunOffSide = 1.6f
private const val RunOffBack = 2.4f
private const val BehindBag = .9f
private const val PickleballRunOffSide = 1.1f
private const val PickleballRunOffBack = 1.6f
private const val PickleballBehindBag = .6f
private const val PadelGlassRoom = .35f

private class CourtView(size: Size, val frame: CourtFrame) {
    val scale = min(size.width / frame.span, size.height / (frame.far + frame.near))
    private val centre = size.width / 2f
    private val top = (size.height - (frame.far + frame.near) * scale) / 2f
    fun pt(x: Float, z: Float) = Offset(centre + x * scale, top + (z + frame.far) * scale)
    fun court(at: Offset) = frame.clamp(Offset((at.x - centre) / scale, (at.y - top) / scale - frame.far))
}

private fun DrawScope.drawWholeCourt(view: CourtView, colours: CourtPalette, pen: Float) {
    when (view.frame.sport) {
        Sport.Padel -> drawPadelCourt(view, colours, pen)
        Sport.Pickleball -> drawPickleballCourt(view, colours, pen)
        Sport.Tennis -> drawTennisCourt(view, colours, pen)
    }
    val back = view.pt(0f, -view.frame.half)
    val w = maxOf(.45f * view.scale, 8.dp.toPx())
    val d = maxOf(.6f * view.scale, 11.dp.toPx())
    drawRoundRect(AdvancedRed, Offset(back.x - w, back.y), Size(w * 2, d), CornerRadius(w * .45f))
    drawRoundRect(Color.White.copy(alpha = .85f), Offset(back.x - w, back.y), Size(w * 2, d), CornerRadius(w * .45f),
        style = Stroke(1.2.dp.toPx()))
}

private fun DrawScope.drawTennisCourt(view: CourtView, colours: CourtPalette, pen: Float) {
    val half = TennisCourt.halfWidth
    val base = TennisCourt.half
    val line = colours.line
    drawRect(colours.deep)
    drawRect(colours.surface, view.pt(-half, -base), Size(2 * half * view.scale, 2 * base * view.scale))
    drawRect(colours.service, view.pt(-TennisCourt.singlesHalfWidth, -TennisCourt.service), Size(2 * TennisCourt.singlesHalfWidth * view.scale, 2 * TennisCourt.service * view.scale))
    drawRect(line, view.pt(-half, -base), Size(2 * half * view.scale, 2 * base * view.scale), style = Stroke(pen))
    for (side in listOf(-TennisCourt.singlesHalfWidth, TennisCourt.singlesHalfWidth)) drawLine(line, view.pt(side, -base), view.pt(side, base), pen)
    for (z in listOf(-TennisCourt.service, TennisCourt.service)) drawLine(line, view.pt(-TennisCourt.singlesHalfWidth, z), view.pt(TennisCourt.singlesHalfWidth, z), pen)
    drawLine(line, view.pt(0f, -TennisCourt.service), view.pt(0f, TennisCourt.service), pen)
    for (end in listOf(-1f, 1f)) drawLine(line, view.pt(0f, end * base), view.pt(0f, end * (base - .25f)), pen)
    drawNet(view, TennisCourt.netReach, pen)
}

private fun DrawScope.drawPadelCourt(view: CourtView, colours: CourtPalette, pen: Float) {
    val half = PadelCourt.halfWidth
    val base = PadelCourt.half
    val service = PadelCourt.service
    val line = colours.line
    drawRect(colours.deep)
    drawRect(colours.surface, view.pt(-half, -base), Size(2 * half * view.scale, 2 * base * view.scale))
    drawRect(colours.service, view.pt(-half, -service), Size(2 * half * view.scale, 2 * service * view.scale))
    for (z in listOf(-service, service)) drawLine(line, view.pt(-half, z), view.pt(half, z), pen)
    val centre = service + PadelCourt.centreLinePast
    drawLine(line, view.pt(0f, -centre), view.pt(0f, centre), pen)
    val glass = maxOf(.14f * view.scale, 3.dp.toPx())
    val outer = view.pt(-half, -base) - Offset(glass / 2, glass / 2)
    drawRect(colours.glass.copy(alpha = .85f), outer, Size(2 * half * view.scale + glass, 2 * base * view.scale + glass),
        style = Stroke(glass))
    drawNet(view, PadelCourt.netReach, pen)
}

private fun DrawScope.drawPickleballCourt(view: CourtView, colours: CourtPalette, pen: Float) {
    val half = PickleballCourt.halfWidth
    val base = PickleballCourt.half
    val kitchen = PickleballCourt.kitchen
    val line = colours.line
    drawRect(colours.deep)
    drawRect(colours.surface, view.pt(-half, -base), Size(2 * half * view.scale, 2 * base * view.scale))
    drawRect(colours.service, view.pt(-half, -kitchen), Size(2 * half * view.scale, 2 * kitchen * view.scale))
    drawRect(line, view.pt(-half, -base), Size(2 * half * view.scale, 2 * base * view.scale), style = Stroke(pen))
    for (z in listOf(-kitchen, kitchen)) drawLine(line, view.pt(-half, z), view.pt(half, z), pen)
    drawLine(line, view.pt(0f, -base), view.pt(0f, -kitchen), pen)
    drawLine(line, view.pt(0f, kitchen), view.pt(0f, base), pen)
    drawNet(view, PickleballCourt.netReach, pen)
}

private fun DrawScope.drawNet(view: CourtView, reach: Float, pen: Float) {
    val shadow = Offset(0f, pen * .8f)
    drawLine(Ink.copy(alpha = .35f), view.pt(-reach, 0f) + shadow, view.pt(reach, 0f) + shadow, pen * 1.6f)
    drawLine(Color.White, view.pt(-reach, 0f), view.pt(reach, 0f), pen * 1.2f, StrokeCap.Round)
}

/** A drag moves the mark by the finger's movement instead of to the finger, so the finger does not hide the mark. */
@Composable
private fun CalibrationCourt(sport: Sport, flight: ShotFlight, mark: Offset?, onMark: (Offset) -> Unit,
    modifier: Modifier = Modifier) {
    val colours = sport.shotCourt()
    val frame = remember(sport) { CourtFrame(sport) }
    val latestMark by rememberUpdatedState(onMark)
    val latestPoint by rememberUpdatedState(mark)
    var dragging by remember { mutableStateOf(false) }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colours.target)
    val pillStyle = NumberStyle.Small.copy(color = Color.White, fontSize = MaterialTheme.typography.labelMedium.fontSize)
    Canvas(
        modifier
            .semantics {
                contentDescription = if (frame.padel) "Court with the bag against the far back glass. Tap where the ball bounced."
                    else "Court with the bag on the far baseline. Tap where the ball bounced."
                mark?.let { stateDescription = "Marked " + bounceText(it) }
            }
            .pointerInput(frame) {
                detectTapGestures { latestMark(CourtView(Size(size.width.toFloat(), size.height.toFloat()), frame).court(it)) }
            }
            .pointerInput(frame) {
                var anchor = Offset.Zero
                detectDragGestures(
                    onDragStart = {
                        dragging = true
                        anchor = latestPoint ?: CourtView(Size(size.width.toFloat(), size.height.toFloat()), frame).court(it)
                        latestMark(anchor)
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false }
                ) { change, amount ->
                    change.consume()
                    val view = CourtView(Size(size.width.toFloat(), size.height.toFloat()), frame)
                    anchor = frame.clamp(anchor + amount / view.scale)
                    latestMark(anchor)
                }
            }
    ) {
        val view = CourtView(size, frame)
        drawWholeCourt(view, colours, 2.dp.toPx())
        val maxMetre = when (sport) {
            Sport.Padel -> 8
            Sport.Pickleball -> 6
            Sport.Tennis -> 12
        }
        for (metre in 2..maxMetre step 2) {
            val at = view.pt(-frame.halfWidth, metre.toFloat())
            drawLine(colours.target.copy(alpha = .6f), Offset(at.x - 6.dp.toPx(), at.y), at, 1.5.dp.toPx())
            val text = measurer.measure("$metre m", labelStyle)
            drawText(text, topLeft = Offset(at.x - 9.dp.toPx() - text.size.width, at.y - text.size.height / 2f))
        }

        val dash = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx()))
        val path = Path()
        flight.points.forEachIndexed { i, p -> view.pt(p.x, p.z).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
        drawPath(path, Color.White.copy(alpha = .7f), style = Stroke(2.dp.toPx(), pathEffect = dash, cap = StrokeCap.Round))
        val end = flight.points.last()
        if (!flight.stopped) {
            val ring = (ShotGeometry.landingRadius * view.scale).coerceAtLeast(12.dp.toPx())
            drawCircle(Color.White.copy(alpha = .14f), ring, view.pt(end.x, end.z))
            drawCircle(Color.White.copy(alpha = .85f), ring, view.pt(end.x, end.z), style = Stroke(1.8.dp.toPx(), pathEffect = dash))
        }

        mark?.let {
            val at = view.pt(it.x, it.y)
            if (dragging) drawGuides(at, it, view.pt(0f, it.y), view.pt(it.x, 0f), measurer, pillStyle, colours.deep)
            val r = 14.dp.toPx()
            drawCircle(AdvancedRed.copy(alpha = if (dragging) .14f else .26f), r, at)
            drawCircle(AdvancedRed, r, at, style = Stroke(2.8.dp.toPx()))
            drawCircle(AdvancedRed, 3.dp.toPx(), at)
            drawCircle(Color.White, 1.5.dp.toPx(), at)
        }
    }
}

private fun DrawScope.drawGuides(at: Offset, mark: Offset, centre: Offset, net: Offset, measurer: TextMeasurer,
    style: TextStyle, pill: Color) {
    val guide = Color.White.copy(alpha = .8f)
    val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
    drawLine(guide, at, centre, 1.4.dp.toPx(), pathEffect = dash)
    drawLine(guide, at, net, 1.4.dp.toPx(), pathEffect = dash)
    val clear = 34.dp.toPx()
    fun label(text: String, middle: Offset) {
        val layout = measurer.measure(text, style)
        val padX = 6.dp.toPx()
        val padY = 3.dp.toPx()
        val w = layout.size.width + padX * 2
        val h = layout.size.height + padY * 2
        val x = (middle.x - w / 2).coerceIn(4.dp.toPx(), size.width - w - 4.dp.toPx())
        val y = (middle.y - h / 2).coerceIn(4.dp.toPx(), size.height - h - 4.dp.toPx())
        drawRoundRect(pill.copy(alpha = .92f), Offset(x, y), Size(w, h), CornerRadius(6.dp.toPx()))
        drawText(layout, topLeft = Offset(x + padX, y + padY))
    }
    label(metres(mark.y), Offset(at.x, if (mark.y >= 0) min((at.y + net.y) / 2, at.y - clear) else maxOf((at.y + net.y) / 2, at.y + clear)))
    if (abs(mark.x) >= .05f) {
        val side = if (mark.x < 0) 1 else -1
        label(metres(mark.x), Offset(if (side > 0) maxOf((at.x + centre.x) / 2, at.x + clear)
            else min((at.x + centre.x) / 2, at.x - clear), at.y - 18.dp.toPx()))
    }
}

@Composable
private fun CalibrationDemo(sport: Sport, modifier: Modifier = Modifier) {
    val colours = sport.shotCourt()
    val frame = remember(sport) { CourtFrame(sport) }
    val t by rememberInfiniteTransition(label = "Calibration demo").animateFloat(0f, 1f,
        infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart), label = "Phase")
    Canvas(modifier) {
        val view = CourtView(size, frame)
        drawWholeCourt(view, colours, 1.3.dp.toPx())
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
        val bag = view.pt(0f, -frame.half + .6f)
        val expected = when (sport) {
            Sport.Padel -> view.pt(0f, 5.5f)
            Sport.Pickleball -> view.pt(0f, 3.8f)
            Sport.Tennis -> view.pt(0f, 7f)
        }
        val actual = when (sport) {
            Sport.Padel -> view.pt(1f, 6.6f)
            Sport.Pickleball -> view.pt(.8f, 4.9f)
            Sport.Tennis -> view.pt(1.2f, 8.4f)
        }
        drawLine(Color.White.copy(alpha = .7f), bag, expected, 1.3.dp.toPx(), pathEffect = dash)
        drawCircle(Color.White.copy(alpha = .85f), 7.dp.toPx(), expected, style = Stroke(1.3.dp.toPx(), pathEffect = dash))
        // Animation stages: the ball flies from 0 to 0.35 and bounces from 0.35 to 0.5, a tap shows at 0.55, then the
        // mark holds.
        if (t < .35f) {
            drawCircle(Color.White, 3.5.dp.toPx(), bag + (actual - bag) * (t / .35f))
        } else if (t < .5f) {
            val u = (t - .35f) / .15f
            drawCircle(Color.White.copy(alpha = 1f - u), 3.5.dp.toPx() + u * 9.dp.toPx(), actual, style = Stroke(1.5.dp.toPx()))
        }
        if (t in .55f..0.7f) {
            val u = (t - .55f) / .15f
            drawCircle(Color.White.copy(alpha = .35f * (1f - u)), 9.dp.toPx() + u * 12.dp.toPx(), actual)
        }
        if (t >= .55f) {
            val r = 9.dp.toPx()
            drawCircle(AdvancedRed.copy(alpha = .26f), r, actual)
            drawCircle(AdvancedRed, r, actual, style = Stroke(2.dp.toPx()))
            drawCircle(Color.White, 1.4.dp.toPx(), actual)
        }
    }
}

@Composable
private fun CalibrationSummary(profile: CalibrationProfile, machineName: String?, shots: Int, redo: () -> Unit,
    done: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val before = remember(profile) { ShotGeometry.calibrationMiss(null, profile.samples) }
    val after = remember(profile) { ShotGeometry.calibrationMiss(profile, profile.samples) }
    val distance = remember(profile) {
        val bag = ShotGeometry.calibrationBag(profile.sport)
        val (speed, angle) = when (profile.sport) {
            Sport.Padel -> 7 to 45
            Sport.Pickleball -> 8 to 25
            Sport.Tennis -> 9 to 45
        }
        fun reach(p: CalibrationProfile?) = ShotGeometry.flight(speed, angle, 0f, 0, bag, profile = p).points.last()
            .let { hypot(it.x.toDouble(), (it.z - ShotGeometry.bagZ(bag)).toDouble()) }
        (reach(profile) / reach(null) - 1) * 100
    }
    Column(Modifier.fillMaxSize()) {
        PageTitle(TrajectoryCalibration.title, done, section = machineName)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(28.dp))
            SavedCheck()
            Spacer(Modifier.height(18.dp))
            Text("Calibration saved!", Modifier.entrance(SummaryTitleDelay).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            AverageMiss(before, after, Modifier.entrance(SummaryMissDelay))
            Spacer(Modifier.height(32.dp))
            Column(Modifier.fillMaxWidth().entrance(SummaryDetailsDelay)) {
                Text("Details", Modifier.padding(start = 4.dp, bottom = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
                Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colors.surface)
                    .border(1.dp, colors.outlineVariant.copy(alpha = .7f), MaterialTheme.shapes.medium)) {
                    SummaryRow("Distance", signed(distance, 0, " %"))
                    SummaryRow("Launch angle", signed(profile.angleOffsetDeg, 1, "°"))
                    SummaryRow("Aim width", "${(profile.aimScale * 100).roundToInt()} %")
                    SummaryRow("Aim centre", when {
                        abs(profile.aimOffsetDeg) < .05 -> "Centre"
                        profile.aimOffsetDeg < 0 -> String.format(Locale.US, "%.1f° left", -profile.aimOffsetDeg)
                        else -> String.format(Locale.US, "%.1f° right", profile.aimOffsetDeg)
                    })
                    SummaryRow("Spin", "${(profile.spinScale * 100).roundToInt()} %")
                    SummaryRow("Marked bounces", "${profile.samples.size} of $shots", divider = false)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
        HorizontalDivider(color = colors.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("Redo", redo, Modifier.weight(1f), icon = { Icon(Icons.Rounded.Replay, null, Modifier.size(18.dp)) })
            ColouredButton(done, colors.primary, colors.onPrimary, Modifier.weight(1f).heightIn(min = 54.dp)) {
                Icon(Icons.Rounded.Check, null)
                Spacer(Modifier.width(6.dp))
                ButtonLabel("Done", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun SavedCheck() {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val still = LocalInspectionMode.current
    val pop = remember { Animatable(if (still) 1f else 0f) }
    val tick = remember { Animatable(if (still) 1f else 0f) }
    val ring = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (still) return@LaunchedEffect
        launch { pop.animateTo(1f, spring(dampingRatio = .55f, stiffness = 380f)) }
        delay(160)
        tick.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        ring.animateTo(1f, tween(700, easing = LinearOutSlowInEasing))
    }
    val check = remember { Path() }
    val trimmed = remember { Path() }
    val measure = remember { PathMeasure() }
    Canvas(Modifier.size(SavedCheckSize).semantics { contentDescription = "Saved" }) {
        val r = size.minDimension / 2
        if (ring.value > 0f && ring.value < 1f) {
            drawCircle(colors.success.copy(alpha = .3f * (1 - ring.value)), r * (1 + .4f * ring.value),
                style = Stroke(2.dp.toPx()))
        }
        scale(pop.value) {
            drawCircle(colors.successContainer, r)
            check.reset()
            check.moveTo(size.width * .29f, size.height * .52f)
            check.lineTo(size.width * .44f, size.height * .67f)
            check.lineTo(size.width * .72f, size.height * .37f)
            measure.setPath(check, false)
            trimmed.reset()
            measure.getSegment(0f, measure.length * tick.value, trimmed, true)
            drawPath(trimmed, colors.success,
                style = Stroke(size.width * .075f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun AverageMiss(before: Double, after: Double, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val still = LocalInspectionMode.current
    val shown = remember { Animatable(if (still) after.toFloat() else before.toFloat()) }
    LaunchedEffect(after) {
        delay(SummaryMissDelay + 220L)
        shown.animateTo(after.toFloat(), tween(700, easing = FastOutSlowInEasing))
    }
    val describe = String.format(Locale.US, "Average miss: %.1f m before, %.1f m after", before, after)
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = describe },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Average miss", style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            MissValue(before, "Before", colors.onSurfaceVariant)
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.padding(horizontal = 20.dp).padding(bottom = 18.dp)
                .size(22.dp), tint = colors.onSurfaceVariant)
            MissValue(shown.value.toDouble(), "After", colors.onSurface)
        }
    }
}

@Composable
private fun MissValue(value: Double, label: String, tint: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(String.format(Locale.US, "%.1f m", value), style = NumberStyle.Large, color = tint, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Modifier.entrance(delayMs: Long): Modifier {
    val still = LocalInspectionMode.current
    val shown = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        delay(delayMs)
        shown.animateTo(1f, tween(360, easing = LinearOutSlowInEasing))
    }
    return graphicsLayer {
        alpha = shown.value
        translationY = (1 - shown.value) * 14.dp.toPx()
    }
}

private val SavedCheckSize = 92.dp
private const val SummaryTitleDelay = 260L
private const val SummaryMissDelay = 380L
private const val SummaryDetailsDelay = 500L

private fun signed(value: Double, decimals: Int, unit: String): String {
    val text = String.format(Locale.US, "%.${decimals}f", abs(value))
    return when {
        text.toDouble() == 0.0 -> "0$unit"
        value < 0 -> "−$text$unit"
        else -> "+$text$unit"
    }
}

@Composable
private fun SummaryRow(label: String, value: String, divider: Boolean = true) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp).semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = NumberStyle.Small)
    }
    if (divider) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .7f))
}

@Preview(widthDp = 410, heightDp = 860, showBackground = true)
@Composable
private fun CalibrationScreenPreview() = AdvancedTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        CalibrationScreen("NESP-5101", existing = null, onFireStep = {}, onSave = {}) {}
    }
}

@Preview(widthDp = 410, heightDp = 860, showBackground = true)
@Composable
private fun PadelCalibrationScreenPreview() = AdvancedTheme(sport = Sport.Padel) {
    Surface(color = MaterialTheme.colorScheme.background) {
        CalibrationScreen("NESP-5101", Sport.Padel, null, onFireStep = {}, onSave = {}) {}
    }
}

@Preview(widthDp = 410, heightDp = 860, showBackground = true)
@Composable
private fun CalibrationSummaryPreview() = AdvancedTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        val steps = TrajectoryCalibration.steps
        val samples = steps.mapIndexed { i, step ->
            val end = ShotGeometry.flight(step.visit, BagPosition.BASELINE).points.last()
            CalibrationSample(i, end.x + .3f, end.z + .6f, step.visit.wheelA, step.visit.wheelB, step.visit.pan, step.visit.elevation)
        }
        CalibrationSummary(ShotGeometry.fitCalibration("NESP-5101", samples), "NESP-5101", steps.size, {}, {})
    }
}
