package y1.advanced.app.ui.machine

import y1.advanced.app.R
import y1.advanced.app.devtools.PreviewDialogKeys
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.ColouredButton
import y1.advanced.app.ui.components.GreyButton
import y1.advanced.app.ui.components.bobKeyframes
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.Ink
import y1.advanced.app.ui.theme.bluetooth
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos

val PanelMainHeight = 64.dp
private val PanelSecondaryHeight = 58.dp

/** The warning shown before a live session uploads its drill. */
@Composable
fun DangerWarning(onContinue: () -> Unit, onCancel: () -> Unit) {
    // Measured inside the app's own layout, so the warning covers the screen between the system bars.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val availableHeight = maxHeight
        val symbolSize = minOf(availableHeight * .32f, maxWidth * .78f, 320.dp)
        // Draw edge to edge. Android 17 paints the bar strips black under a window that keeps clear of them.
        Dialog(onDismissRequest = onCancel,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            PreviewDialogKeys()
            TransparentBars()
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(Modifier.windowInsetsPadding(WindowInsets.systemBars), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                        .heightIn(min = availableHeight).padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.weight(6f))
                        DangerSymbol(Modifier.size(symbolSize))
                        Text("Extreme Danger", Modifier.padding(top = 12.dp).semantics { heading() },
                            style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
                        Text("Keep the launch path clear and stand away from the ball outlet.",
                            Modifier.widthIn(max = 340.dp).padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(24.dp))
                        Spacer(Modifier.weight(1f))
                        PanelMainButton("Continue", onContinue)
                        Spacer(Modifier.height(10.dp))
                        PanelSecondaryButton("Cancel", onCancel)
                    }
                }
            }
        }
    }
}

@Composable
private fun DangerSymbol(modifier: Modifier) {
    val wave = rememberInfiniteTransition(label = "Warning rings").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "Wave phase")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val radius = size.minDimension / 2
            repeat(3) { ring ->
                val pulse = ((1 - cos(2 * PI * (wave.value - ring * .12f))) / 2).toFloat()
                val alpha = (.44f - ring * .13f) * (1f - .18f * pulse)
                drawCircle(AdvancedRed.copy(alpha = alpha), radius * (.64f + ring * .155f + .035f * pulse),
                    style = Stroke(1.5.dp.toPx()))
            }
        }
        // The triangle's centroid is one ninth of the icon height below the centre of its viewport.
        Icon(Icons.Rounded.Warning, null, Modifier.fillMaxSize(.62f)
            .graphicsLayer { translationY = -size.height / 9f }, tint = AdvancedRed)
    }
}

@Composable
fun SignalRings(icon: ImageVector, color: Color, pulsing: Boolean, modifier: Modifier = Modifier) {
    val tint by animateColorAsState(color, tween(400), label = "Signal colour")
    val motion = animateFloatAsState(if (pulsing) 1f else 0f, tween(500), label = "Signal motion")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val still = 1f - motion.value
            if (still > 0f) repeat(3) { ring ->
                drawCircle(tint.copy(alpha = (.44f - ring * .13f) * still), size.minDimension / 2 * (.64f + ring * .155f),
                    style = Stroke(1.5.dp.toPx()))
            }
        }
        // Composed only while it shows, so a symbol that has settled draws no frames.
        if (pulsing || motion.value > 0f) Ripples(tint, motion)
        Icon(icon, null, Modifier.fillMaxSize(.42f), tint = tint)
    }
}

@Composable
private fun BoxScope.Ripples(tint: Color, motion: State<Float>) {
    val wave = rememberInfiniteTransition(label = "Ripples").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "Ripple phase")
    Canvas(Modifier.matchParentSize().graphicsLayer()) {
        repeat(3) { ring ->
            val phase = (wave.value + ring / 3f) % 1f
            val fade = if (phase < .18f) phase / .18f else (1 - phase) / .82f
            drawCircle(tint.copy(alpha = .6f * fade * motion.value), size.minDimension / 2 * (.55f + .43f * phase),
                style = Stroke(1.5.dp.toPx()))
        }
    }
}

/** Only the first value of [animate] counts. */
@Composable
fun PopIn(animate: Boolean, content: @Composable () -> Unit) {
    val shown = remember { Animatable(if (animate) 0f else 1f) }
    val lift = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (!animate) return@LaunchedEffect
        launch { shown.animateTo(1f, tween(170, easing = FastOutSlowInEasing)) }
        lift.animateTo(0f, bobKeyframes(height = 3f))
    }
    Box(Modifier.graphicsLayer { alpha = shown.value; translationY = lift.value.dp.toPx() }) { content() }
}

