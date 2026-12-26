package y1.advanced.app.ui.editor

import y1.advanced.app.ui.components.AdvancedIcons
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

// Hide the handle without cutting off Feed on the right, or hide the entire target badge on the left.
private enum class SwipeAction(val width: Dp) { Copy(56.dp), Remove(76.dp) }

/** The row of a list that shows its Copy or Remove button. Only one row is open at a time. */
@Stable
internal class SwipedRow {
    private var active: SwipeMotion? = null

    internal fun begin(row: SwipeMotion) {
        if (active !== row) close()
        active = row
        row.begin()
    }

    internal fun forget(row: SwipeMotion) {
        if (active === row) active = null
    }

    /** Consume the first tap on the content when a button is showing. */
    fun close(): Boolean {
        val row = active ?: return false
        active = null
        row.close()
        return true
    }
}

/** The open row of [list]. It closes when the list scrolls. */
@Composable
internal fun rememberSwipedRow(list: LazyListState): SwipedRow {
    val swiped = remember(list) { SwipedRow() }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) swiped.close() }
    return swiped
}

/** Observe unhandled taps in the gaps and below the list without consuming scroll or reorder gestures. */
internal fun Modifier.closeSwipeOnBackgroundTap(swiped: SwipedRow) = pointerInput(swiped) {
    awaitEachGesture {
        awaitFirstDown()
        if (waitForUpOrCancellation() != null) swiped.close()
    }
}

private val Settle = spring<Float>(dampingRatio = 1f, stiffness = 650f, visibilityThreshold = .5f)

/** Dragging, settling and the hint all take the same Compose drag lock. Touch takes priority. */
@Stable
internal class SwipeMotion(density: Density, private val scope: CoroutineScope) {
    private val copy = with(density) { SwipeAction.Copy.width.toPx() }
    private val remove = with(density) { SwipeAction.Remove.width.toPx() }
    private val extra = with(density) { 16.dp.toPx() }
    var offset by mutableFloatStateOf(0f)
        private set
    private var direction = 0f
    private var touched = false
    var ready by mutableStateOf(false)
        private set

    val drag = DraggableState { delta ->
        val next = when {
            direction > 0 -> (offset + delta).coerceAtLeast(0f)
            direction < 0 -> (offset + delta).coerceAtMost(0f)
            else -> offset + delta
        }
        // Resist further travel past the button, but follow a reversal immediately.
        val beyond = if (delta > 0f) (next - maxOf(offset, copy)).coerceAtLeast(0f)
            else (next - minOf(offset, -remove)).coerceAtMost(0f)
        offset = (next - .8f * beyond).coerceIn(-remove - extra, copy + extra)
        // Once a button is exposed, the same stroke can close it but never reveal the opposite one.
        if (offset >= copy || offset <= -remove) direction = sign(offset)
    }

    fun begin() {
        touched = true
        ready = false
    }

    fun release(velocity: Float): Boolean {
        val anchor = if (offset > 0f) copy else -remove
        // Project a short distance ahead so a flick and a slow pull share one continuous threshold.
        val progress = offset / anchor
        val projected = progress + (velocity / anchor * .08f).coerceIn(-.5f, .3f)
        val open = projected >= .5f
        settle(if (open) anchor else 0f, velocity)
        return open
    }

    fun close() = settle(0f, 0f)

    private fun settle(target: Float, velocity: Float) {
        direction = sign(target)
        ready = target != 0f
        scope.launch {
            drag.drag {
                // Limit the initial speed to prevent a fast flick from jumping past its destination.
                val distance = target - offset
                val speed = if (velocity * distance > 0f) minOf(abs(velocity), abs(distance) * 20f) else 0f
                animate(offset, target, sign(distance) * speed, Settle) { value, _ -> offset = value }
            }
        }
    }

    suspend fun preview() {
        delay(700)
        if (touched) return
        try {
            drag.drag {
                for (target in listOf(-remove, copy)) {
                    animate(0f, target, animationSpec = tween(320)) { value, _ -> offset = value }
                    delay(420)
                    animate(target, 0f, animationSpec = tween(240)) { value, _ -> offset = value }
                    delay(160)
                }
            }
        } finally {
            if (!touched && offset != 0f) close()
        }
    }
}

/** Swipe to reveal, then tap to act. A tap on the content should first call [SwipedRow.close]. */
@Composable
internal fun StepSwipe(id: String, swiped: SwipedRow, shape: Shape, modifier: Modifier, gesturesEnabled: Boolean = true,
    hint: Boolean = false, onHintDone: () -> Unit = {}, copy: () -> Unit, remove: () -> Unit,
    content: @Composable RowScope.() -> Unit) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val motion = remember(id, density) { SwipeMotion(density, scope) }
    val latestHintDone by rememberUpdatedState(onHintDone)
    DisposableEffect(swiped, motion) { onDispose { swiped.forget(motion) } }
    LaunchedEffect(motion, hint, gesturesEnabled) {
        if (!hint || !gesturesEnabled) return@LaunchedEffect
        motion.preview()
        latestHintDone()
    }

    val shown by remember(motion) {
        derivedStateOf {
            when {
                motion.offset > 0f -> SwipeAction.Copy
                motion.offset < 0f -> SwipeAction.Remove
                else -> null
            }
        }
    }
    Box(modifier.draggable(motion.drag, Orientation.Horizontal, enabled = gesturesEnabled,
        onDragStarted = {
            swiped.begin(motion)
            latestHintDone()
        },
        onDragStopped = { velocity ->
            if (!motion.release(velocity)) swiped.forget(motion)
        }), propagateMinConstraints = true) {
        shown?.let { action ->
            SwipeButton(action, enabled = motion.ready, Modifier.matchParentSize()) {
                if (motion.ready && swiped.close()) {
                    if (action == SwipeAction.Copy) copy() else remove()
                }
            }
        }
        Row(Modifier.graphicsLayer {
            translationX = motion.offset
            this.shape = shape
            clip = translationX != 0f
        }, content = content)
    }
}

@Composable
private fun SwipeButton(action: SwipeAction, enabled: Boolean, modifier: Modifier, click: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val copying = action == SwipeAction.Copy
    val tint = if (copying) colors.onSecondary else colors.onError
    val edge = if (copying) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight
    Box(modifier, contentAlignment = edge) {
        // Extend the colour under the moving corners, without a hairline at the opposite edge.
        Spacer(Modifier.fillMaxHeight().fillMaxWidth(.5f).background(if (copying) colors.secondary else colors.error))
        Column(Modifier.width(action.width).fillMaxHeight()
            .clickable(enabled, role = Role.Button, onClick = click),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(if (copying) Icons.Rounded.ContentCopy else AdvancedIcons.Trash, null, Modifier.size(20.dp), tint = tint)
            Text(if (copying) "Copy" else "Remove", color = tint, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}
