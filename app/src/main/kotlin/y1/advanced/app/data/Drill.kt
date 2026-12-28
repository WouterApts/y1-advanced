package y1.advanced.app.data

import y1.advanced.app.geometry.withBag
import y1.advanced.app.machine.ProgramLevels
import androidx.compose.runtime.*
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class Step(
    val target: Int,
    val id: String = UUID.randomUUID().toString(),
    val count: Int = 1,
    val speed: Int = 10,
    val angle: Int = 25,
    val interval: Int = 1,
    val feed: Int = 7,
    val spin: Int = 0,
    val aim: Float? = null
)

@Serializable
enum class DrillType(val label: String) {
    Sequence("Sequence"), Dynamic("Dynamic"), Custom("Quick Shot")
}

/**
 * The longest name the name fields take. About this many characters fit in two lines of the selected drill on Home, at
 * its smallest title size, on a 411 dp wide phone.
 */
internal const val DrillNameMaxLength = 60

@Serializable
data class Drill(
    val name: String,
    val id: String = UUID.randomUUID().toString(),
    val steps: List<Step> = emptyList(),
    val bagPosition: BagPosition? = null,
    val customBag: CustomBagPosition? = null,
    // Set for a quick shot, which repeats one shot. Other drills use steps.
    val shot: BasicShot? = null,
    val graph: RandomGraph? = null,
    val tags: List<String> = emptyList(),
    /** Epoch milliseconds. */
    val updatedAt: Long = 0L,
    val note: String = ""
) {
    val placement get() = bagPosition ?: BagPosition.BASELINE
    val placementLabel get() = customBag?.name ?: placement.description
    val balls get() = steps.sumOf { it.count }
    val runnable get() = shot != null || steps.isNotEmpty() || graph?.start != null
    val type get() = when {
        graph != null -> DrillType.Dynamic
        shot != null -> DrillType.Custom
        else -> DrillType.Sequence
    }
    val shots get() = shot?.let(::listOf) ?: steps.map { BasicShot(it.speed, it.angle, it.spin, it.feed) }
    fun move(from: Int, to: Int): Drill {
        if (from !in steps.indices || to !in steps.indices || from == to) return this
        val reordered = steps.toMutableList()
        reordered.add(to, reordered.removeAt(from))
        return copy(steps = reordered)
    }
    fun duplicate(newName: String): Drill = copy(
        name = newName.trim().ifBlank { "Untitled drill" },
        id = UUID.randomUUID().toString(),
        steps = steps.map { it.copy(id = UUID.randomUUID().toString()) },
        graph = graph?.duplicate(),
        tags = cleanTags(tags)
    )
}

@Serializable
enum class RunMode(val label: String) {
    NORMAL("Single"), OSCILLATE("Random"), SWEEP("Sweep"), TWO_LINE("2-Line"), TWO_LINE_RANDOM("2-Line Random");

    val symmetric get() = this == TWO_LINE || this == TWO_LINE_RANDOM || this == OSCILLATE
    val random get() = this == TWO_LINE_RANDOM || this == OSCILLATE
    val defaultWidth get() = 5f

    companion object {
        val selectable = listOf(NORMAL, TWO_LINE, TWO_LINE_RANDOM, SWEEP, OSCILLATE)
        val widths = ProgramLevels.aim.filter { it > 0f }
        /** Two lines can stand at any fine width. Random keeps to [widths], because it draws its aims from the usual steps. */
        val fineWidths = ProgramLevels.fineAim.filter { it >= widths.first() }
    }
}

@Serializable
data class BasicShot(val speed: Int = 3, val angle: Int = 60, val spin: Int = 0, val feed: Int = 3,
    val runMode: RunMode = RunMode.NORMAL, val recoveryCheck: Boolean = false,
    val aim: Float = 0f,
    /** The ± width of a two-sided pattern. Single uses [aim] instead. Null gives the pattern's default width. */
    val spread: Float? = null) {
    fun details() = listOf("Speed" to "$speed", "Feed" to "$feed", "Angle" to "${angle}°", "Spin" to "$spin")
    val width get() = (spread ?: runMode.defaultWidth).coerceIn(RunMode.widths.first(), RunMode.widths.last())
    fun withMode(mode: RunMode): BasicShot {
        val twoLine = setOf(RunMode.TWO_LINE, RunMode.TWO_LINE_RANDOM)
        return copy(runMode = mode, spread = spread.takeIf { mode in twoLine && runMode in twoLine })
    }
}

const val CUSTOM_ID = "custom"

/**
 * The Quick Shot a sport starts with until one is saved. Drills read from JSON still use [BasicShot]'s defaults
 * for missing fields.
 */
internal fun firstQuickShot(sport: Sport) = Drill("Quick Shot", CUSTOM_ID, bagPosition = sport.newDrillBag,
    shot = BasicShot(speed = if (sport == Sport.Pickleball) 8 else 10, angle = 30, spin = 0, feed = 7,
        runMode = RunMode.TWO_LINE, aim = 0f))

internal fun uniqueName(base: String, taken: Collection<String>): String {
    val used = taken.map { it.trim().lowercase() }.toSet()
    val clean = base.trim().ifBlank { "Untitled drill" }
    if (clean.lowercase() !in used) return clean
    var n = 2
    while ("$clean $n".lowercase() in used) n++
    return "$clean $n"
}

internal fun copyName(base: String, taken: Collection<String>): String {
    val clean = base.trim().ifBlank { "Untitled drill" }
    return uniqueName("$clean - copy", taken)
}

internal fun Drill.syncCustomBag(updated: CustomBagPosition): Drill =
    if (customBag?.id == updated.id) withBag(placement, updated) else this
