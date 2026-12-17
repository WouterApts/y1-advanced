import SwiftUI
import UIKit

extension Color {
    /// 0xAARRGGBB, as Compose writes colours.
    init(argb: UInt32) {
        self.init(.sRGB, red: Double((argb >> 16) & 0xFF) / 255, green: Double((argb >> 8) & 0xFF) / 255,
                  blue: Double(argb & 0xFF) / 255, opacity: Double((argb >> 24) & 0xFF) / 255)
    }

    var components: (r: Double, g: Double, b: Double, a: Double) {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        UIColor(self).getRed(&r, green: &g, blue: &b, alpha: &a)
        return (r, g, b, a)
    }

    /// Relative luminance, as Compose's `Color.luminance()`.
    var luminance: Double {
        func linear(_ c: Double) -> Double { c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4) }
        let c = components
        return 0.2126 * linear(c.r) + 0.7152 * linear(c.g) + 0.0722 * linear(c.b)
    }

    func alpha(_ value: Double) -> Color { opacity(value) }
}

/// Compose's `lerp(Color, Color, Float)`, mixing in sRGB.
func lerp(_ a: Color, _ b: Color, _ t: Double) -> Color {
    let x = a.components, y = b.components
    return Color(.sRGB, red: x.r + (y.r - x.r) * t, green: x.g + (y.g - x.g) * t, blue: x.b + (y.b - x.b) * t,
                 opacity: x.a + (y.a - x.a) * t)
}

let AdvancedRed = Color(argb: 0xFFCC3045)
let Ink = Color(argb: 0xFF202625)

enum CourtColor {
    static let deep = Color(argb: 0xFF203B32)
    static let surface = Color(argb: 0xFF244F41)
    static let service = Color(argb: 0xFF2D5A49)
    static let line = Color(argb: 0xFFCFDED0)
    static let target = Color(argb: 0xFFEDF3E9)
    static let grey = Color(argb: 0xFFCED2CD)
    static let ball = Color.white
}

/// Material 3's colour roles, with the values the Android app sets in Theme.kt.
struct Palette {
    var primary, onPrimary, primaryContainer, onPrimaryContainer, inversePrimary: Color
    var secondary, onSecondary, secondaryContainer, onSecondaryContainer: Color
    var tertiary, onTertiary, tertiaryContainer, onTertiaryContainer: Color
    var background, onBackground, surface, onSurface, surfaceVariant, onSurfaceVariant, surfaceTint: Color
    var inverseSurface, inverseOnSurface, outline, outlineVariant: Color
    var surfaceBright, surfaceDim: Color
    var surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest: Color
    var error = Color(argb: 0xFFB3261E)
    var onError = Color.white
    var errorContainer = Color(argb: 0xFFF9DEDC)
    var onErrorContainer = Color(argb: 0xFF410E0B)
    let isLight: Bool

    static let light = Palette(
        primary: AdvancedRed, onPrimary: .white,
        primaryContainer: Color(argb: 0xFFFFE7E9), onPrimaryContainer: Color(argb: 0xFF872334),
        inversePrimary: Color(argb: 0xFFFF8994),
        secondary: Color(argb: 0xFF2F5E4E), onSecondary: .white,
        secondaryContainer: Color(argb: 0xFFDDEBE3), onSecondaryContainer: Color(argb: 0xFF173A2E),
        tertiary: Color(argb: 0xFF2F5E4E), onTertiary: .white,
        tertiaryContainer: Color(argb: 0xFFDDEBE3), onTertiaryContainer: Color(argb: 0xFF173A2E),
        background: Color(argb: 0xFFF8F8F5), onBackground: Ink,
        surface: .white, onSurface: Ink,
        surfaceVariant: Color(argb: 0xFFEEF0EC), onSurfaceVariant: Color(argb: 0xFF5B6462),
        surfaceTint: Color(argb: 0xFF5B6462),
        inverseSurface: Color(argb: 0xFF2E3432), inverseOnSurface: Color(argb: 0xFFF1F4F0),
        outline: Color(argb: 0xFF8A938F), outlineVariant: Color(argb: 0xFFCFD4CF),
        surfaceBright: Color(argb: 0xFFF8F8F5), surfaceDim: Color(argb: 0xFFD9DCD6),
        surfaceContainerLowest: .white, surfaceContainerLow: Color(argb: 0xFFF4F5F1),
        surfaceContainer: Color(argb: 0xFFEFF1EC), surfaceContainerHigh: Color(argb: 0xFFE9EBE6),
        surfaceContainerHighest: Color(argb: 0xFFE3E6E0), isLight: true)

