package y1.advanced.app.ui.home

import y1.advanced.app.data.Sport
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.icon
import y1.advanced.app.ui.theme.sportAccent
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** The first thing a new user sees: a sport to pick before anything else. It closes only by picking one. */
@Composable
internal fun WelcomeDialog(choose: (Sport) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Dialog({}, DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surface, tonalElevation = 2.dp) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                val mark = remember(colors.onSurface) { AdvancedIcons.y1Mark(colors.onSurface) }
                Image(mark, null, Modifier.size(64.dp, 44.dp))
                Spacer(Modifier.height(18.dp))
                Text("Welcome to Y1 Advanced!", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall, color = colors.onSurface, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("Pick your sport", style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                Spacer(Modifier.height(22.dp))
                SportChoices(null, choose)
            }
        }
    }
}

/** The welcome's two sport buttons on their own, opened from the top of Home. Outside or Back keeps [current]. */
@Composable
internal fun SportDialog(current: Sport, choose: (Sport) -> Unit, dismiss: () -> Unit) {
    Dialog(dismiss) {
        Surface(Modifier.semantics { paneTitle = "Change sport" }, shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            SportChoices(current, choose, Modifier.padding(20.dp))
        }
    }
}

@Composable
private fun SportChoices(current: Sport?, choose: (Sport) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Sport.entries.forEach { SportChoice(it, it == current, Modifier.weight(1f)) { choose(it) } }
    }
}

/** A sport in its own colour. The [current] one has a solid edge and a check. */
@Composable
private fun SportChoice(sport: Sport, current: Boolean, modifier: Modifier, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val accent = colors.sportAccent(sport)
    val shape = MaterialTheme.shapes.large
    Surface(choose, modifier.heightIn(min = 112.dp).semantics { selected = current }, shape = shape,
        color = accent.copy(alpha = if (current) .14f else .08f),
        border = if (current) BorderStroke(2.5.dp, accent) else BorderStroke(1.5.dp, accent.copy(alpha = .45f))) {
        Box {
            Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Icon(sport.icon, null, Modifier.size(44.dp), tint = accent)
                Spacer(Modifier.height(10.dp))
                Text(sport.label, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            }
            if (current) {
                Icon(Icons.Rounded.CheckCircle, "Selected", Modifier.align(Alignment.TopEnd).padding(8.dp).size(20.dp),
                    tint = accent)
            }
        }
    }
}

/**
 * Dims the screen except [target], the sport switcher in root coordinates, and says that is where the sport
 * changes. Tapping the target calls [open]; tapping anywhere else, Got it included, calls [done].
 */
@Composable
internal fun SportTip(target: Rect, open: () -> Unit, done: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val hole = target.translate(-origin)
    val radius = with(density) { 18.dp.toPx() }
    val pulse by rememberInfiniteTransition(label = "sport tip")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing)), label = "pulse")
    Box(Modifier.fillMaxSize()
        .onGloballyPositioned { origin = it.positionInRoot() }
        // A tap anywhere else ends the tip too, and stops here so the screen underneath does not take it.
        .pointerInput(done) { detectTapGestures { done() } }
        .drawBehind {
            val cut = RoundRect(hole, CornerRadius(radius))
            drawPath(Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(Offset.Zero, size))
                addRoundRect(cut)
            }, Color.Black.copy(alpha = .58f))
            drawRoundRect(TipRing, hole.topLeft, hole.size, CornerRadius(radius), style = Stroke(2.dp.toPx()))
            val grow = 10.dp.toPx() * pulse
            drawRoundRect(TipRing.copy(alpha = (1f - pulse) * .8f), hole.topLeft - Offset(grow, grow),
                hole.size.copy(hole.width + 2 * grow, hole.height + 2 * grow), CornerRadius(radius + grow),
                style = Stroke(3.dp.toPx()))
        }) {
        with(density) {
            Box(Modifier.offset { IntOffset(hole.left.toInt(), hole.top.toInt()) }
                .size(hole.width.toDp(), hole.height.toDp()).clip(RoundedCornerShape(18.dp))
                .semantics { contentDescription = "Change sport" }
                .clickable(role = Role.Button, onClickLabel = "Change sport", onClick = open))
            Column(Modifier.offset { IntOffset(0, (hole.bottom + 14.dp.toPx()).toInt()) }
                .padding(horizontal = 18.dp).widthIn(max = 360.dp)) {
                // Points up at the target.
                Box(Modifier.padding(start = (hole.center.x.toDp() - 18.dp - 8.dp).coerceIn(12.dp, 300.dp))
                    .size(16.dp, 8.dp).drawBehind {
                        drawPath(Path().apply {
                            moveTo(0f, size.height); lineTo(size.width / 2, 0f); lineTo(size.width, size.height); close()
                        }, colors.surface)
                    })
                Surface(shape = MaterialTheme.shapes.large, color = colors.surface, shadowElevation = 6.dp) {
                    Column(Modifier.padding(start = 18.dp, end = 10.dp, top = 16.dp, bottom = 6.dp)) {
                        Text("Switch sport here", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                        Spacer(Modifier.height(4.dp))
                        Text("Tap the top of the screen at any time to change between Tennis and Padel.",
                            Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant)
                        TextButton(done, Modifier.align(Alignment.End)) { Text("Got it") }
                    }
                }
            }
        }
    }
}

// White shows on the dimmed screen around the target in either sport.
private val TipRing = Color.White
