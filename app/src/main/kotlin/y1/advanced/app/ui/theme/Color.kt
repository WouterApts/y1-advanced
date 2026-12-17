package y1.advanced.app.ui.theme

import y1.advanced.app.data.KitchenStyle
import y1.advanced.app.data.Sport
import y1.advanced.app.devtools.LocalPickleballPalette
import y1.advanced.app.devtools.PickleballPalette
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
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

private val TennisShotLight = CourtPalette(deep = Color(0xFF2D6A4C), surface = Color(0xFF3F9466), service = Color(0xFF49A071),
    line = Color.White, target = Color.White, idle = Color(0xFF1B4634), rim = Color(0xFF1F4D37))

private val PadelShotLight = CourtPalette(deep = Color(0xFF1F4A80), surface = Color(0xFF3479C6), service = Color(0xFF3F84CE),
    line = Color.White, target = Color.White, glass = Color(0xFF9EC0E8), idle = Color(0xFF14355F), rim = Color(0xFF173A63))

private val TennisShotDark = CourtPalette(deep = Color(0xFF213F36), surface = Color(0xFF2E5B49), service = Color(0xFF336350),
    line = Color(0xFFE6EFE9), target = Color(0xFFE6EFE9))

private val PadelShotDark = CourtPalette(deep = Color(0xFF1D3552), surface = Color(0xFF2A5585), service = Color(0xFF2F5C8E),
    line = Color(0xFFE6EDF6), target = Color(0xFFE6EDF6), glass = Color(0xFF9CC3EB))

internal val LocalKitchenStyle = compositionLocalOf { KitchenStyle.Dark }

// CourtPalette.service is the kitchen on a pickleball court.
private val PickleballShotLight = CourtPalette(deep = Color(0xFF2A737C), surface = Color(0xFF4B9FA9),
    service = Color(0xFF3A8990), line = Color.White, target = Color.White, idle = Color(0xFF154F56), rim = Color(0xFF1A565C))

private val PickleballShotLightBrightKitchen = CourtPalette(deep = Color(0xFF2A737C), surface = Color(0xFF4B9FA9),
    service = Color(0xFF6DC0C9), line = Color.White, target = Color.White, idle = Color(0xFF154F56), rim = Color(0xFF1A565C))

private val PickleballShotDark = CourtPalette(deep = Color(0xFF17403E), surface = Color(0xFF22635F),
    service = Color(0xFF1B5451), line = Color(0xFFE6F0EF), target = Color(0xFFE6F0EF))

private val PickleballShotDarkBrightKitchen = CourtPalette(deep = Color(0xFF17403E), surface = Color(0xFF22635F),
    service = Color(0xFF34847E), line = Color(0xFFE6F0EF), target = Color(0xFFE6F0EF))

private class LightLagoonCourts(private val surface: Color) {
    private fun court(kitchen: Color) = CourtPalette(deep = Color(0xFF1B6482), surface = surface, service = kitchen,
        line = Color.White, target = Color.White, idle = Color(0xFF11465D), rim = Color(0xFF144E67))

    private val darkKitchen = court(Color(0xFF2286AC))
    private val lightKitchen = court(Color(0xFF50B5DA))

    fun withKitchen(style: KitchenStyle) = if (style == KitchenStyle.Light) lightKitchen else darkKitchen
}

private val LagoonCyanCourts = LightLagoonCourts(Color(0xFF299AC2))
private val DeeperLagoonCourts = LightLagoonCourts(Color(0xFF2893BB))

private val PickleballShotDarkLagoon = CourtPalette(deep = Color(0xFF163B4D), surface = Color(0xFF215E78),
    service = Color(0xFF1C526A), line = Color(0xFFE6F0F5), target = Color(0xFFE6F0F5))

private val PickleballShotDarkBrightKitchenLagoon = CourtPalette(deep = Color(0xFF163B4D), surface = Color(0xFF215E78),
    service = Color(0xFF2F7A9A), line = Color(0xFFE6F0F5), target = Color(0xFFE6F0F5))

@Composable
internal fun Sport.shotCourt(kitchen: KitchenStyle = LocalKitchenStyle.current): CourtPalette {
    val light = MaterialTheme.colorScheme.isLight
    val palette = LocalPickleballPalette.current
    return when (this) {
        Sport.Tennis -> if (light) TennisShotLight else TennisShotDark
        Sport.Padel -> if (light) PadelShotLight else PadelShotDark
        Sport.Pickleball -> when {
            light -> when (palette) {
                PickleballPalette.LagoonCyan -> LagoonCyanCourts.withKitchen(kitchen)
                PickleballPalette.DeeperLagoon -> DeeperLagoonCourts.withKitchen(kitchen)
                PickleballPalette.Current -> if (kitchen == KitchenStyle.Light) PickleballShotLightBrightKitchen else PickleballShotLight
            }
            kitchen == KitchenStyle.Light -> if (palette.isLagoon) PickleballShotDarkBrightKitchenLagoon else PickleballShotDarkBrightKitchen
            else -> if (palette.isLagoon) PickleballShotDarkLagoon else PickleballShotDark
        }
    }
}

