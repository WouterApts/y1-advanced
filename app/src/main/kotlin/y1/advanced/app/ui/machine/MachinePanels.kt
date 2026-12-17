package y1.advanced.app.ui.machine

import y1.advanced.app.data.Sport
import y1.advanced.app.machine.LinkState
import y1.advanced.app.machine.MachineModel
import y1.advanced.app.ui.components.icon
import y1.advanced.app.machine.NearbyY1
import y1.advanced.app.machine.Radio
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.theme.bluetooth
import y1.advanced.app.ui.theme.success
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import y1.advanced.app.ui.home.SportChoice
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
internal fun NoBallPanel(dismiss: () -> Unit) {
    ActionPanel(dismiss, "Out of balls", AdvancedIcons.NoBall, message = "Refill, then press Play to resume.") {
        PanelMainButton("OK", dismiss)
    }
}

/** Nothing here starts the Y1. It waits for Play. */
@Composable
internal fun BallLimitPanel(limit: Int, preview: Boolean, dismiss: () -> Unit, next: (() -> Unit)? = null,
    finish: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    ActionPanel(dismiss, "$limit Balls played", Icons.Rounded.Check, iconTint = Color.White, iconContainer = colors.success,
        message = "Ball limit of $limit reached. ${if (preview) "Preview" else "Y1"} paused.") {
        when {
            next != null -> { PanelMainButton("Next drill", next, Icons.Rounded.SkipNext); PanelSecondaryButton("OK", dismiss) }
            finish != null -> { PanelMainButton("Finish training", finish, Icons.Rounded.Flag); PanelSecondaryButton("OK", dismiss) }
            else -> PanelMainButton("OK", dismiss)
        }
    }
}

@Composable
internal fun CalibrationPrompt(machine: String, dismiss: () -> Unit, calibrate: () -> Unit, estimated: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val message = if (estimated) "Pickleball trajectories are estimated until calibrated. Match previews to $machine’s real bounces."
        else "Match shot trajectory previews to $machine’s real bounces."
    ActionPanel(dismiss, "Calibrate trajectories?", Icons.Rounded.MyLocation, colors.onPrimaryContainer, colors.primaryContainer,
        message = message) {
        PanelMainButton("Calibrate now", calibrate, Icons.Rounded.MyLocation)
        PanelSecondaryButton("Not now", dismiss)
    }
}

