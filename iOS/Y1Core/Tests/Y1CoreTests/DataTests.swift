import XCTest
@testable import Y1Core

private var utc: Calendar {
    var calendar = Calendar(identifier: .gregorian)
    calendar.timeZone = TimeZone(identifier: "UTC")!
    return calendar
}

private func preset(_ id: String, _ name: String, _ category: String = "Basic") -> Preset {
    Preset(id: id, name: name, category: category, details: [], visits: [])
}

final class ProgressTests: XCTestCase {
    private let rally = Drill("Rally", id: "rally", tags: ["Groundstroke", "Footwork"])
    private let volley = Drill("Volley", id: "volley", tags: ["Net", "Volley"])
    private lazy var training = Training("Saturday", id: "t", entries: [TrainingEntry(drillId: "rally", id: "a"),
        TrainingEntry(drillId: "volley", id: "b"), TrainingEntry(drillId: "rally", id: "c")])
    private lazy var items = [TrainingItem(entry: training.entries[0], drill: rally, preset: nil),
                              TrainingItem(entry: training.entries[1], drill: volley, preset: nil),
                              TrainingItem(entry: training.entries[2], drill: rally, preset: nil)]

    func testADrillIsPlayedOnceItHasFedABallAndOnlyBallsKeepTheTrainingOpen() {
        let start = Outing(trainingId: "t", entryId: "a", startedAt: 1_000)
        let opened = start.add("a", balls: 0, ms: 4_000, now: 5_000)
        XCTAssertTrue(opened.played.isEmpty)
        XCTAssertEqual(1_000, opened.updatedAt)
        let played = opened.add("a", balls: 3, ms: 2_000, now: 7_000).add("a", balls: 2, ms: 1_000, now: 9_000)
            .add("b", balls: 1, ms: 500, now: 10_000)
        XCTAssertEqual(["a", "b"], played.played)
        XCTAssertEqual(6, played.balls)
        XCTAssertEqual(7_500, played.ms)
        XCTAssertEqual(10_000, played.updatedAt)
        XCTAssertEqual(played, played.add("c", balls: 0, ms: 0, now: 11_000))
    }

    func testATrainingStartedInAnOlderVersionKeepsItsFirstPartAndLeavesOutTheTimeBeforeItWentOn() throws {
        // Version 1.1.3 saved no spans.
        let saved = Outing(trainingId: "t", entryId: "a", drills: [DrillProgress(entryId: "a", balls: 20, ms: 600_000)],
                           startedAt: 1_000_000, updatedAt: 2_800_000)
        let later = saved.add("b", balls: 5, ms: 10_000, now: 9_000_000).add("b", balls: 5, ms: 10_000, now: 9_020_000)
        XCTAssertEqual([SessionSpan(start: 1_000_000, end: 2_800_000), SessionSpan(start: 8_990_000, end: 9_020_000)], later.spans)
        let record = try XCTUnwrap(later.record(training, items, endedAt: 9_500_000))
        XCTAssertEqual(1_000_000, record.startedAt)
        XCTAssertEqual(9_020_000, record.endedAt)
        XCTAssertEqual(1_830_000, record.totalMs)
        // Opened but never fed: there is no first part to keep.
        let unplayed = Outing(trainingId: "t", entryId: "a", startedAt: 1_000_000).add("a", balls: 1, ms: 1_000, now: 5_000_000)
        XCTAssertEqual([SessionSpan(start: 4_999_000, end: 5_000_000)], unplayed.spans)
    }

    func testATrainingLapsesHalfADayAfterItsLastBall() {
        let outing = Outing(trainingId: "t", entryId: "a", startedAt: 0).add("a", balls: 1, ms: 1_000, now: 60_000)
        XCTAssertFalse(outing.lapsed(60_000 + Outing.Lapse))
        XCTAssertTrue(outing.lapsed(60_001 + Outing.Lapse))
    }

    func testTheHistoryKeepsWhatWasPlayedAndTheTagsOfThoseDrillsOnly() throws {
        XCTAssertNil(Outing(trainingId: "t", entryId: "a", startedAt: 0).add("a", balls: 0, ms: 9_000, now: 1)
            .record(training, items, endedAt: 2))
        let partial = try XCTUnwrap(Outing(trainingId: "t", entryId: "b", startedAt: 100).add("b", balls: 12, ms: 60_000, now: 200)
            .record(training, items, endedAt: 300))
        XCTAssertEqual("Saturday", partial.name)
        XCTAssertEqual(1, partial.drillsPlayed)
        XCTAssertEqual(3, partial.drillCount)
        XCTAssertEqual(["Net", "Volley"], partial.tags)
        XCTAssertFalse(partial.complete)
        XCTAssertEqual("Training ended", partial.status)
        let whole = try XCTUnwrap(Outing(trainingId: "t", entryId: "c", startedAt: 100).add("a", balls: 5, ms: 1, now: 1)
            .add("b", balls: 5, ms: 1, now: 2).add("c", balls: 5, ms: 1, now: 3).record(training, items, endedAt: 400))
        XCTAssertTrue(whole.complete)
        XCTAssertEqual("Training complete", whole.status)
        XCTAssertEqual(15, whole.balls)
        XCTAssertEqual(["Footwork", "Groundstroke", "Net", "Volley"], whole.tags)
    }

    func testTheHistoryKeepsEachDrillPlayedInTheOrderPlayed() throws {
        let record = try XCTUnwrap(Outing(trainingId: "t", entryId: "a", startedAt: 0).add("b", balls: 4, ms: 2_000, now: 1)
            .add("a", balls: 0, ms: 500, now: 2).add("c", balls: 3, ms: 1_000, now: 3).record(training, items, endedAt: 10))
        XCTAssertEqual([RecordDrill(name: "Volley", balls: 4, ms: 2_000), RecordDrill(name: "Rally", balls: 3, ms: 1_000)], record.drills)
    }

