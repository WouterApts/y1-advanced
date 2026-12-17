package y1.advanced.app.data

import y1.advanced.app.machine.ProgramLevels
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

    /** A quick shot's mode, which its tags show first. Null for a drill with targets. */
    val runMode get() = if (targets.isEmpty() && !randomized) (drill?.shot ?: preset?.shots?.singleOrNull())?.runMode else null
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
            val targets = drill.graph.playableTargets
            Selection("Dynamic drill", drill.name, drill.placement, drill.customBag,
                targets = cardTargets(drill), randomized = true,
                tags = drill.tags,
                stats = shotStats(targets.map { BasicShot(it.speed, it.angle, it.spin, it.feed) }), isSavedDrill = true,
                drill = drill)
        }
        drill?.shot != null -> Selection(if (drill.id == CUSTOM_ID) "Quick Shot" else "Saved drill · Quick Shot",
            if (drill.id == CUSTOM_ID) "Quick Shot" else drill.name, drill.placement, drill.customBag,
            tags = drill.tags,
            note = "Recovery Check".takeIf { drill.shot.recoveryCheck },
            stats = shotStats(adjusted(drill.shots)), isSavedDrill = drill.id != CUSTOM_ID, drill = drill)
        drill != null -> Selection("Saved drill", drill.name.ifBlank { "Untitled drill" }, drill.placement, drill.customBag,
            targets = drill.steps.map { TargetPreview(it.target, it.count.coerceIn(ProgramLevels.count)) },
            tags = drill.tags,
            stats = shotStats(adjusted(drill.shots)), isSavedDrill = true, drill = drill)
        preset != null -> Selection("Built-in · ${preset.category}", preset.name, preset.placement,
            tags = BuiltInTags.of(preset.id), stats = shotStats(adjusted(preset.shots)), preset = preset)
        else -> null
    }
}

/**
 * Each setting as a range over [shots]. Single shots also show their aim.
 */
internal fun shotStats(shots: List<BasicShot>) = if (shots.isEmpty()) emptyList() else buildList {
    val single = shots.singleOrNull()
    add("Speed" to span(shots.map { it.speed }))
    single?.let { add(aimStat(it)) }
    add("Angle" to span(shots.map { it.angle }, "°"))
    add("Spin" to span(shots.map { it.spin }))
    add("Feed" to span(shots.map { it.feed }))
}

private fun aimStat(shot: BasicShot) = "Aim" to when (shot.runMode) {
    RunMode.NORMAL -> degrees(shot.aim)
    RunMode.SWEEP -> "±10°"
    else -> "±" + degrees(shot.width)
}

private fun degrees(value: Float): String {
    val size = abs(value)
    return (if (value < 0f) "−" else "") + (if (size % 1f == 0f) "${size.toInt()}" else "$size") + "°"
}

// Hair space + word joiner keep the unit tight against the number without wrapping.
internal const val SecondsUnit = "\u200A\u2060s"

internal fun List<Pair<String, String>>.feedShown(seconds: Boolean): List<Pair<String, String>> = if (!seconds) this else map { stat ->
    val feeds = stat.second.split('–').map { it.trim().toIntOrNull() }
    if (stat.first != "Feed" || feeds.any { it == null }) stat
    else stat.first to span(feeds.map { ProgramLevels.seconds(it!!) }) + SecondsUnit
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
    drill.graph?.playableTargets?.distinctBy { it.target }?.sortedBy { it.target }?.map { TargetPreview(it.target, it.count.coerceIn(ProgramLevels.count)) }
        ?: drill.steps.map { TargetPreview(it.target, it.count.coerceIn(ProgramLevels.count)) }
