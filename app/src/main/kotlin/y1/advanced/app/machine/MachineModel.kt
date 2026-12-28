package y1.advanced.app.machine

import y1.advanced.app.data.Sport
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

@Serializable
enum class MachineModel(val modelNumber: String, val label: String) {
    Y1("Y1", "Y1 Tennis"), Y1PB("Y1PB", "Y1 Pickleball");

    val sports: List<Sport> get() = Sport.entries.filter { it.machine == this }

    internal val tables: MachineTables get() = when (this) {
        Y1 -> MachineTables.Y1
        Y1PB -> MachineTables.Y1PB
    }

    companion object {
        fun of(modelNumber: String): MachineModel? = entries.firstOrNull { it.modelNumber == modelNumber }
    }
}

val Sport.machine: MachineModel get() = when (this) {
    Sport.Tennis, Sport.Padel -> MachineModel.Y1
    Sport.Pickleball -> MachineModel.Y1PB
}

internal class MachineTables private constructor(
    val wheels: List<Int>,
    val neoWheels: List<Int>,
    val elevations: List<Int>,
    val pans: List<Int>,
    val neoPans: List<Int>,
) {
    init {
        require(wheels.size == ProgramLevels.speed.last && neoWheels.size == ProgramLevels.neoSpeed.last)
        require(elevations.size == ProgramLevels.angle.count() && pans.size == ProgramLevels.neoAim.count())
    }

    val wheelRange get() = LowestWheel..wheels.last()
    val panRange get() = minOf(pans.min(), neoPans.min())..maxOf(pans.max(), neoPans.max())
    val elevationRange get() = elevations.first()..elevations.last()

    fun accepts(visit: MachineVisit) = visit.wheelA in wheelRange && visit.wheelB in wheelRange &&
        visit.pan in panRange && visit.elevation in elevationRange && visit.count in ProgramLevels.count

    // An angle between two levels lies in proportion between their elevations.
    fun elevation(angle: Int): Int {
        val i = ((angle - ProgramLevels.angle.first) / ProgramLevels.angle.step).coerceIn(0, elevations.lastIndex - 1)
        val level = (angle - ProgramLevels.angle.first) / ProgramLevels.angle.step.toDouble()
        return (elevations[i] + (level - i) * (elevations[i + 1] - elevations[i])).roundToInt()
    }

    fun pan(heading: Float, neo: Boolean = false): Int {
        require(heading % ProgramLevels.FineAimStep == 0f) { "Choose an aim in 0.5-degree steps." }
        val anchors = if (neo) neoPans else pans
        val level = (heading.coerceIn(ProgramLevels.aim.first(), ProgramLevels.aim.last()) - ProgramLevels.neoAim.first) /
            ProgramLevels.neoAim.step.toDouble()
        val i = level.toInt().coerceAtMost(anchors.lastIndex - 1)
        return (anchors[i] + (level - i) * (anchors[i + 1] - anchors[i])).roundToInt()
    }

    // Spin lowers one wheel by SpinDifference per level; both rise if needed to stay >= LowestWheel.
    fun wheelPair(speed: Int, spin: Int, neo: Boolean = false): Pair<Int, Int> {
        val base = (if (neo) neoWheels else wheels)[speed - 1]
        val difference = SpinDifference * abs(spin)
        val high = maxOf(base, LowestWheel + difference)
        val low = high - difference
        return if (spin >= 0) high to low else low to high
    }

    fun nearestLevel(wheel: Int) = wheels.indices.minBy { abs(wheels[it] - wheel) } + 1

    fun levelForNeo(level: Int) = nearestLevel(neoWheels[level.coerceIn(ProgramLevels.neoSpeed) - 1])

    companion object {
        const val LowestWheel = 140
        const val SpinDifference = 14

        val Y1 = MachineTables(
            wheels = listOf(154, 164, 174, 184, 196, 206, 212, 218, 224, 232, 240, 250),
            neoWheels = listOf(147, 154, 168, 182, 196, 205, 224, 238, 250),
            elevations = listOf(1305, 1500, 1630, 1745, 1890, 2025, 2215, 2320, 2465, 2590, 2740, 2900),
            // 1400 mirrors 2700 on court; Neo sends 1500 for +10°.
            pans = listOf(2700, 2400, 2100, 1850, 1400),
            neoPans = listOf(2700, 2400, 2100, 1850, 1500),
        )

        val Y1PB = MachineTables(
            wheels = listOf(158, 162, 168, 175, 181, 186, 191, 196, 203, 210, 224, 238),
            neoWheels = listOf(158, 162, 168, 175, 186, 196, 210, 224, 238),
            elevations = List(12) { 1305 + 145 * it },
            pans = listOf(3000, 2600, 2100, 1850, 1300),
            neoPans = listOf(3000, 2600, 2100, 1850, 1300),
        )
    }
}
