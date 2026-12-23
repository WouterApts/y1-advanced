package y1.advanced.app.ui.training

import y1.advanced.app.ui.components.AppAlertDialog
import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.CoverArt
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Preset
import y1.advanced.app.data.SessionVisit
import y1.advanced.app.data.Sport
import y1.advanced.app.data.TagCount
import y1.advanced.app.data.Training
import y1.advanced.app.data.TrainingEntry
import y1.advanced.app.data.TrainingItem
import y1.advanced.app.data.TrainingPlace
import y1.advanced.app.data.rankTags
import y1.advanced.app.ui.components.ActionGroupDivider
import y1.advanced.app.ui.components.ActionMenuItem
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.CardActionsDialog
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.FloatingBottomAction
import y1.advanced.app.ui.components.CreateButton
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.SlideUpOverlay
import y1.advanced.app.ui.components.TrainingNameDialog
import y1.advanced.app.ui.components.deleteMotion
import y1.advanced.app.ui.components.headerBand
import y1.advanced.app.ui.components.rememberDeleteMotion
import y1.advanced.app.ui.drill.ArrivalWash
import y1.advanced.app.ui.drill.DrillArrivalMillis
import y1.advanced.app.ui.drill.TrainingProgressBar
import y1.advanced.app.ui.drill.drawArrivalEdge
import y1.advanced.app.ui.drill.rememberArrival
import y1.advanced.app.ui.library.PresetDetail
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.BookmarkLabelStyle
import y1.advanced.app.ui.theme.BookmarkShape
import y1.advanced.app.ui.theme.DrillNameStyles
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.coverBadge
import y1.advanced.app.ui.theme.coverBadgeRim
import y1.advanced.app.ui.theme.coverProgressCurrent
import y1.advanced.app.ui.theme.coverProgressDone
import y1.advanced.app.ui.theme.coverProgressTrack
import y1.advanced.app.ui.theme.onCoverBadge
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlinx.coroutines.delay

