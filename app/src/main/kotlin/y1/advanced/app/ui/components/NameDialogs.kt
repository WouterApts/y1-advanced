package y1.advanced.app.ui.components

import y1.advanced.app.data.Drill
import y1.advanced.app.data.DrillNameMaxLength
import y1.advanced.app.data.TagLibrary
import y1.advanced.app.data.cleanTags
import y1.advanced.app.ui.drill.BagCourt
import y1.advanced.app.ui.drill.SideViewHeight
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.unit.dp

/**
 * A text field whose text scrolls when the cursor handle is dragged past either edge. The value-based field does not
 * do this.
 */
@Composable
internal fun NameField(state: TextFieldState, label: String, isError: Boolean, supportingText: (@Composable () -> Unit)?,
    maxLength: Int? = null) {
    val length = state.text.length
    // Show the count once the name gets near the limit, unless a message already takes the line.
    val counter: (@Composable () -> Unit)? = if (maxLength != null && length >= maxLength - CountFrom) {
        { Text("$length / $maxLength", Modifier.fillMaxWidth(), textAlign = TextAlign.End) }
    } else null
    DialogTextField(state, label, isError = isError, supportingText = supportingText ?: counter,
        inputTransformation = maxLength?.let { remember(it) { NoLongerThan(it) } })
}

/** How many characters before the limit the count appears. */
private const val CountFrom = 10

/**
 * Refuses an edit that makes the text longer than [max]. Unlike Compose's maxLength, an older name that is already
 * longer can still be shortened.
 */
