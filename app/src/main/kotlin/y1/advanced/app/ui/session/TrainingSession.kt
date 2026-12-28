package y1.advanced.app.ui.session

import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BallLimit
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Preset
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.SessionTraining
import y1.advanced.app.data.SessionVisit
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.data.TrainingEntry
import y1.advanced.app.data.TrainingItem
import y1.advanced.app.data.selectionOf
import y1.advanced.app.machine.ControlState
import y1.advanced.app.machine.FeedState
import y1.advanced.app.machine.NextBall
import y1.advanced.app.machine.StopWarning
import y1.advanced.app.machine.Y1Command
import y1.advanced.app.machine.Y1Connection
import y1.advanced.app.machine.Y1Program
import y1.advanced.app.machine.machineProgram
import y1.advanced.app.ui.components.ColouredButton
import y1.advanced.app.ui.components.GreyButton
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.headerBand
import y1.advanced.app.ui.components.rememberPressScale
import y1.advanced.app.ui.drill.CountButton
import y1.advanced.app.ui.drill.FeedSlider
import y1.advanced.app.ui.drill.SelectionCard
import y1.advanced.app.ui.drill.SessionDrillSheet
import y1.advanced.app.ui.drill.TrailProgress
import y1.advanced.app.ui.drill.TrainingProgressBar
import y1.advanced.app.ui.home.BatteryGauge
import y1.advanced.app.ui.machine.BallLimitPanel
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.AdvancedTypography
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.bluetooth
import y1.advanced.app.ui.theme.footButtonEdge
import y1.advanced.app.ui.theme.onBluetooth
import y1.advanced.app.ui.theme.onSessionPlay
import y1.advanced.app.ui.theme.sessionPlay
import y1.advanced.app.ui.theme.sportStatus
import y1.advanced.app.ui.theme.success
import y1.advanced.app.ui.training.BagMovePill
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

