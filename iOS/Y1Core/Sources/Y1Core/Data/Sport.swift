// The bag's back stands on the mark, [metres] in front of the baseline.
private func onMark(_ metres: Float) -> Float { (metres + ShotGeometry.bagBack) / TennisCourt.half }

// Padel depth is also a fraction of the tennis half court, so ShotGeometry.bagZ works for both sports.
private func onPadelMark(_ metres: Float) -> Float {
    1 - (PadelCourt.half - metres - ShotGeometry.bagBack) / TennisCourt.half
}

private func onPickleballMark(_ metres: Float) -> Float {
    1 - (PickleballCourt.half - metres - ShotGeometry.bagBack) / TennisCourt.half
}

enum Sport: String, Codable, CaseIterable, Sendable {
    // Tennis keys have no prefix.
    case Tennis, Padel, Pickleball

    var label: String { rawValue }
    private var prefix: String { self == .Tennis ? "" : rawValue.lowercased() + "." }
    var firstPreset: String {
        switch self {
        case .Tennis: "D1"
        case .Padel: "P1"
        case .Pickleball: "PB1"
        }
    }

    var machine: MachineModel { self == .Pickleball ? .Y1PB : .Y1 }

    func key(_ name: String) -> String { prefix + name }

    var bagPositions: [BagPosition] {
        switch self {
        case .Tennis: [.BASELINE, .M1, .M2, .M3, .M4, .T]
        case .Padel: [.GLASS, .PADEL_M1, .PADEL_M2, .PADEL_T, .PADEL_SERVICE_LEFT, .PADEL_SERVICE_RIGHT]
        case .Pickleball: [.PICKLEBALL_BASELINE, .PICKLEBALL_M1, .PICKLEBALL_M2, .PICKLEBALL_M3, .PICKLEBALL_KITCHEN]
        }
    }

    var backPosition: BagPosition {
        switch self {
        case .Tennis: .BASELINE
        case .Padel: .GLASS
        case .Pickleball: .PICKLEBALL_BASELINE
        }
    }

    /// Nil means the tennis baseline.
    var newDrillBag: BagPosition? { self == .Tennis ? nil : backPosition }
}

/// Saved by case name, as the Android app saves its enum names.
enum BagPosition: String, Codable, CaseIterable, Sendable {
    case BASELINE, T, CLOSE, M1, M2, M3, M4, GLASS, PADEL_M1, PADEL_M2, PADEL_T, PADEL_LEFT, PADEL_RIGHT

    case PADEL_SERVICE_LEFT, PADEL_SERVICE_RIGHT
    case PICKLEBALL_BASELINE, PICKLEBALL_M1, PICKLEBALL_M2, PICKLEBALL_M3, PICKLEBALL_KITCHEN

    var label: String {
        switch self {
        case .BASELINE, .PICKLEBALL_BASELINE: "B"
        case .T, .PADEL_T: "On the T"
        case .CLOSE: "At the net"
        case .M1, .PADEL_M1, .PICKLEBALL_M1: "1 meter"
        case .M2, .PADEL_M2, .PICKLEBALL_M2: "2 meters"
        case .M3, .PICKLEBALL_M3: "3 meters"
        case .M4: "4 meters"
        case .GLASS: "Glass"
        case .PADEL_LEFT: "Left corner"
        case .PADEL_RIGHT: "Right corner"
        case .PADEL_SERVICE_LEFT: "Service line left"
        case .PADEL_SERVICE_RIGHT: "Service line right"
        case .PICKLEBALL_KITCHEN: "Kitchen line"
        }
    }

    var description: String {
        switch self {
        case .BASELINE, .PICKLEBALL_BASELINE: "Baseline"
        case .GLASS: "Back glass"
        default: label
        }
    }

    var depth: Float {
        switch self {
        case .BASELINE: onMark(0)
        case .T: onMark(TennisCourt.half - TennisCourt.service)
        case .CLOSE: 1.12
        case .M1: onMark(1)
        case .M2: onMark(2)
        case .M3: onMark(3)
        case .M4: onMark(4)
        case .GLASS, .PADEL_LEFT, .PADEL_RIGHT: onPadelMark(0)
        case .PADEL_M1: onPadelMark(1)
        case .PADEL_M2: onPadelMark(2)
        case .PADEL_T, .PADEL_SERVICE_LEFT, .PADEL_SERVICE_RIGHT: onPadelMark(PadelCourt.half - PadelCourt.service)
        case .PICKLEBALL_BASELINE: onPickleballMark(0)
        case .PICKLEBALL_M1: onPickleballMark(1)
        case .PICKLEBALL_M2: onPickleballMark(2)
        case .PICKLEBALL_M3: onPickleballMark(3)
        case .PICKLEBALL_KITCHEN: onPickleballMark(PickleballCourt.half - PickleballCourt.kitchen)
        }
    }

    var sport: Sport {
        switch self {
        case .GLASS, .PADEL_M1, .PADEL_M2, .PADEL_T, .PADEL_LEFT, .PADEL_RIGHT, .PADEL_SERVICE_LEFT, .PADEL_SERVICE_RIGHT: .Padel
        case .PICKLEBALL_BASELINE, .PICKLEBALL_M1, .PICKLEBALL_M2, .PICKLEBALL_M3, .PICKLEBALL_KITCHEN: .Pickleball
        default: .Tennis
        }
    }

    var x: Float {
        switch self {
        case .PADEL_LEFT: -PadelCourt.cornerX
        case .PADEL_RIGHT: PadelCourt.cornerX
        case .PADEL_SERVICE_LEFT: -PadelCourt.serviceSideX
        case .PADEL_SERVICE_RIGHT: PadelCourt.serviceSideX
        default: 0
        }
    }

    var name: String { rawValue }
    var shortName: String { description }
}

struct CustomBagPosition: Codable, Hashable, Sendable, Copyable {
    var id: String = newId()
    var name: String
    /// Metres; negative is the player's left.
    var x: Float = 0
    /// Metres from the baseline or the back glass.
    var fromBack: Float = 0
    /// 0° faces the net; positive turns right.
    var angleDeg: Int = 0
    var sport: Sport = .Tennis

    init(id: String = newId(), name: String, x: Float = 0, fromBack: Float = 0, angleDeg: Int = 0, sport: Sport = .Tennis) {
        self.id = id; self.name = name; self.x = x; self.fromBack = fromBack; self.angleDeg = angleDeg; self.sport = sport
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.value(.id, or: newId())
        name = try c.decode(String.self, forKey: .name)
        x = try c.value(.x, or: 0)
        fromBack = try c.value(.fromBack, or: 0)
        angleDeg = try c.value(.angleDeg, or: 0)
        sport = try c.value(.sport, or: .Tennis)
    }
}

func customBagMaxX(_ sport: Sport) -> Float { sport == .Pickleball ? 4 : 5 }

func customBagMaxDepth(_ sport: Sport) -> Float {
    switch sport {
    case .Tennis: 11
    case .Padel: 10
    case .Pickleball: 6
    }
}
