import Foundation

struct PreviewVisit: Hashable, Sendable {
    let stepIndex: Int
    let target: TargetPreview
    let ball: Int
}

/// `spin` is the machine's spin level: positive is topspin, negative is backspin.
struct PreviewShot: Hashable, Sendable {
    let flight: ShotFlight
    let aim: Float
    var label: String? = nil
    var visit: PreviewVisit? = nil
    var spin: Int = 0
}

/// The shots the 3D preview plays for a drill.
func drillPreviewShots(_ drill: Drill, _ random: inout KotlinRandom) -> [PreviewShot] {
    if let shot = drill.shot { return patternPreviewShots(shot, drill.placement, drill.customBag) }
    let steps: [Step]
    if let graph = drill.graph {
        guard let generated = try? graph.generate(RandomGraph.LoopLength, random: &random) else { return [] }
        steps = generated
    } else {
        steps = drill.steps
    }
    var out: [PreviewShot] = []
    for (index, saved) in steps.enumerated() {
        let step = ProgramLevels.supported(saved)
        let flight = ShotGeometry.flight(step.speed, step.angle, step.heading, step.spin, drill.placement, customBag: drill.customBag)
        let target = TargetPreview(target: step.target, count: step.count)
        for ball in 0..<step.count {
            out.append(PreviewShot(flight: flight, aim: step.heading, label: drill.type.label,
                                   visit: PreviewVisit(stepIndex: index, target: target, ball: ball + 1), spin: step.spin))
        }
    }
    return out
}

func patternPreviewShots(_ shot: BasicShot, _ bag: BagPosition, _ customBag: CustomBagPosition? = nil) -> [PreviewShot] {
    func arc(_ aim: Float) -> PreviewShot {
        PreviewShot(flight: ShotGeometry.flight(shot.speed, shot.angle, aim, shot.spin, bag, customBag: customBag), aim: aim,
                    label: shot.runMode.label, spin: shot.spin)
    }
    switch shot.runMode {
    case .TWO_LINE: return [arc(-shot.width), arc(shot.width)]
    case .SWEEP: return [-10, -5, 0, 5, 10, 5, 0, -5].map(arc)
    // Random patterns play without end through randomShotPreview. These are their lanes.
    case .TWO_LINE_RANDOM: return [arc(-shot.width), arc(shot.width)]
    case .OSCILLATE: return shot.randomAims().map(arc)
    case .NORMAL: return [arc(shot.aim)]
    }
}

/// A path that clears the net, for a built-in whose model flight would not, so its preview still shows the drill.
func previewClearingFlight(_ aim: Float, _ bag: BagPosition, _ landingZ: Float, _ netClearance: Float) -> ShotFlight {
    let pose = ShotGeometry.bagPose(bag)
    let startZ = pose.z
    let startY: Float = 0.58
    let dist = landingZ - startZ
    let slope = Float(tan(pose.yaw + Double(aim) / 180 * .pi))
    let uNet = (-startZ / dist).clamped(0.1, 0.9)
    let netX = pose.x + (-startZ) * slope
    let netY = ShotGeometry.netHeight(netX, bag.sport) + netClearance
    let b = (netY - startY * (1 - uNet * uNet)) / (uNet * (1 - uNet))
    let points = (0..<49).map { i -> CourtPoint in
        let u = Float(i) / 48
        let d = u * dist
        let y = (startY * (1 - u * u) + b * u * (1 - u)).atLeast(0)
        return CourtPoint(x: pose.x + d * slope, y: y, z: startZ + d)
    }
    let duration = sqrt(2 * (startY + b).atLeast(0.1) / 9.81)
    return ShotFlight(points: points, netHit: false, duration: duration)
}

func presetPreviewShots(_ preset: Preset) -> [PreviewShot] {
    if let drill = preset.drill {
        var random = KotlinRandom(seed: Int64.random(in: .min ... .max))
        return drillPreviewShots(drill, &random)
    }
    let bag = preset.placement
    func clearOrEstimate(_ shot: BasicShot, _ aim: Float, _ landingZ: Float, _ clearance: Float) -> ShotFlight {
        let raw = ShotGeometry.flight(shot.speed, shot.angle, aim, shot.spin, bag)
        return !raw.netHit && !raw.landsShortOfNet ? raw : previewClearingFlight(aim, bag, landingZ, clearance)
    }
    guard let shot = preset.shots.first else { return [] }
    let (landingZ, clearance): (Float, Float) = switch preset.id {
    case "D2": (9.2, 0.85)
    case "D4": (7.4, 0.38)
    default: (8.0, 0.85)
    }
    let aims: [Float] = switch shot.runMode {
    case .TWO_LINE, .TWO_LINE_RANDOM: [-shot.width, shot.width]
    case .SWEEP: [-10, -5, 0, 5, 10, 5, 0, -5]
    case .OSCILLATE: [-10, 5, -5, 10, 0]
    case .NORMAL: [shot.aim]
    }
    return aims.map { PreviewShot(flight: clearOrEstimate(shot, $0, landingZ, clearance), aim: $0, label: shot.runMode.label, spin: shot.spin) }
}

