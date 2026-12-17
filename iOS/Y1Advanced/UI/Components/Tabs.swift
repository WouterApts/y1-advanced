import SwiftUI

/// Material's secondary tab row: equal tabs, the chosen one in the secondary colour with a line under it.
struct SecondaryTabRow: View {
    let labels: [String]
    let selected: Int
    var background: Color = .clear
    let choose: (Int) -> Void
    @Environment(\.palette) private var palette
    @Namespace private var indicator

    var body: some View {
        HStack(spacing: 0) {
            ForEach(labels.indices, id: \.self) { i in
                let chosen = i == selected
                Button { choose(i) } label: {
                    Text(labels[i]).textStyle(Typo.titleSmall)
                        .foregroundStyle(chosen ? palette.secondary : palette.onSurfaceVariant)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .contentShape(Rectangle())
                        .overlay(alignment: .bottom) {
                            if chosen {
                                palette.secondary.frame(height: 3).matchedGeometryEffect(id: "indicator", in: indicator)
                            }
                        }
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(chosen ? [.isSelected] : [])
            }
        }
        .frame(height: 48)
        .background(background)
        .overlay(alignment: .bottom) { palette.outlineVariant.frame(height: 1) }
        .animation(.easeInOut(duration: 0.25), value: selected)
    }
}
