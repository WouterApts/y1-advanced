package y1.advanced.app.ui.training

import y1.advanced.app.ui.components.AppAlertDialog
import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Preset
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.SessionVisit
import y1.advanced.app.data.Training
import y1.advanced.app.data.TrainingEntry
import y1.advanced.app.data.TrainingItem
import y1.advanced.app.data.cardDrill
import y1.advanced.app.geometry.heading
import y1.advanced.app.ui.components.ActionMenu
import y1.advanced.app.ui.components.ActionMenuDivider
import y1.advanced.app.ui.components.ActionMenuItem
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.BottomAction
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.ColouredButton
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.BarButtonHeight
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.TrainingNameDialog
import y1.advanced.app.ui.components.headerBand
import y1.advanced.app.ui.components.showBriefSnackbar
import y1.advanced.app.ui.drill.LandingCourt
import y1.advanced.app.ui.drill.cardLandingSpots
import y1.advanced.app.ui.drill.BagIcon
import y1.advanced.app.ui.drill.BallLimitStepper
import y1.advanced.app.ui.drill.CardActionHeight
import y1.advanced.app.ui.drill.DrillCard
import y1.advanced.app.ui.drill.DrillCardShape
import y1.advanced.app.ui.drill.DrillPreviewButton
import y1.advanced.app.ui.drill.TrainingProgressBar
import y1.advanced.app.ui.drill.revealOpening
import y1.advanced.app.ui.editor.StepSwipe
import y1.advanced.app.ui.editor.SwipedRow
import y1.advanced.app.ui.editor.closeSwipeOnBackgroundTap
import y1.advanced.app.ui.editor.rememberSwipedRow
import y1.advanced.app.ui.library.drillTypeIcon
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.success
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.util.UUID

@Serializable
internal enum class PlaylistMode { View, New }

