import SwiftUI

/// The first thing a new user sees: a sport to pick before anything else. It closes only by picking one.
struct WelcomeDialog: View {
    let choose: (Sport) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 0) {
            Y1Mark(numeral: palette.onSurface).frame(width: 64, height: 44)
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
        }
        .padding(.horizontal, 24).padding(.vertical, 28)
        .background(RoundedRectangle(cornerRadius: Radius.extraLarge, style: .continuous).fill(palette.surfaceContainerLow))
        .padding(.horizontal, 24)
        .frame(maxWidth: 560)
    }
}

/// The welcome's two sport buttons on their own, opened from the top of Home. Outside keeps `current`.
struct SportDialog: View {
    let current: Sport
    let choose: (Sport) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        SportChoices(current: current, choose: choose)
            .padding(20)
            .background(RoundedRectangle(cornerRadius: Radius.extraLarge, style: .continuous).fill(palette.surfaceContainerLow))
            .padding(.horizontal, 24)
            .frame(maxWidth: 560)
            .accessibilityElement(children: .contain)
            .accessibilityLabel("Change sport")
    }
}

private struct SportChoices: View {
    let current: Sport?
    let choose: (Sport) -> Void

    var body: some View {
        HStack(spacing: 12) {
            ForEach(Sport.allCases, id: \.self) { sport in
                SportChoice(sport: sport, current: sport == current) { choose(sport) }
            }
        }
    }
}

/// A sport in its own colour. The `current` one has a solid edge and a check.
private struct SportChoice: View {
    let sport: Sport
    let current: Bool
    let choose: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let accent = palette.sportAccent(sport)
        let shape = RoundedRectangle(cornerRadius: Radius.large, style: .continuous)
        Button(action: choose) {
            ZStack(alignment: .topTrailing) {
                VStack(spacing: 10) {
                    Icon(sport.icon, size: 44).foregroundStyle(accent)
                    Text(sport.label).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                }
                .frame(maxWidth: .infinity, minHeight: 112)
                .padding(.vertical, 18)
                if current {
                    Icon(.checkCircle, size: 20).foregroundStyle(accent).padding(8).accessibilityHidden(true)
                }
            }
            .background(shape.fill(accent.opacity(current ? 0.14 : 0.08)))
            .overlay(shape.strokeBorder(current ? accent : accent.opacity(0.45), lineWidth: current ? 2.5 : 1.5))
            .contentShape(shape)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(current ? .isSelected : [])
    }
}
