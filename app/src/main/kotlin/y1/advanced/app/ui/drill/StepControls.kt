package y1.advanced.app.ui.drill

import y1.advanced.app.ui.theme.easedHorizontalGradient
import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BallLimit
import y1.advanced.app.data.CustomBagPosition
import y1.advanced.app.data.SecondsUnit
import y1.advanced.app.data.Step
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.heading
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.ui.theme.LocalSport
import y1.advanced.app.ui.components.icon
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.LocalFeedSeconds
import y1.advanced.app.ui.components.ColouredButton
import y1.advanced.app.ui.components.FeatureTip
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.TipTarget
import y1.advanced.app.ui.components.buttonFinish
import y1.advanced.app.ui.components.rememberPressScale
import y1.advanced.app.ui.editor.TargetBadge
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.NumberStyle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.*
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The popup that edits one step of a sequence. In a sequence of more than one of [shots] it can move to another shot
 * without closing: [goTo] opens a shot by its place in the sequence, from 0.
 */
@Composable
internal fun EditStep(step: Step, index: Int, change: (Step) -> Unit, close: () -> Unit, remove: () -> Unit,
    bag: BagPosition, customBag: CustomBagPosition? = null,
    onBag: ((BagPosition, CustomBagPosition?) -> Unit)? = null,
    onTestShot: (Step) -> Unit = {}, testingShot: Boolean = false, active: Boolean = true,
    title: String = "Edit Shot $index", removeLabel: String = "Remove shot", copy: (() -> Unit)? = null,
    shots: Int = 0, goTo: ((Int) -> Unit)? = null) {
    val shown = ProgramLevels.supported(step)
    // Leaving the shot keeps what it shows, as Done does.
    fun leave(then: () -> Unit) {
        if (shown != step) change(ShotGeometry.follow(shown, bag, customBag))
        then()
    }
    androidx.activity.compose.BackHandler(enabled = active, onBack = close)
    val fineAim = rememberFineSteps(ProgramLevels.fineAim)
    val fineAngle = rememberFineAngle()
    ShotEditor(step, bag, customBag, change, fineAim, fineAngle, header = {
        PageTitle(title, close, titleBadge = { LiveTargetBadge(step.target) }) {
            onBag?.let { BagPositionButton(bag, it, customBag = customBag) }
        }
    }) {
        if (goTo != null && shots > 1) ShotStrip(shots, index) { i -> leave { goTo(i) } }
        ShotActionRow(removeLabel, remove, "Copy shot", copy, testingShot = testingShot, test = { onTestShot(shown) }, done = { leave(close) })
    }
    if (active) FineStepsTip(fineAim, fineAngle)
}

@Composable
internal fun ShotEditor(step: Step, bag: BagPosition, customBag: CustomBagPosition?, change: (Step) -> Unit,
    fineAim: FineSteps = rememberFineSteps(ProgramLevels.fineAim), fineAngle: FineSteps = rememberFineAngle(),
    header: @Composable () -> Unit, actions: @Composable () -> Unit) {
    val shown = ProgramLevels.supported(step)
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = colors.surface) {
        Box(contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 580.dp).fillMaxSize()) {
                header()
                FlightCourt(shown.speed, shown.angle, shown.heading, shown.spin, bag, customBag = customBag, target = shown.target)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ShotParameters(step, { change(ShotGeometry.follow(it, bag, customBag)) }, fineAim, fineAngle)
                }
                HorizontalDivider(color = colors.outlineVariant)
                actions()
            }
        }
    }
}

/** Shot [index] of [shots], between arrows to the shots before and after it. [goTo] takes a place from 0. */
@Composable
private fun ShotStrip(shots: Int, index: Int, goTo: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val current = index - 1
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ShotArrow(forward = false, enabled = current > 0) { goTo(current - 1) }
        Text(buildAnnotatedString {
            append("$index")
            withStyle(SpanStyle(color = colors.onSurfaceVariant)) { append(" / $shots") }
        }, Modifier.weight(1f).semantics { contentDescription = "Shot $index of $shots" },
            style = NumberStyle.Medium, color = colors.onSurface, textAlign = TextAlign.Center, maxLines = 1)
        ShotArrow(forward = true, enabled = current < shots - 1) { goTo(current + 1) }
    }
}

