package y1.advanced.app.ui.settings

import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.LibraryBackup
import y1.advanced.app.data.backupFileName
import y1.advanced.app.data.decodeBackup
import y1.advanced.app.data.encodeBackup
import y1.advanced.app.ui.calibration.TrajectoryCalibration
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.headerBand
import y1.advanced.app.ui.components.showBriefSnackbar
import y1.advanced.app.ui.theme.AdvancedTheme
import android.content.pm.ApplicationInfo
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SportsTennis
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The settings list. */
@Composable
fun Settings(store: AdvancedStore, connectedMachine: String? = null, onCalibrate: () -> Unit = {}, onRecorder: () -> Unit = {},
    onFeedTiming: () -> Unit = {}, onTags: () -> Unit = {}, onAbout: () -> Unit = {}, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val activeCalibration = store.calibrationFor(connectedMachine)
    var showExportSheet by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<LibraryBackup?>(null) }
    var pendingImport by remember { mutableStateOf<LibraryBackup?>(null) }

    val createBackupFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val backup = pendingExport
        pendingExport = null
        if (uri == null || backup == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(encodeBackup(backup).toByteArray(Charsets.UTF_8))
                    } ?: error("Could not open file.")
                }
            }
            val message = if (saved.isSuccess) "Exported ${backupCountText(backup.trainings.size, backup.drills.size)}"
                else "Couldn't save backup file"
            snackbar.showBriefSnackbar(message, millis = 2600L)
        }
    }

    val openBackupFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("Could not open file.")
                    decodeBackup(raw).getOrThrow()
                }
            }
            parsed.onSuccess { pendingImport = it }
                .onFailure { snackbar.showBriefSnackbar(it.message ?: "Couldn't read backup file", millis = 2600L) }
        }
    }

    val calibrationStatus = when {
        activeCalibration != null && activeCalibration.machineId != "default" -> "Calibrated · ${activeCalibration.machineId}"
        activeCalibration != null -> "Calibrated"
        connectedMachine != null -> "$connectedMachine · Default"
        else -> "Default estimates"
    }
    val hasExportable = store.trainings.isNotEmpty() || store.drills.isNotEmpty()
    val librarySummary = if (hasExportable) backupCountText(store.trainings.size, store.drills.size) else "None"
    val tagSummary = store.allTags.size.toString()

    SettingsContent(
        sportLabel = store.sport.label,
        warning = store.warning,
        onWarningChange = store::setWarningEnabled,
        inlineDrillPreview = store.inlineDrillPreview,
        onInlineDrillPreviewChange = store::setInlineDrillPreviewEnabled,
        calibrationStatus = calibrationStatus,
        canResetCalibration = activeCalibration != null,
        onResetCalibration = { store.clearCalibration(connectedMachine ?: "default") },
        onCalibrate = onCalibrate,
        librarySummary = librarySummary,
        canExport = hasExportable,
        onExport = { showExportSheet = true },
        onImport = { openBackupFile.launch(arrayOf("application/json", "text/plain", "*/*")) },
        developer = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
        onRecorder = onRecorder,
        onFeedTiming = onFeedTiming,
        sampleSessions = store.sampleHistory != null,
        onSampleSessionsChange = store::showSampleHistory,
        tagSummary = tagSummary,
        onTags = onTags,
        onAbout = onAbout,
        snackbar = snackbar,
        back = back
    )

    if (showExportSheet) {
        BackupSelectionSheet(
            title = "Export",
            actionVerb = "Export",
            actionIcon = Icons.Rounded.FileUpload,
            sport = store.sport,
            trainings = store.trainings,
            drills = store.drills,
            dismiss = { showExportSheet = false }
        ) { trainingIds, drillIds ->
            showExportSheet = false
            pendingExport = store.exportBackup(trainingIds, drillIds)
            createBackupFile.launch(backupFileName(store.sport))
        }
    }

    pendingImport?.let { backup ->
        BackupSelectionSheet(
            title = "Import",
            actionVerb = "Import",
            actionIcon = Icons.Rounded.FileDownload,
            sport = backup.sport,
            trainings = backup.trainings,
            drills = backup.drills,
            dismiss = { pendingImport = null }
        ) { trainingIds, drillIds ->
            pendingImport = null
            val result = store.importBackup(backup, trainingIds, drillIds)
            val added = backupCountText(result.trainingsAdded, result.drillsAdded)
            val message = when {
                added.isEmpty() -> "Already up to date"
                result.sport != store.sport -> "Imported $added to ${result.sport.label}"
                else -> "Imported $added"
            }
            scope.launch { snackbar.showBriefSnackbar(message, millis = 2600L) }
        }
    }
}

