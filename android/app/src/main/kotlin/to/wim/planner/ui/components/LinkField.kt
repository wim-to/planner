package to.wim.planner.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import to.wim.planner.data.model.Links

/**
 * A long text (an event's description, a task's notes) whose web addresses can be tapped. With an
 * address in it, the text shows as it is with the addresses as links; a tap on the text outside a
 * link edits it (a [PlainField]), and leaving the field shows it again. Without one it is a
 * [PlainField] as before. Not [enabled]: only shown.
 */
@Composable
fun LinkField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minLines: Int = 1,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val parts = remember(value) { Links.split(value) }
    if (!editing && parts.any { it.url != null }) {
        val context = LocalContext.current
        val linkStyle = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
        val text = remember(parts, linkStyle) {
            buildAnnotatedString {
                for (part in parts) {
                    val url = part.url
                    if (url == null) append(part.text)
                    else withLink(LinkAnnotation.Url(url, linkStyle) { context.openWeb(url) }) { append(part.text) }
                }
            }
        }
        // The links are drawn above the text and take their own taps first; any other tap edits.
        Box(
            modifier
                .heightIn(min = 48.dp)
                .clickable(enabled = enabled, onClickLabel = placeholder) { editing = true }
                .padding(vertical = 16.dp)
                .semantics { contentDescription = "$placeholder: $text" },
        ) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, minLines = minLines)
        }
        return
    }
    if (!editing) {
        PlainField(value, onValueChange, placeholder, modifier, enabled = enabled, singleLine = false, minLines = minLines)
        return
    }
    // Editing after a tap: the cursor at the end, and leaving the field shows the links again.
    val focus = remember { FocusRequester() }
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    var focused by remember { mutableStateOf(false) }
    PlainTextField(
        field,
        { field = it; if (it.text != value) onValueChange(it.text) },
        placeholder,
        modifier.focusRequester(focus).onFocusChanged {
            if (focused && !it.isFocused) editing = false
            focused = it.isFocused
        },
        minLines = minLines,
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
