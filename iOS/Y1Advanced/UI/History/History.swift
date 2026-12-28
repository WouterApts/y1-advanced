import SwiftUI

/// A message History shows once with Undo, for a change made on another screen.
struct HistoryNotice: Equatable {
    let message: String
    let before: [SessionRecord]
}

private let UndoMillis = 3000

/// The history: a calendar of sessions with their totals, and the all-time chart of balls.
struct HistoryScreen: View {
    let records: [SessionRecord]
    let sport: Sport
    let notice: HistoryNotice?
    let noticeShown: () -> Void
    let back: () -> Void
    let open: (SessionRecord) -> Void
    let remove: (Set<String>) -> Void
    let addToTraining: ([String], String) -> Void
    let restore: ([SessionRecord]) -> Void

    @Environment(\.palette) private var palette
    @State private var messages = SnackbarHost()
    @State private var today = Day.today()
    @State private var allTime = false
    @State private var month: MonthKey?
    @State private var chosen: Day?
    @State private var selecting = false
    @State private var selected: Set<String> = []
    @State private var addingSheet = false

    private var thisMonth: MonthKey { MonthKey(today) }
    /// Opens on the month of the latest session, not on an empty month.
    private var shownMonth: MonthKey {
        month ?? min(records.map { MonthKey($0.day()) }.max() ?? thisMonth, thisMonth)
    }
    private var firstMonth: MonthKey { min(records.map { MonthKey($0.day()) }.min() ?? thisMonth, thisMonth) }
    private var inMonth: [SessionRecord] {
        records.filter { MonthKey($0.day()) == shownMonth }.stableSorted { $0.startedAt > $1.startedAt }
    }
    private var shown: [SessionRecord] {
        let all = inMonth
        guard let chosen else { return all }
        return all.filter { $0.day() == chosen }
    }
    private var chosenRecords: [SessionRecord] { records.filter { selected.contains($0.id) } }

