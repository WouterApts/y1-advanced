package y1.advanced.app.devtools

import y1.advanced.app.machine.FeedReport
import y1.advanced.app.machine.FeedState
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FeedTimingTest {
    private val second = 1_000_000_000L

    @Test fun programPlaysSpeedOneAtEveryFeedSlowestFirstThreeBallsEach() {
        val program = feedTimingProgram()
        assertEquals(10, program.entries.size)
        assertEquals((9 downTo 0).toList(), program.entries.map { it.timing })
        assertTrue(program.entries.all { it.count == 3 && it.wheelA == 154 && it.wheelB == 154 && it.pan == 2100 })
        assertEquals(program.entries.indices.toList(), program.entries.map { it.selectionIndex })
        assertEquals(30, FeedTiming.balls)
        assertEquals(1, FeedTiming.feedOf(2))
        assertEquals(2, FeedTiming.feedOf(3))
        assertEquals(1, FeedTiming.ballAtFeed(3))
    }

    @Test fun gapsCountFromPlayThenFromTheBallBefore() {
        val run = FeedTimingRun(File("x"), 0L, playAt = 1 * second,
            balls = listOf(MarkedBall(5 * second), MarkedBall(null), MarkedBall(20 * second), MarkedBall(29 * second)))
        assertEquals(4.0, run.gap(0)!!, 1e-9)
        assertNull("A missed ball has no time", run.gap(1))
        assertNull("Nor has the gap after it", run.gap(2))
        assertEquals(9.0, run.gap(3)!!, 1e-9)
    }

    @Test fun lagsSkipTheStaleCounterSentAsPlayStarts() {
        fun report(at: Double, count: Long?, visit: Int = 0) =
            TimedReport((at * second).toLong(), FeedReport(FeedState.Active, visitIndex = visit, visitCount = 10, programCount = count))
        val run = FeedTimingRun(File("x"), 0L, playAt = 0L,
            balls = listOf(4.0, 13.0, 22.0, 30.0).map { MarkedBall((it * second).toLong()) },
            reports = listOf(
                // The previous run's counter, repeated as the Y1 starts.
                report(.04, 4),
                report(13.2, 1), report(22.1, 2), report(30.3, 3, visit = 1), report(38.0, 4, visit = 1)))
        // Count 1 arrived with the second ball, so the first ball's report trails its press by 9.2 s.
        assertEquals(9.2, run.countLag(0)!!, 1e-6)
        assertEquals(.3, run.targetLag(1)!!, 1e-6)
        assertEquals("The stale 4 is not ball 4's report", 8.0, run.countLag(3)!!, 1e-6)
        val first = run.rows().first()
        assertEquals(1, first.feed)
        assertEquals(listOf(4.0, 9.0, 9.0), first.gaps.map { it!! }.map { Math.round(it * 1000) / 1000.0 })
        assertNull("The first visit plays from the start", first.targetLag)
    }

    @Test fun runIsDoneAfterEveryBallIsMarked() {
        val run = FeedTimingRun(File("x"), 0L, balls = List(29) { MarkedBall(it.toLong()) })
        assertFalse(run.done)
        assertTrue(run.copy(balls = run.balls + MarkedBall(null)).done)
    }
}
