package y1.advanced.app.data

import androidx.compose.runtime.*

/** How many balls the Y1 shoots before the session pauses it. This is separate from the 25 visits one program holds. */
internal object BallLimit {
    const val Step = 5
    const val Max = 200
    val choices: List<Int?> = listOf(null) + (Step..Max step Step)
    fun indexOf(limit: Int?): Int = if (limit == null) 0
        else choices.indexOfFirst { it != null && it >= limit }.takeIf { it > 0 } ?: choices.lastIndex

    /** [floor] is the number of balls already shot. Null when [limit] is already [Max]. */
    fun more(limit: Int?, floor: Int = 0): Int? =
        choices.firstOrNull { it != null && it > floor && (limit == null || it > limit) }

    fun fewer(limit: Int?, floor: Int = 0): Int? =
        if (limit == null) null else choices.lastOrNull { it != null && it > floor && it < limit }
}
