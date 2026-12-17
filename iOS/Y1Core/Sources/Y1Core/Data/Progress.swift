import Foundation

struct TrainingPlace: Hashable, Sendable {
    let current: Int
    let done: Set<Int>
}

struct DrillProgress: Codable, Hashable, Sendable, Copyable {
    var entryId: String
    var balls: Int = 0
    var ms: Int = 0

    init(entryId: String, balls: Int = 0, ms: Int = 0) { self.entryId = entryId; self.balls = balls; self.ms = ms }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        entryId = try c.decode(String.self, forKey: .entryId)
        balls = try c.value(.balls, or: 0)
        ms = try c.value(.ms, or: 0)
    }
}

/// The training being played: its place, and what each drill fed.
struct Outing: Codable, Hashable, Sendable, Copyable {
    var trainingId: String
    var entryId: String? = nil
    var drills: [DrillProgress] = []
    var startedAt: Int
    var updatedAt: Int

    static let Lapse = 12 * 60 * 60 * 1000

    init(trainingId: String, entryId: String? = nil, drills: [DrillProgress] = [], startedAt: Int, updatedAt: Int? = nil) {
        self.trainingId = trainingId; self.entryId = entryId; self.drills = drills; self.startedAt = startedAt
        self.updatedAt = updatedAt ?? startedAt
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        trainingId = try c.decode(String.self, forKey: .trainingId)
        entryId = try c.decodeIfPresent(String.self, forKey: .entryId)
        drills = try c.value(.drills, or: [])
        startedAt = try c.decode(Int.self, forKey: .startedAt)
        updatedAt = try c.value(.updatedAt, or: startedAt)
    }


    var balls: Int { drills.reduce(0) { $0 + $1.balls } }
    var ms: Int { drills.reduce(0) { $0 + $1.ms } }
    var played: Set<String> { Set(drills.filter { $0.balls > 0 }.map(\.entryId)) }

    func add(_ entry: String, balls: Int, ms: Int, now: Int) -> Outing {
        if balls <= 0 && ms <= 0 { return self }
        let before = drills.first { $0.entryId == entry } ?? DrillProgress(entryId: entry)
        let after = before.with { $0.balls = before.balls + balls.atLeast(0); $0.ms = before.ms + ms.atLeast(0) }
        let next = drills.contains { $0.entryId == entry } ? drills.map { $0.entryId == entry ? after : $0 } : drills + [after]
        return with { $0.drills = next; $0.updatedAt = balls > 0 ? now : updatedAt }
    }

    func lapsed(_ now: Int) -> Bool { now - updatedAt > Self.Lapse }

    func placeIn(_ items: [TrainingItem]) -> TrainingPlace? {
        if items.isEmpty { return nil }
        let at = (items.firstIndex { $0.entry.id == entryId } ?? -1).atLeast(0)
        let playedIds = played
        return TrainingPlace(current: at, done: Set(items.indices.filter { $0 != at && playedIds.contains(items[$0].entry.id) }))
    }

    func record(_ training: Training?, _ items: [TrainingItem], endedAt: Int) -> SessionRecord? {
        if balls <= 0 { return nil }
        let playedIds = played
        let playedItems = items.filter { playedIds.contains($0.entry.id) }
        // Copy the names now, because a drill can be renamed or deleted later.
        let drillsPlayed = drills.filter { $0.balls > 0 }.map { progress in
            RecordDrill(name: items.first { $0.entry.id == progress.entryId }?.name ?? "Drill", balls: progress.balls, ms: progress.ms)
        }
        return SessionRecord(name: training?.name ?? "Training", startedAt: startedAt, endedAt: endedAt, balls: balls, ms: ms,
                             tags: rankTags(playedItems).map(\.tag), training: true, drillsPlayed: playedItems.count,
                             drillCount: items.count, cover: training?.cover, sourceId: trainingId, drills: drillsPlayed)
    }
}

/// `added` marks a drill played on its own and later added to a completed training. It keeps its own times.
struct RecordDrill: Codable, Hashable, Sendable {
    var name: String
    var balls: Int
    var ms: Int
    var added: Bool = false
    var startedAt: Int = 0
    var endedAt: Int = 0

