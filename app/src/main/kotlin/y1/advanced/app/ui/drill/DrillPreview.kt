package y1.advanced.app.ui.drill

import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.CustomBagPosition
import y1.advanced.app.data.Drill
import y1.advanced.app.data.DrillState
import y1.advanced.app.data.Preset
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.RunMode
import y1.advanced.app.data.Selection
import y1.advanced.app.data.Step
import y1.advanced.app.data.TargetPreview
import y1.advanced.app.data.cardDrill
import y1.advanced.app.data.cardTargets
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.heading
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.machine.RandomAims
import y1.advanced.app.machine.randomAims
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.buttonFinish
import y1.advanced.app.ui.components.noteScrollbar
import y1.advanced.app.ui.editor.patternPreviewShots
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.random.Random

internal data class PreviewVisit(val stepIndex: Int, val target: TargetPreview, val ball: Int)

/** The shots the 3D preview plays for a drill. */
internal fun drillPreviewShots(drill: Drill, random: Random): List<PreviewShot> {
    drill.shot?.let { return patternPreviewShots(it, drill.placement, drill.customBag) }
    val steps = drill.graph?.let { graph ->
        runCatching { graph.generate(RandomGraph.LoopLength, random) }.getOrElse { return emptyList() }
    } ?: drill.steps
    return buildList {
        steps.forEachIndexed { index, saved ->
            val step = ProgramLevels.supported(saved)
            val flight = ShotGeometry.flight(step, drill.placement, drill.customBag)
            val target = TargetPreview(step.target, step.count)
            repeat(step.count) { ball ->
                add(PreviewShot(flight, step.heading, drill.type.label, visit = PreviewVisit(index, target, ball + 1), spin = step.spin))
            }
        }
    }
}

/** [shots] gives the 3D view its lanes. [next] walks the pattern to choose the ball after the one shown. */
internal class EndlessPreview(val shots: List<PreviewShot>, val next: (Int) -> Int)

internal fun randomShotPreview(shot: BasicShot, bag: BagPosition, customBag: CustomBagPosition? = null,
    random: Random = Random.Default): EndlessPreview {
    val draw = RandomAims(shot.randomAims(), random)
    val first = draw.next()
    val aims = listOf(first) + shot.randomAims().filter { it != first }
    val shots = aims.map { aim ->
        PreviewShot(ShotGeometry.flight(shot.speed, shot.angle, aim, shot.spin, bag, customBag = customBag), aim, shot.runMode.label,
            spin = shot.spin)
    }
    return EndlessPreview(shots) { aims.indexOf(draw.next()) }
}

