package y1.advanced.app.data

// Preview timing only; Feed 10 is untested so it previews as Feed 9.
data class SessionVisit(val feed: Int, val count: Int = 1, val extraSeconds: Int = 0) {
    val waitMs get() = 10_000L - (feed.coerceIn(1, 9) - 1) * 8_500L / 8 + extraSeconds.coerceAtLeast(0) * 1_000L
    val durationMs get() = waitMs * count.coerceAtLeast(1)
}
