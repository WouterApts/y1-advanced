package y1.advanced.app.ui.history

import y1.advanced.app.ui.components.AppAlertDialog
import y1.advanced.app.ui.theme.easedVerticalGradient
import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BagStyle
import y1.advanced.app.data.CoverArt
import y1.advanced.app.data.Drill
import y1.advanced.app.data.DrillSnapshot
import y1.advanced.app.data.PlayedVersion
import y1.advanced.app.data.durationText
import y1.advanced.app.ui.editor.StepHeader
import y1.advanced.app.ui.editor.StepRowContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.foundation.horizontalScroll
import y1.advanced.app.data.RecordDrill
import y1.advanced.app.data.SessionRecord
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.data.coverOf
import y1.advanced.app.data.day
import y1.advanced.app.data.dayText
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.BottomAction
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.TagLine
import y1.advanced.app.ui.components.TagPill
import y1.advanced.app.ui.drill.DrillCardShape
import y1.advanced.app.ui.drill.DrillPreviewPanel
import y1.advanced.app.ui.drill.DynamicTag
import y1.advanced.app.ui.home.CourtBackdrop
import y1.advanced.app.ui.home.FrostedDisc
import y1.advanced.app.ui.home.rememberCourtBackdrop
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.coverScene
import y1.advanced.app.ui.theme.sequencePanel
import y1.advanced.app.ui.training.CourtCover
import y1.advanced.app.ui.training.CoverAspect
import y1.advanced.app.ui.training.TrainingCoverImage
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.roundToInt

/** The summary after a training or a drill, also opened from the history. */
@Composable
internal fun TrainingSummary(record: SessionRecord, sport: Sport, fresh: Boolean, done: () -> Unit, delete: () -> Unit,
    trainings: List<SessionRecord> = emptyList(), addTo: (SessionRecord) -> Unit = {},
    inlinePreview: Boolean = true, history: (() -> Unit)? = null,
    replay: (DrillSnapshot) -> Unit = {}, save: (String) -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var timing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val density = LocalDensity.current
    val statusInset = WindowInsets.statusBars.getTop(density)
    val statusHeight = with(density) { statusInset.toDp() }
    val scroll = rememberScrollState()
    val backdrop = rememberCourtBackdrop()
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).layout { measurable, constraints ->
            val height = constraints.maxHeight
            val page = measurable.measure(constraints.copy(minHeight = height + statusInset, maxHeight = height + statusInset))
            layout(page.width, height) { page.place(0, -statusInset) }
        }) {
            val viewportHeight = maxHeight
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                val pictureHeight = if (!record.training) DrillPictureHeight else TrainingPictureHeight
                val header: @Composable () -> Unit = {
                    Column(Modifier.fillMaxWidth()) {
                        SummaryPicture(record, sport, backdrop, Modifier.fillMaxWidth().height(pictureHeight + statusHeight))
                        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = if (!record.training) 18.dp else 22.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SummaryStat(AnnotatedString("%,d".format(record.balls)), "Balls", Modifier.weight(1f))
                            SummaryStat(timeValue(durationText(record.ms)), "Play time", Modifier.weight(1f))
                            SummaryStat(timeValue(durationText(record.totalMs)), "Session time", Modifier.weight(1f)) { timing = true }
                        }
                        Text(dayText(record.startedAt), Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 10.dp),
                            style = type.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
                if (!record.training) {
                    SoloDrillContent(record.versions, inlinePreview, viewportHeight, record.tags.isNotEmpty(),
                        hasBottomBanner = fresh,
                        header = header,
                        tags = {
                            if (record.tags.isNotEmpty()) {
                                Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                                    SummaryTags(record.tags)
                                }
                            }
                        },
                        replay = replay, save = save)
                } else {
                    header()
                    if (record.tags.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp), contentAlignment = Alignment.Center) {
                            SummaryTags(record.tags)
                        }
                    }
                }
                if (record.drills.isNotEmpty()) DrillsPlayed(record, inlinePreview, replay, save)
                Spacer(Modifier.height(24.dp))
            }
            // Content scrolled up meets the page colour behind the status bar, not the bar's icons.
            if (scroll.value > 0) Box(Modifier.fillMaxWidth().height(statusHeight).background(colors.background))
            if (!fresh) Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp + statusHeight),
                horizontalArrangement = Arrangement.SpaceBetween) {
                OverPicture({ Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }, done)
                OverPicture({ Icon(AdvancedIcons.Trash, "Delete from history") }) { deleting = true }
            }
        }
        if (fresh && history != null) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("History", history, minHeight = 64.dp) { Icon(Icons.Rounded.History, null) }
                Box(Modifier.weight(1f)) {
                    PrimaryButton("Done", done, large = true) { Icon(Icons.Rounded.Check, null) }
                }
            }
        } else if (fresh) {
            BottomAction { PrimaryButton("Done", done, large = true) { Icon(Icons.Rounded.Check, null) } }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (timing) {
        AppAlertDialog(onDismissRequest = { timing = false }, title = { Text("Play time and session time") }, text = {
            Text("Play time is when the machine is actively feeding balls.\n\n" +
                "Session time includes breaks to pick up balls or switch drills.")
        }, confirmButton = { TextButton({ timing = false }) { ButtonLabel("Got it") } })
    }
    if (deleting) {
        AppAlertDialog(onDismissRequest = { deleting = false }, title = { Text("Delete from history?") },
            text = { Text(record.name) },
            confirmButton = { TextButton({ deleting = false; delete() }) { ButtonLabel("Delete") } },
            dismissButton = { DialogDismissButton("Keep it") { deleting = false } })
    }
}