/** The session screen: the drill, Play and Pause, the elapsed time and the ball count. */
@Composable
internal fun TrainingSession(model: TrainingSessionViewModel, drill: Drill?, preset: Preset?, connection: Y1Connection?, back: () -> Unit,
    switchMode: (() -> Unit)?, active: Boolean = true, randomized: Boolean = false,
    compiled: Result<Y1Program> = machineProgram(drill, preset, 0L), ballLimit: Int? = null,
    changeBallLimit: ((Int?) -> Unit)? = null,
    training: SessionTraining? = null, next: (() -> Unit)? = null, previous: (() -> Unit)? = null,
    finish: (() -> Unit)? = null,
    progress: ((balls: Int, ms: Long, at: Long, program: Y1Program) -> Unit)? = null,
    graph: RandomGraph? = null,
    reconnect: () -> Unit = {},
    editStep: (Int, Step) -> Unit = { _, _ -> },
    saveChanges: (@Composable (cancel: () -> Unit, leave: () -> Unit) -> Unit)? = null) {
    val dynamicNodes = model.nodes
    val machine = connection?.state
    val report = machine?.feedReport
    fun sessionNow(): Long {
        val now = SystemClock.elapsedRealtime()
        return connection?.state?.feedReport?.elapsedAt(now) ?: now
    }
    DisposableEffect(model) {
        model.resumeMachineClock()
        onDispose { model.pauseClock(sessionNow()) }
    }
    val session by model.state.collectAsStateWithLifecycle()
    val visits = model.visits(session)
    val dynamic = graph != null || randomized
    val sequence = drill?.takeIf { !dynamic && it.shot == null && it.steps.isNotEmpty() }
    LaunchedEffect(model, sequence) { sequence?.let { model.syncSequence(it.steps, sessionNow()) } }
    val baseProgram = compiled.getOrNull()
    val program = remember(baseProgram, session.feeds, dynamic, sequence) {
        if (baseProgram == null || dynamic || sequence != null) baseProgram else baseProgram.withFeeds(session.feeds)
    }
    val direct = connection != null && program != null
    val controlLimit = if (direct) connection.controlLimit(program) else null
    val control = connection?.control ?: ControlState()
    val feedState = report?.state ?: FeedState.Unknown
    val ownsSession = control.mustStop(feedState) || control.leaving
    val untracked = machine?.connected != null && !control.configured &&
        (feedState == FeedState.Active || feedState == FeedState.Paused)
    // A lost drill does not, by itself, indicate a lost Bluetooth connection.
    var wasConnected by rememberSaveable { mutableStateOf(machine?.connected != null) }
    var disconnectedDuringDrill by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(machine?.connected, control.configured, feedState, control.idleCheckAt) {
        val connected = machine?.connected != null
        if (wasConnected && !connected) disconnectedDuringDrill = true
        if (connected && (control.configured || feedState == FeedState.Idle && control.idleCheckAt == null))
            disconnectedDuringDrill = false
        wasConnected = connected
    }
    fun tellProgress() {
        val tell = progress ?: return
        if (program == null) return
        val feed = connection?.state?.feedReport ?: return
        val now = SystemClock.elapsedRealtime()
        model.reportProgress(control.y1Count, feed.elapsedAt(now)) { balls, ms ->
            val at = System.currentTimeMillis() - (now - feed.activeEnd(now))
            tell(balls, ms, at, program)
        }
    }
    // An enum, so recreation keeps Next or Finish instead of falling back to Back.
    val pendingLeave by model.pendingLeave.collectAsStateWithLifecycle()
    // Keeps this screen's buttons as they were while it slides away.
    var departed by remember { mutableStateOf<PendingLeave?>(null) }
    val turning = pendingLeave?.takeIf { it != PendingLeave.Back } ?: departed?.takeIf { !active }
    val switching = turning != null
    var confirmLeave by rememberSaveable { mutableStateOf<PendingLeave?>(null) }
    fun navigate(action: PendingLeave) {
        if (action != PendingLeave.Back) departed = action
        when (action) {
            PendingLeave.Back -> back()
            PendingLeave.Next -> (next ?: back)()
            PendingLeave.Previous -> (previous ?: back)()
            PendingLeave.Finish -> (finish ?: back)()
        }
    }
    fun stopped(action: PendingLeave) {
        model.countReported(control.y1Count)
        connection?.finishLeaving()
        tellProgress()
        if (saveChanges == null) navigate(action) else {
            if (machine == null) model.pauseClock(sessionNow())
            confirmLeave = action
        }
    }
    fun leaveThen(action: PendingLeave) {
        if (!active || confirmLeave != null || pendingLeave != null) return
        if (model.requestLeave(action, control, machine?.connected != null, feedState)) {
            connection?.leaveSession()
        } else stopped(action)
    }
    val leave = { leaveThen(PendingLeave.Back) }
    val goNext = next?.let { { leaveThen(PendingLeave.Next) } }
    val goPrevious = previous?.let { { leaveThen(PendingLeave.Previous) } }
    val goFinish = finish?.let { { leaveThen(PendingLeave.Finish) } }
    BackHandler(enabled = active) { leave() }
    LaunchedEffect(active, control.leaving, control.mustStop(feedState), machine?.connected, pendingLeave, feedState) {
        model.leaveAfterReport(active, control, machine?.connected != null, feedState)?.let(::stopped)
    }
    val clock = session.clock
    val running = if (report == null) clock.sinceMs != null else report.state == FeedState.Active
    // Feeding, but the reports do not say which ball, so the ball limit cannot stop the machine.
    val uncounted = running && machine?.connected != null &&
        (untracked || control.statusLost || report?.visitCount == null)
    LaunchedEffect(active, clock, visits, report) {
        if (active) model.advanceClock(running, ::sessionNow)
    }
    var now by remember { mutableLongStateOf(sessionNow()) }
    LaunchedEffect(running, clock) {
        now = sessionNow()
        while (running) {
            delay(1000 - clock.elapsedAt(now) % 1000)
            now = sessionNow()
        }
    }
    // Until the Y1 reports a ball of this load, its first report still shows where the previous run stopped.
    val started = report?.state == FeedState.Active || report?.state == FeedState.Paused
    val nextBall = when {
        direct -> when {
            !control.configured || !started -> null
            control.y1Count == null -> NextBall(0)
            else -> report?.let(program::nextBall)
        }
        running || clock.runMs > 0 -> NextBall(clock.visit, clock.ballsAtVisit).takeIf { it.visit in visits.indices }
        else -> null
    }
    fun stepOf(visit: Int) = if (direct) program.entries[visit].selectionIndex else visit
    val currentVisit = nextBall?.let { stepOf(it.visit) }
    val currentSlot = currentVisit?.let { visit ->
        if (dynamicNodes != null) model.visitNodes.getOrNull(visit) else visit
    }
    LaunchedEffect(control.y1Count) {
        model.countReported(control.y1Count)
    }
    val launched = if (direct) session.machineCount(control.y1Count) else clock.total
    val playWhenLoaded by model.playWhenLoaded.collectAsStateWithLifecycle()
    var reloadToPlay by remember { mutableStateOf(false) }
    fun loadAndPlay() {
        if (!active || connection == null || program == null) return
        val counted = control.y1Count ?: session.lastCount ?: 0L
        connection.apply(program)
        if (connection.control.program != program) return
        model.reloaded(counted)
    }
    LaunchedEffect(active, reloadToPlay, playWhenLoaded, control, connection?.playTapReady, report?.state,
        machine?.connected, machine?.noBall) {
        if (connection == null || program == null) return@LaunchedEffect
        // Process a report once. Applying a replacement must not also consume the Play tap against the old idle state.
        if (reloadToPlay) {
            if (!active || machine?.connected == null || machine.noBall || control.leaving || running ||
                control.statusUnclear || control.stopFailed) {
                reloadToPlay = false
            } else if (control.pending == null && control.idleCheckAt == null) {
                reloadToPlay = false
                if (!control.configured && report?.state == FeedState.Idle) loadAndPlay()
            }
        } else if (playWhenLoaded && model.playAfterReport(active, program, machine, control, connection.playTapReady)) {
            connection.playback(Y1Command.Play, program)
        }
    }
    val limitReached = !untracked && ballLimit != null && launched != null && launched >= ballLimit
    // Settle the last active interval at Pause, before any edits or slow stop confirmations.
    LaunchedEffect(launched, feedState, active) {
        if (active && (launched != null || feedState != FeedState.Active)) tellProgress()
    }
    var limitPanel by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(active, limitReached, running) {
        if (active && limitReached && running && model.reachLimit(sessionNow(), preview = machine == null)) {
            if (direct) connection.playback(Y1Command.Pause, program)
            limitPanel = true
        }
    }
    LaunchedEffect(running) { if (running) model.markPlayed() }
    val multi = drill?.shot == null && drill != null || visits.size > 1
    val selection = remember(drill, preset, session.feeds, graph, randomized) {
        val summaryDrill = if (graph != null && drill != null) drill.copy(graph = graph, steps = emptyList()) else drill
        selectionOf(summaryDrill, preset, if (graph != null) null else session.feeds.toList())?.let {
            when {
                randomized -> it.copy(randomized = true)
                // A preset's preview would show the untouched built-in instead of the session's shots.
                preset != null && sequence != null -> it.copy(isSavedDrill = false, preset = null)
                preset != null && drill != null -> it.copy(isSavedDrill = false)
                else -> it
            }
        }
    }
    val trail = nextBall?.let { next ->
        val targets = selection?.targets.orEmpty()
        fun pillOf(visit: Int): Int? {
            val index = stepOf(visit)
            return if (graph != null) drill?.steps?.getOrNull(index)?.target?.let { t -> targets.indexOfFirst { it.target == t } }
                ?.takeIf { it >= 0 }
            else index.takeIf { it in targets.indices }
        }
        val pill = pillOf(next.visit)
        val played = if (graph != null) emptySet() else (0 until next.visit).mapNotNullTo(HashSet(), ::pillOf) - setOfNotNull(pill)
        // A pattern can split one target over several visits. The badge counts only when the visit is the whole target.
        val visitBalls = if (direct) program.entries[next.visit].count else visits[next.visit].count
        val fed = next.fed.takeIf { pill != null && targets[pill].count == visitBalls } ?: 0
        TrailProgress(pill, fed, played, feeding = running)
    }
    var inspectDrill by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var pauseForEdit by remember { mutableStateOf<Int?>(null) }
    val canChange = !running && !untracked && !playWhenLoaded && !reloadToPlay && !switching
    val openShot: (Int) -> Unit = open@{ index ->
        if (!active || untracked || playWhenLoaded || reloadToPlay || control.pending != null || control.leaving || switching ||
            machine?.noBall == true) return@open
        if (running && direct && machine != null) {
            if (control.permits(Y1Command.Pause, machine.feedReport.state, machine.noBall)) {
                pauseForEdit = index
                connection.playback(Y1Command.Pause, program)
            }
        } else if (!running || machine == null) {
            if (machine == null) model.pauseClock(sessionNow())
            editing = index
        }
    }
    LaunchedEffect(pauseForEdit, control, running, active, machine?.connected, machine?.noBall) {
        val index = pauseForEdit ?: return@LaunchedEffect
        if (active && !control.leaving && machine?.connected != null && !machine.noBall) {
            if (control.pending == Y1Command.Pause) return@LaunchedEffect
            if (control.pending == null && report?.state == FeedState.Paused) editing = index
        }
        pauseForEdit = null
    }
    val detailsScroll = rememberScrollState()
    val colors = MaterialTheme.colorScheme
    val toggleMode = switchMode?.let { toggle -> { if (active) { tellProgress(); toggle() } } }
    val title: @Composable () -> Unit = { Column(Modifier.headerBand(detailsScroll.canScrollBackward)) {
        PageTitle(training?.name ?: "Drill session", leave,
            section = training?.let { "Drill ${it.index + 1} of ${it.size}" }) {
            if (toggleMode != null && !ownsSession && (machine == null || direct)) {
                TextButton(toggleMode) { ButtonLabel(if (machine == null) "Use Y1" else "Preview") }
            }
        }
        training?.let { TrainingProgressBar(it.size, it.index, it.done, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) }
    } }
    val details: @Composable (Modifier) -> Unit = { modifier ->
        BoxWithConstraints(modifier) {
            Column(Modifier.fillMaxWidth().verticalScroll(detailsScroll).heightIn(min = maxHeight)
                .padding(horizontal = 16.dp, vertical = 4.dp)) {
                selection?.let {
                    SelectionCard(it, Modifier.fillMaxWidth(),
                        onClick = { if (active) inspectDrill = true },
                        progress = trail,
                        onEditTarget = if (sequence != null) openShot else null)
                }
                val link = machine?.takeIf { direct || untracked }
                val machineName = link?.connected
                if (machine == null) {
                    OfflineLine(Modifier.padding(start = 4.dp, top = 12.dp))
                } else if (link != null && machineName != null) {
                    val sport = selection?.let { it.customBag?.sport ?: it.placement.sport } ?: Sport.Tennis
                    MachineLine(machineName, link.batteryPercent, !link.batteryMissing, sport, Modifier.padding(start = 4.dp, top = 12.dp))
                    if (untracked || uncounted) {
                        Row(Modifier.padding(start = 4.dp, top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Warning, null, Modifier.size(16.dp), tint = Color(0xFFD58A00))
                            Text(machineWarning(untracked, disconnectedDuringDrill, running),
                                color = colors.onSurface, style = MachineWarningStyle)
                        }
                    }
                }
                Spacer(Modifier.weight(1f).heightIn(min = 16.dp))
                val setLimit = changeBallLimit?.let { change ->
                    { limit: Int? -> if (active && canChange) { model.rearmLimit(); change(limit) } }
                }
                val countText = when {
                    untracked -> "—"
                    direct -> launched?.toString() ?: if (ballLimit != null) "0" else "—"
                    else -> "${clock.total}"
                }
                SessionStats(clock.elapsedAt(now), countText,
                    if (direct) "Y1 count" else "Balls launched", ballLimit.takeUnless { untracked }, limitReached, launched?.toInt() ?: 0,
                    canChange = canChange, changeLimit = setLimit)
                Spacer(Modifier.weight(1f).heightIn(min = 16.dp))
                val hasTrail = selection?.targets?.isNotEmpty() == true || selection?.randomized == true
                val showSteps = visits.isNotEmpty() && multi && !hasTrail
                val showFeed = sequence == null && !dynamic && visits.isNotEmpty()
                if (showSteps || showFeed) {
                    HorizontalDivider(Modifier.padding(bottom = 6.dp), color = colors.outlineVariant)
                    if (showSteps) PlacementControls(drill, visits, dynamicNodes, currentSlot)
                    if (showSteps && showFeed) HorizontalDivider(Modifier.padding(top = 4.dp, bottom = 2.dp), color = colors.outlineVariant)
                    if (showFeed) {
                        FeedSlider(visits.first().feed, enabled = canChange) { feed ->
                            if (active && canChange) model.changeFeed(0, feed, sessionNow())
                        }
                    }
                }
            }
        }
    }
    val status = when {
        machine == null -> when {
            running -> PlayingStatus
            clock.runMs == 0L -> ReadyStatus
            else -> PausedStatus
        }
        machine.connected == null -> machine.message ?: "Disconnected · Check the Y1"
        control.stopFailed -> StopWarning
        controlLimit != null -> controlLimit
        control.pending != null -> control.pending.waitStatus
        machine.noBall -> "Y1 reports no ball detected"
        control.idleCheckAt != null -> StopCheckStatus
        !running && control.statusLost -> "Can't read the Y1's status. Check the machine."
        !running && control.statusUnclear -> StatusCheckStatus
        program == null -> compiled.exceptionOrNull()?.message ?: "Check the shot settings."
        direct && report?.state == FeedState.Idle -> ReadyStatus
        running -> PlayingStatus
        report?.state == FeedState.Paused -> PausedStatus
        report?.state == FeedState.Idle -> "Y1 idle"
        else -> StatusCheckStatus
    }
    // One wait can take several commands, such as loading and then playing, so the timer runs across all of them.
    val waiting = machine?.connected != null &&
        (status in WaitStatuses || playWhenLoaded || reloadToPlay || control.leaving)
    val slowWait by produceState(false, waiting) {
        value = false
        if (waiting) {
            delay(SlowWaitMs)
            value = true
        }
    }
    // The button already shows ready, playing and paused, and turns grey during a wait. Only a slow wait or a problem
    // gets a line under it.
    val notice = if (status in ButtonStatuses || status in WaitStatuses && !slowWait) "" else status
    // Buttons never take their look from [active], so a sliding screen does not change under the user. Each click
    // checks [active] itself.
    val view = LocalView.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val diameter = if (training != null && !landscape) minOf(196.dp, maxHeight * .27f)
            else minOf(224.dp, maxHeight * if (landscape) .55f else .32f)
        val controls: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                if (machine == null) {
                    SessionAction(
                        icon = if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        description = if (running) "Pause preview" else "Play preview",
                        running = running, diameter = diameter, status = status,
                        enabled = active && visits.isNotEmpty() && !switching, ready = visits.isNotEmpty() && !switching,
                    ) {
                        if (!active) return@SessionAction
                        model.togglePreview(sessionNow())
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    }
                    // An empty line, so the button stands where it does with a Y1.
                    Text(notice, color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium)
                } else if (direct && machine.connected == null) {
                    SessionAction(Icons.Rounded.Bluetooth, "Reconnect", running = false, diameter = diameter,
                        status = status, label = "Reconnect", tint = colors.bluetooth to colors.onBluetooth,
                        enabled = active && !switching, ready = !switching, onClick = { if (active) reconnect() })
                    Text(status, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                } else if (machine.connected != null && running) {
                    // Stopping needs only the live status, even if the selected drill cannot be loaded.
                    val ready = !control.leaving && !switching && control.permits(Y1Command.Pause, feedState, machine.noBall)
                    SessionAction(
                        icon = Icons.Rounded.Pause, description = "Pause Y1",
                        running = true, diameter = diameter, status = status,
                        // Feeding can be reported before Play is confirmed. A wait for a stop keeps the waves.
                        waves = control.pending != Y1Command.Play,
                        enabled = active && ready, ready = ready
                    ) {
                        if (active) connection.playback(Y1Command.Pause)
                    }
                    Text(notice, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                } else if (direct) {
                    // Only resume a known match. One Play tap replaces any other paused drill.
                    val needsReload = untracked || control.configured && control.program != program
                    val command = when {
                        needsReload -> Y1Command.Exit
                        !control.configured -> Y1Command.Apply
                        else -> Y1Command.Play
                    }
                    val actionLabel = when {
                        command == Y1Command.Play && (feedState == FeedState.Paused || launched != null) -> "Resume Y1"
                        else -> "Play Y1"
                    }
                    val ready = !playWhenLoaded && !reloadToPlay && connection.playTapReady && controlLimit == null &&
                        !control.leaving && !switching && !control.statusUnclear && !machine.noBall &&
                        control.permits(command, machine.feedReport.state, machine.noBall)
                    SessionAction(
                        icon = Icons.Rounded.PlayArrow,
                        description = actionLabel, running = false, diameter = diameter, status = status,
                        enabled = active && ready, ready = ready
                    ) {
                        if (!active) return@SessionAction
                        when (command) {
                            Y1Command.Apply -> loadAndPlay()
                            Y1Command.Exit -> {
                                connection.playback(Y1Command.Exit, control.program)
                                reloadToPlay = connection.control.pending == Y1Command.Exit
                            }
                            else -> connection.playback(command, program)
                        }
                    }
                    // The line keeps its height when empty, so the button does not move.
                    Text(notice, color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(status, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    if (toggleMode != null && !ownsSession) SecondaryButton("Preview offline", toggleMode,
                        Modifier.fillMaxWidth(), minHeight = 64.dp, onWash = true) { Icon(Icons.Rounded.PlayArrow, null) }
                }
                if (training != null) {
                    val following = training.next
                    if (limitReached) LimitLine(if (following == null) "Training complete" else "Ball limit reached")
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (training.previous != null && goPrevious != null) {
                            PreviousDrillButton(busy = turning == PendingLeave.Previous, enabled = !switching,
                                onClick = goPrevious, modifier = Modifier.fillMaxHeight())
                        }
                        Box(Modifier.weight(1f)) {
                            when {
                                following != null && goNext != null -> NextDrillButton(following, training.nextMovesBag,
                                    emphasized = limitReached, busy = turning == PendingLeave.Next, enabled = !switching,
                                    onClick = goNext)
                                following == null && goFinish != null -> FinishTrainingButton(emphasized = limitReached,
                                    busy = turning == PendingLeave.Finish, enabled = !switching, onClick = goFinish)
                                following == null && limitReached -> PrimaryButton("Finish training", leave) {
                                    Icon(Icons.Rounded.Check, null)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (landscape) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(.56f)) {
                    title()
                    details(Modifier.weight(1f).fillMaxWidth())
                }
                controls(Modifier.weight(.44f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                title()
                details(Modifier.weight(1f).fillMaxWidth())
                controls(Modifier.fillMaxWidth())
            }
        }
    }
    val editIndex = editing
    if (active && sequence != null && editIndex != null && editIndex in sequence.steps.indices && !running) {
        QuickEdit(sequence, editIndex, onClosed = { editing = null }, done = { step ->
            if (canChange && control.pending == null && !control.leaving) editStep(editIndex, step)
        })
    }
    val leaving = confirmLeave
    if (active && leaving != null && saveChanges != null) {
        saveChanges({ confirmLeave = null }, { confirmLeave = null; navigate(leaving) })
    }
    if (limitPanel && ballLimit != null) {
        val close = { limitPanel = false }
        BallLimitPanel(ballLimit, preview = machine == null, dismiss = close,
            next = goNext?.takeIf { training?.next != null }?.let { go -> { close(); go() } },
            finish = goFinish?.takeIf { training?.next == null }?.let { go -> { close(); go() } })
    }
    if (inspectDrill) {
        selection?.let { SessionDrillSheet(it) { inspectDrill = false } }
    }
}

/** The largest size at which the longest warning fits on two lines on a 411 dp wide phone. */
private val MachineWarningStyle = AdvancedTypography.bodySmall.copy(fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.sp)

private fun machineWarning(untracked: Boolean, disconnected: Boolean, running: Boolean): String {
    if (!untracked) return "The machine is feeding, but the ball count is unreliable. The automatic limit may not work. You can still pause."
    val reason = if (disconnected) "The machine disconnected during this session and is now reconnected. " else ""
    return reason + if (running) "Ball counting and the automatic ball limit are off. You can still pause."
        else "Tap Play to start the selected drill from the beginning."
}

@Composable
private fun SessionAction(icon: ImageVector, description: String, running: Boolean,
    diameter: Dp, status: String, label: String? = null, tint: Pair<Color, Color>? = null, enabled: Boolean = true,
    ready: Boolean = enabled, waves: Boolean = running, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val face = when {
        !ready -> colors.surface
        tint != null -> tint.first
        running -> AdvancedRed
        else -> colors.sessionPlay
    }
    val ink = when {
        !ready -> colors.onSurfaceVariant
        tint != null -> tint.second
        running -> Color.White
        else -> colors.onSessionPlay
    }
    val interactions = remember { MutableInteractionSource() }
    val pressScale by rememberPressScale(interactions, .97f)
    Box(Modifier.widthIn(max = diameter + WaveReach * 2).fillMaxWidth().aspectRatio(1f)) {
        if (waves) PlaybackWaves(Modifier.matchParentSize(), colors.primary)
        val modifier = Modifier.fillMaxSize().padding(WaveReach)
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .semantics {
                contentDescription = description
                stateDescription = status
                role = Role.Button
            }
        val content: @Composable () -> Unit = {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                val iconFraction = if (label == null) .416f else .32f
                Icon(icon, contentDescription = null, modifier = Modifier.size(diameter * iconFraction))
                if (label != null) Text(label, style = MaterialTheme.typography.headlineSmall)
            }
        }
        Surface(onClick, modifier, enabled = enabled, shape = CircleShape, color = face, contentColor = ink,
            border = if (!ready) BorderStroke(1.dp, colors.outlineVariant) else null,
            interactionSource = interactions, content = content)
    }
}

private val WaveReach = 24.dp

@Composable
private fun PlaybackWaves(modifier: Modifier, color: Color) {
    val phase by rememberInfiniteTransition(label = "Session playing").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "Outward waves"
    )
    // On its own layer, so each frame redraws only the waves.
    Canvas(modifier.graphicsLayer()) {
        val reach = WaveReach.toPx()
        val stroke = 2.dp.toPx()
        val faceRadius = (size.minDimension / 2 - reach).coerceAtLeast(0f)
        repeat(2) { index ->
            val progress = (phase + index * .5f) % 1f
            val radius = faceRadius + reach * progress - stroke / 2
            drawCircle(color, radius.coerceAtLeast(0f), alpha = .38f * (1f - progress), style = Stroke(stroke))
        }
    }
}

@Composable
private fun SessionStats(elapsedMs: Long, count: String, countLabel: String, limit: Int?, done: Boolean, floor: Int,
    canChange: Boolean, changeLimit: ((Int?) -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SessionStat("Play time", Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(elapsedText(elapsedMs), style = NumberStyle.Large, maxLines = 1)
        }
        SessionStat("Balls", Modifier.weight(1f)) {
            // Use the newest limit, so a held button counts on from the last step.
            val latest by rememberUpdatedState(limit)
            if (changeLimit != null) CountButton(false, canChange && limit != null, "Decrease ball limit", LimitButtonSize,
                LimitIconSize) { changeLimit(BallLimit.fewer(latest, floor)) }
            val shown = if (limit == null && elapsedMs == 0L && count == "0") "—" else count
            val digits = shown.length + (limit?.toString()?.length ?: 0)
            // A fixed slot, so − and + stay in place as the count and limit change.
            val measurer = rememberTextMeasurer()
            val slot = with(LocalDensity.current) {
                measurer.measure(buildAnnotatedString {
                    append("00")
                    withStyle(NumberStyle.Suffix) { append("/000") }
                }, NumberStyle.Large).size.width.toDp()
            }
            Text(buildAnnotatedString {
                append(shown)
                if (limit != null) withStyle(NumberStyle.Suffix.copy(color = colors.onSurfaceVariant)) { append("/$limit") }
            }, Modifier.widthIn(min = slot).semantics {
                contentDescription = "$countLabel $count" + when {
                    limit != null -> ", ball limit $limit"
                    changeLimit != null -> ", ball limit: Unlimited"
                    else -> ""
                }
            },
                style = if (digits > 5) NumberStyle.LargeLong else NumberStyle.Large,
                color = if (done) colors.success else colors.onSurface, textAlign = TextAlign.Center, maxLines = 1)
            if (changeLimit != null) CountButton(true, canChange && BallLimit.more(limit, floor) != null, "Increase ball limit",
                LimitButtonSize, LimitIconSize) { BallLimit.more(latest, floor)?.let(changeLimit) }
        }
    }
}

private val LimitButtonSize = 34.dp
private val LimitIconSize = 18.dp

@Composable
private fun LimitLine(text: String) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = colors.success)
        Text(text, style = MaterialTheme.typography.titleSmall, color = colors.success)
    }
}

@Composable
private fun PreviousDrillButton(busy: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    GreyButton(onClick, modifier.width(60.dp).heightIn(min = 60.dp).semantics { contentDescription = "Previous drill" },
        enabled = enabled && !busy, edge = footEdge(), contentPadding = PaddingValues(0.dp)) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp).graphicsLayer(), color = LocalContentColor.current,
            strokeWidth = 2.dp)
        else Icon(Icons.Rounded.SkipPrevious, null, Modifier.size(28.dp))
    }
}

