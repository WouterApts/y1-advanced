package y1.advanced.app.machine

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.*
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

private fun btUuid(id: String) = UUID.fromString("0000${id}-0000-1000-8000-00805f9b34fb")
val nearbyPermissions = arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
enum class Radio { Missing, Permission, Off, On }
data class NearbyY1(val address: String, val name: String)
internal sealed interface TestShotOutcome {
    data object Disconnected : TestShotOutcome
    data class Busy(val reason: String) : TestShotOutcome
    data class Invalid(val reason: String) : TestShotOutcome
    data class Prepared(val program: Y1Program) : TestShotOutcome
}
/**
 * [at] is SystemClock.elapsedRealtimeNanos, read when Android hands over the event, before it waits for the main
 * thread.
 */
internal sealed interface Y1Event {
    val at: Long
    /** A notification on [channel], such as fff2 (status) or fff3 (alerts). */
    class Notified(override val at: Long, val channel: String, val value: ByteArray) : Y1Event
    class Wrote(override val at: Long, val command: Y1Command, val value: ByteArray) : Y1Event
    class Written(override val at: Long, val channel: String, val status: Int) : Y1Event
}

private val UUID.short get() = toString().substring(4, 8)
private fun ByteArray.hex() = joinToString(" ") { "%02x".format(it) }

data class LinkState(
    val radio: Radio = Radio.Permission, val scanning: Boolean = false,
    val nearby: List<NearbyY1> = emptyList(), val pending: String? = null,
    val connected: String? = null, val connectedAddress: String? = null, val batteryPercent: Int? = null,
    val message: String? = null, val feedReport: FeedReport = FeedReport(),
    val noBall: Boolean = false, val firmware: String? = null, val mtu: Int = 23,
    val model: MachineModel? = null,
    val batteryMissing: Boolean = false
)

