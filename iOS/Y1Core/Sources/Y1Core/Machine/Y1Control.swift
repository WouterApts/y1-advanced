/// The writes that load a drill and control playback.
enum Y1Command: String, Sendable {
    case Apply, TestShot, Play, Pause, Exit, Acknowledge

    var channel: String {
        switch self {
        case .Apply, .TestShot: "fff5"
        case .Play, .Pause, .Exit: "fff1"
        case .Acknowledge: "fff3"
        }
    }

    private var code: UInt8? {
        switch self {
        case .Apply, .TestShot: nil
        case .Play: 1
        case .Pause: 3
        case .Exit: 2
        case .Acknowledge: 0
        }
    }

    var expected: FeedState? {
        switch self {
        case .Play: .Active
        case .Pause: .Paused
        case .Exit: .Idle
        default: nil
        }
    }

    var name: String { rawValue }

    func payload(_ program: Y1Program?) -> [UInt8] {
        if let code { return [0x18, code] }
        return program!.payload()
    }
}

/// Which command is waiting for the Y1, and which commands the Y1's state allows.
struct ControlState: Hashable, Sendable, Copyable {
    var available: Bool = false
    var program: Y1Program? = nil
    var pending: Y1Command? = nil
    var sent: Bool = false
    var acknowledged: Bool = false
    var observed: Bool = false
    var leaving: Bool = false
    var y1Count: Int? = nil

    var configured: Bool { program != nil && pending != .Apply && pending != .TestShot }

    func permits(_ command: Y1Command, _ feed: FeedState, _ alert: Bool) -> Bool {
        if !available || pending != nil { return false }
        switch command {
        case .Apply, .TestShot: return !leaving && !configured && !alert && feed == .Idle
        case .Play: return !leaving && configured && !alert && (feed == .Idle || feed == .Paused)
        case .Pause: return configured && feed == .Active
        case .Exit: return configured && (feed == .Idle || feed == .Paused)
        case .Acknowledge: return alert
        }
    }

    func begin(_ command: Y1Command, _ feed: FeedState, _ alert: Bool) -> ControlState {
        permits(command, feed, alert) ? with { $0.pending = command } : self
    }

    // A queued upload carries the new program. It was not loaded before this command.
    func beforeWrite() -> ControlState { with { $0.pending = nil; $0.program = configured ? program : nil } }

    func onWriteResponse() -> ControlState { sent ? with { $0.acknowledged = true }.settle() : self }

    func onReport(_ report: FeedReport, _ previous: FeedReport) -> ControlState {
        let next = onReport(report.state, previous.state)
        guard let count = report.programCount, let visits = program?.entries else { return next }
        if !configured || report.visitFor(visits.count) == nil { return next }
        // The first report after Play can still carry the previous program's counter.
        if y1Count == nil {
            let advanced = count != previous.programCount || report.countAtVisit != previous.countAtVisit
            if previous.state != .Active || !advanced || (report.countAtVisit ?? 0) == 0 { return next }
        }
        return next.with { $0.y1Count = count }
    }

    func onReport(_ feed: FeedState, _ previous: FeedState) -> ControlState {
        if sent, let expected = pending?.expected {
            return with { $0.observed = expected == feed }.settle()
        }
        // An idle that the app did not ask for ends the run, as in the empty-hopper sequence.
        if feed == .Idle && previous != feed && configured { return with { $0.program = nil } }
        return self
    }

    private func settle() -> ControlState {
        guard let command = pending else { return self }
        if !acknowledged || (command.expected != nil && !observed) { return self }
        let clearProgram = command == .Exit || command == .TestShot
        return with {
            $0.program = clearProgram ? nil : program
            $0.pending = nil
            $0.sent = false
            $0.acknowledged = false
            $0.observed = false
        }
    }
}
