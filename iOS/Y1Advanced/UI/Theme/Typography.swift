import CoreText
import SwiftUI

/// A Compose `TextStyle`: size, line height and tracking in points (1 sp = 1 pt).
struct TextStyle: Hashable, Sendable {
    var size: CGFloat
    var lineHeight: CGFloat
    var weight: Font.Weight = .regular
    var tracking: CGFloat = 0
    var italic = false
    var tabular = false
    /// Android's digits and unit marks, from `RobotoNumbers`. Its digits are all equally wide.
    var android = false

    func with(_ change: (inout TextStyle) -> Void) -> TextStyle { var copy = self; change(&copy); return copy }

    func scaled(_ factor: CGFloat) -> TextStyle { with { $0.size *= factor; $0.lineHeight *= factor } }

    var font: Font {
        if android { return .custom(RobotoNumbers.name(weight), fixedSize: size) }
        var font = Font.system(size: size, weight: weight)
        if italic { font = font.italic() }
        if tabular { font = font.monospacedDigit() }
        return font
    }

    var uiFont: UIFont {
        if android, let font = UIFont(name: RobotoNumbers.name(weight), size: size) { return font }
        var font = UIFont.systemFont(ofSize: size, weight: weight.uiWeight)
        if italic, let descriptor = font.fontDescriptor.withSymbolicTraits(.traitItalic) {
            font = UIFont(descriptor: descriptor, size: size)
        }
        return font
    }
}

/// The cuts of Roboto in Resources/Fonts, holding digits and unit marks (tools/build_number_font.py).
enum RobotoNumbers {
    private static let registered: Void = {
        for style in ["Black", "Bold", "SemiBold"] {
            guard let url = Bundle.main.url(forResource: "RobotoNumbers-\(style)", withExtension: "ttf") else { continue }
            CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
        }
    }()

    static func name(_ weight: Font.Weight) -> String {
        _ = registered
        switch weight {
        case .black, .heavy: return "RobotoNumbers-Black"
        case .semibold: return "RobotoNumbers-SemiBold"
        default: return "RobotoNumbers-Bold"
        }
    }
}

private extension Font.Weight {
    var uiWeight: UIFont.Weight {
        switch self {
        case .ultraLight: .ultraLight
        case .thin: .thin
        case .light: .light
        case .medium: .medium
        case .semibold: .semibold
        case .bold: .bold
        case .heavy: .heavy
        case .black: .black
        default: .regular
        }
    }
}

private let naturalLineHeights = TextCache<TextStyle, CGFloat>(limit: 500)

extension View {
    /// Font, tracking and the extra line spacing that gives the style's line height.
    func textStyle(_ style: TextStyle) -> some View {
        let natural = naturalLineHeights.value(style) { style.uiFont.lineHeight }
        return font(style.font).tracking(style.tracking).lineSpacing(max(0, style.lineHeight - natural))
    }
}

extension Text {
    func textStyle(_ style: TextStyle) -> Text { font(style.font).tracking(style.tracking) }
}

/// The app's type scale from Type.kt. Compose's Roboto is shown here as the system font.
enum Typo {
    static let displaySmall = TextStyle(size: 36, lineHeight: 40, weight: .black, tracking: -1.2)
    static let headlineSmall = TextStyle(size: 23, lineHeight: 28, weight: .bold, tracking: -0.2)
    static let titleLarge = TextStyle(size: 20, lineHeight: 25, weight: .bold)
    static let titleMedium = TextStyle(size: 18, lineHeight: 23, weight: .semibold)
    static let titleSmall = TextStyle(size: 15, lineHeight: 20, weight: .semibold, tracking: 0.1)
    static let bodyLarge = TextStyle(size: 16, lineHeight: 22, tracking: 0.5)
    static let bodyMedium = TextStyle(size: 14, lineHeight: 20, tracking: 0.25)
    static let bodySmall = TextStyle(size: 13, lineHeight: 18, tracking: 0.4)
    static let labelLarge = TextStyle(size: 16, lineHeight: 20, weight: .bold, tracking: 0.1)
    static let labelMedium = TextStyle(size: 13, lineHeight: 16, weight: .medium, tracking: 0.2)
    static let labelSmall = TextStyle(size: 11, lineHeight: 14, weight: .semibold, tracking: 0.3)

