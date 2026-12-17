package y1.advanced.app.ui.calibration

import y1.advanced.app.data.Sport
import y1.advanced.app.machine.MachineModel
import y1.advanced.app.machine.MachineVisit
import kotlin.math.abs

/** [aim] is for drawing the shot; the pan in [visit] is what the Y1 receives. */
internal data class CalibrationStep(val label: String, val visit: MachineVisit, val aim: Float = 0f)

private fun signed(value: Number) = value.toFloat().let { v ->
    val whole = if (v % 1f == 0f) "${abs(v.toInt())}" else "${abs(v)}"
    if (v < 0) "−$whole" else "+$whole"
}

private fun calibrationShot(index: Int, speed: Int, angle: Int, spin: Int = 0, aim: Float = 0f,
    model: MachineModel = MachineModel.Y1): CalibrationStep {
    val tables = model.tables
    val (wheelA, wheelB) = tables.wheelPair(speed, spin)
    val label = listOfNotNull("Speed $speed", "$angle°", if (spin != 0) "Spin ${signed(spin)}" else null,
        if (aim != 0f) "Aim ${signed(aim)}°" else null).joinToString(" · ")
    return CalibrationStep(label, MachineVisit(wheelA, wheelB, tables.pan(aim), tables.elevation(angle), 2, 6, false,
        index), aim)
}

internal object TrajectoryCalibration {
    const val title = "Trajectory calibration"

    val steps = listOf(
        calibrationShot(0, 7, 35),
        calibrationShot(1, 12, 30),
        calibrationShot(2, 11, 30, aim = -10f),
        calibrationShot(3, 11, 30, aim = 10f),
        calibrationShot(4, 10, 30, aim = -10f),
        calibrationShot(5, 10, 30, aim = 10f),
        calibrationShot(6, 8, 60, aim = -10f),
        calibrationShot(7, 8, 60, aim = 10f),
        calibrationShot(8, 12, 30, spin = 2),
        calibrationShot(9, 12, 30, spin = -2)
    )

    val padelSteps = listOf(
        calibrationShot(0, 5, 50),
        calibrationShot(1, 8, 35),
        calibrationShot(2, 9, 25, aim = -10f),
        calibrationShot(3, 9, 25, aim = 10f),
        calibrationShot(4, 8, 30, aim = -10f),
        calibrationShot(5, 8, 30, aim = 10f),
        calibrationShot(6, 6, 60, aim = -10f),
        calibrationShot(7, 6, 60, aim = 10f),
        calibrationShot(8, 10, 30, spin = 2),
        calibrationShot(9, 10, 30, spin = -2)
    )

    val pickleballSteps = listOf(
        calibrationShot(0, 6, 30, model = MachineModel.Y1PB),
        calibrationShot(1, 9, 20, model = MachineModel.Y1PB),
        calibrationShot(2, 8, 25, aim = -7.5f, model = MachineModel.Y1PB),
        calibrationShot(3, 8, 25, aim = 7.5f, model = MachineModel.Y1PB),
        calibrationShot(4, 7, 30, aim = -7.5f, model = MachineModel.Y1PB),
        calibrationShot(5, 7, 30, aim = 7.5f, model = MachineModel.Y1PB),
        calibrationShot(6, 6, 60, aim = -7.5f, model = MachineModel.Y1PB),
        calibrationShot(7, 6, 60, aim = 7.5f, model = MachineModel.Y1PB),
        calibrationShot(8, 9, 35, spin = 2, model = MachineModel.Y1PB),
        calibrationShot(9, 9, 35, spin = -2, model = MachineModel.Y1PB)
    )

    fun steps(sport: Sport) = when (sport) {
        Sport.Tennis -> steps
        Sport.Padel -> padelSteps
        Sport.Pickleball -> pickleballSteps
    }
}