/** A round grey arrow button, as the app's other round buttons. */
@Composable
private fun ShotArrow(forward: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    FilledIconButton(onClick, Modifier.size(44.dp)
        .buttonFinish(enabled, colors.surfaceContainerHighest, CircleShape, interactions, grey = true),
        enabled = enabled, shape = CircleShape, interactionSource = interactions,
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Transparent,
            contentColor = colors.onSurface, disabledContainerColor = colors.onSurface.copy(alpha = .05f),
            disabledContentColor = colors.onSurface.copy(alpha = .28f))) {
        Icon(if (forward) Icons.AutoMirrored.Rounded.KeyboardArrowRight else Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
            if (forward) "Next shot" else "Previous shot")
    }
}

@Composable
internal fun ShotActionRow(removeLabel: String, remove: () -> Unit, copyLabel: String, copy: (() -> Unit)?,
    testingShot: Boolean, test: () -> Unit, done: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Keep "Test shot" on one line. Narrow phones drop its icon.
    BoxWithConstraints {
        val roomy = copy == null || maxWidth >= 400.dp
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(remove) { Icon(AdvancedIcons.Trash, removeLabel, tint = colors.primary) }
            copy?.let { IconButton(it) { Icon(Icons.Rounded.ContentCopy, copyLabel, tint = colors.onSurfaceVariant) } }
            SecondaryButton(if (testingShot) "Testing…" else "Test shot", test, Modifier.weight(1f),
                enabled = !testingShot, minHeight = 56.dp,
                contentPadding = PaddingValues(horizontal = if (testingShot) 6.dp else 12.dp),
                icon = when {
                    testingShot -> ({ CircularProgressIndicator(Modifier.size(18.dp), color = colors.primary, strokeWidth = 2.dp) })
                    roomy -> ({ Icon(LocalSport.current.icon, null, Modifier.size(18.dp)) })
                    else -> null
                })
            ColouredButton(done, colors.primary, colors.onPrimary,
                Modifier.weight(1f).heightIn(min = 56.dp), contentPadding = PaddingValues(6.dp)) {
                Icon(Icons.Rounded.Check, null)
                Spacer(Modifier.width(6.dp))
                ButtonLabel("Done", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
internal fun LiveTargetBadge(target: Int) {
    AnimatedContent(target, Modifier.padding(end = 4.dp).clearAndSetSemantics { contentDescription = "Target $target" },
        transitionSpec = { (fadeIn() + scaleIn(initialScale = .6f)) togetherWith fadeOut() }, label = "Target") {
        TargetBadge(it)
    }
}

@Composable
internal fun ShotParameters(step: Step, change: (Step) -> Unit, fineAim: FineSteps = rememberFineSteps(ProgramLevels.fineAim),
    fineAngle: FineSteps = rememberFineAngle(), onSliding: (String, Boolean) -> Unit = { _, _ -> }) {
    val levels = ProgramLevels
    val shown = levels.supported(step)
    val colors = MaterialTheme.colorScheme
    LevelSlider("Speed", shown.speed, levels.speed, onSliding = { onSliding("Speed", it) }, owner = step.id) { change(step.copy(speed = it)) }
    LevelSlider("Aim", shown.heading, levels.aim, "°", onSliding = { onSliding("Aim", it) }, fine = fineAim, owner = step.id) { change(step.copy(aim = it)) }
    LevelSlider("Angle", shown.angle, levels.angle, "°", onSliding = { onSliding("Angle", it) }, fine = fineAngle, owner = step.id) { change(step.copy(angle = it)) }
    LevelSlider("Spin", shown.spin, levels.spin, onSliding = { onSliding("Spin", it) }, owner = step.id) { change(step.copy(spin = it)) }
    HorizontalDivider(Modifier.padding(top = 2.dp, bottom = 8.dp), color = colors.outlineVariant)
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Count", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        CountButton(false, shown.count > levels.count.first, size = 40.dp) { change(step.copy(count = shown.count - 1)) }
        Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) {
            Text(shown.count.toString(), style = NumberStyle.Large)
        }
        CountButton(true, shown.count < levels.count.last, size = 40.dp) { change(step.copy(count = shown.count + 1)) }
    }
    FeedSlider(shown.feed, levels.feed, onSliding = { onSliding("Feed", it) }, owner = step.id) { change(step.copy(feed = it)) }
}

@Composable internal fun FeedSlider(feed: Int, levels: IntProgression = ProgramLevels.feed, enabled: Boolean = true,
    onSliding: (Boolean) -> Unit = {}, owner: Any? = null, change: (Int) -> Unit) {
    val text: ((Float) -> String)? = if (LocalFeedSeconds.current) { level -> "${ProgramLevels.seconds(level.roundToInt())}$SecondsUnit" }
        else null
    LevelSlider("Feed", feed, levels, enabled = enabled, onSliding = onSliding, text = text, owner = owner, change = change)
}

/**
 * Steps as soon as it is pressed, so a tap that drifts a little or turns into a scroll still counts. [click] must
 * check its own bounds, because a held button can step once more as [enabled] turns false.
 */
@Composable internal fun CountButton(increase: Boolean, enabled: Boolean,
    description: String = if (increase) "Increase Count" else "Decrease Count",
    size: Dp = 48.dp, iconSize: Dp = 24.dp, click: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(interactions, 1.08f)
    val haptics = LocalHapticFeedback.current
    val step by rememberUpdatedState(click)
    val canStep by rememberUpdatedState(enabled)
    val shape = MaterialTheme.shapes.small
    Box(Modifier.size(size).drawWithContent { scale(pressScale.value) { this@drawWithContent.drawContent() } }
        .clip(shape).background(if (enabled) colors.primaryContainer else colors.onSurface.copy(alpha = .12f), shape)
        .indication(interactions, ripple())
        .pointerInput(Unit) {
            coroutineScope {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!canStep) return@awaitEachGesture
                    down.consume()
                    val press = PressInteraction.Press(down.position)
                    launch { interactions.emit(press) }
                    step()
                    val held = launch {
                        delay(CountHoldMillis)
                        var gap = CountRepeatMillis
                        while (canStep) {
                            step()
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            delay(gap)
                            gap = (gap * 85 / 100).coerceAtLeast(CountFastestMillis)
                        }
                    }
                    val up = waitForUpOrCancellation()
                    held.cancel()
                    up?.consume()
                    launch { interactions.emit(if (up != null) PressInteraction.Release(press) else PressInteraction.Cancel(press)) }
                }
            }
        }
        .semantics(mergeDescendants = true) {
            role = Role.Button
            contentDescription = description
            if (!enabled) disabled()
            onClick { if (canStep) { step(); true } else false }
        }, contentAlignment = Alignment.Center) {
        Icon(if (increase) Icons.Rounded.Add else Icons.Rounded.Remove, null, Modifier.size(iconSize),
            tint = if (enabled) colors.onPrimaryContainer else colors.onSurface.copy(alpha = .38f))
    }
}