/** Finds a Y1, connects to it and talks to it over Bluetooth Low Energy. */
@SuppressLint("MissingPermission")
class Y1Connection(private val app: Application) : AndroidViewModel(app) {
    // Survives activity recreation, but a new process has to establish a fresh Bluetooth link.
    internal val instanceId = UUID.randomUUID().toString()
    private val manager = app.getSystemService(BluetoothManager::class.java)
    private val adapter = manager?.adapter
    private val prefs = app.getSharedPreferences("last_y1", Context.MODE_PRIVATE)
    var state by mutableStateOf(LinkState())
        private set
    internal var control by mutableStateOf(ControlState())
        private set
    private var polling = false
    private var pollTimer: Runnable? = null
    private var receivedStatus = false
    private var askedAgain = false
    private var staleAlert = false
    private val handler = Handler(Looper.getMainLooper())
    private var scanCallback: ScanCallback? = null
    private var gatt: BluetoothGatt? = null
    private var silentConnect = false
    private var connectTimeout: Runnable? = null
    private var readTimeout: Runnable? = null
    private var writeDelay: Runnable? = null
    private var delayStartedAt: Long? = null
    private var leavePauses = 0
    /** Called after the app has handled each event. */
    internal var events: ((Y1Event) -> Unit)? = null
    private val trafficDir = File(app.filesDir, "y1-traffic")
        .takeIf { app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }
    private fun trace(line: String) {
        Log.i(LogTag, line)
        val dir = trafficDir ?: return
        runCatching {
            dir.mkdirs()
            File(dir, "${LocalDate.now()}.log").appendText("${LocalTime.now()} ${SystemClock.elapsedRealtime()} $line\n")
        }
    }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) = refresh()
    }
    init {
        app.registerReceiver(receiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), Context.RECEIVER_NOT_EXPORTED)
        refresh()
    }
    fun refresh() {
        val radio = when {
            adapter == null -> Radio.Missing
            nearbyPermissions.any { app.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED } -> Radio.Permission
            adapter.isEnabled -> Radio.On
            else -> Radio.Off
        }
        if (radio != Radio.On) disconnect()
        state = state.copy(radio = radio)
    }
    fun search() {
        refresh()
        if (silentConnect) disconnect()
        if (state.radio != Radio.On || gatt != null) return
        stopSearch()
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) { state = state.copy(message = "Bluetooth scanner unavailable."); return }
        // Neo may already hold the Android GATT link, and a connected Y1 can stop advertising.
        val connectedDevices = try {
            manager?.getConnectedDevices(BluetoothProfile.GATT).orEmpty().mapNotNull { device ->
                val name = device.name?.takeIf { it.startsWith("NESP-") } ?:
                    prefs.getString("verified_name", null)?.takeIf { device.address == prefs.getString("verified_address", null) }
                name?.let { NearbyY1(device.address, it) }
            }
        } catch (_: SecurityException) { refresh(); return }
        state = state.copy(scanning = true, nearby = connectedDevices, message = null)
        val callback = object : ScanCallback() {
            override fun onScanResult(type: Int, result: ScanResult) {
                if (scanCallback !== this) return
                val name = result.scanRecord?.deviceName ?: return
                if (!name.startsWith("NESP-")) return
                val item = NearbyY1(result.device.address, name)
                if (state.nearby.none { it.address == item.address }) state = state.copy(nearby = state.nearby + item)
            }
            override fun onScanFailed(error: Int) {
                if (scanCallback !== this) return
                stopSearch()
                state = state.copy(message = "Search failed ($error). Try again.")
            }
        }
        scanCallback = callback
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(btUuid("8018"))).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            scanner.startScan(listOf(filter), settings, callback)
            handler.postDelayed({ if (scanCallback === callback) {
                stopSearch()
                if (state.nearby.isEmpty()) state = state.copy(message = "No Y1 found. Check the machine is nearby and disconnect it from Neo before searching again.")
            } }, 12000)
        } catch (_: SecurityException) { stopSearch(); refresh() }
    }
    fun stopSearch() {
        scanCallback?.let { runCatching { adapter?.bluetoothLeScanner?.stopScan(it) } }
        scanCallback = null
        state = state.copy(scanning = false)
    }
    fun connect(device: NearbyY1) = connect(device, silent = false)

    /** Quietly reconnects on launch without disabling Connect or showing errors if the Y1 is off. */
    fun connectSilently(device: NearbyY1) {
        refresh()
        if (state.radio != Radio.On || gatt != null) return
        connect(device, silent = true)
    }

    private fun connect(device: NearbyY1, silent: Boolean) {
        disconnect()
        refresh()
        if (state.radio != Radio.On) return
        silentConnect = silent
        state = state.copy(pending = if (silent) null else device.name, message = null)
        val callback = object : BluetoothGattCallback() {
            private var awaitingMtu = false
            private var receivedAlert = false

            private fun report(value: ByteArray) {
                val previous = state.feedReport
                val now = SystemClock.elapsedRealtime()
                val report = previous.update(value, now)
                val feed = report.state
                if (feed == FeedState.Unknown) {
                    unreadable("report ${value.hex()}")
                    return
                }
                askedAgain = false
                state = state.copy(feedReport = report)
                if (control.pending == Y1Command.Apply && feed != FeedState.Idle) {
                    fail(Y1Command.Apply.failure, "left idle while applying: $feed")
                    return
                }
                val before = control
                control = control.onReport(report, previous, now)
                // The command's deadline must not cut off a status read that is still under way.
                if (before.sent && !control.sent) {
                    val g = gatt
                    if (polling && g != null) armTimeout(g, LostTrack, "status read timed out") else clearReadTimeout()
                }
                if (previous.state != feed && (feed == FeedState.Paused || feed == FeedState.Idle)) deferNextPlayTap()
                if (!before.retryingPause && control.retryingPause) {
                    deferNextPlayTap()
                    trace("retry Pause after unexpected Active")
                }
                trace("report ${value.hex()} -> $feed visit=${report.visitIndex} of ${report.visitCount}" +
                    " total=${report.programCount} atVisit=${report.countAtVisit} y1Count=${control.y1Count}" +
                    " counts=${control.program?.entries?.map { it.count }} next=${control.program?.nextBall(report)}")
                advanceControl()
            }

            private fun alert(value: ByteArray) {
                noBallAlert(value)?.let {
                    if (!it) {
                        staleAlert = false
                        state = state.copy(noBall = false)
                    } else if (state.connected == null && state.feedReport.state == FeedState.Active) {
                        // A real empty-hopper alert stops the machine to Idle. An Active machine's latched 18 01 is stale.
                        staleAlert = true
                    } else {
                        staleAlert = false
                        state = state.copy(noBall = true)
                        if (control.pending == Y1Command.TestPlay && !control.sent) advanceControl()
                    }
                }
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
                val at = SystemClock.elapsedRealtimeNanos()
                onGatt(g) {
                    if (c.uuid != btUuid("fff2")) trace("notify ${c.uuid.short} ${value.hex()}")
                    when (c.uuid) {
                        btUuid("fff2") -> { receivedStatus = true; report(value) }
                        btUuid("fff3") -> { receivedAlert = true; alert(value) }
                    }
                    events?.invoke(Y1Event.Notified(at, c.uuid.short, value))
                }
            }

            override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) = onGatt(g) {
                if (status == BluetoothGatt.GATT_SUCCESS) state = state.copy(mtu = mtu)
                if (!awaitingMtu) return@onGatt
                awaitingMtu = false
                if (!subscribe(g, "fff2")) fail(SetupFailed, "could not subscribe to fff2")
            }

            override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) = onGatt(g) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    fail(SetupFailed, "subscription to ${descriptor.characteristic.uuid} failed ($status)")
                } else if (descriptor.characteristic.uuid == btUuid("fff2")) {
                    if (!subscribe(g, "fff3")) fail(SetupFailed, "could not subscribe to fff3")
                } else {
                    read(g, "fff0", "fff2")
                }
            }

            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                val at = SystemClock.elapsedRealtimeNanos()
                onGatt(g) {
                    // Report the response first, so a write that it starts comes after it.
                    trace("write response ${c.uuid.short} status=$status")
                    events?.invoke(Y1Event.Written(at, c.uuid.short, status))
                    written(c, status)
                }
            }

            private fun written(c: BluetoothGattCharacteristic, status: Int) {
                val command = control.pending ?: return
                if (!control.sent || control.acknowledged || c.uuid != btUuid(command.channel)) return
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    if (command == Y1Command.Acknowledge && !state.noBall) {
                        staleAlert = false
                        control = control.copy(pending = null, sent = false)
                        clearReadTimeout()
                        advanceControl()
                    } else fail(command.failure, "${command.name} write rejected ($status)")
                    return
                }
                if (command == Y1Command.Acknowledge) {
                    state = state.copy(noBall = false)
                    staleAlert = false
                }
                control = control.onWriteResponse(SystemClock.elapsedRealtime())
                if (!control.sent) clearReadTimeout()
                advanceControl()
            }

            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) = onGatt(g) {
                trace("connection ${device.name} status=$status state=$newState")
                if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                    if (!g.discoverServices()) fail(SetupFailed, "could not discover services")
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                    fail(if (control.mustStop(state.feedReport.state)) "Lost ${device.name}. Check the machine."
                        else "Disconnected from ${device.name}.")
                }
            }
            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = onGatt(g) {
                val model = g.getService(btUuid("180a"))?.getCharacteristic(btUuid("2a24"))
                if (status != BluetoothGatt.GATT_SUCCESS || model == null || !g.readCharacteristic(model))
                    fail(SetupFailed, "could not read the model ($status)")
            }
            override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) = onGatt(g) {
                trace("read ${c.uuid.short} ${value.hex()} status=$status")
                when (c.uuid) {
                    btUuid("2a24") -> {
                        val model = MachineModel.of(value.decodeToString().trimEnd('\u0000'))
                            .takeIf { status == BluetoothGatt.GATT_SUCCESS }
                        if (model == null) fail("This device did not identify as a Nisplay Y1.")
                        else {
                            state = state.copy(model = model)
                            prefs.edit().putString("verified_address", device.address).putString("verified_name", device.name).apply()
                            read(g, "180a", "2a26")
                        }
                    }
                    btUuid("2a26") -> {
                        state = state.copy(firmware = value.decodeToString().trimEnd('\u0000')
                            .takeIf { status == BluetoothGatt.GATT_SUCCESS })
                        awaitingMtu = g.requestMtu(517)
                        if (!awaitingMtu) {
                            if (!subscribe(g, "fff2")) fail(SetupFailed, "could not subscribe to fff2")
                        } else armTimeout(g, SetupFailed, "MTU negotiation timed out")
                    }
                    btUuid("fff2") -> {
                        if (state.connected != null) {
                            // The answer to askForStatus. A command that was already sent keeps its own deadline.
                            if (!control.sent) clearReadTimeout()
                            polling = false
                            if (receivedStatus && !control.statusUnclear) {
                                // A notification overtook the read. Do not replace it with an older snapshot.
                                advanceControl()
                            } else {
                                if (status == BluetoothGatt.GATT_SUCCESS) report(value) else unreadable("read failed ($status)")
                                if (control.idleCheckAt != null && control.statusUnclear && control.leaving && control.pending == null)
                                    control = control.stopUnconfirmed()
                            }
                            askedAgain = control.statusUnclear
                            schedulePoll(g)
                            return@onGatt
                        }
                        clearReadTimeout()
                        if (!receivedStatus || control.statusUnclear) {
                            if (status == BluetoothGatt.GATT_SUCCESS) report(value) else unreadable("read failed ($status)")
                        }
                        read(g, "fff0", "fff3")
                    }
                    btUuid("fff3") -> {
                        clearReadTimeout()
                        if (status != BluetoothGatt.GATT_SUCCESS || noBallAlert(value) == null && !receivedAlert) {
                            fail(SetupFailed, "could not read the alert status ($status)")
                            return@onGatt
                        }
                        if (!receivedAlert) alert(value)
                        clearConnectTimeout()
                        silentConnect = false
                        state = state.copy(pending = null, connected = device.name, connectedAddress = device.address)
                        val service = g.getService(btUuid("fff0"))
                        val active = state.feedReport.state == FeedState.Active
                        control = ControlState(lastBallAt = if (active) SystemClock.elapsedRealtime() else null,
                            unreadable = control.unreadable,
                            available = listOf("fff1", "fff5", "fff3").all { id ->
                                val properties = service?.getCharacteristic(btUuid(id))?.properties ?: 0
                                properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0
                            })
                        poll(g)
                    }
                    btUuid("2a19") -> {
                        clearReadTimeout()
                        polling = false
                        val raw = value.firstOrNull()?.toInt()?.and(255)
                        val valid = status == BluetoothGatt.GATT_SUCCESS && raw != null && raw in 0..100 &&
                            (value.size == 1 || value.size == 4 && value.drop(1).all { it.toInt() == 0 })
                        // Y1 reports 0 until the battery is measured.
                        if (valid && raw == 0) {
                            state = state.copy(batteryPercent = null)
                        } else if (valid) {
                            state = state.copy(batteryPercent = raw, message = null)
                        } else state = state.copy(batteryPercent = null, message = "Battery reading unavailable.")
                        advanceControl()
                        schedulePoll(g)
                    }
                }
            }
        }
        try {
            val connection = adapter?.getRemoteDevice(device.address)?.connectGatt(app, false, callback, BluetoothDevice.TRANSPORT_LE)
            gatt = connection
            if (connection == null) fail("Could not open the Bluetooth connection.")
            else {
                val deadline = Runnable { if (gatt === connection && state.connected == null) fail("Connection timed out.") }
                connectTimeout = deadline
                handler.postDelayed(deadline, if (silent) 5000L else 15000L)
            }
        } catch (_: IllegalArgumentException) { fail("Could not open the Bluetooth connection.") }
        catch (_: SecurityException) { fail("Nearby devices permission is required."); refresh() }
    }
    private fun onGatt(g: BluetoothGatt, block: () -> Unit) {
        handler.post { if (gatt === g) try { block() } catch (_: SecurityException) { disconnect(); refresh() } }
    }
    private fun read(g: BluetoothGatt, service: String, id: String) {
        val c = g.getService(btUuid(service))?.getCharacteristic(btUuid(id))
        if (c == null || !g.readCharacteristic(c)) fail(SetupFailed, "could not read $id")
        else armTimeout(g, SetupFailed, "read of $id timed out")
    }
    private fun subscribe(g: BluetoothGatt, id: String): Boolean {
        val characteristic = g.getService(btUuid("fff0"))?.getCharacteristic(btUuid(id))
        val descriptor = characteristic?.getDescriptor(btUuid("2902"))
        val started = descriptor != null && g.setCharacteristicNotification(characteristic, true) &&
            g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
        if (started) armTimeout(g, "Machine status subscription timed out.")
        return started
    }
    internal fun modelLimit(program: Y1Program): String? {
        val connected = state.model ?: return "Y1 playback controls are unavailable on this connection."
        return if (program.model == connected) null
            else "This drill is for the ${program.model.label}. The connected machine is a ${connected.label}."
    }

    internal fun controlLimit(program: Y1Program): String? {
        modelLimit(program)?.let { return it }
        if (!control.available) return "Y1 playback controls are unavailable on this connection."
        val maxVisits = ((minOf(512, state.mtu - 3) - 4) / 20).coerceAtLeast(0)
        return when {
            maxVisits == 0 -> "Reconnect the Y1 to negotiate a larger Bluetooth packet."
            program.entries.size > maxVisits -> "This connection supports up to $maxVisits visits. Shorten the sequence."
            else -> null
        }
    }

    internal fun apply(program: Y1Program) {
        if (controlLimit(program) != null || !control.permits(Y1Command.Apply, state.feedReport.state, state.noBall)) return
        control = control.begin(Y1Command.Apply, state.feedReport.state, state.noBall).copy(program = program, y1Count = null)
        deferNextPlayTap()
        advanceControl()
    }

    // Checks whether a test shot can be sent now. It sends nothing.
    internal fun prepareTestShot(program: Result<Y1Program>): TestShotOutcome {
        if (state.connected == null) return TestShotOutcome.Disconnected
        val built = program.getOrElse { return TestShotOutcome.Invalid(it.message ?: "Check the shot settings.") }
        if (!built.testShot || built.entries.singleOrNull()?.count != 1)
            return TestShotOutcome.Invalid("Choose one shot to test.")
        controlLimit(built)?.let { return TestShotOutcome.Busy(it) }
        if (state.noBall) return TestShotOutcome.Busy("Y1 reports no ball detected.")
        if (!control.permits(Y1Command.TestShot, state.feedReport.state, state.noBall)) {
            return TestShotOutcome.Busy("Wait until the Y1 is idle.")
        }
        return TestShotOutcome.Prepared(built)
    }

    internal var testShotError by mutableStateOf<String?>(null)
        private set

    internal fun takeTestShotError() = testShotError.also { testShotError = null }

    internal fun sendTestShot(program: Y1Program) {
        if (!program.testShot || program.entries.singleOrNull()?.count != 1 || modelLimit(program) != null ||
            !control.permits(Y1Command.TestShot, state.feedReport.state, state.noBall)) return
        control = control.copy(pending = Y1Command.TestShot, program = program, y1Count = null)
        advanceControl()
    }

    internal fun playback(command: Y1Command, program: Y1Program? = null) {
        when (command) {
            Y1Command.Pause -> request(command)
            Y1Command.Play, Y1Command.Exit -> if (playTapReady && control.program == program) request(command)
            else -> return
        }
    }

    internal var playTapReady by mutableStateOf(true)
        private set
    private val allowPlayTap = Runnable { playTapReady = true }

    // A double tap on Apply or Pause must not become a new Play when the Y1 replies quickly.
    private fun deferNextPlayTap() {
        playTapReady = false
        handler.removeCallbacks(allowPlayTap)
        handler.postDelayed(allowPlayTap, android.view.ViewConfiguration.getDoubleTapTimeout().toLong())
    }

    internal fun leaveSession() {
        // A paused machine needs at most one recovery Pause if it starts feeding during Exit.
        leavePauses = if (state.feedReport.state == FeedState.Paused || control.pending == Y1Command.Pause && control.sent) 1 else 0
        control = control.copy(leaving = true)
        advanceControl()
    }

    internal fun finishLeaving() {
        control = control.copy(leaving = false, y1Count = null, lastBallAt = null, canRetryPause = false, retryingPause = false)
    }

    private fun request(command: Y1Command) {
        if (!control.permits(command, state.feedReport.state, state.noBall)) return
        if (command == Y1Command.Pause) deferNextPlayTap()
        control = control.begin(command, state.feedReport.state, state.noBall)
        advanceControl()
    }

    fun dismissNoBall() {
        if (!state.noBall) return
        if (!control.available) { state = state.copy(noBall = false); return }
        if (control.permits(Y1Command.Acknowledge, state.feedReport.state, state.noBall)) {
            request(Y1Command.Acknowledge)
        } else {
            staleAlert = true
            state = state.copy(noBall = false)
        }
    }

    private fun advanceControl() {
        val g = gatt ?: return
        if (polling || state.connected == null) return
        val feed = state.feedReport.state
        // A false Paused can be followed by Active while Exit is in flight. Both writes use FFF1,
        // so we must receive the Exit write response before attempting another Pause.
        if (control.pending == Y1Command.Exit && control.acknowledged && feed == FeedState.Active) {
            clearReadTimeout()
            val leaving = control.leaving
            control = control.stopUnconfirmed().copy(lastBallAt = SystemClock.elapsedRealtime())
            if (!leaving) return
            control = control.copy(leaving = true)
        }
        if (control.canRetryPause) control = control.retryPauseIfNeeded(feed)
        if (control.pending == null) {
            clearReadTimeout()
            clearWriteDelay()
            if (control.idleCheckAt != null) {
                schedulePoll(g)
                return
            }
            if (!control.leaving) {
                if (staleAlert && control.available) control = control.copy(pending = Y1Command.Acknowledge)
                else return
            } else {
                if (feed == FeedState.Idle && !control.configured) return
                val next = control.stopCommand(feed)
                if (next == null || !control.available) {
                    control = control.stopUnconfirmed()
                    return
                }
                control = control.begin(next, feed, state.noBall)
            }
        }
        val command = control.pending ?: return
        if (control.sent) return
        if (command == Y1Command.Pause && control.leaving && leavePauses >= 2) {
            control = control.stopUnconfirmed()
            return
        }
        val beforeCommand = control.beforeWrite()
        val alert = if (command == Y1Command.Acknowledge) state.noBall || staleAlert else state.noBall
        if (!beforeCommand.permits(command, state.feedReport.state, alert)) {
            clearWriteDelay()
            if (command.isTest) testShotError = "Test shot cancelled. Check the Y1 and try again."
            control = beforeCommand
            advanceControl()
            return
        }
        val now = SystemClock.elapsedRealtime()
        val delay = control.writeDelayMs(now, delayStartedAt ?: now)
        if (delay > 0L) {
            if (delayStartedAt == null) delayStartedAt = now
            scheduleWriteDelay(g, delay)
            return
        }
        clearWriteDelay()
        if (command == Y1Command.Apply || command.isTest) {
            val program = control.program
            if (program == null || program.model != state.model || program.testShot != command.isTest ||
                (command.isTest && program.entries.singleOrNull()?.count != 1)) {
                fail(command.failure, "${command.name} built for ${program?.model} refused on ${state.model}")
                return
            }
        }
        val characteristic = g.getService(btUuid("fff0"))?.getCharacteristic(btUuid(command.channel))
        val payload = command.payload(control.program)
        val at = SystemClock.elapsedRealtimeNanos()
        val started = characteristic != null && runCatching {
            g.writeCharacteristic(characteristic, payload, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        }.getOrNull() == BluetoothStatusCodes.SUCCESS
        if (!started) { fail(command.failure, "could not send ${command.name}"); return }
        control = control.copy(sent = true)
        if (command == Y1Command.Pause && control.leaving) leavePauses++
        trace("write ${command.name} ${command.channel} ${payload.hex()}")
        events?.invoke(Y1Event.Wrote(at, command, payload))
        armTimeout(g, command.failure, "${command.name} not confirmed")
    }

    private fun schedulePoll(g: BluetoothGatt) {
        pollTimer?.let(handler::removeCallbacks)
        val task = Runnable { if (gatt === g) poll(g) }
        pollTimer = task
        handler.postDelayed(task, control.pollDelayMs(SystemClock.elapsedRealtime()))
    }

    // The last state that could be read still stands, so a feeding machine keeps its Pause button.
    private fun unreadable(what: String) {
        trace("unreadable status, $what, keeping ${state.feedReport.state}")
        control = control.onUnreadable()
        advanceControl()
    }

    // The Y1 only reports changes, so a paused or idle one would not repeat a status that could not be read.
    private fun askForStatus(g: BluetoothGatt) {
        receivedStatus = false
        val status = g.getService(btUuid("fff0"))?.getCharacteristic(btUuid("fff2"))
        if (status == null || !runCatching { g.readCharacteristic(status) }.getOrDefault(false)) {
            if (control.idleCheckAt != null) control = control.onUnreadable().stopUnconfirmed()
            schedulePoll(g)
            return
        }
        polling = true
        if (!control.sent) armTimeout(g, LostTrack, "status read timed out")
    }

    private fun poll(g: BluetoothGatt) {
        if (polling) return
        if (control.needsStatusRead(askedAgain)) { askForStatus(g); return }
        if (control.pending != null) { schedulePoll(g); return }
        askedAgain = false
        val battery = g.getService(btUuid("180f"))?.getCharacteristic(btUuid("2a19"))
        if (battery == null) {
            if (!state.batteryMissing)
                state = state.copy(batteryPercent = null, batteryMissing = true, message = "Battery reading unavailable.")
            schedulePoll(g)
            return
        }
        if (!runCatching { g.readCharacteristic(battery) }.getOrDefault(false)) {
            state = state.copy(batteryPercent = null, message = "Battery read interrupted. Retrying…")
            schedulePoll(g)
            return
        }
        polling = true
        armTimeout(g, "Battery read timed out. Reconnect to refresh.")
    }
    private fun armTimeout(g: BluetoothGatt, message: String, detail: String? = null) {
        clearReadTimeout()
        val deadline = Runnable {
            if (gatt !== g) return@Runnable
            if (control.acknowledged && (control.pending == Y1Command.Pause || control.pending == Y1Command.Exit)) {
                trace("stop status timed out after write response")
                control = control.stopUnconfirmed()
                // Commands wait for a status read, so it needs its own deadline once the command's is gone.
                if (polling) armTimeout(g, LostTrack, "status read timed out")
                advanceControl()
            } else fail(if (control.pending != null && control.statusUnclear) LostTrack else message, detail)
        }
        readTimeout = deadline
        handler.postDelayed(deadline, 12000)
    }
    private fun clearConnectTimeout() {
        connectTimeout?.let(handler::removeCallbacks)
        connectTimeout = null
    }
    private fun clearReadTimeout() {
        readTimeout?.let(handler::removeCallbacks)
        readTimeout = null
    }
    private fun scheduleWriteDelay(g: BluetoothGatt, delayMs: Long) {
        writeDelay?.let(handler::removeCallbacks)
        val task = Runnable {
            writeDelay = null
            if (gatt === g) advanceControl()
        }
        writeDelay = task
        handler.postDelayed(task, delayMs)
    }
    private fun clearWriteDelay() {
        delayStartedAt = null
        writeDelay?.let(handler::removeCallbacks)
        writeDelay = null
    }
    private fun fail(message: String, detail: String? = null) {
        detail?.let { Log.w(LogTag, it) }
        trace("fail \"$message\"${detail?.let { " ($it)" }.orEmpty()}")
        val stopping = control.leaving || control.pending == Y1Command.Pause || control.pending == Y1Command.Exit
        val silent = silentConnect
        disconnect()
        if (!silent) state = state.copy(message = if (stopping) StopWarning else message)
    }
    fun disconnect() {
        stopSearch()
        clearConnectTimeout()
        clearReadTimeout()
        clearWriteDelay()
        pollTimer?.let(handler::removeCallbacks)
        pollTimer = null
        silentConnect = false
        receivedStatus = false
        polling = false
        askedAgain = false
        staleAlert = false
        if (control.pending?.isTest == true) testShotError = "Test shot unconfirmed. Check the Y1 before trying again."
        control = ControlState()
        val old = gatt
        gatt = null
        runCatching { old?.disconnect() }
        runCatching { old?.close() }
        state = state.copy(connected = null, connectedAddress = null, pending = null, nearby = emptyList(), message = null,
            feedReport = state.feedReport.update(FeedState.Unknown, SystemClock.elapsedRealtime()),
            batteryPercent = null, batteryMissing = false, noBall = false, firmware = null, mtu = 23, model = null)
    }
    override fun onCleared() {
        disconnect()
        handler.removeCallbacksAndMessages(null)
        app.unregisterReceiver(receiver)
    }
}

internal const val StopWarning = "Stop unconfirmed. The machine may still be feeding."

private const val LogTag = "Y1Connection"

private const val SetupFailed = "Couldn't connect to the Y1. Try again."

private const val LostTrack = "Lost track of the Y1. Check it before reconnecting."

private val Y1Command.failure get() = when (this) {
    Y1Command.Apply -> "Couldn't load the drill. Check the Y1 before reconnecting."
    Y1Command.TestShot, Y1Command.TestPlay -> "Couldn't send the test shot. Check the Y1 before reconnecting."
    Y1Command.Play -> "The Y1 didn't start. Check it before reconnecting."
    Y1Command.Pause -> "The Y1 didn't pause. Check it before reconnecting."
    Y1Command.Exit -> "The Y1 didn't stop. Check it before reconnecting."
    Y1Command.Acknowledge -> "Couldn't clear the Y1's alert. Check it before reconnecting."
}
