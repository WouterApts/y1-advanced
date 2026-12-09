package y1.advanced.app.ui.drill

import y1.advanced.app.data.Selection
import y1.advanced.app.data.TargetPreview
import y1.advanced.app.data.TrainingContext
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.SelectedBadge
import y1.advanced.app.ui.components.TagLine
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.DrillNameStyles
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.SelectionNameStyles
import y1.advanced.app.ui.theme.success
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SportsBaseball
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

internal val SideViewHeight = 42.dp

/** The side view's size beside the name on drill cards and Home, so both show the bag the same size. */
internal val CardSideViewHeight = 36.dp

internal val CardSideViewWidth = 150.dp

/** The selected drill or training: name, bag, targets or settings, and tags. */
@Composable
fun SelectionSummary(selection: Selection, modifier: Modifier = Modifier, chevron: Boolean = false, onHome: Boolean = false,
    onBagClick: (() -> Unit)? = null, labelColor: Color = Color.Unspecified, progress: TrailProgress? = null) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val label = selection.label.takeUnless { onHome }
    Column(modifier.fillMaxWidth()) {
        if (onHome) {
            val training = selection.training
            if (training == null) {
                SelectedBadge(Modifier.padding(bottom = 4.dp))
            } else {
                TrainingContextRow(training)
                if (training.size == 0) return@Column
            }
        }
        // Measured last, so the name grows into the height the rest leaves.
        Row(if (onHome) Modifier.weight(1f, fill = false) else Modifier, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (onHome) 40.dp else 12.dp)) {
            Column(Modifier.weight(1f)) {
                label?.let {
                    Text(it, style = type.labelMedium, color = labelColor.takeOrElse { colors.onSurfaceVariant }, maxLines = 1)
                }
                if (onHome) SelectionName(selection.name, Modifier.weight(1f, fill = false)) else DrillName(selection.name)
                selection.note?.takeIf { selection.targets.isNotEmpty() }?.let { Caption(it) }
            }
            val diagram = if (onHome) Modifier.width(CardSideViewWidth).height(CardSideViewHeight)
                else Modifier.weight(1f).height(SideViewHeight)
            val bagModifier = if (onBagClick != null) {
                diagram.clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClickLabel = "View bag setup", onClick = onBagClick)
            } else diagram
            BagCourt(selection.placement, bagModifier, labels = false, customBag = selection.customBag)
            if (chevron) Icon(Icons.Rounded.ChevronRight, null, tint = colors.onSurfaceVariant)
        }
        val showTrail = selection.targets.isNotEmpty() || selection.randomized
        if (showTrail) {
            TargetTrail(selection.targets, selection.randomized, Modifier.padding(top = if (onHome) 6.dp else 8.dp),
                progress = progress)
        }
        if (selection.targets.isEmpty()) selection.note?.let { Caption(it, Modifier.padding(top = 4.dp)) }
        if (selection.targets.isEmpty() && selection.stats.isNotEmpty()) {
            StatsRow(selection.stats, Modifier.padding(top = if (onHome) 8.dp else 10.dp))
        }
        if (selection.balls != null || selection.tags.isNotEmpty()) {
            DrillTagsRow(false, selection.tags, Modifier.padding(top = if (onHome) 7.dp else 8.dp),
                balls = selection.balls)
        }
    }
}

/**
 * The largest of [SelectionNameStyles] that fits two lines without breaking a word, within the height Home gives it.
 * Home reads its least height to know when the machine must shrink. The name stands no more than [NameOverhang] taller
 * than the bag preview beside it, so a two-line name takes a smaller size than a one-line name.
 */
