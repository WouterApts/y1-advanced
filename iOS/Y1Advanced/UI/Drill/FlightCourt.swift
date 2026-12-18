import SwiftUI

// Seen from behind the receiving baseline, a little to the left, looking toward the bag.
let DefaultYaw: Float = -2.90
let DefaultTilt: Float = 0.35
let OverheadTilt: Float = 1.54
/// Metres of padel glass that the small card preview fits in.
private let InlineHeadroom: Float = 1.6

// Pauses before launch and after bounce, in seconds; flight plays at cardSettings.previewSpeed × simulated time.
private let LeadInSeconds: Double = 0.16
private let MinFlightSeconds: Double = 0.10
private let MultiPulseSeconds: Double = 0.28
private let SinglePulseSeconds: Double = 0.36

private func flightDurationSeconds(_ flight: ShotFlight, speed: Double) -> Double {
    max(Double(flight.duration) / speed, MinFlightSeconds)
}

private struct PreviewTaskKey: Equatable {
    let shots: [PreviewShot]
    let speed: PreviewSpeed
}

private func splitAtNet(_ points: [CourtPoint]) -> ([CourtPoint], [CourtPoint]) {
    guard let split = points.firstIndex(where: { $0.z >= 0 }) else { return (points, []) }
    if split == 0 { return ([], points) }
    let a = points[split - 1], b = points[split]
    let dz = b.z - a.z
    if dz <= 1e-6 || b.z <= 1e-6 {
        return (Array(points[...split]), Array(points[split...]))
    }
    let f = -a.z / dz
    let cross = CourtPoint(x: a.x + (b.x - a.x) * f, y: a.y + (b.y - a.y) * f, z: 0)
    return (Array(points[..<split]) + [cross], [cross] + Array(points[split...]))
}

extension CourtCamera {
    init(_ size: CGSize, yaw: Float, tilt: Float, flights: [ShotFlight], sport: Sport = .Tennis, headroom: Float = 0) {
        self.init(width: Float(size.width), height: Float(size.height), yaw: yaw, tilt: tilt, flights: flights,
                  sport: sport, headroom: headroom)
    }

    func point(_ p: CourtPoint) -> CGPoint { let s = screen(p); return CGPoint(x: CGFloat(s.x), y: CGFloat(s.y)) }
}

/// Critically damped spring on `CourtBounds`, matching Android's
/// `spring(dampingRatio = 1f, stiffness = 400f, visibilityThreshold = Rect(.002f))`.
/// Snaps immediately when `yaw`, `tilt`, or `sport` changes so rotation has zero lag, and smoothly zooms when flights change.
@MainActor
private final class CameraBoundsSpring {
    private static let omega: Double = 20 // sqrt(stiffness = 400, mass = 1), critically damped (dampingRatio = 1)
    private static let threshold: Float = 0.002
    private static let velocityThreshold: Float = 0.02

    private struct Key: Equatable { let yaw: Float; let tilt: Float; let sport: Sport }
    private var key: Key?
    private(set) var current = CourtBounds(left: 0, top: 0, right: 0, bottom: 0)
    private var velocity = CourtBounds(left: 0, top: 0, right: 0, bottom: 0)
    private var target = CourtBounds(left: 0, top: 0, right: 0, bottom: 0)
    private var lastTime: TimeInterval?

    var isSettled: Bool {
        abs(current.left - target.left) < Self.threshold && abs(velocity.left) < Self.velocityThreshold &&
        abs(current.top - target.top) < Self.threshold && abs(velocity.top) < Self.velocityThreshold &&
        abs(current.right - target.right) < Self.threshold && abs(velocity.right) < Self.velocityThreshold &&
        abs(current.bottom - target.bottom) < Self.threshold && abs(velocity.bottom) < Self.velocityThreshold
    }

    func prepare(yaw: Float, tilt: Float, sport: Sport, target newTarget: CourtBounds) {
        let nextKey = Key(yaw: yaw, tilt: tilt, sport: sport)
        if key != nextKey {
            key = nextKey
            current = newTarget
            target = newTarget
            velocity = CourtBounds(left: 0, top: 0, right: 0, bottom: 0)
            lastTime = nil
            return
        }
        if target != newTarget {
            target = newTarget
            if isSettled { lastTime = nil }
        }
    }

