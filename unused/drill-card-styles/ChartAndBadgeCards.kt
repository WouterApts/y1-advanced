// Not compiled: this folder is outside the app's source set. See README.md.
//
// The pieces of the court chart and bag badge drill card styles that lived in the app's files, cut out when the side
// view became the only card style. DrillChart.kt beside this file is the whole chart, moved unchanged.

// ---------------------------------------------------------------------------------------------------------------------
// devtools/Design.kt
// ---------------------------------------------------------------------------------------------------------------------

/** How drill cards look. D steps through them in debug builds. */
enum class DrillCardStyle(val label: String) {
    /** A chart of the target half beside the name, bag and tags. */
    Chart("court chart"),
    /** The name with a bag badge (Concept A). */
    Badge("bag badge"),
    /** The name with a side view of the court. */
    SideView("side view");

    val next get() = entries[(ordinal + 1) % entries.size]
}

val LocalDrillCardStyle = staticCompositionLocalOf { DrillCardStyle.Chart }

/** Every style but the side view opens one card at a time and keeps the training's place. */
val DrillCardStyle.newCards get() = this != DrillCardStyle.SideView

// DesignKeys also held KeyEvent.KEYCODE_D.

// ---------------------------------------------------------------------------------------------------------------------
// MainActivity.kt
// ---------------------------------------------------------------------------------------------------------------------

//    private var drillCards by mutableStateOf(DrillCardStyle.Chart)
//
//    in flipDesign:
//            KeyEvent.KEYCODE_D -> {
//                drillCards = drillCards.next
//                "Drill cards: ${drillCards.label}"
//            }
//
//    in setContent:
//            CompositionLocalProvider(LocalColumnBands provides columnBands, LocalDrillCardStyle provides drillCards) {

// ---------------------------------------------------------------------------------------------------------------------
// ui/drill/DrillCard.kt
// ---------------------------------------------------------------------------------------------------------------------

// DrillCard took `chartWidth: Dp = ChartWidth` and picked its head by style:
//
//    val style = LocalDrillCardStyle.current
//    val chart = style == DrillCardStyle.Chart
//    val stats = remember(drill, preset, chart) {
//        val all = if (single) shotStats(preset?.shots ?: listOfNotNull(drill.shot)) else emptyList()
//        // The chart card leads with the pattern, which the chart draws.
//        if (chart) all.sortedBy { it.first != "Pattern" } else all
//    }
//    val settings = remember(drill) { if (single) emptyList() else drillSettings(drill) }
//    ...
//    when (style) {
//        DrillCardStyle.Chart -> {
//            val marks = remember(drill, preset) { chartMarks(drill, preset) }
//            ChartHead(name, marks, drill.placement, drill.customBag, drill.tags, expanded, chartWidth, balls)
//        }
//        DrillCardStyle.Badge -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
//            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
//            Box(Modifier.weight(1f)) { DrillName(name) }
//            BagPositionBadge(drill.placementLabel, Modifier.padding(top = 1.dp))
//        }
//        DrillCardStyle.SideView -> ...
//    }
//    val shotsGap = if (chart) ChartGap else SectionGap
//    ...
//    // The chart card shows its tags beside the chart, so the tag row below was skipped:
//    if (!chart && (builtIn || balls != null || drill.tags.isNotEmpty())) DrillTagsRow(...)
//    ...
//    // In the opened card, after the preview:
//    InlineDrillPreview(drill, preset, Modifier.padding(top = SectionGap), tiltIn = chart) { playing = it.visit }
//    // A sequence's or a dynamic drill's settings, which a quick shot shows while closed.
//    if (chart && settings.isNotEmpty()) StatsRow(settings, Modifier.padding(top = SectionGap))

