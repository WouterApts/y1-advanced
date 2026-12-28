import SwiftUI

/// Something a tip points at. A tap on it does `open`, which `action` describes.
struct TipTarget {
    let bounds: CGRect
    let action: String
    let open: () -> Void
}

/// Dims the screen except `highlight`, which holds the `targets`, and explains them. The rectangles are in this view's
/// coordinates. Tapping a target calls its `open`; tapping anywhere else, Got it included, calls `done`.
struct FeatureTip: View {
    let targets: [TipTarget]
    let highlight: CGRect
    let title: String
    let message: String
    let done: () -> Void
    @Environment(\.palette) private var palette

    init(targets: [TipTarget], highlight: CGRect, title: String, message: String, done: @escaping () -> Void) {
        self.targets = targets; self.highlight = highlight; self.title = title; self.message = message; self.done = done
    }

    init(target: CGRect, title: String, message: String, action: String, open: @escaping () -> Void, done: @escaping () -> Void) {
        self.init(targets: [TipTarget(bounds: target, action: action, open: open)], highlight: target, title: title,
                  message: message, done: done)
    }

    var body: some View {
        let radius: CGFloat = 18
        ZStack(alignment: .topLeading) {
            // Shapes, not a canvas that ignores the safe area: they draw past their own frame, so the dimming reaches the
            // screen's edges while the ring keeps the same coordinates as `target`.
            TipDimming(hole: highlight, radius: radius).fill(.black.opacity(0.58), style: FillStyle(eoFill: true))
                .contentShape(Rectangle())
                .onTapGesture(perform: done)
            RoundedRectangle(cornerRadius: radius).stroke(.white, lineWidth: 2)
                .frame(width: highlight.width, height: highlight.height)
                .offset(x: highlight.minX, y: highlight.minY)
                .allowsHitTesting(false)
            TimelineView(.animation) { timeline in
                let pulse = easeInOut(timeline.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 1.4) / 1.4)
                let grow = 10 * pulse
                RoundedRectangle(cornerRadius: radius + grow).stroke(.white.opacity((1 - pulse) * 0.8), lineWidth: 3)
                    .frame(width: highlight.width + 2 * grow, height: highlight.height + 2 * grow)
                    .offset(x: highlight.minX - grow, y: highlight.minY - grow)
            }
            .allowsHitTesting(false)
            ForEach(targets.indices, id: \.self) { i in
                let target = targets[i]
                Button(action: target.open) { Color.clear.contentShape(RoundedRectangle(cornerRadius: radius)) }
                    .buttonStyle(.plain)
                    .frame(width: target.bounds.width, height: target.bounds.height)
                    .offset(x: target.bounds.minX, y: target.bounds.minY)
                    .accessibilityLabel(target.action)
            }
            TipPlacement(highlight: highlight) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(title).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                        .accessibilityAddTraits(.isHeader)
                    Text(message)
                        .textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant).padding(.trailing, 8)
                    HStack { Spacer(); TextButton("Got it", action: done) }
                }
                .padding(EdgeInsets(top: 16, leading: 18, bottom: 6, trailing: 10))
                .background(RoundedRectangle(cornerRadius: Radius.large).fill(palette.surface).shadow(color: .black.opacity(0.2), radius: 6, y: 3))
                TipArrow().fill(palette.surface)
                TipArrow().fill(palette.surface).rotationEffect(.degrees(180))
            }
        }
    }

    private func easeInOut(_ t: Double) -> CGFloat { CGFloat(t < 0.5 ? 2 * t * t : 1 - pow(-2 * t + 2, 2) / 2) }
}

/// Places a tip's card below the highlight, or above it if the screen is too short for that. Of the two arrows after the
/// card, the first points up from below and the second points down from above.
private struct TipPlacement: Layout {
    let highlight: CGRect

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        proposal.replacingUnspecifiedDimensions()
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let side: CGFloat = 18, gap: CGFloat = 14
        let arrow = CGSize(width: 16, height: 8)
        let room = ProposedViewSize(width: max(0, min(bounds.width - 2 * side, 360)), height: nil)
        let height = subviews[0].sizeThatFits(room).height
        let below = highlight.maxY + gap
        let fits = below + arrow.height + height <= bounds.height
        let arrowY = fits ? below : highlight.minY - gap - arrow.height
        let cardY = fits ? below + arrow.height : max(0, arrowY - height)
        let arrowX = side + (highlight.midX - side - arrow.width / 2).clamped(12, 300)
        subviews[0].place(at: CGPoint(x: bounds.minX + side, y: bounds.minY + cardY), proposal: room)
        for i in 1...2 {
            // The other arrow waits far off the screen.
            let x = (i == 1) == fits ? arrowX : -10_000
            subviews[i].place(at: CGPoint(x: bounds.minX + x, y: bounds.minY + arrowY), proposal: ProposedViewSize(arrow))
        }
    }
}

private struct TipArrow: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.minX, y: rect.maxY))
        path.addLine(to: CGPoint(x: rect.midX, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        path.closeSubpath()
        return path
    }
}

/// Everything around `hole`, far enough to cover the bars above and below the safe area.
private struct TipDimming: Shape {
    let hole: CGRect
    let radius: CGFloat

    func path(in rect: CGRect) -> Path {
        var path = Path(rect.insetBy(dx: -200, dy: -200))
        path.addPath(Path(roundedRect: hole, cornerRadius: radius))
        return path
    }
}
