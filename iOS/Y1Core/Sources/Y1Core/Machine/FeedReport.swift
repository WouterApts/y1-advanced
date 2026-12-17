enum FeedState: Sendable { case Unknown, Idle, Active, Paused }

// Count only the time the Y1 reports as active. Timestamps are taken when Bluetooth delivers an event, so they also
// catch status changes that happen between UI frames.
struct FeedReport: Hashable, Sendable, Copyable {
    var state: FeedState = .Unknown
    var accumulatedMs: Int = 0
    var changedAt: Int = 0
    var visitIndex: Int? = nil
    var visitCount: Int? = nil
    var programCount: Int? = nil
    var countAtVisit: Int? = nil

    func elapsedAt(_ now: Int) -> Int { accumulatedMs + (state == .Active ? (now - changedAt).atLeast(0) : 0) }

    func update(_ next: FeedState, _ now: Int) -> FeedReport {
        next == state ? self : FeedReport(state: next, accumulatedMs: elapsedAt(now), changedAt: now)
    }

    func update(_ value: [UInt8], _ now: Int) -> FeedReport {
        let sample = Self.parse(value)
        return update(sample.state, now).with {
            $0.visitIndex = sample.visitIndex
            $0.visitCount = sample.visitCount
            $0.programCount = sample.programCount
            $0.countAtVisit = sample.countAtVisit
        }
    }

    func visitFor(_ size: Int) -> Int? {
        guard let visitIndex, visitCount == size, (0..<size).contains(visitIndex) else { return nil }
        return visitIndex
    }

    static func decode(_ value: [UInt8]) -> FeedState { parse(value).state }

    private static func parse(_ value: [UInt8]) -> FeedReport {
        if value == [0x18, 0x03] { return FeedReport(state: .Idle) }
        if value.count < 4 || value[0] != 0x18 { return FeedReport() }
        let state: FeedState
        switch value[1] {
        case 1: state = .Active
        case 2: state = .Paused
        default: return FeedReport()
        }
        var pos = 2
        func field(_ tag: UInt8) -> Int? {
            guard pos < value.count else { return nil }
            let read = value[pos]
            pos += 1
            if read != tag { return nil }
            var result = 0
            for shift in stride(from: 0, through: 28, by: 7) {
                if pos >= value.count { return nil }
                let n = Int(value[pos])
                pos += 1
                if shift == 28 && n > 15 { return nil }
                result |= (n & 127) << shift
                if n < 128 { return result }
            }
            return nil
        }
        // Field 4 is left out on the first visit, also when a program loops.
        let index: Int
        if value[pos] == 0x20 {
            guard let read = field(0x20) else { return FeedReport() }
            index = read
        } else {
            index = 0
        }
        guard let count = field(0x28) else { return FeedReport() }
        var programCount: Int? = nil
        if pos < value.count {
            guard let read = field(0x30) else { return FeedReport() }
            programCount = read
        }
        var countAtVisit: Int? = nil
        if pos < value.count {
            guard let read = field(0x38) else { return FeedReport() }
            countAtVisit = read
        }
        if pos != value.count { return FeedReport() }
        return FeedReport(state: state, visitIndex: index, visitCount: count, programCount: programCount,
                          countAtVisit: countAtVisit)
    }
}

// FFF3 `18 01` raised Neo's "No ball detected" dialog. An empty FFF3 value followed Neo's acknowledgement, so it
// clears the alert. Other values are unknown and leave the alert as it is.
func noBallAlert(_ value: [UInt8]) -> Bool? {
    if value == [0x18, 0x01] { return true }
    if value.isEmpty { return false }
    return nil
}
