package y1.advanced.app.navigation

import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.machine.Radio
import y1.advanced.app.machine.nearbyPermissions
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.library.DrillTypeSheet
import y1.advanced.app.ui.machine.CalibrationPrompt
import y1.advanced.app.ui.machine.ConnectionPanel
import y1.advanced.app.ui.machine.DangerWarning
import y1.advanced.app.ui.machine.NoBallPanel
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

/** The connection, calibration and training prompts that can open over any screen. */
@Composable
internal fun AdvancedNavigation.AppDialogs(activity: ComponentActivity) {
    val link = connection.state
    val permissionDenied = rememberSaveable { mutableStateOf(false) }
    val machine = link.connected
    val calibration = store.calibrationFor(machine)
    SideEffect { ShotGeometry.calibration = calibration }
    var wasConnected by remember { mutableStateOf(machine != null) }
    LaunchedEffect(machine) {
        if (machine != null && !wasConnected && machine !in store.seenMachines && store.calibrationFor(machine) == null) {
            when (dialog) {
                is AppDialog.Connect -> dialog = AppDialog.Connect(machine)
                null -> dialog = AppDialog.Calibrate(machine)
                else -> Unit
            }
        }
        wasConnected = machine != null
    }
    if (link.noBall && machine != null) NoBallPanel(connection::dismissNoBall)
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
                AlertDialog(onDismissRequest = dismiss,
                    title = { Text(if (replace != null) "End ${current.name}?" else "End training?") },
                    text = { Text("$played of ${items.size} drills played") },
                    confirmButton = {
                        TextButton({
                            dismiss()
                            if (replace == null) finishOuting() else {
                                store.endOuting(System.currentTimeMillis())
                                store.training(replace.trainingId)?.let { startOuting(it, replace.index) }
                            }
                        }) { Text(if (replace != null) "End and start" else "End training") }
                    }, dismissButton = { DialogDismissButton(if (replace != null) "Cancel" else "Keep training", dismiss) })
            }
        }
        AppDialog.CreateDrill -> DrillTypeSheet(store.draft?.steps?.isNotEmpty() == true, store.randomDraft?.graph?.start != null,
            dismiss = dismiss, sequence = { draft(false) }, randomized = { draft(true) })
        is AppDialog.Warning -> DangerWarning(onContinue = { afterWarning(panel.request) }, onCancel = dismiss)
        is AppDialog.Calibrate -> {
            val close = { store.markMachineSeen(panel.machine); dismiss() }
            CalibrationPrompt(panel.machine, close) { close(); nav.navigate(Route.Calibration()) }
        }
        is AppDialog.TestShot -> AlertDialog(onDismissRequest = dismiss, title = { Text("Test shot") },
            text = { Text(panel.message) }, confirmButton = { TextButton(dismiss) { Text("OK") } })
        is AppDialog.Connection -> ConnectionDialog(activity, panel, permissionDenied)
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
        offline = { connection.stopSearch(); request?.let { openSession(it, false) } },
        disconnect = { connection.disconnect(); dialog = null })
}
