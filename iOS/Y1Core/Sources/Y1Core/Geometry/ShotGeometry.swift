import Foundation

/// Keeps the values the Y1 received, so the profile can be fitted again when the flight model changes. `sport` says
/// which court the bounce was marked on: the Y1 stood on the tennis baseline or against the padel back glass.
struct CalibrationSample: Codable, Hashable, Sendable {
    var stepIndex: Int
    var actualX: Float
    var actualZ: Float
    var wheelA: Int
    var wheelB: Int
    var pan: Int
    var elevation: Int
    var sport: Sport = .Tennis

    var visit: MachineVisit {
        MachineVisit(wheelA: wheelA, wheelB: wheelB, pan: pan, elevation: elevation, count: 1, timing: 6, recovery: false,
                     selectionIndex: stepIndex)
    }
}

extension CalibrationSample {
    // Samples saved before padel calibration existed have no sport, and were marked on a tennis court.
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        stepIndex = try c.decode(Int.self, forKey: .stepIndex)
        actualX = try c.decode(Float.self, forKey: .actualX)
        actualZ = try c.decode(Float.self, forKey: .actualZ)
        wheelA = try c.decode(Int.self, forKey: .wheelA)
        wheelB = try c.decode(Int.self, forKey: .wheelB)
        pan = try c.decode(Int.self, forKey: .pan)
        elevation = try c.decode(Int.self, forKey: .elevation)
        sport = try c.value(.sport, or: .Tennis)
    }
}

struct CalibrationProfile: Codable, Hashable, Sendable, Copyable {
    var machineId: String
    var speedScale: Double = 1
    var angleOffsetDeg: Double = 0
    var aimScale: Double = 1
    /// Positive aims right.
    var aimOffsetDeg: Double = 0
    var spinScale: Double = 1
    var samples: [CalibrationSample] = []
    /// The ShotGeometry.modelVersion the profile was fitted against.
    var model: String = ""
    /// Each sport keeps its own profile, because the balls differ.
    var sport: Sport = .Tennis

    init(machineId: String, speedScale: Double = 1, angleOffsetDeg: Double = 0, aimScale: Double = 1,
         aimOffsetDeg: Double = 0, spinScale: Double = 1, samples: [CalibrationSample] = [], model: String = "",
         sport: Sport = .Tennis) {
        self.machineId = machineId; self.speedScale = speedScale; self.angleOffsetDeg = angleOffsetDeg
        self.aimScale = aimScale; self.aimOffsetDeg = aimOffsetDeg; self.spinScale = spinScale
        self.samples = samples; self.model = model; self.sport = sport
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        machineId = try c.decode(String.self, forKey: .machineId)
        speedScale = try c.value(.speedScale, or: 1)
        angleOffsetDeg = try c.value(.angleOffsetDeg, or: 0)
        aimScale = try c.value(.aimScale, or: 1)
        aimOffsetDeg = try c.value(.aimOffsetDeg, or: 0)
        spinScale = try c.value(.spinScale, or: 1)
        samples = try c.value(.samples, or: [])
        model = try c.value(.model, or: "")
        sport = try c.value(.sport, or: .Tennis)
    }
}

struct CourtPoint: Hashable, Sendable {
    let x: Float
    let y: Float
    let z: Float
}

/// Java's Math.round, which rounds halves up. Swift's `rounded()` rounds them away from zero.
@inline(__always) func roundToInt(_ value: Double) -> Int { Int((value + 0.5).rounded(.down)) }
@inline(__always) func roundToInt(_ value: Float) -> Int { Int((value + 0.5).rounded(.down)) }

@inline(__always) private func toRadians(_ degrees: Double) -> Double { degrees / 180 * .pi }

/// Fitted to the logs in captures/shot-recorder. Refit with y1-simulator/fit_shots.py instead of editing by hand.
private protocol FlightModel {
    static var launchHeight: Double { get }
    static var drag: Double { get }
    static var lift: Double { get }
    static func speed(_ meanWheel: Double) -> Double
    static func elevation(_ raw: Int, _ meanWheel: Double) -> Double
    static func heading(_ pan: Int) -> Double
    static func aimedSpeed(_ pan: Int) -> Double
}

private enum Measured: FlightModel {
    // The bottom of the ball at the outlet: the centre is 0.15 m up, less the radius.
    static let launchHeight = 0.117
    // Air drag per metre (ρ·Cd·A / 2m), and lift per spin level. Positive spin flies longer.
    static let drag = 0.0221
    static let lift = 0.0132
    // Ball speed in m/s at each mean wheel value that has recorded bounces.
    static let wheels: [Double] = [154, 196, 206, 212, 218, 224, 232, 240, 250]
    static let speeds: [Double] = [6.24, 12.53, 13.86, 15.06, 16.10, 16.88, 17.76, 18.56, 18.98]

    // Launch angle in degrees at each raw elevation value.
    static let raws: [Double] = [1305, 1500, 1630, 1745, 1890, 2025, 2215, 2320, 2465, 2590, 2740, 2900]
    static let angles: [Double] = [11.17, 13.84, 15.61, 17.86, 21.22, 24.67, 29.71, 32.53, 36.50, 39.86, 43.83, 47.96]
    // Faster wheels launch flatter, in degrees per 10 wheel values above 224.
    static let flatter = -0.5837
    // Wheel 250 launches this many degrees higher, fading in from 240.
    static let top = 2.216

