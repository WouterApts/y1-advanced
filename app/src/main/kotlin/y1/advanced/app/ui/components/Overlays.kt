package y1.advanced.app.ui.components

import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal suspend fun SnackbarHostState.showBriefSnackbar(message: String, actionLabel: String? = null,
    millis: Long = 2000L): SnackbarResult = coroutineScope {
    currentSnackbarData?.dismiss()
    val timer = launch {
        delay(millis)
        currentSnackbarData?.dismiss()
    }
    try {
        showSnackbar(message, actionLabel, duration = SnackbarDuration.Indefinite)
    } finally {
        timer.cancel()
    }
}

@Composable
internal fun <T : Any> SlideUpOverlay(item: T?, content: @Composable (T, active: Boolean) -> Unit) {
    var shown by remember { mutableStateOf<T?>(null) }
    if (item != null) shown = item
    val visible = item != null
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 6 } + fadeIn(tween(180)),
        exit = slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it / 6 } + fadeOut(tween(150))
    ) {
        shown?.let { current ->
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures {} }) {
                content(current, visible)
            }
        }
    }
}

/** Material's alert dialog on white, like the app's other dialogs and sheets, instead of its default grey. */
@Composable
internal fun AppAlertDialog(onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null, title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null) =
    AlertDialog(onDismissRequest, confirmButton, dismissButton = dismissButton, title = title, text = text,
        containerColor = MaterialTheme.colorScheme.surface)

/** Keep the modal window still and slide one full-height layer, independent of the system window animation. */
@Composable
internal fun SlideUpDialog(cancel: () -> Unit, enterDelayMillis: Int = 0, closing: Boolean = false,
    onClosed: () -> Unit = {}, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = cancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setWindowAnimations(0)
            window?.setDimAmount(0f)
        }
        TransparentBars()
        val offset = remember { Animatable(1f) }
        LaunchedEffect(closing) {
            if (closing) {
                offset.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
                onClosed()
            } else offset.animateTo(0f, tween(300, delayMillis = enterDelayMillis, easing = FastOutSlowInEasing))
        }
        val scrim = MaterialTheme.colorScheme.scrim
        Box(Modifier.fillMaxSize().drawBehind { drawRect(scrim, alpha = .32f * (1f - offset.value)) }) {
            Surface(Modifier.fillMaxSize().graphicsLayer { translationY = size.height * offset.value },
                color = MaterialTheme.colorScheme.background) {
                Box(Modifier.windowInsetsPadding(WindowInsets.systemBars)) { content() }
            }
        }
    }
}

/**
 * Lets a dialog window draw under the system bars with transparent bar backgrounds. Otherwise Android 17 fills the
 * strip under the navigation bar black. Compose's decorFitsSystemWindows alone keeps the window's fit types.
 */
@Suppress("DEPRECATION")
@Composable
internal fun TransparentBars() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    // The window also sets the colour of the bar icons.
    val light = MaterialTheme.colorScheme.background.luminance() > .5f
    SideEffect {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
        val attrs = window.attributes
        if (attrs.fitInsetsTypes != 0 ||
            attrs.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS) {
            attrs.fitInsetsTypes = 0
            attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            window.attributes = attrs
        }
        // Without this flag the system fills the bar strips black, and the transparent colours below have no effect.
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        window.isNavigationBarContrastEnforced = false
    }
}
