package y1.advanced.app.ui.drill

import y1.advanced.app.ui.components.AppAlertDialog
import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.CustomBagPosition
import y1.advanced.app.data.Sport
import y1.advanced.app.data.customBagMaxDepth
import y1.advanced.app.data.customBagMaxX
import y1.advanced.app.data.uniqueName
import y1.advanced.app.geometry.BagPose
import y1.advanced.app.geometry.PadelCourt
import y1.advanced.app.geometry.PickleballCourt
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.ColouredButton
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.MenuValueButton
import y1.advanced.app.ui.components.NameField
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.BagNameStyle
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.bagZoneDark
import y1.advanced.app.ui.theme.bagZoneLight
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class CustomBagPositionsState(
    val positions: List<CustomBagPosition> = emptyList(),
    val save: (CustomBagPosition) -> Unit = {},
    val remove: (String) -> Unit = {},
    val usageCount: (String) -> Int = { 0 }
)

internal val LocalCustomBagPositions = compositionLocalOf { CustomBagPositionsState() }

internal fun formatMetres(value: Float): String {
    val tenths = (abs(value) * 10f).roundToInt()
    if (tenths == 0) return "0"
    return if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}

internal fun customBagSideShort(x: Float): String = when {
    abs(x) < .05f -> "Centre"
    x < 0f -> "Left ${formatMetres(x)}m"
    else -> "Right ${formatMetres(x)}m"
}

internal fun customBagSideFull(x: Float): String = when {
    abs(x) < .05f -> "Centre"
    x < 0f -> "Left ${formatMetres(x)} m"
    else -> "Right ${formatMetres(x)} m"
}

internal fun customBagDepthFull(fromBack: Float, sport: Sport): String {
    val backName = if (sport == Sport.Padel) "Back glass" else "Baseline"
    return if (fromBack < .05f) "0 m ($backName)" else "${formatMetres(fromBack)} m"
}

internal fun customBagAngleText(angleDeg: Int): String = when {
    angleDeg > 0 -> "+$angleDeg°"
    angleDeg < 0 -> "−${-angleDeg}°"
    else -> "0°"
}

/**
 * Side, depth and rotation, split by faint bars. A middle dot at badge size reads like the decimal point or the minus
 * sign next to it. A narrow no-break space keeps the side with its distance.
 */
internal fun CustomBagPosition.compactSummary(divider: Color): AnnotatedString = buildAnnotatedString {
    listOf(customBagSideShort(x).replace(' ', '\u202F'), "${formatMetres(fromBack)}m", customBagAngleText(angleDeg))
        .forEachIndexed { i, part ->
            if (i > 0) withStyle(SpanStyle(color = divider)) { append("\u2002|\u2002") }
            append(part)
        }
}

/**
 * A custom position's side, depth and rotation on one line, in the largest of [CustomBagStyles] that fits the width.
 * A plain layout rather than BoxWithConstraints, because Home asks this row for its intrinsic height.
 */
@Composable
private fun CustomBagParameters(text: AnnotatedString, color: Color, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    // The line chosen while measuring, read while drawing.
    var shown by remember { mutableStateOf<TextLayoutResult?>(null) }
    val policy = remember(text, color, measurer) {
        object : MeasurePolicy {
            fun fit(width: Int): TextLayoutResult {
                val bounds = Constraints(maxWidth = width)
                fun line(style: TextStyle) = measurer.measure(text, style.copy(color = color), TextOverflow.Ellipsis,
                    maxLines = 1, constraints = bounds)
                return CustomBagStyles.firstNotNullOfOrNull { style -> line(style).takeIf { !it.hasVisualOverflow } }
                    ?: line(CustomBagStyles.last())
            }

            override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
                val line = fit(constraints.maxWidth)
                shown = line
                return layout(constraints.constrainWidth(line.size.width), constraints.constrainHeight(line.size.height)) {}
            }
            override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) =
                fit(width).size.height
            override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) =
                fit(width).size.height
            override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) =
                measurer.measure(text, CustomBagStyles.last(), maxLines = 1).size.width
            override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) =
                measurer.measure(text, CustomBagStyles.first(), maxLines = 1).size.width
        }
    }
    // The colours are in the measured line, so the faint dividers keep theirs.
    Layout(modifier.semantics { this.text = text }.drawBehind { shown?.let { drawText(it) } },
        policy)
}

// 12 sp down to 8 sp in half steps. Without the badge's letter spacing, so more of the line fits at each size.
// The tight line height lets the name and this line share a drill card's 36 dp bag view.
private val CustomBagStyles = (24 downTo 16).map { half ->
    val size = half / 2f
    NumberStyle.Badge.copy(fontSize = size.sp, lineHeight = (size + 2).sp, letterSpacing = 0.sp)
}

