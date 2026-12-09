package y1.advanced.app.machine

/** The writes that load a drill and control playback. */
internal enum class Y1Command(val channel: String, private val code: Int?, val expected: FeedState? = null) {
    Apply("fff5", null), TestShot("fff5", null), Play("fff1", 1, FeedState.Active), Pause("fff1", 3, FeedState.Paused),
    Exit("fff1", 2, FeedState.Idle), Acknowledge("fff3", 0);

    fun payload(program: Y1Program?) = code?.let { byteArrayOf(0x18, it.toByte()) } ?: requireNotNull(program).payload()
}

/** Which command is waiting for the Y1, and which commands the Y1's state allows. */
internal data class ControlState(
    val available: Boolean = false,
    val program: Y1Program? = null,
    val pending: Y1Command? = null,
    val sent: Boolean = false,
    val acknowledged: Boolean = false,
    val observed: Boolean = false,
    val leaving: Boolean = false,
    val y1Count: Long? = null,
) {
    val configured get() = program != null && pending != Y1Command.Apply && pending != Y1Command.TestShot

    fun permits(command: Y1Command, feed: FeedState, alert: Boolean): Boolean {
        if (!available || pending != null) return false
        return when (command) {
            Y1Command.Apply, Y1Command.TestShot -> !leaving && !configured && !alert && feed == FeedState.Idle
            Y1Command.Play -> !leaving && configured && !alert && feed in listOf(FeedState.Idle, FeedState.Paused)
            Y1Command.Pause -> configured && feed == FeedState.Active
            Y1Command.Exit -> configured && feed in listOf(FeedState.Idle, FeedState.Paused)
            Y1Command.Acknowledge -> alert
        }
    }

    fun begin(command: Y1Command, feed: FeedState, alert: Boolean) =
        if (permits(command, feed, alert)) copy(pending = command) else this

    fun onWriteResponse() = if (sent) copy(acknowledged = true).settle() else this

    fun onReport(report: FeedReport, previous: FeedReport): ControlState {
        val next = onReport(report.state, previous.state)
        val count = report.programCount ?: return next
        val visits = program?.entries ?: return next
        if (!configured || report.visitFor(visits.size) == null) return next
        // The first report after Play can still carry the previous program's counter.
        if (y1Count == null) {
            val advanced = count != previous.programCount || report.countAtVisit != previous.countAtVisit
            if (previous.state != FeedState.Active || !advanced || (report.countAtVisit ?: 0) == 0L) return next
        }
        return next.copy(y1Count = count)
    }

    fun onReport(feed: FeedState, previous: FeedState): ControlState {
        if (sent && pending?.expected != null) {
            return copy(observed = pending.expected == feed).settle()
        }
        // An idle that the app did not ask for ends the run, as in the empty-hopper sequence.
        if (feed == FeedState.Idle && previous != feed && pending != Y1Command.Apply)
            return copy(program = null)
        return this
    }

    private fun settle(): ControlState {
        val command = pending ?: return this
        if (!acknowledged || command.expected != null && !observed) return this
        val clearProgram = command == Y1Command.Exit || command == Y1Command.TestShot
        return copy(program = program.takeUnless { clearProgram }, pending = null, sent = false, acknowledged = false, observed = false)
    }
}