    func testTotalTimeRunsFromStartToEndAndCountsAddedTimeOutsideItOnce() {
        let minute = 60_000
        let training = SessionRecord(name: "T", startedAt: 0, endedAt: 30 * minute, balls: 100, ms: 20 * minute)
        XCTAssertEqual(30 * minute, training.totalMs)
        let overlapping = SessionRecord(name: "D", startedAt: 25 * minute, endedAt: 40 * minute, balls: 20, ms: 5 * minute, training: false)
        XCTAssertEqual(40 * minute, training.adding(overlapping).totalMs)
        let later = SessionRecord(name: "D", startedAt: 60 * minute, endedAt: 70 * minute, balls: 20, ms: 5 * minute, training: false)
        XCTAssertEqual(40 * minute, training.adding(later).totalMs)
        XCTAssertEqual(5 * minute, SessionRecord(name: "Short", startedAt: 0, endedAt: 1, balls: 1, ms: 5 * minute).totalMs)
    }

    func testAddingADrillToATrainingAddsItsBallsPlayTimeAndTags() {
        let training = SessionRecord(name: "T", startedAt: 0, endedAt: 1_000, balls: 100, ms: 600, tags: ["Net"],
                                     drills: [RecordDrill(name: "Volley", balls: 100, ms: 600)])
        let drill = SessionRecord(name: "Baseline Cross", startedAt: 2_000, endedAt: 3_000, balls: 40, ms: 500,
                                  tags: ["net", "Baseline"], training: false)
        let joined = training.adding(drill)
        XCTAssertEqual(140, joined.balls)
        XCTAssertEqual(1_100, joined.ms)
        XCTAssertEqual(["Net", "Baseline"], joined.tags)
        XCTAssertEqual(RecordDrill(name: "Baseline Cross", balls: 40, ms: 500, added: true, startedAt: 2_000, endedAt: 3_000),
                       joined.drills.last)
        XCTAssertEqual(training.id, joined.id)
        XCTAssertEqual(training.startedAt, joined.startedAt)
    }

    func testADrillCanJoinTrainingsOfItsDayOrTheDayBefore() {
        let day = 86_400_000
        let drill = SessionRecord(name: "D", startedAt: 10 * day + 3_600_000, endedAt: 10 * day + 4_000_000, balls: 5, ms: 1, training: false)
        let sameDay = SessionRecord(name: "Same day", startedAt: 10 * day + 7_200_000, endedAt: 10 * day + 9_000_000, balls: 5, ms: 1)
        let dayBefore = SessionRecord(name: "Day before", startedAt: 9 * day, endedAt: 9 * day + 1_000, balls: 5, ms: 1)
        let tooOld = SessionRecord(name: "Too old", startedAt: 8 * day, endedAt: 8 * day + 1_000, balls: 5, ms: 1)
        let otherDrill = SessionRecord(name: "Other drill", startedAt: 10 * day, endedAt: 10 * day + 1_000, balls: 5, ms: 1, training: false)
        let history = [dayBefore, otherDrill, sameDay, tooOld, drill]
        XCTAssertEqual([sameDay, dayBefore], history.trainingsFor(drill, calendar: utc))
        XCTAssertTrue(history.trainingsFor(sameDay, calendar: utc).isEmpty)
    }

    func testSeveralDrillsJoinATrainingInTheOrderPlayed() throws {
        let training = SessionRecord(name: "T", startedAt: 0, endedAt: 1_000, balls: 100, ms: 600, id: "t")
        let later = SessionRecord(name: "Later", startedAt: 5_000, endedAt: 6_000, balls: 20, ms: 300, training: false, id: "b")
        let earlier = SessionRecord(name: "Earlier", startedAt: 2_000, endedAt: 3_000, balls: 10, ms: 200, training: false, id: "a")
        let other = SessionRecord(name: "Other", startedAt: 7_000, endedAt: 8_000, balls: 5, ms: 100, training: false, id: "c")
        let history = [later, other, training, earlier]
        let joined = history.addingDrills(["b", "a"], trainingId: "t")
        XCTAssertEqual(["c", "t"], joined.map(\.id))
        let merged = try XCTUnwrap(joined.first { $0.id == "t" })
        XCTAssertEqual(130, merged.balls)
        XCTAssertEqual(["Earlier", "Later"], merged.drills.map(\.name))
        XCTAssertEqual(history, history.addingDrills(["b"], trainingId: "missing"))
        XCTAssertEqual(history, history.addingDrills(["t"], trainingId: "t"))
    }

    func testSelectedDrillsOfferOnlyTrainingsEachOfThemCanJoin() {
        let day = 86_400_000
        let monday = SessionRecord(name: "Monday", startedAt: 9 * day, endedAt: 9 * day + 1_000, balls: 5, ms: 1)
        let tuesday = SessionRecord(name: "Tuesday", startedAt: 10 * day, endedAt: 10 * day + 1_000, balls: 5, ms: 1)
        let tuesdayDrill = SessionRecord(name: "D1", startedAt: 10 * day + 5_000, endedAt: 10 * day + 6_000, balls: 5, ms: 1, training: false)
        let wednesdayDrill = SessionRecord(name: "D2", startedAt: 11 * day + 5_000, endedAt: 11 * day + 6_000, balls: 5, ms: 1, training: false)
        let history = [monday, tuesday, tuesdayDrill, wednesdayDrill]
        XCTAssertEqual([tuesday, monday], history.trainingsForAll([tuesdayDrill], calendar: utc))
        XCTAssertEqual([tuesday], history.trainingsForAll([tuesdayDrill, wednesdayDrill], calendar: utc))
        XCTAssertTrue(history.trainingsForAll([tuesdayDrill, tuesday], calendar: utc).isEmpty)
        XCTAssertTrue(history.trainingsForAll([], calendar: utc).isEmpty)
    }

    func testBallsAddUpDayByDayOldestFirst() {
        let day = 86_400_000
        let history = [SessionRecord(name: "B", startedAt: 3 * day + 10, endedAt: 3 * day + 20, balls: 30, ms: 1),
                       SessionRecord(name: "A", startedAt: day, endedAt: day + 10, balls: 100, ms: 1),
                       SessionRecord(name: "C", startedAt: 3 * day, endedAt: 3 * day + 5, balls: 20, ms: 1, training: false)]
        XCTAssertEqual([BallsPoint(day: Day(year: 1970, month: 1, day: 2), total: 100),
                        BallsPoint(day: Day(year: 1970, month: 1, day: 4), total: 150)], history.ballsOverTime(calendar: utc))
        XCTAssertTrue([SessionRecord]().ballsOverTime(calendar: utc).isEmpty)
    }

