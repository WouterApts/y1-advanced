package y1.advanced.app.devtools

import android.content.pm.ApplicationInfo
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.ComposeView

/** Shows the editor court's column bands, toggled with L in debug builds. */
val LocalColumnBands = staticCompositionLocalOf { false }

/** T compares open-card layouts in debug builds. */
internal enum class TargetPlacement(val label: String) {
    Above("Targets at the top centre"),
    TopLeft("Targets at the top left"),
    Separate("Targets outside the preview"),
    Below("Targets below the court");

    fun next() = entries[(ordinal + 1) % entries.size]

    companion object {
        val Default = Separate
    }
}

internal val LocalTargetPlacement = compositionLocalOf { TargetPlacement.Default }

internal enum class CollectionLayout(val label: String) {
    Row("Collections in a row"),
    Menu("Collections in the title")
}

internal val LocalCollectionLayout = compositionLocalOf { CollectionLayout.Menu }

internal enum class PickleballPalette(val label: String) {
    LagoonCyan("Pickleball: Lagoon Cyan"),
    Current("Pickleball: Current teal"),
    DeeperLagoon("Pickleball: Deeper Lagoon");

    val isLagoon get() = this == LagoonCyan || this == DeeperLagoon

    fun next() = entries[(ordinal + 1) % entries.size]

    companion object {
        val Default = LagoonCyan
    }
}

internal val LocalPickleballPalette = compositionLocalOf { PickleballPalette.Default }

private val DesignKeys = setOf(KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_L, KeyEvent.KEYCODE_T,
    KeyEvent.KEYCODE_V)

private val ComponentActivity.debuggable get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

internal fun ComponentActivity.isDesignKey(event: KeyEvent) =
    event.keyCode in DesignKeys && debuggable && !getSystemService(InputMethodManager::class.java).isAcceptingText

// Intercept before Android gives the back arrow keyboard focus. A parent still sees these keys after
// a search field has taken focus and handed it back to Compose.
internal fun ComponentActivity.setDesignContent(flip: (KeyEvent) -> Unit, content: @Composable () -> Unit) {
    if (!debuggable) return setContent(content = content)
    val root = object : FrameLayout(this) {
        override fun dispatchKeyEventPreIme(event: KeyEvent): Boolean {
            if (!isDesignKey(event)) return super.dispatchKeyEventPreIme(event)
            if (event.action == KeyEvent.ACTION_UP) flip(event)
            return true
        }
    }
    root.isFocusableInTouchMode = true
    root.defaultFocusHighlightEnabled = false
    root.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
    root.addView(ComposeView(this).apply { setContent(content) })
    setContentView(root)
}
