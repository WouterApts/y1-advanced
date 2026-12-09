package y1.advanced.app.ui.calibration

import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.machine.MachineVisit
import y1.advanced.app.machine.elevationRaw
import y1.advanced.app.machine.wheelPair
import kotlin.math.abs

/** [aim] is for drawing the shot; the pan in [visit] is what the Y1 receives. */
internal data class CalibrationStep(val label: String, val visit: MachineVisit, val aim: Float = 0f)

private fun signed(value: Number) = value.toFloat().let { v ->
    val whole = if (v % 1f == 0f) "${abs(v.toInt())}" else "${abs(v)}"
    if (v < 0) "−$whole" else "+$whole"
}

private fun calibrationShot(index: Int, speed: Int, angle: Int, spin: Int = 0, aim: Float = 0f): CalibrationStep {
    val (wheelA, wheelB) = wheelPair(speed, spin)
    val label = listOfNotNull("Speed $speed", "$angle°", if (spin != 0) "Spin ${signed(spin)}" else null,
        if (aim != 0f) "Aim ${signed(aim)}°" else null).joinToString(" · ")
    return CalibrationStep(label, MachineVisit(wheelA, wheelB, ShotGeometry.pan(aim), elevationRaw[angle / 5 - 1], 2, 6, false,
        index), aim)
}

internal object TrajectoryCalibration {
    const val title = "Trajectory Calibration"
    val steps = listOf(
        // Near the longest-flying angles, so distance reads launch speed.
        calibrationShot(0, 7, 45),
        calibrationShot(1, 9, 45),
        calibrationShot(2, 11, 40),
        // A low ball, whose distance follows the launch angle.
        calibrationShot(3, 11, 25),
        // Aim width and centre.
        calibrationShot(4, 10, 40, aim = -10f),
        calibrationShot(5, 10, 40, aim = 10f),
        // Both have the same mean wheel, so only spin tells them apart.
        calibrationShot(6, 12, 35, spin = 2),
        calibrationShot(7, 12, 35, spin = -2)
    )
}
