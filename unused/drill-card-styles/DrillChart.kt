package y1.advanced.app.ui.drill

import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Drill
import y1.advanced.app.data.DrillState
import y1.advanced.app.data.Preset
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.RunMode
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.data.TargetPreview
import y1.advanced.app.data.cardTargets
import y1.advanced.app.geometry.CourtPoint
import y1.advanced.app.geometry.CourtPosition
import y1.advanced.app.geometry.PadelCourt
import y1.advanced.app.geometry.TennisCourt
import y1.advanced.app.ui.editor.targetSpot
import y1.advanced.app.ui.theme.AdvancedRed
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.shotCourt
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * What a drill's court chart marks. A sequence or dynamic drill marks its [targets]. A quick shot marks where its
 * pattern lands: [landings] are bounces in court metres, left to right, and [mode] is the pattern.
 */
internal class ChartMarks(val sport: Sport, val targets: List<TargetPreview> = emptyList(),
    val landings: List<CourtPoint> = emptyList(), val mode: RunMode? = null)

internal fun chartMarks(drill: Drill, preset: Preset?): ChartMarks {
    val sport = drill.customBag?.sport ?: drill.placement.sport
    if (drill.graph != null || drill.steps.isNotEmpty()) return ChartMarks(sport, cardTargets(drill))
    val mode = (drill.shot ?: preset?.shots?.firstOrNull())?.runMode ?: return ChartMarks(sport)
    // Only a dynamic drill draws at random, so the seed does not matter here.
    val landings = cardPreviewShots(drill, preset, Random(0)).map { it.flight }
        .filterNot { it.stopped || it.landsShortOfNet }
        .map { it.points.last() }
        .distinctBy { (it.x * 20).roundToInt() to (it.z * 20).roundToInt() }
        .sortedBy { it.x }
    return ChartMarks(sport, landings = landings, mode = mode)
}

/** Width over height of the target half, sideline to sideline and net to baseline. */
internal fun chartAspect(sport: Sport) =
    if (sport == Sport.Padel) 2 * PadelCourt.halfWidth / PadelCourt.half else 2 * TennisCourt.halfWidth / TennisCourt.half

/**
 * The half of the court the balls land in, seen from above with the net at the top, as in the editor. It has no net
 * band: the T of the service lines shows which end is the net. [fitHeight] sizes it from the height it gets, for Home.
 */