@Composable
private fun SettingsContent(
    sportLabel: String,
    warning: Boolean,
    onWarningChange: (Boolean) -> Unit,
    inlineDrillPreview: Boolean,
    onInlineDrillPreviewChange: (Boolean) -> Unit,
    calibrationStatus: String,
    canResetCalibration: Boolean,
    onResetCalibration: () -> Unit,
    onCalibrate: () -> Unit,
    librarySummary: String,
    canExport: Boolean,
    onExport: () -> Unit,
    onImport: () -> Unit,
    developer: Boolean,
    onRecorder: () -> Unit,
    onFeedTiming: () -> Unit,
    sampleSessions: Boolean,
    onSampleSessionsChange: (Boolean) -> Unit,
    tagSummary: String,
    onTags: () -> Unit,
    onAbout: () -> Unit,
    snackbar: SnackbarHostState,
    back: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    var confirmReset by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PageTitle("Settings", back, modifier = Modifier.headerBand(scroll.canScrollBackward))
            Column(Modifier.weight(1f).verticalScroll(scroll).padding(bottom = 24.dp)) {
                SettingsGroup("Training") {
                    SettingsSwitchRow("Training warning", warning, onWarningChange)
                    SettingsDivider(start = 20.dp)
                    SettingsSwitchRow("Inline drill preview", inlineDrillPreview, onInlineDrillPreviewChange)
                }
                SettingsGroup("Machine") {
                    SettingsRow(Icons.Rounded.MyLocation, colors.primary, TrajectoryCalibration.title, onCalibrate,
                        detail = calibrationStatus) {
                        if (canResetCalibration) {
                            IconButton({ confirmReset = true }) {
                                Icon(Icons.Rounded.RestartAlt, "Reset calibration", tint = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
                SettingsGroup("Library · $sportLabel") {
                    SettingsRow(Icons.Rounded.FileUpload, colors.onSurfaceVariant, "Export", onExport, value = librarySummary,
                        enabled = canExport)
                    SettingsDivider()
                    SettingsRow(Icons.Rounded.FileDownload, colors.onSurfaceVariant, "Import", onImport)
                    SettingsDivider()
                    SettingsRow(Icons.Outlined.Sell, colors.secondary, "Tags", onTags, value = tagSummary)
                }
                SettingsGroup("About") {
                    SettingsRow(Icons.Outlined.Info, colors.onSurfaceVariant, "About Y1 Advanced", onAbout)
                }
                if (developer) SettingsGroup("Developer") {
                    SettingsRow(Icons.Rounded.SportsTennis, colors.onSurfaceVariant, "Shot recorder", onRecorder)
                    SettingsDivider()
                    SettingsRow(Icons.Rounded.Timer, colors.onSurfaceVariant, "Feed timing", onFeedTiming)
                    SettingsDivider(start = 20.dp)
                    SettingsSwitchRow("Sample sessions", sampleSessions, onSampleSessionsChange)
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset trajectory calibration?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    onResetCalibration()
                }) { Text("Reset") }
            },
            dismissButton = { DialogDismissButton("Cancel") { confirmReset = false } }
        )
    }
}

@Composable
internal fun SettingsGroup(title: String, rows: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(title, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        HorizontalDivider(color = colors.outlineVariant)
        rows()
        HorizontalDivider(color = colors.outlineVariant)
    }
}

@Composable
private fun SettingsDivider(start: Dp = RowTextStart) {
    HorizontalDivider(Modifier.padding(start = start), color = MaterialTheme.colorScheme.outlineVariant)
}

private val RowTextStart = 60.dp

@Composable
private fun SettingsSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
        .padding(start = 20.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
internal fun SettingsRow(icon: ImageVector, tint: Color, title: String, onClick: () -> Unit, detail: String? = null,
    value: String? = null, enabled: Boolean = true, trailing: @Composable RowScope.() -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .alpha(if (enabled) 1f else .38f).padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, null, Modifier.size(24.dp), tint = tint)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            detail?.let { Caption(it) }
        }
        value?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1) }
        trailing()
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
    }
}

@Preview(showBackground = true, widthDp = 410, heightDp = 860)
@Composable
private fun SettingsPreview() = AdvancedTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        SettingsContent(
            sportLabel = "Tennis",
            warning = true, onWarningChange = {},
            inlineDrillPreview = true, onInlineDrillPreviewChange = {},
            calibrationStatus = "Default estimates",
            canResetCalibration = false, onResetCalibration = {}, onCalibrate = {},
            librarySummary = "2 trainings and 7 drills",
            canExport = true, onExport = {}, onImport = {},
            developer = true, onRecorder = {}, onFeedTiming = {}, sampleSessions = false, onSampleSessionsChange = {}, tagSummary = "12", onTags = {}, onAbout = {},
            snackbar = remember { SnackbarHostState() }, back = {}
        )
    }
}
