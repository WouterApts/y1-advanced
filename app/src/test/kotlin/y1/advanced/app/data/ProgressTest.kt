package y1.advanced.app.data

import org.junit.Assert.*
import org.junit.Test

class ProgressTest {
    private val rally = Drill("Rally", "rally", tags = listOf("Groundstroke", "Footwork"))
    private val volley = Drill("Volley", "volley", tags = listOf("Net", "Volley"))
    private val training = Training("Saturday", "t", listOf(TrainingEntry("rally", "a"), TrainingEntry("volley", "b"),
        TrainingEntry("rally", "c")))
    private val items = listOf(TrainingItem(training.entries[0], rally, null), TrainingItem(training.entries[1], volley, null),
        TrainingItem(training.entries[2], rally, null))

    @Test fun aDrillIsPlayedOnceItHasFedABallAndOnlyBallsKeepTheTrainingOpen() {
        val start = Outing("t", "a", startedAt = 1_000)
        val opened = start.add("a", 0, 4_000, now = 5_000)
        assertTrue(opened.played.isEmpty())
        assertEquals(1_000, opened.updatedAt)
        val played = opened.add("a", 3, 2_000, now = 7_000).add("a", 2, 1_000, now = 9_000).add("b", 1, 500, now = 10_000)
        assertEquals(setOf("a", "b"), played.played)
        assertEquals(6, played.balls)
        assertEquals(7_500, played.ms)
        assertEquals(10_000, played.updatedAt)
        assertSame(played, played.add("c", 0, 0, now = 11_000))
    }

    @Test fun aTrainingStartedInAnOlderVersionKeepsItsFirstPartAndLeavesOutTheTimeBeforeItWentOn() {
        // Version 1.1.3 saved no spans: 20 balls between 10:00 and 10:30 on this clock.
        val saved = Outing("t", "a", listOf(DrillProgress("a", 20, 600_000)), startedAt = 1_000_000, updatedAt = 2_800_000)
        val later = saved.add("b", 5, 10_000, now = 9_000_000).add("b", 5, 10_000, now = 9_020_000)
        assertEquals(listOf(SessionSpan(1_000_000, 2_800_000), SessionSpan(8_990_000, 9_020_000)), later.spans)
        val record = later.record(training, items, endedAt = 9_500_000)!!
        assertEquals(1_000_000, record.startedAt)
        assertEquals(9_020_000, record.endedAt)
        assertEquals(1_830_000, record.totalMs)
        // Opened but never fed: there is no first part to keep.
        val unplayed = Outing("t", "a", startedAt = 1_000_000).add("a", 1, 1_000, now = 5_000_000)
        assertEquals(listOf(SessionSpan(4_999_000, 5_000_000)), unplayed.spans)
    }

    @Test fun aTrainingLapsesHalfADayAfterItsLastBall() {
        val outing = Outing("t", "a", startedAt = 0).add("a", 1, 1_000, now = 60_000)
        assertFalse(outing.lapsed(60_000 + Outing.Lapse))
        assertTrue(outing.lapsed(60_001 + Outing.Lapse))
    }

    @Test fun theHistoryKeepsWhatWasPlayedAndTheTagsOfThoseDrillsOnly() {
        assertNull(Outing("t", "a", startedAt = 0).add("a", 0, 9_000, now = 1).record(training, items, endedAt = 2))
        val partial = Outing("t", "b", startedAt = 100).add("b", 12, 60_000, now = 200).record(training, items, endedAt = 300)!!
        assertEquals("Saturday", partial.name)
        assertEquals(1 to 3, partial.drillsPlayed to partial.drillCount)
        assertEquals(listOf("Net", "Volley"), partial.tags)
        assertFalse(partial.complete)
        assertEquals("Training ended", partial.status)
        val whole = Outing("t", "c", startedAt = 100).add("a", 5, 1, 1).add("b", 5, 1, 2).add("c", 5, 1, 3)
            .record(training, items, endedAt = 400)!!
        assertTrue(whole.complete)
        assertEquals("Training complete", whole.status)
        assertEquals(15, whole.balls)
        // Rally is played twice, so its tags come first.
        assertEquals(listOf("Footwork", "Groundstroke", "Net", "Volley"), whole.tags)
    }

    @Test fun theHistoryKeepsEachDrillPlayedInTheOrderPlayed() {
        val record = Outing("t", "a", startedAt = 0).add("b", 4, 2_000, 1).add("a", 0, 500, 2).add("c", 3, 1_000, 3)
            .record(training, items, endedAt = 10)!!
        assertEquals(listOf(RecordDrill("Volley", 4, 2_000), RecordDrill("Rally", 3, 1_000)), record.drills)
    }

