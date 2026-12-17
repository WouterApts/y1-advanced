package y1.advanced.app.ui.settings

import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BagStyle
import y1.advanced.app.data.CourtSide
import y1.advanced.app.data.PreviewSpeed
import y1.advanced.app.data.Sport
import y1.advanced.app.geometry.PadelCourt
import y1.advanced.app.geometry.PickleballCourt
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.headerBand
import y1.advanced.app.ui.drill.BagPositionLine
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.isLight
import y1.advanced.app.ui.theme.shotCourt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun Appearance(store: AdvancedStore, back: () -> Unit) {
    AppearanceContent(
        sport = store.sport,
        inlineDrillPreview = store.inlineDrillPreview,
        onInlineDrillPreviewChange = store::setInlineDrillPreviewEnabled,
        previewSpeed = store.previewSpeed,
        onPreviewSpeedChange = store::changePreviewSpeed,
        courtSide = store.courtSide,
        onCourtSideChange = store::changeCourtSide,
        bagStyle = store.bagStyle,
        bagPreview = store.sport.bagPositions[2],
        onBagStyleChange = store::changeBagStyle,
        back = back
    )
}

@Composable
private fun AppearanceContent(
    sport: Sport,
    inlineDrillPreview: Boolean,
    onInlineDrillPreviewChange: (Boolean) -> Unit,
    previewSpeed: PreviewSpeed,
    onPreviewSpeedChange: (PreviewSpeed) -> Unit,
    courtSide: CourtSide,
    onCourtSideChange: (CourtSide) -> Unit,
    bagStyle: BagStyle,
    bagPreview: BagPosition,
    onBagStyleChange: (BagStyle) -> Unit,
    back: () -> Unit
) {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize()) {
        PageTitle("Appearance", back, modifier = Modifier.headerBand(scroll.canScrollBackward))
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(bottom = 24.dp)) {
            SettingsGroup("Drill cards") {
                SettingsSwitchRow("3D preview on open", inlineDrillPreview, onInlineDrillPreviewChange,
                    detail = "Opening a drill card plays its shots in 3D")
                SettingsDivider(start = 20.dp)
                ChoiceRow("Preview speed", PreviewSpeed.entries, previewSpeed, onPreviewSpeedChange,
                    label = { it.label }) {
                    Caption(when (it) {
                        PreviewSpeed.Real -> "Real-time flight"
                        PreviewSpeed.Fast -> "Slightly faster flight"
                        PreviewSpeed.Faster -> "Faster flight"
                    })
                }
                SettingsDivider(start = 20.dp)
                ChoiceRow("Court side", CourtSide.entries, courtSide, onCourtSideChange,
                    label = { if (it == CourtSide.Left) "Left" else "Right" }) {
                    Box(Modifier.width(SketchWidth)) { CardSketch(it, sport) }
                }
                SettingsDivider(start = 20.dp)
                ChoiceRow("Bag position", BagStyle.entries, bagStyle, onBagStyleChange,
                    label = { if (it == BagStyle.Text) "Text" else "Graphic" }) { BagPositionLine(bagPreview, null, it) }
            }
        }
    }
}

@Composable
internal fun <T> ChoiceRow(title: String, options: List<T>, selected: T, onChange: (T) -> Unit,
    label: (T) -> String, preview: (@Composable (T) -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val segmentColors = SegmentedButtonDefaults.colors(
        activeContainerColor = colors.secondaryContainer, activeContentColor = colors.onSecondaryContainer,
        activeBorderColor = colors.secondary, inactiveContainerColor = colors.surface,
        inactiveContentColor = colors.onSurfaceVariant, inactiveBorderColor = colors.outlineVariant)
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 20.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (preview != null) {
                // The control reads out the choice; the preview only shows it.
                Box(Modifier.clearAndSetSemantics {}) { preview(selected) }
            }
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

private val ChoiceWidth = 192.dp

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
        val pen = .8.dp.toPx()
        val pickleball = sport == Sport.Pickleball
        val alley = if (padel || pickleball) 0f else (halfWidth - TennisCourt.singlesHalfWidth) * scale
        val service = when (sport) {
            Sport.Tennis -> TennisCourt.service
            Sport.Padel -> PadelCourt.service
            Sport.Pickleball -> PickleballCourt.kitchen
        } * scale
        val centreLineEnd = if (padel) service + PadelCourt.centreLinePast * scale else service
        val topLeft = Offset(x, 0f)
        val courtSize = Size(width, height)
        val corners = CornerRadius(3.dp.toPx())
        drawRoundRect(court.surface, topLeft, courtSize, corners)
        if (padel || pickleball) {
            clipRect(bottom = service) { drawRoundRect(court.service, topLeft, courtSize, corners) }
        } else {
            drawRect(court.service, Offset(x + alley, 0f), Size(width - 2 * alley, service))
            for (sideline in listOf(x + alley, x + width - alley)) {
                drawLine(court.line, Offset(sideline, 0f), Offset(sideline, height), pen)
            }
        }
        drawLine(court.line, Offset(x + alley, service), Offset(x + width - alley, service), pen)
        if (pickleball) drawLine(court.line, Offset(x + width / 2, service), Offset(x + width / 2, height), pen)
        else drawLine(court.line, Offset(x + width / 2, 0f), Offset(x + width / 2, centreLineEnd), pen)
        drawRoundRect(edge, topLeft, courtSize, corners, style = Stroke(1.dp.toPx()))
        val dot = 2.6.dp.toPx()
        val rim = .3.dp.toPx()
        for (spot in listOf(Offset(x + width * .34f, height * .3f), Offset(x + width * .66f, height * .72f))) {
            drawCircle(Color.White, dot + rim, spot)
            drawCircle(AdvancedRed, dot - rim, spot)
        }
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

@Preview(showBackground = true, widthDp = 410, heightDp = 860)
@Composable
private fun AppearancePreview() = AdvancedTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        AppearanceContent(
            sport = Sport.Tennis,
            inlineDrillPreview = true, onInlineDrillPreviewChange = {},
            previewSpeed = PreviewSpeed.Real, onPreviewSpeedChange = {},
            courtSide = CourtSide.Left, onCourtSideChange = {},
            bagStyle = BagStyle.Graphic, bagPreview = BagPosition.M2, onBagStyleChange = {},
            back = {}
        )
    }
}