/** The Training screen: the built-in and the user's own trainings as picture cards. */
@Composable
internal fun Trainings(store: AdvancedStore, selectedId: String, detail: String?, arriving: String?, closeDetail: () -> Unit, back: () -> Unit,
    open: (Training) -> Unit, create: (String) -> Unit, start: (Preset) -> Unit, customize: (Preset) -> Unit,
    history: () -> Unit) {
    var naming by rememberSaveable { mutableStateOf(false) }
    var copyingId by rememberSaveable { mutableStateOf<String?>(null) }
    var renamingId by rememberSaveable { mutableStateOf<String?>(null) }
    var coveringId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var arrivingId by rememberSaveable { mutableStateOf(arriving) }
    val query = rememberSaveable(saver = TextFieldState.Saver) { TextFieldState() }
    val colors = MaterialTheme.colorScheme
    val detailPreset = store.presets.firstOrNull { it.id == detail }
    val needle = query.text.toString().trim()
    fun matches(training: Training) = needle.isEmpty() || training.name.contains(needle, ignoreCase = true)
    val own = store.trainings.filter(::matches)
    val builtIn = store.builtInTrainings.filter(::matches)
    // The user's own trainings follow the built-ins and the line between them.
    fun gridIndex(id: String) = own.indexOfFirst { it.id == id }.takeIf { it >= 0 }
        ?.let { builtIn.size + (if (builtIn.isNotEmpty()) 1 else 0) + it }
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = arrivingId?.let(::gridIndex) ?: 0)
    val deletionRuns = rememberDeleteMotion(asking = deletingId != null)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    LaunchedEffect(arrivingId) {
        val id = arrivingId ?: return@LaunchedEffect
        withFrameNanos { }
        val shown = grid.layoutInfo.visibleItemsInfo.any { it.key == id }
        val index = gridIndex(id)
        if (!shown && index != null) grid.animateScrollToItem(index)
        // Clear it once it has played, so coming back to this screen does not play it again.
        delay(DrillArrivalMillis.toLong())
        arrivingId = null
    }
    // Keeps the list and Create training above the search keyboard.
    Box(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            var searchOpen by remember { mutableStateOf(false) }
            PageTitle("Training", back, modifier = Modifier.headerBand(grid.canScrollBackward)) {
                SearchField(query, "Search trainings") { searchOpen = it }
                HistoryButton(compact = searchOpen, history)
            }
            // Measure card names once from the grid width, so the first frame already has each row's final height.
            var barHeight by remember { mutableStateOf(0.dp) }
            BoxWithConstraints(Modifier.weight(1f)) {
                val titleWidthPx = with(density) { ((maxWidth - 32.dp - CardGap) / 2 - 24.dp).roundToPx().coerceAtLeast(1) }
                val fitted = remember(titleWidthPx, measurer) { HashMap<String, Pair<TextStyle, Int>>() }
                fun fitName(name: String): Pair<TextStyle, Int> = fitted.getOrPut(name) {
                    val constraints = Constraints(maxWidth = titleWidthPx)
                    val style = DrillNameStyles.firstOrNull {
                        !measurer.measure(name, it, maxLines = 2, constraints = constraints).hasVisualOverflow
                    } ?: DrillNameStyles.last()
                    val lines = measurer.measure(name, style, maxLines = 2, constraints = constraints).lineCount.coerceIn(1, 2)
                    style to lines
                }
                fun rowLines(list: List<Training>, i: Int) =
                    listOfNotNull(list.getOrNull(i), list.getOrNull(i xor 1)).maxOf { fitName(it.name).second }
                LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), state = grid,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp + barHeight),
                    horizontalArrangement = Arrangement.spacedBy(CardGap), verticalArrangement = Arrangement.spacedBy(CardGap)) {
                    itemsIndexed(builtIn, key = { _, it -> it.id }) { i, training ->
                        val items = store.itemsOf(training)
                        Box(deleteMotion(deletionRuns)) {
                            TrainingCard(training, items, training.id == selectedId, store.sport,
                                rowLines(builtIn, i), fitName(training.name).first, store.placeIn(training, items),
                                copy = { copyingId = training.id }) { open(training) }
                        }
                    }
                    if (builtIn.isNotEmpty() && (needle.isEmpty() || own.isNotEmpty())) {
                        item(key = "own-line", span = { GridItemSpan(maxLineSpan) }) {
                            HorizontalDivider(Modifier.padding(horizontal = 4.dp), color = colors.outlineVariant)
                        }
                    }
                    itemsIndexed(own, key = { _, it -> it.id }) { i, training ->
                        val items = store.itemsOf(training)
                        Box(deleteMotion(deletionRuns)) {
                            TrainingCard(training, items, training.id == selectedId, store.sport,
                                rowLines(own, i), fitName(training.name).first, store.placeIn(training, items),
                                arriving = arrivingId == training.id, copy = { copyingId = training.id },
                                rename = { renamingId = training.id }, cover = { coveringId = training.id },
                                delete = { deletingId = training.id }) { open(training) }
                        }
                    }
                    if (needle.isNotEmpty() && own.isEmpty() && builtIn.isEmpty()) {
                        item(key = "no-match", span = { GridItemSpan(maxLineSpan) }) { EmptyLine("No trainings match") }
                    }
                }
                FloatingBottomAction({ barHeight = it }) {
                    CreateButton("Create training", { naming = true }, large = true) { Icon(Icons.Rounded.Add, null) }
                }
            }
        }
        SlideUpOverlay(detailPreset) { preset, active ->
            PresetDetail(preset, selected = preset.id == selectedId, active = active,
                close = closeDetail,
                customize = { if (active) customize(preset) },
                start = { if (active) { closeDetail(); start(preset) } })
        }
    }
    if (naming) {
        TrainingNameDialog("New training", "Create", store.suggestTrainingName(), { store.trainingNameTaken(it, "") },
            close = { naming = false }) { name -> naming = false; create(name) }
    }
    store.trainings.find { it.id == renamingId }?.let { training ->
        TrainingNameDialog("Rename training", "Save", training.name, { store.trainingNameTaken(it, training.id) },
            close = { renamingId = null }) { name ->
            renamingId = null
            store.saveTraining(training.copy(name = name))
        }
    }
    store.trainings.find { it.id == coveringId }?.let { training ->
        CoverSheet(training, store.sport, dismiss = { coveringId = null }) { cover ->
            coveringId = null
            store.setTrainingCover(training, cover)
        }
    }
    copyingId?.let { id ->
        val source = (store.builtInTrainings + store.trainings).find { it.id == id }
        if (source == null) copyingId = null
        else TrainingNameDialog("Copy training?", "Copy", store.suggestTrainingCopyName(source), { store.trainingNameTaken(it, "") },
            close = { copyingId = null }) { name ->
            copyingId = null
            arrivingId = store.copyTraining(source, name).id
        }
    }
    store.trainings.find { it.id == deletingId }?.let { training ->
        AppAlertDialog(onDismissRequest = { deletingId = null }, title = { Text("Delete this training?") },
            text = { Text(training.name) },
            confirmButton = {
                TextButton({
                    deletingId = null
                    if (store.outing?.trainingId == training.id) store.endOuting(System.currentTimeMillis())
                    store.removeTraining(training)
                }) { ButtonLabel("Delete") }
            },
            dismissButton = { DialogDismissButton("Keep training") { deletingId = null } })
    }
}