    func advance(to date: Date) -> CourtBounds {
        if isSettled {
            current = target
            velocity = CourtBounds(left: 0, top: 0, right: 0, bottom: 0)
            lastTime = nil
            return current
        }
        let now = date.timeIntervalSinceReferenceDate
        let dt: Double
        if let prev = lastTime {
            dt = min(max(now - prev, 0), 0.05)
        } else {
            dt = 1.0 / 60.0
        }
        lastTime = now
        if dt <= 0 { return current }
        let w = Self.omega
        let e = exp(-w * dt)
        func step(_ x: inout Float, _ v: inout Float, _ t: Float) {
            let d = Double(x - t)
            let v0 = Double(v)
            let c = v0 + w * d
            x = t + Float((d + c * dt) * e)
            v = Float((v0 - w * c * dt) * e)
        }
        step(&current.left, &velocity.left, target.left)
        step(&current.top, &velocity.top, target.top)
        step(&current.right, &velocity.right, target.right)
        step(&current.bottom, &velocity.bottom, target.bottom)
        if isSettled {
            current = target
            velocity = CourtBounds(left: 0, top: 0, right: 0, bottom: 0)
            lastTime = nil
        }
        return current
    }
}

extension CourtPoint {
    func with(y: Float) -> CourtPoint { CourtPoint(x: x, y: y, z: z) }
}

func courtPath(_ camera: CourtCamera, _ points: [CourtPoint], closed: Bool = true) -> Path {
    var path = Path()
    for (i, p) in points.enumerated() {
        let q = camera.point(p)
        if i == 0 { path.move(to: q) } else { path.addLine(to: q) }
    }
    if closed { path.closeSubpath() }
    return path
}

/// Drawing helpers for the 3D court, shared by the editors, the previews and the calibration.
struct CourtPainter {
    var context: GraphicsContext
    let camera: CourtCamera

    private func ground(_ x: Float, _ z: Float) -> CourtPoint { CourtPoint(x: x, y: 0, z: z) }

    private func line(_ a: CourtPoint, _ b: CourtPoint, _ color: Color, _ pen: CGFloat) {
        var p = Path()
        p.move(to: camera.point(a))
        p.addLine(to: camera.point(b))
        context.stroke(p, with: .color(color), style: StrokeStyle(lineWidth: pen, lineCap: .round))
    }

    private func slab(_ x: Float, _ z: Float) -> Path {
        courtPath(camera, [ground(-x, -z), ground(x, -z), ground(x, z), ground(-x, z)])
    }

    private func rim(_ outer: Float, _ outerHalf: Float, _ colours: CourtPalette) {
        let rim = [ground(-outer, -outerHalf), ground(outer, -outerHalf), ground(outer, outerHalf), ground(-outer, outerHalf)]
        for i in rim.indices {
            let a = rim[i], b = rim[(i + 1) % rim.count]
            context.fill(courtPath(camera, [a, b, b.with(y: -0.2), a.with(y: -0.2)]), with: .color(colours.rim))
        }
    }

    func floor(_ sport: Sport, _ colours: CourtPalette) {
        if sport == .Padel { return padelFloor(colours) }
        if sport == .Pickleball { return pickleballFloor(colours) }
        let pen: CGFloat = 1
        let base = TennisCourt.half
        rim(6.8, 13.25, colours)
        context.fill(slab(6.8, 13.25), with: .color(colours.deep))
        context.fill(slab(TennisCourt.halfWidth, base), with: .color(colours.surface))
        context.fill(slab(TennisCourt.singlesHalfWidth, TennisCourt.service), with: .color(colours.service))
        context.stroke(slab(TennisCourt.halfWidth, base), with: .color(colours.line), lineWidth: pen)
        context.stroke(slab(TennisCourt.singlesHalfWidth, TennisCourt.service), with: .color(colours.line), lineWidth: pen)
        for side: Float in [-1, 1] {
            line(ground(side * TennisCourt.singlesHalfWidth, -base), ground(side * TennisCourt.singlesHalfWidth, base), colours.line, pen)
            line(ground(0, side * base), ground(0, side * (base - 0.16)), colours.line, pen)
        }
        line(ground(0, -TennisCourt.service), ground(0, TennisCourt.service), colours.line, pen)
    }

    private func pickleballFloor(_ colours: CourtPalette) {
        let half = PickleballCourt.half, width = PickleballCourt.halfWidth, kitchen = PickleballCourt.kitchen
        let outer = width + CourtCamera.pickleballSideRunOff, outerHalf = half + CourtCamera.pickleballBackRunOff
        rim(outer, outerHalf, colours)
        context.fill(slab(outer, outerHalf), with: .color(colours.deep))
        context.fill(slab(width, half), with: .color(colours.surface))
        context.fill(slab(width, kitchen), with: .color(colours.service))
        context.stroke(slab(width, half), with: .color(colours.line), lineWidth: 1)
        for side: Float in [-1, 1] {
            line(ground(-width, side * kitchen), ground(width, side * kitchen), colours.line, 1)
            line(ground(0, side * kitchen), ground(0, side * half), colours.line, 1)
        }
    }

