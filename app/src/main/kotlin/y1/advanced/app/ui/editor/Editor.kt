package y1.advanced.app.ui.editor

import y1.advanced.app.ui.theme.easedVerticalGradient
import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.data.Drill
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.Sport
import y1.advanced.app.data.SecondsUnit
import y1.advanced.app.data.Step
import y1.advanced.app.data.TagLibrary
import y1.advanced.app.devtools.LocalColumnBands
import y1.advanced.app.geometry.CourtPosition
import y1.advanced.app.geometry.PadelCourt
import y1.advanced.app.geometry.PickleballCourt
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.geometry.withBag
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.LocalFeedSeconds
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.DrillNameDialog
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.components.SaveDrillDialog
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.SlideUpOverlay
import y1.advanced.app.ui.components.UnsavedChangesDialog
import y1.advanced.app.ui.components.showBriefSnackbar
import y1.advanced.app.ui.drill.BagPositionButton
import y1.advanced.app.ui.drill.DrillPreviewButton
import y1.advanced.app.ui.drill.EditStep
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.sequenceHeader
import y1.advanced.app.ui.theme.sequencePanel
import y1.advanced.app.ui.theme.sequenceRowHandle
import y1.advanced.app.ui.theme.shotCourt
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.*
import java.util.UUID
import kotlin.math.roundToInt