/** A training's drills in playing order, with editing. */
@Composable
internal fun Playlist(store: AdvancedStore, training: Training, current: Int?, done: Set<Int>, mode: PlaylistMode, back: () -> Unit,
    start: (Int) -> Unit, copy: (String) -> Unit, delete: () -> Unit, customize: (Preset) -> Unit, edit: (Drill) -> Unit,
    end: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val editable = !store.isBuiltInTraining(training.id)
    val items = remember(training, store.drills, store.presets) { store.itemsOf(training) }
    var editing by rememberSaveable(training.id) { mutableStateOf(editable && mode != PlaylistMode.View) }
    var adding by rememberSaveable(training.id) { mutableStateOf(false) }
    // Opening a card keeps the training's place. Start here in the card starts from that drill.
    val marked = (current ?: 0).coerceIn(0, (items.size - 1).coerceAtLeast(0))
    var renaming by rememberSaveable { mutableStateOf(false) }
    var copying by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var covering by rememberSaveable { mutableStateOf(false) }
    var customizing by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(training)
    val messages = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val swiped = rememberSwipedRow(list)
    LaunchedEffect(editing) { swiped.close() }
    var openEntry by rememberSaveable(training.id) { mutableStateOf<String?>(null) }
    val leave = {
        if (!swiped.close()) {
            if (editing && items.isNotEmpty()) editing = false else back()
        }
    }
    BackHandler(editing && items.isNotEmpty(), onBack = leave)

    fun tap(item: TrainingItem) {
        if (openEntry == item.entry.id) { openEntry = null; return }
        openEntry = item.entry.id
        scope.revealOpening(list, item.entry.id)
    }

    fun change(next: Training) = store.saveTraining(next)
    fun remove(entry: TrainingEntry) {
        swiped.close()
        val now = latest
        val index = now.entries.indexOfFirst { it.id == entry.id }
        if (index < 0) return
        change(now.copy(entries = now.entries.filterNot { it.id == entry.id }))
        messages.currentSnackbarData?.dismiss()
        scope.launch {
            if (messages.showBriefSnackbar("Drill removed", "Undo", 2200L) == SnackbarResult.ActionPerformed) {
                val updated = latest
                if (updated.entries.none { it.id == entry.id }) {
                    change(updated.copy(entries = updated.entries.toMutableList()
                        .apply { add(index.coerceAtMost(size), entry) }))
                }
            }
        }
    }
    fun copyEntry(entry: TrainingEntry) {
        val now = latest
        val index = now.entries.indexOfFirst { it.id == entry.id }
        if (index < 0) return
        val copied = TrainingEntry(entry.drillId, balls = entry.balls)
        change(now.copy(entries = now.entries.toMutableList().apply { add(index + 1, copied) }))
        messages.currentSnackbarData?.dismiss()
        scope.launch {
            if (messages.showBriefSnackbar("Drill copied", "Undo", 1800L) == SnackbarResult.ActionPerformed) {
                val updated = latest
                change(updated.copy(entries = updated.entries.filterNot { it.id == copied.id }))
            }
        }
    }
    fun setBalls(entry: TrainingEntry, balls: Int?) {
        val now = latest
        change(now.copy(entries = now.entries.map { if (it.id == entry.id) it.copy(balls = balls) else it }))
    }
    var limiting by rememberSaveable(training.id) { mutableStateOf<String?>(null) }
    val reorder = rememberReorderableLazyListState(list) { from, to ->
        val now = latest
        change(now.move(now.entries.indexOfFirst { it.id == from.key }, now.entries.indexOfFirst { it.id == to.key }))
    }

    Column(Modifier.fillMaxSize().closeSwipeOnBackgroundTap(swiped)) {
        val count = if (items.size == 1) "1 drill" else "${items.size} drills"
        val reached = current?.takeIf { !editing && it in items.indices }
        Column(Modifier.headerBand(list.canScrollBackward)) {
            PageTitle(training.name, leave,
                section = when {
                    editing -> "Editing · $count"
                    reached != null -> "Drill ${reached + 1} of ${items.size}"
                    else -> count
                }, onTitleClick = if (editable) ({ renaming = true }) else null) {
                when {
                    !editable -> IconButton({ copying = true }) { Icon(Icons.Rounded.ContentCopy, "Copy to My Trainings") }
                    // Keep the width of the Edit and More buttons, so a two-line title does not reflow when editing
                    // starts.
                    editing -> Spacer(Modifier.width(96.dp))
                    else -> {
                        IconButton({ editing = true }) { Icon(Icons.Rounded.EditNote, "Edit training") }
                        Box {
                            IconButton({ menu = true }) {
                                Icon(Icons.Rounded.MoreVert, "More actions", tint = colors.onSurfaceVariant)
                            }
                            ActionMenu(menu, { menu = false }) {
                                ActionMenuItem("Cover", Icons.Rounded.Image, { menu = false; covering = true })
                                ActionMenuItem("Copy", Icons.Rounded.ContentCopy, {
                                    menu = false
                                    copy(store.suggestTrainingName(training.name))
                                })
                                ActionMenuDivider()
                                ActionMenuItem("Delete", AdvancedIcons.Trash, { menu = false; deleting = true }, destructive = true)
                            }
                        }
                    }
                }
            }
            reached?.let {
                TrainingProgressBar(items.size, it, done, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp))
            }
        }
        Box(Modifier.weight(1f)) {
            if (items.isEmpty()) {
                Text("No drills yet", Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                    style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            }
            LazyColumn(Modifier.fillMaxSize(), state = list,
                contentPadding = PaddingValues(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) {
                itemsIndexed(items, key = { _, item -> item.entry.id }) { index, item ->
                    val moves = (index > 0 && items[index - 1].bagKey != item.bagKey).let { if (it) item else null }
                    val nextMoves = index < items.lastIndex && items[index + 1].bagKey != item.bagKey
                    val first = index == 0
                    val last = index == items.lastIndex
                    if (editing) ReorderableItem(reorder, item.entry.id) { dragging ->
                        val actions = buildList {
                            if (index > 0) add(CustomAccessibilityAction("Move up") { change(latest.move(index, index - 1)); true })
                            if (index < items.size - 1) {
                                add(CustomAccessibilityAction("Move down") { change(latest.move(index, index + 1)); true })
                            }
                            add(CustomAccessibilityAction("Set balls") { limiting = item.entry.id; true })
                            add(CustomAccessibilityAction("Copy drill") { copyEntry(item.entry); true })
                            add(CustomAccessibilityAction("Remove drill") { remove(item.entry); true })
                        }
                        TrainingStep(first, last, moves, nextMoves, Modifier.draggableHandle(onDragStarted = { swiped.close() })
                            .semantics { contentDescription = "Drag ${item.name}"; customActions = actions }, GripGap, disc = {
                            StepDisc(index, marked = false, done = false)
                            Icon(Icons.Rounded.DragIndicator, null, Modifier.padding(top = 4.dp).size(20.dp),
                                tint = colors.onSurfaceVariant)
                        }) {
                            EditCard(item, swiped, dragging, actions, balls = { limiting = item.entry.id }, copy = { copyEntry(item.entry) },
                                remove = { remove(item.entry) })
                        }
                    } else TrainingStep(first, last, moves, nextMoves, disc = { StepDisc(index, index == marked, index in done) }) {
                        PlayCard(item, marked = index == marked, open = openEntry == item.entry.id,
                            inlinePreview = store.inlineDrillPreview, tap = { tap(item) },
                            startHere = { start(index) }, edit = edit,
                            customize = { preset -> customizing = preset.id })
                    }
                }
            }
            SnackbarHost(messages, Modifier.align(Alignment.BottomCenter))
        }
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = .7f))
        if (editing || (editable && items.isEmpty())) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Add drills", { adding = true }, Modifier.weight(1f), minHeight = BarButtonHeight, onWash = true) {
                    Icon(Icons.Rounded.Add, null)
                }
                Box(Modifier.weight(1f)) {
                    PrimaryButton("Done", { editing = false }, enabled = items.isNotEmpty(), minHeight = BarButtonHeight) {
                        Icon(Icons.Rounded.Check, null)
                    }
                }
            }
        } else {
            val label = when {
                current != null && marked == current -> "Continue"
                marked == 0 -> "Start training"
                else -> "Start from drill ${marked + 1}"
            }
            if (current != null) {
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("End training", end, minHeight = BarButtonHeight, onWash = true) {
                        Icon(Icons.Rounded.Flag, null)
                    }
                    Box(Modifier.weight(1f)) {
                        PrimaryButton(label, { start(marked) }, minHeight = BarButtonHeight) { Icon(Icons.Rounded.PlayArrow, null) }
                    }
                }
            } else BottomAction {
                PrimaryButton(label, { start(marked) }, enabled = items.isNotEmpty(), large = true) {
                    Icon(Icons.Rounded.PlayArrow, null)
                }
            }
        }
    }
    if (adding) {
        AddDrillsSheet(store, training, dismiss = { adding = false }) { ids ->
            adding = false
            change(latest.copy(entries = latest.entries + ids.map { TrainingEntry(it) }))
        }
    }
    limiting?.let { id ->
        val entry = training.entries.find { it.id == id }
        if (entry == null) limiting = null
        else BallLimitDialog(entry.balls, close = { limiting = null }) { balls -> limiting = null; setBalls(entry, balls) }
    }
    if (renaming) {
        TrainingNameDialog("Rename training", "Save", training.name, { store.trainingNameTaken(it, training.id) },
            close = { renaming = false }) { name -> renaming = false; change(latest.copy(name = name)) }
    }
    if (copying) {
        TrainingNameDialog("Copy training?", "Copy", store.suggestTrainingCopyName(training), { store.trainingNameTaken(it, "") },
            close = { copying = false }) { name -> copying = false; copy(name) }
    }
    if (covering) {
        CoverSheet(training, store.sport, dismiss = { covering = false }) { cover ->
            covering = false
            store.setTrainingCover(latest, cover)
        }
    }
    customizing?.let { id ->
        val preset = store.presets.find { it.id == id }
        if (preset == null) customizing = null
        else AppAlertDialog(
            onDismissRequest = { customizing = null },
            title = { Text("Customize a copy?") },
            text = {
                Text("Built-in drills can’t be edited directly. This opens an editable copy of “${preset.name}” that you can save to My Drills.")
            },
            confirmButton = {
                Button({ customizing = null; customize(preset) }) { ButtonLabel("Copy & edit") }
            },
            dismissButton = { DialogDismissButton("Cancel") { customizing = null } }
        )
    }
    if (deleting) {
        AppAlertDialog(onDismissRequest = { deleting = false }, title = { Text("Delete this training?") },
            text = { Text(training.name) },
            confirmButton = { TextButton({ deleting = false; delete() }) { ButtonLabel("Delete") } },
            dismissButton = { DialogDismissButton("Keep training") { deleting = false } })
    }
}

