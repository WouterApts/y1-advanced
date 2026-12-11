package y1.advanced.app.ui.drill

import y1.advanced.app.data.Drill
import y1.advanced.app.data.Preset
import y1.advanced.app.data.Sport
import y1.advanced.app.geometry.PadelCourt
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.Court
import y1.advanced.app.ui.theme.CourtPalette
import y1.advanced.app.ui.theme.Ink
import y1.advanced.app.ui.theme.homeCourt
import y1.advanced.app.ui.theme.isLight
import y1.advanced.app.ui.theme.shotCourt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sign
import kotlin.random.Random

/**
 * Where one of a drill's shots bounces, in court metres. [missed] is a net hit, a wall hit or a ball short of the net.
 * [spin] is the machine's spin level: positive is backspin, negative is topspin.
 */
internal data class LandingSpot(val x: Float, val z: Float, val missed: Boolean, val spin: Int = 0) {
    /** Two shots that bounce within a centimetre, with the same kind of spin, share a spot. */
    fun sameAs(other: LandingSpot) = key == other.key
    private val key get() = Triple((x * 100).roundToInt(), (z * 100).roundToInt(), spin.sign)
}

internal fun PreviewShot.landing(): LandingSpot {
    val end = flight.points.last()
    return LandingSpot(end.x, end.z, flight.stopped || flight.landsShortOfNet, spin)
}

internal fun landingSpots(shots: List<PreviewShot>): List<LandingSpot> {
    val spots = mutableListOf<LandingSpot>()
    for (shot in shots) {
        val spot = shot.landing()
        if (spots.none(spot::sameAs)) spots += spot
    }
    return spots
}

/** The bounces of the shots that a drill card's 3D view plays. */
internal fun cardLandingSpots(drill: Drill, preset: Preset?): List<LandingSpot> =
    landingSpots(endlessPreview(drill)?.shots ?: cardPreviewShots(drill, preset, Random(0)))

/**
 * The half court the balls land in, seen from the player's side with the net at the top, and a dot where each shot is
 * estimated to bounce. A ball with topspin is a triangle pointing down instead of a dot, and one with backspin a
 * triangle pointing up.
 */
@Composable
internal fun LandingCourt(spots: List<LandingSpot>, sport: Sport, modifier: Modifier = Modifier,
    palette: CourtPalette = sport.shotCourt()) {
    val edge = if (MaterialTheme.colorScheme.isLight) palette.rim else palette.deep
    val halfWidth = ShotGeometry.courtHalfWidth(sport)
    val half = ShotGeometry.courtHalf(sport)
    Canvas(modifier.aspectRatio(2 * halfWidth / half).clip(CourtShape).border(1.5.dp, edge, CourtShape)
        .clearAndSetSemantics {}) {
        val scale = size.width / (2 * halfWidth)
        fun at(x: Float, z: Float) = Offset((x + halfWidth) * scale, z * scale)
        val pen = 1.dp.toPx()
        val line = palette.line.copy(alpha = .9f)
        drawRect(palette.surface)
        if (sport == Sport.Padel) {
            drawRect(palette.service, Offset.Zero, Size(size.width, PadelCourt.service * scale))
            drawLine(line, at(-halfWidth, PadelCourt.service), at(halfWidth, PadelCourt.service), pen)
            drawLine(line, at(0f, 0f), at(0f, PadelCourt.service + PadelCourt.centreLinePast), pen)
        } else {
            val singles = TennisCourt.singlesHalfWidth
            drawRect(palette.service, at(-singles, 0f), Size(2 * singles * scale, TennisCourt.service * scale))
            for (side in listOf(-1f, 1f)) drawLine(line, at(side * singles, 0f), at(side * singles, half), pen)
            drawLine(line, at(-singles, TennisCourt.service), at(singles, TennisCourt.service), pen)
            drawLine(line, at(0f, 0f), at(0f, TennisCourt.service), pen)
            drawLine(line, at(0f, half - CentreMark), at(0f, half), pen)
        }
        val radius = DotRadius.toPx()
        val rim = .6.dp.toPx()
        // A ball that bounces out, or stops at the net or a wall, sits on the edge it passed.
        fun centre(spot: LandingSpot) = at(spot.x, spot.z).let {
            Offset(it.x.coerceIn(0f, size.width), it.y.coerceIn(0f, size.height))
        }
        val core = SpinCore.toPx()
        val corner = SpinCorner.toPx()
        for (spot in spots) {
            val c = centre(spot)
            val color = if (spot.missed) Court.Grey else AdvancedRed
            if (spot.spin == 0) {
                drawCircle(Color.White, radius + rim, c)
                drawCircle(color, radius - rim, c)
            } else {
                val down = spot.spin < 0
                // The same white ring as a dot's, 2 rims wide.
                drawPath(spinMarker(c, core, corner + 2 * rim, down), Color.White)
                drawPath(spinMarker(c, core, corner, down), color)
            }
        }
    }
}