    func testTheBallScaleUsesRoundStepsThatCoverTheTotal() {
        XCTAssertEqual([0], ballTicks(0))
        XCTAssertEqual([0, 2, 4, 6], ballTicks(5))
        XCTAssertEqual([0, 50, 100], ballTicks(96))
        XCTAssertEqual([0, 200, 400, 600], ballTicks(412))
        XCTAssertEqual([0, 5_000, 10_000, 15_000], ballTicks(12_480))
        XCTAssertEqual([0, 1_000, 2_000, 3_000], ballTicks(3_000))
    }

    func testChartDateTicksAdaptFromDaysToWeeksMonthsAndYears() {
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = TimeZone(identifier: "UTC")!
        let today = Day(year: 2026, month: 12, day: 28)

        let week = chartDateTicks(first: today.adding(days: -6, utc), last: today, maxTicks: 6)
        XCTAssertEqual([today.adding(days: -6, utc), today.adding(days: -4, utc), today.adding(days: -2, utc), today],
                       week.map(\.day))
        XCTAssertTrue(week.allSatisfy { $0.style == .dayMonth })

        let month = chartDateTicks(first: today.adding(days: -29, utc), last: today, maxTicks: 6)
        XCTAssertEqual(5, month.count)
        XCTAssertEqual(7, month[1].day.epochDay - month[0].day.epochDay)

        let sixMonths = chartDateTicks(first: today.adding(months: -6, utc), last: today, maxTicks: 6)
        XCTAssertEqual([7, 8, 9, 10, 11, 12], sixMonths.map(\.day.month))
        XCTAssertTrue(sixMonths.allSatisfy { $0.day.day == 1 && $0.style == .month })

        let oneYear = chartDateTicks(first: today.adding(years: -1, utc), last: today, maxTicks: 6)
        XCTAssertEqual([1, 3, 5, 7, 9, 11], oneYear.map(\.day.month))
        XCTAssertEqual(.monthYear, oneYear.first?.style)

        let fourYears = chartDateTicks(first: Day(year: 2023, month: 1, day: 1), last: today, maxTicks: 6)
        XCTAssertEqual([2023, 2024, 2025, 2026], fourYears.map(\.day.year))
        XCTAssertTrue(fourYears.allSatisfy { $0.style == .year })
    }

    func testHistoryRangeFiltersRecordsFromStartDay() {
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = TimeZone(identifier: "UTC")!
        let today = Day(year: 2026, month: 12, day: 28)
        func at(_ day: Day) -> Int { Int(day.date(utc, hour: 1).timeIntervalSince1970 * 1000) }
        let old = SessionRecord(name: "Old", startedAt: at(today.adding(days: -40, utc)),
                                endedAt: at(today.adding(days: -40, utc)) + 1_000, balls: 100, ms: 1_000)
        let recent = SessionRecord(name: "Recent", startedAt: at(today.adding(days: -5, utc)),
                                   endedAt: at(today.adding(days: -5, utc)) + 1_000, balls: 50, ms: 1_000)
        let records = [old, recent]
        XCTAssertEqual([recent], records.inRange(.week, today: today, calendar: utc))
        XCTAssertEqual([recent], records.inRange(.month, today: today, calendar: utc))
        XCTAssertEqual(records, records.inRange(.threeMonths, today: today, calendar: utc))
        XCTAssertEqual(records, records.inRange(.all, today: today, calendar: utc))
    }

    func testRecordsSavedBeforeDrillsWereKeptStillLoad() throws {
        let saved = #"[{"name":"Advanced","startedAt":1,"endedAt":2,"balls":12,"ms":3,"tags":["Net"],"training":true,"# +
            #""drillsPlayed":1,"drillCount":7,"cover":null,"sourceId":"t","id":"r1"}]"#
        let records = try JSONDecoder().decode([SessionRecord].self, from: Data(saved.utf8))
        XCTAssertEqual("r1", records.first?.id)
        XCTAssertEqual(1, records.count)
        XCTAssertTrue(records[0].drills.isEmpty)
    }

    func testPlaceInTracksCurrentDrillAndPlayedDrillsLeftBehind() {
        let outing = Outing(trainingId: "t", entryId: "b", startedAt: 0).add("a", balls: 3, ms: 1_000, now: 10)
            .add("b", balls: 2, ms: 1_000, now: 20)
        XCTAssertEqual(TrainingPlace(current: 1, done: [0]), outing.placeIn(items))
        XCTAssertNil(outing.placeIn([]))
        XCTAssertEqual(TrainingPlace(current: 0, done: [1]), outing.with { $0.entryId = "missing" }.placeIn(items))
    }

    func testTotalsAddUpTimeBallsAndSessions() {
        let records = [SessionRecord(name: "A", startedAt: 0, endedAt: 1, balls: 10, ms: 60_000),
                       SessionRecord(name: "B", startedAt: 0, endedAt: 1, balls: 5, ms: 3_600_000, training: false)]
        XCTAssertEqual(HistoryTotals(ms: 3_660_000, totalMs: 3_660_000, balls: 15, sessions: 2), records.totals())
        XCTAssertEqual("1h 01m 00s", durationText(3_660_000))
        XCTAssertEqual("45m 00s", durationText(45 * 60_000))
    }
}

final class BackupTests: XCTestCase {
    private let customBag = CustomBagPosition(id: "bag-1", name: "Wide left", x: -1.2, fromBack: 1.5, angleDeg: 10)
    private lazy var sequence = Drill("Cross court", id: "d-seq", steps: [Step(3, id: "s1", speed: 8), Step(7, id: "s2", speed: 9)],
                                      bagPosition: .BASELINE, customBag: customBag, tags: ["Forehand", "Footwork"])
    private let dynamic = Drill("Random rally", id: "d-dyn", bagPosition: .M2,
        graph: RandomGraph(states: [DrillState(members: [Step(6, id: "rs1")], x: 0.5, y: 0.5, id: "n1")], startId: "n1"),
        tags: ["Match"])
    private let single = Drill("Deep lob", id: "d-one", bagPosition: .M1,
                               shot: BasicShot(speed: 7, angle: 45, spin: -1, feed: 4, runMode: .TWO_LINE))
    private let trainingA = Training("Saturday", id: "t-1", entries: [TrainingEntry(drillId: "d-seq", id: "e1"),
                                     TrainingEntry(drillId: "D1", id: "e2")], cover: CoverArt.ForehandMan.key)
    private let trainingB = Training("Photo cover", id: "t-2", entries: [TrainingEntry(drillId: "d-one", id: "e3")],
                                     cover: "photo:local-only.jpg")