@Composable
private fun NextDrillButton(next: TrainingItem, movesBag: Boolean, emphasized: Boolean, busy: Boolean, enabled: Boolean,
    onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val where = next.bagName
    val modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).semantics(mergeDescendants = true) {
        contentDescription = "Next drill: ${next.name}" + if (movesBag) ", move the bag to $where" else ""
    }
    val padding = PaddingValues(start = 18.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)
    val body: @Composable RowScope.() -> Unit = {
        Column(Modifier.weight(1f)) {
            val ink = LocalContentColor.current
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Next drill", style = MaterialTheme.typography.labelMedium, color = ink.copy(alpha = .78f), maxLines = 1)
                if (movesBag) BagMovePill(where, Modifier.weight(1f, fill = false))
            }
            Text(next.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        if (busy) CircularProgressIndicator(Modifier.size(20.dp).graphicsLayer(), color = LocalContentColor.current,
            strokeWidth = 2.dp)
        else Icon(Icons.Rounded.SkipNext, null, Modifier.size(28.dp))
    }
    if (emphasized) ColouredButton(onClick, colors.primary, colors.onPrimary, modifier, enabled = enabled && !busy,
        contentPadding = padding, body = body)
    else GreyButton(onClick, modifier, enabled = enabled && !busy, edge = footEdge(), contentPadding = padding, body = body)
}

