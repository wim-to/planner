package to.wim.planner.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.watch.IconCatalog
import to.wim.planner.watch.IconSearch
import to.wim.planner.watch.IconSet

/**
 * The icon picker of routines and compact calendars (Windows: components/IconPicker.jsx): a search
 * field, the groups as filter chips and a grid of icons. "In gebruik" ([used]) comes first. [color]
 * tints the chosen icon; with [clearable] a second tap on the chosen icon clears it ("").
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IconPicker(value: String?, onChange: (String) -> Unit, used: List<String>, label: String, color: Color = Color.Unspecified, clearable: Boolean = false) {
    val lang = LocalConfiguration.current.locales[0].language
    var query by rememberSaveable { mutableStateOf("") }
    val inUse = remember(used) { used.filter(IconSearch::isIcon) }
    val groups = remember(inUse) { if (inUse.isEmpty()) IconCatalog.GROUPS else listOf(USED) + IconCatalog.GROUPS }
    var group by rememberSaveable { mutableStateOf(if (inUse.isNotEmpty()) USED else IconSearch.groupOf(value)) }
    val shown = if (group in groups) group else groups.first()
    val found = remember(query, lang) { IconSearch.search(query, lang) }
    val keys = found ?: if (shown == USED) inUse else IconSearch.groupIcons(shown)
    val tint = if (color.isSpecified) color else MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.icons_search)) },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = if (query.isEmpty()) null else {
                { IconTooltip(stringResource(R.string.action_clear)) { IconButton(onClick = { query = "" }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_clear)) } } }
            },
            singleLine = true,
        )
        if (found == null) {
            LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(groups) { g ->
                    FilterChip(selected = g == shown, onClick = { group = g }, label = { Text(groupName(g)) })
                }
            }
        }
        FlowRow(
            Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(max = 248.dp).verticalScroll(rememberScrollState()).selectableGroup()
                .semantics { contentDescription = label },
            horizontalArrangement = Arrangement.Start,
        ) {
            keys.forEach { k ->
                val on = k == value
                val name = IconSearch.name(k, lang)
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(if (on) tint.copy(alpha = 0.16f) else Color.Transparent)
                        .selectable(on, role = Role.RadioButton) { onChange(if (clearable && on) "" else k) }
                        .semantics { contentDescription = name },
                    contentAlignment = Alignment.Center,
                ) {
                    IconSet.find(k)?.let { Icon(it, null, tint = if (on) tint else MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if (found != null && found.isEmpty()) {
                Text(stringResource(R.string.icons_none), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
            }
        }
    }
}

private const val USED = "used"

@Composable
private fun groupName(g: String): String = stringResource(
    when (g) {
        USED -> R.string.icons_used
        "health" -> R.string.icons_group_health
        "home" -> R.string.icons_group_home
        "food" -> R.string.icons_group_food
        "nature" -> R.string.icons_group_nature
        "work" -> R.string.icons_group_work
        "leisure" -> R.string.icons_group_leisure
        else -> R.string.icons_group_symbols
    },
)
