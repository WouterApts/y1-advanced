package y1.advanced.app.ui.settings

import y1.advanced.app.data.TagLibrary
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.TagEditDialog
import y1.advanced.app.ui.components.headerBand
import y1.advanced.app.ui.theme.AdvancedTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/** Settings › Tags: rename, merge and delete tags. */
@Composable
internal fun ManageTags(library: TagLibrary, back: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val tags = library.tags
    Column(Modifier.fillMaxSize()) {
        PageTitle("Tags", back, modifier = Modifier.headerBand(list.canScrollBackward))
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 16.dp)) {
            if (tags.isEmpty()) item(key = "empty") {
                Text("No tags yet", Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
                    style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            }
            itemsIndexed(tags, key = { _, tag -> tag.lowercase() }) { i, tag ->
                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = colors.outlineVariant)
                TagRow(tag, library.uses(tag)) { editing = tag }
            }
        }
    }
    editing?.let { tag ->
        TagEditDialog(tag, tags, library.uses(tag), close = { editing = null },
            save = { name -> library.rename(tag, name); editing = null },
            delete = { library.delete(tag); editing = null })
    }
}

@Composable
private fun TagRow(tag: String, uses: Int, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Edit tag", onClick = open)
        .heightIn(min = 56.dp).padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tag, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(12.dp))
        Caption(if (uses == 1) "1 drill" else "$uses drills")
    }
}

@Preview(showBackground = true, widthDp = 410, heightDp = 860)
@Composable
private fun ManageTagsPreview() = AdvancedTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        ManageTags(TagLibrary.of(listOf("Footwork", "Baseline", "Backhand", "Lob", "Net", "Warmup", "Topspin")), back = {})
    }
}