@Composable
private fun OfflineLine(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Rounded.BluetoothDisabled, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        Text("Offline · No Y1 connected", style = type.titleSmall, color = colors.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun MachineLine(name: String, percent: Int?, batteryReadable: Boolean, sport: Sport, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Rounded.BluetoothConnected, null, Modifier.size(18.dp), tint = colors.success)
        Text(name, style = type.titleSmall, color = colors.onSurfaceVariant, maxLines = 1)
        Text("·", style = type.titleSmall, color = colors.onSurfaceVariant)
        if (percent == null && batteryReadable) CircularProgressIndicator(Modifier.size(14.dp)
            .semantics { contentDescription = "Reading battery" }, color = colors.sportStatus(sport), strokeWidth = 2.dp)
        else BatteryGauge(percent, sport, Modifier.size(11.dp, 18.dp))
        if (percent != null) Text("$percent%", style = NumberStyle.Small, color = colors.onSurface)
    }
}

@Composable
private fun footEdge() = BorderStroke(1.dp, MaterialTheme.colorScheme.footButtonEdge)

@Composable
private fun FinishTrainingButton(emphasized: Boolean, busy: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
    val padding = PaddingValues(start = 18.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)
    val body: @Composable RowScope.() -> Unit = {
        Text("Finish training", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Spacer(Modifier.width(10.dp))
        if (busy) CircularProgressIndicator(Modifier.size(20.dp).graphicsLayer(), color = LocalContentColor.current,
            strokeWidth = 2.dp)
        else Icon(Icons.Rounded.Flag, null, Modifier.size(26.dp))
    }
    if (emphasized) ColouredButton(onClick, colors.primary, colors.onPrimary, modifier, enabled = enabled && !busy,
        contentPadding = padding, body = body)
    else GreyButton(onClick, modifier, enabled = enabled && !busy, edge = footEdge(), contentPadding = padding, body = body)
}

@Composable
private fun SessionStat(label: String, modifier: Modifier, value: @Composable RowScope.() -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.height(40.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp), content = value)
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
}

