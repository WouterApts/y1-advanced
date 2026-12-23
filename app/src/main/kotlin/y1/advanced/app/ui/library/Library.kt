package y1.advanced.app.ui.library

import y1.advanced.app.ui.components.AppAlertDialog
import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.AllDrills
import y1.advanced.app.data.BagFilterOption
import y1.advanced.app.data.Drill
import y1.advanced.app.data.DrillFilter
import y1.advanced.app.data.DrillSort
import y1.advanced.app.data.DrillType
import y1.advanced.app.data.Preset
import y1.advanced.app.data.RunMode
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Training
import y1.advanced.app.data.TrainingEntry
import y1.advanced.app.data.allBagFilterOptions
import y1.advanced.app.data.cardTargets
import y1.advanced.app.data.feedShown
import y1.advanced.app.data.filterAndSortDrills
import y1.advanced.app.data.normalizeTag
import y1.advanced.app.data.tagMatchCounts
import y1.advanced.app.geometry.ShotFlight
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.ui.components.BottomAction
import y1.advanced.app.ui.components.FloatingBottomAction
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.CreateButton
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.components.SaveDrillDialog
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.SelectedBadge
import y1.advanced.app.ui.components.TagChip
import y1.advanced.app.ui.components.TagEditDialog
import y1.advanced.app.ui.components.deleteMotion
import y1.advanced.app.ui.components.rememberDeleteMotion
import y1.advanced.app.ui.components.TagSearchField
import y1.advanced.app.ui.components.TrainingNameDialog
import y1.advanced.app.ui.components.holdHeight
import y1.advanced.app.ui.components.LocalFeedSeconds
import y1.advanced.app.ui.components.showBriefSnackbar
import y1.advanced.app.ui.drill.BagCourt
import y1.advanced.app.ui.drill.BagIcon
import y1.advanced.app.ui.drill.BagSelectionCheck
import y1.advanced.app.ui.drill.DrillArrivalMillis
import y1.advanced.app.ui.drill.LibraryDrillCard
import y1.advanced.app.ui.drill.PresetFlightCourt
import y1.advanced.app.ui.drill.PreviewShot
import y1.advanced.app.ui.drill.SideViewBagPicker
import y1.advanced.app.ui.drill.SideViewHeight
import y1.advanced.app.ui.drill.TargetTrail
import y1.advanced.app.ui.drill.centredBagPositions
import y1.advanced.app.ui.drill.compactSummary
import y1.advanced.app.ui.drill.drillPreviewShots
import y1.advanced.app.ui.drill.previewClearingFlight
import y1.advanced.app.ui.drill.revealOpening
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.training.AddToTrainingSheet
import y1.advanced.app.ui.training.SearchField
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.SportsBaseball
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The detail page of a built-in drill. */
@Composable
internal fun PresetDetail(preset: Preset, selected: Boolean, active: Boolean, close: () -> Unit,
    customize: () -> Unit, start: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val shots = remember(preset) { presetPreviewShots(preset) }
    val advancedDrill = preset.drill
    val customBag = advancedDrill?.customBag
    val feedSeconds = LocalFeedSeconds.current
    val stats = remember(preset, feedSeconds) { preset.details.filterNot { it.first == "Position" }.feedShown(feedSeconds) }
    BackHandler(enabled = active, onBack = close)
    Surface(Modifier.fillMaxSize(), color = colors.surface) {
        Column(Modifier.fillMaxSize()) {
            PageTitle(preset.name, close, section = "Built-in · ${preset.category}") {
                if (selected) SelectedBadge()
            }
            HorizontalDivider(color = colors.outlineVariant)
            PresetFlightCourt(shots, preset.placement, customBag = customBag)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Bag position", Modifier.weight(1f), style = type.titleMedium)
                        Text(customBag?.name ?: preset.placement.description, style = type.bodyMedium,
                            color = colors.onSurfaceVariant)
                    }
                    BagCourt(preset.placement, Modifier.fillMaxWidth().height(if (customBag != null) SideViewHeight
                        else SideViewHeight + 22.dp), customBag = customBag)
                }
                if (advancedDrill != null) {
                    HorizontalDivider(color = colors.outlineVariant)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Targets", style = type.titleMedium)
                        TargetTrail(cardTargets(advancedDrill), dynamic = advancedDrill.graph != null)
                    }
                }
                if (stats.isNotEmpty()) {
                    HorizontalDivider(color = colors.outlineVariant)
                    stats.chunked(4).forEach { group ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            group.forEach { (label, value) ->
                                Column(Modifier.weight(1f)) {
                                    Text(label, style = type.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
                                    Text(value, style = NumberStyle.Medium, maxLines = 2)
                                }
                            }
                            repeat(4 - group.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (preset.shots.isNotEmpty() || preset.drill != null) {
                    SecondaryButton("Customize", customize, Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                    }
                }
                Box(Modifier.weight(1f)) {
                    PrimaryButton("Start", start) { Icon(Icons.Rounded.PlayArrow, null) }
                }
            }
        }
    }
}