    static let dark = Palette(
        primary: Color(argb: 0xFFFF8994), onPrimary: Color(argb: 0xFF52091B),
        primaryContainer: Color(argb: 0xFF592934), onPrimaryContainer: Color(argb: 0xFFFFDFE1),
        inversePrimary: AdvancedRed,
        secondary: Color(argb: 0xFF9CCFB9), onSecondary: Color(argb: 0xFF0F3326),
        secondaryContainer: Color(argb: 0xFF284A3D), onSecondaryContainer: Color(argb: 0xFFCDEBDD),
        tertiary: Color(argb: 0xFF9CCFB9), onTertiary: Color(argb: 0xFF0F3326),
        tertiaryContainer: Color(argb: 0xFF284A3D), onTertiaryContainer: Color(argb: 0xFFCDEBDD),
        background: Color(argb: 0xFF131817), onBackground: Color(argb: 0xFFF1F4F0),
        surface: Color(argb: 0xFF202725), onSurface: Color(argb: 0xFFF1F4F0),
        surfaceVariant: Color(argb: 0xFF2A322F), onSurfaceVariant: Color(argb: 0xFFBCC6C1),
        surfaceTint: Color(argb: 0xFFBCC6C1),
        inverseSurface: Color(argb: 0xFFE1E4E0), inverseOnSurface: Color(argb: 0xFF2E3432),
        outline: Color(argb: 0xFF87918C), outlineVariant: Color(argb: 0xFF414A46),
        surfaceBright: Color(argb: 0xFF353C3A), surfaceDim: Color(argb: 0xFF131817),
        surfaceContainerLowest: Color(argb: 0xFF0E1211), surfaceContainerLow: Color(argb: 0xFF1A201E),
        surfaceContainer: Color(argb: 0xFF1E2422), surfaceContainerHigh: Color(argb: 0xFF252C2A),
        surfaceContainerHighest: Color(argb: 0xFF2E3633),
        error: Color(argb: 0xFFF2B8B5), onError: Color(argb: 0xFF601410),
        errorContainer: Color(argb: 0xFF8C1D18), onErrorContainer: Color(argb: 0xFFF9DEDC), isLight: false)

    static let tennisAccentLight = Color(argb: 0xFF2D6A4C)
    static let tennisAccentDark = Color(argb: 0xFF9CCFB4)
    static let padelAccentLight = Color(argb: 0xFF1D4C85)
    static let padelAccentDark = Color(argb: 0xFFA6C5EE)

    /// The scheme for a sport, as `AdvancedTheme` builds it.
    static func of(dark: Bool, sport: Sport) -> Palette {
        var p = dark ? Palette.dark : Palette.light
        if sport == .Padel {
            if dark {
                p.secondary = padelAccentDark; p.onSecondary = Color(argb: 0xFF0B2747)
                p.secondaryContainer = Color(argb: 0xFF233B5B); p.onSecondaryContainer = Color(argb: 0xFFD5E3F7)
                p.tertiary = padelAccentDark; p.onTertiary = Color(argb: 0xFF0B2747)
                p.tertiaryContainer = Color(argb: 0xFF233B5B); p.onTertiaryContainer = Color(argb: 0xFFD5E3F7)
            } else {
                p.secondary = padelAccentLight; p.onSecondary = .white
                p.secondaryContainer = Color(argb: 0xFFDCE6F4); p.onSecondaryContainer = Color(argb: 0xFF0E2A4C)
                p.tertiary = padelAccentLight; p.onTertiary = .white
                p.tertiaryContainer = Color(argb: 0xFFDCE6F4); p.onTertiaryContainer = Color(argb: 0xFF0E2A4C)
            }
        } else if dark {
            p.secondary = tennisAccentDark; p.onSecondary = Color(argb: 0xFF0F3321)
            p.secondaryContainer = Color(argb: 0xFF284A39); p.tertiary = tennisAccentDark
            p.onTertiary = Color(argb: 0xFF0F3321); p.tertiaryContainer = Color(argb: 0xFF284A39)
        } else {
            p.secondary = tennisAccentLight; p.onSecondaryContainer = Color(argb: 0xFF173A29)
            p.tertiary = tennisAccentLight; p.onTertiaryContainer = Color(argb: 0xFF173A29)
        }
        return p
    }