private val TrainingPictureHeight = 250.dp
private val DrillPictureHeight = 200.dp
private val SummaryPreviewHeight = 230.dp

/** The picture is recorded, so the frosted disc behind the flag can blur it. */
@Composable
private fun SummaryPicture(record: SessionRecord, sport: Sport, backdrop: CourtBackdrop, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val drill = !record.training
    Box(modifier) {
        Box(Modifier.matchParentSize()
            .clipToBounds()
            .onGloballyPositioned { backdrop.coordinates = it }
            .drawWithContent {
                backdrop.layer.record { this@drawWithContent.drawContent() }
                drawLayer(backdrop.layer)
            }) {
            if (coverOf(record.cover).key == null) {
                Box(Modifier.matchParentSize().clipToBounds().background(colors.coverScene(sport).sky)) {
                    CourtCover(sport, Modifier.align(Alignment.BottomCenter).fillMaxWidth().aspectRatio(CoverAspect))
                }
            } else TrainingCoverImage(record.cover, sport, Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(if (drill) {
                Brush.easedVerticalGradient(0f to colors.background.copy(alpha = .45f),
                    .28f to colors.background.copy(alpha = .18f), .52f to colors.background.copy(alpha = .36f),
                    .76f to colors.background.copy(alpha = .88f), 1f to colors.background)
            } else {
                Brush.easedVerticalGradient(0f to colors.background.copy(alpha = .5f),
                    .34f to colors.background.copy(alpha = .2f), .6f to colors.background.copy(alpha = .3f),
                    .84f to colors.background.copy(alpha = .86f), 1f to colors.background)
            }))
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            val iconSize = if (drill) DrillStatusSize else StatusSize
            FrostedDisc(backdrop, iconSize) {
                if (record.complete || drill) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(if (drill) 28.dp else 32.dp), tint = colors.onSurface)
                } else {
                    Icon(Icons.Rounded.Flag, null, Modifier.size(30.dp), tint = colors.onSurface)
                }
            }
            Spacer(Modifier.height(if (drill) 8.dp else 12.dp))
            Text(record.status, style = type.titleSmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            Text(record.name, Modifier.semantics { heading() }, style = type.headlineSmall, color = colors.onSurface,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val StatusSize = 60.dp
private val DrillStatusSize = 52.dp

@Composable
private fun DrillsPlayed(record: SessionRecord, inlinePreview: Boolean, replay: (DrillSnapshot) -> Unit, save: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 6.dp)) {
        Text("Drills Played", Modifier.weight(1f).semantics { heading() }, style = type.titleSmall, color = colors.onSurfaceVariant)
        if (record.training && record.drillCount > 0) {
            Text("${record.drillsPlayed} of ${record.drillCount}", style = type.titleSmall, color = colors.onSurfaceVariant)
        }
    }
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        HorizontalDivider(color = colors.outlineVariant)
        record.drills.forEachIndexed { i, drill ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 50.dp), color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().then(if (drill.versions.isEmpty()) Modifier else
                Modifier.clickable(role = Role.Button, onClickLabel = "View played drill") { open = i })
                .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 9.dp)
                .semantics(mergeDescendants = true) { },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${i + 1}", Modifier.width(22.dp), style = NumberStyle.Small, color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(drill.name, style = type.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (drill.added) AddedDrillTag()
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BallCount(drill.balls)
                    PlayTime(drill.ms)
                }
                if (drill.versions.isNotEmpty()) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null,
                    tint = colors.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
    }
    open?.let { index ->
        val row = record.drills[index]
        PlayedDrillSheet(row, inlinePreview, close = { open = null },
            replay = { open = null; replay(it) }, save = { open = null; save(it) })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayedDrillSheet(row: RecordDrill, inlinePreview: Boolean, close: () -> Unit,
    replay: (DrillSnapshot) -> Unit, save: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(row.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                    Caption("${row.balls} balls · ${durationText(row.ms)} play time")
                }
                IconButton(close) { Icon(Icons.Rounded.Close, "Close") }
            }
            SnapshotDetails(row.versions, inlinePreview, replay, save)
        }
    }
}

