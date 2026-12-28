package y1.advanced.app.ui.session

import android.app.Application
import android.bluetooth.*
import android.os.Looper
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowBluetoothGatt
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Step
import y1.advanced.app.machine.*
import y1.advanced.app.ui.theme.AdvancedTheme
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Robolectric acknowledges writes. The tests control when reads and notifications arrive. */
@Implements(BluetoothGatt::class)
class SessionGatt : ShadowBluetoothGatt() {
    val reads = ArrayDeque<BluetoothGattCharacteristic>()

    @Implementation
    fun readCharacteristic(characteristic: BluetoothGattCharacteristic): Boolean {
        reads.addLast(characteristic)
        return true
    }

    @Implementation
    fun writeDescriptor(descriptor: BluetoothGattDescriptor, value: ByteArray): Int =
        if (writeDescriptor(descriptor)) BluetoothStatusCodes.SUCCESS else BluetoothStatusCodes.ERROR_UNKNOWN
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", shadows = [SessionGatt::class])
class SessionRecoveryTest {
    @get:Rule val compose = createComposeRule()

    private val drill = Drill("Drop Left Side", steps = listOf(Step(13, count = 5)), bagPosition = BagPosition.PICKLEBALL_BASELINE)
    private val device = NearbyY1("00:00:00:00:51:02", "NESP-5102")
    private val commands = mutableListOf<Y1Command>()
    private var navigated = false
    private lateinit var link: Y1Connection
    private lateinit var gatt: BluetoothGatt
    private val radio get() = shadowOf(gatt) as SessionGatt
    private val looper get() = shadowOf(Looper.getMainLooper())
    private fun advance(ms: Long) = looper.idleFor(ms, TimeUnit.MILLISECONDS)
    private fun uuid(id: String) = UUID.fromString("0000$id-0000-1000-8000-00805f9b34fb")
    private fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun read(id: String, data: ByteArray) {
        val characteristic = radio.reads.removeFirst()
        assertEquals(uuid(id), characteristic.uuid)
        radio.gattCallback.onCharacteristicRead(gatt, characteristic, data, BluetoothGatt.GATT_SUCCESS)
        looper.idle()
    }

    private fun notify(id: String, hex: String) {
        val characteristic = gatt.getService(uuid("fff0")).getCharacteristic(uuid(id))
        radio.gattCallback.onCharacteristicChanged(gatt, characteristic, bytes(hex))
        looper.idle()
    }

    private fun status(data: String) = notify("fff2", data)
    private fun pause() = compose.onNodeWithContentDescription("Pause Y1")

    private fun connect(initial: String) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        shadowOf(adapter).setState(BluetoothAdapter.STATE_ON)
        link.connect(device)
        gatt = shadowOf(adapter.getRemoteDevice(device.address)).bluetoothGatts.last()
        fun service(id: String, vararg ids: String) {
            val service = BluetoothGattService(uuid(id), BluetoothGattService.SERVICE_TYPE_PRIMARY)
            for (name in ids) {
                val characteristic = BluetoothGattCharacteristic(uuid(name),
                    BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_WRITE,
                    BluetoothGattCharacteristic.PERMISSION_READ or BluetoothGattCharacteristic.PERMISSION_WRITE)
                if (name == "fff2" || name == "fff3") {
                    characteristic.addDescriptor(BluetoothGattDescriptor(uuid("2902"), BluetoothGattDescriptor.PERMISSION_WRITE))
                    radio.allowCharacteristicNotification(characteristic)
                }
                service.addCharacteristic(characteristic)
            }
            radio.addDiscoverableService(service)
        }
        service("180a", "2a24", "2a26")
        service("fff0", "fff1", "fff2", "fff3", "fff5")
        service("180f", "2a19")
        radio.notifyConnection(device.address)
        looper.idle()
        read("2a24", "Y1PB".toByteArray())
        read("2a26", "1.2.11".toByteArray())
        read("fff2", bytes(initial))
        read("fff3", byteArrayOf())
        read("2a19", byteArrayOf(76))
    }