func cardPreviewShots(_ drill: Drill, _ preset: Preset?, _ random: inout KotlinRandom) -> [PreviewShot] {
    if let preset { return presetPreviewShots(preset) }
    return drillPreviewShots(drill, &random)
}

/// `shots` gives the 3D view its lanes. `next` walks the pattern to choose the ball after the one shown.
final class EndlessPreview {
    let shots: [PreviewShot]
    let next: (Int) -> Int

    init(shots: [PreviewShot], next: @escaping (Int) -> Int) {
        self.shots = shots
        self.next = next
    }
}

/// A seeded generator shared by an endless preview's steps.
final class RandomBox {
    var random: KotlinRandom
    init(_ random: KotlinRandom) { self.random = random }
    convenience init() { self.init(KotlinRandom(seed: Int64.random(in: .min ... .max))) }
}

func randomShotPreview(_ shot: BasicShot, _ bag: BagPosition, _ customBag: CustomBagPosition? = nil,
                       random: RandomBox = RandomBox()) -> EndlessPreview {
    var draw = RandomAims(shot.randomAims())
    let first = draw.next(&random.random)
    let aims = [first] + shot.randomAims().filter { $0 != first }
    let shots = aims.map { aim in
        PreviewShot(flight: ShotGeometry.flight(shot.speed, shot.angle, aim, shot.spin, bag, customBag: customBag), aim: aim,
                    label: shot.runMode.label, spin: shot.spin)
    }
    return EndlessPreview(shots: shots) { _ in
        let aim = draw.next(&random.random)
        return aims.firstIndex(of: aim) ?? -1
    }
}