    static func speed(_ meanWheel: Double) -> Double {
        if meanWheel < wheels[0] {
            let slope = (speeds[1] - speeds[0]) / (wheels[1] - wheels[0])
            return (speeds[0] + slope * (meanWheel - wheels[0])).atLeast(2)
        }
        return interpolate(meanWheel, wheels, speeds)
    }

    // The launch angle follows the raw elevation, not the angle Neo displays.
    static func elevation(_ raw: Int, _ meanWheel: Double) -> Double {
        interpolate(Double(raw), raws, angles) + flatter * (meanWheel - 224) / 10 + top * ((meanWheel - 240) / 10).clamped(0, 1)
    }

    static func interpolate(_ x: Double, _ xs: [Double], _ ys: [Double]) -> Double {
        if x <= xs.first! { return ys.first! }
        if x >= xs.last! { return ys.last! }
        let i = xs.firstIndex { $0 >= x }!
        return ys[i - 1] + (x - xs[i - 1]) / (xs[i] - xs[i - 1]) * (ys[i] - ys[i - 1])
    }

    // Direction at each pan value. The right mirrors the left, and on court 1400 mirrors 2700.
    static let pans: [Int] = [2700, 2400, 2100, 1850, 1400]
    static let headings: [Double] = [-11.01, -6.01, 0, 6.01, 11.01]

    static func heading(_ pan: Int) -> Double {
        interpolateHeading(pan, pans, headings)
    }

    // Aimed balls launch slower the more the head turns. This is the speed factor at each turn in degrees. It is half
    // the fitted slowdown, so the −10° balls at speed 12 and 15° clear the net, as they did on court.
    static let turns: [Double] = [0, 6.01, 11.01]
    static let aimedSpeeds: [Double] = [1, 0.9893, 0.9870]

    static func aimedSpeed(_ pan: Int) -> Double { interpolate(abs(heading(pan)), turns, aimedSpeeds) }
}

private func interpolateHeading(_ pan: Int, _ pans: [Int], _ headings: [Double]) -> Double {
    let p = pan.atMost(pans[0])
    let i = (1..<pans.count).first { p >= pans[$0] } ?? pans.count - 1
    return headings[i - 1] + Double(pans[i - 1] - p) / Double(pans[i - 1] - pans[i]) * (headings[i] - headings[i - 1])
}

/// Provisional model shared with Android until on-court Y1PB bounces are recorded.
private enum EstimatedPickleball: FlightModel {
    static let launchHeight = 0.113
    static let drag = 0.056
    static let lift = 0.020
    private static let wheels: [Double] = [158, 162, 168, 175, 181, 186, 191, 196, 203, 210, 224, 238]
    private static let speeds: [Double] = [6.95, 7.75, 8.95, 10.35, 11.75, 13.05, 14.15, 15.20, 16.30, 17.35, 19.15, 20.45]
    private static let raws = MachineModel.Y1PB.tables.elevations.map(Double.init)
    private static let angles: [Double] = [14.50, 15.70, 17.20, 19.00, 21.40, 24.50, 28.50, 32.53, 36.50, 40.39, 44.22, 47.96]
    private static let pans = MachineModel.Y1PB.tables.pans
    private static let headings: [Double] = [-13.5, -7, 0, 7, 13.5]
    private static let turns: [Double] = [0, 7, 13.5]
    private static let aimedSpeeds: [Double] = [1, 0.9893, 0.9870]

    static func speed(_ meanWheel: Double) -> Double {
        if meanWheel < wheels[0] {
            let slope = (speeds[1] - speeds[0]) / (wheels[1] - wheels[0])
            return max(2, speeds[0] + slope * (meanWheel - wheels[0]))
        }
        return Measured.interpolate(meanWheel, wheels, speeds)
    }

    static func elevation(_ raw: Int, _ meanWheel: Double) -> Double {
        Measured.interpolate(Double(raw), raws, angles) + Measured.flatter * (meanWheel - 224) / 10
    }

    static func heading(_ pan: Int) -> Double { interpolateHeading(pan, pans, headings) }
    static func aimedSpeed(_ pan: Int) -> Double { Measured.interpolate(abs(heading(pan)), turns, aimedSpeeds) }
}

struct CourtPosition: Hashable, Sendable {
    let row: Int
    let column: Int

    private init(row: Int, column: Int) { self.row = row; self.column = column }

