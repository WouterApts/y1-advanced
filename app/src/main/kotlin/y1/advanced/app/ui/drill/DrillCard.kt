package y1.advanced.app.ui.drill

import y1.advanced.app.data.Sport
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BagStyle
import y1.advanced.app.data.CourtSide
import y1.advanced.app.data.CustomBagPosition
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Preset
import y1.advanced.app.data.RunMode
import y1.advanced.app.data.StartButton
import y1.advanced.app.data.Step
import y1.advanced.app.data.TargetPreview
import y1.advanced.app.data.cardTargets
import y1.advanced.app.data.shotStats
import y1.advanced.app.ui.components.Caption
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
import y1.advanced.app.ui.theme.shotCourt
import y1.advanced.app.ui.theme.AdvancedTypography
import y1.advanced.app.ui.theme.DrillNameStyles
import y1.advanced.app.ui.theme.NumberStyle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CoroutineScope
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
    val mode = if (single) (preset?.shots ?: listOfNotNull(drill.shot)).singleOrNull()?.runMode else null
    val targets = remember(drill) { cardTargets(drill) }
    val spots = remember(drill, preset) { cardLandingSpots(drill, preset) }
    val sport = drill.customBag?.sport ?: drill.placement.sport
    val previewShown = inlinePreview && drill.runnable
    val interactions = remember { MutableInteractionSource() }
    val press by rememberPressScale(interactions, CardPressScale)
    val (arrival, lift) = rememberArrival(arriving)
    val shape = DrillCardShape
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
    // How this card shows that its drill is dynamic, while the choice is still open.
    val mark = if (dynamic) dynamicMark else null
    val courtLeft = LocalCourtSide.current == CourtSide.Left
    val accent = colors.secondary
    val courtGreen = sport.shotCourt().surface
    Surface(modifier.graphicsLayer { scaleX = press; scaleY = press; translationY = lift.value.dp.toPx() }
        .drawWithContent {
            drawContent()
            if (arrival.value > 0f) drawArrivalEdge(shape, colors.secondary.copy(alpha = arrival.value))
        }, shape = shape, shadowElevation = elevation,
        border = BorderStroke(borderWidth, if (mark == DynamicMark.Tint && !marked) accent.copy(alpha = .45f) else borderColor)) {
        Column(Modifier.fillMaxWidth()
            .drawBehind {
                if (arrival.value > 0f) drawRect(colors.secondaryContainer.copy(alpha = arrival.value * ArrivalWash))
                drawDynamicMark(mark, courtGreen, colors.secondaryContainer, fromRight = courtLeft)
            }
            .combinedClickable(interactions, indication = null,
            onClickLabel = toggleLabel ?: if (expanded) "Hide actions" else "Show actions", onClick = toggle,
            onLongClickLabel = longClickLabel, onLongClick = onLongClick)
            .semantics { if (selected) stateDescription = selectedLabel }
            .padding(horizontal = 12.dp, vertical = 13.dp)) {
            DrillCardHeader(drill.name.ifBlank { "Untitled drill" }, drill.placement, drill.customBag, spots, sport, stats,
                drill.tags, mark, mode = mode, balls = balls, expanded = expanded)
            if (actions != null) {
                // Animate the gap together with the buttons, so the gap reaches zero before the row disappears.
                AnimatedVisibility(expanded, enter = expandVertically(CardSize, Alignment.Top) + fadeIn(CardFade),
                    exit = shrinkVertically(CardSize, Alignment.Top) + fadeOut(CardFade)) {
                    Column(Modifier.fillMaxWidth()) {
                        // A short rule between the closed card and what opening it shows.
                        HorizontalDivider(Modifier.padding(top = SectionGap).padding(horizontal = RuleInset),
                            thickness = 1.dp, color = colors.outlineVariant)
                        val buttonsFirst = LocalStartButton.current == StartButton.Above
                        val buttons = @Composable {
                            Row(Modifier.padding(top = SectionGap).height(CardActionHeight),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically) { actions(previewShown) }
                        }
                        val trail = @Composable {
                            if (stats.isEmpty() && (targets.isNotEmpty() || dynamic)) {
                                TargetTrail(targets, dynamic, Modifier.padding(top = SectionGap), active, popIn = true)
                            }
                        }
                        if (buttonsFirst) buttons() else trail()
                        if (previewShown) {
                            InlineDrillPreview(drill, preset, Modifier.padding(top = SectionGap)) { playing = it.visit }
                        }
                        if (buttonsFirst) trail() else buttons()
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

internal val DrillCardShape = RoundedCornerShape(12.dp)

/**
 * The top of a closed drill card: the court with each bounce, and beside it the name over the bag's position, a quick
 * shot's [stats] and the tags. Home and the session screen show the selected drill the same way. [mark] is how a
 * dynamic drill shows that it is dynamic, and null for any other drill. A quick shot's [mode] is its first tag.
 * [eyebrow] goes above the name. With
 * [onBagClick], the bag's position opens the bag setup.
 */
@Composable
internal fun DrillCardHeader(name: String, placement: BagPosition, customBag: CustomBagPosition?, spots: List<LandingSpot>,
    sport: Sport, stats: List<Pair<String, String>>, tags: List<String>, mark: DynamicMark?, mode: RunMode? = null,
    balls: Int? = null, note: String? = null, expanded: Boolean = false, eyebrow: (@Composable () -> Unit)? = null,
    onBagClick: (() -> Unit)? = null) {
    val showTag = mark == DynamicMark.Tag
    val top: (@Composable () -> Unit)? = if (mark != DynamicMark.Eyebrow) eyebrow else ({
        Column { eyebrow?.invoke(); DynamicEyebrow() }
    })
    val courtLeft = LocalCourtSide.current == CourtSide.Left
    CardHeader(name, eyebrow = top, rest = { sizing ->
        // The copy that sizes the name always shows the card closed.
        val open = expanded && !sizing
        Column {
            BagPositionLine(placement, customBag, LocalBagStyle.current, Modifier.padding(top = 4.dp), onBagClick)
            if (stats.isNotEmpty()) StatsRow(stats, Modifier.padding(top = SectionGap), fit = true)
            note?.let { Caption(it, Modifier.padding(top = 4.dp)) }
            if (mode != null || balls != null || showTag || tags.isNotEmpty()) {
                // A quick shot's settings already take room, so its closed card keeps one row of tags.
                DrillTagsRow(showTag, tags,
                    Modifier.padding(top = if (stats.isNotEmpty()) 8.dp else SectionGap).animateContentSize(CardSize),
                    balls = balls, mode = mode, expanded = open, lines = if (stats.isNotEmpty()) 1 else 2)
            }
        }
    }) {
        // Where the balls land.
        Box {
            LandingCourt(spots, sport, Modifier.width(CardCourtWidth))
            if (mark == DynamicMark.CourtBadge) {
                // At the bottom, so it does not read as a close button.
                DynamicBadge(Modifier.align(if (courtLeft) Alignment.BottomStart else Alignment.BottomEnd)
                    .offset(x = if (courtLeft) -BadgeOverhang else BadgeOverhang, y = BadgeOverhang))
            }
        }
    }
}

/**
 * The drill's name over [rest], beside [side], which sits on the right or, with [LocalCourtSide], on the left. The
 * name takes the largest of [DrillNameStyles] that fits on two lines, as everywhere else, but at most
 * [CardNameWrapped] when it would wrap, and at most [CardNameTwoLines] when it still needs both lines. When up to
 * [CardNameShrink] steps smaller lets the column end beside [side], it takes that size.
 *
 * The size comes from an unseen copy of [rest] as the card looks closed, called with `sizing` set. So opening and
 * closing the card, and anything that animates in it, never changes the name's size.
 */
@Composable
private fun CardHeader(name: String, rest: @Composable (sizing: Boolean) -> Unit,
    eyebrow: (@Composable () -> Unit)? = null, side: @Composable () -> Unit) {
    val measurer = rememberTextMeasurer()
    val color = LocalContentColor.current
    // The name's lines, chosen while measuring and read while drawing.
    var shown by remember { mutableStateOf<TextLayoutResult?>(null) }
    val title = remember(name) {
        @Composable { Box(Modifier.semantics { text = AnnotatedString(name) }.drawBehind { shown?.let { drawText(it) } }) }
    }
    val closed = remember(rest) { @Composable { Box(Modifier.clearAndSetSemantics {}) { rest(true) } } }
    val live = remember(rest) { @Composable { rest(false) } }
    val courtLeft = LocalCourtSide.current == CourtSide.Left
    SubcomposeLayout { constraints ->
        val gap = CardHeaderGap.roundToPx()
        val sidePlaced = subcompose(HeaderSlot.Side, side).first().measure(Constraints())
        val width = (constraints.maxWidth - sidePlaced.width - gap).coerceAtLeast(0)
        val restConstraints = Constraints(maxWidth = width)
        val closedHeight = subcompose(HeaderSlot.Sizing, closed).first().measure(restConstraints).height
        val eyebrowPlaced = eyebrow?.let { subcompose(HeaderSlot.Eyebrow, it).first().measure(restConstraints) }
        val above = eyebrowPlaced?.height ?: 0
        fun lines(i: Int) = measurer.measure(name, CardNameStyles[i].copy(color = color), TextOverflow.Ellipsis,
            maxLines = 2, constraints = restConstraints)
        val fits = DrillNameStyles.indices.firstOrNull { !lines(it).hasVisualOverflow } ?: DrillNameStyles.lastIndex
        // A name that wraps at full size starts a little smaller, which often puts it on one line.
        val wrapped = if (lines(fits).lineCount > 1) maxOf(fits, CardNameWrapped) else fits
        // Only a name still on two lines goes smaller again, and may shrink further, so its tags stay near the court.
        val twoLines = lines(wrapped).lineCount > 1
        val start = if (twoLines) maxOf(wrapped, CardNameTwoLines) else wrapped
        val last = if (twoLines) CardNameStyles.lastIndex else DrillNameStyles.lastIndex
        val room = sidePlaced.height - closedHeight - above
        val chosen = (start..minOf(start + CardNameShrink, last)).firstOrNull { lines(it).size.height <= room } ?: start
        val text = lines(chosen)
        shown = text
        val titlePlaced = subcompose(HeaderSlot.Title, title).first().measure(Constraints.fixed(width, text.size.height))
        val restPlaced = subcompose(HeaderSlot.Rest, live).first().measure(restConstraints)
        val textHeight = above + titlePlaced.height + restPlaced.height
        val height = maxOf(textHeight, sidePlaced.height)
        layout(constraints.maxWidth, height) {
            val textX = if (courtLeft) sidePlaced.width + gap else 0
            eyebrowPlaced?.place(textX, 0)
            titlePlaced.place(textX, above)
            restPlaced.place(textX, above + titlePlaced.height)
            sidePlaced.place(if (courtLeft) 0 else width + gap, 0)
        }
    }
}

private enum class HeaderSlot { Side, Sizing, Eyebrow, Title, Rest }

internal val CardHeaderGap = 12.dp

/** [DrillNameStyles] and two steps smaller, so a two-line name can still shrink to end beside the court. */
private val CardNameStyles = DrillNameStyles + listOf(.75f, .7f).map { scale ->
    DrillNameStyles.first().let { it.copy(fontSize = it.fontSize * scale, lineHeight = it.lineHeight * scale) }
}

/** How many steps of [CardNameStyles] a name may shrink to end beside the court. */
internal const val CardNameShrink = 2

/** Where a name that wraps at full size starts in [CardNameStyles]: 90 % of the full size. */
internal const val CardNameWrapped = 2

/**
 * Where a name that is still on two lines at [CardNameWrapped] starts: 80 % of the full size, so two lines of tags
 * under it do not run far below the court. Only such a name may shrink into the two steps below [DrillNameStyles].
 */
internal const val CardNameTwoLines = 4

/** How drill cards show the bag's position. The app provides the choice from the settings. */
internal val LocalBagStyle = compositionLocalOf { BagStyle.Graphic }

/** Where open drill cards put their buttons. The app provides the choice from the settings. */
internal val LocalStartButton = compositionLocalOf { StartButton.Below }

/** Which side of a drill card holds the court. The app provides the choice from the settings. */
internal val LocalCourtSide = compositionLocalOf { CourtSide.Left }

/** Ways a drill card can show that its drill is dynamic, to compare. */
internal enum class DynamicMark(val label: String) {
    Tag("Dynamic: tag"),
    SideFade("Dynamic: green fade from the side"),
    Rail("Dynamic: green edge"),
    Tint("Dynamic: green card"),
    Eyebrow("Dynamic: label over the name"),
    CourtBadge("Dynamic: badge on the court")
}

internal var dynamicMark by mutableStateOf(DynamicMark.Tag)

/**
 * The card-wide part of [mark]: a fade or an edge in the court's [green] on the text side, away from the court, or a
 * [wash] over the card.
 */
internal fun DrawScope.drawDynamicMark(mark: DynamicMark?, green: Color, wash: Color, fromRight: Boolean) {
    when (mark) {
        DynamicMark.SideFade -> {
            val reach = size.width * FadeReach
            drawRect(Brush.horizontalGradient(listOf(green.copy(alpha = FadeAlpha), Color.Transparent),
                startX = if (fromRight) size.width else 0f, endX = if (fromRight) size.width - reach else reach))
        }
        DynamicMark.Rail -> {
            val rail = RailWidth.toPx()
            drawRect(green, Offset(if (fromRight) size.width - rail else 0f, 0f), Size(rail, size.height))
        }
        DynamicMark.Tint -> drawRect(wash.copy(alpha = TintAlpha))
        else -> {}
    }
}

/** A small green label above the name. */
@Composable
private fun DynamicEyebrow() {
    val accent = MaterialTheme.colorScheme.secondary
    Row(Modifier.padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Shuffle, null, Modifier.size(14.dp), tint = accent)
        Spacer(Modifier.width(4.dp))
        Text("DYNAMIC", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp,
            fontWeight = FontWeight.SemiBold), color = accent)
    }
}

/** A green shuffle badge on the court's outer corner. */
@Composable
internal fun DynamicBadge(modifier: Modifier) {
    Box(modifier.size(28.dp).background(Color.White, CircleShape).padding(2.dp)
        .background(MaterialTheme.colorScheme.secondary, CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Shuffle, "Dynamic", Modifier.size(17.dp), tint = Color.White)
    }
}

private const val FadeReach = .6f
private const val FadeAlpha = .3f
private val RailWidth = 5.dp
private const val TintAlpha = .45f
internal val BadgeOverhang = 7.dp

/**
 * Where the bag stands, written out after the bag icon. With [onClick], tapping it opens the bag setup. With [BagStyle.Graphic] a centred position shows as a small side
 * view instead, as tall as the written line, so what follows keeps its place either way. Other positions are always
 * written out.
 */
@Composable
internal fun BagPositionLine(position: BagPosition, customBag: CustomBagPosition?, style: BagStyle,
    modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    // The written line's own height, measured, so the side view matches it exactly and both draw the bag the same size.
    val measurer = rememberTextMeasurer()
    val text = MaterialTheme.typography.titleSmall
    val line = remember(measurer, text) { measurer.measure(position.description, text, maxLines = 1).size.height }
    val height = with(LocalDensity.current) { line.toDp() }
    val tappable = if (onClick == null) modifier else modifier.clip(MaterialTheme.shapes.extraSmall)
        .clickable(role = Role.Button, onClickLabel = "View bag setup", onClick = onClick)
    if (style == BagStyle.Graphic && customBag == null && position.x == 0f) {
        BagSideLine(position, tappable.size(BagSideLineWidth, height))
    } else BagLine(position, customBag, inlineBagHeight(height), tappable)
}

/** Where the bag stands, written out on one line after a bag icon [bag] tall. */
@Composable
private fun BagLine(position: BagPosition, customBag: CustomBagPosition?, bag: Dp, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val accessibility = "Bag position: " +
        (customBag?.let { "${it.name}, ${it.detailSummary()}" } ?: position.description)
    Row(modifier.clearAndSetSemantics { contentDescription = accessibility },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BagIcon(width = bag * BagAspect, height = bag)
        Text(customBag?.compactSummary(colors.onSurfaceVariant.copy(alpha = .35f)) ?: AnnotatedString(position.description),
            style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A quick shot's settings, each label over its value. With [fit],
 * each setting takes its own width, in the largest text that fits them all on one line. When even the smallest does
 * not fit, they form two rows with aligned columns.
 */
@Composable
internal fun StatsRow(stats: List<Pair<String, String>>, modifier: Modifier = Modifier, fit: Boolean = false) {
    if (fit) return FittedStats(stats, modifier)
    Row(modifier.fillMaxWidth()) {
        stats.forEach { (label, value) -> Stat(label, value, StatSizes.first(), Modifier.weight(1f)) }
    }
}

/**
 * A quick shot's settings across the width in equal columns, as [StatsRow] lays them out, except that a setting wider
 * than its column keeps its own width and the others share what is left. When even that does not fit, every column
 * shrinks in proportion and the values are cut short.
 */
@Composable
internal fun EvenStatsRow(stats: List<Pair<String, String>>, modifier: Modifier = Modifier, mode: RunMode? = null) {
    val size = StatSizes.first()
    Layout({
        stats.forEach { (label, value) -> Stat(label, value, size) }
        if (mode != null) ModeStat(mode, size)
    }, modifier.fillMaxWidth()) { measurables, constraints ->
        val gap = EvenStatsGap.roundToPx()
        // Each setting's own width, and a gap before the next one.
        val needs = measurables.mapIndexed { i, stat ->
            stat.maxIntrinsicWidth(constraints.maxHeight) + if (i < measurables.lastIndex) gap else 0
        }
        val room = if (constraints.hasBoundedWidth) constraints.maxWidth else needs.sum()
        val columns = evenColumns(needs, room)
        val placeables = measurables.mapIndexed { i, stat ->
            val gapAfter = if (i < measurables.lastIndex) gap else 0
            stat.measure(Constraints(maxWidth = (columns[i] - gapAfter).coerceAtLeast(0)))
        }
        layout(room, placeables.maxOfOrNull { it.height } ?: 0) {
            var x = 0
            placeables.forEachIndexed { i, placeable ->
                placeable.placeRelative(x, 0)
                x += columns[i]
            }
        }
    }
}

/** Equal shares of [room], except that a need larger than its share keeps its size and the others share the rest. */
private fun evenColumns(needs: List<Int>, room: Int): List<Int> {
    val kept = BooleanArray(needs.size)
    var left = room
    var open = needs.size
    while (open > 0) {
        val share = left / open
        val wide = needs.indices.filter { !kept[it] && needs[it] > share }
        if (wide.isEmpty()) return needs.indices.map { if (kept[it]) needs[it] else share }
        wide.forEach { kept[it] = true; left -= needs[it]; open-- }
    }
    val total = needs.sum()
    return if (total <= room) needs else needs.map { (it.toLong() * room / total).toInt() }
}

private val EvenStatsGap = 10.dp

/** A quick shot's mode as the last setting: labelled like the others, with its tag as the value. */
@Composable
private fun ModeStat(mode: RunMode, size: StatSize, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text("Mode", style = size.label, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        ModeTag(mode, Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun Stat(label: String, value: String, size: StatSize, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = size.label, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(value, style = size.value, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FittedStats(stats: List<Pair<String, String>>, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val room = constraints.maxWidth
        // Each setting's width at each size: the wider of its label and its value.
        val widths = remember(stats, density) {
            StatSizes.map { size ->
                stats.map { (label, value) ->
                    maxOf(measurer.measure(label, size.label, maxLines = 1).size.width,
                        measurer.measure(value, size.value, maxLines = 1).size.width)
                }
            }
        }
        fun gap(size: StatSize) = with(density) { size.gap.roundToPx() }
        val line = StatSizes.indices.firstOrNull { i -> widths[i].sum() + gap(StatSizes[i]) * (stats.size - 1) <= room }
        if (line != null) {
            val size = StatSizes[line]
            Row(horizontalArrangement = Arrangement.spacedBy(size.gap)) {
                stats.forEach { (label, value) -> Stat(label, value, size) }
            }
            return@BoxWithConstraints
        }
        val size = StatSizes[StatGridSize]
        val columns = (stats.size + 1) / 2
        val columnWidths = (0 until columns).map { c ->
            maxOf(widths[StatGridSize][c], widths[StatGridSize].getOrElse(c + columns) { 0 })
        }
        if (columnWidths.sum() + gap(size) * (columns - 1) <= room) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                stats.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(size.gap)) {
                        row.forEachIndexed { c, (label, value) ->
                            Stat(label, value, size, Modifier.width(with(density) { columnWidths[c].toDp() }))
                        }
                    }
                }
            }
        } else FlowRow(horizontalArrangement = Arrangement.spacedBy(size.gap),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            stats.forEach { (label, value) -> Stat(label, value, size) }
        }
    }
}

private class StatSize(val label: TextStyle, val value: TextStyle, val gap: Dp)

// From the full size down to 11 sp labels, which still read easily.
private val StatSizes = listOf(
    StatSize(AdvancedTypography.labelMedium, NumberStyle.Small, 14.dp),
    StatSize(AdvancedTypography.labelMedium.copy(fontSize = 12.sp, lineHeight = 15.sp),
        NumberStyle.Small.copy(fontSize = 15.sp, lineHeight = 19.sp), 12.dp),
    StatSize(AdvancedTypography.labelMedium.copy(fontSize = 11.sp, lineHeight = 14.sp),
        NumberStyle.Small.copy(fontSize = 14.sp, lineHeight = 18.sp), 10.dp))

/** Two rows read better a step under the full size, so the settings stay clear of the court beside them. */
private const val StatGridSize = 1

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

/**
 * Keeps an opening card in view in one movement. While the card grows, the list eases towards the card's bottom edge
 * every frame, without scrolling the card's top out of view. A card above that closes at the same time, or a 3D view
 * that takes a moment to appear, only changes how far it goes. It stops once the card has settled and shows, when the
 * list cannot scroll further, or when the list is touched.
 */
internal fun CoroutineScope.revealOpening(list: LazyListState, key: Any) {
    launch {
        val start = withFrameNanos { it }
        var lastSize = -1
        var still = 0
        while (true) {
            val now = withFrameNanos { it }
            val layout = list.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.key == key } ?: return@launch
            val hidden = item.offset + item.size - (layout.viewportEndOffset - layout.afterContentPadding)
            val room = item.offset - layout.viewportStartOffset
            val gap = minOf(hidden, room).toFloat()
            val moved = if (gap > 0f) list.scrollBy(maxOf(gap * FollowShare, minOf(gap, 1f))) else 0f
            still = if (item.size == lastSize) still + 1 else 0
            lastSize = item.size
            val elapsed = (now - start) / 1_000_000
            val settled = still >= FollowStillFrames && elapsed > CardMillis
            if (elapsed > FollowLimitMillis || (settled && (gap <= 1f || moved == 0f))) return@launch
        }
    }
}

/** The part of the remaining distance the list covers each frame. */
private const val FollowShare = .3f
private const val FollowStillFrames = 6
private const val FollowLimitMillis = 1500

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

internal val SectionGap = 10.dp

internal val CardCourtWidth = 104.dp

private val BagSideLineWidth = 132.dp

/** How far the open card's rule stays clear of the card's sides, on top of the card's padding. */
internal val RuleInset = 6.dp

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
