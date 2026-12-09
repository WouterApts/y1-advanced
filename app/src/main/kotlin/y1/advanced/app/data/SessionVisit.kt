package y1.advanced.app.data

/** Preview timing only: Feed 1 to 9 spread over the 1.5 to 10 s per ball that the maker gives. */
data class SessionVisit(val feed: Int, val count: Int = 1) {
    val waitMs get() = 10_000L - (feed.coerceIn(1, 9) - 1) * 8_500L / 8
    val durationMs get() = waitMs * count.coerceAtLeast(1)
}