@Composable
private fun VersionBadge(number: Int, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val fill = if (selected) colors.secondary else colors.surfaceContainerHighest
    val ink = if (selected) colors.onSecondary else colors.onSurface
    Box(Modifier.size(22.dp).background(fill, CircleShape)
        .clearAndSetSemantics { contentDescription = "Version $number" }, contentAlignment = Alignment.Center) {
        Text(number.toString(), color = ink, style = NumberStyle.TagCount, maxLines = 1)
    }
}

/** Positions the solo-drill preview dynamically so the preview (and footer when there is no bottom banner) balances the screen. */
@Composable
private fun DynamicDrillAboveFold(viewportHeight: Dp, active: Boolean, hasTags: Boolean, bottomReserve: Dp,
    header: @Composable () -> Unit, tags: @Composable () -> Unit, preview: @Composable () -> Unit) {
    Layout({
        Box(Modifier.fillMaxWidth()) { header() }
        Box(Modifier.fillMaxWidth()) { tags() }
        Box(Modifier.fillMaxWidth()) { preview() }
    }, Modifier.fillMaxWidth()) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val top = measurables[0].measure(loose)
        val tag = measurables[1].measure(loose)
        val bot = measurables[2].measure(loose)
        val minAboveTags = if (hasTags) 16.dp.roundToPx() else 0
        val maxAboveTags = if (hasTags) 20.dp.roundToPx() else 0
        val minBelowTags = 32.dp.roundToPx()
        val maxBelowTags = 180.dp.roundToPx()
        val reserve = bottomReserve.roundToPx()
        val slack = if (active) {
            (viewportHeight.roundToPx() - top.height - minAboveTags - tag.height - minBelowTags - bot.height - reserve)
                .coerceAtLeast(0)
        } else 0
        val extraAbove = if (hasTags) (slack * 0.06f).roundToInt().coerceAtMost(maxAboveTags - minAboveTags) else 0
        val extraBelow = (slack - extraAbove).coerceAtMost(maxBelowTags - minBelowTags)
        val aboveTags = minAboveTags + extraAbove
        val belowTags = minBelowTags + extraBelow
        val total = top.height + aboveTags + tag.height + belowTags + bot.height
        layout(constraints.maxWidth, total) {
            var y = 0
            top.placeRelative(0, y); y += top.height + aboveTags
            tag.placeRelative(0, y); y += tag.height + belowTags
            bot.placeRelative(0, y)
        }
    }
}

@Composable
private fun SoloDrillContent(versions: List<PlayedVersion>, inlinePreview: Boolean, viewportHeight: Dp,
    hasTags: Boolean, hasBottomBanner: Boolean, header: @Composable () -> Unit, tags: @Composable () -> Unit,
    replay: (DrillSnapshot) -> Unit, save: (String) -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val packed = versions.getOrNull(selected)?.snapshot
    val snapshot = remember(packed) { packed?.let(DrillSnapshot::unpack) }
    val drill = snapshot?.drill
    var showCourt by rememberSaveable(selected) { mutableStateOf(inlinePreview) }
    val courtVisible = showCourt && drill?.runnable == true
    val hasShotSettings = (drill?.graph?.playableTargets ?: drill?.steps).orEmpty().isNotEmpty()
    val bottomReserve = when {
        hasBottomBanner -> 16.dp
        hasShotSettings -> 160.dp
        else -> 98.dp
    }
    DynamicDrillAboveFold(viewportHeight, active = courtVisible, hasTags = hasTags, bottomReserve = bottomReserve,
        header = header, tags = tags) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (versions.size > 1) {
                Text("Settings during play", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    versions.forEachIndexed { index, version ->
                        FilterChip(selected == index, onClick = { selected = index },
                            leadingIcon = { VersionBadge(index + 1, selected = selected == index) },
                            label = { Text("${version.balls} balls · ${durationText(version.ms)}", maxLines = 1) })
                    }
                }
            }
            if (snapshot == null || packed == null || drill == null) {
                Caption("Drill settings unavailable for this session")
            } else {
                if (drill.graph != null || drill.shot?.recoveryCheck == true) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (drill.graph != null) DynamicTag()
                        if (drill.shot?.recoveryCheck == true) TagPill("Recovery check")
                    }
                }
                key(selected) {
                    DrillPreviewPanel(drill, null, showCourt, Modifier.fillMaxWidth(), previewHeight = SummaryPreviewHeight,
                        alignment = Alignment.Start, patternSeed = snapshot.seed, showNote = true, showBag = true)
                    if (!showCourt) TextButton({ showCourt = true }) { ButtonLabel("Show court preview") }
                }
            }
        }
    }
    if (snapshot != null && packed != null && drill != null) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            key(selected) {
                val steps = drill.graph?.playableTargets ?: drill.steps
                if (steps.isNotEmpty()) ShotSettings(steps)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Save as new drill", { save(packed) }, Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp)) { Icon(Icons.Rounded.Save, null, Modifier.size(20.dp)) }
                Box(Modifier.weight(1f)) {
                    PrimaryButton("Play again", { replay(snapshot) }) { Icon(Icons.Rounded.PlayArrow, null) }
                }
            }
        }
    }
}

