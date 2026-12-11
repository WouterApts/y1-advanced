package y1.advanced.app.data

import y1.advanced.app.geometry.CalibrationProfile
import y1.advanced.app.geometry.ShotGeometry
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/** The first-start steps: pick a sport, then learn where to change it. */
enum class Welcome { ChooseSport, SportTip, Done }

/** Saved drills, trainings, history, drafts and settings, kept as JSON in SharedPreferences, one set per sport. */
class AdvancedStore(context: Context) {
    private val prefs = context.getSharedPreferences("advanced", Context.MODE_PRIVATE)
    // Read before anything else here writes to the file. Saved data means the app was used before this setting
    // existed, so only a fresh install sees the welcome.
    var welcome by mutableStateOf(prefs.getString("welcome", null)?.let { saved -> Welcome.entries.find { it.name == saved } }
        ?: if (prefs.all.isEmpty()) Welcome.ChooseSport else Welcome.Done)
        private set
    private val files = context.applicationContext
    // Defaults include generated ids, so write them to the JSON too.
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val tennisPresets = loadTennisPresets(context, json)
    private val padelPresets = listOf(padelTestPreset())
    var sport by mutableStateOf(Sport.entries.firstOrNull { it.name == prefs.getString("sport", null) } ?: Sport.Tennis)
        private set
    val presets: List<Preset> get() = if (sport == Sport.Padel) padelPresets else tennisPresets

