package y1.advanced.app.ui.home

import y1.advanced.app.R
import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Preset
import y1.advanced.app.data.Selection
import y1.advanced.app.data.SessionVisit
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.data.Welcome
import y1.advanced.app.data.selectionOf
import y1.advanced.app.machine.LinkState
import y1.advanced.app.machine.Radio
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.BottomAction
import y1.advanced.app.ui.components.PrimaryButton
import y1.advanced.app.ui.components.headerBand
import y1.advanced.app.ui.components.rememberPressProgress
import y1.advanced.app.ui.drill.SelectionSummary
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.BrandTitleStyle
import y1.advanced.app.ui.theme.NumberStyle
import y1.advanced.app.ui.theme.SportBadgeStyle
import y1.advanced.app.ui.theme.bluetooth
import y1.advanced.app.ui.theme.homeConnect
import y1.advanced.app.ui.theme.homeConnectRim
import y1.advanced.app.ui.theme.homeConnectSheen
import y1.advanced.app.ui.theme.onHomeConnect
import y1.advanced.app.ui.theme.success
import y1.advanced.app.ui.theme.tileLedge
import y1.advanced.app.ui.theme.tileLedgeFoot
import y1.advanced.app.ui.theme.tileShadow
import y1.advanced.app.ui.theme.washFoot
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.annotation.DrawableRes
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.outlined.Settings as SettingsOutline
import androidx.compose.ui.geometry.Rect as Bounds