    static let columns = 5
    static let rows = 3
    static let depth: Float = TennisCourt.half / Float(rows)
    private static let depthNames = ["Short", "Midcourt", "Deep"]
    private static let sideNames = ["wide left", "left", "centre", "right", "wide right"]
    private static let tennisBounds: [Float] = (0...rows).map { Float($0) * depth }
    private static let padelBounds: [Float] = [0, 3.5, PadelCourt.service, PadelCourt.half]
    private static let pickleballBounds: [Float] = [0, PickleballCourt.kitchen,
        (PickleballCourt.kitchen + PickleballCourt.half) / 2, PickleballCourt.half]
    private static let pickleballNetColumns: [Float] = [-PickleballCourt.halfWidth, -1.3, -0.43, 0.43, 1.3, PickleballCourt.halfWidth]
    private static let pickleballBaseColumns: [Float] = [-PickleballCourt.halfWidth, -1.83, -0.61, 0.61, 1.83, PickleballCourt.halfWidth]
    // Column dividers fan out from the net to the back, because shots spread across the court.
    private static let tennisNetColumns: [Float] = [-TennisCourt.halfWidth, -2.25, -0.75, 0.75, 2.25, TennisCourt.halfWidth]
    private static let tennisBaseColumns: [Float] = [-TennisCourt.halfWidth, -3.05, -1, 1, 3.05, TennisCourt.halfWidth]
    private static let padelNetColumns: [Float] = [-PadelCourt.halfWidth, -2.1, -0.7, 0.7, 2.1, PadelCourt.halfWidth]
    private static let padelBaseColumns: [Float] = [-PadelCourt.halfWidth, -3.25, -1.05, 1.05, 3.25, PadelCourt.halfWidth]
    static let all: [CourtPosition] = (0..<(rows * columns)).map { CourtPosition(row: $0 / columns, column: $0 % columns) }

    var target: Int { 1 + row * Self.columns + column }
    var aim: Float { Float(ProgramLevels.neoAimFirst + column * ProgramLevels.neoAimStep) }
    var depthCentre: Float { (Float(row) + 0.5) * Self.depth }
    func depthCentre(_ sport: Sport) -> Float { let b = Self.bounds(sport); return (b[row] + b[row + 1]) / 2 }
    /// Metres from the centre line; negative is left.
    func sideCentre(_ sport: Sport) -> Float {
        let b = Self.columnBounds(sport, depthCentre(sport))
        return (b[column] + b[column + 1]) / 2
    }
    var description: String { "\(Self.depthNames[row]) \(Self.sideNames[column])" }

    /// Metres from the net.
    static func bounds(_ sport: Sport) -> [Float] {
        switch sport {
        case .Tennis: tennisBounds
        case .Padel: padelBounds
        case .Pickleball: pickleballBounds
        }
    }
    static func row(_ z: Float, _ sport: Sport = .Tennis) -> Int {
        let b = bounds(sport)
        return (1..<rows).filter { z >= b[$0] }.count
    }
    /// Metres from the centre line, left to right, at depth `z` from the net.
    static func columnBounds(_ sport: Sport, _ z: Float? = nil) -> [Float] {
        let z = z ?? ShotGeometry.courtHalf(sport)
        let (net, base) = switch sport {
        case .Tennis: (tennisNetColumns, tennisBaseColumns)
        case .Padel: (padelNetColumns, padelBaseColumns)
        case .Pickleball: (pickleballNetColumns, pickleballBaseColumns)
        }
        let t = (z / ShotGeometry.courtHalf(sport)).clamped(0, 1)
        return (0...columns).map { net[$0] + t * (base[$0] - net[$0]) }
    }
    static func column(_ x: Float, _ z: Float, _ sport: Sport) -> Int {
        let b = columnBounds(sport, z)
        return (1..<columns).filter { x >= b[$0] }.count
    }
    /// The nearest column. Halfway between two takes the one nearer the centre.
    static func column(aim: Float) -> Int {
        let level = aim.clamped(ProgramLevels.aim.first!, ProgramLevels.aim.last!) / Float(ProgramLevels.neoAimStep)
        let steps = Int((abs(level) - 0.5).rounded(.up))
        return columns / 2 + (level < 0 ? -steps : steps)
    }
    static func of(_ x: Float, _ z: Float, _ sport: Sport = .Tennis) -> CourtPosition {
        all[row(z, sport) * columns + column(x, z, sport)]
    }
}

struct ShotFlight: Hashable, Sendable {
    let points: [CourtPoint]
    let netHit: Bool
    var wallHit: Bool = false
    /// Real flight time in seconds, from launch to bounce or impact.
    var duration: Float = 0.9

    var stopped: Bool { netHit || wallHit }
    var landsShortOfNet: Bool { !stopped && points.last!.z <= 0 }
    var missed: Bool { stopped || landsShortOfNet }
}

/// Launch point in court metres, and yaw in radians before the pan.
struct BagPose: Hashable, Sendable {
    let x: Float
    let z: Float
    let yaw: Double
}

extension Step {
    var heading: Float { aim ?? CourtPosition.all[target.clamped(1, 15) - 1].aim }
}

/// Court geometry and the flight model. Distances are in metres, with the net at z = 0.
enum ShotGeometry {
    static let landingRadius: Float = 0.5
    // How far the bag reaches behind its launch point.
    static let bagBack: Float = 0.3
    private static let gravity = 9.81
    /// Increase when Measured is refitted, so saved calibrations are fitted again.
    static let modelVersion = "2026-11-28b"
    static func modelVersion(_ sport: Sport) -> String { sport == .Pickleball ? "pb-est-4" : modelVersion }
    static func measured(_ sport: Sport) -> Bool { sport != .Pickleball }
    private static let panAnchors = MachineModel.Y1.tables.pans

    struct AimError: LocalizedError {
        var errorDescription: String? { "Choose an aim in 0.5-degree steps." }
    }

