package y1.advanced.app.ui.session

import y1.advanced.app.data.Drill
import y1.advanced.app.data.Step
import y1.advanced.app.data.SessionProgress
import y1.advanced.app.navigation.SessionDetails
import y1.advanced.app.machine.ControlState
import y1.advanced.app.machine.FeedState
import y1.advanced.app.machine.LinkState
import y1.advanced.app.machine.Y1Command
import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.*
import org.junit.Test

class TrainingSessionViewModelTest {
    private val plan = prepareTraining(Drill("3 → 4 → 3", steps = listOf(Step(3, id = "a"), Step(4, id = "b"), Step(3, count = 3, id = "c"))), null, 42)
    private val program = plan.program.getOrThrow()
    private val loaded = ControlState(available = true, program = program)
    private val connected = LinkState(connected = "Test Y1")

    @Test fun changingPaceAndReducingCountKeepsProgressAndAdvancesCompletedShots() {
        val steps = listOf(Step(3, count = 3, feed = 1), Step(3, feed = 9))
        val session = prepareTraining(Drill("Test", steps = steps), null, 0)
        val model = session.sessionModel(SavedStateHandle(), null, null)
        model.togglePreview(0)
        model.pauseClock(16_250)
        model.syncSequence(listOf(steps.first().copy(feed = 9), steps.last()), 18_000)
        assertEquals(1_250L, model.state.value.clock.partialMs)
        model.syncSequence(listOf(steps.first().copy(count = 1), steps.last()), 20_000)
        val state = model.state.value
        assertEquals(1, state.clock.visit)
        assertEquals(0, state.clock.ballsAtVisit)
        assertEquals(1L, state.clock.total)
        assertEquals(16_250L, state.clock.runMs)
        assertEquals(listOf(1, 1), model.visits(state).map { it.count })
        assertNull(state.clock.sinceMs)
    }

    @Test fun nextWaitsForIdleAndLinkLossCancelsIt() {
        val model = plan.sessionModel(SavedStateHandle(), null) { 0L }
        assertTrue(model.requestLeave(PendingLeave.Next, loaded, true, FeedState.Idle))
        assertNull(model.leaveAfterReport(true, loaded.copy(leaving = true), true, FeedState.Idle))
        assertEquals(PendingLeave.Next, model.leaveAfterReport(true, ControlState(leaving = true), true, FeedState.Idle))
        assertNull(model.pendingLeave.value)

        assertTrue(model.requestLeave(PendingLeave.Finish, loaded, true, FeedState.Idle))
        assertNull(model.leaveAfterReport(true, ControlState(), false, FeedState.Unknown))
        assertNull(model.pendingLeave.value)
        assertFalse(model.requestLeave(PendingLeave.Back, loaded, false, FeedState.Unknown))
    }

    @Test fun allLeaveActionsWaitForIdleEvenAfterLosingTheDrill() {
        for (action in PendingLeave.entries) for (feed in listOf(FeedState.Active, FeedState.Paused)) {
            val model = plan.sessionModel(SavedStateHandle(), null) { 0L }
            val lost = ControlState(available = true)
            assertTrue(model.requestLeave(action, lost, true, feed))
            val leaving = lost.copy(leaving = true)
            assertNull(model.leaveAfterReport(true, leaving, true, feed))
            assertNull(model.leaveAfterReport(true, leaving, true, FeedState.Unknown))
            assertNull(model.leaveAfterReport(true, leaving.copy(pending = Y1Command.Exit), true, FeedState.Idle))
            assertEquals(action, model.leaveAfterReport(true, leaving, true, FeedState.Idle))
            assertTrue(model.requestLeave(action, lost, true, feed))
            assertNull(model.leaveAfterReport(true, leaving.stopUnconfirmed(), true, feed))
            assertNull(model.pendingLeave.value)
        }
    }

    @Test fun aReloadPlaysOnlyOnceAndNeverAfterALinkDrop() {
        val model = plan.sessionModel(SavedStateHandle(), null) { 0L }
        val applying = loaded.copy(pending = Y1Command.Apply)
        model.reloaded(5)
        assertFalse(model.playAfterReport(true, program, connected, applying, true))
        assertFalse(model.playAfterReport(true, program, connected, loaded, false))
        assertTrue(model.playAfterReport(true, program, connected, loaded, true))
        assertFalse(model.playAfterReport(true, program, connected, loaded, true))
        model.reloaded(1)
        assertFalse(model.playAfterReport(true, program, LinkState(), ControlState(), true))
        assertFalse(model.playAfterReport(true, program, connected, loaded, true))
    }

    @Test fun reloadAndRepeatedReportsCreditOnlyNewBallsAndTime() {
        val model = plan.sessionModel(SavedStateHandle(), null) { 100L }
        val reported = mutableListOf<Pair<Int, Long>>()
        val report: (Int, Long) -> Unit = { balls, ms -> reported.add(balls to ms) }
        model.countReported(3)
        model.reportProgress(null, 1100L, report)
        model.reloaded(3)
        model.reportProgress(null, 1100L, report)
        model.reportProgress(2, 2100L, report)
        model.reportProgress(2, 2100L, report)
        assertEquals(listOf(3 to 1000L, 2 to 1000L), reported)
    }

    @Test fun recoveredTrainingCreditsOnlyNewProgressAndKeepsExplicitUnlimited() {
        val progress = SessionProgress(null, 3, 2000, false, null, null)
        val details = SessionDetails(SavedStateHandle(), plan.drill, null, 42, null, 15, progress)
        assertNull(details.ballLimit.value)
        val model = plan.sessionModel(SavedStateHandle(), null, progress) { 500L }
        assertFalse(model.playWhenLoaded.value)
        assertEquals(3L, model.state.value.machineCount(null))
        assertEquals(2000L, model.state.value.clock.elapsedAt(500L))
        val reported = mutableListOf<Pair<Int, Long>>()
        val report: (Int, Long) -> Unit = { balls, ms -> reported.add(balls to ms) }
        model.reportProgress(null, 500L, report)
        model.reloaded(0)
        model.reportProgress(1, 1500L, report)
        model.reportProgress(1, 1500L, report)
        assertEquals(listOf(1 to 1000L), reported)
        assertEquals(4L, model.state.value.machineCount(1))
        assertNull(plan.sessionModel(SavedStateHandle(), null, progress).state.value.machineCount(null))
    }
}