    var body: some View {
        let inMonth = inMonth
        let playedDays = Set(inMonth.map { $0.day() })
        let shown = shown
        let totals = shown.totals()
        let chosenRecords = chosenRecords
        let trainings = records.trainingsForAll(chosenRecords)
        ZStack(alignment: .bottom) {
            VStack(spacing: 0) {
                VStack(spacing: 0) {
                    if selecting {
                        SelectionTitle(count: chosenRecords.count, close: endSelection)
                    } else {
                        PageTitle(title: "History", back: back) {
                            if !allTime && !shown.isEmpty {
                                IconButton(.checklist, "Select sessions") { selecting = true }
                            }
                        }
                    }
                    HistoryTabs(allTime: allTime) { value in
                        allTime = value
                        endSelection()
                    }
                }
                .headerBand()
                if allTime {
                    AllTime(records: records, today: today)
                        .frame(maxHeight: .infinity)
                } else {
                    monthList(shown: shown, playedDays: playedDays, totals: totals)
                        .frame(maxHeight: .infinity)
                }
                if selecting {
                    VStack(spacing: 0) {
                        Divider().overlay(palette.outlineVariant)
                        HStack(spacing: 10) {
                            Button(action: deleteSelected) {
                                Icon(.trash).frame(width: 56, height: 56).contentShape(Circle())
                            }
                            .buttonStyle(.plain)
                            .foregroundStyle(chosenRecords.isEmpty ? palette.primary.opacity(0.38) : palette.primary)
                            .disabled(chosenRecords.isEmpty)
                            .accessibilityLabel("Delete selected")
                            if !trainings.isEmpty {
                                SecondaryButton(label: "Add to completed training", action: { addingSheet = true }, minHeight: 60,
                                                edge: (1, palette.footButtonEdge), icon: .playlistAdd)
                            } else {
                                Spacer()
                            }
                        }
                        .padding(EdgeInsets(top: 12, leading: 10, bottom: 16, trailing: 18))
                        .frame(minHeight: 60)
                    }
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            .animation(.easeInOut(duration: 0.25), value: selecting)
            SnackbarView(host: messages)
        }
        .backHandler(enabled: selecting) { endSelection() }
        .onChange(of: playedDays) { _, days in
            if let chosen, !days.contains(chosen) { self.chosen = nil }
        }
        // Only sessions in view stay chosen, so an action never changes a session the user cannot see.
        .onChange(of: shown.map(\.id)) { _, ids in
            let visible = Set(ids)
            if !selected.isSubset(of: visible) { selected.formIntersection(visible) }
        }
        .task(id: notice) {
            guard let notice else { return }
            noticeShown()
            undoable(notice.message, before: notice.before)
        }
        .sheet(isPresented: Binding(get: { addingSheet && !trainings.isEmpty }, set: { addingSheet = $0 })) {
            CompletedTrainingSheet(trainings: trainings, sport: sport, close: { addingSheet = false },
                                   selected: chosenRecords.count) { training in
                addingSheet = false
                let before = records
                let drills = chosenRecords
                addToTraining(drills.map(\.id), training.id)
                undoable(drills.count == 1 ? "\(drills[0].name) added to \(training.name)"
                         : "\(drills.count) drills added to \(training.name)", before: before)
                endSelection()
            }
        }
    }

    private func monthList(shown: [SessionRecord], playedDays: Set<Day>, totals: HistoryTotals) -> some View {
        let month = shownMonth
        return ScrollView {
            LazyVStack(spacing: 0) {
                MonthCalendar(month: month, played: playedDays, chosen: chosen, today: today,
                              choose: { day in chosen = day == chosen ? nil : day },
                              previous: month > firstMonth ? { showMonth(month.adding(-1)) } : nil,
                              next: month < thisMonth ? { showMonth(month.adding(1)) } : nil)
                StatsBand(stats: [(Text(totals.balls.formatted()), "Balls"),
                                  (Text(overviewDurationText(totals.ms, showHours: chosen == nil)), "Play time"),
                                  (Text(overviewDurationText(totals.totalMs, showHours: chosen == nil)), "Session time")])
                if shown.isEmpty {
                    Text(records.isEmpty ? "No sessions yet" : "No sessions")
                        .textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurfaceVariant)
                        .padding(.horizontal, 20).padding(.vertical, 24)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                ForEach(groupedByDay(shown), id: \.day) { group in
                    Text(dayHeading(group.day, today: today, withMonth: false))
                        .textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
                        .accessibilityAddTraits(.isHeader)
                        .padding(EdgeInsets(top: 18, leading: 16, bottom: 6, trailing: 16))
                        .frame(maxWidth: .infinity, alignment: .leading)
                    ForEach(Array(group.records.enumerated()), id: \.element.id) { i, record in
                        VStack(spacing: 0) {
                            if i == 0 {
                                Divider().overlay(palette.outlineVariant)
                            } else {
                                Divider().overlay(palette.outlineVariant).padding(.leading, 72).background(palette.surface)
                            }
                            let picked = selected.contains(record.id)
                            HistoryRow(record: record, sport: sport, selecting: selecting, picked: picked,
                                       open: { open(record) },
                                       toggle: { if picked { selected.remove(record.id) } else { selected.insert(record.id) } },
                                       startSelecting: {
                                           selecting = true
                                           selected = [record.id]
                                       })
                            if i == group.records.count - 1 { Divider().overlay(palette.outlineVariant) }
                        }
                    }
                }
            }
            .padding(.bottom, 24)
        }
    }

    private func endSelection() {
        selecting = false
        selected = []
    }

    private func showMonth(_ next: MonthKey) {
        month = next
        chosen = nil
    }

    private func undoable(_ message: String, before: [SessionRecord]) {
        Task {
            if await messages.showBrief(message, action: "Undo", millis: UndoMillis) { restore(before) }
        }
    }

    private func deleteSelected() {
        let chosen = chosenRecords
        if chosen.isEmpty { return }
        let before = records
        remove(Set(chosen.map(\.id)))
        undoable(chosen.count == 1 ? "\(chosen[0].name) removed" : "\(chosen.count) sessions removed", before: before)
        endSelection()
    }
}

/// A year and month, standing in for Java's YearMonth.
struct MonthKey: Hashable, Comparable {
    let year: Int, month: Int

    init(year: Int, month: Int) { self.year = year; self.month = month }
    init(_ day: Day) { self.init(year: day.year, month: day.month) }

    static func < (a: MonthKey, b: MonthKey) -> Bool { (a.year, a.month) < (b.year, b.month) }

    func adding(_ months: Int) -> MonthKey {
        let index = year * 12 + (month - 1) + months
        return MonthKey(year: index / 12, month: index % 12 + 1)
    }

    var length: Int {
        let calendar = Calendar.current
        return calendar.range(of: .day, in: .month, for: Day(year: year, month: month, day: 1).date(calendar, hour: 12))?.count ?? 30
    }

    func day(_ number: Int) -> Day { Day(year: year, month: month, day: number) }
}

struct DayGroup {
    let day: Day
    let records: [SessionRecord]
}

/// Groups records by day, keeping the order of first appearance as Kotlin's groupBy does.
func groupedByDay(_ records: [SessionRecord]) -> [DayGroup] {
    var order: [Day] = []
    var groups: [Day: [SessionRecord]] = [:]
    for record in records {
        let day = record.day()
        if groups[day] == nil { order.append(day) }
        groups[day, default: []].append(record)
    }
    return order.map { DayGroup(day: $0, records: groups[$0]!) }
}

private struct SelectionTitle: View {
    let count: Int
    let close: () -> Void

    var body: some View {
        HStack(spacing: 0) {
            IconButton(.close, "Stop selecting", action: close)
            Text("\(count) selected").textStyle(Typo.headlineSmall).lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.trailing, 12)
        .frame(minHeight: 58)
    }
}

private struct HistoryTabs: View {
    let allTime: Bool
    let choose: (Bool) -> Void

    var body: some View {
        SecondaryTabRow(labels: ["Month", "All time"], selected: allTime ? 1 : 0) { choose($0 == 1) }
    }
}

private struct MonthCalendar: View {
    let month: MonthKey
    let played: Set<Day>
    let chosen: Day?
    let today: Day
    let choose: (Day) -> Void
    let previous: (() -> Void)?
    let next: (() -> Void)?
    @Environment(\.palette) private var palette

    var body: some View {
        let calendar = Calendar.current
        let firstWeekday = calendar.firstWeekday // 1 is Sunday
        let symbols = calendar.veryShortStandaloneWeekdaySymbols
        let weekdays = (0..<7).map { symbols[(firstWeekday - 1 + $0) % 7] }
        let weekdayOfFirst = calendar.component(.weekday, from: month.day(1).date(calendar, hour: 12))
        let lead = (weekdayOfFirst - firstWeekday + 7) % 7
        let length = month.length
        let weeks = (lead + length + 6) / 7
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                Text(monthFormat.string(from: month.day(1).date(calendar, hour: 12)))
                    .textStyle(Typo.titleMedium)
                    .accessibilityAddTraits(.isHeader)
                    .frame(maxWidth: .infinity, alignment: .leading)
                IconButton(.chevronLeft, "Previous month") { previous?() }
                    .disabled(previous == nil).opacity(previous == nil ? 0.38 : 1)
                IconButton(.chevronRight, "Next month") { next?() }
                    .disabled(next == nil).opacity(next == nil ? 0.38 : 1)
            }
            .padding(.leading, 16).padding(.trailing, 8)
            .frame(minHeight: 52)
            VStack(spacing: 0) {
                HStack(spacing: 0) {
                    ForEach(0..<7, id: \.self) { i in
                        Text(weekdays[i]).textStyle(Typo.labelSmall).foregroundStyle(palette.onSurfaceVariant)
                            .lineLimit(1).frame(maxWidth: .infinity)
                    }
                }
                .frame(height: 22)
                .accessibilityHidden(true)
                ForEach(0..<weeks, id: \.self) { week in
                    HStack(spacing: 0) {
                        ForEach(0..<7, id: \.self) { column in
                            let number = week * 7 + column - lead + 1
                            ZStack {
                                if (1...length).contains(number) {
                                    let day = month.day(number)
                                    CalendarDay(day: day, played: played.contains(day), chosen: day == chosen,
                                                today: day == today, later: day > today) { choose(day) }
                                }
                            }
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                        }
                    }
                    .frame(height: 44)
                }
            }
            .padding(.horizontal, 16)
        }
        .padding(.bottom, 6)
        .background(palette.surface)
    }
}

