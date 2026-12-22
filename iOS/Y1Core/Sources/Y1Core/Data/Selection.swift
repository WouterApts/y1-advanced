struct TargetPreview: Hashable, Sendable {
    let target: Int
    var count: Int = 1
}

struct Selection: Hashable, Sendable, Copyable {
    var kind: String
    var name: String
    var placement: BagPosition
    var customBag: CustomBagPosition? = nil
    var targets: [TargetPreview] = []
    var randomized: Bool = false
    var tags: [String] = []
    var note: String? = nil
    var stats: [Detail] = []
    var isSavedDrill: Bool = false
    var training: TrainingContext? = nil
    var balls: Int? = nil
    /// What it was made from, for the court chart.
    var drill: Drill? = nil
    var preset: Preset? = nil

    var sport: Sport { customBag?.sport ?? placement.sport }
    var label: String? { kind != name ? kind : nil }

    /// A quick shot's mode, which its tags show first. Nil for a drill with targets.
    var runMode: RunMode? {
        guard targets.isEmpty, !randomized else { return nil }
        let shot = drill?.shot ?? (preset?.shots.count == 1 ? preset?.shots.first : nil)
        return shot?.runMode
    }
}

struct TrainingContext: Hashable, Sendable {
    let name: String
    let size: Int
    let current: Int?
}

func trainingSelection(_ training: Training, _ items: [TrainingItem], _ current: Int?) -> Selection {
    let reached = current.flatMap { items.indices.contains($0) ? $0 : nil }
    let at = items.at(reached ?? 0)
    let summary = TrainingContext(name: training.name, size: items.count, current: reached)
    if let at, let drill = selectionOf(at.drill, at.preset)?.with({ $0.balls = at.ballLimit }) {
        return drill.with { $0.training = summary }
    }
    return Selection(kind: "Training", name: training.name, placement: .BASELINE, training: summary)
}

/// `feeds` overrides each visit's Feed.
func selectionOf(_ drill: Drill?, _ preset: Preset?, feeds: [Int]? = nil) -> Selection? {
    if let builtIn = preset?.drill, let preset {
        return selectionOf(drill ?? builtIn, nil, feeds: feeds)?.with {
            $0.kind = "Built-in · \(preset.category)"
            $0.isSavedDrill = false
            $0.preset = preset
        }
    }
    func adjusted(_ shots: [BasicShot]) -> [BasicShot] {
        shots.enumerated().map { i, shot in feeds?.at(i).map { feed in shot.with { $0.feed = feed } } ?? shot }
    }
    if let drill, let graph = drill.graph {
        return Selection(kind: "Dynamic drill", name: drill.name, placement: drill.placement, customBag: drill.customBag,
                         targets: cardTargets(drill), randomized: true, tags: drill.tags,
                         stats: shotStats(graph.playableTargets.map { BasicShot(speed: $0.speed, angle: $0.angle, spin: $0.spin, feed: $0.feed) }),
                         isSavedDrill: true, drill: drill)
    }
    if let drill, let shot = drill.shot {
        let custom = drill.id == CUSTOM_ID
        return Selection(kind: custom ? "Quick Shot" : "Saved drill · Quick Shot", name: custom ? "Quick Shot" : drill.name,
                         placement: drill.placement, customBag: drill.customBag, tags: drill.tags,
                         note: shot.recoveryCheck ? "Recovery Check" : nil,
                         stats: shotStats(adjusted(drill.shots)), isSavedDrill: !custom, drill: drill)
    }
    if let drill {
        return Selection(kind: "Saved drill", name: drill.name.ifBlank("Untitled drill"), placement: drill.placement,
                         customBag: drill.customBag, targets: drill.steps.map { TargetPreview(target: $0.target, count: $0.count.clamped(to: ProgramLevels.count)) },
                         tags: drill.tags, stats: shotStats(adjusted(drill.shots)), isSavedDrill: true, drill: drill)
    }
    if let preset {
        return Selection(kind: "Built-in · \(preset.category)", name: preset.name, placement: preset.placement,
                         tags: BuiltInTags.of(preset.id), stats: shotStats(adjusted(preset.shots)), preset: preset)
    }
    return nil
}

/// Hair space and word joiner keep the unit tight against the number without wrapping.
let SecondsUnit = "\u{200A}\u{2060}s"

/// Each setting as a range over `shots`. Single shots also show their aim.
func shotStats(_ shots: [BasicShot]) -> [Detail] {
    if shots.isEmpty { return [] }
    var out = [Detail("Speed", span(shots.map(\.speed)))]
    if shots.count == 1 { out.append(aimStat(shots[0])) }
    out.append(Detail("Angle", span(shots.map(\.angle), unit: "°")))
    out.append(Detail("Spin", span(shots.map(\.spin))))
    out.append(Detail("Feed", span(shots.map(\.feed))))
    return out
}

private func aimStat(_ shot: BasicShot) -> Detail {
    switch shot.runMode {
    case .NORMAL: Detail("Aim", degrees(shot.aim))
    case .SWEEP: Detail("Aim", "±10°")
    default: Detail("Aim", "±" + degrees(shot.width))
    }
}

private func degrees(_ value: Float) -> String {
    let size = abs(value)
    let text = size.truncatingRemainder(dividingBy: 1) == 0 ? "\(Int(size))" : "\(size)"
    return (value < 0 ? "−" : "") + text + "°"
}

func span(_ values: [Int], unit: String = "") -> String {
    func text(_ v: Int) -> String { (v < 0 ? "−\(-v)" : "\(v)") + unit }
    let low = values.min()!
    let high = values.max()!
    if low == high { return text(low) }
    if low < 0 { return "\(text(low)) to \(text(high))" }
    return "\(text(low))–\(text(high))"
}

func cardTargets(_ drill: Drill) -> [TargetPreview] {
    if let targets = drill.graph?.playableTargets {
        return targets.distinct(by: \.target).stableSorted { $0.target < $1.target }
            .map { TargetPreview(target: $0.target, count: $0.count) }
    }
    return drill.steps.map { TargetPreview(target: $0.target, count: $0.count) }
}
