package y1.advanced.app.ui.history

import y1.advanced.app.ui.theme.easedVerticalGradient
import y1.advanced.app.R
import y1.advanced.app.data.BallsPoint
import y1.advanced.app.data.ChartDateTick
import y1.advanced.app.data.CoverArt
import y1.advanced.app.data.DateTickStyle
import y1.advanced.app.data.HistoryRange
import y1.advanced.app.data.SessionRecord
import y1.advanced.app.data.Sport
import y1.advanced.app.data.ballTicks
import y1.advanced.app.data.ballsOverTime
import y1.advanced.app.data.chartDateTicks
import y1.advanced.app.data.coverOf
import y1.advanced.app.data.day
import y1.advanced.app.data.durationText
import y1.advanced.app.data.inRange
import y1.advanced.app.data.overviewDurationText
import y1.advanced.app.data.totals
import y1.advanced.app.data.trainingsForAll
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.headerBand
import y1.advanced.app.ui.components.showBriefSnackbar
import y1.advanced.app.ui.drill.BagSelectionCheck
import y1.advanced.app.ui.theme.LocalSport
import y1.advanced.app.ui.theme.ballMark
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.coverScene
import y1.advanced.app.ui.theme.footButtonEdge
import y1.advanced.app.ui.training.CourtCover
import y1.advanced.app.ui.training.CoverAspect
import y1.advanced.app.ui.training.TrainingCoverImage
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.outlined.SportsBaseball
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import java.time.format.TextStyle as DayNameStyle

internal data class HistoryNotice(val message: String, val before: List<SessionRecord>)