internal class HomeCourtColours(val court: Color, val surround: Color, val haze: Color, val line: Color,
    val walls: Color = Color.Transparent, val kitchen: Color = court)

private val HomeTennisLight = HomeCourtColours(court = Color(0xFF7DB594), surround = Color(0xFFA9CEB6),
    haze = Color(0xFFE5F0E9), line = Color.White)

private val HomePadelLight = HomeCourtColours(court = Color(0xFF6E9DD2), surround = Color(0xFFA9C3E2),
    haze = Color(0xFFE6EDF6), line = Color.White, walls = Color(0xFFE4F0FC).copy(alpha = .38f))

private val HomeTennisDark = HomeCourtColours(court = Color(0xFF2E5B49), surround = Color(0xFF213F36),
    haze = Color(0xFF151D1B), line = Color.White.copy(alpha = .62f))

private val HomePadelDark = HomeCourtColours(court = Color(0xFF2A5585), surround = Color(0xFF1D3552),
    haze = Color(0xFF141922), line = Color.White.copy(alpha = .62f), walls = Color(0xFF9CC3EB).copy(alpha = .16f))

private val HomePickleballLight = HomeCourtColours(court = Color(0xFF6DB2B8), surround = Color(0xFFA9D3D5),
    haze = Color(0xFFE4F1F1), line = Color.White, kitchen = Color(0xFF5BA2A7))

private val HomePickleballLightBrightKitchen = HomeCourtColours(court = Color(0xFF6DB2B8), surround = Color(0xFFA9D3D5),
    haze = Color(0xFFE4F1F1), line = Color.White, kitchen = Color(0xFF8ECDD2))

private val HomePickleballDark = HomeCourtColours(court = Color(0xFF24635F), surround = Color(0xFF17403E),
    haze = Color(0xFF131B1B), line = Color.White.copy(alpha = .62f), kitchen = Color(0xFF1D5450))

private val HomePickleballDarkBrightKitchen = HomeCourtColours(court = Color(0xFF24635F), surround = Color(0xFF17403E),
    haze = Color(0xFF131B1B), line = Color.White.copy(alpha = .62f), kitchen = Color(0xFF36847E))

private val HomePickleballLightLagoon = HomeCourtColours(court = Color(0xFF61BBE0), surround = Color(0xFFA3D8EE),
    haze = Color(0xFFE5F4FA), line = Color.White, kitchen = Color(0xFF4EA9D0))

private val HomePickleballLightBrightKitchenLagoon = HomeCourtColours(court = Color(0xFF61BBE0), surround = Color(0xFFA3D8EE),
    haze = Color(0xFFE5F4FA), line = Color.White, kitchen = Color(0xFF85CEEB))

private val HomePickleballDarkLagoon = HomeCourtColours(court = Color(0xFF235F7A), surround = Color(0xFF163B4D),
    haze = Color(0xFF131B20), line = Color.White.copy(alpha = .62f), kitchen = Color(0xFF1D536C))

private val HomePickleballDarkBrightKitchenLagoon = HomeCourtColours(court = Color(0xFF235F7A), surround = Color(0xFF163B4D),
    haze = Color(0xFF131B20), line = Color.White.copy(alpha = .62f), kitchen = Color(0xFF317B9C))

@Composable
internal fun ColorScheme.homeCourt(sport: Sport, kitchen: KitchenStyle = LocalKitchenStyle.current): HomeCourtColours {
    val lagoon = LocalPickleballPalette.current.isLagoon
    return when (sport) {
        Sport.Tennis -> if (isLight) HomeTennisLight else HomeTennisDark
        Sport.Padel -> if (isLight) HomePadelLight else HomePadelDark
        Sport.Pickleball -> when {
            isLight && kitchen == KitchenStyle.Light -> if (lagoon) HomePickleballLightBrightKitchenLagoon else HomePickleballLightBrightKitchen
            isLight -> if (lagoon) HomePickleballLightLagoon else HomePickleballLight
            kitchen == KitchenStyle.Light -> if (lagoon) HomePickleballDarkBrightKitchenLagoon else HomePickleballDarkBrightKitchen
            else -> if (lagoon) HomePickleballDarkLagoon else HomePickleballDark
        }
    }
}