    static func pan(_ heading: Float, neo: Bool = false, model: MachineModel = .Y1) throws -> Int {
        guard heading.truncatingRemainder(dividingBy: ProgramLevels.fineAimStep) == 0 else { throw AimError() }
        return model.tables.pan(heading, neo: neo)
    }

    static func approximateHeading(_ pan: Int) -> Float {
        let slot = (0...3).first { pan >= panAnchors[$0 + 1] } ?? 3
        let fraction = Double(panAnchors[slot] - pan) / Double(panAnchors[slot] - panAnchors[slot + 1])
        return Float(Double(ProgramLevels.neoAimFirst) + Double(ProgramLevels.neoAimStep) * (Double(slot) + fraction))
    }

    static func bagZ(_ bag: BagPosition) -> Float { (bag.depth - 1) * TennisCourt.half }

    static func bagPose(_ bag: BagPosition, _ custom: CustomBagPosition? = nil) -> BagPose {
        if let custom {
            let half = courtHalf(custom.sport)
            let z = (-half + custom.fromBack + bagBack).clamped(-half + bagBack, half - 0.3)
            return BagPose(x: custom.x, z: z, yaw: toRadians(Double(custom.angleDeg)))
        }
        let z = bagZ(bag)
        let yaw: Double
        switch bag {
        case .PADEL_SERVICE_LEFT, .PADEL_SERVICE_RIGHT:
            yaw = atan2(-Double(bag.x), -Double(z))
        default:
            yaw = bag.x == 0 ? 0 : atan2(-Double(bag.x), Double(PadelCourt.service - z))
        }
        return BagPose(x: bag.x, z: z, yaw: yaw)
    }

    // The cord rises .156 m from the centre strap to the posts.
    static func netHeight(_ x: Float) -> Float { TennisCourt.netCentre + 0.156 * (abs(x) / TennisCourt.netReach).atMost(1) }
    static func netHeight(_ x: Float, _ sport: Sport) -> Float {
        switch sport {
        case .Tennis: netHeight(x)
        case .Padel: PadelCourt.netCentre + (PadelCourt.netPost - PadelCourt.netCentre) * (abs(x) / PadelCourt.netReach).atMost(1)
        case .Pickleball: PickleballCourt.netCentre +
            (PickleballCourt.netPost - PickleballCourt.netCentre) * (abs(x) / PickleballCourt.netReach).atMost(1)
        }
    }

    static func netReach(_ sport: Sport) -> Float {
        switch sport {
        case .Tennis: TennisCourt.netReach
        case .Padel: PadelCourt.netReach
        case .Pickleball: PickleballCourt.netReach
        }
    }

    static func courtHalf(_ sport: Sport) -> Float {
        switch sport {
        case .Tennis: TennisCourt.half
        case .Padel: PadelCourt.half
        case .Pickleball: PickleballCourt.half
        }
    }

    static func courtHalfWidth(_ sport: Sport) -> Float {
        switch sport {
        case .Tennis: TennisCourt.halfWidth
        case .Padel: PadelCourt.halfWidth
        case .Pickleball: PickleballCourt.halfWidth
        }
    }

    /// The connected machine's calibration. Set on the main thread only.
    nonisolated(unsafe) static var calibration: CalibrationProfile? = nil

    private static func trajectory(_ speed: Int, _ elevation: Int, _ heading: Float, _ spin: Int, _ bag: BagPosition,
                                   profile: CalibrationProfile? = calibration, neo: Bool = false,
                                   customBag: CustomBagPosition? = nil) -> Trajectory {
        let tables = (customBag?.sport ?? bag.sport).machine.tables
        let wheels = tables.wheelPair(speed.clamped(to: neo ? ProgramLevels.neoSpeed : ProgramLevels.speed),
                                     spin.clamped(to: ProgramLevels.spin), neo: neo)
        let raw = tables.elevation(elevation.clamped(to: ProgramLevels.fineAngle))
        return Trajectory(wheels.a, wheels.b, raw, tables.pan(heading, neo: neo), bag, customBag, profile)
    }

