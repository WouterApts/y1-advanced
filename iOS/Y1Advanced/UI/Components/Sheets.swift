import SwiftUI

extension View {
    /// Makes a sheet as tall as its content, as Android's bottom sheets are, and no taller than the screen allows; a scroll view
    /// inside takes what is left. iOS sheets always get a height of their own otherwise, whatever they hold.
    /// With `holdsHeight` the sheet does not shrink again, for one that lists the results of a search.
    func contentHeightSheet(holdsHeight: Bool = false) -> some View {
        modifier(ContentHeightSheet(holdsHeight: holdsHeight))
    }
}

private struct ContentHeightSheet: ViewModifier {
    let holdsHeight: Bool
    @State private var height: CGFloat = 300

    func body(content: Content) -> some View {
        FullHeightProbe {
            content
            Color.clear
                .allowsHitTesting(false)
                .onGeometryChange(for: CGFloat.self) { $0.size.height.rounded(.up) } action: { full in
                    height = holdsHeight ? max(height, full) : full
                }
        }
        .presentationDetents([.height(height)])
    }
}

/// Lays out its first view as usual and gives the second one the height the first would have with nothing to scroll.
private struct FullHeightProbe: Layout {
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        subviews[0].sizeThatFits(proposal)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        subviews[0].place(at: bounds.origin, proposal: ProposedViewSize(bounds.size))
        let full = subviews[0].sizeThatFits(ProposedViewSize(width: bounds.width, height: nil)).height
        subviews[1].place(at: bounds.origin, proposal: ProposedViewSize(width: 0, height: full))
    }
}
