package to.wim.planner.ui.dialogs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.Attachment
import to.wim.planner.data.model.EventExtras
import to.wim.planner.data.model.GuestRights
import to.wim.planner.ui.Format
import to.wim.planner.ui.OptionSearch
import to.wim.planner.ui.components.CheckSwitch
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.components.ErrorText
import to.wim.planner.ui.components.FormIndent
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.PlainField
import to.wim.planner.ui.components.SheetRow
import to.wim.planner.ui.components.Tile
import java.time.Instant
import java.time.ZoneId

private val Note = PaddingValues(start = FormIndent, end = 16.dp, top = 4.dp, bottom = 12.dp)

/** The files of an event over a rotation. */
internal val AttachmentsSaver = listSaver<List<Attachment>, String>(
    save = { list -> list.flatMap { listOf(it.url, it.title, it.mimeType.orEmpty()) } },
    restore = { flat -> flat.chunked(3).map { Attachment(it[0], it[1], it[2].ifEmpty { null }) } },
)

internal val RightsSaver = listSaver<GuestRights, Boolean>(save = { listOf(it.modify, it.invite, it.see) }, restore = { GuestRights(it[0], it[1], it[2]) })

/**
 * The time zone an event is planned in ([zone]), under its date and times, which are on that zone's
 * clock. While that clock differs from this phone's ([device]), the times here stand below.
 */
