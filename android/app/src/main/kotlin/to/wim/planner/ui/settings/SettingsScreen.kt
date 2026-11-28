package to.wim.planner.ui.settings

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import to.wim.planner.R
import to.wim.planner.data.auth.AccountState
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.CalendarPref
import to.wim.planner.data.model.NotifySettings
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.repo.Notice
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.ChoiceField
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.ui.components.TimePickerButton
import to.wim.planner.ui.components.hexColor
import to.wim.planner.viewmodel.PlannerViewModel
import java.util.UUID

/** Instellingen: accounts, calendars, projects, notifications, display, export and import. */
@Composable
fun SettingsScreen(
    vm: PlannerViewModel,
    settings: PlannerSettings,
    calendars: List<CalendarInfo>,
    accounts: Map<Service, AccountState>,
    onSignIn: (Service) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Project?>(null) }
    var colorFor by remember { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(vm.repo.exportSettings().toByteArray()) } }
            .onFailure { vm.emit(Notice.WriteFailed(null, false, it.message)) }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
        vm.emit(if (text != null && vm.repo.importSettings(text)) Notice.SettingsImported else Notice.ImportFailed)
    }

    FullScreenDialog(title = stringResource(R.string.settings), confirm = null, onDismiss = onDismiss, onConfirm = {}) {
        // Everything below is stored in Planner's own synced settings.
        SectionTitle(stringResource(R.string.settings_synced), place = Place.PLANNER)

        SectionTitle(stringResource(R.string.settings_accounts))
        listOf(Service.GOOGLE, Service.NOTION, Service.CLICKUP).forEach { s ->
            val st = accounts[s] ?: AccountState()
            // Notion and ClickUp are kept per Google account (spec section 3), so Google comes first.
            val needsGoogle = s.linked && st.status == AccountStatus.DISCONNECTED &&
                accounts[Service.GOOGLE]?.status != AccountStatus.CONNECTED
            SettingRow(
                title = Format.service(androidx.compose.ui.platform.LocalResources.current, s),
                subtitle = when (st.status) {
                    AccountStatus.CONNECTED -> st.label ?: stringResource(R.string.account_connected)
                    AccountStatus.EXPIRED -> stringResource(R.string.account_expired)
                    AccountStatus.DISCONNECTED -> stringResource(if (needsGoogle) R.string.account_needs_google else R.string.account_disconnected)
                },
            ) {
                when (st.status) {
                    AccountStatus.CONNECTED -> TextButton(onClick = { vm.disconnect(s) }) { Text(stringResource(R.string.action_disconnect)) }
                    AccountStatus.EXPIRED -> TextButton(onClick = { onSignIn(s) }) { Text(stringResource(R.string.action_sign_in_again)) }
                    AccountStatus.DISCONNECTED -> TextButton(onClick = { onSignIn(s) }, enabled = !needsGoogle) { Text(stringResource(R.string.action_connect)) }
                }
            }
        }

        SectionTitle(stringResource(R.string.settings_calendars))
        if (calendars.isEmpty()) Text(stringResource(R.string.calendars_none), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        calendars.forEach { c ->
            val pref = settings.cal[c.id] ?: CalendarPref()
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(pref.on, { on -> vm.updateSettings { s -> s.copy(cal = s.cal + (c.id to pref.copy(on = on))) } })
                Text(c.name, Modifier.weight(1f))
                IconButton(onClick = { colorFor = c.id }) { ColorDot(hexColor(pref.color ?: c.color), size = 20) }
            }
        }
        SectionTitle(stringResource(R.string.slot_calendar), place = Place.GOOGLE)
        ChoiceField(
            label = stringResource(R.string.slot_calendar),
            value = calendars.firstOrNull { it.id == settings.slotCal }?.name ?: stringResource(R.string.none),
            options = listOf<CalendarInfo?>(null) + calendars.filter { it.writable },
            optionLabel = { it?.name ?: stringResource(R.string.none) },
            onChoose = { c -> vm.updateSettings { it.copy(slotCal = c?.id) } },
        )
        Text(stringResource(R.string.slot_calendar_help), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SectionTitle(stringResource(R.string.settings_projects))
        settings.projects.forEachIndexed { i, p ->
            SettingRow(title = p.name.ifBlank { stringResource(R.string.no_title) }, subtitle = p.sources.joinToString(", ") { it.title }.ifEmpty { null }, onClick = { editing = p }) {
                Row {
                    ColorDot(hexColor(p.color), Modifier.padding(top = 16.dp, end = 8.dp), size = 16)
                    IconButton(onClick = { vm.updateSettings { s -> s.copy(projects = s.projects.toMutableList().apply { add(i - 1, removeAt(i)) }) } }, enabled = i > 0) {
                        Icon(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.move_up))
                    }
                    IconButton(onClick = { vm.updateSettings { s -> s.copy(projects = s.projects.toMutableList().apply { add(i + 1, removeAt(i)) }) } }, enabled = i < settings.projects.size - 1) {
                        Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.move_down))
                    }
                }
            }
        }
        TextButton(onClick = { editing = newProject(settings) }, modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) {
            Icon(Icons.Outlined.Add, null)
            Text(stringResource(R.string.project_add), Modifier.padding(start = 8.dp))
        }

        NotifySection(settings.notify, vm)

        SectionTitle(stringResource(R.string.settings_display))
        ChoiceField(
            label = stringResource(R.string.theme),
            value = stringResource(themeLabel(settings.theme)),
            options = listOf("system", "light", "dark"),
            optionLabel = { stringResource(themeLabel(it)) },
            onChoose = { t -> vm.updateSettings { it.copy(theme = t) } },
        )
        ChoiceField(
            label = stringResource(R.string.language),
            value = if (settings.lang == "en") "English" else "Nederlands",
            options = listOf("nl", "en"),
            optionLabel = { if (it == "en") "English" else "Nederlands" },
            onChoose = { l -> vm.updateSettings { it.copy(lang = l) } },
        )
        val locale = LocalConfiguration.current.locales[0]
        ChoiceField(
            label = stringResource(R.string.week_start),
            value = java.time.DayOfWeek.of(settings.weekStart).getDisplayName(java.time.format.TextStyle.FULL, locale),
            options = (1..7).toList(),
            optionLabel = { java.time.DayOfWeek.of(it).getDisplayName(java.time.format.TextStyle.FULL, locale) },
            onChoose = { d -> vm.updateSettings { it.copy(weekStart = d) } },
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.hours), Modifier.weight(1f))
            ChoiceField(
                label = stringResource(R.string.hours_from),
                value = Format.minuteText(settings.hoursFrom * 60),
                options = (0..22).toList(),
                optionLabel = { Format.minuteText(it * 60) },
                onChoose = { h -> vm.updateSettings { it.copy(hoursFrom = h, hoursTo = maxOf(it.hoursTo, h + 1)) } },
                modifier = Modifier.weight(1f),
            )
            ChoiceField(
                label = stringResource(R.string.hours_to),
                value = Format.minuteText(settings.hoursTo * 60),
                options = ((settings.hoursFrom + 1)..24).toList(),
                optionLabel = { Format.minuteText(it * 60) },
                onChoose = { h -> vm.updateSettings { it.copy(hoursTo = h) } },
                modifier = Modifier.weight(1f),
            )
        }

        SectionTitle(stringResource(R.string.settings_backup))
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { export.launch("planner-settings.json") }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.action_export)) }
            OutlinedButton(onClick = { import.launch(arrayOf("application/json", "text/plain")) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.action_import)) }
        }
    }

    editing?.let { p ->
        ProjectEditor(
            project = p,
            isNew = settings.projects.none { it.id == p.id },
            vm = vm,
            notionConnected = accounts[Service.NOTION]?.status == AccountStatus.CONNECTED,
            clickUpConnected = accounts[Service.CLICKUP]?.status == AccountStatus.CONNECTED,
            onSave = { np ->
                vm.updateSettings { s -> s.copy(projects = if (s.projects.any { it.id == np.id }) s.projects.map { if (it.id == np.id) np else it } else s.projects + np) }
                editing = null
            },
            onDelete = { vm.updateSettings { s -> s.copy(projects = s.projects.filter { it.id != p.id }) }; editing = null },
            onDismiss = { editing = null },
        )
    }
    colorFor?.let { id ->
        ColorPicker(current = settings.cal[id]?.color, onPick = { color ->
            vm.updateSettings { s -> s.copy(cal = s.cal + (id to (s.cal[id] ?: CalendarPref()).copy(color = color))) }
            colorFor = null
        }, onDismiss = { colorFor = null })
    }
}