private struct CalendarDay: View {
    let day: Day
    let played: Bool
    let chosen: Bool
    let today: Bool
    let later: Bool
    let choose: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let fill = chosen ? palette.secondary : played ? palette.secondaryContainer : .clear
        let ink = chosen ? palette.onSecondary : played ? palette.onSecondaryContainer : later ? palette.outline : palette.onSurface
        let description = dayFormat.string(from: day.date(.current, hour: 12)) + (played ? ", played" : "")
        let label = Text("\(day.day)").textStyle(played ? NumberStyle.small : Typo.bodyLarge).foregroundColor(ink)
        let disc = label
            .frame(width: 38, height: 38)
            .background(Circle().fill(fill))
            .overlay { if today && !chosen { Circle().strokeBorder(palette.onSurface, lineWidth: 1.5) } }
            .contentShape(Circle())
        if played {
            Button(action: choose) { disc }
                .buttonStyle(.plain)
                .accessibilityLabel(description)
                .accessibilityHint(chosen ? "Show the whole month" : "Show this day")
                .accessibilityAddTraits(chosen ? [.isSelected] : [])
        } else {
            disc.accessibilityElement(children: .ignore).accessibilityLabel(description)
        }
    }
}

private struct StatsBand: View {
    let stats: [(Text, String)]
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 0) {
            Divider().overlay(palette.outlineVariant)
            HStack(spacing: 8) {
                ForEach(stats.indices, id: \.self) { i in
                    TotalStat(value: stats[i].0, label: stats[i].1)
                }
            }
            .padding(.horizontal, 16).padding(.vertical, 12)
            Divider().overlay(palette.outlineVariant)
        }
        .background(palette.surface)
    }
}

private struct TotalStat: View {
    let value: Text
    let label: String
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 0) {
            value.textStyle(NumberStyle.total).foregroundColor(palette.onSurface).lineLimit(1).minimumScaleFactor(0.55)
            Text(label).textStyle(Typo.labelMedium).foregroundStyle(palette.onSurfaceVariant).lineLimit(1)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }
}

