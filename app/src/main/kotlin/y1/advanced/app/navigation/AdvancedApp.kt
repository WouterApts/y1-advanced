package y1.advanced.app.navigation

import y1.advanced.app.data.ActiveSession
import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.CUSTOM_ID
import y1.advanced.app.data.SessionTraining
import y1.advanced.app.data.Training
import y1.advanced.app.data.DrillSnapshot
import y1.advanced.app.data.Welcome
import y1.advanced.app.data.uniqueName
import y1.advanced.app.data.selectionOf
import y1.advanced.app.data.trainingSelection
import y1.advanced.app.data.trainingsFor
import y1.advanced.app.devtools.FeedTimingTest
import y1.advanced.app.devtools.ShotRecorder
import y1.advanced.app.machine.FeedState
import y1.advanced.app.machine.NearbyY1
import y1.advanced.app.machine.Radio
import y1.advanced.app.machine.Y1Connection
import y1.advanced.app.ui.calibration.CalibrationScreen
import y1.advanced.app.ui.components.SaveDrillDialog
import y1.advanced.app.ui.editor.CustomDestination
import y1.advanced.app.ui.editor.EditorDestination
import y1.advanced.app.ui.history.History
import y1.advanced.app.ui.history.HistoryNotice
import y1.advanced.app.ui.history.TrainingSummary
import y1.advanced.app.ui.home.Home
import y1.advanced.app.ui.library.Drills
import y1.advanced.app.ui.session.SaveSessionChanges
import y1.advanced.app.ui.session.TrainingSession
import y1.advanced.app.ui.session.TrainingSessionViewModel
import y1.advanced.app.ui.session.prepareTraining
import y1.advanced.app.ui.session.sessionModel
import y1.advanced.app.ui.settings.About
import y1.advanced.app.ui.settings.Appearance
import y1.advanced.app.ui.settings.LicenceText
import y1.advanced.app.ui.settings.ManageTags
import y1.advanced.app.ui.settings.Settings
import y1.advanced.app.ui.training.Playlist
import y1.advanced.app.ui.training.PlaylistMode
import y1.advanced.app.ui.training.Trainings
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val dialogSaver = Saver<AppDialog?, String>(
    save = { it?.let { value -> screenJson.encodeToString(AppDialog.serializer(), value) } },
    restore = { screenJson.decodeFromString<AppDialog>(it) }
)

private fun turnOf(entry: NavBackStackEntry) = entry.arguments?.getInt("turn") ?: 0

private val TurnSpec = tween<IntOffset>(340, easing = FastOutSlowInEasing)

// Coming back to My Drills or Training from a screen other than Home animates as a step back.
private fun NavDestination.backToList() = hasRoute<Route.Drills>() || hasRoute<Route.Trainings>()

// NavHost draws a leaving screen over the one below it. Block taps on it until it has gone.
private inline fun <reified T : Route> NavGraphBuilder.screen(
    crossinline content: @Composable (NavBackStackEntry) -> Unit
) = composable<T> { entry ->
    Box(propagateMinConstraints = true) {
        content(entry)
        if (transition.targetState == EnterExitState.PostExit) {
            Spacer(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures {} })
        }
    }
}

