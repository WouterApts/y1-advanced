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

/// Which command is waiting for the Y1, and which commands the Y1's state allows.
struct ControlState: Hashable, Sendable, Copyable {
    var available: Bool = false
    var program: Y1Program? = nil
    var pending: Y1Command? = nil
    var sent: Bool = false
    var testPlayAt: Int = 0
    var acknowledged: Bool = false
    var observed: Bool = false
    var leaving: Bool = false
    var y1Count: Int? = nil
    var lastBallAt: Int? = nil
    var canRetryPause: Bool = false
    var retryingPause: Bool = false

    var configured: Bool { program != nil && pending != .Apply && pending?.isTest != true }

    func testingShot(_ feed: FeedState) -> Bool { pending?.isTest == true || (!configured && feed == .Active) }

    func writeDelayMs(_ now: Int) -> Int {
        if pending == .TestPlay && !sent { return (testPlayAt - now).atLeast(0) }
        guard pending == .Pause, !sent, let last = lastBallAt else { return 0 }
        return (PauseGuardMs - (now - last).atLeast(0)).atLeast(0)
    }

    func permits(_ command: Y1Command, _ feed: FeedState, _ alert: Bool) -> Bool {
        if !available || pending != nil { return false }
        switch command {
        case .Apply, .TestShot, .TestPlay: return !leaving && !configured && !alert && feed == .Idle
        case .Play: return !leaving && configured && !alert && (feed == .Idle || feed == .Paused)
        case .Pause: return configured && feed == .Active
        case .Exit: return configured && (feed == .Idle || feed == .Paused)
        case .Acknowledge: return alert
        }
    }

    func begin(_ command: Y1Command, _ feed: FeedState, _ alert: Bool) -> ControlState {
        guard permits(command, feed, alert) else { return self }
        return with {
            $0.pending = command
            $0.canRetryPause = false
            $0.retryingPause = false
            if command == .Apply || command == .TestShot { $0.lastBallAt = nil }
        }
    }

    // A queued upload carries the new program. It was not loaded before this command.
    func beforeWrite() -> ControlState {
        with { $0.pending = nil; $0.retryingPause = false; $0.program = configured ? program : nil }
    }

    func onWriteResponse(_ now: Int = 0) -> ControlState {
        if !sent { return self }
        // Wait 500 ms between loading a test shot and sending Play, matching Neo.
        if pending == .TestShot { return with { $0.pending = .TestPlay; $0.sent = false; $0.testPlayAt = now + 500 } }
        return with { $0.acknowledged = true }.settle()
    }

    func onReport(_ report: FeedReport, _ previous: FeedReport, _ now: Int = 0) -> ControlState {
        let next = onReport(report.state, previous.state)
        guard let count = report.programCount, let visits = program?.entries else { return next }
        if !configured || report.visitFor(visits.count) == nil { return next }
        let ballAfterDroppedPause = y1Count == nil && next.retryingPause &&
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
            return with { $0.observed = expected == feed }.settle()
        }
        // An idle that the app did not ask for ends the run, as in the empty-hopper sequence.
        if feed == .Idle && previous != feed && configured {
            return with { $0.program = nil; $0.lastBallAt = nil; $0.canRetryPause = false; $0.retryingPause = false }
        }
        // Firmware 1.2.11 can acknowledge Pause and keep feeding; retry Pause once if Active returns unasked.
        if feed == .Active && previous == .Paused && pending == nil && configured && canRetryPause && !leaving {
            return with { $0.pending = .Pause; $0.canRetryPause = false; $0.retryingPause = true }
        }
        return self
    }

    private func settle() -> ControlState {
        guard let command = pending else { return self }
        if !acknowledged || (command.expected != nil && !observed) { return self }
        let clearProgram = command == .Exit || command == .TestPlay
        return with {
            $0.program = clearProgram ? nil : program
            $0.pending = nil
            $0.sent = false
            $0.testPlayAt = 0
            $0.acknowledged = false
            $0.observed = false
            $0.canRetryPause = command == .Pause && !retryingPause && !leaving
            $0.retryingPause = false
            if clearProgram { $0.lastBallAt = nil }
        }
    }
}
