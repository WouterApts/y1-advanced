package y1.advanced.app.ui.theme

import y1.advanced.app.data.Sport
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.*

val AdvancedRed = Color(0xFFCC3045)

val Ink = Color(0xFF202625)

object Court {
    val Deep = Color(0xFF203B32)
    val Surface = Color(0xFF244F41)
    val Service = Color(0xFF2D5A49)
    val Line = Color(0xFFCFDED0)
    val Target = Color(0xFFEDF3E9)
    val Grey = Color(0xFFCED2CD)
    val Ball = Color.White
}

internal class CourtPalette(val deep: Color, val surface: Color, val service: Color, val line: Color, val target: Color,
    val glass: Color = Color.Transparent,
    val idle: Color = deep,
    val rim: Color = Ink)

private val TennisCourtColours = CourtPalette(Court.Deep, Court.Surface, Court.Service, Court.Line, Court.Target)

private val PadelCourtColours = CourtPalette(deep = Color(0xFF16304D), surface = Color(0xFF1F5690), service = Color(0xFF245E9B),
    line = Color(0xFFE3ECF6), target = Color(0xFFEDF3FA), glass = Color(0xFFBFD9F2))

internal val Sport.court get() = if (this == Sport.Padel) PadelCourtColours else TennisCourtColours

private val TennisShotLight = CourtPalette(deep = Color(0xFF2D6A4C), surface = Color(0xFF3F9466), service = Color(0xFF49A071),
    line = Color.White, target = Color.White, idle = Color(0xFF1B4634), rim = Color(0xFF1F4D37))

private val PadelShotLight = CourtPalette(deep = Color(0xFF1F4A80), surface = Color(0xFF3479C6), service = Color(0xFF3F84CE),
    line = Color.White, target = Color.White, glass = Color(0xFF9EC0E8), idle = Color(0xFF14355F), rim = Color(0xFF173A63))

private val TennisShotDark = CourtPalette(deep = Color(0xFF213F36), surface = Color(0xFF2E5B49), service = Color(0xFF336350),
    line = Color(0xFFE6EFE9), target = Color(0xFFE6EFE9))

private val PadelShotDark = CourtPalette(deep = Color(0xFF1D3552), surface = Color(0xFF2A5585), service = Color(0xFF2F5C8E),
    line = Color(0xFFE6EDF6), target = Color(0xFFE6EDF6), glass = Color(0xFF9CC3EB))

@Composable
internal fun Sport.shotCourt(): CourtPalette {
    val padel = this == Sport.Padel
    return if (MaterialTheme.colorScheme.isLight) if (padel) PadelShotLight else TennisShotLight
        else if (padel) PadelShotDark else TennisShotDark
}

internal class HomeCourtColours(val court: Color, val surround: Color, val haze: Color, val line: Color,
    val walls: Color = Color.Transparent)

/**
 * Colour versions of the tennis green on Home's Training and My Drills tiles, to compare. In debug builds the G key goes
 * through them. Only their court colour is used.
 */
internal enum class TennisHomeTone(val label: String, val colours: HomeCourtColours) {
    Sage("Tennis: sage", HomeCourtColours(court = Color(0xFF7DB594), surround = Color(0xFFA9CEB6),
        haze = Color(0xFFE5F0E9), line = Color.White)),
    SageCoolHaze("Tennis: sage, cool haze", HomeCourtColours(court = Color(0xFF7DB594), surround = Color(0xFFA9CEB6),
        haze = Color(0xFFE1EEF1), line = Color.White)),
    Clear("Tennis: clearer green", HomeCourtColours(court = Color(0xFF63AA82), surround = Color(0xFFA6CCB4),
        haze = Color(0xFFE1EEEC), line = Color.White)),
    Teal("Tennis: teal green", HomeCourtColours(court = Color(0xFF50A88F), surround = Color(0xFF9ECCBF),
        haze = Color(0xFFE1EEF0), line = Color.White)),
    Emerald("Tennis: emerald", HomeCourtColours(court = Color(0xFF429D72), surround = Color(0xFF98C7AF),
        haze = Color(0xFFE1EEEF), line = Color.White))
}

internal var tennisHomeTone by mutableStateOf(TennisHomeTone.Clear)

private val HomeTennisLight = HomeCourtColours(court = Color(0xFF7DB594), surround = Color(0xFFA9CEB6),
    haze = Color(0xFFE5F0E9), line = Color.White)

private val HomePadelLight = HomeCourtColours(court = Color(0xFF6E9DD2), surround = Color(0xFFA9C3E2),
    haze = Color(0xFFE6EDF6), line = Color.White, walls = Color(0xFFE4F0FC).copy(alpha = .38f))

private val HomeTennisDark = HomeCourtColours(court = Color(0xFF2E5B49), surround = Color(0xFF213F36),
    haze = Color(0xFF151D1B), line = Color.White.copy(alpha = .62f))

private val HomePadelDark = HomeCourtColours(court = Color(0xFF2A5585), surround = Color(0xFF1D3552),
    haze = Color(0xFF141922), line = Color.White.copy(alpha = .62f), walls = Color(0xFF9CC3EB).copy(alpha = .16f))

