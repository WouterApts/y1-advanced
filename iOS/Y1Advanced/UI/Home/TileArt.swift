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

/// The drawing on Home's Training or My Drills tile, on a flat court.
struct TileArtwork: View {
    let ground: TileGround
    let sport: Sport
    @Environment(\.palette) private var palette

    var body: some View {
        let court = palette.homeTileCourt(sport)
        let padelCourt = ground == .court && sport == .Padel
        let marks = padelCourt ? "tile_padel_court_marks" : ground.marks
        Canvas { context, size in
            // The drawings use a 240 × 92 grid, scaled and centred as an aspect fill.
            let s = max(size.width / 240, size.height / 92)
            let left = (size.width - 240 * s) / 2
            let top = (size.height - 92 * s) / 2
            func at(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: left + x * s, y: top + y * s) }
            func y(_ y: CGFloat) -> CGFloat { top + y * s }
            var shape = Path()
            if padelCourt {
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
            if padelCourt {
                // Faded less than tennis, so the far baseline still reads as the court's end.
                fill = .linearGradient(Gradient(stops: [.init(color: court.opacity(0.45), location: 0), .init(color: court, location: 0.35)]),
                                       startPoint: CGPoint(x: 0, y: y(13.9)), endPoint: CGPoint(x: 0, y: y(92)))
            } else if ground == .court {
                fill = .linearGradient(Gradient(stops: [.init(color: court.opacity(0), location: 0), .init(color: court, location: 0.45)]),
                                       startPoint: CGPoint(x: 0, y: y(9)), endPoint: CGPoint(x: 0, y: y(92)))
            } else {
                fill = .color(court)
            }
            context.fill(shape, with: fill)
            context.draw(Image(marks).resizable(), in: CGRect(x: left, y: top, width: 240 * s, height: 92 * s))
        }
        .aspectRatio(2.25, contentMode: .fit)
        .clipped()
        .accessibilityHidden(true)
    }
}
