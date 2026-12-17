package y1.advanced.app.ui.drill

import y1.advanced.app.data.BagStyle
import y1.advanced.app.data.RunMode
import y1.advanced.app.data.Selection
import y1.advanced.app.data.cardDrill
import y1.advanced.app.data.TargetPreview
import y1.advanced.app.data.TrainingContext
import y1.advanced.app.ui.components.rememberPressScale
import y1.advanced.app.ui.components.TagLine
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.theme.DrillNameStyles
import y1.advanced.app.ui.theme.AdvancedRed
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SportsBaseball
import androidx.compose.material3.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

internal val SideViewHeight = 42.dp

/**
 * The selected drill on Home, below the training context: the name with where the bag stands under it and the landing
 * court on its right, as tall as those two, then a full-width line under all three. That line holds a quick shot's settings, or the
 * Dynamic tag and the drill's tags.
 */
@Composable
internal fun SelectionSummary(selection: Selection, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        val training = selection.training
        SelectedLine(training)
        if (training != null && training.size == 0) {
            EmptyTrainingRow(training)
            return@Column
        }
        val mode = selection.runMode
        val sport = selection.customBag?.sport ?: selection.placement.sport
        val bagStyle = LocalBagStyle.current
        // The side view stands on its own, where the grey ground's bottom was, so it lines up with the court's bottom.
        val sideView = bagStyle == BagStyle.Graphic && selection.customBag == null && selection.placement.x == 0f
        Layout({
            Column {
                SelectionName(selection.name, Modifier.weight(1f, fill = false))
                Row(Modifier.padding(top = if (sideView) 6.dp + 2 * BagFramePadding else 6.dp),
                    verticalAlignment = if (sideView) Alignment.Bottom else Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f, fill = false)) { FramedBagLine(selection, bagStyle) }
                    selection.balls?.let { BallLimitTag(it) }
                }
                selection.note?.let { Caption(it, Modifier.padding(top = 4.dp)) }
            }
            Box {
                if (mode != null) SelectionStats(selection.stats, mode)
                else if (selection.randomized || selection.tags.isNotEmpty()) {
                    DrillTagsRow(selection.randomized, selection.tags)
                }
            }
            LandingCourt(rememberSpots(selection), sport, palette = sport.homeLandingCourt(), dotRadius = HomeDotRadius)
        }, Modifier.fillMaxWidth()) { (details, footer, court), constraints ->
            val width = constraints.maxWidth
            val gap = 12.dp.roundToPx()
            // The name keeps clear of this column, so a long name takes two smaller lines and the court stays small.
            val column = minOf(width / 3, 112.dp.roundToPx())
            val textWidth = (width - column - gap).coerceAtLeast(0)
            val bottom = footer.measure(Constraints(maxWidth = width))
            val footerHeight = if (bottom.height == 0) 0 else bottom.height + 9.dp.roundToPx()
            val top = details.measure(Constraints(maxWidth = textWidth, maxHeight = constraints.maxHeight)
                .offset(vertical = -footerHeight))
            // The court runs from the top of the title's capitals to the bottom of the bag line, in its sport's
            // aspect ratio. Only a court held back by its width is centred.
            val inset = 3.dp.roundToPx()
            val preview = court.measure(Constraints(maxWidth = minOf(column, 84.dp.roundToPx()),
                maxHeight = (top.height - inset).coerceAtLeast(0)))
            val height = top.height + footerHeight
            layout(width, constraints.constrainHeight(height)) {
                top.placeRelative(0, 0)
                bottom.placeRelative(0, height - bottom.height)
                preview.placeRelative(width - preview.width, inset + (top.height - inset - preview.height) / 2)
            }
        }
    }
}

/** A step smaller than the drill cards' dots, for the smaller court. */
private val HomeDotRadius = 3.5.dp

/**
 * Where the bag stands. A custom or off-centre position shows the same small court with the bag and its aim as the save
 * dialog. A centred one is in the [style] chosen in Settings: the side view on its own, or the written line on a light
 * grey ground.
 */