/** The Sequence drill editor: the numbered court and the list of steps. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Editor(drill: Drill, isDraft: Boolean, onChange: (Drill) -> Unit, onSave: (Drill) -> Unit, suggestedName: String,
    nameTaken: (String) -> Boolean, tagLibrary: TagLibrary = TagLibrary.None, onTestShot: (Step) -> Unit = {}, testingShot: Boolean = false,
    existing: Boolean = !isDraft, hasChanges: Boolean = false, swipeHint: Boolean = false, onSwipeHintShown: () -> Unit = {},
    start: (Long) -> Unit, discard: () -> Unit, back: () -> Unit, finish: () -> Unit) {
    var editing by rememberSaveable(drill.id) { mutableStateOf<String?>(null) }
    var naming by rememberSaveable(drill.id) { mutableStateOf(false) }
    var leaving by rememberSaveable(drill.id) { mutableStateOf(false) }
    var renaming by rememberSaveable(drill.id) { mutableStateOf(false) }
    val expansion = rememberEditorExpansion(drill.id)
    val scope = rememberCoroutineScope()
    val leave: () -> Unit = {
        when {
            expansion.targetValue || expansion.settledValue -> scope.launch { expansion.animateTo(false) }
            !isDraft -> if (hasChanges) leaving = true else back()
            drill.steps.isEmpty() -> { discard(); back() }
            else -> leaving = true
        }
    }
    BackHandler(onBack = leave)
    val list = rememberLazyListState()
    val latestDrill by rememberUpdatedState(drill)
    val messages = remember(drill.id) { SnackbarHostState() }
    var full by remember(drill.id) { mutableStateOf(false) }
    fun hasRoom() = (latestDrill.steps.size < MaxSequenceSteps).also { if (!it) full = true }
    val reorder = rememberReorderableLazyListState(list) { from, to ->
        messages.currentSnackbarData?.dismiss()
        val current = latestDrill
        onChange(current.move(current.steps.indexOfFirst { it.id == from.key }, current.steps.indexOfFirst { it.id == to.key }))
    }
    fun remove(step: Step) {
        val current = latestDrill
        val index = current.steps.indexOfFirst { it.id == step.id }
        if (index < 0) return
        val nextId = current.steps.getOrNull(index + 1)?.id
        val previousId = current.steps.getOrNull(index - 1)?.id
        onChange(current.copy(steps = current.steps.filterNot { it.id == step.id }))
        editing = null
        messages.currentSnackbarData?.dismiss()
        scope.launch {
            if (messages.showBriefSnackbar("Step removed", "Undo", 1200L) == SnackbarResult.ActionPerformed) {
                val updated = latestDrill
                val next = updated.steps.indexOfFirst { it.id == nextId }
                val previous = updated.steps.indexOfFirst { it.id == previousId }
                val at = when { next >= 0 -> next; previous >= 0 -> previous + 1; else -> index.coerceAtMost(updated.steps.size) }
                if (updated.steps.none { it.id == step.id } && hasRoom()) {
                    onChange(updated.copy(steps = updated.steps.toMutableList().apply { add(at, step) }))
                }
            }
        }
    }
    var appendedId by remember(drill.id) { mutableStateOf<String?>(null) }
    fun copyStep(step: Step) {
        val current = latestDrill
        val index = current.steps.indexOfFirst { it.id == step.id }
        if (index < 0 || !hasRoom()) return
        val copy = current.steps[index].copy(id = UUID.randomUUID().toString())
        onChange(current.copy(steps = current.steps.toMutableList().apply { add(index + 1, copy) }))
        appendedId = copy.id
        messages.currentSnackbarData?.dismiss()
    }
    LaunchedEffect(appendedId, drill.steps.size) {
        val id = appendedId ?: return@LaunchedEffect
        val index = drill.steps.indexOfFirst { it.id == id }
        if (index >= 0) {
            val layout = snapshotFlow { list.layoutInfo }.first {
                it.totalItemsCount == drill.steps.size && it.visibleItemsInfo.isNotEmpty()
            }
            val last = layout.visibleItemsInfo.last()
            // All rows have the same height. Scroll by the overflow only, so the visible rows move up together as the
            // new step comes in from below.
            val rowStride = last.size + layout.mainAxisItemSpacing
            val bottom = last.offset + last.size + (index - last.index) * rowStride
            val overflow = bottom - layout.viewportEndOffset
            if (overflow > 0) {
                list.animateScrollBy(overflow.toFloat(), tween(durationMillis = 450, easing = FastOutSlowInEasing))
            }
        }
        appendedId = null
    }
    val editingStep = drill.steps.firstOrNull { it.id == editing }
    val reachable = remember(drill.placement, drill.customBag, ShotGeometry.calibration) {
        ShotGeometry.reachableTargets(drill.placement, drill.customBag)
    }
    val court: @Composable () -> Unit = {
        TargetCourt(drill.steps, sport = drill.placement.sport, reachable = reachable) { target ->
            val current = latestDrill
            if (!hasRoom()) return@TargetCourt
            val step = ShotGeometry.newShot(CourtPosition.all[target - 1], current.placement, current.steps.lastOrNull(), current.customBag)
            onChange(current.copy(steps = current.steps + step))
            appendedId = step.id
            messages.currentSnackbarData?.dismiss()
        }
    }
    val rows: @Composable ColumnScope.(Dp) -> Unit = { extraHeight ->
        if (drill.steps.isEmpty()) {
            val hint = if (expansion.targetValue) "No steps yet" else "Tap a court target to add your first step."
            Caption(hint, Modifier.padding(vertical = 9.dp))
        } else StepHeader()
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val gap = 6.dp
            val density = LocalDensity.current
            val rowHeight = with(density) {
                ((constraints.maxHeight - extraHeight.roundToPx() - 4 * gap.roundToPx()) / 5).toDp().coerceAtLeast(48.dp)
            }
            LazyColumn(modifier = Modifier.fillMaxSize(), state = list,
                flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Start),
                verticalArrangement = Arrangement.spacedBy(gap)) {
                itemsIndexed(drill.steps, key = { _, step -> step.id }) { index, step ->
                    ReorderableItem(reorder, step.id) { dragging ->
                        val actions = buildList {
                            if (index > 0) add(CustomAccessibilityAction("Move up") { onChange(drill.move(index, index - 1)); true })
                            if (index < drill.steps.lastIndex) add(CustomAccessibilityAction("Move down") { onChange(drill.move(index, index + 1)); true })
                            add(CustomAccessibilityAction("Copy shot") { copyStep(step); true })
                            add(CustomAccessibilityAction("Remove shot") { remove(step); true })
                        }
                        val colors = MaterialTheme.colorScheme
                        Surface(shape = MaterialTheme.shapes.medium, shadowElevation = if (dragging) 5.dp else 0.dp) {
                            StepSwipe(Modifier.fillMaxWidth().height(rowHeight), gesturesEnabled = !dragging,
                                hint = swipeHint && index == 0, onHintDone = onSwipeHintShown,
                                copy = { copyStep(step) }, remove = { remove(step) }) {
                                Row(Modifier.fillMaxSize().background(colors.surface), verticalAlignment = Alignment.CenterVertically) {
                                    Row(Modifier.weight(1f).fillMaxHeight().clickable { messages.currentSnackbarData?.dismiss(); editing = step.id }
                                        .semantics { contentDescription = "Edit shot ${index + 1}, target ${step.target}"; customActions = actions }
                                        .padding(start = RowStart, end = RowEnd), verticalAlignment = Alignment.CenterVertically) {
                                        Text("${index + 1}", Modifier.width(StepNumberWidth), color = colors.onSurfaceVariant,
                                            style = NumberStyle.Small, textAlign = TextAlign.Center)
                                        Spacer(Modifier.width(RowGap))
                                        TargetBadge(step.target)
                                        Spacer(Modifier.width(RowGap))
                                        StepStats(step)
                                    }
                                    Box(Modifier.fillMaxHeight().width(HandleWidth).background(colors.sequenceRowHandle)
                                        .draggableHandle().semantics { contentDescription = "Drag shot ${index + 1}"; customActions = actions },
                                        contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.DragIndicator, null, tint = colors.onSurface)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val title = if (isDraft) suggestedName else drill.name.ifBlank { suggestedName }
            PageTitle(title, leave, section = "Sequence drill", onTitleClick = { if (existing) naming = true else renaming = true },
                titleScale = EditorTitleScale, actionGap = EditorTitleGap) {
                DrillPreviewButton(drill, title, start)
                BagPositionButton(drill.placement, { b, c -> onChange(latestDrill.withBag(b, c)) }, customBag = drill.customBag)
            }
            val stepCount = drill.steps.size
            val balls = drill.balls
            val summary = "$stepCount ${if (stepCount == 1) "step" else "steps"}  ·  $balls ${if (balls == 1) "ball" else "balls"}"
            Box(Modifier.weight(1f).fillMaxWidth()) {
                DrillEditorPane(Modifier.fillMaxSize(), expansion, title = "Sequence", expandLabel = "Expand sequence",
                    aspect = courtAspect(drill.placement.sport),
                    actions = { Caption(summary) }, court = court, content = rows)
                SnackbarHost(messages, Modifier.align(Alignment.BottomCenter))
            }
            if (existing) {
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.sequencePanel)
                    .padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Details", { naming = true }, Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                    }
                    Box(Modifier.weight(1f)) {
                        PrimaryButton("Save", { onSave(drill); finish() }, enabled = hasChanges && drill.steps.isNotEmpty()) {
                            Icon(Icons.Rounded.Check, null)
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.sequencePanel)
                    .padding(horizontal = 16.dp, vertical = 10.dp)) {
                    PrimaryButton("Save drill", { naming = true }, enabled = drill.steps.isNotEmpty()) {
                        Icon(Icons.Rounded.BookmarkAdd, null)
                    }
                }
            }
        }
        SlideUpOverlay(editingStep) { step, active ->
            val position = drill.steps.indexOfFirst { it.id == step.id }
            val number = if (position >= 0) position + 1 else 1
            EditStep(step, number, bag = drill.placement, customBag = drill.customBag,
                shots = drill.steps.size,
                goTo = if (position < 0) null else { i -> drill.steps.getOrNull(i)?.let { if (active) editing = it.id } },
                onBag = { b, c -> if (active) onChange(latestDrill.withBag(b, c)) },
                change = { replacement ->
                if (!active) return@EditStep
                val current = latestDrill
                onChange(current.copy(steps = current.steps.map { if (it.id == replacement.id) replacement else it }))
            }, close = { editing = null }, remove = { if (active) remove(step) }, onTestShot = onTestShot, testingShot = testingShot, active = active,
                copy = { if (active) { editing = null; copyStep(step) } })
        }
    }
    if (naming) {
        if (existing) {
            SaveDrillDialog(drill, drill.name, nameTaken, showPosition = false, tagLibrary = tagLibrary,
                title = "Drill details", confirmLabel = "Done", close = { naming = false }) { updated ->
                onChange(updated)
                naming = false
            }
        } else {
            SaveDrillDialog(drill, if (isDraft) suggestedName else drill.name, nameTaken, tagLibrary = tagLibrary,
                close = { naming = false }) { saved ->
                onSave(saved)
                naming = false
                finish()
            }
        }
    }
    if (full) {
        AlertDialog(onDismissRequest = { full = false }, containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("$MaxSequenceSteps targets at most") },
            text = { Text("The Y1 holds up to $MaxSequenceSteps targets in one sequence.") },
            confirmButton = { TextButton({ full = false }) { ButtonLabel("OK") } })
    }
    if (renaming) {
        DrillNameDialog(if (isDraft) suggestedName else drill.name, nameTaken, close = { renaming = false }) { name ->
            renaming = false
            onChange(latestDrill.copy(name = name))
        }
    }
    if (leaving) {
        if (isDraft) {
            AlertDialog(onDismissRequest = { leaving = false }, title = { Text("Keep this draft?") },
                confirmButton = { TextButton({ leaving = false; back() }) { ButtonLabel("Keep draft") } },
                dismissButton = { DialogDismissButton("Discard") { leaving = false; discard(); back() } })
        } else {
            UnsavedChangesDialog(drill.steps.isNotEmpty(),
                onSave = { leaving = false; onSave(drill); finish() },
                onDiscard = { leaving = false; back() },
                onDismiss = { leaving = false })
        }
    }
}

@Composable
internal fun StepSwipe(modifier: Modifier, gesturesEnabled: Boolean = true, hint: Boolean = false, onHintDone: () -> Unit = {},
    copy: () -> Unit, remove: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val density = LocalDensity.current
    // A swipe must cross 40 % of the row, so a sideways brush while scrolling does not copy the step.
    fun restingState() = SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, density, positionalThreshold = { it * .4f })
    // Undo brings back the step, but not its swiped position.
    var swipe by remember(density) { mutableStateOf(restingState()) }
    val action = swipe.currentValue
    LaunchedEffect(swipe, action) {
        if (action != SwipeToDismissBoxValue.Settled) {
            swipe = restingState()
            if (action == SwipeToDismissBoxValue.StartToEnd) copy() else remove()
        }
    }
    val peek = remember { Animatable(0f) }
    val latestHintDone by rememberUpdatedState(onHintDone)
    LaunchedEffect(hint) {
        if (!hint) return@LaunchedEffect
        val reach = with(density) { 64.dp.toPx() }
        try {
            delay(700)
            for (side in listOf(-1f, 1f)) {
                peek.animateTo(side * reach, tween(320, easing = FastOutSlowInEasing))
                delay(420)
                peek.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
                delay(160)
            }
            latestHintDone()
        } finally {
            withContext(NonCancellable) { peek.snapTo(0f) }
        }
    }
    val colors = MaterialTheme.colorScheme
    SwipeToDismissBox(state = swipe, modifier = modifier, gesturesEnabled = gesturesEnabled, backgroundContent = {
        val copying = if (peek.value != 0f) peek.value > 0f else swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd
        Box(Modifier.fillMaxSize().background(if (copying) colors.secondaryContainer else colors.errorContainer)
            .padding(horizontal = 18.dp), contentAlignment = if (copying) Alignment.CenterStart else Alignment.CenterEnd) {
            Icon(if (copying) Icons.Rounded.ContentCopy else AdvancedIcons.Trash, null,
                tint = if (copying) colors.onSecondaryContainer else colors.onErrorContainer)
        }
    }) {
        Row(Modifier.fillMaxSize().offset { IntOffset(peek.value.roundToInt(), 0) }, content = content)
    }
}

// Shared with the column header, so the header labels line up with the values.
/** Both drill editors set their names a little smaller, with room before the preview and bag buttons. */
internal const val EditorTitleScale = .9f
internal val EditorTitleGap = 16.dp

