package y1.advanced.app.devtools

import y1.advanced.app.ui.components.AppAlertDialog
import y1.advanced.app.data.BasicShot
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.machine.FeedReport
import y1.advanced.app.machine.FeedState
import y1.advanced.app.machine.MachineModel
import y1.advanced.app.machine.NextBall
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.machine.Y1Command
import y1.advanced.app.machine.Y1Connection
import y1.advanced.app.machine.Y1Event
import y1.advanced.app.machine.Y1Program
import y1.advanced.app.machine.entry
import y1.advanced.app.machine.noBallAlert
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.rememberPressScale
import y1.advanced.app.ui.machine.DangerWarning
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.bluetooth
import y1.advanced.app.ui.theme.onSessionPlay
import y1.advanced.app.ui.theme.sessionPlay
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/** Developer test: logs ball presses beside the Y1's reports, to measure the time between balls. */
internal object FeedTiming {
    const val Speed = 1
    const val Angle = 45
    const val Count = 3
    val feeds = ProgramLevels.feed.toList()
    val balls = feeds.size * Count

    /** [ball] counts from 0. */
    fun feedOf(ball: Int) = feeds[(ball / Count).coerceIn(feeds.indices)]

    /** Counts from 1. */
    fun ballAtFeed(ball: Int) = ball % Count + 1
}

/** [at] is when the finger touched the button, in elapsedRealtimeNanos. Null when the ball was missed. */
internal data class MarkedBall(val at: Long?)

/** [at] is in elapsedRealtimeNanos. */
internal data class TimedReport(val at: Long, val report: FeedReport)

/** In seconds: the gap before each ball, and how far the Y1's reports trail the presses. */
internal data class FeedRow(val feed: Int, val gaps: List<Double?>, val countLag: Double?, val targetLag: Double?)

/** Times are in elapsedRealtimeNanos, and the log counts them from [startedAt]. [playAt] is the first Play sent. */
internal data class FeedTimingRun(
    val file: File,
    val startedAt: Long,
    val playAt: Long? = null,
    val balls: List<MarkedBall> = emptyList(),
    val reports: List<TimedReport> = emptyList()
) {
    val done get() = balls.size >= FeedTiming.balls

    fun ms(at: Long) = Math.round((at - startedAt) / 100_000.0) / 10.0

    // The first report after Play repeats the counter from before Play, so it says nothing about this run's balls.
    private val fresh get() = playAt?.let { play -> reports.filter { it.at > play }.drop(1) }.orEmpty()

    /** Seconds since the ball before, or since the first Play for the first ball. */
    fun gap(ball: Int): Double? {
        val at = balls.getOrNull(ball)?.at ?: return null
        val before = if (ball == 0) playAt else balls[ball - 1].at
        return before?.let { (at - it) / 1e9 }
    }

    /** Seconds from the press to the first report that counts this ball. Negative when the report came first. */
    fun countLag(ball: Int, reports: List<TimedReport> = fresh): Double? {
        val at = balls.getOrNull(ball)?.at ?: return null
        val report = reports.firstOrNull { it.report.programCount == ball + 1L } ?: return null
        return (report.at - at) / 1e9
    }

    /**
     * Seconds from the press of a visit's first ball to the first report that names the visit. None for the first
     * visit.
     */
    fun targetLag(visit: Int, reports: List<TimedReport> = fresh): Double? {
        if (visit == 0) return null
        val at = balls.getOrNull(visit * FeedTiming.Count)?.at ?: return null
        val report = reports.firstOrNull { it.report.visitFor(FeedTiming.feeds.size) == visit } ?: return null
        return (report.at - at) / 1e9
    }

    fun rows(): List<FeedRow> {
        val reports = fresh
        return FeedTiming.feeds.mapIndexed { visit, feed ->
            val first = visit * FeedTiming.Count
            val lags = (first until first + FeedTiming.Count).mapNotNull { countLag(it, reports) }
            FeedRow(feed, (first until first + FeedTiming.Count).map(::gap), lags.takeIf { it.isNotEmpty() }?.average(),
                targetLag(visit, reports))
        }
    }
}

