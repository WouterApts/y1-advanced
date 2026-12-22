package y1.advanced.app.ui.components

import y1.advanced.app.ui.theme.easedVerticalGradient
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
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
        .background(Brush.easedVerticalGradient(gradient), shape)
        .then(if (edge != null) Modifier.border(edge, shape)
            else Modifier.border(1.dp, Brush.easedVerticalGradient(listOf(rim, rim.copy(alpha = rim.alpha * .15f))), shape))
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
        ButtonLabel(label, style = buttonText(large))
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
        ButtonLabel(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun CreateButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, large: Boolean = false,
    icon: @Composable (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    ColouredButton(onClick, colors.secondary, colors.onSecondary, modifier.fillMaxWidth().heightIn(min = buttonHeight(large))) {
        ButtonIcon(icon, large)
        ButtonLabel(label, style = buttonText(large))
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
        ButtonLabel(label)
    }
}

/**
 * A button's text, always on one line. Where the button is too narrow, the text shrinks, down to [MinLabelScale] of its
 * size, and only then is cut off with an ellipsis.
 */
@Composable
fun ButtonLabel(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current) {
    val measurer = rememberTextMeasurer()
    val merged = LocalTextStyle.current.merge(style)
    val ink = color.takeOrElse { merged.color.takeOrElse { LocalContentColor.current } }
    // The layout chosen while measuring, read while drawing.
    var shown by remember { mutableStateOf<TextLayoutResult?>(null) }
    val policy = remember(text, merged, measurer) {
        object : MeasurePolicy {
            fun full() = measurer.measure(text, merged, maxLines = 1, softWrap = false)

            override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
                val full = full()
                val fitted = if (full.size.width <= constraints.maxWidth) full
                    else measurer.fitOneLine(text, merged, constraints.maxWidth)
                shown = fitted
                return layout(constraints.constrainWidth(fitted.size.width), constraints.constrainHeight(full.size.height)) {}
            }
            override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) =
                full().size.width
            override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) =
                full().size.width
            override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) =
                full().size.height
            override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) =
                full().size.height
        }
    }
    Layout(modifier.semantics { this.text = AnnotatedString(text) }.drawBehind {
        shown?.let { layout ->
            // A shrunk label keeps the height of the full one, so centre it.
            drawText(layout, ink, Offset(0f, (size.height - layout.size.height) / 2f))
        }
    }, policy)
}

/** The largest size, down to [MinLabelScale], at which [text] fits [width] on one line, or that size cut off. */
private fun TextMeasurer.fitOneLine(text: String, style: TextStyle, width: Int): TextLayoutResult {
    val bounds = Constraints(maxWidth = width.coerceAtLeast(0))
    var fitted: TextLayoutResult? = null
    for (step in 1..LabelSteps) {
        val scale = 1f - (1f - MinLabelScale) * step / LabelSteps
        val smaller = style.copy(fontSize = style.fontSize * scale,
            letterSpacing = style.letterSpacing.let { if (it.isSpecified) it * scale else it })
        fitted = measure(text, smaller, TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = bounds)
        if (!fitted.hasVisualOverflow) break
    }
    return fitted!!
}

private const val MinLabelScale = .8f

private const val LabelSteps = 8