/** The history: a calendar of sessions with their totals, and the all-time chart of balls. */
@Composable
internal fun History(records: List<SessionRecord>, sport: Sport, notice: HistoryNotice?, noticeShown: () -> Unit,
    back: () -> Unit, open: (SessionRecord) -> Unit, remove: (Set<String>) -> Unit,
    addToTraining: (drillIds: List<String>, trainingId: String) -> Unit, restore: (List<SessionRecord>) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    val messages = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }
    val thisMonth = remember(today) { YearMonth.from(today) }
    var allTime by rememberSaveable { mutableStateOf(false) }
    // Open on the month of the latest session, not on an empty month.
    var monthKey by rememberSaveable {
        mutableStateOf((records.maxOfOrNull { YearMonth.from(it.day()) }?.coerceAtMost(thisMonth) ?: thisMonth).toString())
    }
    var chosenKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var addingSheet by rememberSaveable { mutableStateOf(false) }
    val month = YearMonth.parse(monthKey)
    val chosen = chosenKey?.let(LocalDate::parse)
    val firstMonth = remember(records, thisMonth) {
        records.minOfOrNull { YearMonth.from(it.day()) }?.coerceAtMost(thisMonth) ?: thisMonth
    }
    val inMonth = remember(records, month) {
        records.filter { YearMonth.from(it.day()) == month }.sortedByDescending { it.startedAt }
    }
    val playedDays = remember(inMonth) { inMonth.map { it.day() }.toSet() }
    val shown = remember(inMonth, chosen) { if (chosen == null) inMonth else inMonth.filter { it.day() == chosen } }
    val totals = remember(shown) { shown.totals() }
    val chosenRecords = remember(records, selected) { records.filter { it.id in selected } }
    val trainings = remember(records, chosenRecords) { records.trainingsForAll(chosenRecords) }
    LaunchedEffect(chosen, playedDays) { if (chosen != null && chosen !in playedDays) chosenKey = null }
    // Only sessions in view stay chosen, so an action never changes a session the user cannot see.
    LaunchedEffect(shown) {
        val ids = shown.map { it.id }.toSet()
        if (!ids.containsAll(selected)) selected = selected intersect ids
    }
    fun endSelection() {
        selecting = false
        selected = emptySet()
    }
    BackHandler(selecting) { endSelection() }
    fun undoable(message: String, before: List<SessionRecord>) {
        scope.launch {
            if (messages.showBriefSnackbar(message, "Undo", UndoMillis) == SnackbarResult.ActionPerformed) restore(before)
        }
    }
    LaunchedEffect(notice) {
        val message = notice ?: return@LaunchedEffect
        undoable(message.message, message.before)
        noticeShown()
    }
    fun deleteSelected() {
        if (chosenRecords.isEmpty()) return
        val before = records
        remove(chosenRecords.map { it.id }.toSet())
        undoable(chosenRecords.singleOrNull()?.let { "${it.name} removed" } ?: "${chosenRecords.size} sessions removed", before)
        endSelection()
    }
    fun showMonth(next: YearMonth) {
        monthKey = next.toString()
        chosenKey = null
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.headerBand()) {
                if (selecting) SelectionTitle(chosenRecords.size, close = ::endSelection)
                else PageTitle("History", back) {
                    if (!allTime && shown.isNotEmpty()) IconButton({ selecting = true }) {
                        Icon(Icons.Rounded.Checklist, "Select sessions")
                    }
                }
                HistoryTabs(allTime) {
                    allTime = it
                    endSelection()
                }
            }
            if (allTime) AllTime(records, today, Modifier.weight(1f))
            else LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
                item(key = "calendar") {
                    MonthCalendar(month, playedDays, chosen, today,
                        choose = { day -> chosenKey = if (day == chosen) null else day.toString() },
                        previous = if (month > firstMonth) ({ showMonth(month.minusMonths(1)) }) else null,
                        next = if (month < thisMonth) ({ showMonth(month.plusMonths(1)) }) else null)
                }
                item(key = "totals") {
                    StatsBand(listOf(AnnotatedString("%,d".format(totals.balls)) to "Balls",
                        timeValue(overviewDurationText(totals.ms, showHours = chosen == null)) to "Play time",
                        timeValue(overviewDurationText(totals.totalMs, showHours = chosen == null)) to "Session time"))
                }
                if (shown.isEmpty()) item(key = "empty") {
                    Text(if (records.isEmpty()) "No sessions yet" else "No sessions",
                        Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                        style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                }
                shown.groupBy { it.day() }.forEach { (day, sessions) ->
                    item(key = "day-$day") {
                        Text(dayHeading(day, today, withMonth = false),
                            Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp).semantics { heading() },
                            style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
                    }
                    itemsIndexed(sessions, key = { _, it -> it.id }) { i, record ->
                        Column {
                            if (i == 0) HorizontalDivider(color = colors.outlineVariant)
                            else Box(Modifier.background(colors.surface)) {
                                HorizontalDivider(Modifier.padding(start = 72.dp), color = colors.outlineVariant)
                            }
                            val picked = record.id in selected
                            HistoryRow(record, sport, selecting, picked, open = { open(record) },
                                toggle = { selected = if (picked) selected - record.id else selected + record.id },
                                startSelecting = {
                                    selecting = true
                                    selected = setOf(record.id)
                                })
                            if (i == sessions.lastIndex) HorizontalDivider(color = colors.outlineVariant)
                        }
                    }
                }
            }
            AnimatedVisibility(selecting, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = colors.outlineVariant)
                    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 18.dp, top = 12.dp, bottom = 16.dp).heightIn(min = 60.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconButton(::deleteSelected, Modifier.size(56.dp), enabled = chosenRecords.isNotEmpty(),
                            colors = IconButtonDefaults.iconButtonColors(contentColor = colors.primary,
                                disabledContentColor = colors.primary.copy(alpha = .38f))) {
                            Icon(AdvancedIcons.Trash, "Delete selected")
                        }
                        if (trainings.isNotEmpty()) {
                            SecondaryButton("Add to completed training", { addingSheet = true }, Modifier.weight(1f), minHeight = 60.dp,
                                edge = BorderStroke(1.dp, colors.footButtonEdge)) {
                                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null)
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(messages, Modifier.align(Alignment.BottomCenter))
    }
    if (addingSheet && trainings.isNotEmpty()) {
        CompletedTrainingSheet(trainings, sport, close = { addingSheet = false }, selected = chosenRecords.size) { training ->
            addingSheet = false
            val before = records
            val drills = chosenRecords
            addToTraining(drills.map { it.id }, training.id)
            undoable(drills.singleOrNull()?.let { "${it.name} added to ${training.name}" }
                ?: "${drills.size} drills added to ${training.name}", before)
            endSelection()
        }
    }
}

