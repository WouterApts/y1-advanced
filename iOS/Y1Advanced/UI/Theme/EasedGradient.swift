import SwiftUI

// The app's gradients blend along an ease-in-out curve instead of a straight line, as Android's Gradients.kt does. A
// straight blend shows a faint edge where it starts and where it ends, most of all in a fade to transparent; an eased
// one runs out smoothly.

/// Extra stops in each part of a gradient, enough that the steps between them don't show.
private let EasedSteps = 12

private func ease(_ t: Double) -> Double { t * t * (3 - 2 * t) }

private func withAlpha(_ color: Color, _ alpha: Double) -> Color {
    let c = color.components
    return Color(.sRGB, red: c.r, green: c.g, blue: c.b, opacity: alpha)
}

private struct EasedKey: Hashable {
    let colors: [Color]
    let locations: [CGFloat]
}

// Views ask for the same few gradients on every redraw, and working out the stops reads each colour's components
// through UIColor, so they are kept once worked out.
nonisolated(unsafe) private var easedCache: [EasedKey: [Gradient.Stop]] = [:]
private let easedLock = NSLock()

/// Each part between two of `stops` split into `EasedSteps` stops on the curve.
func easedStops(_ stops: [Gradient.Stop]) -> [Gradient.Stop] {
    guard stops.count > 1 else { return stops }
    let key = EasedKey(colors: stops.map(\.color), locations: stops.map(\.location))
    easedLock.lock()
    let known = easedCache[key]
    easedLock.unlock()
    if let known { return known }
    let eased = easing(stops)
    easedLock.lock()
    if easedCache.count >= 256 { easedCache.removeAll() }
    easedCache[key] = eased
    easedLock.unlock()
    return eased
}

private func easing(_ stops: [Gradient.Stop]) -> [Gradient.Stop] {
    var eased = [stops[0]]
    eased.reserveCapacity(1 + (stops.count - 1) * EasedSteps)
    for i in 0..<(stops.count - 1) {
        let first = stops[i], second = stops[i + 1]
        // A fully transparent end takes the other end's colour, so the fade doesn't pass through grey.
        let from = first.color.components.a == 0 ? withAlpha(second.color, 0) : first.color
        let to = second.color.components.a == 0 ? withAlpha(from, 0) : second.color
        for step in 1...EasedSteps {
            let t = Double(step) / Double(EasedSteps)
            let location = first.location + (second.location - first.location) * t
            eased.append(Gradient.Stop(color: lerp(from, to, ease(t)), location: location))
        }
    }
    return eased
}

private func spread(_ colors: [Color]) -> [Gradient.Stop] {
    colors.enumerated().map { i, color in
        Gradient.Stop(color: color, location: colors.count == 1 ? 0 : Double(i) / Double(colors.count - 1))
    }
}

extension Gradient {
    init(easedStops stops: [Gradient.Stop]) { self.init(stops: easedStops(stops)) }
    init(easedColors colors: [Color]) { self.init(stops: easedStops(spread(colors))) }
}

extension LinearGradient {
    init(easedStops stops: [Gradient.Stop], startPoint: UnitPoint, endPoint: UnitPoint) {
        self.init(gradient: Gradient(easedStops: stops), startPoint: startPoint, endPoint: endPoint)
    }

    init(easedColors colors: [Color], startPoint: UnitPoint, endPoint: UnitPoint) {
        self.init(gradient: Gradient(easedColors: colors), startPoint: startPoint, endPoint: endPoint)
    }
}
