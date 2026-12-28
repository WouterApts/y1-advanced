package y1.advanced.app.navigation

import y1.advanced.app.ui.components.AppAlertDialog
import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.data.Welcome
import y1.advanced.app.machine.FeedState
import y1.advanced.app.machine.Radio
import y1.advanced.app.machine.nearbyPermissions
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.library.DrillTypeSheet
import y1.advanced.app.ui.machine.CalibrationPrompt
import y1.advanced.app.ui.machine.ConnectionPanel
import y1.advanced.app.ui.machine.DangerWarning
import y1.advanced.app.ui.machine.MachineMismatchDialog
import y1.advanced.app.ui.machine.NoBallPanel
import y1.advanced.app.ui.settings.SupportSheet
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState

/** The connection, calibration and training prompts that can open over any screen. */
@Composable
internal fun AdvancedNavigation.AppDialogs(activity: ComponentActivity) {
    val link = connection.state
    val permissionDenied = rememberSaveable { mutableStateOf(false) }
    val machine = link.connected
    val calibration = store.predictionCalibration(machine, store.sport)
    SideEffect { ShotGeometry.calibration = calibration }
    var wasConnected by remember { mutableStateOf(machine != null) }
    var mismatchShown by rememberSaveable { mutableStateOf<String?>(null) }
    val mismatchKey = machine?.let { "$it ${link.model} ${store.sport}" }
    val feedState = link.feedReport.state
    val machineRunning = feedState == FeedState.Active || feedState == FeedState.Paused
    val willRecover = machine != null && machineRunning &&
        store.activeSession?.let { saved ->
            !saved.expired(System.currentTimeMillis()) && saved.matches(link.connectedAddress, machine) &&
                link.model?.let { saved.sport in it.sports } == true
        } == true
    LaunchedEffect(mismatchKey, dialog, willRecover) {
        if (willRecover) return@LaunchedEffect
        val found = mismatch() ?: return@LaunchedEffect
        if (mismatchShown == mismatchKey) return@LaunchedEffect
        if (dialog == null || dialog is AppDialog.Connect || dialog is AppDialog.Calibrate) {
            mismatchShown = mismatchKey
            dialog = found
        }
    }
    LaunchedEffect(machine) {
        if (machine == null) mismatchShown = null
        if (machine != null && !wasConnected && !machineRunning && machine !in store.seenMachines && ShotGeometry.modelled(store.sport) &&
            mismatch() == null && store.predictionCalibration(machine, store.sport) == null) {
            when (dialog) {
                is AppDialog.Connect -> dialog = AppDialog.Connect(machine)
                null -> dialog = AppDialog.Calibrate(machine)
                else -> Unit
            }
        }
        wasConnected = machine != null
    }
    if (link.noBall && machine != null) NoBallPanel(connection::dismissNoBall)
    LaunchedEffect(connection.testShotError, dialog) {
        if (dialog == null) connection.takeTestShotError()?.let { dialog = AppDialog.TestShot(it) }
    }
    val entry by nav.currentBackStackEntryAsState()
    val canAskForSupport = entry?.destination?.hasRoute<Route.Home>() == true &&
        store.welcome == Welcome.Done && store.outing == null && !link.noBall &&
        dialog == null && store.supportPromptPending
    LaunchedEffect(canAskForSupport) {
        if (canAskForSupport && dialog == null) {
            store.markSupportPromptShown()
            dialog = AppDialog.Support
        }
    }
    val dismiss = { dialog = null }
    when (val panel = dialog) {
        null -> Unit
        AppDialog.ConfirmEnd, is AppDialog.ReplaceOuting -> {
            val outing = store.outing
            val current = outing?.let { store.training(it.trainingId) }
            if (outing == null || current == null) LaunchedEffect(panel) { dismiss() }
            else {
                val items = store.itemsOf(current)
                val played = items.count { it.entry.id in outing.played }
                val replace = panel as? AppDialog.ReplaceOuting
                AppAlertDialog(onDismissRequest = dismiss,
                    title = { Text(if (replace != null) "End ${current.name}?" else "End training?") },
                    text = { Text("$played of ${items.size} drills played") },
                    confirmButton = {
                        TextButton({
                            dismiss()
                            if (replace == null) finishOuting() else {
                                store.endOuting(System.currentTimeMillis())
                                store.training(replace.trainingId)?.let { startOuting(it, replace.index) }
                            }
                        }) { ButtonLabel(if (replace != null) "End and start" else "End training") }
                    }, dismissButton = { DialogDismissButton(if (replace != null) "Cancel" else "Keep training", dismiss) })
            }
        }
        AppDialog.CreateDrill -> DrillTypeSheet(store.draft?.steps?.isNotEmpty() == true, store.randomDraft?.graph?.start != null,
            dismiss = dismiss, sequence = { draft(false) }, randomized = { draft(true) })
        AppDialog.Support -> SupportSheet(dismiss)
        is AppDialog.Warning -> DangerWarning(onContinue = { afterWarning(panel.request) }, onCancel = dismiss)
        is AppDialog.Calibrate -> {
            val close = { store.markMachineSeen(panel.machine); dismiss() }
            CalibrationPrompt(panel.machine, close, calibrate = { close(); nav.navigate(Route.Calibration()) },
                estimated = !ShotGeometry.measured(store.sport))
        }
        is AppDialog.ConfirmTestShot -> DangerWarning(onContinue = { confirmTestShot(panel) }, onCancel = dismiss,
            message = "Continue sends one test ball. Keep the launch path clear and stand away from the ball outlet.")
        is AppDialog.ConfirmCalibrationShot -> DangerWarning(onContinue = { confirmCalibrationShot(panel) }, onCancel = dismiss,
            message = "Continue sends one test ball. Keep the launch path clear and stand away from the ball outlet.")
        is AppDialog.TestShot -> AppAlertDialog(onDismissRequest = dismiss, title = { Text("Test shot") },
            text = { Text(panel.message) }, confirmButton = { TextButton(dismiss) { ButtonLabel("OK") } })
        is AppDialog.Connection -> ConnectionDialog(activity, panel, permissionDenied)
        is AppDialog.MachineMismatch -> MachineMismatchDialog(panel.machine, panel.model, store.sport, dismiss = dismiss,
            switch = ::switchSport)
    }
}