    @Test fun totalTimeRunsFromStartToEndAndCountsAddedTimeOutsideItOnce() {
        val minute = 60_000L
        val training = SessionRecord("T", 0, 30 * minute, 100, 20 * minute)
        assertEquals(30 * minute, training.totalMs)
        // Played partly during the training: only the ten minutes after it count.
        val overlapping = SessionRecord("D", 25 * minute, 40 * minute, 20, 5 * minute, training = false)
        assertEquals(40 * minute, training.adding(overlapping).totalMs)
        val later = SessionRecord("D", 60 * minute, 70 * minute, 20, 5 * minute, training = false)
        assertEquals(40 * minute, training.adding(later).totalMs)
        // Never less than the play time, as in records that ended before they were saved properly.
        assertEquals(5 * minute, SessionRecord("Short", 0, 1, 1, 5 * minute).totalMs)
    }

    @Test fun addingADrillToATrainingAddsItsBallsPlayTimeAndTags() {
        val training = SessionRecord("T", 0, 1_000, 100, 600, tags = listOf("Net"), drills = listOf(RecordDrill("Volley", 100, 600)))
        val drill = SessionRecord("Baseline Cross", 2_000, 3_000, 40, 500, tags = listOf("net", "Baseline"), training = false)
        val joined = training.adding(drill)
        assertEquals(140, joined.balls)
        assertEquals(1_100, joined.ms)
        assertEquals(listOf("Net", "Baseline"), joined.tags)
        assertEquals(RecordDrill("Baseline Cross", 40, 500, added = true, startedAt = 2_000, endedAt = 3_000), joined.drills.last())
        assertEquals(training.id, joined.id)
        assertEquals(training.startedAt, joined.startedAt)
    }

    @Test fun aDrillCanJoinTrainingsOfItsDayOrTheDayBefore() {
        val utc = java.time.ZoneOffset.UTC
        val day = 86_400_000L
        val drill = SessionRecord("D", 10 * day + 3_600_000, 10 * day + 4_000_000, 5, 1, training = false)
        val sameDay = SessionRecord("Same day", 10 * day + 7_200_000, 10 * day + 9_000_000, 5, 1)
        val dayBefore = SessionRecord("Day before", 9 * day, 9 * day + 1_000, 5, 1)
        val tooOld = SessionRecord("Too old", 8 * day, 8 * day + 1_000, 5, 1)
        val otherDrill = SessionRecord("Other drill", 10 * day, 10 * day + 1_000, 5, 1, training = false)
        val history = listOf(dayBefore, otherDrill, sameDay, tooOld, drill)
        assertEquals(listOf(sameDay, dayBefore), history.trainingsFor(drill, utc))
        assertTrue(history.trainingsFor(sameDay, utc).isEmpty())
    }

    @Test fun severalDrillsJoinATrainingInTheOrderPlayed() {
        val training = SessionRecord("T", 0, 1_000, 100, 600, id = "t")
        val later = SessionRecord("Later", 5_000, 6_000, 20, 300, training = false, id = "b")
        val earlier = SessionRecord("Earlier", 2_000, 3_000, 10, 200, training = false, id = "a")
        val other = SessionRecord("Other", 7_000, 8_000, 5, 100, training = false, id = "c")
        val history = listOf(later, other, training, earlier)
        val joined = history.addingDrills(listOf("b", "a"), "t")
        assertEquals(listOf("c", "t"), joined.map { it.id })
        val merged = joined.single { it.id == "t" }
        assertEquals(130, merged.balls)
        assertEquals(listOf("Earlier", "Later"), merged.drills.map { it.name })
        assertSame(history, history.addingDrills(listOf("b"), "missing"))
        assertSame(history, history.addingDrills(listOf("t"), "t"))
    }

    @Test fun selectedDrillsOfferOnlyTrainingsEachOfThemCanJoin() {
        val utc = java.time.ZoneOffset.UTC
        val day = 86_400_000L
        val monday = SessionRecord("Monday", 9 * day, 9 * day + 1_000, 5, 1)
        val tuesday = SessionRecord("Tuesday", 10 * day, 10 * day + 1_000, 5, 1)
        val tuesdayDrill = SessionRecord("D1", 10 * day + 5_000, 10 * day + 6_000, 5, 1, training = false)
        val wednesdayDrill = SessionRecord("D2", 11 * day + 5_000, 11 * day + 6_000, 5, 1, training = false)
        val history = listOf(monday, tuesday, tuesdayDrill, wednesdayDrill)
        assertEquals(listOf(tuesday, monday), history.trainingsForAll(listOf(tuesdayDrill), utc))
        assertEquals(listOf(tuesday), history.trainingsForAll(listOf(tuesdayDrill, wednesdayDrill), utc))
        assertTrue(history.trainingsForAll(listOf(tuesdayDrill, tuesday), utc).isEmpty())
        assertTrue(history.trainingsForAll(emptyList(), utc).isEmpty())
    }

    @Test fun ballsAddUpDayByDayOldestFirst() {
        val utc = java.time.ZoneOffset.UTC
        val day = 86_400_000L
        val history = listOf(SessionRecord("B", 3 * day + 10, 3 * day + 20, 30, 1),
            SessionRecord("A", day, day + 10, 100, 1), SessionRecord("C", 3 * day, 3 * day + 5, 20, 1, training = false))
        val start = java.time.LocalDate.ofEpochDay(0)
        assertEquals(listOf(BallsPoint(start.plusDays(1), 100), BallsPoint(start.plusDays(3), 150)), history.ballsOverTime(utc))
        assertTrue(emptyList<SessionRecord>().ballsOverTime(utc).isEmpty())
    }