    /// Heights are the bottom of the ball, so the bounce is at y = 0.
    fileprivate struct Trajectory {
        static let step = 0.01
        static let maxTime = 8.0

        private(set) var samples: [CourtPoint] = []
        let hit: Bool
        let wallHit: Bool
        let endTime: Double
        // Metres above the tape where the ball crosses the net, or infinity if it never reaches the net.
        private(set) var clearance = Double.infinity

        /// Without `walls`, a padel ball flies on through the glass, to where it would have bounced.
        init(_ wheelA: Int, _ wheelB: Int, _ elevation: Int, _ pan: Int, _ bag: BagPosition,
             _ customBag: CustomBagPosition? = nil, _ profile: CalibrationProfile? = nil, walls: Bool = true) {
            samples.reserveCapacity(400)
            let step = Self.step
            let sport = customBag?.sport ?? bag.sport
            let model: any FlightModel.Type = sport == .Pickleball ? EstimatedPickleball.self : Measured.self
            let profile = profile.flatMap { $0.sport.machine == sport.machine ? $0 : nil }
            let pose = ShotGeometry.bagPose(bag, customBag)
            let meanWheel = Double(wheelA + wheelB) / 2
            let degrees = model.elevation(elevation, meanWheel) + (profile?.angleOffsetDeg ?? 0)
            let launch = model.speed(meanWheel) * model.aimedSpeed(pan) * (profile?.speedScale ?? 1)
            let angle = toRadians(degrees)
            let headingDeg = model.heading(pan) * (profile?.aimScale ?? 1) + (profile?.aimOffsetDeg ?? 0)
            let aim = pose.yaw + toRadians(headingDeg)
            let lift = model.lift * (profile?.spinScale ?? 1) * Double(wheelA - wheelB) / 14
            let startX = Double(pose.x)
            let start = Double(pose.z)
            let side = sin(aim)
            let ahead = cos(aim)
            // Distance along the aim, height, and their speeds.
            var d = 0.0
            var y = model.launchHeight
            var vd = launch * cos(angle)
            var vy = launch * sin(angle)
            func ad(_ vd: Double, _ vy: Double) -> Double { -model.drag * hypot(vd, vy) * vd - lift * vy }
            func ay(_ vd: Double, _ vy: Double) -> Double { -gravity - model.drag * hypot(vd, vy) * vy + lift * vd }
            func at(_ d: Double, _ y: Double) -> CourtPoint {
                CourtPoint(x: Float(startX + d * side), y: Float(y), z: Float(start + d * ahead))
            }
            samples.append(at(d, y))
            var netHit = false
            var hitWall = false
            var t = 0.0
            let padel = sport == .Padel && walls
            let halfWidth = Double(PadelCourt.halfWidth)
            let half = Double(PadelCourt.half)
            while t < Self.maxTime {
                let k1d = ad(vd, vy), k1y = ay(vd, vy)
                let k2d = ad(vd + k1d * step / 2, vy + k1y * step / 2), k2y = ay(vd + k1d * step / 2, vy + k1y * step / 2)
                let k3d = ad(vd + k2d * step / 2, vy + k2y * step / 2), k3y = ay(vd + k2d * step / 2, vy + k2y * step / 2)
                let k4d = ad(vd + k3d * step, vy + k3y * step), k4y = ay(vd + k3d * step, vy + k3y * step)
                let nd = d + step * vd + step * step / 6 * (k1d + k2d + k3d)
                let ny = y + step * vy + step * step / 6 * (k1y + k2y + k3y)
                vd += step / 6 * (k1d + 2 * k2d + 2 * k3d + k4d)
                vy += step / 6 * (k1y + 2 * k2y + 2 * k3y + k4y)
                let x = startX + d * side
                let nx = startX + nd * side
                let z = start + d * ahead
                let nz = start + nd * ahead
                let ground = ny <= 0 ? y / (y - ny) : Double.infinity
                let wall = !padel ? Double.infinity : min(
                    nx >= halfWidth && nx > x ? (halfWidth - x) / (nx - x) : .infinity,
                    nx <= -halfWidth && nx < x ? (-halfWidth - x) / (nx - x) : .infinity,
                    nz >= half && nz > z ? (half - z) / (nz - z) : .infinity,
                    nz <= -half && nz < z ? (-half - z) / (nz - z) : .infinity
                )
                if (z < 0 && nz >= 0) || (z > 0 && nz <= 0) {
                    let f = -z / (nz - z)
                    if f <= ground && f <= wall {
                        let net = at(d + f * (nd - d), y + f * (ny - y))
                        if abs(net.x) <= ShotGeometry.netReach(sport) {
                            clearance = Double(net.y) - Double(ShotGeometry.netHeight(net.x, sport))
                        }
                        if clearance <= 0 {
                            samples.append(net)
                            t += f * step
                            netHit = true
                            break
                        }
                    }
                }
                if wall <= ground && wall <= 1.0 {
                    samples.append(at(d + wall * (nd - d), (y + wall * (ny - y)).atLeast(0)))
                    t += wall * step
                    hitWall = true
                    break
                }
                if ny <= 0 {
                    let f = ground
                    samples.append(at(d + f * (nd - d), 0))
                    t += f * step
                    break
                }
                d = nd
                y = ny
                t += step
                samples.append(at(d, y))
            }
            hit = netHit
            wallHit = hitWall
            endTime = t
        }

        func point(_ t: Double) -> CourtPoint {
            let step = Self.step
            let last = samples.count - 1
            let i = (t / step).clamped(0, Double(last))
            let below = Int(i).atMost(last - 1).atLeast(0)
            if last == 0 || t >= endTime { return samples[last] }
            // The last sample lands part of a step after the one before it.
            let span = below + 1 == last ? (endTime - Double(below) * step).atLeast(1e-9) : step
            let f = Float(((t - Double(below) * step) / span).clamped(0, 1))
            let a = samples[below]
            let b = samples[below + 1]
            return CourtPoint(x: a.x + (b.x - a.x) * f, y: a.y + (b.y - a.y) * f, z: a.z + (b.z - a.z) * f)
        }
    }

    static func flight(_ speed: Int, _ elevation: Int, _ heading: Float, _ spin: Int, _ bag: BagPosition,
                       profile: CalibrationProfile? = calibration, neo: Bool = false,
                       customBag: CustomBagPosition? = nil) -> ShotFlight {
        sampled(trajectory(speed, elevation, heading, spin, bag, profile: profile, neo: neo, customBag: customBag))
    }

