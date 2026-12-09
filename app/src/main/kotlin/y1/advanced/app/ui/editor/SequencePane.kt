package y1.advanced.app.ui.editor

import y1.advanced.app.ui.theme.sequencePanel
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun rememberEditorExpansion(drillId: String): AnchoredDraggableState<Boolean> {
    val density = LocalDensity.current
    val decay = rememberSplineBasedDecay<Float>()
    fun state(expanded: Boolean) = AnchoredDraggableState(initialValue = expanded,
        positionalThreshold = { it * .4f }, velocityThreshold = { with(density) { 180.dp.toPx() } },
        snapAnimationSpec = tween<Float>(220), decayAnimationSpec = decay)
    return rememberSaveable(drillId, saver = Saver(save = { it.settledValue }, restore = { state(it) })) { state(false) }
}

/** The court and the expandable panel shared by the Sequence and Drill pattern editors. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DrillEditorPane(modifier: Modifier, expansion: AnchoredDraggableState<Boolean>, title: String,
    expandLabel: String, leading: (@Composable () -> Unit)? = null, actions: @Composable () -> Unit,
    court: @Composable () -> Unit, contentInset: Dp = 16.dp, aspect: Float = CourtAspect,
    content: @Composable ColumnScope.(extraHeight: Dp) -> Unit) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier) {
        val contentWidth = (maxWidth - 32.dp).coerceAtLeast(0.dp)
        val wide = contentWidth > maxHeight
        val extent = if (wide) maxWidth / 2 else minOf(maxHeight / 2, minOf(contentWidth, 460.dp) / aspect)
        val pixels = with(density) { extent.toPx() }
        val anchors = remember(pixels) { DraggableAnchors { true at 0f; false at pixels } }
        SideEffect { expansion.updateAnchors(anchors, expansion.targetValue) }
        val expanded = expansion.targetValue
        val offset = expansion.offset
        val visible = if (offset.isNaN()) { if (expanded) 0.dp else extent }
            else with(density) { offset.coerceIn(0f, pixels).toDp() }

        // Clip the covered part of the court. Its drawing and targets stay in place.
        if (visible > 0.dp) {
            val window = if (wide) Modifier.width(visible).fillMaxHeight() else Modifier.fillMaxWidth().height(visible)
            Box(window.clipToBounds()) {
                val fullCourt = if (wide) Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(extent).fillMaxHeight()
                    else Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).height(extent)
                Box(fullCourt) { court() }
            }
        }
        val inset = if (wide) Modifier.padding(start = visible) else Modifier.padding(top = visible)
        Column(Modifier.fillMaxSize().then(inset).background(colors.sequencePanel)) {
            val label = if (expanded) "Show court" else expandLabel
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .anchoredDraggable(expansion, if (wide) Orientation.Horizontal else Orientation.Vertical)
                .clickable(role = Role.Button, onClickLabel = label) { scope.launch { expansion.animateTo(!expanded) } }
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .padding(horizontal = if (leading != null) 4.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    leading?.invoke()
                    Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val handle = if (wide) Modifier.size(5.dp, 26.dp) else Modifier.size(40.dp, 5.dp)
                Spacer(Modifier.padding(horizontal = if (leading == null) 8.dp else 4.dp).then(handle).background(colors.outline, CircleShape))
                // Equal side widths keep the handle centred as the controls change.
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    actions()
                }
            }
            Column(Modifier.fillMaxSize().padding(horizontal = contentInset)) {
                content(if (wide) 0.dp else extent - visible)
            }
        }
    }
}
