package y1.advanced.app.ui.settings

import y1.advanced.app.data.Drill
import y1.advanced.app.data.DrillType
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Training
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.library.drillTypeIcon
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal fun backupCountText(trainings: Int, drills: Int): String = buildList {
    if (trainings > 0) add(if (trainings == 1) "1 training" else "$trainings trainings")
    if (drills > 0) add(if (drills == 1) "1 drill" else "$drills drills")
}.joinToString(" and ")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupSelectionSheet(
    title: String,
    actionVerb: String,
    actionIcon: ImageVector,
    sport: Sport,
    trainings: List<Training>,
    drills: List<Drill>,
    dismiss: () -> Unit,
    confirm: (trainingIds: Set<String>, drillIds: Set<String>) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var selectedTrainings by remember(trainings) { mutableStateOf(trainings.map { it.id }.toSet()) }
    var selectedDrills by remember(drills) { mutableStateOf(drills.map { it.id }.toSet()) }
    val allSelected = selectedTrainings.size == trainings.size && selectedDrills.size == drills.size
    val totalSelected = selectedTrainings.size + selectedDrills.size

    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                    Caption(sport.label)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().toggleable(allSelected, role = Role.Checkbox) { checked ->
                selectedTrainings = if (checked) trainings.map { it.id }.toSet() else emptySet()
                selectedDrills = if (checked) drills.map { it.id }.toSet() else emptySet()
            }.heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(allSelected, null, colors = CheckboxDefaults.colors(checkedColor = colors.secondary,
                    checkmarkColor = colors.onSecondary))
                Spacer(Modifier.width(12.dp))
                Text("Select all", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Caption(backupCountText(trainings.size, drills.size))
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(vertical = 6.dp)) {
                if (trainings.isNotEmpty()) {
                    item(key = "header-trainings") { BackupSectionHeading("Trainings") }
                    trainings.forEach { training ->
                        item(key = "t-${training.id}") {
                            val checked = training.id in selectedTrainings
                            val count = training.entries.size
                            BackupPickRow(
                                name = training.name.ifBlank { "Untitled training" },
                                details = if (count == 1) "1 drill" else "$count drills",
                                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                checked = checked
                            ) {
                                selectedTrainings = if (checked) selectedTrainings - training.id else selectedTrainings + training.id
                            }
                        }
                    }
                }
                if (drills.isNotEmpty()) {
                    item(key = "header-drills") { BackupSectionHeading("Drills") }
                    drills.forEach { drill ->
                        item(key = "d-${drill.id}") {
                            val checked = drill.id in selectedDrills
                            val details = listOfNotNull(
                                if (drill.type == DrillType.Custom) "Quick shot" else drill.type.label,
                                drill.placementLabel
                            ).joinToString(" · ")
                            BackupPickRow(
                                name = drill.name.ifBlank { "Untitled drill" },
                                details = details,
                                icon = drillTypeIcon(drill.type),
                                checked = checked
                            ) {
                                selectedDrills = if (checked) selectedDrills - drill.id else selectedDrills + drill.id
                            }
                        }
                    }
                }
            }
            Box(Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 18.dp)) {
                val buttonLabel = when {
                    totalSelected == 0 -> actionVerb
                    allSelected -> "$actionVerb all"
                    else -> "$actionVerb ${backupCountText(selectedTrainings.size, selectedDrills.size)}"
                }
                PrimaryButton(buttonLabel, { confirm(selectedTrainings, selectedDrills) }, enabled = totalSelected > 0) {
                    Icon(actionIcon, null)
                }
            }
        }
    }
}

@Composable
private fun BackupSectionHeading(title: String) {
    Text(title, Modifier.padding(start = 24.dp, end = 24.dp, top = 10.dp, bottom = 2.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun BackupPickRow(name: String, details: String, icon: ImageVector, checked: Boolean, toggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = { toggle() })
        .heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, null, colors = CheckboxDefaults.colors(checkedColor = colors.secondary,
            checkmarkColor = colors.onSecondary))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(icon, null, Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                Caption(details)
            }
        }
    }
}
