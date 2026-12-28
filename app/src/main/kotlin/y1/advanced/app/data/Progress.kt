package y1.advanced.app.data

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

internal data class TrainingPlace(val current: Int, val done: Set<Int>)

@Serializable
data class DrillProgress(val entryId: String, val balls: Int = 0, val ms: Long = 0,
    val versions: List<PlayedVersion> = emptyList()) {
    fun add(count: Int, elapsed: Long, snapshot: String?): DrillProgress {
        val last = versions.lastOrNull()
        val updated = when {
            snapshot == null -> versions
            last != null && (count == 0 || last.snapshot == snapshot) ->
                versions.dropLast(1) + last.copy(balls = last.balls + count, ms = last.ms + elapsed)
            count == 0 -> versions
            else -> versions + PlayedVersion(snapshot, count, elapsed + if (balls == 0) ms else 0)
        }
        return copy(balls = balls + count, ms = ms + elapsed, versions = updated)
    }
}

/** The training being played: its place, and what each drill fed. */
@Serializable
data class Outing(
    val trainingId: String,
    val entryId: String? = null,
    val drills: List<DrillProgress> = emptyList(),
    val startedAt: Long,
    val updatedAt: Long = startedAt,
    val spans: List<SessionSpan> = emptyList(),
    val newSpan: Boolean = false
) {
    val balls get() = drills.sumOf { it.balls }
    val ms get() = drills.sumOf { it.ms }
    val played get() = drills.filter { it.balls > 0 }.map { it.entryId }.toSet()

    fun add(entry: String, balls: Int, ms: Long, now: Long, snapshot: String? = null): Outing {
        if (balls <= 0 && ms <= 0) return this
        val before = drills.find { it.entryId == entry } ?: DrillProgress(entry)
        val after = before.add(balls.coerceAtLeast(0), ms.coerceAtLeast(0), snapshot)
        val next = if (drills.any { it.entryId == entry }) drills.map { if (it.entryId == entry) after else it } else drills + after
        // now is the last instant of active feeding. The first delta excludes setup. Next/Previous
        // continue the same span, while opening the playlist again starts a separate one.
        val times = when {
            // Versions before 1.2.0 saved no spans. Keep the part they played, and start a new one after the update.
            spans.isEmpty() && this.balls > 0 -> listOf(SessionSpan(startedAt, updatedAt), SessionSpan(now - ms, now))
            spans.isEmpty() || newSpan -> spans + SessionSpan(now - ms, now)
            else -> spans.dropLast(1) + spans.last().copy(end = now)
        }
        return copy(drills = next, updatedAt = if (balls > 0) now else updatedAt, spans = times, newSpan = false)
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
        val playedItems = drills.filter { it.balls > 0 }
        val sources = playedItems.map { progress ->
            val saved = progress.versions.firstOrNull()?.let { DrillSnapshot.unpack(it.snapshot)?.drill }
            saved?.let { TrainingItem(TrainingEntry(it.id, progress.entryId), it, null) }
                ?: items.find { it.entry.id == progress.entryId }
        }
        val rows = playedItems.mapIndexed { index, progress ->
            RecordDrill(sources[index]?.name ?: "Drill", progress.balls, progress.ms, versions = progress.versions)
        }
        val removed = played.count { id -> items.none { it.entry.id == id } }
        return SessionRecord(name = training?.name ?: "Training", startedAt = spans.firstOrNull()?.start ?: startedAt,
            endedAt = spans.lastOrNull()?.end ?: endedAt, balls = balls, ms = ms,
            tags = rankTags(sources.filterNotNull()).map { it.tag }, training = true, drillsPlayed = played.size,
            drillCount = items.size + removed, cover = training?.cover, sourceId = trainingId, drills = rows, spans = spans)
    }

    internal fun soloRecord(): SessionRecord? {
        val progress = drills.singleOrNull()?.takeIf { it.balls > 0 } ?: return null
        val source = progress.versions.firstOrNull()?.let { DrillSnapshot.unpack(it.snapshot)?.drill } ?: return null
        return SessionRecord(source.name.ifBlank { "Untitled drill" }, spans.first().start, spans.last().end, balls, ms,
            source.tags, training = false, sourceId = source.id, versions = progress.versions)
    }

    companion object {
        const val Lapse = 12 * 60 * 60 * 1000L
    }
}

/** Only progress already credited to history. Bluetooth state and pending commands never survive a relaunch. */
@Serializable
data class SessionProgress(
    val ballLimit: Int?,
    val balls: Long,
    val ms: Long,
    val pausedAtLimit: Boolean,
    val solo: Outing?,
    val edited: Drill?,
)