    private func padelFloor(_ colours: CourtPalette) {
        let pen: CGFloat = 1
        let half = PadelCourt.half, width = PadelCourt.halfWidth, service = PadelCourt.service
        rim(width + 0.8, half + 0.8, colours)
        context.fill(slab(width + 0.8, half + 0.8), with: .color(colours.deep))
        context.fill(slab(width, half), with: .color(colours.surface))
        context.fill(slab(width, service), with: .color(colours.service))
        context.stroke(slab(width, half), with: .color(colours.line), lineWidth: pen)
        for side: Float in [-1, 1] { line(ground(-width, side * service), ground(width, side * service), colours.line, pen) }
        let centreLine = service + PadelCourt.centreLinePast
        line(ground(0, -centreLine), ground(0, centreLine), colours.line, pen)
        let height = PadelCourt.glassHeight
        func panel(_ points: [CourtPoint]) {
            let path = courtPath(camera, points)
            context.fill(path, with: .color(colours.glass.opacity(0.16)))
            context.stroke(path, with: .color(colours.glass.opacity(0.55)), lineWidth: pen)
        }
        for end: Float in [-1, 1] {
            let z = end * half
            panel([ground(-width, z), ground(width, z), CourtPoint(x: width, y: height, z: z), CourtPoint(x: -width, y: height, z: z)])
            for side: Float in [-1, 1] {
                let x = side * width
                for from: Float in [0, 2] {
                    let near = z - end * from, far = z - end * (from + 2)
                    panel([ground(x, near), ground(x, far), CourtPoint(x: x, y: height, z: far), CourtPoint(x: x, y: height, z: near)])
                }
            }
        }
    }

    func net(_ sport: Sport, _ colours: CourtPalette) {
        let pen: CGFloat = 1
        let reach = ShotGeometry.netReach(sport)
        let post = ShotGeometry.netHeight(reach, sport)
        let centre = ShotGeometry.netHeight(0, sport)
        for side: Float in [-1, 1] {
            let foot = ground(side * reach, 0)
            let tip = foot.with(y: post)
            let mid = CourtPoint(x: 0, y: centre, z: 0)
            context.fill(courtPath(camera, [foot, tip, mid, ground(0, 0)]), with: .color(Ink.opacity(0.56)))
            line(foot, tip, colours.line, 1.5 * pen)
            line(tip, mid, .white, 1.3 * pen)
        }
        let strands = -Int(reach * 2)...Int(reach * 2)
        for i in strands {
            let x = Float(i) * 0.5
            line(ground(x, 0), CourtPoint(x: x, y: ShotGeometry.netHeight(x, sport), z: 0), colours.line.opacity(0.32), pen * 0.55)
        }
    }

    func machineBag(_ bag: BagPosition, _ customBag: CustomBagPosition? = nil) {
        let sport = customBag?.sport ?? bag.sport
        // Scale bag down on the smaller pickleball court, matching Android.
        let scale: Float = sport == .Pickleball ? 0.66 : 1
        let back = ShotGeometry.bagBack
        let pose = ShotGeometry.bagPose(bag, customBag)
        let turn = pose.yaw
        func corner(_ x: Float, _ y: Float, _ d: Float) -> CourtPoint {
            CourtPoint(x: pose.x + Float(Double(x) * cos(turn) + Double(d) * sin(turn)), y: y,
                       z: pose.z + Float(Double(d) * cos(turn) - Double(x) * sin(turn)))
        }
        func ring(_ y: Float, _ front: Float) -> [CourtPoint] {
            [corner(-0.36 * scale, y, -back), corner(0.36 * scale, y, -back),
             corner(0.36 * scale, y, front), corner(-0.36 * scale, y, front)]
        }
        let low = ring(0, -back + (0.52 + back) * scale), high = ring(1.05 * scale, -back + (0.12 + back) * scale)
        let shades: [Double] = [0.28, 0.18, 0, 0.10]
        var faces: [([CourtPoint], Double)] = (0..<4).map { i in
            let j = (i + 1) % 4
            return ([low[i], low[j], high[j], high[i]], shades[i])
        }
        faces.append((high, 0.06))
        let ordered = faces.map { face -> ([CourtPoint], Double, Float) in
            (face.0, face.1, face.0.map(camera.depth).reduce(0, +) / Float(face.0.count))
        }.sorted { $0.2 > $1.2 }
        for (face, shade, _) in ordered {
            context.fill(courtPath(camera, face), with: .color(lerp(AdvancedRed, Ink, shade)))
        }
    }

