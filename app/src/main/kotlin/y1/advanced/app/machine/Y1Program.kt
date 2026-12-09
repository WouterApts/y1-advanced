package y1.advanced.app.machine

import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Preset
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.RunMode
import y1.advanced.app.data.Step
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.heading
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.random.Random

internal data class MachineVisit(val wheelA: Int, val wheelB: Int, val pan: Int, val elevation: Int,
    val count: Int, val timing: Int, val recovery: Boolean, val selectionIndex: Int)

/** A drill as the Y1 receives it: one entry per visit. */
internal data class Y1Program(val entries: List<MachineVisit>, val testShot: Boolean = false) {
    fun payload(): ByteArray = ByteArrayOutputStream().apply {
        write(0x18)
        write(if (testShot) 0 else 1)
        for (entry in entries) {
            val body = ByteArrayOutputStream().apply {
                field(0x18, entry.wheelA)
                field(0x20, entry.wheelB)
                field(0x28, entry.pan)
                field(0x30, entry.elevation)
                field(0x38, entry.count)
                field(0x40, entry.timing)
                field(0x48, if (entry.recovery) 1 else 0)
            }
            field(0x22, body.size())
            body.writeTo(this)
        }
        field(0x28, 0)
    }.toByteArray()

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
private fun lateral(neo: Boolean) = ProgramLevels.neoAim.map { ShotGeometry.pan(it.toFloat(), neo) }

internal val elevationRaw = listOf(1305, 1500, 1630, 1745, 1890, 2025, 2215, 2320, 2465, 2590, 2740, 2900)

// Neo's speed levels as captured. The Y1's lowest wheel value is 140.
private val neoWheels = listOf(147, 154, 168, 182, 196, 205, 224, 238, 250)

// Above 196 each step moves the bounce about 1 to 2 m, so the steps are smallest where the bounce changes most.
private val advancedWheels = listOf(154, 164, 174, 184, 196, 206, 212, 218, 224, 232, 240, 250)

private fun nearestAdvancedLevel(wheel: Int) = advancedWheels.indices.minBy { abs(advancedWheels[it] - wheel) } + 1

internal fun advancedLevelForNeo(level: Int) = nearestAdvancedLevel(neoWheels[level.coerceIn(ProgramLevels.neoSpeed) - 1])

internal fun wheelPair(speed: Int, spin: Int, neo: Boolean = false): Pair<Int, Int> {
    val base = (if (neo) neoWheels else advancedWheels)[speed - 1]
    val difference = 14 * abs(spin)
    val high = maxOf(base, 140 + difference)
    val low = high - difference
    return if (spin >= 0) high to low else low to high
}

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

internal fun BasicShot.positions(random: Random, neo: Boolean = false): List<Pair<Int, Int>> {
    val lateral = lateral(neo)
    val pan = { aim: Float -> ShotGeometry.pan(aim, neo) }
    return when (runMode) {
        RunMode.TWO_LINE -> listOf(pan(-width) to 1, pan(width) to 1)
        RunMode.SWEEP -> (lateral + lateral.drop(1).dropLast(1).reversed()).map { it to 1 }
        RunMode.TWO_LINE_RANDOM, RunMode.OSCILLATE ->
            randomVisits(randomAims(), random).map { (aim, count) -> pan(aim) to count }
        else -> listOf(pan(aim) to 1)
    }
}

internal fun BasicShot.entry(pan: Int, count: Int, index: Int, neo: Boolean = false): MachineVisit {
    require(speed in (if (neo) ProgramLevels.neoSpeed else ProgramLevels.speed) && spin in ProgramLevels.spin && angle in ProgramLevels.angle &&
        feed in ProgramLevels.feed && count in ProgramLevels.count) { "Check the settings for shot ${index + 1}." }
    val wheels = wheelPair(speed, spin, neo)
    return MachineVisit(wheels.first, wheels.second, pan, elevationRaw[angle / 5 - 1], count, 10 - feed,
        recoveryCheck && runMode != RunMode.NORMAL, index)
}

internal fun testShotProgram(step: Step): Result<Y1Program> = runCatching {
    require(step.target in 1..15) { "Choose a court target before testing." }
    val shot = BasicShot(step.speed, step.angle, step.spin, step.feed)
    Y1Program(listOf(shot.entry(ShotGeometry.pan(step.heading), 1, 0)), testShot = true)
}

internal fun BasicShot.testPan() = positions(Random(0)).first().first

internal fun testShotProgram(shot: BasicShot): Result<Y1Program> = runCatching {
    val pan = shot.testPan()
    Y1Program(listOf(shot.copy(recoveryCheck = false).entry(pan, 1, 0)), testShot = true)
}

internal fun machineProgram(drill: Drill?, preset: Preset?, seed: Long): Result<Y1Program> = runCatching {
    val random = Random(seed)
    val entries = when {
        drill?.shot != null -> drill.shot.positions(random).map { (pan, count) -> drill.shot.entry(pan, count, 0) }
        drill != null -> drill.steps.mapIndexed { index, step ->
            require(step.target in 1..15) { "Choose a court target for shot ${index + 1}." }
            BasicShot(step.speed, step.angle, step.spin, step.feed)
                .entry(ShotGeometry.pan(step.heading), step.count, index)
        }
        preset != null -> preset.shots.flatMapIndexed { index, shot ->
            shot.positions(random).map { (pan, count) ->
                shot.entry(pan, (preset.visits[index].count * count).coerceAtMost(ProgramLevels.count.last), index)
            }
        }
        else -> emptyList()
    }
    require(entries.isNotEmpty()) { "Add a shot to this drill before starting." }
    Y1Program(entries)
}
