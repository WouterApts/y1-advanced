package y1.advanced.app.navigation

import y1.advanced.app.data.ActiveSession
import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.Outing
import y1.advanced.app.data.CUSTOM_ID
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Preset
import y1.advanced.app.data.SessionProgress
import y1.advanced.app.data.SessionRecord
import y1.advanced.app.data.Step
import y1.advanced.app.data.Training
import y1.advanced.app.geometry.heading
import y1.advanced.app.data.Sport
import y1.advanced.app.machine.MachineModel
import y1.advanced.app.machine.MachineVisit
import y1.advanced.app.machine.Radio
import y1.advanced.app.machine.TestShotOutcome
import y1.advanced.app.machine.Y1Connection
import y1.advanced.app.machine.Y1Program
import y1.advanced.app.machine.machine
import y1.advanced.app.machine.testShotProgram
import y1.advanced.app.ui.history.HistoryNotice
import y1.advanced.app.ui.session.SessionState
import y1.advanced.app.ui.session.prepareTraining
import y1.advanced.app.ui.session.playedSnapshot
import y1.advanced.app.ui.training.PlaylistMode
import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.random.Random

internal sealed interface Route {
    @Serializable data object Home : Route
    @Serializable data class Drills(val focusId: String? = null, val created: Boolean = false) : Route
    @Serializable data class Trainings(val presetId: String? = null, val arrivingId: String? = null) : Route
    @Serializable data object Settings : Route
    @Serializable data object Appearance : Route
    @Serializable data object History : Route
    @Serializable data object Tags : Route
    @Serializable data object About : Route
    @Serializable data class Licence(val name: String) : Route
    @Serializable data object Recorder : Route
    @Serializable data object FeedTiming : Route
    @Serializable data class Calibration(val instant: Boolean = false) : Route
    /** [presetId] opens a copy of that built-in drill, saved only when the user saves it. */
    @Serializable data class Editor(val drillId: String, val draft: Boolean, val dynamic: Boolean,
        val instant: Boolean = false, val presetId: String? = null) : Route
    @Serializable data class Custom(val drillId: String, val presetId: String? = null, val instant: Boolean = false) : Route
    @Serializable data class Playlist(val trainingId: String, val mode: PlaylistMode = PlaylistMode.View) : Route
    /** [turn] is 1 when Next drill opened the session and −1 for Previous, so it slides in from that side. */
    @Serializable data class Session(val drillId: String?, val presetId: String?, val seed: Long, val live: Boolean,
        val trainingId: String?, val entryId: String?, val turn: Int = 0) : Route
    @Serializable data class Summary(val recordId: String, val fresh: Boolean) : Route
}

@Serializable
internal data class SessionRequest(
    val drillId: String? = null, val presetId: String? = null, val seed: Long = Random.nextLong(),
    val inlineDrill: Drill? = null, val trainingId: String? = null, val entryId: String? = null
)

@Serializable
internal sealed interface AppDialog {
    @Serializable data object CreateDrill : AppDialog
    @Serializable data object Support : AppDialog
    @Serializable data object ConfirmEnd : AppDialog
    @Serializable data class ReplaceOuting(val trainingId: String, val index: Int) : AppDialog
    @Serializable data class Warning(val request: SessionRequest) : AppDialog
    @Serializable data class Calibrate(val machine: String) : AppDialog
    @Serializable data class ConfirmTestShot(val step: Step) : AppDialog
    @Serializable data class ConfirmCalibrationShot(val visit: MachineVisit) : AppDialog
    @Serializable data class TestShot(val message: String) : AppDialog
    @Serializable data class MachineMismatch(val machine: String, val model: MachineModel,
        val request: SessionRequest? = null) : AppDialog

    @Serializable sealed interface Connection : AppDialog
    @Serializable data class Connect(val promptMachine: String? = null) : Connection
    @Serializable data object Reconnect : Connection
    @Serializable data class ConnectToStart(val request: SessionRequest) : Connection
}

internal val screenJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

internal const val PresetDetailKey = "presetDetail"