@Composable
internal fun DrillChart(marks: ChartMarks, modifier: Modifier = Modifier, fitHeight: Boolean = false) {
    val court = marks.sport.shotCourt()
    Spacer(modifier.aspectRatio(chartAspect(marks.sport), matchHeightConstraintsFirst = fitHeight)
        .clearAndSetSemantics {}
        .drawWithCache {
            val padel = marks.sport == Sport.Padel
            val width = 2 * (if (padel) PadelCourt.halfWidth else TennisCourt.halfWidth)
            val depth = if (padel) PadelCourt.half else TennisCourt.half
            val metre = size.width / width
            fun x(metres: Float) = size.width / 2 + metres * metre
            fun y(metres: Float) = metres * size.height / depth
            val corner = CornerRadius(size.width * .13f)
            val outline = (size.width / 48).coerceAtLeast(1.dp.toPx())
            val pen = (size.width / 80).coerceAtLeast(1f)
            val clip = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, corner)) }
            val dash = PathEffect.dashPathEffect(floatArrayOf(2.5.dp.toPx(), 2.5.dp.toPx()))
            val zone = (metre * .3f).coerceAtLeast(1.4.dp.toPx())
            val spot = (metre * .68f).coerceIn(3.dp.toPx(), 6.dp.toPx())
            val ring = 1.2.dp.toPx()
            onDrawBehind {
                clipPath(clip) {
                    drawRect(court.surface)
                    if (padel) {
                        drawRect(court.service, size = Size(size.width, y(PadelCourt.service)))
                        drawLine(court.line, Offset(0f, y(PadelCourt.service)), Offset(size.width, y(PadelCourt.service)), pen)
                        drawLine(court.line, Offset(x(0f), 0f), Offset(x(0f), y(PadelCourt.service + PadelCourt.centreLinePast)), pen)
                    } else {
                        val singles = TennisCourt.singlesHalfWidth
                        drawRect(court.service, Offset(x(-singles), 0f), Size(x(singles) - x(-singles), y(TennisCourt.service)))
                        for (side in listOf(-singles, singles)) drawLine(court.line, Offset(x(side), 0f), Offset(x(side), size.height), pen)
                        drawLine(court.line, Offset(x(-singles), y(TennisCourt.service)), Offset(x(singles), y(TennisCourt.service)), pen)
                        drawLine(court.line, Offset(x(0f), 0f), Offset(x(0f), y(TennisCourt.service)), pen)
                        drawLine(court.line, Offset(x(0f), size.height), Offset(x(0f), size.height - y(.3f)), pen)
                    }
                    // Padel's deepest band starts at the service line, which already marks it.
                    for (bound in CourtPosition.bounds(marks.sport).subList(1, CourtPosition.rows)) {
                        if (padel && bound == PadelCourt.service) continue
                        drawLine(court.line.copy(alpha = .42f), Offset(0f, y(bound)), Offset(size.width, y(bound)),
                            1.dp.toPx(), pathEffect = dash)
                    }
                }
                drawRoundRect(court.line, Offset(outline / 2, outline / 2), Size(size.width - outline, size.height - outline),
                    CornerRadius(corner.x - outline / 2), style = Stroke(outline))
                for (target in 1..CourtPosition.all.size) {
                    val at = targetSpot(target, marks.sport)
                    drawCircle(court.target.copy(alpha = .38f), zone, Offset(at.x * size.width, y(at.y)))
                }
                fun inside(point: Offset, room: Float) =
                    Offset(point.x.coerceIn(room, size.width - room), point.y.coerceIn(room, size.height - room))
                fun dot(at: Offset, radius: Float) {
                    val centre = inside(at, radius + ring)
                    drawCircle(Color.White, radius + ring, centre)
                    drawCircle(AdvancedRed, radius, centre)
                }
                // A target played more than once draws bigger.
                val visits = LinkedHashMap<Int, Int>()
                for (item in marks.targets) visits[item.target] = (visits[item.target] ?: 0) + item.count
                for ((target, balls) in visits) {
                    val at = targetSpot(target, marks.sport)
                    dot(Offset(at.x * size.width, y(at.y)), if (balls > 1) spot * 1.25f else spot)
                }
                val points = marks.landings.map { inside(Offset(x(it.x), y(it.z)), spot + ring) }
                if (points.isEmpty()) return@onDrawBehind
                when (marks.mode) {
                    RunMode.OSCILLATE -> {
                        // Any aim in the range can come, so draw the range as one bar at the average depth.
                        val depth = points.map { it.y }.average().toFloat()
                        val bar = listOf(Offset(points.first().x, depth), Offset(points.last().x, depth))
                        drawTrack(bar, Color.White, spot * 1.7f + 2 * ring)
                        drawTrack(bar, AdvancedRed, spot * 1.7f)
                    }
                    RunMode.SWEEP -> {
                        drawTrack(points, Color.White.copy(alpha = .3f), spot * 2.6f)
                        points.forEach { dot(it, spot * .7f) }
                        drawSweepArrow(points.first().x, points.last().x, points.minOf { it.y } - spot * 2.3f,
                            (size.width / 22).coerceAtLeast(3.dp.toPx()), (size.width / 60).coerceAtLeast(1.2.dp.toPx()))
                    }
                    else -> points.forEach { dot(it, if (points.size > 2) spot * .7f else spot) }
                }
            }
        })
}