    static func flight(_ visit: MachineVisit, _ bag: BagPosition, customBag: CustomBagPosition? = nil,
                       profile: CalibrationProfile? = nil, walls: Bool = true) -> ShotFlight {
        sampled(Trajectory(visit.wheelA, visit.wheelB, visit.elevation, visit.pan, bag, customBag, profile, walls: walls))
    }

    private static func sampled(_ path: Trajectory) -> ShotFlight {
        ShotFlight(points: (0..<49).map { path.point(path.endTime * Double($0) / 48) }, netHit: path.hit, wallHit: path.wallHit,
                   duration: Float(path.endTime))
    }

    // Speed scale, angle offset, aim scale, aim offset and spin scale, at no change. The fit holds each one near these
    // values.
    private static let calibrationPrior: [Double] = [1, 0, 1, 0, 1]
    private static let calibrationSpread: [Double] = [0.04, 2, 0.1, 1, 0.5]
    private static let calibrationLow: [Double] = [0.85, -5, 0.7, -4, 0]
    private static let calibrationHigh: [Double] = [1.15, 5, 1.3, 4, 2.5]
    // Metres. Beyond this distance from the model's bounce, a mark's pull stops growing.
    private static let markSpread = 0.4

    private static func calibrationProfile(_ machineId: String, _ p: [Double], _ samples: [CalibrationSample],
                                           _ sport: Sport) -> CalibrationProfile {
        CalibrationProfile(machineId: machineId, speedScale: p[0], angleOffsetDeg: p[1], aimScale: p[2], aimOffsetDeg: p[3],
                           spinScale: p[4], samples: samples, model: modelVersion(sport), sport: sport)
    }

    /// Where the Y1 stands to calibrate: in the middle of the tennis baseline, or against the padel back glass.
    static func calibrationBag(_ sport: Sport) -> BagPosition { sport.backPosition }

    /// The model's bounce for a marked ball. A marked ball bounced before it reached the glass, so the fit ignores the
    /// padel walls: a ball the model sends into the glass still pulls the profile by how far it would have flown.
    static func calibrationBounce(_ sample: CalibrationSample, _ profile: CalibrationProfile?) -> CourtPoint {
        flight(sample.visit, calibrationBag(sample.sport), profile: profile, walls: false).points.last!
    }

    static func calibrationMiss(_ profile: CalibrationProfile?, _ samples: [CalibrationSample]) -> Double {
        if samples.isEmpty { return 0 }
        return samples.reduce(0.0) { sum, s in
            let end = calibrationBounce(s, profile)
            return sum + hypot(Double(end.x - s.actualX), Double(end.z - s.actualZ))
        } / Double(samples.count)
    }

    static func fitCalibration(_ machineId: String, _ samples: [CalibrationSample],
                               _ sport: Sport = .Tennis) -> CalibrationProfile {
        let calibrationSpread = sport == .Pickleball ? [0.10, 4, 0.25, 2, 3] : Self.calibrationSpread
        let calibrationLow = sport == .Pickleball ? [0.75, -8, 0.65, -6, -2] : Self.calibrationLow
        let calibrationHigh = sport == .Pickleball ? [1.25, 8, 1.35, 6, 2.5] : Self.calibrationHigh
        if samples.isEmpty { return calibrationProfile(machineId, calibrationPrior, samples, sport) }
        func residuals(_ p: [Double]) -> [Double] {
            let profile = calibrationProfile(machineId, p, samples, sport)
            var out = [Double](repeating: 0, count: samples.count * 2 + p.count)
            for (i, s) in samples.enumerated() {
                let end = calibrationBounce(s, profile)
                for (k, miss) in [end.x - s.actualX, end.z - s.actualZ].enumerated() {
                    let z = Double(miss) / markSpread
                    let sign: Double = z > 0 ? 1 : (z < 0 ? -1 : 0)
                    out[i * 2 + k] = sign * sqrt(2 * (sqrt(1 + z * z) - 1))
                }
            }
            for k in p.indices { out[samples.count * 2 + k] = (p[k] - calibrationPrior[k]) / calibrationSpread[k] }
            return out
        }
        func cost(_ r: [Double]) -> Double { r.reduce(0) { $0 + $1 * $1 } }
        // Levenberg-Marquardt with forward differences.
        var p = calibrationPrior
        var r = residuals(p)
        var lambda = 1e-2
        for _ in 0..<40 {
            let n = p.count
            let jacobian: [[Double]] = (0..<n).map { k in
                let h = calibrationSpread[k] * 1e-3
                var moved = p
                moved[k] += h
                let rk = residuals(moved)
                return r.indices.map { (rk[$0] - r[$0]) / h }
            }
            let normal: [[Double]] = (0..<n).map { a in (0..<n).map { b in r.indices.reduce(0) { $0 + jacobian[a][$1] * jacobian[b][$1] } } }
            let gradient: [Double] = (0..<n).map { a in r.indices.reduce(0) { $0 + jacobian[a][$1] * r[$1] } }
            var improved = false
            while !improved && lambda < 1e6 {
                let damped: [[Double]] = (0..<n).map { a in (0..<n).map { b in normal[a][b] * (a == b ? 1 + lambda : 1) } }
                let step = solve(damped, gradient.map { -$0 })
                let next = (0..<n).map { (p[$0] + step[$0]).clamped(calibrationLow[$0], calibrationHigh[$0]) }
                let rn = residuals(next)
                if cost(rn) < cost(r) - 1e-9 {
                    let gain = cost(r) - cost(rn)
                    p = next; r = rn; lambda = max(lambda * 0.3, 1e-6); improved = true
                    if gain < 1e-6 { return calibrationProfile(machineId, p, samples, sport) }
                } else {
                    lambda *= 10
                }
            }
            if !improved { return calibrationProfile(machineId, p, samples, sport) }
        }
        return calibrationProfile(machineId, p, samples, sport)
    }

