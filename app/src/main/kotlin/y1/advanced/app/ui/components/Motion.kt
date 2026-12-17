package y1.advanced.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.*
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
