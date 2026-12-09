package y1.advanced.app.ui.editor

import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.CustomBagPosition
import y1.advanced.app.data.DrillState
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.Step
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.heading
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.GreyButton
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.drill.BagPositionButton
import y1.advanced.app.ui.drill.FlightCourt
import y1.advanced.app.ui.drill.LiveTargetBadge
import y1.advanced.app.ui.drill.ShotActionRow
import y1.advanced.app.ui.drill.ShotParameters
import y1.advanced.app.ui.theme.NumberStyle
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private const val ChanceIncrement = 5

/** The shot editor of a dynamic drill: shot settings and connections. */
@Composable
internal fun RandomShotDialog(graph: RandomGraph, source: DrillState, step: Step,
    bag: BagPosition, customBag: CustomBagPosition? = null,
    onBag: ((BagPosition, CustomBagPosition?) -> Unit)? = null,
    selectMember: (Step) -> Unit, update: (RandomGraph) -> Unit, remove: () -> Unit,
    copyShot: (DrillState, Step) -> Unit,
    onTestShot: (Step) -> Unit = {}, active: Boolean = true, showConnections: Boolean = false, close: (RandomGraph) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val supported = ProgramLevels.supported(step)
    val grouped = source.members.size > 1
    val starting = source.id == graph.start?.id
    val title = listOf(if (grouped) "Edit Group" else "Edit Shot", graph.badge(source)).filter { it.isNotEmpty() }.joinToString(" ")
    // Keep group target names steady while the slider moves, and update them once it settles.
    val activeSliders = remember(source.id) { mutableStateMapOf<String, Boolean>() }
    val sliding = activeSliders.values.any { it }
    val settledSource = remember(source.id) { object { var value = source } }
    val settledTitle = remember(source.id) { object { var value = title } }
    if (!sliding || settledSource.value.members.size != source.members.size) {
        settledSource.value = source
        settledTitle.value = title
    }
    val chipSource = settledSource.value
    val shownTitle = settledTitle.value
    var connections by rememberSaveable(source.id) { mutableStateOf(showConnections) }
    var chances by rememberSaveable(source.id) { mutableStateOf(LinkedHashMap(source.exits)) }
    var showTotalError by rememberSaveable(source.id) { mutableStateOf(false) }
    val total = chances.values.sum()
    fun finish(copy: Boolean = false) {
        val validated = source.withChances(chances)
        if (validated == null) {
            showTotalError = true
            return
        }
        val next = if (!connections && supported != step) validated.copy(
            members = validated.members.map { if (it.id == step.id) ShotGeometry.follow(supported, bag, customBag) else it }
        ) else validated
        if (copy) copyShot(next, next.members.first { it.id == step.id })
        else close(if (next == source) graph else graph.replace(next))
    }
    fun changeShot(next: Step) = update(graph.replace(source.copy(members = source.members.map {
        if (it.id == next.id) ShotGeometry.follow(next, bag, customBag) else it
    })))
    androidx.activity.compose.BackHandler(enabled = active, onBack = { close(graph) })
    Surface(Modifier.fillMaxSize(), color = colors.surface) {
        Column(Modifier.wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 580.dp).fillMaxSize()) {
            PageTitle(shownTitle, { close(graph) }, titleBadge = {
                if (grouped) Icon(Icons.Rounded.Workspaces, null, tint = colors.secondary) else LiveTargetBadge(step.target)
            }) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StartShotButton(starting) { update(graph.copy(startId = source.id)) }
                    onBag?.let { BagPositionButton(bag, it, customBag = customBag) }
                }
            }
            val tabIndex = if (connections) 1 else 0
            TabRow(selectedTabIndex = tabIndex, containerColor = colors.surface, contentColor = colors.secondary,
                indicator = { positions -> TabRowDefaults.SecondaryIndicator(
                    Modifier.tabIndicatorOffset(positions[tabIndex]), color = colors.secondary)
                }) {
                Tab(!connections, {
                    if (total == 100) connections = false else showTotalError = true
                }, text = { Text("Shot settings") }, unselectedContentColor = colors.onSurfaceVariant)
                Tab(connections, { connections = true }, text = { Text("Connections") }, unselectedContentColor = colors.onSurfaceVariant)
            }
            if (!connections) {
                FlightCourt(supported.speed, supported.angle, supported.heading, supported.spin, bag, customBag = customBag)
                // A slim row leaves room for Feed.
                if (grouped) CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        chipSource.members.forEach { member ->
                            val chosen = member.id == step.id
                            FilterChip(chosen, {
                                source.members.firstOrNull { it.id == member.id }?.let(selectMember)
                            },
                                label = { Text("Target ${chipSource.memberNumber(member)}") },
                                leadingIcon = if (chosen) ({ Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }) else null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.secondaryContainer,
                                    selectedLabelColor = colors.onSecondaryContainer,
                                    selectedLeadingIconColor = colors.secondary),
                                border = FilterChipDefaults.filterChipBorder(enabled = true, selected = chosen,
                                    borderColor = colors.outlineVariant, selectedBorderColor = colors.secondary,
                                    selectedBorderWidth = 2.dp))
                        }
                    }
                }
                if (grouped) HorizontalDivider(color = colors.outlineVariant)
            }
            key(connections) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp)) {
                    if (connections) {
                        ConnectionChances(graph, source, chances, set = { id, percent ->
                            chances = LinkedHashMap(chances).apply { put(id, percent) }
                        }, unlink = { id ->
                            chances = LinkedHashMap(chances).apply {
                                remove(id)
                                if (keys.none { it != source.id }) put(source.id, 100)
                            }
                        })
                    } else {
                        key(step.id) {
                            ShotParameters(step, { changeShot(it) }) { slider, isSliding ->
                                activeSliders[slider] = isSliding
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            if (connections) Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Total", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text("$total%", style = NumberStyle.Medium)
            }
            if (connections) Box(Modifier.fillMaxWidth().padding(12.dp)) {
                PrimaryButton("Done", { finish() }) { Icon(Icons.Rounded.Check, null) }
            } else ShotActionRow("Remove shot", remove, "Copy shot", { finish(copy = true) },
                test = { onTestShot(supported) }, done = { finish() })
        }
    }
    if (showTotalError) AlertDialog(onDismissRequest = { showTotalError = false },
        title = { Text("Percentages must total 100%") },
        text = { Text("The current total is $total%.") },
        confirmButton = { TextButton({ showTotalError = false }) { Text("Edit percentages") } })
}