/** The home screen: the machine on its court, the selection, the four tiles and Start. */
@Composable
fun Home(link: LinkState, selection: Selection?, drillCount: Int, trainingCount: Int, hasDraft: Boolean,
    onConnect: () -> Unit, onSettings: () -> Unit, onSelection: () -> Unit,
    onTrainings: () -> Unit, onDrills: () -> Unit, onProgram: () -> Unit, onQuick: () -> Unit, onStart: () -> Unit,
    sport: Sport = Sport.Tennis, onSport: (Sport) -> Unit = {}, welcome: Welcome = Welcome.Done,
    onWelcome: (Welcome) -> Unit = {}) {
    var sportMenu by remember { mutableStateOf(false) }
    var switcher by remember { mutableStateOf<Bounds?>(null) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().headerBand()
                .padding(end = 6.dp, top = 4.dp).heightIn(min = 58.dp),
                verticalAlignment = Alignment.CenterVertically) {
                SportSwitcher(sport, onSport, sportMenu, { sportMenu = it }, { switcher = it }, Modifier.weight(1f))
                IconButton(onSettings) {
                    Icon(Icons.Outlined.SettingsOutline, "Settings", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // Drawn over the Start area, so the tiles' shadows can reach into it.
            Box(Modifier.fillMaxWidth().weight(1f).zIndex(1f), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 600.dp).fillMaxSize().padding(horizontal = PageSide)
                    .padding(top = HeroTopGap)) {
                    Layout({
                        MachineHero(link, onConnect, sport)
                        HomeSelection(selection, if (selection != null) onSelection else onTrainings)
                        SelectionBand()
                    }, Modifier.weight(1f)) { measurables, constraints ->
                        val loose = constraints.copy(minHeight = 0)
                        val lift = SelectionLift.roundToPx()
                        val pad = SelectionPad.roundToPx()
                        val fullGaps = 2 * LineGap.roundToPx() - pad
                        val fullHero = heroFullHeight(constraints.maxWidth.toDp()).roundToPx()
                        val room = constraints.maxHeight - fullHero + lift - fullGaps
                        val need = measurables[1].minIntrinsicHeight(constraints.maxWidth)
                        val gaps = (fullGaps - (need - room).coerceAtLeast(0)).coerceAtLeast(TightGaps.roundToPx())
                        val selectionBox = measurables[1].measure(
                            loose.copy(maxHeight = maxOf(room, need).coerceIn(0, constraints.maxHeight)))
                        val hero = measurables[0].measure(
                            loose.copy(maxHeight = (constraints.maxHeight - selectionBox.height + lift - gaps)
                                .coerceAtLeast(0)))
                        val top = (hero.height - lift).coerceAtLeast(0)
                        val line = (top + selectionBox.height - pad + constraints.maxHeight) / 2
                        val bandTop = (hero.height - HeroFadeDepth.roundToPx()).coerceAtLeast(0)
                        val band = measurables[2].measure(Constraints.fixed(constraints.maxWidth,
                            (line - bandTop).coerceAtLeast(0)))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            band.placeRelative(0, bandTop, zIndex = -1f)
                            hero.placeRelative(0, 0)
                            selectionBox.placeRelative(0, top)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                        LibraryTile("Training", when (trainingCount) {
                                0 -> "Ready-to-play drills"
                                1 -> "1 saved training"
                                else -> "$trainingCount saved trainings"
                            }, Modifier.weight(1f), onTrainings) { TileArtwork(TileGround.Court, sport) }
                        LibraryTile("My Drills", if (drillCount == 1) "1 saved drill" else "$drillCount saved drills",
                            Modifier.weight(1f), onDrills) { TileArtwork(TileGround.Bounce, sport) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                        LibraryTile("New Drill", if (hasDraft) "Continue draft" else "Pick your targets",
                            Modifier.weight(1f), onProgram, artworkBottomPadding = 8.dp) {
                            TileImage(R.drawable.tile_sequence)
                        }
                        LibraryTile("Quick Shot", "Set up a feed",
                            Modifier.weight(1f), onQuick, artworkBottomPadding = 8.dp) {
                            TileImage(R.drawable.tile_sliders)
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().startWash()) {
                BottomAction {
                    val label = when {
                        selection?.training?.current != null -> "Continue training"
                        selection == null || selection.training != null -> "Start training"
                        else -> "Start"
                    }
                    PrimaryButton(label, onStart, large = true) {
                        Icon(Icons.Rounded.PlayArrow, null)
                    }
                }
            }
        }
        if (welcome == Welcome.SportTip) switcher?.let { target ->
            SportTip(target, open = { onWelcome(Welcome.Done); sportMenu = true }, done = { onWelcome(Welcome.Done) })
        }
    }
    if (welcome == Welcome.ChooseSport) WelcomeDialog { onSport(it); onWelcome(Welcome.SportTip) }
}

@Composable
private fun SportSwitcher(sport: Sport, choose: (Sport) -> Unit, open: Boolean, setOpen: (Boolean) -> Unit,
    placed: (Bounds) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    Box(modifier) {
        Row(Modifier
            // The page padding before the logo is left out of the area the welcome tip highlights.
            .onGloballyPositioned { row ->
                val bounds = row.boundsInRoot()
                placed(bounds.copy(left = bounds.left + with(density) { (PageSide - 8.dp).toPx() }))
            }
            .clickable(role = Role.Button, onClickLabel = "Change sport") { setOpen(true) }
            .clearAndSetSemantics { contentDescription = "Y1 Advanced, sport: ${sport.label}"; role = Role.Button }
            .heightIn(min = 54.dp).padding(start = PageSide, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val mark = remember(colors.onSurface) { AdvancedIcons.y1Mark(colors.onSurface) }
            Image(mark, null, Modifier.size(50.dp, 34.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Y1 Advanced", style = BrandTitleStyle, color = colors.onSurface, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(sport.label, style = SportBadgeStyle, color = colors.secondary, maxLines = 1)
                    Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(20.dp), tint = colors.secondary)
                }
            }
        }
        if (open) SportDialog(sport, { setOpen(false); choose(it) }) { setOpen(false) }
    }
}

@Composable
private fun SelectionBand() {
    val colors = MaterialTheme.colorScheme
    Spacer(Modifier.drawBehind {
        val bleed = PageSide.toPx()
        val line = 1.dp.toPx()
        drawRect(colors.surface, Offset(-bleed, 0f), Size(size.width + 2 * bleed, size.height))
        drawRect(colors.outlineVariant, Offset(-bleed, size.height - line), Size(size.width + 2 * bleed, line))
    })
}

@Composable
private fun Modifier.startWash(): Modifier {
    val colors = MaterialTheme.colorScheme
    val below = WindowInsets.navigationBars.getBottom(LocalDensity.current).toFloat()
    return drawBehind {
        val height = size.height + below
        drawRect(Brush.verticalGradient(0f to colors.background, 1f to colors.washFoot, endY = height),
            size = Size(size.width, height))
    }
}

@Composable
private fun HomeSelection(selection: Selection?, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = SelectionPad)
        .clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 48.dp).padding(horizontal = 2.dp),
        contentAlignment = Alignment.CenterStart) {
        if (selection != null) SelectionSummary(selection, onHome = true)
        else Text("Choose a drill", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun MachineHero(link: LinkState, onConnect: () -> Unit, sport: Sport, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val connected = link.connected != null
    val backdrop = rememberCourtBackdrop()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val column = (maxWidth - TileGap) / 2
        val bagWidth = heroBagWidth(maxWidth, maxHeight)
        val bagHeight = bagWidth / BagAspect
        val bagCentre = maxWidth - column / 2
        val bagLeft = bagCentre - bagWidth * BagCentre
        val density = LocalDensity.current
        // The court runs past the page padding to the screen edges.
        val foot = with(density) { Offset((bagCentre + PageSide).toPx(), (HeroTopGap - BagLift + bagHeight * BagFoot).toPx()) }
        HomeCourt(backdrop, sport, foot, with(density) { bagHeight.toPx() },
            Modifier.matchParentSize().layout { measurable, constraints ->
                val side = PageSide.roundToPx()
                val up = HeroTopGap.roundToPx()
                val court = measurable.measure(Constraints.fixed(constraints.maxWidth + 2 * side, constraints.maxHeight + up))
                layout(constraints.maxWidth, constraints.maxHeight) { court.place(-side, -up) }
            })
        Image(painterResource(R.drawable.y1_machine), null,
            Modifier.offset(x = bagLeft).layout { measurable, _ ->
                // Drawn BagLift higher than its space, so the bag rises into the header band.
                val image = measurable.measure(Constraints.fixed(bagWidth.roundToPx(), bagHeight.roundToPx()))
                layout(image.width, (bagHeight - BagLift + 16.dp).roundToPx()) { image.place(0, -BagLift.roundToPx()) }
            },
            contentScale = ContentScale.Fit, alpha = if (connected) 1f else .55f, colorFilter = if (connected) null else GreyBag)
        // Only the part below the header takes taps, so the settings button stays reachable.
        Box(Modifier.offset(x = bagLeft).size(bagWidth, bagHeight - BagLift)
            .clickable(role = Role.Button, onClick = onConnect)
            .semantics { contentDescription = if (connected) "View Y1 connection" else "Connect to your Y1" })
        val readingWidth = (column - 12.dp).coerceIn(120.dp, 168.dp)
        Column(Modifier.width(column).heightIn(min = bagHeight - BagLift),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            if (connected) {
                Spacer(Modifier.height(4.dp))
                BatteryReading(link, readingWidth, sport)
                Column(Modifier.offset(y = (-4).dp).clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClickLabel = "View Y1 connection", onClick = onConnect)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    // Grey text on the court measured under 3.5:1 contrast.
                    Text(link.connected.orEmpty(), style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    LinkPill(link, sport, backdrop, Modifier.padding(top = 3.dp))
                }
            } else {
                Spacer(Modifier.height(4.dp))
                // An invisible copy of the reading and the name holds their space, so the pill sits where the
                // Connected pill does and the button stands in for the reading above it.
                Box(contentAlignment = Alignment.Center) {
                    Column(Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics {},
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        BatteryReading(link, readingWidth, sport)
                        Text(" ", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    }
                    if (link.pending == null && link.radio != Radio.Missing) ConnectButton(onConnect, Modifier)
                }
                LinkPill(link, sport, backdrop, Modifier.offset(y = (-4).dp).padding(top = 3.dp, bottom = 2.dp))
            }
        }
    }
}

private val TileGap = 10.dp

private val TileLedge = 4.dp

private val PageSide = 18.dp

private val HeroTopGap = 4.dp

private val SelectionLift = 14.dp

private val SelectionPad = 6.dp

private val LineGap = 18.dp

private val TightGaps = 16.dp

private val BagLift = 26.dp

// The image is 568 × 600 px. BagCentre is the centre of the bag body as a share of the width. The straps are to its
// right.
private const val BagAspect = 568f / 600f

private const val BagCentre = .42f

// The middle of the bag's base, as a share of the image height.
private const val BagFoot = .93f

private fun heroBagWidth(width: Dp, height: Dp) =
    minOf(width * .62f, 275.dp, (height - 16.dp + BagLift).coerceAtLeast(0.dp) * BagAspect)

private fun heroFullHeight(width: Dp) = heroBagWidth(width, Dp.Infinity) / BagAspect - BagLift + 16.dp

private val GreyBag = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

@Composable
private fun BatteryReading(link: LinkState, width: Dp, sport: Sport) {
    val colors = MaterialTheme.colorScheme
    val percent = link.batteryPercent.takeIf { link.connected != null }
    val label = percent?.let { "$it%" } ?: "—"
    val base = NumberStyle.Hero
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val baseSize = with(density) { base.fontSize.toDp() }
    val iconSlot = baseSize * .76f
    // Room for a two-digit percentage until the first reading arrives.
    val sizingLabel = if (percent != null) label else "00%"
    val sizingText = buildAnnotatedString {
        append(sizingLabel)
        addStyle(NumberStyle.BatteryDigits, 0, sizingLabel.length - 1)
        addStyle(NumberStyle.BatteryPercent, sizingLabel.length - 1, sizingLabel.length)
    }
    val textWidth = with(density) { measurer.measure(sizingText, base).size.width.toDp() }
    val scale = width / (iconSlot + textWidth)
    val style = base.copy(fontSize = base.fontSize * scale, lineHeight = base.lineHeight * scale)
    val resolvedTypeface by LocalFontFamilyResolver.current.resolve(style.fontFamily, style.fontWeight ?: FontWeight.Normal)
    val textPx = with(density) { style.fontSize.toPx() }
    val inkSample = sizingLabel.trimEnd('%')
    // Align the cap and the base to the bounds of the painted glyphs.
    val ink = remember(resolvedTypeface, textPx, inkSample) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = resolvedTypeface as Typeface
            textSize = textPx
        }
        Rect().also { paint.getTextBounds(inkSample, 0, inkSample.length, it) }
    }
    val reading = buildAnnotatedString {
        append(label)
        if (percent != null) {
            addStyle(NumberStyle.BatteryDigits, 0, label.length - 1)
            addStyle(NumberStyle.BatteryPercent, label.length - 1, label.length)
        }
    }
    Row(Modifier.semantics(mergeDescendants = true) {}) {
        Box(Modifier.width(iconSlot * scale).alignBy { -ink.top }, contentAlignment = Alignment.Center) {
            BatteryGauge(percent, sport, Modifier.size(baseSize * scale * .43f, with(density) { ink.height().toDp() }))
        }
        Text(reading, Modifier.alignByBaseline(), style = style,
            color = if (percent != null) colors.onSurface else colors.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
internal fun BatteryGauge(percent: Int?, sport: Sport, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val frame = colors.onSurface
    val charge = when {
        percent != null && percent < 20 -> colors.error
        sport == Sport.Padel -> colors.bluetooth
        else -> colors.success
    }
    Canvas(modifier.semantics { contentDescription = "Battery" }) {
        val w = size.width
        val h = size.height
        val top = h * .09f
        val line = w * .07f
        val halfLine = line / 2
        val body = Path().apply {
            addRoundRect(RoundRect(halfLine, top + halfLine, w - halfLine, h - halfLine,
                CornerRadius(w * .16f - halfLine)))
        }
        val terminal = Path().apply {
            addRoundRect(RoundRect(w * .33f, halfLine, w * .67f, top + 2 * line, CornerRadius(line)))
        }
        val casing = Path.combine(PathOperation.Union, body, terminal)
        drawPath(casing, colors.surface)
        drawPath(casing, frame, style = Stroke(width = line, join = StrokeJoin.Round))
        if (percent == null) {
            val mid = (top + h) / 2
            drawLine(frame, Offset(w * .35f, mid), Offset(w * .65f, mid), line, StrokeCap.Round)
        } else {
            val inset = 2 * line
            val fillHeight = (h - top - 2 * inset) * percent.coerceIn(0, 100) / 100f
            drawRoundRect(charge, Offset(inset, h - inset - fillHeight), Size(w - 2 * inset, fillHeight),
                CornerRadius(line))
        }
    }
}

@Composable
private fun LinkPill(link: LinkState, sport: Sport, backdrop: CourtBackdrop?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val connected = link.connected != null
    val (label, content) = when {
        connected -> "Connected" to colors.onSurface
        link.pending != null -> "Connecting…" to colors.bluetooth
        else -> "Disconnected" to colors.onSurfaceVariant
    }
    val iconTint = if (sport == Sport.Padel) colors.bluetooth else colors.success
    val style = MaterialTheme.typography.titleSmall
    FrostedPill(backdrop, modifier) {
        // An invisible copy of the Connected content sets the size, so the pill is the same size in every state.
        // "Disconnected" only fits without a marker.
        Box(contentAlignment = Alignment.Center) {
            Row(Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics {},
                verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Connected", style = style, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    connected -> Icon(Icons.Rounded.BluetoothConnected, null, Modifier.size(18.dp), tint = iconTint)
                    // On its own layer, so the spinner redraws nothing else.
                    link.pending != null -> CircularProgressIndicator(Modifier.size(13.dp).graphicsLayer(),
                        color = content, strokeWidth = 2.dp)
                }
                if (connected || link.pending != null) Spacer(Modifier.width(6.dp))
                Text(label, style = style, color = content, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ConnectButton(onConnect: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Button(onConnect,
        modifier.heightIn(min = 56.dp)
            .shadow(8.dp, shape)
            .background(Brush.verticalGradient(listOf(colors.homeConnectSheen, colors.homeConnect)), shape)
            .border(1.dp, Brush.verticalGradient(listOf(colors.homeConnectRim,
                colors.homeConnectRim.copy(alpha = colors.homeConnectRim.alpha * .35f))), shape),
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = colors.onHomeConnect),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
        Icon(Icons.Rounded.Bluetooth, null, Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text("Connect machine", style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun TileImage(@DrawableRes artwork: Int) {
    Image(painterResource(artwork), contentDescription = null,
        modifier = Modifier.aspectRatio(2.25f), contentScale = ContentScale.Crop)
}

@Composable
private fun LibraryTile(title: String, description: String, modifier: Modifier, click: () -> Unit,
    artworkBottomPadding: Dp = 0.dp, artwork: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(description, modifier = Modifier.offset(y = (-3).dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Box(Modifier.fillMaxWidth().weight(1f).padding(top = 3.dp, bottom = artworkBottomPadding),
                contentAlignment = Alignment.BottomCenter) {
                artwork()
            }
        }
    }
    val interactions = remember { MutableInteractionSource() }
    val press by rememberPressProgress(interactions)
    val ledgePx = with(LocalDensity.current) { TileLedge.toPx() }
    Box(modifier.aspectRatio(5f / 4f).tileShadow(shape, colors.tileShadow)) {
        Box(Modifier.matchParentSize().padding(top = TileLedge)
            .background(Brush.verticalGradient(listOf(colors.tileLedge, colors.tileLedgeFoot)), shape))
        Surface(onClick = click,
            modifier = Modifier.matchParentSize().padding(bottom = TileLedge)
                .graphicsLayer { translationY = ledgePx * press },
            shape = shape, color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
            interactionSource = interactions, content = content)
    }
}

private fun Modifier.tileShadow(shape: Shape, color: Color) = drawWithCache {
    val side = TileShadowInset.toPx()
    val top = size.height * .4f
    val outline = shape.createOutline(Size(size.width - 2 * side, size.height - top), layoutDirection, this)
    val paint = androidx.compose.ui.graphics.Paint().apply {
        asFrameworkPaint().apply {
            this.color = android.graphics.Color.TRANSPARENT
            setShadowLayer(TileShadowBlur.toPx(), 0f, TileShadowDrop.toPx(), color.toArgb())
        }
    }
    onDrawBehind { translate(side, top) { drawIntoCanvas { it.drawOutline(outline, paint) } } }
}

private val TileShadowBlur = 9.dp

private val TileShadowDrop = 4.dp

private val TileShadowInset = 3.dp

@Preview(showBackground = true, widthDp = 410, heightDp = 860)
@Composable private fun HomePreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    val preset = Preset("D1", "Toss", "Basic", emptyList(), listOf(SessionVisit(3)), BagPosition.CLOSE,
        listOf(BasicShot(2, 60, 0, 3)))
    Home(LinkState(radio = Radio.On), selectionOf(null, preset), 2, 1, false, {}, {}, {}, {}, {}, {}, {}, {})
} }

@Preview(showBackground = true, widthDp = 410, heightDp = 860)
@Composable private fun HomeConnectedPreview() = AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) {
    val drill = Drill("Cross court", steps = listOf(Step(3), Step(7), Step(3, feed = 5)))
    Home(LinkState(radio = Radio.On, connected = "NESP-5101", batteryPercent = 50), selectionOf(drill, null), 3, 0, false,
        {}, {}, {}, {}, {}, {}, {}, {})
} }
