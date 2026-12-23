package y1.advanced.app.ui.home

import y1.advanced.app.ui.theme.easedHorizontalGradient
import y1.advanced.app.data.Sport
import y1.advanced.app.ui.components.AdvancedIcons
import y1.advanced.app.ui.components.FeatureTip
import y1.advanced.app.ui.components.icon
import y1.advanced.app.ui.components.rememberPressProgress
import y1.advanced.app.ui.theme.SportBadgeStyle
import y1.advanced.app.ui.theme.sportAccent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * The first thing a new user sees: a sport to pick before anything else. It closes only by picking one. Home then points
 * out where to change it, with [SportTip].
 */
@Composable
internal fun WelcomeDialog(choose: (Sport) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Dialog({}, DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false,
        usePlatformDefaultWidth = false)) {
        Surface(ChoiceDialogWidth, shape = MaterialTheme.shapes.extraLarge, color = colors.surface) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                val mark = remember(colors.onSurface) { AdvancedIcons.y1Mark(colors.onSurface) }
                Image(mark, null, Modifier.size(61.dp, 44.dp))
                Spacer(Modifier.height(18.dp))
                Text("Welcome to Y1 Advanced!", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall, color = colors.onSurface, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("Pick your sport", style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                Spacer(Modifier.height(22.dp))
                SportChoices(null, choose)
            }
        }
    }
}

/** Shown once, after the first sport is picked: [target] is the logo and sport name at the top of Home. */
@Composable
internal fun SportTip(target: Rect, open: () -> Unit, done: () -> Unit) {
    BackHandler { done() }
    FeatureTip(target, "Switch sports any time", "Tap here to change between tennis, padel and pickleball.",
        "Change sport", open, done)
}

@Composable
internal fun SportDialog(current: Sport, choose: (Sport) -> Unit, dismiss: () -> Unit) {
    Dialog(dismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(ChoiceDialogWidth.semantics { paneTitle = "Change sport" }, shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface) {
            SportChoices(current, choose, Modifier.padding(20.dp))
        }
    }
}

private val ChoiceDialogWidth = Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(horizontal = 16.dp)

@Composable
private fun SportChoices(current: Sport?, choose: (Sport) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Sport.entries.forEachIndexed { index, sport ->
            val rise = remember { Animatable(0f) }
            LaunchedEffect(Unit) { rise.animateTo(1f, tween(260, delayMillis = 40 + index * 55, easing = FastOutSlowInEasing)) }
            val lift = with(LocalDensity.current) { 14.dp.toPx() }
            SportChoice(sport, sport == current, Modifier.fillMaxWidth().graphicsLayer {
                alpha = rise.value
                translationY = lift * (1f - rise.value)
            }) { choose(sport) }
        }
    }
}

@Composable
internal fun SportChoice(sport: Sport, current: Boolean, modifier: Modifier, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val accent = colors.sportAccent(sport)
    val shape = MaterialTheme.shapes.large
    val interactions = remember { MutableInteractionSource() }
    val press by rememberPressProgress(interactions)
    val ledgePx = with(LocalDensity.current) { ChoiceLedge.toPx() }
    val face = lerp(colors.surface, accent, if (current) .1f else .035f)
    Box(modifier.semantics { selected = current }) {
        Box(Modifier.matchParentSize().padding(top = ChoiceLedge)
            .background(accent.copy(alpha = if (current) 1f else .55f), shape))
        Surface(choose, Modifier.fillMaxWidth().padding(bottom = ChoiceLedge)
                .graphicsLayer { translationY = ledgePx * press },
            shape = shape, color = face,
            border = if (current) BorderStroke(2.dp, accent) else BorderStroke(1.dp, accent.copy(alpha = .3f)),
            interactionSource = interactions) {
            Box {
                Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomEnd) {
                    Box(Modifier.offset(x = 10.dp).fillMaxHeight().aspectRatio(2.25f, matchHeightConstraintsFirst = true)
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            drawRect(Brush.easedHorizontalGradient(0f to Color.Transparent, .5f to Color.Black),
                                blendMode = BlendMode.DstIn)
                        }) {
                        TileArtwork(TileGround.Court, sport)
                    }
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(start = 14.dp, end = 12.dp, top = 10.dp,
                    bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(50.dp).background(accent.copy(alpha = if (current) .16f else .1f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(sport.icon, null, Modifier.size(32.dp), tint = accent)
                        if (current) {
                            Box(Modifier.align(Alignment.BottomEnd).offset(4.dp, 4.dp).size(24.dp)
                                .background(face, CircleShape).padding(2.5.dp).background(accent, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Check, "Selected", Modifier.size(15.dp), tint = colors.surface)
                            }
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(sport.label, Modifier.weight(1f), style = SportNameStyle, color = accent, maxLines = 1)
                }
            }
        }
    }
}

private val ChoiceLedge = 4.dp

private val SportNameStyle = SportBadgeStyle.copy(fontSize = 22.sp, lineHeight = 26.sp)