@Composable
private fun SelectionName(name: String, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val local = LocalTextStyle.current
    val color = LocalContentColor.current
    val styles = remember(local) { SelectionNameStyles.map(local::merge) }
    val cap = with(LocalDensity.current) { (CardSideViewHeight + NameOverhang).roundToPx() }
    // The layout chosen while measuring, read while drawing.
    var shown by remember { mutableStateOf<TextLayoutResult?>(null) }
    val policy = remember(name, styles, measurer, cap) {
        object : MeasurePolicy {
            var last: Triple<Int, Int, TextLayoutResult>? = null
            fun fit(width: Int, room: Int) = last?.takeIf { it.first == width && it.second == room }?.third
                ?: measurer.fitName(name, styles, width, room, cap).also { last = Triple(width, room, it) }

            override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
                val text = fit(constraints.maxWidth, constraints.maxHeight)
                shown = text
                return layout(constraints.constrainWidth(text.size.width), constraints.constrainHeight(text.size.height)) {}
            }
            override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) =
                fit(width, 0).size.height
            override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) =
                fit(width, 0).size.height
            override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) =
                measurer.measure(name, styles.last(), maxLines = 1).size.width
            override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) =
                measurer.measure(name, styles.last(), maxLines = 1).size.width
        }
    }
    Layout(modifier.semantics { text = AnnotatedString(name) }.drawBehind { shown?.let { drawText(it, color) } },
        policy)
}

private val NameOverhang = 16.dp

/** A [room] of 0 gives the least height. Two whole lines within [cap] come first, when a size allows them. */
private fun TextMeasurer.fitName(name: String, styles: List<TextStyle>, width: Int, room: Int, cap: Int): TextLayoutResult {
    val bounds = Constraints(maxWidth = width)
    fun layout(style: TextStyle, lines: Int) =
        measure(name, style, TextOverflow.Ellipsis, maxLines = lines, constraints = bounds)
    // Every line ends between words, unless a word is wider than the line.
    fun TextLayoutResult.whole() = !hasVisualOverflow && (0 until lineCount - 1).none { line ->
        val end = getLineEnd(line)
        end in 1 until name.length && name[end - 1].isLetterOrDigit() && name[end].isLetterOrDigit()
    }
    val small = styles.filter { it.fontSize <= DrillNameStyles.first().fontSize }
    val least = small.firstNotNullOfOrNull { style -> layout(style, 2).takeIf { it.whole() && it.size.height <= cap } }
        ?: small.firstNotNullOfOrNull { style -> layout(style, 2).takeIf { it.whole() } }
        ?: small.firstNotNullOfOrNull { style -> layout(style, 2).takeIf { !it.hasVisualOverflow } }
    if (least != null) {
        val limit = minOf(room, maxOf(cap, least.size.height))
        if (limit <= least.size.height) return least
        return styles.firstNotNullOfOrNull { style -> layout(style, 2).takeIf { it.whole() && it.size.height <= limit } }
            ?: least
    }
    return small.firstNotNullOfOrNull { style -> layout(style, 3).takeIf { !it.hasVisualOverflow && it.size.height <= room } }
        ?: layout(small.last(), if (layout(small.last(), 3).size.height <= room) 3 else 2)
}

@Composable
internal fun DrillTagsRow(dynamic: Boolean, tags: List<String>, modifier: Modifier = Modifier, balls: Int? = null,
    builtIn: Boolean = false, expanded: Boolean = false) {
    TagLine(tags, expanded, modifier) {
        if (balls != null) BallLimitTag(balls)
        if (builtIn) BuiltInTag()
        if (dynamic) DynamicTag()
    }
}

@Composable
internal fun BuiltInTag(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraSmall
    Text("Built-in", modifier.background(colors.surface, shape).border(1.dp, colors.outline, shape)
        .padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall, color = colors.onSurface, maxLines = 1)
}

@Composable
internal fun BallLimitTag(balls: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.background(colors.surfaceContainerHigh, MaterialTheme.shapes.extraSmall)
        .padding(start = 5.dp, end = 7.dp, top = 2.dp, bottom = 2.dp)
        .semantics(mergeDescendants = true) { contentDescription = "$balls balls" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(Icons.Rounded.SportsBaseball, null, Modifier.size(14.dp), tint = colors.onSurfaceVariant)
        Text("$balls", style = NumberStyle.Badge, color = colors.onSurface, maxLines = 1)
    }
}

/**
 * [next] is the target the Y1 feeds next, and [fed] is how many of its balls have gone. [played] are the targets done
 * in this pass.
 */
data class TrailProgress(val next: Int?, val fed: Int = 0, val played: Set<Int> = emptySet(), val feeding: Boolean = false)

