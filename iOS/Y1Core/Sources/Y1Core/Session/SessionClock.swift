/// A session's elapsed time and the ball that plays next.
struct SessionClock: Codable, Hashable, Sendable, Copyable {
    var total: Int = 0
    var visit: Int = 0
    var ballsAtVisit: Int = 0
    var partialMs: Int = 0
    var sinceMs: Int? = nil
    var runMs: Int = 0

    func elapsedAt(_ now: Int) -> Int { runMs + (sinceMs.map { (now - $0).atLeast(0) } ?? 0) }

    func normalized(_ visits: [SessionVisit]) -> SessionClock {
        if visits.isEmpty {
            return visit == 0 && ballsAtVisit == 0 && partialMs == 0 ? self
                : with { $0.visit = 0; $0.ballsAtVisit = 0; $0.partialMs = 0 }
        }
        let validVisit = visits.indices.contains(visit)
        let index = validVisit ? visit : 0
        let count = visits[index].count.atLeast(1)
        let validBalls = validVisit && (0..<count).contains(ballsAtVisit)
        let balls = validBalls ? ballsAtVisit : 0
        let wait = visits[index].waitMs(balls)
        let partial = validBalls && (0..<wait).contains(partialMs) ? partialMs : 0
        return index == visit && balls == ballsAtVisit && partial == partialMs ? self
            : with { $0.visit = index; $0.ballsAtVisit = balls; $0.partialMs = partial }
    }

    func remainingMs(_ visits: [SessionVisit]) -> Int {
        if visits.isEmpty { return 0 }
        let safe = normalized(visits)
        return (visits[safe.visit].waitMs(safe.ballsAtVisit) - safe.partialMs).atLeast(0)
    }

    // Settle the elapsed time before changing playback or a visit's Feed.
    func at(_ now: Int, _ visits: [SessionVisit]) -> SessionClock {
        let safe = normalized(visits)
        guard let since = safe.sinceMs else { return safe }
        let delta = (now - since).atLeast(0)
        let run = safe.runMs + delta
        let cycleMs = visits.reduce(0) { $0 + $1.durationMs }
        if visits.isEmpty || cycleMs <= 0 { return safe.with { $0.sinceMs = now; $0.runMs = run } }
        var elapsed = safe.partialMs + delta
        let cycles = elapsed / cycleMs
        elapsed %= cycleMs
        var launched = safe.total + cycles * visits.reduce(0) { $0 + $1.count.atLeast(1) }
        var index = safe.visit
        var balls = safe.ballsAtVisit
        while true {
            let wait = visits[index].waitMs(balls)
            if elapsed < wait { break }
            elapsed -= wait
            launched += 1
            balls += 1
            if balls >= visits[index].count.atLeast(1) {
                balls = 0
                index = (index + 1) % visits.count
            }
        }
        return SessionClock(total: launched, visit: index, ballsAtVisit: balls, partialMs: elapsed, sinceMs: now, runMs: run)
    }

    func changePace(_ previous: SessionVisit, _ next: SessionVisit) -> SessionClock {
        let prevWait = previous.waitMs(ballsAtVisit)
        if prevWait <= 0 { return with { $0.partialMs = 0 } }
        let nextWait = next.waitMs(ballsAtVisit).atLeast(0)
        let scaled = (partialMs.clamped(0, prevWait) * nextWait / prevWait).clamped(0, nextWait)
        return with { $0.partialMs = scaled }
    }
}

/// "m:ss" below an hour, "h:mm:ss" from an hour on.
func elapsedText(_ ms: Int) -> String {
    let seconds = ms / 1000
    let minutes = (seconds % 3600) / 60
    func pad(_ v: Int) -> String { v < 10 ? "0\(v)" : "\(v)" }
    return seconds >= 3600 ? "\(seconds / 3600):\(pad(minutes)):\(pad(seconds % 60))" : "\(minutes):\(pad(seconds % 60))"
}
