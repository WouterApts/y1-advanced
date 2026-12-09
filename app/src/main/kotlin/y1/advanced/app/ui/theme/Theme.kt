package y1.advanced.app.ui.theme

import y1.advanced.app.data.Sport
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*

// Set every Material role in both schemes. Material fills a missing role with its default purple.
private val Light = lightColorScheme(
    primary = AdvancedRed, onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE7E9), onPrimaryContainer = Color(0xFF872334),
    inversePrimary = Color(0xFFFF8994),
    secondary = Color(0xFF2F5E4E), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDEBE3), onSecondaryContainer = Color(0xFF173A2E),
    tertiary = Color(0xFF2F5E4E), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDDEBE3), onTertiaryContainer = Color(0xFF173A2E),
    background = Color(0xFFF8F8F5), onBackground = Ink,
    surface = Color.White, onSurface = Ink,
    surfaceVariant = Color(0xFFEEF0EC), onSurfaceVariant = Color(0xFF5B6462),
    surfaceTint = Color(0xFF5B6462),
    inverseSurface = Color(0xFF2E3432), inverseOnSurface = Color(0xFFF1F4F0),
    outline = Color(0xFF8A938F), outlineVariant = Color(0xFFCFD4CF),
    surfaceBright = Color(0xFFF8F8F5), surfaceDim = Color(0xFFD9DCD6),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF4F5F1),
    surfaceContainer = Color(0xFFEFF1EC), surfaceContainerHigh = Color(0xFFE9EBE6),
    surfaceContainerHighest = Color(0xFFE3E6E0))

private val Dark = darkColorScheme(
    primary = Color(0xFFFF8994), onPrimary = Color(0xFF52091B),
    primaryContainer = Color(0xFF592934), onPrimaryContainer = Color(0xFFFFDFE1),
    inversePrimary = AdvancedRed,
    secondary = Color(0xFF9CCFB9), onSecondary = Color(0xFF0F3326),
    secondaryContainer = Color(0xFF284A3D), onSecondaryContainer = Color(0xFFCDEBDD),
    tertiary = Color(0xFF9CCFB9), onTertiary = Color(0xFF0F3326),
    tertiaryContainer = Color(0xFF284A3D), onTertiaryContainer = Color(0xFFCDEBDD),
    background = Color(0xFF131817), onBackground = Color(0xFFF1F4F0),
    surface = Color(0xFF202725), onSurface = Color(0xFFF1F4F0),
    surfaceVariant = Color(0xFF2A322F), onSurfaceVariant = Color(0xFFBCC6C1),
    surfaceTint = Color(0xFFBCC6C1),
    inverseSurface = Color(0xFFE1E4E0), inverseOnSurface = Color(0xFF2E3432),
    outline = Color(0xFF87918C), outlineVariant = Color(0xFF414A46),
    surfaceBright = Color(0xFF353C3A), surfaceDim = Color(0xFF131817),
    surfaceContainerLowest = Color(0xFF0E1211), surfaceContainerLow = Color(0xFF1A201E),
    surfaceContainer = Color(0xFF1E2422), surfaceContainerHigh = Color(0xFF252C2A),
    surfaceContainerHighest = Color(0xFF2E3633))

internal val BookmarkShape = GenericShape { size, _ ->
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width, size.height)
    lineTo(size.width / 2, size.height * .8f)
    lineTo(0f, size.height)
    close()
}

val AdvancedShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp))

/** The app's colours, type and shapes, in the light and dark themes. */
@Composable
fun AdvancedTheme(mode: String = "System", sport: Sport = Sport.Tennis, content: @Composable () -> Unit) {
    val dark = mode == "Dark" || mode == "System" && isSystemInDarkTheme()
    val scheme = when {
        sport == Sport.Padel -> (if (dark) Dark else Light).padel(dark)
        else -> (if (dark) Dark else Light).courtGreen(dark)
    }
    MaterialTheme(colorScheme = scheme, typography = AdvancedTypography, shapes = AdvancedShapes, content = content)
}

private val TennisAccentLight = Color(0xFF2D6A4C)
private val TennisAccentDark = Color(0xFF9CCFB4)
private val PadelAccentLight = Color(0xFF1D4C85)
private val PadelAccentDark = Color(0xFFA6C5EE)

/** A sport's own accent in any sport's theme, so Tennis and Padel keep their colours side by side. */
internal fun ColorScheme.sportAccent(sport: Sport) = when {
    sport == Sport.Padel -> if (isLight) PadelAccentLight else PadelAccentDark
    else -> if (isLight) TennisAccentLight else TennisAccentDark
}

private fun ColorScheme.courtGreen(dark: Boolean) = if (dark) copy(
    secondary = TennisAccentDark, onSecondary = Color(0xFF0F3321),
    secondaryContainer = Color(0xFF284A39), tertiary = TennisAccentDark, onTertiary = Color(0xFF0F3321),
    tertiaryContainer = Color(0xFF284A39))
else copy(
    secondary = TennisAccentLight, onSecondaryContainer = Color(0xFF173A29),
    tertiary = TennisAccentLight, onTertiaryContainer = Color(0xFF173A29))

private fun ColorScheme.padel(dark: Boolean) = if (dark) copy(
    secondary = PadelAccentDark, onSecondary = Color(0xFF0B2747),
    secondaryContainer = Color(0xFF233B5B), onSecondaryContainer = Color(0xFFD5E3F7),
    tertiary = PadelAccentDark, onTertiary = Color(0xFF0B2747),
    tertiaryContainer = Color(0xFF233B5B), onTertiaryContainer = Color(0xFFD5E3F7))
else copy(
    secondary = PadelAccentLight, onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE6F4), onSecondaryContainer = Color(0xFF0E2A4C),
    tertiary = PadelAccentLight, onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCE6F4), onTertiaryContainer = Color(0xFF0E2A4C))

@Composable
fun Modifier.warmNeutralWash(enabled: Boolean = true): Modifier {
    val colors = MaterialTheme.colorScheme
    val top = colors.background
    if (!enabled) return background(top)
    return background(Brush.verticalGradient(0f to top, .58f to top, 1f to colors.washFoot))
}