/** The app's root: the theme, the navigation graph and the screen for each route. */
@Composable
internal fun AdvancedApp(activity: ComponentActivity, store: AdvancedStore, connection: Y1Connection,
    onWashVisible: (Boolean) -> Unit) {
    val nav = rememberNavController()
    val dialog = rememberSaveable(stateSaver = dialogSaver) { mutableStateOf<AppDialog?>(null) }
    val app = remember(nav, store, connection) { AdvancedNavigation(nav, store, connection, dialog) }
    val showWash by rememberUpdatedState(onWashVisible)
    val currentEntry by nav.currentBackStackEntryFlow.collectAsState(nav.currentBackStackEntry)
    val inSession = currentEntry?.destination?.hasRoute<Route.Session>() == true
    var triedFor by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(connection, connection.state.radio, store.welcome) {
        if (triedFor == connection.instanceId || store.welcome != Welcome.Done) return@LaunchedEffect
        // Android can restore a live route after process death. Only the machine can confirm that session.
        val top = nav.currentBackStackEntry
        if (top?.destination?.hasRoute<Route.Session>() == true && top.toRoute<Route.Session>().live) {
            if (connection.state.connected != null) return@LaunchedEffect
            dialog.value = null
            nav.popBackStack<Route.Home>(inclusive = false)
        }
        store.expireActiveSession(System.currentTimeMillis())
        val saved = store.activeSession
        if (saved != null && connection.state.radio != Radio.On) return@LaunchedEffect
        triedFor = connection.instanceId
        if (saved != null && connection.state.connected == null && connection.state.pending == null) {
            connection.connectSilently(NearbyY1(saved.machineAddress, saved.machineName))
        }
    }
    var recoveredFor by remember { mutableStateOf<String?>(null) }
    val connectedName = connection.state.connected
    val connectedAddress = connection.state.connectedAddress
    val feedState = connection.state.feedReport.state
    val idleConfirmed = feedState == FeedState.Idle && connection.control.idleCheckAt == null
    LaunchedEffect(connectedName, connectedAddress, feedState, idleConfirmed, inSession) {
        if (connectedName == null) {
            recoveredFor = null
            return@LaunchedEffect
        }
        store.expireActiveSession(System.currentTimeMillis())
        val saved = store.activeSession ?: return@LaunchedEffect
        if (idleConfirmed) {
            if (saved.matches(connectedAddress, connectedName)) store.clearActiveSession()
            return@LaunchedEffect
        }
        if (inSession || connectedAddress == null || recoveredFor == connectedAddress) return@LaunchedEffect
        if ((feedState == FeedState.Active || feedState == FeedState.Paused) &&
            saved.matches(connectedAddress, connectedName) && store.welcome == Welcome.Done) {
            recoveredFor = connectedAddress
            app.recoverActiveSession(saved)
        }
    }
    LaunchedEffect(nav) {
        nav.currentBackStackEntryFlow.map { entry ->
            val dest = entry.destination
            !(dest.hasRoute<Route.Home>() || dest.hasRoute<Route.Custom>() || dest.hasRoute<Route.Calibration>() ||
                dest.hasRoute<Route.Recorder>() || dest.hasRoute<Route.FeedTiming>() ||
                dest.hasRoute<Route.Summary>())
        }.distinctUntilChanged().collect { showWash(it) }
    }
    NavHost(nav, startDestination = Route.Home,
        enterTransition = {
            val turn = turnOf(targetState)
            if (turn != 0) slideInHorizontally(TurnSpec) { it * turn }
            else if (targetState.arguments?.getBoolean("instant") == true) EnterTransition.None
            else if (targetState.destination.backToList() && !initialState.destination.hasRoute<Route.Home>())
                slideInHorizontally(tween(240)) { -it / 16 } + fadeIn(tween(200))
            else slideInHorizontally(tween(240)) { it / 10 } + fadeIn(tween(200))
        },
        exitTransition = {
            val turn = turnOf(targetState)
            if (turn != 0) slideOutHorizontally(TurnSpec) { -it * turn }
            else if (targetState.arguments?.getBoolean("instant") == true) ExitTransition.None
            else if (targetState.destination.backToList() && !initialState.destination.hasRoute<Route.Home>())
                slideOutHorizontally(tween(200)) { it / 10 } + fadeOut(tween(150))
            else slideOutHorizontally(tween(200)) { -it / 16 } + fadeOut(tween(150))
        },
        popEnterTransition = { slideInHorizontally(tween(240)) { -it / 16 } + fadeIn(tween(200)) },
        popExitTransition = { slideOutHorizontally(tween(200)) { it / 10 } + fadeOut(tween(150)) }
    ) {
        screen<Route.Home> { app.HomeDestination() }
        screen<Route.Drills> { entry ->
            val route = remember(entry) { entry.toRoute<Route.Drills>() }
            Drills(store, store.selected, route.focusId, route.created, app::back,
                edit = app::openDrill, create = { app.dialog = AppDialog.CreateDrill },
                start = { chosen, seed -> store.select(chosen.id); app.start(app.request(chosen, seed = seed)) })
        }
        screen<Route.Trainings> { entry ->
            val detail by remember(entry) {
                entry.savedStateHandle.getStateFlow(PresetDetailKey, entry.toRoute<Route.Trainings>().presetId)
            }.collectAsStateWithLifecycle()
            Trainings(store, store.selected, detail, remember(entry) { entry.toRoute<Route.Trainings>().arrivingId }, closeDetail = { entry.savedStateHandle[PresetDetailKey] = null }, back = app::back,
                open = { nav.navigate(Route.Playlist(it.id)) },
                create = { name -> val made = Training(name); store.saveTraining(made); nav.navigate(Route.Playlist(made.id, PlaylistMode.New)) },
                start = { store.select(it.id); app.start(app.request(null, it.id)) }, customize = app::customize,
                history = { nav.navigate(Route.History) })
        }
        screen<Route.Playlist> { app.PlaylistDestination(remember(it) { it.toRoute<Route.Playlist>() }) }
        screen<Route.Editor> { app.EditorDestination(remember(it) { it.toRoute<Route.Editor>() }) }
        screen<Route.Custom> { app.CustomDestination(remember(it) { it.toRoute<Route.Custom>() }) }
        screen<Route.Session> { entry ->
            val route = remember(entry) { entry.toRoute<Route.Session>() }
            // Never mount the old session, even during the transition back to Home.
            val stale = remember(entry) { route.live && triedFor != connection.instanceId && connection.state.connected == null }
            if (!stale) app.SessionDestination(entry, route)
        }
        screen<Route.Settings> {
            Settings(store, connection.state.connected, onCalibrate = { nav.navigate(Route.Calibration()) },
                onAppearance = { nav.navigate(Route.Appearance) },
                onRecorder = { nav.navigate(Route.Recorder) },
                onFeedTiming = { nav.navigate(Route.FeedTiming) }, onTags = { nav.navigate(Route.Tags) },
                onAbout = { nav.navigate(Route.About) }, back = app::back)
        }
        screen<Route.Appearance> { Appearance(store, app::back) }
        screen<Route.Tags> { ManageTags(store.tagLibrary, app::back) }
        screen<Route.About> { About(app::back) { nav.navigate(Route.Licence(it)) } }
        screen<Route.Licence> { entry -> LicenceText(entry.toRoute<Route.Licence>().name, app::back) }
        screen<Route.Recorder> { ShotRecorder(connection, store.warning, store.sport, onConnect = { app.connect() }, back = app::back) }
        screen<Route.FeedTiming> { FeedTimingTest(connection, store.warning, onConnect = { app.connect() }, back = app::back) }
        screen<Route.Calibration> {
            val machine = connection.state.connected
            CalibrationScreen(machineName = machine, sport = store.sport, existing = store.calibrationFor(machine, store.sport),
                showIntroInitially = !store.calibrationGuideSeen, onDismissIntro = store::markCalibrationGuideSeen,
                shotSent = app.calibrationShotSent,
                onFireStep = { app.dialog = AppDialog.ConfirmCalibrationShot(it.visit.copy(count = 1)) },
                onSave = store::saveCalibration, onReset = { store.clearCalibration(machine ?: "default", store.sport) },
                back = app::back)
        }
        screen<Route.History> {
            History(store.shownHistory, store.sport, app.historyNotice, noticeShown = { app.historyNotice = null },
                back = app::back, open = { nav.navigate(Route.Summary(it.id, fresh = false)) },
                remove = store::removeRecords, addToTraining = store::addDrillsToTraining, restore = store::restoreHistory)
        }
        screen<Route.Summary> { entry ->
            val route = remember(entry) { entry.toRoute<Route.Summary>() }
            // Sessions played while the sample history shows still go to the real history.
            val record = remember(entry) {
                store.shownHistory.find { it.id == route.recordId } ?: store.history.find { it.id == route.recordId }
            }
            var saving by rememberSaveable { mutableStateOf<String?>(null) }
            saving?.let { packed ->
                val copy = remember(packed) { DrillSnapshot.unpack(packed)?.drill }
                if (copy != null) SaveDrillDialog(copy, uniqueName(copy.name, store.drills.map { it.name }),
                    taken = { store.nameTaken(it, "") }, tagLibrary = store.tagLibrary, title = "Save as new drill",
                    close = { saving = null }, save = {
                        store.save(it.duplicate(it.name))
                        saving = null
                    })
            }
            if (record == null) LaunchedEffect(entry) { if (nav.currentBackStackEntry == entry) app.back() }
            else TrainingSummary(record, store.sport, fresh = route.fresh, done = app::back,
                delete = { store.removeRecord(record.id); app.back() },
                trainings = if (route.fresh) emptyList() else store.shownHistory.trainingsFor(record),
                addTo = { training ->
                    val before = store.shownHistory
                    store.addDrillsToTraining(listOf(record.id), training.id)
                    app.historyNotice = HistoryNotice("${record.name} added to ${training.name}", before)
                    app.back()
                }, inlinePreview = store.inlineDrillPreview,
                save = { saving = it },
                replay = { snapshot ->
                    // A replay owns a working copy. Editing it must never overwrite the library source.
                    val copy = snapshot.drill.duplicate(snapshot.drill.name)
                    app.start(app.request(copy, seed = snapshot.seed))
                },
                // History replaces the summary, so Back from History goes Home, as Done does.
                history = { nav.navigate(Route.History) { popUpTo<Route.Home>() } })
        }
    }
    app.AppDialogs(activity)
}