    /// A sport's own accent in any sport's theme, so Tennis and Padel keep their colours side by side.
    func sportAccent(_ sport: Sport) -> Color {
        sport == .Padel ? (isLight ? Self.padelAccentLight : Self.padelAccentDark)
            : (isLight ? Self.tennisAccentLight : Self.tennisAccentDark)
    }

    // The app's own roles from Color.kt.
    var sequencePanel: Color { isLight ? surfaceContainer : surfaceContainerLowest }
    var sequenceHeader: Color { isLight ? surfaceDim : surfaceContainerHighest }
    var sequenceRowHandle: Color { lerp(surface, onSurfaceVariant, 0.18) }
    var bagZoneLight: Color { isLight ? Color(argb: 0xFFFAFAFA) : surfaceContainerLow }
    var bagZoneDark: Color { isLight ? Color(argb: 0xFFEEEEEE) : surfaceContainerHigh }
    var sessionPlay: Color { onSurface }
    var onSessionPlay: Color { surface }
    var homeConnect: Color { onSurface }
    var onHomeConnect: Color { surface }
    var homeConnectSheen: Color { lerp(homeConnect, .white, 0.13) }
    var homeConnectRim: Color { Color.white.opacity(isLight ? 0.55 : 0.3) }
    var coverBadge: Color { Ink.opacity(0.92) }
    var onCoverBadge: Color { .white }
    var coverBadgeRim: Color { Color.white.opacity(0.42) }
    var coverProgressDone: Color { Color(argb: 0xFF4CC36B) }
    var coverProgressCurrent: Color { Color(argb: 0xFFE6455A) }
    var coverProgressTrack: Color { Color.white.opacity(0.28) }
    var glassVeil: Color { isLight ? Color.white.opacity(0.5) : surface.opacity(0.45) }
    var glassRim: Color { Color.white.opacity(isLight ? 0.95 : 0.22) }
    func buttonSheen(_ fill: Color) -> Color { lerp(fill, .white, isLight ? 0.1 : 0.07) }
    var buttonRim: Color { Color.white.opacity(isLight ? 0.45 : 0.2) }
    var footButtonEdge: Color { Color.white.opacity(isLight ? 0.7 : 0.14) }
    var tileLedge: Color { isLight ? lerp(outlineVariant, .white, 0.32) : lerp(surfaceContainerLowest, .black, 0.35) }
    var tileLedgeFoot: Color { isLight ? lerp(outlineVariant, .white, 0.1) : lerp(surfaceContainerLowest, .black, 0.45) }
    var tileShadow: Color { isLight ? Ink.opacity(0.13) : Color.black.opacity(0.45) }
    var bluetooth: Color { isLight ? Color(argb: 0xFF166BD1) : Color(argb: 0xFF83BCFF) }
    var onBluetooth: Color { isLight ? .white : Color(argb: 0xFF06294F) }
    var success: Color { isLight ? Color(argb: 0xFF23873F) : Color(argb: 0xFF7FD68E) }
    var successContainer: Color { isLight ? Color(argb: 0xFFDFF3E2) : Color(argb: 0xFF1F3D27) }
    var washFoot: Color {
        isLight ? lerp(surfaceContainerHighest, surfaceDim, 0.45) : lerp(surfaceContainerHigh, surfaceContainerHighest, 0.45)
    }

    func homeCourt(_ sport: Sport) -> HomeCourtColours {
        switch (sport == .Padel, isLight) {
        case (true, true): .padelLight
        case (true, false): .padelDark
        case (false, true): .tennisLight
        case (false, false): .tennisDark
        }
    }

    /// In light tennis, Home's Training and My Drills tiles take a clearer green than Home's court picture.
    func homeTileCourt(_ sport: Sport) -> Color {
        sport != .Padel && isLight ? Color(argb: 0xFF63AA82) : homeCourt(sport).court
    }

    func coverScene(_ sport: Sport) -> CoverSceneColours {
        switch (sport == .Padel, isLight) {
        case (true, true): CoverSceneColours(sky: Color(argb: 0xFFFEF5F1), farHill: Color(argb: 0xFF82B0DF), nearHill: Color(argb: 0xFF5187C2))
        case (true, false): CoverSceneColours(sky: Color(argb: 0xFF151C26), farHill: Color(argb: 0xFF325073), nearHill: Color(argb: 0xFF243F60))
        case (false, true): CoverSceneColours(sky: Color(argb: 0xFFFEF5F1), farHill: Color(argb: 0xFF74B792), nearHill: Color(argb: 0xFF4C966E))
        case (false, false): CoverSceneColours(sky: Color(argb: 0xFF1A2220), farHill: Color(argb: 0xFF35594B), nearHill: Color(argb: 0xFF284A3D))
        }
    }