/** How long a stepper is held before it repeats, its first gap, and the shortest gap it speeds up to. */
private const val CountHoldMillis = 400L

private const val CountRepeatMillis = 170L

private const val CountFastestMillis = 35L

@Composable
internal fun BallLimitStepper(limit: Int?, change: (Int?) -> Unit, modifier: Modifier = Modifier, large: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    // Use the newest limit, so a held button counts on from where the last step left it.
    val latest by rememberUpdatedState(limit)
    val buttonSize = if (large) 48.dp else 40.dp
    Row(modifier, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (large) Arrangement.SpaceBetween else Arrangement.spacedBy(8.dp)) {
        CountButton(false, limit != null, "Fewer balls", buttonSize) { change(BallLimit.fewer(latest)) }
        // A fixed size, so nothing moves between Unlimited and a number.
        Box(Modifier.height(36.dp).widthIn(min = if (large) 0.dp else 92.dp)
            .semantics(mergeDescendants = true) { stateDescription = limit?.let { "$it balls" } ?: "Unlimited" },
            contentAlignment = Alignment.Center) {
            if (limit == null) Text("Unlimited", style = if (large) MaterialTheme.typography.titleLarge
                else MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant, maxLines = 1)
            else Text("$limit", style = if (large) NumberStyle.Large else NumberStyle.Medium, maxLines = 1)
        }
        CountButton(true, BallLimit.more(limit) != null, "More balls", buttonSize) { BallLimit.more(latest)?.let(change) }
    }
}