    /** The saved value, or null when there is none or it no longer decodes. */
    private inline fun <reified T> read(key: String): T? =
        prefs.getString(key, null)?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }

    /** Saves [value] as JSON, or removes the key when it is null. */
    private inline fun <reified T> write(key: String, value: T?) =
        prefs.edit().apply { if (value == null) remove(key) else putJson(key, value) }.apply()

    private inline fun <reified T> SharedPreferences.Editor.putJson(key: String, value: T): SharedPreferences.Editor =
        putString(key, json.encodeToString(value))

    private fun loadDrills(s: Sport): List<Drill> =
        prefs.getString(s.key("drills"), null)?.let { json.decodeFromString<List<Drill>>(it) } ?: emptyList()
    private fun loadDraft(s: Sport) = read<Drill>(s.key("draft"))
    private fun loadRandomDraft(s: Sport) = read<Drill>(s.key("randomDraft"))
    private fun loadCustom(s: Sport) = read<Drill>(s.key("custom")) ?: firstQuickShot(s)
    private fun loadCustomPositions(s: Sport) = read<List<CustomBagPosition>>(s.key("customPositions")).orEmpty()
    private fun loadSelected(s: Sport) = prefs.getString(s.key("selected"), null) ?: s.firstPreset
    private fun loadOuting(s: Sport) = read<Outing>(s.key("outing"))
    private fun loadHistory(s: Sport) = read<List<SessionRecord>>(s.key("history")).orEmpty()
    private fun loadTrainings(s: Sport) = read<List<Training>>(s.key("trainings")).orEmpty()

    var drills by mutableStateOf(loadDrills(sport))
        private set
    var draft by mutableStateOf(loadDraft(sport))
        private set
    var randomDraft by mutableStateOf(loadRandomDraft(sport))
        private set
    var custom by mutableStateOf(loadCustom(sport))
        private set
    var customPositions by mutableStateOf(loadCustomPositions(sport))
        private set
    var selected by mutableStateOf(loadSelected(sport))
        private set
    var trainings by mutableStateOf(loadTrainings(sport))
        private set
    val builtInTrainings get() = BuiltInTrainings.forSport(sport)
    var outing by mutableStateOf(loadOuting(sport))
        private set
    var history by mutableStateOf(loadHistory(sport))
        private set

    fun chooseSport(next: Sport) {
        if (next == sport) return
        prefs.edit().putString("sport", next.name).apply()
        sport = next
        drills = loadDrills(next)
        draft = loadDraft(next)
        randomDraft = loadRandomDraft(next)
        custom = loadCustom(next)
        customPositions = loadCustomPositions(next)
        selected = loadSelected(next)
        trainings = loadTrainings(next)
        outing = loadOuting(next)
        history = loadHistory(next)
        sampleHistory = null
    }
    var warning by mutableStateOf(prefs.getBoolean("warning", true))
        private set
    var drillSort by mutableStateOf(DrillSort.entries.firstOrNull { it.name == prefs.getString("drillSort", null) } ?: DrillSort.Type)
        private set
    var seenMachines by mutableStateOf(read<Set<String>>("seenMachines").orEmpty())
        private set
    internal var calibrations by mutableStateOf(loadCalibrations())
        private set

    private fun loadCalibrations(): Map<String, CalibrationProfile> {
        val stored = read<Map<String, CalibrationProfile>>("calibrations").orEmpty()
        val current = stored.mapValues { ShotGeometry.current(it.value) }
        if (current != stored) write("calibrations", current)
        return current
    }
    var calibrationGuideSeen by mutableStateOf(prefs.getBoolean("calibrationGuideSeen", false))
        private set
    var showDynamicGuideOnOpen by mutableStateOf(prefs.getBoolean("showDynamicGuideOnOpen", true))
        private set
    var stepSwipeHintSeen by mutableStateOf(prefs.getBoolean("stepSwipeHintSeen", false))
        private set
    var inlineDrillPreview by mutableStateOf(prefs.getBoolean("inlineDrillPreview", true))
        private set
    var bagStyle by mutableStateOf(BagStyle.entries.firstOrNull { it.name == prefs.getString("bagStyle", null) } ?: BagStyle.Graphic)
        private set
    var startButton by mutableStateOf(
        StartButton.entries.firstOrNull { it.name == prefs.getString("startButton", null) } ?: StartButton.Below)
        private set
    var courtSide by mutableStateOf(CourtSide.entries.firstOrNull { it.name == prefs.getString("courtSide", null) } ?: CourtSide.Left)
        private set
    val allTags by derivedStateOf { cleanTags(drills.flatMap { it.tags }) }
    val tagLibrary: TagLibrary = object : TagLibrary {
        override val tags get() = allTags
        override fun uses(tag: String) = drills.count { drill -> drill.tags.any { it.equals(tag, ignoreCase = true) } }
        override fun rename(from: String, to: String) = renameTag(from, to)
        override fun delete(tag: String) = renameTag(tag, "")
    }

    /** An empty [to] removes the tag. A name that another tag has merges the two. Drills keep their saved time. */
    fun renameTag(from: String, to: String) {
        val clean = normalizeTag(to)
        val target = if (clean.isEmpty()) ""
            else allTags.firstOrNull { it.equals(clean, ignoreCase = true) && !it.equals(from, ignoreCase = true) } ?: clean
        drills = drills.map { drill -> renamedTags(drill.tags, from, target).let { if (it === drill.tags) drill else drill.copy(tags = it) } }
        val edit = prefs.edit().putJson(sport.key("drills"), drills)
        // Past sessions keep a deleted tag, because they record what was played at the time.
        if (target.isNotEmpty()) {
            history = history.map { record -> renamedTags(record.tags, from, target).let { if (it === record.tags) record else record.copy(tags = it) } }
            edit.putJson(sport.key("history"), history)
        }
        edit.apply()
        drillFilter = drillFilter.copy(tags = renamedTags(drillFilter.tags, from, target))
    }

    fun save(drill: Drill) {
        val cleaned = drill.copy(tags = cleanTags(drill.tags), updatedAt = System.currentTimeMillis())
        drills = if (drills.any { it.id == cleaned.id }) drills.map { if (it.id == cleaned.id) cleaned else it }
                 else drills + cleaned
        write(sport.key("drills"), drills)
    }
    fun remove(drill: Drill) {
        drills = drills.filterNot { it.id == drill.id }
        if (selected == drill.id) select(sport.firstPreset)
        val edit = prefs.edit().putJson(sport.key("drills"), drills)
        if (trainingsUsing(drill.id) > 0) {
            trainings = trainings.map { t -> t.copy(entries = t.entries.filterNot { it.drillId == drill.id }) }
            edit.putJson(sport.key("trainings"), trainings)
        }
        edit.apply()
    }
    fun training(id: String?): Training? =
        id?.let { wanted -> trainings.find { it.id == wanted } ?: builtInTrainings.find { it.id == wanted } }
    fun isBuiltInTraining(id: String) = builtInTrainings.any { it.id == id }
    private fun putOuting(next: Outing?) {
        outing = next
        write(sport.key("outing"), next)
    }
    fun playOuting(trainingId: String, entryId: String?, now: Long) {
        val current = outing
        putOuting(if (current?.trainingId == trainingId) current.copy(entryId = entryId) else Outing(trainingId, entryId, startedAt = now))
    }
    fun addOutingProgress(trainingId: String, entryId: String, balls: Int, ms: Long, now: Long) {
        val current = outing?.takeIf { it.trainingId == trainingId } ?: return
        val next = current.add(entryId, balls, ms, now)
        if (next != current) putOuting(next)
    }
    fun endOuting(endedAt: Long): SessionRecord? {
        val current = outing ?: return null
        putOuting(null)
        val training = training(current.trainingId)
        return current.record(training, training?.let(::itemsOf).orEmpty(), endedAt)?.also(::addRecord)
    }
    fun lapseOuting(now: Long) {
        outing?.takeIf { it.lapsed(now) }?.let { endOuting(it.updatedAt) }
    }
    internal fun placeIn(training: Training, items: List<TrainingItem> = itemsOf(training)): TrainingPlace? =
        outing?.takeIf { it.trainingId == training.id }?.placeIn(items)
    /** Invented sessions shown instead of the history, from Settings › Developer. They are never saved. */
    var sampleHistory by mutableStateOf<List<SessionRecord>?>(null)
        private set
    val shownHistory: List<SessionRecord> get() = sampleHistory ?: history
    fun showSampleHistory(on: Boolean) {
        sampleHistory = if (on) sampleSessions(presets, BuiltInTrainings.forSport(sport)) else null
    }
    fun addRecord(record: SessionRecord) = putHistory(listOf(record) + history)
    fun removeRecord(id: String) = changeShownHistory { list -> list.filterNot { it.id == id } }
    fun restoreHistory(previous: List<SessionRecord>) = changeShownHistory { previous }
    fun removeRecords(ids: Set<String>) = changeShownHistory { list -> list.filterNot { it.id in ids } }
    fun addDrillsToTraining(drillIds: Collection<String>, trainingId: String) =
        changeShownHistory { it.addingDrills(drillIds, trainingId) }
    private fun changeShownHistory(change: (List<SessionRecord>) -> List<SessionRecord>) {
        sampleHistory?.let { sampleHistory = change(it); return }
        putHistory(change(history))
    }
    private fun putHistory(next: List<SessionRecord>) {
        history = next
        write(sport.key("history"), history)
    }
    fun saveTraining(training: Training) {
        val clean = training.copy(name = training.name.trim().ifBlank { "Untitled training" })
        trainings = if (trainings.any { it.id == clean.id }) trainings.map { if (it.id == clean.id) clean else it }
            else trainings + clean
        write(sport.key("trainings"), trainings)
    }
    fun removeTraining(training: Training) {
        val cover = trainings.find { it.id == training.id }?.cover ?: training.cover
        trainings = trainings.filterNot { it.id == training.id }
        if (selected == training.id) select(sport.firstPreset)
        write(sport.key("trainings"), trainings)
        CoverPhotos.delete(files, cover)
    }
    /** Deletes the photo the training showed before. No other training uses it. */
    fun setTrainingCover(training: Training, cover: String?) {
        val current = trainings.find { it.id == training.id } ?: training
        if (current.cover == cover) return
        saveTraining(current.copy(cover = cover))
        CoverPhotos.delete(files, current.cover)
    }
    fun copyTraining(training: Training, name: String): Training {
        val made = training.copy(name = name, id = UUID.randomUUID().toString(),
            entries = training.entries.map { TrainingEntry(it.drillId, balls = it.balls) },
            cover = CoverPhotos.duplicate(files, training.cover))
        saveTraining(made)
        return made
    }
    fun trainingsUsing(drillId: String) = trainings.count { t -> t.entries.any { it.drillId == drillId } }
    internal fun itemsOf(training: Training): List<TrainingItem> = training.entries.mapNotNull { entry ->
        drills.find { it.id == entry.drillId }?.let { TrainingItem(entry, it, null) }
            ?: presets.find { it.id == entry.drillId }?.let { TrainingItem(entry, null, it) }
    }
    fun trainingNameTaken(name: String, exceptId: String) =
        trainings.any { it.id != exceptId && it.name.trim().equals(name.trim(), ignoreCase = true) }
    fun suggestTrainingName(base: String = "My training") = uniqueName(base, trainings.map { it.name })
    fun suggestTrainingCopyName(training: Training) = copyName(training.name, trainings.map { it.name })
    fun saveDraft(drill: Drill?) {
        draft = drill
        write(sport.key("draft"), drill)
    }
    fun saveRandomDraft(drill: Drill?) {
        randomDraft = drill
        write(sport.key("randomDraft"), drill)
    }
    fun saveCustom(drill: Drill) { custom = drill; write(sport.key("custom"), drill) }
    fun saveCustomPosition(position: CustomBagPosition) {
        val clean = position.copy(name = position.name.trim().ifBlank { "Custom position" }, sport = sport)
        customPositions = if (customPositions.any { it.id == clean.id }) customPositions.map { if (it.id == clean.id) clean else it }
            else customPositions + clean
        val edit = prefs.edit().putJson(sport.key("customPositions"), customPositions)
        val updatedDrills = drills.map { it.syncCustomBag(clean) }
        if (updatedDrills != drills) {
            drills = updatedDrills
            edit.putJson(sport.key("drills"), drills)
        }
        draft?.syncCustomBag(clean)?.takeIf { it != draft }?.let {
            draft = it
            edit.putJson(sport.key("draft"), it)
        }
        randomDraft?.syncCustomBag(clean)?.takeIf { it != randomDraft }?.let {
            randomDraft = it
            edit.putJson(sport.key("randomDraft"), it)
        }
        val updatedCustom = custom.syncCustomBag(clean)
        if (updatedCustom != custom) {
            custom = updatedCustom
            edit.putJson(sport.key("custom"), custom)
        }
        edit.apply()
    }
    fun drillsUsingCustomPosition(id: String): Int = drills.count { it.customBag?.id == id }
    fun removeCustomPosition(id: String) {
        customPositions = customPositions.filterNot { it.id == id }
        write(sport.key("customPositions"), customPositions)
    }
    fun nameTaken(name: String, exceptId: String) =
        drills.any { it.id != exceptId && it.name.trim().equals(name.trim(), ignoreCase = true) }
    fun suggestName(drill: Drill) = uniqueName(drill.name, drills.filter { it.id != drill.id }.map { it.name })
    fun suggestCopyName(drill: Drill) = copyName(drill.name, drills.map { it.name })
    fun select(id: String) { selected = id; prefs.edit().putString(sport.key("selected"), id).apply() }
    fun setWarningEnabled(value: Boolean) { warning = value; prefs.edit().putBoolean("warning", value).apply() }
    private val drillFilters = mutableStateMapOf<Sport, DrillFilter>()
    internal var drillFilter: DrillFilter
        get() = drillFilters[sport] ?: DrillFilter()
        set(value) { drillFilters[sport] = value }
    /** Loosens the filter so a drill just saved or copied shows. */
    fun revealDrill(id: String) {
        drills.firstOrNull { it.id == id }?.let { drillFilter = drillFilter.showing(it) }
    }
    fun chooseDrillSort(value: DrillSort) { drillSort = value; prefs.edit().putString("drillSort", value.name).apply() }
    fun markMachineSeen(machine: String) {
        if (machine in seenMachines) return
        seenMachines = seenMachines + machine
        write("seenMachines", seenMachines)
    }
    internal fun calibrationFor(machine: String?): CalibrationProfile? =
        machine?.let { calibrations[it] } ?: calibrations["default"]
    internal fun saveCalibration(profile: CalibrationProfile) {
        calibrations = calibrations + (profile.machineId to profile)
        write("calibrations", calibrations)
        if (profile.machineId != "default") markMachineSeen(profile.machineId)
    }
    fun clearCalibration(machine: String) {
        val next = calibrations - machine - "default"
        if (next == calibrations) return
        calibrations = next
        write("calibrations", calibrations)
    }
    fun markCalibrationGuideSeen() {
        if (calibrationGuideSeen) return
        calibrationGuideSeen = true
        prefs.edit().putBoolean("calibrationGuideSeen", true).apply()
    }
    fun showDynamicGuideOnEntry(show: Boolean) {
        showDynamicGuideOnOpen = show
        prefs.edit().putBoolean("showDynamicGuideOnOpen", show).apply()
    }
    fun advanceWelcome(next: Welcome) {
        welcome = next
        prefs.edit().putString("welcome", next.name).apply()
    }
    fun markStepSwipeHintSeen() {
        if (stepSwipeHintSeen) return
        stepSwipeHintSeen = true
        prefs.edit().putBoolean("stepSwipeHintSeen", true).apply()
    }
    fun setInlineDrillPreviewEnabled(value: Boolean) {
        inlineDrillPreview = value
        prefs.edit().putBoolean("inlineDrillPreview", value).apply()
    }
    fun changeBagStyle(value: BagStyle) {
        bagStyle = value
        prefs.edit().putString("bagStyle", value.name).apply()
    }
    fun changeStartButton(value: StartButton) {
        startButton = value
        prefs.edit().putString("startButton", value.name).apply()
    }
    fun changeCourtSide(value: CourtSide) {
        courtSide = value
        prefs.edit().putString("courtSide", value.name).apply()
    }
    internal fun exportBackup(trainingIds: Set<String>, drillIds: Set<String>): LibraryBackup =
        buildBackup(sport, trainings, drills, customPositions, trainingIds, drillIds)
    internal fun importBackup(backup: LibraryBackup, trainingIds: Set<String>, drillIds: Set<String>): ImportResult {
        val target = backup.sport
        val currentDrills = if (target == sport) drills else loadDrills(target)
        val currentTrainings = if (target == sport) trainings else loadTrainings(target)
        val currentPositions = if (target == sport) customPositions else loadCustomPositions(target)
        val merged = mergeBackup(currentDrills, currentTrainings, currentPositions, backup, trainingIds, drillIds)
        prefs.edit()
            .putJson(target.key("drills"), merged.drills)
            .putJson(target.key("trainings"), merged.trainings)
            .putJson(target.key("customPositions"), merged.customPositions)
            .apply()
        if (target == sport) {
            drills = merged.drills
            trainings = merged.trainings
            customPositions = merged.customPositions
        }
        return ImportResult(merged.trainingsAdded, merged.drillsAdded, target)
    }
}

/** How drill cards show where the bag stands: written out, or as a small side view. */
enum class BagStyle { Text, Graphic }

/** Where an open drill card puts its buttons: above the 3D view, with the targets below it, or the other way round. */
enum class StartButton { Above, Below }

/** Which side of a drill card the small court with the landing dots takes. */
enum class CourtSide { Left, Right }
