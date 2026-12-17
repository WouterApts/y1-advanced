import Foundation

struct Preset: Hashable, Sendable, Identifiable {
    let id: String
    let name: String
    let category: String
    let details: [Detail]
    let visits: [SessionVisit]
    var placement: BagPosition = .BASELINE
    var shots: [BasicShot] = []
    var drill: Drill? = nil

    var summary: String {
        let shown = details.filter { ["Speed", "Feed", "Angle"].contains($0.name) }
            .map { "\($0.name)\u{00A0}\($0.value)" }.joined(separator: "  ·  ")
        return shown.isEmpty ? (details.last?.value ?? "") : shown
    }
}

/// A label and its value, such as ("Speed", "10").
struct Detail: Hashable, Sendable {
    let name: String
    let value: String
    init(_ name: String, _ value: String) { self.name = name; self.value = value }
}

extension BasicShot {
    var detailList: [Detail] { details().map { Detail($0.0, $0.1) } }
}

/// A built-in that plays a whole drill, such as the Advanced training's.
func builtInPreset(_ drill: Drill, category: String) -> Preset {
    let stats = shotStats(drill.graph?.playableTargets.map { BasicShot(speed: $0.speed, angle: $0.angle, spin: $0.spin, feed: $0.feed) }
        ?? drill.shots)
    let visits = drill.shot.map { [SessionVisit($0.feed)] } ?? drill.steps.map { SessionVisit($0.feed, $0.count) }
    return Preset(id: drill.id, name: drill.name, category: category,
                  details: [Detail("Position", drill.placement.label)] + stats,
                  visits: visits, placement: drill.placement, shots: drill.shot.map { [$0] } ?? [], drill: drill)
}

func padelTestPreset() -> Preset {
    let shot = BasicShot(speed: 11, angle: 25, spin: 0, feed: 3)
    return Preset(id: "P1", name: "Test shot", category: "Test",
                  details: [Detail("Position", BagPosition.GLASS.label)] + shot.detailList,
                  visits: [SessionVisit(shot.feed)], placement: .GLASS, shots: [shot])
}

private struct PresetRow: Decodable {
    struct Shot: Decodable {
        let speed: Int
        let launchAngle: Int
        let spin: Int
        let feed: Int
        let runMode: String?
        let spread: Double?
    }
    let id: String
    let name: String
    let category: String
    let depth: String
    let singleShot: Shot?
}

/// Where the built-in JSON files live: the package's bundle in tests, the app's own bundle in the app.
enum CoreResources {
    static var bundle: Bundle {
        #if SWIFT_PACKAGE
        return Bundle.module
        #else
        return Bundle.main
        #endif
    }

    static func data(_ name: String) throws -> Data {
        guard let url = bundle.url(forResource: name, withExtension: "json") else {
            throw CocoaError(.fileNoSuchFile, userInfo: [NSFilePathErrorKey: "\(name).json"])
        }
        return try Data(contentsOf: url)
    }
}

/// Basics from y1_presets.json and Advanced from y1_advanced_drills.json, which is in the app's own drill format.
func loadTennisPresets() throws -> [Preset] {
    let rows = try JSONDecoder().decode([PresetRow].self, from: CoreResources.data("y1_presets"))
    let basics: [Preset] = try rows.map { r in
        guard let placement = BagPosition(rawValue: r.depth) else { throw CocoaError(.coderInvalidValue) }
        var details = [Detail("Position", placement.label)]
        var visits: [SessionVisit] = []
        var shots: [BasicShot] = []
        if let s = r.singleShot {
            let basic = BasicShot(speed: s.speed, angle: s.launchAngle, spin: s.spin, feed: s.feed,
                                  runMode: s.runMode.flatMap(RunMode.init(rawValue:)) ?? .NORMAL,
                                  spread: s.spread.map { Float($0) })
            details += basic.detailList
            visits.append(SessionVisit(basic.feed))
            shots.append(basic)
            if s.runMode != nil { details.append(Detail("Pattern", basic.runMode.label)) }
        }
        return Preset(id: r.id, name: r.name, category: r.category, details: details, visits: visits,
                      placement: placement, shots: shots)
    }
    let advanced = try JSONDecoder().decode([Drill].self, from: CoreResources.data("y1_advanced_drills"))
        .map { builtInPreset($0, category: "Advanced") }
    return basics + advanced
}

extension Preset {
    func cardDrill() -> Drill {
        if let drill { return drill }
        return Drill(name, id: id, bagPosition: placement, shot: shots.first, tags: BuiltInTags.of(id))
    }
}
