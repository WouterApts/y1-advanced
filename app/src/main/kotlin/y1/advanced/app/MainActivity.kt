package y1.advanced.app

import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.Welcome
import y1.advanced.app.devtools.DesignKeys
import y1.advanced.app.devtools.LocalColumnBands
import y1.advanced.app.devtools.LocalNextPopup
import y1.advanced.app.devtools.MachinePopup
import y1.advanced.app.devtools.MachinePopupPreview
import y1.advanced.app.devtools.catchDesignKeys
import y1.advanced.app.devtools.debuggable
import y1.advanced.app.machine.Y1Connection
import y1.advanced.app.navigation.AdvancedApp
import y1.advanced.app.ui.drill.CustomBagPositionsState
import y1.advanced.app.ui.drill.DynamicMark
import y1.advanced.app.ui.drill.HomeCourtTone
import y1.advanced.app.ui.drill.LocalBagStyle
import y1.advanced.app.ui.drill.LocalCourtSide
import y1.advanced.app.ui.drill.LocalStartButton
import y1.advanced.app.ui.drill.LocalCustomBagPositions
import y1.advanced.app.ui.drill.dynamicMark
import y1.advanced.app.ui.drill.homeCourtTone
import y1.advanced.app.ui.theme.TennisHomeTone
import y1.advanced.app.ui.theme.tennisHomeTone
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.warmNeutralWash
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** The app's only activity. */
class MainActivity : ComponentActivity() {
    private val connection by viewModels<Y1Connection>()
    private var popup by mutableStateOf<MachinePopup?>(null)

    private fun nextPopup() {
        popup = MachinePopup.entries.getOrNull((popup?.ordinal ?: -1) + 1)
    }
    private var columnBands by mutableStateOf(false)
    private lateinit var store: AdvancedStore
    override fun onResume() {
        super.onResume()
        connection.refresh()
        if (::store.isInitialized) store.lapseOuting(System.currentTimeMillis())
    }

    /** When the last design key was pressed, so a press that reaches both the catcher and [onKeyUp] counts once. */
    private var lastDesignPress = -1L
    private var designToast: Toast? = null

    private fun flipDesign(event: KeyEvent) {
        if (event.downTime == lastDesignPress) return
        lastDesignPress = event.downTime
        val label = when (event.keyCode) {
            KeyEvent.KEYCODE_P -> { nextPopup(); return }
            KeyEvent.KEYCODE_L -> {
                columnBands = !columnBands
                "Column bands ${if (columnBands) "on" else "off"}"
            }
            KeyEvent.KEYCODE_W -> {
                store.advanceWelcome(Welcome.ChooseSport)
                "Welcome sequence on Home"
            }
            KeyEvent.KEYCODE_V -> {
                dynamicMark = DynamicMark.entries[(dynamicMark.ordinal + 1) % DynamicMark.entries.size]
                dynamicMark.label
            }
            KeyEvent.KEYCODE_C -> {
                homeCourtTone = HomeCourtTone.entries[(homeCourtTone.ordinal + 1) % HomeCourtTone.entries.size]
                homeCourtTone.label
            }
            KeyEvent.KEYCODE_G -> {
                tennisHomeTone = TennisHomeTone.entries[(tennisHomeTone.ordinal + 1) % TennisHomeTone.entries.size]
                tennisHomeTone.label
            }
            else -> return
        }
        designToast?.cancel()
        designToast = Toast.makeText(this, label, Toast.LENGTH_SHORT).also { it.show() }
    }

    /**
     * In debug builds, L shows the column bands, P previews the machine popups, W replays the welcome sequence, V
     * goes through the ways a card can show a dynamic drill, C through the colours of the court on Home's selected
     * drill and G through the greens of Home's tennis tiles.
     * Text fields keep their keys.
     */
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode in DesignKeys && debuggable) { flipDesign(event); return true }
        return super.onKeyUp(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = AdvancedStore(applicationContext).also { store = it }
        setContent {
            CompositionLocalProvider(LocalColumnBands provides columnBands) {
            AdvancedTheme("Light", store.sport) {
                val view = LocalView.current
                val light = MaterialTheme.colorScheme.background.luminance() > .5f
                SideEffect {
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = light
                        isAppearanceLightNavigationBars = light
                    }
                }
                var useWash by remember { mutableStateOf(true) }
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().warmNeutralWash(useWash)) {
                        // No imePadding: text fields are in dialogs and sheets, which lift themselves over the
                        // keyboard.
                        Box(Modifier.fillMaxSize().systemBarsPadding()) {
                            CompositionLocalProvider(
                                LocalCustomBagPositions provides CustomBagPositionsState(
                                    store.customPositions, store::saveCustomPosition, store::removeCustomPosition,
                                    store::drillsUsingCustomPosition
                                ),
                                LocalBagStyle provides store.bagStyle,
                                LocalStartButton provides store.startButton,
                                LocalCourtSide provides store.courtSide
                            ) {
                                AdvancedApp(this@MainActivity, store, connection) { useWash = it }
                                popup?.let { preview ->
                                    CompositionLocalProvider(LocalNextPopup provides ::nextPopup) {
                                        MachinePopupPreview(preview, connection.state.connected ?: "NESP-5101") { popup = null }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
        catchDesignKeys(::flipDesign)
    }
}