internal class SessionDetails(private val saved: SavedStateHandle, val drill: Drill?, val preset: Preset?, private val seed: Long,
    val workingCopy: Drill?, balls: Int?, val recovered: SessionProgress? = null) : ViewModel() {
    init {
        if (workingCopy != null) saved.setSavedStateProvider("workingCopy") {
            bundleOf("drill" to screenJson.encodeToString(Drill.serializer(), workingCopy))
        }
    }
    val plan = prepareTraining(drill, preset, seed)
    var edited by mutableStateOf((saved.remove<Bundle>("sequence")?.getString("drill")
        ?.let { screenJson.decodeFromString<Drill>(it) } ?: recovered?.edited)
        ?.takeIf { it.id == drill?.id && it.steps.map(Step::id) == drill.steps.map(Step::id) })
        private set

    init {
        saved.setSavedStateProvider("sequence") {
            bundleOf("drill" to edited?.let { screenJson.encodeToString(Drill.serializer(), it) })
        }
    }

    fun editStep(index: Int, step: Step) {
        val source = drill ?: return
        val current = edited ?: source
        if (source.graph != null || source.shot != null || current.steps.getOrNull(index)?.id != step.id) return
        // Returning to the original flight also restores an implicit aim and the original target.
        val initial = source.steps[index]
        val replacement = if (step.speed == initial.speed && step.heading == initial.heading &&
            step.angle == initial.angle && step.spin == initial.spin) initial.copy(count = step.count, feed = step.feed)
        else step
        val steps = current.steps.toMutableList().apply { set(index, replacement) }
        cachedSnapshot = null
        edited = if (steps == source.steps) null else source.copy(steps = steps)
    }

    private var cachedSnapshot: Pair<Y1Program, String>? = null

    fun snapshot(program: Y1Program): String? {
        cachedSnapshot?.let { (previous, packed) -> if (previous == program) return packed }
        val packed = playedSnapshot(edited ?: drill, preset, program, seed)?.pack() ?: return null
        cachedSnapshot = program to packed
        return packed
    }

    private var solo = saved.remove<Bundle>("solo")?.getString("progress")?.let { screenJson.decodeFromString<Outing>(it) }
        ?: recovered?.solo
    init {
        saved.setSavedStateProvider("solo") {
            bundleOf("progress" to solo?.let { screenJson.encodeToString(Outing.serializer(), it) })
        }
    }
    val ballLimit = saved.getStateFlow("ballLimit", if (recovered == null) balls else recovered.ballLimit)
    fun changeBallLimit(limit: Int?) { saved["ballLimit"] = limit }

    fun addSoloProgress(balls: Int, ms: Long, at: Long, snapshot: String) {
        solo = (solo ?: Outing("", startedAt = at)).add("", balls, ms, at, snapshot)
    }

    fun progress(state: SessionState, limit: Int?) =
        SessionProgress(limit, state.toldBalls, state.toldMs, state.pausedAtLimit, solo, edited)

    fun soloRecord(): SessionRecord? = solo?.soloRecord()
}

