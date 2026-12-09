package y1.advanced.app.ui.drill

import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Preset
import y1.advanced.app.data.Step
import y1.advanced.app.data.TargetPreview
import y1.advanced.app.data.cardTargets
import y1.advanced.app.data.shotStats
import y1.advanced.app.ui.components.ActionMenu
import y1.advanced.app.ui.components.ActionMenuDivider
import y1.advanced.app.ui.components.ActionMenuItem
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.ColouredButton
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.bobKeyframes
import y1.advanced.app.ui.components.rememberPressScale
import y1.advanced.app.ui.library.presetPreviewShots
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.DrillNameStyles
import y1.advanced.app.ui.theme.NumberStyle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * One card for a drill, used on My Drills and in trainings. A press scales the card instead of showing a ripple,
 * because a ripple does not follow the corners as the card opens. Only the first value of [arriving] counts.
 * [selectedEdge] draws a [selected] card's edge in the primary colour; screen readers hear [selectedLabel] either way.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DrillCard(drill: Drill, selected: Boolean, expanded: Boolean, toggle: () -> Unit,
    modifier: Modifier = Modifier, preset: Preset? = null, inlinePreview: Boolean = false,
    selectedLabel: String = "Selected", selectedEdge: Boolean = true, toggleLabel: String? = null, arriving: Boolean = false,
    onLongClick: (() -> Unit)? = null, longClickLabel: String? = null, balls: Int? = null,
    actions: (@Composable RowScope.(previewShown: Boolean) -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val dynamic = drill.graph != null
    val single = drill.steps.isEmpty() && !dynamic
    val stats = remember(drill, preset) { if (single) shotStats(preset?.shots ?: listOfNotNull(drill.shot)) else emptyList() }
    val targets = remember(drill) { cardTargets(drill) }
    val previewShown = inlinePreview && drill.runnable
    val interactions = remember { MutableInteractionSource() }
    val press by rememberPressScale(interactions, CardPressScale)
    val (arrival, lift) = rememberArrival(arriving)
    val shape = MaterialTheme.shapes.large
    var playing by remember(drill.id) { mutableStateOf<PreviewVisit?>(null) }
    LaunchedEffect(expanded) { if (!expanded) playing = null }
    val active = playing?.takeIf { expanded && previewShown }?.let { playingIndex(it, targets, dynamic) }
    val marked = selected && selectedEdge
    val borderWidth = when {
        expanded -> 2.dp
        marked -> 1.5.dp
        else -> 1.dp
    }
    val borderColor = when {
        marked -> colors.primary
        expanded -> colors.outline
        else -> colors.outlineVariant
    }
    val elevation = if (expanded) 4.dp else 0.dp
    Surface(modifier.graphicsLayer { scaleX = press; scaleY = press; translationY = lift.value.dp.toPx() }
        .drawWithContent {
            drawContent()
            if (arrival.value > 0f) drawArrivalEdge(shape, colors.secondary.copy(alpha = arrival.value))
        }, shape = shape, shadowElevation = elevation, border = BorderStroke(borderWidth, borderColor)) {
        Column(Modifier.fillMaxWidth()
            .drawBehind { if (arrival.value > 0f) drawRect(colors.secondaryContainer.copy(alpha = arrival.value * ArrivalWash)) }
            .combinedClickable(interactions, indication = null,
            onClickLabel = toggleLabel ?: if (expanded) "Hide actions" else "Show actions", onClick = toggle,
            onLongClickLabel = longClickLabel, onLongClick = onLongClick)
            .semantics { if (selected) stateDescription = selectedLabel }
            .padding(14.dp)) {
            val name = drill.name.ifBlank { "Untitled drill" }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) { DrillName(name) }
                BagCourt(drill.placement, Modifier.width(CardSideViewWidth).height(CardSideViewHeight), labels = false,
                    customBag = drill.customBag)
            }
            val trail = targets.isNotEmpty() || dynamic
            when {
                stats.isNotEmpty() -> StatsRow(stats, Modifier.padding(top = SectionGap))
                trail -> TargetTrail(targets, dynamic, Modifier.padding(top = SectionGap), active)
            }
            val builtIn = preset != null
            if (builtIn || balls != null || drill.tags.isNotEmpty()) {
                DrillTagsRow(false, drill.tags, Modifier.padding(top = if (stats.isNotEmpty() || trail) 8.dp else SectionGap),
                    balls = balls, builtIn = builtIn, expanded = expanded)
            }
            if (actions != null) {
                // Animate the gap together with the buttons, so the gap reaches zero before the row disappears.
                AnimatedVisibility(expanded, enter = expandVertically(CardSize, Alignment.Top) + fadeIn(CardFade),
                    exit = shrinkVertically(CardSize, Alignment.Top) + fadeOut(CardFade)) {
                    Column(Modifier.fillMaxWidth()) {
                        if (previewShown) {
                            InlineDrillPreview(drill, preset, Modifier.padding(top = SectionGap)) { playing = it.visit }
                        }
                        Row(Modifier.padding(top = SectionGap).height(CardActionHeight),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically) { actions(previewShown) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LibraryDrillCard(drill: Drill, selected: Boolean, expanded: Boolean, inlinePreview: Boolean,
    toggle: () -> Unit, edit: () -> Unit, duplicate: () -> Unit, start: (Long) -> Unit, delete: () -> Unit,
    addToTraining: () -> Unit, arriving: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    DrillCard(drill, selected, expanded, toggle, inlinePreview = inlinePreview, selectedLabel = "Selected for training",
        selectedEdge = false, arriving = arriving, onLongClick = duplicate, longClickLabel = "Copy drill") { previewShown ->
        DrillMenu(drill.name.ifBlank { "Untitled drill" }, addToTraining, duplicate, delete)
        if (!previewShown) DrillPreviewButton(drill, start = start)
        SecondaryButton("Edit", edit, Modifier.weight(1f), minHeight = CardActionHeight) {
            Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
        }
        ColouredButton({ start(Random.nextLong()) }, colors.primary, colors.onPrimary,
            Modifier.weight(1f).height(CardActionHeight), enabled = drill.runnable) {
            Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(4.dp))
            Text("Start", style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** A quick shot's settings, each label over its value. The pattern's name gets twice the room. */
@Composable
internal fun StatsRow(stats: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth()) {
        stats.forEach { (label, value) ->
            Column(Modifier.weight(if (label == "Pattern") 2f else 1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
                Text(value, style = NumberStyle.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun DrillMenu(name: String, addToTraining: () -> Unit, duplicate: () -> Unit, delete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) {
            Icon(Icons.Rounded.MoreVert, "More actions for $name", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ActionMenu(open, { open = false }) {
            ActionMenuItem("Add to training", Icons.AutoMirrored.Rounded.PlaylistAdd, { open = false; addToTraining() })
            ActionMenuItem("Copy", Icons.Rounded.ContentCopy, { open = false; duplicate() })
            ActionMenuDivider()
            ActionMenuItem("Delete", AdvancedIcons.Trash, { open = false; delete() }, destructive = true)
        }
    }
}

@Composable
internal fun DrillName(name: String) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val style = DrillNameStyles.firstOrNull {
            !measurer.measure(name, it, maxLines = 2, constraints = constraints).hasVisualOverflow
        } ?: DrillNameStyles.last()
        Text(name, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private fun playingIndex(visit: PreviewVisit, targets: List<TargetPreview>, dynamic: Boolean): Int? =
    if (dynamic) targets.indexOfFirst { it.target == visit.target.target }.takeIf { it >= 0 } else visit.stepIndex

@Composable
internal fun DrillPreviewPanel(drill: Drill, preset: Preset?, inlinePreview: Boolean, modifier: Modifier = Modifier,
    previewHeight: Dp = InlinePreviewHeight, alignment: Alignment.Horizontal = Alignment.Start) {
    val dynamic = drill.graph != null
    val single = drill.steps.isEmpty() && !dynamic
    val stats = remember(drill, preset) { if (single) shotStats(preset?.shots ?: listOfNotNull(drill.shot)) else emptyList() }
    val targets = remember(drill) { cardTargets(drill) }
    val previewShown = inlinePreview && drill.runnable
    var playing by remember(drill.id) { mutableStateOf<PreviewVisit?>(null) }
    val active = playing?.takeIf { previewShown }?.let { playingIndex(it, targets, dynamic) }
    Column(modifier, horizontalAlignment = alignment) {
        when {
            stats.isNotEmpty() -> StatsRow(stats)
            targets.isNotEmpty() || dynamic -> TargetTrail(targets, dynamic, active = active)
        }
        if (previewShown) {
            InlineDrillPreview(drill, preset, Modifier.padding(top = SectionGap), previewHeight) { playing = it.visit }
        }
    }
}

@Composable
private fun InlineDrillPreview(drill: Drill, preset: Preset?, modifier: Modifier = Modifier,
    height: Dp = InlinePreviewHeight, onShot: (PreviewShot) -> Unit) {
    val endless = remember(drill) { endlessPreview(drill) }
    val shots = remember(drill, preset, endless) { endless?.shots ?: cardPreviewShots(drill, preset, Random.Default) }
    if (shots.isEmpty()) return
    PresetFlightCourt(shots, drill.placement,
        modifier.fillMaxWidth().height(height), customBag = drill.customBag,
        compactHeight = true, horizontalOnly = true, next = endless?.next, onShot = onShot, shape = MaterialTheme.shapes.small)
}

internal fun cardPreviewShots(drill: Drill, preset: Preset?, random: Random): List<PreviewShot> =
    preset?.let(::presetPreviewShots) ?: drillPreviewShots(drill, random)

internal fun cardOpenExtra(inlinePreview: Boolean, drill: Drill?): Dp {
    val preview = if (inlinePreview && drill?.runnable == true) InlinePreviewHeight + SectionGap else 0.dp
    return CardActionHeight + SectionGap + preview
}

/** [closingAbove] is the height that a card above gives back as it closes. */
internal fun CoroutineScope.revealOpening(list: LazyListState, key: Any, opening: Float, closingAbove: Float) {
    val layout = list.layoutInfo
    val item = layout.visibleItemsInfo.firstOrNull { it.key == key } ?: return
    val overflow = item.offset - closingAbove + item.size + opening - (layout.viewportEndOffset - layout.afterContentPadding)
    if (overflow <= 0) return
    launch {
        list.animateScrollBy(overflow, tween(CardMillis, easing = FastOutSlowInEasing))
        // At the end of the list, the scroll can only follow the card as it grows. A card that grows late, such as one
        // that composes its 3D preview for the first time, stays partly hidden, so scroll to show the rest.
        delay(CardMillis.toLong())
        val now = list.layoutInfo
        val opened = now.visibleItemsInfo.firstOrNull { it.key == key } ?: return@launch
        val hidden = opened.offset + opened.size - (now.viewportEndOffset - now.afterContentPadding)
        val room = opened.offset - now.viewportStartOffset
        val more = minOf(hidden, room)
        if (more > 0) list.animateScrollBy(more.toFloat(), tween(CardMillis, easing = FastOutSlowInEasing))
    }
}

/** Only the first value of [arriving] counts. */
@Composable
internal fun rememberArrival(arriving: Boolean): Pair<Animatable<Float, AnimationVector1D>, Animatable<Float, AnimationVector1D>> {
    val arrives = remember { arriving }
    val arrival = remember { Animatable(if (arrives) 1f else 0f) }
    val lift = remember { Animatable(0f) }
    if (arrives) LaunchedEffect(Unit) {
        launch { lift.animateTo(0f, bobKeyframes(wait = ArrivalWait, height = 4f)) }
        arrival.animateTo(0f, tween(ArrivalFade, delayMillis = ArrivalHold, easing = LinearOutSlowInEasing))
    }
    return arrival to lift
}

internal fun DrawScope.drawArrivalEdge(shape: Shape, color: Color) {
    val edge = ArrivalEdge.toPx()
    val half = edge / 2
    val corner = (shape.createOutline(size, layoutDirection, this) as? Outline.Rounded)
        ?.roundRect?.topLeftCornerRadius ?: CornerRadius.Zero
    drawRoundRect(color, Offset(half, half), Size(size.width - edge, size.height - edge),
        CornerRadius((corner.x - half).coerceAtLeast(0f), (corner.y - half).coerceAtLeast(0f)), style = Stroke(edge))
}

private const val ArrivalWait = 260

private const val ArrivalHold = 900

private const val ArrivalFade = 1100

internal const val DrillArrivalMillis = ArrivalHold + ArrivalFade

private val ArrivalEdge = 2.dp

internal const val ArrivalWash = .55f

internal const val CardMillis = 220

private val CardSize = tween<IntSize>(CardMillis, easing = FastOutSlowInEasing)

private val CardFade = tween<Float>(CardMillis, easing = FastOutSlowInEasing)

internal val CardActionHeight = 48.dp

private val SectionGap = 10.dp

private val InlinePreviewHeight = 190.dp

private const val CardPressScale = .98f

@Preview(showBackground = true, widthDp = 410, heightDp = 860)
@Composable private fun DrillCardsPreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    val sequence = Drill("Baseline Cross", bagPosition = BagPosition.BASELINE, tags = listOf("Warmup", "Baseline"),
        steps = listOf(Step(13, count = 2), Step(11), Step(15, count = 2)))
    val single = Drill("Deep Topspin", bagPosition = BagPosition.BASELINE, shot = BasicShot(speed = 7, angle = 20, spin = 2))
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DrillCard(sequence, selected = true, expanded = false, toggle = {})
        DrillCard(single, selected = false, expanded = false, toggle = {})
    }
} }
