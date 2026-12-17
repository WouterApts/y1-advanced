package y1.advanced.app.geometry

/** ITF rules, in metres. */
internal object TennisCourt {
    /** Net to baseline. */
    const val half = 11.885f
    /** Centre line to the doubles sideline. */
    const val halfWidth = 5.485f
    const val singlesHalfWidth = 4.115f
    /** Net to service line. */
    const val service = 6.4f
    const val netCentre = .914f
    const val netPost = 1.07f
    /** The posts stand this far outside the doubles sidelines. */
    const val postOutside = .914f
    /** Centre line to the posts, rounded to the centimetre. */
    const val netReach = 6.4f
}

/** FIP rules, in metres. */
internal object PadelCourt {
    const val half = 10f
    const val halfWidth = 5f
    const val service = 6.95f
    /** The all-glass variant: 3 m along the whole side glass, with no step. */
    const val glassHeight = 3f
    const val centreLinePast = .2f
    /** 1.5 m inside the side glass. */
    const val cornerX = 3.5f
    const val serviceSideX = 2.5f
    const val netCentre = .88f
    const val netPost = .92f
    const val netReach = halfWidth
}

/** USA Pickleball rules, in metres. */
internal object PickleballCourt {
    const val half = 6.706f       // 22 ft
    const val halfWidth = 3.048f  // 10 ft
    const val kitchen = 2.134f    // 7 ft
    const val netCentre = .864f   // 34 in
    const val netPost = .914f     // 36 in
    const val netReach = halfWidth + .305f // 12 in outside sidelines
}
