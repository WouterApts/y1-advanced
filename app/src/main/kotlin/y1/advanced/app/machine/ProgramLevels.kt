package y1.advanced.app.machine

import y1.advanced.app.data.Step
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.abs

// Ranges from Neo 2.3.2. Feed uses Neo's separate Y1 Feed scale.
internal object ProgramLevels {
    val count = 1..20
    val speed = 1..12
    // Neo's nine speed levels, for tests that compare packets with Neo's.
    val neoSpeed = 1..9
    val angle = 5..60 step 5
    // One level per Neo pan position, left to right.
    val neoAim = -10..10 step 5
    val aim = List(9) { -10f + 2.5f * it }
    val interval = 1..10
    val feed = 1..9
    val spin = -2..2

    fun supported(step: Step) = step.copy(count = step.count.coerceIn(count), speed = step.speed.coerceIn(speed),
        angle = angle.minBy { kotlin.math.abs(it.toLong() - step.angle) }, interval = step.interval.coerceIn(interval),
        feed = step.feed.coerceIn(feed), spin = step.spin.coerceIn(spin))
}