@Composable
private fun AdvancedNavigation.HomeDestination() {
    val selected = store.selected
    val drill = if (selected == CUSTOM_ID) store.custom else store.drills.find { it.id == selected }
    val training = if (drill == null) store.training(selected) else null
    val preset = if (drill == null && training == null) store.presets.find { it.id == selected } ?: store.presets.first() else null
    val selection = remember(drill, preset, training, store.drills, store.outing) {
        training?.let {
            val items = store.itemsOf(it)
            trainingSelection(it, items, store.placeIn(it, items)?.current)
        } ?: selectionOf(drill, preset)
    }
    Home(connection.state, selection, store.drills.size, store.trainings.size,
        store.draft?.steps?.isNotEmpty() == true || store.randomDraft?.graph?.start != null,
        onConnect = { connect() }, onSettings = { nav.navigate(Route.Settings) }, sport = store.sport, onSport = store::chooseSport,
        welcome = store.welcome, onWelcome = store::advanceWelcome,
        onSelection = {
            when {
                drill != null && drill.id == CUSTOM_ID -> nav.navigate(Route.Custom(CUSTOM_ID))
                drill != null -> library(drill.id)
                training != null -> nav.navigate(Route.Playlist(training.id))
                preset != null -> nav.navigate(Route.Trainings(preset.id))
            }
        }, onTrainings = { nav.navigate(Route.Trainings()) }, onDrills = { nav.navigate(Route.Drills()) },
        onProgram = { dialog = AppDialog.CreateDrill }, onQuick = { nav.navigate(Route.Custom(CUSTOM_ID)) },
        onStart = {
            when {
                drill != null && !drill.runnable -> openDrill(drill)
                training == null -> start(request(drill, preset?.id))
                store.itemsOf(training).isEmpty() -> nav.navigate(Route.Playlist(training.id))
                else -> startOuting(training, store.placeIn(training)?.current ?: 0)
            }
        })
}