/** Moves between screens, and runs the steps before a session: connecting, the danger warning and the upload. */
internal class AdvancedNavigation(val nav: NavHostController, val store: AdvancedStore, val connection: Y1Connection,
    dialogState: MutableState<AppDialog?>) {
    var dialog by dialogState
    var historyNotice by mutableStateOf<HistoryNotice?>(null)
    var calibrationShotSent by mutableIntStateOf(0)
        private set
    /** Playing a session without the Y1. Debug builds only: a release build always plays on the machine. */
    val offlinePlayback = nav.context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    fun back() { nav.navigateUp() }

    fun library(focusId: String? = null, created: Boolean = false) {
        focusId?.let(store::revealDrill)
        nav.navigate(Route.Drills(focusId, created)) { popUpTo<Route.Home>() }
    }

    // Return from the editor to the open card, even if saving the drill moved it in the sort order.
    fun closeEditor(id: String) {
        if (nav.previousBackStackEntry?.destination?.hasRoute<Route.Drills>() == true) library(id) else back()
    }

    fun openDrill(drill: Drill) {
        if (drill.shot != null || drill.id == CUSTOM_ID) nav.navigate(Route.Custom(drill.id, instant = true))
        else nav.navigate(Route.Editor(drill.id, draft = false, dynamic = drill.graph != null, instant = true))
    }

    fun draft(dynamic: Boolean) {
        dialog = null
        val existing = if (dynamic) store.randomDraft else store.draft
        nav.navigate(Route.Editor(existing?.id ?: UUID.randomUUID().toString(), draft = true, dynamic = dynamic))
    }

    fun customize(preset: Preset) {
        if (preset.drill != null && preset.drill.shot == null) nav.navigate(Route.Editor(UUID.randomUUID().toString(), draft = false,
            dynamic = preset.drill.graph != null, instant = true, presetId = preset.id))
        else if (preset.shots.isNotEmpty()) nav.navigate(Route.Custom(UUID.randomUUID().toString(), preset.id, instant = true))
    }

    fun drill(id: String?): Drill? = when (id) {
        null -> null
        CUSTOM_ID -> store.custom
        else -> store.drills.find { it.id == id } ?: store.draft?.takeIf { it.id == id }
            ?: store.randomDraft?.takeIf { it.id == id }
    }

    fun request(drill: Drill?, presetId: String? = null, seed: Long = Random.nextLong()) =
        SessionRequest(drill?.id, presetId, seed, inlineDrill = drill?.takeUnless { it == this.drill(it.id) })

    /**
     * Show the connect panel first when no Y1 is connected. Preview offline skips the warning, because nothing moves.
     */
    fun start(request: SessionRequest) {
        if (connection.state.connected == null) dialog = AppDialog.ConnectToStart(request) else startLive(request)
    }

    fun mismatch(request: SessionRequest? = null): AppDialog.MachineMismatch? {
        val link = connection.state
        val machine = link.connected ?: return null
        val model = link.model ?: return null
        return if (store.sport in model.sports) null else AppDialog.MachineMismatch(machine, model, request)
    }

    /** Opening the live session uploads the drill, which can move the Y1. Show the warning first. */
    fun startLive(request: SessionRequest) {
        mismatch(request)?.let { dialog = it; return }
        if (store.warning) dialog = AppDialog.Warning(request) else openSession(request, live = true)
    }

    fun afterWarning(request: SessionRequest) {
        // The link can drop while the warning is open. Connect again instead of opening a session without the Y1.
        if (connection.state.connected == null) dialog = AppDialog.ConnectToStart(request)
        else mismatch(request)?.let { dialog = it } ?: openSession(request, live = true)
    }

    fun switchSport(sport: Sport) {
        dialog = null
        if (store.sport == sport) return
        store.chooseSport(sport)
        nav.popBackStack<Route.Home>(inclusive = false)
    }

    fun connect(panel: AppDialog.Connection = AppDialog.Connect()) {
        dialog = panel
        connection.refresh()
        val link = connection.state
        if (link.connected == null && link.pending == null && link.radio == Radio.On) connection.search()
    }

    fun confirmTestShot(warning: AppDialog.ConfirmTestShot) {
        // Consume this exact confirmation before dispatch. Reconnecting never replays a shot.
        if (dialog !== warning) return
        dialog = null
        checkTestShot(testShotProgram(warning.step, store.sport), connection::sendTestShot)
    }

    fun confirmCalibrationShot(warning: AppDialog.ConfirmCalibrationShot) {
        // Consume this exact confirmation before dispatch. Reconnecting never replays a shot.
        if (dialog !== warning) return
        dialog = null
        val program = runCatching { Y1Program(listOf(warning.visit.copy(count = 1)), store.sport.machine, testShot = true) }
        checkTestShot(program) { ready ->
            connection.sendTestShot(ready)
            calibrationShotSent++
        }
    }

    private fun checkTestShot(program: Result<Y1Program>, ready: (Y1Program) -> Unit) {
        mismatch()?.let { dialog = it; return }
        when (val result = connection.prepareTestShot(program)) {
            TestShotOutcome.Disconnected -> connect()
            is TestShotOutcome.Busy -> dialog = AppDialog.TestShot(result.reason)
            is TestShotOutcome.Invalid -> dialog = AppDialog.TestShot(result.reason)
            is TestShotOutcome.Prepared -> ready(result.program)
        }
    }

    fun startOuting(training: Training, index: Int) {
        val playing = store.outing
        if (playing != null && playing.trainingId != training.id && playing.balls > 0 && store.training(playing.trainingId) != null) {
            dialog = AppDialog.ReplaceOuting(training.id, index)
            return
        }
        val items = store.itemsOf(training)
        val item = items.getOrNull(index) ?: items.firstOrNull()
        // [openSession] marks the training as being played. Cancel on the connect panel or the warning leaves the
        // training unchanged.
        start(request(item?.drill, item?.preset?.id).copy(trainingId = training.id, entryId = item?.entry?.id))
    }

    fun openSession(request: SessionRequest, live: Boolean, turn: Int = 0, recovery: ActiveSession? = null) {
        if (!live && !offlinePlayback) return
        val replace = turn != 0
        dialog = null
        if (request.trainingId != null && !replace) {
            store.playOuting(request.trainingId, request.entryId, System.currentTimeMillis(), resume = true)
            store.select(request.trainingId)
        }
        if (request.trainingId != null && !replace && nav.currentDestination?.hasRoute<Route.Playlist>() != true) {
            nav.navigate(Route.Playlist(request.trainingId))
        }
        val library = nav.currentBackStackEntry?.takeIf { it.destination.hasRoute<Route.Trainings>() }
        val route = Route.Session(request.drillId, request.presetId, request.seed, live, request.trainingId, request.entryId, turn)
        nav.navigate(route) {
            if (replace) popUpTo<Route.Session> { inclusive = true }
        }
        val entry = requireNotNull(nav.currentBackStackEntry)
        val session = sessionDetails(entry, route, request.inlineDrill, recovery?.progress)
        if (live && recovery == null) session.plan.program.getOrNull()?.let(connection::apply)
        // After its session, Back reopens the built-in's detail. Cancelling the prompt leaves the detail closed.
        if (library != null) library.savedStateHandle[PresetDetailKey] = request.presetId
    }

    /** Jumps back into a session that was left running on the Y1, without applying or warning again. */
    fun recoverActiveSession(saved: ActiveSession) {
        val model = connection.state.model ?: return
        if (saved.sport !in model.sports) return
        if (nav.currentDestination?.hasRoute<Route.Session>() == true) return
        dialog = null
        val screen = nav.currentDestination
        // An editor can hold unsaved edits, so it stays open under the session. It only works in the sport it was opened in.
        val keepEditor = store.sport == saved.sport &&
            (screen?.hasRoute<Route.Editor>() == true || screen?.hasRoute<Route.Custom>() == true)
        if (store.sport != saved.sport) store.chooseSport(saved.sport)
        if (!keepEditor && screen?.hasRoute<Route.Home>() != true) nav.popBackStack<Route.Home>(inclusive = false)
        val training = saved.trainingId?.let(store::training)
        val entry = training?.let { t -> store.itemsOf(t).find { it.entry.id == saved.entryId } }
        val request = if (training != null && entry != null) {
            SessionRequest(
                drillId = entry.drill?.id,
                presetId = entry.preset?.id,
                seed = saved.seed,
                inlineDrill = saved.inlineDrill,
                trainingId = training.id,
                entryId = entry.entry.id
            )
        } else {
            val savedDrill = saved.inlineDrill ?: drill(saved.drillId)
            val savedPreset = saved.presetId?.let { id -> store.presets.find { it.id == id } }
            SessionRequest(
                drillId = savedDrill?.id ?: if (savedPreset == null) CUSTOM_ID else null,
                presetId = savedPreset?.id,
                seed = saved.seed,
                inlineDrill = saved.inlineDrill
            )
        }
        openSession(request, live = true, recovery = saved)
    }

    fun sessionDetails(entry: NavBackStackEntry, route: Route.Session, workingCopy: Drill? = null,
        recovered: SessionProgress? = null): SessionDetails {
        val factory = viewModelFactory {
            initializer {
                val saved = createSavedStateHandle()
                val inline = workingCopy ?: saved.remove<Bundle>("workingCopy")?.getString("drill")?.let { screenJson.decodeFromString<Drill>(it) }
                val preset = route.presetId?.let { id -> store.presets.find { it.id == id } ?: store.presets.firstOrNull() }
                val balls = store.training(route.trainingId)?.entries?.find { it.id == route.entryId }?.balls
                SessionDetails(saved, inline ?: drill(route.drillId) ?: preset?.drill, preset, route.seed, inline, balls, recovered)
            }
        }
        return ViewModelProvider.create(entry, factory)[SessionDetails::class]
    }

    fun turnDrill(route: Route.Session, live: Boolean, by: Int) {
        val playing = store.outing?.takeIf { it.trainingId == route.trainingId } ?: return back()
        val items = store.training(playing.trainingId)?.let(store::itemsOf).orEmpty()
        val target = items.getOrNull(items.indexOfFirst { it.entry.id == playing.entryId } + by) ?: return
        store.playOuting(playing.trainingId, target.entry.id, System.currentTimeMillis())
        openSession(request(target.drill, target.preset?.id).copy(trainingId = playing.trainingId, entryId = target.entry.id),
            live, turn = by)
    }

    fun finishOuting() {
        val record = store.endOuting(System.currentTimeMillis())
        if (record != null) {
            store.queueSupportPrompt()
            nav.navigate(Route.Summary(record.id, fresh = true)) { popUpTo<Route.Home>() }
        }
        else if (nav.currentDestination?.hasRoute<Route.Session>() == true) back()
    }
}