@Composable
internal fun TargetTrail(targets: List<TargetPreview>, dynamic: Boolean, modifier: Modifier = Modifier, active: Int? = null,
    progress: TrailProgress? = null) {
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    // Pill positions, used to scroll the active pill into view.
    val spans = remember(targets) { HashMap<Int, IntRange>() }
    val margin = with(LocalDensity.current) { 28.dp.roundToPx() }
    val focus = progress?.next ?: active
    LaunchedEffect(focus, targets) {
        val span = focus?.let(spans::get) ?: return@LaunchedEffect
        val view = scroll.viewportSize
        val to = when {
            span.first - margin < scroll.value -> span.first - margin
            span.last + margin > scroll.value + view -> span.last + margin - view
            else -> return@LaunchedEffect
        }
        scroll.animateScrollTo(to.coerceIn(0, scroll.maxValue))
    }
    val pill: @Composable (Int, TargetPreview) -> Unit = { i, item ->
        val next = progress != null && i == progress.next
        val played = progress != null && i in progress.played
        val previewing = progress == null && i == active
        // In a session every badge keeps room for "3/3", so a rising count never moves the row.
        val ball = progress?.let { if (next) it.fed else 0 }
        val ring = when {
            next -> Modifier.nextRing(progress!!.feeding)
            previewing -> Modifier.border(2.dp, colors.primary, CircleShape)
            else -> Modifier
        }
        Box(ring.onPlaced { val x = it.positionInParent().x.toInt(); spans[i] = x..x + it.size.width }
            .semantics {
                when {
                    next -> stateDescription = if (ball != null && ball > 0 && item.count > 1) "Next, ball ${ball + 1} of ${item.count}" else "Next"
                    played -> stateDescription = "Played"
                    previewing -> stateDescription = "Playing in the preview"
                }
            }) {
            TargetPreviewChip(item, ball = ball, played = played)
        }
    }
    if (dynamic) {
        Row(modifier.border(1.dp, colors.secondary, CircleShape).padding(start = 7.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Shuffle, "Dynamic, in random order", Modifier.size(24.dp), tint = colors.secondary)
            Spacer(Modifier.width(6.dp))
            ScrollingRow(targets.size, Modifier.weight(1f, fill = false), 5.dp, scroll) {
                targets.forEachIndexed { i, item -> pill(i, item) }
            }
        }
    } else ScrollingRow(targets.size, modifier, 3.dp, scroll) {
        targets.forEachIndexed { i, item ->
            if (i > 0) TrailArrow()
            pill(i, item)
        }
    }
}

@Composable
internal fun TrailArrow() {
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f)
    Canvas(Modifier.size(6.dp, 8.dp).clearAndSetSemantics {}) {
        drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width, size.height / 2); lineTo(0f, size.height); close() }, color)
    }
}

/** Cheaper than a LazyRow inside every card. */
@Composable
private fun ScrollingRow(count: Int, modifier: Modifier, gap: Dp, scroll: ScrollState = rememberScrollState(),
    content: @Composable RowScope.() -> Unit) {
    Row(modifier.horizontalScroll(scroll).semantics { collectionInfo = CollectionInfo(1, count) },
        horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun TrainingContextRow(training: TrainingContext) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val hasDrills = training.size > 0
    Row(Modifier.padding(bottom = if (hasDrills) 4.dp else 0.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SelectedBadge()
        Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, "Training", Modifier.size(18.dp), tint = colors.primary)
            Text(training.name, style = if (hasDrills) type.titleSmall else type.titleLarge, color = colors.onSurface,
                maxLines = if (hasDrills) 1 else 2, overflow = TextOverflow.Ellipsis)
        }
        if (!hasDrills) EmptyTrainingTag()
    }
}

@Composable
private fun EmptyTrainingTag() {
    val colors = MaterialTheme.colorScheme
    Text("0 drills", Modifier.background(colors.surfaceContainerHigh, MaterialTheme.shapes.extraSmall)
        .padding(horizontal = 7.dp, vertical = 2.dp),
        style = NumberStyle.Badge, color = colors.onSurfaceVariant, maxLines = 1)
}