@Composable
internal fun MachineMismatchDialog(machine: String, model: MachineModel, sport: Sport, dismiss: () -> Unit,
    switch: (Sport) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val kind = if (model == MachineModel.Y1PB) "pickleball" else "tennis & padel"
    ActionPanel(dismiss, "This is a ${model.label}",
        symbol = {
            Box(Modifier.padding(bottom = 8.dp).size(68.dp).background(colors.errorContainer, CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Warning, null, Modifier.size(40.dp).offset(y = (-2).dp), tint = colors.onErrorContainer)
            }
        },
        content = {
            Column(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$machine is a $kind machine.", style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center)
                Text("The current mode is incompatible, drills will not load correctly.", Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                Text("Please switch modes.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center)
            }
        }) {
        model.sports.forEachIndexed { index, choice ->
            val scale = remember { Animatable(.92f) }
            LaunchedEffect(Unit) {
                delay(140L + index * 80L)
                scale.animateTo(1.035f, tween(200, easing = FastOutSlowInEasing))
                scale.animateTo(1f, spring(dampingRatio = .6f, stiffness = 420f))
            }
            SportChoice(choice, false, Modifier.fillMaxWidth().graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }) { switch(choice) }
        }
        PanelSecondaryButton("Stay in ${sport.label}", dismiss)
    }
}

/**
 * Finds and connects a Y1. [startLabel] is set when the panel opened from a Start button, which the panel then
 * continues with [start] or, in debug builds only, [offline].
 */
@Composable
internal fun ConnectionPanel(link: LinkState, startLabel: String?, needsSettings: Boolean, dismiss: () -> Unit,
    close: () -> Unit, search: () -> Unit, connect: (NearbyY1) -> Unit, start: () -> Unit, offline: (() -> Unit)?,
    disconnect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val connected = link.connected != null
    val busy = !connected && (link.pending != null || link.scanning)
    val linking = link.radio == Radio.On && (connected || busy || link.nearby.isNotEmpty())
    val off = link.radio == Radio.Off || link.radio == Radio.Missing
    // Disconnect shows only for a machine that was connected when the panel opened.
    var offerDisconnect by remember { mutableStateOf(connected) }
    LaunchedEffect(connected) { if (!connected) offerDisconnect = false }
    ActionPanel(dismiss,
        title = when {
            connected -> "Y1 connected"
            link.pending != null -> "Connecting"
            link.scanning -> "Searching"
            else -> "Connect to your Y1"
        },
        icon = when {
            linking -> null
            off -> Icons.Rounded.BluetoothDisabled
            else -> Icons.Rounded.Bluetooth
        },
        iconTint = if (off) colors.onSurfaceVariant else colors.bluetooth, iconRings = true,
        message = when {
            linking -> null
            link.radio == Radio.Missing -> "Bluetooth is unavailable on this device."
            link.radio == Radio.Off -> "Bluetooth is off."
            link.radio == Radio.Permission -> if (needsSettings) "Allow Nearby devices in app settings." else "Nearby devices access needed."
            else -> null
        },
        close = close,
        symbol = if (!linking) null else ({
            val searchAgain = !connected && !busy
            SignalRings(
                icon = when {
                    connected -> Icons.Rounded.BluetoothConnected
                    busy -> Icons.AutoMirrored.Rounded.BluetoothSearching
                    else -> Icons.Rounded.Bluetooth
                },
                color = if (connected) colors.success else colors.bluetooth,
                pulsing = busy,
                modifier = Modifier.size(128.dp).then(if (!searchAgain) Modifier else Modifier.clip(CircleShape)
                    .clickable(onClickLabel = "Search again", role = Role.Button, onClick = search)
                    .semantics { contentDescription = "Search again" }))
        }),
        content = { if (linking) MachineRows(link, connect) }) {
        when {
            connected && startLabel != null -> PanelMainButton(startLabel, start, Icons.Rounded.PlayArrow)
            connected -> PanelMainButton("Done", dismiss, Icons.Rounded.Check)
            busy || linking || link.radio == Radio.Missing -> Unit
            else -> PanelMainButton(when (link.radio) {
                Radio.Off -> "Turn on Bluetooth"
                Radio.Permission -> if (needsSettings) "Open settings" else "Allow access"
                else -> "Search"
            }, search, Icons.Rounded.Bluetooth, bluetooth = true)
        }
        if (startLabel != null && offline != null && !connected && !linking) {
            PanelSecondaryButton("Preview offline", offline, Icons.Rounded.PlayArrow, minHeight = PanelMainHeight)
        }
        if (connected && offerDisconnect) PanelSecondaryButton("Disconnect", disconnect, Icons.Rounded.BluetoothDisabled)
    }
}

@Composable
private fun MachineRows(link: LinkState, connect: (NearbyY1) -> Unit) {
    // One MachineRow per machine, keyed by name, so a machine keeps its row from found to connected.
    val names = link.connected?.let(::listOf) ?: link.pending?.let(::listOf) ?: link.nearby.map { it.name }
    // Machines found before the rows first show come in with the panel. Later ones pop in.
    val opening = remember { names.toSet() }
    if (names.isEmpty()) return
    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEach { name ->
            key(name) {
                PopIn(animate = name !in opening) {
                    val found = link.connected == null && link.pending == null
                    MachineRow(name, detail = if (link.connected != null) link.firmware else null,
                        onClick = if (!found) null else ({ link.nearby.firstOrNull { it.name == name }?.let(connect) })) {
                        when {
                            link.connected != null -> SuccessTick()
                            link.pending != null -> CircularProgressIndicator(Modifier.size(24.dp),
                                color = MaterialTheme.colorScheme.bluetooth, strokeWidth = 3.dp)
                            else -> ConnectLabel()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectLabel() {
    val blue = MaterialTheme.colorScheme.bluetooth
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Connect", color = blue, style = MaterialTheme.typography.labelLarge)
        Icon(Icons.Rounded.ChevronRight, null, tint = blue)
    }
}

@Composable
private fun SuccessTick() {
    Box(Modifier.size(28.dp).background(MaterialTheme.colorScheme.success, CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Check, null, Modifier.size(19.dp), tint = Color.White)
    }
}
