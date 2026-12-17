package y1.advanced.app.ui.editor

import y1.advanced.app.data.DrillState
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.SecondsUnit
import y1.advanced.app.data.Step
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.bobKeyframes
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.sequencePanel
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.*
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val nodeSize = 48.dp
private val groupPadding = 6.dp
private val memberGap = 4.dp
internal fun stateHeight(state: DrillState) = if (state.members.size == 1) nodeSize else nodeSize + groupPadding * 2
internal fun stateWidth(state: DrillState): Dp {
    val count = state.members.size.coerceAtMost(4)
    return if (count == 1) nodeSize else nodeSize * count + memberGap * (count - 1) + groupPadding * 2
}

/** The board where the user places the shots of a dynamic drill and connects them. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RandomGraphBoard(graph: RandomGraph, pan: Offset, selected: List<String>, modifier: Modifier,
    copiedId: String?, centerOnStart: () -> Unit, grouping: Boolean, panBy: (Offset) -> Unit, move: (DrillState, Offset) -> Unit,
    pick: (DrillState, Step?) -> Unit, openConnections: (DrillState) -> Unit, connect: (DrillState, DrillState) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current.density
    val haptics = LocalHapticFeedback.current
    var moving by remember { mutableStateOf<String?>(null) }
    var linking by remember { mutableStateOf<String?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var initialPan by remember { mutableStateOf(Offset.Zero) }
    var boardSize by remember { mutableStateOf(IntSize.Zero) }
    var dragged by remember { mutableStateOf(false) }
    val latestPan by rememberUpdatedState(pan)
    val onCenter by rememberUpdatedState(centerOnStart)
    val onPan by rememberUpdatedState(panBy)
    val delta = finger - origin - (pan - initialPan) * density
    val scrollZone = 40f * density
    fun edgeSpeed(position: Float, size: Int): Float {
        val band = min(scrollZone, size / 2f)
        if (band <= 0) return 0f
        return when {
            position < band -> ((band - position) / band).coerceAtMost(1f)
            position > size - band -> ((size - band - position) / band).coerceAtLeast(-1f)
            else -> 0f
        }
    }
    val speed = if (dragged) Offset(edgeSpeed(finger.x, boardSize.width), edgeSpeed(finger.y, boardSize.height)) else Offset.Zero
    val velocity by rememberUpdatedState(speed)
    LaunchedEffect(speed != Offset.Zero) {
        if (speed == Offset.Zero) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val seconds = (now - previous).coerceAtMost(50_000_000L) / 1_000_000_000f
                onPan(velocity * (360f * seconds))
                previous = now
            }
        }
    }
    val bob = remember(copiedId) { Animatable(0f) }
    LaunchedEffect(copiedId) {
        // Wait for the shot editor to slide away.
        if (copiedId != null) bob.animateTo(0f, bobKeyframes(wait = 180))
    }
    val centres = graph.states.associate { state ->
        val lift = if (state.id == copiedId) bob.value else 0f
        state.id to ((Offset(state.x, state.y + lift) + pan) * density + if (moving == state.id) delta else Offset.Zero)
    }
    fun hit(point: Offset): DrillState? = graph.states.asReversed().firstOrNull { state ->
        val fromCenter = point - centres.getValue(state.id)
        abs(fromCenter.x) <= stateWidth(state).value * density / 2 && abs(fromCenter.y) <= stateHeight(state).value * density / 2
    }
    val hitTest by rememberUpdatedState { point: Offset -> hit(point) }
    val labelSpots = remember { mutableListOf<Pair<Rect, String>>() }
    val onOpenConnections by rememberUpdatedState(openConnections)
    val states by rememberUpdatedState(graph.states)
    val onMove by rememberUpdatedState(move)
    val onConnect by rememberUpdatedState(connect)
    fun onBoard(point: Offset) = Offset(point.x.coerceIn(0f, boardSize.width.toFloat()),
        point.y.coerceIn(0f, boardSize.height.toFloat()))
    val hover = if (linking != null) hit(onBoard(finger))?.id else null
    val measure = rememberTextMeasurer()
    val labelStyle = NumberStyle.Chance
    Box(modifier.onSizeChanged { boardSize = it }.clipToBounds().background(colors.sequencePanel).pointerInput(grouping, density) {
        if (grouping) return@pointerInput
        try {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val source = hitTest(down.position) ?: return@awaitEachGesture
                // Observe before the target's click handler, so a quick release still edits the shot.
                val first = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    var change: PointerInputChange
                    do {
                        change = awaitPointerEvent(PointerEventPass.Initial).changes.first { it.id == down.id }
                    } while (change.pressed && (change.position - down.position).getDistance() < viewConfiguration.touchSlop)
                    change
                }
                if (first != null && !first.pressed) return@awaitEachGesture
                origin = down.position
                initialPan = latestPan
                if (first == null) {
                    linking = source.id
                    finger = down.position
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                } else {
                    first.consume()
                    moving = source.id
                    finger = first.position
                    dragged = true
                }
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                    pointer.consume()
                    if (event.changes.size > 1) break
                    finger = pointer.position
                    if ((finger - origin).getDistance() >= viewConfiguration.touchSlop) dragged = true
                    if (!pointer.pressed) {
                        if (moving != null) onMove(source, (finger - origin) / density - (latestPan - initialPan))
                        else if (dragged) hitTest(onBoard(finger))?.let { dest ->
                            if (dest.id != source.id) onConnect(source, dest)
                        }
                        break
                    }
                }
                moving = null
                linking = null
                dragged = false
            }
        } finally {
            moving = null
            linking = null
            dragged = false
        }
    }) {
        Canvas(Modifier.matchParentSize().semantics {
            if (graph.start != null) {
                contentDescription = "Drill pattern board"
                customActions = listOf(CustomAccessibilityAction("Center on starting shot") { onCenter(); true })
            }
        }.pointerInput(density) {
            detectDragGestures { change, distance -> change.consume(); onPan(distance / density) }
        }.pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { onCenter() }) { at ->
                val reach = 8.dp.toPx()
                labelSpots.firstOrNull { (box, _) -> box.inflate(reach).contains(at) }?.let { (_, id) ->
                    states.find { it.id == id }?.let(onOpenConnections)
                }
            }
        }) {
            val grid = 20.dp.toPx()
            var x = (pan.x * density) % grid
            while (x < size.width) {
                var y = (pan.y * density) % grid
                while (y < size.height) {
                    drawCircle(colors.outlineVariant, 1.dp.toPx(), Offset(x, y))
                    y += grid
                }
                x += grid
            }
            val byId = graph.states.associateBy { it.id }
            val startId = graph.start?.id
            labelSpots.clear()
            for (state in graph.states) for ((to, percent) in state.exits) {
                if (to == state.id && percent == 0) continue
                val destination = byId.getValue(to)
                val label = drawRoute(graph, startId, selected, state, destination, centres,
                    if (linking != null || percent == 0) colors.outline else colors.onSurfaceVariant,
                    colors.surface, colors.outlineVariant, measure,
                    labelStyle.copy(color = if (percent == 0) colors.onSurfaceVariant else colors.onSurface), percent,
                    state.extraTo(to))
                if (label != null) labelSpots += label to state.id
            }
            linking?.let { id ->
                val end = hover?.let { centres.getValue(it) } ?: onBoard(finger)
                drawLine(colors.secondary, centres.getValue(id), end, strokeWidth = 3.dp.toPx())
                drawCircle(colors.secondary, 5.dp.toPx(), end)
            }
        }
        if (graph.states.isEmpty()) {
            Caption("Add a target from the court.", Modifier.align(Alignment.Center))
        } else if (!grouping && linking == null && graph.states.size > 1 &&
            centres.values.all { it.y < boardSize.height - 96 * density }) {
            val hint = when {
                graph.states.all { state -> state.chances.keys.all { it == state.id } } ->
                    "Hold and drag to link. Group for random shots."
                graph.states.any { state -> state.chances.any { (id, chance) -> id != state.id && chance == 0 } } ->
                    "Tap a percentage to change the odds."
                else -> null
            }
            if (hint != null) Caption(hint, Modifier.align(Alignment.BottomCenter)
                .background(colors.sequencePanel).padding(horizontal = 12.dp, vertical = 6.dp))
        }
        for (state in graph.states) key(state.id) {
            val center = centres.getValue(state.id)
            val width = stateWidth(state)
            val height = stateHeight(state)
            val grouped = state.members.size > 1
            val active = state.id in selected || state.id == linking || state.id == hover
            val shape = if (grouped) MaterialTheme.shapes.medium else CircleShape
            Box(Modifier.offset { IntOffset((center.x - width.toPx()/2).roundToInt(), (center.y - height.toPx()/2).roundToInt()) }
                .size(width, height)) {
                Row(Modifier.fillMaxSize().background(if (grouped || active) colors.secondaryContainer else colors.surface, shape)
                    .border(if (active) 3.dp else 1.5.dp, if (active) colors.secondary else colors.outline, shape),
                    horizontalArrangement = Arrangement.spacedBy(memberGap, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically) {
                    // No double-tap wait while grouping, so taps select at once.
                    fun Modifier.nodeTap(member: Step?) = if (grouping) clickable(role = Role.Button) { pick(state, member) }
                        else combinedClickable(role = Role.Button, onDoubleClick = centerOnStart) { pick(state, member) }
                    val visible = if (state.members.size > 4) 3 else state.members.size
                    for (member in state.members.take(visible)) {
                        val number = state.memberNumber(member)
                        Box(Modifier.requiredSize(nodeSize)
                            .nodeTap(member)
                            .semantics {
                                contentDescription = listOfNotNull(
                                    "Target $number",
                                    "${member.count} balls".takeIf { member.count > 1 },
                                    graph.badge(state).takeIf { it.isNotEmpty() }
                                ).joinToString(", ")
                                if (active) stateDescription = "Selected"
                            }, contentAlignment = Alignment.Center) {
                            if (grouped) Box(Modifier.fillMaxSize().background(colors.surface, CircleShape)
                                .border(1.5.dp, colors.outline, CircleShape))
                            Text(member.target.toString(), style = NumberStyle.Medium, color = colors.onSurface)
                            if (grouped && member.count > 1) CountBadge(member.count, halo = colors.secondaryContainer)
                            if (grouped) LetterBadge(state.memberLetter(member))
                        }
                    }
                    if (visible < state.members.size) Box(Modifier.requiredSize(nodeSize)
                        .nodeTap(null)
                        .semantics { contentDescription = "All targets in group" }, contentAlignment = Alignment.Center) {
                        Text("+${state.members.size - visible}", style = NumberStyle.Small)
                    }
                }
                if (!grouped && state.members.single().count > 1) {
                    CountBadge(state.members.single().count, halo = colors.sequencePanel)
                }
                val lastHasBadge = grouped && state.members.size <= 4 && state.memberLetter(state.members.last()).isNotEmpty()
                LetterBadge(graph.badge(state), drop = if (lastHasBadge) 21.dp else 5.dp)
                if (state.id in selected) Icon(Icons.Rounded.Check, "Selected",
                    Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-6).dp)
                        .size(20.dp).background(colors.secondary, CircleShape).padding(3.dp), tint = colors.onSecondary)
                if (state.id == graph.start?.id) Icon(Icons.Rounded.Flag, "Starting shot",
                    Modifier.align(Alignment.TopStart).offset(x = (-6).dp, y = (-9).dp)
                        .size(20.dp).background(colors.secondary, CircleShape).padding(3.dp), tint = colors.onSecondary)
            }
        }
    }
}

@Composable
private fun BoxScope.CountBadge(count: Int, halo: Color) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.align(Alignment.BottomStart).offset(x = (-5).dp, y = 5.dp)
        .background(colors.primaryContainer, CircleShape).border(2.dp, halo, CircleShape)
        .heightIn(min = 22.dp).widthIn(min = 22.dp).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center) {
        Text("${count}×", style = MaterialTheme.typography.labelSmall, color = colors.onPrimaryContainer)
    }
}

@Composable
private fun BoxScope.LetterBadge(letter: String, drop: Dp = 5.dp) {
    if (letter.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Box(Modifier.align(Alignment.BottomEnd).offset(x = 5.dp, y = drop)
        .background(colors.onSurface, CircleShape).border(2.dp, colors.sequencePanel, CircleShape)
        .heightIn(min = 22.dp).widthIn(min = 22.dp).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center) {
        Text(letter, style = MaterialTheme.typography.labelSmall, color = colors.surface)
    }
}

/** [hw] and [hh] are half-extents and [cr] the corner radius; [dir] is a unit vector. */
private fun roundedRectDistance(hw: Float, hh: Float, cr: Float, dir: Offset): Float {
    val ax = abs(dir.x)
    val ay = abs(dir.y)
    val rectDist = min(if (ax > 1e-6f) hw / ax else Float.MAX_VALUE, if (ay > 1e-6f) hh / ay else Float.MAX_VALUE)
    val px = rectDist * ax
    val py = rectDist * ay
    val ix = (hw - cr).coerceAtLeast(0f)
    val iy = (hh - cr).coerceAtLeast(0f)
    if (px <= ix || py <= iy) return rectDist
    // Where the ray meets the quarter-circle corner centred at (ix, iy) with radius cr.
    val b = ix * ax + iy * ay
    val c = ix * ix + iy * iy - cr * cr
    val disc = (b * b - c).coerceAtLeast(0f)
    return b + sqrt(disc)
}