private val RowStart = 6.dp
private val RowEnd = 12.dp
private val RowGap = 8.dp
private val StepNumberWidth = 24.dp
private val BadgeSize = 38.dp
private val HandleWidth = 48.dp
private val StatLabels = listOf("Count", "Speed", "Angle", "Spin", "Feed")

@Composable
fun TargetBadge(number: Int) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(BadgeSize).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Text(number.toString(), color = colors.onPrimaryContainer, style = NumberStyle.PillLarge)
    }
}

@Composable
private fun StepHeader() {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        val fixed = with(LocalDensity.current) {
            (RowStart + RowEnd + HandleWidth + StepNumberWidth + RowGap + BadgeSize + RowGap).roundToPx()
        }
        val style = headerLabelStyle((constraints.maxWidth - fixed) / StatLabels.size)
        Row(Modifier.fillMaxWidth().heightIn(min = 34.dp)
            .background(colors.sequenceHeader, MaterialTheme.shapes.small)
            .padding(start = RowStart, end = RowEnd + HandleWidth).clearAndSetSemantics {},
            verticalAlignment = Alignment.CenterVertically) {
            HeaderLabel("#", Modifier.width(StepNumberWidth), style)
            Spacer(Modifier.width(RowGap))
            Box(Modifier.width(BadgeSize), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Adjust, null, Modifier.size(18.dp), tint = colors.onSurface)
            }
            Spacer(Modifier.width(RowGap))
            StatLabels.forEach { HeaderLabel(it, Modifier.weight(1f), style) }
        }
    }
}