/** The chart card's head: the court chart, and beside it the name, the bag and the tags. */
@Composable
private fun ChartHead(name: String, marks: ChartMarks, bag: BagPosition, customBag: CustomBagPosition?, tags: List<String>,
    expanded: Boolean, chartWidth: Dp, balls: Int?) {
    // The tags sit level with the bottom of the chart, unless the name needs the room.
    ChartRow({ DrillChart(marks, Modifier.width(chartWidth)) }) {
        Column(verticalArrangement = Arrangement.SpaceBetween) {
            Column {
                DrillName(name)
                BagLine(bag, customBag, Modifier.padding(top = 3.dp), balls)
            }
            if (tags.isNotEmpty()) DrillTagsRow(false, tags, Modifier.padding(top = 8.dp), expanded = expanded)
        }
    }
}

/** The bag's place, with a ball limit when a training sets one. */
@Composable
internal fun BagLine(bag: BagPosition, customBag: CustomBagPosition?, modifier: Modifier = Modifier, balls: Int? = null) {
    val colors = MaterialTheme.colorScheme
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f, fill = false).clearAndSetSemantics {
            contentDescription = "Bag: " + (customBag?.detailSummary() ?: bag.description)
        }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BagIcon(width = 10.dp, height = 13.dp)
            Text(bagCardText(bag, customBag),
                style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (balls != null) BallLimitTag(balls)
    }
}