internal fun presetPreviewShots(preset: Preset): List<PreviewShot> {
    preset.drill?.let { return drillPreviewShots(it, kotlin.random.Random.Default) }
    val bag = preset.placement
    fun clearOrEstimate(speed: Int, angle: Int, aim: Float, spin: Int, landingZ: Float, clearance: Float): ShotFlight {
        val raw = ShotGeometry.flight(speed, angle, aim, spin, bag)
        return if (!raw.netHit && !raw.landsShortOfNet) raw else previewClearingFlight(aim, bag, landingZ, clearance)
    }
    val shot = preset.shots.firstOrNull() ?: return emptyList()
    val (landingZ, clearance) = when (preset.id) {
        "D2" -> 9.2f to .85f
        "D4" -> 7.4f to .38f
        else -> 8.0f to .85f
    }
    return when (shot.runMode) {
        RunMode.TWO_LINE, RunMode.TWO_LINE_RANDOM -> listOf(-shot.width, shot.width).map { aim ->
            PreviewShot(clearOrEstimate(shot.speed, shot.angle, aim, shot.spin, landingZ, clearance), aim,
                shot.runMode.label, spin = shot.spin)
        }
        RunMode.SWEEP -> listOf(-10f, -5f, 0f, 5f, 10f, 5f, 0f, -5f).map { aim ->
            PreviewShot(clearOrEstimate(shot.speed, shot.angle, aim, shot.spin, landingZ, clearance), aim, shot.runMode.label, spin = shot.spin)
        }
        RunMode.OSCILLATE -> listOf(-10f, 5f, -5f, 10f, 0f).map { aim ->
            PreviewShot(clearOrEstimate(shot.speed, shot.angle, aim, shot.spin, landingZ, clearance), aim, shot.runMode.label, spin = shot.spin)
        }
        RunMode.NORMAL -> listOf(PreviewShot(clearOrEstimate(shot.speed, shot.angle, shot.aim, shot.spin, landingZ, clearance),
            shot.aim, shot.runMode.label, spin = shot.spin))
    }
}