    init(name: String, balls: Int, ms: Int, added: Bool = false, startedAt: Int = 0, endedAt: Int = 0) {
        self.name = name; self.balls = balls; self.ms = ms; self.added = added; self.startedAt = startedAt; self.endedAt = endedAt
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = try c.decode(String.self, forKey: .name)
        balls = try c.decode(Int.self, forKey: .balls)
        ms = try c.decode(Int.self, forKey: .ms)
        added = try c.value(.added, or: false)
        startedAt = try c.value(.startedAt, or: 0)
        endedAt = try c.value(.endedAt, or: 0)
    }
}

/// `ms` is the play time, while the Y1 fed.
struct SessionRecord: Codable, Hashable, Sendable, Copyable, Identifiable {
    var name: String
    var startedAt: Int
    var endedAt: Int
    var balls: Int
    var ms: Int
    var tags: [String] = []
    var training: Bool = true
    var drillsPlayed: Int = 0
    var drillCount: Int = 0
    var cover: String? = nil
    var sourceId: String? = nil
    var id: String = newId()
    var drills: [RecordDrill] = []

    init(name: String, startedAt: Int, endedAt: Int, balls: Int, ms: Int, tags: [String] = [], training: Bool = true,
         drillsPlayed: Int = 0, drillCount: Int = 0, cover: String? = nil, sourceId: String? = nil, id: String = newId(),
         drills: [RecordDrill] = []) {
        self.name = name; self.startedAt = startedAt; self.endedAt = endedAt; self.balls = balls; self.ms = ms
        self.tags = tags; self.training = training; self.drillsPlayed = drillsPlayed; self.drillCount = drillCount
        self.cover = cover; self.sourceId = sourceId; self.id = id; self.drills = drills
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = try c.decode(String.self, forKey: .name)
        startedAt = try c.decode(Int.self, forKey: .startedAt)
        endedAt = try c.decode(Int.self, forKey: .endedAt)
        balls = try c.decode(Int.self, forKey: .balls)
        ms = try c.decode(Int.self, forKey: .ms)
        tags = try c.value(.tags, or: [])
        training = try c.value(.training, or: true)
        drillsPlayed = try c.value(.drillsPlayed, or: 0)
        drillCount = try c.value(.drillCount, or: 0)
        cover = try c.decodeIfPresent(String.self, forKey: .cover)
        sourceId = try c.decodeIfPresent(String.self, forKey: .sourceId)
        id = try c.value(.id, or: newId())
        drills = try c.value(.drills, or: [])
    }


    var totalMs: Int {
        let spans = ([(startedAt, endedAt)] + drills.filter(\.added).map { ($0.startedAt, $0.endedAt) })
            .filter { $0.1 > $0.0 }.stableSorted { $0.0 < $1.0 }
        var total = 0
        var reach = Int.min
        for (from, to) in spans {
            let start = max(from, reach)
            if to > start { total += to - start }
            reach = max(reach, to)
        }
        return max(total, ms)
    }

    func adding(_ drill: SessionRecord) -> SessionRecord {
        with {
            $0.balls = balls + drill.balls
            $0.ms = ms + drill.ms
            $0.tags = (tags + drill.tags).distinct { $0.lowercased() }
            $0.drills = drills + [RecordDrill(name: drill.name, balls: drill.balls, ms: drill.ms, added: true,
                                              startedAt: drill.startedAt, endedAt: drill.endedAt)]
        }
    }

    var complete: Bool { training && drillsPlayed >= drillCount }
    var status: String {
        if !training { return "Drill played" }
        return complete ? "Training complete" : "Training ended"
    }
}

struct HistoryTotals: Hashable, Sendable {
    let ms: Int
    let totalMs: Int
    let balls: Int
    let sessions: Int
}

/// A calendar day, standing in for Java's LocalDate.
struct Day: Hashable, Comparable, Sendable {
    let year: Int, month: Int, day: Int

    static func < (a: Day, b: Day) -> Bool { (a.year, a.month, a.day) < (b.year, b.month, b.day) }

    init(year: Int, month: Int, day: Int) { self.year = year; self.month = month; self.day = day }

    init(epochMillis: Int, calendar: Calendar = .current) {
        let parts = calendar.dateComponents([.year, .month, .day], from: Date(timeIntervalSince1970: Double(epochMillis) / 1000))
        self.init(year: parts.year!, month: parts.month!, day: parts.day!)
    }

    func date(_ calendar: Calendar = .current, hour: Int = 0, minute: Int = 0) -> Date {
        calendar.date(from: DateComponents(year: year, month: month, day: day, hour: hour, minute: minute))!
    }

