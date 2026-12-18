import SwiftUI

struct LandingSpot: Hashable {
    let x: Float
    let z: Float
    let missed: Bool
    var spin = 0

    /// Two shots that bounce within a centimetre, with the same kind of spin, share a spot.
    func sameAs(_ other: LandingSpot) -> Bool { key == other.key }
    private var key: [Int] { [roundToInt(x * 100), roundToInt(z * 100), spin.signum()] }
}

extension PreviewShot {
    var landing: LandingSpot {
        let end = flight.points.last!
        return LandingSpot(x: end.x, z: end.z, missed: flight.stopped || flight.landsShortOfNet, spin: spin)
    }
}

func landingSpots(_ shots: [PreviewShot]) -> [LandingSpot] {
    var spots: [LandingSpot] = []
    for shot in shots {
        let spot = shot.landing
        if !spots.contains(where: spot.sameAs) { spots.append(spot) }
    }
    return spots
}

/// The bounces of the shots that a drill card's 3D view plays. Kept per drill, as Compose's `remember` does, because
/// working them out runs every shot's flight.
@MainActor
func cardLandingSpots(_ drill: Drill, _ preset: Preset?) -> [LandingSpot] {
    let key = LandingKey(drill: drill, preset: preset?.id)
    if let cached = landingCache[key] { return cached }
    let spots: [LandingSpot]
    if let endless = endlessPreview(drill) {
        spots = landingSpots(endless.shots)
    } else {
        var random = KotlinRandom(seed: 0)
        spots = landingSpots(cardPreviewShots(drill, preset, &random))
    }
    if landingCache.count > 400 { landingCache.removeAll() }
    landingCache[key] = spots
    return spots
}

private struct LandingKey: Hashable {
    let drill: Drill
    let preset: String?
}

let LandingDotRadius: CGFloat = 4.6

@MainActor private var landingCache: [LandingKey: [LandingSpot]] = [:]

/// The half court the balls land in, seen from the player's side with the net at the top, and a dot where each shot is
/// estimated to bounce. A ball with topspin is a triangle pointing down instead of a dot, and one with backspin a
/// triangle pointing up. A smaller court can take a smaller `dotRadius`.
struct LandingCourt: View {
    let spots: [LandingSpot]
    let sport: Sport
    var courtPalette: CourtPalette? = nil
    var dotRadius: CGFloat = LandingDotRadius
    @Environment(\.palette) private var palette

    static func aspect(_ sport: Sport) -> CGFloat {
        CGFloat(2 * ShotGeometry.courtHalfWidth(sport) / ShotGeometry.courtHalf(sport))
    }

    var body: some View {
        let colours = courtPalette ?? palette.shotCourt(sport)
        let edge = palette.isLight ? colours.rim : colours.deep
        let halfWidth = CGFloat(ShotGeometry.courtHalfWidth(sport))
        let half = CGFloat(ShotGeometry.courtHalf(sport))
        let shape = RoundedRectangle(cornerRadius: 7)
        Canvas { context, size in
            let scale = size.width / (2 * halfWidth)
            func at(_ x: CGFloat, _ z: CGFloat) -> CGPoint { CGPoint(x: (x + halfWidth) * scale, y: z * scale) }
            func line(_ a: CGPoint, _ b: CGPoint) {
                var p = Path(); p.move(to: a); p.addLine(to: b)
                context.stroke(p, with: .color(colours.line.opacity(0.9)), lineWidth: 1)
            }
            context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(colours.surface))
            if sport == .Pickleball {
                let kitchen = CGFloat(PickleballCourt.kitchen)
                context.fill(Path(CGRect(x: 0, y: 0, width: size.width, height: kitchen * scale)), with: .color(colours.service))
                line(at(-halfWidth, kitchen), at(halfWidth, kitchen))
                line(at(0, kitchen), at(0, half))
            } else if sport == .Padel {
                let service = CGFloat(PadelCourt.service)
                context.fill(Path(CGRect(x: 0, y: 0, width: size.width, height: service * scale)), with: .color(colours.service))
                line(at(-halfWidth, service), at(halfWidth, service))
                line(at(0, 0), at(0, service + CGFloat(PadelCourt.centreLinePast)))
            } else {
                let singles = CGFloat(TennisCourt.singlesHalfWidth), service = CGFloat(TennisCourt.service)
                let corner = at(-singles, 0)
                context.fill(Path(CGRect(x: corner.x, y: corner.y, width: 2 * singles * scale, height: service * scale)),
                             with: .color(colours.service))
                for side: CGFloat in [-1, 1] { line(at(side * singles, 0), at(side * singles, half)) }
                line(at(-singles, service), at(singles, service))
                line(at(0, 0), at(0, service))
                line(at(0, half - 0.35), at(0, half))
            }
            let radius = dotRadius, rim: CGFloat = 0.6
            // Spin markers shrink with the dots, so both keep covering about as much court.
            let shrink = dotRadius / LandingDotRadius
            let core: CGFloat = 1.9 * shrink, cornerRadius: CGFloat = 1.2 * shrink
            for spot in spots {
                let raw = at(CGFloat(spot.x), CGFloat(spot.z))
                // A ball that bounces out, or stops at the net or a wall, sits on the edge it passed.
                let c = CGPoint(x: raw.x.clamped(0, size.width), y: raw.y.clamped(0, size.height))
                let color = spot.missed ? CourtColor.grey : AdvancedRed
                if spot.spin == 0 {
                    context.fill(Path(ellipseIn: CGRect(x: c.x - radius - rim, y: c.y - radius - rim,
                                                        width: 2 * (radius + rim), height: 2 * (radius + rim))), with: .color(.white))
                    context.fill(Path(ellipseIn: CGRect(x: c.x - radius + rim, y: c.y - radius + rim,
                                                        width: 2 * (radius - rim), height: 2 * (radius - rim))), with: .color(color))
                } else {
                    let down = spot.spin > 0
                    context.fill(spinMarker(c, core, cornerRadius + 2 * rim, down), with: .color(.white))
                    context.fill(spinMarker(c, core, cornerRadius, down), with: .color(color))
                }
            }
        }
        .aspectRatio(Self.aspect(sport), contentMode: .fit)
        .clipShape(shape)
        .overlay(shape.strokeBorder(edge, lineWidth: 1.5))
        .accessibilityHidden(true)
    }
}

/// An equilateral triangle centred on `centre`, pointing down or up: a core triangle with an inner circle of radius
/// `core`, grown outwards by `offset`, with round corners of radius `offset`.
private func spinMarker(_ centre: CGPoint, _ core: CGFloat, _ offset: CGFloat, _ down: Bool) -> Path {
    var path = Path()
    let first: Double = down ? 90 : -90
    for corner in 0..<3 {
        let angle = first + Double(corner) * 120
        let radians = angle * .pi / 180
        let vertex = CGPoint(x: centre.x + 2 * core * CGFloat(cos(radians)), y: centre.y + 2 * core * CGFloat(sin(radians)))
        let start = Angle.degrees(angle - 60)
        if corner == 0 {
            path.move(to: CGPoint(x: vertex.x + offset * CGFloat(cos(start.radians)), y: vertex.y + offset * CGFloat(sin(start.radians))))
        }
        path.addArc(center: vertex, radius: offset, startAngle: start, endAngle: .degrees(angle + 60), clockwise: false)
    }
    path.closeSubpath()
    return path
}

/// Forget the kept bounces, after the calibration changes the flights.
@MainActor
func clearLandingCache() { landingCache.removeAll() }