fun newProject(settings: PlannerSettings) = Project(
    id = "p" + UUID.randomUUID().toString().replace("-", "").take(10),
    name = "",
    color = SettingsCodec.PALETTE[settings.projects.size % SettingsCodec.PALETTE.size],
)

private fun themeLabel(t: String) = when (t) {
    "light" -> R.string.theme_light
    "dark" -> R.string.theme_dark
    else -> R.string.theme_system
}

/** Meldingen: events follow Google's reminders; tasks at planning and deadline; long timers. */
@Composable
private fun NotifySection(n: NotifySettings, vm: PlannerViewModel) {
    val context = LocalContext.current
    fun set(t: (NotifySettings) -> NotifySettings) = vm.updateSettings { it.copy(notify = t(it.notify)) }
    SectionTitle(stringResource(R.string.settings_notifications))
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
        SettingRow(title = stringResource(R.string.notifications_off), subtitle = stringResource(R.string.notifications_off_help), onClick = {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        })
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !vm.exactAlarmsAllowed()) {
        SettingRow(title = stringResource(R.string.exact_alarms_off), subtitle = stringResource(R.string.exact_alarms_help), onClick = {
            context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri()))
        })
    }
    SettingRow(title = stringResource(R.string.notify_events), subtitle = stringResource(R.string.notify_events_help)) {
        Switch(n.events, { v -> set { it.copy(events = v) } })
    }
    SettingRow(title = stringResource(R.string.notify_google_link), icon = Icons.Outlined.OpenInNew, onClick = {
        context.startActivity(Intent(Intent.ACTION_VIEW, "https://calendar.google.com/calendar/r/settings".toUri()))
    })
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
    SettingRow(title = stringResource(R.string.notify_planning)) { Switch(n.taskPlanning, { v -> set { it.copy(taskPlanning = v) } }) }
    SettingRow(title = stringResource(R.string.notify_deadline)) { Switch(n.taskDeadline, { v -> set { it.copy(taskDeadline = v) } }) }
    ChoiceField(
        label = stringResource(R.string.notify_lead),
        value = leadLabel(n.lead),
        options = NotifySettings.LEADS,
        optionLabel = { leadLabel(it) },
        onChoose = { v -> set { it.copy(lead = v) } },
    )
    SettingRow(title = stringResource(R.string.notify_all_day_at)) {
        TimePickerButton(stringResource(R.string.notify_all_day_at), n.allDayMinute, { m -> set { it.copy(allDayTime = Format.minuteText(m)) } })
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
    ChoiceField(
        label = stringResource(R.string.notify_long_running),
        value = longLabel(n.longRunningHours),
        options = NotifySettings.LONG_RUNNING,
        optionLabel = { longLabel(it) },
        onChoose = { v -> set { it.copy(longRunningHours = v) } },
    )
}

@Composable
private fun leadLabel(m: Int): String = when (m) {
    0 -> stringResource(R.string.lead_at_time)
    60 -> stringResource(R.string.lead_hour)
    1440 -> stringResource(R.string.lead_day)
    else -> stringResource(R.string.lead_minutes, m)
}

@Composable
private fun longLabel(h: Int): String = if (h == 0) stringResource(R.string.off) else pluralStringResource(R.plurals.after_hours, h, h)

/** The project palette, or the calendar's own colour (null). */
@Composable
fun ColorPicker(current: String?, onPick: (String?) -> Unit, onDismiss: () -> Unit, allowDefault: Boolean = true) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.color)) },
        text = {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SettingsCodec.PALETTE.forEach { c ->
                    IconButton(onClick = { onPick(c) }) {
                        ColorDot(hexColor(c), size = if (c.equals(current, true)) 32 else 26)
                    }
                }
            }
        },
        confirmButton = { if (allowDefault) TextButton(onClick = { onPick(null) }) { Text(stringResource(R.string.color_default)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
