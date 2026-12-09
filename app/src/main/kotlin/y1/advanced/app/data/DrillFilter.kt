package y1.advanced.app.data

import androidx.compose.runtime.*

enum class DrillSort(val label: String) {
    Type("Type"), New("New"), NameAsc("A–Z"), NameDesc("Z–A")
}

internal data class BagFilterOption(
    val key: String,
    val label: String,
    val builtIn: BagPosition? = null,
    val customBag: CustomBagPosition? = null
)

internal val Drill.bagFilterKey: String
    get() = customBag?.let { "custom:${it.id}" } ?: "builtin:${placement.name}"

internal fun allBagFilterOptions(drills: List<Drill>, customPositions: List<CustomBagPosition>, sport: Sport): List<BagFilterOption> {
    val usedBuiltIns = drills.filter { it.customBag == null }.map { it.placement }.toSet()
    val orderedBuiltIns = (sport.bagPositions + BagPosition.entries.filter { it in usedBuiltIns }).distinct()
        .map { BagFilterOption("builtin:${it.name}", it.description, builtIn = it) }
    val customById = LinkedHashMap<String, CustomBagPosition>()
    customPositions.forEach { customById.putIfAbsent(it.id, it) }
    drills.mapNotNull { it.customBag }.forEach { customById.putIfAbsent(it.id, it) }
    val orderedCustom = customById.values
        .sortedBy { it.name.trim().lowercase() }
        .map { BagFilterOption("custom:${it.id}", it.name, customBag = it) }
    return orderedBuiltIns + orderedCustom
}

/** My Drills' filter, per sport. It lasts while the app runs and is never saved. */
internal data class DrillFilter(val type: DrillType? = null, val bagKey: String? = null, val tags: List<String> = emptyList()) {
    /** This filter, loosened just enough to show [drill]. */
    fun showing(drill: Drill) = DrillFilter(
        type?.takeIf { it == drill.type },
        bagKey?.takeIf { it == drill.bagFilterKey },
        tags.filter { tag -> drill.tags.any { it.equals(tag, ignoreCase = true) } })
}

internal fun filterAndSortDrills(drills: List<Drill>, sort: DrillSort, types: Set<DrillType>, tags: Set<String>,
    bagKeys: Set<String> = emptySet()): List<Drill> {
    val filtered = drills.filter { drill ->
        (types.isEmpty() || drill.type in types) &&
            (tags.isEmpty() || tags.all { tag -> drill.tags.any { it.equals(tag, ignoreCase = true) } }) &&
            (bagKeys.isEmpty() || drill.bagFilterKey in bagKeys)
    }
    return when (sort) {
        DrillSort.Type -> filtered.sortedWith(compareBy<Drill> { it.type.ordinal }.thenBy { it.name.trim().lowercase() })
        DrillSort.New -> filtered.withIndex()
            .sortedWith(compareByDescending<IndexedValue<Drill>> { it.value.updatedAt }.thenByDescending { it.index })
            .map { it.value }
        DrillSort.NameAsc -> filtered.sortedBy { it.name.trim().lowercase() }
        DrillSort.NameDesc -> filtered.sortedByDescending { it.name.trim().lowercase() }
    }
}

/** For each candidate tag, how many drills the filter would show with it chosen as well. */
internal fun tagMatchCounts(drills: List<Drill>, types: Set<DrillType>, chosen: Set<String>, bagKeys: Set<String>,
    candidates: List<String>): Map<String, Int> {
    val shown = filterAndSortDrills(drills, DrillSort.Type, types, chosen, bagKeys)
    return candidates.associateWith { tag ->
        if (chosen.any { it.equals(tag, ignoreCase = true) }) shown.size
        else shown.count { drill -> drill.tags.any { it.equals(tag, ignoreCase = true) } }
    }
}
