package y1.advanced.app.ui.settings

import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BagStyle
import y1.advanced.app.data.CourtSide
import y1.advanced.app.data.LibraryBackup
import y1.advanced.app.data.Sport
import y1.advanced.app.data.StartButton
import y1.advanced.app.data.backupFileName
import y1.advanced.app.data.decodeBackup
import y1.advanced.app.data.encodeBackup
import y1.advanced.app.geometry.PadelCourt
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.ui.calibration.TrajectoryCalibration
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.DialogDismissButton
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.headerBand
import y1.advanced.app.ui.components.showBriefSnackbar
import y1.advanced.app.ui.drill.BagPositionLine
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.isLight
import y1.advanced.app.ui.theme.shotCourt
import android.content.pm.ApplicationInfo
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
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
        sport = store.sport,
        warning = store.warning,
        onWarningChange = store::setWarningEnabled,
        inlineDrillPreview = store.inlineDrillPreview,
        onInlineDrillPreviewChange = store::setInlineDrillPreviewEnabled,
        bagStyle = store.bagStyle,
        bagPreview = store.sport.bagPositions[2],
        onBagStyleChange = store::changeBagStyle,
        startButton = store.startButton,
        onStartButtonChange = store::changeStartButton,
        courtSide = store.courtSide,
        onCourtSideChange = store::changeCourtSide,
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
    sport: Sport,
    warning: Boolean,
    onWarningChange: (Boolean) -> Unit,
    inlineDrillPreview: Boolean,
    onInlineDrillPreviewChange: (Boolean) -> Unit,
    bagStyle: BagStyle,
    bagPreview: BagPosition,
    onBagStyleChange: (BagStyle) -> Unit,
    startButton: StartButton,
    onStartButtonChange: (StartButton) -> Unit,
    courtSide: CourtSide,
    onCourtSideChange: (CourtSide) -> Unit,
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
                SettingsGroup("Machine") {
                    SettingsSwitchRow("Safety reminder", warning, onWarningChange,
                        detail = "Show a reminder before the Y1 starts a drill")
                    SettingsDivider(start = 20.dp)
                    SettingsRow(Icons.Rounded.MyLocation, colors.primary, TrajectoryCalibration.title, onCalibrate,
                        detail = calibrationStatus) {
                        if (canResetCalibration) {
                            IconButton({ confirmReset = true }) {
                                Icon(Icons.Rounded.RestartAlt, "Reset calibration", tint = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
                SettingsGroup("Drill cards") {
                    SettingsSwitchRow("3D preview on open", inlineDrillPreview, onInlineDrillPreviewChange,
                        detail = "Opening a drill card plays its shots in 3D")
                    SettingsDivider(start = 20.dp)
                    ChoiceRow("Court side", CourtSide.entries, courtSide, onCourtSideChange,
                        label = { if (it == CourtSide.Left) "Left" else "Right" }) {
                        Box(Modifier.width(SketchWidth)) { CardSketch(it, sport) }
                    }
                    SettingsDivider(start = 20.dp)
                    ChoiceRow("Bag position", BagStyle.entries, bagStyle, onBagStyleChange,
                        label = { if (it == BagStyle.Text) "Text" else "Graphic" }) { BagPositionLine(bagPreview, null, it) }
                    SettingsDivider(start = 20.dp)
                    ChoiceRow("Start button", StartButton.entries, startButton, onStartButtonChange,
                        label = { if (it == StartButton.Above) "Above" else "Below" }) {
                        Caption(if (it == StartButton.Above) "Above the 3D view" else "Below the 3D view")
                    }
                }
                SettingsGroup("Library · ${sport.label}") {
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

/**
 * A setting on one line: its title over a small [preview] of the current choice, and the choices side by side in a
 * segmented control on the right.
 */
@Composable
private fun <T> ChoiceRow(title: String, options: List<T>, selected: T, onChange: (T) -> Unit,
    label: (T) -> String, preview: @Composable (T) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val segmentColors = SegmentedButtonDefaults.colors(
        activeContainerColor = colors.secondaryContainer, activeContentColor = colors.onSecondaryContainer,
        activeBorderColor = colors.secondary, inactiveContainerColor = colors.surface,
        inactiveContentColor = colors.onSurfaceVariant, inactiveBorderColor = colors.outlineVariant)
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 20.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            // The control reads out the choice; the preview only shows it.
            Box(Modifier.clearAndSetSemantics {}) { preview(selected) }
        }
        SingleChoiceSegmentedButtonRow(Modifier.width(ChoiceWidth)) {
            options.forEachIndexed { index, option ->
                SegmentedButton(selected = option == selected, onClick = { onChange(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size), colors = segmentColors, icon = {},
                    label = { Text(label(option), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false) })
            }
        }
    }
}

private val ChoiceWidth = 168.dp

/** A closed drill card in miniature: the court on [side], beside lines for the name and the bag, and two tags. */
@Composable
private fun CardSketch(side: CourtSide, sport: Sport) {
    val colors = MaterialTheme.colorScheme
    val court = sport.shotCourt()
    val edge = if (colors.isLight) court.rim else court.deep
    val padel = sport == Sport.Padel
    val half = ShotGeometry.courtHalf(sport)
    val halfWidth = ShotGeometry.courtHalfWidth(sport)
    Canvas(Modifier.fillMaxWidth().height(SketchHeight)) {
        val height = size.height
        val scale = height / half
        val width = 2 * halfWidth * scale
        val gap = 8.dp.toPx()
        val left = side == CourtSide.Left
        val x = if (left) 0f else size.width - width
        val textX = if (left) width + gap else 0f
        val textWidth = size.width - width - gap
        // Padel's service boxes span the full width. Tennis leaves a doubles alley on each side.
        val pen = .8.dp.toPx()
        val alley = if (padel) 0f else (halfWidth - TennisCourt.singlesHalfWidth) * scale
        val service = (if (padel) PadelCourt.service else TennisCourt.service) * scale
        val centreLineEnd = if (padel) service + PadelCourt.centreLinePast * scale else service
        val topLeft = Offset(x, 0f)
        val courtSize = Size(width, height)
        val corners = CornerRadius(3.dp.toPx())
        drawRoundRect(court.surface, topLeft, courtSize, corners)
        if (padel) {
            clipRect(bottom = service) { drawRoundRect(court.service, topLeft, courtSize, corners) }
        } else {
            drawRect(court.service, Offset(x + alley, 0f), Size(width - 2 * alley, service))
            for (sideline in listOf(x + alley, x + width - alley)) {
                drawLine(court.line, Offset(sideline, 0f), Offset(sideline, height), pen)
            }
        }
        drawLine(court.line, Offset(x + alley, service), Offset(x + width - alley, service), pen)
        drawLine(court.line, Offset(x + width / 2, 0f), Offset(x + width / 2, centreLineEnd), pen)
        drawRoundRect(edge, topLeft, courtSize, corners, style = Stroke(1.dp.toPx()))
        val dot = 2.6.dp.toPx()
        val rim = .3.dp.toPx()
        for (spot in listOf(Offset(x + width * .34f, height * .3f), Offset(x + width * .66f, height * .72f))) {
            drawCircle(Color.White, dot + rim, spot)
            drawCircle(AdvancedRed, dot - rim, spot)
        }
        // The name, the bag's line and two tags.
        val title = 5.dp.toPx()
        drawRoundRect(colors.onSurface.copy(alpha = .7f), Offset(textX, 1.dp.toPx()), Size(textWidth * .8f, title),
            CornerRadius(title / 2))
        val bag = 4.dp.toPx()
        drawRoundRect(colors.onSurfaceVariant.copy(alpha = .4f), Offset(textX, 10.dp.toPx()), Size(textWidth * .5f, bag),
            CornerRadius(bag / 2))
        val tag = 8.dp.toPx()
        val tagTop = height - tag - 1.dp.toPx()
        drawRoundRect(colors.surfaceContainerHighest, Offset(textX, tagTop), Size(textWidth * .36f, tag), CornerRadius(tag / 2))
        drawRoundRect(colors.surfaceContainerHighest, Offset(textX + textWidth * .36f + 4.dp.toPx(), tagTop),
            Size(textWidth * .3f, tag), CornerRadius(tag / 2))
    }
}

private val SketchHeight = 30.dp
private val SketchWidth = 120.dp

@Composable
private fun SettingsSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, detail: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
        .padding(start = 20.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            detail?.let { Caption(it, Modifier.padding(top = 2.dp)) }
        }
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
            sport = Sport.Tennis,
            warning = true, onWarningChange = {},
            inlineDrillPreview = true, onInlineDrillPreviewChange = {},
            bagStyle = BagStyle.Graphic, bagPreview = BagPosition.M2, onBagStyleChange = {},
            startButton = StartButton.Below, onStartButtonChange = {},
            courtSide = CourtSide.Left, onCourtSideChange = {},
            calibrationStatus = "Default estimates",
            canResetCalibration = false, onResetCalibration = {}, onCalibrate = {},
            librarySummary = "2 trainings and 7 drills",
            canExport = true, onExport = {}, onImport = {},
            developer = true, onRecorder = {}, onFeedTiming = {}, sampleSessions = false, onSampleSessionsChange = {}, tagSummary = "12", onTags = {}, onAbout = {},
            snackbar = remember { SnackbarHostState() }, back = {}
        )
    }
}