@Composable
private fun HistoryButton(compact: Boolean, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // No fill, like the search icon beside it. The outline keeps it reading as a button.
    OutlinedButton(open, Modifier.padding(start = 4.dp, end = 4.dp).height(44.dp).animateContentSize(tween(220))
        .semantics { contentDescription = "History" }, shape = CircleShape,
        border = BorderStroke(1.dp, colors.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
        contentPadding = PaddingValues(horizontal = if (compact) 10.dp else 14.dp)) {
        Icon(Icons.Rounded.History, null, Modifier.size(22.dp), tint = colors.onSurfaceVariant)
        if (!compact) Text("History", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun EmptyLine(text: String) {
    Text(text, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchField(state: TextFieldState, description: String, onOpenChange: (Boolean) -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    var open by rememberSaveable { mutableStateOf(state.text.isNotEmpty()) }
    var focused by remember { mutableStateOf(false) }
    var focusOnOpen by remember { mutableStateOf(false) }
    val searching = state.text.isNotEmpty()
    val keyboard = WindowInsets.isImeVisible
    val progress by animateFloatAsState(if (open) 1f else 0f, tween(220), label = "search")
    LaunchedEffect(focusOnOpen) { if (focusOnOpen) { requester.requestFocus(); focusOnOpen = false } }
    LaunchedEffect(keyboard) { if (!keyboard && focused) focus.clearFocus() }
    LaunchedEffect(focused, searching) { if (!focused && !searching && !focusOnOpen) open = false }
    LaunchedEffect(open) { onOpenChange(open) }
    Box(Modifier.width(lerp(SearchClosed, SearchWidth, progress)).height(48.dp), contentAlignment = Alignment.CenterEnd) {
        if (open || progress > 0f) {
            BasicTextField(state, Modifier.fillMaxWidth().height(44.dp).focusRequester(requester)
                .onFocusChanged { focused = it.isFocused }.semantics { contentDescription = description },
                textStyle = type.bodyLarge.copy(color = colors.onSurface), lineLimits = TextFieldLineLimits.SingleLine,
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = { focus.clearFocus() },
                decorator = { inner ->
                    Row(Modifier.fillMaxSize().background(colors.surfaceContainerHigh.copy(alpha = progress), CircleShape)
                        .padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f).graphicsLayer { alpha = progress }, contentAlignment = Alignment.CenterStart) {
                            if (state.text.isEmpty()) Text("Search", style = type.bodyLarge, color = colors.onSurfaceVariant,
                                maxLines = 1, softWrap = false)
                            inner()
                        }
                        if (searching) {
                            IconButton({ state.clearText() }, Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.Close, "Clear search", Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                            }
                        } else Spacer(Modifier.width(8.dp))
                    }
                })
        } else {
            IconButton({ open = true; focusOnOpen = true }) {
                Icon(Icons.Rounded.Search, description, tint = colors.onSurfaceVariant)
            }
        }
    }
}

private val CardGap = 12.dp

private val SearchWidth = 188.dp

private val SearchClosed = 48.dp

private val TagRowHeight = 20.dp

private val TagRowGap = 5.dp

private val NameTagGap = 6.dp

private val BookmarkWidth = 38.dp

private val BookmarkHeight = 60.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrainingCard(training: Training, items: List<TrainingItem>, selected: Boolean, sport: Sport,
    rowLines: Int = 2, nameStyle: TextStyle = DrillNameStyles.first(), progress: TrainingPlace? = null,
    arriving: Boolean = false, copy: (() -> Unit)? = null, rename: (() -> Unit)? = null,
    cover: (() -> Unit)? = null, delete: (() -> Unit)? = null, open: () -> Unit) {
    var menu by remember(training.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val tags = remember(items) { rankTags(items) }
    val active = selected || progress != null
    // Heights follow the font size, so large text still fits.
    val nameHeight = with(density) { DrillNameStyles.first().lineHeight.toDp() } * rowLines
    val tagRow = maxOf(TagRowHeight, with(density) { MaterialTheme.typography.labelSmall.lineHeight.toDp() } + 6.dp)
    val (arrival, lift) = rememberArrival(arriving)
    val shape = MaterialTheme.shapes.large
    Surface(Modifier.fillMaxWidth().graphicsLayer { translationY = lift.value.dp.toPx() }
        .drawWithContent {
            drawContent()
            if (arrival.value > 0f) drawArrivalEdge(shape, colors.secondary.copy(alpha = arrival.value))
        }, shape = shape, color = colors.surface,
        border = BorderStroke(if (active) 1.5.dp else 1.dp, if (active) colors.primary else colors.outlineVariant)) {
        Column(Modifier.combinedClickable(role = Role.Button, onClick = open,
            onLongClickLabel = "More actions", onLongClick = { menu = true }).semantics {
            if (progress != null) stateDescription = "In progress, drill ${progress.current + 1} of ${items.size}"
            else if (selected) stateDescription = "Selected for training"
        }) {
            Box(Modifier.fillMaxWidth().aspectRatio(CoverAspect)) {
                TrainingCoverImage(training.cover, sport, Modifier.matchParentSize())
                DrillCountBookmark(items.size, Modifier.padding(start = 12.dp))
                progress?.let {
                    CoverProgressPill(items.size, it, Modifier.align(Alignment.BottomCenter)
                        .padding(start = 8.dp, end = 8.dp, bottom = 8.dp))
                }
            }
            Column(Modifier.drawBehind {
                if (arrival.value > 0f) drawRect(colors.secondaryContainer.copy(alpha = arrival.value * ArrivalWash))
            }.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 12.dp)
                .height(nameHeight + NameTagGap + tagRow * 3 + TagRowGap * 2)) {
                Text(training.name, style = nameStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(NameTagGap))
                RankedTags(tags, tagRow)
            }
        }
    }
    if (menu) CardActionsDialog(training.name, { menu = false }, section = "Training") {
        if (rename != null) ActionMenuItem("Rename", Icons.Rounded.Edit, { menu = false; rename() })
        if (cover != null) ActionMenuItem("Cover", Icons.Rounded.Image, { menu = false; cover() })
        if (copy != null) ActionMenuItem("Copy", Icons.Rounded.ContentCopy, { menu = false; copy() })
        if (delete != null) {
            ActionGroupDivider()
            ActionMenuItem("Delete", AdvancedIcons.Trash, { menu = false; delete() }, destructive = true)
        }
    }
}

@Composable
private fun CoverProgressPill(count: Int, place: TrainingPlace, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val played = place.done.size
    Row(modifier.fillMaxWidth().shadow(2.dp, CircleShape)
        .background(colors.coverBadge, CircleShape)
        .border(1.dp, colors.coverBadgeRim, CircleShape)
        .padding(horizontal = 9.dp, vertical = 4.dp)
        .clearAndSetSemantics {
            contentDescription = "Drill ${place.current + 1} of $count" + if (played > 0) ", $played played" else ""
        }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        TrainingProgressBar(count, place.current, place.done, Modifier.weight(1f),
            doneColor = colors.coverProgressDone, currentColor = colors.coverProgressCurrent,
            trackColor = colors.coverProgressTrack)
        Text("${place.current + 1}/$count", style = NumberStyle.Badge, color = colors.onCoverBadge, maxLines = 1)
    }
}

@Composable
private fun DrillCountBookmark(count: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val fill = colors.coverBadge
    val rim = colors.coverBadgeRim
    Column(modifier.widthIn(min = BookmarkWidth).heightIn(min = BookmarkHeight)
        .shadow(3.dp, BookmarkShape)
        .drawWithCache {
            val outline = BookmarkShape.createOutline(size, layoutDirection, this)
            val inset = 1.5.dp.toPx()
            val rimLine = Path().apply {
                moveTo(inset, 0f)
                lineTo(inset, size.height - inset * 1.8f)
                lineTo(size.width / 2, size.height * .8f - inset * 1.15f)
                lineTo(size.width - inset, size.height - inset * 1.8f)
                lineTo(size.width - inset, 0f)
            }
            val stroke = Stroke(1.dp.toPx())
            onDrawBehind {
                drawOutline(outline, fill)
                drawPath(rimLine, rim, style = stroke)
            }
        }
        .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 16.dp)
        .clearAndSetSemantics { contentDescription = if (count == 1) "1 drill" else "$count drills" },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$count", style = NumberStyle.Pill, color = colors.onCoverBadge, maxLines = 1)
        Text(if (count == 1) "drill" else "drills", style = BookmarkLabelStyle, color = colors.onCoverBadge, maxLines = 1)
    }
}

@Composable
private fun RankedTags(tags: List<TagCount>, rowHeight: Dp) {
    Column(Modifier.height(rowHeight * 3 + TagRowGap * 2), verticalArrangement = Arrangement.spacedBy(TagRowGap)) {
        tags.take(3).forEach { tag -> TagPill(tag.tag, Modifier.height(rowHeight)) }
    }
}

@Composable
private fun TagPill(tag: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.background(colors.surfaceContainerHigh, MaterialTheme.shapes.extraSmall)
        .padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
        Text(tag, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Preview(showBackground = true, widthDp = 410, heightDp = 860)
@Composable private fun TrainingCardsPreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    val toss = Preset("D1", "Toss", "Basic", emptyList(), listOf(SessionVisit(3)), BagPosition.CLOSE, listOf(BasicShot(2, 60, 0, 3)))
    val rally = Drill("Cross-court rally", "a", tags = listOf("Forehand", "Footwork"))
    val deep = Drill("Deep forehands", "b", tags = listOf("Forehand", "Backhand", "Slice"))
    val training = Training("Saturday hour", "t", listOf(TrainingEntry("a"), TrainingEntry("b"), TrainingEntry("D1"),
        TrainingEntry("a")), CoverArt.ForehandWoman.key)
    val items = training.entries.map { entry ->
        when (entry.drillId) { "a" -> TrainingItem(entry, rally, null); "b" -> TrainingItem(entry, deep, null)
            else -> TrainingItem(entry, null, toss) }
    }
    val bare = Training("Net rush and overheads", "n", listOf(TrainingEntry("D1")))
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(CardGap)) {
        Box(Modifier.weight(1f)) {
            TrainingCard(training, items, selected = true, sport = Sport.Tennis,
                progress = TrainingPlace(current = 2, done = setOf(0, 1))) {}
        }
        Box(Modifier.weight(1f)) {
            TrainingCard(bare, listOf(TrainingItem(bare.entries[0], null, toss)), selected = false, sport = Sport.Tennis) {}
        }
    }
} }
