package y1.advanced.app.machine

import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Preset
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.RunMode
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.heading
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.random.Random

@Serializable
internal data class MachineVisit(val wheelA: Int, val wheelB: Int, val pan: Int, val elevation: Int,
    val count: Int, val timing: Int, val recovery: Boolean, val selectionIndex: Int)

internal data class Y1Program(val entries: List<MachineVisit>, val model: MachineModel, val testShot: Boolean = false) {
    init {
        require(entries.all(model.tables::accepts)) { "This drill has values the ${model.label} can't take." }
    }

    fun payload(compensateCount: Boolean = true): ByteArray = ByteArrayOutputStream().apply {
        write(0x18)
        write(if (testShot) 0 else 1)
        for (entry in entries) {
            val body = ByteArrayOutputStream().apply {
                field(0x18, entry.wheelA)
                field(0x20, entry.wheelB)
                field(0x28, entry.pan)
                field(0x30, entry.elevation)
                field(0x38, if (compensateCount) wireCount(entry.count) else entry.count)
                field(0x40, entry.timing)
                field(0x48, if (entry.recovery) 1 else 0)
            }
            field(0x22, body.size())
            body.writeTo(this)
        }
        field(0x28, 0)
    }.toByteArray()

    fun withFeeds(feeds: IntArray): Y1Program = copy(entries = entries.map { entry ->
        val feed = feeds.getOrNull(entry.selectionIndex) ?: return@map entry
        entry.copy(timing = 10 - feed)
    })

    fun withExtraSeconds(extras: List<Int>): Y1Program = if (extras.none { it > 0 }) this else copy(entries = entries.mapIndexed { visit, entry ->
        val extra = extras.getOrElse(visit) { 0 }
        if (extra <= 0) entry else entry.copy(timing = ProgramLevels.timing(10 - entry.timing, extra))
    })

    fun selectionVisit(report: FeedReport) = report.visitFor(entries.size)?.let { entries[it].selectionIndex }

    /**
     * A report names the visit of the ball just fed and how many of its balls have gone. Null when the report does not
     * fit this program.
     */
    fun nextBall(report: FeedReport): NextBall? {
        val visit = report.visitFor(entries.size) ?: return null
        val fed = (report.countAtVisit ?: 0L).toInt().coerceAtLeast(0)
        return if (fed < entries[visit].count) NextBall(visit, fed) else NextBall((visit + 1) % entries.size, 0)
    }
}

internal data class NextBall(val visit: Int, val fed: Int = 0)

// Firmware 1.2.11 feeds count - 1 for counts >= 2 (count 1 feeds 1).
internal fun wireCount(count: Int) = if (count >= 2) count + 1 else count

private fun ByteArrayOutputStream.field(tag: Int, value: Int) {
    write(tag)
    var rest = value
    while (rest >= 128) {
        write((rest and 127) or 128)
        rest = rest ushr 7
    }
    write(rest)
}

// One pan value per whole aim level, left to right.
private fun lateral(model: MachineModel, neo: Boolean) = ProgramLevels.neoAim.map { model.tables.pan(it.toFloat(), neo) }

internal val elevationRaw get() = MachineTables.Y1.elevations

internal fun advancedLevelForNeo(level: Int, model: MachineModel = MachineModel.Y1) = model.tables.levelForNeo(level)

internal fun wheelPair(speed: Int, spin: Int, neo: Boolean = false): Pair<Int, Int> =
    MachineTables.Y1.wheelPair(speed, spin, neo)

internal fun BasicShot.randomAims(): List<Float> = when (runMode) {
    RunMode.TWO_LINE_RANDOM -> listOf(-width, width)
    else -> ProgramLevels.aim.filter { abs(it) <= width + 1e-3f }
}

internal class RandomAims(private val aims: List<Float>, private val random: Random) {
    private var last: Float? = null
    private var run = 0

    fun next(): Float {
        val aim = aims.filter { run < MaxRun || it != last }.random(random)
        run = if (aim == last) run + 1 else 1
        last = aim
        return aim
    }

    companion object { const val MaxRun = 3 }
}

/**
 * The last visit never has the same aim as the first, so the loop keeps to [RandomAims.MaxRun] where it starts again.
 */