private struct HistoryRow: View {
    let record: SessionRecord
    let sport: Sport
    let selecting: Bool
    let picked: Bool
    let open: () -> Void
    let toggle: () -> Void
    let startSelecting: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let caption: String = {
            guard record.training else { return "Drill · \(startTime(record))" }
            let drills = record.complete
                ? drillCountText(record.drillCount)
                : "\(record.drillsPlayed) of \(record.drillCount) drills"
            return "Training · \(drills) · \(startTime(record))"
        }()
        Button {
            selecting ? toggle() : open()
        } label: {
            HStack(spacing: 12) {
                if selecting {
                    Group {
                        if picked { BagSelectionCheck() } else { Circle().strokeBorder(palette.outline, lineWidth: 2).frame(width: 24, height: 24) }
                    }
                    .transition(.move(edge: .leading).combined(with: .opacity))
                }
                RecordThumb(record: record, sport: sport)
                VStack(alignment: .leading, spacing: 0) {
                    Text(record.name).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface).lineLimit(1)
                    Caption(caption)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                VStack(alignment: .trailing, spacing: 2) {
                    BallCount(balls: record.balls)
                    PlayTime(ms: record.ms)
                }
            }
            .padding(.horizontal, 16).padding(.vertical, 10)
            .frame(minHeight: 72)
            .background(picked ? palette.primaryContainer : palette.surface)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .gesture(ScrollSafeLongPress { if !selecting { startSelecting() } })
        .animation(.easeInOut(duration: 0.2), value: selecting)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityAddTraits(selecting && picked ? [.isSelected] : [])
        .accessibilityHint(!selecting ? "Show summary" : picked ? "Deselect" : "Select")
        .accessibilityAction(named: "Select") { if !selecting { startSelecting() } }
    }
}

private struct AllTime: View {
    let records: [SessionRecord]
    let today: Day
    @State private var range: HistoryRange = .all
    @Environment(\.palette) private var palette

    var body: some View {
        let allPoints = records.ballsOverTime()
        let filtered = records.inRange(range, today: today)
        let points = filtered.ballsOverTime()
        let totals = filtered.totals()
        ScrollView {
            VStack(spacing: 0) {
                if allPoints.isEmpty {
                    Text("No sessions yet").textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurfaceVariant)
                        .padding(.horizontal, 20).padding(.vertical, 24)
                        .frame(maxWidth: .infinity, alignment: .leading)
                } else {
                    let startDay = range.startDay(today: today) ?? allPoints.first!.day
                    let lastDay = max(today, points.last?.day ?? today)
                    let startText = (startDay.year == today.year ? shortDay : shortDayYear)
                        .string(from: startDay.date(.current, hour: 12))
                    let endText = lastDay == today ? "Today" : (lastDay.year == today.year ? shortDay : shortDayYear)
                        .string(from: lastDay.date(.current, hour: 12))
                    VStack(spacing: 0) {
                        HStack {
                            Text("\(startText) – \(endText)").textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant)
                            Spacer()
                            Menu {
                                ForEach(HistoryRange.allCases, id: \.self) { option in
                                    Button {
                                        range = option
                                    } label: {
                                        if option == range {
                                            Label(option.label, systemImage: "checkmark")
                                        } else {
                                            Text(option.label)
                                        }
                                    }
                                }
                            } label: {
                                HStack(spacing: 2) {
                                    Text(range.label).textStyle(Typo.labelLarge).foregroundStyle(palette.onSurface).lineLimit(1)
                                    Icon(.dropDown, size: 18).foregroundStyle(palette.onSurfaceVariant)
                                }
                                .padding(.leading, 12).padding(.trailing, 6).padding(.vertical, 6)
                                .background(Capsule().fill(palette.surfaceContainerLow))
                                .overlay(Capsule().strokeBorder(palette.outlineVariant, lineWidth: 1))
                            }
                            .accessibilityLabel("Time range: \(range.label)")
                        }
                        .padding(.horizontal, 16).padding(.top, 12)
                        if points.isEmpty {
                            VStack(spacing: 0) {
                                Text("0").textStyle(NumberStyle.giant).foregroundStyle(palette.onSurface).lineLimit(1)
                                Spacer().frame(height: 4)
                                Text("Balls").textStyle(Typo.titleMedium).foregroundStyle(palette.onSurfaceVariant)
                                Spacer().frame(height: 18)
                                HStack(spacing: 8) {
                                    TotalStat(value: Text(overviewDurationText(0)), label: "Play time")
                                    TotalStat(value: Text(overviewDurationText(0)), label: "Session time")
                                    TotalStat(value: Text("0"), label: "Days played")
                                }
                                .padding(.horizontal, 8)
                                Spacer().frame(height: 24)
                                Text("No sessions in this period").textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant)
                            }
                            .padding(.top, 12).padding(.bottom, 24)
                            .frame(maxWidth: .infinity)
                        } else {
                            BallsChart(points: points, startDay: startDay, today: today, rangeKey: range) {
                                HStack(spacing: 8) {
                                    TotalStat(value: Text(overviewDurationText(totals.ms)), label: "Play time")
                                    TotalStat(value: Text(overviewDurationText(totals.totalMs)), label: "Session time")
                                    TotalStat(value: Text("\(points.count)"), label: "Days played")
                                }
                                .padding(.horizontal, 8)
                            }
                        }
                    }
                    .background(palette.surface)
                    Divider().overlay(palette.outlineVariant)
                }
            }
            .padding(.bottom, 24)
        }
    }
}

