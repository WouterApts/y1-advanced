import SwiftUI

/// Dims the screen except `target`, a control in this view's coordinates, and explains it. Tapping the target calls
/// `open`; tapping anywhere else, Got it included, calls `done`.
struct FeatureTip: View {
    let target: CGRect
    let title: String
    let message: String
    let action: String
    let open: () -> Void
    let done: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let radius: CGFloat = 18
        ZStack(alignment: .topLeading) {
            TimelineView(.animation) { timeline in
                let pulse = easeInOut(timeline.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 1.4) / 1.4)
                Canvas { context, size in
                    var dim = Path(CGRect(origin: .zero, size: size))
                    dim.addPath(Path(roundedRect: target, cornerRadius: radius))
                    context.fill(dim, with: .color(.black.opacity(0.58)), style: FillStyle(eoFill: true))
                    context.stroke(Path(roundedRect: target, cornerRadius: radius), with: .color(.white), lineWidth: 2)
                    let grow = 10 * pulse
                    context.stroke(Path(roundedRect: target.insetBy(dx: -grow, dy: -grow), cornerRadius: radius + grow),
                                   with: .color(.white.opacity((1 - pulse) * 0.8)), lineWidth: 3)
                }
            }
            .ignoresSafeArea()
            .contentShape(Rectangle())
            .onTapGesture(perform: done)
            Button(action: open) { Color.clear.contentShape(RoundedRectangle(cornerRadius: radius)) }
                .buttonStyle(.plain)
                .frame(width: target.width, height: target.height)
                .offset(x: target.minX, y: target.minY)
                .accessibilityLabel(action)
            VStack(alignment: .leading, spacing: 0) {
                // Points up at the target.
                Path { p in p.move(to: CGPoint(x: 0, y: 8)); p.addLine(to: CGPoint(x: 8, y: 0)); p.addLine(to: CGPoint(x: 16, y: 8)); p.closeSubpath() }
                    .fill(palette.surface)
                    .frame(width: 16, height: 8)
                    .padding(.leading, (target.midX - 18 - 8).clamped(12, 300))
                VStack(alignment: .leading, spacing: 4) {
                    Text(title).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                        .accessibilityAddTraits(.isHeader)
                    Text(message)
                        .textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant).padding(.trailing, 8)
                    HStack { Spacer(); TextButton("Got it", action: done) }
                }
                .padding(EdgeInsets(top: 16, leading: 18, bottom: 6, trailing: 10))
                .background(RoundedRectangle(cornerRadius: Radius.large).fill(palette.surface).shadow(color: .black.opacity(0.2), radius: 6, y: 3))
            }
            .padding(.horizontal, 18)
            .frame(maxWidth: 396, alignment: .leading)
            .offset(y: target.maxY + 14)
        }
    }

    private func easeInOut(_ t: Double) -> CGFloat { CGFloat(t < 0.5 ? 2 * t * t : 1 - pow(-2 * t + 2, 2) / 2) }
}