internal fun levelText(value: Float, unit: String): String {
    val size = abs(value)
    return (if (value < 0) "−" else "") + (if (size % 1f == 0f) "${size.toInt()}" else "$size") + unit
}

private fun levelLabel(text: String) = buildAnnotatedString {
    for (c in text) when (c) {
        '−' -> withStyle(NumberStyle.Minus) { append(c) }
        '.' -> withStyle(NumberStyle.Point) { append(c) }
        else -> append(c)
    }
}

private val LabelWidth = 84.dp

/** The small steps of a slider, which a tap on its number switches [on] and off. */
@Stable
internal class FineSteps(val values: List<Float>, on: Boolean = false) {
    var on by mutableStateOf(on)
    /** Where the slider's number is, for the tip that explains the tap. */
    var number by mutableStateOf<Rect?>(null)
    val step get() = values[1] - values[0]
}

@Composable
internal fun rememberFineSteps(values: List<Float>): FineSteps =
    rememberSaveable(values, saver = Saver({ it.on }, { FineSteps(values, it) })) { FineSteps(values) }

@Composable
internal fun rememberFineAngle(): FineSteps =
    rememberFineSteps(remember { ProgramLevels.fineAngle.map(Int::toFloat) })

@Composable internal fun LevelSlider(label: String, value: Int, levels: IntProgression, unit: String = "",
    enabled: Boolean = true, labelContent: (@Composable () -> Unit)? = null, onSliding: (Boolean) -> Unit = {},
    text: ((Float) -> String)? = null, fine: FineSteps? = null, owner: Any? = null, change: (Int) -> Unit) {
    val values = remember(levels) { levels.map(Int::toFloat) }
    LevelSlider(label, value.toFloat(), values, unit, enabled, labelContent, onSliding, text, fine, owner) { change(it.roundToInt()) }
}

/**
 * A scale of [values] that slides under a fixed window. With [fine], a tap on the number in the window zooms in to
 * smaller steps. A fine value between two [values] keeps a place of its own on the normal scale until [owner] changes.
 * The owner is the shot the slider belongs to: a scale that still moves when another one opens does not change it.
 */
