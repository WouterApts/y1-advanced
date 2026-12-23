package y1.advanced.app.ui.history

import y1.advanced.app.ui.components.AppAlertDialog
import y1.advanced.app.ui.theme.easedVerticalGradient
import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.CoverArt
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Preset
import y1.advanced.app.data.RecordDrill
import y1.advanced.app.data.SessionRecord
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.data.coverOf
import y1.advanced.app.data.day
import y1.advanced.app.data.dayText
import y1.advanced.app.data.sortedTags
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.BottomAction
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.TagPill
import y1.advanced.app.ui.drill.DrillPreviewPanel
import y1.advanced.app.ui.home.CourtBackdrop
import y1.advanced.app.ui.home.FrostedDisc
import y1.advanced.app.ui.home.rememberCourtBackdrop
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.coverScene
import y1.advanced.app.ui.theme.success
import y1.advanced.app.ui.training.CourtCover
import y1.advanced.app.ui.training.CoverAspect
import y1.advanced.app.ui.training.TrainingCoverImage
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/** The summary after a training or a drill, also opened from the history. */
@Composable
internal fun TrainingSummary(record: SessionRecord, sport: Sport, fresh: Boolean, done: () -> Unit, delete: () -> Unit,
    trainings: List<SessionRecord> = emptyList(), addTo: (SessionRecord) -> Unit = {}, drill: Drill? = null,
    preset: Preset? = null, inlinePreview: Boolean = true, history: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var deleting by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val density = LocalDensity.current
    val statusInset = WindowInsets.statusBars.getTop(density)
    val statusHeight = with(density) { statusInset.toDp() }
    val scroll = rememberScrollState()
    val backdrop = rememberCourtBackdrop()
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(1f).layout { measurable, constraints ->
            val height = constraints.maxHeight
            val page = measurable.measure(constraints.copy(minHeight = height + statusInset, maxHeight = height + statusInset))
            layout(page.width, height) { page.place(0, -statusInset) }
        }) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                SummaryPicture(record, sport, backdrop, Modifier.fillMaxWidth().height(PictureHeight + statusHeight))
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 22.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryStat(AnnotatedString("%,d".format(record.balls)), "Balls", Modifier.weight(1f))
                    SummaryStat(timeValue(record.ms), "Play time", Modifier.weight(1f))
                    SummaryStat(timeValue(record.totalMs), "Total time", Modifier.weight(1f))
                }
                Text(dayText(record.startedAt), Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp),
                    style = type.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                if (record.tags.isNotEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 18.dp), contentAlignment = Alignment.Center) {
                        SummaryTags(record.tags)
                    }
                }
                if (!record.training && drill != null) {
                    DrillPreviewPanel(drill, preset, inlinePreview,
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 22.dp), previewHeight = SummaryPreviewHeight,
                        alignment = Alignment.CenterHorizontally)
                }
                if (record.drills.isNotEmpty()) DrillsPlayed(record)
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
        } else if (!record.training && trainings.isNotEmpty()) {
            BottomAction {
                SecondaryButton("Add to completed training", { adding = true }, Modifier.fillMaxWidth(), minHeight = 64.dp) {
                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null)
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
    if (deleting) {
        AppAlertDialog(onDismissRequest = { deleting = false }, title = { Text("Delete from history?") },
            text = { Text(record.name) },
            confirmButton = { TextButton({ deleting = false; delete() }) { ButtonLabel("Delete") } },
            dismissButton = { DialogDismissButton("Keep it") { deleting = false } })
    }
    if (adding) CompletedTrainingSheet(trainings, sport, close = { adding = false }) { adding = false; addTo(it) }
}

private val PictureHeight = 300.dp
private val SummaryPreviewHeight = 230.dp

/** The picture is recorded, so the frosted disc behind the flag can blur it. */
@Composable
private fun SummaryPicture(record: SessionRecord, sport: Sport, backdrop: CourtBackdrop, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Box(modifier) {
        Box(Modifier.matchParentSize()
            .onGloballyPositioned { backdrop.coordinates = it }
            .drawWithContent {
                backdrop.layer.record { this@drawWithContent.drawContent() }
                drawLayer(backdrop.layer)
            }) {
            if (coverOf(record.cover).key == null) {
                Box(Modifier.matchParentSize().background(colors.coverScene(sport).sky)) {
                    CourtCover(sport, Modifier.align(Alignment.BottomCenter).fillMaxWidth().aspectRatio(CoverAspect))
                }
            } else TrainingCoverImage(record.cover, sport, Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.easedVerticalGradient(0f to colors.background.copy(alpha = .5f),
                .34f to colors.background.copy(alpha = .2f), .6f to colors.background.copy(alpha = .3f),
                .84f to colors.background.copy(alpha = .86f), 1f to colors.background)))
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (record.complete || !record.training) {
                Box(Modifier.size(StatusSize).background(colors.success, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(32.dp), tint = Color.White)
                }
            } else {
                FrostedDisc(backdrop, StatusSize) {
                    Icon(Icons.Rounded.Flag, null, Modifier.size(30.dp), tint = colors.onSurface)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(record.status, Modifier.semantics { heading() }, style = type.headlineSmall, textAlign = TextAlign.Center)
            Text(record.name, style = type.titleMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val StatusSize = 60.dp

@Composable
private fun DrillsPlayed(record: SessionRecord) {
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
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 9.dp)
                .semantics(mergeDescendants = true) { },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${i + 1}", Modifier.width(22.dp), style = NumberStyle.Small, color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(drill.name, style = type.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    DrillOriginTag(drill.added)
                }
                BallCount(drill.balls)
                PlayTime(drill.ms, Modifier.width(64.dp))
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
    }
}

@Composable
private fun DrillOriginTag(added: Boolean) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraSmall
    val ink = if (added) colors.onSurfaceVariant else colors.secondary
    Row(Modifier.background(if (added) colors.surface else colors.secondaryContainer, shape)
        .border(1.dp, if (added) colors.outline else colors.secondary, shape)
        .padding(start = 5.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(if (added) Icons.Rounded.Add else Icons.AutoMirrored.Rounded.PlaylistPlay, null, Modifier.size(14.dp), tint = ink)
        Text(if (added) "Added drill" else "Training", style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1)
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
private fun SummaryStat(value: AnnotatedString, label: String, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = NumberStyle.LargeLong, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryTags(tags: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        sortedTags(tags).forEach { TagPill(it, large = true) }
    }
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
        tags = drill.tags, training = false, sourceId = drill.id)
    TrainingSummary(record, Sport.Tennis, fresh = false, done = {}, delete = {},
        trainings = listOf(SessionRecord("Advanced", start - 3_600_000, start - 600_000, 412, 1_680_000)), drill = drill)
} }
