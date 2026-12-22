import SwiftUI

/// The first thing a new user sees: a sport to pick before anything else. It closes only by picking one.
struct WelcomeDialog: View {
    let choose: (Sport) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 0) {
            Y1Mark(numeral: palette.onSurface).frame(width: 61, height: 44)
            Spacer().frame(height: 18)
            Text("Welcome to Y1 Advanced!").textStyle(Typo.headlineSmall).foregroundStyle(palette.onSurface)
                .multilineTextAlignment(.center).accessibilityAddTraits(.isHeader)
            Spacer().frame(height: 8)
            Text("Pick your sport").textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurfaceVariant)
            Spacer().frame(height: 22)
            SportChoices(current: nil, choose: choose)
            Spacer().frame(height: 16)
            Text("Switch any time by tapping the sport name at the top.").textStyle(Typo.bodySmall)
                .foregroundStyle(palette.onSurfaceVariant).multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.horizontal, 24).padding(.vertical, 28)
        .background(RoundedRectangle(cornerRadius: Radius.extraLarge, style: .continuous).fill(palette.surfaceContainerLow))
        .padding(.horizontal, 16)
        .frame(maxWidth: 440)
    }
}

/// The welcome's sport buttons on their own, opened from the top of Home. Outside keeps `current`.
struct SportDialog: View {
    let current: Sport
    let choose: (Sport) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        SportChoices(current: current, choose: choose)
            .padding(20)
            .background(RoundedRectangle(cornerRadius: Radius.extraLarge, style: .continuous).fill(palette.surfaceContainerLow))
            .padding(.horizontal, 16)
            .frame(maxWidth: 440)
            .accessibilityElement(children: .contain)
            .accessibilityLabel("Change sport")
    }
}

private struct SportChoices: View {
    let current: Sport?
    let choose: (Sport) -> Void
    @State private var risen = false

    var body: some View {
        VStack(spacing: 12) {
            ForEach(Array(Sport.allCases.enumerated()), id: \.element) { index, sport in
                // Each choice rises into place a little after the one above.
                SportChoice(sport: sport, current: sport == current) { choose(sport) }
                    .opacity(risen ? 1 : 0)
                    .offset(y: risen ? 0 : 14)
                    .animation(.timingCurve(0.4, 0, 0.2, 1, duration: 0.26).delay(0.04 + Double(index) * 0.055), value: risen)
            }
        }
        .onAppear { risen = true }
    }
}

/// A sport in its own colour. The `current` one has a solid edge and a check.
struct SportChoice: View {
    let sport: Sport
    let current: Bool
    let choose: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let accent = palette.sportAccent(sport)
        let face = lerp(palette.surface, accent, current ? 0.1 : 0.035)
        Button(action: choose) {
            HStack(spacing: 14) {
                ZStack(alignment: .bottomTrailing) {
                    Circle().fill(accent.opacity(current ? 0.16 : 0.1)).frame(width: 50, height: 50)
                    Icon(sport.icon, size: 32).foregroundStyle(accent).frame(width: 50, height: 50)
                    if current {
                        ZStack {
                            Circle().fill(face)
                            Circle().fill(accent).padding(2.5)
                            Icon(.check, size: 15).foregroundStyle(palette.surface)
                        }
                        .frame(width: 24, height: 24)
                        .offset(x: 4, y: 4)
                        .accessibilityHidden(true)
                    }
                }
                Text(sport.label).textStyle(SportNameStyle).foregroundStyle(accent).lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.leading, 14).padding(.trailing, 12).padding(.vertical, 10)
            .frame(minHeight: 80)
            .background {
                // Standard size fills the height (2.25× wide, 10 pt past the right edge). On narrower screens, shrink
                // proportionally so the court stays clear of the widest sport label ("Pickleball").
                GeometryReader { geo in
                    let defaultWidth = geo.size.height * 2.25
                    let maxLabel = Sport.allCases.map { textWidth($0.label, SportNameStyle) }.max() ?? 108
                    let textEnd: CGFloat = 14 + 50 + 14 + maxLabel
                    let available = max(72, geo.size.width + 10 - (textEnd + 10))
                    let width = min(defaultWidth, available)
                    let height = width / 2.25
                    let fadeEnd: CGFloat = width < defaultWidth ? 0.30 : 0.5
                    TileArtwork(ground: .court, sport: sport)
                        .frame(width: width, height: height)
                        .mask(LinearGradient(easedStops: [.init(color: .clear, location: 0), .init(color: .white, location: fadeEnd)],
                                             startPoint: .leading, endPoint: .trailing))
                        .position(x: geo.size.width + 10 - width / 2, y: geo.size.height - height / 2)
                }
                .accessibilityHidden(true)
            }
        }
        .buttonStyle(SportChoiceStyle(accent: accent, face: face, current: current))
        .accessibilityAddTraits(current ? .isSelected : [])
    }
}

/// The choice's face sits on a ledge in the sport's colour and sinks onto it while pressed.
private struct SportChoiceStyle: ButtonStyle {
    let accent: Color
    let face: Color
    let current: Bool

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: Radius.large, style: .continuous)
        configuration.label
            .background(shape.fill(face))
            .clipShape(shape)
            .overlay(shape.strokeBorder(current ? accent : accent.opacity(0.3), lineWidth: current ? 2 : 1))
            .contentShape(shape)
            .padding(.bottom, ChoiceLedge)
            .offset(y: configuration.isPressed ? ChoiceLedge : 0)
            .animation(.linear(duration: configuration.isPressed ? 0.055 : 0.11), value: configuration.isPressed)
            // The ledge: the face's own size, ChoiceLedge lower.
            .background { shape.fill(accent.opacity(current ? 1 : 0.55)).padding(.top, ChoiceLedge) }
    }
}

private let ChoiceLedge: CGFloat = 4

private let SportNameStyle = Typo.sportBadge.with { $0.size = 22; $0.lineHeight = 26 }
