package y1.advanced.app.devtools

import y1.advanced.app.ui.components.AppAlertDialog
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.Sport
import y1.advanced.app.geometry.PickleballCourt
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.machine.FeedState
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.machine.Y1Command
import y1.advanced.app.machine.Y1Connection
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.rememberPressScale
import y1.advanced.app.ui.machine.DangerWarning
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.Court
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.bluetooth
import y1.advanced.app.ui.theme.onSessionPlay
import y1.advanced.app.ui.theme.sessionPlay
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Locale
import kotlin.math.min

/** Logs where each ball of the [RecorderPlan] lands, to fit the flight model to real bounces. */
@Composable
internal fun ShotRecorder(connection: Y1Connection, showWarning: Boolean, sport: Sport = Sport.Tennis,
    onConnect: () -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val log = remember { ShotLog(context) }
    val plans = remember(sport) { RecorderPlan.forSport(sport) }
    var session by remember(sport) { mutableStateOf(log.latest(sport)) }
    var setup by rememberSaveable(sport) { mutableStateOf(session == null) }
    var marker by remember { mutableStateOf<Offset?>(null) }
    var running by rememberSaveable { mutableStateOf(false) }
    var warned by rememberSaveable { mutableStateOf(false) }
    var askWarning by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val noSpin = remember(session?.file, sport) {
        if (session?.plan == RecorderPlan.Spin || session?.plan == RecorderPlan.PickleballSpin) log.noSpinLandings(sport)
        else emptyMap()
    }
    val machine = connection.state
    val control = connection.control
    val feed = machine.feedReport.state
    val current = session?.let { it.plan.shots[it.position] }
    val want = remember(current, session?.feed, session?.ballsPerShot) {
        session?.let { s -> current?.program(s.feed, s.ballsPerShot)?.getOrNull() }
    }

    LaunchedEffect(want, running, exiting, control, feed, connection.playTapReady, machine.connected, machine.noBall) {
        if (machine.connected == null || control.pending != null) return@LaunchedEffect
        when {
            control.leaving -> if (!control.mustStop(feed)) connection.finishLeaving()
            control.configured && (control.program != want || exiting) -> connection.leaveSession()
            machine.noBall -> Unit
            !running -> if (feed == FeedState.Active) control.program?.let { connection.playback(Y1Command.Pause, it) }
            want == null -> Unit
            !control.configured -> if (feed == FeedState.Idle) connection.apply(want)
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

    fun write(s: RecorderSession, record: kotlinx.serialization.json.JsonObject): Boolean {
        val ok = log.append(s, record)
        if (!ok) {
            running = false
            problem = "Could not write to the log. Nothing was recorded."
        }
        return ok
    }
    fun moveTo(s: RecorderSession, index: Int): RecorderSession {
        val target = index.coerceIn(s.plan.shots.indices)
        if (target == s.position) return s
        marker = null
        val ok = write(s, buildJsonObject {
            put("type", "position"); put("time", ShotLog.now()); put("shot", target)
        })
        return if (ok) s.copy(position = target) else s
    }
    fun record(landing: Landing, at: Offset?) {
        val s = session ?: return
        val shot = s.plan.shots[s.position]
        val visit = want?.entries?.firstOrNull()
        val model = visit?.let { ShotGeometry.flight(it, s.bag) }
        val end = model?.points?.last()
        val ok = write(s, buildJsonObject {
            put("type", "ball"); put("id", s.nextId); put("time", ShotLog.now())
            put("shot", s.position); put("block", shot.block); put("ballOnShot", s.ballsAt(s.position) + 1)
            put("speed", shot.speed); put("angle", shot.angle); put("spin", shot.spin); put("aim", shot.aim); put("feed", s.feed)
            visit?.let {
                put("wheelA", it.wheelA); put("wheelB", it.wheelB); put("pan", it.pan); put("elevation", it.elevation)
                put("timing", it.timing)
            }
            put("bag", s.bag.name)
            put("landing", landing.key)
            at?.let { put("x", ShotLog.round(it.x)); put("z", ShotLog.round(it.y)) }
            put("machine", machine.connected); put("firmware", machine.firmware); put("battery", machine.batteryPercent)
            put("y1Count", control.y1Count); put("feedState", feed.name)
            if (model != null && end != null) {
                put("modelX", ShotLog.round(end.x)); put("modelZ", ShotLog.round(end.z)); put("modelNet", model.netHit)
            }
        })
        if (!ok) return
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        marker = null
        var next = s.copy(balls = s.balls + LoggedBall(s.nextId, s.position, landing.key, at?.x, at?.y), nextId = s.nextId + 1)
        if (next.ballsAt(next.position) >= next.ballsPerShot) {
            if (next.position == next.plan.shots.lastIndex) running = false else next = moveTo(next, next.position + 1)
        }
        session = next
    }
    fun undo() {
        val s = session ?: return
        val last = s.balls.lastOrNull() ?: return
        if (!write(s, buildJsonObject { put("type", "undo"); put("time", ShotLog.now()); put("id", last.id) })) return
        session = moveTo(s.copy(balls = s.balls.dropLast(1)), last.shot)
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val s = session
        if (uri != null && s != null) problem = if (log.export(s, uri)) "Exported ${s.file.name}" else "Export failed."
    }

    val status = when {
        exiting -> "Stopping…"
        machine.connected == null -> "Not connected"
        control.pending != null -> when (control.pending) {
            Y1Command.Apply -> "Loading shot…"
            Y1Command.Play -> "Starting…"
            Y1Command.Pause -> "Pausing…"
            Y1Command.Exit -> "Changing shot…"
            else -> "Waiting for Y1…"
        }
        machine.noBall -> "No ball detected"
        control.leaving -> "Changing shot…"
        feed == FeedState.Active -> "Feeding"
        feed == FeedState.Paused -> "Paused"
        control.configured -> "Loaded"
        else -> "Idle"
    }
    val machineLine = listOfNotNull(machine.connected, status, control.y1Count?.let { "Y1 count $it" },
        machine.batteryPercent?.let { "Battery $it" }).joinToString(" · ")

    Box(Modifier.fillMaxSize()) {
        RecorderContent(
            session = session, shot = current, noSpinNet = session?.let { it.noSpinNets(it.position, noSpin) },
            marker = marker, onMark = { marker = it },
            running = running, connected = machine.connected != null, machineLine = machineLine,
            canPlay = machine.connected != null && !machine.noBall && !exiting && want != null,
            onPlay = {
                when {
                    running -> running = false
                    showWarning && !warned -> askWarning = true
                    else -> running = true
                }
            },
            onConnect = onConnect,
            onLog = { marker?.let { record(Landing.Bounce, it) } },
            onNet = { record(Landing.Net, null) }, onUnseen = { record(Landing.Unseen, null) }, onUndo = ::undo,
            onPrevious = { session?.let { session = moveTo(it, it.position - 1) } },
            onNext = { session?.let { session = moveTo(it, it.position + 1) } },
            onSkip = { session?.let { session = moveTo(it, it.nextNotNetted(it.position, noSpin)) } },
            onExport = { session?.let { export.launch(it.file.name) } },
            onNew = { running = false; setup = true },
            back = ::leave
        )
        if (setup) NewLogDialog(plans, session?.plan ?: plans.first(), session?.ballsPerShot ?: 2, session?.feed ?: 1,
            cancel = { setup = false; if (session == null) leave() }) { plan, balls, pace ->
            runCatching { log.create(plan, balls, pace) }
                .onSuccess { session = it; marker = null; setup = false }
                .onFailure { problem = "Could not create a new log." }
        }
        if (askWarning) DangerWarning(onContinue = { askWarning = false; warned = true; running = true },
            onCancel = { askWarning = false })
        problem?.let { message ->
            AppAlertDialog(onDismissRequest = { problem = null }, title = { Text("Shot log") }, text = { Text(message) },
                confirmButton = { TextButton({ problem = null }) { Text("OK") } })
        }
    }
}

@Composable
private fun RecorderContent(
    session: RecorderSession?, shot: PlanShot?, noSpinNet: Pair<Int, Int>?, marker: Offset?, onMark: (Offset) -> Unit,
    running: Boolean, connected: Boolean, machineLine: String, canPlay: Boolean,
    onPlay: () -> Unit, onConnect: () -> Unit, onLog: () -> Unit, onNet: () -> Unit, onUnseen: () -> Unit,
    onUndo: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit, onSkip: () -> Unit, onExport: () -> Unit,
    onNew: () -> Unit, back: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        PageTitle("Shot recorder", back, section = session?.let { "${it.balls.size} balls · ${it.plan.title}" }) {
            IconButton(onExport, enabled = session != null) { Icon(Icons.Rounded.IosShare, "Export log") }
            IconButton(onNew) { Icon(Icons.AutoMirrored.Rounded.NoteAdd, "New log") }
        }
        if (session != null && shot != null) {
            val plan = session.plan.shots
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onPrevious, enabled = session.position > 0) { Icon(Icons.Rounded.ChevronLeft, "Previous shot") }
                Column(Modifier.weight(1f)) {
                    Text(shot.label, style = MaterialTheme.typography.titleMedium)
                    Caption("${shot.block} · ${session.position + 1} / ${plan.size} · Feed ${session.feed}")
                }
                Text("${session.ballsAt(session.position)} / ${session.ballsPerShot}",
                    Modifier.background(colors.primaryContainer, MaterialTheme.shapes.extraSmall).padding(horizontal = 10.dp, vertical = 4.dp),
                    style = NumberStyle.Small, color = colors.onPrimaryContainer)
                IconButton(onNext, enabled = session.position < plan.lastIndex) { Icon(Icons.Rounded.ChevronRight, "Next shot") }
            }
            noSpinNet?.takeIf { it.first > 0 }?.let { (net, seen) ->
                NoSpinNet(net, seen, onSkip, Modifier.padding(start = 16.dp, end = 4.dp, bottom = 4.dp))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            RecorderCourt(session?.bag, marker, onMark, Modifier.fillMaxSize())
            marker?.let {
                Text(String.format(Locale.US, "x %+.2f m · %.2f m", it.x, it.y),
                    Modifier.align(Alignment.BottomStart).padding(10.dp), style = NumberStyle.Small, color = Court.Line)
            }
            Text(machineLine, Modifier.align(Alignment.BottomEnd).fillMaxWidth(.5f).padding(10.dp),
                style = MaterialTheme.typography.bodySmall, color = Court.Line.copy(alpha = .8f), maxLines = 1,
                textAlign = androidx.compose.ui.text.style.TextAlign.End, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Net", onNet, Modifier.weight(1f), enabled = session != null, minHeight = 44.dp)
            SecondaryButton("Not seen", onUnseen, Modifier.weight(1f), enabled = session != null, minHeight = 44.dp)
            SecondaryButton("Undo", onUndo, Modifier.weight(1f), enabled = session?.balls?.isNotEmpty() == true, minHeight = 44.dp) {
                Icon(Icons.AutoMirrored.Rounded.Undo, null, Modifier.size(18.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (connected) {
                val interactions = remember { MutableInteractionSource() }
                val pressed = rememberPressScale(interactions, .94f)
                FilledIconButton(onPlay, Modifier.size(64.dp).drawWithContent { scale(pressed.value) { this@drawWithContent.drawContent() } },
                    enabled = canPlay || running, interactionSource = interactions, shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (running) AdvancedRed else MaterialTheme.colorScheme.sessionPlay,
                        contentColor = if (running) Color.White else MaterialTheme.colorScheme.onSessionPlay)) {
                    Icon(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (running) "Pause Y1" else "Play Y1",
                        Modifier.size(34.dp))
                }
            } else {
                FilledIconButton(onConnect, Modifier.size(64.dp), shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.bluetooth, contentColor = Color.White)) {
                    Icon(Icons.Rounded.Bluetooth, "Connect machine", Modifier.size(32.dp))
                }
            }
            Box(Modifier.weight(1f)) {
                PrimaryButton("Log bounce", onLog, enabled = marker != null && session != null) {
                    Icon(Icons.Rounded.Check, null)
                }
            }
        }
    }
}

@Composable
private fun NoSpinNet(net: Int, seen: Int, onSkip: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        WarningPill(if (net == seen) "No spin: net" else "No spin: $net of $seen net")
        Spacer(Modifier.weight(1f))
        if (net == seen) TextButton(onSkip) { Text("Skip") }
    }
}

@Composable
private fun WarningPill(text: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.background(colors.errorContainer, MaterialTheme.shapes.extraSmall).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Rounded.Warning, null, Modifier.size(18.dp), tint = colors.onErrorContainer)
        Text(text, style = MaterialTheme.typography.labelLarge, color = colors.onErrorContainer)
    }
}

