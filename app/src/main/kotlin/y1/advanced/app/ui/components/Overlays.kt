package y1.advanced.app.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.*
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
