package y1.advanced.app.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.lerp

// The app's gradients blend along an ease-in-out curve instead of a straight line. A straight blend shows a faint edge
// where it starts and where it ends, most of all in a fade to transparent; an eased one runs out smoothly.

/** Extra stops in each part of a gradient, enough that the steps between them don't show. */
private const val EasedSteps = 12

private fun ease(t: Float) = t * t * (3f - 2f * t)

/** Each part between two of [stops] split into [EasedSteps] stops on the curve. */
internal fun easedStops(vararg stops: Pair<Float, Color>): Array<Pair<Float, Color>> {
    if (stops.size < 2) return arrayOf(*stops)
    val eased = ArrayList<Pair<Float, Color>>(1 + (stops.size - 1) * EasedSteps)
    eased += stops[0]
    for (i in 0 until stops.lastIndex) {
        val (start, first) = stops[i]
        val (end, second) = stops[i + 1]
        // A fully transparent end takes the other end's colour, so the fade doesn't pass through grey.
        val from = if (first.alpha == 0f) second.copy(alpha = 0f) else first
        val to = if (second.alpha == 0f) from.copy(alpha = 0f) else second
        for (step in 1..EasedSteps) {
            val t = step.toFloat() / EasedSteps
            eased += (start + (end - start) * t) to lerp(from, to, ease(t))
        }
    }
    return eased.toTypedArray()
}

private fun spread(colors: List<Color>): Array<Pair<Float, Color>> =
    Array(colors.size) { i -> (if (colors.size == 1) 0f else i / (colors.size - 1f)) to colors[i] }

fun Brush.Companion.easedVerticalGradient(vararg colorStops: Pair<Float, Color>, startY: Float = 0f,
    endY: Float = Float.POSITIVE_INFINITY, tileMode: TileMode = TileMode.Clamp): Brush =
    verticalGradient(*easedStops(*colorStops), startY = startY, endY = endY, tileMode = tileMode)

fun Brush.Companion.easedVerticalGradient(colors: List<Color>, startY: Float = 0f,
    endY: Float = Float.POSITIVE_INFINITY, tileMode: TileMode = TileMode.Clamp): Brush =
    easedVerticalGradient(*spread(colors), startY = startY, endY = endY, tileMode = tileMode)

fun Brush.Companion.easedVerticalGradient(from: Color, to: Color, startY: Float = 0f,
    endY: Float = Float.POSITIVE_INFINITY): Brush = easedVerticalGradient(0f to from, 1f to to, startY = startY, endY = endY)

fun Brush.Companion.easedHorizontalGradient(vararg colorStops: Pair<Float, Color>, startX: Float = 0f,
    endX: Float = Float.POSITIVE_INFINITY, tileMode: TileMode = TileMode.Clamp): Brush =
    horizontalGradient(*easedStops(*colorStops), startX = startX, endX = endX, tileMode = tileMode)

fun Brush.Companion.easedHorizontalGradient(colors: List<Color>, startX: Float = 0f,
    endX: Float = Float.POSITIVE_INFINITY, tileMode: TileMode = TileMode.Clamp): Brush =
    easedHorizontalGradient(*spread(colors), startX = startX, endX = endX, tileMode = tileMode)

fun Brush.Companion.easedLinearGradient(colors: List<Color>, start: Offset = Offset.Zero,
    end: Offset = Offset.Infinite, tileMode: TileMode = TileMode.Clamp): Brush =
    linearGradient(*easedStops(*spread(colors)), start = start, end = end, tileMode = tileMode)

fun Brush.Companion.easedRadialGradient(colors: List<Color>, center: Offset = Offset.Unspecified,
    radius: Float = Float.POSITIVE_INFINITY, tileMode: TileMode = TileMode.Clamp): Brush =
    radialGradient(*easedStops(*spread(colors)), center = center, radius = radius, tileMode = tileMode)