@Composable internal fun LevelSlider(label: String, value: Float, values: List<Float>, unit: String = "",
    enabled: Boolean = true, labelContent: (@Composable () -> Unit)? = null, onSliding: (Boolean) -> Unit = {},
    text: ((Float) -> String)? = null, fine: FineSteps? = null, owner: Any? = null, change: (Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shown = text ?: { level -> levelText(level, unit) }
    val haptics = LocalHapticFeedback.current
    val latestValue by rememberUpdatedState(value)
    val zoomedIn = fine?.on == true
    val between = remember(owner) { object { var value: Float? = null } }
    if (fine != null && !zoomedIn && value !in values) between.value = value
    val extra = if (fine == null) null else between.value
    val scale = remember(values, extra) { if (extra == null || extra in values) values else (values + extra).sorted() }
    val active = if (zoomedIn) fine!!.values else scale
    // TalkBack moves by an even part of the range, so a scale with a place of its own counts places instead of degrees.
    val uneven = active === scale && scale.size != values.size
    fun switchSteps() {
        if (fine == null || !enabled) return
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (fine.on) between.value = latestValue.takeIf { it !in values }
        fine.on = !fine.on
    }
    val toggle: (() -> Unit)? = if (fine == null) null else ::switchSteps
    val fineLabel = fine?.let { "${levelText(it.step, unit)} mode" }
    // 0 is the normal scale and 1 the fine one.
    val zoom = animateFloatAsState(if (zoomedIn) 1f else 0f, tween(ZoomMillis, easing = FastOutSlowInEasing), label = "Zoom")
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)
        .graphicsLayer { alpha = if (enabled) 1f else .42f }
        .clearAndSetSemantics {
            contentDescription = label
            stateDescription = if (zoomedIn) "${shown(value)}, $fineLabel" else shown(value)
            if (!enabled) disabled()
            val between = (active.size - 2).coerceAtLeast(0)
            progressBarRangeInfo = if (uneven) ProgressBarRangeInfo(active.indexOf(value).toFloat(), 0f..active.lastIndex.toFloat(), between)
                else ProgressBarRangeInfo(value, active.first()..active.last(), between)
            setProgress { target ->
                if (!enabled) return@setProgress false
                val i = active.indices.minBy { abs((if (uneven) it.toFloat() else active[it]) - target) }
                if (active[i] != latestValue) change(active[i])
                true
            }
            if (toggle != null && enabled) onClick(if (zoomedIn) "Use default mode" else "Use $fineLabel") { toggle(); true }
        }, verticalAlignment = Alignment.CenterVertically) {
        if (labelContent != null) labelContent()
        else if (toggle == null) {
            Text(label, Modifier.width(LabelWidth).padding(end = 6.dp), style = MaterialTheme.typography.titleMedium, maxLines = 2)
        } else {
            Column(Modifier.width(LabelWidth).padding(end = 6.dp)
                .clickable(interactionSource = null, indication = null, enabled = enabled, onClick = toggle)) {
                Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                AnimatedVisibility(zoomedIn, enter = fadeIn(tween(ZoomMillis)) + expandVertically(tween(ZoomMillis), Alignment.Top),
                    exit = fadeOut(tween(ZoomMillis / 2)) + shrinkVertically(tween(ZoomMillis), Alignment.Top)) {
                    Text(fineLabel.orEmpty(), style = MaterialTheme.typography.labelMedium, color = colors.primary,
                        maxLines = 1, softWrap = false)
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).height(56.dp)) {
            val slot = (maxWidth / 5).coerceIn(48.dp, 64.dp)
            Box(Modifier.align(Alignment.Center).fillMaxWidth().height(40.dp)
                .background(colors.onSurface.copy(alpha = .065f), MaterialTheme.shapes.medium))
            val window = Modifier.align(Alignment.Center).size(slot, 48.dp)
            if (fine == null) {
                Box(window.background(colors.primaryContainer, MaterialTheme.shapes.small))
                LevelScale(value, values, shown, maxWidth, slot, enabled, owner, onSliding = onSliding, change = change)
            } else {
                val shape = MaterialTheme.shapes.small
                Box(window.onGloballyPositioned { fine.number = it.boundsInRoot() }.drawBehind {
                    // The window grows a little and gets an outline as it zooms in.
                    val grow = ZoomedWindowMargin.toPx() * zoom.value
                    val line = 1.5.dp.toPx()
                    inset(-grow, 0f) { drawOutline(shape.createOutline(size, layoutDirection, this), colors.primaryContainer) }
                    if (zoom.value > 0f) inset(line / 2 - grow, line / 2) {
                        drawOutline(shape.createOutline(size, layoutDirection, this), colors.primary, zoom.value, Stroke(line))
                    }
                })
                // Both scales move as one while it zooms: the normal steps spread out and the fine ones appear between them.
                val ratio = (values[1] - values[0]) / fine.step
                val normalShown by remember(fine) { derivedStateOf { zoom.value < 1f } }
                val fineShown by remember(fine) { derivedStateOf { zoom.value > 0f } }
                if (!zoomedIn || normalShown) key("normal", scale) {
                    LevelScale(value, scale, shown, maxWidth, slot, enabled, owner, active = !zoomedIn,
                        spread = { ratio.pow(zoom.value) }, visible = { 1f - zoom.value }, snug = { zoom.value }, onSliding = onSliding, onNumber = toggle, change = change)
                }
                if (zoomedIn || fineShown) key("fine") {
                    LevelScale(value, fine.values, shown, maxWidth, slot, enabled, owner, active = zoomedIn,
                        spread = { ratio.pow(zoom.value - 1f) }, visible = { ((zoom.value - .7f) / .3f).coerceAtLeast(0f) }, snug = { zoom.value }, onSliding = onSliding,
                        onNumber = toggle, change = change)
                }
            }
        }
    }
}

