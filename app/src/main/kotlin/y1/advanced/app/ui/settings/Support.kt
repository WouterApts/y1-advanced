package y1.advanced.app.ui.settings

import y1.advanced.app.ui.components.ButtonLabel
import y1.advanced.app.R
import y1.advanced.app.devtools.PreviewDialogKeys
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

// Red minus blue isolates the heart, since the cup is grayscale.
private fun heartTint(color: Color): ColorFilter {
    val original = Color(255, 90, 22)
    val contrast = original.red - original.blue
    val red = (color.red - original.red) / contrast
    val green = (color.green - original.green) / contrast
    val blue = (color.blue - original.blue) / contrast
    return ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        1 + red, 0f, -red, 0f, 0f,
        green, 1f, -green, 0f, 0f,
        blue, 0f, 1 - blue, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )))
}

@Composable
internal fun SupportButton(modifier: Modifier = Modifier, label: String = "Support", beforeOpening: () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    OutlinedButton(onClick = {
        beforeOpening()
        uriHandler.openUri("https://ko-fi.com/wouterapts/?hidefeed=true&widget=true&embed=true")
    }, modifier = modifier.heightIn(min = 44.dp), shape = CircleShape,
        border = BorderStroke(1.dp, colors.outlineVariant),
        contentPadding = PaddingValues(horizontal = 14.dp)) {
        Image(painterResource(R.drawable.support_kofi), null, Modifier.size(width = 28.dp, height = 22.dp),
            colorFilter = remember(colors.primary) { heartTint(colors.primary) })
        Spacer(Modifier.width(6.dp))
        ButtonLabel(label, color = colors.primary, style = MaterialTheme.typography.labelLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SupportSheet(dismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface) {
        PreviewDialogKeys()
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Enjoying Y1 Advanced?", Modifier.semantics { heading() }, style = type.headlineSmall)
            Text("If you’ve found the app useful, you can buy me a coffee to support its development.",
                style = type.bodyLarge)
            Text("This won't pop up again!", color = colors.onSurfaceVariant, style = type.bodySmall)
            SupportButton(Modifier.fillMaxWidth(), label = "Buy me a coffee", beforeOpening = dismiss)
            TextButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) { ButtonLabel("No thanks", color = colors.onSurfaceVariant) }
        }
    }
}