    /// Material's own label size, for text buttons, dialog buttons and chips. The app's `labelLarge` is bigger.
    static let materialLabel = labelLarge.with { $0.size = 14; $0.weight = .medium }
    static let selectedBadge = labelSmall.with { $0.italic = true }
    static let tagChip = bodyMedium.with { $0.size = 13; $0.lineHeight = 18; $0.weight = .medium; $0.tracking = 0.1 }
    static let brandTitle = titleLarge.with { $0.weight = .black; $0.lineHeight = 22; $0.tracking = -0.5 }
    static let sportBadge = titleMedium.with { $0.size = 17; $0.weight = .heavy; $0.italic = true; $0.lineHeight = 20; $0.tracking = 0.4 }
    static let pageTitles = [1.0, 0.9, 0.8].map { headlineSmall.scaled($0) }
    static let bagName = titleSmall.with { $0.weight = .bold; $0.size = 14; $0.lineHeight = 16; $0.tracking = 0 }
    static let bookmarkLabel = labelSmall.with { $0.size = 9; $0.lineHeight = 10 }
    static let drillNames = [1.0, 0.95, 0.9, 0.85, 0.8].map { titleLarge.scaled($0) }
    static let selectionNames = stride(from: 26, through: 16, by: -1).map { size in
        titleLarge.with { $0.size = CGFloat(size); $0.lineHeight = CGFloat(size) * 1.12 }
    }
}

/// NumberStyle from Type.kt: tabular figures for counts, times and levels.
enum NumberStyle {
    static let badge = Typo.labelSmall.with { $0.tabular = true }
    static let chance = Typo.labelMedium.with { $0.weight = .semibold; $0.tabular = true }
    static let tagCount = badge.with { $0.size = 12; $0.lineHeight = 16 }
    static let small = TextStyle(size: 16, lineHeight: 20, weight: .bold, tabular: true)
    static let medium = TextStyle(size: 18, lineHeight: 22, weight: .bold, tabular: true)
    static let total = TextStyle(size: 22, lineHeight: 28, weight: .bold, tabular: true)
    static let pill = small.with { $0.weight = .heavy }
    static let pillLarge = medium.with { $0.weight = .heavy }
    static let large = TextStyle(size: 28, lineHeight: 32, weight: .bold, tabular: true)
    static let largeLong = large.with { $0.size = 23; $0.lineHeight = 27 }
    static let hero = TextStyle(size: 34, lineHeight: 38, weight: .bold, tracking: -0.8, tabular: true)
    /// The Y1's battery on Home, in Android's own digits.
    static let battery = hero.with { $0.android = true; $0.tracking = -0.045 * $0.size }
    static func batteryPercent(_ digits: TextStyle) -> TextStyle {
        digits.with { $0.size *= 0.58; $0.weight = .semibold; $0.tracking = 0 }
    }
    static let batterySmall = small.with { $0.android = true }
    static let giant = TextStyle(size: 60, lineHeight: 66, weight: .black, tracking: -1.2, tabular: true)
    /// Relative sizes and weights of the span styles, applied to the surrounding style's size.
    static let suffixScale: CGFloat = 0.72
    static let suffixWeight: Font.Weight = .semibold
    static let pointScale: CGFloat = 0.7
}

/// Material shapes from Theme.kt.
enum Radius {
    static let extraSmall: CGFloat = 8
    static let small: CGFloat = 12
    static let medium: CGFloat = 16
    static let large: CGFloat = 22
    static let extraLarge: CGFloat = 28
}

/// A bookmark ribbon: a rectangle with a notch cut up into its foot.
struct BookmarkShape: Shape {
    func path(in rect: CGRect) -> Path {
        var p = Path()
        p.move(to: CGPoint(x: rect.minX, y: rect.minY))
        p.addLine(to: CGPoint(x: rect.maxX, y: rect.minY))
        p.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        p.addLine(to: CGPoint(x: rect.midX, y: rect.minY + rect.height * 0.8))
        p.addLine(to: CGPoint(x: rect.minX, y: rect.maxY))
        p.closeSubpath()
        return p
    }
}

/// AdvancedTheme: puts the sport's palette in the environment and sets the colour scheme to match.
struct AdvancedTheme: ViewModifier {
    var mode: String = "System"
    var sport: Sport = .Tennis
    var kitchenStyle: KitchenStyle = .Light
    @Environment(\.colorScheme) private var system

    func body(content: Content) -> some View {
        let dark = mode == "Dark" || (mode == "System" && system == .dark)
        let palette = Palette.of(dark: dark, sport: sport, kitchenStyle: kitchenStyle)
        content
            .environment(\.palette, palette)
            .environment(\.activeSport, sport)
            .tint(palette.primary)
            .foregroundStyle(palette.onSurface)
    }
}

extension View {
    func advancedTheme(mode: String = "System", sport: Sport = .Tennis, kitchenStyle: KitchenStyle = .Light) -> some View {
        modifier(AdvancedTheme(mode: mode, sport: sport, kitchenStyle: kitchenStyle))
    }

    /// The background of most pages: plain at the top, a little darker towards the foot.
    func warmNeutralWash(_ palette: Palette, enabled: Bool = true) -> some View {
        background {
            if enabled {
                LinearGradient(easedStops: [.init(color: palette.background, location: 0),
                                       .init(color: palette.background, location: 0.58),
                                       .init(color: palette.washFoot, location: 1)], startPoint: .top, endPoint: .bottom)
                    .ignoresSafeArea()
            } else {
                palette.background.ignoresSafeArea()
            }
        }
    }
}