@Composable
private fun FramedBagLine(selection: Selection, style: BagStyle) {
    if (selection.customBag != null || selection.placement.x != 0f) {
        return BagCourt(selection.placement, Modifier.widthIn(max = BagFrameMaxWidth).height(SideViewHeight),
            customBag = selection.customBag)
    }
    if (style == BagStyle.Graphic) return BagPositionLine(selection.placement, null, style)
    Box(Modifier.widthIn(max = BagFrameMaxWidth)
        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .06f), MaterialTheme.shapes.small)
        .padding(BagFramePadding)) {
        BagPositionLine(selection.placement, selection.customBag, style)
    }
}

/** Around the written bag line, inside its grey ground. */
private val BagFramePadding = 8.dp

/** Keeps a long custom bag summary from crowding out the name. */
private val BagFrameMaxWidth = 172.dp

/**
 * The largest of [SelectionNameStyles] that fits two lines without breaking a word, within the height Home gives it.
 * Home reads its least height to know when the machine must shrink. Two lines stay within [NameCap] when a size allows
 * it, so a two-line name takes a smaller size than a one-line name.
 */
@Composable
private fun SelectionName(name: String, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val local = LocalTextStyle.current
    val color = LocalContentColor.current
    val styles = remember(local) { SelectionNameStyles.map(local::merge) }
    val cap = with(LocalDensity.current) { NameCap.roundToPx() }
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

/** The most two lines of the name take, when a size allows it. */
private val NameCap = 52.dp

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

private fun markOf(selection: Selection) = if (selection.drill?.graph != null) dynamicMark else null

@Composable
private fun rememberSpots(selection: Selection): List<LandingSpot> {
    val source = remember(selection.drill, selection.preset) { selection.drill ?: selection.preset?.cardDrill() }
    return remember(source, selection.preset) { source?.let { cardLandingSpots(it, selection.preset) }.orEmpty() }
}

/** The tags, after the ones that always show: a quick shot's [mode] first, then the ball limit and Dynamic. */
@Composable
internal fun DrillTagsRow(dynamic: Boolean, tags: List<String>, modifier: Modifier = Modifier, balls: Int? = null,
    mode: RunMode? = null, expanded: Boolean = false, lines: Int = 1) {
    TagLine(tags, expanded, modifier, lines) {
        if (mode != null) ModeTag(mode)
        if (balls != null) BallLimitTag(balls)
        if (dynamic) DynamicTag()
    }
}

/** A quick shot's pattern, such as Single or Sweep. */
@Composable
internal fun ModeTag(mode: RunMode, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraSmall
    Text(mode.label, modifier.background(colors.surface, shape).border(1.dp, colors.outline, shape)
        .padding(horizontal = 8.dp, vertical = 3.dp)
        .semantics { contentDescription = "${mode.label} pattern" },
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
    progress: TrailProgress? = null, popIn: Boolean = false, onEdit: ((Int) -> Unit)? = null) {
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
        val tap = if (!dynamic && onEdit != null) {
            val interactions = remember { MutableInteractionSource() }
            val press by rememberPressScale(interactions, .92f)
            Modifier.graphicsLayer { scaleX = press; scaleY = press }.clip(CircleShape)
                .clickable(interactions, LocalIndication.current, role = Role.Button,
                    onClickLabel = "Edit shot ${i + 1}") { onEdit(i) }
        } else Modifier
        Box(tap.then(ring).then(if (popIn) Modifier.popIn(i) else Modifier)
            .onPlaced { val x = it.positionInParent().x.toInt(); spans[i] = x..x + it.size.width }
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
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Shuffle, "Dynamic, in random order", Modifier.size(24.dp), tint = colors.secondary)
            Spacer(Modifier.width(6.dp))
            ScrollingRow(targets.size, Modifier.weight(1f, fill = false), 5.dp, scroll) {
                targets.forEachIndexed { i, item -> pill(i, item) }
            }
        }
    } else ScrollingRow(targets.size, modifier, 3.dp, scroll) {
        targets.forEachIndexed { i, item ->
            if (i > 0) TrailArrow(if (popIn) Modifier.popIn(i) else Modifier)
            pill(i, item)
        }
    }
}

