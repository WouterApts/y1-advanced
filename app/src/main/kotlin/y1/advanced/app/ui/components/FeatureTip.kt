package y1.advanced.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/** Something a tip points at. A tap on it does [open], which [action] describes. */
internal class TipTarget(val bounds: Rect, val action: String, val open: () -> Unit)

@Composable
internal fun FeatureTip(target: Rect, title: String, message: String, action: String, open: () -> Unit, done: () -> Unit) =
    FeatureTip(listOf(TipTarget(target, action, open)), target, title, message, done)

/** Dims the screen around [highlight], which holds the [targets]. */
@Composable
internal fun FeatureTip(targets: List<TipTarget>, highlight: Rect, title: String, message: String, done: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val hole = highlight.translate(-origin)
    val radius = with(density) { 18.dp.toPx() }
    val pulse by rememberInfiniteTransition(label = "feature tip")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing)), label = "pulse")
    Box(Modifier.fillMaxSize()
        .onGloballyPositioned { origin = it.positionInRoot() }
        .pointerInput(done) { detectTapGestures { done() } }
        .drawBehind {
            val cut = RoundRect(hole, CornerRadius(radius))
            drawPath(Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(Offset.Zero, size).inflate(BarReach.toPx()))
                addRoundRect(cut)
            }, Color.Black.copy(alpha = .58f))
            drawRoundRect(TipRing, hole.topLeft, hole.size, CornerRadius(radius), style = Stroke(2.dp.toPx()))
            val grow = 10.dp.toPx() * pulse
            drawRoundRect(TipRing.copy(alpha = (1f - pulse) * .8f), hole.topLeft - Offset(grow, grow),
                hole.size.copy(hole.width + 2 * grow, hole.height + 2 * grow), CornerRadius(radius + grow),
                style = Stroke(3.dp.toPx()))
        }) {
        with(density) {
            for (target in targets) {
                val bounds = target.bounds.translate(-origin)
                Box(Modifier.offset { IntOffset(bounds.left.toInt(), bounds.top.toInt()) }
                    .size(bounds.width.toDp(), bounds.height.toDp()).clip(RoundedCornerShape(18.dp))
                    .semantics { contentDescription = target.action }
                    .clickable(role = Role.Button, onClickLabel = target.action, onClick = target.open))
            }
            // The card sits below the highlight, or above it if the screen is too short for that.
            Layout(content = {
                Box(Modifier.size(16.dp, 8.dp).drawBehind {
                    drawPath(Path().apply {
                        moveTo(0f, size.height); lineTo(size.width / 2, 0f); lineTo(size.width, size.height); close()
                    }, colors.surface)
                })
                Surface(shape = MaterialTheme.shapes.large, color = colors.surface, shadowElevation = 6.dp) {
                    Column(Modifier.padding(start = 18.dp, end = 10.dp, top = 16.dp, bottom = 6.dp)) {
                        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                        Spacer(Modifier.height(4.dp))
                        Text(message,
                            Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant)
                        TextButton(done, Modifier.align(Alignment.End)) { ButtonLabel("Got it") }
                    }
                }
            }) { (arrowPart, cardPart), constraints ->
                val side = 18.dp.roundToPx()
                val arrow = arrowPart.measure(Constraints())
                val card = cardPart.measure(Constraints(maxWidth = (constraints.maxWidth - 2 * side).coerceIn(0, 360.dp.roundToPx())))
                val arrowX = side + (hole.center.x.toDp() - 18.dp - 8.dp).coerceIn(12.dp, 300.dp).roundToPx()
                val gap = 14.dp.toPx()
                val below = (hole.bottom + gap).toInt()
                layout(constraints.maxWidth, constraints.maxHeight) {
                    if (below + arrow.height + card.height <= constraints.maxHeight) {
                        arrow.place(arrowX, below)
                        card.place(side, below + arrow.height)
                    } else {
                        val top = (hole.top - gap).toInt() - arrow.height
                        arrow.placeWithLayer(arrowX, top) { rotationZ = 180f }
                        card.place(side, (top - card.height).coerceAtLeast(0))
                    }
                }
            }
        }
    }
}

private val TipRing = Color.White

/** The tip sits between the system bars. Its dimming draws this far past its own edges, so it covers them too. */
private val BarReach = 200.dp