    func testOnlyAFileWithFineStepsNeedsTheNewVersion() throws {
        func version(_ drill: Drill) throws -> Int {
            let backup = buildBackup(.Tennis, [], [drill], [], [], [drill.id])
            XCTAssertEqual([drill], try decodeBackup(encodeBackup(backup)).get().drills)
            return backup.version
        }
        let usual = Step(3, angle: 25, aim: 7.5)
        XCTAssertEqual(1, try version(Drill("Usual", steps: [Step(3), usual])))
        XCTAssertEqual(2, try version(Drill("Angle", steps: [usual, usual.with { $0.angle = 27 }])))
        XCTAssertEqual(2, try version(Drill("Aim", steps: [usual.with { $0.aim = 7 }])))
        XCTAssertEqual(1, try version(Drill("Shot", shot: BasicShot(runMode: .TWO_LINE))))
        XCTAssertEqual(2, try version(Drill("Width", shot: BasicShot(runMode: .TWO_LINE, spread: 5.5))))
        XCTAssertEqual(2, try version(Drill("Dynamic", graph: RandomGraph(states: [DrillState(members: [usual.with { $0.angle = 31 }], x: 0, y: 0)]))))
    }

    func testRoundTripPreservesDrillsTrainingsCustomBagsAndArtCoversOnly() throws {
        let backup = buildBackup(.Tennis, [trainingA, trainingB], [sequence, dynamic, single], [customBag],
                                 ["t-1", "t-2"], ["d-seq", "d-dyn", "d-one"], now: 1_700_000_000_000)
        let decoded = try decodeBackup(try encodeBackup(backup)).get()
        XCTAssertEqual(1, decoded.version)
        XCTAssertEqual(.Tennis, decoded.sport)
        XCTAssertEqual(2, decoded.trainings.count)
        XCTAssertEqual(CoverArt.ForehandMan.key, decoded.trainings[0].cover)
        XCTAssertNil(decoded.trainings[1].cover)
        XCTAssertEqual(3, decoded.drills.count)
        XCTAssertEqual([customBag], decoded.customPositions)
    }

    func testExportingATrainingAutomaticallyIncludesReferencedDrills() {
        let backup = buildBackup(.Tennis, [trainingA], [sequence, dynamic], [customBag], ["t-1"], [])
        XCTAssertEqual(["t-1"], backup.trainings.map(\.id))
        XCTAssertEqual(["d-seq"], backup.drills.map(\.id))
        XCTAssertEqual([customBag], backup.customPositions)
    }

    func testImportIsIdempotentAndNonDestructiveOnCollisions() {
        let backup = buildBackup(.Tennis, [trainingA], [sequence, dynamic], [customBag], ["t-1"], ["d-seq", "d-dyn"])
        let first = mergeBackup([], [], [], backup, ["t-1"], ["d-seq", "d-dyn"], now: 100)
        XCTAssertEqual(2, first.drillsAdded)
        XCTAssertEqual(1, first.trainingsAdded)
        XCTAssertEqual(["bag-1"], first.customPositions.map(\.id))

        let repeated = mergeBackup(first.drills, first.trainings, first.customPositions, backup, ["t-1"], ["d-seq", "d-dyn"], now: 200)
        XCTAssertEqual(0, repeated.drillsAdded)
        XCTAssertEqual(0, repeated.trainingsAdded)
        XCTAssertEqual(first.drills.count, repeated.drills.count)
        XCTAssertEqual(first.trainings.count, repeated.trainings.count)

        let modified = sequence.with { $0.steps = [Step(11, id: "s9", speed: 10)] }
        let modifiedBackup = backup.with { $0.drills = [modified]; $0.trainings = [trainingA] }
        let collided = mergeBackup(first.drills, first.trainings, first.customPositions, modifiedBackup, ["t-1"], ["d-seq"], now: 300)
        XCTAssertEqual(1, collided.drillsAdded)
        XCTAssertEqual(1, collided.trainingsAdded)
        let addedDrill = collided.drills.last!
        XCTAssertEqual("Cross court 2", addedDrill.name)
        XCTAssertNotEqual("d-seq", addedDrill.id)
        let addedTraining = collided.trainings.last!
        XCTAssertEqual("Saturday 2", addedTraining.name)
        XCTAssertEqual([addedDrill.id, "D1"], addedTraining.entries.map(\.drillId))
    }

