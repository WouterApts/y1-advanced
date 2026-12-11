package y1.advanced.app.ui.drill

import y1.advanced.app.data.CourtSide
import y1.advanced.app.data.Selection
import y1.advanced.app.data.cardDrill
import y1.advanced.app.data.TargetPreview
import y1.advanced.app.data.TrainingContext
import y1.advanced.app.ui.components.RedBadge
import y1.advanced.app.ui.components.TagLine
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.TagLineGap
import y1.advanced.app.ui.theme.DrillNameStyles
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.shotCourt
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
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

internal val SideViewHeight = 42.dp

/**
 * The selected drill on Home, as the top of a closed drill card with the court always on the left, whichever side the
 * drill cards use. It is always as tall as the court: the name starts level with the court's top and the tags end level
 * with its bottom, in as many lines as fit, at most two. A training's name, with which of its drills Start plays, goes
 * under the drill's name. It sits in one sheet with Start, so it needs no SELECTED badge.
 */
@Composable
internal fun SelectionSummary(selection: Selection, modifier: Modifier = Modifier) {
    val training = selection.training
    if (training != null && training.size == 0) return TrainingContextRow(training, modifier)
    // Home has no card to draw a fade, an edge or a tint on, and the name keeps the top line, so a dynamic drill shows
    // the tag unless the badge on the court is chosen.
    val mark = markOf(selection)?.let { if (it == DynamicMark.CourtBadge) it else DynamicMark.Tag }
    val sport = selection.customBag?.sport ?: selection.placement.sport
    val stats = if (selection.targets.isEmpty()) selection.stats else emptyList()
    val spots = rememberSpots(selection)
    val palette = sport.homeLandingCourt()
    val bagStyle = LocalBagStyle.current
    val builtIn = selection.preset != null
    val dynamicTag = mark == DynamicMark.Tag
    val hasTags = builtIn || selection.balls != null || dynamicTag || selection.tags.isNotEmpty()
    HomeSummaryLayout(selection.name, modifier.fillMaxWidth(),
        court = {
            Box {
                LandingCourt(spots, sport, Modifier.width(CardCourtWidth), palette)
                if (mark == DynamicMark.CourtBadge) {
                    DynamicBadge(Modifier.align(Alignment.BottomStart).offset(x = -BadgeOverhang, y = BadgeOverhang))
                }
            }
        },
        details = {
            Column {
                training?.let { TrainingContextRow(it, Modifier.padding(top = 2.dp)) }
                BagPositionLine(selection.placement, selection.customBag, bagStyle, Modifier.padding(top = 4.dp))
                if (stats.isNotEmpty()) StatsRow(stats, Modifier.padding(top = HomeStatsGap), fit = true)
                selection.note?.let { Caption(it, Modifier.padding(top = 4.dp)) }
            }
        },
        tags = if (!hasTags) null else { lines ->
            DrillTagsRow(dynamicTag, selection.tags, balls = selection.balls, builtIn = builtIn, lines = lines)
        })
}

/**
 * [name] over [details], beside [court], and the [tags] at the bottom, all as tall as the court. The name takes the
 * largest of [DrillNameStyles] that fits on two lines, at most [CardNameTwoLines] when it needs both, as on the drill
 * cards. When the tags would not get a line, it may go up to [CardNameShrink] steps smaller, and further, down to one
 * line, when the details would not fit. Only a selection that still does not fit makes it taller than the court.
 */
@Composable
private fun HomeSummaryLayout(name: String, modifier: Modifier, court: @Composable () -> Unit,
    details: @Composable () -> Unit, tags: (@Composable (lines: Int) -> Unit)?) {
    val measurer = rememberTextMeasurer()
    val color = LocalContentColor.current
    // The name's lines, chosen while measuring and read while drawing.
    var shown by remember { mutableStateOf<TextLayoutResult?>(null) }
    val title = remember(name) {
        @Composable { Box(Modifier.semantics { text = AnnotatedString(name) }.drawBehind { shown?.let { drawText(it) } }) }
    }
    // An unseen line of tags, to measure how tall each line is.
    val tagSizer = remember(tags) { tags?.let { @Composable { Box(Modifier.clearAndSetSemantics {}) { it(1) } } } }
    SubcomposeLayout(modifier) { constraints ->
        val gap = CardHeaderGap.roundToPx()
        val courtPlaced = subcompose(HomeSlot.Court, court).first().measure(Constraints())
        val height = courtPlaced.height
        val width = (constraints.maxWidth - courtPlaced.width - gap).coerceAtLeast(0)
        val column = Constraints(maxWidth = width)
        val detailsPlaced = subcompose(HomeSlot.Details, details).first().measure(column)
        val tagGap = HomeTagGap.roundToPx()
        val tagLine = tagSizer?.let { subcompose(HomeSlot.TagSizer, it).first().measure(column).height }
        fun lines(i: Int, max: Int = 2) = measurer.measure(name, DrillNameStyles[i].copy(color = color),
            TextOverflow.Ellipsis, maxLines = max, constraints = column)
        val last = DrillNameStyles.lastIndex
        val fits = DrillNameStyles.indices.firstOrNull { !lines(it).hasVisualOverflow } ?: last
        val start = if (lines(fits).lineCount > 1) maxOf(fits, CardNameTwoLines) else fits
        val room = height - detailsPlaced.height
        val oneTagLine = tagLine?.let { it + tagGap } ?: 0
        val text = (start..minOf(start + CardNameShrink, last)).firstOrNull { lines(it).size.height + oneTagLine <= room }
            ?.let { lines(it) }
            ?: (start..last).firstOrNull { lines(it).size.height <= room }?.let { lines(it) }
            ?: lines(last, max = 1)
        shown = text
        val titlePlaced = subcompose(HomeSlot.Title, title).first().measure(Constraints.fixed(width, text.size.height))
        val used = titlePlaced.height + detailsPlaced.height
        // As many lines of tags as fit under the details, at most two.
        val tagLines = when {
            tagLine == null -> 0
            used + tagGap + 2 * tagLine + TagLineGap.roundToPx() <= height -> 2
            used + tagGap + tagLine <= height -> 1
            else -> 0
        }
        val tagsPlaced = if (tagLines == 0 || tags == null) null
            else subcompose(HomeSlot.Tags) { tags(tagLines) }.first().measure(column)
        val textHeight = used + (tagsPlaced?.let { tagGap + it.height } ?: 0)
        val total = maxOf(height, textHeight + 14.dp.roundToPx())
        layout(constraints.maxWidth, total) {
            val x = courtPlaced.width + gap
            courtPlaced.placeRelative(0, 0)
            val textTop = total - textHeight
            titlePlaced.placeRelative(x, textTop)
            detailsPlaced.placeRelative(x, textTop + titlePlaced.height)
            tagsPlaced?.placeRelative(x, total - tagsPlaced.height)
        }
    }
}