private struct LinePoint {
    let x: CGFloat, y: CGFloat, balls: CGFloat
}

/// `at` finds the point at a given share of the line's length, so the ball moves at an even pace.
private struct BallsLine {
    let points: [LinePoint]
    let along: [CGFloat]

    init(_ points: [LinePoint]) {
        self.points = points
        var lengths = [CGFloat](repeating: 0, count: points.count)
        for i in points.indices.dropFirst() {
            lengths[i] = lengths[i - 1] + hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        }
        along = lengths
    }

    var end: LinePoint { points.last! }

    func at(_ share: CGFloat) -> LinePoint {
        if share >= 1 || along.last! <= 0 { return end }
        let distance = max(share, 0) * along.last!
        let i = (1..<points.count).first { along[$0] >= distance } ?? points.count - 1
        let span = along[i] - along[i - 1]
        let t = span > 0 ? (distance - along[i - 1]) / span : 1
        let from = points[i - 1], to = points[i]
        return LinePoint(x: from.x + (to.x - from.x) * t, y: from.y + (to.y - from.y) * t,
                         balls: from.balls + (to.balls - from.balls) * t)
    }

    func trace(_ path: inout Path) {
        path.move(to: CGPoint(x: points[0].x, y: points[0].y))
        for point in points.dropFirst() { path.addLine(to: CGPoint(x: point.x, y: point.y)) }
    }
}

private let RevealSeconds = 1.3
private let ScrubCountSeconds = 0.38
private let ChartHeight: CGFloat = 210
private let BallSize: CGFloat = 22
/// The gap the chart leaves around the ball.
private let BallRing: CGFloat = 2

private let TickMarkHeight: CGFloat = 4
private let MinDateTickStep: CGFloat = 56
private let DateLabelGap: CGFloat = 10

/// The chart's geometry for a width: axis texts, scale and the line from zero to today.
private struct ChartFrame {
    let width: CGFloat
    let left: CGFloat
    let plotRight: CGFloat
    let plotTop: CGFloat
    let bottom: CGFloat
    let first: Day
    let last: Day
    let days: Int
    let top: Int
    private(set) var line = BallsLine([])

    init(points: [BallsPoint], startDay: Day, today: Day, width: CGFloat, axisWidth: CGFloat, axisHeight: CGFloat) {
        let total = points.last!.total
        last = max(today, points.last!.day)
        first = min(startDay, points.first!.day)
        days = last.epochDay - first.epochDay + 1
        top = max(ballTicks(total).last!, 1)
        self.width = width
        left = axisWidth + 8
        plotRight = max(left, width - BallSize / 2 - BallRing)
        plotTop = BallSize / 2 + BallRing
        bottom = ChartHeight - axisHeight - TickMarkHeight - 4
        let lead: [LinePoint] = points.first!.day > first
            ? [LinePoint(x: left, y: bottom, balls: 0),
               LinePoint(x: x(points.first!.day.adding(days: -1)), y: bottom, balls: 0)]
            : [LinePoint(x: left, y: bottom, balls: 0)]
        line = BallsLine(lead
                         + points.map { LinePoint(x: x($0.day), y: y($0.total), balls: CGFloat($0.total)) }
                         + [LinePoint(x: x(last), y: y(total), balls: CGFloat(total))])
    }

    func x(_ day: Day) -> CGFloat {
        left + (plotRight - left) * CGFloat(day.epochDay - first.epochDay + 1) / CGFloat(days)
    }

    func y(_ balls: Int) -> CGFloat { bottom - (bottom - plotTop) * CGFloat(balls) / CGFloat(top) }
}

private struct BallsChart<Details: View>: View {
    let points: [BallsPoint]
    let startDay: Day
    let today: Day
    let rangeKey: HistoryRange
    @ViewBuilder let details: () -> Details
    @Environment(\.palette) private var palette
    @State private var width: CGFloat = 0
    @State private var reveal: CGFloat = 0
    @GestureState private var scrub: CGFloat? = nil
    @State private var counted: CGFloat = 0
    @State private var heat: CGFloat = 0