internal fun CustomBagPosition.detailSummary(): String =
    "${customBagSideFull(x)} · ${formatMetres(fromBack)} m · ${customBagAngleText(angleDeg)}"

/** An [inline] side view has no frame around it, so its ground line runs almost from end to end. */
private class SideView(width: Dp, inline: Boolean = false) {
    val baseline = if (inline) 3.dp else 14.dp
    val end = if (inline) width else width - 10.dp
    val net = end - if (inline) 6.dp else 10.dp
    fun x(fraction: Float) = baseline + (net - baseline) * fraction
}

private fun tFraction(sport: Sport) = when (sport) {
    Sport.Tennis -> .68f
    Sport.Padel -> .5f
    Sport.Pickleball -> (PickleballCourt.half - PickleballCourt.kitchen) / PickleballCourt.half
}

private fun tLabel(sport: Sport) = if (sport == Sport.Pickleball) "Kitchen" else "T"

private fun labelWidth(label: String) = if (label.length > 3) 56.dp else 40.dp

private fun centredPositions(sport: Sport) = sport.bagPositions.filter { it.x == 0f }

internal fun centredBagPositions(sport: Sport) = centredPositions(sport)

private fun metreMarks(sport: Sport) = centredPositions(sport).drop(1).dropLast(1)

private fun backLabel(sport: Sport) = if (sport == Sport.Padel) "Glass" else "B"

private fun sideFraction(position: BagPosition): Float {
    val t = tFraction(position.sport)
    val padelMetre = t / (PadelCourt.half - PadelCourt.service)
    val pickleballMetre = t / (PickleballCourt.half - PickleballCourt.kitchen)
    return when (position) {
        BagPosition.BASELINE, BagPosition.GLASS -> 0f
        BagPosition.M1 -> t * 1f / 5f
        BagPosition.M2 -> t * 2f / 5f
        BagPosition.M3 -> t * 3f / 5f
        BagPosition.M4 -> t * 4f / 5f
        BagPosition.T, BagPosition.PADEL_T -> t
        BagPosition.CLOSE -> 1f
        BagPosition.PADEL_M1 -> padelMetre
        BagPosition.PADEL_M2 -> padelMetre * 2f
        BagPosition.PADEL_LEFT, BagPosition.PADEL_RIGHT -> 0f
        BagPosition.PADEL_SERVICE_LEFT, BagPosition.PADEL_SERVICE_RIGHT -> t
        BagPosition.PICKLEBALL_BASELINE -> 0f
        BagPosition.PICKLEBALL_M1 -> pickleballMetre
        BagPosition.PICKLEBALL_M2 -> pickleballMetre * 2f
        BagPosition.PICKLEBALL_M3 -> pickleballMetre * 3f
        BagPosition.PICKLEBALL_KITCHEN -> t
    }
}

private fun bagShape(x: Float, ground: Float, halfWidth: Float, height: Float) = Path().apply {
    moveTo(x - halfWidth, ground)
    lineTo(x - halfWidth, ground - height)
    lineTo(x + halfWidth * .32f, ground - height)
    lineTo(x + halfWidth, ground)
    close()
}

