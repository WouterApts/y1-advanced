package y1.advanced.app.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import y1.advanced.app.ui.theme.NoteFoldSize
import y1.advanced.app.ui.theme.NotePaperShape

/** Always four lines, and scrolls beyond that, so a long note does not push the dialog's buttons down. */
@Composable
internal fun DrillNoteField(note: TextFieldState, focus: Boolean) {
    val requester = remember { FocusRequester() }
    DialogTextField(note, "Note", Modifier.focusRequester(requester),
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 4, maxHeightInLines = 4),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
    LaunchedEffect(focus) { if (focus) requester.requestFocus() }
}

/** Draw in the right padding, keeping the full text width when the note starts scrolling. */
@Composable
internal fun Modifier.noteScrollbar(scroll: ScrollState): Modifier {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    return drawWithContent {
        drawContent()
        val range = scroll.maxValue
        if (range <= 0 || range == Int.MAX_VALUE) return@drawWithContent
        val width = 3.dp.toPx()
        val x = size.width + 8.dp.toPx()
        val height = size.height
        val thumb = (height * height / (height + range)).coerceAtLeast(16.dp.toPx()).coerceAtMost(height)
        val top = (height - thumb) * scroll.value / range
        drawLine(ink.copy(alpha = .14f), Offset(x, 0f), Offset(x, height), width, StrokeCap.Round)
        drawLine(ink.copy(alpha = .72f), Offset(x, top), Offset(x, top + thumb), width, StrokeCap.Round)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DrillNoteDialog(name: String, note: String, onDismiss: () -> Unit) {
    val scroll = rememberScrollState()
    val colors = MaterialTheme.colorScheme
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().drawBehind {
            drawOutline(NotePaperShape.createOutline(size, layoutDirection, this), colors.surface)
            val fold = NoteFoldSize.toPx()
            val left = size.width - fold
            val top = size.height - fold
            val radius = 4.dp.toPx()
            val flap = Path().apply {
                moveTo(left, size.height)
                lineTo(left, top + radius)
                quadraticTo(left, top, left + radius, top)
                lineTo(size.width, top)
                close()
            }
            drawPath(flap, colors.surfaceContainerHighest)
        }.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)) {
            Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(16.dp))
            Text(note, Modifier.fillMaxWidth().weight(1f, fill = false).noteScrollbar(scroll)
                .verticalScroll(scroll), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            Box(Modifier.align(Alignment.End).padding(top = 16.dp, end = 4.dp)) {
                TextButton(onDismiss) { ButtonLabel("Close") }
            }
        }
    }
}