/** In light tennis, Home's Training and My Drills tiles take a clearer green than Home's court picture. */
private val HomeTileTennisLight = Color(0xFF63AA82)
private val HomeTilePickleballLight = Color(0xFF4B9FA9)
private val HomeTileKitchenDark = Color(0xFF3A8990)
private val HomeTileKitchenLight = Color(0xFF6DC0C9)
private val HomeTilePickleballLightLagoon = Color(0xFF4FB1D6)
private val HomeTileKitchenDarkLagoon = Color(0xFF3E9FC4)
private val HomeTileKitchenLightLagoon = Color(0xFF72C6E4)

@Composable
internal fun ColorScheme.homeTileCourt(sport: Sport): Color {
    val lagoon = LocalPickleballPalette.current.isLagoon
    return when {
        sport == Sport.Tennis && isLight -> HomeTileTennisLight
        sport == Sport.Pickleball && isLight -> if (lagoon) HomeTilePickleballLightLagoon else HomeTilePickleballLight
        else -> homeCourt(sport).court
    }
}

@Composable
internal fun ColorScheme.homeTileKitchen(kitchen: KitchenStyle = LocalKitchenStyle.current): Color {
    val lagoon = LocalPickleballPalette.current.isLagoon
    return when {
        isLight && kitchen == KitchenStyle.Light -> if (lagoon) HomeTileKitchenLightLagoon else HomeTileKitchenLight
        isLight -> if (lagoon) HomeTileKitchenDarkLagoon else HomeTileKitchenDark
        kitchen == KitchenStyle.Light -> if (lagoon) HomePickleballDarkBrightKitchenLagoon.kitchen else HomePickleballDarkBrightKitchen.kitchen
        else -> if (lagoon) HomePickleballDarkLagoon.kitchen else HomePickleballDark.kitchen
    }
}

internal class CoverSceneColours(val sky: Color, val farHill: Color, val nearHill: Color)

private val CoverTennisLight = CoverSceneColours(sky = Color(0xFFFEF5F1), farHill = Color(0xFF74B792),
    nearHill = Color(0xFF4C966E))

private val CoverPadelLight = CoverSceneColours(sky = Color(0xFFFEF5F1), farHill = Color(0xFF82B0DF),
    nearHill = Color(0xFF5187C2))

private val CoverTennisDark = CoverSceneColours(sky = Color(0xFF1A2220), farHill = Color(0xFF35594B),
    nearHill = Color(0xFF284A3D))

private val CoverPadelDark = CoverSceneColours(sky = Color(0xFF151C26), farHill = Color(0xFF325073),
    nearHill = Color(0xFF243F60))

private val CoverPickleballLight = CoverSceneColours(sky = Color(0xFFFEF5F1), farHill = Color(0xFF74B3B8),
    nearHill = Color(0xFF4A8F96))

private val CoverPickleballDark = CoverSceneColours(sky = Color(0xFF161E1E), farHill = Color(0xFF335A58),
    nearHill = Color(0xFF264A48))

private val CoverPickleballLightLagoon = CoverSceneColours(sky = Color(0xFFFEF5F1), farHill = Color(0xFF6FC3E4),
    nearHill = Color(0xFF3A94B8))

private val CoverPickleballDarkLagoon = CoverSceneColours(sky = Color(0xFF151D22), farHill = Color(0xFF2F566B),
    nearHill = Color(0xFF234659))

@Composable
internal fun ColorScheme.coverScene(sport: Sport): CoverSceneColours {
    val lagoon = LocalPickleballPalette.current.isLagoon
    return when (sport) {
        Sport.Tennis -> if (isLight) CoverTennisLight else CoverTennisDark
        Sport.Padel -> if (isLight) CoverPadelLight else CoverPadelDark
        Sport.Pickleball -> when {
            isLight && lagoon -> CoverPickleballLightLagoon
            isLight -> CoverPickleballLight
            lagoon -> CoverPickleballDarkLagoon
            else -> CoverPickleballDark
        }
    }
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

@Composable
internal fun ColorScheme.sportStatus(sport: Sport): Color {
    val lagoon = LocalPickleballPalette.current.isLagoon
    return when (sport) {
        Sport.Tennis -> success
        Sport.Padel -> bluetooth
        Sport.Pickleball -> when {
            isLight && lagoon -> Color(0xFF0C7EA8)
            isLight -> Color(0xFF11808A)
            lagoon -> Color(0xFF73D1F5)
            else -> Color(0xFF75D9CE)
        }
    }
}

val ColorScheme.washFoot get() = if (background.luminance() > .5f) lerp(surfaceContainerHighest, surfaceDim, .45f)
    else lerp(surfaceContainerHigh, surfaceContainerHighest, .45f)
