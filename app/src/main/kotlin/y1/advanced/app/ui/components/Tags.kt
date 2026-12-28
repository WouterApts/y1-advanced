package y1.advanced.app.ui.components

import y1.advanced.app.data.TagLibrary
import y1.advanced.app.data.cleanTags
import y1.advanced.app.data.normalizeTag
import y1.advanced.app.data.renamedTags
import y1.advanced.app.data.sortedTags
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.SelectedBadgeStyle
import y1.advanced.app.ui.theme.TagChipStyle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun SelectedBadge(modifier: Modifier = Modifier) = RedBadge("SELECTED", modifier)

/** White capitals on red, as [SelectedBadge]. */
@Composable
internal fun RedBadge(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.background(AdvancedRed, MaterialTheme.shapes.extraSmall)
        .padding(horizontal = 8.dp, vertical = 3.dp),
        style = SelectedBadgeStyle, color = Color.White, maxLines = 1)
}

@Composable
internal fun TagPill(tag: String, modifier: Modifier = Modifier, large: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Text(tag, modifier.background(colors.surfaceContainerHigh, MaterialTheme.shapes.extraSmall)
        .padding(horizontal = if (large) 10.dp else 8.dp, vertical = if (large) 4.dp else 3.dp),
        style = if (large) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
        color = colors.onSurfaceVariant, maxLines = 1)
}

/** Between the tags, and between the lines of tags. */
internal val TagLineGap = 6.dp

private val MorePadding = 7.dp

/**
 * Folded, the tags fill up to [lines] lines and a +N pill on the last one counts the rest. Expanded, they wrap onto as
 * many lines as they need. The +N pill is drawn, not composed, so the line needs no second pass.
 */