/** Colour versions of the court on Home's selected drill, to compare. In debug builds the C key goes through them. */
internal enum class HomeCourtTone(val label: String) {
    Card("Court: as on the drill cards"),
    Muted("Court: muted"),
    Home("Court: Home's green"),
    Pale("Court: pale")
}

internal var homeCourtTone by mutableStateOf(HomeCourtTone.Card)

/** The colours of the court on Home's selected drill, in the [homeCourtTone] being compared. */
@Composable
internal fun Sport.homeLandingCourt(): CourtPalette {
    val card = shotCourt()
    val colors = MaterialTheme.colorScheme
    val home = colors.homeCourt(this)
    return when (homeCourtTone) {
        HomeCourtTone.Card -> card
        // The drill cards' court, with less colour and a little lighter.
        HomeCourtTone.Muted -> CourtPalette(deep = card.deep.muted(), surface = card.surface.muted(),
            service = card.service.muted(), line = card.line, target = card.target, rim = card.rim.muted())
        // The green of Home's court picture and its tiles.
        HomeCourtTone.Home -> CourtPalette(deep = lerp(home.court, Ink, .3f), surface = home.court,
            service = lerp(home.court, Color.White, .07f), line = Color.White, target = Color.White,
            rim = lerp(home.court, Ink, .38f))
        // The lighter green around Home's court picture, edged in its court green.
        HomeCourtTone.Pale -> CourtPalette(deep = home.court, surface = home.surround,
            service = lerp(home.surround, Color.White, .1f), line = Color.White, target = Color.White,
            rim = lerp(home.court, Ink, .15f))
    }
}

/** This colour with 45 % less saturation and 5 % more lightness. */
private fun Color.muted(): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(toArgb(), hsl)
    hsl[1] *= .55f
    hsl[2] = (hsl[2] + .05f).coerceAtMost(1f)
    return Color(ColorUtils.HSLToColor(hsl))
}

/**
 * An equilateral triangle centred on [centre], pointing [down] or up: a core triangle with an inner circle of radius
 * [core], grown outwards by [offset]. Its corners are round with radius [offset], so a marker and its white ring, grown
 * from the same core, stay the same distance apart all round.
 */
private fun spinMarker(centre: Offset, core: Float, offset: Float, down: Boolean): Path = Path().apply {
    val first = if (down) 90f else -90f
    for (corner in 0 until 3) {
        val angle = first + corner * 120f
        val radians = Math.toRadians(angle.toDouble())
        val vertex = Offset(centre.x + 2 * core * cos(radians).toFloat(), centre.y + 2 * core * sin(radians).toFloat())
        arcTo(Rect(vertex, offset), angle - 60f, 120f, forceMoveTo = corner == 0)
    }
    close()
}

private val CourtShape = RoundedCornerShape(7.dp)

// A spin marker covers about as much court as a dot, with its white ring.
private val SpinCore = 1.9.dp
private val SpinCorner = 1.2.dp

private val DotRadius = 4.6.dp

/** Drawn longer than the rules' 10 cm, so it shows at card size. */
private const val CentreMark = .35f

@Preview(showBackground = true, widthDp = 260, heightDp = 160)
@Composable private fun LandingCourtPreview() = AdvancedTheme { Surface {
    val spots = listOf(LandingSpot(-1.95f, 8.95f, false, spin = 2), LandingSpot(1.95f, 8.95f, false),
        LandingSpot(-1.26f, 2.4f, false, spin = -2), LandingSpot(1.26f, 6.4f, false, spin = -1), LandingSpot(0f, 0f, true))
    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LandingCourt(spots, Sport.Tennis, Modifier.width(104.dp))
        LandingCourt(spots, Sport.Padel, Modifier.width(104.dp))
    }
} }