    // Gaussian elimination with partial pivoting, for the small normal equations above.
    private static func solve(_ a: [[Double]], _ b: [Double]) -> [Double] {
        let n = b.count
        var m = a
        var v = b
        for col in 0..<n {
            let pivot = (col..<n).max { abs(m[$0][col]) < abs(m[$1][col]) }!
            m.swapAt(col, pivot)
            v.swapAt(col, pivot)
            if abs(m[col][col]) < 1e-12 { continue }
            for row in (col + 1)..<max(n, col + 1) {
                let f = m[row][col] / m[col][col]
                for k in col..<n { m[row][k] -= f * m[col][k] }
                v[row] -= f * v[col]
            }
        }
        var x = [Double](repeating: 0, count: n)
        for row in stride(from: n - 1, through: 0, by: -1) {
            if abs(m[row][row]) < 1e-12 { continue }
            x[row] = (v[row] - ((row + 1)..<max(n, row + 1)).reduce(0) { $0 + m[row][$1] * x[$1] }) / m[row][row]
        }
        return x
    }

    /// Refits `profile` if it was fitted to another modelVersion.
    static func current(_ profile: CalibrationProfile) -> CalibrationProfile {
        profile.model == modelVersion(profile.sport) ? profile : fitCalibration(profile.machineId, profile.samples, profile.sport)
    }

    // How far from the middle of its row a tapped shot aims to bounce, in metres.
    static let nearCentre: Float = 1
    // Low shots near the limit went into the net on court.
    private static let netMargin = 0.3

    private struct Option {
        let step: Step
        let inTarget: Bool
        let inCourt: Bool
        let inRow: Bool
        let central: Bool
        let levels: Int
        let distance: Float

        /// Kotlin's compareBy(!inTarget, !inCourt, !inRow, !central, levels, distance).
        func better(than other: Option) -> Bool {
            if inTarget != other.inTarget { return inTarget }
            if inCourt != other.inCourt { return inCourt }
            if inRow != other.inRow { return inRow }
            if central != other.central { return central }
            if levels != other.levels { return levels < other.levels }
            return distance < other.distance
        }
    }

    private struct ReachKey: Hashable {
        let bag: BagPosition
        let customBag: CustomBagPosition?
        let calibration: CalibrationProfile?
    }

    nonisolated(unsafe) private static var reachCache: [ReachKey: Set<Int>] = [:]
    private static let reachLock = NSLock()

    /// `reachableTargets`, worked out once for each bag position and calibration, as Android keeps it with `remember`.
    /// One call flies thousands of shots, and the editors ask for it each time they redraw, which is every slider step.
    static func cachedReachableTargets(_ bag: BagPosition, _ customBag: CustomBagPosition? = nil) -> Set<Int> {
        let key = ReachKey(bag: bag, customBag: customBag, calibration: calibration)
        reachLock.lock()
        let known = reachCache[key]
        reachLock.unlock()
        if let known { return known }
        let reached = reachableTargets(bag, customBag)
        reachLock.lock()
        if reachCache.count >= 16 { reachCache.removeAll() }
        reachCache[key] = reached
        reachLock.unlock()
        return reached
    }

    static func reachableTargets(_ bag: BagPosition, _ customBag: CustomBagPosition? = nil) -> Set<Int> {
        let sport = customBag?.sport ?? bag.sport
        var reached = Set<Int>()
        for spin in [0, 2, -2, 1, -1] {
            if reached.count == CourtPosition.all.count { break }
            for shot in clearShots(spin, bag, customBag) {
                let end = shot.end
                if end.z > courtHalf(sport) || abs(end.x) > courtHalfWidth(sport) { continue }
                reached.insert(1 + CourtPosition.row(end.z, sport) * CourtPosition.columns +
                               CourtPosition.column(end.x, end.z, sport))
            }
        }
        return reached
    }

    /// A level combination whose ball clears the net and the glass, and where that ball bounces.
    private struct ClearShot {
        let aim: Float
        let angle: Int
        let speed: Int
        let end: CourtPoint
    }

    private struct ClearShotsKey: Hashable {
        let spin: Int
        let bag: BagPosition
        let customBag: CustomBagPosition?
        let calibration: CalibrationProfile?
    }

    nonisolated(unsafe) private static var clearShotsCache: [ClearShotsKey: [ClearShot]] = [:]
    private static let clearShotsLock = NSLock()

