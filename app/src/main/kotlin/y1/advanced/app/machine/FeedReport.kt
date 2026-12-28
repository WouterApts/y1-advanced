package y1.advanced.app.machine

enum class FeedState { Unknown, Idle, Active, Paused }

// Count only the time the Y1 reports as active. Timestamps are taken when Bluetooth delivers an event, so they also
// catch status changes that happen between UI frames.
data class FeedReport(val state: FeedState = FeedState.Unknown, val accumulatedMs: Long = 0, val changedAt: Long = 0,
    val visitIndex: Int? = null, val visitCount: Int? = null,
    val programCount: Long? = null, val countAtVisit: Long? = null,
    val stoppedAt: Long? = null) {
    // Exit/Idle confirmation can arrive much later than the pause that stopped the feed clock.
    fun activeEnd(now: Long) = if (state == FeedState.Active) now else stoppedAt ?: now

    fun elapsedAt(now: Long) = accumulatedMs + if (state == FeedState.Active) (now - changedAt).coerceAtLeast(0) else 0

    fun update(next: FeedState, now: Long) =
        if (next == state) this else FeedReport(next, elapsedAt(now), now,
            stoppedAt = if (state == FeedState.Active) now else stoppedAt)

    fun update(value: ByteArray, now: Long): FeedReport {
        val sample = parse(value)
        return update(sample.state, now).copy(visitIndex = sample.visitIndex, visitCount = sample.visitCount,
            programCount = sample.programCount, countAtVisit = sample.countAtVisit)
    }

    fun visitFor(size: Int) = visitIndex?.takeIf { visitCount == size && it in 0 until size }

    companion object {
        fun decode(value: ByteArray) = parse(value).state

        // A report is a protobuf message, and the Y1 and Y1PB firmware define the same five fields for it. Protobuf
        // allows any field order, leaves zeros out, and lets later firmware add fields, so accept all of that. Unknown
        // means that the bytes are damaged or name no state we know.
        private fun parse(value: ByteArray): FeedReport {
            var pos = 0
            fun varint(): Long? {
                var result = 0L
                for (shift in 0..63 step 7) {
                    if (pos >= value.size) return null
                    val n = value[pos++].toInt() and 255
                    if (shift == 63 && n > 1) return null
                    result = result or ((n and 127).toLong() shl shift)
                    if (n < 128) return result
                }
                return null
            }
            fun uint32() = varint()?.takeIf { it in 0L..0xffffffffL }
            val fields = arrayOfNulls<Long>(8)
            while (pos < value.size) {
                val tag = uint32() ?: return FeedReport()
                val number = (tag shr 3).toInt()
                val type = (tag and 7).toInt()
                if (number in 3..7) {
                    if (type != 0) return FeedReport()
                    fields[number] = uint32() ?: return FeedReport()
                    continue
                }
                val skip = when (type) {
                    0 -> if (varint() == null) return FeedReport() else 0L
                    1 -> 8L
                    2 -> uint32() ?: return FeedReport()
                    5 -> 4L
                    else -> return FeedReport()
                }
                if (number == 0 || skip > value.size - pos) return FeedReport()
                pos += skip.toInt()
            }
            val state = when (fields[3]) {
                1L -> FeedState.Active
                2L -> FeedState.Paused
                3L -> return FeedReport(FeedState.Idle)
                else -> return FeedReport()
            }
            // Field 4 is left out on the first visit, also when a program loops.
            return FeedReport(state, visitIndex = (fields[4] ?: 0L).toInt(), visitCount = fields[5]?.toInt(),
                programCount = fields[6], countAtVisit = fields[7])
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