func endlessPreview(_ drill: Drill, random: RandomBox = RandomBox()) -> EndlessPreview? {
    if let shot = drill.shot, shot.runMode.random {
        return randomShotPreview(shot, drill.placement, drill.customBag, random: random)
    }
    guard let graph = drill.graph, let start = graph.start else { return nil }
    let byId = Dictionary(graph.states.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
    struct Ball { let state: DrillState; let member: Step; let ball: Int; let count: Int }
    var balls: [Ball] = []
    var shots: [PreviewShot] = []
    for state in [start] + graph.playableStates.filter({ $0.id != start.id }) {
        for member in state.members {
            let step = ProgramLevels.supported(member)
            let flight = ShotGeometry.flight(step.speed, step.angle, step.heading, step.spin, drill.placement,
                                             customBag: drill.customBag)
            let target = TargetPreview(target: step.target, count: step.count)
            for ball in 0..<step.count {
                balls.append(Ball(state: state, member: member, ball: ball + 1, count: step.count))
                shots.append(PreviewShot(flight: flight, aim: step.heading, label: drill.type.label,
                                         visit: PreviewVisit(stepIndex: balls.count - 1, target: target, ball: ball + 1),
                                         spin: step.spin))
            }
        }
    }
    if shots.isEmpty { return nil }
    var firstBall: [RandomGraph.ShotKey: Int] = [:]
    for (i, ball) in balls.enumerated() {
        let key = RandomGraph.ShotKey(stateId: ball.state.id, memberId: ball.member.id)
        if firstBall[key] == nil { firstBall[key] = i }
    }
    let allBalls = balls
    return EndlessPreview(shots: shots) { index in
        let now = allBalls[index]
        if now.ball < now.count { return index + 1 }
        var draw = random.random.nextInt(100)
        var to = now.state.id
        for (key, chance) in now.state.exits {
            draw -= chance
            if draw < 0 { to = key; break }
        }
        let state = byId[to] ?? now.state
        let member = random.random.element(of: state.members)
        return firstBall[RandomGraph.ShotKey(stateId: state.id, memberId: member.id)] ?? 0
    }
}

/// A 2D point on screen, in points.
struct ScreenPoint: Hashable, Sendable {
    var x: Float
    var y: Float

    static func + (a: ScreenPoint, b: ScreenPoint) -> ScreenPoint { ScreenPoint(x: a.x + b.x, y: a.y + b.y) }
    static func - (a: ScreenPoint, b: ScreenPoint) -> ScreenPoint { ScreenPoint(x: a.x - b.x, y: a.y - b.y) }
    static func * (a: ScreenPoint, s: Float) -> ScreenPoint { ScreenPoint(x: a.x * s, y: a.y * s) }
    var distance: Float { hypotf(x, y) }
}

/// Projected 2D bounds of the court and flights in camera plane coordinates.
struct CourtBounds: Hashable, Sendable {
    var left: Float
    var top: Float
    var right: Float
    var bottom: Float

    var width: Float { right - left }
    var height: Float { bottom - top }
    var midX: Float { (left + right) / 2 }
    var midY: Float { (top + bottom) / 2 }
}

/// The camera of the 3D court. `headroom` is the height in metres that the view fits, for padel's walls.
struct CourtCamera: Sendable {
    private let sinY: Float, cosY: Float, sinT: Float, cosT: Float
    private let scale: Float
    private let origin: ScreenPoint

    static let pickleballSideRunOff: Float = 0.9
    static let pickleballBackRunOff: Float = 1.3

    static func corners(_ sport: Sport) -> [CourtPoint] {
        let (x, z): (Float, Float) = switch sport {
        case .Tennis: (6.8, 13.25)
        case .Padel: (PadelCourt.halfWidth + 0.8, PadelCourt.half + 0.8)
        case .Pickleball: (PickleballCourt.halfWidth + pickleballSideRunOff, PickleballCourt.half + pickleballBackRunOff)
        }
        return [-1, 1].flatMap { sx in [-1, 1].map { sz in CourtPoint(x: sx * x, y: 0, z: sz * z) } }
    }

    init(width: Float, height: Float, yaw: Float, tilt: Float, flights: [ShotFlight], sport: Sport = .Tennis, headroom: Float = 0) {
        let bounds = Self.fittedBounds(yaw: yaw, tilt: tilt, flights: flights, sport: sport, headroom: headroom)
        self.init(width: width, height: height, yaw: yaw, tilt: tilt, bounds: bounds)
    }

    static func fittedBounds(yaw: Float, tilt: Float, flights: [ShotFlight], sport: Sport, headroom: Float) -> CourtBounds {
        let projection = CourtCamera(sinY: sin(yaw), cosY: cos(yaw), sinT: sin(tilt), cosT: cos(tilt))
        let walls: [CourtPoint] = sport == .Padel && headroom > 0
            ? [-1, 1].flatMap { sx in [-1, 1].map { sz in CourtPoint(x: sx * PadelCourt.halfWidth, y: headroom, z: sz * PadelCourt.half) } }
            : []
        let points = (corners(sport) + walls + flights.flatMap(\.points)).map(projection.plane)
        let left = points.map(\.x).min()!, right = points.map(\.x).max()!
        let top = points.map(\.y).min()!, bottom = points.map(\.y).max()!
        return CourtBounds(left: left, top: top, right: right, bottom: bottom)
    }

    init(width: Float, height: Float, yaw: Float, tilt: Float, bounds: CourtBounds) {
        sinY = sin(yaw); cosY = cos(yaw); sinT = sin(tilt); cosT = cos(tilt)
        scale = min(width / (bounds.width + 1.5), height / (bounds.height + 1.6))
        origin = ScreenPoint(x: width / 2 - bounds.midX * scale, y: height / 2 - bounds.midY * scale)
    }

    init(width: Float, height: Float, yaw: Float, tilt: Float, flight: ShotFlight, sport: Sport = .Tennis) {
        self.init(width: width, height: height, yaw: yaw, tilt: tilt, flights: [flight], sport: sport)
    }

    private init(sinY: Float, cosY: Float, sinT: Float, cosT: Float) {
        self.sinY = sinY; self.cosY = cosY; self.sinT = sinT; self.cosT = cosT
        scale = 1
        origin = ScreenPoint(x: 0, y: 0)
    }

    // Positive depth points away from the camera. Fit the court after the perspective divide. Court x is negated, so
    // negative aim is on the left seen from the receiving end.
    func perspective(_ p: CourtPoint) -> Float {
        let cameraDistance: Float = 36
        return cameraDistance / (cameraDistance + depth(p)).atLeast(1)
    }

    private func plane(_ p: CourtPoint) -> ScreenPoint {
        let factor = perspective(p)
        return ScreenPoint(x: -p.x * cosY - p.z * sinY, y: -(-p.x * sinY + p.z * cosY) * sinT - p.y * cosT) * factor
    }

    func depth(_ p: CourtPoint) -> Float { (-p.x * sinY + p.z * cosY) * cosT - p.y * sinT }

    func screen(_ p: CourtPoint) -> ScreenPoint { origin + plane(p) * scale }
}
