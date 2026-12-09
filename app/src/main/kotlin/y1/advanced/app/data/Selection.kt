package y1.advanced.app.data

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.text
import androidx.compose.ui.unit.*
import kotlin.math.abs

data class TargetPreview(val target: Int, val count: Int = 1)

data class Selection(
    val kind: String,
    val name: String,
    val placement: BagPosition,
    val customBag: CustomBagPosition? = null,
    val targets: List<TargetPreview> = emptyList(),
    val randomized: Boolean = false,
    val tags: List<String> = emptyList(),
    val note: String? = null,
    val stats: List<Pair<String, String>> = emptyList(),
    val isSavedDrill: Boolean = false,
    val training: TrainingContext? = null,
    val balls: Int? = null,
    /** What it was made from, for the court chart. */
    val drill: Drill? = null,
    val preset: Preset? = null
) {
    val label get() = kind.takeIf { it != name }
}

data class TrainingContext(val name: String, val size: Int, val current: Int?)

internal fun trainingSelection(training: Training, items: List<TrainingItem>, current: Int?): Selection {
    val reached = current?.takeIf { it in items.indices }
    val at = items.getOrNull(reached ?: 0)
    val summary = TrainingContext(training.name, items.size, reached)
    val drill = at?.let { selectionOf(it.drill, it.preset)?.copy(balls = it.ballLimit) }
    return drill?.copy(training = summary)
        ?: Selection("Training", training.name, BagPosition.BASELINE, training = summary)
}

/** [feeds] overrides each visit's Feed. */
fun selectionOf(drill: Drill?, preset: Preset?, feeds: List<Int>? = null): Selection? {
    preset?.drill?.let { builtIn ->
        return selectionOf(drill ?: builtIn, null, feeds)?.copy(kind = "Built-in · ${preset.category}", isSavedDrill = false,
            preset = preset)
    }
    fun adjusted(shots: List<BasicShot>) = shots.mapIndexed { i, shot -> feeds?.getOrNull(i)?.let { shot.copy(feed = it) } ?: shot }
    return when {
        drill?.graph != null -> {
            val targets = drill.graph.targets
            Selection("Dynamic drill", drill.name, drill.placement, drill.customBag,
                targets = cardTargets(drill), randomized = true,
                tags = drill.tags,
                stats = shotStats(targets.map { BasicShot(it.speed, it.angle, it.spin, it.feed) }), isSavedDrill = true,
                drill = drill)
        }
        drill?.shot != null -> Selection(if (drill.id == CUSTOM_ID) "Quick shot" else "Saved drill · Quick shot",
            if (drill.id == CUSTOM_ID) "Quick shot" else drill.name, drill.placement, drill.customBag,
            tags = drill.tags,
            note = "Recovery Check".takeIf { drill.shot.recoveryCheck },
            stats = shotStats(adjusted(drill.shots)), isSavedDrill = drill.id != CUSTOM_ID, drill = drill)
        drill != null -> Selection("Saved drill", drill.name.ifBlank { "Untitled drill" }, drill.placement, drill.customBag,
            targets = drill.steps.map { TargetPreview(it.target, it.count) },
            tags = drill.tags,
            stats = shotStats(adjusted(drill.shots)), isSavedDrill = true, drill = drill)
        preset != null -> Selection("Built-in · ${preset.category}", preset.name, preset.placement,
            stats = shotStats(adjusted(preset.shots)), preset = preset)
        else -> null
    }
}

/** Each setting as a range over [shots]. A quick shot, which is one shot, also has its aim and its pattern. */
internal fun shotStats(shots: List<BasicShot>) = if (shots.isEmpty()) emptyList() else buildList {
    val single = shots.singleOrNull()
    add("Speed" to span(shots.map { it.speed }))
    single?.let(::aimText)?.let { add("Aim" to it) }
    add("Angle" to span(shots.map { it.angle }, "°"))
    add("Spin" to span(shots.map { it.spin }))
    add("Feed" to span(shots.map { it.feed }))
    single?.let { add("Pattern" to it.runMode.label) }
}

/**
 * The aim as the Quick Shot screen sets it: the heading for Fixed, and the ± width for the two-sided and random
 * patterns. A sweep has no aim setting.
 */
private fun aimText(shot: BasicShot): String? = when {
    shot.runMode == RunMode.NORMAL -> degrees(shot.aim)
    shot.runMode.symmetric -> "±" + degrees(shot.width)
    else -> null
}

private fun degrees(value: Float): String {
    val size = abs(value)
    return (if (value < 0f) "−" else "") + (if (size % 1f == 0f) "${size.toInt()}" else "$size") + "°"
}

internal fun span(values: List<Int>, unit: String = ""): String {
    fun text(v: Int) = (if (v < 0) "−${-v}" else "$v") + unit
    val low = values.min()
    val high = values.max()
    return when {
        low == high -> text(low)
        low < 0 -> "${text(low)} to ${text(high)}"
        else -> "${text(low)}–${text(high)}"
    }
}

internal fun cardTargets(drill: Drill): List<TargetPreview> =
    drill.graph?.targets?.distinctBy { it.target }?.sortedBy { it.target }?.map { TargetPreview(it.target, it.count) }
        ?: drill.steps.map { TargetPreview(it.target, it.count) }