private fun DrawScope.drawRoute(graph: RandomGraph, startId: String?, selected: List<String>,
    source: DrillState, target: DrillState, centres: Map<String, Offset>,
    ink: Color, ground: Color, rim: Color, measure: TextMeasurer, style: TextStyle, percent: Int, extraSeconds: Int = 0): Rect? {
    val a = centres.getValue(source.id)
    val b = centres.getValue(target.id)
    val h = stateHeight(source).toPx() / 2
    val w = stateWidth(source).toPx() / 2
    val path = Path()
    val end: Offset
    val beforeEnd: Offset
    val caption: Offset
    if (source.id == target.id) {
        val side = if (a.x + w + 48.dp.toPx() < size.width) 1 else -1
        val start = a + Offset(w * .70f * side, -h * .74f)
        end = a + Offset(w * side, 0f)
        val outer = a.x + side * (w + 36.dp.toPx())
        beforeEnd = Offset(outer, end.y + 5.dp.toPx())
        path.moveTo(start.x, start.y)
        path.cubicTo(outer, start.y - 37.dp.toPx(), beforeEnd.x, beforeEnd.y, end.x, end.y)
        caption = Offset(a.x + side * (w + 19.dp.toPx()), a.y - 30.dp.toPx())
    } else {
        val vector = b - a
        if (vector.getDistance() < 1f) return null
        val unit = vector / vector.getDistance()
        // A straight link across three shots would hide its percentage behind the middle shot.
        val middle = (a + b) / 2f
        val blocked = graph.states.any { state ->
            val gap = centres.getValue(state.id) - middle
            state.id != source.id && state.id != target.id &&
                abs(gap.x) < stateWidth(state).toPx() / 2 + 20.dp.toPx() &&
                abs(gap.y) < stateHeight(state).toPx() / 2 + 12.dp.toPx()
        }
        val paired = source.id in target.exits
        val bend = when {
            blocked -> if (!paired && unit.x < 0f) -84.dp.toPx() else 84.dp.toPx()
            paired -> min(38.dp.toPx(), vector.getDistance() * .22f)
            else -> 0f
        }
        val control = middle + Offset(-unit.y, unit.x) * bend
        fun boundary(state: DrillState, centre: Offset): Offset {
            val ray = control - centre
            val dist = ray.getDistance()
            if (dist < 1e-4f) return centre
            val direction = ray / dist
            val halfHeight = stateHeight(state).toPx() / 2
            val radius = if (state.members.size == 1) halfHeight
                else roundedRectDistance(stateWidth(state).toPx() / 2, halfHeight, 16.dp.toPx(), direction)
            // Leave extra clearance only at corners that show a badge.
            val atCorner = abs(direction.x) in 0.25f..0.97f
            val hasBadge = atCorner && when {
                direction.x < 0f && direction.y < 0f -> state.id == startId
                direction.x > 0f && direction.y < 0f -> state.id in selected
                direction.x < 0f && direction.y > 0f -> state.members.size == 1 && state.members.single().count > 1
                direction.x > 0f && direction.y > 0f -> graph.badge(state).isNotEmpty()
                else -> false
            }
            val gap = if (state.id == target.id && hasBadge) 11.dp else 1.5.dp
            return centre + direction * (radius + gap.toPx())
        }
        val start = boundary(source, a)
        end = boundary(target, b)
        beforeEnd = control
        path.moveTo(start.x, start.y)
        path.quadraticTo(control.x, control.y, end.x, end.y)
        caption = (start + control * 2f + end) / 4f
    }
    val dash = if (percent == 0) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null
    drawPath(path, ink, style = Stroke(1.5.dp.toPx(), pathEffect = dash))
    val tangent = end - beforeEnd
    if (tangent.getDistance() > 0f) {
        val back = tangent / tangent.getDistance() * 8.dp.toPx()
        val wing = Offset(-back.y, back.x) * .48f
        val tail = end - back
        drawPath(Path().apply {
            moveTo(end.x, end.y)
            lineTo(tail.x + wing.x, tail.y + wing.y)
            lineTo(tail.x - wing.x, tail.y - wing.y)
            close()
        }, ink)
    }
    val label = measure.measure(if (extraSeconds > 0) "$percent% · +$extraSeconds$SecondsUnit" else "$percent%", style)
    val at = caption - Offset(label.size.width / 2f, label.size.height / 2f)
    val pill = Rect(at, Size(label.size.width.toFloat(), label.size.height.toFloat()))
        .let { Rect(it.left - 7.dp.toPx(), it.top - 3.dp.toPx(), it.right + 7.dp.toPx(), it.bottom + 3.dp.toPx()) }
    val corner = CornerRadius(pill.height / 2)
    drawRoundRect(ground, pill.topLeft, pill.size, corner)
    drawRoundRect(rim, pill.topLeft, pill.size, corner, style = Stroke(1.dp.toPx()))
    drawText(label, topLeft = at)
    return pill
}
