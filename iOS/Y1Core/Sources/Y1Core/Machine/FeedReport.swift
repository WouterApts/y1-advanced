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
    var stoppedAt: Int? = nil

    func activeEnd(_ now: Int) -> Int { state == .Active ? now : (stoppedAt ?? now) }

    func elapsedAt(_ now: Int) -> Int { accumulatedMs + (state == .Active ? (now - changedAt).atLeast(0) : 0) }

    func update(_ next: FeedState, _ now: Int) -> FeedReport {
        next == state ? self : FeedReport(state: next, accumulatedMs: elapsedAt(now), changedAt: now,
                                           stoppedAt: state == .Active ? now : stoppedAt)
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

    // A report is a protobuf message, and the Y1 and Y1PB firmware define the same five fields for it. Protobuf allows
    // any field order, leaves zeros out, and lets later firmware add fields, so accept all of that. Unknown means that
    // the bytes are damaged or name no state we know.
    private static func parse(_ value: [UInt8]) -> FeedReport {
        var pos = 0
        func varint() -> UInt64? {
            var result: UInt64 = 0
            for shift in stride(from: 0, through: 63, by: 7) {
                if pos >= value.count { return nil }
                let n = UInt64(value[pos])
                pos += 1
                if shift == 63 && n > 1 { return nil }
                result |= (n & 127) << UInt64(shift)
                if n < 128 { return result }
            }
            return nil
        }
        func uint32() -> Int? { varint().flatMap { $0 <= 0xffff_ffff ? Int($0) : nil } }
        var fields = [Int?](repeating: nil, count: 8)
        while pos < value.count {
            guard let tag = uint32() else { return FeedReport() }
            let number = tag >> 3
            let type = tag & 7
            if (3...7).contains(number) {
                guard type == 0, let read = uint32() else { return FeedReport() }
                fields[number] = read
                continue
            }
            let skip: Int
            switch type {
            case 0:
                if varint() == nil { return FeedReport() }
                skip = 0
            case 1: skip = 8
            case 2:
                guard let length = uint32() else { return FeedReport() }
                skip = length
            case 5: skip = 4
            default: return FeedReport()
            }
            if number == 0 || skip > value.count - pos { return FeedReport() }
            pos += skip
        }
        let state: FeedState
        switch fields[3] {
        case 1: state = .Active
        case 2: state = .Paused
        case 3: return FeedReport(state: .Idle)
        default: return FeedReport()
        }
        // Field 4 is left out on the first visit, also when a program loops.
        return FeedReport(state: state, visitIndex: fields[4] ?? 0, visitCount: fields[5], programCount: fields[6],
                          countAtVisit: fields[7])
    }
}

// FFF3 `18 01` raised Neo's "No ball detected" dialog. An empty FFF3 value followed Neo's acknowledgement, so it
// clears the alert. Other values are unknown and leave the alert as it is.
func noBallAlert(_ value: [UInt8]) -> Bool? {
    if value == [0x18, 0x01] { return true }
    if value.isEmpty { return false }
    return nil
}
