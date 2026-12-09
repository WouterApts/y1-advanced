package y1.advanced.app.ui.calibration

import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.Sport
import y1.advanced.app.geometry.CalibrationProfile
import y1.advanced.app.geometry.CalibrationSample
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
    existing: CalibrationProfile?,
    showIntroInitially: Boolean = false,
    onDismissIntro: () -> Unit = {},
    onFireStep: (CalibrationStep) -> Unit,
    onSave: (CalibrationProfile) -> Unit,
    onReset: (() -> Unit)? = null,
    back: () -> Unit
) {
    val steps = TrajectoryCalibration.steps
    val colors = MaterialTheme.colorScheme
    var index by rememberSaveable { mutableIntStateOf(0) }
    var showHelp by rememberSaveable { mutableStateOf(showIntroInitially) }
    var confirmReset by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<CalibrationProfile?>(null) }
    val expected = remember(existing) { steps.map { ShotGeometry.flight(it.visit, BagPosition.BASELINE, profile = existing) } }
    val marks = remember(existing) {
        mutableStateListOf<Offset?>().apply {
            steps.forEach { step ->
                add(existing?.samples?.firstOrNull { it.matches(step.visit) }?.let { Offset(it.actualX, it.actualZ) })
            }
        }
    }
    val launched = remember { mutableStateListOf(*Array(steps.size) { false }) }

    BackHandler(enabled = saved == null && index > 0) { index-- }

    saved?.let { profile ->
        CalibrationSummary(profile, machineName, redo = { saved = null; index = 0 }, done = back)
        return
    }

    val step = steps[index]
    val mark = marks[index]
    val last = index == steps.lastIndex
    val save = {
        val samples = marks.mapIndexedNotNull { i, at ->
            at?.let { steps[i].visit.let { v -> CalibrationSample(i, it.x, it.y, v.wheelA, v.wheelB, v.pan, v.elevation) } }
        }
        val profile = ShotGeometry.fitCalibration(machineName ?: "default", samples)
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
        CalibrationCourt(expected[index], mark, { marks[index] = it }, Modifier.weight(1f).fillMaxWidth())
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
            val fire = {
                launched[index] = true
                onFireStep(step)
            }
            if (!launched[index] && mark == null) {
                ColouredButton(fire, colors.primary, colors.onPrimary, Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Launch", style = MaterialTheme.typography.labelLarge)
                }
            } else {
                SecondaryButton("Launch", fire, Modifier.weight(1f), minHeight = 56.dp,
                    icon = { Icon(Icons.Rounded.Replay, null, Modifier.size(18.dp)) })
            }
            val next: () -> Unit = { if (last) save() else index++ }
            when {
                mark != null -> ColouredButton(next, colors.primary, colors.onPrimary, Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Text(if (last) "Save" else "Next", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(6.dp))
                    Icon(if (last) Icons.Rounded.Check else Icons.Rounded.ChevronRight, null)
                }
                last -> SecondaryButton("Save", next, Modifier.weight(1f), enabled = marks.any { it != null }, minHeight = 56.dp)
                else -> SecondaryButton("Skip", next, Modifier.weight(1f), minHeight = 56.dp)
            }
        }
    }
    if (confirmReset && onReset != null) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset trajectory calibration?") },
            confirmButton = { TextButton({ confirmReset = false; onReset() }) { Text("Reset") } },
            dismissButton = { DialogDismissButton("Cancel") { confirmReset = false } }
        )
    }
    if (showHelp) {
        val dismiss = {
            showHelp = false
            onDismissIntro()
        }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("How to calibrate") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    CalibrationDemo(Modifier.fillMaxWidth().height(180.dp).clip(MaterialTheme.shapes.small))
                    GuideRow(1, "Stand the Y1 in the middle of the baseline, its back on the line, facing the net.")
                    GuideRow(2, "Tap Launch and watch where the ball bounces.")
                    GuideRow(3, "Tap that spot on the court, then Next. Skip a ball you missed.")
                }
            },
            confirmButton = { TextButton(dismiss) { Text("Got it") } }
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

// Metres of room beside and behind the receiving half, for balls that land out.
private const val RunOffSide = 1.6f
private const val RunOffBack = 2.4f
// Room behind the machine's baseline, so the bag is clear of the top edge.
private const val BehindBag = .9f
private const val CourtSpan = 2 * (TennisCourt.halfWidth + RunOffSide)
private const val FarDepth = TennisCourt.half + BehindBag
private const val NearDepth = TennisCourt.half + RunOffBack

/** Court metres to canvas: x right, z from the net towards the receiving baseline. */
private class CourtView(size: Size) {
    val scale = min(size.width / CourtSpan, size.height / (FarDepth + NearDepth))
    private val centre = size.width / 2f
    private val top = (size.height - (FarDepth + NearDepth) * scale) / 2f
    fun pt(x: Float, z: Float) = Offset(centre + x * scale, top + (z + FarDepth) * scale)
    fun court(at: Offset) = Offset(((at.x - centre) / scale).coerceIn(-CourtSpan / 2, CourtSpan / 2),
        ((at.y - top) / scale - FarDepth).coerceIn(-FarDepth, NearDepth))
}

private fun clampToView(at: Offset) =
    Offset(at.x.coerceIn(-CourtSpan / 2, CourtSpan / 2), at.y.coerceIn(-FarDepth, NearDepth))