/**
 * The chart with text beside it. The chart is measured first and the text gets at least its height, so a text column
 * can set its last line level with the bottom of the chart.
 */
@Composable
internal fun ChartRow(chart: @Composable () -> Unit, modifier: Modifier = Modifier, gap: Dp = 12.dp,
    text: @Composable () -> Unit) {
    val policy = remember(gap) { ChartRowPolicy(gap) }
    Layout(listOf(chart, text), modifier, policy)
}

private class ChartRowPolicy(private val gap: Dp) : MultiContentMeasurePolicy {
    override fun MeasureScope.measure(measurables: List<List<Measurable>>, constraints: Constraints): MeasureResult {
        val chart = measurables[0].first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val left = chart.width + gap.roundToPx()
        val room = if (constraints.hasBoundedWidth) (constraints.maxWidth - left).coerceAtLeast(0) else Constraints.Infinity
        val tall = chart.height.coerceAtMost(constraints.maxHeight)
        val text = measurables[1].first().measure(
            Constraints(if (constraints.hasBoundedWidth) room else 0, room, tall, constraints.maxHeight))
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else left + text.width
        val height = maxOf(chart.height, text.height).coerceIn(constraints.minHeight, constraints.maxHeight)
        return layout(width, height) {
            chart.placeRelative(0, 0)
            text.placeRelative(left, 0)
        }
    }

    private fun IntrinsicMeasureScope.height(measurables: List<List<IntrinsicMeasurable>>, width: Int,
        textHeight: IntrinsicMeasurable.(Int) -> Int): Int {
        val chart = measurables[0].first()
        val chartHeight = chart.minIntrinsicHeight(width)
        val room = (width - chart.maxIntrinsicWidth(chartHeight) - gap.roundToPx()).coerceAtLeast(0)
        return maxOf(chartHeight, measurables[1].first().textHeight(room))
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<List<IntrinsicMeasurable>>, width: Int) =
        height(measurables, width) { minIntrinsicHeight(it) }

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<List<IntrinsicMeasurable>>, width: Int) =
        height(measurables, width) { maxIntrinsicHeight(it) }
}

private fun DrawScope.drawTrack(points: List<Offset>, color: Color, width: Float) {
    if (points.size == 1) {
        drawCircle(color, width / 2, points[0])
        return
    }
    val path = Path().apply { moveTo(points[0].x, points[0].y); points.drop(1).forEach { lineTo(it.x, it.y) } }
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** A double-headed arrow above the landings, for a pattern that sweeps from side to side. */
private fun DrawScope.drawSweepArrow(from: Float, to: Float, at: Float, head: Float, width: Float) {
    val y = at.coerceAtLeast(head)
    val stroke = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawLine(Color.White, Offset(from, y), Offset(to, y), width, StrokeCap.Round)
    for ((tip, back) in listOf(from to from + head, to to to - head)) {
        drawPath(Path().apply {
            moveTo(back, y - head * .7f); lineTo(tip, y); lineTo(back, y + head * .7f)
        }, Color.White, style = stroke)
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 240)
@Composable private fun DrillChartPreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    val sequence = Drill("Cross", steps = listOf(Step(13, count = 2), Step(9), Step(1), Step(6)))
    val dynamic = Drill("Random", graph = RandomGraph(listOf(DrillState(listOf(Step(7), Step(8), Step(9), Step(11)), 0f, 0f))))
    val sweep = Drill("Sweep", shot = BasicShot(speed = 7, angle = 20, runMode = RunMode.SWEEP))
    val random = Drill("Random", shot = BasicShot(speed = 7, angle = 20, runMode = RunMode.OSCILLATE))
    val padel = Drill("Glass", bagPosition = BagPosition.GLASS, steps = listOf(Step(12), Step(14, count = 3)))
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(sequence, dynamic, sweep, random, padel).forEach { DrillChart(chartMarks(it, null), Modifier.width(64.dp)) }
    }
} }