    func shotCourt(_ sport: Sport) -> CourtPalette {
        sport == .Padel ? (isLight ? .padelShotLight : .padelShotDark) : (isLight ? .tennisShotLight : .tennisShotDark)
    }
}

func buttonShade(_ fill: Color) -> Color { lerp(fill, .black, 0.05) }

struct CourtPalette {
    let deep, surface, service, line, target: Color
    var glass: Color = .clear
    var idle: Color? = nil
    var rim: Color = Ink
    var idleColor: Color { idle ?? deep }

    static let tennis = CourtPalette(deep: CourtColor.deep, surface: CourtColor.surface, service: CourtColor.service,
                                     line: CourtColor.line, target: CourtColor.target)
    static let padel = CourtPalette(deep: Color(argb: 0xFF16304D), surface: Color(argb: 0xFF1F5690), service: Color(argb: 0xFF245E9B),
                                    line: Color(argb: 0xFFE3ECF6), target: Color(argb: 0xFFEDF3FA), glass: Color(argb: 0xFFBFD9F2))
    static let tennisShotLight = CourtPalette(deep: Color(argb: 0xFF2D6A4C), surface: Color(argb: 0xFF3F9466),
        service: Color(argb: 0xFF49A071), line: .white, target: .white, idle: Color(argb: 0xFF1B4634), rim: Color(argb: 0xFF1F4D37))
    static let padelShotLight = CourtPalette(deep: Color(argb: 0xFF1F4A80), surface: Color(argb: 0xFF3479C6),
        service: Color(argb: 0xFF3F84CE), line: .white, target: .white, glass: Color(argb: 0xFF9EC0E8),
        idle: Color(argb: 0xFF14355F), rim: Color(argb: 0xFF173A63))
    static let tennisShotDark = CourtPalette(deep: Color(argb: 0xFF213F36), surface: Color(argb: 0xFF2E5B49),
        service: Color(argb: 0xFF336350), line: Color(argb: 0xFFE6EFE9), target: Color(argb: 0xFFE6EFE9))
    static let padelShotDark = CourtPalette(deep: Color(argb: 0xFF1D3552), surface: Color(argb: 0xFF2A5585),
        service: Color(argb: 0xFF2F5C8E), line: Color(argb: 0xFFE6EDF6), target: Color(argb: 0xFFE6EDF6), glass: Color(argb: 0xFF9CC3EB))
}

extension Sport {
    var court: CourtPalette { self == .Padel ? .padel : .tennis }
}

struct HomeCourtColours {
    let court, surround, haze, line: Color
    var walls: Color = .clear

    static let tennisLight = HomeCourtColours(court: Color(argb: 0xFF7DB594), surround: Color(argb: 0xFFA9CEB6),
                                              haze: Color(argb: 0xFFE5F0E9), line: .white)
    static let padelLight = HomeCourtColours(court: Color(argb: 0xFF6E9DD2), surround: Color(argb: 0xFFA9C3E2),
                                             haze: Color(argb: 0xFFE6EDF6), line: .white, walls: Color(argb: 0xFFE4F0FC).opacity(0.38))
    static let tennisDark = HomeCourtColours(court: Color(argb: 0xFF2E5B49), surround: Color(argb: 0xFF213F36),
                                             haze: Color(argb: 0xFF151D1B), line: Color.white.opacity(0.62))
    static let padelDark = HomeCourtColours(court: Color(argb: 0xFF2A5585), surround: Color(argb: 0xFF1D3552),
                                            haze: Color(argb: 0xFF141922), line: Color.white.opacity(0.62),
                                            walls: Color(argb: 0xFF9CC3EB).opacity(0.16))
}

struct CoverSceneColours {
    let sky, farHill, nearHill: Color
}

private struct PaletteKey: EnvironmentKey {
    static let defaultValue = Palette.light
}

extension EnvironmentValues {
    var palette: Palette {
        get { self[PaletteKey.self] }
        set { self[PaletteKey.self] = newValue }
    }
}
