package y1.advanced.app.ui.editor

import y1.advanced.app.ui.components.AppAlertDialog
import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.data.Drill
import y1.advanced.app.data.DrillState
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.Step
import y1.advanced.app.data.TagLibrary
import y1.advanced.app.geometry.CourtPosition
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.withBag
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.DrillNameDialog
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.components.SaveDrillDialog
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.SlideUpOverlay
import y1.advanced.app.ui.components.UnsavedChangesDialog
import y1.advanced.app.ui.drill.BagPositionButton
import y1.advanced.app.ui.drill.DrillPreviewButton
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.sequencePanel
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class GraphTool { Edit, Group }

private fun copyPosition(source: DrillState, states: List<DrillState>, visible: Rect): Offset {
    // Room for the number badges and the Repeat arrow on each side of a node.
    val horizontal = stateWidth(source).value / 2 + 80f
    val origin = Offset(source.x, source.y)
    val directions = listOf(Offset(horizontal, 0f), Offset(-horizontal, 0f), Offset(0f, 88f), Offset(0f, -88f),
        Offset(horizontal, 88f), Offset(-horizontal, 88f), Offset(horizontal, -88f), Offset(-horizontal, -88f))
    var distance = 1
    while (true) {
        val points = directions.map { origin + it * distance.toFloat() }.filter { point ->
            states.none { abs(it.x - point.x) < stateWidth(it).value / 2 + 60f && abs(it.y - point.y) < 80f }
        }
        if (points.isNotEmpty()) return points.minBy { point ->
            // Prefer a spot that is already on screen. A crowded board may need a small pan.
            (point - visible.nearestPoint(point)).getDistanceSquared()
        }
        distance++
    }
}

private fun Rect.nearestPoint(point: Offset) = Offset(point.x.coerceIn(left, right), point.y.coerceIn(top, bottom))