internal fun endlessPreview(drill: Drill, random: Random = Random.Default): EndlessPreview? {
    drill.shot?.takeIf { it.runMode.random }?.let {
        return randomShotPreview(it, drill.placement, drill.customBag, random)
    }
    val graph = drill.graph ?: return null
    val start = graph.start ?: return null
    val byId = graph.states.associateBy { it.id }
    class Ball(val state: DrillState, val member: Step, val ball: Int, val count: Int)
    val balls = mutableListOf<Ball>()
    val shots = mutableListOf<PreviewShot>()
    (listOf(start) + graph.playableStates.filter { it.id != start.id }).forEach { state ->
        state.members.forEach { member ->
            val step = ProgramLevels.supported(member)
            val flight = ShotGeometry.flight(step, drill.placement, drill.customBag)
            val target = TargetPreview(step.target, step.count)
            repeat(step.count) { ball ->
                balls += Ball(state, member, ball + 1, step.count)
                shots += PreviewShot(flight, step.heading, drill.type.label, visit = PreviewVisit(balls.size - 1, target, ball + 1),
                    spin = step.spin)
            }
        }
    }
    if (shots.isEmpty()) return null
    val firstBall = balls.indices.groupBy { balls[it].state.id to balls[it].member.id }.mapValues { it.value.first() }
    return EndlessPreview(shots) { index ->
        val now = balls[index]
        if (now.ball < now.count) return@EndlessPreview index + 1
        var draw = random.nextInt(100)
        val to = now.state.exits.entries.firstOrNull { (_, chance) -> draw -= chance; draw < 0 }?.key ?: now.state.id
        val state = byId[to] ?: now.state
        firstBall[state.id to state.members.random(random).id] ?: 0
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DrillPreviewButton(drill: Drill, title: String = drill.name.ifBlank { "Untitled drill" }, start: (Long) -> Unit,
    preset: Preset? = null) {
    var open by rememberSaveable(drill.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val fill = colors.surfaceContainerHighest
    // The finish covers the 40 dp circle, not the 48 dp touch area around it.
    FilledIconButton(onClick = { open = true },
        Modifier.size(48.dp).padding(4.dp).buttonFinish(drill.runnable, fill, CircleShape, interactions, grey = true),
        enabled = drill.runnable,
        shape = CircleShape,
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Transparent,
            contentColor = colors.onSurface), interactionSource = interactions) {
        Icon(Icons.Rounded.Visibility, "Preview $title")
    }
    if (open) {
        val dynamic = drill.graph != null
        val endless = remember(drill) { endlessPreview(drill) }
        val shots = remember(drill, preset, endless) { endless?.shots ?: cardPreviewShots(drill, preset, Random.Default) }
        val targets = remember(drill, shots, dynamic) {
            if (dynamic) cardTargets(drill) else shots.mapNotNull { it.visit?.takeIf { visit -> visit.ball == 1 }?.target }
        }
        ModalBottomSheet(onDismissRequest = { open = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            dragHandle = null,
            containerColor = MaterialTheme.colorScheme.surface) {
            val height = (LocalConfiguration.current.screenHeightDp.dp * .5f).coerceAtLeast(336.dp)
            Column(Modifier.fillMaxWidth().height(height)) {
                Box(Modifier.align(Alignment.CenterHorizontally)) { BottomSheetDefaults.DragHandle() }
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (shots.isEmpty()) {
                    Box(Modifier.weight(1f).padding(horizontal = 20.dp)) { Text("No shots to preview") }
                } else {
                    PresetFlightCourt(shots, drill.placement, Modifier.weight(1f), customBag = drill.customBag,
                        next = endless?.next, noteDrill = drill, header = { active ->
                        active.visit?.let { PreviewTargets(targets, it, dynamic = dynamic) }
                    })
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Back", { open = false }, Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.size(20.dp))
                    }
                    Box(Modifier.weight(1f)) {
                        PrimaryButton("Start", { open = false; start(Random.nextLong()) }, enabled = shots.isNotEmpty()) {
                            Icon(Icons.Rounded.PlayArrow, null)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Session card popup: shows the drill's note (if any) above a 3D court with the bag position and animated shots,
 * plus the exact bag placement details below.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionDrillSheet(selection: Selection, close: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val source = remember(selection.drill, selection.preset) { selection.drill ?: selection.preset?.cardDrill() }
    val endless = remember(source) { source?.let { endlessPreview(it) } }
    val shots = remember(source, selection.preset, endless) {
        endless?.shots ?: source?.let { cardPreviewShots(it, selection.preset, Random.Default) }.orEmpty()
    }
    val note = selection.drill?.note?.takeIf { it.isNotBlank() }
    ModalBottomSheet(onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = null, containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally)) { BottomSheetDefaults.DragHandle() }
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(selection.name, Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                IconButton(close) { Icon(Icons.Rounded.Close, "Close") }
            }
            if (note != null) {
                val scroll = rememberScrollState()
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 14.dp)
                    .height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight()
                        .background(colors.primary.copy(alpha = .55f), CircleShape))
                    Spacer(Modifier.width(12.dp))
                    Text(note,
                        Modifier.weight(1f).heightIn(max = 112.dp)
                            .noteScrollbar(scroll).verticalScroll(scroll)
                            .padding(vertical = 2.dp),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            val courtShape = MaterialTheme.shapes.medium
            if (shots.isEmpty()) {
                CustomBagPreviewCourt(selection.placement, selection.customBag,
                    Modifier.padding(horizontal = 16.dp).clip(courtShape))
            } else {
                PresetFlightCourt(shots, selection.placement, Modifier.padding(horizontal = 16.dp),
                    customBag = selection.customBag, next = endless?.next, shape = courtShape)
            }
            BagSetupStats(selection.placement, selection.customBag)
        }
    }
}

@Composable
private fun PreviewTargets(targets: List<TargetPreview>, active: PreviewVisit, dynamic: Boolean) {
    val colors = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    val activeIndex = if (dynamic) targets.indexOfFirst { it.target == active.target.target } else active.stepIndex
    LaunchedEffect(activeIndex) {
        if (activeIndex !in targets.indices) return@LaunchedEffect
        val layout = list.layoutInfo
        val item = layout.visibleItemsInfo.find { it.index == activeIndex }
        if (item == null || item.offset < layout.viewportStartOffset || item.offset + item.size > layout.viewportEndOffset) {
            list.animateScrollToItem(activeIndex)
        }
    }
    val itemPill: @Composable (Int, TargetPreview) -> Unit = { index, target ->
        val playing = index == activeIndex
        val ball = if (playing && (!dynamic || active.target.count == target.count)) active.ball else 0
        Box(Modifier.clearAndSetSemantics {
            contentDescription = if (dynamic) "Target ${target.target}" else "Step ${index + 1} of ${targets.size}, target ${target.target}"
            if (playing) stateDescription = if (ball > 0 && target.count > 1) "Playing, ball $ball of ${target.count}" else "Playing"
            else if (target.count > 1) stateDescription = "${target.count} balls"
        }.then(if (playing) Modifier.border(2.dp, colors.primary, CircleShape) else Modifier).padding(2.dp)) {
            TargetPreviewChip(target, ball = ball)
        }
    }
    if (dynamic) {
        Row(Modifier.padding(horizontal = 20.dp).padding(bottom = 12.dp)
            .padding(start = 7.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Shuffle, "Dynamic, in random order", Modifier.size(24.dp), tint = colors.secondary)
            Spacer(Modifier.width(6.dp))
            LazyRow(Modifier.weight(1f, fill = false), state = list,
                horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                itemsIndexed(targets) { index, target -> itemPill(index, target) }
            }
        }
    } else {
        LazyRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp), state = list,
            horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(targets) { index, target ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (index > 0) TrailArrow()
                    itemPill(index, target)
                }
            }
        }
    }
}