internal class FeedTimingLog(context: Context) {
    private val lines = JsonLines(context, "feed-timing")
    private val queue = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun newFile() = lines.newFile("y1-feed-timing")

    fun write(file: File, record: JsonObject, failed: () -> Unit) = queue.execute {
        if (!lines.append(file, record)) main.post(failed)
    }

    fun export(file: File, target: Uri) = lines.export(file, target)
}

private fun ByteArray.hex() = joinToString(" ") { "%02x".format(it) }

@Composable
internal fun FeedTimingTest(connection: Y1Connection, showWarning: Boolean, onConnect: () -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val log = remember { FeedTimingLog(context) }
    val model = connection.state.model ?: MachineModel.Y1
    val want = remember(model) { feedTimingProgram(model) }
    var run by remember { mutableStateOf<FeedTimingRun?>(null) }
    var running by rememberSaveable { mutableStateOf(false) }
    var reload by remember { mutableStateOf(false) }
    var warned by rememberSaveable { mutableStateOf(false) }
    var askWarning by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var lastReport by remember { mutableStateOf<String?>(null) }
    val machine = connection.state
    val control = connection.control
    val feed = machine.feedReport.state

    fun record(r: FeedTimingRun, build: JsonObjectBuilder.() -> Unit) =
        log.write(r.file, buildJsonObject(build)) { running = false; problem = "Could not write to the log." }
    fun JsonObjectBuilder.shown() {
        val counted = connection.control.y1Count
        val report = connection.state.feedReport
        put("appCount", counted)
        put("appVisit", want.selectionVisit(report))
        val next = if (counted == null) NextBall(0) else want.nextBall(report)
        put("appNextVisit", next?.visit); put("appNextFed", next?.fed)
    }

    DisposableEffect(connection) {
        connection.events = handler@{ event ->
            val r = run ?: return@handler
            when (event) {
                is Y1Event.Notified -> {
                    val parsed = FeedReport().update(event.value, 0L)
                    if (event.channel == "fff2") lastReport = event.value.hex()
                    record(r) {
                        put("type", "notify"); put("t", r.ms(event.at)); put("channel", event.channel); put("hex", event.value.hex())
                        if (event.channel == "fff2") {
                            put("state", parsed.state.name); put("visit", parsed.visitIndex); put("visits", parsed.visitCount)
                            put("programCount", parsed.programCount); put("countAtVisit", parsed.countAtVisit)
                            shown()
                        } else put("noBall", noBallAlert(event.value))
                    }
                    if (event.channel == "fff2") run = r.copy(reports = r.reports + TimedReport(event.at, parsed))
                }
                is Y1Event.Wrote -> {
                    record(r) { put("type", "write"); put("t", r.ms(event.at)); put("command", event.command.name); put("hex", event.value.hex()) }
                    if (event.command == Y1Command.Play && r.playAt == null) run = r.copy(playAt = event.at)
                }
                is Y1Event.Written -> record(r) {
                    put("type", "written"); put("t", r.ms(event.at)); put("channel", event.channel); put("status", event.status)
                }
            }
        }
        view.keepScreenOn = true
        onDispose {
            connection.events = null
            view.keepScreenOn = false
        }
    }

    LaunchedEffect(running, reload, exiting, control, feed, connection.playTapReady, machine.connected, machine.noBall) {
        if (machine.connected == null || control.pending != null) return@LaunchedEffect
        when {
            control.leaving -> if (!control.mustStop(feed)) connection.finishLeaving()
            control.configured && (control.program != want || exiting || reload) -> connection.leaveSession()
            machine.noBall -> Unit
            !running -> if (feed == FeedState.Active) control.program?.let { connection.playback(Y1Command.Pause, it) }
            !control.configured -> if (feed == FeedState.Idle) { reload = false; connection.apply(want) }
            feed != FeedState.Active && connection.playTapReady -> connection.playback(Y1Command.Play, want)
        }
    }
    LaunchedEffect(machine.noBall, machine.connected) {
        if (machine.noBall || machine.connected == null) running = false
    }
    // Read the connection here, because Compose can keep a reference to this function from an earlier composition.
    fun leave() {
        running = false
        val now = connection.control
        val owns = now.configured || now.pending != null || now.leaving
        if (owns && connection.state.connected != null) exiting = true else back()
    }
    LaunchedEffect(exiting, control, machine.connected) {
        if (exiting && (machine.connected == null || !control.configured && control.pending == null && !control.leaving)) back()
    }
    BackHandler(onBack = ::leave)

    fun newRun(): FeedTimingRun {
        val r = FeedTimingRun(log.newFile(), SystemClock.elapsedRealtimeNanos())
        record(r) {
            put("type", "session"); put("format", 1); put("test", "feed-timing"); put("started", ShotLog.now())
            put("clock", "t is milliseconds since this log started, read as Android hands each event to the app. " +
                "A press is when the finger touched the button.")
            put("app", runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull())
            put("device", android.os.Build.MODEL); put("android", android.os.Build.VERSION.SDK_INT)
            val link = connection.state
            put("machine", link.connected); put("firmware", link.firmware); put("battery", link.batteryPercent); put("mtu", link.mtu)
            put("speed", FeedTiming.Speed); put("angle", FeedTiming.Angle); put("spin", 0); put("aim", 0); put("count", FeedTiming.Count)
            putJsonArray("visits") {
                want.entries.forEachIndexed { i, visit ->
                    add(buildJsonObject {
                        put("feed", FeedTiming.feeds[i]); put("timing", visit.timing); put("count", visit.count)
                        put("wheelA", visit.wheelA); put("wheelB", visit.wheelB); put("pan", visit.pan); put("elevation", visit.elevation)
                    })
                }
            }
            put("program", want.payload().hex())
            putJsonObject("loaded") { put("configured", connection.control.configured); put("feedState", link.feedReport.state.name) }
        }
        // A run starts at the program's first visit, so stop a program that is still loaded and load it again.
        reload = connection.control.configured
        run = r
        return r
    }
    fun start() {
        val r = run?.takeUnless { it.done } ?: newRun()
        running = true
        record(r) { put("type", "run"); put("t", r.ms(SystemClock.elapsedRealtimeNanos())); put("action", "play") }
    }
    fun stop() {
        running = false
        run?.let { r -> record(r) { put("type", "run"); put("t", r.ms(SystemClock.elapsedRealtimeNanos())); put("action", "pause") } }
    }
    fun mark(at: Long?) {
        val r = run?.takeUnless { it.done } ?: return
        val ball = r.balls.size
        record(r) {
            put("type", if (at == null) "missed" else "press")
            put("t", r.ms(at ?: SystemClock.elapsedRealtimeNanos()))
            put("ball", ball + 1); put("feed", FeedTiming.feedOf(ball)); put("ballAtFeed", FeedTiming.ballAtFeed(ball))
            put("feedState", connection.state.feedReport.state.name)
            shown()
        }
        val next = r.copy(balls = r.balls + MarkedBall(at))
        run = next
        if (next.done) {
            running = false
            record(next) { put("type", "run"); put("t", next.ms(SystemClock.elapsedRealtimeNanos())); put("action", "complete") }
        }
    }
    fun undo() {
        val r = run ?: return
        if (r.balls.isEmpty()) return
        record(r) { put("type", "undo"); put("t", r.ms(SystemClock.elapsedRealtimeNanos())); put("ball", r.balls.size) }
        run = r.copy(balls = r.balls.dropLast(1))
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val r = run
        if (uri != null && r != null) problem = if (log.export(r.file, uri)) "Exported ${r.file.name}" else "Export failed."
    }

    val status = when {
        exiting -> "Stopping…"
        machine.connected == null -> "Not connected"
        control.pending != null -> when (control.pending) {
            Y1Command.Apply -> "Loading…"
            Y1Command.Play -> "Starting…"
            Y1Command.Pause -> "Pausing…"
            Y1Command.Exit -> "Stopping…"
            else -> "Waiting for Y1…"
        }
        machine.noBall -> "No ball detected"
        control.leaving -> "Stopping…"
        feed == FeedState.Active -> "Feeding"
        feed == FeedState.Paused -> "Paused"
        control.configured -> "Loaded"
        else -> "Idle"
    }
    val machineLine = listOfNotNull(machine.connected, status, control.y1Count?.let { "Y1 count $it" },
        machine.batteryPercent?.let { "Battery $it" }).joinToString(" · ")

    Box(Modifier.fillMaxSize()) {
        FeedTimingContent(
            run = run, machineLine = machineLine, lastReport = lastReport, running = running,
            connected = machine.connected != null,
            canPlay = machine.connected != null && !machine.noBall && !exiting,
            onPlay = {
                when {
                    running -> stop()
                    showWarning && !warned -> askWarning = true
                    else -> start()
                }
            },
            onConnect = onConnect,
            onBall = { at ->
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                mark(at)
            },
            onMissed = { mark(null) }, onUndo = ::undo,
            onExport = { run?.let { export.launch(it.file.name) } },
            onNew = { running = false; run = null },
            back = ::leave
        )
        if (askWarning) DangerWarning(onContinue = { askWarning = false; warned = true; start() }, onCancel = { askWarning = false })
        problem?.let { message ->
            AppAlertDialog(onDismissRequest = { problem = null }, title = { Text("Feed timing") }, text = { Text(message) },
                confirmButton = { TextButton({ problem = null }) { Text("OK") } })
        }
    }
}

