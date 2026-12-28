package y1.advanced.app.ui.session

import y1.advanced.app.data.DrillSnapshot
import y1.advanced.app.data.cardDrill
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Preset
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.machine.Y1Program
import y1.advanced.app.machine.machineProgram
import kotlin.random.Random

internal data class SessionNode(
    val id: String,
    val label: String,
    val description: String,
    val feed: Int
)

internal data class TrainingPlan(
    val drill: Drill?,
    val program: Result<Y1Program>,
    val graph: RandomGraph? = null,
    val nodes: List<SessionNode> = emptyList(),
    /** Maps each generated visit index in [drill].steps to its index in [nodes]. */
    val visitNodes: List<Int> = emptyList(),
    val extraSeconds: List<Int> = emptyList()
)

internal fun prepareTraining(chosen: Drill?, preset: Preset?, seed: Long): TrainingPlan {
    val graph = chosen?.graph
    if (graph == null) {
        val sessionDrill = chosen
        return TrainingPlan(sessionDrill, machineProgram(sessionDrill, preset, seed))
    }
    val badged = graph.withBadges()
    val generated = runCatching { badged.generateCompressed(RandomGraph.LoopLength, ProgramLevels.count.last, Random(seed)) }.getOrElse {
        return TrainingPlan(chosen.copy(graph = null, steps = emptyList()),
            Result.failure(IllegalArgumentException("Check the starting shot and connection percentages.")),
            graph = badged)
    }
    val shots = badged.states.flatMap { state -> state.members.map { state to it } }
    val shotIndex = shots.withIndex().associate { (i, pair) -> (pair.first.id to pair.second.id) to i }
    val letters = badged.shotLetters()
    val nodes = shots.map { (state, member) ->
        val label = "${member.target}${letters[state.id to member.id].orEmpty()}"
        SessionNode(
            id = member.id,
            label = label,
            description = "Target $label",
            feed = member.feed.coerceIn(ProgramLevels.feed)
        )
    }
    val route = generated.map { it.step }
    val visitNodes = generated.map { shotIndex.getValue(it.stateId to it.memberId) }
    val extras = generated.map { it.extraSeconds }
    val sessionDrill = chosen.copy(graph = null, steps = route)
    return TrainingPlan(sessionDrill, machineProgram(sessionDrill, preset, seed).map { it.withExtraSeconds(extras) },
        badged, nodes, visitNodes, extras)
}

/** Use the original dynamic drill so history retains the groups, probabilities and extra waits. */
internal fun playedSnapshot(drill: Drill?, preset: Preset?, program: Y1Program, seed: Long): DrillSnapshot? {
    val source = drill ?: preset?.cardDrill() ?: return null
    if (source.graph != null) return DrillSnapshot(source.copy(updatedAt = 0), seed)
    val shot = source.shot
    val played = if (shot != null) {
        source.copy(shot = shot.copy(feed = 10 - program.entries.first().timing))
    } else {
        source.copy(steps = program.entries.mapIndexed { i, visit ->
            source.steps[visit.selectionIndex].copy(id = i.toString(), feed = 10 - visit.timing, count = visit.count)
        })
    }
    return DrillSnapshot(played.copy(updatedAt = 0), if (shot?.runMode?.random == true) seed else 0)
}