/** The Dynamic drill editor: the pattern board and the shot editor. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RandomDrillEditor(drill: Drill, isDraft: Boolean, change: (Drill) -> Unit, save: (Drill) -> Unit,
    suggestedName: String, nameTaken: (String) -> Boolean, tagLibrary: TagLibrary = TagLibrary.None,
    showGuideOnOpen: Boolean, onGuidePreferenceChange: (Boolean) -> Unit,
    onTestShot: (Step) -> Unit = {}, testingShot: Boolean = false, existing: Boolean = !isDraft, hasChanges: Boolean = false, start: (Long) -> Unit,
    discard: () -> Unit, back: () -> Unit) {
    val graph = remember(drill.graph) { requireNotNull(drill.graph).withBadges() }
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current.density
    val expansion = rememberEditorExpansion(drill.id)
    val scope = rememberCoroutineScope()
    var tool by rememberSaveable { mutableStateOf(GraphTool.Edit) }
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var memberId by rememberSaveable { mutableStateOf<String?>(null) }
    var stateId by rememberSaveable { mutableStateOf<String?>(null) }
    var dialog by rememberSaveable(drill.id) { mutableStateOf(if (showGuideOnOpen) "info" else "") }
    var panX by rememberSaveable(drill.id) { mutableFloatStateOf(0f) }
    var panY by rememberSaveable(drill.id) { mutableFloatStateOf(0f) }
    val pan = Offset(panX, panY)
    var centerOnOpen by rememberSaveable(drill.id) { mutableStateOf(!isDraft) }
    var board by remember(drill.id) { mutableStateOf(Rect.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val courtTargets = remember { mutableMapOf<Int, LayoutCoordinates>() }
    var dragged by remember { mutableStateOf<Int?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var openOnConnections by remember { mutableStateOf(false) }
    val past = remember(drill.id) { mutableStateListOf<Drill>() }
    val future = remember(drill.id) { mutableStateListOf<Drill>() }
    // One visit to the shot editor is one undo step, even if a slider crosses many levels.
    val shotOpenedWith = remember(drill.id, memberId != null) { drill }
    var copiedId by remember(drill.id) { mutableStateOf<String?>(null) }
    fun record(before: Drill, after: Drill) {
        if (before == after) return
        past.add(before)
        future.clear()
    }
    fun edit(next: Drill) {
        record(drill, next)
        change(next)
    }
    fun update(next: RandomGraph) = edit(drill.copy(graph = next.withBadges()))
    fun finishShot(edited: Drill, result: Drill = edited) {
        record(shotOpenedWith, edited)
        record(edited, result)
        if (result != drill) change(result)
        memberId = null
    }
    fun copyShot(source: DrillState, step: Step) {
        val width = board.width / density
        val height = board.height / density
        val marginX = minOf(50f, width / 2)
        val marginY = minOf(48f, height / 2)
        val visible = Rect(marginX - panX, marginY - panY, width - marginX - panX, height - marginY - panY)
        val point = copyPosition(source, graph.states, visible)
        val shift = visible.nearestPoint(point) - point
        panX += shift.x
        panY += shift.y
        val node = source.copyShot(step, point.x, point.y)
        val before = graph.replace(source)
        val edited = if (before == graph) drill else drill.copy(graph = before)
        copiedId = node.id
        finishShot(edited, edited.copy(graph = before.copy(states = before.states + node).withBadges()))
    }
    fun centerOnStart() {
        graph.start?.let {
            panX = board.width / (2 * density) - it.x
            panY = board.height / (2 * density) - it.y
        }
    }
    /** Centers the middle of the box around every shot, so the whole drill is in view when it opens. */
    fun centerOnGraph() {
        val states = graph.states.ifEmpty { return }
        val left = states.minOf { it.x - stateWidth(it).value / 2 }
        val right = states.maxOf { it.x + stateWidth(it).value / 2 }
        val top = states.minOf { it.y - stateHeight(it).value / 2 }
        val bottom = states.maxOf { it.y + stateHeight(it).value / 2 }
        panX = board.width / (2 * density) - (left + right) / 2
        panY = board.height / (2 * density) - (top + bottom) / 2
    }
    fun resetTool() { tool = GraphTool.Edit; selected = arrayListOf() }
    fun restore(from: MutableList<Drill>, to: MutableList<Drill>) {
        val previous = from.removeLastOrNull() ?: return
        to.add(drill)
        change(previous)
        resetTool()
    }
    fun leave() {
        when {
            tool != GraphTool.Edit -> resetTool()
            expansion.targetValue || expansion.settledValue -> scope.launch { expansion.animateTo(false) }
            !isDraft -> if (hasChanges) dialog = "leave" else back()
            graph.states.isEmpty() -> { discard(); back() }
            else -> dialog = "leave"
        }
    }
    BackHandler { leave() }
    fun add(target: Int, point: Offset) {
        val state = DrillState(listOf(ShotGeometry.newShot(CourtPosition.all[target - 1], drill.placement, customBag = drill.customBag)), point.x, point.y)
        update(graph.copy(states = graph.states + state))
        resetTool()
    }
    fun groupSelection() {
        val next = graph.group(selected)
        val group = next.states.first { it.id == selected.first() }
        val halfWidth = stateWidth(group).value / 2 + 10
        val room = board.width / density
        if (room >= 2 * halfWidth) panX = (group.x + panX).coerceIn(halfWidth, room - halfWidth) - group.x
        update(next)
        resetTool()
    }
    fun tapTarget(target: Int) {
        val width = board.width / density
        val columns = (width / 100).toInt().coerceIn(1, 5)
        val slots = generateSequence(0) { it + 1 }.map { n ->
            Offset((n % columns + .5f) * width / columns, 58f + 96 * (n / columns)) - pan
        }
        val point = slots.first { p -> graph.states.none { abs(it.x - p.x) < stateWidth(it).value / 2 + 64 && abs(it.y - p.y) < 64 } }
        if ((point.y + panY + 32) * density > board.height) panY = board.height / density - 48 - point.y
        add(target, point)
    }
    val drop by rememberUpdatedState<(Int) -> Unit> { target ->
        if (board.contains(finger)) add(target, (finger - board.topLeft) / density - pan)
        dragged = null
    }
    fun connect(source: DrillState, destination: DrillState) {
        val current = graph.states.first { it.id == source.id }
        val next = current.connect(destination.id)
        if (next != current) update(graph.replace(next))
    }
    fun pick(state: DrillState, member: Step?) {
        when (tool) {
            GraphTool.Group -> selected = ArrayList(if (state.id in selected) selected - state.id else selected + state.id)
            GraphTool.Edit -> {
                openOnConnections = false
                stateId = state.id
                memberId = (member ?: state.members.first()).id
            }
        }
    }
    val activeState = graph.states.find { it.id == stateId }
    val activeEdit = activeState?.members?.find { it.id == memberId }?.let { activeState to it }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        Column(Modifier.fillMaxSize()) {
            val title = if (isDraft) suggestedName else drill.name
            PageTitle(title, { leave() }, section = "Dynamic drill",
                onTitleClick = { dialog = if (existing) "details" else "rename" },
                titleScale = EditorTitleScale, actionGap = EditorTitleGap) {
                DrillPreviewButton(drill, title, start)
                BagPositionButton(drill.placement, { b, c -> edit(drill.withBag(b, c)) }, customBag = drill.customBag)
            }
            val panelTitle = when (tool) {
                GraphTool.Edit -> "Drill pattern"
                GraphTool.Group -> if (selected.isEmpty()) "Select shots" else "${selected.size} selected"
            }
            DrillEditorPane(Modifier.weight(1f).fillMaxWidth(), expansion, panelTitle, expandLabel = "Expand drill pattern",
                aspect = courtAspect(drill.placement.sport),
                leading = {
                    IconButton({ dialog = "info" }, Modifier.size(42.dp)) {
                        Icon(Icons.Outlined.Info, "How dynamic drills work", Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                    }
                },
                actions = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val grouping = tool == GraphTool.Group
                        val groupEnabled = graph.states.size > 1 || graph.states.any { it.members.size > 1 }
                        val groupLabel = if (grouping) "Cancel" else "Group"
                        val groupIcon = if (grouping) Icons.Rounded.Close else Icons.Rounded.Workspaces
                        val groupTextStyle = MaterialTheme.typography.labelMedium
                        BoxWithConstraints(Modifier.weight(1f).padding(horizontal = 2.dp), contentAlignment = Alignment.Center) {
                            val labelWidth = rememberTextMeasurer().measure(groupLabel, groupTextStyle).size.width
                            // Inner padding (20 dp), icon (15 dp) and gap (4 dp) take 39 dp beside the label.
                            val compact = maxWidth < 39.dp + with(LocalDensity.current) { labelWidth.toDp() }
                            val container = when {
                                !groupEnabled -> colors.surface.copy(alpha = 0f)
                                grouping -> colors.secondaryContainer
                                else -> colors.surface
                            }
                            val contentColor = when {
                                !groupEnabled -> colors.onSurface.copy(alpha = .38f)
                                grouping -> colors.onSecondaryContainer
                                else -> colors.onSurfaceVariant
                            }
                            val iconTint = if (groupEnabled) colors.secondary else colors.onSurface.copy(alpha = .38f)
                            Surface(
                                onClick = { if (grouping) resetTool() else tool = GraphTool.Group },
                                modifier = Modifier.height(30.dp).semantics { this.selected = grouping },
                                enabled = groupEnabled,
                                shape = CircleShape,
                                color = container,
                                contentColor = contentColor,
                                border = FilterChipDefaults.filterChipBorder(enabled = groupEnabled, selected = grouping)
                            ) {
                                Row(Modifier.padding(horizontal = if (compact) 8.dp else 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(groupIcon, if (compact) groupLabel else null, Modifier.size(15.dp), tint = iconTint)
                                    if (!compact) Text(groupLabel, style = groupTextStyle, maxLines = 1)
                                }
                            }
                        }
                        IconButton({ restore(past, future) }, Modifier.size(40.dp, 48.dp), enabled = past.isNotEmpty()) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, "Undo")
                        }
                        IconButton({ restore(future, past) }, Modifier.size(40.dp, 48.dp), enabled = future.isNotEmpty()) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, "Redo")
                        }
                    }
                }, court = {
                    val reachable = remember(drill.placement, drill.customBag, ShotGeometry.calibration) {
                        ShotGeometry.reachableTargets(drill.placement, drill.customBag)
                    }
                    TargetCourt(graph.targets, sport = drill.placement.sport, reachable = reachable, targetModifier = { target ->
                        if (target !in reachable) Modifier else Modifier.onGloballyPositioned { courtTargets[target] = it }.pointerInput(target) {
                            detectDragGestures(onDragStart = { at ->
                                finger = courtTargets.getValue(target).localToRoot(at)
                                dragged = target
                            }, onDragEnd = { drop(target) }, onDragCancel = { dragged = null }) { change, _ ->
                                change.consume()
                                finger = courtTargets.getValue(target).localToRoot(change.position)
                            }
                        }
                    }, add = { tapTarget(it) })
                }, contentInset = 0.dp) {
                RandomGraphBoard(graph, pan, selected, Modifier.fillMaxSize().onGloballyPositioned {
                    val bounds = it.boundsInRoot()
                    if (bounds.isEmpty) return@onGloballyPositioned
                    val previous = board
                    board = bounds
                    if (centerOnOpen) {
                        centerOnGraph()
                        centerOnOpen = false
                    } else if (!previous.isEmpty && previous.size != bounds.size) {
                        panX += (bounds.width - previous.width) / (2 * density)
                        panY += (bounds.height - previous.height) / (2 * density)
                    }
                },
                    copiedId = copiedId, centerOnStart = ::centerOnStart,
                    grouping = tool == GraphTool.Group,
                    panBy = { panX += it.x; panY += it.y },
                    move = { state, by ->
                        val current = graph.states.first { it.id == state.id }
                        update(graph.replace(current.copy(x = current.x + by.x, y = current.y + by.y)))
                    },
                    pick = { state, member -> pick(state, member) },
                    openConnections = { state ->
                        if (tool != GraphTool.Edit) return@RandomGraphBoard
                        openOnConnections = true
                        stateId = state.id
                        memberId = state.members.first().id
                    },
                    connect = { from, to -> connect(from, to) })
            }
            Box(Modifier.fillMaxWidth().background(colors.sequencePanel).padding(horizontal = 16.dp, vertical = 8.dp)) {
                val single = graph.states.find { selected.singleOrNull() == it.id }
                when (tool) {
                    GraphTool.Edit -> if (existing) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SecondaryButton("Details", { dialog = "details" }, Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                            }
                            Box(Modifier.weight(1f)) {
                                PrimaryButton("Save", { save(drill) }, enabled = hasChanges && graph.states.isNotEmpty()) {
                                    Icon(Icons.Rounded.Check, null)
                                }
                            }
                        }
                    } else PrimaryButton("Save drill", { dialog = "name" },
                        enabled = graph.states.isNotEmpty()) { Icon(Icons.Rounded.BookmarkAdd, null) }
                    GraphTool.Group -> if (single != null && single.members.size > 1) {
                        PrimaryButton("Ungroup shots", { update(graph.ungroup(single)); resetTool() })
                    } else PrimaryButton(if (selected.size < 2) "Group shots" else "Group ${selected.size} shots", {
                        if (selected.drop(1).any { id -> graph.states.first { it.id == id }.exits != mapOf(id to 100) }) dialog = "group"
                        else groupSelection()
                    }, enabled = selected.size >= 2)
                }
            }
        }
        dragged?.let { target ->
            Box(Modifier.offset { IntOffset((finger.x - origin.x - 19.dp.toPx()).roundToInt(),
                (finger.y - origin.y - 19.dp.toPx()).roundToInt()) }) { TargetBadge(target) }
        }
        SlideUpOverlay(activeEdit) { (state, step), active ->
            RandomShotDialog(graph, state, step, bag = drill.placement, customBag = drill.customBag,
                onBag = { b, c -> if (active) change(drill.withBag(b, c)) },
                selectMember = { if (active) memberId = it.id },
                update = { if (active) change(drill.copy(graph = it.withBadges())) },
                remove = { if (active) finishShot(drill, drill.copy(graph = graph.removeMember(state, step.id))) },
                copyShot = { source, member -> if (active) copyShot(source, member) },
                onTestShot = onTestShot, testingShot = testingShot, active = active, showConnections = openOnConnections,
                close = { finalGraph -> if (active) finishShot(if (finalGraph == graph) drill else drill.copy(graph = finalGraph)) })
        }
    }
    when (dialog) {
        "name" -> SaveDrillDialog(drill, if (isDraft) suggestedName else drill.name, nameTaken, tagLibrary = tagLibrary,
            close = { dialog = "" }) { saved ->
            dialog = ""; save(saved)
        }
        "details" -> SaveDrillDialog(drill, drill.name, nameTaken, tagLibrary = tagLibrary,
            title = "Drill details", confirmLabel = "Done", close = { dialog = "" }) { updated ->
            dialog = ""; edit(updated)
        }
        "rename" -> DrillNameDialog(if (isDraft) suggestedName else drill.name, nameTaken, close = { dialog = "" }) { name ->
            dialog = ""
            edit(drill.copy(name = name))
        }
        "info" -> DynamicHelpDialog(showGuideOnOpen, onGuidePreferenceChange) { dialog = "" }
        "group" -> AppAlertDialog(onDismissRequest = { dialog = "" }, title = { Text("Group these shots?") },
            text = { Text("The group will use the outgoing connections of ${graph.shotName(graph.states.first { it.id == selected.first() })}.") },
            confirmButton = { TextButton({ groupSelection(); dialog = "" }) { ButtonLabel("Group") } },
            dismissButton = { DialogDismissButton("Cancel") { dialog = "" } })
        "leave" -> if (isDraft) {
            AppAlertDialog(onDismissRequest = { dialog = "" }, title = { Text("Keep this draft?") },
                confirmButton = { TextButton({ back() }) { ButtonLabel("Keep draft") } },
                dismissButton = { DialogDismissButton("Discard") { discard(); back() } })
        } else {
            UnsavedChangesDialog(graph.states.isNotEmpty(),
                onSave = { dialog = ""; save(drill) },
                onDiscard = { dialog = ""; back() },
                onDismiss = { dialog = "" })
        }
    }
}