    func adding(days: Int, _ calendar: Calendar = .current) -> Day {
        let moved = calendar.date(byAdding: .day, value: days, to: date(calendar, hour: 12))!
        return Day(epochMillis: Int(moved.timeIntervalSince1970 * 1000), calendar: calendar)
    }

    /// Days since 1970-01-01, as LocalDate.toEpochDay().
    var epochDay: Int {
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = TimeZone(identifier: "UTC")!
        return Int(date(utc).timeIntervalSince1970 / 86_400)
    }

    static func today(_ calendar: Calendar = .current) -> Day { Day(epochMillis: epochMillis(), calendar: calendar) }
}

extension Array where Element == SessionRecord {
    func totals() -> HistoryTotals {
        HistoryTotals(ms: reduce(0) { $0 + $1.ms }, totalMs: reduce(0) { $0 + $1.totalMs },
                      balls: reduce(0) { $0 + $1.balls }, sessions: count)
    }

    func trainingsFor(_ drill: SessionRecord, calendar: Calendar = .current) -> [SessionRecord] {
        if drill.training { return [] }
        let day = drill.day(calendar)
        let before = day.adding(days: -1, calendar)
        return filter { $0.training && (before...day).contains($0.day(calendar)) }
            .stableSorted { $0.startedAt > $1.startedAt }
    }

    func trainingsForAll(_ drills: [SessionRecord], calendar: Calendar = .current) -> [SessionRecord] {
        if drills.isEmpty || drills.contains(where: \.training) { return [] }
        let ids = drills.map { Set(trainingsFor($0, calendar: calendar).map(\.id)) }.reduce { $0.intersection($1) } ?? []
        return filter { ids.contains($0.id) }.stableSorted { $0.startedAt > $1.startedAt }
    }

    func addingDrills<C: Collection<String>>(_ drillIds: C, trainingId: String) -> [SessionRecord] {
        guard let training = first(where: { $0.id == trainingId && $0.training }) else { return self }
        let drills = filter { drillIds.contains($0.id) && !$0.training }.stableSorted { $0.startedAt < $1.startedAt }
        if drills.isEmpty { return self }
        let joined = drills.reduce(training) { $0.adding($1) }
        let moved = Set(drills.map(\.id))
        return compactMap { moved.contains($0.id) ? nil : ($0.id == trainingId ? joined : $0) }
    }

    func ballsOverTime(calendar: Calendar = .current) -> [BallsPoint] {
        let byDay = Dictionary(grouping: self) { $0.day(calendar) }
        var total = 0
        return byDay.keys.sorted().map { day in
            total += byDay[day]!.reduce(0) { $0 + $1.balls }
            return BallsPoint(day: day, total: total)
        }
    }
}

extension Sequence {
    func reduce(_ next: (Element, Element) -> Element) -> Element? {
        var iterator = makeIterator()
        guard var result = iterator.next() else { return nil }
        while let value = iterator.next() { result = next(result, value) }
        return result
    }
}

extension SessionRecord {
    func day(_ calendar: Calendar = .current) -> Day { Day(epochMillis: startedAt, calendar: calendar) }
}

struct BallsPoint: Hashable, Sendable {
    let day: Day
    let total: Int
}

func ballTicks(_ max: Int) -> [Int] {
    if max <= 0 { return [0] }
    let rough = Double(max) / 3.0
    let magnitude = Int(pow(10.0, floor(log10(rough)))).atLeast(1)
    // Use 2.5 only where the step stays a whole number.
    let factors: [Double] = magnitude >= 10 ? [1, 2, 2.5, 5, 10] : [1, 2, 5, 10]
    let step = Int(factors.first { $0 * Double(magnitude) >= rough }! * Double(magnitude))
    let top = (max + step - 1) / step * step
    return Array(stride(from: 0, through: top, by: step))
}

func durationText(_ ms: Int) -> String {
    let minutes = ms / 60_000
    return minutes >= 60 ? "\(minutes / 60) h \(minutes % 60) min" : "\(minutes) min"
}

private let dayFormat: DateFormatter = {
    let format = DateFormatter()
    format.dateFormat = "EEEE d MMMM · HH:mm"
    return format
}()

func dayText(_ at: Int) -> String { dayFormat.string(from: Date(timeIntervalSince1970: Double(at) / 1000)) }
