/// How many balls the Y1 shoots before the session pauses it. This is separate from the 25 visits one program holds.
enum BallLimit {
    static let Step = 5
    static let Max = 200
    static let choices: [Int?] = [nil] + Array(stride(from: Step, through: Max, by: Step))

    static func indexOf(_ limit: Int?) -> Int {
        guard let limit else { return 0 }
        if let i = choices.firstIndex(where: { $0 != nil && $0! >= limit }), i > 0 { return i }
        return choices.count - 1
    }

    /// `floor` is the number of balls already shot. Nil when `limit` is already Max.
    static func more(_ limit: Int?, floor: Int = 0) -> Int? {
        choices.compactMap { $0 }.first { $0 > floor && (limit == nil || $0 > limit!) }
    }

    static func fewer(_ limit: Int?, floor: Int = 0) -> Int? {
        guard let limit else { return nil }
        return choices.compactMap { $0 }.last { $0 > floor && $0 < limit }
    }
}

/// One shot of a session. The waits only pace the preview; a connected Y1 keeps its own time.
struct SessionVisit: Hashable, Sendable, Copyable {
    var feed: Int
    var count: Int = 1
    var extraSeconds: Int = 0

    init(_ feed: Int, _ count: Int = 1, extraSeconds: Int = 0) {
        self.feed = feed; self.count = count; self.extraSeconds = extraSeconds
    }

    // What the Y1 adds to the pause it is sent: a second ball of the same shot comes half a second sooner.
    private static let shotCycleMs = 2_000
    private static let repeatCycleMs = 1_500

    /// The gap before a ball, where `ball` counts from 0 at this visit. Measured on firmware 1.2.11, except Feed 2, 6 and 10.
    func waitMs(_ ball: Int) -> Int {
        let pause = ProgramLevels.timing(feed.clamped(to: ProgramLevels.feed), extra: extraSeconds) * 1_000
        return pause + (ball > 0 ? Self.repeatCycleMs : Self.shotCycleMs)
    }

    var durationMs: Int { waitMs(0) + (count.atLeast(1) - 1) * waitMs(1) }
}
