// Ranges from Neo 2.3.2. Feed uses Neo's separate Y1 Feed scale.
enum ProgramLevels {
    static let count = 1...19
    static let speed = 1...12
    // Neo's nine speed levels, for tests that compare packets with Neo's.
    static let neoSpeed = 1...9
    static let angle: [Int] = Array(stride(from: 5, through: 60, by: 5))
    // One level per Neo pan position, left to right.
    static let neoAim: [Int] = Array(stride(from: -10, through: 10, by: 5))
    static let neoAimFirst = -10
    static let neoAimStep = 5
    static let aim: [Float] = (0..<9).map { -10 + 2.5 * Float($0) }
    /// Every angle and aim a shot can have. `angle` and `aim` are the usual steps; the sliders reach these on request.
    static let fineAngle = 5...60
    static let fineAim: [Float] = (0..<41).map { -10 + fineAimStep * Float($0) }
    static let fineAimStep: Float = 0.5
    static let interval = 1...10
    static let feed = 1...10
    static let spin = -2...2

    static let longestTiming = 9
    static let extraSeconds = 0...8

    static func seconds(_ feed: Int) -> Int { 12 - feed.clamped(to: Self.feed) }

    static func timing(_ feed: Int, extra: Int = 0) -> Int {
        min(10 - feed + max(extra, 0), max(longestTiming, 10 - feed))
    }

    static func supported(_ step: Step) -> Step {
        step.with {
            $0.count = step.count.clamped(to: count)
            $0.speed = step.speed.clamped(to: speed)
            $0.angle = step.angle.clamped(to: fineAngle)
            $0.interval = step.interval.clamped(to: interval)
            $0.feed = step.feed.clamped(to: feed)
            $0.spin = step.spin.clamped(to: spin)
        }
    }
}
