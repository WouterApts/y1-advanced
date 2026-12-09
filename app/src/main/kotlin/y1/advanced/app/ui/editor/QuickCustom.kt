package y1.advanced.app.ui.editor

import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.CUSTOM_ID
import y1.advanced.app.data.CustomBagPosition
import y1.advanced.app.data.Drill
import y1.advanced.app.data.RunMode
import y1.advanced.app.data.TagLibrary
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.machine.randomAims
import y1.advanced.app.ui.components.DrillNameDialog
import y1.advanced.app.ui.components.MenuValueButton
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.components.SaveDrillDialog
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.UnsavedChangesDialog
import y1.advanced.app.ui.drill.BagPositionButton
import y1.advanced.app.ui.drill.FlightCourt
import y1.advanced.app.ui.drill.LevelSlider
import y1.advanced.app.ui.drill.PresetFlightCourt
import y1.advanced.app.ui.drill.PreviewShot
import y1.advanced.app.ui.drill.randomShotPreview
import y1.advanced.app.ui.theme.AdvancedTheme
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*

/**
 * Quick Shot: one repeating shot or a pattern. [saved] is false for the Quick Shot on Home and true for a saved drill.
 */
@Composable
fun CustomShot(drill: Drill, saved: Boolean, change: (Drill) -> Unit, back: () -> Unit, start: () -> Unit,
    suggestedName: String, nameTaken: (String) -> Boolean, tagLibrary: TagLibrary = TagLibrary.None,
    hasChanges: Boolean = false, onSave: (Drill) -> Unit = {},
    sectionLabel: String = "Quick Shot", showStart: Boolean = !saved,
    save: (String, List<String>) -> Unit) {
    val shot = drill.shot ?: BasicShot()
    fun update(next: BasicShot) = change(drill.copy(shot = next))
    val moveBag: (BagPosition) -> Unit = { change(drill.copy(bagPosition = it, customBag = null)) }
    val selectBag: (BagPosition, CustomBagPosition?) -> Unit = { b, c -> change(drill.copy(bagPosition = b, customBag = c)) }
    var naming by rememberSaveable(drill.id) { mutableStateOf(false) }
    var leaving by rememberSaveable(drill.id) { mutableStateOf(false) }
    var renaming by rememberSaveable(drill.id) { mutableStateOf(false) }
    val leave: () -> Unit = { if (saved && hasChanges) leaving = true else back() }
    BackHandler(enabled = saved && hasChanges, onBack = leave)
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        PageTitle(if (saved) drill.name else "Quick Shot", leave, section = if (saved) sectionLabel else null,
            onTitleClick = if (saved) ({ renaming = true }) else null) {
            BagPositionButton(drill.placement, selectBag, customBag = drill.customBag)
        }
        HorizontalDivider(color = colors.outlineVariant)
        if (shot.runMode == RunMode.NORMAL) {
            FlightCourt(shot.speed, shot.angle, shot.aim, shot.spin, drill.placement, customBag = drill.customBag, moveBag = moveBag)
        } else {
            val endless = remember(shot.speed, shot.angle, shot.spin, shot.runMode, shot.width, drill.placement, drill.customBag) {
                if (shot.runMode.random) randomShotPreview(shot, drill.placement, drill.customBag) else null
            }
            val previewShots = remember(shot.speed, shot.angle, shot.spin, shot.runMode, shot.width, drill.placement,
                drill.customBag, endless) { endless?.shots ?: patternPreviewShots(shot, drill.placement, drill.customBag) }
            PresetFlightCourt(previewShots, drill.placement, customBag = drill.customBag, compactHeight = true,
                next = endless?.next)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().background(colors.surface).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)) {
                LevelSlider("Speed", shot.speed, ProgramLevels.speed) { update(shot.copy(speed = it)) }
                if (shot.runMode == RunMode.NORMAL) LevelSlider("Aim", shot.aim, ProgramLevels.aim, "°") { update(shot.copy(aim = it)) }
                if (shot.runMode.symmetric) LevelSlider("Aim", shot.width, RunMode.widths, "°") { update(shot.copy(spread = it)) }
                LevelSlider("Angle", shot.angle, ProgramLevels.angle, "°") { update(shot.copy(angle = it)) }
                LevelSlider("Spin", shot.spin, ProgramLevels.spin) { update(shot.copy(spin = it)) }
                SectionDivider()
                LevelSlider("Feed", shot.feed, ProgramLevels.feed) { update(shot.copy(feed = it)) }
                SectionDivider()
                var choosingPattern by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Pattern", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Box {
                        MenuValueButton({ choosingPattern = true }) {
                            Text(shot.runMode.label)
                            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(choosingPattern, { choosingPattern = false }) {
                            RunMode.selectable.forEach { mode ->
                                DropdownMenuItem(text = { Text(mode.label) }, onClick = {
                                    choosingPattern = false
                                    update(shot.withMode(mode))
                                }, trailingIcon = {
                                    if (mode == shot.runMode) Icon(Icons.Rounded.Check, contentDescription = "Selected")
                                })
                            }
                        }
                    }
                }
                if (shot.runMode != RunMode.NORMAL || shot.recoveryCheck) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .toggleable(shot.recoveryCheck, role = Role.Switch,
                            onValueChange = { update(shot.copy(recoveryCheck = it)) }),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Recovery Check", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Switch(checked = shot.recoveryCheck, onCheckedChange = null)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp)
                .background(Brush.verticalGradient(listOf(colors.surface.copy(alpha = 0f), colors.background))))
        }
        if (showStart) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Save drill", { naming = true }, Modifier.weight(1f)) {
                    Icon(Icons.Rounded.BookmarkAdd, null, Modifier.size(20.dp))
                }
                Box(Modifier.weight(1f)) { PrimaryButton("Start", start) { Icon(Icons.Rounded.PlayArrow, null) } }
            }
        } else {
            Box(Modifier.padding(16.dp)) {
                PrimaryButton("Save drill", { naming = true }) { Icon(Icons.Rounded.BookmarkAdd, null) }
            }
        }
    }
    if (naming) {
        SaveDrillDialog(drill, if (saved) drill.name else suggestedName, nameTaken,
            tagLibrary = tagLibrary, close = { naming = false }) { chosen ->
            naming = false
            if (saved) onSave(chosen) else save(chosen.name, chosen.tags)
        }
    }
    if (renaming) {
        DrillNameDialog(drill.name, nameTaken, close = { renaming = false }) { name ->
            renaming = false
            change(drill.copy(name = name))
        }
    }
    if (leaving) {
        UnsavedChangesDialog(true,
            onSave = { leaving = false; onSave(drill) },
            onDiscard = { leaving = false; back() },
            onDismiss = { leaving = false })
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

internal fun patternPreviewShots(shot: BasicShot, bag: BagPosition, customBag: CustomBagPosition? = null): List<PreviewShot> {
    fun arc(aim: Float, label: String? = null) =
        PreviewShot(ShotGeometry.flight(shot.speed, shot.angle, aim, shot.spin, bag, customBag = customBag), aim, label)
    return when (shot.runMode) {
        RunMode.TWO_LINE -> listOf(arc(-shot.width, "Left"), arc(shot.width, "Right"))
        RunMode.SWEEP -> listOf(-10f, -5f, 0f, 5f, 10f, 5f, 0f, -5f).map { arc(it) }
        // Random patterns play without end through [randomShotPreview]. These are their lanes.
        RunMode.TWO_LINE_RANDOM -> listOf(arc(-shot.width, "Left"), arc(shot.width, "Right"))
        RunMode.OSCILLATE -> shot.randomAims().map { arc(it) }
        else -> listOf(arc(shot.aim))
    }
}

@Preview(widthDp = 410, heightDp = 860, showBackground = true)
@Composable private fun CustomShotPreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    CustomShot(Drill("Quick shot", CUSTOM_ID, shot = BasicShot(runMode = RunMode.TWO_LINE)), false, {}, {}, {}, "Quick shot", { false }) { _, _ -> }
} }