@Composable
private fun SnapshotDetails(versions: List<PlayedVersion>, inlinePreview: Boolean,
    replay: (DrillSnapshot) -> Unit, save: (String) -> Unit, topPadding: Dp = 16.dp) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = topPadding),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (versions.size > 1) {
            Text("Settings during play", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                versions.forEachIndexed { index, version ->
                    FilterChip(selected == index, onClick = { selected = index },
                        leadingIcon = { VersionBadge(index + 1, selected = selected == index) },
                        label = { Text("${version.balls} balls · ${durationText(version.ms)}", maxLines = 1) })
                }
            }
        }
        val packed = versions.getOrNull(selected)?.snapshot
        val snapshot = remember(packed) { packed?.let(DrillSnapshot::unpack) }
        if (snapshot == null || packed == null) {
            Caption("Drill settings unavailable for this session")
            return@Column
        }
        val drill = snapshot.drill
        if (drill.graph != null || drill.shot?.recoveryCheck == true) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (drill.graph != null) DynamicTag()
                if (drill.shot?.recoveryCheck == true) TagPill("Recovery check")
            }
        }
        key(selected) {
            var showCourt by rememberSaveable { mutableStateOf(inlinePreview) }
            DrillPreviewPanel(drill, null, showCourt, Modifier.fillMaxWidth(), previewHeight = SummaryPreviewHeight,
                alignment = Alignment.Start, patternSeed = snapshot.seed, showNote = true, showBag = true)
            if (!showCourt) TextButton({ showCourt = true }) { ButtonLabel("Show court preview") }
            val steps = drill.graph?.playableTargets ?: drill.steps
            if (steps.isNotEmpty()) ShotSettings(steps)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("Save as new drill", { save(packed) }, Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp)) { Icon(Icons.Rounded.Save, null, Modifier.size(20.dp)) }
            Box(Modifier.weight(1f)) {
                PrimaryButton("Play again", { replay(snapshot) }) { Icon(Icons.Rounded.PlayArrow, null) }
            }
        }
    }
}

