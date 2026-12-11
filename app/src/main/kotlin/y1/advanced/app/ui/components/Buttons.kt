package y1.advanced.app.ui.components

import y1.advanced.app.ui.theme.buttonRim
import y1.advanced.app.ui.theme.buttonShade
import y1.advanced.app.ui.theme.buttonSheen
import y1.advanced.app.ui.theme.washFoot
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*

/** The button's own container must be transparent while [raised], or it hides the gradient. */
@Composable
internal fun Modifier.buttonFinish(raised: Boolean, fill: Color, shape: Shape, interactions: InteractionSource,
    edge: BorderStroke? = null, grey: Boolean = false): Modifier {
    val colors = MaterialTheme.colorScheme
    val press by rememberPressScale(interactions, .97f)
    if (!raised) return this
    val rim = colors.buttonRim
    val gradient = if (grey) listOf(fill, buttonShade(fill)) else listOf(colors.buttonSheen(fill), fill)
    return graphicsLayer { scaleX = press; scaleY = press }
        .background(Brush.verticalGradient(gradient), shape)
        .then(if (edge != null) Modifier.border(edge, shape)
            else Modifier.border(1.dp, Brush.verticalGradient(listOf(rim, rim.copy(alpha = rim.alpha * .15f))), shape))
        .then(WithinConstraints)
}

// Material's touch-target padding reports 48 dp, even for a smaller button. Measuring within the constraints keeps the
// finish at the button's visible size.
private val WithinConstraints = Modifier.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val width = placeable.width.coerceIn(constraints.minWidth, constraints.maxWidth)
    val height = placeable.height.coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(width, height) { placeable.place((width - placeable.width) / 2, (height - placeable.height) / 2) }
}

@Composable
fun ColouredButton(onClick: () -> Unit, fill: Color, content: Color, modifier: Modifier = Modifier,
    enabled: Boolean = true, shape: Shape = MaterialTheme.shapes.medium,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding, body: @Composable RowScope.() -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    Button(onClick, modifier.buttonFinish(enabled, fill, shape, interactions),
        enabled = enabled, shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = content),
        contentPadding = contentPadding, interactionSource = interactions, content = body)
}

@Composable
fun GreyButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = MaterialTheme.shapes.medium, fill: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    edge: BorderStroke? = null, contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    body: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    FilledTonalButton(onClick, modifier.buttonFinish(enabled, fill, shape, interactions, edge, grey = true), enabled = enabled,
        shape = shape, contentPadding = contentPadding, border = if (enabled) null else edge,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.Transparent,
            contentColor = colors.onSurface),
        interactionSource = interactions, content = body)
}

@Composable
fun PrimaryButton(label: String, onClick: () -> Unit, enabled: Boolean = true, large: Boolean = false,
    minHeight: Dp = buttonHeight(large), icon: @Composable (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    ColouredButton(onClick, colors.primary, colors.onPrimary, Modifier.fillMaxWidth().heightIn(min = minHeight),
        enabled = enabled) {
        ButtonIcon(icon, large)
        Text(label, style = buttonText(large))
    }
}

internal fun buttonHeight(large: Boolean) = if (large) 64.dp else 54.dp

/** Two buttons side by side in a bottom bar: as tall as one large button, so the bar keeps its height. */
internal val BarButtonHeight = buttonHeight(large = true)

@Composable private fun buttonText(large: Boolean) =
    MaterialTheme.typography.labelLarge.let { if (large) it.copy(fontSize = 22.sp) else it }

@Composable
private fun ButtonIcon(icon: @Composable (() -> Unit)?, large: Boolean) {
    if (icon == null) return
    if (large) {
        Box(Modifier.size(34.dp).background(LocalContentColor.current.copy(alpha = .17f), CircleShape),
            contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(10.dp))
    } else {
        icon()
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
fun ColumnScope.BottomAction(content: @Composable () -> Unit) {
    Box(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 600.dp).fillMaxWidth()
        .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 2.dp)) { content() }
}

/**
 * A [BottomAction] over the bottom of a list that scrolls on underneath it. Its fill is a little see-through, so the
 * list shows faintly behind it, unless [seeThrough] is off. [onHeight] gets its height, which the list needs as extra
 * bottom padding to scroll its last item clear of it.
 */
@Composable
fun BoxScope.FloatingBottomAction(onHeight: (Dp) -> Unit, seeThrough: Boolean = true, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        .onSizeChanged { onHeight(with(density) { it.height.toDp() }) }
        .background(colors.washFoot.copy(alpha = if (seeThrough) FloatingBarAlpha else 1f))
        // Taps around the button stay on the bar instead of reaching a card underneath.
        .pointerInput(Unit) { detectTapGestures {} }) {
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = .7f))
        BottomAction(content)
    }
}

private const val FloatingBarAlpha = .8f

@Composable
fun SecondaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    minHeight: Dp = 54.dp, onWash: Boolean = false, contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    edge: BorderStroke? = null, icon: @Composable (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    GreyButton(onClick, modifier.heightIn(min = minHeight), enabled = enabled,
        fill = if (onWash) colors.surface else colors.surfaceContainerHighest,
        edge = edge ?: if (onWash) BorderStroke(1.dp, colors.outlineVariant) else null, contentPadding = contentPadding) {
        icon?.let { it(); Spacer(Modifier.width(6.dp)) }
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun CreateButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, large: Boolean = false,
    icon: @Composable (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    ColouredButton(onClick, colors.secondary, colors.onSecondary, modifier.fillMaxWidth().heightIn(min = buttonHeight(large))) {
        ButtonIcon(icon, large)
        Text(label, style = buttonText(large))
    }
}

@Composable
fun MenuValueButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    GreyButton(onClick, modifier.height(40.dp), shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(start = 12.dp, end = 6.dp)) {
        ProvideTextStyle(MaterialTheme.typography.titleSmall) { content() }
    }
}

@Composable
fun DialogDismissButton(label: String, onClick: () -> Unit) {
    TextButton(onClick, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
        Text(label)
    }
}
