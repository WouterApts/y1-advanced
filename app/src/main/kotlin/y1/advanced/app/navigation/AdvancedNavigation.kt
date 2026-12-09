package y1.advanced.app.navigation

import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.BuiltInTags
import y1.advanced.app.data.CUSTOM_ID
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Preset
import y1.advanced.app.data.SessionRecord
import y1.advanced.app.data.Training
import y1.advanced.app.machine.Radio
import y1.advanced.app.machine.TestShotOutcome
import y1.advanced.app.machine.Y1Connection
import y1.advanced.app.machine.Y1Program
import y1.advanced.app.ui.history.HistoryNotice
import y1.advanced.app.ui.session.prepareTraining
import y1.advanced.app.ui.training.PlaylistMode
import android.os.Bundle
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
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
    @Serializable data object ConfirmEnd : AppDialog
    @Serializable data class ReplaceOuting(val trainingId: String, val index: Int) : AppDialog
    @Serializable data class Warning(val request: SessionRequest) : AppDialog
    @Serializable data class Calibrate(val machine: String) : AppDialog
    @Serializable data class TestShot(val message: String) : AppDialog

    @Serializable sealed interface Connection : AppDialog
    @Serializable data class Connect(val promptMachine: String? = null) : Connection
    @Serializable data object Reconnect : Connection
    @Serializable data class ConnectToStart(val request: SessionRequest) : Connection
}

internal val screenJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

internal const val PresetDetailKey = "presetDetail"

internal class SessionDetails(private val saved: SavedStateHandle, val drill: Drill?, val preset: Preset?, seed: Long,
    workingCopy: Drill?, balls: Int?) : ViewModel() {
    init {
        if (workingCopy != null) saved.setSavedStateProvider("workingCopy") {
            bundleOf("drill" to screenJson.encodeToString(Drill.serializer(), workingCopy))
        }
    }
    val plan = prepareTraining(drill, preset, seed)
    private val started = saved.get<Long>("started") ?: System.currentTimeMillis().also { saved["started"] = it }
    val ballLimit = saved.getStateFlow("ballLimit", balls)
    fun changeBallLimit(limit: Int?) { saved["ballLimit"] = limit }

    fun addSoloProgress(balls: Int, ms: Long) {
        saved["balls"] = (saved.get<Int>("balls") ?: 0) + balls
        saved["elapsed"] = (saved.get<Long>("elapsed") ?: 0) + ms
    }

    fun soloRecord(now: Long): SessionRecord? {
        val balls = saved.get<Int>("balls") ?: return null
        if (balls == 0) return null
        return SessionRecord(drill?.name ?: preset?.name ?: "Drill", started, now, balls, saved["elapsed"] ?: 0L,
            drill?.tags ?: preset?.let { BuiltInTags.of(it.id) }.orEmpty(), training = false, sourceId = drill?.id ?: preset?.id)
    }
}

/** Moves between screens, and runs the steps before a session: connecting, the danger warning and the upload. */
internal class AdvancedNavigation(val nav: NavHostController, val store: AdvancedStore, val connection: Y1Connection,
    dialogState: MutableState<AppDialog?>) {
    var dialog by dialogState
    var historyNotice by mutableStateOf<HistoryNotice?>(null)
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

    /** Opening the live session uploads the drill, which can move the Y1. Show the warning first. */
    fun startLive(request: SessionRequest) {
        if (store.warning) dialog = AppDialog.Warning(request) else openSession(request, live = true)
    }

    fun afterWarning(request: SessionRequest) {
        // The link can drop while the warning is open. Connect again instead of opening a session without the Y1.
        if (connection.state.connected == null) dialog = AppDialog.ConnectToStart(request)
        else openSession(request, live = true)
    }

    fun connect(panel: AppDialog.Connection = AppDialog.Connect()) {
        dialog = panel
        connection.refresh()
        val link = connection.state
        if (link.connected == null && link.pending == null && link.radio == Radio.On) connection.search()
    }

    fun testShot(program: Result<Y1Program>) {
        when (val result = connection.prepareTestShot(program)) {
            TestShotOutcome.Disconnected -> connect()
            is TestShotOutcome.Busy -> dialog = AppDialog.TestShot(result.reason)
            is TestShotOutcome.Invalid -> dialog = AppDialog.TestShot(result.reason)
            is TestShotOutcome.Prepared -> dialog = AppDialog.TestShot("Test shot prepared. Live firing unlocks after the court check.")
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

    fun openSession(request: SessionRequest, live: Boolean, turn: Int = 0) {
        val replace = turn != 0
        dialog = null
        if (request.trainingId != null && !replace) {
            store.playOuting(request.trainingId, request.entryId, System.currentTimeMillis())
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
        val session = sessionDetails(entry, route, request.inlineDrill)
        if (live) session.plan.program.getOrNull()?.let(connection::apply)
        // After its session, Back reopens the built-in's detail. Cancelling the prompt leaves the detail closed.
        if (library != null) library.savedStateHandle[PresetDetailKey] = request.presetId
    }

    fun sessionDetails(entry: NavBackStackEntry, route: Route.Session, workingCopy: Drill? = null): SessionDetails {
        val factory = viewModelFactory {
            initializer {
                val saved = createSavedStateHandle()
                val inline = workingCopy ?: saved.remove<Bundle>("workingCopy")?.getString("drill")?.let { screenJson.decodeFromString<Drill>(it) }
                val preset = route.presetId?.let { id -> store.presets.find { it.id == id } ?: store.presets.firstOrNull() }
                val balls = store.training(route.trainingId)?.entries?.find { it.id == route.entryId }?.balls
                SessionDetails(saved, inline ?: drill(route.drillId) ?: preset?.drill, preset, route.seed, inline, balls)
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
        if (record != null) nav.navigate(Route.Summary(record.id, fresh = true)) { popUpTo<Route.Home>() }
        else if (nav.currentDestination?.hasRoute<Route.Session>() == true) back()
    }
}
