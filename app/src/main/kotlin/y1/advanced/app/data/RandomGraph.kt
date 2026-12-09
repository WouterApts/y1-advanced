package y1.advanced.app.data

import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.random.Random

@Serializable
data class DrillState(
    val members: List<Step>,
    val x: Float,
    val y: Float,
    val id: String = UUID.randomUUID().toString(),
    val chances: Map<String, Int> = emptyMap(),
    val badgeNumber: Int = 0
) {
    // A new state repeats itself until the user connects it.
    val exits get() = chances.ifEmpty { mapOf(id to 100) }
    val label get() = members.joinToString(" · ") { it.target.toString() }

    private val memberLetters by lazy { duplicateLetters(members.groupBy { it.target }.values) { it.id } }
    fun memberLetter(member: Step) = memberLetters[member.id].orEmpty()
    fun memberNumber(member: Step) = "${member.target}${memberLetter(member)}"

    fun copyShot(member: Step, x: Float, y: Float): DrillState {
        val shot = member.copy(id = UUID.randomUUID().toString())
        val node = DrillState(listOf(shot), x, y)
        return node.copy(chances = chances.mapKeys { (to, _) -> if (to == id) node.id else to })
    }

    fun connect(to: String) = when {
        to == id || to in exits -> this
        exits == mapOf(id to 100) -> copy(chances = mapOf(to to 100))
        else -> copy(chances = exits + (to to 0))
    }

    fun withChances(routes: Map<String, Int>): DrillState? {
        if (routes.values.any { it !in 0..100 } || routes.values.sum() != 100) return null
        return if (routes == exits) this else copy(chances = routes.toMap())
    }
}

data class GeneratedVisit(val step: Step, val stateId: String, val memberId: String)