@Composable
private fun StartShotButton(starting: Boolean, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    // Only the flag shows. The dynamic drill guide says what it means.
    if (starting) {
        Surface(
            modifier = Modifier.size(40.dp).semantics(mergeDescendants = true) {
                contentDescription = "Starting shot"
                stateDescription = "Active"
            },
            shape = shape,
            color = colors.secondaryContainer,
            contentColor = colors.secondary,
            border = BorderStroke(1.5.dp, colors.secondary)
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Flag, null, Modifier.size(20.dp)) }
        }
    } else {
        GreyButton(onSelect, Modifier.size(40.dp).semantics {
            contentDescription = "Set as starting shot"
            stateDescription = "Not starting shot"
        }, shape = shape, contentPadding = PaddingValues(0.dp)) {
            Icon(Icons.Outlined.Flag, null, Modifier.size(20.dp), tint = colors.onSurface)
        }
    }
}

@Composable
private fun ConnectionChances(graph: RandomGraph, source: DrillState, chances: Map<String, Int>,
    set: (String, Int) -> Unit, unlink: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val destinations = listOf(source) + graph.states.filter { it.id != source.id && it.id in chances }
    for (dest in destinations) key(dest.id) {
        val repeat = dest.id == source.id
        val name = if (repeat) "Repeat" else graph.shotName(dest)
        val percent = chances[dest.id] ?: 0
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (repeat) Icons.Rounded.Replay else Icons.AutoMirrored.Rounded.ArrowForward, null,
                Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            Text(name, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.titleMedium)
            Text("$percent%", style = NumberStyle.Medium)
            if (!repeat) IconButton({ unlink(dest.id) }) {
                Icon(Icons.Rounded.LinkOff, "Disconnect $name")
            }
        }
        Slider(percent.toFloat(), { set(dest.id, (it / ChanceIncrement).roundToInt() * ChanceIncrement) },
            Modifier.fillMaxWidth().semantics { contentDescription = "Chance for $name" },
            valueRange = 0f..100f, steps = 100 / ChanceIncrement - 1,
            colors = SliderDefaults.colors(thumbColor = colors.secondary,
                activeTrackColor = colors.secondary, inactiveTrackColor = colors.surfaceContainerHighest,
                activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent))
        HorizontalDivider(color = colors.outlineVariant)
    }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        Caption("Long-press a node on the board and drag to another node to connect.")
    }
}
