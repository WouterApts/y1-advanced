import Foundation

struct TrainingPlace: Hashable, Sendable {
    let current: Int
    let done: Set<Int>
}

struct DrillProgress: Codable, Hashable, Sendable, Copyable {
    var entryId: String
    var balls: Int = 0
    var ms: Int = 0
    var versions: [PlayedVersion] = []

    init(entryId: String, balls: Int = 0, ms: Int = 0) { self.entryId = entryId; self.balls = balls; self.ms = ms }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        entryId = try c.decode(String.self, forKey: .entryId)
        balls = try c.value(.balls, or: 0)
        ms = try c.value(.ms, or: 0)
        versions = try c.value(.versions, or: [])
    }
}

/// The training being played: its place, and what each drill fed.
struct Outing: Codable, Hashable, Sendable, Copyable {
    var trainingId: String
    var entryId: String? = nil
    var drills: [DrillProgress] = []
    var startedAt: Int
    var updatedAt: Int
    var spans: [SessionSpan] = []
    var newSpan = false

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
        spans = try c.value(.spans, or: [])
        newSpan = try c.value(.newSpan, or: false)
    }


    var balls: Int { drills.reduce(0) { $0 + $1.balls } }
    var ms: Int { drills.reduce(0) { $0 + $1.ms } }
    var played: Set<String> { Set(drills.filter { $0.balls > 0 }.map(\.entryId)) }

    func add(_ entry: String, balls: Int, ms: Int, now: Int, snapshot: Data? = nil) -> Outing {
        if balls <= 0 && ms <= 0 { return self }
        var row = drills.first { $0.entryId == entry } ?? DrillProgress(entryId: entry)
        if let snapshot {
            if let i = row.versions.indices.last, balls == 0 || row.versions[i].snapshot == snapshot {
                row.versions[i].balls += max(0, balls)
                row.versions[i].ms += max(0, ms)
            } else if balls > 0 {
                row.versions.append(PlayedVersion(snapshot: snapshot, balls: balls, ms: max(0, ms) + (row.balls == 0 ? row.ms : 0)))
            }
        }
        row.balls += max(0, balls)
        row.ms += max(0, ms)
        return with { result in
            if let i = drills.firstIndex(where: { $0.entryId == entry }) { result.drills[i] = row }
            else { result.drills.append(row) }
            if balls > 0 { result.updatedAt = now }
            // Versions before 1.2.0 saved no spans. Keep the part they played, and start a new one after the update.
            if spans.isEmpty && self.balls > 0 { result.spans.append(SessionSpan(start: startedAt, end: updatedAt)) }
            if newSpan || spans.isEmpty { result.spans.append(SessionSpan(start: now - ms, end: now)) }
            else { result.spans[spans.count - 1].end = now }
            result.newSpan = false
        }
    }

    func soloRecord() -> SessionRecord? {
        guard balls > 0, let row = drills.first, let snapshot = row.versions.first?.snapshot,
              let source = DrillSnapshot.unpack(snapshot)?.drill, let first = spans.first, let last = spans.last else { return nil }
        return SessionRecord(name: source.name.ifBlank("Untitled drill"), startedAt: first.start, endedAt: last.end,
                             balls: balls, ms: ms, tags: source.tags, training: false, sourceId: source.id, versions: row.versions)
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
        let playedRows = drills.filter { $0.balls > 0 }
        let sources = playedRows.map { progress -> TrainingItem? in
            if let snapshot = progress.versions.first?.snapshot, let drill = DrillSnapshot.unpack(snapshot)?.drill {
                return TrainingItem(entry: TrainingEntry(drillId: drill.id, id: progress.entryId), drill: drill, preset: nil)
            }
            return items.first { $0.entry.id == progress.entryId }
        }
        let rows = zip(playedRows, sources).map { row, source in
            RecordDrill(name: source?.name ?? "Drill", balls: row.balls, ms: row.ms, versions: row.versions)
        }
        let removed = played.subtracting(items.map { $0.entry.id }).count
        return SessionRecord(name: training?.name ?? "Training", startedAt: spans.first?.start ?? startedAt,
                             endedAt: spans.last?.end ?? endedAt, balls: balls, ms: ms,
                             tags: rankTags(sources.compactMap { $0 }).map(\.tag), training: true, drillsPlayed: played.count,
                             drillCount: items.count + removed, cover: training?.cover, sourceId: trainingId, drills: rows, spans: spans)
    }
}