    func landingDisc(_ end: CourtPoint) -> Path {
        courtPath(camera, (0..<40).map { i in
            let a = Float(i) * (2 * .pi / 40)
            return CourtPoint(x: end.x + ShotGeometry.landingRadius * cos(a), y: 0, z: end.z + ShotGeometry.landingRadius * sin(a))
        })
    }

    func drawLandingDisc(_ disc: Path, _ trace: Color, fillAlpha: Double = 0.52, strokeAlpha: Double = 1) {
        context.fill(disc, with: .color(trace.opacity(fillAlpha)))
        context.stroke(disc, with: .color(trace.opacity(strokeAlpha)), lineWidth: 1.8)
    }

    func arc(_ points: [CourtPoint], _ trace: Color, alpha: Double = 1) {
        if points.count < 2 { return }
        let path = courtPath(camera, points, closed: false)
        if alpha > 0.5 {
            context.stroke(path, with: .color(Ink.opacity(0.33 * alpha)),
                           style: StrokeStyle(lineWidth: 3.5, lineCap: .butt, lineJoin: .round))
        }
        context.stroke(path, with: .color(trace.opacity(alpha)),
                       style: StrokeStyle(lineWidth: alpha > 0.5 ? 2.6 : 1.8, lineCap: .butt, lineJoin: .round))
    }

    func shadow(_ flight: ShotFlight, alpha: Double = 0.26) {
        context.stroke(courtPath(camera, flight.points.map { $0.with(y: 0) }, closed: false), with: .color(Ink.opacity(alpha)),
                       style: StrokeStyle(lineWidth: 1.2, lineCap: .round))
    }

    func dot(_ p: CourtPoint, _ color: Color, radius: CGFloat) {
        let c = camera.point(p)
        context.fill(Path(ellipseIn: CGRect(x: c.x - radius, y: c.y - radius, width: 2 * radius, height: 2 * radius)), with: .color(color))
    }

    func ball(_ p: CourtPoint) {
        let c = camera.point(p)
        let scale = CGFloat(camera.perspective(p).clamped(0.65, 1.5))
        let radius = 4.8 * scale
        let circle = Path(ellipseIn: CGRect(x: c.x - radius, y: c.y - radius, width: 2 * radius, height: 2 * radius))
        context.fill(circle, with: .color(CourtColor.ball))
        context.stroke(circle, with: .color(Ink), lineWidth: 1.2 * scale.clamped(0.8, 1.25))
    }

    func ballShadow(_ ball: CourtPoint) {
        let ground = ball.with(y: 0)
        let scale = CGFloat(camera.perspective(ground).clamped(0.65, 1.5))
        let alpha = 0.34 / (1 + Double(ball.y) * 0.15)
        dot(ground, Ink.opacity(alpha), radius: 3.6 * scale)
    }
}

func sampleFlight(_ flight: ShotFlight, _ fraction: Float) -> CourtPoint {
    let points = flight.points
    if points.count <= 1 { return points[0] }
    let scaled = fraction.clamped(0, 1) * Float(points.count - 1)
    let index = Int(scaled).clamped(0, points.count - 2)
    let t = scaled - Float(index)
    let a = points[index], b = points[index + 1]
    return CourtPoint(x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t, z: a.z + (b.z - a.z) * t)
}

private func missStatus(_ flight: ShotFlight) -> String? {
    if flight.netHit { return "Estimated net hit" }
    if flight.wallHit { return "Estimated wall hit" }
    if flight.landsShortOfNet { return "Short of net" }
    return nil
}

struct MissStatus: View {
    let text: String
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 4) {
            Icon(.warning, size: 16)
            Text(text).textStyle(Typo.titleSmall)
        }
        .foregroundStyle(palette.onErrorContainer)
        .padding(EdgeInsets(top: 4, leading: 8, bottom: 4, trailing: 10))
        .background(Capsule().fill(palette.errorContainer))
    }
}