internal fun randomVisits(aims: List<Float>, random: Random, limit: Int = RandomGraph.LoopLength): List<Pair<Float, Int>> {
    val draw = RandomAims(aims, random)
    val visits = mutableListOf<Pair<Float, Int>>()
    while (true) {
        val aim = draw.next()
        val last = visits.lastOrNull()
        when {
            last?.first == aim -> visits[visits.lastIndex] = aim to last.second + 1
            visits.size < limit -> visits += aim to 1
            else -> break
        }
    }
    while (visits.size > 1 && visits.last().first == visits.first().first) visits.removeAt(visits.lastIndex)
    return visits
}

internal fun BasicShot.positions(random: Random, model: MachineModel, neo: Boolean = false): List<Pair<Int, Int>> {
    val lateral = lateral(model, neo)
    val pan = { aim: Float -> model.tables.pan(aim, neo) }
    return when (runMode) {
        RunMode.TWO_LINE -> listOf(pan(-width) to 1, pan(width) to 1)
        RunMode.SWEEP -> (lateral + lateral.drop(1).dropLast(1).reversed()).map { it to 1 }
        RunMode.TWO_LINE_RANDOM, RunMode.OSCILLATE ->
            randomVisits(randomAims(), random).map { (aim, count) -> pan(aim) to count }
        else -> listOf(pan(aim) to 1)
    }
}

internal fun BasicShot.entry(pan: Int, count: Int, index: Int, model: MachineModel, neo: Boolean = false): MachineVisit {
    require(speed in (if (neo) ProgramLevels.neoSpeed else ProgramLevels.speed) && spin in ProgramLevels.spin && angle in ProgramLevels.fineAngle &&
        feed in ProgramLevels.feed && count in ProgramLevels.count) { "Check the settings for shot ${index + 1}." }
    val tables = model.tables
    val wheels = tables.wheelPair(speed, spin, neo)
    return MachineVisit(wheels.first, wheels.second, pan, tables.elevation(angle), count, 10 - feed,
        recoveryCheck && runMode != RunMode.NORMAL, index)
}

internal fun testShotProgram(step: Step, sport: Sport): Result<Y1Program> = runCatching {
    require(step.target in 1..15) { "Choose a court target before testing." }
    val model = sport.machine
    val shot = BasicShot(step.speed, step.angle, step.spin, step.feed)
    Y1Program(listOf(shot.entry(model.tables.pan(step.heading), 1, 0, model)), model, testShot = true)
}

internal fun BasicShot.testPan(model: MachineModel) = positions(Random(0), model).first().first

internal fun testShotProgram(shot: BasicShot, sport: Sport): Result<Y1Program> = runCatching {
    val model = sport.machine
    val pan = shot.testPan(model)
    Y1Program(listOf(shot.copy(recoveryCheck = false).entry(pan, 1, 0, model)), model, testShot = true)
}

internal val Drill.sport: Sport get() = customBag?.sport ?: placement.sport

internal fun machineProgram(drill: Drill?, preset: Preset?, seed: Long): Result<Y1Program> = runCatching {
    val random = Random(seed)
    val sport = drill?.sport ?: preset?.placement?.sport ?: Sport.Tennis
    val model = sport.machine
    val entries = when {
        drill?.shot != null -> drill.shot.positions(random, model).map { (pan, count) -> drill.shot.entry(pan, count, 0, model) }
        drill != null -> drill.steps.mapIndexed { index, step ->
            require(step.target in 1..15) { "Choose a court target for shot ${index + 1}." }
            BasicShot(step.speed, step.angle, step.spin, step.feed)
                .entry(model.tables.pan(step.heading), step.count.coerceIn(ProgramLevels.count), index, model)
        }
        preset != null -> preset.shots.flatMapIndexed { index, shot ->
            shot.positions(random, model).map { (pan, count) ->
                shot.entry(pan, (preset.visits[index].count * count).coerceAtMost(ProgramLevels.count.last), index, model)
            }
        }
        else -> emptyList()
    }
    require(entries.isNotEmpty()) { "Add a shot to this drill before starting." }
    Y1Program(entries, model)
}