@Composable
internal fun TrainingProgressBar(size: Int, current: Int, done: Set<Int>, modifier: Modifier = Modifier,
    doneColor: Color = MaterialTheme.colorScheme.success, currentColor: Color = AdvancedRed,
    trackColor: Color = MaterialTheme.colorScheme.outlineVariant) {
    val played = done.size
    Row(modifier.fillMaxWidth().height(4.dp).clearAndSetSemantics {
        contentDescription = "Drill ${current + 1} of $size" + if (played > 0) ", $played played" else ""
    }, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(size) { i ->
            val fill = when {
                i == current -> currentColor
                i in done -> doneColor
                else -> trackColor
            }
            Box(Modifier.weight(1f).fillMaxHeight().background(fill, CircleShape))
        }
    }
}

@Composable
internal fun DynamicTag(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraSmall
    Row(modifier.background(colors.secondaryContainer, shape).border(1.dp, colors.secondary, shape)
        .padding(start = 6.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(Icons.Rounded.Shuffle, null, Modifier.size(14.dp), tint = colors.secondary)
        Text("Dynamic", style = MaterialTheme.typography.labelSmall, color = colors.secondary, maxLines = 1)
    }
}

@Composable
private fun Modifier.nextRing(pulsing: Boolean): Modifier {
    val color = MaterialTheme.colorScheme.primary
    val alpha = if (pulsing) rememberInfiniteTransition("next target").animateFloat(.3f, 1f,
        infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse), "ring") else null
    // On its own layer, so each frame of the pulse redraws only this pill.
    return graphicsLayer().drawWithContent {
        drawContent()
        val stroke = 2.dp.toPx()
        drawRoundRect(color.copy(alpha = alpha?.value ?: 1f), Offset(stroke / 2, stroke / 2),
            Size(size.width - stroke, size.height - stroke), CornerRadius((size.height - stroke) / 2), style = Stroke(stroke))
    }
}

@Composable
internal fun TargetPreviewChip(item: TargetPreview, ball: Int? = null, played: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val description = if (item.count > 1) "Target ${item.target}, ${item.count} balls" else "Target ${item.target}"
    val fill = if (played) colors.primary else colors.primaryContainer
    val ink = if (played) colors.onPrimary else colors.onPrimaryContainer
    if (item.count <= 1) {
        Box(Modifier.size(30.dp).background(fill, CircleShape)
            .semantics(mergeDescendants = true) { contentDescription = description },
            contentAlignment = Alignment.Center) {
            Text(item.target.toString(), color = ink, style = NumberStyle.Pill)
        }
    } else {
        Row(Modifier.height(30.dp).background(fill, CircleShape)
            .padding(start = 9.dp, end = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.target.toString(), color = ink, style = NumberStyle.Pill)
            val style = NumberStyle.Badge
            val badgeWidth = if (ball == null) 22.dp else {
                val measurer = rememberTextMeasurer()
                with(LocalDensity.current) { measurer.measure("${item.count}/${item.count}", style).size.width.toDp() + 10.dp }
            }
            Box(Modifier.height(22.dp).widthIn(min = badgeWidth)
                .background(if (played) colors.onPrimary.copy(alpha = .24f) else colors.surface, CircleShape)
                .padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
                Text(if (ball != null && ball > 0) "$ball/${item.count}" else "${item.count}×",
                    color = ink, style = style)
            }
        }
    }
}

@Composable
fun SelectionCard(selection: Selection, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
    onBagClick: (() -> Unit)? = null, labelColor: Color = Color.Unspecified, progress: TrailProgress? = null,
    footer: (@Composable () -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)) {
            SelectionSummary(selection, chevron = onClick != null, onBagClick = onBagClick,
                labelColor = labelColor, progress = progress)
            footer?.let {
                HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 8.dp), color = colors.outlineVariant)
                it()
            }
        }
    }
    val shape = MaterialTheme.shapes.large
    val border = BorderStroke(1.dp, colors.outlineVariant)
    if (onClick != null) Surface(onClick, modifier, shape = shape, border = border) { content() }
    else Surface(modifier, shape = shape, border = border) { content() }
}