@Composable
private fun AdvancedNavigation.PlaylistDestination(route: Route.Playlist) {
    val current = store.training(route.trainingId)
    val initial = remember(route.trainingId) { current }
    val training = current ?: initial
    if (training == null) {
        LaunchedEffect(route) {
            if (nav.currentDestination?.hasRoute<Route.Playlist>() == true) back()
        }
        return
    }
    val place = store.placeIn(training)
    Playlist(store, training, current = place?.current, done = place?.done.orEmpty(), route.mode, back = ::back,
        start = { startOuting(training, it) },
        copy = { name ->
            val copied = store.copyTraining(training, name)
            nav.navigate(Route.Trainings(arrivingId = copied.id)) { popUpTo<Route.Home>() }
        }, customize = ::customize, edit = ::openDrill,
        end = { if ((store.outing?.balls ?: 0) > 0) dialog = AppDialog.ConfirmEnd else finishOuting() },
        delete = {
            if (store.outing?.trainingId == training.id) store.endOuting(System.currentTimeMillis())
            store.removeTraining(training)
            nav.navigate(Route.Trainings()) { popUpTo<Route.Home>() }
        })
}

@Composable
private fun AdvancedNavigation.SessionDestination(entry: NavBackStackEntry, route: Route.Session) {
    // Start from the current entry, not null, so a session that has just opened is active from its first frame.
    val top by remember(nav) { nav.currentBackStackEntryFlow }.collectAsState(nav.currentBackStackEntry)
    val session = remember(entry) { sessionDetails(entry, route) }
    val chosen = session.drill
    val factory = session.preset
    val edited = session.edited
    val plan = remember(edited, session) { edited?.let { prepareTraining(it, factory, route.seed) } ?: session.plan }
    val ballLimit by session.ballLimit.collectAsStateWithLifecycle()
    var live by rememberSaveable { mutableStateOf(route.live) }
    val training = route.trainingId?.let(store::training)
    val valid = route.trainingId == null ||
        store.outing?.let { it.trainingId == route.trainingId && it.entryId == route.entryId } == true
    val active = top == entry && valid
    LaunchedEffect(top, valid) { if (!valid && nav.currentBackStackEntry == entry) back() }
    val machineName = connection.state.connected
    val machineAddress = connection.state.connectedAddress
    val feedState = connection.state.feedReport.state
    val idleConfirmed = feedState == FeedState.Idle && connection.control.idleCheckAt == null
    // A release build never plays without the Y1, also not when a saved Preview route comes back.
    if (!live && !offlinePlayback) {
        LaunchedEffect(top) { if (nav.currentBackStackEntry == entry) back() }
        return
    }
    val items = remember(training, store.drills, store.presets) { training?.let(store::itemsOf).orEmpty() }
    val index = items.indexOfFirst { it.entry.id == route.entryId }.coerceAtLeast(0)
    val item = items.getOrNull(index)
    val following = items.getOrNull(index + 1)
    val previous = items.getOrNull(index - 1)
    // Preview and Y1 mode each keep their own clock and screen state.
    val modeState = rememberSaveableStateHolder()
    modeState.SaveableStateProvider(live) {
        val machine = connection.takeIf { live }
        val model = viewModel<TrainingSessionViewModel>(key = if (live) "machine" else "preview") {
            session.plan.sessionModel(createSavedStateHandle(), factory, session.recovered,
                machine?.let { { it.state.feedReport.elapsedAt(SystemClock.elapsedRealtime()) } })
        }
        val playback by model.state.collectAsStateWithLifecycle()
        val progress = session.progress(playback, ballLimit)
        LaunchedEffect(active, live, machineName, machineAddress, feedState, idleConfirmed, progress) {
            if (!active || !live || machineName == null || machineAddress == null) return@LaunchedEffect
            if (feedState == FeedState.Active || feedState == FeedState.Paused) {
                store.rememberActiveSession(ActiveSession(
                    sport = store.sport,
                    machineAddress = machineAddress,
                    machineName = machineName,
                    drillId = route.drillId,
                    presetId = route.presetId,
                    seed = route.seed,
                    inlineDrill = session.workingCopy ?: chosen.takeIf { edited != null },
                    trainingId = route.trainingId,
                    entryId = route.entryId,
                    updatedAt = System.currentTimeMillis(),
                    progress = progress
                ))
            } else if (idleConfirmed) {
                store.clearActiveSession()
            }
        }
        TrainingSession(model, plan.drill, factory, machine,
            back = {
                if (nav.currentBackStackEntry == entry) {
                    if (route.trainingId == null) session.soloRecord()?.let { record ->
                        // Back after a disconnect commits the record. Keep the link for a later reconnect.
                        store.activeSession?.takeIf { it.seed == route.seed }?.let {
                            store.rememberActiveSession(it.copy(progress = null))
                        }
                        store.addRecord(record)
                        store.queueSupportPrompt()
                    }
                    back()
                }
            }, active = active, randomized = chosen?.graph != null, compiled = plan.program,
            switchMode = if (offlinePlayback && (live || connection.state.connected != null)) ({ live = !live }) else null,
            ballLimit = ballLimit, changeBallLimit = session::changeBallLimit, graph = plan.graph,
            reconnect = { connect(AppDialog.Reconnect) },
            editStep = session::editStep,
            saveChanges = if (edited == null) null else { cancel, leave ->
                val overwrite = factory == null && store.drills.any { it.id == edited.id }
                SaveSessionChanges(edited, overwrite,
                    suggested = if (overwrite) store.suggestCopyName(edited) else store.suggestName(edited),
                    taken = { store.nameTaken(it, "") }, tagLibrary = store.tagLibrary, cancel = cancel, discard = leave,
                    save = { saved ->
                        if (nav.currentBackStackEntry == entry) {
                            store.save(saved)
                            leave()
                        }
                    })
            },
            training = training?.let {
                SessionTraining(it.name, index, items.size, following, following != null && following.bagKey != item?.bagKey,
                    store.placeIn(it, items)?.done.orEmpty(), previous)
            },
            // These stay set while the screen slides away, so its buttons do not change. Each action checks that this
            // session is still on top.
            next = if (training != null && following != null) ({ if (nav.currentBackStackEntry == entry) turnDrill(route, live, 1) }) else null,
            previous = if (training != null && previous != null) ({ if (nav.currentBackStackEntry == entry) turnDrill(route, live, -1) }) else null,
            finish = if (training != null && index == items.lastIndex) ({ if (nav.currentBackStackEntry == entry) finishOuting() }) else null,
            progress = if (!active || !live) null else progress@{ count, ms, at, program ->
                val snapshot = session.snapshot(program) ?: return@progress
                if (training != null && item != null)
                    store.addOutingProgress(training.id, item.entry.id, count, ms, at, snapshot)
                else session.addSoloProgress(count, ms, at, snapshot)
            })
    }
}
