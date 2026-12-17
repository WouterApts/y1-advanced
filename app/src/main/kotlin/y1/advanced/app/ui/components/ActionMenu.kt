package y1.advanced.app.ui.components

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/** A long press opens the same centred dialog for drill and training cards. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardActionsDialog(name: String, onDismiss: () -> Unit, section: String? = null,
    content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surface) {
            Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 10.dp)) {
                        if (section != null) {
                            Text(section, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            FittedTitle(name, scale = .9f, modifier = Modifier.semantics { heading() })
                        } else {
                            Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Column(Modifier.padding(horizontal = 12.dp), content = content)
                }
                Box(Modifier.align(Alignment.End).padding(end = 16.dp, top = 8.dp)) {
                    DialogDismissButton("Cancel", onDismiss)
                }
            }
        }
    }
}

/** Align with the action label after Material's 12 dp inset, 24 dp icon and 12 dp gap. */
@Composable
internal fun ActionGroupDivider() {
    HorizontalDivider(Modifier.padding(start = 48.dp, end = 12.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .65f))
}

/** The small menu behind the ⋮ button of a drill card or a training. */
@Composable
internal fun ActionMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    DropdownMenu(expanded, onDismiss, shape = MaterialTheme.shapes.medium, containerColor = colors.surface,
        tonalElevation = 0.dp, shadowElevation = MenuShadow, border = BorderStroke(1.dp, colors.outlineVariant),
        content = content)
}

/** Material's dropdown prefers the space below its anchor. On the drill bar, open towards the court. */
@Composable
internal fun AboveButtonMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = expanded
    if (!visible.currentState && !expanded) return

    val colors = MaterialTheme.colorScheme
    val position = remember { AboveButtonPosition() }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)) {
        // Match Material 3's DropdownMenu, including holding the full size while it fades out.
        val transition = rememberTransition(visible, label = "Drill actions")
        val scale by transition.animateFloat(transitionSpec = {
            if (targetState) tween(120, easing = LinearOutSlowInEasing) else tween(1, delayMillis = 74)
        }, label = "Scale") { if (it) 1f else .8f }
        val opacity by transition.animateFloat(transitionSpec = {
            tween(if (targetState) 30 else 75)
        }, label = "Opacity") { if (it) 1f else 0f }
        Surface(Modifier.graphicsLayer {
            transformOrigin = position.origin
            scaleX = scale
            scaleY = scale
            alpha = opacity
        }, shape = MaterialTheme.shapes.medium, color = colors.surface,
            shadowElevation = MenuShadow, border = BorderStroke(1.dp, colors.outlineVariant)) {
            Column(Modifier.width(IntrinsicSize.Max).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                content = content)
        }
    }
}

private class AboveButtonPosition : PopupPositionProvider {
    var origin by mutableStateOf(TransformOrigin.Center)
        private set

    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
        popupContentSize: IntSize): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left else anchorBounds.right - popupContentSize.width
        val above = anchorBounds.top - popupContentSize.height
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        val y = if (above >= 0) above else anchorBounds.bottom
        val offset = IntOffset(x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)), y.coerceIn(0, maxY))
        val button = anchorBounds.center - offset
        origin = TransformOrigin(
            (button.x.toFloat() / popupContentSize.width.coerceAtLeast(1)).coerceIn(0f, 1f),
            (button.y.toFloat() / popupContentSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
        )
        return offset
    }
}

@Composable
internal fun ActionMenuItem(label: String, icon: ImageVector, onClick: () -> Unit, destructive: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val ink = if (destructive) colors.primary else colors.onSurface
    DropdownMenuItem(text = { Text(label) }, onClick = onClick, leadingIcon = { Icon(icon, null) },
        colors = MenuDefaults.itemColors(textColor = ink,
            leadingIconColor = if (destructive) colors.primary else colors.onSurfaceVariant))
}

@Composable
internal fun ActionMenuDivider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

/** Compose's popup window has room for a shadow up to 8 dp deep. It cuts off a deeper shadow. */
private val MenuShadow = 8.dp
