package y1.advanced.app.navigation

import android.app.Application
import android.bluetooth.*
import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowBluetoothGatt
import y1.advanced.app.data.ActiveSession
import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.data.Welcome
import y1.advanced.app.machine.*
import y1.advanced.app.ui.theme.AdvancedTheme
import java.util.UUID
import java.util.concurrent.TimeUnit

@Implements(BluetoothGatt::class)
class RecoveryGatt : ShadowBluetoothGatt() {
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
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi", shadows = [RecoveryGatt::class])
class ActiveSessionRecoveryTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val device = NearbyY1("00:00:00:00:51:02", "NESP-5102")
    private val drill = Drill("Drop Left Side", id = "d-drop", steps = listOf(Step(13, count = 5)),
        bagPosition = BagPosition.PICKLEBALL_BASELINE)
    private val commands = mutableListOf<Y1Command>()
    private lateinit var app: Application
    private lateinit var adapter: BluetoothAdapter
    private lateinit var store: AdvancedStore
    private lateinit var connection: Y1Connection

    private val looper get() = shadowOf(Looper.getMainLooper())
    private fun uuid(id: String) = UUID.fromString("0000$id-0000-1000-8000-00805f9b34fb")
    private fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun latestGatt(): BluetoothGatt =
        shadowOf(adapter.getRemoteDevice(device.address)).bluetoothGatts.last()

    private fun completeHandshake(model: String, initialStatus: String) {
        val gatt = latestGatt()
        val radio = shadowOf(gatt) as RecoveryGatt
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
        fun read(id: String, data: ByteArray) {
            val characteristic = radio.reads.removeFirst()
            assertEquals(uuid(id), characteristic.uuid)
            radio.gattCallback.onCharacteristicRead(gatt, characteristic, data, BluetoothGatt.GATT_SUCCESS)
            looper.idle()
        }
        read("2a24", model.toByteArray())
        read("2a26", "1.2.11".toByteArray())
        read("fff2", bytes(initialStatus))
        read("fff3", byteArrayOf())
        read("2a19", byteArrayOf(76))
    }

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("advanced", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("last_y1", Context.MODE_PRIVATE).edit().clear().commit()
        shadowOf(app).grantPermissions(*nearbyPermissions)
        adapter = app.getSystemService(BluetoothManager::class.java).adapter
        shadowOf(adapter).setState(BluetoothAdapter.STATE_ON)
        store = AdvancedStore(app).apply {
            chooseSport(Sport.Pickleball)
            save(drill)
            select(drill.id)
            setWarningEnabled(true)
            markMachineSeen(device.name)
            markStepSwipeHintSeen()
            markCollectionTipSeen()
            advanceWelcome(Welcome.Done)
        }
        connection = Y1Connection(app).apply {
            events = { if (it is Y1Event.Wrote) commands.add(it.command) }
        }
    }

    @After fun tearDown() { connection.disconnect() }

