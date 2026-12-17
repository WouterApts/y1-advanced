package y1.advanced.app.ui.components

import y1.advanced.app.ui.theme.PageTitleStyles
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@Composable
internal fun Modifier.headerBand(showDivider: Boolean = false): Modifier {
    val colors = MaterialTheme.colorScheme
    val inset = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
    return drawBehind {
        drawRect(colors.surface, Offset(0f, -inset), Size(size.width, size.height + inset))
        if (showDivider) {
            val edge = 1.dp.roundToPx().toFloat()
            drawRect(colors.outlineVariant.copy(alpha = .7f), Offset(0f, size.height - edge), Size(size.width, edge))
        }
    }
}

/** [titleScale] shrinks a [section] page's title, and [actionGap] keeps it clear of [action]. */
@Composable
fun PageTitle(title: String, back: () -> Unit, section: String? = null, titleBadge: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier, onTitleClick: (() -> Unit)? = null, titleScale: Float = 1f, actionGap: Dp = 0.dp,
    action: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(end = 12.dp, bottom = if (section != null) 6.dp else 0.dp).heightIn(min = 58.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        Column(Modifier.weight(1f)) {
            if (section != null) {
                Text(section, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val rename = if (onTitleClick == null) Modifier else Modifier.clip(MaterialTheme.shapes.extraSmall)
                .clickable(onClickLabel = "Rename", role = Role.Button, onClick = onTitleClick)
            Row(rename, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f, fill = false)) {
                    if (section == null) Text(title, style = MaterialTheme.typography.headlineSmall)
                    else FittedTitle(title, titleScale)
                }
                titleBadge?.let { Spacer(Modifier.width(10.dp)); it() }
            }
        }
        Spacer(Modifier.width(actionGap))
        action()
    }
}

@Composable
internal fun FittedTitle(title: String, scale: Float = 1f, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val styles = remember(scale) {
        PageTitleStyles.map { it.copy(fontSize = it.fontSize * scale, lineHeight = it.lineHeight * scale) }
    }
    BoxWithConstraints(modifier) {
        val fitted = styles.firstOrNull {
            !measurer.measure(title, it, maxLines = 2, constraints = constraints).hasVisualOverflow
        } ?: styles.last()
        val wraps = measurer.measure(title, fitted, maxLines = 2, constraints = constraints).lineCount > 1
        val style = if (wraps) fitted.copy(lineHeight = fitted.fontSize * TwoLineTitleSpacing) else fitted
        Text(title, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private const val TwoLineTitleSpacing = 1.04f

@Composable
fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

@Composable
fun Caption(text: AnnotatedString, modifier: Modifier = Modifier) {
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}