private const val UndoMillis = 3000L

@Composable
private fun SelectionTitle(count: Int, close: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(end = 12.dp).heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(close) { Icon(Icons.Rounded.Close, "Stop selecting") }
        Text("$count selected", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 1)
    }
}

@Composable
private fun HistoryTabs(allTime: Boolean, choose: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val index = if (allTime) 1 else 0
    TabRow(selectedTabIndex = index, containerColor = Color.Transparent, contentColor = colors.secondary,
        indicator = { positions ->
            TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(positions[index]), color = colors.secondary)
        }) {
        Tab(!allTime, { choose(false) }, text = { Text("Month") }, unselectedContentColor = colors.onSurfaceVariant)
        Tab(allTime, { choose(true) }, text = { Text("All time") }, unselectedContentColor = colors.onSurfaceVariant)
    }
}

@Composable
private fun MonthCalendar(month: YearMonth, played: Set<LocalDate>, chosen: LocalDate?, today: LocalDate,
    choose: (LocalDate) -> Unit, previous: (() -> Unit)?, next: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val locale = Locale.getDefault()
    val firstDay = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val weekdays = remember(firstDay, locale) {
        (0L..6L).map { firstDay.plus(it).getDisplayName(DayNameStyle.NARROW, locale) }
    }
    val lead = (month.atDay(1).dayOfWeek.value - firstDay.value + 7) % 7
    val weeks = (lead + month.lengthOfMonth() + 6) / 7
    Column(Modifier.fillMaxWidth().background(colors.surface).padding(bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp).heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(MonthFormat.format(month), Modifier.weight(1f).semantics { heading() }, style = type.titleMedium)
            IconButton({ previous?.invoke() }, enabled = previous != null) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous month")
            }
            IconButton({ next?.invoke() }, enabled = next != null) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next month")
            }
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().height(22.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
                weekdays.forEach {
                    Text(it, Modifier.weight(1f), style = type.labelSmall, color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center, maxLines = 1)
                }
            }
            repeat(weeks) { week ->
                Row(Modifier.fillMaxWidth().height(44.dp)) {
                    repeat(7) { column ->
                        val number = week * 7 + column - lead + 1
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            if (number in 1..month.lengthOfMonth()) {
                                val day = month.atDay(number)
                                CalendarDay(day, day in played, day == chosen, day == today, day > today) { choose(day) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDay(day: LocalDate, played: Boolean, chosen: Boolean, today: Boolean, later: Boolean, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val fill = when {
        chosen -> colors.secondary
        played -> colors.secondaryContainer
        else -> Color.Transparent
    }
    val ink = when {
        chosen -> colors.onSecondary
        played -> colors.onSecondaryContainer
        later -> colors.outline
        else -> colors.onSurface
    }
    val description = DayFormat.format(day) + if (played) ", played" else ""
    Box(Modifier.size(38.dp).clip(CircleShape).background(fill)
        .then(if (today && !chosen) Modifier.border(1.5.dp, colors.onSurface, CircleShape) else Modifier)
        .then(if (played) Modifier.clickable(role = Role.Button,
            onClickLabel = if (chosen) "Show the whole month" else "Show this day", onClick = choose) else Modifier)
        .clearAndSetSemantics {
            contentDescription = description
            if (played) selected = chosen
        }, contentAlignment = Alignment.Center) {
        Text("${day.dayOfMonth}", style = if (played) NumberStyle.Small else MaterialTheme.typography.bodyLarge, color = ink)
    }
}

@Composable
private fun StatsBand(stats: List<Pair<AnnotatedString, String>>) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        HorizontalDivider(color = colors.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            stats.forEach { (value, label) -> TotalStat(value, label, Modifier.weight(1f)) }
        }
        HorizontalDivider(color = colors.outlineVariant)
    }
}

@Composable
private fun TotalStat(value: AnnotatedString, label: String, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
        HistoryNumber(value, NumberStyle.Total)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryRow(record: SessionRecord, sport: Sport, selecting: Boolean, picked: Boolean, open: () -> Unit,
    toggle: () -> Unit, startSelecting: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val caption = if (record.training) {
        val drills = when {
            record.complete -> if (record.drillCount == 1) "1 drill" else "${record.drillCount} drills"
            else -> "${record.drillsPlayed} of ${record.drillCount} drills"
        }
        "Training · $drills · ${startTime(record)}"
    } else "Drill · ${startTime(record)}"
    Row(Modifier.fillMaxWidth().background(if (picked) colors.primaryContainer else colors.surface)
        .combinedClickable(role = Role.Button,
            onClickLabel = when {
                !selecting -> "Show summary"
                picked -> "Deselect"
                else -> "Select"
            },
            onLongClickLabel = if (selecting) null else "Select",
            onLongClick = if (selecting) null else startSelecting,
            onClick = if (selecting) toggle else open)
        .semantics { if (selecting) selected = picked }
        .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AnimatedVisibility(selecting, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
            if (picked) BagSelectionCheck()
            else Box(Modifier.size(24.dp).border(2.dp, colors.outline, CircleShape))
        }
        RecordThumb(record, sport)
        Column(Modifier.weight(1f)) {
            Text(record.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Caption(caption)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BallCount(record.balls)
            PlayTime(record.ms)
        }
    }
}

@Composable
private fun AllTime(records: List<SessionRecord>, today: LocalDate, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val allPoints = remember(records) { records.ballsOverTime() }
    var range by rememberSaveable { mutableStateOf(HistoryRange.All) }
    val filtered = remember(records, range, today) { records.inRange(range, today) }
    val points = remember(filtered) { filtered.ballsOverTime() }
    val totals = remember(filtered) { filtered.totals() }
    val scroll = rememberScrollState()
    Column(modifier.fillMaxWidth().verticalScroll(scroll).padding(bottom = 24.dp)) {
        if (allPoints.isEmpty()) {
            Text("No sessions yet", Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            return@Column
        }
        val startDay = range.startDay(today) ?: allPoints.first().day
        val lastDay = maxOf(today, points.lastOrNull()?.day ?: today)
        val rangeLabel = remember(startDay, lastDay, today) {
            val startText = (if (startDay.year == today.year) ShortDay else ShortDayYear).format(startDay)
            val endText = if (lastDay == today) "Today" else (if (lastDay.year == today.year) ShortDay else ShortDayYear).format(lastDay)
            "$startText – $endText"
        }
        Column(Modifier.fillMaxWidth().background(colors.surface)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(rangeLabel, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                HistoryRangePicker(range) { range = it }
            }
            if (points.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("0", style = NumberStyle.Giant, color = colors.onSurface, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                    Text("Balls", style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant)
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TotalStat(timeValue(overviewDurationText(0)), "Play time", Modifier.weight(1f))
                        TotalStat(timeValue(overviewDurationText(0)), "Session time", Modifier.weight(1f))
                        TotalStat(AnnotatedString("0"), "Days played", Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(24.dp))
                    Text("No sessions in this period", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            } else {
                BallsChart(points, startDay, today, rangeKey = range, canScroll = scroll.maxValue > 0) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TotalStat(timeValue(overviewDurationText(totals.ms)), "Play time", Modifier.weight(1f))
                        TotalStat(timeValue(overviewDurationText(totals.totalMs)), "Session time", Modifier.weight(1f))
                        TotalStat(AnnotatedString("${points.size}"), "Days played", Modifier.weight(1f))
                    }
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
    }
}

@Composable
private fun HistoryRangePicker(selected: HistoryRange, onSelect: (HistoryRange) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.clip(CircleShape).background(colors.surfaceContainerLow)
            .border(1.dp, colors.outlineVariant, CircleShape)
            .clickable(role = Role.Button, onClickLabel = "Change time range") { open = true }
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(selected.label, style = MaterialTheme.typography.labelLarge, color = colors.onSurface, maxLines = 1)
            Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = colors.surface) {
            HistoryRange.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label, style = MaterialTheme.typography.bodyMedium) },
                    trailingIcon = if (option == selected) {
                        { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = colors.secondary) }
                    } else null,
                    onClick = { open = false; onSelect(option) })
            }
        }
    }
}

private class LinePoint(val x: Float, val y: Float, val balls: Float)

/** [at] finds the point at a given share of the line's length, so the ball moves at an even pace. */
private class BallsLine(private val points: List<LinePoint>) {
    private val along = FloatArray(points.size).also { lengths ->
        for (i in 1 until points.size) {
            lengths[i] = lengths[i - 1] + hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        }
    }
    val end get() = points.last()

    fun at(share: Float): LinePoint {
        if (share >= 1f || along.last() <= 0f) return end
        val distance = share.coerceAtLeast(0f) * along.last()
        val i = (1 until points.size).first { along[it] >= distance }
        val span = along[i] - along[i - 1]
        val t = if (span > 0f) (distance - along[i - 1]) / span else 1f
        val from = points[i - 1]
        val to = points[i]
        return LinePoint(lerp(from.x, to.x, t), lerp(from.y, to.y, t), lerp(from.balls, to.balls, t))
    }

    fun trace(path: Path) {
        path.moveTo(points.first().x, points.first().y)
        points.drop(1).forEach { path.lineTo(it.x, it.y) }
    }
}

@Composable
private fun BallsChart(points: List<BallsPoint>, startDay: LocalDate, today: LocalDate, rangeKey: HistoryRange,
    canScroll: Boolean = false, details: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()
    val ball = painterResource(LocalSport.current.ballMark)
    val total = points.last().total
    val first = minOf(startDay, points.first().day)
    val last = maxOf(today, points.last().day)
    val days = ChronoUnit.DAYS.between(first, last) + 1
    val ticks = remember(total) { ballTicks(total) }
    val top = ticks.last().coerceAtLeast(1)
    val axisStyle = type.labelSmall.copy(color = colors.onSurfaceVariant)
    val tickTexts = remember(ticks, axisStyle) {
        ticks.map { measurer.measure(tickText(it, compact = top >= 10_000), axisStyle) }
    }
    val endLabel = remember(last, today) {
        if (last == today) "Today" else (if (last.year == today.year) ShortDay else ShortDayYear).format(last)
    }
    val endText = remember(endLabel, axisStyle) { measurer.measure(endLabel, axisStyle) }
    var chartSize by remember { mutableStateOf(IntSize.Zero) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(rangeKey) { scrub = null }
    val ballPx = with(density) { BallSize.toPx() }
    val ringPx = with(density) { 2.dp.toPx() }
    val tickMarkPx = with(density) { 4.dp.toPx() }
    val labelGapPx = with(density) { 10.dp.toPx() }
    val minTickStepPx = with(density) { 56.dp.toPx() }
    val left = tickTexts.maxOf { it.size.width } + with(density) { 8.dp.toPx() }
    val plotTop = ballPx / 2 + ringPx
    val bottom = chartSize.height - endText.size.height - tickMarkPx - with(density) { 4.dp.toPx() }
    val plotRight = (chartSize.width - ballPx / 2 - ringPx).coerceAtLeast(left)
    val maxDateTicks = if (plotRight > left) ((plotRight - left) / minTickStepPx).toInt().coerceIn(3, 6) else 5
    val dateTicks = remember(first, last, maxDateTicks) { chartDateTicks(first, last, maxDateTicks) }
    val dateTickTexts = remember(dateTicks, axisStyle) {
        dateTicks.map { tick -> tick to measurer.measure(formatDateTick(tick), axisStyle) }
    }
    fun xOf(day: LocalDate): Float =
        left + (plotRight - left) * (ChronoUnit.DAYS.between(first, day) + 1) / days
    fun yOf(balls: Int) = bottom - (bottom - plotTop) * balls / top
    val line = remember(points, chartSize, left, top, first, last) {
        val lead = if (points.first().day.isAfter(first)) {
            listOf(LinePoint(left, bottom, 0f), LinePoint(xOf(points.first().day.minusDays(1)), bottom, 0f))
        } else listOf(LinePoint(left, bottom, 0f))
        BallsLine(lead + points.map { LinePoint(xOf(it.day), yOf(it.total), it.total.toFloat()) } +
            LinePoint(xOf(last), yOf(total), total.toFloat()))
    }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(chartSize != IntSize.Zero) {
        if (chartSize != IntSize.Zero) reveal.animateTo(1f, tween(RevealMillis, delayMillis = 120, easing = FastOutSlowInEasing))
    }
    val head = line.at(reveal.value)
    val scrubbed = scrub?.let { x -> points.minBy { abs(xOf(it.day) - x) } }
    LaunchedEffect(scrubbed) { if (scrubbed != null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    val target = (scrubbed?.total ?: total).toFloat()
    val counted by animateFloatAsState(target, tween(ScrubCountMillis, easing = FastOutSlowInEasing), label = "count")
    val revealing = reveal.value < 1f
    val shown = if (revealing) head.balls else counted
    val counting = revealing || scrub != null || abs(counted - target) > .5f
    val heatAnimation = remember { Animatable(0f) }
    LaunchedEffect(counting) { heatAnimation.animateTo(if (counting) 1f else 0f, spring(dampingRatio = .38f, stiffness = 260f)) }
    val heat = heatAnimation.value
    val pageCanScroll by rememberUpdatedState(canScroll)
    val description = "${"%,d".format(total)} balls since ${DayFormat.format(first)}"
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("%,d".format(shown.roundToInt()),
            Modifier.graphicsLayer {
                val grow = 1f + .16f * heat
                scaleX = grow
                scaleY = grow
            }.clearAndSetSemantics { contentDescription = description },
            style = NumberStyle.Giant, color = lerp(colors.onSurface, colors.secondary, heat.coerceIn(0f, 1f)), maxLines = 1)
        // Room for the number to grow without covering its label.
        Spacer(Modifier.height(4.dp))
        Text(scrubbed?.let { "Balls by ${DayFormat.format(it.day)}" } ?: "Balls", style = type.titleMedium,
            color = colors.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.height(18.dp))
        details()
        Spacer(Modifier.height(20.dp))
        Canvas(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(ChartHeight).onSizeChanged { chartSize = it }
            .clearAndSetSemantics { }
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    scope.launch { reveal.snapTo(1f) }
                    scrub = down.position.x
                    // Claim the gesture on Main so the parent vertical scroll does not steal a horizontal or diagonal glide.
                    var locked = !pageCanScroll
                    if (locked) down.consume()
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed || change.isConsumed) break
                        if (!locked) {
                            val dx = abs(change.position.x - down.position.x)
                            val dy = abs(change.position.y - down.position.y)
                            if (dy > slop && dy > dx * 1.5f) break
                            if (dx > slop * .5f) locked = true
                        }
                        if (locked) change.consume()
                        scrub = change.position.x
                    }
                    scrub = null
                }
            }) {
            if (chartSize == IntSize.Zero) return@Canvas
            ticks.forEachIndexed { i, value ->
                val y = yOf(value)
                drawLine(colors.outlineVariant, Offset(left, y), Offset(size.width, y), 1.dp.toPx())
                val text = tickTexts[i]
                drawText(text, topLeft = Offset(left - 8.dp.toPx() - text.size.width, y - text.size.height / 2))
            }
            val endLeft = size.width - endText.size.width
            drawText(endText, topLeft = Offset(endLeft, size.height - endText.size.height))
            var lastRight = Float.NEGATIVE_INFINITY
            dateTickTexts.forEachIndexed { i, (tick, text) ->
                if (tick.day == last) return@forEachIndexed
                val tickX = left + (plotRight - left) * ChronoUnit.DAYS.between(first, tick.day) / days
                val labelLeft = if (i == 0 && tick.day == first) left else (tickX - text.size.width / 2f).coerceAtLeast(left)
                val labelRight = labelLeft + text.size.width
                if (labelLeft < lastRight + labelGapPx) return@forEachIndexed
                if (labelRight + labelGapPx > endLeft) return@forEachIndexed
                if (tickX > left + 1f) {
                    drawLine(colors.outlineVariant, Offset(tickX, bottom), Offset(tickX, bottom + tickMarkPx), 1.dp.toPx())
                }
                drawText(text, topLeft = Offset(labelLeft, size.height - text.size.height))
                lastRight = labelRight
            }
            val path = Path().apply { line.trace(this) }
            val wash = Path().apply {
                line.trace(this)
                lineTo(line.end.x, bottom)
                close()
            }
            clipRect(right = head.x) {
                drawPath(wash, Brush.easedVerticalGradient(listOf(colors.secondary.copy(alpha = .18f),
                    colors.secondary.copy(alpha = .02f)), startY = plotTop, endY = bottom))
                drawPath(path, colors.secondary, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            scrubbed?.let { point ->
                val at = Offset(xOf(point.day), yOf(point.total))
                drawLine(colors.onSurfaceVariant.copy(alpha = .5f), Offset(at.x, plotTop), Offset(at.x, bottom), 1.dp.toPx())
                drawCircle(colors.surface, 6.dp.toPx(), at)
                drawCircle(colors.secondary, 4.dp.toPx(), at)
            }
            val ballAt = Offset(head.x, head.y)
            drawCircle(colors.surface, ballPx / 2 + ringPx, ballAt)
            translate(ballAt.x - ballPx / 2, ballAt.y - ballPx / 2) { with(ball) { draw(Size(ballPx, ballPx)) } }
        }
    }
}

private fun formatDateTick(tick: ChartDateTick): String = when (tick.style) {
    DateTickStyle.DayMonth -> ShortDay.format(tick.day)
    DateTickStyle.Month -> ShortMonth.format(tick.day)
    DateTickStyle.MonthYear -> ShortMonthYear.format(tick.day)
    DateTickStyle.Year -> tick.day.year.toString()
}

private const val RevealMillis = 1300
private const val ScrubCountMillis = 380
private val ChartHeight = 210.dp
private val BallSize = 22.dp

/** [compact] writes thousands as K, for a scale that reaches 10,000. */
private fun tickText(value: Int, compact: Boolean): String = when {
    !compact || value == 0 -> "%,d".format(value)
    value % 1000 == 0 -> "${value / 1000}K"
    else -> "%.1fK".format(value / 1000.0)
}

@Composable
internal fun RecordThumb(record: SessionRecord, sport: Sport) {
    val colors = MaterialTheme.colorScheme
    if (record.training) {
        val shape = MaterialTheme.shapes.small
        if (coverOf(record.cover).key == null) {
            Box(Modifier.size(ThumbSize).clip(shape).background(colors.coverScene(sport).sky)) {
                CourtCover(sport, Modifier.align(Alignment.BottomCenter).fillMaxWidth().aspectRatio(CoverAspect))
            }
        } else TrainingCoverImage(record.cover, sport, Modifier.size(ThumbSize).clip(shape))
    } else {
        Box(Modifier.size(ThumbSize).background(colors.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.SportsBaseball, null, Modifier.size(22.dp), tint = colors.onSurfaceVariant)
        }
    }
}

private val ThumbSize = 44.dp

@Composable
internal fun BallCount(balls: Int, modifier: Modifier = Modifier, style: TextStyle = NumberStyle.Small) {
    Row(modifier.clearAndSetSemantics { contentDescription = "$balls balls" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End)) {
        Text("%,d".format(balls), style = style, maxLines = 1)
        Image(painterResource(LocalSport.current.ballMark), null, Modifier.size(16.dp))
    }
}

@Composable
internal fun PlayTime(ms: Long, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val time = durationText(ms)
    Row(modifier.clearAndSetSemantics { contentDescription = "$time play time" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End)) {
        Text(time, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
        Icon(Icons.Outlined.Timer, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
    }
}

internal fun timeValue(time: String): AnnotatedString = buildAnnotatedString {
    time.forEach { char ->
        if (char.isLetter()) withStyle(NumberStyle.Suffix) { append(char) } else append(char)
    }
}

@Composable
internal fun HistoryNumber(value: AnnotatedString, style: TextStyle) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val width = measurer.measure(value, style, maxLines = 1).size.width
        val scale = (constraints.maxWidth.toFloat() / width).coerceAtMost(1f)
        Text(value, style = style.copy(fontSize = style.fontSize * scale), maxLines = 1, softWrap = false)
    }
}

internal fun dayHeading(day: LocalDate, today: LocalDate, withMonth: Boolean): String = when (day) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> (if (withMonth) DayMonthHeading else DayHeading).format(day)
}

internal fun startTime(record: SessionRecord): String =
    TimeFormat.format(Instant.ofEpochMilli(record.startedAt).atZone(ZoneId.systemDefault()))

private val MonthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
private val DayFormat = DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault())
private val ShortDay = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
private val ShortDayYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
private val ShortMonth = DateTimeFormatter.ofPattern("MMM", Locale.getDefault())
private val ShortMonthYear = DateTimeFormatter.ofPattern("MMM ''yy", Locale.getDefault())
private val DayHeading = DateTimeFormatter.ofPattern("EEEE d", Locale.getDefault())
private val DayMonthHeading = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())
private val TimeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

