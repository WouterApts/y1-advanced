package y1.advanced.app.ui.library

import y1.advanced.app.ui.components.AppAlertDialog
import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.AllDrills
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Favourites
import y1.advanced.app.devtools.CollectionLayout
import y1.advanced.app.devtools.LocalCollectionLayout
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.FeatureTip
import y1.advanced.app.ui.components.NameField
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.headerBand
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// The collections tip waits until there are enough saved drills to be worth organising.
private const val COLLECTION_TIP_DRILLS = 3

private fun collectionIcon(name: String) = when (name) {
    AllDrills -> Icons.Rounded.GridView
    Favourites -> Icons.Rounded.Star
    else -> Icons.Rounded.Folder
}

@Composable
internal fun CollectionLibrary(store: AdvancedStore, selected: String, back: () -> Unit, divider: Boolean,
    choose: (String) -> Unit, actions: @Composable () -> Unit, content: @Composable ColumnScope.(edit: () -> Unit) -> Unit) {
    val row = LocalCollectionLayout.current == CollectionLayout.Row
    val groups = remember(store.drillCollections) { listOf(AllDrills) + store.drillCollections.keys }
    var menu by remember { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var target by remember(row) { mutableStateOf<Rect?>(null) }
    val inset = with(LocalDensity.current) { 6.dp.toPx() }
    val tip = !store.collectionTipSeen && store.drills.size >= COLLECTION_TIP_DRILLS
    val highlight = if (!tip) Modifier else Modifier.onGloballyPositioned {
        target = it.boundsInRoot().inflate(inset)
    }
    fun open() {
        if (!store.collectionTipSeen) store.markCollectionTipSeen()
        if (row) adding = true else menu = true
    }
    Box(Modifier.fillMaxSize()) {
        val background = if (!tip) Modifier else Modifier.clearAndSetSemantics {}
        Column(background.fillMaxSize()) {
            if (row) {
                PageTitle("My Drills", back, modifier = Modifier.headerBand(), action = actions)
                CollectionBar(groups, selected, choose, highlight, ::open, { editing = true })
            } else {
                CollectionMenu(groups, selected, back, divider, highlight, menu, ::open, { menu = false },
                    choose, { adding = true }, { editing = true }, actions)
            }
            content { editing = true }
        }
        if (tip) {
            BackHandler { store.markCollectionTipSeen() }
            target?.let {
                val create = if (row) "Tap + to create a collection." else "Tap My Drills, then New collection."
                FeatureTip(it, "Organise drills into collections",
                    "$create Long-press any drill to add it to a collection.",
                    "Open collections", ::open, store::markCollectionTipSeen)
            }
        }
    }
    if (adding || editing) {
        CollectionEditor(store, original = selected.takeIf { editing }, close = { adding = false; editing = false },
            selected = choose)
    }
}

@Composable
private fun CollectionBar(groups: List<String>, current: String, choose: (String) -> Unit, highlight: Modifier,
    add: () -> Unit, edit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val state = rememberLazyListState()
    LaunchedEffect(current) {
        val index = groups.indexOf(current)
        val info = state.layoutInfo
        if (index >= 0 && info.visibleItemsInfo.none { it.index == index && it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset }) {
            state.scrollToItem(index)
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), state = state, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            items(groups) { name ->
                val selected = name == current
                val ink = if (selected) colors.onSecondary else colors.onSurfaceVariant
                Row(Modifier.height(36.dp).clip(CircleShape)
                    .background(if (selected) colors.secondary else colors.surface)
                    .then(if (selected) Modifier else Modifier.border(1.dp, colors.outlineVariant, CircleShape))
                    .clickable { choose(name) }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (name != AllDrills) Icon(collectionIcon(name), null, Modifier.size(17.dp), tint = ink)
                    Text(if (name == AllDrills) "All" else name, style = MaterialTheme.typography.labelLarge, color = ink)
                }
            }
        }
        if (current != AllDrills) IconButton(edit) {
            Icon(Icons.Rounded.Edit, "Edit collection", tint = colors.onSurfaceVariant)
        }
        IconButton(add, highlight.background(colors.secondaryContainer, CircleShape)) {
            Icon(Icons.Rounded.Add, "New collection", tint = colors.secondary)
        }
    }
}

