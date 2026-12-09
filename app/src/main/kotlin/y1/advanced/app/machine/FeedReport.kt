package y1.advanced.app.machine

enum class FeedState { Unknown, Idle, Active, Paused }

// Count only the time the Y1 reports as active. Timestamps are taken when Bluetooth delivers an event, so they also
// catch status changes that happen between UI frames.
data class FeedReport(val state: FeedState = FeedState.Unknown, val accumulatedMs: Long = 0, val changedAt: Long = 0,
    val visitIndex: Int? = null, val visitCount: Int? = null,
    val programCount: Long? = null, val countAtVisit: Long? = null) {
    fun elapsedAt(now: Long) = accumulatedMs + if (state == FeedState.Active) (now - changedAt).coerceAtLeast(0) else 0

    fun update(next: FeedState, now: Long) =
        if (next == state) this else FeedReport(next, elapsedAt(now), now)

    fun update(value: ByteArray, now: Long): FeedReport {
        val sample = parse(value)
        return update(sample.state, now).copy(visitIndex = sample.visitIndex, visitCount = sample.visitCount,
            programCount = sample.programCount, countAtVisit = sample.countAtVisit)
    }

    fun visitFor(size: Int) = visitIndex?.takeIf { visitCount == size && it in 0 until size }

    companion object {
        private val idle = byteArrayOf(0x18, 0x03)

        fun decode(value: ByteArray) = parse(value).state

        private fun parse(value: ByteArray): FeedReport {
            if (value.contentEquals(idle)) return FeedReport(FeedState.Idle)
            if (value.size < 4 || value[0].toInt() != 0x18) return FeedReport()
            val state = when (value[1].toInt()) {
                1 -> FeedState.Active
                2 -> FeedState.Paused
                else -> return FeedReport()
            }
            var pos = 2
            fun field(tag: Int): Long? {
                if (pos >= value.size || value[pos++].toInt() != tag) return null
                var result = 0L
                for (shift in 0..28 step 7) {
                    if (pos >= value.size) return null
                    val n = value[pos++].toInt() and 255
                    if (shift == 28 && n > 15) return null
                    result = result or ((n and 127).toLong() shl shift)
                    if (n < 128) return result
                }
                return null
            }
            // Field 4 is left out on the first visit, also when a program loops.
            val index = if (value[pos].toInt() == 0x20) field(0x20) ?: return FeedReport() else 0L
            val count = field(0x28) ?: return FeedReport()
            val programCount = if (pos < value.size) field(0x30) ?: return FeedReport() else null
            val countAtVisit = if (pos < value.size) field(0x38) ?: return FeedReport() else null
            if (pos != value.size) return FeedReport()
            return FeedReport(state, visitIndex = index.toInt(), visitCount = count.toInt(),
                programCount = programCount, countAtVisit = countAtVisit)
        }
    }
}

// FFF3 `18 01` raised Neo's "No ball detected" dialog. An empty FFF3 value followed Neo's acknowledgement, so it
// clears the alert. Other values are unknown and leave the alert as it is.
fun noBallAlert(value: ByteArray): Boolean? = when {
    value.contentEquals(byteArrayOf(0x18, 0x01)) -> true
    value.isEmpty() -> false
    else -> null
}