@Composable
private fun FeedTimingContent(
    run: FeedTimingRun?, machineLine: String, lastReport: String?, running: Boolean, connected: Boolean, canPlay: Boolean,
    onPlay: () -> Unit, onConnect: () -> Unit, onBall: (Long) -> Unit, onMissed: () -> Unit, onUndo: () -> Unit,
    onExport: () -> Unit, onNew: () -> Unit, back: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val marked = run?.balls?.size ?: 0
    val rows = remember(run) { run?.rows() ?: FeedTiming.feeds.map { FeedRow(it, List(FeedTiming.Count) { null }, null, null) } }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Feed timing", back, section = "Speed ${FeedTiming.Speed} · ${FeedTiming.Count} balls per Feed") {
            IconButton(onExport, enabled = run != null) { Icon(Icons.Rounded.IosShare, "Export log") }
            IconButton(onNew, enabled = run != null && !running) { Icon(Icons.AutoMirrored.Rounded.NoteAdd, "New run") }
        }
        Caption(machineLine, Modifier.padding(horizontal = 16.dp))
        Text(if (run?.done == true) "${FeedTiming.balls} balls" else
            "Ball ${marked + 1} of ${FeedTiming.balls} · Feed ${FeedTiming.feedOf(marked)} · ${FeedTiming.ballAtFeed(marked)} of ${FeedTiming.Count}",
            Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp), style = MaterialTheme.typography.titleMedium)
        FeedTable(rows, current = (marked / FeedTiming.Count).takeIf { run != null && run.done.not() })
        Text(lastReport ?: "–", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            style = NumberStyle.Small, color = colors.onSurfaceVariant, maxLines = 1)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Missed", onMissed, Modifier.weight(1f), enabled = run != null && !run.done, minHeight = 44.dp)
            SecondaryButton("Undo", onUndo, Modifier.weight(1f), enabled = marked > 0, minHeight = 44.dp) {
                Icon(Icons.AutoMirrored.Rounded.Undo, null, Modifier.size(18.dp))
            }
        }
        Row(Modifier.fillMaxWidth().weight(1f).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (connected) {
                val interactions = remember { MutableInteractionSource() }
                val pressed = rememberPressScale(interactions, .94f)
                FilledIconButton(onPlay, Modifier.size(64.dp).drawWithContent { scale(pressed.value) { this@drawWithContent.drawContent() } },
                    enabled = canPlay || running, interactionSource = interactions, shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (running) AdvancedRed else colors.sessionPlay,
                        contentColor = if (running) Color.White else colors.onSessionPlay)) {
                    Icon(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (running) "Pause Y1" else "Play Y1",
                        Modifier.size(34.dp))
                }
            } else {
                FilledIconButton(onConnect, Modifier.size(64.dp), shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.bluetooth, contentColor = Color.White)) {
                    Icon(Icons.Rounded.Bluetooth, "Connect machine", Modifier.size(32.dp))
                }
            }
            BallButton(onBall, enabled = run != null && !run.done, modifier = Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** Each Feed level's gaps between balls and how far the Y1's count and target trail the presses, in seconds. */
@Composable
private fun FeedTable(rows: List<FeedRow>, current: Int?) {
    val colors = MaterialTheme.colorScheme
    @Composable
    fun RowScope.Cell(text: String, header: Boolean = false, weight: Float = 1f) = Text(text, Modifier.weight(weight),
        style = if (header) MaterialTheme.typography.labelMedium else NumberStyle.Small,
        color = if (header) colors.onSurfaceVariant else colors.onSurface, textAlign = TextAlign.End, maxLines = 1)
    fun seconds(value: Double?) = value?.let { String.format(Locale.US, "%.2f", it) } ?: "–"
    fun signed(value: Double?) = value?.let { String.format(Locale.US, "%+.2f", it).replace('-', '−') } ?: "–"
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        HorizontalDivider(color = colors.outlineVariant)
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Cell("Feed", header = true, weight = .8f)
            listOf("1st", "2nd", "3rd", "Count", "Target").forEach { Cell(it, header = true) }
        }
        rows.forEachIndexed { i, row ->
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.background(if (i == current) colors.surfaceContainerHigh else Color.Transparent)
                .padding(horizontal = 16.dp, vertical = 5.dp)) {
                Cell("${row.feed}", weight = .8f)
                row.gaps.forEach { Cell(seconds(it)) }
                Cell(signed(row.countLag))
                Cell(signed(row.targetLag))
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
    }
}