    @Test fun theBallScaleUsesRoundStepsThatCoverTheTotal() {
        assertEquals(listOf(0), ballTicks(0))
        assertEquals(listOf(0, 2, 4, 6), ballTicks(5))
        assertEquals(listOf(0, 50, 100), ballTicks(96))
        assertEquals(listOf(0, 200, 400, 600), ballTicks(412))
        assertEquals(listOf(0, 5_000, 10_000, 15_000), ballTicks(12_480))
        assertEquals(listOf(0, 1_000, 2_000, 3_000), ballTicks(3_000))
    }

    @Test fun chartDateTicksAdaptFromDaysToWeeksMonthsAndYears() {
        val today = java.time.LocalDate.of(2026, 12, 28)
        val week = chartDateTicks(today.minusDays(6), today, maxTicks = 6)
        assertEquals(listOf(today.minusDays(6), today.minusDays(4), today.minusDays(2), today), week.map { it.day })
        assertTrue(week.all { it.style == DateTickStyle.DayMonth })

        val month = chartDateTicks(today.minusDays(29), today, maxTicks = 6)
        assertEquals(5, month.size)
        assertEquals(7L, java.time.temporal.ChronoUnit.DAYS.between(month[0].day, month[1].day))

        val sixMonths = chartDateTicks(today.minusMonths(6), today, maxTicks = 6)
        assertEquals(listOf(7, 8, 9, 10, 11, 12), sixMonths.map { it.day.monthValue })
        assertTrue(sixMonths.all { it.day.dayOfMonth == 1 && it.style == DateTickStyle.Month })

        val oneYear = chartDateTicks(today.minusYears(1), today, maxTicks = 6)
        assertEquals(listOf(1, 3, 5, 7, 9, 11), oneYear.map { it.day.monthValue })
        assertEquals(DateTickStyle.MonthYear, oneYear.first().style)

        val fourYears = chartDateTicks(java.time.LocalDate.of(2023, 1, 1), today, maxTicks = 6)
        assertEquals(listOf(2023, 2024, 2025, 2026), fourYears.map { it.day.year })
        assertTrue(fourYears.all { it.style == DateTickStyle.Year })
    }

    @Test fun historyRangeFiltersRecordsFromStartDay() {
        val utc = java.time.ZoneOffset.UTC
        val today = java.time.LocalDate.of(2026, 12, 28)
        fun at(day: java.time.LocalDate) = day.atStartOfDay(utc).toInstant().toEpochMilli() + 3_600_000L
        val old = SessionRecord("Old", at(today.minusDays(40)), at(today.minusDays(40)) + 1_000, 100, 1_000)
        val recent = SessionRecord("Recent", at(today.minusDays(5)), at(today.minusDays(5)) + 1_000, 50, 1_000)
        val records = listOf(old, recent)
        assertEquals(listOf(recent), records.inRange(HistoryRange.Week, today, utc))
        assertEquals(listOf(recent), records.inRange(HistoryRange.Month, today, utc))
        assertEquals(records, records.inRange(HistoryRange.ThreeMonths, today, utc))
        assertEquals(records, records.inRange(HistoryRange.All, today, utc))
    }

    @Test fun recordsSavedBeforeDrillsWereKeptStillLoad() {
        val format = kotlinx.serialization.json.Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val saved = """[{"name":"Advanced","startedAt":1,"endedAt":2,"balls":12,"ms":3,"tags":["Net"],"training":true,""" +
            """"drillsPlayed":1,"drillCount":7,"cover":null,"sourceId":"t","id":"r1"}]"""
        val records = format.decodeFromString<List<SessionRecord>>(saved)
        assertEquals("r1", records.single().id)
        assertTrue(records.single().drills.isEmpty())
    }

    @Test fun placeInTracksCurrentDrillAndPlayedDrillsLeftBehind() {
        val outing = Outing("t", "b", startedAt = 0).add("a", 3, 1_000, now = 10).add("b", 2, 1_000, now = 20)
        assertEquals(TrainingPlace(current = 1, done = setOf(0)), outing.placeIn(items))
        assertNull(outing.placeIn(emptyList()))
        assertEquals(TrainingPlace(current = 0, done = setOf(1)), outing.copy(entryId = "missing").placeIn(items))
    }

    @Test fun totalsAddUpTimeBallsAndSessions() {
        val records = listOf(SessionRecord("A", 0, 1, 10, 60_000), SessionRecord("B", 0, 1, 5, 3_600_000, training = false))
        assertEquals(HistoryTotals(3_660_000, 3_660_000, 15, 2), records.totals())
        assertEquals("1h 01m 00s", durationText(3_660_000))
        assertEquals("45m 00s", durationText(45 * 60_000))
    }
}