/**
 * The label style, made smaller when the widest label is wider than a column of [columnPx], as at enlarged text. All
 * labels share it, so they stay the same size and centred over their values. At normal text size it is labelMedium.
 */
@Composable
private fun headerLabelStyle(columnPx: Int): TextStyle {
    val base = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    val widest = remember(base, measurer) {
        StatLabels.maxOf { measurer.measure(it, base, maxLines = 1, softWrap = false).size.width }
    }
    // A pixel short of the column, for the rounding of the weighted widths.
    val fit = (columnPx - 1).toFloat() / widest
    if (columnPx <= 1 || fit >= 1f) return base
    val spacing = base.letterSpacing
    return base.copy(fontSize = base.fontSize * fit, letterSpacing = if (spacing.isSp) spacing * fit else spacing)
}

@Composable
private fun HeaderLabel(text: String, modifier: Modifier, style: TextStyle) {
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurface, style = style,
        maxLines = 1, textAlign = TextAlign.Center)
}

private const val CourtWidth = 2 * TennisCourt.halfWidth
private const val RunOffSide = .47f
private const val RunOffBack = .75f
private const val SinglesInset = 1.37f
internal const val CourtAspect = (CourtWidth + 2 * RunOffSide) / (TennisCourt.half + RunOffBack)
// The outer columns stand on the singles sidelines.
private val ColumnFractions = List(CourtPosition.columns) { .1245f + it * .1878f }