    func testDrillNotesSurviveBackupAndCountWhenCheckingForDuplicates() throws {
        let old = try decodeBackup(Data(#"{"version":1,"drills":[{"id":"d-seq","name":"Cross court"}]}"#.utf8)).get()
        XCTAssertEqual("", old.drills.first?.note)
        let annotated = sequence.with { $0.note = "Recover to the centre.\nSplit step." }
        let decoded = try decodeBackup(try encodeBackup(LibraryBackup(drills: [annotated]))).get()
        let merged = mergeBackup([sequence], [], [], decoded, [], [sequence.id])
        XCTAssertEqual(["", annotated.note], merged.drills.map(\.note))
    }

    func testInvalidOrEmptyBackupsAreRejected() {
        func fails(_ text: String) -> Bool { if case .failure = decodeBackup(Data(text.utf8)) { true } else { false } }
        XCTAssertTrue(fails("not json"))
        XCTAssertTrue(fails(#"{"version":1,"sport":"Tennis","trainings":[],"drills":[]}"#))
        XCTAssertTrue(fails(#"{"version":99,"sport":"Tennis","drills":[{"name":"A"}]}"#))
    }
}

final class TrainingTests: XCTestCase {
    private let training = Training("Saturday", id: "t", entries: [TrainingEntry(drillId: "a", id: "1"),
        TrainingEntry(drillId: "b", id: "2"), TrainingEntry(drillId: "a", id: "3")])

    func testReloadKeepsOrderAndRepeatedDrills() throws {
        let restored = try JSONDecoder().decode(Training.self, from: JSONEncoder().encode(training))
        XCTAssertEqual(training, restored)
        XCTAssertEqual(["a", "b", "a"], restored.entries.map(\.drillId))
    }

    func testMoveReordersAndIgnoresOutOfRange() {
        XCTAssertEqual(["3", "1", "2"], training.move(from: 2, to: 0).entries.map(\.id))
        XCTAssertEqual(training, training.move(from: 0, to: 5))
        XCTAssertEqual(training, training.move(from: 1, to: 1))
    }

    func testBuiltInTrainingsAreBasicsAndAdvancedWithStableIds() {
        let tennis = BuiltInTrainings.forSport(.Tennis)
        XCTAssertEqual(["Basics", "Advanced"], tennis.map(\.name))
        XCTAssertEqual(["D1", "mini-tennis", "D2", "D4", "D5", "D6"], tennis[0].entries.map(\.drillId))
        XCTAssertEqual("training-basics-1", tennis[0].entries[2].id)
        XCTAssertTrue(tennis.allSatisfy { $0.id.hasPrefix("training-") && !$0.entries.isEmpty })
        let ids = tennis.flatMap { $0.entries.map(\.id) }
        XCTAssertEqual(ids.count, Set(ids).count)
        XCTAssertEqual(10, tennis[1].entries.count)
        XCTAssertTrue(tennis[1].entries.allSatisfy { $0.drillId.hasPrefix("adv-") })
        XCTAssertEqual(.court, coverOf(tennis[0].cover))
        XCTAssertEqual(.art(.ForehandMan), coverOf(tennis[1].cover))
        let padel = BuiltInTrainings.forSport(.Padel)
        XCTAssertEqual(["P1", "P2", "P3", "P4", "P5", "P6"], padel[0].entries.map(\.drillId))
        XCTAssertEqual(6, padel[1].entries.count)
        XCTAssertEqual(.art(.PadelLungeMan), coverOf(padel[1].cover))
        let pickleball = BuiltInTrainings.forSport(.Pickleball)
        XCTAssertEqual(["PB1", "PB2", "PB3", "PB4", "PB5", "PB6"], pickleball[0].entries.map(\.drillId))
        XCTAssertEqual(5, pickleball[1].entries.count)
        XCTAssertEqual(.art(.PickleballForehandWoman), coverOf(pickleball[1].cover))
    }

    func testTagsRankByDrillCountThenName() {
        let a = Drill("A", id: "a", tags: ["Forehand", "Footwork"])
        let b = Drill("B", id: "b", tags: ["forehand", "Backhand"])
        let items = [TrainingItem(entry: TrainingEntry(drillId: "a"), drill: a, preset: nil),
                     TrainingItem(entry: TrainingEntry(drillId: "b"), drill: b, preset: nil),
                     TrainingItem(entry: TrainingEntry(drillId: "a"), drill: a, preset: nil)]
        XCTAssertEqual([TagCount(tag: "Forehand", count: 3), TagCount(tag: "Footwork", count: 2), TagCount(tag: "Backhand", count: 1)],
                       rankTags(items))
        XCTAssertTrue(rankTags([]).isEmpty)
    }

    func testBuiltInDrillsCarryTheirTags() {
        XCTAssertEqual(["Net", "Volley"], TrainingItem(entry: TrainingEntry(drillId: "D4"), drill: nil, preset: preset("D4", "Volley")).tags)
        XCTAssertEqual(["Defense", "Glass"], TrainingItem(entry: TrainingEntry(drillId: "P1"), drill: nil, preset: preset("P1", "Back Glass")).tags)
    }

    func testCoverKeysReadBackAndUnknownOnesShowTheCourt() {
        XCTAssertEqual(.court, coverOf(nil))
        for art in CoverArt.allCases { XCTAssertEqual(.art(art), coverOf(art.key)) }
        XCTAssertEqual(.photo("x.jpg"), coverOf("photo:x.jpg"))
        XCTAssertEqual("photo:x.jpg", coverOf("photo:x.jpg").key)
        XCTAssertEqual(.court, coverOf("art:gone"))
        XCTAssertEqual(.court, coverOf("photo:../prefs.xml"))
        XCTAssertEqual(.court, coverOf("something"))
    }

    func testATrainingWithoutACoverHasNone() throws {
        let old = #"{"name":"Saturday","id":"t","entries":[{"drillId":"a","id":"1"}]}"#
        XCTAssertNil(try JSONDecoder().decode(Training.self, from: Data(old.utf8)).cover)
    }

    func testItemsReportTheirPlacesBallLimitAndTheirDrillsBag() {
        let dynamic = Drill("Recovery", id: "a", bagPosition: .M2, graph: RandomGraph())
        let item = TrainingItem(entry: TrainingEntry(drillId: "a", balls: 75), drill: dynamic, preset: nil)
        XCTAssertEqual(75, item.ballLimit)
        XCTAssertEqual(.Dynamic, item.type)
        XCTAssertEqual("builtin:M2", item.bagKey)
        XCTAssertNil(TrainingItem(entry: TrainingEntry(drillId: "b"), drill: Drill("Seq", id: "b"), preset: nil).ballLimit)
    }

    func testAPlaceKeepsItsBallLimitAcrossReload() throws {
        let place = TrainingEntry(drillId: "a", id: "1", balls: 30)
        XCTAssertEqual(place, try JSONDecoder().decode(TrainingEntry.self, from: JSONEncoder().encode(place)))
    }

    func testTrainingSelectionShowsCurrentDrillWithTrainingInfo() {
        let first = Drill("Warmup", id: "a", steps: [Step(3)], bagPosition: .CLOSE)
        let second = Drill("Cross court", id: "b", steps: [Step(1), Step(5)], bagPosition: .M2, tags: ["Footwork"])
        let items = [TrainingItem(entry: TrainingEntry(drillId: "a", id: "1"), drill: first, preset: nil),
                     TrainingItem(entry: TrainingEntry(drillId: "b", id: "2"), drill: second, preset: nil)]

        let initial = trainingSelection(training, items, nil)
        XCTAssertEqual("Warmup", initial.name)
        XCTAssertEqual(.CLOSE, initial.placement)
        XCTAssertEqual([TargetPreview(target: 3)], initial.targets)
        XCTAssertEqual(TrainingContext(name: "Saturday", size: 2, current: nil), initial.training)

        let mid = trainingSelection(training, items, 1)
        XCTAssertEqual("Cross court", mid.name)
        XCTAssertEqual(.M2, mid.placement)
        XCTAssertEqual([TargetPreview(target: 1), TargetPreview(target: 5)], mid.targets)
        XCTAssertEqual(["Footwork"], mid.tags)
        XCTAssertEqual(TrainingContext(name: "Saturday", size: 2, current: 1), mid.training)

        let empty = trainingSelection(training, [], nil)
        XCTAssertEqual("Saturday", empty.name)
        XCTAssertEqual(TrainingContext(name: "Saturday", size: 0, current: nil), empty.training)
    }
}

final class TagsTests: XCTestCase {
    func testCleanTagsCapitalizeSortAndKeepOneOfEach() {
        XCTAssertEqual(["Backhand", "Drop shot", "Footwork", "Offense"],
                       cleanTags(["offense", "  drop   shot ", "Footwork", "backhand", "OFFENSE", ""]))
    }

    func testSortedTagsIgnoreCaseAndKeepAccentsBesideTheirLetters() {
        XCTAssertEqual(["approach", "Baseline", "Échauffement", "Footwork"],
                       sortedTags(["Footwork", "Échauffement", "Baseline", "approach"]))
    }

    func testRenamedTagsRenameMergeAndRemove() {
        let tags = ["Backhands", "Footwork", "Lob"]
        XCTAssertEqual(["Backhand", "Footwork", "Lob"], renamedTags(tags, from: "backhands", to: "Backhand"))
        XCTAssertEqual(["Footwork", "Lob"], renamedTags(tags, from: "Backhands", to: "Lob"))
        XCTAssertEqual(["Footwork", "Lob"], renamedTags(tags, from: "Backhands", to: ""))
        XCTAssertEqual(tags, renamedTags(tags, from: "Volley", to: "Net"))
    }

    func testTagMatchCountsCountWhatTheFilterWouldShow() {
        let rally = Drill("Rally", steps: [Step(7)], tags: ["Footwork", "Topspin"])
        let net = Drill("Net rush", steps: [Step(12)], tags: ["Footwork", "Net"])
        let lob = Drill("Lob", graph: RandomGraph(states: [DrillState(members: [Step(13)], x: 0, y: 0)]), tags: ["Lob", "Net"])
        let drills = [rally, net, lob]
        let tags = ["Footwork", "Lob", "Net", "Topspin"]
        XCTAssertEqual(["Footwork": 2, "Lob": 1, "Net": 2, "Topspin": 1], tagMatchCounts(drills, [], [], [], tags))
        XCTAssertEqual(["Footwork": 2, "Lob": 0, "Net": 1, "Topspin": 1], tagMatchCounts(drills, [], ["Footwork"], [], tags))
        XCTAssertEqual(["Footwork": 0, "Lob": 1, "Net": 1, "Topspin": 0], tagMatchCounts(drills, [.Dynamic], [], [], tags))
    }
}

final class SampleSessionsTests: XCTestCase {
    private let presets = [("D1", "Toss"), ("D2", "Baseline"), ("D4", "Volley"), ("D5", "Overhead"), ("D6", "Moonball")]
        .map { preset($0.0, $0.1) }
    private let today = Day(year: 2026, month: 12, day: 3)
    private var sessions: [SessionRecord] {
        sampleSessions(presets, BuiltInTrainings.forSport(.Tennis), today: today, calendar: utc)
    }

    func testSamplesSpanSixWeeksEndingTodayNewestFirst() {
        let sessions = sessions
        XCTAssertEqual(sessions.sorted { $0.startedAt > $1.startedAt }.map(\.id), sessions.map(\.id))
        XCTAssertEqual(sessions.count, Set(sessions.map(\.id)).count)
        XCTAssertEqual(today, sessions.first?.day(utc))
        XCTAssertEqual(today.adding(days: -41, utc), sessions.last?.day(utc))
        XCTAssertTrue(sessions.contains { $0.training && !$0.complete })
        XCTAssertTrue(sessions.filter(\.training).allSatisfy { record in record.drills.reduce(0) { $0 + $1.balls } == record.balls })
    }

    func testTodaysDrillsCanJoinTodaysTrainingAndPointAtBuiltIns() {
        let sessions = sessions
        let drills = sessions.filter { !$0.training && $0.day(utc) == today }
        XCTAssertEqual(2, drills.count)
        XCTAssertTrue(drills.allSatisfy { drill in presets.contains { $0.id == drill.sourceId && $0.name == drill.name } })
        XCTAssertEqual(today, sessions.trainingsForAll(drills, calendar: utc).first?.day(utc))
    }

    func testSamplesAreTheSameAllDay() {
        // Ids are random UUIDs, so compare everything else.
        func content(_ list: [SessionRecord]) -> [SessionRecord] { list.map { $0.with { $0.id = "" } } }
        XCTAssertEqual(content(sessions), content(sessions))
        XCTAssertTrue(sampleSessions([], BuiltInTrainings.forSport(.Tennis), today: today).isEmpty)
    }
}

final class TagStoreTests: XCTestCase {
    func testAFirstLaunchSelectsTheStarterQuickShotForEitherSport() {
        MainActor.assumeIsolated {
            let store = AdvancedStore(prefs: MemoryStore(), presets: [])
            let shot = BasicShot(speed: 10, angle: 30, spin: 0, feed: 7, runMode: .TWO_LINE, aim: 0)
            for (sport, placement) in [(Sport.Tennis, BagPosition.BASELINE), (.Padel, .GLASS)] {
                store.chooseSport(sport)
                XCTAssertEqual(CUSTOM_ID, store.selected)
                XCTAssertEqual(CUSTOM_ID, store.custom.id)
                XCTAssertEqual(placement, store.custom.placement)
                XCTAssertEqual(shot, store.custom.shot)
                XCTAssertEqual([], selectionOf(store.custom, nil)?.tags)
            }
        }
    }

    func testReopeningKeepsTheLoadedDrillAndTheEditedQuickShot() {
        MainActor.assumeIsolated {
            let prefs = MemoryStore()
            let store = AdvancedStore(prefs: prefs, presets: [])
            let edited = store.custom.with { $0.shot = BasicShot(speed: 8) }
            store.saveCustom(edited)
            let loaded = Drill("Rally", id: "rally", steps: [Step(7)])
            store.save(loaded)
            store.select(loaded.id)

            let reloaded = AdvancedStore(prefs: prefs, presets: [])
            XCTAssertEqual(loaded.id, reloaded.selected)
            XCTAssertEqual(edited, reloaded.custom)
        }
    }

    func testTheQuickShotNeverHasTags() {
        MainActor.assumeIsolated {
            // Earlier versions stored the Quick Shot with three tags, which every drill saved from it then got.
            let prefs = MemoryStore()
            prefs.set("custom", #"{"name":"Quick Shot","id":"custom","shot":{"speed":8},"tags":["Baseline","Forehand"]}"#)
            let store = AdvancedStore(prefs: prefs, presets: [])
            XCTAssertEqual(8, store.custom.shot?.speed)
            XCTAssertEqual([], store.custom.tags)

            // A built-in drill that is customized and started without saving becomes the Quick Shot.
            store.saveCustom(store.custom.with { $0.tags = ["Net"] })
            XCTAssertEqual([], store.custom.tags)
            XCTAssertEqual([], AdvancedStore(prefs: prefs, presets: []).custom.tags)
        }
    }

    func testOnlyAFreshInstallIsWelcomedAndTheStepIsSaved() {
        MainActor.assumeIsolated {
            let prefs = MemoryStore()
            XCTAssertEqual(.ChooseSport, AdvancedStore(prefs: prefs, presets: []).welcome)
            AdvancedStore(prefs: prefs, presets: []).advanceWelcome(.SportTip)
            XCTAssertEqual(.SportTip, AdvancedStore(prefs: prefs, presets: []).welcome)

            let old = MemoryStore()
            old.set("sport", "Padel")
            XCTAssertEqual(.Done, AdvancedStore(prefs: old, presets: []).welcome)
        }
    }

    func testDrillCardSettingsUseDefaultsUntilTheUserSavesChoices() {
        MainActor.assumeIsolated {
            let prefs = MemoryStore()
            let store = AdvancedStore(prefs: prefs, presets: [])
            XCTAssertEqual(.Left, store.courtSide)
            XCTAssertEqual(.Graphic, store.bagStyle)
            XCTAssertEqual(.Real, store.previewSpeed)
            store.changeCourtSide(.Right)
            store.changeBagStyle(.Text)
            store.changePreviewSpeed(.Fast)
            let reloaded = AdvancedStore(prefs: prefs, presets: [])
            XCTAssertEqual(.Right, reloaded.courtSide)
            XCTAssertEqual(.Text, reloaded.bagStyle)
            XCTAssertEqual(.Fast, reloaded.previewSpeed)
        }
    }

    func testRenameMergeAndDeleteReachEveryDrillAndAreSaved() {
        MainActor.assumeIsolated {
            let prefs = MemoryStore()
            let store = AdvancedStore(prefs: prefs, presets: [])
            store.save(Drill("Slice", id: "a", steps: [Step(6)], tags: ["Backhands", "Slice"]))
            store.save(Drill("Rally", id: "b", steps: [Step(7)], tags: ["Backhand", "Footwork"]))
            store.addRecord(SessionRecord(name: "Slice", startedAt: 0, endedAt: 1, balls: 10, ms: 1000, tags: ["Backhands"], training: false))
            let savedAt = store.drills.first { $0.id == "a" }!.updatedAt

            store.renameTag("backhands", "BACKHAND")
            XCTAssertEqual(["Backhand", "Footwork", "Slice"], store.allTags)
            XCTAssertEqual(["Backhand", "Slice"], store.drills.first { $0.id == "a" }!.tags)
            XCTAssertEqual(["Backhand"], store.history.first?.tags)
            XCTAssertEqual(savedAt, store.drills.first { $0.id == "a" }!.updatedAt)

            store.renameTag("Backhand", "")
            XCTAssertEqual(["Footwork", "Slice"], store.allTags)
            XCTAssertEqual(["Backhand"], store.history.first?.tags)

            let reloaded = AdvancedStore(prefs: prefs, presets: [])
            XCTAssertEqual(["Footwork", "Slice"], reloaded.allTags)
            XCTAssertEqual(0, reloaded.tagLibrary.uses("Backhand"))
            XCTAssertEqual(1, reloaded.tagLibrary.uses("footwork"))
        }
    }

    func testDrillFilterStaysPerSportFollowsRenamesAndMakesWayForASavedDrill() {
        MainActor.assumeIsolated {
            let prefs = MemoryStore()
            let store = AdvancedStore(prefs: prefs, presets: [])
            store.save(Drill("Slice", id: "a", steps: [Step(6)], tags: ["Backhand", "Slice"]))
            store.save(Drill("Rally", id: "b", steps: [Step(7)], tags: ["Backhand"]))
            store.drillFilter = DrillFilter(type: .Sequence, tags: ["Backhand", "Slice"])

            store.chooseSport(.Padel)
            XCTAssertEqual(DrillFilter(), store.drillFilter)
            store.chooseSport(.Tennis)
            XCTAssertEqual(["Backhand", "Slice"], store.drillFilter.tags)

            store.renameTag("slice", "Chip")
            XCTAssertEqual(["Backhand", "Chip"], store.drillFilter.tags)

            store.revealDrill("b")
            XCTAssertEqual(DrillFilter(type: .Sequence, tags: ["Backhand"]), store.drillFilter)

            XCTAssertEqual(DrillFilter(), AdvancedStore(prefs: prefs, presets: []).drillFilter)
        }
    }
}

final class DrillCollectionsTests: XCTestCase {
    func testCollectionsFollowDrillIdsAndStaySeparateBySport() {
        MainActor.assumeIsolated {
            let prefs = MemoryStore()
            let store = AdvancedStore(prefs: prefs, presets: [])
            let drill = Drill("Forehands", id: "fh", steps: [Step(1)])
            store.save(drill)
            XCTAssertFalse(store.collectionTipSeen)
            store.markCollectionTipSeen()
            store.saveCollection(" Practice ", ["fh", "missing"])
            store.setMembership(Favourites, "fh", true)
            store.save(drill.with { $0.name = "Renamed" })
            let reopened = AdvancedStore(prefs: prefs, presets: [])
            XCTAssertTrue(reopened.collectionTipSeen)
            XCTAssertEqual(["fh"], reopened.collection("Practice"))
            XCTAssertEqual(["fh"], reopened.collection(Favourites))
            XCTAssertEqual([Favourites, "Practice"], reopened.collectionNames)
            reopened.chooseSport(.Padel)
            XCTAssertEqual([DrillCollection(name: Favourites, ids: [])], reopened.drillCollections)
            XCTAssertTrue(reopened.collectionTipSeen)
            reopened.chooseSport(.Tennis)
            reopened.setMembership(Favourites, "fh", false)
            XCTAssertEqual(["fh"], reopened.collection("Practice"))
            reopened.remove(drill)
            XCTAssertTrue(AdvancedStore(prefs: prefs, presets: []).drillCollections.allSatisfy { $0.ids.isEmpty })
        }
    }

    func testTheFineTuneTipWaitsForASavedDrillOrAFinishedSession() {
        MainActor.assumeIsolated {
            let prefs = MemoryStore()
            let store = AdvancedStore(prefs: prefs, presets: [])
            XCTAssertFalse(store.fineTipDue)
            store.addRecord(SessionRecord(name: "Quick Shot", startedAt: 0, endedAt: 60_000, balls: 20, ms: 60_000, training: false))
            XCTAssertTrue(store.fineTipDue)
            store.markFineTipSeen()
            XCTAssertFalse(store.fineTipDue)
            XCTAssertFalse(AdvancedStore(prefs: prefs, presets: []).fineTipDue)

            let saved = AdvancedStore(prefs: MemoryStore(), presets: [])
            saved.save(Drill("Rally", id: "rally", steps: [Step(7)]))
            XCTAssertTrue(saved.fineTipDue)
        }
    }

    func testEditingAndDeletingCollectionsDoesNotChangeTheDrills() {
        MainActor.assumeIsolated {
            let prefs = MemoryStore()
            let store = AdvancedStore(prefs: prefs, presets: [])
            store.save(Drill("Forehands", id: "fh", steps: [Step(1)]))
            let saved = store.drills
            store.saveCollection("Warmup", [])
            for name in [" FAVOURITES ", "all drills", "My Drills", "warmup"] {
                XCTAssertTrue(store.collectionNameTaken(name))
            }
            store.saveCollection("Warm-up", ["fh"], original: "Warmup")
            XCTAssertNil(store.collection("Warmup"))
            XCTAssertEqual(["fh"], store.collection("Warm-up"))
            store.removeCollection("Warm-up")
            XCTAssertEqual(saved, AdvancedStore(prefs: prefs, presets: []).drills)
        }
    }
}

private func sessionRecord(_ i: Int) -> SessionRecord {
    SessionRecord(name: "Session \(i)", startedAt: i * 1000, endedAt: i * 1000 + 500, balls: 10, ms: 500)
}

final class SupportPromptTests: XCTestCase {
    func testQueuesAfterFiveSessionsOnADayLaterThanMilestoneAndOnlyOnce() {
        MainActor.assumeIsolated {
            let day1 = Calendar.current.date(from: DateComponents(year: 2026, month: 12, day: 13, hour: 12))!
            let day2 = Calendar.current.date(byAdding: .day, value: 1, to: day1)!
            let prefs = MemoryStore()
            let store = AdvancedStore(prefs: prefs, presets: [])

            // The first 4 sessions across both sports neither prompt nor set the milestone.
            for i in 0..<3 { store.addRecord(sessionRecord(i)) }
            store.chooseSport(.Padel)
            store.addRecord(sessionRecord(3))
            store.queueSupportPrompt(today: day1, enabled: true)
            XCTAssertFalse(store.supportPromptPending)

            // The 5th session records the milestone day, but does not prompt on the same day.
            store.addRecord(sessionRecord(4))
            store.queueSupportPrompt(today: day1, enabled: true)
            XCTAssertFalse(store.supportPromptPending)
            store.addRecord(sessionRecord(5))
            store.queueSupportPrompt(today: day1, enabled: true)
            XCTAssertFalse(store.supportPromptPending)

            // Reopening the next day does not prompt until a session completes.
            let nextDay = AdvancedStore(prefs: prefs, presets: [])
            XCTAssertFalse(nextDay.supportPromptPending)
            nextDay.addRecord(sessionRecord(6))
            nextDay.queueSupportPrompt(today: day2, enabled: true)
            XCTAssertTrue(nextDay.supportPromptPending)

            // Once shown, it never queues again.
            nextDay.markSupportPromptShown()
            XCTAssertFalse(nextDay.supportPromptPending)
            nextDay.addRecord(sessionRecord(7))
            nextDay.queueSupportPrompt(today: Calendar.current.date(byAdding: .day, value: 1, to: day2)!, enabled: true)
            XCTAssertFalse(nextDay.supportPromptPending)
        }
    }

    func testAutomaticPromptIsOffByDefault() {
        MainActor.assumeIsolated {
            let day1 = Calendar.current.date(from: DateComponents(year: 2026, month: 12, day: 13, hour: 12))!
            let day2 = Calendar.current.date(byAdding: .day, value: 1, to: day1)!
            let store = AdvancedStore(prefs: MemoryStore(), presets: [])
            for i in 0..<6 { store.addRecord(sessionRecord(i)) }
            store.queueSupportPrompt(today: day1)
            store.queueSupportPrompt(today: day2)
            XCTAssertFalse(store.supportPromptPending)
        }
    }
}