/** My Drills: the saved drills, with search, sort and filters. */
@Composable
fun Drills(store: AdvancedStore, selectedId: String, focusId: String?, created: Boolean, back: () -> Unit,
    edit: (Drill) -> Unit, create: () -> Unit, start: (Drill, Long) -> Unit) {
    var openId by rememberSaveable { mutableStateOf(focusId) }
    var arrivingId by rememberSaveable { mutableStateOf(if (created) focusId else null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var duplicating by rememberSaveable { mutableStateOf<String?>(null) }
    var addingToTraining by rememberSaveable { mutableStateOf<String?>(null) }
    var namingTrainingFor by rememberSaveable { mutableStateOf<String?>(null) }
    var sorting by rememberSaveable { mutableStateOf(false) }
    var editingTag by rememberSaveable { mutableStateOf<String?>(null) }
    val messages = remember { SnackbarHostState() }
    val filter = store.drillFilter
    val selectedType = filter.type
    val selectedTypes = remember(selectedType) { setOfNotNull(selectedType) }
    val filterBags = remember(store.drills, store.customPositions, store.sport) {
        allBagFilterOptions(store.drills, store.customPositions, store.sport)
    }
    val activeBagOption = remember(filter.bagKey, filterBags) {
        filter.bagKey?.let { key -> filterBags.firstOrNull { it.key == key } }
    }
    val activeBagKeys = remember(activeBagOption) { setOfNotNull(activeBagOption?.key) }
    val activeTags = remember(filter.tags, store.allTags) {
        val selected = filter.tags.map { it.lowercase() }.toSet()
        store.allTags.filter { it.lowercase() in selected }
    }
    val activeTagSet = remember(activeTags) { activeTags.toSet() }
    val query = rememberSaveable(saver = TextFieldState.Saver) { TextFieldState() }
    val needle = query.text.toString().trim()
    var collection by rememberSaveable(store.sport) { mutableStateOf(AllDrills) }
    var collecting by rememberSaveable { mutableStateOf<String?>(null) }
    val members = store.drillCollections[collection]
    val candidates = remember(members, store.drills, needle) {
        store.drills.filter { (members == null || it.id in members) && (needle.isEmpty() || it.name.contains(needle, ignoreCase = true)) }
    }
    val visibleDrills = remember(candidates, store.drillSort, selectedTypes, activeTagSet, activeBagKeys) {
        filterAndSortDrills(candidates, store.drillSort, selectedTypes, activeTagSet, activeBagKeys)
    }
    val tagCounts = remember(candidates, selectedTypes, activeTagSet, activeBagKeys, store.allTags) {
        tagMatchCounts(candidates, selectedTypes, activeTagSet, activeBagKeys, store.allTags)
    }
    val hasActiveFilter = selectedType != null || activeBagOption != null || activeTagSet.isNotEmpty()
    val list = rememberLazyListState(initialFirstVisibleItemIndex = visibleDrills.indexOfFirst { it.id == focusId }.coerceAtLeast(0))
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    LaunchedEffect(arrivingId) {
        val id = arrivingId ?: return@LaunchedEffect
        // A copy can sort out of view. Wait until the list has placed it.
        withFrameNanos { }
        val shown = list.layoutInfo.visibleItemsInfo.any { it.key == id }
        val index = visibleDrills.indexOfFirst { it.id == id }
        if (!shown && index >= 0) list.animateScrollToItem(index)
        // Clear it once it has played, so coming back to this screen does not play it again.
        delay(DrillArrivalMillis.toLong())
        arrivingId = null
    }
    val deletionRuns = rememberDeleteMotion(asking = deleting != null)
    fun toggle(drill: Drill) {
        openId = if (openId == drill.id) null else drill.id
        if (openId == null) return
        scope.revealOpening(list, drill.id)
    }
    fun selectType(type: DrillType?) { store.drillFilter = store.drillFilter.copy(type = type) }
    fun selectBag(key: String?) { store.drillFilter = store.drillFilter.copy(bagKey = key) }
    fun toggleTag(tag: String) {
        val current = store.drillFilter
        val selected = current.tags.firstOrNull { it.equals(tag, ignoreCase = true) }
        store.drillFilter = current.copy(tags = if (selected == null) current.tags + tag else current.tags - selected)
    }
    fun clearFilters() { store.drillFilter = DrillFilter() }
    fun chooseCollection(name: String) {
        collection = name
        openId = null
        list.requestScrollToItem(0)
    }
    // Keep the list in place behind the Copy dialog and the filter's tag search.
    CollectionLibrary(store, collection, back, list.canScrollBackward && !hasActiveFilter, ::chooseCollection,
        actions = {
            if (store.drills.isNotEmpty()) {
                SearchField(query, "Search drills")
                val active = store.drillSort != DrillSort.Type || hasActiveFilter
                IconButton({ sorting = true }) {
                    Icon(Icons.Rounded.Tune, "Sort and filter drills",
                        tint = if (active) colors.secondary else colors.onSurfaceVariant)
                }
            }
        }) { editCollection ->
        if (hasActiveFilter) {
            LazyRow(Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                selectedType?.let { type ->
                    item(key = "active-type-${type.name}") {
                        InputChip(selected = true, onClick = { selectType(null) }, label = { Text(type.label) },
                            leadingIcon = { Icon(drillTypeIcon(type), null, Modifier.size(16.dp)) },
                            trailingIcon = { Icon(Icons.Rounded.Close, "Remove ${type.label}", Modifier.size(16.dp)) },
                            colors = InputChipDefaults.inputChipColors(selectedContainerColor = colors.secondaryContainer,
                                selectedLabelColor = colors.onSecondaryContainer,
                                selectedLeadingIconColor = colors.secondary,
                                selectedTrailingIconColor = colors.secondary),
                            border = InputChipDefaults.inputChipBorder(enabled = true, selected = true,
                                selectedBorderColor = colors.secondary, selectedBorderWidth = 1.5.dp))
                    }
                }
                activeBagOption?.let { option ->
                    item(key = "active-bag-${option.key}") {
                        InputChip(selected = true, onClick = { selectBag(null) }, label = { Text(option.label) },
                            leadingIcon = { BagIcon(width = 12.dp, height = 15.dp) },
                            trailingIcon = { Icon(Icons.Rounded.Close, "Remove ${option.label}", Modifier.size(16.dp)) },
                            colors = InputChipDefaults.inputChipColors(selectedContainerColor = colors.secondaryContainer,
                                selectedLabelColor = colors.onSecondaryContainer,
                                selectedTrailingIconColor = colors.secondary),
                            border = InputChipDefaults.inputChipBorder(enabled = true, selected = true,
                                selectedBorderColor = colors.secondary, selectedBorderWidth = 1.5.dp))
                    }
                }
                items(activeTags, key = { "active-tag-$it" }) { tag ->
                    InputChip(selected = true, onClick = { toggleTag(tag) },
                        label = { Text(tag, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.widthIn(max = 240.dp), shape = CircleShape,
                        leadingIcon = { Icon(Icons.Outlined.Sell, null, Modifier.size(16.dp)) },
                        trailingIcon = { Icon(Icons.Rounded.Close, "Remove tag $tag", Modifier.size(16.dp)) },
                        colors = InputChipDefaults.inputChipColors(selectedContainerColor = colors.secondaryContainer,
                            selectedLabelColor = colors.onSecondaryContainer,
                            selectedLeadingIconColor = colors.secondary,
                            selectedTrailingIconColor = colors.secondary),
                        border = InputChipDefaults.inputChipBorder(enabled = true, selected = true,
                            selectedBorderColor = colors.secondary, selectedBorderWidth = 1.5.dp))
                }
                item(key = "clear-filters") {
                    TextButton(::clearFilters) { ButtonLabel("Clear") }
                }
            }
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = .7f))
        }
        var barHeight by remember { mutableStateOf(0.dp) }
        Box(Modifier.weight(1f)) {
        LazyColumn(Modifier.fillMaxSize(), state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp + barHeight),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (store.drills.isEmpty()) item {
                Text("No saved drills yet", Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            } else if (members != null && members.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No drills in this collection", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                    TextButton(editCollection) { ButtonLabel("Add drills") }
                }
            } else if (visibleDrills.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No matching drills", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                    // A search on its own is cleared from its own pill.
                    if (hasActiveFilter) TextButton(::clearFilters) { ButtonLabel("Clear filters") }
                }
            }
            items(visibleDrills, key = { it.id }) { drill ->
                Box(deleteMotion(deletionRuns)) {
                    LibraryDrillCard(drill, selectedId == drill.id, openId == drill.id,
                        inlinePreview = store.inlineDrillPreview, arriving = arrivingId == drill.id, toggle = { toggle(drill) },
                        edit = { edit(drill) }, duplicate = { duplicating = drill.id },
                        start = { seed -> start(drill, seed) }, delete = { deleting = drill.id },
                        addToTraining = { addingToTraining = drill.id }, collections = { collecting = drill.id })
                }
            }
        }
        FloatingBottomAction({ barHeight = it }) {
            CreateButton("Create drill", create, large = true) { Icon(Icons.Rounded.Add, null) }
        }
        SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).padding(bottom = barHeight))
        }
    }
    store.drills.find { it.id == collecting }?.let { drill ->
        DrillCollectionsSheet(store, drill) { collecting = null }
    }
    if (sorting) {
        DrillSortFilterSheet(store.sport, store.drillSort, selectedType, filterBags, activeBagOption,
            store.allTags, activeTagSet, tagCounts, visibleDrills.size,
            dismiss = { sorting = false }, chooseSort = { store.chooseDrillSort(it) },
            chooseType = ::selectType, chooseBag = ::selectBag, toggleTag = ::toggleTag, editTag = { editingTag = it },
            clearFilters = ::clearFilters)
    }
    editingTag?.let { tag ->
        TagEditDialog(tag, store.allTags, store.tagLibrary.uses(tag), close = { editingTag = null }, save = { name ->
            store.renameTag(tag, name)
            editingTag = null
        }, delete = {
            store.renameTag(tag, "")
            editingTag = null
        })
    }

    store.drills.firstOrNull { it.id == duplicating }?.let { source ->
        SaveDrillDialog(source, store.suggestCopyName(source), { name -> store.nameTaken(name, "") },
            tagLibrary = store.tagLibrary, title = "Copy drill?",
            confirmLabel = "Copy", close = { duplicating = null }) { saved ->
            val copy = saved.duplicate(saved.name)
            store.save(copy)
            store.revealDrill(copy.id)
            collection = AllDrills
            duplicating = null
            openId = copy.id
            arrivingId = copy.id
        }
    }
    fun addTo(training: Training, drillId: String) {
        val entry = TrainingEntry(drillId)
        store.saveTraining(training.copy(entries = training.entries + entry))
        messages.currentSnackbarData?.dismiss()
        scope.launch {
            if (messages.showBriefSnackbar("Added to ${training.name}", "Undo", 1800L) == SnackbarResult.ActionPerformed) {
                store.training(training.id)?.let { now -> store.saveTraining(now.copy(entries = now.entries.filterNot { it.id == entry.id })) }
            }
        }
    }
    addingToTraining?.let { drillId ->
        AddToTrainingSheet(store.trainings, store.sport, drillId, dismiss = { addingToTraining = null },
            newTraining = { addingToTraining = null; namingTrainingFor = drillId },
            pick = { training -> addingToTraining = null; addTo(training, drillId) })
    }
    namingTrainingFor?.let { drillId ->
        TrainingNameDialog("New training", "Create", store.suggestTrainingName(), { store.trainingNameTaken(it, "") },
            close = { namingTrainingFor = null }) { name ->
            namingTrainingFor = null
            val made = Training(name)
            store.saveTraining(made)
            addTo(made, drillId)
        }
    }
    store.drills.firstOrNull { it.id == deleting }?.let {
        val uses = store.trainingsUsing(it.id)
        AppAlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete this drill?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(it.name.ifBlank { "Untitled drill" })
                    if (uses > 0) Text("Used in $uses ${if (uses == 1) "training" else "trainings"}.")
                }
            },
            confirmButton = { TextButton({ store.remove(it); deleting = null; if (openId == it.id) openId = null }) { ButtonLabel("Delete") } },
            dismissButton = { DialogDismissButton("Keep drill") { deleting = null } })
    }
}