private const val PadelWidth = 2 * PadelCourt.halfWidth
private const val PadelRunOff = .35f
private const val PadelAspect = (PadelWidth + 2 * PadelRunOff) / (PadelCourt.half + PadelRunOff)
// Columns are 2 m apart, and the outer ones are 1 m from the side glass.
private val PadelColumnFractions = List(CourtPosition.columns) { .1f + it * .2f }

private const val PickleballWidth = 2 * PickleballCourt.halfWidth
private const val PickleballRunOff = .35f
private const val PickleballAspect = (PickleballWidth + 2 * PickleballRunOff) / (PickleballCourt.half + PickleballRunOff)

internal fun courtAspect(sport: Sport) = when (sport) {
    Sport.Tennis -> CourtAspect
    Sport.Padel -> PadelAspect
    Sport.Pickleball -> PickleballAspect
}

/**
 * Where the editor draws [target]: x is the fraction of the court's width from the left sideline, and y is metres from
 * the net.
 */
internal fun targetSpot(target: Int, sport: Sport): Offset {
    val position = CourtPosition.all[target.coerceIn(1, CourtPosition.all.size) - 1]
    val columns = if (sport == Sport.Tennis) ColumnFractions else PadelColumnFractions
    return Offset(columns[position.column], position.depthCentre(sport))
}