@Composable
private fun AdvancedNavigation.ConnectionDialog(activity: ComponentActivity, panel: AppDialog.Connection, permissionDenied: MutableState<Boolean>) {
    val link = connection.state
    fun searchIfReady() {
        connection.refresh()
        if (connection.state.radio == Radio.On) connection.search()
    }
    val system = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { searchIfReady() }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        searchIfReady()
        permissionDenied.value = connection.state.radio == Radio.Permission
    }
    val needsSettings = permissionDenied.value && link.radio == Radio.Permission &&
        nearbyPermissions.none(activity::shouldShowRequestPermissionRationale)
    val dismiss = {
        connection.stopSearch()
        val machine = (dialog as? AppDialog.Connect)?.promptMachine
        dialog = if (machine != null && machine == connection.state.connected) AppDialog.Calibrate(machine) else null
    }
    val request = (panel as? AppDialog.ConnectToStart)?.request
    ConnectionPanel(link, request?.let { if (it.trainingId != null) "Start training" else "Start" }, needsSettings, dismiss,
        close = { if (link.pending != null) connection.disconnect(); dismiss() },
        search = {
            connection.refresh()
            when (connection.state.radio) {
                Radio.Permission -> if (needsSettings) system.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${activity.packageName}"))) else permissions.launch(nearbyPermissions)
                Radio.Off -> system.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                Radio.On -> connection.search()
                Radio.Missing -> Unit
            }
        }, connect = connection::connect,
        start = { request?.let { startLive(it) } },
        offline = if (!offlinePlayback) null else ({ connection.stopSearch(); request?.let { openSession(it, false) } }),
        disconnect = { connection.disconnect(); dialog = null })
}