private val Gutter = 44.dp
private val CardGap = 10.dp
private val DiscSize = 28.dp
private val DiscCentre = 28.dp
private val MarkerHeight = 32.dp
private val GripGap = 28.dp

@Composable
private fun TrainingStep(first: Boolean, last: Boolean, moves: TrainingItem?, nextMoves: Boolean,
    gutter: Modifier = Modifier, gap: Dp = 0.dp, disc: @Composable ColumnScope.() -> Unit, card: @Composable () -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    val centre = (if (moves != null) MarkerHeight else 0.dp) + DiscCentre
    Row(Modifier.fillMaxWidth().drawBehind {
        val x = Gutter.toPx() / 2
        val pen = 2.dp.toPx()
        drawLine(line, Offset(x, if (first) centre.toPx() else 0f), Offset(x, centre.toPx()), pen)
        val resume = (centre + DiscSize / 2 + gap).toPx()
        if (!last && resume < size.height) drawLine(line, Offset(x, resume), Offset(x, size.height), pen)
    }.padding(bottom = if (last || nextMoves) 0.dp else CardGap)) {
        Column(Modifier.width(Gutter).then(gutter).padding(top = centre - DiscSize / 2, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, content = disc)
        Column(Modifier.weight(1f)) {
            moves?.let { BagMoveMarker(it) }
            card()
        }
    }
}

@Composable
private fun StepDisc(index: Int, marked: Boolean, done: Boolean) {
    val colors = MaterialTheme.colorScheme
    val fill = when {
        marked -> AdvancedRed
        done -> colors.success
        else -> colors.background
    }
    val edge = if (marked || done) Modifier else Modifier.border(1.dp, colors.outlineVariant, CircleShape)
    Box(Modifier.size(DiscSize).background(fill, CircleShape).then(edge)
        .semantics { contentDescription = "Drill ${index + 1}" + if (done) ", done" else "" },
        contentAlignment = Alignment.Center) {
        when {
            marked -> Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp), tint = Color.White)
            done -> Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = Color.White)
            else -> Text("${index + 1}", style = NumberStyle.Small, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlayCard(item: TrainingItem, marked: Boolean, open: Boolean, inlinePreview: Boolean, tap: () -> Unit,
    startHere: () -> Unit, edit: (Drill) -> Unit, customize: (Preset) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val drill = remember(item.drill, item.preset) { item.cardDrill }
    DrillCard(drill, selected = marked, expanded = open, toggle = tap, preset = item.preset, inlinePreview = inlinePreview,
        selectedLabel = "Start begins here", toggleLabel = if (open) "Hide actions" else "Show actions",
        balls = item.ballLimit) { previewShown ->
        if (!previewShown) DrillPreviewButton(drill, preset = item.preset, start = { startHere() })
        val preset = item.preset
        val own = item.drill
        val buttonPadding = PaddingValues(horizontal = if (previewShown) 10.dp else 6.dp)
        if (preset != null) {
            SecondaryButton("Customize", { customize(preset) }, Modifier.weight(1f), minHeight = CardActionHeight,
                contentPadding = buttonPadding,
                icon = if (previewShown) ({ Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp)) }) else null)
        } else if (own != null) {
            SecondaryButton("Edit", { edit(own) }, Modifier.weight(1f), minHeight = CardActionHeight,
                contentPadding = buttonPadding,
                icon = if (previewShown) ({ Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)) }) else null)
        }
        ColouredButton(startHere, colors.primary, colors.onPrimary,
            Modifier.weight(1f).height(CardActionHeight), enabled = drill.runnable,
            contentPadding = buttonPadding) {
            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
            Spacer(Modifier.width(4.dp))
            Text("Start here", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false,
                overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun EditCard(item: TrainingItem, swiped: SwipedRow, dragging: Boolean, actions: List<CustomAccessibilityAction>,
    balls: () -> Unit, copy: () -> Unit, remove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    val drill = remember(item.drill, item.preset) { item.cardDrill }
    Surface(shape = DrillCardShape, shadowElevation = if (dragging) 5.dp else 0.dp) {
        StepSwipe(item.entry.id, swiped, DrillCardShape, Modifier.fillMaxWidth(), gesturesEnabled = !dragging,
            copy = copy, remove = remove) {
            // A plain background under the card keeps the swipe colours out of its rounded corners.
            Box(Modifier.weight(1f).background(colors.surface)) {
                DrillCard(drill, selected = false, expanded = false, toggle = { if (!swiped.close()) menu = true }, preset = item.preset,
                    modifier = Modifier.semantics { customActions = actions }, toggleLabel = "Drill actions",
                    balls = item.ballLimit)
                ActionMenu(menu, { menu = false }) {
                    ActionMenuItem("Balls", Icons.Rounded.SportsBaseball, { menu = false; balls() })
                    ActionMenuItem("Copy", Icons.Rounded.ContentCopy, { menu = false; copy() })
                    ActionMenuDivider()
                    ActionMenuItem("Remove", AdvancedIcons.Trash, { menu = false; remove() }, destructive = true)
                }
            }
        }
    }
}

@Composable
private fun BagMoveMarker(next: TrainingItem) {
    val colors = MaterialTheme.colorScheme
    val where = next.bagName
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) {
        contentDescription = "Move the bag to $where"
    }, contentAlignment = Alignment.Center) {
        HorizontalDivider(color = colors.outlineVariant)
        BagMovePill(where)
    }
}