    @Before fun start() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(*nearbyPermissions)
        link = Y1Connection(app)
        link.events = { if (it is Y1Event.Wrote) commands.add(it.command) }
        connect("1803")
        val plan = prepareTraining(drill, null, 0L)
        val model = plan.sessionModel(SavedStateHandle(), null) { 0L }
        link.apply(plan.program.getOrThrow())
        advance(400)
        link.playback(Y1Command.Play, plan.program.getOrThrow())
        looper.idle()
        compose.setContent {
            AdvancedTheme {
                TrainingSession(model, drill, null, link, back = { navigated = true }, switchMode = null,
                    compiled = plan.program, changeBallLimit = {})
            }
        }
    }

    private fun feedEight() {
        status("18012801")
        for (i in 1..8) status("18012801300${i}380${(i - 1) % 5 + 1}")
        pause().assertIsEnabled()
        compose.onNodeWithText("8").assertIsDisplayed()
    }

    @After fun cleanup() { link.disconnect() }

    @Test fun ordinaryPauseResumesWithoutReloadingTheDrill() {
        feedEight()
        pause().performClick()
        advance(1100)
        status("1802280130083803")
        advance(400)
        compose.onNodeWithContentDescription("Resume Y1").assertIsEnabled().performClick()
        looper.idle()
        assertEquals(listOf(Y1Command.Apply, Y1Command.Play, Y1Command.Pause, Y1Command.Play), commands)
        status("1801280130083803")
        compose.onNodeWithText("8").assertIsDisplayed()
        pause().assertIsEnabled()
    }

    @Test fun alertIdleActiveKeepsPauseAndOnePlayTapReloadsTheSelectedDrill() {
        feedEight()
        notify("fff3", "1801")
        status("1803")
        link.dismissNoBall()
        looper.idle()
        notify("fff3", "")
        advance(400)
        status("1801280130093804")
        compose.onNodeWithText("Ball counting and the automatic ball limit are off.", substring = true).assertExists()
        compose.onNodeWithText("disconnected", substring = true).assertDoesNotExist()
        pause().assertIsEnabled().performClick()
        advance(1100)
        assertEquals(Y1Command.Pause, commands.last())
        status("1802280130093804")
        advance(400)
        compose.onNodeWithText("Tap Play to start the selected drill from the beginning.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play Y1").assertIsEnabled().performClick()
        looper.idle()
        assertEquals(Y1Command.Exit, commands.last())
        status("1803")
        advance(1100)
        assertEquals(Y1Command.Exit, commands.last())
        read("fff2", bytes("1803"))
        compose.waitForIdle()
        advance(400)
        compose.waitForIdle()
        assertEquals(listOf(Y1Command.Exit, Y1Command.Apply, Y1Command.Play), commands.takeLast(3))
        assertEquals(prepareTraining(drill, null, 0L).program.getOrThrow(), link.control.program)
        status("18012801")
        pause().assertIsEnabled()
    }

    @Test fun onlyAnActualReconnectShowsTheDisconnectWarning() {
        feedEight()
        link.disconnect()
        compose.onNodeWithContentDescription("Reconnect").assertIsDisplayed()
        connect("1801280130093804")
        compose.onNodeWithText("disconnected during this session", substring = true).assertExists()
        pause().assertIsEnabled()
    }

    private fun playAfterReconnect() {
        link.disconnect()
        compose.waitForIdle()
        connect("1802280130083803")
        advance(400)
        compose.onNodeWithContentDescription("Play Y1").assertIsEnabled().performClick()
        looper.idle()
        assertEquals(Y1Command.Exit, commands.last())
        status("1803")
        compose.waitForIdle()
    }

    @Test fun backCancelsPlayWhileWaitingForTheMachineToStop() {
        playAfterReconnect()
        compose.onNodeWithContentDescription("Back").performClick()
        advance(1100)
        read("fff2", bytes("1803"))
        compose.waitForIdle()
        assertTrue(navigated)
        assertEquals(Y1Command.Exit, commands.last())
    }

    @Test fun failedStopCheckRequiresANewPlayTapEvenAfterIdleArrives() {
        playAfterReconnect()
        advance(1100)
        read("fff2", byteArrayOf())
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Play Y1").assertIsNotEnabled()
        status("1803")
        compose.waitForIdle()
        advance(400)
        compose.onNodeWithContentDescription("Play Y1").assertIsEnabled().performClick()
        assertEquals(listOf(Y1Command.Exit, Y1Command.Apply), commands.takeLast(2))
        advance(400)
        compose.waitForIdle()
        assertEquals(listOf(Y1Command.Exit, Y1Command.Apply, Y1Command.Play), commands.takeLast(3))
    }

    @Test fun unexpectedFeedingCancelsPlayAndReturnsPause() {
        playAfterReconnect()
        advance(1100)
        read("fff2", bytes("1801280130093804"))
        pause().assertIsEnabled()
        status("1803")
        advance(1100)
        read("fff2", bytes("1803"))
        compose.waitForIdle()
        advance(400)
        assertEquals(Y1Command.Exit, commands.last())
    }

    @Test fun backRetriesPauseAfterTransientIdleAndWaitsForVerifiedIdle() {
        feedEight()
        compose.onNodeWithContentDescription("Back").performClick()
        advance(1100)
        assertTrue(link.control.acknowledged)
        status("1803")
        compose.waitForIdle()
        advance(400)
        assertFalse(navigated)
        status("1801280130093804")
        advance(1150)
        assertEquals(2, commands.count { it == Y1Command.Pause })
        status("1802280130093804")
        assertEquals(Y1Command.Exit, commands.last())
        status("1803")
        advance(1100)
        compose.waitForIdle()
        assertFalse(navigated)
        read("fff2", bytes("1803"))
        compose.waitForIdle()
        assertTrue(navigated)
    }

    @Test fun dismissingAnAlertPreservesTheRetryAfterFalsePaused() {
        feedEight()
        pause().performClick()
        advance(1100)
        status("1802280130083803")
        notify("fff3", "1801")
        link.dismissNoBall()
        looper.idle()
        notify("fff3", "")
        assertEquals(Y1Command.Acknowledge, commands.last())
        status("1801280130093804")
        advance(1200)
        assertEquals(2, commands.count { it == Y1Command.Pause })
    }

    @Test fun missingPlayAndPauseNotificationsAreRecoveredWithoutMoreWrites() {
        advance(5100)
        read("fff2", bytes("18012801"))
        pause().assertIsEnabled().performClick()
        advance(5100)
        read("fff2", bytes("18022801"))
        assertNull(link.control.pending)
        assertEquals(FeedState.Paused, link.state.feedReport.state)
        assertEquals(listOf(Y1Command.Apply, Y1Command.Play, Y1Command.Pause), commands)
    }

    @Test fun dismissingAnUntrackedAlertAcknowledgesItOnTheMachine() {
        link.disconnect()
        compose.waitForIdle()
        connect("1801280130043804")
        notify("fff3", "1801")
        status("1803")
        assertTrue(link.state.noBall)
        link.dismissNoBall()
        looper.idle()
        assertEquals(Y1Command.Acknowledge, commands.last())
        assertFalse(link.state.noBall)
    }

    @Test fun staleAlertReadWhileReconnectingToAnActiveMachineIsClearedSilently() {
        link.disconnect()
        compose.waitForIdle()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        link.connect(device)
        gatt = shadowOf(adapter.getRemoteDevice(device.address)).bluetoothGatts.last()
        fun service(id: String, vararg ids: String) {
            val service = BluetoothGattService(uuid(id), BluetoothGattService.SERVICE_TYPE_PRIMARY)
            for (name in ids) {
                val characteristic = BluetoothGattCharacteristic(uuid(name),
                    BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_WRITE,
                    BluetoothGattCharacteristic.PERMISSION_READ or BluetoothGattCharacteristic.PERMISSION_WRITE)
                if (name == "fff2" || name == "fff3") {
                    characteristic.addDescriptor(BluetoothGattDescriptor(uuid("2902"), BluetoothGattDescriptor.PERMISSION_WRITE))
                    radio.allowCharacteristicNotification(characteristic)
                }
                service.addCharacteristic(characteristic)
            }
            radio.addDiscoverableService(service)
        }
        service("180a", "2a24", "2a26")
        service("fff0", "fff1", "fff2", "fff3", "fff5")
        service("180f", "2a19")
        radio.notifyConnection(device.address)
        looper.idle()
        read("2a24", "Y1PB".toByteArray())
        read("2a26", "1.2.11".toByteArray())
        read("fff2", bytes("1801280130043804"))
        read("fff3", bytes("1801"))
        assertFalse(link.state.noBall)
        read("2a19", byteArrayOf(76))
        assertEquals(Y1Command.Acknowledge, commands.last())
        assertFalse(link.state.noBall)
    }
}
