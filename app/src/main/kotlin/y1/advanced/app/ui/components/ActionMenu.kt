package y1.advanced.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** The small menu behind the ⋮ button of a drill card or a training. */
@Composable
internal fun ActionMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    DropdownMenu(expanded, onDismiss, shape = MaterialTheme.shapes.medium, containerColor = colors.surface,
        tonalElevation = 0.dp, shadowElevation = MenuShadow, border = BorderStroke(1.dp, colors.outlineVariant),
        content = content)
}

@Composable
internal fun ActionMenuItem(label: String, icon: ImageVector, onClick: () -> Unit, destructive: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val ink = if (destructive) colors.primary else colors.onSurface
    DropdownMenuItem(text = { Text(label) }, onClick = onClick, leadingIcon = { Icon(icon, null) },
        colors = MenuDefaults.itemColors(textColor = ink,
            leadingIconColor = if (destructive) colors.primary else colors.onSurfaceVariant))
}

@Composable
internal fun ActionMenuDivider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

/** Compose's popup window has room for a shadow up to 8 dp deep. It cuts off a deeper shadow. */
private val MenuShadow = 8.dp
