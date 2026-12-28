import Foundation

/// Invented sessions for trying the history in debug builds. They stay the same during a day. Their drills point at
/// the built-ins, so summaries show their previews.
func sampleSessions(_ presets: [Preset], _ trainings: [Training], today: Day = .today(),
                    calendar: Calendar = .current) -> [SessionRecord] {
    if presets.isEmpty || trainings.isEmpty { return [] }
    var random = KotlinRandom(seed: today.epochDay)
    let named = Dictionary(presets.map { ($0.id, $0) }, uniquingKeysWith: { _, last in last })
    var sessions: [SessionRecord] = []
    func startOf(_ day: Day, _ hour: Int, _ minute: Int) -> Int {
        Int(day.date(calendar, hour: hour, minute: minute).timeIntervalSince1970 * 1000)
    }
    func playOf(_ balls: Int) -> Int { balls * random.nextLong(from: 2_500, until: 3_500) }
    let snapshots = named.compactMapValues { DrillSnapshot(drill: $0.cardDrill(), seed: 0).pack() }
    func versions(_ id: String, _ balls: Int, _ ms: Int) -> [PlayedVersion] {
        snapshots[id].map { [PlayedVersion(snapshot: $0, balls: balls, ms: ms)] } ?? []
    }
    func soloDrill(_ id: String, _ at: Int, changeFeed: Bool = false) -> SessionRecord {
        let preset = named[id] ?? presets[0]
        let balls = random.nextInt(from: 45, until: 130)
        let ms = playOf(balls)
        var played = versions(id, balls, ms)
        var source = preset.cardDrill()
        if changeFeed, let feed = source.shot?.feed {
            source.shot?.feed = feed > 2 ? feed - 2 : feed + 2
            if let second = DrillSnapshot(drill: source, seed: 0).pack() {
                played = versions(id, balls / 2, ms / 2) +
                    [PlayedVersion(snapshot: second, balls: balls - balls / 2, ms: ms - ms / 2)]
            }
        }
        return SessionRecord(name: preset.name, startedAt: at, endedAt: at + ms + random.nextLong(from: 60_000, until: 240_000),
                             balls: balls, ms: ms, tags: BuiltInTags.of(preset.id), training: false, sourceId: preset.id,
                             id: "sample-drill-\(at)", versions: played)
    }
    for (i, ago) in sampleDays.enumerated() {
        let day = today.adding(days: -ago, calendar)
        let training = trainings[i % trainings.count]
        let hour = [9, 10, 17, 18, 19][random.nextInt(5)]
        let start = startOf(day, hour, random.nextInt(4) * 15)
        let played = i % 4 == 3 ? (training.entries.count / 2).atLeast(1) : training.entries.count
        var at = start
        let drills: [(RecordDrill, String)] = training.entries.prefix(played).map { entry in
            let balls = random.nextInt(from: 40, until: 140)
            let ms = playOf(balls)
            let name = named[entry.drillId]?.name ?? "Drill"
            at += ms + random.nextLong(from: 45_000, until: 150_000)
            return (RecordDrill(name: name, balls: balls, ms: ms, versions: versions(entry.drillId, balls, ms)), entry.drillId)
        }
        sessions.append(SessionRecord(name: training.name, startedAt: start, endedAt: at,
                                      balls: drills.reduce(0) { $0 + $1.0.balls }, ms: drills.reduce(0) { $0 + $1.0.ms },
                                      tags: drills.flatMap { BuiltInTags.of($0.1) }.distinct { $0.lowercased() },
                                      drillsPlayed: played, drillCount: training.entries.count, cover: training.cover,
                                      sourceId: training.id, id: "sample-training-\(start)", drills: drills.map(\.0)))
        if i % 3 == 1 || ago == 0 { sessions.append(soloDrill(presets[i % presets.count].id, at + 600_000)) }
        if ago == 0 { sessions.append(soloDrill(presets[(i + 1) % presets.count].id, at + 1_800_000, changeFeed: true)) }
    }
    return sessions.stableSorted { $0.startedAt > $1.startedAt }
}

private let sampleDays = [41, 39, 36, 34, 31, 29, 27, 24, 22, 20, 17, 15, 13, 10, 8, 6, 3, 1, 0]