    var body: some View {
        let total = points.last!.total
        let ticks = ballTicks(total)
        let compact = max(ticks.last!, 1) >= 10_000
        let tickTexts = ticks.map { tickText($0, compact: compact) }
        let axisWidth = tickTexts.map { textWidth($0, Typo.labelSmall) }.max() ?? 0
        let first = min(startDay, points.first!.day)
        let last = max(today, points.last!.day)
        let endLabel = last == today ? "Today" : (last.year == today.year ? shortDay : shortDayYear)
            .string(from: last.date(.current, hour: 12))
        let frame = width > 0 ? ChartFrame(points: points, startDay: startDay, today: today, width: width, axisWidth: axisWidth,
                                           axisHeight: Typo.labelSmall.lineHeight) : nil
        let maxDateTicks = frame.map { f in
            f.plotRight > f.left ? min(6, max(3, Int((f.plotRight - f.left) / MinDateTickStep))) : 5
        } ?? 5
        let dateTicks = chartDateTicks(first: first, last: last, maxTicks: maxDateTicks).map {
            (tick: $0, label: formatDateTick($0))
        }
        let scrubbed = frame.flatMap { frame in scrub.map { x in points.min { abs(frame.x($0.day) - x) < abs(frame.x($1.day) - x) }! } }
        let description = "\(total.formatted()) balls since \(dayFormat.string(from: first.date(.current, hour: 12)))"
        VStack(spacing: 0) {
            ChartNumber(reveal: reveal, counted: counted, heat: heat, line: frame?.line)
                .accessibilityLabel(description)
            // Room for the number to grow without covering its label.
            Spacer().frame(height: 4)
            Text(scrubbed.map { "Balls by \(dayFormat.string(from: $0.day.date(.current, hour: 12)))" } ?? "Balls")
                .textStyle(Typo.titleMedium).foregroundStyle(palette.onSurfaceVariant).lineLimit(1)
            Spacer().frame(height: 18)
            details()
            Spacer().frame(height: 20)
            ChartPlot(reveal: reveal, frame: frame, ticks: ticks, tickTexts: tickTexts, dateTicks: dateTicks,
                      endLabel: endLabel, scrubbed: scrubbed)
                .frame(height: ChartHeight)
                .frame(maxWidth: .infinity)
                .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
                .accessibilityHidden(true)
                // Simultaneous, so a vertical drag from the chart still scrolls the page; @GestureState resets cleanly on cancel.
                .simultaneousGesture(DragGesture(minimumDistance: 0)
                    .updating($scrub) { value, state, _ in state = value.location.x })
                .blocksContentSwipeBack()
                .onChange(of: scrub != nil) { _, active in
                    if active && reveal < 1 { finishReveal(total) }
                }
                .padding(.horizontal, 16)
        }
        .padding(.top, 12).padding(.bottom, 12)
        .frame(maxWidth: .infinity)
        .onChange(of: width > 0, initial: true) { _, ready in
            guard ready, reveal == 0 else { return }
            counted = CGFloat(total)
            heatUp(true)
            withAnimation(.fastOutSlowIn(duration: RevealSeconds).delay(0.12)) {
                reveal = 1
            } completion: {
                if scrub == nil { heatUp(false) }
            }
        }
        .onChange(of: rangeKey) { _, _ in
            guard reveal >= 1 else { return }
            withAnimation(.fastOutSlowIn(duration: ScrubCountSeconds)) {
                counted = CGFloat(total)
            }
        }
        .onChange(of: scrubbed) { _, point in
            if point != nil { tickHaptic(); heatUp(true) }
            let target = CGFloat(point?.total ?? total)
            withAnimation(.fastOutSlowIn(duration: ScrubCountSeconds)) {
                counted = target
            } completion: {
                if scrub == nil && reveal >= 1 { heatUp(false) }
            }
        }
    }

    private func finishReveal(_ total: Int) {
        var instant = Transaction()
        instant.disablesAnimations = true
        withTransaction(instant) { reveal = 1; counted = CGFloat(total) }
    }

    private func heatUp(_ on: Bool) {
        withAnimation(.spring(response: 0.39, dampingFraction: 0.38)) { heat = on ? 1 : 0 }
    }
}

private func formatDateTick(_ tick: ChartDateTick) -> String {
    let date = tick.day.date(.current, hour: 12)
    switch tick.style {
    case .dayMonth: return shortDay.string(from: date)
    case .month: return shortMonth.string(from: date)
    case .monthYear: return shortMonthYear.string(from: date)
    case .year: return "\(tick.day.year)"
    }
}

/// The big number: while the line draws it follows the ball, then it counts to the scrubbed or full total.
private struct ChartNumber: View, Animatable {
    var reveal: CGFloat
    var counted: CGFloat
    var heat: CGFloat
    let line: BallsLine?
    @Environment(\.palette) private var palette