@Composable
private fun DynamicHelpDialog(showOnOpen: Boolean, onPreferenceChange: (Boolean) -> Unit, close: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val groupInstruction = buildAnnotatedString {
        append("Tap ")
        appendInlineContent("group", "Group")
        append(" to choose which shots go together. The drill picks a shot at random from the group.")
    }
    // A small copy of the Group pill, about one line high, so the lines around it keep their spacing.
    val groupButton = InlineTextContent(Placeholder(4.9.em, 1.55.em, PlaceholderVerticalAlign.TextCenter)) {
        Surface(Modifier.fillMaxSize().clearAndSetSemantics {}, shape = CircleShape,
            border = FilterChipDefaults.filterChipBorder(enabled = true, selected = false),
            color = colors.surface, contentColor = colors.onSurfaceVariant) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Workspaces, null, Modifier.size(13.dp), tint = colors.secondary)
                Text("Group", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
    AppAlertDialog(onDismissRequest = close, title = { Text("Dynamic Drills") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Connect targets and choose how often each shot follows another.",
                style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
            HelpItem(Icons.Rounded.AddCircleOutline, "Add a shot", AnnotatedString("Tap a target position on court, or drag it into the board."))
            HelpItem(Icons.Rounded.Flag, "Starting shot", AnnotatedString("The flag marks the shot the drill begins " +
                "with. To begin somewhere else, tap a shot and then tap its flag."))
            HelpItem(Icons.Rounded.OpenWith, "Move & pan", AnnotatedString("Drag a node to move it. Drag the background to pan. Double-tap the board to center the starting shot."))
            HelpItem(Icons.Rounded.Timeline, "Connect shots", AnnotatedString("Long-press a node and drag to another node to connect them."))
            HelpItem(Icons.Rounded.Tune, "Edit & chances", AnnotatedString("Tap a node to edit its settings. Tap a percentage to change its chances."))
            HelpItem(Icons.Rounded.Timer, "Extra time", AnnotatedString("Under Connections, tap a connection to give its shot more time " +
                "when it follows this one, such as time to recover after a lob."))
            HelpItem(Icons.Rounded.Workspaces, "Group shots", groupInstruction, mapOf("group" to groupButton))
        }
    }, dismissButton = {
        Row(Modifier.toggleable(value = !showOnOpen, role = Role.Checkbox, onValueChange = { onPreferenceChange(!it) })
            .heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = !showOnOpen, onCheckedChange = null)
            Text("Don’t show this again", style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
        }
    }, confirmButton = { TextButton(close) { ButtonLabel("Got it") } })
}

@Composable
private fun HelpItem(icon: ImageVector, title: String, detail: AnnotatedString,
    inlineContent: Map<String, InlineTextContent> = emptyMap()) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.padding(top = 1.dp).size(18.dp), tint = colors.secondary)
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, inlineContent = inlineContent)
        }
    }
}

@Preview(widthDp = 410, heightDp = 860, showBackground = true)
@Composable private fun RandomDrillPreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    val group = DrillState(listOf(Step(13), Step(14, count = 2), Step(15)), 110f, 64f, id = "group", chances = mapOf("group" to 80, "short" to 20))
    val short = DrillState(listOf(Step(2)), 200f, 195f, id = "short", chances = mapOf("group" to 100))
    RandomDrillEditor(Drill("Baseline recovery", graph = RandomGraph(listOf(group, short))), false,
        {}, {}, "Baseline recovery", { false }, showGuideOnOpen = false, onGuidePreferenceChange = {}, start = {}, discard = {}, back = {})
} }