@Composable
fun ActionPanel(onDismissRequest: () -> Unit, title: String, icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary, iconContainer: Color = MaterialTheme.colorScheme.primaryContainer,
    iconRings: Boolean = false, message: String? = null, close: (() -> Unit)? = null, symbol: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {}, actions: @Composable ColumnScope.() -> Unit) {
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    val dismiss by rememberUpdatedState(onDismissRequest)
    // A window that wraps its content resizes as the panel grows and clips the panel for a frame. This window fills
    // the screen, and the panel grows inside it. Keep the default width: with usePlatformDefaultWidth = false, Compose
    // measures the content to the whole display and the foot of the panel falls off the screen. The window draws under
    // the system bars, because Android 17 paints the strip under the navigation bar black otherwise.
    Dialog(onDismissRequest, properties = DialogProperties(decorFitsSystemWindows = false)) {
        PreviewDialogKeys()
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setLayout(MATCH_PARENT, MATCH_PARENT) }
        TransparentBars()
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            // Taps beside the panel land here, not outside the dialog.
            Spacer(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { dismiss() } })
            AnimatedVisibility(shown, Modifier.windowInsetsPadding(WindowInsets.systemBars),
                enter = slideInVertically { it / 3 } + fadeIn()) {
                Surface(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = 10.dp, top = 10.dp, end = 10.dp),
                    shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
                    // Inside the Surface, so the rounded edge follows the height as rows and buttons come and go.
                    Column(Modifier.animateContentSize().verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 16.dp)) {
                        PanelHeader(title, icon, iconTint, iconContainer, iconRings, close, symbol)
                        message?.let {
                            Text(it, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyLarge)
                        }
                        content()
                        Spacer(Modifier.height(20.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = actions)
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelHeader(title: String, icon: ImageVector?, iconTint: Color, iconContainer: Color, iconRings: Boolean,
    close: (() -> Unit)?, symbol: (@Composable () -> Unit)?) {
    val titleStyle = MaterialTheme.typography.headlineSmall
    if (symbol != null) Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            symbol()
            Text(title, Modifier.padding(top = 4.dp), style = titleStyle, textAlign = TextAlign.Center)
        }
        close?.let { PanelClose(it, Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-8).dp)) }
    } else Row(verticalAlignment = Alignment.CenterVertically) {
        icon?.let {
            if (iconRings) {
                SignalRings(it, iconTint, pulsing = false, Modifier.size(60.dp))
                Spacer(Modifier.width(12.dp))
            } else {
                Box(Modifier.size(52.dp).background(iconContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(it, null, Modifier.size(30.dp), tint = iconTint)
                }
                Spacer(Modifier.width(14.dp))
            }
        }
        Text(title, Modifier.weight(1f), style = titleStyle)
        close?.let { PanelClose(it, Modifier.offset(x = 8.dp)) }
    }
}

@Composable
private fun PanelClose(onClick: () -> Unit, modifier: Modifier) {
    IconButton(onClick, modifier) { Icon(Icons.Rounded.Close, "Close") }
}

@Composable
fun PanelMainButton(label: String, onClick: () -> Unit, icon: ImageVector? = null, bluetooth: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val container = if (bluetooth) colors.bluetooth else colors.primary
    val content = if (bluetooth) { if (container.luminance() > .5f) Ink else Color.White } else colors.onPrimary
    ColouredButton(onClick, container, content, Modifier.fillMaxWidth().heightIn(min = PanelMainHeight)) {
        icon?.let { Icon(it, null, Modifier.size(26.dp)); Spacer(Modifier.width(10.dp)) }
        Text(label, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun PanelSecondaryButton(label: String, onClick: () -> Unit, icon: ImageVector? = null, minHeight: Dp = PanelSecondaryHeight) {
    GreyButton(onClick, Modifier.fillMaxWidth().heightIn(min = minHeight)) {
        icon?.let { Icon(it, null, Modifier.size(24.dp)); Spacer(Modifier.width(10.dp)) }
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun MachineRow(name: String, detail: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // The ripple stays attached when the row stops taking taps, so a tap on Connect finishes its flash.
    val interactions = remember { MutableInteractionSource() }
    val tap = if (onClick == null) Modifier else Modifier.clickable(interactions, indication = null, onClick = onClick)
    Surface(Modifier.fillMaxWidth().heightIn(min = 76.dp), shape = MaterialTheme.shapes.medium, color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Row(Modifier.indication(interactions, ripple()).then(tap).padding(start = 10.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).background(colors.surfaceContainerLow, MaterialTheme.shapes.small),
                contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.y1_machine), null, Modifier.size(50.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleLarge)
                detail?.let { Caption(it) }
            }
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/**
 * Lets a dialog window draw under the system bars with transparent bar backgrounds. Otherwise Android 17 fills the
 * strip under the navigation bar black. Compose's decorFitsSystemWindows alone keeps the window's fit types.
 */
@Suppress("DEPRECATION")
@Composable
private fun TransparentBars() {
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
