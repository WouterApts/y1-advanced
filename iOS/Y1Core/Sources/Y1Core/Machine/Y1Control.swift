/// The writes that load a drill and control playback.
enum Y1Command: String, Sendable {
    case Apply, TestShot, TestPlay, Play, Pause, Exit, Acknowledge

    var channel: String {
        switch self {
        case .Apply, .TestShot: "fff5"
        case .TestPlay, .Play, .Pause, .Exit: "fff1"
        case .Acknowledge: "fff3"
        }
    }

    private var code: UInt8? {
        switch self {
        case .Apply, .TestShot: nil
        case .TestPlay, .Play: 1
        case .Pause: 3
        case .Exit: 2
        case .Acknowledge: 0
        }
    }

    var expected: FeedState? {
        switch self {
        case .TestPlay, .Play: .Active
        case .Pause: .Paused
        case .Exit: .Idle
        default: nil
        }
    }

    var isTest: Bool { self == .TestShot || self == .TestPlay }

    var name: String { rawValue }

    func payload(_ program: Y1Program?) -> [UInt8] {
        if let code { return [0x18, code] }
        return program!.payload()
    }
}

// Firmware 1.2.11 ignores Pause sent within ~0.3 s of a ball report, so hold it past this window.
let PauseGuardMs = 1000
// A transient Idle can precede another ball. Require a second status after this interval.
private let idleConfirmationMs = 1000

/// Which command is waiting for the Y1, and which commands the Y1's state allows.
struct ControlState: Hashable, Sendable, Copyable {
    var available: Bool = false
    var program: Y1Program? = nil
    var pending: Y1Command? = nil
    var sent: Bool = false
    var testPlayAt: Int = 0
    var acknowledged: Bool = false
    var observed: FeedState? = nil
    var leaving: Bool = false
    var idleCheckAt: Int? = nil
    var y1Count: Int? = nil
    var lastBallAt: Int? = nil
    var canRetryPause: Bool = false
    var retryingPause: Bool = false
    var stopFailed = false
    var unreadable = 0

    var configured: Bool { program != nil && pending != .Apply && pending?.isTest != true }

    // The last status could not be read. The state before it still decides how to stop, but nothing may start on it.
    var statusUnclear: Bool { unreadable > 0 }

    // Two in a row. The connection asks again after the first one, so this is more than a passing glitch.
    var statusLost: Bool { unreadable > 1 }

    // Another shot is refused until the Idle after this one is confirmed.
    func testingShot(_ feed: FeedState) -> Bool {
        pending?.isTest == true || !configured && (feed == .Active || idleCheckAt != nil)
    }

    // A reconnect or unsolicited Idle can lose the program while the wheels keep running.
    func stopCommand(_ feed: FeedState) -> Y1Command? {
        switch feed {
        case .Active: .Pause
        case .Paused: .Exit
        case .Idle: configured ? .Exit : nil
        case .Unknown: nil
        }
    }

    func mustStop(_ feed: FeedState) -> Bool {
        configured || pending != nil || idleCheckAt != nil || stopCommand(feed) != nil
    }

    // Missing notifications and malformed ones both need a read. Never read over an outstanding write.
    func needsStatusRead(askedAgain: Bool) -> Bool {
        acknowledged || (pending == nil && (idleCheckAt != nil || (statusUnclear && !askedAgain)))
    }

    func pollDelayMs(_ now: Int) -> Int {
        guard let idleCheckAt, pending == nil, !statusUnclear else { return 5000 }
        return max(0, idleCheckAt - now)
    }

    func writeDelayMs(_ now: Int, waitingSince: Int? = nil) -> Int {
        if pending == .TestPlay && !sent { return (testPlayAt - now).atLeast(0) }
        guard pending == .Pause, !sent, let last = lastBallAt else { return 0 }
        // Even a stream of changing reports must not defer an unsent Pause indefinitely.
        let deadline = min(last + PauseGuardMs, (waitingSince ?? now) + 2 * PauseGuardMs)
        return min(PauseGuardMs, max(0, deadline - now))
    }

    func permits(_ command: Y1Command, _ feed: FeedState, _ alert: Bool) -> Bool {
        if !available || pending != nil || (idleCheckAt != nil && command != .Acknowledge) { return false }
        switch command {
        case .Apply, .TestShot, .TestPlay:
            return !leaving && !statusUnclear && !configured && !alert && feed == .Idle
        case .Play:
            return !leaving && !statusUnclear && configured && !alert && (feed == .Idle || feed == .Paused)
        case .Pause, .Exit: return stopCommand(feed) == command
        case .Acknowledge: return alert
        }
    }

    func begin(_ command: Y1Command, _ feed: FeedState, _ alert: Bool) -> ControlState {
        guard permits(command, feed, alert) else { return self }
        // Clearing the hopper alert does not change the user's playback request.
        if command == .Acknowledge { return with { $0.pending = command } }
        return with {
            $0.pending = command
            $0.stopFailed = false
            $0.canRetryPause = false
            $0.retryingPause = false
            if command == .Apply || command == .TestShot { $0.lastBallAt = nil }
        }
    }

