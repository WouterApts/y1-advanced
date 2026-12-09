package y1.advanced.app.data

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal data class TrainingPlace(val current: Int, val done: Set<Int>)

@Serializable
data class DrillProgress(val entryId: String, val balls: Int = 0, val ms: Long = 0)

/** The training being played: its place, and what each drill fed. */
@Serializable
data class Outing(
    val trainingId: String,
    val entryId: String? = null,
    val drills: List<DrillProgress> = emptyList(),
    val startedAt: Long,
    val updatedAt: Long = startedAt
) {
    val balls get() = drills.sumOf { it.balls }
    val ms get() = drills.sumOf { it.ms }
    val played get() = drills.filter { it.balls > 0 }.map { it.entryId }.toSet()

    fun add(entry: String, balls: Int, ms: Long, now: Long): Outing {
        if (balls <= 0 && ms <= 0) return this
        val before = drills.find { it.entryId == entry } ?: DrillProgress(entry)
        val after = before.copy(balls = before.balls + balls.coerceAtLeast(0), ms = before.ms + ms.coerceAtLeast(0))
        val next = if (drills.any { it.entryId == entry }) drills.map { if (it.entryId == entry) after else it } else drills + after
        return copy(drills = next, updatedAt = if (balls > 0) now else updatedAt)
    }

    fun lapsed(now: Long) = now - updatedAt > Lapse

    internal fun placeIn(items: List<TrainingItem>): TrainingPlace? {
        if (items.isEmpty()) return null
        val at = items.indexOfFirst { it.entry.id == entryId }.coerceAtLeast(0)
        val playedIds = played
        return TrainingPlace(at, items.indices.filter { it != at && items[it].entry.id in playedIds }.toSet())
    }

    internal fun record(training: Training?, items: List<TrainingItem>, endedAt: Long): SessionRecord? {
        if (balls <= 0) return null
        val playedItems = items.filter { it.entry.id in played }
        // Copy the names now, because a drill can be renamed or deleted later.
        val drillsPlayed = drills.filter { it.balls > 0 }.map { progress ->
            RecordDrill(items.find { it.entry.id == progress.entryId }?.name ?: "Drill", progress.balls, progress.ms)
        }
        return SessionRecord(name = training?.name ?: "Training", startedAt = startedAt, endedAt = endedAt, balls = balls,
            ms = ms, tags = rankTags(playedItems).map { it.tag }, training = true, drillsPlayed = playedItems.size,
            drillCount = items.size, cover = training?.cover, sourceId = trainingId, drills = drillsPlayed)
    }

    companion object {
        const val Lapse = 12 * 60 * 60 * 1000L
    }
}

/** [added] marks a drill played on its own and later added to a completed training. It keeps its own times. */
@Serializable
data class RecordDrill(
    val name: String,
    val balls: Int,
    val ms: Long,
    val added: Boolean = false,
    val startedAt: Long = 0,
    val endedAt: Long = 0
)

/** [ms] is the play time, while the Y1 fed. */
@Serializable
data class SessionRecord(
    val name: String,
    val startedAt: Long,
    val endedAt: Long,
    val balls: Int,
    val ms: Long,
    val tags: List<String> = emptyList(),
    val training: Boolean = true,
    val drillsPlayed: Int = 0,
    val drillCount: Int = 0,
    val cover: String? = null,
    val sourceId: String? = null,
    val id: String = UUID.randomUUID().toString(),
    val drills: List<RecordDrill> = emptyList()
) {
    val totalMs: Long get() {
        val spans = (listOf(startedAt to endedAt) + drills.filter { it.added }.map { it.startedAt to it.endedAt })
            .filter { it.second > it.first }.sortedBy { it.first }
        var total = 0L
        var reach = Long.MIN_VALUE
        for ((from, to) in spans) {
            val start = maxOf(from, reach)
            if (to > start) total += to - start
            reach = maxOf(reach, to)
        }
        return maxOf(total, ms)
    }

    fun adding(drill: SessionRecord) = copy(balls = balls + drill.balls, ms = ms + drill.ms,
        tags = (tags + drill.tags).distinctBy { it.lowercase() },
        drills = drills + RecordDrill(drill.name, drill.balls, drill.ms, added = true, startedAt = drill.startedAt,
            endedAt = drill.endedAt))

    val complete get() = training && drillsPlayed >= drillCount
    val status get() = when {
        !training -> "Drill played"
        complete -> "Training complete"
        else -> "Training ended"
    }
}

internal data class HistoryTotals(val ms: Long, val totalMs: Long, val balls: Int, val sessions: Int)

internal fun List<SessionRecord>.totals() = HistoryTotals(sumOf { it.ms }, sumOf { it.totalMs }, sumOf { it.balls }, size)

internal fun SessionRecord.day(zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(startedAt).atZone(zone).toLocalDate()

internal fun List<SessionRecord>.trainingsFor(drill: SessionRecord, zone: ZoneId = ZoneId.systemDefault()): List<SessionRecord> {
    if (drill.training) return emptyList()
    val day = drill.day(zone)
    return filter { it.training && it.day(zone) in day.minusDays(1)..day }.sortedByDescending { it.startedAt }
}

internal fun List<SessionRecord>.trainingsForAll(drills: List<SessionRecord>, zone: ZoneId = ZoneId.systemDefault()):
    List<SessionRecord> {
    if (drills.isEmpty() || drills.any { it.training }) return emptyList()
    return drills.map { drill -> trainingsFor(drill, zone).map { it.id }.toSet() }.reduce { a, b -> a intersect b }
        .let { ids -> filter { it.id in ids }.sortedByDescending { it.startedAt } }
}

internal fun List<SessionRecord>.addingDrills(drillIds: Collection<String>, trainingId: String): List<SessionRecord> {
    val training = find { it.id == trainingId && it.training } ?: return this
    val drills = filter { it.id in drillIds && !it.training }.sortedBy { it.startedAt }
    if (drills.isEmpty()) return this
    val joined = drills.fold(training) { into, drill -> into.adding(drill) }
    val moved = drills.map { it.id }.toSet()
    return mapNotNull { if (it.id in moved) null else if (it.id == trainingId) joined else it }
}

internal data class BallsPoint(val day: LocalDate, val total: Int)

internal fun List<SessionRecord>.ballsOverTime(zone: ZoneId = ZoneId.systemDefault()): List<BallsPoint> {
    var total = 0
    return groupBy { it.day(zone) }.toSortedMap().map { (day, sessions) ->
        total += sessions.sumOf { it.balls }
        BallsPoint(day, total)
    }
}

internal fun ballTicks(max: Int): List<Int> {
    if (max <= 0) return listOf(0)
    val rough = max / 3.0
    val magnitude = Math.pow(10.0, Math.floor(Math.log10(rough))).toInt().coerceAtLeast(1)
    // Use 2.5 only where the step stays a whole number.
    val factors = if (magnitude >= 10) listOf(1.0, 2.0, 2.5, 5.0, 10.0) else listOf(1.0, 2.0, 5.0, 10.0)
    val step = (factors.first { it * magnitude >= rough } * magnitude).toInt()
    val top = (max + step - 1) / step * step
    return (0..top step step).toList()
}

internal fun durationText(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
}

private val DayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM · HH:mm", Locale.getDefault())

internal fun dayText(at: Long): String = DayFormat.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

