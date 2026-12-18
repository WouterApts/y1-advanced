/// ITF rules, in metres.
enum TennisCourt {
    /// Net to baseline.
    static let half: Float = 11.885
    /// Centre line to the doubles sideline.
    static let halfWidth: Float = 5.485
    static let singlesHalfWidth: Float = 4.115
    /// Net to service line.
    static let service: Float = 6.4
    static let netCentre: Float = 0.914
    static let netPost: Float = 1.07
    /// The posts stand this far outside the doubles sidelines.
    static let postOutside: Float = 0.914
    /// Centre line to the posts, rounded to the centimetre.
    static let netReach: Float = 6.4
}

/// FIP rules, in metres.
enum PadelCourt {
    static let half: Float = 10
    static let halfWidth: Float = 5
    static let service: Float = 6.95
    /// The all-glass variant: 3 m along the whole side glass, with no step.
    static let glassHeight: Float = 3
    static let centreLinePast: Float = 0.2
    /// 1.5 m inside the side glass.
    static let cornerX: Float = 3.5
    static let serviceSideX: Float = 2.5
    static let netCentre: Float = 0.88
    static let netPost: Float = 0.92
    static let netReach: Float = halfWidth
}

enum PickleballCourt {
    static let half: Float = 6.706
    static let halfWidth: Float = 3.048
    static let kitchen: Float = 2.134
    static let netCentre: Float = 0.864
    static let netPost: Float = 0.914
    static let netReach: Float = halfWidth + 0.305
}
