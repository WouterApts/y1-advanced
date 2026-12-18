/// A training: drills in playing order. `cover` is a Cover key. Nil shows the court.
struct Training: Codable, Hashable, Sendable, Copyable, Identifiable {
    var name: String
    var id: String = newId()
    var entries: [TrainingEntry] = []
    var cover: String? = nil

    init(_ name: String, id: String = newId(), entries: [TrainingEntry] = [], cover: String? = nil) {
        self.name = name; self.id = id; self.entries = entries; self.cover = cover
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = try c.decode(String.self, forKey: .name)
        id = try c.value(.id, or: newId())
        entries = try c.value(.entries, or: [])
        cover = try c.decodeIfPresent(String.self, forKey: .cover)
    }


    func move(from: Int, to: Int) -> Training {
        guard entries.indices.contains(from), entries.indices.contains(to), from != to else { return self }
        return with { $0.entries = entries.moving(from: from, to: to) }
    }
}

/// Each entry has its own id, so the same drill can appear twice. A nil `balls` runs until the user pauses.
struct TrainingEntry: Codable, Hashable, Sendable, Copyable, Identifiable {
    var drillId: String
    var id: String = newId()
    var balls: Int? = nil

    init(drillId: String, id: String = newId(), balls: Int? = nil) {
        self.drillId = drillId; self.id = id; self.balls = balls
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        drillId = try c.decode(String.self, forKey: .drillId)
        id = try c.value(.id, or: newId())
        balls = try c.decodeIfPresent(Int.self, forKey: .balls)
    }

}

/// Exactly one of `drill` and `preset` is set.
struct TrainingItem: Hashable, Sendable, Identifiable {
    let entry: TrainingEntry
    let drill: Drill?
    let preset: Preset?

    var id: String { entry.id }
    var name: String { drill.map { $0.name.ifBlank("Untitled drill") } ?? preset?.name ?? "" }
    var type: DrillType { drill?.type ?? preset?.drill?.type ?? .Custom }
    var placement: BagPosition { drill?.placement ?? preset?.placement ?? .BASELINE }
    var customBag: CustomBagPosition? { (drill ?? preset?.drill)?.customBag }
    var bagKey: String { customBag.map { "custom:\($0.id)" } ?? "builtin:\(placement.name)" }
    var ballLimit: Int? { entry.balls }
    var bagName: String { customBag?.name ?? placement.shortName }
    var tags: [String] { drill?.tags ?? preset.map { $0.drill?.tags ?? BuiltInTags.of($0.id) } ?? [] }
    var cardDrill: Drill { drill ?? preset!.cardDrill() }
}

struct TagCount: Hashable, Sendable {
    let tag: String
    let count: Int
}

/// A drill in the training twice counts twice. Tags that differ only in case count as one, spelled as first seen.
func rankTags(_ items: [TrainingItem]) -> [TagCount] {
    var spelling: [String: String] = [:]
    var order: [String] = []
    var counts: [String: Int] = [:]
    for item in items {
        for tag in item.tags.map(\.trimmed).filter({ !$0.isEmpty }).distinct(by: { $0.lowercased() }) {
            let key = tag.lowercased()
            if spelling[key] == nil { spelling[key] = tag; order.append(key) }
            counts[key, default: 0] += 1
        }
    }
    return order.map { TagCount(tag: spelling[$0]!, count: counts[$0]!) }
        .stableSorted { ($1.count, $0.tag.lowercased()) < ($0.count, $1.tag.lowercased()) }
}

/// Neo's built-in drills have no tags, so these are theirs.
enum BuiltInTags {
    private static let tags: [String: [String]] = [
        "D1": ["Feed"],
        "mini-tennis": ["Groundstroke"],
        "D2": ["Groundstroke"],
        "D4": ["Net", "Volley"],
        "D5": ["Net", "Overhead"],
        "D6": ["Groundstroke", "Lob"],
        "P1": ["Defense", "Glass"],
        "P2": ["Net", "Volley"],
        "P3": ["Overhead", "Smash"],
        "P4": ["Bandeja", "Forehand", "Overhead"],
        "P5": ["Backhand", "Defense", "Glass"],
        "P6": ["Defense", "Forehand", "Glass"],
        "PB1": ["Groundstroke"],
        "PB2": ["Return"],
        "PB3": ["Kitchen", "Dink"],
        "PB4": ["Drop"],
        "PB5": ["Overhead"],
        "PB6": ["Drop"],
    ]

    static func of(_ presetId: String) -> [String] { tags[presetId] ?? [] }
}

struct SessionTraining: Hashable, Sendable {
    let name: String
    let index: Int
    let size: Int
    let next: TrainingItem?
    let nextMovesBag: Bool
    var done: Set<Int> = []
    var previous: TrainingItem? = nil
}

enum BuiltInTrainings {
    private static func training(_ id: String, _ name: String, _ cover: CoverArt?, _ presets: String...) -> Training {
        Training(name, id: "training-\(id)",
                 entries: presets.enumerated().map { TrainingEntry(drillId: $0.element, id: "training-\(id)-\($0.offset)") },
                 cover: cover?.key)
    }

    private static let tennis: [Training] = [
        training("basics", "Basics", nil, "D1", "D2", "D4", "D5", "D6").inserting(at: 1, preset: "mini-tennis"),
        training("advanced", "Advanced", .ForehandMan, "adv-touch-switch", "adv-baseline-depth", "adv-inside-out",
                 "adv-wrong-foot", "adv-four-texture", "adv-approach-fh", "adv-approach-bh", "adv-ambush",
                 "adv-volley-mix", "adv-match-chaos"),
    ]
    private static let padel: [Training] = [
        training("padel-basics", "Basics", nil, "P1", "P2", "P3", "P4", "P5", "P6"),
        training("padel-advanced", "Advanced", .PadelLungeMan, "padel-adv-bandeja", "padel-adv-vibora-smash",
                 "padel-adv-double-glass", "padel-adv-net-hold", "padel-adv-fh-return", "padel-adv-bh-return"),
    ]
    private static let pickleball: [Training] = [
        training("pickleball-basics", "Basics", nil, "PB1", "PB2", "PB3", "PB4", "PB5", "PB6"),
        training("pickleball-advanced", "Advanced", .PickleballForehandWoman, "pb-adv-drop-ladder", "pb-adv-shake-bake",
                 "pb-adv-dink-lob", "pb-adv-hands-battle", "pb-adv-transition"),
    ]

    static func forSport(_ sport: Sport) -> [Training] {
        switch sport {
        case .Tennis: tennis
        case .Padel: padel
        case .Pickleball: pickleball
        }
    }
}

private extension Training {
    // The other entries keep their ids, so a training being played keeps its place.
    func inserting(at: Int, preset: String) -> Training {
        with { $0.entries.insert(TrainingEntry(drillId: preset, id: "\(id)-\(preset)"), at: at) }
    }
}