@Composable
internal fun TrailArrow(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f)
    Canvas(modifier.size(6.dp, 8.dp).clearAndSetSemantics {}) {
        drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width, size.height / 2); lineTo(0f, size.height); close() }, color)
    }
}

/**
 * The [index]th target pops up in turn when the trail first shows, the way the machine feeds them: it grows from small
 * with a slight overshoot and fades in.
 */
@Composable
private fun Modifier.popIn(index: Int): Modifier {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(PopInDelay + index * PopInStagger)
        shown.animateTo(1f, spring(dampingRatio = .5f, stiffness = Spring.StiffnessMedium))
    }
    return graphicsLayer {
        val t = shown.value
        scaleX = .35f + .65f * t
        scaleY = scaleX
        alpha = t.coerceIn(0f, 1f)
    }
}

private const val PopInDelay = 50L
private const val PopInStagger = 35L

/** Cheaper than a LazyRow inside every card. */
@Composable
private fun ScrollingRow(count: Int, modifier: Modifier, gap: Dp, scroll: ScrollState = rememberScrollState(),
    content: @Composable RowScope.() -> Unit) {
    Row(modifier.horizontalScroll(scroll).semantics { collectionInfo = CollectionInfo(1, count) },
        horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically, content = content)
}

/**
 * A quiet line above the name: SELECTED in red capitals and, for a training, a red training icon and its name. No
 * fill, so it does not compete with the red Start button.
 */
@Composable
private fun SelectedLine(training: TrainingContext?) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelMedium
    Row(Modifier.padding(bottom = 1.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("SELECTED", style = style.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp), color = AdvancedRed,
            maxLines = 1)
        if (training != null) {
            Text("\u2002·\u2002", style = style, color = colors.onSurfaceVariant.copy(alpha = .7f), maxLines = 1)
            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, "Training", Modifier.size(18.dp), tint = AdvancedRed)
            if (training.size > 0) {
                Text(training.name, Modifier.padding(start = 4.dp), style = style.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A training with no drills yet: its name, large, with a 0 drills tag. */
@Composable
private fun EmptyTrainingRow(training: TrainingContext) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(training.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        EmptyTrainingTag()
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

/**
 * The drill on the session screen: the top of a closed drill card (reusing [DrillCardFrame] and [DrillCardHeader],
 * with at most two rows of tags and no note icon), then below a short rule the targets, which follow [progress].
 * Tapping the card opens the 3D preview and bag setup sheet.
 */
@Composable
fun SelectionCard(selection: Selection, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
    progress: TrailProgress? = null, onEditTarget: ((Int) -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val mark = markOf(selection)
    val sport = selection.customBag?.sport ?: selection.placement.sport
    DrillCardFrame(sport = sport, mark = mark, modifier = modifier, onClick = onClick,
        clickLabel = "Preview drill and bag setup") {
        DrillCardHeader(selection.name, selection.placement, selection.customBag, rememberSpots(selection), sport,
            stats = if (selection.targets.isEmpty()) selection.stats else emptyList(), tags = selection.tags, mark = mark,
            mode = selection.runMode, balls = selection.balls, caption = selection.note)
        if (selection.targets.isNotEmpty() || selection.randomized) {
            HorizontalDivider(Modifier.padding(top = SectionGap).padding(horizontal = RuleInset),
                thickness = 1.dp, color = colors.outlineVariant)
            TargetTrail(selection.targets, selection.randomized, Modifier.padding(top = SectionGap),
                progress = progress, onEdit = onEditTarget)
        }
    }
}
