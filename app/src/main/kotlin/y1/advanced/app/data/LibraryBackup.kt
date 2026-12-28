package y1.advanced.app.data

import y1.advanced.app.machine.ProgramLevels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

@Serializable
data class LibraryBackup(
    val version: Int = CurrentVersion,
    val sport: Sport = Sport.Tennis,
    val exportedAt: Long = 0L,
    val trainings: List<Training> = emptyList(),
    val drills: List<Drill> = emptyList(),
    val customPositions: List<CustomBagPosition> = emptyList()
) {
    companion object {
        /** Version 2 has aims or angles between the usual steps, which older apps cannot play. */
        const val CurrentVersion = 2
    }
}

internal data class MergedLibrary(
    val drills: List<Drill>,
    val trainings: List<Training>,
    val customPositions: List<CustomBagPosition>,
    val drillsAdded: Int,
    val trainingsAdded: Int
)

internal data class ImportResult(val trainingsAdded: Int, val drillsAdded: Int, val sport: Sport)

private val BackupJson = Json { encodeDefaults = true; ignoreUnknownKeys = true; prettyPrint = true }

private val FileDateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

internal fun backupFileName(sport: Sport, now: Long = System.currentTimeMillis()): String {
    val date = FileDateFormat.format(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()))
    return "y1-${sport.name.lowercase()}-$date.json"
}

internal fun encodeBackup(backup: LibraryBackup): String = BackupJson.encodeToString(backup)

internal fun decodeBackup(raw: String): Result<LibraryBackup> = runCatching {
    val parsed = BackupJson.decodeFromString<LibraryBackup>(raw)
    require(parsed.version in 1..LibraryBackup.CurrentVersion) { "Unsupported backup version (${parsed.version})." }
    require(parsed.trainings.isNotEmpty() || parsed.drills.isNotEmpty()) { "This file has no trainings or drills." }
    parsed.copy(
        // Photo covers cannot travel inside the JSON file.
        trainings = parsed.trainings.map { it.copy(cover = portableCover(it.cover)) },
        drills = parsed.drills.map { it.copy(tags = cleanTags(it.tags)) }
    )
}

private fun portableCover(cover: String?): String? = (coverOf(cover) as? Cover.Art)?.key

// Other files stay version 1, so older apps can still open them.
private fun versionFor(drills: List<Drill>) = if (drills.any { it.hasFineSteps }) LibraryBackup.CurrentVersion else 1

private val Drill.hasFineSteps: Boolean get() {
    fun fine(angle: Int, vararg aims: Float?) = angle !in ProgramLevels.angle || aims.any { it != null && it !in ProgramLevels.aim }
    return shot?.let { fine(it.angle, it.aim, it.spread) } == true ||
        (steps + graph?.targets.orEmpty()).any { fine(it.angle, it.aim) }
}

/** Includes every saved drill that a chosen training plays, so imported trainings keep their entries. */
internal fun buildBackup(
    sport: Sport,
    allTrainings: List<Training>,
    allDrills: List<Drill>,
    allCustomPositions: List<CustomBagPosition>,
    selectedTrainingIds: Set<String>,
    selectedDrillIds: Set<String>,
    now: Long = System.currentTimeMillis()
): LibraryBackup {
    val chosenTrainings = allTrainings.filter { it.id in selectedTrainingIds }
        .map { it.copy(cover = portableCover(it.cover)) }
    val requiredDrillIds = chosenTrainings.flatMap { t -> t.entries.map { it.drillId } }.toSet()
    val chosenDrills = allDrills.filter { it.id in selectedDrillIds || it.id in requiredDrillIds }
    val usedCustomIds = chosenDrills.mapNotNull { it.customBag?.id }.toSet()
    val customById = LinkedHashMap<String, CustomBagPosition>()
    allCustomPositions.filter { it.id in usedCustomIds }.forEach { customById.putIfAbsent(it.id, it) }
    chosenDrills.mapNotNull { it.customBag }.forEach { customById.putIfAbsent(it.id, it) }
    return LibraryBackup(
        version = versionFor(chosenDrills),
        sport = sport,
        exportedAt = now,
        trainings = chosenTrainings,
        drills = chosenDrills,
        customPositions = customById.values.toList()
    )
}

