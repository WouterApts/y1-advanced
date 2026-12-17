package y1.advanced.app.machine

/** The writes that load a drill and control playback. */
internal enum class Y1Command(val channel: String, private val code: Int?, val expected: FeedState? = null) {
    Apply("fff5", null), TestShot("fff5", null), TestPlay("fff1", 1, FeedState.Active),
    Play("fff1", 1, FeedState.Active), Pause("fff1", 3, FeedState.Paused),
    Exit("fff1", 2, FeedState.Idle), Acknowledge("fff3", 0);

    val isTest get() = this == TestShot || this == TestPlay

    fun payload(program: Y1Program?) = code?.let { byteArrayOf(0x18, it.toByte()) } ?: requireNotNull(program).payload()
}

// Firmware 1.2.11 ignores Pause sent within ~0.3 s of a ball report, so hold it past this window.
internal const val PauseGuardMs = 1000L

/** Which command is waiting for the Y1, and which commands the Y1's state allows. */
internal data class ControlState(
    val available: Boolean = false,
    val program: Y1Program? = null,
    val pending: Y1Command? = null,
    val sent: Boolean = false,
    val testPlayAt: Long = 0L,
    val acknowledged: Boolean = false,
    val observed: Boolean = false,
    val leaving: Boolean = false,
    val y1Count: Long? = null,
    val lastBallAt: Long? = null,
    val canRetryPause: Boolean = false,
    val retryingPause: Boolean = false,
) {
    val configured get() = program != null && pending != Y1Command.Apply && pending?.isTest != true

    fun testingShot(feed: FeedState) = pending?.isTest == true || (!configured && feed == FeedState.Active)

    fun writeDelayMs(now: Long): Long {
        if (pending == Y1Command.TestPlay && !sent) return (testPlayAt - now).coerceAtLeast(0L)
        if (pending != Y1Command.Pause || sent) return 0L
        val last = lastBallAt ?: return 0L
        return (PauseGuardMs - (now - last).coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    fun permits(command: Y1Command, feed: FeedState, alert: Boolean): Boolean {
        if (!available || pending != null) return false
        return when (command) {
            Y1Command.Apply, Y1Command.TestShot, Y1Command.TestPlay -> !leaving && !configured && !alert && feed == FeedState.Idle
            Y1Command.Play -> !leaving && configured && !alert && feed in listOf(FeedState.Idle, FeedState.Paused)
            Y1Command.Pause -> configured && feed == FeedState.Active
            Y1Command.Exit -> configured && feed in listOf(FeedState.Idle, FeedState.Paused)
            Y1Command.Acknowledge -> alert
        }
    }

    fun begin(command: Y1Command, feed: FeedState, alert: Boolean) =
        if (permits(command, feed, alert)) copy(
            pending = command,
            canRetryPause = false,
            retryingPause = false,
            lastBallAt = if (command == Y1Command.Apply || command == Y1Command.TestShot) null else lastBallAt,
        ) else this

    // A queued upload carries the new program. It was not loaded before this command.
    fun beforeWrite() = copy(pending = null, retryingPause = false, program = program.takeIf { configured })

    fun onWriteResponse(now: Long = 0L): ControlState {
        if (!sent) return this
        // Wait 500 ms between loading a test shot and sending Play, matching Neo.
        if (pending == Y1Command.TestShot)
            return copy(pending = Y1Command.TestPlay, sent = false, testPlayAt = now + 500L)
        return copy(acknowledged = true).settle()
    }

    fun onReport(report: FeedReport, previous: FeedReport, now: Long = 0L): ControlState {
        val next = onReport(report.state, previous.state)
        val count = report.programCount ?: return next
        val visits = program?.entries ?: return next
        if (!configured || report.visitFor(visits.size) == null) return next
        val ballAfterDroppedPause = y1Count == null && next.retryingPause &&
            previous.state == FeedState.Paused && report.state == FeedState.Active &&
            count != previous.programCount && (report.countAtVisit ?: 0L) > 0L
        // The first report after Play can still carry the previous program's counter.
        if (y1Count == null && !ballAfterDroppedPause) {
            val advanced = count != previous.programCount || report.countAtVisit != previous.countAtVisit
            if (previous.state != FeedState.Active || !advanced || (report.countAtVisit ?: 0) == 0L) return next
        }
        val advanced = y1Count == null || count > y1Count
        return next.copy(
            y1Count = count,
            lastBallAt = if (advanced) now else next.lastBallAt,
        )
    }

    fun onReport(feed: FeedState, previous: FeedState): ControlState {
        if (sent && pending?.expected != null) {
            return copy(observed = pending.expected == feed).settle()
        }
        // An idle that the app did not ask for ends the run, as in the empty-hopper sequence.
        if (feed == FeedState.Idle && previous != feed && configured)
            return copy(program = null, lastBallAt = null, canRetryPause = false, retryingPause = false)
        // Firmware 1.2.11 can acknowledge Pause and keep feeding; retry Pause once if Active returns unasked.
        if (feed == FeedState.Active && previous == FeedState.Paused && pending == null && configured && canRetryPause && !leaving)
            return copy(pending = Y1Command.Pause, canRetryPause = false, retryingPause = true)
        return this
    }

    private fun settle(): ControlState {
        val command = pending ?: return this
        if (!acknowledged || command.expected != null && !observed) return this
        val clearProgram = command == Y1Command.Exit || command == Y1Command.TestPlay
        return copy(
            program = program.takeUnless { clearProgram },
            pending = null,
            sent = false,
            testPlayAt = 0L,
            acknowledged = false,
            observed = false,
            canRetryPause = command == Y1Command.Pause && !retryingPause && !leaving,
            retryingPause = false,
            lastBallAt = if (clearProgram) null else lastBallAt,
        )
    }
}