@Composable
internal fun TagLine(tags: List<String>, expanded: Boolean, modifier: Modifier = Modifier, lines: Int = 1,
    large: Boolean = false, centered: Boolean = false, onExpand: (() -> Unit)? = null,
    leading: @Composable () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    val sorted = remember(tags) { sortedTags(tags) }
    val measurer = rememberTextMeasurer()
    val moreStyle = NumberStyle.Badge
    val shape = MaterialTheme.shapes.extraSmall
    val fill = colors.surfaceContainerHigh
    val ink = colors.onSurface
    // Set while measuring and read only while drawing.
    var more by remember { mutableStateOf<TextLayoutResult?>(null) }
    var moreAt by remember { mutableStateOf(Offset.Zero) }
    var moreSize by remember { mutableStateOf(Size.Zero) }
    var hiddenCount by remember { mutableIntStateOf(0) }
    val pills: @Composable () -> Unit = { sorted.forEach { TagPill(it, Modifier.clearAndSetSemantics {}, large = large) } }
    val clickable = if (onExpand != null && !expanded && hiddenCount > 0) {
        Modifier.clickable(role = Role.Button, onClickLabel = "Show all tags", onClick = onExpand)
    } else Modifier
    Layout(contents = listOf(leading, pills),
        modifier = modifier
            .then(clickable)
            .semantics { if (sorted.isNotEmpty()) contentDescription = sorted.joinToString() }
            .drawWithContent {
                drawContent()
                val text = more ?: return@drawWithContent
                translate(moreAt.x, moreAt.y) {
                    drawOutline(shape.createOutline(moreSize, layoutDirection, this), fill)
                    drawText(text, ink, Offset((moreSize.width - text.size.width) / 2, (moreSize.height - text.size.height) / 2))
                }
            }
    ) { (leads, tagPills), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = TagLineGap.roundToPx()
        val items = leads.map { it.measure(loose) } + tagPills.map { it.measure(loose) }
        val leadCount = leads.size
        val room = constraints.maxWidth
        val xs = IntArray(items.size)
        val ys = IntArray(items.size)
        val rowOf = IntArray(items.size)
        val rowWidths = mutableListOf<Int>()
        var shown = items.size
        var width = 0
        var height: Int
        var moreText: TextLayoutResult? = null
        var moreX = 0
        var moreW = 0
        var moreY = 0
        var moreRow = 0
        if (expanded) {
            var x = 0
            var y = 0
            var rowHeight = 0
            val rowHeights = mutableListOf<Int>()
            items.forEachIndexed { i, p ->
                if (x > 0 && x + p.width > room) {
                    rowWidths.add(x - gap)
                    rowHeights.add(rowHeight)
                    y += rowHeight + gap
                    x = 0
                    rowHeight = 0
                }
                xs[i] = x
                ys[i] = y
                rowOf[i] = rowHeights.size
                width = maxOf(width, x + p.width)
                x += p.width + gap
                rowHeight = maxOf(rowHeight, p.height)
            }
            if (items.isNotEmpty()) rowWidths.add(x - gap)
            rowHeights.add(rowHeight)
            height = y + rowHeight
            items.forEachIndexed { i, p -> ys[i] += (rowHeights[rowOf[i]] - p.height) / 2 }
        } else {
            // Every line is as tall as the tallest item, so the lines keep one rhythm.
            val lineHeight = items.maxOfOrNull { it.height } ?: 0
            fun moreWidth(count: Int) = measurer.measure("+$count", moreStyle).size.width + 2 * MorePadding.roundToPx()
            var x = 0
            var line = 0
            for (i in items.indices) {
                val p = items[i]
                val rest = items.size - i - 1
                // Only the last line keeps room for the +N pill.
                fun fits() = x + p.width + (if (line >= lines - 1 && i >= leadCount && rest > 0) gap + moreWidth(rest) else 0) <= room
                // The mode and ball limit always show. When they fill the row, wrap before clipping the count.
                if (x > 0 && !fits() && (line < lines - 1 || i < leadCount || x + moreWidth(rest + 1) > room)) {
                    rowWidths.add(x - gap)
                    line++
                    x = 0
                }
                if (i >= leadCount && line >= lines - 1 && !fits()) {
                    shown = i
                    break
                }
                xs[i] = x
                ys[i] = line * (lineHeight + gap) + (lineHeight - p.height) / 2
                rowOf[i] = line
                width = maxOf(width, x + p.width)
                x += p.width + gap
            }
            height = (line + 1) * lineHeight + line * gap
            val hidden = items.size - shown
            if (hidden > 0) {
                moreText = measurer.measure("+$hidden", moreStyle)
                moreW = moreText.size.width + 2 * MorePadding.roundToPx()
                moreX = x
                moreY = line * (lineHeight + gap)
                moreRow = line
                width = maxOf(width, x + moreW)
                rowWidths.add(x + moreW)
            } else if (x > 0) {
                rowWidths.add(x - gap)
            }
        }
        val layoutWidth = if (centered) constraints.maxWidth else width.coerceIn(constraints.minWidth, constraints.maxWidth)
        if (centered && rowWidths.isNotEmpty()) {
            for (i in 0 until shown) {
                val shift = ((layoutWidth - rowWidths.getOrElse(rowOf[i]) { layoutWidth }) / 2).coerceAtLeast(0)
                xs[i] += shift
            }
            if (moreText != null) {
                moreX += ((layoutWidth - rowWidths.getOrElse(moreRow) { layoutWidth }) / 2).coerceAtLeast(0)
            }
        }
        val pillHeight = tagPills.takeIf { it.isNotEmpty() }?.let { items[leadCount].height } ?: height
        val lineHeight = if (expanded) height else items.maxOfOrNull { it.height } ?: 0
        hiddenCount = items.size - shown
        more = moreText
        moreSize = Size(moreW.toFloat(), pillHeight.toFloat())
        moreAt = Offset((if (layoutDirection == LayoutDirection.Rtl) layoutWidth - moreX - moreW else moreX).toFloat(),
            (moreY + (lineHeight - pillHeight) / 2).toFloat())
        layout(layoutWidth, height) {
            for (i in 0 until shown) items[i].placeRelative(xs[i], ys[i])
        }
    }
}

private val TagChipHeight = 32.dp

/** A filter tag that would match no drills. */
private const val EmptyTagAlpha = .4f

private val TagMarkSize = 14.dp