@Composable
fun TargetCourt(steps: List<Step>, targetModifier: (Int) -> Modifier = { Modifier }, sport: Sport = Sport.Tennis,
    reachable: Set<Int> = (1..15).toSet(), add: (Int) -> Unit) {
    val padel = sport == Sport.Padel
    val pickleball = sport == Sport.Pickleball
    val colours = sport.shotCourt()
    val width = when (sport) {
        Sport.Tennis -> CourtWidth
        Sport.Padel -> PadelWidth
        Sport.Pickleball -> PickleballWidth
    }
    val depth = ShotGeometry.courtHalf(sport)
    val runOffSide = when (sport) {
        Sport.Tennis -> RunOffSide
        Sport.Padel -> PadelRunOff
        Sport.Pickleball -> PickleballRunOff
    }
    val runOffBack = when (sport) {
        Sport.Tennis -> RunOffBack
        Sport.Padel -> PadelRunOff
        Sport.Pickleball -> PickleballRunOff
    }
    val columns = if (sport == Sport.Tennis) ColumnFractions else PadelColumnFractions
    val bounds = CourtPosition.bounds(sport)
    val rowCentres = CourtPosition.all.filter { it.column == 0 }.map { it.depthCentre(sport) }
    val showColumnBands = LocalColumnBands.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxCourtWidth = minOf(maxWidth, 460.dp)
        val metre = minOf(maxCourtWidth / (width + 2 * runOffSide), maxHeight / (depth + runOffBack))
        val courtWidth = metre * width
        val courtLeft = (maxWidth - courtWidth) / 2
        val courtSpan = metre * (width + 2 * runOffSide)
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val scale = metre.toPx()
            val leftPx = courtLeft.toPx()
            fun x(metres: Float) = leftPx + metres * scale
            fun y(metres: Float) = metres * scale
            val line = colours.line
            val pen = 2.5.dp.toPx()
            val left = x(0f)
            val right = x(width)
            val base = y(depth)
            drawRect(colours.deep)
            if (pickleball) {
                val kitchen = y(PickleballCourt.kitchen)
                val centre = x(width / 2)
                drawRect(colours.surface, Offset(left, 0f), Size(right - left, base))
                drawRect(colours.service, Offset(left, 0f), Size(right - left, kitchen))
                drawRect(line, Offset(left, 0f), Size(right - left, base), style = Stroke(pen))
                drawLine(line, Offset(left, kitchen), Offset(right, kitchen), pen)
                drawLine(line, Offset(centre, kitchen), Offset(centre, base), pen)
            } else if (padel) {
                val service = y(PadelCourt.service)
                val centre = x(width / 2)
                drawRect(colours.surface, Offset(left, 0f), Size(right - left, base))
                drawRect(colours.service, Offset(left, 0f), Size(right - left, service))
                drawRect(line, Offset(left, 0f), Size(right - left, base), style = Stroke(pen))
                drawLine(line, Offset(left, service), Offset(right, service), pen)
                drawLine(line, Offset(centre, 0f), Offset(centre, y(PadelCourt.service + PadelCourt.centreLinePast)), pen)
                val glass = colours.glass
                val wall = 3.dp.toPx()
                drawLine(glass, Offset(left - wall, base + wall / 2), Offset(right + wall, base + wall / 2), wall)
                for (side in listOf(left - wall / 2, right + wall / 2)) {
                    drawLine(glass, Offset(side, base), Offset(side, base - y(4f)), wall)
                }
            } else {
                val centre = x(CourtWidth / 2)
                drawRect(colours.surface, Offset(left, 0f), Size(right - left, base))
                drawRect(colours.service, Offset(x(SinglesInset), 0f), Size(x(CourtWidth - SinglesInset) - x(SinglesInset), y(TennisCourt.service)))
                drawRect(line, Offset(left, 0f), Size(right - left, base), style = Stroke(pen))
                for (side in listOf(SinglesInset, CourtWidth - SinglesInset)) drawLine(line, Offset(x(side), 0f), Offset(x(side), base), pen)
                drawLine(line, Offset(x(SinglesInset), y(TennisCourt.service)), Offset(x(CourtWidth - SinglesInset), y(TennisCourt.service)), pen)
                drawLine(line, Offset(centre, 0f), Offset(centre, y(TennisCourt.service)), pen)
                drawLine(line, Offset(centre, base - y(.25f)), Offset(centre, base), pen)
            }
            drawLine(Color.White, Offset(0f, 2.dp.toPx()), Offset(size.width, 2.dp.toPx()), 4.dp.toPx())
            val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()))
            for (bound in bounds.subList(1, CourtPosition.rows))
                if (!(padel && bound == PadelCourt.service) && !(pickleball && bound == PickleballCourt.kitchen)) {
                val at = y(bound)
                drawLine(colours.target.copy(alpha = .6f), Offset(left, at), Offset(right, at), 1.5.dp.toPx(), pathEffect = dash)
            }
            // Debug builds only. L turns the bands on and off.
            if (showColumnBands) {
                val netBounds = CourtPosition.columnBounds(sport, 0f)
                val baseBounds = CourtPosition.columnBounds(sport, depth)
                for (i in 1 until CourtPosition.columns) {
                    drawLine(colours.target.copy(alpha = .6f), Offset(x(width / 2 + netBounds[i]), 0f),
                        Offset(x(width / 2 + baseBounds[i]), base), 1.5.dp.toPx(), pathEffect = dash)
                }
            }
            drawRect(Brush.easedVerticalGradient(listOf(Color.Transparent, Color.White), startY = 0f, endY = y(1f)),
                blendMode = BlendMode.DstIn)
        }
        for (metres in bounds.subList(1, CourtPosition.rows)) {
            // Round to the nearest half metre, for padel's 3.5 m.
            val halves = (metres * 2).roundToInt()
            Text(if (halves % 2 == 0) "${halves / 2} m" else "${halves / 2}.5 m", Modifier.align(Alignment.TopEnd)
                .offset(x = -courtLeft - 6.dp, y = metre * metres - 18.dp).clearAndSetSemantics {},
                color = colours.target, style = MaterialTheme.typography.labelSmall)
        }
        val hit = (courtSpan / 6).coerceIn(48.dp, 62.dp)
        rowCentres.forEachIndexed { row, depth ->
            repeat(CourtPosition.columns) { col ->
                val target = row * CourtPosition.columns + col + 1
                val visits = steps.count { it.target == target }
                val used = visits > 0
                val available = target in reachable
                Box(Modifier.offset(x = courtLeft + metre * (columns[col] * width) - hit / 2,
                    y = metre * depth - hit / 2).size(hit)) {
                    Box(Modifier.fillMaxSize().then(targetModifier(target)).clip(CircleShape)
                        .clickable(enabled = available) { add(target) }.semantics {
                            contentDescription = "Add target $target"
                            when {
                                used -> stateDescription = if (visits == 1) "In sequence once" else "In sequence $visits times"
                                !available -> stateDescription = "Out of reach from this bag position"
                            }
                        }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(48.dp)
                            .background(if (used) AdvancedRed else colours.idle.copy(alpha = if (available) 1f else .32f), CircleShape)
                            .border(if (used) 2.dp else 1.5.dp,
                                Color.White.copy(alpha = when {
                                    used -> 1f
                                    available -> .9f
                                    else -> .32f
                                }), CircleShape),
                            contentAlignment = Alignment.Center) {
                            Text("$target", color = Color.White.copy(alpha = if (used || available) 1f else .45f),
                                style = NumberStyle.PillLarge)
                        }
                    }
                    if (visits > 1) RepeatBadge(visits, Modifier.align(Alignment.Center).offset(x = (-17).dp, y = 17.dp))
                }
            }
        }
    }
}