/** Reads the moment the finger lands, not when it lifts. */
@Composable
private fun BallButton(onBall: (Long) -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val latest by rememberUpdatedState(onBall)
    var pressed by remember { mutableStateOf(false) }
    val fill = if (enabled) colors.primary else colors.surfaceContainerHighest
    val content = if (enabled) colors.onPrimary else colors.onSurfaceVariant
    Box(modifier.scale(if (pressed) .97f else 1f).background(fill, MaterialTheme.shapes.large)
        .semantics {
            role = Role.Button
            contentDescription = "Ball fired"
            if (enabled) onClick { latest(SystemClock.elapsedRealtimeNanos()); true }
        }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown()
                // The touch's own time, converted to the clock that the Y1 events use.
                latest(SystemClock.elapsedRealtimeNanos() - (SystemClock.uptimeMillis() - down.uptimeMillis) * 1_000_000)
                pressed = true
                waitForUpOrCancellation()
                pressed = false
            }
        },
        contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.SportsTennis, null, Modifier.size(48.dp), tint = content)
            Text("Ball", style = MaterialTheme.typography.headlineSmall, color = content)
        }
    }
}

@Preview(widthDp = 412, heightDp = 900, showBackground = true)
@Composable
private fun FeedTimingPreview() = AdvancedTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        val second = 1_000_000_000L
        val run = FeedTimingRun(File("preview.jsonl"), 0L, playAt = 0L,
            balls = listOf(4_100, 14_000, 23_900, 33_700, 42_500).map { MarkedBall(it * second / 1000) },
            reports = listOf(0.04, 14.1, 23.95, 33.8, 42.6).mapIndexed { i, s ->
                TimedReport((s * second).toLong(), FeedReport(FeedState.Active, visitIndex = if (i < 4) 0 else 1, visitCount = 9,
                    programCount = i.toLong().takeIf { i > 0 }))
            })
        FeedTimingContent(run, "NESP-5101 · Feeding · Y1 count 4 · Battery 80", "18 01 20 01 28 09 30 04 38 01",
            running = true, connected = true, canPlay = true, onPlay = {}, onConnect = {}, onBall = {}, onMissed = {}, onUndo = {},
            onExport = {}, onNew = {}, back = {})
    }
}

internal fun feedTimingProgram(model: MachineModel = MachineModel.Y1): Y1Program = Y1Program(FeedTiming.feeds.mapIndexed { index, feed ->
    BasicShot(FeedTiming.Speed, FeedTiming.Angle, 0, feed).entry(model.tables.pan(0f), FeedTiming.Count, index, model)
}, model)