private fun previewHistory(): List<SessionRecord> {
    val now = System.currentTimeMillis()
    val hour = 3_600_000L
    val day = 24 * hour
    return listOf(
        SessionRecord("Baseline Cross", now - hour, now - hour + 600_000, 96, 420_000, training = false),
        SessionRecord("Advanced", now - 2 * hour, now - 2 * hour + 3_120_000, 412, 1_680_000, drillsPlayed = 4, drillCount = 7,
            cover = CoverArt.ForehandMan.key),
        SessionRecord("Basics", now - 26 * hour, now - 26 * hour + 2_820_000, 355, 1_560_000, drillsPlayed = 5, drillCount = 5),
        SessionRecord("Advanced", now - 9 * day, now - 9 * day + 3_000_000, 520, 1_900_000, drillsPlayed = 7, drillCount = 7),
        SessionRecord("Basics", now - 23 * day, now - 23 * day + 2_400_000, 300, 1_400_000, drillsPlayed = 5, drillCount = 5))
}

@Preview(showBackground = true, widthDp = 410, heightDp = 860)
@Composable private fun HistoryPreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    History(previewHistory(), Sport.Tennis, notice = null, noticeShown = {}, back = {}, open = {}, remove = {},
        addToTraining = { _, _ -> }, restore = {})
} }

@Preview(showBackground = true, widthDp = 410, heightDp = 600)
@Composable private fun AllTimePreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    AllTime(previewHistory(), LocalDate.now(), Modifier)
} }