/** A ball that lands before the net gets a negative z. */
@Composable
private fun RecorderCourt(bag: BagPosition?, marker: Offset?, onMark: (Offset) -> Unit, modifier: Modifier = Modifier) {
    val latestMark by rememberUpdatedState(onMark)
    val latestMarker by rememberUpdatedState(marker)
    val measurer = rememberTextMeasurer()
    val labelStyle = NumberStyle.Badge.copy(color = Court.Line.copy(alpha = .8f))
    val pickleball = bag?.sport == Sport.Pickleball
    val service = if (pickleball) PickleballCourt.kitchen else TennisCourt.service
    val minX = if (pickleball) -4.5f else -7.5f
    val maxX = if (pickleball) 4.5f else 7.5f
    val minZ = -service - .35f
    val maxZ = (if (pickleball) PickleballCourt.half else TennisCourt.half) + (if (pickleball) 2.5f else 3.5f)
    fun scaleFor(size: Size) = min(size.width / (maxX - minX), size.height / (maxZ - minZ))
    fun originFor(size: Size, scale: Float) = Offset(size.width / 2f, (size.height - (maxZ - minZ) * scale) / 2f - minZ * scale)
    fun clamp(p: Offset) = Offset(p.x.coerceIn(minX, maxX), p.y.coerceIn(minZ, maxZ))
    Canvas(
        modifier.background(Court.Deep)
            .semantics {
                contentDescription = if (pickleball)
                    "Pickleball court from the machine's kitchen line to the receiving baseline. Tap where the ball bounced."
                else "Court from the machine's service line to the receiving baseline. Tap where the ball bounced."
            }
            .pointerInput(pickleball) {
                detectTapGestures { tap ->
                    val area = Size(size.width.toFloat(), size.height.toFloat())
                    val scale = scaleFor(area)
                    val origin = originFor(area, scale)
                    latestMark(clamp(Offset((tap.x - origin.x) / scale, (tap.y - origin.y) / scale)))
                }
            }
            .pointerInput(pickleball) {
                var anchor = Offset.Zero
                detectDragGestures(onDragStart = { start ->
                    val area = Size(size.width.toFloat(), size.height.toFloat())
                    val scale = scaleFor(area)
                    val origin = originFor(area, scale)
                    // A drag moves the marker by the finger's movement, so the finger does not hide it.
                    anchor = latestMarker ?: clamp(Offset((start.x - origin.x) / scale, (start.y - origin.y) / scale))
                }) { change, amount ->
                    change.consume()
                    val scale = scaleFor(Size(size.width.toFloat(), size.height.toFloat()))
                    anchor = clamp(anchor + amount / scale)
                    latestMark(anchor)
                }
            }
    ) {
        val scale = scaleFor(size)
        val origin = originFor(size, scale)
        fun pt(x: Float, z: Float) = Offset(origin.x + x * scale, origin.y + z * scale)
        val pen = 2.5.dp.toPx()
        val firstZ = kotlin.math.ceil(minZ).toInt()
        val lastZ = kotlin.math.floor(maxZ).toInt()
        fun gridPen(metre: Int) = if (metre % 5 == 0) Court.Line.copy(alpha = .3f) else Court.Line.copy(alpha = .12f)
        if (pickleball) {
            val base = PickleballCourt.half
            val halfW = PickleballCourt.halfWidth
            val kitchen = PickleballCourt.kitchen
            drawRect(Court.Surface, pt(-halfW, minZ), Size(halfW * 2 * scale, (base - minZ) * scale))
            drawRect(Court.Service, pt(-halfW, -kitchen), Size(halfW * 2 * scale, kitchen * 2 * scale))
            for (x in -4..4) drawLine(gridPen(x), pt(x.toFloat(), minZ), pt(x.toFloat(), maxZ), 1.dp.toPx())
            for (z in firstZ..lastZ) drawLine(gridPen(z), pt(minX, z.toFloat()), pt(maxX, z.toFloat()), 1.dp.toPx())
            drawRect(Court.Line, pt(-halfW, 0f), Size(halfW * 2 * scale, base * scale), style = Stroke(pen))
            for (side in listOf(-1f, 1f)) drawLine(Court.Line, pt(side * halfW, minZ), pt(side * halfW, 0f), pen)
            for (line in listOf(-kitchen, kitchen)) drawLine(Court.Line, pt(-halfW, line), pt(halfW, line), pen)
            drawLine(Court.Line, pt(0f, kitchen), pt(0f, base), pen)
            drawLine(Court.Line, pt(0f, minZ), pt(0f, -kitchen), pen)
            drawLine(Color.White, pt(-PickleballCourt.netReach, 0f), pt(PickleballCourt.netReach, 0f), 4.dp.toPx(), StrokeCap.Round)
        } else {
            val base = TennisCourt.half
            val doubles = TennisCourt.halfWidth
            val singles = TennisCourt.singlesHalfWidth
            drawRect(Court.Surface, pt(-doubles, minZ), Size(doubles * 2 * scale, -minZ * scale))
            drawRect(Court.Service, pt(-singles, -service), Size(singles * 2 * scale, service * scale))
            drawRect(Court.Surface, pt(-doubles, 0f), Size(doubles * 2 * scale, base * scale))
            drawRect(Court.Service, pt(-singles, 0f), Size(singles * 2 * scale, service * scale))
            for (x in -7..7) drawLine(gridPen(x), pt(x.toFloat(), minZ), pt(x.toFloat(), maxZ), 1.dp.toPx())
            for (z in firstZ..lastZ) drawLine(gridPen(z), pt(minX, z.toFloat()), pt(maxX, z.toFloat()), 1.dp.toPx())
            drawRect(Court.Line, pt(-doubles, 0f), Size(doubles * 2 * scale, base * scale), style = Stroke(pen))
            for (side in listOf(-1f, 1f)) {
                drawLine(Court.Line, pt(side * doubles, minZ), pt(side * doubles, 0f), pen)
                drawLine(Court.Line, pt(side * singles, minZ), pt(side * singles, base), pen)
            }
            for (line in listOf(-service, service)) drawLine(Court.Line, pt(-singles, line), pt(singles, line), pen)
            drawLine(Court.Line, pt(0f, -service), pt(0f, service), pen)
            drawLine(Court.Line, pt(0f, base), pt(0f, base - .3f), pen)
            drawLine(Color.White, pt(-TennisCourt.netReach, 0f), pt(TennisCourt.netReach, 0f), 4.dp.toPx(), StrokeCap.Round)
        }
        val base = if (pickleball) PickleballCourt.half else TennisCourt.half
        val gap = 3.dp.toPx()
        for (z in firstZ..lastZ) {
            val text = measurer.measure(if (z == 0) "0 m" else signedMetres(z), labelStyle)
            drawText(text, topLeft = Offset(pt(minX, 0f).x + gap, pt(0f, z.toFloat()).y - text.size.height - 1f))
        }
        val xLabelMax = if (pickleball) 3 else 6
        for (x in -xLabelMax..xLabelMax) {
            val text = measurer.measure(signedMetres(x), labelStyle)
            val at = pt(x.toFloat(), base + .3f)
            drawText(text, topLeft = Offset(at.x - text.size.width / 2f, at.y))
        }
        val bagZ = bag?.let { ShotGeometry.bagZ(it) }
        val w = 9.dp.toPx()
        if (bagZ != null && bagZ > minZ) {
            val at = pt(0f, bagZ)
            drawRoundRect(AdvancedRed, Offset(at.x - w, at.y - w), Size(w * 2, w * 2), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
        } else {
            val top = pt(0f, minZ)
            drawPath(Path().apply { moveTo(top.x - w, top.y); lineTo(top.x + w, top.y); lineTo(top.x, top.y + w * 1.3f); close() }, AdvancedRed)
        }
        marker?.let {
            val p = pt(it.x, it.y)
            val r = 14.dp.toPx()
            drawLine(Color.White.copy(alpha = .5f), Offset(p.x - r * 1.8f, p.y), Offset(p.x + r * 1.8f, p.y), 1.dp.toPx())
            drawLine(Color.White.copy(alpha = .5f), Offset(p.x, p.y - r * 1.8f), Offset(p.x, p.y + r * 1.8f), 1.dp.toPx())
            drawCircle(AdvancedRed.copy(alpha = .22f), r, p)
            drawCircle(AdvancedRed, r, p, style = Stroke(2.8.dp.toPx()))
            drawCircle(Color.White, 2.dp.toPx(), p)
        }
    }
}

private fun signedMetres(value: Int) = if (value < 0) "−${-value}" else "$value"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewLogDialog(plans: List<RecorderPlan>, test: RecorderPlan, balls: Int, feed: Int, cancel: () -> Unit,
    create: (RecorderPlan, Int, Int) -> Unit) {
    var chosen by remember { mutableStateOf(test) }
    var chosenBalls by remember { mutableIntStateOf(balls) }
    var chosenFeed by remember { mutableIntStateOf(feed) }
    val colors = MaterialTheme.colorScheme
    AppAlertDialog(onDismissRequest = cancel, title = { Text("New shot log") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Test", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    plans.forEach { plan ->
                        FilterChip(chosen == plan, { chosen = plan },
                            label = { Text(plan.label) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.secondaryContainer,
                                selectedLabelColor = colors.onSecondaryContainer))
                    }
                }
                RecorderStepper("Balls per shot", chosenBalls, 1..5) { chosenBalls = it }
                RecorderStepper("Feed", chosenFeed, ProgramLevels.feed) { chosenFeed = it }
            }
        },
        confirmButton = { TextButton({ create(chosen, chosenBalls, chosenFeed) }) { Text("Start log") } },
        dismissButton = { DialogDismissButton("Cancel", cancel) })
}

@Composable
private fun RecorderStepper(label: String, value: Int, range: IntRange, change: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        IconButton({ change(value - 1) }, enabled = value > range.first) { Icon(Icons.Rounded.Remove, "Less $label") }
        Text("$value", style = NumberStyle.Medium)
        IconButton({ change(value + 1) }, enabled = value < range.last) { Icon(Icons.Rounded.Add, "More $label") }
    }
}

@Preview(widthDp = 412, heightDp = 900, showBackground = true)
@Composable
private fun ShotRecorderPreview() = AdvancedTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        val session = RecorderSession(java.io.File("preview.jsonl"), RecorderPlan.Spin, 2, 1,
            balls = listOf(LoggedBall(1, 0, "bounce", .4f, 8.2f)))
        RecorderContent(session, RecorderPlan.Spin.shots[0], noSpinNet = 2 to 2, Offset(.6f, 9.1f), {}, running = false, connected = true,
            machineLine = "NESP-5101 · Loaded · Battery 80", canPlay = true, onPlay = {}, onConnect = {}, onLog = {},
            onNet = {}, onUnseen = {}, onUndo = {}, onPrevious = {}, onNext = {}, onSkip = {}, onExport = {}, onNew = {}, back = {})
    }
}