@Composable
internal fun ZoneRow(zone: String, device: ZoneId, start: Long, end: Long, onChoose: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(R.string.event_time_zone)
    FormRow(Icons.Outlined.Public, onClick = { open = true }, onClickLabel = label) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(EventExtras.zoneName(zone, start), style = MaterialTheme.typography.bodyLarge)
        }
    }
    val own = EventExtras.zone(zone) ?: device
    if (EventExtras.zoneDiffers(own, device, start, end)) {
        val first = Instant.ofEpochMilli(start).atZone(device).toLocalDate()
        val last = Instant.ofEpochMilli(end).atZone(device).toLocalDate()
        val until = (if (last == first) "" else Format.dayMedium(last) + " ") + Format.time(end)
        Tile(padding = Note) {
            Text(
                stringResource(R.string.event_own_time, "${Format.dayMedium(first)} ${Format.time(start)} – $until"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (!open) return
    // Hundreds of them, so a sheet with a search field and a list that draws only what is seen.
    InputSheet(title = label, onDismiss = { open = false }) {
        var query by rememberSaveable { mutableStateOf("") }
        val zones = remember(zone, device, start) { EventExtras.zones(device.id, zone).map { it to EventExtras.zoneName(it, start) } }
        val shown = remember(zones, query) { OptionSearch.filter(zones, zones.map { it.second }, query) }
        SheetRow(Icons.Rounded.Search) { PlainField(query, { query = it }, stringResource(R.string.search), Modifier.weight(1f)) }
        if (shown.isEmpty()) Text(stringResource(R.string.search_no_results), Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.heightIn(max = 360.dp)) {
            items(shown, key = { it.first }) { (id, name) ->
                ListItem(
                    headlineContent = { Text(name) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.selectable(id == zone, role = Role.RadioButton, onClick = { open = false; onChoose(id) }),
                )
            }
        }
    }
}

/** Who sees the event: as the calendar shares it, everyone who sees the calendar, or only its guests. */
@Composable
internal fun VisibilityRow(value: String, onChoose: (String) -> Unit) {
    FormRow(Icons.Outlined.Visibility) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(stringResource(R.string.event_visibility), Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ConnectedChoice(
                options = EventExtras.VISIBILITIES,
                selected = value,
                optionLabel = {
                    stringResource(
                        when (it) {
                            EventExtras.PUBLIC -> R.string.event_visibility_public
                            EventExtras.PRIVATE -> R.string.event_visibility_private
                            else -> R.string.event_visibility_default
                        },
                    )
                },
                onChoose = onChoose,
            )
        }
    }
}

/** A video call for the event: a new Google Meet link, or the call it has ([name]). */
@Composable
internal fun MeetRow(name: String, on: Boolean, onChange: (Boolean) -> Unit) {
    FormRow(Icons.Outlined.Videocam, Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange)) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        CheckSwitch(on)
    }
}

/** What the guests may do (Google's guest permissions). */
@Composable
internal fun GuestRightsRows(rights: GuestRights, onChange: (GuestRights) -> Unit) {
    Tile(padding = PaddingValues(start = FormIndent, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
        Text(stringResource(R.string.guest_rights), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    RightRow(stringResource(R.string.guest_rights_modify), rights.modify) { onChange(EventExtras.withModify(rights, it)) }
    RightRow(stringResource(R.string.guest_rights_invite), rights.invite) { onChange(EventExtras.withInvite(rights, it)) }
    RightRow(stringResource(R.string.guest_rights_see), rights.see) { onChange(EventExtras.withSee(rights, it)) }
}

@Composable
private fun RightRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    FormRow(null, Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        CheckSwitch(on)
    }
}

/**
 * An event's attachments: a tap opens the file. While it can be edited files are chosen in Google's
 * own picker ([onPick], in the browser; [pickFailed]) or added by their Google Drive link; a link
 * holds no name, so the name of a new one (not in [saved]) can be typed.
 */
@Composable
internal fun AttachmentRows(files: List<Attachment>, saved: List<Attachment>, enabled: Boolean, onOpen: (String) -> Unit, pickFailed: Boolean, onPick: () -> Unit, onChange: (List<Attachment>) -> Unit) {
    if (!enabled && files.isEmpty()) return
    var text by rememberSaveable { mutableStateOf("") }
    val known = saved.map { it.url }.toSet()
    val names = mapOf(
        "document" to stringResource(R.string.attach_document),
        "spreadsheet" to stringResource(R.string.attach_spreadsheet),
        "presentation" to stringResource(R.string.attach_presentation),
        "form" to stringResource(R.string.attach_form),
        "drawing" to stringResource(R.string.attach_drawing),
        "file" to stringResource(R.string.attach_file),
    )
    files.forEachIndexed { i, f ->
        val icon = if (i == 0) Icons.Outlined.AttachFile else null
        val old = f.url in known || f.mimeType != null
        FormRow(icon, onClick = if (old) ({ onOpen(f.url) }) else null) {
            if (old) {
                Text(f.title.ifEmpty { f.url }, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                PlainField(f.title, { v -> onChange(files.map { if (it == f) it.copy(title = v) else it }) }, stringResource(R.string.attach_name), Modifier.weight(1f))
            }
            if (enabled) {
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = { onChange(files - f) }) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.attach_remove, f.title.ifEmpty { f.url }), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (!enabled || files.size >= EventExtras.MAX_ATTACHMENTS) return
    FormRow(if (files.isEmpty()) Icons.Outlined.AttachFile else null, onClick = onPick) {
        Text(stringResource(R.string.attach_pick), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
    if (pickFailed) Tile(padding = Note) { ErrorText(stringResource(R.string.attach_pick_failed)) }
    FormRow(null) {
        PlainField(
            text,
            { v ->
                // A pasted link is added at once.
                val link = if (v.length > text.length + 1) EventExtras.driveLink(v) else null
                if (link == null) {
                    text = v
                } else {
                    text = ""
                    if (files.none { it.url == link.url }) onChange(files + Attachment(link.url, names[link.kind].orEmpty()))
                }
            },
            stringResource(R.string.attach_add),
            Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        )
        val typed = EventExtras.driveLink(text)
        if (typed != null) {
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = {
                text = ""
                if (files.none { it.url == typed.url }) onChange(files + Attachment(typed.url, names[typed.kind].orEmpty()))
            }) { Icon(Icons.Rounded.Check, stringResource(R.string.action_ok), tint = MaterialTheme.colorScheme.primary) }
        }
    }
    if (text.isNotBlank() && EventExtras.driveLink(text) == null) {
        Tile(padding = Note) { ErrorText(stringResource(R.string.attach_invalid)) }
    }
}
