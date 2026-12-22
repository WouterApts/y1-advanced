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

struct SessionVisit: Hashable, Sendable, Copyable {
    var feed: Int
    var count: Int = 1
    var extraSeconds: Int = 0

    init(_ feed: Int, _ count: Int = 1, extraSeconds: Int = 0) {
        self.feed = feed; self.count = count; self.extraSeconds = extraSeconds
    }

    /// Preview timing only: Feed 1 to 9 spread over the 1.5 to 10 s per ball that the maker gives.
    var waitMs: Int { 10_000 - (feed.clamped(1, 9) - 1) * 8_500 / 8 + max(extraSeconds, 0) * 1_000 }
    var durationMs: Int { waitMs * count.atLeast(1) }
}