private fun DrawScope.drawWholeCourt(view: CourtView, colours: CourtPalette, pen: Float) {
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
    val shadow = Offset(0f, pen * .8f)
    drawLine(Ink.copy(alpha = .35f), view.pt(-TennisCourt.netReach, 0f) + shadow, view.pt(TennisCourt.netReach, 0f) + shadow,
        pen * 1.6f)
    drawLine(Color.White, view.pt(-TennisCourt.netReach, 0f), view.pt(TennisCourt.netReach, 0f), pen * 1.2f, StrokeCap.Round)
    val back = view.pt(0f, -base)
    val w = maxOf(.45f * view.scale, 8.dp.toPx())
    val d = maxOf(.6f * view.scale, 11.dp.toPx())
    drawRoundRect(AdvancedRed, Offset(back.x - w, back.y), Size(w * 2, d), CornerRadius(w * .45f))
    drawRoundRect(Color.White.copy(alpha = .85f), Offset(back.x - w, back.y), Size(w * 2, d), CornerRadius(w * .45f),
        style = Stroke(1.2.dp.toPx()))
}

/** A drag moves the mark by the finger's movement instead of to the finger, so the finger does not hide the mark. */
@Composable
private fun CalibrationCourt(flight: ShotFlight, mark: Offset?, onMark: (Offset) -> Unit, modifier: Modifier = Modifier) {
    val colours = Sport.Tennis.shotCourt()
    val latestMark by rememberUpdatedState(onMark)
    val latestPoint by rememberUpdatedState(mark)
    var dragging by remember { mutableStateOf(false) }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colours.target)
    val pillStyle = NumberStyle.Small.copy(color = Color.White, fontSize = MaterialTheme.typography.labelMedium.fontSize)
    Canvas(
        modifier
            .semantics {
                contentDescription = "Court with the bag on the far baseline. Tap where the ball bounced."
                mark?.let { stateDescription = "Marked " + bounceText(it) }
            }
            .pointerInput(Unit) {
                detectTapGestures { latestMark(CourtView(Size(size.width.toFloat(), size.height.toFloat())).court(it)) }
            }
            .pointerInput(Unit) {
                var anchor = Offset.Zero
                detectDragGestures(
                    onDragStart = {
                        dragging = true
                        anchor = latestPoint ?: CourtView(Size(size.width.toFloat(), size.height.toFloat())).court(it)
                        latestMark(anchor)
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false }
                ) { change, amount ->
                    change.consume()
                    val view = CourtView(Size(size.width.toFloat(), size.height.toFloat()))
                    anchor = clampToView(anchor + amount / view.scale)
                    latestMark(anchor)
                }
            }
    ) {
        val view = CourtView(size)
        drawWholeCourt(view, colours, 2.dp.toPx())
        for (metre in 2..12 step 2) {
            val at = view.pt(-TennisCourt.halfWidth, metre.toFloat())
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
private fun CalibrationDemo(modifier: Modifier = Modifier) {
    val colours = Sport.Tennis.shotCourt()
    val t by rememberInfiniteTransition(label = "Calibration demo").animateFloat(0f, 1f,
        infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart), label = "Phase")
    Canvas(modifier) {
        val view = CourtView(size)
        drawWholeCourt(view, colours, 1.3.dp.toPx())
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
        val bag = view.pt(0f, -TennisCourt.half + .6f)
        val expected = view.pt(0f, 7f)
        val actual = view.pt(1.2f, 8.4f)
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
private fun CalibrationSummary(profile: CalibrationProfile, machineName: String?, redo: () -> Unit, done: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val before = remember(profile) { ShotGeometry.calibrationMiss(null, profile.samples) }
    val after = remember(profile) { ShotGeometry.calibrationMiss(profile, profile.samples) }
    // A middle-court ball: speed 9 at 45°, straight.
    val distance = remember(profile) {
        fun reach(p: CalibrationProfile?) = ShotGeometry.flight(9, 45, 0f, 0, BagPosition.BASELINE, profile = p).points.last()
            .let { hypot(it.x.toDouble(), (it.z - ShotGeometry.bagZ(BagPosition.BASELINE)).toDouble()) }
        (reach(profile) / reach(null) - 1) * 100
    }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Calibration saved", done, section = machineName)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(56.dp).background(colors.successContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(32.dp), tint = colors.success)
                }
                Column {
                    Text("Average miss", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    Text(String.format(Locale.US, "%.1f m → %.1f m", before, after), style = NumberStyle.Large)
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            SummaryRow("Distance", signed(distance, 0, " %"))
            SummaryRow("Launch angle", signed(profile.angleOffsetDeg, 1, "°"))
            SummaryRow("Aim width", "${(profile.aimScale * 100).roundToInt()} %")
            SummaryRow("Aim centre", when {
                abs(profile.aimOffsetDeg) < .05 -> "Centre"
                profile.aimOffsetDeg < 0 -> String.format(Locale.US, "%.1f° left", -profile.aimOffsetDeg)
                else -> String.format(Locale.US, "%.1f° right", profile.aimOffsetDeg)
            })
            SummaryRow("Spin", "${(profile.spinScale * 100).roundToInt()} %")
            SummaryRow("Marked bounces", "${profile.samples.size} of ${TrajectoryCalibration.steps.size}", divider = false)
        }
        HorizontalDivider(color = colors.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("Redo", redo, Modifier.weight(1f), icon = { Icon(Icons.Rounded.Replay, null, Modifier.size(18.dp)) })
            ColouredButton(done, colors.primary, colors.onPrimary, Modifier.weight(1f).heightIn(min = 54.dp)) {
                Icon(Icons.Rounded.Check, null)
                Spacer(Modifier.width(6.dp))
                Text("Done", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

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
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = NumberStyle.Medium)
    }
    if (divider) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Preview(widthDp = 410, heightDp = 860, showBackground = true)
@Composable
private fun CalibrationScreenPreview() = AdvancedTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        CalibrationScreen("NESP-5101", null, onFireStep = {}, onSave = {}) {}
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
        CalibrationSummary(ShotGeometry.fitCalibration("NESP-5101", samples), "NESP-5101", {}, {})
    }
}