/**
 * [count] is centred in at least [countWidth], so a changing count does not move the chips after it. A chip whose
 * [count] is 0 fades out but can still be chosen. Rows of chips do not reserve the full touch height, because Compose
 * widens a small chip's touch target where it does not overlap another.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TagChip(tag: String, selected: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier, count: Int? = null, countWidth: Dp = 0.dp) {
    val colors = MaterialTheme.colorScheme
    val edge = if (selected) BorderStroke(1.5.dp, colors.secondary) else BorderStroke(1.dp, colors.outlineVariant)
    val ink = if (selected) colors.onSecondaryContainer else colors.onSurface
    val empty = count == 0 && !selected
    Row(modifier.height(TagChipHeight)
        .graphicsLayer { alpha = if (empty) EmptyTagAlpha else 1f }
        .clip(CircleShape).background(if (selected) colors.secondaryContainer else colors.surface).border(edge, CircleShape)
        .combinedClickable(role = Role.Checkbox, onLongClickLabel = onLongClick?.let { "Edit tag" },
            onLongClick = onLongClick, onClick = onClick)
        .semantics { toggleableState = ToggleableState(selected) }
        .padding(start = 9.dp, end = if (count != null) 11.dp else 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        TagMark(selected, TagMarkSize)
        Text(tag, style = TagChipStyle, color = ink, maxLines = 1)
        if (count != null) {
            Text("$count", Modifier.widthIn(min = countWidth), style = NumberStyle.TagCount,
                color = if (selected) colors.secondary else colors.onSurfaceVariant, textAlign = TextAlign.Center,
                maxLines = 1)
        }
    }
}

@Composable
private fun TagMark(selected: Boolean, size: Dp) {
    val colors = MaterialTheme.colorScheme
    if (selected) {
        Box(Modifier.size(size).background(colors.secondary, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, null, Modifier.size(size * .75f), tint = colors.onSecondary)
        }
    } else {
        Box(Modifier.size(size).border(1.5.dp, colors.outline, CircleShape))
    }
}

@Composable
private fun AddTagChip(name: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // The height of the tag chips, not the taller touch row of a button.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        ColouredButton(onClick, colors.secondary, colors.onSecondary, Modifier.height(TagChipHeight), shape = CircleShape,
            contentPadding = PaddingValues(start = 8.dp, end = 14.dp)) {
            Icon(Icons.Rounded.Add, "Add tag", Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(name, style = TagChipStyle, maxLines = 1)
        }
    }
}

@Composable
internal fun ChosenCount(count: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.heightIn(min = 22.dp).widthIn(min = 22.dp).background(colors.secondaryContainer, CircleShape)
        .padding(horizontal = 7.dp).clearAndSetSemantics { contentDescription = "$count chosen" },
        contentAlignment = Alignment.Center) {
        Text("$count", style = NumberStyle.TagCount, color = colors.onSecondaryContainer, maxLines = 1)
    }
}

@Composable
internal fun TagSearchField(query: String, onQuery: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier,
    onDone: () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    OutlinedTextField(query, { onQuery(it.take(24)) }, modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = if (query.isNotEmpty()) ({ IconButton({ onQuery("") }) { Icon(Icons.Rounded.Close, "Clear search") } })
            else null,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        shape = MaterialTheme.shapes.medium,
        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = colors.surfaceContainerLow,
            unfocusedContainerColor = colors.surfaceContainerLow, unfocusedBorderColor = colors.outlineVariant))
}

internal fun Modifier.holdHeight(): Modifier = composed {
    var tallest by remember { mutableIntStateOf(0) }
    layout { measurable, constraints ->
        val placeable = measurable.measure(
            constraints.copy(minHeight = tallest.coerceIn(constraints.minHeight, constraints.maxHeight)))
        if (placeable.height > tallest) tallest = placeable.height
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}

/** The sheet for choosing a drill's tags and adding new ones. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TagSheet(library: TagLibrary, initial: List<String>, close: (List<String>) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var chosen by rememberSaveable { mutableStateOf(ArrayList(cleanTags(initial))) }
    var added by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val all = cleanTags(library.tags + added + chosen)
    val typed = normalizeTag(query)
    val shown = if (typed.isEmpty()) all else all.filter { it.contains(typed, ignoreCase = true) }
    val canAdd = typed.isNotEmpty() && all.none { it.equals(typed, ignoreCase = true) }
    fun has(tag: String) = chosen.any { it.equals(tag, ignoreCase = true) }
    fun toggle(tag: String) {
        chosen = ArrayList(if (has(tag)) chosen.filterNot { it.equals(tag, ignoreCase = true) } else chosen + tag)
    }
    fun add() {
        if (!canAdd) return
        added = ArrayList(added + typed)
        chosen = ArrayList(chosen + typed)
        query = ""
    }
    fun finish() {
        scope.launch { sheet.hide() }.invokeOnCompletion { close(cleanTags(chosen)) }
    }
    ModalBottomSheet(onDismissRequest = { close(cleanTags(chosen)) }, sheetState = sheet, containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tags", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                if (chosen.isNotEmpty()) ChosenCount(chosen.size)
            }
            TagSearchField(query, { query = it }, "Search or add",
                Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp), onDone = ::add)
            Box(Modifier.weight(1f, fill = false).holdHeight().verticalScroll(rememberScrollState())) {
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canAdd) AddTagChip(typed, ::add)
                    shown.forEach { tag ->
                        key(tag.lowercase()) { TagChip(tag, has(tag), { toggle(tag) }, { editing = tag }) }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(top = 8.dp), color = colors.outlineVariant.copy(alpha = .7f))
            BottomAction { PrimaryButton("Done", ::finish) }
            Spacer(Modifier.height(16.dp))
        }
    }
    editing?.let { tag ->
        TagEditDialog(tag, all, library.uses(tag), close = { editing = null }, save = { name ->
            library.rename(tag, name)
            chosen = ArrayList(renamedTags(chosen, tag, name))
            added = ArrayList(renamedTags(added, tag, name))
            editing = null
        }, delete = {
            library.delete(tag)
            chosen = ArrayList(renamedTags(chosen, tag, ""))
            added = ArrayList(renamedTags(added, tag, ""))
            editing = null
        })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagsField(tags: List<String>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val sorted = remember(tags) { sortedTags(tags) }
    val empty = sorted.isEmpty()
    val icon = if (empty) Icons.Rounded.Add else Icons.AutoMirrored.Rounded.KeyboardArrowRight
    OutlinedActionField("Tags", icon, onClick, modifier, clickLabel = if (empty) "Add tags" else "Edit tags",
        description = if (empty) "Tags, none" else "Tags: ${sorted.joinToString()}") {
        if (empty) {
            Text("Add tags", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                sorted.forEach { TagPill(it, large = true) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TagEditDialog(tag: String, tags: List<String>, uses: Int, close: () -> Unit, save: (String) -> Unit,
    delete: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val name = rememberSaveable(tag, saver = TextFieldState.Saver) { TextFieldState(tag, TextRange(0, tag.length)) }
    var confirming by rememberSaveable(tag) { mutableStateOf(false) }
    val clean = normalizeTag(name.text.toString())
    val other = tags.firstOrNull { it.equals(clean, ignoreCase = true) && !it.equals(tag, ignoreCase = true) }
    if (confirming) {
        AppAlertDialog(onDismissRequest = { confirming = false }, title = { Text("Delete “$tag”?") },
            confirmButton = { TextButton(delete) { ButtonLabel(if (uses == 1) "Delete from 1 drill" else "Delete from $uses drills") } },
            dismissButton = { DialogDismissButton("Cancel") { confirming = false } })
        return
    }
    BasicAlertDialog(close) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surface) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 18.dp)) {
                Text("Edit tag", Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.headlineSmall)
                NameField(name, "Name", isError = false, supportingText = null)
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ if (uses > 0) confirming = true else delete() },
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant),
                        contentPadding = PaddingValues(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)) {
                        Icon(AdvancedIcons.Trash, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        ButtonLabel("Delete")
                    }
                    Spacer(Modifier.weight(1f))
                    DialogDismissButton("Cancel", close)
                    TextButton({ save(other ?: clean) }, enabled = clean.isNotEmpty()) { ButtonLabel(if (other != null) "Merge" else "Save") }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Preview(showBackground = true, widthDp = 410)
@Composable
private fun TagsPreview() = AdvancedTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            TagsField(listOf("Warmup", "Baseline", "Footwork"), {})
            TagsField(emptyList(), {})
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TagChip("Baseline", true, {}, {}, count = 2, countWidth = 14.dp)
                TagChip("Footwork", true, {}, {}, count = 2, countWidth = 14.dp)
                TagChip("Lob", false, {}, {}, count = 1, countWidth = 14.dp)
                TagChip("Slice", false, {}, {}, count = 0, countWidth = 14.dp)
                AddTagChip("Smash") {}
            }
            TagLine(listOf("Topspin", "Footwork", "Cross-court", "Groundstroke", "Offense", "Warmup"), expanded = false)
            TagLine(listOf("Topspin", "Footwork", "Cross-court", "Groundstroke", "Offense", "Warmup"), expanded = true)
        }
    }
}