    private fun mountApp(restore: StateRestorationTester? = null) {
        val content: @Composable () -> Unit = {
            key(boot.intValue) {
                AdvancedTheme("Light", store.sport) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        AdvancedApp(rule.activity, store, connection) {}
                    }
                }
            }
        }
        if (restore == null) rule.setContent(content) else restore.setContent(content)
    }

    private fun savedSession(sport: Sport = Sport.Pickleball, updatedAt: Long = System.currentTimeMillis()) =
        ActiveSession(
            sport = sport,
            machineAddress = device.address,
            machineName = device.name,
            drillId = drill.id,
            updatedAt = updatedAt
        )

    @Test fun autoReconnectJumpsStraightIntoActiveSessionWithoutWarningOrApply() {
        store.rememberActiveSession(savedSession())
        mountApp()
        rule.waitForIdle()
        // Silent connect does not mark Connect as pending.
        assertNull(connection.state.pending)
        assertEquals(1, shadowOf(adapter.getRemoteDevice(device.address)).bluetoothGatts.size)

        completeHandshake("Y1PB", "1801280130043804")
        rule.waitForIdle()

        rule.onNodeWithContentDescription("Pause Y1").assertIsDisplayed().assertIsEnabled()
        rule.onNodeWithText("Danger").assertDoesNotExist()
        assertTrue(commands.isEmpty())
    }

    @Test fun autoReconnectJumpsIntoPausedSessionAndShowsRestartGuidance() {
        store.rememberActiveSession(savedSession())
        mountApp()
        rule.waitForIdle()

        completeHandshake("Y1PB", "1802280130043804")
        looper.idleFor(400, TimeUnit.MILLISECONDS)
        rule.waitForIdle()

        rule.onNodeWithContentDescription("Play Y1").assertIsDisplayed().assertIsEnabled()
        rule.onNodeWithText("Tap Play to start the selected drill from the beginning.").assertIsDisplayed()
        assertTrue(commands.isEmpty())
    }

    @Test fun autoReconnectClearsSavedSessionAndStaysOnHomeWhenMachineIsIdle() {
        store.rememberActiveSession(savedSession())
        mountApp()
        rule.waitForIdle()

        completeHandshake("Y1PB", "1803")
        rule.waitForIdle()

        assertNull(store.activeSession)
        rule.onNodeWithText("Start drill").assertIsDisplayed()
        rule.onNodeWithContentDescription("Pause Y1").assertDoesNotExist()
    }

    @Test fun silentAutoReconnectTimeoutFailsQuietlyAndManualReconnectStillRecovers() {
        store.rememberActiveSession(savedSession())
        mountApp()
        rule.waitForIdle()

        // Machine is off: silent auto-reconnect times out after 5 s with no error shown.
        looper.idleFor(5100, TimeUnit.MILLISECONDS)
        rule.waitForIdle()
        assertNull(connection.state.connected)
        assertNull(connection.state.message)
        assertNotNull(store.activeSession)
        rule.onNodeWithText("Start drill").assertIsDisplayed()

        // User later connects manually while the machine is still feeding.
        connection.connect(device)
        completeHandshake("Y1PB", "1801280130053805")
        rule.waitForIdle()

        rule.onNodeWithContentDescription("Pause Y1").assertIsDisplayed().assertIsEnabled()
        assertTrue(commands.isEmpty())
    }

    @Test fun expiredActiveSessionClearsItselfWithoutAutoReconnecting() {
        store.rememberActiveSession(savedSession(updatedAt = System.currentTimeMillis() - 31 * 60_000L))
        mountApp()
        rule.waitForIdle()

        assertNull(store.activeSession)
        assertTrue(shadowOf(adapter.getRemoteDevice(device.address)).bluetoothGatts.isEmpty())
    }

    @Test fun aSessionOfHalfAnHourAgoStillReconnects() {
        store.rememberActiveSession(savedSession(updatedAt = System.currentTimeMillis() - 29 * 60_000L))
        mountApp()
        rule.waitForIdle()

        assertNotNull(store.activeSession)
        assertEquals(1, shadowOf(adapter.getRemoteDevice(device.address)).bluetoothGatts.size)
    }

    @Test fun manualSearchCancelsInFlightSilentConnect() {
        connection.connectSilently(device)
        assertNull(connection.state.pending)
        assertEquals(1, shadowOf(adapter.getRemoteDevice(device.address)).bluetoothGatts.size)

        connection.search()
        assertTrue(connection.state.scanning)
    }

    @Test fun recoverySwitchesBackToSavedSportWithoutMismatchDialog() {
        store.rememberActiveSession(savedSession(sport = Sport.Pickleball))
        store.chooseSport(Sport.Tennis)
        mountApp()
        rule.waitForIdle()

        completeHandshake("Y1PB", "1801280130043804")
        rule.waitForIdle()

        assertEquals(Sport.Pickleball, store.sport)
        rule.onNodeWithText("This is a Y1PB").assertDoesNotExist()
        rule.onNodeWithContentDescription("Pause Y1").assertIsDisplayed()
    }

    /** Opens a saved drill of two shots in the editor and takes out the first one, without saving. */
    private fun editWithoutSaving(): Drill {
        val rally = Drill("My rally", id = "d-rally", steps = listOf(Step(13, count = 5), Step(8, count = 2)),
            bagPosition = store.sport.newDrillBag)
        store.save(rally)
        mountApp()
        // The preview in the drill's card never stops moving, so the clock has to be moved by hand.
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("My Drills").performClick()
        settle()
        rule.onNodeWithText("My rally").performClick()
        settle()
        rule.onNodeWithText("Edit").performClick()
        settle()
        rule.onNodeWithContentDescription("Edit shot 2, target 8").assertExists()
        rule.onNodeWithContentDescription("Edit shot 1, target 13").performClick()
        settle()
        rule.onNodeWithContentDescription("Remove shot").performClick()
        settle()
        rule.onNodeWithContentDescription("Edit shot 1, target 8").assertExists()
        return rally
    }

    private fun settle() {
        repeat(3) {
            rule.mainClock.advanceTimeBy(400)
            looper.idle()
        }
    }

    private fun goBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    @Test fun recoveryKeepsUnsavedEditsInTheEditorUnderTheSession() {
        store.rememberActiveSession(savedSession())
        val rally = editWithoutSaving()

        completeHandshake("Y1PB", "1801280130043804")
        settle()
        rule.onNodeWithContentDescription("Pause Y1").assertIsDisplayed().assertIsEnabled()

        connection.disconnect()
        settle()
        goBack()
        rule.onNodeWithContentDescription("Edit shot 1, target 8").assertIsDisplayed()
        rule.onNodeWithContentDescription("Edit shot 2", substring = true).assertDoesNotExist()
        assertEquals(rally.steps, store.drills.first { it.id == rally.id }.steps)
    }

    @Test fun recoveryClosesAnEditorOfAnotherSport() {
        store.rememberActiveSession(savedSession(sport = Sport.Pickleball))
        store.chooseSport(Sport.Tennis)
        editWithoutSaving()

        completeHandshake("Y1PB", "1801280130043804")
        settle()
        assertEquals(Sport.Pickleball, store.sport)
        rule.onNodeWithContentDescription("Pause Y1").assertIsDisplayed()

        connection.disconnect()
        settle()
        goBack()
        rule.onNodeWithText("Start drill").assertIsDisplayed()
    }

    private fun feedStatus(hex: String) {
        val g = latestGatt()
        val r = shadowOf(g) as RecoveryGatt
        val status = g.getService(uuid("fff0")).getCharacteristic(uuid("fff2"))
        r.gattCallback.onCharacteristicChanged(g, status, bytes(hex))
        looper.idle()
        rule.waitForIdle()
    }

    private fun readIdle() {
        looper.idleFor(1100, TimeUnit.MILLISECONDS)
        val g = latestGatt()
        val r = shadowOf(g) as RecoveryGatt
        val c = r.reads.removeFirst()
        assertEquals(uuid("fff2"), c.uuid)
        r.gattCallback.onCharacteristicRead(g, c, bytes("1803"), BluetoothGatt.GATT_SUCCESS)
        looper.idle()
        rule.waitForIdle()
    }

    private val boot = mutableIntStateOf(0)

    private fun startLiveDrill() {
        mountApp()
        rule.waitForIdle()
        connection.connect(device)
        completeHandshake("Y1PB", "1803")
        rule.waitForIdle()
        rule.onNodeWithText("Start drill").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Continue").performClick()
        rule.waitForIdle()
        looper.idleFor(400, TimeUnit.MILLISECONDS)
    }

    private fun reopenWithMachinePaused() {
        rule.runOnIdle {
            connection.disconnect()
            connection = Y1Connection(app).apply { events = { if (it is Y1Event.Wrote) commands.add(it.command) } }
            store = AdvancedStore(app)
            boot.intValue++
        }
        rule.waitForIdle()
        completeHandshake("Y1PB", "1802280130023802")
        looper.idleFor(400, TimeUnit.MILLISECONDS)
        rule.waitForIdle()
    }

    private fun replayAfterReopening(withLimit: Boolean) {
        startLiveDrill()
        if (withLimit) rule.onNodeWithContentDescription("Increase ball limit").performClick()
        rule.onNodeWithContentDescription("Play Y1").performClick()
        rule.waitForIdle()
        feedStatus("18012801")
        feedStatus("1801280130013801")
        feedStatus("1801280130023802")
        rule.onNodeWithContentDescription("Y1 count 2,", substring = true).assertExists()
        val before = commands.toList()
        reopenWithMachinePaused()
        assertEquals(before, commands)
        rule.onNodeWithContentDescription("Play Y1").assertIsEnabled().performClick()
        rule.waitForIdle()
        feedStatus("1803")
        readIdle()
        looper.idleFor(400, TimeUnit.MILLISECONDS)
        rule.waitForIdle()
        assertEquals(Y1Command.Play, commands.last())
        feedStatus("18012801")
        feedStatus("1801280130013801")
    }

    @Test fun reopenedLimitPausesAfterOnlyTheRemainingBalls() {
        replayAfterReopening(withLimit = true)
        rule.onNodeWithContentDescription("Y1 count 3, ball limit 5").assertExists()
        feedStatus("1801280130023802")
        assertEquals(Y1Command.Play, commands.last())
        feedStatus("1801280130033803")
        looper.idleFor(1100, TimeUnit.MILLISECONDS)
        rule.waitForIdle()
        assertEquals(Y1Command.Pause, commands.last())
    }

    @Test fun reopenedSoloCreditsEachBallOnce() {
        replayAfterReopening(withLimit = false)
        for (i in 2..5) feedStatus("18012801300${i}380${i}")
        looper.idleFor(1100, TimeUnit.MILLISECONDS)
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Pause Y1").performClick()
        looper.idleFor(1100, TimeUnit.MILLISECONDS)
        feedStatus("1802280130053805")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        assertEquals(Y1Command.Exit, commands.last())
        feedStatus("1803")
        readIdle()
        assertEquals(7, store.history.single().balls)
    }

    @Test fun reopenedQuickEditStillOffersSaveOnExit() {
        startLiveDrill()
        rule.onNodeWithContentDescription("Target 13, 5 balls").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Increase Count").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Done").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Target 13, 6 balls").assertExists()
        rule.onNodeWithContentDescription("Play Y1").performClick()
        rule.waitForIdle()
        feedStatus("1803")
        looper.idleFor(400, TimeUnit.MILLISECONDS)
        rule.waitForIdle()
        assertEquals(Y1Command.Play, commands.last())
        feedStatus("18012801")
        feedStatus("1801280130013801")
        feedStatus("1801280130023802")
        assertEquals(6, store.activeSession!!.progress!!.edited!!.steps.single().count)
        reopenWithMachinePaused()
        rule.onNodeWithContentDescription("Target 13, 6 balls").assertExists()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        assertEquals(Y1Command.Exit, commands.last())
        feedStatus("1803")
        readIdle()
        rule.onNodeWithText("Save changes?").assertExists()
        assertEquals(5, store.drills.single().steps.single().count)
        rule.onNodeWithText("Overwrite drill").performClick()
        rule.waitForIdle()
        assertEquals(6, store.drills.single().steps.single().count)
        assertEquals(2, store.history.single().balls)
    }

    @Test fun oldLiveRouteStaysOnHomeUntilTheNewLinkIsConfirmed() {
        store.rememberActiveSession(savedSession())
        val restore = StateRestorationTester(rule)
        mountApp(restore)
        rule.waitForIdle()
        completeHandshake("Y1PB", "1801280130023802")
        rule.onNodeWithContentDescription("Pause Y1").assertIsEnabled()
        restore.emulateSavedInstanceStateRestore()
        rule.onNodeWithContentDescription("Pause Y1").assertIsEnabled()
        val previous = connection
        connection = Y1Connection(app)
        store = AdvancedStore(app)
        restore.emulateSavedInstanceStateRestore()
        previous.disconnect()
        rule.waitForIdle()
        rule.onNodeWithText("Start drill").assertIsDisplayed()
        rule.onNodeWithContentDescription("Reconnect").assertDoesNotExist()
        looper.idleFor(5100, TimeUnit.MILLISECONDS)
        rule.onNodeWithText("Start drill").assertIsDisplayed()
        assertNotNull(store.activeSession)
        assertEquals(2, shadowOf(adapter.getRemoteDevice(device.address)).bluetoothGatts.size)
    }

    @Test fun aDifferentMachineWithTheSameNameDoesNotOpenTheSavedSession() {
        store.rememberActiveSession(savedSession().copy(machineAddress = "00:00:00:00:01:02"))
        mountApp()
        rule.waitForIdle()
        looper.idleFor(5100, TimeUnit.MILLISECONDS)
        connection.connect(device)
        completeHandshake("Y1PB", "1802280130043804")
        rule.waitForIdle()
        rule.onNodeWithText("Start drill").assertIsDisplayed()
        assertEquals("00:00:00:00:01:02", store.activeSession?.machineAddress)
    }
}
