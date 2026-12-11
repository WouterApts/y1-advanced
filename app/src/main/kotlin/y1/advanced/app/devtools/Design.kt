package y1.advanced.app.devtools

import android.content.pm.ApplicationInfo
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.staticCompositionLocalOf

/** Shows the editor court's column bands, toggled with L in debug builds. */
val LocalColumnBands = staticCompositionLocalOf { false }

internal val DesignKeys = setOf(KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_L, KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_V,
    KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_G)

internal val ComponentActivity.debuggable get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

/**
 * A 1 px view holds focus and takes the [DesignKeys] before the window leaves touch mode. Without it, a key press
 * gives keyboard focus to the first control, which then shows a focus highlight.
 */
internal fun ComponentActivity.catchDesignKeys(flip: (KeyEvent) -> Unit) {
    if (!debuggable) return
    val catcher = object : View(this) {
        override fun dispatchKeyEventPreIme(event: KeyEvent): Boolean {
            if (event.keyCode !in DesignKeys) return super.dispatchKeyEventPreIme(event)
            if (event.action == KeyEvent.ACTION_UP) flip(event)
            return true
        }
    }
    catcher.isFocusableInTouchMode = true
    catcher.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    addContentView(catcher, ViewGroup.LayoutParams(1, 1))
    catcher.post { catcher.requestFocus() }
}