/// Rotation by dragging: across turns the court, down tilts it between almost flat and overhead. When `horizontalOnly`
/// is true (as inside a scrollable drill list), a UIKit horizontal-only pan lets vertical drags scroll the list cleanly.
private struct CourtRotation: ViewModifier {
    @Binding var yaw: Float
    @Binding var tilt: Float
    var horizontalOnly = false
    @State private var last: CGSize = .zero
    @State private var lastX: CGFloat = 0
    @State private var width: CGFloat = 1
    @State private var height: CGFloat = 1

    func body(content: Content) -> some View {
        let tracked = content
            .onGeometryChange(for: CGSize.self) { $0.size } action: { width = max(1, $0.width); height = max(1, $0.height) }
            .blocksContentSwipeBack()
        if horizontalOnly {
            tracked.gesture(HorizontalPanGesture(onChanged: { tx in
                let dx = tx - lastX
                lastX = tx
                yaw = (yaw + Float(dx / width) * 4).truncatingRemainder(dividingBy: 2 * .pi)
            }, onEnded: {
                lastX = 0
            }))
        } else {
            tracked.gesture(DragGesture(minimumDistance: 4)
                .onChanged { drag in
                    let dx = drag.translation.width - last.width
                    let dy = drag.translation.height - last.height
                    last = drag.translation
                    yaw = (yaw + Float(dx / width) * 4).truncatingRemainder(dividingBy: 2 * .pi)
                    tilt = (tilt + Float(dy / height) * 1.7).clamped(0.22, 1.54)
                }
                .onEnded { _ in last = .zero })
        }
    }
}

private extension View {
    func courtRotation(yaw: Binding<Float>, tilt: Binding<Float>, horizontalOnly: Bool = false) -> some View {
        modifier(CourtRotation(yaw: yaw, tilt: tilt, horizontalOnly: horizontalOnly))
    }

    func courtAccessibility(_ label: String, yaw: Binding<Float>, tilt: Binding<Float>, startYaw: Float = DefaultYaw,
                            startTilt: Float = DefaultTilt) -> some View {
        accessibilityElement()
            .accessibilityLabel(label)
            .accessibilityAction(named: "Rotate left") { yaw.wrappedValue -= 0.3 }
            .accessibilityAction(named: "Rotate right") { yaw.wrappedValue += 0.3 }
            .accessibilityAction(named: "Overhead view") { yaw.wrappedValue = 0; tilt.wrappedValue = OverheadTilt }
            .accessibilityAction(named: "Starting view") { yaw.wrappedValue = startYaw; tilt.wrappedValue = startTilt }
    }
}

/// The 3D court with the estimated flight of each shot. Pass `moveBag` only for a Quick Shot: in a drill the bag
/// belongs to the whole drill. Dragging from the bag moves it to the nearest position.
struct FlightCourt: View {
    let speed: Int
    let angle: Int
    let aim: Float
    let spin: Int
    let bag: BagPosition
    var customBag: CustomBagPosition? = nil
    var moveBag: ((BagPosition) -> Void)? = nil
    var label: String? = nil
    @State private var yaw = DefaultYaw
    @State private var tilt = DefaultTilt
    @State private var dragBag: Bool? = nil
    @State private var last: CGSize = .zero
    @State private var canvasSize: CGSize = .zero
    @State private var cameraSpring = CameraBoundsSpring()
    @State private var zooming = false
    @Environment(\.palette) private var palette