private class NoLongerThan(private val max: Int) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        if (length > max && length > originalText.length) revertAllChanges()
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun DialogTextField(state: TextFieldState, label: String, modifier: Modifier = Modifier,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.SingleLine, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    isError: Boolean = false, supportingText: (@Composable () -> Unit)? = null,
    inputTransformation: InputTransformation? = null) {
    val interactions = remember { MutableInteractionSource() }
    val scrollState = rememberScrollState()
    val colors = OutlinedTextFieldDefaults.colors()
    // Leave room for the floating label above the border, so a scrolling parent does not clip it.
    BasicTextField(state, modifier.fillMaxWidth().padding(top = 8.dp), inputTransformation = inputTransformation,
        lineLimits = lineLimits, keyboardOptions = keyboardOptions,
        textStyle = LocalTextStyle.current.copy(color = MaterialTheme.colorScheme.onSurface),
        scrollState = scrollState, interactionSource = interactions,
        cursorBrush = SolidColor(if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary),
        decorator = { inner ->
            val singleLine = lineLimits == TextFieldLineLimits.SingleLine
            OutlinedTextFieldDefaults.DecorationBox(state.text.toString(), innerTextField = {
                if (singleLine) inner()
                else Box(Modifier.fillMaxWidth().noteScrollbar(scrollState), propagateMinConstraints = true) { inner() }
            }, enabled = true, singleLine = singleLine,
                visualTransformation = VisualTransformation.None, interactionSource = interactions, isError = isError,
                label = { Text(label) }, supportingText = supportingText, colors = colors)
        })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OutlinedActionField(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier,
    clickLabel: String? = null, description: String? = null, content: @Composable () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    Box(modifier.fillMaxWidth().padding(top = 8.dp)
        .clickable(interactions, indication = null, role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
        .then(if (description == null) Modifier else Modifier.clearAndSetSemantics { contentDescription = description }),
        propagateMinConstraints = true) {
        // Keep the label on the outline even when the action is "Add".
        OutlinedTextFieldDefaults.DecorationBox(" ", innerTextField = content, enabled = true, singleLine = false,
            visualTransformation = VisualTransformation.None, interactionSource = interactions,
            label = { Text(label) }, trailingIcon = { Icon(icon, null) }, colors = OutlinedTextFieldDefaults.colors())
    }
}

@Composable
internal fun DrillNameDialog(current: String, taken: (String) -> Boolean, close: () -> Unit, save: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val name = rememberSaveable(saver = TextFieldState.Saver) { TextFieldState(current, TextRange(0, current.length)) }
    val duplicate = name.text.isNotBlank() && taken(name.text.trim().toString())
    AlertDialog(onDismissRequest = close, containerColor = colors.surface, title = { Text("Rename drill") }, text = {
        NameField(name, "Drill name", duplicate,
            supportingText = if (duplicate) ({ Text("You already have a drill with this name.") }) else null,
            maxLength = DrillNameMaxLength)
    }, confirmButton = {
        Button({ save(name.text.trim().toString()) }, enabled = name.text.isNotBlank() && !duplicate) { ButtonLabel("Save") }
    }, dismissButton = { DialogDismissButton("Cancel", close) })
}

@Composable
fun SaveDrillDialog(drill: Drill, suggested: String, taken: (String) -> Boolean, showPosition: Boolean = true,
    tagLibrary: TagLibrary = TagLibrary.None, title: String = "Save drill", confirmLabel: String = "Save drill",
    askTags: Boolean = true, close: () -> Unit, save: (Drill) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val name = rememberSaveable(drill.id, title, saver = TextFieldState.Saver) {
        TextFieldState(suggested, TextRange(0, suggested.length))
    }
    val note = rememberSaveable(drill.id, title, saver = TextFieldState.Saver) { TextFieldState(drill.note) }
    var addingNote by rememberSaveable(drill.id, title) { mutableStateOf(false) }
    var selectedTags by rememberSaveable(drill.id, title) { mutableStateOf(ArrayList(cleanTags(drill.tags))) }
    var pickingTags by rememberSaveable(drill.id, title) { mutableStateOf(false) }
    val duplicate = name.text.isNotBlank() && taken(name.text.toString())
    // Hide the dialog while the tag sheet is open, and measure it again when it comes back. A dialog kept open behind
    // the sheet is cut off when the tags field grows a line.
    if (!pickingTags) AlertDialog(onDismissRequest = close, containerColor = colors.surface, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NameField(name, "Drill name", duplicate,
                supportingText = if (duplicate) ({ Text("You already have a drill with this name.") }) else null,
                maxLength = DrillNameMaxLength)
            if (showPosition) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Bag position", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(drill.placementLabel, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                val courtHeight = if (drill.customBag != null || drill.placement.x != 0f) SideViewHeight else SideViewHeight + 16.dp
                BagCourt(drill.placement, Modifier.fillMaxWidth().height(courtHeight), customBag = drill.customBag)
            }
            if (askTags) TagsField(selectedTags, { pickingTags = true })
            if (addingNote || drill.note.isNotBlank()) {
                DrillNoteField(note, focus = addingNote)
            } else OutlinedActionField("Note", AdvancedIcons.Note, { addingNote = true }) {
                Text("Add note", color = colors.onSurfaceVariant)
            }
        }
    }, confirmButton = {
        Button({
            save(drill.copy(name = name.text.trim().toString(),
                tags = cleanTags(selectedTags), note = note.text.trim().toString()))
        }, enabled = name.text.isNotBlank() && !duplicate) { ButtonLabel(confirmLabel) }
    },
        dismissButton = { DialogDismissButton("Cancel", close) })
    if (pickingTags) {
        TagSheet(tagLibrary, selectedTags) { chosen ->
            selectedTags = ArrayList(chosen)
            pickingTags = false
        }
    }
}

@Composable
internal fun UnsavedChangesDialog(canSave: Boolean, onSave: () -> Unit, onDiscard: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (canSave) "Save changes?" else "Discard changes?") },
        confirmButton = {
            if (canSave) TextButton(onSave) { ButtonLabel("Save") }
            else TextButton(onDiscard) { ButtonLabel("Discard") }
        },
        dismissButton = {
            if (canSave) DialogDismissButton("Discard", onDiscard)
            else DialogDismissButton("Keep editing", onDismiss)
        }
    )
}

@Composable
internal fun TrainingNameDialog(title: String, confirmLabel: String, suggested: String, taken: (String) -> Boolean,
    close: () -> Unit, save: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val name = rememberSaveable(title, saver = TextFieldState.Saver) { TextFieldState(suggested, TextRange(0, suggested.length)) }
    val duplicate = name.text.isNotBlank() && taken(name.text.toString())
    AlertDialog(onDismissRequest = close, containerColor = colors.surface, title = { Text(title) }, text = {
        NameField(name, "Training name", duplicate,
            supportingText = if (duplicate) ({ Text("You already have a training with this name.") }) else null)
    }, confirmButton = {
        Button({ save(name.text.trim().toString()) }, enabled = name.text.isNotBlank() && !duplicate) { ButtonLabel(confirmLabel) }
    }, dismissButton = { DialogDismissButton("Cancel", close) })
}