/// Only progress already credited to history. Bluetooth state and pending commands never survive a relaunch.
struct SessionProgress: Codable, Hashable, Sendable {
    let ballLimit: Int?
    let balls: Int
    let ms: Int
    let pausedAtLimit: Bool
    let solo: Outing?
    let edited: Drill?
}

/// The live session that was running on a Y1, kept so reopening after closing the app can jump straight back.
struct ActiveSession: Codable, Hashable, Sendable, Copyable {
    var sport: Sport
    var machineAddress: String
    var machineName: String
    var drillId: String? = nil
    var presetId: String? = nil
    var seed: Int = 0
    var inlineDrill: Drill? = nil
    var trainingId: String? = nil
    var entryId: String? = nil
    var updatedAt: Int
    var progress: SessionProgress? = nil

    /// How long after the last report the app still reconnects by itself.
    static let Window = 30 * 60 * 1000

    func expired(_ now: Int) -> Bool { now - updatedAt > Self.Window }

    func matches(id: String?, name: String?) -> Bool {
        if let id { return id == machineAddress }
        return name != nil && name == machineName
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
    var versions: [PlayedVersion] = []

    init(name: String, balls: Int, ms: Int, added: Bool = false, startedAt: Int = 0, endedAt: Int = 0, versions: [PlayedVersion] = []) {
        self.versions = versions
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
        versions = try c.value(.versions, or: [])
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
    var versions: [PlayedVersion] = []
    var spans: [SessionSpan] = []

    init(name: String, startedAt: Int, endedAt: Int, balls: Int, ms: Int, tags: [String] = [], training: Bool = true,
         drillsPlayed: Int = 0, drillCount: Int = 0, cover: String? = nil, sourceId: String? = nil, id: String = newId(),
         drills: [RecordDrill] = [], versions: [PlayedVersion] = [], spans: [SessionSpan] = []) {
        self.versions = versions; self.spans = spans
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
        versions = try c.value(.versions, or: [])
        spans = try c.value(.spans, or: [])
    }


    var totalMs: Int {
        let base = spans.isEmpty ? [(startedAt, endedAt)] : spans.map { ($0.start, $0.end) }
        let intervals = (base + drills.filter(\.added).map { ($0.startedAt, $0.endedAt) })
            .filter { $0.1 > $0.0 }.stableSorted { $0.0 < $1.0 }
        var total = 0
        var reach = Int.min
        for (from, to) in intervals {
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
                                              startedAt: drill.startedAt, endedAt: drill.endedAt, versions: drill.versions)]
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

    func adding(months: Int, _ calendar: Calendar = .current) -> Day {
        let moved = calendar.date(byAdding: .month, value: months, to: date(calendar, hour: 12))!
        return Day(epochMillis: Int(moved.timeIntervalSince1970 * 1000), calendar: calendar)
    }

    func adding(years: Int, _ calendar: Calendar = .current) -> Day {
        let moved = calendar.date(byAdding: .year, value: years, to: date(calendar, hour: 12))!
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

    func inRange(_ range: HistoryRange, today: Day, calendar: Calendar = .current) -> [SessionRecord] {
        guard let start = range.startDay(today: today, calendar: calendar) else { return self }
        return filter { $0.day(calendar) >= start }
    }
}

enum HistoryRange: String, CaseIterable, Hashable, Sendable {
    case week, month, threeMonths, sixMonths, year, twoYears, all

    var label: String {
        switch self {
        case .week: "Last 7 days"
        case .month: "Last 30 days"
        case .threeMonths: "Last 3 months"
        case .sixMonths: "Last 6 months"
        case .year: "Last year"
        case .twoYears: "Last 2 years"
        case .all: "All time"
        }
    }

    /// First calendar day included in this range, or nil for `.all`.
    func startDay(today: Day, calendar: Calendar = .current) -> Day? {
        switch self {
        case .week: today.adding(days: -6, calendar)
        case .month: today.adding(days: -29, calendar)
        case .threeMonths: today.adding(months: -3, calendar)
        case .sixMonths: today.adding(months: -6, calendar)
        case .year: today.adding(years: -1, calendar)
        case .twoYears: today.adding(years: -2, calendar)
        case .all: nil
        }
    }
}

enum DateTickStyle: Hashable, Sendable {
    case dayMonth, month, monthYear, year
}

struct ChartDateTick: Hashable, Sendable {
    let day: Day
    let style: DateTickStyle
}

/// Picks evenly spaced calendar ticks for the chart's X axis from `first` to `last`.
func chartDateTicks(first: Day, last: Day, maxTicks: Int = 5) -> [ChartDateTick] {
    var utc = Calendar(identifier: .gregorian)
    utc.timeZone = TimeZone(identifier: "UTC")!
    let span = last.epochDay - first.epochDay
    let limit = max(maxTicks, 2)
    if span <= 0 { return [ChartDateTick(day: first, style: .dayMonth)] }
    let multiYear = first.year != last.year

    func daySteps(_ step: Int) -> [ChartDateTick] {
        var out: [ChartDateTick] = []
        var d = first
        while d <= last {
            out.append(ChartDateTick(day: d, style: .dayMonth))
            d = d.adding(days: step, utc)
        }
        return out
    }

    func monthSteps(_ step: Int) -> [ChartDateTick] {
        let month = ((first.month - 1) / step) * step + 1
        var d = Day(year: first.year, month: month, day: 1)
        while d < first { d = d.adding(months: step, utc) }
        var out: [ChartDateTick] = []
        while d <= last {
            let style: DateTickStyle = multiYear && (d.month == 1 || out.isEmpty) ? .monthYear : .month
            out.append(ChartDateTick(day: d, style: style))
            d = d.adding(months: step, utc)
        }
        return out
    }

    func yearSteps(_ step: Int) -> [ChartDateTick] {
        var year = first.year
        var d = Day(year: year, month: 1, day: 1)
        while d < first { year += step; d = Day(year: year, month: 1, day: 1) }
        var out: [ChartDateTick] = []
        while d <= last {
            out.append(ChartDateTick(day: d, style: .year))
            year += step
            d = Day(year: year, month: 1, day: 1)
        }
        return out
    }

    let candidates: [[ChartDateTick]]
    if span <= 60 { candidates = [daySteps(1), daySteps(2), daySteps(7), daySteps(14)] }
    else if span <= 210 { candidates = [daySteps(14), monthSteps(1), monthSteps(2)] }
    else if span <= 540 { candidates = [monthSteps(1), monthSteps(2), monthSteps(3), monthSteps(6)] }
    else { candidates = [monthSteps(3), monthSteps(6), yearSteps(1), yearSteps(2), yearSteps(5)] }

    if let fit = candidates.first(where: { (2...limit).contains($0.count) }) { return fit }
    if let fallback = candidates.last(where: { !$0.isEmpty }) { return fallback }
    return [ChartDateTick(day: first, style: .dayMonth)]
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

func overviewDurationText(_ ms: Int, showHours: Bool = true) -> String {
    let minutes = max(0, ms) / 60_000 + (ms % 60_000 >= 30_000 ? 1 : 0)
    guard showHours, minutes >= 60 else { return "\(minutes) min" }
    return String(format: "%ldh %02ldm", minutes / 60, minutes % 60)
}

func durationText(_ ms: Int) -> String {
    let seconds = max(ms, 0) / 1000
    if seconds >= 3600 { return String(format: "%ldh %02ldm %02lds", seconds / 3600, seconds / 60 % 60, seconds % 60) }
    if seconds >= 60 { return String(format: "%ldm %02lds", seconds / 60, seconds % 60) }
    return (1..<1000).contains(ms) ? "<1s" : "\(seconds)s"
}

private let dayFormat: DateFormatter = {
    let format = DateFormatter()
    format.dateFormat = "EEEE d MMMM · HH:mm"
    return format
}()

func dayText(_ at: Int) -> String { dayFormat.string(from: Date(timeIntervalSince1970: Double(at) / 1000)) }