private fun Drill.sameContent(other: Drill): Boolean =
    name.trim().equals(other.name.trim(), ignoreCase = true) &&
        placement == other.placement &&
        customBag == other.customBag &&
        shot == other.shot &&
        graph == other.graph &&
        note == other.note &&
        cleanTags(tags) == cleanTags(other.tags) &&
        steps.size == other.steps.size &&
        steps.zip(other.steps).all { (a, b) -> a.copy(id = "") == b.copy(id = "") }

/** Skips items that are already there, so importing a file twice adds nothing. A clashing name gets a numbered copy. */
internal fun mergeBackup(
    existingDrills: List<Drill>,
    existingTrainings: List<Training>,
    existingCustomPositions: List<CustomBagPosition>,
    backup: LibraryBackup,
    selectedTrainingIds: Set<String>,
    selectedDrillIds: Set<String>,
    now: Long = System.currentTimeMillis()
): MergedLibrary {
    val chosenTrainings = backup.trainings.filter { it.id in selectedTrainingIds }
    val existingDrillIds = existingDrills.map { it.id }.toMutableSet()
    val neededDrillIds = chosenTrainings.flatMap { t -> t.entries.map { it.drillId } }
        .filter { it !in existingDrillIds }.toSet()
    val incomingDrills = backup.drills.filter { it.id in selectedDrillIds || it.id in neededDrillIds }

    val drills = existingDrills.toMutableList()
    val usedDrillNames = drills.map { it.name }.toMutableList()
    val drillIdMap = HashMap<String, String>()
    var drillsAdded = 0

    for (raw in incomingDrills) {
        val incoming = raw.copy(tags = cleanTags(raw.tags))
        val identical = drills.find { it.sameContent(incoming) }
        if (identical != null) {
            drillIdMap[incoming.id] = identical.id
            continue
        }
        val newId = if (incoming.id in existingDrillIds || incoming.id.isBlank()) UUID.randomUUID().toString() else incoming.id
        val newName = uniqueName(incoming.name, usedDrillNames)
        val saved = incoming.copy(id = newId, name = newName, updatedAt = now)
        drills += saved
        existingDrillIds += newId
        usedDrillNames += newName
        drillIdMap[incoming.id] = newId
        drillsAdded++
    }

    val customPositions = existingCustomPositions.toMutableList()
    val existingCustomIds = customPositions.map { it.id }.toMutableSet()
    val backupPositions = backup.customPositions.associateBy { it.id }
    drills.mapNotNull { it.customBag }.forEach { bag ->
        if (existingCustomIds.add(bag.id)) {
            customPositions += (backupPositions[bag.id] ?: bag).copy(sport = backup.sport)
        }
    }

    val trainings = existingTrainings.toMutableList()
    val existingTrainingIds = trainings.map { it.id }.toMutableSet()
    val usedTrainingNames = trainings.map { it.name }.toMutableList()
    var trainingsAdded = 0

    for (incoming in chosenTrainings) {
        val remappedEntries = incoming.entries.map { entry ->
            TrainingEntry(drillId = drillIdMap[entry.drillId] ?: entry.drillId, balls = entry.balls)
        }
        val identical = trainings.any { existing ->
            existing.name.trim().equals(incoming.name.trim(), ignoreCase = true) &&
                existing.entries.map { it.drillId } == remappedEntries.map { it.drillId }
        }
        if (identical) continue
        val newId = if (incoming.id in existingTrainingIds || incoming.id.isBlank()) UUID.randomUUID().toString() else incoming.id
        val newName = uniqueName(incoming.name.ifBlank { "Untitled training" }, usedTrainingNames)
        trainings += incoming.copy(id = newId, name = newName, entries = remappedEntries, cover = portableCover(incoming.cover))
        existingTrainingIds += newId
        usedTrainingNames += newName
        trainingsAdded++
    }

    return MergedLibrary(drills, trainings, customPositions, drillsAdded, trainingsAdded)
}