    var body: some View {
        let sport = customBag?.sport ?? bag.sport
        let court = palette.shotCourt(sport)
        let flight = ShotGeometry.flight(speed, angle, aim, spin, bag, customBag: customBag)
        let trace = flight.stopped || flight.landsShortOfNet ? CourtColor.grey : AdvancedRed
        let miss = missStatus(flight)
        let status = miss ?? label
        let previewHeight = (screenHeight() * 0.255).clamped(112, 265)
        let targetBounds = CourtCamera.fittedBounds(yaw: yaw, tilt: tilt, flights: [flight], sport: sport, headroom: 0)
        cameraSpring.prepare(yaw: yaw, tilt: tilt, sport: sport, target: targetBounds)
        return TimelineView(.animation(paused: !zooming)) { timeline in
            let animatedBounds = zooming ? cameraSpring.advance(to: timeline.date) : cameraSpring.current
            Canvas { context, size in
                let camera = CourtCamera(width: Float(size.width), height: Float(size.height),
                                         yaw: yaw, tilt: tilt, bounds: animatedBounds)
                let painter = CourtPainter(context: context, camera: camera)
                painter.floor(sport, court)
                painter.shadow(flight)
                let end = flight.points.last!
                if !flight.stopped { painter.drawLandingDisc(painter.landingDisc(end), trace) }
                let (near, far) = splitAtNet(flight.points)
                let bagNear = ShotGeometry.bagPose(bag, customBag).z <= 0
                func half(_ points: [CourtPoint], _ hasBag: Bool) {
                    painter.arc(points, trace)
                    if hasBag { painter.machineBag(bag, customBag) }
                }
                if cos(yaw) >= 0 {
                    half(far, !bagNear); painter.net(sport, court); half(near, bagNear)
                } else {
                    half(near, bagNear); painter.net(sport, court); half(far, !bagNear)
                }
                if flight.stopped { painter.dot(end, trace, radius: 3) }
                if zooming && cameraSpring.isSettled {
                    Task { @MainActor in zooming = false }
                }
            }
        }
        .onGeometryChange(for: CGSize.self) { $0.size } action: { canvasSize = $0 }
        .onChange(of: targetBounds) { _, _ in
            if !cameraSpring.isSettled { zooming = true }
        }
        .frame(height: previewHeight)
        .frame(maxWidth: .infinity)
        .background(palette.surfaceContainerLow)
        .overlay(alignment: .topTrailing) {
            if let miss { MissStatus(text: miss).padding([.top, .trailing], 12) }
        }
        .contentShape(Rectangle())
        .blocksContentSwipeBack()
        .gesture(dragGesture())
        .courtAccessibility("Rotatable \(sport.label.lowercased()) court, \(status ?? "Estimated flight"), aim \(levelText(aim, " degrees"))",
                            yaw: $yaw, tilt: $tilt)
    }

    private func dragGesture() -> some Gesture {
        DragGesture(minimumDistance: 4)
            .onChanged { drag in
                let width = max(1, canvasSize.width)
                let height = max(1, canvasSize.height)
                let camera = CourtCamera(width: Float(width), height: Float(height),
                                         yaw: yaw, tilt: tilt, bounds: cameraSpring.current)
                if dragBag == nil {
                    let pose = ShotGeometry.bagPose(bag, customBag)
                    let marker = camera.point(CourtPoint(x: pose.x, y: 0.45, z: pose.z))
                    let grab = hypot(marker.x - drag.startLocation.x, marker.y - drag.startLocation.y)
                    dragBag = moveBag != nil && customBag == nil && grab < 24
                }
                if dragBag == true {
                    let closest = bag.sport.bagPositions.min { a, b in
                        func distance(_ position: BagPosition) -> CGFloat {
                            let pose = ShotGeometry.bagPose(position)
                            let p = camera.point(CourtPoint(x: pose.x, y: 0.45, z: pose.z))
                            return hypot(p.x - drag.location.x, p.y - drag.location.y)
                        }
                        return distance(a) < distance(b)
                    }
                    if let closest, closest != bag { moveBag?(closest) }
                } else {
                    let dx = drag.translation.width - last.width
                    let dy = drag.translation.height - last.height
                    yaw = (yaw + Float(dx / width) * 4).truncatingRemainder(dividingBy: 2 * .pi)
                    tilt = (tilt + Float(dy / height) * 1.7).clamped(0.22, 1.54)
                }
                last = drag.translation
            }
            .onEnded { _ in dragBag = nil; last = .zero }
    }
}

/// The screen width for gestures that need the canvas width; the court previews span the screen.
@MainActor
enum UIScreenWidth {
    static var value: CGFloat {
        let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
        return scene?.screen.bounds.width ?? 390
    }
}

/// The court with a red guide along the bag's facing, for editing a custom bag position.
struct CustomBagPreviewCourt: View {
    let bag: BagPosition
    var customBag: CustomBagPosition? = nil
    @State private var yaw = DefaultYaw
    @State private var tilt: Float = 0.56
    @Environment(\.palette) private var palette

