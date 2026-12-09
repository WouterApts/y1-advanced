package y1.advanced.app.ui.session

import y1.advanced.app.data.Drill
import y1.advanced.app.data.Step
import y1.advanced.app.machine.ControlState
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

    @Test fun nextWaitsForIdleAndLinkLossCancelsIt() {
        val model = plan.sessionModel(SavedStateHandle(), null) { 0L }
        assertTrue(model.requestLeave(PendingLeave.Next, loaded, true))
        assertNull(model.leaveAfterReport(true, loaded.copy(leaving = true), true))
        assertEquals(PendingLeave.Next, model.leaveAfterReport(true, ControlState(leaving = true), true))
        assertNull(model.pendingLeave.value)

        assertTrue(model.requestLeave(PendingLeave.Finish, loaded, true))
        assertNull(model.leaveAfterReport(true, ControlState(), false))
        assertNull(model.pendingLeave.value)
        assertFalse(model.requestLeave(PendingLeave.Back, loaded, false))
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
}