@Composable
private fun ShotSettings(steps: List<Step>) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(if (expanded) 180f else 0f, tween(220, easing = FastOutSlowInEasing),
        label = "Shot settings chevron")
    Surface(Modifier.fillMaxWidth(), shape = DrillCardShape, color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }
                .heightIn(min = 50.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Shot settings", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Icon(Icons.Rounded.ExpandMore, if (expanded) "Collapse" else "Expand",
                    Modifier.graphicsLayer { rotationZ = chevronRotation }, tint = colors.onSurfaceVariant)
            }
            AnimatedVisibility(expanded,
                enter = expandVertically(tween(240, easing = FastOutSlowInEasing), Alignment.Top) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(220, easing = FastOutSlowInEasing), Alignment.Top) + fadeOut(tween(140))) {
                Column(Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = colors.outlineVariant)
                    Column(Modifier.fillMaxWidth().background(colors.sequencePanel).padding(8.dp)) {
                        StepHeader(showAim = true)
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            steps.forEachIndexed { index, step ->
                                StepRowContent(index, step, Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .background(colors.surface, MaterialTheme.shapes.small)
                                    .semantics(mergeDescendants = true) { contentDescription = "Shot ${index + 1}, target ${step.target}" },
                                    showAim = true)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddedDrillTag() {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraSmall
    Row(Modifier.background(colors.surface, shape).border(1.dp, colors.outline, shape)
        .padding(start = 5.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(Icons.Rounded.Add, null, Modifier.size(14.dp), tint = colors.onSurfaceVariant)
        Text("Added drill", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompletedTrainingSheet(trainings: List<SessionRecord>, sport: Sport, close: () -> Unit,
    selected: Int? = null, choose: (SessionRecord) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val today = remember { LocalDate.now() }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = null, containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally)) { BottomSheetDefaults.DragHandle() }
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Add to completed training", Modifier.semantics { heading() }, style = type.headlineSmall)
                    if (selected != null) {
                        Text(if (selected == 1) "1 drill selected" else "$selected drills selected",
                            style = type.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
                IconButton(close) { Icon(Icons.Rounded.Close, "Close") }
            }
            trainings.groupBy { it.day() }.forEach { (day, list) ->
                Text(dayHeading(day, today, withMonth = true),
                    Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
                    style = type.titleSmall, color = colors.onSurfaceVariant)
                list.forEach { training ->
                    Row(Modifier.fillMaxWidth()
                        .clickable(role = Role.Button, onClickLabel = "Add to this training") { choose(training) }
                        .heightIn(min = 72.dp).padding(horizontal = 24.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        RecordThumb(training, sport)
                        Column(Modifier.weight(1f)) {
                            Text(training.name, style = type.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Caption("${startTime(training)} · ${training.balls} balls")
                        }
                        Icon(Icons.Rounded.Add, null, tint = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun OverPicture(icon: @Composable () -> Unit, onClick: () -> Unit) {
    IconButton(onClick, colors = IconButtonDefaults.iconButtonColors(
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .82f),
        contentColor = MaterialTheme.colorScheme.onSurface)) { icon() }
}

@Composable
private fun SummaryStat(value: AnnotatedString, label: String, modifier: Modifier, explain: (() -> Unit)? = null) {
    val action = if (explain == null) Modifier else Modifier.clickable(role = Role.Button,
        onClickLabel = "How time is counted", onClick = explain)
    Column(modifier.then(action).semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
        HistoryNumber(value, NumberStyle.LargeLong)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (explain != null) Icon(Icons.Outlined.Info, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SummaryTags(tags: List<String>) {
    var expanded by rememberSaveable(tags) { mutableStateOf(false) }
    TagLine(tags, expanded = expanded,
        modifier = Modifier.fillMaxWidth().animateContentSize(tween(200, easing = FastOutSlowInEasing)),
        lines = 2, large = true, centered = true, onExpand = { expanded = true })
}

@Preview(showBackground = true, widthDp = 410, heightDp = 860)
@Composable private fun TrainingSummaryPreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    val start = 1_764_337_500_000L
    val record = SessionRecord("Advanced", startedAt = start, endedAt = start + 3_120_000, balls = 508,
        ms = 2_100_000, tags = listOf("Net", "Volley", "Groundstroke"), drillsPlayed = 4, drillCount = 7,
        cover = CoverArt.ForehandMan.key, drills = listOf(RecordDrill("Toss", 64, 300_000), RecordDrill("Baseline", 138, 540_000),
            RecordDrill("Volley", 120, 480_000), RecordDrill("Overhead", 90, 360_000),
            RecordDrill("Baseline Cross", 96, 420_000, added = true, startedAt = start + 3_420_000, endedAt = start + 4_020_000)))
    TrainingSummary(record, Sport.Tennis, fresh = false, done = {}, delete = {})
} }

@Preview(showBackground = true, widthDp = 410, heightDp = 915)
@Composable private fun DrillPlayedPreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    val start = 1_764_337_500_000L
    val drill = Drill("Baseline Cross", bagPosition = BagPosition.BASELINE, tags = listOf("Warmup", "Baseline"),
        steps = listOf(Step(13, count = 2), Step(11), Step(15, count = 2)))
    val record = SessionRecord(drill.name, startedAt = start, endedAt = start + 600_000, balls = 96, ms = 420_000,
        tags = drill.tags, training = false, sourceId = drill.id,
        versions = listOf(PlayedVersion(DrillSnapshot(drill).pack(), 96, 420_000)))
    TrainingSummary(record, Sport.Tennis, fresh = false, done = {}, delete = {},
        trainings = listOf(SessionRecord("Advanced", start - 3_600_000, start - 600_000, 412, 1_680_000)))
} }
