package y1.advanced.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance

internal fun bobKeyframes(wait: Int = 0, height: Float = 10f) = keyframes {
    durationMillis = wait + 440
    0f at wait using FastOutSlowInEasing
    -height at wait + 170 using FastOutSlowInEasing
    0f at wait + 440
}

@Composable
internal fun rememberPressScale(interactions: InteractionSource, pressedScale: Float): State<Float> {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(interactions, pressedScale) {
        interactions.interactions.filterIsInstance<PressInteraction>().collectLatest { press ->
            // A quick tap can send press and release in the same frame.
            if (press !is PressInteraction.Cancel && scale.value != pressedScale) {
                scale.animateTo(pressedScale, tween(65))
            }
            if (press !is PressInteraction.Press) scale.animateTo(1f, tween(100))
        }
    }
    return scale.asState()
}

@Composable
internal fun rememberPressProgress(interactions: InteractionSource): State<Float> {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(interactions) {
        interactions.interactions.filterIsInstance<PressInteraction>().collectLatest { press ->
            if (press !is PressInteraction.Cancel && progress.value != 1f) {
                progress.animateTo(1f, tween(55))
            }
            if (press !is PressInteraction.Press) progress.animateTo(0f, tween(110))
        }
    }
    return progress.asState()
}

/** How long the dialog that asked takes to fade, so the card's own animation is not hidden behind it. */
private const val DeleteWait = 100
private const val DeleteFade = 120
private const val DeleteClose = 200

/**
 * Whether a list should animate a deletion: from the moment [asking] opens the dialog until the gap has closed. Outside
 * that time the items do not animate, so opening a card or changing a filter never slides the list.
 */
@Composable
internal fun rememberDeleteMotion(asking: Boolean): Boolean {
    var running by remember { mutableStateOf(false) }
    LaunchedEffect(asking) {
        if (asking) running = true
        else if (running) {
            delay(DeleteWait + DeleteClose + 100L)
            running = false
        }
    }
    return asking || running
}

private val deleteFade = tween<Float>(DeleteFade, DeleteWait)
private val deleteClose = tween<IntOffset>(DeleteClose, DeleteWait, FastOutSlowInEasing)

/** A deleted item fades while the others close the gap. */
internal fun LazyItemScope.deleteMotion(active: Boolean): Modifier =
    if (active) Modifier.animateItem(fadeInSpec = null, placementSpec = deleteClose, fadeOutSpec = deleteFade) else Modifier

internal fun LazyGridItemScope.deleteMotion(active: Boolean): Modifier =
    if (active) Modifier.animateItem(fadeInSpec = null, placementSpec = deleteClose, fadeOutSpec = deleteFade) else Modifier
