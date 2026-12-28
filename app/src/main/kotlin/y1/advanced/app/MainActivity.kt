package y1.advanced.app

import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.devtools.CollectionLayout
import y1.advanced.app.devtools.LocalCollectionLayout
import y1.advanced.app.devtools.LocalColumnBands
import y1.advanced.app.devtools.LocalNextPopup
import y1.advanced.app.devtools.LocalTargetPlacement
import y1.advanced.app.devtools.MachinePopup
import y1.advanced.app.devtools.MachinePopupPreview
import y1.advanced.app.devtools.TargetPlacement
import y1.advanced.app.devtools.isDesignKey
import y1.advanced.app.devtools.setDesignContent
import y1.advanced.app.machine.Y1Connection
import y1.advanced.app.navigation.AdvancedApp
import y1.advanced.app.ui.components.LocalFeedSeconds
import y1.advanced.app.ui.drill.FineTip
import y1.advanced.app.ui.drill.LocalFineTip
import y1.advanced.app.ui.drill.CustomBagPositionsState
import y1.advanced.app.ui.drill.LocalBagStyle
import y1.advanced.app.ui.drill.LocalCourtSide
import y1.advanced.app.ui.drill.LocalFlightAfterBounce
import y1.advanced.app.ui.drill.LocalPreviewSpeed
import y1.advanced.app.ui.drill.LocalCustomBagPositions
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.LocalKitchenStyle
import y1.advanced.app.ui.theme.warmNeutralWash
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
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
    private var collectionLayout by mutableStateOf(CollectionLayout.Menu)
    private var targetPlacement by mutableStateOf(TargetPlacement.Default)
    private lateinit var store: AdvancedStore
    override fun onResume() {
        super.onResume()
        connection.refresh()
        if (::store.isInitialized) {
            val now = System.currentTimeMillis()
            store.lapseOuting(now)
            store.expireActiveSession(now)
        }
    }

    /** When the last design key was pressed, so a press that reaches both the root and [onKeyUp] counts once. */
    private var lastDesignPress = -1L
    private var designToast: Toast? = null

    private fun flipDesign(event: KeyEvent) {
        if (event.downTime == lastDesignPress) return
        lastDesignPress = event.downTime
        val label = when (event.keyCode) {
            KeyEvent.KEYCODE_P -> { nextPopup(); return }
            KeyEvent.KEYCODE_D -> {
                val next = if (collectionLayout == CollectionLayout.Row) CollectionLayout.Menu else CollectionLayout.Row
                collectionLayout = next
                next.label
            }
            KeyEvent.KEYCODE_T -> {
                targetPlacement = targetPlacement.next()
                targetPlacement.label
            }
            KeyEvent.KEYCODE_L -> {
                columnBands = !columnBands
                "Column bands ${if (columnBands) "on" else "off"}"
            }
            else -> return
        }
        designToast?.cancel()
        designToast = Toast.makeText(this, label, Toast.LENGTH_SHORT).also { it.show() }
    }

    /** Compose text fields can consume the letter on key down but pass the key up to the activity. */
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (isDesignKey(event)) {
            flipDesign(event)
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = AdvancedStore(applicationContext).also { store = it }
        setDesignContent(::flipDesign) {
            CompositionLocalProvider(LocalColumnBands provides columnBands, LocalTargetPlacement provides targetPlacement,
                LocalCollectionLayout provides collectionLayout) {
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
                                LocalPreviewSpeed provides store.previewSpeed,
                                LocalFlightAfterBounce provides store.flightAfterBounce,
                                LocalCourtSide provides store.courtSide,
                                LocalFeedSeconds provides store.feedSeconds,
                                LocalFineTip provides FineTip(store.fineTipDue, store::markFineTipSeen),
                                LocalKitchenStyle provides store.kitchenStyle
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
    }
}
