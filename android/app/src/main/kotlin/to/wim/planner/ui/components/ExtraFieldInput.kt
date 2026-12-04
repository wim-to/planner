package to.wim.planner.ui.components

import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.platform.LocalLayoutDirection
import to.wim.planner.R
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChipDefaults
import to.wim.planner.data.model.ExtraDef
import to.wim.planner.data.model.ExtraFields
import to.wim.planner.ui.Format
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * The extra fields of a time database on the timer forms, one input per Notion type; the label
 * is the property's own name (with * when required). [invalid]: names shown in red and with
 * "(verplicht)" behind them (required and empty). [onDone]: a text field was finished (Done on the keyboard or focus left).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExtraFieldInputs(
    defs: List<ExtraDef>,
    values: Map<String, String>,
    onChange: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    invalid: List<String> = emptyList(),
    missing: Int = 0,
    optionsFailed: Boolean = false,
    onDone: (String) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
) {
    val dir = LocalLayoutDirection.current
    Column(modifier) {
        defs.forEach { d ->
            val value = values[d.name].orEmpty()
            val bad = d.name in invalid
            val name = if (d.required) "${d.name} *" else d.name
            // The error colour alone does not say it: the label says so too.
            val label = if (bad) stringResource(R.string.extra_required_label, name) else name
            val labelColor = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            when (d.type) {
                // The box lines up with the start of the other fields (the form's indent), not the icon column.
                "checkbox" -> CheckRow(
                    label,
                    value.lowercase() == "true",
                    { onChange(d.name, it.toString()) },
                    padding = PaddingValues(start = contentPadding.calculateStartPadding(dir), end = contentPadding.calculateEndPadding(dir)),
                )
                "select", "status", "people", "relation" -> {
                    val none = stringResource(R.string.extra_choose)
                    val known = d.options.firstOrNull { it.first == value }?.second
                    ChoiceField(
                        label = label,
                        value = when {
                            value.isEmpty() -> none
                            known != null -> known
                            else -> value
                        },
                        options = listOf("") + d.options.map { it.first },
                        optionLabel = { id -> if (id.isEmpty()) none else d.options.firstOrNull { it.first == id }?.second.orEmpty() },
                        onChoose = { onChange(d.name, it) },
                        contentPadding = contentPadding,
                        isError = bad,
                    )
                }
                "multi_select" -> Column(Modifier.padding(contentPadding)) {
                    Text(label, style = MaterialTheme.typography.bodySmall, color = labelColor)
                    val chosen = ExtraFields.list(value)
                    ChipRow {
                        d.options.forEach { (name, _) ->
                            val on = name in chosen
                            FilterChip(
                                selected = on,
                                onClick = { onChange(d.name, (if (on) chosen - name else chosen + name).joinToString(",")) },
                                label = { Text(name) },
                                leadingIcon = if (on) ({ Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
                            )
                        }
                    }
                }
                "date" -> {
                    val day = ExtraFields.dayOf(value)
                    val minute = if (value.length >= 16) runCatching { LocalDateTime.parse(value.take(16)).let { it.hour * 60 + it.minute } }.getOrNull() else null
                    Row(Modifier.fillMaxWidth().padding(contentPadding).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(label, Modifier.weight(1f), color = labelColor)
                        DatePickerButton(label, day, day?.let(Format::dayMedium) ?: stringResource(R.string.none), { d2 -> onChange(d.name, joinDate(d2, minute ?: 9 * 60)) })
                        if (day != null) {
                            TimePickerButton(label, minute ?: 9 * 60, { m -> onChange(d.name, joinDate(day, m)) })
                            IconButton(onClick = { onChange(d.name, "") }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_clear)) }
                        }
                    }
                }
                else -> OutlinedTextField(
                    value,
                    { onChange(d.name, it) },
                    label = { Text(label) },
                    isError = bad,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = when (d.type) {
                            "number" -> KeyboardType.Decimal
                            "url", "files" -> KeyboardType.Uri
                            "email" -> KeyboardType.Email
                            "phone_number" -> KeyboardType.Phone
                            else -> KeyboardType.Text
                        },
                        capitalization = if (d.type in setOf("text", "rich_text", "title")) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onDone(d.name) }),
                    modifier = Modifier.fillMaxWidth().padding(contentPadding).onFocusChanged { if (!it.isFocused) onDone(d.name) },
                )
            }
        }
        if (missing > 0) ErrorText(stringResource(R.string.extra_missing), Modifier.padding(contentPadding))
        if (optionsFailed) ErrorText(stringResource(R.string.extra_options_failed), Modifier.padding(contentPadding))
    }
}

private fun joinDate(day: LocalDate, minute: Int): String = "%sT%02d:%02d".format(day, minute / 60, minute % 60)
