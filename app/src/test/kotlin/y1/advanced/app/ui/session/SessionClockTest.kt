package y1.advanced.app.ui.session

import y1.advanced.app.data.Drill
import y1.advanced.app.data.SessionVisit
import y1.advanced.app.data.Step
import y1.advanced.app.machine.FeedReport
import y1.advanced.app.machine.FeedState
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.machine.noBallAlert
import org.junit.Assert.*
import org.junit.Test

class SessionClockTest {
    @Test fun visitsRepeatInOrderAtEachVisitsFeedPace() {
        val visits = listOf(SessionVisit(9, count = 2), SessionVisit(1))
        val clock = SessionClock(sinceMs = 100)
        assertEquals(0L, clock.at(3099, visits).total)
        val first = clock.at(3100, visits)
        assertEquals(1, first.ballsAtVisit)
        assertEquals(2500L, first.remainingMs(visits))
        val second = first.at(5600, visits)
        assertEquals(1, second.visit)
        assertEquals(11_000L, second.remainingMs(visits))
        val nextCycle = second.at(16600, visits)
        assertEquals(3L, nextCycle.total)
        assertEquals(0, nextCycle.visit)
        assertEquals(3000L, nextCycle.remainingMs(visits))
        assertEquals(nextCycle, clock.at(16600, visits))
    }

    @Test fun previewWaitsMatchTheGapsRecordedOnCourt() {
        // Median seconds between ball reports on 16 December 2026: Feed, new shot, second ball of the same shot.
        val recorded = listOf(Triple(1, 10.98, 10.46), Triple(3, 8.97, null), Triple(4, 7.98, null), Triple(5, 6.96, 6.48),
            Triple(7, 4.98, null), Triple(8, 3.98, null), Triple(9, 3.04, 2.49))
        for ((feed, shot, repeat) in recorded) {
            assertEquals("Feed $feed", shot, SessionVisit(feed).waitMs(0) / 1000.0, .05)
            if (repeat != null) assertEquals("Feed $feed repeat", repeat, SessionVisit(feed).waitMs(1) / 1000.0, .05)
        }
        for (feed in ProgramLevels.feed) assertEquals(ProgramLevels.seconds(feed) * 1000L, SessionVisit(feed).waitMs(0))
    }

    @Test fun aVisitLastsAsLongAsItsBalls() {
        for (feed in ProgramLevels.feed) for (count in 1..19) for (extra in 0..3) {
            val visit = SessionVisit(feed, count, extra)
            assertEquals((0 until count).sumOf { visit.waitMs(it) }, visit.durationMs)
            assertEquals(count.toLong(), SessionClock(sinceMs = 0).at(visit.durationMs, listOf(visit)).total)
            assertEquals(count - 1L, SessionClock(sinceMs = 0).at(visit.durationMs - 1, listOf(visit)).total)
        }
    }

    @Test fun pauseAndFeedChangeKeepTheCountAndFractionOfTheNextBall() {
        val slow = SessionVisit(1)
        val fast = SessionVisit(9)
        val paused = SessionClock(sinceMs = 0).at(27_500, listOf(slow)).copy(sinceMs = null)
        assertEquals(2L, paused.total)
        assertEquals(paused, paused.at(85_000, listOf(slow)))
        val resumed = paused.changePace(slow, fast).copy(sinceMs = 90_000)
        assertEquals(1500L, resumed.remainingMs(listOf(fast)))
        assertEquals(2L, resumed.at(91_499, listOf(fast)).total)
        assertEquals(3L, resumed.at(91_500, listOf(fast)).total)
    }

    @Test fun delayedUpdateMatchesIndividualBallUpdatesWithRepeatPlacements() {
        val visits = listOf(SessionVisit(2), SessionVisit(6, count = 3), SessionVisit(8))
        val start = SessionClock(sinceMs = 0)
        val finish = 1_000_000L
        var clock = start
        for (now in 300L..finish step 300) clock = clock.at(now, visits)
        assertEquals(clock.at(finish, visits), start.at(finish, visits))
    }

    @Test fun machineClockAccumulatesOnlyConfirmedActiveTimeAcrossReports() {
        val active = FeedReport.decode(byteArrayOf(0x18, 0x01, 0x28, 0x02))
        val idle = FeedReport.decode(byteArrayOf(0x18, 0x03))
        val unknown = FeedReport.decode(byteArrayOf(0x18, 0x01, 0x28))
        assertEquals(FeedState.Unknown, unknown)
        val playing = FeedReport().update(active, 2000).update(active, 2500)
        val stopped = playing.update(idle, 6000)
        assertEquals(4000L, stopped.elapsedAt(20000))
        val interrupted = stopped.update(active, 25000).update(unknown, 26000)
        assertEquals(5000L, interrupted.elapsedAt(60000))
    }

