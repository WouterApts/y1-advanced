package y1.advanced.app.ui.editor

import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.CUSTOM_ID
import y1.advanced.app.data.Drill
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.Step
import y1.advanced.app.machine.testShotProgram
import y1.advanced.app.navigation.AdvancedNavigation
import y1.advanced.app.navigation.Route
import y1.advanced.app.navigation.screenJson
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** An editor's working copy of a drill, kept across recreation. */
internal class EditorViewModel(handle: SavedStateHandle, val original: Drill, saveWorkingCopy: Boolean) : ViewModel() {
    private val working = MutableStateFlow(handle.remove<Bundle>("editor")?.getString("drill")
        ?.let { screenJson.decodeFromString<Drill>(it) } ?: original)
    val drill = working.asStateFlow()
    val hasChanges get() = working.value != original

    init {
        // Drafts and the Quick Shot on Home already save each edit to the store.
        if (saveWorkingCopy) handle.setSavedStateProvider("editor") {
            if (hasChanges) bundleOf("drill" to screenJson.encodeToString(Drill.serializer(), working.value)) else Bundle()
        }
    }

    fun edit(next: Drill) { working.value = next }
}

@Composable
internal fun AdvancedNavigation.EditorDestination(route: Route.Editor) {
    val model = viewModel<EditorViewModel> {
        val builtIn = route.presetId?.let { id -> store.presets.find { it.id == id }?.drill }
        val original = builtIn?.let { it.duplicate(store.suggestName(Drill(it.name, ""))).copy(id = route.drillId) }
            ?: drill(route.drillId) ?: Drill(
            if (route.dynamic) "New dynamic drill" else "New drill", route.drillId,
            bagPosition = store.sport.newDrillBag, graph = if (route.dynamic) RandomGraph() else null
        )
        EditorViewModel(createSavedStateHandle(), original, saveWorkingCopy = !route.draft)
    }
    val working by model.drill.collectAsStateWithLifecycle()
    val current = if (route.draft) drill(route.drillId) ?: working else working
    fun draft(value: Drill?) {
        if (route.dynamic) store.saveRandomDraft(value) else store.saveDraft(value)
    }
    fun change(value: Drill) {
        if (route.draft) draft(value) else model.edit(value)
    }
    fun save(value: Drill) {
        store.save(value)
        if (route.draft) draft(null)
    }
    fun finish() {
        if (route.draft || route.presetId != null) library(current.id, created = true) else closeEditor(current.id)
    }
    val close = { if (route.draft) back() else closeEditor(current.id) }
    val suggested = remember(current.id, current.name, store.drills) { store.suggestName(current) }
    val start: (Long) -> Unit = { start(request(current, seed = it)) }
    val test: (Step) -> Unit = { testShot(testShotProgram(it)) }
    val discard = { if (route.draft) draft(null) }
    if (route.dynamic) RandomDrillEditor(current, route.draft, ::change, save = { save(it); finish() },
        suggestedName = suggested, nameTaken = { store.nameTaken(it, current.id) }, tagLibrary = store.tagLibrary,
        showGuideOnOpen = store.showDynamicGuideOnOpen, onGuidePreferenceChange = store::showDynamicGuideOnEntry,
        onTestShot = test, hasChanges = model.hasChanges, start = start, discard = discard, back = close)
    else Editor(current, route.draft, ::change, ::save, suggested,
        nameTaken = { store.nameTaken(it, current.id) }, tagLibrary = store.tagLibrary, onTestShot = test,
        hasChanges = model.hasChanges, swipeHint = !store.stepSwipeHintSeen, onSwipeHintShown = store::markStepSwipeHintSeen,
        start = start, discard = discard, back = close, finish = ::finish)
}

@Composable
internal fun AdvancedNavigation.CustomDestination(route: Route.Custom) {
    val scratch = route.drillId == CUSTOM_ID
    val template = route.presetId != null
    val model = viewModel<EditorViewModel> {
        val preset = route.presetId?.let { id -> store.presets.find { it.id == id } }
        val shot = preset?.shots?.firstOrNull()
        val original = if (preset != null && shot != null) Drill(store.suggestName(Drill(preset.name, "")),
            route.drillId, bagPosition = preset.placement, shot = shot, tags = preset.drill?.tags.orEmpty())
        else drill(route.drillId) ?: Drill("Quick shot", route.drillId, shot = BasicShot())
        EditorViewModel(createSavedStateHandle(), original, saveWorkingCopy = !scratch)
    }
    val working by model.drill.collectAsStateWithLifecycle()
    val current = if (scratch) store.custom else working
    CustomShot(current, !scratch, change = {
        if (scratch) store.saveCustom(it) else model.edit(it)
    }, back = { closeEditor(current.id) }, start = {
        val chosen = if (template) current.copy(id = CUSTOM_ID, name = "Quick shot").also(store::saveCustom) else current
        store.select(chosen.id)
        start(request(chosen))
    }, suggestedName = remember(current.id, current.name, store.drills) { store.suggestName(current) },
        nameTaken = { store.nameTaken(it, current.id) }, tagLibrary = store.tagLibrary, hasChanges = model.hasChanges,
        onSave = { kept ->
            store.save(kept)
            if (template) {
                store.select(kept.id)
                library(kept.id, created = true)
            } else closeEditor(current.id)
        }, sectionLabel = if (template) "Customize built-in" else "Quick Shot", showStart = scratch || template,
        save = { name, tags ->
            val kept = current.copy(id = UUID.randomUUID().toString(), name = name, tags = tags)
            store.save(kept)
            store.select(kept.id)
            library(kept.id, created = true)
        })
}
