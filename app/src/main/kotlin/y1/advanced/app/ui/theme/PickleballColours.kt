package y1.advanced.app.ui.theme

import androidx.compose.ui.graphics.Color
import y1.advanced.app.data.KitchenStyle

/** The light pickleball colours, kept together so the court, Home art and UI accents stay in step. */
internal class LightPickleballColours(
    val accent: Color, val status: Color, val container: Color, val onContainer: Color,
    deep: Color, surface: Color, kitchen: Color, brightKitchen: Color, idle: Color, rim: Color,
    homeCourt: Color, surround: Color, haze: Color, homeKitchen: Color, brightHomeKitchen: Color,
    val tile: Color, private val tileKitchen: Color, private val brightTileKitchen: Color,
    farHill: Color, nearHill: Color
) {
    // CourtPalette.service is the kitchen on a pickleball court.
    private val shot = CourtPalette(deep, surface, kitchen, Color.White, Color.White, idle = idle, rim = rim)
    private val brightShot = CourtPalette(deep, surface, brightKitchen, Color.White, Color.White, idle = idle, rim = rim)
    private val home = HomeCourtColours(homeCourt, surround, haze, Color.White, kitchen = homeKitchen)
    private val brightHome = HomeCourtColours(homeCourt, surround, haze, Color.White, kitchen = brightHomeKitchen)
    val cover = CoverSceneColours(sky = Color(0xFFFEF5F1), farHill = farHill, nearHill = nearHill)

    fun shot(style: KitchenStyle) = if (style == KitchenStyle.Light) brightShot else shot
    fun home(style: KitchenStyle) = if (style == KitchenStyle.Light) brightHome else home
    fun tileKitchen(style: KitchenStyle) = if (style == KitchenStyle.Light) brightTileKitchen else tileKitchen
}

// Built from the tennis and padel palettes at hue 206° in OKLCH: each colour takes the average tennis/padel lightness for its
// role. Tennis and padel use about 77% of the most chroma sRGB allows for their hue; teal has the least room of any hue at
// that lightness, so it looks dusty at 77% and loud at 100%. This palette uses 90%. The light kitchens are 6.5 lighter than
// the court, Home picture and tile at the same chroma, mirroring the dark kitchen, so they read as the same paint.
internal val PickleballLight = LightPickleballColours(
    accent = Color(0xFF126069), status = Color(0xFF137681), container = Color(0xFFD7EDEF), onContainer = Color(0xFF112E31),
    deep = Color(0xFF18656D), surface = Color(0xFF27919D), kitchen = Color(0xFF207C86), brightKitchen = Color(0xFF41A5B1),
    idle = Color(0xFF0E454B), rim = Color(0xFF104D53),
    homeCourt = Color(0xFF67ABB4), surround = Color(0xFF9BCDD3), haze = Color(0xFFE0EEF0),
    homeKitchen = Color(0xFF549299), brightHomeKitchen = Color(0xFF7BC0C9),
    tile = Color(0xFF58A6B0), tileKitchen = Color(0xFF4B8F98), brightTileKitchen = Color(0xFF6DBBC5),
    farHill = Color(0xFF62B7C2), nearHill = Color(0xFF43919A))