    // Nonisolated: SwiftUI's Animatable is not main-actor isolated, and these values are plain numbers.
    nonisolated var animatableData: AnimatablePair<CGFloat, AnimatablePair<CGFloat, CGFloat>> {
        get { AnimatablePair(reveal, AnimatablePair(counted, heat)) }
        set { reveal = newValue.first; counted = newValue.second.first; heat = newValue.second.second }
    }

    var body: some View {
        let revealing = reveal < 1
        let shown = revealing ? (line?.at(reveal).balls ?? 0) : counted
        let grow = 1 + 0.16 * heat
        Text(Int(shown.rounded()).formatted())
            .textStyle(NumberStyle.giant)
            .foregroundStyle(lerp(palette.onSurface, palette.secondary, min(max(heat, 0), 1)))
            .lineLimit(1)
            .scaleEffect(grow)
    }
}

private struct ChartPlot: View, Animatable {
    var reveal: CGFloat
    let frame: ChartFrame?
    let ticks: [Int]
    let tickTexts: [String]
    let dateTicks: [(tick: ChartDateTick, label: String)]
    let endLabel: String
    let scrubbed: BallsPoint?
    @Environment(\.activeSport) private var sport
    @Environment(\.palette) private var palette

    nonisolated var animatableData: CGFloat {
        get { reveal }
        set { reveal = newValue }
    }

    var body: some View {
        // A copy: Canvas draws outside the main actor, where the environment property may not be read.
        let palette = self.palette
        let ballMark = sport == .Pickleball ? "ball_mark_pickleball" : "ball_mark"
        Canvas { context, size in
            guard let frame else { return }
            // A local function, not a closure: a closure may not capture the inout context.
            func axis(_ text: String) -> GraphicsContext.ResolvedText {
                context.resolve(Text(text).textStyle(Typo.labelSmall).foregroundColor(palette.onSurfaceVariant))
            }
            for (i, value) in ticks.enumerated() {
                let y = frame.y(value)
                var rule = Path()
                rule.move(to: CGPoint(x: frame.left, y: y)); rule.addLine(to: CGPoint(x: size.width, y: y))
                context.stroke(rule, with: .color(palette.outlineVariant), lineWidth: 1)
                context.draw(axis(tickTexts[i]), at: CGPoint(x: frame.left - 8, y: y), anchor: .trailing)
            }
            let resolvedEnd = axis(endLabel)
            let endWidth = resolvedEnd.measure(in: size).width
            let endLeft = size.width - endWidth
            context.draw(resolvedEnd, at: CGPoint(x: size.width, y: size.height), anchor: .bottomTrailing)
            var lastRight: CGFloat = -.infinity
            for (i, entry) in dateTicks.enumerated() {
                if entry.tick.day == frame.last { continue }
                let resolved = axis(entry.label)
                let labelWidth = resolved.measure(in: size).width
                let tickX = frame.left + (frame.plotRight - frame.left) * CGFloat(entry.tick.day.epochDay - frame.first.epochDay) / CGFloat(frame.days)
                let labelLeft = (i == 0 && entry.tick.day == frame.first)
                    ? frame.left : max(frame.left, tickX - labelWidth / 2)
                let labelRight = labelLeft + labelWidth
                if labelLeft < lastRight + DateLabelGap { continue }
                if labelRight + DateLabelGap > endLeft { continue }
                if tickX > frame.left + 1 {
                    var notch = Path()
                    notch.move(to: CGPoint(x: tickX, y: frame.bottom))
                    notch.addLine(to: CGPoint(x: tickX, y: frame.bottom + TickMarkHeight))
                    context.stroke(notch, with: .color(palette.outlineVariant), lineWidth: 1)
                }
                context.draw(resolved, at: CGPoint(x: labelLeft, y: size.height), anchor: .bottomLeading)
                lastRight = labelRight
            }
            let head = frame.line.at(reveal)
            var path = Path()
            frame.line.trace(&path)
            var wash = Path()
            frame.line.trace(&wash)
            wash.addLine(to: CGPoint(x: frame.line.end.x, y: frame.bottom))
            wash.closeSubpath()
            context.drawLayer { layer in
                layer.clip(to: Path(CGRect(x: 0, y: 0, width: head.x, height: size.height)))
                layer.fill(wash, with: .linearGradient(Gradient(easedColors: [palette.secondary.opacity(0.18), palette.secondary.opacity(0.02)]),
                                                       startPoint: CGPoint(x: 0, y: frame.plotTop),
                                                       endPoint: CGPoint(x: 0, y: frame.bottom)))
                layer.stroke(path, with: .color(palette.secondary),
                             style: StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
            }
            if let point = scrubbed {
                let at = CGPoint(x: frame.x(point.day), y: frame.y(point.total))
                var mark = Path()
                mark.move(to: CGPoint(x: at.x, y: frame.plotTop)); mark.addLine(to: CGPoint(x: at.x, y: frame.bottom))
                context.stroke(mark, with: .color(palette.onSurfaceVariant.opacity(0.5)), lineWidth: 1)
                context.fill(circlePath(at, 6), with: .color(palette.surface))
                context.fill(circlePath(at, 4), with: .color(palette.secondary))
            }
            context.fill(circlePath(CGPoint(x: head.x, y: head.y), BallSize / 2 + BallRing), with: .color(palette.surface))
            context.draw(Image(ballMark), in: CGRect(x: head.x - BallSize / 2, y: head.y - BallSize / 2,
                                                       width: BallSize, height: BallSize))
        }
    }
}

/// `compact` writes thousands as K, for a scale that reaches 10,000.
private func tickText(_ value: Int, compact: Bool) -> String {
    if !compact || value == 0 { return value.formatted() }
    if value % 1000 == 0 { return "\(value / 1000)K" }
    return String(format: "%.1fK", Double(value) / 1000)
}

/// A session's small picture: a training's cover, or a ball for a drill.
struct RecordThumb: View {
    let record: SessionRecord
    let sport: Sport
    @Environment(\.palette) private var palette