    var body: some View {
        let sport = customBag?.sport ?? bag.sport
        let court = palette.shotCourt(sport)
        let pose = ShotGeometry.bagPose(bag, customBag)
        let guideLength: Double = sport == .Pickleball ? 9 : (sport == .Padel ? 13 : 15)
        let guideEnd = CourtPoint(x: pose.x + Float(guideLength * sin(pose.yaw)), y: 0.02, z: pose.z + Float(guideLength * cos(pose.yaw)))
        Canvas { context, size in
            let camera = CourtCamera(size, yaw: yaw, tilt: tilt, flights: [], sport: sport)
            let painter = CourtPainter(context: context, camera: camera)
            painter.floor(sport, court)
            var guide = Path()
            guide.move(to: camera.point(CourtPoint(x: pose.x, y: 0.02, z: pose.z)))
            guide.addLine(to: camera.point(guideEnd))
            context.stroke(guide, with: .color(AdvancedRed.opacity(0.75)), style: StrokeStyle(lineWidth: 2.4, lineCap: .round))
            painter.dot(guideEnd, AdvancedRed, radius: 4)
            let bagNear = pose.z <= 0
            if cos(yaw) >= 0 {
                if !bagNear { painter.machineBag(bag, customBag) }
                painter.net(sport, court)
                if bagNear { painter.machineBag(bag, customBag) }
            } else {
                if bagNear { painter.machineBag(bag, customBag) }
                painter.net(sport, court)
                if !bagNear { painter.machineBag(bag, customBag) }
            }
        }
        .frame(height: 210)
        .frame(maxWidth: .infinity)
        .background(palette.surfaceContainerLow)
        .contentShape(Rectangle())
        .courtRotation(yaw: $yaw, tilt: $tilt)
    }
}

/// The animated 3D preview of a drill's shots. `next` picks the shot after the one shown, for a pattern without a
/// fixed order; otherwise the shots play in turn.
struct PresetFlightCourt<Header: View>: View {
    let shots: [PreviewShot]
    let bag: BagPosition
    var customBag: CustomBagPosition? = nil
    var compactHeight = false
    var horizontalOnly = false
    var next: ((Int) -> Int)? = nil
    var onShot: ((PreviewShot) -> Void)? = nil
    var cornerRadius: CGFloat = 0
    /// A drill with a note gets a note button in the corner.
    var noteDrill: Drill? = nil
    /// A height set by the caller, which wins over the one from the screen height, as an outer `height` modifier does
    /// on Android.
    var height: CGFloat? = nil
    /// Takes all the height the caller gives, as Android's `Modifier.weight(1f)` does.
    var fillsHeight = false
    @ViewBuilder var header: (PreviewShot) -> Header
    @State private var yaw = DefaultYaw
    @State private var tilt = DefaultTilt
    @State private var index = 0
    @State private var cycleStart = Date()
    @State private var cameraSpring = CameraBoundsSpring()
    @Environment(\.palette) private var palette
    @Environment(\.cardSettings) private var cardSettings