@Composable
internal fun BagMovePill(where: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.height(24.dp).background(colors.surfaceContainerHigh, CircleShape)
        .border(1.dp, colors.outlineVariant, CircleShape).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        BagIcon(width = 10.dp, height = 12.dp)
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(13.dp), tint = colors.onSurfaceVariant)
        Text(where, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelSmall, color = colors.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BallLimitDialog(initial: Int?, close: () -> Unit, save: (Int?) -> Unit) {
    var balls by rememberSaveable { mutableStateOf(initial) }
    AppAlertDialog(onDismissRequest = close, title = { Text("Balls") },
        text = { BallLimitStepper(balls, { balls = it }, Modifier.fillMaxWidth(), large = true) },
        confirmButton = { TextButton({ save(balls) }) { ButtonLabel("Done") } },
        dismissButton = { DialogDismissButton("Cancel", close) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddDrillsSheet(store: AdvancedStore, training: Training, dismiss: () -> Unit, add: (List<String>) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var chosen by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val drills = store.drills.filter { it.runnable }
    val builtIns = store.presets.filter { it.category != "Calibration" }
    fun toggle(id: String) { chosen = ArrayList(if (id in chosen) chosen - id else chosen + id) }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth()) {
            Text("Add drills", Modifier.padding(horizontal = 24.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall)
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(vertical = 8.dp)) {
                if (drills.isNotEmpty()) item { SheetHeading("My Drills") }
                drills.forEach { drill ->
                    item(key = drill.id) {
                        PickRow(drill, null, drill.id in chosen,
                            training.entries.count { it.drillId == drill.id }) { toggle(drill.id) }
                    }
                }
                if (builtIns.isNotEmpty()) item { SheetHeading("Built-in") }
                builtIns.forEach { preset ->
                    item(key = preset.id) {
                        PickRow(remember(preset) { preset.cardDrill() }, preset, preset.id in chosen,
                            training.entries.count { it.drillId == preset.id }) { toggle(preset.id) }
                    }
                }
            }
            Box(Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 16.dp)) {
                PrimaryButton(when (chosen.size) {
                    0 -> "Add drills"
                    1 -> "Add 1 drill"
                    else -> "Add ${chosen.size} drills"
                }, { add(chosen.toList()) }, enabled = chosen.isNotEmpty()) { Icon(Icons.Rounded.Add, null) }
            }
        }
    }
}

@Composable
private fun SheetHeading(title: String) {
    Text(title, Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickRow(drill: Drill, preset: Preset?, checked: Boolean, times: Int, toggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val spots = remember(drill, preset) { cardLandingSpots(drill, preset) }
    val sport = drill.customBag?.sport ?: drill.placement.sport
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = { toggle() })
        .padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Checkbox(checked, null, colors = CheckboxDefaults.colors(checkedColor = colors.secondary,
            checkmarkColor = colors.onSecondary))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(preset?.name ?: drill.name.ifBlank { "Untitled drill" }, style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(drillTypeIcon(drill.type), null, Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                    Caption(drill.type.label)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    BagIcon(width = 12.dp, height = 14.dp)
                    Caption(drill.placementLabel)
                }
            }
        }
        if (times > 0) TimesPill(times)
        LandingCourt(spots, sport, Modifier.width(58.dp), dotRadius = 3.dp)
    }
}