internal fun elapsedText(ms: Long): String {
    val seconds = ms / 1000
    val minutes = (seconds % 3600) / 60
    val pad = { v: Long -> v.toString().padStart(2, '0') }
    return if (seconds >= 3600) "${seconds / 3600}:${pad(minutes)}:${pad(seconds % 60)}" else "$minutes:${pad(seconds % 60)}"
}

@Composable
private fun PlacementControls(drill: Drill?, visits: List<SessionVisit>, nodes: List<SessionNode>?, selected: Int?) {
    val colors = MaterialTheme.colorScheme
    val count = nodes?.size ?: visits.size
    LazyRow(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        items(count) { i ->
            val node = nodes?.get(i)
            val label = node?.label ?: (drill?.steps?.getOrNull(i)?.target ?: (i + 1)).toString()
            val chosen = selected == i
            val description = node?.description ?: "Step ${i + 1}, target $label"
            val innerHorizontal = if (label.length > 2) 6.dp else 0.dp
            Box(Modifier.height(48.dp).widthIn(min = 48.dp)
                .padding(4.dp).clip(CircleShape)
                .background(if (chosen) colors.primary else colors.surface)
                .border(1.dp, if (chosen) colors.primary else colors.outlineVariant, CircleShape)
                .padding(horizontal = innerHorizontal)
                .clearAndSetSemantics {
                    contentDescription = description
                    this.selected = chosen
                }, contentAlignment = Alignment.Center) {
                Text(label, color = if (chosen) colors.onPrimary else colors.onSurface, style = NumberStyle.Small, maxLines = 1)
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 410, heightDp = 860)
@Composable private fun TrainingSessionPreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    val drill = remember { Drill("Cross-court recovery", steps = listOf(Step(3), Step(7))) }
    val model = remember { prepareTraining(drill, null, 0L).sessionModel(SavedStateHandle(), null, null) }
    val next = TrainingItem(TrainingEntry("n"), Drill("Net rush", "n", bagPosition = BagPosition.M2), null)
    val previous = TrainingItem(TrainingEntry("p"), Drill("Warmup", "p"), null)
    var limit by remember { mutableStateOf<Int?>(50) }
    TrainingSession(model, drill, null, null, back = {}, switchMode = null, ballLimit = limit, changeBallLimit = { limit = it },
        training = SessionTraining("Saturday", 1, 3, next, nextMovesBag = true, done = setOf(0), previous),
        next = {}, previous = {})
} }

private const val ReadyStatus = "Ready to play"
private const val PlayingStatus = "Playing"
private const val PausedStatus = "Paused"

/** The states the session button shows by itself. Screen readers still get them as the button's state. */
private val ButtonStatuses = setOf(ReadyStatus, PlayingStatus, PausedStatus)

private val Y1Command.waitStatus get() = when (this) {
    Y1Command.Apply -> "Loading drill…"
    Y1Command.TestShot, Y1Command.TestPlay -> "Testing shot…"
    Y1Command.Play -> "Starting the Y1…"
    Y1Command.Pause -> "Pausing the Y1…"
    Y1Command.Exit -> "Waiting for the machine to stop…"
    Y1Command.Acknowledge -> "Clearing the alert…"
}
private const val StopCheckStatus = "Checking that the machine has stopped…"
private const val StatusCheckStatus = "Checking the Y1's status…"

/** Waits that normally end by themselves. They are shown only once they take [SlowWaitMs]. */
private val WaitStatuses = Y1Command.entries.map { it.waitStatus }.toSet() + StopCheckStatus + StatusCheckStatus
private const val SlowWaitMs = 3000L