    /// Every shot with this spin that clears the net and bounces beyond it, by aim, then angle, then speed. The flights do
    /// not depend on the target, so they are kept: each tap on a target would otherwise fly them all again.
    private static func clearShots(_ spin: Int, _ bag: BagPosition, _ customBag: CustomBagPosition?) -> [ClearShot] {
        let key = ClearShotsKey(spin: spin, bag: bag, customBag: customBag, calibration: calibration)
        if let known = clearShotsLock.withLock({ clearShotsCache[key] }) { return known }
        let margin = (customBag?.sport ?? bag.sport) == .Pickleball ? 0.2 : netMargin
        var shots: [ClearShot] = []
        for aim in ProgramLevels.aim {
            for angle in ProgramLevels.angle {
                for speed in ProgramLevels.speed {
                    let path = trajectory(speed, angle, aim, spin, bag, customBag: customBag)
                    if path.hit || path.wallHit || path.clearance < margin { continue }
                    let end = path.point(path.endTime)
                    if end.z <= 0 { continue }
                    shots.append(ClearShot(aim: aim, angle: angle, speed: speed, end: end))
                }
            }
        }
        clearShotsLock.withLock {
            if clearShotsCache.count >= 40 { clearShotsCache.removeAll() }
            clearShotsCache[key] = shots
        }
        return shots
    }

    /// Changes `previous`'s speed and elevation as little as possible.
    static func newShot(_ position: CourtPosition, _ bag: BagPosition, previous: Step? = nil,
                        customBag: CustomBagPosition? = nil) -> Step {
        let step = Step(position.target, count: previous?.count ?? 1, interval: previous?.interval ?? 1,
                        feed: previous?.feed ?? 7, spin: (previous?.spin ?? 0).clamped(to: ProgramLevels.spin),
                        aim: position.aim)
        let sport = customBag?.sport ?? bag.sport
        let defaultRef = sport == .Pickleball ? step.with { $0.speed = 6; $0.angle = 30 } : step
        let reference = ProgramLevels.supported(previous ?? defaultRef)
        let spins = Array(ProgramLevels.spin).stableSorted { abs($0 - step.spin) < abs($1 - step.spin) }
        for spin in spins {
            if let option = best(position, bag, step.with { $0.spin = spin }, reference, customBag), option.inTarget {
                return option.step
            }
        }
        return best(position, bag, step, reference, customBag)?.step ?? step
    }

    private static func best(_ position: CourtPosition, _ bag: BagPosition, _ step: Step, _ reference: Step,
                             _ customBag: CustomBagPosition? = nil) -> Option? {
        let sport = customBag?.sport ?? bag.sport
        var chosen: Option? = nil
        let side = position.sideCentre(sport)
        for shot in clearShots(step.spin, bag, customBag) {
            let end = shot.end
            let inCourt = end.z <= courtHalf(sport) && abs(end.x) <= courtHalfWidth(sport)
            let inRow = CourtPosition.row(end.z, sport) == position.row
            let inTarget = inCourt && inRow && CourtPosition.column(end.x, end.z, sport) == position.column
            let depth = abs(end.z - position.depthCentre(sport))
            let levels = abs(shot.speed - reference.speed) + abs(shot.angle - reference.angle) / 5
            let option = Option(step: step.with { $0.speed = shot.speed; $0.angle = shot.angle; $0.aim = shot.aim },
                                inTarget: inTarget, inCourt: inCourt, inRow: inRow, central: depth <= (sport == .Pickleball ? 0.6 : nearCentre),
                                levels: levels, distance: hypotf(depth, end.x - side))
            if chosen == nil || option.better(than: chosen!) { chosen = option }
        }
        return chosen
    }

    /// A net hit, wall hit or short ball keeps its number, or takes its aim's column if it has no number.
    static func follow(_ step: Step, _ bag: BagPosition, _ customBag: CustomBagPosition? = nil) -> Step {
        let sport = customBag?.sport ?? bag.sport
        let aimed = step.aim == nil ? step.with { $0.aim = step.heading } : step
        let shot = ProgramLevels.supported(aimed)
        let flight = flight(shot.speed, shot.angle, shot.heading, shot.spin, bag, customBag: customBag)
        let bounce = flight.points.last!
        let current = CourtPosition.all.at(aimed.target - 1)
        let row = flight.missed ? (current?.row ?? CourtPosition.row(bounce.z, sport)) : CourtPosition.row(bounce.z, sport)
        let column = flight.missed ? (current?.column ?? CourtPosition.column(aim: shot.heading))
            : CourtPosition.column(bounce.x, bounce.z, sport)
        return aimed.with { $0.target = 1 + row * CourtPosition.columns + column }
    }
}

extension Drill {
    func withBag(_ bag: BagPosition, _ custom: CustomBagPosition? = nil) -> Drill {
        func moved(_ step: Step) -> Step { step.aim == nil ? step : ShotGeometry.follow(step, bag, custom) }
        return with {
            $0.bagPosition = bag
            $0.customBag = custom
            $0.steps = steps.map(moved)
            $0.graph = graph.map { pattern in
                pattern.with { $0.states = pattern.states.map { state in state.with { $0.members = state.members.map(moved) } } }
            }
        }
    }
}
