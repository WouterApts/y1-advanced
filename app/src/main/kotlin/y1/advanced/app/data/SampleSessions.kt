package y1.advanced.app.data

import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/**
 * Invented sessions for trying the history in debug builds. They stay the same during a day. They use the built-in drills.
 */
internal fun sampleSessions(presets: List<Preset>, trainings: List<Training>, today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault()): List<SessionRecord> {
    if (presets.isEmpty() || trainings.isEmpty()) return emptyList()
    val random = Random(today.toEpochDay())
    val named = presets.associateBy { it.id }
    val sessions = mutableListOf<SessionRecord>()
    fun startOf(day: LocalDate, hour: Int, minute: Int) = day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    fun playOf(balls: Int) = balls * random.nextLong(2_500, 3_500)
    fun tagsOf(id: String) = named[id]?.drill?.tags?.ifEmpty { null } ?: BuiltInTags.of(id)
    val snapshots = presets.associate { it.id to DrillSnapshot(it.cardDrill()).pack() }
    fun versions(id: String, balls: Int, ms: Long) =
        listOfNotNull(snapshots[id]?.let { PlayedVersion(it, balls, ms) })
    fun soloDrill(id: String, at: Long, changeFeed: Boolean = false): SessionRecord {
        val preset = named[id] ?: presets.first()
        val balls = random.nextInt(45, 130)
        val ms = playOf(balls)
        val source = preset.cardDrill()
        val shot = source.shot
        val played = if (changeFeed && shot != null) {
            val adjusted = shot.copy(feed = if (shot.feed > 2) shot.feed - 2 else shot.feed + 2)
            val second = DrillSnapshot(source.copy(shot = adjusted))
            versions(id, balls / 2, ms / 2) + PlayedVersion(second.pack(), balls - balls / 2, ms - ms / 2)
        } else versions(id, balls, ms)
        return SessionRecord(preset.name, at, at + ms + random.nextLong(60_000, 240_000), balls, ms,
            tags = tagsOf(preset.id), training = false, sourceId = preset.id, id = "sample-drill-$at",
            versions = played)
    }
    SampleDays.forEachIndexed { i, ago ->
        val day = today.minusDays(ago.toLong())
        val training = trainings[i % trainings.size]
        val start = startOf(day, listOf(9, 10, 17, 18, 19)[random.nextInt(5)], random.nextInt(4) * 15)
        val played = if (i % 4 == 3) (training.entries.size / 2).coerceAtLeast(1) else training.entries.size
        var at = start
        val drills = training.entries.take(played).map { entry ->
            val balls = random.nextInt(40, 140)
            val ms = playOf(balls)
            val name = named[entry.drillId]?.name ?: "Drill"
            at += ms + random.nextLong(45_000, 150_000)
            RecordDrill(name, balls, ms, versions = versions(entry.drillId, balls, ms)) to entry.drillId
        }
        sessions += SessionRecord(training.name, start, at, drills.sumOf { it.first.balls }, drills.sumOf { it.first.ms },
            tags = drills.flatMap { tagsOf(it.second) }.distinctBy { it.lowercase() }, drillsPlayed = played,
            drillCount = training.entries.size, cover = training.cover, sourceId = training.id, id = "sample-training-$start",
            drills = drills.map { it.first })
        if (i % 3 == 1 || ago == 0) sessions += soloDrill(presets[i % presets.size].id, at + 600_000)
        if (ago == 0) sessions += soloDrill(presets[(i + 1) % presets.size].id, at + 1_800_000, changeFeed = true)
    }
    return sessions.sortedByDescending { it.startedAt }
}

private val SampleDays = listOf(41, 39, 36, 34, 31, 29, 27, 24, 22, 20, 17, 15, 13, 10, 8, 6, 3, 1, 0)
