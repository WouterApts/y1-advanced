package y1.advanced.app.ui.session

import y1.advanced.app.data.SessionVisit

/** A session's elapsed time and the ball that plays next. */
internal data class SessionClock(
    val total: Long = 0, val visit: Int = 0, val ballsAtVisit: Int = 0,
    val partialMs: Long = 0, val sinceMs: Long? = null, val runMs: Long = 0
) : java.io.Serializable {
    fun elapsedAt(now: Long) = runMs + (sinceMs?.let { (now - it).coerceAtLeast(0) } ?: 0)

    fun normalized(visits: List<SessionVisit>): SessionClock {
        if (visits.isEmpty()) {
            return if (visit == 0 && ballsAtVisit == 0 && partialMs == 0L) this
            else copy(visit = 0, ballsAtVisit = 0, partialMs = 0L)
        }
        val validVisit = visit in visits.indices
        val index = if (validVisit) visit else 0
        val count = visits[index].count.coerceAtLeast(1)
        val validBalls = validVisit && ballsAtVisit in 0 until count
        val balls = if (validBalls) ballsAtVisit else 0
        val wait = visits[index].waitMs(balls)
        val partial = if (validBalls && partialMs in 0L until wait) partialMs else 0L
        return if (index == visit && balls == ballsAtVisit && partial == partialMs) this
        else copy(visit = index, ballsAtVisit = balls, partialMs = partial)
    }

    fun remainingMs(visits: List<SessionVisit>): Long {
        if (visits.isEmpty()) return 0L
        val safe = normalized(visits)
        return (visits[safe.visit].waitMs(safe.ballsAtVisit) - safe.partialMs).coerceAtLeast(0L)
    }

    // Settle the elapsed time before changing playback or a visit's Feed.
    fun at(now: Long, visits: List<SessionVisit>): SessionClock {
        val safe = normalized(visits)
        val since = safe.sinceMs ?: return safe
        val delta = (now - since).coerceAtLeast(0)
        val run = safe.runMs + delta
        val cycleMs = visits.sumOf { it.durationMs }
        if (visits.isEmpty() || cycleMs <= 0L) return safe.copy(sinceMs = now, runMs = run)
        var elapsed = safe.partialMs + delta
        val cycles = elapsed / cycleMs
        elapsed %= cycleMs
        var launched = safe.total + cycles * visits.sumOf { it.count.coerceAtLeast(1).toLong() }
        var index = safe.visit
        var balls = safe.ballsAtVisit
        while (true) {
            val wait = visits[index].waitMs(balls)
            if (elapsed < wait) break
            elapsed -= wait
            launched++
            balls++
            if (balls >= visits[index].count.coerceAtLeast(1)) {
                balls = 0
                index = (index + 1) % visits.size
            }
        }
        return SessionClock(launched, index, balls, elapsed, now, run)
    }

    fun changePace(previous: SessionVisit, next: SessionVisit): SessionClock {
        val prevWait = previous.waitMs(ballsAtVisit)
        if (prevWait <= 0L) return copy(partialMs = 0L)
        val nextWait = next.waitMs(ballsAtVisit).coerceAtLeast(0L)
        val scaled = (partialMs.coerceIn(0L, prevWait) * nextWait / prevWait).coerceIn(0L, nextWait)
        return copy(partialMs = scaled)
    }
}
