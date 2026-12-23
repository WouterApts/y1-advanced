import SwiftUI

enum TileGround {
    case court, bounce

    var marks: String {
        switch self {
        case .court: "tile_court_marks"
        case .bounce: "tile_bounce_flight"
        }
    }
}

/// Gives a drawing the full width of a tile, at 2.25 : 1 where the tile is high enough. In a lower tile the drawing loses
/// some of its top and bottom instead, so its ground still reaches both sides.
struct TileWide: Layout {
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let space = proposal.replacingUnspecifiedDimensions()
        return CGSize(width: space.width, height: min(space.width / 2.25, space.height))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        for view in subviews { view.place(at: bounds.origin, anchor: .topLeading, proposal: ProposedViewSize(bounds.size)) }
    }
}

/// The drawing on Home's Training or My Drills tile, on a flat court. It fills the size it is given.
struct TileArtwork: View {
    let ground: TileGround
    let sport: Sport
    @Environment(\.palette) private var palette

    var body: some View {
        let court = palette.homeTileCourt(sport)
        let padelCourt = ground == .court && sport == .Padel
        let pickleballCourt = ground == .court && sport == .Pickleball
        let marks = switch (ground, sport) {
        case (.court, .Padel): "tile_padel_court_marks"
        case (.court, .Pickleball): "tile_pickleball_court_marks"
        case (.bounce, .Pickleball): "tile_pickleball_bounce_flight"
        default: ground.marks
        }
        Canvas { context, size in
            // The drawings use a 240 × 92 grid, scaled and centred as an aspect fill.
            let s = max(size.width / 240, size.height / 92)
            let left = (size.width - 240 * s) / 2
            let top = (size.height - 92 * s) / 2
            func at(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: left + x * s, y: top + y * s) }
            func y(_ y: CGFloat) -> CGFloat { top + y * s }
            var shape = Path()
            if pickleballCourt {
                shape.move(to: at(68.9, 13.9)); shape.addLine(to: at(171.1, 13.9))
                shape.addLine(to: at(229.5, 92)); shape.addLine(to: at(10.5, 92))
            } else if padelCourt {
                // The padel court's own edges, from its far baseline to past the bottom: without walls, the ground
                // ends where the court does.
                shape.move(to: at(63.8, 13.9)); shape.addLine(to: at(176.2, 13.9))
                shape.addLine(to: at(241, 92)); shape.addLine(to: at(-1, 92))
            } else if ground == .court {
                shape.move(to: at(70, 9)); shape.addLine(to: at(170, 9)); shape.addLine(to: at(240, 92)); shape.addLine(to: at(0, 92))
            } else {
                // A rise from (0, 88) through (95, 62) to (240, 62), as a cubic curve.
                shape.move(to: at(0, 88))
                shape.addCurve(to: at(240, 62), control1: at(63.3, 70.7), control2: at(143.3, 62))
                shape.addLine(to: at(240, 92)); shape.addLine(to: at(0, 92))
            }
            shape.closeSubpath()
            let fill: GraphicsContext.Shading
            if padelCourt || pickleballCourt {
                // Faded less than tennis, so the far baseline still reads as the court's end.
                fill = .linearGradient(Gradient(easedStops: [.init(color: court.opacity(0.45), location: 0), .init(color: court, location: 0.35)]),
                                       startPoint: CGPoint(x: 0, y: y(13.9)), endPoint: CGPoint(x: 0, y: y(92)))
            } else if ground == .court {
                fill = .linearGradient(Gradient(easedStops: [.init(color: court.opacity(0), location: 0), .init(color: court, location: 0.45)]),
                                       startPoint: CGPoint(x: 0, y: y(9)), endPoint: CGPoint(x: 0, y: y(92)))
            } else {
                fill = .color(court)
            }
            context.fill(shape, with: fill)
            if pickleballCourt {
                var kitchen = Path()
                kitchen.move(to: at(57.8, 28.7)); kitchen.addLine(to: at(182.2, 28.7))
                kitchen.addLine(to: at(198, 49.7)); kitchen.addLine(to: at(42, 49.7)); kitchen.closeSubpath()
                let tint = palette.homeTileKitchen
                context.fill(kitchen, with: .linearGradient(
                    Gradient(easedStops: [.init(color: tint.opacity(0.6), location: 0), .init(color: tint, location: 0.45)]),
                    startPoint: at(0, 28.7), endPoint: at(0, 49.7)))
            }
            context.draw(Image(marks).resizable(), in: CGRect(x: left, y: top, width: 240 * s, height: 92 * s))
        }
        .clipped()
        .accessibilityHidden(true)
    }
}