/** A dynamic drill: shots as states, with the chance that each shot follows another. */
@Serializable
data class RandomGraph(
    val states: List<DrillState> = emptyList(),
    val startId: String? = null
) {
    val start get() = states.find { it.id == startId } ?: states.firstOrNull()
    val targets get() = states.flatMap { it.members }
    fun replace(state: DrillState) = copy(states = states.map { if (it.id == state.id) state else it })

    fun withBadges(): RandomGraph {
        if (states.none { it.badgeNumber == 0 }) return this
        var next = states.maxOf { it.badgeNumber } + 1
        return copy(states = states.map { if (it.badgeNumber == 0) it.copy(badgeNumber = next++) else it })
    }

    private val lettersById by lazy {
        val matchingTargets = states.sortedBy { it.badgeNumber }.groupBy { state -> state.members.map { it.target }.sorted() }
        duplicateLetters(matchingTargets.values) { it.id }
    }

    fun badge(state: DrillState) = lettersById[state.id].orEmpty()
    fun shotName(state: DrillState): String {
        if (state.members.size == 1) return "Target ${state.label}${badge(state)}"
        return listOf("Group ${state.label}", badge(state)).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    fun shotLetters(): Map<Pair<String, String>, String> {
        val shots = states.flatMap { state -> state.members.map { state.id to it } }
        return duplicateLetters(shots.groupBy { (_, step) -> step.target }.values) { (stateId, step) -> stateId to step.id }
    }

    fun generateVisits(visits: Int, random: Random): List<GeneratedVisit> {
        require(visits in lengths)
        var state = start ?: return emptyList()
        val byId = states.associateBy { it.id }
        return List(visits) { index ->
            val source = state
            val shot = source.members.random(random)
            if (index + 1 < visits) {
                var draw = random.nextInt(100)
                val destination = source.exits.entries.first { (_, chance) ->
                    draw -= chance
                    draw < 0
                }.key
                state = byId.getValue(destination)
            }
            GeneratedVisit(shot.copy(id = "visit-$index"), source.id, shot.id)
        }
    }

    fun generate(visits: Int, random: Random): List<Step> = generateVisits(visits, random).map { it.step }

    /** Merges repeats of the same shot into one visit's [Step.count], up to [maxCount], so 25 visits hold a longer run. */
    fun generateCompressed(slots: Int, maxCount: Int, random: Random): List<GeneratedVisit> {
        require(slots in lengths && maxCount >= 1)
        var state = start ?: return emptyList()
        val byId = states.associateBy { it.id }
        val out = ArrayList<GeneratedVisit>(slots)
        while (true) {
            val source = state
            val shot = source.members.random(random)
            val shotCount = shot.count.coerceIn(1, maxCount)
            val last = out.lastOrNull()
            if (last != null && last.stateId == source.id && last.memberId == shot.id &&
                last.step.count + shotCount <= maxCount) {
                out[out.lastIndex] = last.copy(step = last.step.copy(count = last.step.count + shotCount))
            } else {
                if (out.size == slots) break
                out += GeneratedVisit(shot.copy(id = "visit-${out.size}", count = shotCount), source.id, shot.id)
            }
            var draw = random.nextInt(100)
            val destination = source.exits.entries.first { (_, chance) ->
                draw -= chance
                draw < 0
            }.key
            state = byId.getValue(destination)
        }
        return out
    }

    // Keep the routes of the first chosen state, and point all incoming routes to it.
    fun group(ids: List<String>): RandomGraph {
        val selected = ids.distinct().mapNotNull { id -> states.find { it.id == id } }
        if (selected.size < 2) return this
        val first = selected.first()
        val absorbed = selected.drop(1).map { it.id }.toSet()
        return copy(startId = if (start?.id in absorbed) first.id else start?.id,
            states = states.filterNot { it.id in absorbed }.map { state ->
                val routes = mutableMapOf<String, Int>()
                state.chances.forEach { (id, chance) ->
                    val to = if (id in absorbed) first.id else id
                    routes[to] = routes.getOrDefault(to, 0) + chance
                }
                state.copy(chances = routes, members = if (state.id == first.id) selected.flatMap { it.members } else state.members)
            })
    }

    fun ungroup(state: DrillState): RandomGraph {
        if (state.members.size < 2) return this
        val singles = state.members.mapIndexed { index, step ->
            if (index == 0) state.copy(members = listOf(step))
            else {
                val single = DrillState(listOf(step), state.x + 76 * (index % 3), state.y + 80 * (1 + index / 3))
                single.copy(chances = state.chances.mapKeys { (to, _) -> if (to == state.id) single.id else to })
            }
        }
        return copy(states = states.flatMap { if (it.id == state.id) singles else listOf(it) })
    }

    fun removeMember(state: DrillState, memberId: String): RandomGraph {
        val kept = state.members.filterNot { it.id == memberId }
        if (kept.isNotEmpty()) return replace(state.copy(members = kept))
        // When a destination is deleted, its chance returns to its source's self-loop.
        val remaining = states.filterNot { it.id == state.id }.map { source ->
            val removed = source.chances[state.id] ?: return@map source
            val keptRoutes = source.chances - state.id
            source.copy(chances = if (removed == 0) keptRoutes else keptRoutes +
                (source.id to source.chances.getOrDefault(source.id, 0) + removed))
        }
        return copy(states = remaining, startId = if (start?.id == state.id) remaining.firstOrNull()?.id else startId)
    }

    fun duplicate(): RandomGraph {
        val idMap = states.associate { it.id to UUID.randomUUID().toString() }
        return copy(
            startId = startId?.let { idMap[it] },
            states = states.map { state ->
                state.copy(
                    id = idMap.getValue(state.id),
                    members = state.members.map { it.copy(id = UUID.randomUUID().toString()) },
                    chances = state.chances.mapKeys { (to, _) -> idMap[to] ?: to }
                )
            }
        )
    }

    companion object {
        /** The most visits one Y1 program holds on a full-size Bluetooth packet. */
        const val LoopLength = 25
        val lengths = 1..LoopLength
    }
}

private fun <T, K> duplicateLetters(groups: Collection<List<T>>, id: (T) -> K): Map<K, String> = buildMap {
    for (matches in groups) {
        if (matches.size > 1) matches.forEachIndexed { index, item -> put(id(item), badgeLetter(index + 1)) }
    }
}

private fun badgeLetter(ordinal: Int): String = buildString {
    var number = ordinal
    while (number > 0) {
        number--
        append('A' + number % 26)
        number /= 26
    }
}.reversed()
