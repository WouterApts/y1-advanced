package y1.advanced.app.ui.session

import y1.advanced.app.data.Drill
import y1.advanced.app.data.Step
import y1.advanced.app.data.TagLibrary
import y1.advanced.app.navigation.screenJson
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.components.SaveDrillDialog
import y1.advanced.app.ui.components.SecondaryButton
import y1.advanced.app.ui.components.SlideUpDialog
import y1.advanced.app.ui.drill.LiveTargetBadge
import y1.advanced.app.ui.drill.ShotEditor
import y1.advanced.app.ui.theme.AdvancedTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

private val stepSaver = Saver<Step, String>(
    save = { screenJson.encodeToString(Step.serializer(), it) },
    restore = { screenJson.decodeFromString<Step>(it) }
)

@Composable
internal fun QuickEdit(drill: Drill, index: Int, onClosed: () -> Unit, done: (Step) -> Unit) {
    val original = drill.steps[index]
    var step by rememberSaveable(original.id, stateSaver = stepSaver) { mutableStateOf(original) }
    var closing by rememberSaveable { mutableStateOf(false) }
    val cancel = { closing = true }
    // Let the target's press register while the editor measures off screen.
    SlideUpDialog(cancel, enterDelayMillis = 90, closing = closing, onClosed = onClosed) {
        ShotEditor(step, drill.placement, drill.customBag, change = { if (!closing) step = it }, header = {
            Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quick Edit Shot ${index + 1}", Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall)
                LiveTargetBadge(step.target)
            }
        }) {
            Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Cancel", cancel, Modifier.weight(1f), minHeight = 56.dp)
                Box(Modifier.weight(1f)) {
                    PrimaryButton("Done", {
                        if (!closing) {
                            closing = true
                            done(step)
                        }
                    }, minHeight = 56.dp)
                }
            }
        }
    }
}

@Composable
internal fun SaveSessionChanges(drill: Drill, canOverwrite: Boolean, suggested: String, taken: (String) -> Boolean,
    tagLibrary: TagLibrary, cancel: () -> Unit, discard: () -> Unit, save: (Drill) -> Unit) {
    var naming by rememberSaveable { mutableStateOf(false) }
    if (naming) {
        SaveDrillDialog(drill, suggested, taken, tagLibrary = tagLibrary, title = "Save as new drill",
            close = { naming = false }, save = { save(it.duplicate(it.name)) })
        return
    }
    Dialog(onDismissRequest = cancel) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
                Text("Save changes?", Modifier.padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 2.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall)
                Text(drill.name, Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                SaveChoice("Save as new drill", Icons.Rounded.ContentCopy) { naming = true }
                if (canOverwrite) SaveChoice("Overwrite drill", Icons.Rounded.Save) { save(drill) }
                SaveChoice("Discard", AdvancedIcons.Trash, destructive = true, action = discard)
                Box(Modifier.align(Alignment.End).padding(end = 16.dp, top = 8.dp)) {
                    DialogDismissButton("Cancel", cancel)
                }
            }
        }
    }
}

@Composable
private fun SaveChoice(label: String, icon: ImageVector, destructive: Boolean = false, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = action)
        .padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, null, tint = if (destructive) colors.primary else colors.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.titleMedium, color = if (destructive) colors.primary else colors.onSurface)
    }
}

@Preview(widthDp = 410, heightDp = 860, showBackground = true)
@Composable
private fun QuickEditPreview() = AdvancedTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        QuickEdit(remember { Drill("Cross-court", steps = listOf(Step(1), Step(3))) }, 1, {}, {})
    }
}