internal fun drillTypeIcon(type: DrillType): ImageVector = when (type) {
    DrillType.Sequence -> Icons.Rounded.FormatListNumbered
    DrillType.Dynamic -> Icons.Rounded.Shuffle
    DrillType.Custom -> Icons.Outlined.SportsBaseball
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DrillSortFilterSheet(sport: Sport, current: DrillSort, selectedType: DrillType?,
    presentBags: List<BagFilterOption>, activeBag: BagFilterOption?,
    allTags: List<String>, activeTags: Set<String>, tagCounts: Map<String, Int>, shownCount: Int, dismiss: () -> Unit,
    chooseSort: (DrillSort) -> Unit, chooseType: (DrillType?) -> Unit, chooseBag: (String?) -> Unit,
    toggleTag: (String) -> Unit, editTag: (String) -> Unit, clearFilters: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var tagQuery by rememberSaveable { mutableStateOf("") }
    val scroll = rememberScrollState()
    var tagsTop by remember { mutableIntStateOf(0) }
    var searchingTags by remember { mutableStateOf(false) }
    // While the tag search has focus, keep the Tags heading at the top, above the keyboard. The scroll range grows as
    // the keyboard rises, so follow it.
    LaunchedEffect(searchingTags) {
        if (searchingTags) snapshotFlow { scroll.maxValue }.collect { max -> scroll.scrollTo(tagsTop.coerceAtMost(max)) }
    }
    val measurer = rememberTextMeasurer()
    val countWidth = with(LocalDensity.current) { measurer.measure("00", NumberStyle.TagCount).size.width.toDp() }
    val segmentColors = SegmentedButtonDefaults.colors(
        activeContainerColor = colors.secondaryContainer,
        activeContentColor = colors.onSecondaryContainer,
        activeBorderColor = colors.secondary,
        inactiveContainerColor = colors.surface,
        inactiveContentColor = colors.onSurfaceVariant,
        inactiveBorderColor = colors.outlineVariant
    )
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f, fill = false).holdHeight().verticalScroll(scroll)) {
            // Leave room for Clear filters from the start, so the sheet does not move down when it appears.
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Sort & filter", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                if (selectedType != null || activeBag != null || activeTags.isNotEmpty()) {
                    TextButton(clearFilters) { ButtonLabel("Clear filters") }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Sort", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                DrillSort.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = option == current,
                        onClick = { chooseSort(option) },
                        shape = SegmentedButtonDefaults.itemShape(index, DrillSort.entries.size),
                        colors = segmentColors,
                        icon = {},
                        label = { Text(option.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false) }
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Type", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            val typeOptions = listOf(null) + DrillType.entries
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                typeOptions.forEachIndexed { index, type ->
                    SegmentedButton(
                        selected = type == selectedType,
                        onClick = { chooseType(type) },
                        shape = SegmentedButtonDefaults.itemShape(index, typeOptions.size),
                        colors = segmentColors,
                        icon = {},
                        label = {
                            Text(type?.label ?: "All", style = MaterialTheme.typography.labelMedium,
                                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            val centred = centredBagPositions(sport).toSet()
            val offCentreBuiltIns = presentBags.filter { it.builtIn != null && it.builtIn !in centred }
            val customOptions = presentBags.filter { it.customBag != null }
            val activeCentred = activeBag?.builtIn?.takeIf { it in centred }
            val activeCustom = activeBag?.takeIf { it.customBag != null }
            var customMenuOpen by remember { mutableStateOf(false) }
            // Kept while the menu fades out, so a tapped row does not gain its check on the way out.
            var menuChosenKey by remember { mutableStateOf<String?>(null) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Bag position", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BagIcon(width = 12.dp, height = 15.dp)
                    Text(activeBag?.label ?: "All", style = MaterialTheme.typography.titleSmall,
                        color = if (activeBag != null) colors.secondary else colors.onSurface)
                }
            }
            Spacer(Modifier.height(8.dp))
            SideViewBagPicker(
                sport = sport,
                selected = activeCentred,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).height(68.dp),
                onSelect = { pos ->
                    val key = "builtin:${pos.name}"
                    chooseBag(if (activeBag?.key == key) null else key)
                }
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val isAll = activeBag == null
                FilterChip(isAll, { chooseBag(null) }, label = { Text("All") },
                    leadingIcon = { BagIcon(width = 12.dp, height = 15.dp) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = colors.surface,
                        selectedContainerColor = colors.secondaryContainer,
                        selectedLabelColor = colors.onSecondaryContainer),
                    border = FilterChipDefaults.filterChipBorder(enabled = true, selected = isAll,
                        borderColor = colors.outlineVariant, selectedBorderColor = colors.secondary, selectedBorderWidth = 1.5.dp))
                offCentreBuiltIns.forEach { option ->
                    val chosen = activeBag?.key == option.key
                    FilterChip(chosen, { chooseBag(if (chosen) null else option.key) }, label = { Text(option.label) },
                        leadingIcon = { BagIcon(width = 12.dp, height = 15.dp) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = colors.surface,
                            selectedContainerColor = colors.secondaryContainer,
                            selectedLabelColor = colors.onSecondaryContainer),
                        border = FilterChipDefaults.filterChipBorder(enabled = true, selected = chosen,
                            borderColor = colors.outlineVariant, selectedBorderColor = colors.secondary, selectedBorderWidth = 1.5.dp))
                }
                if (customOptions.isNotEmpty()) {
                    Box {
                        val chosen = activeCustom != null
                        FilterChip(chosen, { menuChosenKey = activeBag?.key; customMenuOpen = true },
                            label = { Text(activeCustom?.label ?: "Custom") },
                            leadingIcon = { BagIcon(width = 12.dp, height = 15.dp) },
                            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp)) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colors.surface,
                                iconColor = colors.onSurfaceVariant,
                                selectedContainerColor = colors.primaryContainer,
                                selectedLabelColor = colors.onPrimaryContainer,
                                selectedTrailingIconColor = colors.onPrimaryContainer),
                            border = FilterChipDefaults.filterChipBorder(enabled = true, selected = chosen,
                                borderColor = colors.outlineVariant, selectedBorderColor = colors.primary, selectedBorderWidth = 1.5.dp))
                        DropdownMenu(customMenuOpen, { customMenuOpen = false }) {
                            customOptions.forEach { option ->
                                val isChosen = menuChosenKey == option.key
                                DropdownMenuItem(
                                    modifier = Modifier.background(if (isChosen) colors.primaryContainer else Color.Transparent)
                                        .semantics { selected = isChosen },
                                    text = {
                                        Column {
                                            Text(option.label, style = MaterialTheme.typography.titleSmall)
                                            option.customBag?.let { Caption(it.compactSummary(colors.onSurfaceVariant.copy(alpha = .4f))) }
                                        }
                                    },
                                    leadingIcon = { BagIcon(width = 13.dp, height = 16.dp) },
                                    trailingIcon = { if (isChosen) BagSelectionCheck() },
                                    onClick = {
                                        customMenuOpen = false
                                        chooseBag(if (isChosen) null else option.key)
                                    }
                                )
                            }
                        }
                    }
                }
            }
            if (allTags.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                val headingRoom = with(LocalDensity.current) { 8.dp.roundToPx() }
                Text("Tags", Modifier.padding(horizontal = 24.dp)
                    .onGloballyPositioned { tagsTop = (it.positionInParent().y.roundToInt() - headingRoom).coerceAtLeast(0) },
                    style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
                if (allTags.size > TagSearchFrom) {
                    TagSearchField(tagQuery, { tagQuery = it }, "Search tags",
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).onFocusChanged { searchingTags = it.isFocused })
                }
                Spacer(Modifier.height(4.dp))
                val typed = normalizeTag(tagQuery)
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    allTags.filter { typed.isEmpty() || it.contains(typed, ignoreCase = true) }.forEach { tag ->
                        key(tag.lowercase()) {
                            val chosen = tag in activeTags
                            val count = tagCounts[tag] ?: 0
                            TagChip(tag, chosen, { toggleTag(tag) }, { editTag(tag) },
                                count = count, countWidth = countWidth)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = .7f))
        BottomAction {
            PrimaryButton(if (shownCount == 1) "Show 1 drill" else "Show $shownCount drills",
                { scope.launch { sheet.hide() }.invokeOnCompletion { dismiss() } }, enabled = shownCount > 0)
        }
        Spacer(Modifier.height(16.dp))
        }
    }
}

private const val TagSearchFrom = 12

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DrillTypeSheet(sequenceDraft: Boolean, randomDraft: Boolean, dismiss: () -> Unit,
    sequence: () -> Unit, randomized: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface) {
        Text("Create drill", Modifier.padding(horizontal = 24.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        DrillTypeRow("Sequence", Icons.Rounded.FormatListNumbered, sequenceDraft, sequence)
        HorizontalDivider(Modifier.padding(start = 66.dp, end = 24.dp), color = colors.outlineVariant)
        DrillTypeRow("Dynamic", Icons.Rounded.Shuffle, randomDraft, randomized)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DrillTypeRow(label: String, icon: ImageVector, hasDraft: Boolean, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).heightIn(min = 68.dp)
        .padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), tint = colors.secondary)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            if (hasDraft) Caption("Continue draft")
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = colors.onSurfaceVariant)
    }
}