    var body: some View {
        if !shots.isEmpty {
            let sport = customBag?.sport ?? bag.sport
            let court = palette.shotCourt(sport)
            let screen = screenHeight()
            let previewHeight = compactHeight ? (screen * 0.255).clamped(112, 265) : (screen * 0.28).clamped(148, 285)
            let active = shots[index.clamped(0, shots.count - 1)]
            let playbackSpeed = cardSettings.previewSpeed.multiplier
            let flightDuration = flightDurationSeconds(active.flight, speed: playbackSpeed)
            let pulseDuration = shots.count > 1 ? MultiPulseSeconds : SinglePulseSeconds
            let launchEnd = LeadInSeconds + flightDuration
            let activeTrace = active.flight.stopped || active.flight.landsShortOfNet ? CourtColor.grey : AdvancedRed
            let status = missStatus(active.flight)
            let ghosts = shots.distinct(by: \.flight)
            let allFlights = ghosts.map(\.flight)
            let targetBounds = CourtCamera.fittedBounds(yaw: yaw, tilt: tilt, flights: allFlights, sport: sport,
                                                        headroom: horizontalOnly ? InlineHeadroom : 0)
            let _ = cameraSpring.prepare(yaw: yaw, tilt: tilt, sport: sport, target: targetBounds)
            VStack(spacing: 0) {
                header(active)
                TimelineView(.animation) { timeline in
                    let animatedBounds = cameraSpring.advance(to: timeline.date)
                    let t = max(0, timeline.date.timeIntervalSince(cycleStart))
                    Canvas { context, size in
                        let camera = CourtCamera(width: Float(size.width), height: Float(size.height),
                                                 yaw: yaw, tilt: tilt, bounds: animatedBounds)
                        let painter = CourtPainter(context: context, camera: camera)
                        let end = active.flight.points.last!
                        let others = ghosts.filter { $0.flight != active.flight }
                        painter.floor(sport, court)
                        for ghost in others where !ghost.flight.stopped {
                            let trace = ghost.flight.landsShortOfNet ? CourtColor.grey : AdvancedRed
                            painter.drawLandingDisc(painter.landingDisc(ghost.flight.points.last!), trace, fillAlpha: 0.14, strokeAlpha: 0.32)
                        }
                        painter.shadow(active.flight, alpha: 0.24)
                        let bagNear = ShotGeometry.bagPose(bag, customBag).z <= 0
                        let backIsNear = cos(yaw) < 0
                        func drawHalf(_ flight: ShotFlight, _ near: Bool, _ trace: Color, _ alpha: Double) {
                            let (nearPts, farPts) = splitAtNet(flight.points)
                            painter.arc(near ? nearPts : farPts, trace, alpha: alpha)
                        }
                        func half(_ near: Bool) {
                            if near != backIsNear { painter.net(sport, court) }
                            for ghost in others {
                                let trace = ghost.flight.stopped || ghost.flight.landsShortOfNet ? CourtColor.grey : AdvancedRed
                                drawHalf(ghost.flight, near, trace, 0.22)
                            }
                            drawHalf(active.flight, near, activeTrace, 1)
                            if bagNear == near { painter.machineBag(bag, customBag) }
                        }
                        let ball: CourtPoint? = (LeadInSeconds...launchEnd).contains(t)
                            ? sampleFlight(active.flight, Float((t - LeadInSeconds) / flightDuration))
                            : nil
                        let ballBehind = ball.map { ($0.z <= 0) == backIsNear } ?? false
                        if !active.flight.stopped {
                            let pulse = t > launchEnd ? max(0, 1 - (t - launchEnd) / pulseDuration) : 0
                            painter.drawLandingDisc(painter.landingDisc(end), activeTrace, fillAlpha: 0.42 + 0.26 * pulse)
                        }
                        if let ball { painter.ballShadow(ball) }
                        half(backIsNear)
                        if let ball, ballBehind { painter.ball(ball) }
                        half(!backIsNear)
                        if let ball, !ballBehind { painter.ball(ball) }
                        if active.flight.stopped { painter.dot(end, activeTrace, radius: 3) }
                    }
                }
                .background(RoundedRectangle(cornerRadius: cornerRadius).fill(palette.surfaceContainerLow))
                .overlay(alignment: .topTrailing) {
                    let annotated = noteDrill.flatMap { $0.note.trimmed.isEmpty ? nil : $0 }
                    HStack(alignment: .top, spacing: 0) {
                        if let status { MissStatus(text: status).padding(.top, 4) }
                        if let annotated {
                            DrillNoteButton(name: annotated.name.ifBlank("Untitled drill"), note: annotated.note, floating: true)
                                .padding(.leading, 8)
                        }
                    }
                    .padding(.top, annotated == nil ? 12 : 8)
                    .padding(.trailing, annotated == nil ? 12 : 8)
                }
                .contentShape(Rectangle())
                .courtRotation(yaw: $yaw, tilt: $tilt, horizontalOnly: horizontalOnly)
                .courtAccessibility(["Animated 3D court preview", active.label, status].compactMap { $0 }.joined(separator: ", "),
                                    yaw: $yaw, tilt: $tilt)
            }
            .frame(height: fillsHeight ? nil : (height ?? previewHeight))
            .frame(maxWidth: .infinity, maxHeight: fillsHeight ? .infinity : nil)
            .task(id: PreviewTaskKey(shots: shots, speed: cardSettings.previewSpeed)) {
                index = 0
                let speed = cardSettings.previewSpeed.multiplier
                let pulseDuration = shots.count > 1 ? MultiPulseSeconds : SinglePulseSeconds
                while !Task.isCancelled {
                    let current = shots[index.clamped(0, shots.count - 1)]
                    let cycle = LeadInSeconds + flightDurationSeconds(current.flight, speed: speed) + pulseDuration
                    cycleStart = Date()
                    onShot?(current)
                    try? await Task.sleep(for: .milliseconds(Int((cycle * 1000).rounded())))
                    if Task.isCancelled { break }
                    let chosen = next?(index)
                    index = chosen.flatMap { shots.indices.contains($0) ? $0 : nil } ?? ((index + 1) % shots.count)
                }
            }
        }
    }
}

extension PresetFlightCourt where Header == EmptyView {
    init(shots: [PreviewShot], bag: BagPosition, customBag: CustomBagPosition? = nil, compactHeight: Bool = false,
         horizontalOnly: Bool = false, next: ((Int) -> Int)? = nil, onShot: ((PreviewShot) -> Void)? = nil,
         cornerRadius: CGFloat = 0, height: CGFloat? = nil) {
        self.init(shots: shots, bag: bag, customBag: customBag, compactHeight: compactHeight, horizontalOnly: horizontalOnly,
                  next: next, onShot: onShot, cornerRadius: cornerRadius, height: height, header: { _ in EmptyView() })
    }
}