@Composable
private fun CollectionMenu(groups: List<String>, current: String, back: () -> Unit, divider: Boolean,
    highlight: Modifier, open: Boolean, expand: () -> Unit, dismiss: () -> Unit, choose: (String) -> Unit,
    add: () -> Unit, edit: () -> Unit, actions: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.headerBand(divider).fillMaxWidth().padding(end = 12.dp).heightIn(min = 58.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        BoxWithConstraints(Modifier.weight(1f)) {
            val compact = maxWidth < 155.dp
            Column(highlight.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = expand).padding(vertical = 4.dp)) {
                if (current != AllDrills) Text("My Drills", style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (current != AllDrills) {
                        Icon(collectionIcon(current), null, Modifier.size(if (compact) 15.dp else 20.dp),
                            tint = colors.secondary)
                        Spacer(Modifier.width(if (compact) 3.dp else 5.dp))
                    }
                    Text(if (current == AllDrills) "My Drills" else current,
                        modifier = Modifier.weight(1f, fill = false),
                        style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.headlineSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Rounded.ArrowDropDown, "Choose collection", Modifier.size(20.dp), tint = colors.secondary)
                }
            }
            DropdownMenu(open, dismiss, Modifier.width(235.dp), containerColor = colors.surface,
                shape = MaterialTheme.shapes.medium) {
                groups.forEach { name ->
                    val selected = current == name
                    val ink = if (selected) colors.secondary else colors.onSurfaceVariant
                    DropdownMenuItem(onClick = { dismiss(); choose(name) },
                        text = { Text(name, color = ink, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium) },
                        leadingIcon = { Icon(collectionIcon(name), null, tint = ink) },
                        trailingIcon = { if (selected) Icon(Icons.Rounded.Check, null, tint = ink) })
                }
                HorizontalDivider()
                if (current != AllDrills) DropdownMenuItem(onClick = { dismiss(); edit() },
                    text = { Text("Edit collection") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                DropdownMenuItem(onClick = { dismiss(); add() }, text = { Text("New collection", color = colors.secondary) },
                    leadingIcon = { Icon(Icons.Rounded.Add, null, tint = colors.secondary) })
            }
        }
        actions()
    }
}

@Composable
private fun CollectionEditor(store: AdvancedStore, original: String? = null, close: () -> Unit,
    selected: (String) -> Unit, initialDrill: Drill? = null) {
    val name = rememberSaveable(saver = TextFieldState.Saver) { TextFieldState(original.orEmpty()) }
    val clean = name.text.trim().toString()
    val taken = store.collectionNameTaken(clean, original)
    val favourite = original == Favourites
    var ids by rememberSaveable {
        mutableStateOf(ArrayList(original?.let { store.drillCollections[it] } ?: listOfNotNull(initialDrill?.id)))
    }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    if (deleting && original != null) {
        AppAlertDialog(onDismissRequest = { deleting = false }, title = { Text("Delete “$original”?") },
            text = { Text("Your drills will stay in My Drills.") },
            confirmButton = { TextButton({
                store.removeCollection(original)
                close()
                selected(AllDrills)
            }) { ButtonLabel("Delete") } },
            dismissButton = { DialogDismissButton("Keep collection") { deleting = false } })
        return
    }
    AppAlertDialog(onDismissRequest = close, title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(when {
                    original == null -> "New collection"
                    favourite -> Favourites
                    else -> "Edit collection"
                }, Modifier.weight(1f))
                if (original != null && !favourite) IconButton({ deleting = true }) {
                    Icon(AdvancedIcons.Trash, "Delete collection", tint = colors.onSurfaceVariant)
                }
            }
        },
        text = {
            Column {
                if (!favourite) NameField(name, "Collection name", taken,
                    if (taken) ({ Text("This name is already in use.") }) else null)
                if (initialDrill != null) {
                    Text(initialDrill.name, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium)
                } else if (store.drills.isNotEmpty()) {
                    Text("Drills · ${ids.size}", Modifier.padding(top = 14.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.titleMedium)
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(store.drills, key = { it.id }) { drill ->
                            val checked = drill.id in ids
                            Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                                ids = ArrayList(if (it) ids + drill.id else ids - drill.id)
                            }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked, null, colors = CheckboxDefaults.colors(checkedColor = colors.secondary))
                                Spacer(Modifier.width(12.dp))
                                Text(drill.name, Modifier.padding(vertical = 6.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button({
                store.saveCollection(clean, ids.toSet(), original)
                close()
                selected(clean)
            }, enabled = clean.isNotBlank() && !taken) { ButtonLabel(if (original == null) "Create" else "Save") }
        },
        dismissButton = { DialogDismissButton("Cancel", close) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DrillCollectionsSheet(store: AdvancedStore, drill: Drill, close: () -> Unit) {
    var creating by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface) {
        Text("Collections", Modifier.padding(horizontal = 24.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall)
        Text(drill.name, Modifier.padding(start = 24.dp, end = 24.dp, top = 2.dp), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)) {
            item {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { creating = true }
                    .heightIn(min = 56.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Add, null, tint = colors.secondary)
                    Spacer(Modifier.width(16.dp))
                    Text("New collection", style = MaterialTheme.typography.titleMedium, color = colors.secondary)
                }
            }
            items(store.drillCollections.keys.toList(), key = { it }) { name ->
                val checked = drill.id in store.drillCollections.getValue(name)
                Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                    store.setMembership(name, drill.id, it)
                }.heightIn(min = 56.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(collectionIcon(name), null, tint = if (checked) colors.secondary else colors.onSurfaceVariant)
                    Text(name, Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.titleMedium)
                    Checkbox(checked, null, colors = CheckboxDefaults.colors(checkedColor = colors.secondary))
                }
            }
        }
    }
    if (creating) CollectionEditor(store, initialDrill = drill, close = { creating = false }, selected = {})
}