/** Where the bag stands: a side view for a centred position, or the position's name for the others. */
@Composable
fun BagCourt(position: BagPosition, modifier: Modifier, labels: Boolean = true,
    customBag: CustomBagPosition? = null, select: ((BagPosition) -> Unit)? = null) {
    if (customBag != null || position.x != 0f) {
        val sport = customBag?.sport ?: position.sport
        val pose = ShotGeometry.bagPose(position, customBag)
        val colors = MaterialTheme.colorScheme
        val accessibility = "Bag position: " +
            (customBag?.let { "${it.name}, ${it.detailSummary()}" } ?: position.description)
        Row(modifier.background(colors.onSurfaceVariant.copy(alpha = .06f), MaterialTheme.shapes.small)
            .clearAndSetSemantics { contentDescription = accessibility }
            .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TopDownBagCourt(pose, sport, Modifier.fillMaxHeight().aspectRatio(1.06f))
            if (customBag != null) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    Text(customBag.name, style = BagNameStyle, color = colors.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    CustomBagParameters(customBag.compactSummary(colors.onSurfaceVariant.copy(alpha = .35f)),
                        colors.onSurfaceVariant)
                }
            } else {
                Text(position.description, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        return
    }
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurfaceVariant
    val compact = select == null
    val description = if (compact) Modifier.clearAndSetSemantics {
        contentDescription = "Bag position: ${position.description}"
    } else Modifier
    val sport = position.sport
    val tFraction = tFraction(sport)
    val frame = modifier.background(ink.copy(alpha = .06f), MaterialTheme.shapes.small).then(description)
    // At the net the bag stands on the player's side, so the side view shows that half mirrored.
    val mirrored = compact && position == BagPosition.CLOSE
    // Without labels or taps this is only a drawing, so the canvas reads its own width and needs no subcomposition.
    if (!labels && select == null) {
        Box(frame) { SideViewCanvas(position, compact, mirrored, ink, Modifier.fillMaxSize().padding(vertical = 4.dp)) }
        return
    }
    BoxWithConstraints(frame) {
        val width = maxWidth
        val view = SideView(width)
        fun at(fraction: Float) = if (mirrored) width - view.x(fraction) else view.x(fraction)
        Column(Modifier.fillMaxSize().padding(vertical = 4.dp)) {
            SideViewCanvas(position, compact, mirrored, ink, Modifier.fillMaxWidth().weight(1f))
            if (labels) Box(Modifier.fillMaxWidth()) {
                for ((fraction, label) in listOf(0f to backLabel(sport), tFraction to tLabel(sport), 1f to "Net")) {
                    val labelWidth = labelWidth(label)
                    Text(label, Modifier.offset(x = (at(fraction) - labelWidth / 2).coerceAtLeast(0.dp)).width(labelWidth),
                        color = ink, style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                        maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
        if (select != null) {
            Row(Modifier.matchParentSize().selectableGroup()) {
                val entries = centredPositions(sport)
                val centres = entries.map { view.x(sideFraction(it)) / width }
                entries.forEachIndexed { i, item ->
                    val left = if (i == 0) 0f else (centres[i] + centres[i - 1]) / 2
                    val right = if (i == entries.lastIndex) 1f else (centres[i] + centres[i + 1]) / 2
                    Box(Modifier.weight(right - left).fillMaxHeight().selectable(selected = position == item,
                        role = Role.RadioButton, onClick = { select(item) }).semantics { contentDescription = item.description })
                }
            }
        }
    }
}

/** The height of the bag in a [BagSideLine] that is [line] tall, so a bag icon in a line of text can match it. */
internal fun inlineBagHeight(line: Dp) = (line - SideViewPen) * InlineBagShare

/**
 * Where a side view's stripes end, as a share of the ground's distance from the top: the baseline and service line
 * stripes, and the shorter metre marks.
 */
private const val StripeTop = .78f
private const val MarkTop = .86f

/** A bag's width over its height. */
internal const val BagAspect = .64f
private const val InlineBagShare = .74f
private val SideViewPen = 1.5.dp

/**
 * A centred bag position as a small side view without a frame, to sit in a line of text: the baseline on the left, the
 * net on the right and the bag where it stands. [modifier] sets its size.
 */
@Composable
internal fun BagSideLine(position: BagPosition, modifier: Modifier) {
    SideViewCanvas(position, compact = true, mirrored = position == BagPosition.CLOSE,
        ink = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.clearAndSetSemantics { contentDescription = "Bag position: ${position.description}" },
        inline = true)
}

@Composable
private fun SideViewCanvas(position: BagPosition, compact: Boolean, mirrored: Boolean, ink: Color, modifier: Modifier,
    inline: Boolean = false) {
    val sport = position.sport
    val tFraction = tFraction(sport)
    Canvas(modifier) {
        val width = size.width.toDp()
        val view = SideView(width, inline)
        fun at(fraction: Float) = if (mirrored) width - view.x(fraction) else view.x(fraction)
        val pen = SideViewPen.toPx()
        val radius = 5.5.dp.toPx()
        val ground = (size.height - if (compact) pen else radius + pen).coerceAtLeast(0f)
        val lineEnd = (if (mirrored) width - view.end else view.end).toPx()
        val baseX = at(0f).toPx()
        // The baseline's stripe and the ground are one stroke, so they meet in a square corner without a notch.
        drawPath(Path().apply {
            moveTo(baseX, ground * StripeTop)
            lineTo(baseX, ground)
            lineTo(lineEnd, ground)
        }, ink, style = Stroke(pen, join = StrokeJoin.Miter))
        val tX = at(tFraction).toPx()
        drawLine(ink, Offset(tX, ground), Offset(tX, ground * StripeTop), pen)
        if (sport == Sport.Padel) {
            // Down to the bottom edge of the ground, like the baseline's stripe.
            val x = baseX - pen
            drawLine(ink.copy(alpha = .45f), Offset(x, ground + pen / 2), Offset(x, 0f), 3.dp.toPx())
        }
        for (mark in metreMarks(sport)) {
            val x = at(sideFraction(mark)).toPx()
            drawLine(ink, Offset(x, ground), Offset(x, ground * MarkTop), pen * .67f)
        }
        val netX = at(1f).toPx()
        drawLine(ink, Offset(netX, ground), Offset(netX, ground * .26f), 3.dp.toPx())
        if (!compact) for (item in centredPositions(sport)) {
            if (item != position) {
                drawCircle(ink.copy(alpha = .7f), radius, Offset(view.x(sideFraction(item)).toPx(), ground), style = Stroke(pen))
            }
        }
        // An inline view is as short as a line of text, so its bag takes more of the height to stay easy to see.
        val height = minOf(ground * if (inline) InlineBagShare else .64f, 32.dp.toPx())
        val halfWidth = height * BagAspect / 2
        val x = when {
            mirrored -> netX + halfWidth + 4.dp.toPx()
            position == BagPosition.CLOSE -> netX - halfWidth - 4.dp.toPx()
            else -> view.x(sideFraction(position)).toPx() - pen / 2 + halfWidth
        }
        drawPath(bagShape(x, ground, halfWidth, height), AdvancedRed)
    }
}

/** [selected] is null when a custom position or All is active. */
@Composable
internal fun SideViewBagPicker(
    sport: Sport,
    selected: BagPosition?,
    modifier: Modifier = Modifier,
    available: Set<BagPosition> = centredPositions(sport).toSet(),
    onSelect: (BagPosition) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurfaceVariant
    val tFraction = tFraction(sport)
    val entries = centredPositions(sport)
    val haptics = LocalView.current
    val shape = MaterialTheme.shapes.small
    val zoneLight = colors.bagZoneLight
    val zoneDark = colors.bagZoneDark
    val bagPop = remember { Animatable(1f) }
    var lastSelected by remember { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        if (selected != null && selected != lastSelected) {
            bagPop.snapTo(.76f)
            bagPop.animateTo(1f, spring(dampingRatio = .46f, stiffness = Spring.StiffnessMedium))
        }
        lastSelected = selected
    }
    BoxWithConstraints(modifier.clip(shape)
        .background(zoneLight)
        .border(1.dp, colors.outlineVariant.copy(alpha = .7f), shape)) {
        val width = maxWidth
        val view = SideView(width)
        val marks = entries.map { view.x(sideFraction(it)) / width } + (view.x(1f) / width)
        Box(Modifier.fillMaxSize().drawBehind {
            entries.forEachIndexed { i, item ->
                if (item !in available) return@forEachIndexed
                val x0 = if (i == 0) 0f else marks[i] * size.width
                val x1 = if (i == entries.lastIndex) size.width else marks[i + 1] * size.width
                val fill = if (i % 2 == 0) zoneLight else zoneDark
                drawRect(fill, Offset(x0, 0f), Size(x1 - x0, size.height))
            }
        }) {
            Column(Modifier.fillMaxSize().padding(vertical = 4.dp)) {
                Canvas(Modifier.fillMaxWidth().weight(1f)) {
                    val pen = 1.5.dp.toPx()
                    val ground = (size.height - pen).coerceAtLeast(0f)
                    val lineEnd = view.end.toPx()
                    drawLine(ink, Offset(view.x(0f).toPx(), ground), Offset(lineEnd, ground), pen)
                    for (fraction in listOf(0f, tFraction)) {
                        val x = view.x(fraction).toPx()
                        drawLine(ink, Offset(x, ground), Offset(x, ground * .76f), pen)
                    }
                    if (sport == Sport.Padel) {
                        val x = view.x(0f).toPx() - pen
                        drawLine(ink.copy(alpha = .45f), Offset(x, ground), Offset(x, 0f), 3.dp.toPx())
                    }
                    for (mark in metreMarks(sport)) {
                        val x = view.x(sideFraction(mark)).toPx()
                        drawLine(ink, Offset(x, ground), Offset(x, ground * .88f), pen * .67f)
                    }
                    val netX = view.x(1f).toPx()
                    drawLine(ink, Offset(netX, ground), Offset(netX, ground * .24f), 3.dp.toPx())
                    if (selected != null && selected in entries) {
                        val height = minOf(ground * .66f, 34.dp.toPx())
                        val halfWidth = height * .32f
                        val x = view.x(sideFraction(selected)).toPx() - pen / 2 + halfWidth
                        val pop = bagPop.value
                        scale(pop, pop, pivot = Offset(x, ground)) {
                            drawPath(bagShape(x, ground, halfWidth, height), AdvancedRed)
                        }
                    }
                }
                Box(Modifier.fillMaxWidth()) {
                    for ((fraction, label) in listOf(0f to backLabel(sport), tFraction to tLabel(sport), 1f to "Net")) {
                        val labelWidth = labelWidth(label)
                        Text(label, Modifier.offset(x = (view.x(fraction) - labelWidth / 2).coerceAtLeast(0.dp)).width(labelWidth),
                            color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1, textAlign = TextAlign.Center)
                    }
                }
            }
            Row(Modifier.matchParentSize().selectableGroup()) {
                entries.forEachIndexed { i, item ->
                    val left = if (i == 0) 0f else marks[i]
                    val right = if (i == entries.lastIndex) 1f else marks[i + 1]
                    val active = item in available
                    Box(Modifier.weight((right - left).coerceAtLeast(.001f)).fillMaxHeight()
                        .then(if (active) Modifier.selectable(selected = selected == item, role = Role.RadioButton) {
                            haptics.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onSelect(item)
                        }.semantics { contentDescription = item.description } else Modifier))
                }
            }
        }
    }
}

/** Seen from the player's side: the back at the top, the net at the bottom. */
@Composable
internal fun TopDownBagCourt(pose: BagPose, sport: Sport, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurfaceVariant
    val halo = colors.surface
    Canvas(modifier) {
        val halfWidth = ShotGeometry.courtHalfWidth(sport)
        val halfLength = ShotGeometry.courtHalf(sport)
        val pad = 3.dp.toPx()
        val availW = (size.width - 2 * pad).coerceAtLeast(1f)
        val availH = (size.height - 2 * pad).coerceAtLeast(1f)
        val scale = minOf(availW / (2f * halfWidth), availH / halfLength)
        val courtW = 2f * halfWidth * scale
        val courtH = halfLength * scale
        val left = (size.width - courtW) / 2f
        val top = (size.height - courtH) / 2f
        fun mapX(x: Float) = left + (x.coerceIn(-halfWidth, halfWidth) + halfWidth) * scale
        fun mapY(z: Float) = top + (z + halfLength).coerceIn(0f, halfLength) * scale
        val pen = 1.dp.toPx()
        drawRect(ink.copy(alpha = .08f), Offset(left, top), Size(courtW, courtH))
        drawRect(ink.copy(alpha = .6f), Offset(left, top), Size(courtW, courtH), style = Stroke(pen))
        if (sport == Sport.Pickleball) {
            val kitchenY = mapY(-PickleballCourt.kitchen)
            drawRect(ink.copy(alpha = .07f), Offset(left, kitchenY), Size(courtW, top + courtH - kitchenY))
            drawLine(ink.copy(alpha = .5f), Offset(left, kitchenY), Offset(left + courtW, kitchenY), pen * .85f)
            drawLine(ink.copy(alpha = .5f), Offset(mapX(0f), top), Offset(mapX(0f), kitchenY), pen * .85f)
        } else if (sport == Sport.Padel) {
            val serviceY = mapY(-PadelCourt.service)
            val centreTop = mapY(-(PadelCourt.service + PadelCourt.centreLinePast))
            drawLine(ink.copy(alpha = .5f), Offset(left, serviceY), Offset(left + courtW, serviceY), pen * .85f)
            drawLine(ink.copy(alpha = .5f), Offset(mapX(0f), centreTop), Offset(mapX(0f), top + courtH), pen * .85f)
            drawLine(ink.copy(alpha = .75f), Offset(left, top), Offset(left + courtW, top), pen * 1.7f)
        } else {
            val leftSingles = mapX(-TennisCourt.singlesHalfWidth)
            val rightSingles = mapX(TennisCourt.singlesHalfWidth)
            val serviceY = mapY(-TennisCourt.service)
            drawLine(ink.copy(alpha = .45f), Offset(leftSingles, top), Offset(leftSingles, top + courtH), pen * .8f)
            drawLine(ink.copy(alpha = .45f), Offset(rightSingles, top), Offset(rightSingles, top + courtH), pen * .8f)
            drawLine(ink.copy(alpha = .5f), Offset(leftSingles, serviceY), Offset(rightSingles, serviceY), pen * .85f)
            drawLine(ink.copy(alpha = .5f), Offset(mapX(0f), serviceY), Offset(mapX(0f), top + courtH), pen * .85f)
        }
        drawLine(ink, Offset(left, top + courtH), Offset(left + courtW, top + courtH), pen * 1.8f, StrokeCap.Round)
        val bagPt = Offset(mapX(pose.x), mapY(pose.z))
        val rayLen = courtH * .34f
        val rayEnd = Offset(
            bagPt.x + (rayLen * sin(pose.yaw)).toFloat(),
            bagPt.y + (rayLen * cos(pose.yaw)).toFloat()
        )
        drawLine(AdvancedRed.copy(alpha = .85f), bagPt, rayEnd, strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(halo, 3.8.dp.toPx(), bagPt)
        drawCircle(AdvancedRed, 2.9.dp.toPx(), bagPt)
    }
}

@Composable
internal fun BagIcon(modifier: Modifier = Modifier, width: Dp = 15.dp, height: Dp = 18.dp, color: Color = AdvancedRed) {
    Canvas(modifier.size(width, height)) {
        drawPath(bagShape(size.width / 2, size.height, size.width / 2, size.height), color)
    }
}

/** Where the bag stands on the court: bag icon beside side offset, depth from the baseline, and rotation. */
@Composable
internal fun BagSetupStats(bag: BagPosition, customBag: CustomBagPosition?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val sport = customBag?.sport ?: bag.sport
    val pose = ShotGeometry.bagPose(bag, customBag)
    val sideText = customBagSideFull(customBag?.x ?: pose.x)
    val fromBackValue = customBag?.fromBack
        ?: (pose.z - ShotGeometry.bagBack + ShotGeometry.courtHalf(sport)).coerceAtLeast(0f)
    val depthText = when {
        customBag == null && bag == BagPosition.CLOSE -> "At the net"
        else -> customBagDepthFull(fromBackValue, sport)
    }
    val angleText = customBagAngleText(customBag?.angleDeg ?: Math.toDegrees(pose.yaw).roundToInt())
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)
        .background(colors.surfaceContainerLow, MaterialTheme.shapes.medium)
        .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(38.dp).background(colors.surface, CircleShape), contentAlignment = Alignment.Center) {
            BagIcon(width = 16.dp, height = 20.dp)
        }
        SetupStat("Side", sideText, Modifier.weight(.9f))
        SetupStat("From back", depthText, Modifier.weight(1.35f))
        SetupStat("Rotation", angleText, Modifier.weight(.75f))
    }
}

@Composable
private fun SetupStat(label: String, value: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(value, style = NumberStyle.Small, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun BagPositionButton(bag: BagPosition, select: (BagPosition, CustomBagPosition?) -> Unit,
    customBag: CustomBagPosition? = null, compact: Boolean = true) {
    var picking by remember { mutableStateOf(false) }
    var editingPosition by remember { mutableStateOf<CustomBagPosition?>(null) }
    var creatingNew by remember { mutableStateOf(false) }
    val customState = LocalCustomBagPositions.current
    val sport = customBag?.sport ?: bag.sport
    val style = MaterialTheme.typography.titleSmall
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val currentLabel = if (customBag != null) "Custom" else bag.description
    val labelWidth = remember(style, density, sport) {
        val labels = sport.bagPositions.map { it.description } + "Custom"
        with(density) { labels.maxOf { measurer.measure(it, style).size.width }.toDp() }
    }
    if (compact) {
        MenuValueButton({ picking = true }) {
            BagIcon(Modifier.semantics {
                contentDescription = customBag?.let { "Bag position: ${it.name}" } ?: "Bag position"
            })
            Spacer(Modifier.width(8.dp))
            Text(currentLabel, Modifier.widthIn(min = labelWidth),
                style = style, maxLines = 1, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Rounded.ArrowDropDown, null)
        }
    } else {
        FilledTonalButton({ picking = true }, Modifier.heightIn(min = 52.dp)) {
            ButtonLabel(currentLabel)
            Icon(Icons.Rounded.ArrowDropDown, null)
        }
    }
    if (picking) {
        BagPositionSheet(
            sport = sport,
            selectedBag = bag,
            selectedCustom = customBag,
            savedCustom = customState.positions,
            close = { picking = false },
            selectBuiltIn = { chosen ->
                select(chosen, null)
            },
            selectCustom = { chosen ->
                picking = false
                select(sport.backPosition, chosen)
            },
            editCustom = { target ->
                picking = false
                creatingNew = false
                editingPosition = target
            },
            createCustom = {
                picking = false
                creatingNew = true
                val basePose = ShotGeometry.bagPose(bag, customBag)
                val half = ShotGeometry.courtHalf(sport)
                val maxX = customBagMaxX(sport)
                val maxDepth = customBagMaxDepth(sport)
                editingPosition = CustomBagPosition(
                    name = uniqueName("Custom", customState.positions.map { it.name }),
                    x = (basePose.x.coerceIn(-maxX, maxX) * 10f).roundToInt() / 10f,
                    fromBack = ((basePose.z - ShotGeometry.bagBack + half).coerceIn(0f, maxDepth) * 10f).roundToInt() / 10f,
                    angleDeg = (Math.toDegrees(basePose.yaw) / 5.0).roundToInt() * 5,
                    sport = sport
                )
            }
        )
    }
    editingPosition?.let { initial ->
        val isSaved = !creatingNew && customState.positions.any { it.id == initial.id }
        val otherNames = customState.positions.filterNot { !creatingNew && it.id == initial.id }.map { it.name }
        CustomBagPositionSheet(
            initial = initial,
            editing = !creatingNew,
            takenNames = otherNames,
            usageCount = if (isSaved) customState.usageCount(initial.id) else 0,
            onDelete = if (isSaved) ({
                customState.remove(initial.id)
                editingPosition = null
            }) else null,
            close = { editingPosition = null },
            save = { saved ->
                customState.save(saved)
                if (creatingNew || customBag?.id == saved.id) {
                    select(sport.backPosition, saved)
                }
                editingPosition = null
            }
        )
    }
}

@Composable
internal fun BagSelectionCheck() {
    Icon(Icons.Rounded.Check, null, Modifier.size(24.dp).background(AdvancedRed, CircleShape).padding(3.dp),
        tint = Color.White)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun BagPositionSheet(sport: Sport, selectedBag: BagPosition, selectedCustom: CustomBagPosition?,
    savedCustom: List<CustomBagPosition>, close: () -> Unit, selectBuiltIn: (BagPosition) -> Unit,
    selectCustom: (CustomBagPosition) -> Unit, editCustom: (CustomBagPosition) -> Unit, createCustom: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val orphaned = selectedCustom?.takeIf { active -> savedCustom.none { it.id == active.id } }
    val customRows = listOfNotNull(orphaned) + savedCustom
    val corners = sport.bagPositions.filter { it.x != 0f }
    val activeBuiltIn = selectedBag.takeIf { selectedCustom == null }
    val activeCentred = activeBuiltIn?.takeIf { it.x == 0f }
    val activeLabel = selectedCustom?.name ?: selectedBag.description
    ModalBottomSheet(onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = null, containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 18.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally)) { BottomSheetDefaults.DragHandle() }
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Bag position", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                IconButton(close) { Icon(Icons.Rounded.Close, "Close") }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Court position", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BagIcon(width = 12.dp, height = 15.dp)
                    Text(activeLabel, style = MaterialTheme.typography.titleSmall, color = colors.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(8.dp))
            SideViewBagPicker(
                sport = sport,
                selected = activeCentred,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).height(72.dp),
                onSelect = selectBuiltIn
            )
            if (corners.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    corners.forEach { corner ->
                        val chosen = activeBuiltIn == corner
                        FilterChip(chosen, { selectBuiltIn(corner) }, label = { Text(corner.description) },
                            leadingIcon = {
                                if (chosen) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp))
                                else BagIcon(width = 12.dp, height = 15.dp)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colors.surface,
                                selectedContainerColor = colors.secondaryContainer,
                                selectedLabelColor = colors.onSecondaryContainer,
                                selectedLeadingIconColor = colors.secondary),
                            border = FilterChipDefaults.filterChipBorder(enabled = true, selected = chosen,
                                borderColor = colors.outlineVariant, selectedBorderColor = colors.secondary, selectedBorderWidth = 1.5.dp))
                    }
                }
            }
            HorizontalDivider(Modifier.padding(top = 18.dp, bottom = 10.dp), color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Custom", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurfaceVariant)
                ColouredButton(
                    onClick = createCustom,
                    fill = colors.secondary,
                    content = colors.onSecondary,
                    modifier = Modifier.height(36.dp),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp)
                ) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    ButtonLabel("New", style = MaterialTheme.typography.titleSmall)
                }
            }
            if (customRows.isNotEmpty()) {
                val fallback = sport.backPosition
                customRows.forEachIndexed { index, saved ->
                    val chosen = selectedCustom?.id == saved.id
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 82.dp, end = 24.dp), color = colors.outlineVariant)
                    Row(Modifier.fillMaxWidth()
                        .background(if (chosen) colors.primaryContainer else colors.surface)
                        .selectable(selected = chosen, role = Role.RadioButton) { selectCustom(saved) }
                        .heightIn(min = 64.dp).padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        TopDownBagCourt(ShotGeometry.bagPose(fallback, saved), saved.sport, Modifier.size(44.dp, 38.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(saved.name, style = MaterialTheme.typography.titleMedium,
                                color = if (chosen) colors.onPrimaryContainer else colors.onSurface,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Caption(saved.detailSummary())
                        }
                        if (chosen) {
                            BagSelectionCheck()
                            Spacer(Modifier.width(4.dp))
                        }
                        IconButton({ editCustom(saved) }) {
                            Icon(Icons.Rounded.Edit, "Edit ${saved.name}", tint = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomBagPositionSheet(initial: CustomBagPosition, editing: Boolean, takenNames: List<String>,
    usageCount: Int = 0, onDelete: (() -> Unit)? = null, close: () -> Unit, save: (CustomBagPosition) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val sport = initial.sport
    val fallback = sport.backPosition
    val maxX = customBagMaxX(sport)
    val maxDepth = customBagMaxDepth(sport)
    var x by remember(initial.id) { mutableFloatStateOf(initial.x.coerceIn(-maxX, maxX)) }
    var fromBack by remember(initial.id) { mutableFloatStateOf(initial.fromBack.coerceIn(0f, maxDepth)) }
    var angleDeg by remember(initial.id) { mutableIntStateOf(initial.angleDeg.coerceIn(-180, 180)) }
    var confirmDelete by remember { mutableStateOf(false) }
    val name = remember(initial.id) { TextFieldState(initial.name, TextRange(0, initial.name.length)) }
    val draft = CustomBagPosition(id = initial.id, name = name.text.toString().trim().ifBlank { initial.name },
        x = x, fromBack = fromBack, angleDeg = angleDeg, sport = sport)
    val duplicate = name.text.isNotBlank() && takenNames.any { it.equals(name.text.toString().trim(), ignoreCase = true) }
    val sideText = customBagSideFull(x)
    val depthText = customBagDepthFull(fromBack, sport)
    val angleText = customBagAngleText(angleDeg)
    ModalBottomSheet(onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = null, containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally)) { BottomSheetDefaults.DragHandle() }
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(if (editing) "Edit bag position" else "New bag position",
                    Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                if (onDelete != null) {
                    IconButton({ confirmDelete = true }) {
                        Icon(AdvancedIcons.Trash, "Delete ${initial.name}", tint = colors.primary)
                    }
                }
                IconButton(close) { Icon(Icons.Rounded.Close, "Close") }
            }
            CustomBagPreviewCourt(fallback, draft)
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PositionSliderRow("Side", sideText, x, -maxX..maxX) { raw ->
                    val snapped = (raw * 10f).roundToInt() / 10f
                    x = if (abs(snapped) < .05f) 0f else snapped
                }
                PositionSliderRow("From back", depthText, fromBack, 0f..maxDepth) { raw ->
                    fromBack = ((raw * 10f).roundToInt() / 10f).coerceIn(0f, maxDepth)
                }
                PositionSliderRow("Rotation", angleText, angleDeg.toFloat(), -180f..180f) { raw ->
                    angleDeg = ((raw / 5f).roundToInt() * 5).coerceIn(-180, 180)
                }
                Spacer(Modifier.height(2.dp))
                Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                    NameField(name, "Position name", duplicate,
                        supportingText = if (duplicate) ({ Text("You already have a position with this name.") }) else null)
                }
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Cancel", close, Modifier.weight(1f))
                    Box(Modifier.weight(1f)) {
                        PrimaryButton(if (editing) "Save" else "Save position", {
                            save(draft.copy(name = name.text.toString().trim()))
                        }, enabled = name.text.isNotBlank() && !duplicate)
                    }
                }
            }
        }
    }
    if (confirmDelete && onDelete != null) {
        AppAlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete “${initial.name}”?") },
            text = if (usageCount > 0) ({
                Text("Used by $usageCount ${if (usageCount == 1) "saved drill" else "saved drills"}.")
            }) else null,
            confirmButton = {
                TextButton({ confirmDelete = false; onDelete() }) { ButtonLabel("Delete") }
            },
            dismissButton = { DialogDismissButton("Keep") { confirmDelete = false } }
        )
    }
}

@Composable
private fun PositionSliderRow(label: String, valueLabel: String, value: Float, range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(valueLabel, style = NumberStyle.Small, color = colors.onSurfaceVariant)
        }
        // The side inset and the gesture exclusion keep the slider ends clear of Android's back swipe.
        Box(Modifier.fillMaxWidth().padding(horizontal = 36.dp).systemGestureExclusion()) {
            Slider(value, onChange, valueRange = range,
                colors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary,
                    inactiveTrackColor = colors.surfaceContainerHighest))
        }
    }
}
