package y1.advanced.app.data

import kotlinx.serialization.Serializable
import java.util.UUID

/** A training: drills in playing order. [cover] is a [Cover] key. Null shows the court. */
@Serializable
data class Training(
    val name: String,
    val id: String = UUID.randomUUID().toString(),
    val entries: List<TrainingEntry> = emptyList(),
    val cover: String? = null
) {
    fun move(from: Int, to: Int): Training {
        if (from !in entries.indices || to !in entries.indices || from == to) return this
        val reordered = entries.toMutableList()
        reordered.add(to, reordered.removeAt(from))
        return copy(entries = reordered)
    }
}

/** Each entry has its own id, so the same drill can appear twice. A null [balls] runs until the user pauses. */
@Serializable
data class TrainingEntry(val drillId: String, val id: String = UUID.randomUUID().toString(), val balls: Int? = null)

/** Exactly one of [drill] and [preset] is set. */
internal data class TrainingItem(val entry: TrainingEntry, val drill: Drill?, val preset: Preset?) {
    val name get() = drill?.name?.ifBlank { "Untitled drill" } ?: preset?.name.orEmpty()
    val type get() = drill?.type ?: preset?.drill?.type ?: DrillType.Custom
    val placement get() = drill?.placement ?: preset?.placement ?: BagPosition.BASELINE
    val customBag get() = (drill ?: preset?.drill)?.customBag
    val bagKey get() = customBag?.let { "custom:${it.id}" } ?: "builtin:${placement.name}"
    val ballLimit get() = entry.balls
    val bagName get() = customBag?.name ?: placement.shortName
    val tags get() = drill?.tags ?: preset?.let { it.drill?.tags ?: BuiltInTags.of(it.id) }.orEmpty()
    val cardDrill get() = drill ?: requireNotNull(preset).cardDrill()
}

internal data class TagCount(val tag: String, val count: Int)

/** A drill in the training twice counts twice. Tags that differ only in case count as one, spelled as first seen. */
internal fun rankTags(items: List<TrainingItem>): List<TagCount> {
    val spelling = LinkedHashMap<String, String>()
    val counts = HashMap<String, Int>()
    items.forEach { item ->
        item.tags.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.forEach { tag ->
            val key = tag.lowercase()
            spelling.putIfAbsent(key, tag)
            counts[key] = (counts[key] ?: 0) + 1
        }
    }
    return spelling.map { (key, tag) -> TagCount(tag, counts.getValue(key)) }
        .sortedWith(compareByDescending<TagCount> { it.count }.thenBy { it.tag.lowercase() })
}

/** Neo's built-in drills have no tags, so these are theirs. */
internal object BuiltInTags {
    private val tags = mapOf(
        "D1" to listOf("Feed"),
        "mini-tennis" to listOf("Groundstroke"),
        "D2" to listOf("Groundstroke"),
        "D4" to listOf("Net", "Volley"),
        "D5" to listOf("Net", "Overhead"),
        "D6" to listOf("Groundstroke", "Lob"),
        "P1" to listOf("Defense", "Glass"),
        "P2" to listOf("Net", "Volley"),
        "P3" to listOf("Overhead", "Smash"),
        "P4" to listOf("Bandeja", "Forehand", "Overhead"),
        "P5" to listOf("Backhand", "Defense", "Glass"),
        "P6" to listOf("Defense", "Forehand", "Glass"),
        "PB1" to listOf("Groundstroke"),
        "PB2" to listOf("Return"),
        "PB3" to listOf("Kitchen", "Dink"),
        "PB4" to listOf("Drop"),
        "PB5" to listOf("Overhead"),
        "PB6" to listOf("Drop")
    )

    fun of(presetId: String) = tags[presetId].orEmpty()
}

internal val BagPosition.shortName get() = description

internal data class SessionTraining(val name: String, val index: Int, val size: Int, val next: TrainingItem?,
    val nextMovesBag: Boolean, val done: Set<Int> = emptySet(), val previous: TrainingItem? = null)

internal object BuiltInTrainings {
    private fun training(id: String, name: String, cover: CoverArt?, vararg presets: String) =
        Training(name, "training-$id", presets.mapIndexed { i, preset -> TrainingEntry(preset, "training-$id-$i") },
            cover?.key)

    // The other entries keep their ids, so a training being played keeps its place.
    private fun Training.inserting(at: Int, preset: String) =
        copy(entries = entries.toMutableList().apply { add(at, TrainingEntry(preset, "$id-$preset")) })

    private val tennis = listOf(
        training("basics", "Basics", null, "D1", "D2", "D4", "D5", "D6").inserting(1, "mini-tennis"),
        training("advanced", "Advanced", CoverArt.ForehandMan, "adv-touch-switch", "adv-baseline-depth", "adv-inside-out",
            "adv-wrong-foot", "adv-four-texture", "adv-approach-fh", "adv-approach-bh", "adv-ambush",
            "adv-volley-mix", "adv-match-chaos")
    )
    private val padel = listOf(training("padel-basics", "Basics", null, "P1", "P2", "P3", "P4", "P5", "P6"),
        training("padel-advanced", "Advanced", CoverArt.PadelLungeMan, "padel-adv-bandeja", "padel-adv-vibora-smash",
            "padel-adv-double-glass", "padel-adv-net-hold", "padel-adv-fh-return", "padel-adv-bh-return"))
    private val pickleball = listOf(training("pickleball-basics", "Basics", null, "PB1", "PB2", "PB3", "PB4", "PB5", "PB6"),
        training("pickleball-advanced", "Advanced", CoverArt.PickleballForehandWoman, "pb-adv-drop-ladder",
            "pb-adv-shake-bake", "pb-adv-dink-lob", "pb-adv-hands-battle", "pb-adv-transition"))

    fun forSport(sport: Sport) = when (sport) {
        Sport.Tennis -> tennis
        Sport.Padel -> padel
        Sport.Pickleball -> pickleball
    }
}
