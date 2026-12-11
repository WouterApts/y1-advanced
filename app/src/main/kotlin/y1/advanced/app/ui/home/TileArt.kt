package y1.advanced.app.ui.home

import y1.advanced.app.R
import y1.advanced.app.data.Sport
import y1.advanced.app.ui.theme.homeTileCourt
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import kotlin.math.max

internal enum class TileGround(@DrawableRes val marks: Int) {
    Court(R.drawable.tile_court_marks),
    Bounce(R.drawable.tile_bounce_flight)
}

/** The drawing on Home's Training or My Drills tile, on a flat court. */
@Composable
internal fun TileArtwork(ground: TileGround, sport: Sport) {
    val colors = MaterialTheme.colorScheme
    val court = colors.homeTileCourt(sport)
    val padelCourt = ground == TileGround.Court && sport == Sport.Padel
    val marks = if (padelCourt) R.drawable.tile_padel_court_marks else ground.marks
    Image(painterResource(marks), contentDescription = null,
        modifier = Modifier.aspectRatio(2.25f).clipToBounds().drawWithCache {
            // The drawings use a 240 × 92 grid, scaled and centred as ContentScale.Crop does.
            val s = max(size.width / 240f, size.height / 92f)
            val left = (size.width - 240f * s) / 2
            val top = (size.height - 92f * s) / 2
            fun at(x: Float, y: Float) = Offset(left + x * s, top + y * s)
            fun y(y: Float) = top + y * s
            val shape = Path().apply {
                when {
                    // The padel court's own edges, from its far baseline to past the bottom: without walls, the
                    // ground ends where the court does.
                    padelCourt -> {
                        at(63.8f, 13.9f).let { moveTo(it.x, it.y) }
                        at(176.2f, 13.9f).let { lineTo(it.x, it.y) }
                        at(241f, 92f).let { lineTo(it.x, it.y) }
                        at(-1f, 92f).let { lineTo(it.x, it.y) }
                    }
                    ground == TileGround.Court -> {
                        at(70f, 9f).let { moveTo(it.x, it.y) }
                        at(170f, 9f).let { lineTo(it.x, it.y) }
                        at(240f, 92f).let { lineTo(it.x, it.y) }
                        at(0f, 92f).let { lineTo(it.x, it.y) }
                    }
                    else -> {
                        // A rise from (0, 88) through (95, 62) to (240, 62), as a cubic curve.
                        at(0f, 88f).let { moveTo(it.x, it.y) }
                        val c1 = at(63.3f, 70.7f)
                        val c2 = at(143.3f, 62f)
                        val end = at(240f, 62f)
                        cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
                        at(240f, 92f).let { lineTo(it.x, it.y) }
                        at(0f, 92f).let { lineTo(it.x, it.y) }
                    }
                }
                close()
            }
            val fill = when {
                // Faded less than tennis, so the far baseline still reads as the court's end.
                padelCourt -> Brush.verticalGradient(0f to court.copy(alpha = .45f), .35f to court,
                    startY = y(13.9f), endY = y(92f))
                ground == TileGround.Court -> Brush.verticalGradient(0f to court.copy(alpha = 0f), .45f to court,
                    startY = y(9f), endY = y(92f))
                else -> SolidColor(court)
            }
            onDrawBehind { drawPath(shape, fill) }
        }, contentScale = ContentScale.Crop)
}