private const val ZoomMillis = 280

/** How far the window of a zoomed-in slider reaches past its slot on either side. */
private val ZoomedWindowMargin = 4.dp

/** Whether the tip about the fine steps still has to be shown, and what to do once it has been. */
internal class FineTip(val due: Boolean, val seen: () -> Unit)

internal val LocalFineTip = compositionLocalOf { FineTip(false) {} }

/** Shown once, over a shot editor: explains the tap on the numbers of [aim] and [angle], with one highlight around both. */
@Composable
internal fun FineStepsTip(aim: FineSteps, angle: FineSteps) {
    val tip = LocalFineTip.current
    if (!tip.due) return
    fun target(steps: FineSteps, name: String) = steps.number?.takeIf { !it.isEmpty }?.let {
        TipTarget(it, "Use ${levelText(steps.step, "°")} mode for $name") { tip.seen(); steps.on = true }
    }
    val targets = listOfNotNull(target(aim, "aim"), target(angle, "angle"))
    if (targets.isEmpty()) return
    val around = targets.map { it.bounds }.reduce { a, b ->
        Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))
    }
    androidx.activity.compose.BackHandler(onBack = tip.seen)
    FeatureTip(targets, around.inflate(with(LocalDensity.current) { 6.dp.toPx() }), "Fine-tune aim and angle",
        "Tap a selected number for finer control. Tap it again to go back to the default mode.", done = tip.seen)
}

/**
 * The sliding numbers of a [LevelSlider]. [spread] is the distance between two levels, in slots, and [visible] fades every
 * number but the one in the window. At 1, [snug] keeps the numbers clear of the window's outline. Only an [active] scale
 * can be moved. A tap in the window calls [onNumber].
 */