@Composable
private fun TimesPill(times: Int) {
    Text("×$times", Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraSmall)
        .padding(horizontal = 7.dp, vertical = 2.dp).semantics { contentDescription = "In this training $times times" },
        style = NumberStyle.Badge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddToTrainingSheet(trainings: List<Training>, sport: Sport, drillId: String, dismiss: () -> Unit,
    newTraining: () -> Unit, pick: (Training) -> Unit) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface) {
        Text("Add to training", Modifier.padding(horizontal = 24.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item(key = "new") {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = newTraining).heightIn(min = 64.dp)
                    .padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(72.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(36.dp).background(colors.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Add, null, tint = colors.secondary)
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Text("New training", style = MaterialTheme.typography.titleMedium)
                }
            }
            itemsIndexed(trainings, key = { _, it -> it.id }) { _, training ->
                HorizontalDivider(Modifier.padding(start = 112.dp, end = 24.dp), color = colors.outlineVariant)
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { pick(training) }.heightIn(min = 80.dp)
                    .padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    TrainingCoverImage(training.cover, sport, Modifier.size(72.dp, 56.dp).clip(MaterialTheme.shapes.small))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(training.name, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Caption(if (training.entries.size == 1) "1 drill" else "${training.entries.size} drills")
                    }
                    val times = training.entries.count { it.drillId == drillId }
                    if (times > 0) TimesPill(times)
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 410, heightDp = 860)
@Composable private fun PlayCardsPreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    val toss = Preset("D1", "Toss", "Basic", emptyList(), listOf(SessionVisit(7)), BagPosition.CLOSE, listOf(BasicShot(2, 60, 0, 7)))
    val dynamic = Drill("Cross-court recovery", bagPosition = BagPosition.BASELINE, graph = RandomGraph())
    val items = listOf(TrainingItem(TrainingEntry("D1"), null, toss), TrainingItem(TrainingEntry("x"), dynamic, null),
        TrainingItem(TrainingEntry("x"), dynamic, null))
    Column(Modifier.padding(start = 4.dp, end = 16.dp, top = 8.dp)) {
        items.forEachIndexed { i, item ->
            val moves = if (i > 0 && items[i - 1].bagKey != item.bagKey) item else null
            val nextMoves = i < items.lastIndex && items[i + 1].bagKey != item.bagKey
            TrainingStep(i == 0, i == items.lastIndex, moves, nextMoves, disc = { StepDisc(i, marked = i == 1, done = i < 1) }) {
                PlayCard(item, marked = i == 1, open = false, inlinePreview = false, tap = {}, startHere = {},
                    edit = {}, customize = {})
            }
        }
    }
} }
