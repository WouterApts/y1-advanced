package y1.advanced.app.data

import y1.advanced.app.machine.ProgramLevels

/** One shot of a session. The waits only pace the preview; a connected Y1 keeps its own time. */
data class SessionVisit(val feed: Int, val count: Int = 1, val extraSeconds: Int = 0) {
    /** The gap before a ball, where [ball] counts from 0 at this visit. Measured on firmware 1.2.11, except Feed 2, 6 and 10. */
    fun waitMs(ball: Int): Long {
        val pause = ProgramLevels.timing(feed.coerceIn(ProgramLevels.feed), extraSeconds) * 1_000L
        return pause + if (ball > 0) RepeatCycleMs else ShotCycleMs
    }

    val durationMs get() = waitMs(0) + (count.coerceAtLeast(1) - 1) * waitMs(1)

    private companion object {
        // What the Y1 adds to the pause it is sent: a second ball of the same shot comes half a second sooner.
        const val ShotCycleMs = 2_000L
        const val RepeatCycleMs = 1_500L
    }
}
