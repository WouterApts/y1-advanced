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
// A transient Idle can precede another ball. Require a second status after this interval.
private const val IdleConfirmationMs = 1000L

/** Which command is waiting for the Y1, and which commands the Y1's state allows. */
internal data class ControlState(
    val available: Boolean = false,
    val program: Y1Program? = null,
    val pending: Y1Command? = null,
    val sent: Boolean = false,
    val testPlayAt: Long = 0L,
    val acknowledged: Boolean = false,
    val observed: FeedState? = null,
    val leaving: Boolean = false,
    val idleCheckAt: Long? = null,
    val y1Count: Long? = null,
    val lastBallAt: Long? = null,
    val canRetryPause: Boolean = false,
    val retryingPause: Boolean = false,
    val stopFailed: Boolean = false,
    val unreadable: Int = 0,
) {
    val configured get() = program != null && pending != Y1Command.Apply && pending?.isTest != true

    // The last status could not be read. The state before it still decides how to stop, but nothing may start on it.
    val statusUnclear get() = unreadable > 0

    // Two in a row. The connection asks again after the first one, so this is more than a passing glitch.
    val statusLost get() = unreadable > 1

    // Another shot is refused until the Idle after this one is confirmed.
    fun testingShot(feed: FeedState) =
        pending?.isTest == true || !configured && (feed == FeedState.Active || idleCheckAt != null)

    // A reconnect or unsolicited Idle can lose the program while the wheels keep running.
    fun stopCommand(feed: FeedState) = when (feed) {
        FeedState.Active -> Y1Command.Pause
        FeedState.Paused -> Y1Command.Exit
        FeedState.Idle -> Y1Command.Exit.takeIf { configured }
        FeedState.Unknown -> null
    }

    fun mustStop(feed: FeedState) = configured || pending != null || idleCheckAt != null || stopCommand(feed) != null

    // Missing notifications and malformed ones both need a read. Never read over an outstanding write.
    fun needsStatusRead(askedAgain: Boolean) =
        acknowledged || pending == null && (idleCheckAt != null || statusUnclear && !askedAgain)

    fun pollDelayMs(now: Long) =
        if (idleCheckAt != null && pending == null && !statusUnclear) (idleCheckAt - now).coerceAtLeast(0L) else 5000L

    fun writeDelayMs(now: Long, waitingSince: Long = now): Long {
        if (pending == Y1Command.TestPlay && !sent) return (testPlayAt - now).coerceAtLeast(0L)
        if (pending != Y1Command.Pause || sent) return 0L
        val last = lastBallAt ?: return 0L
        // Even a stream of changing reports must not defer an unsent Pause indefinitely.
        return (minOf(last + PauseGuardMs, waitingSince + 2 * PauseGuardMs) - now).coerceIn(0L, PauseGuardMs)
    }

    fun permits(command: Y1Command, feed: FeedState, alert: Boolean): Boolean {
        if (!available || pending != null || idleCheckAt != null && command != Y1Command.Acknowledge) return false
        return when (command) {
            Y1Command.Apply, Y1Command.TestShot, Y1Command.TestPlay ->
                !leaving && !statusUnclear && !configured && !alert && feed == FeedState.Idle
            Y1Command.Play ->
                !leaving && !statusUnclear && configured && !alert && feed in listOf(FeedState.Idle, FeedState.Paused)
            Y1Command.Pause, Y1Command.Exit -> stopCommand(feed) == command
            Y1Command.Acknowledge -> alert
        }
    }

    fun begin(command: Y1Command, feed: FeedState, alert: Boolean): ControlState {
        if (!permits(command, feed, alert)) return this
        // Clearing the hopper alert does not change the user's playback request.
        if (command == Y1Command.Acknowledge) return copy(pending = command)
        return copy(
            pending = command,
            stopFailed = false,
            canRetryPause = false,
            retryingPause = false,
            lastBallAt = if (command == Y1Command.Apply || command == Y1Command.TestShot) null else lastBallAt,
        )
    }

    // A queued upload carries the new program. It was not loaded before this command.
    fun beforeWrite() = copy(pending = null, retryingPause = false, program = program.takeIf { configured })

    // A write response without the expected status leaves the transport usable for another stop.
    fun stopUnconfirmed() = copy(pending = null, sent = false, acknowledged = false, observed = null,
        leaving = false, retryingPause = false, canRetryPause = false, stopFailed = true,
        program = program.takeUnless { pending == Y1Command.Exit })

    fun onWriteResponse(now: Long = 0L): ControlState {
        if (!sent) return this
        if (pending == Y1Command.Acknowledge) return copy(pending = null, sent = false)
        // Wait 500 ms between loading a test shot and sending Play, matching Neo.
        if (pending == Y1Command.TestShot)
            return copy(pending = Y1Command.TestPlay, sent = false, testPlayAt = now + 500L)
        return copy(acknowledged = true).settle()
    }

    fun onUnreadable() = copy(unreadable = unreadable + 1)

    fun onReport(report: FeedReport, previous: FeedReport, now: Long = 0L): ControlState {
        if (statusUnclear) return copy(unreadable = 0).onReport(report, previous, now)
        val updated = onReport(report.state, previous.state)
        if (report.state == FeedState.Idle) {
            // Hold the session open across a short Idle, including a Back tap just after feeding stopped.
            if (previous.state == FeedState.Active || previous.state == FeedState.Paused)
                return updated.copy(idleCheckAt = now + IdleConfirmationMs,
                    canRetryPause = canRetryPause || pending == Y1Command.Pause && !retryingPause && !leaving)
            if (idleCheckAt != null && now >= idleCheckAt)
                return updated.copy(idleCheckAt = null, canRetryPause = false, stopFailed = false)
            return updated
        }
        val next = if (updated.idleCheckAt == null) updated else updated.copy(idleCheckAt = null)
        // Time the guard without crediting balls from an unknown drill. Ignore duplicate reports.
        if (next.program == null && report.state == FeedState.Active &&
            (previous.state != FeedState.Active || report.programCount != previous.programCount))
            return next.copy(lastBallAt = now)
        val count = report.programCount ?: return next
        val visits = program?.entries ?: return next
        if (!configured || report.visitFor(visits.size) == null) return next
        // The write response can still be on its way. Then the retry has not started yet.
        val dropped = next.retryingPause || next.pending == Y1Command.Pause && next.observed == FeedState.Active ||
            next.pending == Y1Command.Acknowledge && next.canRetryPause
        val ballAfterDroppedPause = y1Count == null && dropped &&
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
            // Paused and the next Active can both arrive before the write response.
            if (pending == Y1Command.Pause && feed == FeedState.Active && observed != null)
                return copy(observed = FeedState.Active).settle()
            val idleStop = feed == FeedState.Idle && (pending == Y1Command.Pause || pending == Y1Command.Exit)
            return copy(observed = feed.takeIf { pending.expected == feed || idleStop },
                program = program.takeUnless { idleStop }).settle()
        }
        // An idle that the app did not ask for ends the run, as in the empty-hopper sequence.
        if (feed == FeedState.Idle && previous != feed && (configured || program == null))
            return copy(program = null, stopFailed = false, lastBallAt = null, canRetryPause = false, retryingPause = false)
        return retryPauseIfNeeded(feed)
    }

    // Also called when an alert write that overlapped the unexpected Active has finished.
    fun retryPauseIfNeeded(feed: FeedState) =
        if (feed == FeedState.Active && pending == null && canRetryPause && !leaving)
            copy(pending = Y1Command.Pause, canRetryPause = false, retryingPause = true)
        else this

    private fun settle(): ControlState {
        val command = pending ?: return this
        if (!acknowledged || command.expected != null && observed == null) return this
        if (command == Y1Command.Pause && observed == FeedState.Active) {
            if (retryingPause) return stopUnconfirmed()
            return copy(sent = false, acknowledged = false, observed = null, retryingPause = true)
        }
        val clearProgram = observed == FeedState.Idle || command == Y1Command.TestPlay
        return copy(
            program = program.takeUnless { clearProgram },
            pending = null,
            sent = false,
            testPlayAt = 0L,
            acknowledged = false,
            observed = null,
            canRetryPause = (observed == FeedState.Paused || command == Y1Command.Pause && idleCheckAt != null) &&
                !retryingPause && !leaving,
            retryingPause = false,
            lastBallAt = if (clearProgram) null else lastBallAt,
        )
    }
}
