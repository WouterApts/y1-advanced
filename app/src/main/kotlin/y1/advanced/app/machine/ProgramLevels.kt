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

internal object ProgramLevels {
    // Wire count is 1..20, but firmware 1.2.11 feeds count - 1 for counts >= 2, capping user count at 19.
    val count = 1..19
    val speed = 1..12
    val neoSpeed = 1..9
    val angle = 5..60 step 5
    val neoAim = -10..10 step 5
    val aim = List(9) { -10f + 2.5f * it }
    /** Every angle and aim a shot can have. [angle] and [aim] are the usual steps; the sliders reach these on request. */
    val fineAngle = angle.first..angle.last
    val fineAim = List(41) { -10f + FineAimStep * it }
    const val FineAimStep = .5f
    val interval = 1..10
    // Feed 1..9 map to timing 9..1; Feed 10 sends timing 0.
    val feed = 1..10
    val spin = -2..2
    const val LongestTiming = 9
    val extraSeconds = 0..LongestTiming - 1

    // Pause (10 - feed) plus the ~2 s feed cycle measured on firmware 1.2.11.
    fun seconds(feed: Int) = 12 - feed.coerceIn(this.feed)

    fun timing(feed: Int, extra: Int = 0) = (10 - feed + extra.coerceAtLeast(0)).coerceAtMost(maxOf(LongestTiming, 10 - feed))

    fun supported(step: Step) = step.copy(count = step.count.coerceIn(count), speed = step.speed.coerceIn(speed),
        angle = step.angle.coerceIn(fineAngle), interval = step.interval.coerceIn(interval),
        feed = step.feed.coerceIn(feed), spin = step.spin.coerceIn(spin))
}
