enum MachineModel: String, Codable, CaseIterable, Sendable {
    case Y1, Y1PB

    var label: String { self == .Y1 ? "Y1 Tennis" : "Y1 Pickleball" }
    var sports: [Sport] { Sport.allCases.filter { $0.machine == self } }
    var tables: MachineTables { self == .Y1 ? .tennis : .pickleball }
}

struct MachineTables: Sendable {
    let wheels: [Int]
    let neoWheels: [Int]
    let elevations: [Int]
    let pans: [Int]
    let neoPans: [Int]

    func accepts(_ visit: MachineVisit) -> Bool {
        let wheels = 140...self.wheels.last!
        let pans = min(self.pans.last!, neoPans.last!)...max(self.pans.first!, neoPans.first!)
        return wheels.contains(visit.wheelA) && wheels.contains(visit.wheelB) && pans.contains(visit.pan) &&
            (elevations.first!...elevations.last!).contains(visit.elevation) && ProgramLevels.count.contains(visit.count)
    }

    /// An angle between two levels lies in proportion between their elevations.
    func elevation(_ angle: Int) -> Int {
        let level = Double(angle - ProgramLevels.angle[0]) / Double(ProgramLevels.angle[1] - ProgramLevels.angle[0])
        let i = Int(level).clamped(to: 0...(elevations.count - 2))
        return roundToInt(Double(elevations[i]) + (level - Double(i)) * Double(elevations[i + 1] - elevations[i]))
    }

    func pan(_ heading: Float, neo: Bool = false) -> Int {
        let anchors = neo ? neoPans : pans
        let level = Double(heading.clamped(to: -10...10) + 10) / 5
        let i = min(Int(level), anchors.count - 2)
        return roundToInt(Double(anchors[i]) + (level - Double(i)) * Double(anchors[i + 1] - anchors[i]))
    }

    func wheelPair(_ speed: Int, _ spin: Int, neo: Bool = false) -> (a: Int, b: Int) {
        let base = (neo ? neoWheels : wheels)[speed - 1]
        let difference = 14 * abs(spin)
        let high = max(base, 140 + difference)
        return spin >= 0 ? (high, high - difference) : (high - difference, high)
    }

    func levelForNeo(_ level: Int) -> Int {
        let wheel = neoWheels[level.clamped(to: ProgramLevels.neoSpeed) - 1]
        return wheels.indices.min { abs(wheels[$0] - wheel) < abs(wheels[$1] - wheel) }! + 1
    }

    static let tennis = MachineTables(
        wheels: [154, 164, 174, 184, 196, 206, 212, 218, 224, 232, 240, 250],
        neoWheels: [147, 154, 168, 182, 196, 205, 224, 238, 250],
        elevations: [1305, 1500, 1630, 1745, 1890, 2025, 2215, 2320, 2465, 2590, 2740, 2900],
        pans: [2700, 2400, 2100, 1850, 1400], neoPans: [2700, 2400, 2100, 1850, 1500]
    )
    static let pickleball = MachineTables(
        wheels: [158, 162, 168, 175, 181, 186, 191, 196, 203, 210, 224, 238],
        neoWheels: [158, 162, 168, 175, 186, 196, 210, 224, 238],
        elevations: (0..<12).map { 1305 + 145 * $0 },
        pans: [3000, 2600, 2100, 1850, 1300], neoPans: [3000, 2600, 2100, 1850, 1300]
    )
}