internal fun ColorScheme.homeCourt(sport: Sport) = when {
    sport == Sport.Padel -> if (isLight) HomePadelLight else HomePadelDark
    else -> if (isLight) HomeTennisLight else HomeTennisDark
}

/** The court green on Home's Training and My Drills tiles. In light tennis it is [tennisHomeTone]'s. */
internal fun ColorScheme.homeTileCourt(sport: Sport) =
    if (sport != Sport.Padel && isLight) tennisHomeTone.colours.court else homeCourt(sport).court

internal class CoverSceneColours(val sky: Color, val farHill: Color, val nearHill: Color)

private val CoverTennisLight = CoverSceneColours(sky = Color(0xFFFEF5F1), farHill = Color(0xFF74B792),
    nearHill = Color(0xFF4C966E))

private val CoverPadelLight = CoverSceneColours(sky = Color(0xFFFEF5F1), farHill = Color(0xFF82B0DF),
    nearHill = Color(0xFF5187C2))

private val CoverTennisDark = CoverSceneColours(sky = Color(0xFF1A2220), farHill = Color(0xFF35594B),
    nearHill = Color(0xFF284A3D))

private val CoverPadelDark = CoverSceneColours(sky = Color(0xFF151C26), farHill = Color(0xFF325073),
    nearHill = Color(0xFF243F60))

internal fun ColorScheme.coverScene(sport: Sport) = when {
    sport == Sport.Padel -> if (isLight) CoverPadelLight else CoverPadelDark
    else -> if (isLight) CoverTennisLight else CoverTennisDark
}

internal val ColorScheme.isLight get() = background.luminance() > .5f

val ColorScheme.sequencePanel get() = if (isLight) surfaceContainer else surfaceContainerLowest

val ColorScheme.sequenceHeader get() = if (isLight) surfaceDim else surfaceContainerHighest

val ColorScheme.sequenceRowHandle get() = lerp(surface, onSurfaceVariant, .18f)

val ColorScheme.bagZoneLight get() = if (isLight) Color(0xFFFAFAFA) else surfaceContainerLow

val ColorScheme.bagZoneDark get() = if (isLight) Color(0xFFEEEEEE) else surfaceContainerHigh

val ColorScheme.sessionPlay get() = onSurface

val ColorScheme.onSessionPlay get() = surface

val ColorScheme.homeConnect get() = onSurface

val ColorScheme.onHomeConnect get() = surface

val ColorScheme.homeConnectSheen get() = lerp(homeConnect, Color.White, .13f)

val ColorScheme.homeConnectRim get() = Color.White.copy(alpha = if (isLight) .55f else .3f)

val ColorScheme.coverBadge get() = Ink.copy(alpha = .92f)

val ColorScheme.onCoverBadge get() = Color.White

val ColorScheme.coverBadgeRim get() = Color.White.copy(alpha = .42f)

val ColorScheme.coverProgressDone get() = Color(0xFF4CC36B)

val ColorScheme.coverProgressCurrent get() = Color(0xFFE6455A)

val ColorScheme.coverProgressTrack get() = Color.White.copy(alpha = .28f)

val ColorScheme.glassVeil get() = if (isLight) Color.White.copy(alpha = .5f) else surface.copy(alpha = .45f)

val ColorScheme.glassRim get() = Color.White.copy(alpha = if (isLight) .95f else .22f)

fun ColorScheme.buttonSheen(fill: Color) = lerp(fill, Color.White, if (isLight) .1f else .07f)

fun buttonShade(fill: Color) = lerp(fill, Color.Black, .05f)

val ColorScheme.buttonRim get() = Color.White.copy(alpha = if (isLight) .45f else .2f)

val ColorScheme.footButtonEdge get() = Color.White.copy(alpha = if (isLight) .7f else .14f)

val ColorScheme.tileLedge get() = if (isLight) lerp(outlineVariant, Color.White, .32f) else lerp(surfaceContainerLowest, Color.Black, .35f)

val ColorScheme.tileLedgeFoot get() = if (isLight) lerp(outlineVariant, Color.White, .1f) else lerp(surfaceContainerLowest, Color.Black, .45f)

val ColorScheme.tileShadow get() = if (isLight) Ink.copy(alpha = .13f) else Color.Black.copy(alpha = .45f)

val ColorScheme.bluetooth get() = if (isLight) Color(0xFF166BD1) else Color(0xFF83BCFF)

val ColorScheme.onBluetooth get() = if (isLight) Color.White else Color(0xFF06294F)

val ColorScheme.success get() = if (isLight) Color(0xFF23873F) else Color(0xFF7FD68E)

val ColorScheme.successContainer get() = if (isLight) Color(0xFFDFF3E2) else Color(0xFF1F3D27)

val ColorScheme.washFoot get() = if (background.luminance() > .5f) lerp(surfaceContainerHighest, surfaceDim, .45f)
    else lerp(surfaceContainerHigh, surfaceContainerHighest, .45f)