private enum class HomeSlot { Court, Details, TagSizer, Title, Tags }

/** Less than on the drill cards, so a quick shot in a training still fits beside the court. */
private val HomeStatsGap = 6.dp

/** The least room between the details and the tags. */
private val HomeTagGap = 6.dp

private fun markOf(selection: Selection) = if (selection.drill?.graph != null) dynamicMark else null

@Composable
private fun rememberSpots(selection: Selection): List<LandingSpot> {
    val source = remember(selection.drill, selection.preset) { selection.drill ?: selection.preset?.cardDrill() }
    return remember(source, selection.preset) { source?.let { cardLandingSpots(it, selection.preset) }.orEmpty() }
}

/** [selection] as the top of a closed drill card. */
@Composable
private fun SelectionHeader(selection: Selection, mark: DynamicMark?, eyebrow: (@Composable () -> Unit)?,
    onBagClick: (() -> Unit)? = null) {
    DrillCardHeader(selection.name, selection.placement, selection.customBag, rememberSpots(selection),
        selection.customBag?.sport ?: selection.placement.sport,
        stats = if (selection.targets.isEmpty()) selection.stats else emptyList(), tags = selection.tags, mark = mark,
        builtIn = selection.preset != null, balls = selection.balls, note = selection.note, eyebrow = eyebrow,
        onBagClick = onBagClick)
}

@Composable
internal fun DrillTagsRow(dynamic: Boolean, tags: List<String>, modifier: Modifier = Modifier, balls: Int? = null,
    builtIn: Boolean = false, expanded: Boolean = false, lines: Int = 1) {
    TagLine(tags, expanded, modifier, lines) {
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
    progress: TrailProgress? = null, popIn: Boolean = false) {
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
        Box(ring.then(if (popIn) Modifier.popIn(i) else Modifier).onPlaced { val x = it.positionInParent().x.toInt(); spans[i] = x..x + it.size.width }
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
 * The training the selected drill belongs to: its name, and a red badge with which of its drills Start plays. A training
 * with no drills shows its name larger, with a 0 drills tag.
 */
@Composable
private fun TrainingContextRow(training: TrainingContext, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val hasDrills = training.size > 0
    Row(modifier, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, "Training", Modifier.size(18.dp), tint = colors.primary)
            Text(training.name, style = if (hasDrills) type.titleSmall else type.titleLarge, color = colors.onSurface,
                maxLines = if (hasDrills) 1 else 2, overflow = TextOverflow.Ellipsis)
        }
        if (hasDrills) {
            val at = (training.current ?: 0) + 1
            RedBadge("DRILL $at/${training.size}", Modifier.clearAndSetSemantics {
                contentDescription = "Drill $at of ${training.size}"
            })
        } else EmptyTrainingTag()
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
 * The drill on the session screen, as an open drill card shows it: the top of the closed card, then below a short rule
 * the targets, which follow the drill's [progress]. The label above the name says whether it is playing.
 */
@Composable
fun SelectionCard(selection: Selection, modifier: Modifier = Modifier, onBagClick: (() -> Unit)? = null,
    labelColor: Color = Color.Unspecified, progress: TrailProgress? = null) {
    val colors = MaterialTheme.colorScheme
    val mark = markOf(selection)
    val courtLeft = LocalCourtSide.current == CourtSide.Left
    val green = (selection.customBag?.sport ?: selection.placement.sport).shotCourt().surface
    val edge = if (mark == DynamicMark.Tint) colors.secondary.copy(alpha = .45f) else colors.outlineVariant
    Surface(modifier, shape = DrillCardShape, border = BorderStroke(1.dp, edge)) {
        Column(Modifier.fillMaxWidth()
            .drawBehind { drawDynamicMark(mark, green, colors.secondaryContainer, fromRight = courtLeft) }
            .padding(horizontal = 12.dp, vertical = 13.dp)) {
            val label = selection.label
            SelectionHeader(selection, mark, eyebrow = label?.let { { CardLabel(it, labelColor) } }, onBagClick = onBagClick)
            if (selection.targets.isNotEmpty() || selection.randomized) {
                HorizontalDivider(Modifier.padding(top = SectionGap).padding(horizontal = RuleInset),
                    color = colors.outlineVariant)
                TargetTrail(selection.targets, selection.randomized, Modifier.padding(top = SectionGap), progress = progress)
            }
        }
    }
}

@Composable
private fun CardLabel(label: String, color: Color) {
    Text(label, Modifier.padding(bottom = 2.dp), style = MaterialTheme.typography.labelMedium,
        color = color.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant }, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