    // A queued upload carries the new program. It was not loaded before this command.
    func beforeWrite() -> ControlState {
        with { $0.pending = nil; $0.retryingPause = false; $0.program = configured ? program : nil }
    }

    // A write response without the expected status leaves the transport usable for another stop.
    func stopUnconfirmed() -> ControlState {
        with {
            if pending == .Exit { $0.program = nil }
            $0.pending = nil
            $0.sent = false
            $0.acknowledged = false
            $0.observed = nil
            $0.leaving = false
            $0.retryingPause = false
            $0.canRetryPause = false
            $0.stopFailed = true
        }
    }

    func onWriteResponse(_ now: Int = 0) -> ControlState {
        if !sent { return self }
        if pending == .Acknowledge { return with { $0.pending = nil; $0.sent = false } }
        // Wait 500 ms between loading a test shot and sending Play, matching Neo.
        if pending == .TestShot { return with { $0.pending = .TestPlay; $0.sent = false; $0.testPlayAt = now + 500 } }
        return with { $0.acknowledged = true }.settle()
    }

    func onUnreadable() -> ControlState { with { $0.unreadable += 1 } }

    func onReport(_ report: FeedReport, _ previous: FeedReport, _ now: Int = 0) -> ControlState {
        if statusUnclear { return with { $0.unreadable = 0 }.onReport(report, previous, now) }
        var next = onReport(report.state, previous.state)
        if report.state == .Idle {
            // Hold the session open across a short Idle, including a Back tap just after feeding stopped.
            if previous.state == .Active || previous.state == .Paused {
                next.idleCheckAt = now + idleConfirmationMs
                next.canRetryPause = canRetryPause || (pending == .Pause && !retryingPause && !leaving)
            } else if let idleCheckAt, now >= idleCheckAt {
                next.idleCheckAt = nil
                next.canRetryPause = false
                next.stopFailed = false
            }
            return next
        }
        next.idleCheckAt = nil
        // Time the guard without crediting balls from an unknown drill. Ignore duplicate reports.
        if next.program == nil && report.state == .Active &&
            (previous.state != .Active || report.programCount != previous.programCount) {
            return next.with { $0.lastBallAt = now }
        }
        guard let count = report.programCount, let visits = program?.entries else { return next }
        if !configured || report.visitFor(visits.count) == nil { return next }
        // The write response can still be on its way. Then the retry has not started yet.
        let dropped = next.retryingPause || (next.pending == .Pause && next.observed == .Active) ||
            (next.pending == .Acknowledge && next.canRetryPause)
        let ballAfterDroppedPause = y1Count == nil && dropped &&
            previous.state == .Paused && report.state == .Active &&
            count != previous.programCount && (report.countAtVisit ?? 0) > 0
        // The first report after Play can still carry the previous program's counter.
        if y1Count == nil && !ballAfterDroppedPause {
            let advanced = count != previous.programCount || report.countAtVisit != previous.countAtVisit
            if previous.state != .Active || !advanced || (report.countAtVisit ?? 0) == 0 { return next }
        }
        let advanced = y1Count.map { count > $0 } ?? true
        return next.with {
            $0.y1Count = count
            if advanced { $0.lastBallAt = now }
        }
    }

    func onReport(_ feed: FeedState, _ previous: FeedState) -> ControlState {
        if sent, let expected = pending?.expected {
            // Paused and the next Active can both arrive before the write response.
            if pending == .Pause && feed == .Active && observed != nil {
                return with { $0.observed = .Active }.settle()
            }
            let idleStop = feed == .Idle && (pending == .Pause || pending == .Exit)
            return with {
                $0.observed = expected == feed || idleStop ? feed : nil
                if idleStop { $0.program = nil }
            }.settle()
        }
        // An idle that the app did not ask for ends the run, as in the empty-hopper sequence.
        if feed == .Idle && previous != feed && (configured || program == nil) {
            return with { $0.program = nil; $0.stopFailed = false; $0.lastBallAt = nil; $0.canRetryPause = false; $0.retryingPause = false }
        }
        return retryPauseIfNeeded(feed)
    }

    // Also called when an alert write that overlapped the unexpected Active has finished.
    func retryPauseIfNeeded(_ feed: FeedState) -> ControlState {
        if feed == .Active && pending == nil && canRetryPause && !leaving {
            return with { $0.pending = .Pause; $0.canRetryPause = false; $0.retryingPause = true }
        }
        return self
    }

    private func settle() -> ControlState {
        guard let command = pending else { return self }
        if !acknowledged || (command.expected != nil && observed == nil) { return self }
        if command == .Pause && observed == .Active {
            if retryingPause { return stopUnconfirmed() }
            return with {
                $0.sent = false
                $0.acknowledged = false
                $0.observed = nil
                $0.retryingPause = true
            }
        }
        let clearProgram = observed == .Idle || command == .TestPlay
        return with {
            $0.program = clearProgram ? nil : program
            $0.pending = nil
            $0.sent = false
            $0.testPlayAt = 0
            $0.acknowledged = false
            $0.observed = nil
            $0.canRetryPause = (observed == .Paused || (command == .Pause && idleCheckAt != nil)) && !retryingPause && !leaving
            $0.retryingPause = false
            if clearProgram { $0.lastBallAt = nil }
        }
    }
}