@Composable
private fun BagPositionBadge(label: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .background(colors.surfaceContainerLow, MaterialTheme.shapes.extraSmall)
            .border(1.dp, colors.outlineVariant.copy(alpha = .7f), MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        BagIcon(Modifier.semantics { contentDescription = "Bag position" }, width = 10.dp, height = 13.dp)
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A sequence's or a dynamic drill's speed, angle, spin and feed, each as a range. */
private fun drillSettings(drill: Drill) =
    shotStats(drill.graph?.targets?.map { BasicShot(it.speed, it.angle, it.spin, it.feed) } ?: drill.shots)

// cardOpenExtra took the style, for the chart card's settings row:
//    val settings = if (style == DrillCardStyle.Chart && !single) SettingsHeight + SectionGap else 0.dp
//    return CardActionHeight + SectionGap + preview + settings

private val ChartGap = 12.dp

/** The chart's width on My Drills. A training's cards pass a smaller one. */
internal val ChartWidth = 84.dp

internal val TrainingChartWidth = 64.dp

// A label over a value, in a stats row.
private val SettingsHeight = 38.dp

// ---------------------------------------------------------------------------------------------------------------------
// ui/drill/BagPlacement.kt
// ---------------------------------------------------------------------------------------------------------------------

/** The bag's place in a few characters, for the chart card's bag line. */
internal fun bagCardText(bag: BagPosition, customBag: CustomBagPosition?): String = customBag?.compactSummary() ?: when (bag) {
    BagPosition.M1, BagPosition.PADEL_M1 -> "1 m"
    BagPosition.M2, BagPosition.PADEL_M2 -> "2 m"
    BagPosition.M3 -> "3 m"
    BagPosition.M4 -> "4 m"
    else -> bag.description
}

// ---------------------------------------------------------------------------------------------------------------------
// ui/drill/SelectionSummary.kt
// ---------------------------------------------------------------------------------------------------------------------

// In SelectionSummary, on Home, after the training row:
//    val source = selection.drill ?: selection.preset?.cardDrill()
//    if (LocalDrillCardStyle.current == DrillCardStyle.Chart && source != null) {
//        HomeChartSummary(selection, source, progress)
//        return@Column
//    }

private val HomeChartHeight = 104.dp

/** Home's summary in the chart style, laid out like a drill card: chart, name, bag and tags, then the shots. */
@Composable
private fun ColumnScope.HomeChartSummary(selection: Selection, source: Drill, progress: TrailProgress?) {
    val marks = remember(source, selection.preset) { chartMarks(source, selection.preset) }
    // Measured last, so the name grows into the height the rest leaves.
    ChartRow({ DrillChart(marks, Modifier.heightIn(max = HomeChartHeight), fitHeight = true) },
        Modifier.weight(1f, fill = false), gap = 14.dp) {
        Column(verticalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f, fill = false)) {
                SelectionName(selection.name, Modifier.weight(1f, fill = false))
                BagLine(selection.placement, selection.customBag, Modifier.padding(top = 4.dp), selection.balls)
            }
            if (selection.tags.isNotEmpty()) DrillTagsRow(false, selection.tags, Modifier.padding(top = 8.dp))
        }
    }
    when {
        selection.targets.isNotEmpty() || selection.randomized ->
            TargetTrail(selection.targets, selection.randomized, Modifier.padding(top = 10.dp), progress = progress)
        selection.stats.isNotEmpty() -> Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            // Led by the pattern, which the chart draws.
            selection.stats.sortedBy { it.first != "Pattern" }.forEach { (label, value) ->
                Column(Modifier.weight(if (label == "Pattern") 2f else 1f)) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1)
                    Text(value, style = NumberStyle.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    selection.note?.let { Caption(it, Modifier.padding(top = 4.dp)) }
}

// ---------------------------------------------------------------------------------------------------------------------
// ui/drill/FlightCourt.kt
// ---------------------------------------------------------------------------------------------------------------------

// PresetFlightCourt took `tiltIn: Boolean = false`, which the chart card set, so the opened card's 3D preview started
// from the chart's overhead view:
//
//    var yaw by rememberSaveable(horizontalOnly) { mutableFloatStateOf(if (tiltIn) SquareYaw else startYaw) }
//    var tilt by rememberSaveable(horizontalOnly) { mutableFloatStateOf(if (tiltIn) OverheadTilt else startTilt) }
//    // Opens looking straight down with the target half at the bottom, like the card's chart, then turns to the usual view.
//    if (tiltIn) LaunchedEffect(Unit) {
//        if (tilt != OverheadTilt) return@LaunchedEffect
//        animate(0f, 1f, animationSpec = tween(TiltInMillis, TiltInDelay, FastOutSlowInEasing)) { t, _ ->
//            tilt = OverheadTilt + (startTilt - OverheadTilt) * t
//            yaw = SquareYaw + (startYaw - SquareYaw) * t
//        }
//    }

// The default view turned until the court runs straight up the screen.
private val SquareYaw = -PI.toFloat()

private const val TiltInMillis = 520

// Waits for most of the card to open first.
private const val TiltInDelay = 120

// ---------------------------------------------------------------------------------------------------------------------
// ui/training/TrainingPlaylist.kt: how the side view cards used to behave
// ---------------------------------------------------------------------------------------------------------------------

// The chart and badge styles kept the training's place when a card was tapped, showed a Start here button in the
// opened card, and asked before customizing a built-in. The side view card kept the older behaviour below, which the
// app no longer uses: tapping a card moved the start to it, and the opened card had no Start here button.
//
//    var cursor by rememberSaveable(training.id, current) { mutableIntStateOf(current ?: 0) }
//    val marked = cursor.coerceIn(0, (items.size - 1).coerceAtLeast(0))
//
//    fun tap(index: Int, item: TrainingItem) {
//        if (index == marked && openEntry == item.entry.id) { openEntry = null; return }
//        val previous = items.indexOfFirst { it.entry.id == openEntry }
//        cursor = index
//        openEntry = item.entry.id
//        scope.revealOpening(list, item.entry.id, extraFor(item), if (previous in 0 until index) extraFor(items[previous]) else 0f)
//    }
//
//    PlayCard(..., customize = { preset -> customize(preset) })
//
//    in PlayCard:
//        toggleLabel = if (open) "Hide actions" else "Start here and show actions"
//        ...
//        if (preset != null) {
//            SecondaryButton("Customize", { customize(preset) }, Modifier.weight(1f), minHeight = CardActionHeight) {
//                Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp))
//            }
//        } else if (own != null) {
//            SecondaryButton("Edit", { edit(own) }, Modifier.weight(1f), minHeight = CardActionHeight) {
//                Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
//            }
//        }
//
//    and in DrillCard, a closed card had no shadow when opened:
//        val elevation = if (newCards && expanded) 4.dp else 0.dp