@Composable
private fun LevelScale(value: Float, values: List<Float>, shown: (Float) -> String, width: Dp, slot: Dp, enabled: Boolean,
    owner: Any?, active: Boolean = true, spread: () -> Float = { 1f }, visible: () -> Float = { 1f },
    snug: () -> Float = { 0f }, onSliding: (Boolean) -> Unit, onNumber: (() -> Unit)? = null, change: (Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val index = values.indexOf(value).takeIf { it >= 0 } ?: values.indices.minBy { abs(values[it] - value) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = index)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestChange by rememberUpdatedState(change)
    val latestSliding by rememberUpdatedState(onSliding)
    val latestValue by rememberUpdatedState(value)
    val latestActive by rememberUpdatedState(active)
    val latestOwner by rememberUpdatedState(owner)
    val reporting = remember { object { var owner = owner } }
    // Counts the scale's own animations, so the slider does not report the levels it passes.
    var moving by remember { mutableIntStateOf(0) }
    fun moveTo(i: Int) = scope.launch {
        moving++
        try { list.animateScrollToItem(i) } finally { moving-- }
    }
    fun pick(i: Int) {
        if (!enabled || !active) return
        val picked = values[i]
        if (picked != latestValue) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); latestChange(picked) }
        moveTo(i)
    }
    // How far from the middle of the window the last touch went down, in pixels.
    val touch = remember { object { var fromMiddle = Float.NaN } }
    Box(Modifier.fillMaxSize().zIndex(if (active) 1f else 0f).pointerInput(Unit) {
        awaitEachGesture {
            touch.fromMiddle = awaitFirstDown(requireUnconsumed = false, PointerEventPass.Initial).position.x - size.width / 2f
        }
    }) {
        val slotPx = with(LocalDensity.current) { slot.toPx() }
        val marginPx = with(LocalDensity.current) { ZoomedWindowMargin.toPx() }
        // The fractional index at the centre of the window.
        val position = { list.firstVisibleItemIndex + list.firstVisibleItemScrollOffset / slotPx }
        val centred by remember(slotPx) { derivedStateOf { position().roundToInt().coerceIn(values.indices) } }
        val scrolling = list.isScrollInProgress
        val sliding = active && scrolling && moving == 0
        LaunchedEffect(sliding) { if (latestActive) latestSliding(sliding) }
        DisposableEffect(Unit) { onDispose { if (latestActive) latestSliding(false) } }
        LaunchedEffect(list, values, slotPx) {
            snapshotFlow { centred }.collect { i ->
                if (latestActive && moving == 0 && reporting.owner == latestOwner && values[i] != latestValue) {
                    if (list.isScrollInProgress) latestSliding(true)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    latestChange(values[i])
                }
            }
        }
        // A fling from the shot before must stop here instead of changing this one.
        LaunchedEffect(owner) {
            if (reporting.owner == owner) return@LaunchedEffect
            moving++
            try {
                list.stopScroll()
                list.animateScrollToItem(index)
            } finally {
                reporting.owner = owner
                moving--
            }
        }
        // Follow outside changes, and go back to the value if the caller kept the old one.
        LaunchedEffect(index, scrolling, slotPx, active) { if (active && !scrolling && centred != index) moveTo(index) }
        LazyRow(Modifier.fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val fade = Brush.easedHorizontalGradient(0f to Color.Transparent, .2f to Color.Black,
                    .8f to Color.Black, 1f to Color.Transparent)
                onDrawWithContent {
                    drawContent()
                    drawRect(fade, blendMode = BlendMode.DstIn)
                }
            },
            state = list, userScrollEnabled = enabled && active, flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Center),
            contentPadding = PaddingValues(horizontal = (width - slot) / 2),
            verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(values) { i, level ->
                var textWidth by remember { mutableIntStateOf(0) }
                Box(Modifier.width(slot).fillMaxHeight()
                    .clickable(interactionSource = null, indication = null) {
                        // The window of a zoomed-in slider reaches into the slots beside it.
                        val inWindow = i == centred || abs(touch.fromMiddle) < slotPx / 2 + marginPx * snug()
                        touch.fromMiddle = Float.NaN
                        when {
                            inWindow && onNumber != null -> if (active) onNumber()
                            // While it zooms, the numbers are not yet where a tap would find them.
                            abs(spread() - 1f) < .15f -> pick(i)
                        }
                    }
                    .graphicsLayer {
                        val offset = i - position()
                        val apart = spread()
                        translationX = offset * (apart - 1f) * slotPx
                        val distance = abs(offset) * apart
                        val away = abs(offset).coerceAtMost(1f)
                        // Beside the window a wide number shrinks only on narrow phones, where it would touch the outline.
                        val room = slotPx * lerp(1f, 1.13f, away)
                        val fit = if (textWidth > room) room / textWidth else 1f
                        val scale = lerp(1f, .6f, away) * lerp(1f, fit, snug())
                        scaleX = scale
                        scaleY = scale
                        // The two scales of a zoom share the number in the window, so only the active one draws it.
                        val shownPart = if (i != centred) visible() else if (active) 1f else 0f
                        alpha = (1f - .22f * distance).coerceAtLeast(.25f) * shownPart
                        // Fade the text itself. An offscreen layer would clip a number wider than its slot.
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }, contentAlignment = Alignment.Center) {
                    Text(levelLabel(shown(level)), Modifier.wrapContentWidth(unbounded = true).onSizeChanged { textWidth = it.width },
                        style = NumberStyle.Large,
                        color = if (i == centred) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(widthDp = 360, heightDp = 720, showBackground = true)
@Composable
private fun ShotEditorPreview() = AdvancedTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        EditStep(Step(3, speed = 7, angle = 25, aim = 5f), 1, {}, {}, {}, BagPosition.BASELINE)
    }
}