    @Test fun programProgressKeepsTheClockRunningUntilTheMachineReportsPause() {
        fun report(vararg bytes: Int) = FeedReport.decode(bytes.map { it.toByte() }.toByteArray())
        assertEquals(FeedState.Active, report(0x18,1,0x28,3))
        assertEquals(FeedState.Active, report(0x18,1,0x28,3,0x30,1,0x38,1))
        assertEquals(FeedState.Active, report(0x18,1,0x20,1,0x28,3,0x30,2,0x38,1))
        assertEquals(FeedState.Paused, report(0x18,2,0x20,1,0x28,3,0x30,2,0x38,1))
        assertEquals(FeedState.Paused, report(0x18,2,0x28,3,0x30,4))
        assertEquals(FeedState.Unknown, report(0x18,1,0x28,3,0x30,2,0x38))
        assertEquals(FeedState.Unknown, report(0x18,1,0x28,0x80))
    }

    @Test fun reportsFollowProtobufRulesInsteadOfOneRecordedLayout() {
        fun parse(hex: String) = FeedReport().update(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), 0)
        val third = FeedReport(FeedState.Active, visitIndex = 1, visitCount = 3, programCount = 2, countAtVisit = 1)
        assertEquals(third, parse("18012001280330023801"))
        for (same in listOf(
            "38013002280320011801", // Another order.
            "180120012803300238014005", // Then field 8, a number.
            "0a03616263" + "18012001280330023801", // Field 1, text, first.
            "18012001" + "4901020304050607080d01020304" + "280330023801", // Fixed 64 and 32 bit fields between them.
            "18012001280330023801" + "f8ffffff0f" + "ffffffffffffffffff01", // The highest field number and value.
        )) assertEquals(same, third, parse(same))
        // Zeros are left out, so a state can come alone, and Idle can still carry the last progress.
        assertEquals(FeedReport(FeedState.Active, visitIndex = 0), parse("1801"))
        assertEquals(FeedReport(FeedState.Paused, visitIndex = 0), parse("1802"))
        assertEquals(FeedReport(FeedState.Paused, visitIndex = 0, visitCount = 3, countAtVisit = 1), parse("180228033801"))
        assertEquals(FeedReport(FeedState.Idle), parse("18032001280330023801"))
        assertNull(parse("1801").visitFor(3))
        for (bad in listOf(
            "", "28033002", // No state.
            "1800", "1804", "188102", // A state we do not know.
            "18", "180120", "18012803300238", // Cut off.
            "1801280330024a05ff", "180128034901", // Cut off inside an unknown field.
            "18012a0101", "1d01000000", // A known field of another type.
            "18012880808080" + "10", // More than 32 bits.
            "18818080808080808080" + "02", "1801408080808080808080" + "8002", // More than 64 bits.
            "18010001", "18014b4c", "1801" + "ff".repeat(11), // Field 0, a group, an endless number.
        )) assertEquals(bad, FeedReport(), parse(bad))
    }

    @Test fun elapsedTimeCountsOnlyWhilePlaying() {
        val visits = listOf(SessionVisit(9))
        val paused = SessionClock(sinceMs = 0).at(4_000, visits).copy(sinceMs = null)
        assertEquals(4_000L, paused.elapsedAt(60_000))
        val resumed = paused.copy(sinceMs = 60_000)
        assertEquals(6_500L, resumed.elapsedAt(62_500))
        assertEquals(6_500L, resumed.at(62_500, visits).elapsedAt(62_500))
        assertEquals("1:05", elapsedText(65_999))
        assertEquals("1:00:01", elapsedText(3_601_000))
    }

    @Test fun twoTargetLoopUsesTheReportedVisitAcrossPauseAndResume() {
        var report = FeedReport()
        fun update(hex: String, at: Long): Int? {
            report = report.update(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), at)
            return report.visitFor(2)
        }
        assertNull(update("1801200228023002", 0)) // Old index in the first active report.
        assertEquals(0, update("1801280230013801", 8500))
        assertEquals(1, update("1802200128023001", 12000))
        assertEquals(1, update("1801200128023001", 17000))
        assertEquals(1, update("18012001280230023801", 21500))
        assertEquals(0, update("1801280230033801", 30500))
        assertEquals(0, update("1802280230033801", 31000))
        assertNull(report.visitFor(3))
        assertEquals(26000L, report.elapsedAt(32000))
        assertNull(update("1803", 33000))
    }

    @Test fun repeatedTargetKeepsItsOwnVisitIndex() {
        val third = FeedReport().update(byteArrayOf(0x18, 1, 0x20, 2, 0x28, 3, 0x30, 4, 0x38, 2), 1000L)
        assertEquals(2, third.visitFor(3))
        val first = third.update(byteArrayOf(0x18, 1, 0x28, 3), 2000L)
        assertEquals(0, first.visitFor(3))
        assertEquals(1000L, first.elapsedAt(2000L))
    }

    @Test fun noBallAlertFollowsTheRecordedValues() {
        assertEquals(true, noBallAlert(byteArrayOf(0x18, 0x01)))
        assertEquals(false, noBallAlert(byteArrayOf()))
        assertNull(noBallAlert(byteArrayOf(0x18, 0x03)))
    }

    @Test fun dynamicFeedChangeUpdatesEveryReplicaOfSelectedNodeAndScalesActiveReplica() {
        // Generated route: node 0, node 1, node 0, node 2, node 0.
        val visits = listOf(SessionVisit(1), SessionVisit(5), SessionVisit(1), SessionVisit(3), SessionVisit(1))
        val visitNodes = listOf(0, 1, 0, 2, 0)
        val feeds = intArrayOf(1, 5, 1, 3, 1)
        // Halfway through the first ball of visit 0 (node 0, feed 1 = 11_000 ms).
        val clock = SessionClock(sinceMs = 0)
        val (updatedFeeds, updatedClock) = changeSessionFeed(visits, feeds, clock, 5_500L, selected = 0, feed = 9, visitNodes)
        assertArrayEquals(intArrayOf(9, 5, 9, 3, 9), updatedFeeds)
        // Half of feed 9 (3_000 ms) remains = 1_500 ms.
        assertEquals(1500L, updatedClock.remainingMs(visits.mapIndexed { i, v -> v.copy(feed = updatedFeeds[i]) }))

        // Changing a node that isn't playing updates all its copies without scaling the active visit's clock.
        val nextVisits = visits.mapIndexed { i, v -> v.copy(feed = updatedFeeds[i]) }
        val (otherFeeds, otherClock) = changeSessionFeed(nextVisits, updatedFeeds, updatedClock, 5_500L, selected = 1, feed = 8, visitNodes)
        assertArrayEquals(intArrayOf(9, 8, 9, 3, 9), otherFeeds)
        assertEquals(1500L, otherClock.remainingMs(nextVisits.mapIndexed { i, v -> v.copy(feed = otherFeeds[i]) }))
    }

    @Test fun sequenceFeedChangeUpdatesOnlyTheSelectedVisit() {
        val visits = listOf(SessionVisit(4), SessionVisit(4), SessionVisit(4))
        val feeds = intArrayOf(4, 4, 4)
        val (updatedFeeds, _) = changeSessionFeed(visits, feeds, SessionClock(sinceMs = 0), 0L, selected = 1, feed = 7)
        assertArrayEquals(intArrayOf(4, 7, 4), updatedFeeds)
    }

    @Test fun clockGuardsOutOfBoundsVisitAndEmptyVisits() {
        val single = listOf(SessionVisit(9, count = 1))
        val stale = SessionClock(total = 3, visit = 4, ballsAtVisit = 2, partialMs = 500, sinceMs = 1000, runMs = 5000)
        // An invalid visit drops the leftover partial time instead of subtracting it from visit 0.
        assertEquals(3000L, stale.remainingMs(single))
        val settled = stale.at(2000L, single)
        assertEquals(0, settled.visit)
        assertEquals(0, settled.ballsAtVisit)
        assertEquals(1000L, settled.partialMs)
        assertEquals(3L, settled.total)
        val launched = stale.at(4000L, single)
        assertEquals(4L, launched.total)
        assertEquals(0L, stale.remainingMs(emptyList()))
        assertEquals(0, stale.at(2000L, emptyList()).visit)
    }

    @Test fun pausedClockNormalizesStaleVisitAndOversizedPartialTime() {
        val single = listOf(SessionVisit(9, count = 2))
        val staleVisit = SessionClock(total = 4, visit = 3, ballsAtVisit = 1, partialMs = 900, sinceMs = null, runMs = 6000)
        val normalizedVisit = staleVisit.at(20_000L, single)
        assertEquals(0, normalizedVisit.visit)
        assertEquals(0, normalizedVisit.ballsAtVisit)
        assertEquals(0L, normalizedVisit.partialMs)
        assertNull(normalizedVisit.sinceMs)
        assertEquals(4L, normalizedVisit.total)

        val staleBalls = SessionClock(total = 4, visit = 0, ballsAtVisit = 5, partialMs = 400, sinceMs = null, runMs = 6000)
        val normalizedBalls = staleBalls.at(20_000L, single)
        assertEquals(0, normalizedBalls.ballsAtVisit)
        assertEquals(0L, normalizedBalls.partialMs)

        val oversizedPartial = SessionClock(total = 1, visit = 0, ballsAtVisit = 0, partialMs = 99_000, sinceMs = null)
        assertEquals(3000L, oversizedPartial.remainingMs(single))
        assertEquals(0L, oversizedPartial.normalized(single).partialMs)

        // A Feed change on a paused stale clock carries no invalid indices.
        val (feeds, afterFeed) = changeSessionFeed(single, intArrayOf(9), staleVisit, 20_000L, selected = 0, feed = 1)
        assertArrayEquals(intArrayOf(1), feeds)
        assertEquals(0, afterFeed.visit)
        assertEquals(0, afterFeed.ballsAtVisit)
        assertEquals(0L, afterFeed.partialMs)
    }

    @Test fun changePaceScalesAndClampsPartialTime() {
        val slow = SessionVisit(1)
        val fast = SessionVisit(9)
        val mid = SessionClock(partialMs = 5_500L).changePace(slow, fast)
        assertEquals(1_500L, mid.partialMs)
        val clampedHigh = SessionClock(partialMs = 99_000L).changePace(slow, fast)
        assertEquals(3_000L, clampedHigh.partialMs)
        val clampedLow = SessionClock(partialMs = -200L).changePace(slow, fast)
        assertEquals(0L, clampedLow.partialMs)
        // Halfway to a second ball of the same shot, which has the shorter wait.
        val repeat = SessionClock(ballsAtVisit = 1, partialMs = 5_250L).changePace(slow, fast)
        assertEquals(1_250L, repeat.partialMs)
    }

    @Test fun sessionStateFingerprintResetsMismatchAndPausesOnRestore() {
        val drillA = Drill("Drill A", id = "drill-a", steps = listOf(Step(1, feed = 5), Step(3, feed = 7)))
        val drillB = Drill("Drill B", id = "drill-b", steps = listOf(Step(2, feed = 5), Step(4, feed = 7)))
        val visitsA = listOf(SessionVisit(5), SessionVisit(7))
        val visitsB = listOf(SessionVisit(5), SessionVisit(7))
        val fpA = sessionFingerprint(drillA, null, visitsA, null, emptyList())
        val fpB = sessionFingerprint(drillB, null, visitsB, null, emptyList())
        assertNotEquals(fpA, fpB)

        val running = SessionState(
            fingerprint = fpA,
            feeds = intArrayOf(9, 7),
            nodeFeeds = IntArray(0),
            selected = 1,
            clock = SessionClock(total = 1, visit = 0, ballsAtVisit = 0, partialMs = 0, sinceMs = 1_000L, runMs = 2_000L),
            played = true
        )
        val saved = prepareSessionStateForSave(running, visitsA, now = 4_000L)
        assertNull(saved.clock.sinceMs)
        assertEquals(5_000L, saved.clock.runMs)
        // Visit 0 (feed 9 = 3000 ms) launches ball #2 at the moment of saving.
        assertEquals(2L, saved.clock.total)

        // A matching fingerprint restores paused in preview mode, even from a running clock.
        val restoredPreview = restoreSessionState(running, fpA, visitsA, null, 0, machineBaselineMs = null)
        assertNull(restoredPreview.clock.sinceMs)
        assertArrayEquals(intArrayOf(9, 7), restoredPreview.feeds)
        assertEquals(1, restoredPreview.selected)
        assertTrue(restoredPreview.played)

        // Y1 mode re-anchors sinceMs to the live feed report baseline.
        val restoredY1 = restoreSessionState(saved, fpA, visitsA, null, 0, machineBaselineMs = 12_000L)
        assertEquals(12_000L, restoredY1.clock.sinceMs)
        assertEquals(5_000L, restoredY1.clock.runMs)

        // A different drill with the same visit count fails the fingerprint check and resets.
        val mismatched = restoreSessionState(saved, fpB, visitsB, null, 0, machineBaselineMs = null)
        assertEquals(fpB, mismatched.fingerprint)
        assertArrayEquals(intArrayOf(5, 7), mismatched.feeds)
        assertEquals(0L, mismatched.clock.total)
        assertEquals(0L, mismatched.clock.runMs)
        assertFalse(mismatched.played)
    }

    @Test fun feedChangeRealignsMismatchedFeedArrayAndHandlesEmptyVisits() {
        val visits = listOf(SessionVisit(3), SessionVisit(5), SessionVisit(7))
        val (fromShort, _) = changeSessionFeed(visits, intArrayOf(3), SessionClock(sinceMs = 0), 0L, selected = 2, feed = 9)
        assertArrayEquals(intArrayOf(3, 5, 9), fromShort)
        val (fromLong, _) = changeSessionFeed(visits, intArrayOf(3, 5, 7, 8, 9), SessionClock(sinceMs = 0), 0L, selected = 0, feed = 2)
        assertArrayEquals(intArrayOf(2, 5, 7), fromLong)
        val (emptyFeeds, _) = changeSessionFeed(emptyList(), intArrayOf(3), SessionClock(sinceMs = 0), 0L, selected = 0, feed = 6)
        assertArrayEquals(IntArray(0), emptyFeeds)
    }
}
