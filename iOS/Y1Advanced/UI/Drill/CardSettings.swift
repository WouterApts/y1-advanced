import SwiftUI

/// The drill card choices from Settings, as Android's LocalBagStyle, LocalPreviewSpeed and LocalCourtSide.
struct CardSettings {
    var bagStyle: BagStyle = .Graphic
    var previewSpeed: PreviewSpeed = .Real
    var courtSide: CourtSide = .Left
}

private struct CardSettingsKey: EnvironmentKey {
    static let defaultValue = CardSettings()
}

extension EnvironmentValues {
    var cardSettings: CardSettings {
        get { self[CardSettingsKey.self] }
        set { self[CardSettingsKey.self] = newValue }
    }
}

/// Ways a drill card can show that its drill is dynamic. The app shows the tag; the others stay for comparing.
enum DynamicMark: String, CaseIterable {
    case Tag, SideFade, Rail, Tint, Eyebrow, CourtBadge

    var label: String {
        switch self {
        case .Tag: "Dynamic: tag"
        case .SideFade: "Dynamic: green fade from the side"
        case .Rail: "Dynamic: green edge"
        case .Tint: "Dynamic: green card"
        case .Eyebrow: "Dynamic: label over the name"
        case .CourtBadge: "Dynamic: badge on the court"
        }
    }

    @MainActor static var current: DynamicMark = .Tag
}

/// The card-wide part of a dynamic mark: a fade or an edge in the court's green on the text side, or a wash.
struct DynamicMarkBackground: View {
    let mark: DynamicMark?
    let green: Color
    let wash: Color
    let fromRight: Bool

    var body: some View {
        GeometryReader { geo in
            switch mark {
            case .SideFade:
                LinearGradient(easedColors: [green.opacity(0.3), .clear], startPoint: fromRight ? .trailing : .leading,
                               endPoint: UnitPoint(x: fromRight ? 0.4 : 0.6, y: 0.5))
            case .Rail:
                green.frame(width: 5).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: fromRight ? .trailing : .leading)
            case .Tint:
                wash.opacity(0.45)
            default:
                Color.clear
            }
        }
        .allowsHitTesting(false)
    }
}