/** The live session that was running on a Y1, kept so reopening after closing the app can jump straight back. */
@Serializable
data class ActiveSession(
    val sport: Sport,
    val machineAddress: String,
    val machineName: String,
    val drillId: String? = null,
    val presetId: String? = null,
    val seed: Long = 0L,
    val inlineDrill: Drill? = null,
    val trainingId: String? = null,
    val entryId: String? = null,
    val updatedAt: Long,
    val progress: SessionProgress? = null,
) {
    fun expired(now: Long) = now - updatedAt > Window

    fun matches(address: String?, name: String?) =
        if (address != null) address == machineAddress else name != null && name == machineName

    companion object {
        /** How long after the last report the app still reconnects by itself. */
        const val Window = 30 * 60 * 1000L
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
    val endedAt: Long = 0,
    val versions: List<PlayedVersion> = emptyList()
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
    val drills: List<RecordDrill> = emptyList(),
    val versions: List<PlayedVersion> = emptyList(),
    val spans: List<SessionSpan> = emptyList()
) {
    val totalMs: Long get() {
        val base = spans.ifEmpty { listOf(SessionSpan(startedAt, endedAt)) }
        val intervals = (base.map { it.start to it.end } + drills.filter { it.added }.map { it.startedAt to it.endedAt })
            .filter { it.second > it.first }.sortedBy { it.first }
        var total = 0L
        var reach = Long.MIN_VALUE
        for ((from, to) in intervals) {
            val start = maxOf(from, reach)
            if (to > start) total += to - start
            reach = maxOf(reach, to)
        }
        return maxOf(total, ms)
    }

    fun adding(drill: SessionRecord) = copy(balls = balls + drill.balls, ms = ms + drill.ms,
        tags = (tags + drill.tags).distinctBy { it.lowercase() },
        drills = drills + RecordDrill(drill.name, drill.balls, drill.ms, added = true, startedAt = drill.startedAt,
            endedAt = drill.endedAt, versions = drill.versions))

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

internal enum class HistoryRange(val label: String) {
    Week("Last 7 days"),
    Month("Last 30 days"),
    ThreeMonths("Last 3 months"),
    SixMonths("Last 6 months"),
    Year("Last year"),
    TwoYears("Last 2 years"),
    All("All time");

    /** First calendar day included in this range, or null for [All]. */
    fun startDay(today: LocalDate): LocalDate? = when (this) {
        Week -> today.minusDays(6)
        Month -> today.minusDays(29)
        ThreeMonths -> today.minusMonths(3)
        SixMonths -> today.minusMonths(6)
        Year -> today.minusYears(1)
        TwoYears -> today.minusYears(2)
        All -> null
    }
}

internal fun List<SessionRecord>.inRange(range: HistoryRange, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()):
    List<SessionRecord> {
    val start = range.startDay(today) ?: return this
    return filter { !it.day(zone).isBefore(start) }
}

internal enum class DateTickStyle { DayMonth, Month, MonthYear, Year }

internal data class ChartDateTick(val day: LocalDate, val style: DateTickStyle)

/** Picks evenly spaced calendar ticks for the chart's X axis from [first] to [last]. */
internal fun chartDateTicks(first: LocalDate, last: LocalDate, maxTicks: Int = 5): List<ChartDateTick> {
    val span = ChronoUnit.DAYS.between(first, last).toInt()
    val limit = maxTicks.coerceAtLeast(2)
    if (span <= 0) return listOf(ChartDateTick(first, DateTickStyle.DayMonth))
    val multiYear = first.year != last.year

    fun daySteps(step: Long): List<ChartDateTick> {
        val out = mutableListOf<ChartDateTick>()
        var d = first
        while (!d.isAfter(last)) {
            out += ChartDateTick(d, DateTickStyle.DayMonth)
            d = d.plusDays(step)
        }
        return out
    }

    fun monthSteps(step: Int): List<ChartDateTick> {
        val month = ((first.monthValue - 1) / step) * step + 1
        var d = LocalDate.of(first.year, month, 1)
        while (d.isBefore(first)) d = d.plusMonths(step.toLong())
        val out = mutableListOf<ChartDateTick>()
        while (!d.isAfter(last)) {
            val style = if (multiYear && (d.monthValue == 1 || out.isEmpty())) DateTickStyle.MonthYear else DateTickStyle.Month
            out += ChartDateTick(d, style)
            d = d.plusMonths(step.toLong())
        }
        return out
    }

    fun yearSteps(step: Int): List<ChartDateTick> {
        var year = first.year
        var d = LocalDate.of(year, 1, 1)
        while (d.isBefore(first)) { year += step; d = LocalDate.of(year, 1, 1) }
        val out = mutableListOf<ChartDateTick>()
        while (!d.isAfter(last)) {
            out += ChartDateTick(d, DateTickStyle.Year)
            year += step
            d = LocalDate.of(year, 1, 1)
        }
        return out
    }

    val candidates: List<List<ChartDateTick>> = when {
        span <= 60 -> listOf(daySteps(1), daySteps(2), daySteps(7), daySteps(14))
        span <= 210 -> listOf(daySteps(14), monthSteps(1), monthSteps(2))
        span <= 540 -> listOf(monthSteps(1), monthSteps(2), monthSteps(3), monthSteps(6))
        else -> listOf(monthSteps(3), monthSteps(6), yearSteps(1), yearSteps(2), yearSteps(5))
    }
    return candidates.firstOrNull { it.size in 2..limit }
        ?: candidates.lastOrNull { it.isNotEmpty() }
        ?: listOf(ChartDateTick(first, DateTickStyle.DayMonth))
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

internal fun overviewDurationText(ms: Long, showHours: Boolean = true): String {
    val minutes = ms.coerceAtLeast(0) / 60_000 + if (ms % 60_000 >= 30_000) 1 else 0
    if (!showHours || minutes < 60) return "$minutes min"
    return "${minutes / 60}h ${(minutes % 60).toString().padStart(2, '0')}m"
}

internal fun durationText(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    fun pad(value: Long) = value.toString().padStart(2, '0')
    return when {
        seconds >= 3600 -> "${seconds / 3600}h ${pad(seconds / 60 % 60)}m ${pad(seconds % 60)}s"
        seconds >= 60 -> "${seconds / 60}m ${pad(seconds % 60)}s"
        ms in 1..999 -> "<1s"
        else -> "${seconds}s"
    }
}

private val DayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM · HH:mm", Locale.getDefault())

internal fun dayText(at: Long): String = DayFormat.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

