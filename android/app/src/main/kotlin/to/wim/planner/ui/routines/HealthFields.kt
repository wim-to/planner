package to.wim.planner.ui.routines

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import to.wim.planner.R
import to.wim.planner.data.model.HcLink
import to.wim.planner.data.model.HealthLinks
import to.wim.planner.data.model.Routine
import to.wim.planner.health.HealthConnect
import to.wim.planner.ui.components.ChoiceField
import to.wim.planner.ui.components.CheckRow
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SwitchRow
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.components.TileGroup
import java.text.NumberFormat

/**
 * "Automatisch afvinken" in a routine's form (docs/planner-spec.md, "Routines"): a link to what
 * Health Connect logged. Turning it on, or choosing another kind, asks Health Connect's permission
 * for every kind Planner reads at once (and to read in the background, where the phone has it), so
 * the next routine's kind needs no second question (Wim, 2026-12-16).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HealthFields(r: Routine, onChange: (Routine) -> Unit) {
    val ctx = LocalContext.current
    val status = remember { HealthConnect.status(ctx) }
    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { }
    fun askAll() {
        if (status == HealthConnect.Status.AVAILABLE) runCatching { ask.launch(HealthConnect.allPermissions(ctx)) }
    }
    val link = r.hc
    var picking by rememberSaveable { mutableStateOf(false) }
    SectionTitle(stringResource(R.string.hc_title))
    TileGroup {
        SwitchRow(
            stringResource(R.string.hc_switch),
            link != null,
            { on ->
                val next = if (on) HealthLinks.default() else null
                onChange(r.copy(hc = next))
                if (next != null) askAll()
            },
            subtitle = when (status) {
                HealthConnect.Status.UNAVAILABLE -> stringResource(R.string.hc_unavailable)
                HealthConnect.Status.UPDATE -> stringResource(R.string.hc_update_needed)
                HealthConnect.Status.AVAILABLE -> null
            },
            // A link made elsewhere can always be turned off here.
            enabled = status == HealthConnect.Status.AVAILABLE || link != null,
            leading = { Icon(Icons.Outlined.MonitorHeart, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        )
        if (link == null) return@TileGroup
        val kinds = HealthLinks.KINDS.filter { it == link.kind || HealthConnect.supports(ctx, it) }
        ChoiceField(
            label = stringResource(R.string.hc_what),
            icon = Icons.Outlined.Category,
            value = stringResource(HealthNames.kind(link.kind)),
            options = kinds,
            optionLabel = { stringResource(HealthNames.kind(it)) },
            onChoose = { k ->
                if (k != link.kind) {
                    onChange(r.copy(hc = HealthLinks.default(k)))
                    askAll()
                }
            },
        )
        fun set(l: HcLink) = onChange(r.copy(hc = HealthLinks.normalize(l)))
        when (link.kind) {
            "exercise" -> {
                Tile {
                    Text(
                        stringResource(if (link.types.isEmpty()) R.string.hc_any_type else R.string.hc_types),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        link.types.forEach { t ->
                            val name = stringResource(HealthNames.type(t))
                            val remove = stringResource(R.string.hc_remove_type, name)
                            InputChip(
                                selected = false,
                                onClick = { set(link.copy(types = link.types - t)) },
                                label = { Text(name) },
                                trailingIcon = { Icon(Icons.Rounded.Close, remove, Modifier.size(InputChipDefaults.IconSize)) },
                            )
                        }
                        AssistChip(
                            onClick = { picking = true },
                            label = { Text(stringResource(R.string.hc_add_type)) },
                            leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(AssistChipDefaults.IconSize)) },
                        )
                    }
                }
                ChoiceField(
                    label = stringResource(R.string.hc_min),
                    value = minutesName(link.min),
                    options = HealthLinks.EXERCISE_MINUTES,
                    optionLabel = { minutesName(it) },
                    onChoose = { set(link.copy(min = it)) },
                    icon = Icons.Outlined.Timer,
                )
            }
            "mindfulness" -> ChoiceField(
                label = stringResource(R.string.hc_min),
                value = minutesName(link.min),
                options = HealthLinks.MINDFUL_MINUTES,
                optionLabel = { minutesName(it) },
                onChoose = { set(link.copy(min = it)) },
                icon = Icons.Outlined.Timer,
            )
            "sleep" -> ChoiceField(
                label = stringResource(R.string.hc_min),
                value = hoursName(link.min),
                options = HealthLinks.SLEEP_MINUTES,
                optionLabel = { hoursName(it) },
                onChoose = { set(link.copy(min = it)) },
                icon = Icons.Outlined.Timer,
            )
            "water" -> ChoiceField(
                label = stringResource(R.string.hc_every),
                icon = Icons.Outlined.WaterDrop,
                value = stringResource(R.string.hc_water_counts, link.ml),
                options = HealthLinks.WATER_ML,
                optionLabel = { stringResource(R.string.hc_water_counts, it) },
                onChoose = { set(link.copy(ml = it)) },
            )
            "steps" -> {
                val n = remember { NumberFormat.getIntegerInstance() }
                ChoiceField(
                    label = stringResource(R.string.hc_from),
                    icon = Icons.AutoMirrored.Outlined.DirectionsWalk,
                    value = stringResource(R.string.hc_steps_day, n.format(link.goal)),
                    options = HealthLinks.STEP_GOALS,
                    optionLabel = { stringResource(R.string.hc_steps_day, n.format(it)) },
                    onChoose = { set(link.copy(goal = it)) },
                )
            }
        }
    }
    if (picking && link?.kind == "exercise") {
        TypePicker(link.types, onDismiss = { picking = false }) { types ->
            picking = false
            onChange(r.copy(hc = HealthLinks.normalize(link.copy(types = types))))
        }
    }
}

@Composable
private fun minutesName(m: Int) =
    if (m <= 0) stringResource(R.string.hc_any_duration) else stringResource(R.string.hc_minutes, m)

@Composable
private fun hoursName(m: Int) =
    if (m % 60 == 0) stringResource(R.string.hc_hours, m / 60) else stringResource(R.string.hc_hours_min, m / 60, m % 60)

/** "Soorten training": search and grouped checkboxes; Klaar keeps the choice. */
@Composable
private fun TypePicker(chosen: List<String>, onDismiss: () -> Unit, onDone: (List<String>) -> Unit) {
    val res = LocalResources.current
    var picked by remember { mutableStateOf(chosen.toSet()) }
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim().lowercase()
    fun matches(t: String) = q.isEmpty() || res.getString(HealthNames.type(t)).lowercase().contains(q) || t.replace('_', ' ').contains(q)
    val groups = HealthLinks.EXERCISE_GROUPS.mapValues { (_, list) -> list.filter { matches(it) } }.filterValues { it.isNotEmpty() }
    FullScreenDialog(
        title = stringResource(R.string.hc_types),
        confirm = stringResource(R.string.action_done),
        onDismiss = onDismiss,
        onConfirm = { onDone(HealthLinks.EXERCISE_TYPES.filter { it in picked }) },
        dirty = picked != chosen.toSet(),
    ) {
        // The dialog's page already scrolls: a lazy list inside it has no height and crashes.
        Column(Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.hc_search)) },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (groups.isEmpty()) {
                Text(
                    stringResource(R.string.hc_no_match),
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            groups.forEach { (group, types) ->
                key(group) {
                    SectionTitle(stringResource(HealthNames.group(group)))
                    types.forEach { t ->
                        key(t) { CheckRow(stringResource(HealthNames.type(t)), t in picked, { on -> picked = if (on) picked + t else picked - t }) }
                    }
                }
            }
        }
    }
}