@Composable
private fun RepeatBadge(visits: Int, modifier: Modifier) {
    Box(modifier.shadow(1.dp, MaterialTheme.shapes.extraSmall).background(Color.White, MaterialTheme.shapes.extraSmall)
        .padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text("$visits×", color = AdvancedRed, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black))
    }
}

@Composable
fun StepStats(step: Step) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val count = buildAnnotatedString {
        append("${step.count}")
        withStyle(NumberStyle.Suffix.copy(color = muted)) { append("×") }
    }
    val spin = if (step.spin < 0) "−${-step.spin}" else "${step.spin}"
    val feed = if (LocalFeedSeconds.current) buildAnnotatedString {
        append("${ProgramLevels.seconds(step.feed)}")
        withStyle(NumberStyle.Suffix.copy(color = muted)) { append(SecondsUnit) }
    } else AnnotatedString("${step.feed}")
    val values = listOf(count, AnnotatedString("${step.speed}"), AnnotatedString("${step.angle}°"),
        AnnotatedString(spin), feed)
    Row(Modifier.fillMaxWidth()) {
        values.forEachIndexed { i, value ->
            Text(value, Modifier.weight(1f).semantics { contentDescription = "${StatLabels[i]} ${value.text}" },
                style = NumberStyle.Medium, maxLines = 1, textAlign = TextAlign.Center)
        }
    }
}

@Preview(widthDp = 410, heightDp = 800, showBackground = true)
@Composable private fun EditorPreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    Editor(Drill("Cross-court recovery", steps = listOf(Step(3), Step(7), Step(3, feed = 5))), false, {}, {},
        "Cross-court recovery", { false }, start = {}, discard = {}, back = {}, finish = {})
} }

/** One Y1 program holds 25 visits on a full-size Bluetooth packet. */
internal const val MaxSequenceSteps = RandomGraph.LoopLength