    var body: some View {
        if record.training {
            RecordCover(cover: record.cover, sport: sport)
                .frame(width: ThumbSize, height: ThumbSize)
                .clipShape(RoundedRectangle(cornerRadius: Radius.small, style: .continuous))
        } else {
            Icon(.ballOutlined, size: 22).foregroundStyle(palette.onSurfaceVariant)
                .frame(width: ThumbSize, height: ThumbSize)
                .background(Circle().fill(palette.surfaceContainerHigh))
        }
    }
}

private let ThumbSize: CGFloat = 44

/// A record's cover: the picture, or the court drawing at the foot of the sky when the training had none.
struct RecordCover: View {
    let cover: String?
    let sport: Sport
    @Environment(\.palette) private var palette

    var body: some View {
        if coverOf(cover).key == nil {
            GeometryReader { geo in
                let width = max(geo.size.width, geo.size.height * CoverAspect)
                let height = width / CoverAspect
                ZStack(alignment: .bottom) {
                    palette.coverScene(sport).sky
                    CourtCover(sport: sport)
                        .frame(width: width, height: height)
                }
                .frame(width: geo.size.width, height: geo.size.height, alignment: .bottom)
            }
            .clipped()
        } else {
            TrainingCoverImage(cover: cover, sport: sport)
        }
    }
}

struct BallCount: View {
    let balls: Int
    var style: TextStyle = NumberStyle.small
    @Environment(\.activeSport) private var sport
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 5) {
            Text(balls.formatted()).textStyle(style).foregroundStyle(palette.onSurface).lineLimit(1)
            Image(sport == .Pickleball ? "ball_mark_pickleball" : "ball_mark").resizable().frame(width: 16, height: 16)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(balls) balls")
    }
}

struct PlayTime: View {
    let ms: Int
    @Environment(\.palette) private var palette

    var body: some View {
        let duration = durationText(ms)
        HStack(spacing: 5) {
            Text(duration).textStyle(Typo.bodySmall).lineLimit(1)
            Icon(.timerOutlined, size: 16)
        }
        .foregroundStyle(palette.onSurfaceVariant)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(duration) play time")
    }
}

func timeValue(_ ms: Int, _ style: TextStyle) -> Text {
    let suffix = Font.system(size: style.size * NumberStyle.suffixScale, weight: NumberStyle.suffixWeight)
    let value = durationText(ms).reduce(Text("")) { result, character in
        result + Text(String(character)).font(character.isLetter ? suffix : style.font)
    }
    return value.tracking(style.tracking)
}

func dayHeading(_ day: Day, today: Day, withMonth: Bool) -> String {
    if day == today { return "Today" }
    if day == today.adding(days: -1) { return "Yesterday" }
    return (withMonth ? dayMonthHeading : dayHeadingFormat).string(from: day.date(.current, hour: 12))
}

func startTime(_ record: SessionRecord) -> String {
    timeFormat.string(from: Date(timeIntervalSince1970: Double(record.startedAt) / 1000))
}

private func formatter(_ pattern: String) -> DateFormatter {
    let format = DateFormatter()
    format.dateFormat = pattern
    return format
}

private let monthFormat = formatter("MMMM yyyy")
private let dayFormat = formatter("d MMMM")
private let shortDay = formatter("d MMM")
private let shortDayYear = formatter("d MMM yyyy")
private let shortMonth = formatter("MMM")
private let shortMonthYear = formatter("MMM ''yy")
private let dayHeadingFormat = formatter("EEEE d")
private let dayMonthHeading = formatter("EEEE d MMMM")
private let timeFormat = formatter("HH:mm")
