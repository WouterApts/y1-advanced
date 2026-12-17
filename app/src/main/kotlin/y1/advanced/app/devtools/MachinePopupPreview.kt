package y1.advanced.app.devtools

import y1.advanced.app.machine.LinkState
import y1.advanced.app.machine.NearbyY1
import y1.advanced.app.machine.Radio
import y1.advanced.app.ui.machine.BallLimitPanel
import y1.advanced.app.ui.machine.CalibrationPrompt
import y1.advanced.app.ui.machine.ConnectionPanel
import y1.advanced.app.ui.machine.DangerWarning
import y1.advanced.app.ui.machine.NoBallPanel
import y1.advanced.app.ui.settings.SupportSheet
import android.app.Dialog
import android.view.KeyEvent
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

internal enum class MachinePopup {
    Connect, NoBall, BallLimit, Danger, Calibration, Searching, Nearby, SearchEnded, Connecting, Connected, BagTap,
    TrainingOffline, TrainingConnected, BluetoothOff, Permission, Settings, Unavailable, Support
}

internal val LocalNextPopup = staticCompositionLocalOf<(() -> Unit)?> { null }

/** A dialog has its own window, so the activity does not receive P while a preview is open. */
@Composable
internal fun PreviewDialogKeys() {
    val next = LocalNextPopup.current ?: return
    val dialog = (LocalView.current.parent as? DialogWindowProvider)?.window?.callback as? Dialog ?: return
    DisposableEffect(dialog, next) {
        dialog.setOnKeyListener { _, code, event ->
            if (code != KeyEvent.KEYCODE_P) return@setOnKeyListener false
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) next()
            true
        }
        onDispose { dialog.setOnKeyListener(null) }
    }
}

/** Debug builds: P steps through the popup previews. */
@Composable
internal fun MachinePopupPreview(popup: MachinePopup, name: String, dismiss: () -> Unit) {
    val ready = LinkState(radio = Radio.On)
    val link = when (popup) {
        MachinePopup.NoBall -> { NoBallPanel(dismiss); return }
        MachinePopup.BallLimit -> { BallLimitPanel(50, preview = false, dismiss = dismiss); return }
        MachinePopup.Danger -> { DangerWarning(dismiss, dismiss); return }
        MachinePopup.Calibration -> { CalibrationPrompt(name, dismiss, dismiss); return }
        MachinePopup.Support -> { SupportSheet(dismiss); return }
        MachinePopup.Connect, MachinePopup.TrainingOffline -> ready
        MachinePopup.Searching -> ready.copy(scanning = true)
        MachinePopup.Nearby -> ready.copy(scanning = true, nearby = listOf(NearbyY1("", name)))
        MachinePopup.SearchEnded -> ready.copy(nearby = listOf(NearbyY1("", name)))
        MachinePopup.Connecting -> ready.copy(pending = name)
        MachinePopup.Connected, MachinePopup.BagTap, MachinePopup.TrainingConnected -> ready.copy(connected = name)
        MachinePopup.BluetoothOff -> LinkState(radio = Radio.Off)
        MachinePopup.Permission, MachinePopup.Settings -> LinkState(radio = Radio.Permission)
        MachinePopup.Unavailable -> LinkState(radio = Radio.Missing)
    }
    // The other states follow each other in one panel, as in a real search.
    key(popup == MachinePopup.BagTap) {
        ConnectionPanel(link, startLabel = "Start training".takeIf {
                popup == MachinePopup.TrainingOffline || popup == MachinePopup.TrainingConnected },
            needsSettings = popup == MachinePopup.Settings, dismiss = dismiss, close = dismiss, search = dismiss,
            connect = { dismiss() }, start = dismiss, offline = dismiss, disconnect = dismiss)
    }
}
