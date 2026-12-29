package to.wim.planner.ui.dialogs

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import to.wim.planner.ui.components.MoveArrows
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import to.wim.planner.R
import to.wim.planner.data.api.EventDraft
import to.wim.planner.data.api.GoogleCalendarClient
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.BlockMenu
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.CalendarOrder
import to.wim.planner.data.model.Contacts
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.EventExtras
import to.wim.planner.data.model.EventForm
import to.wim.planner.data.model.EventReminders
import to.wim.planner.data.model.EventRepeat
import to.wim.planner.data.model.EventStyle
import to.wim.planner.data.model.EventTimer
import to.wim.planner.data.model.GtaskTimes
import to.wim.planner.data.model.Guest
import to.wim.planner.data.model.GuestRights
import to.wim.planner.data.model.Guests
import to.wim.planner.data.model.ImportedEvent
import to.wim.planner.data.model.ListReorder
import to.wim.planner.data.model.MeetingNotes
import to.wim.planner.data.model.NewKinds
import to.wim.planner.data.model.NoteChoice
import to.wim.planner.data.model.PlaceSearch
import to.wim.planner.data.model.Weather
import to.wim.planner.ui.components.WeatherRow
import to.wim.planner.ui.components.rememberWeather
import to.wim.planner.data.model.PlaceSuggestion
import to.wim.planner.data.model.Places
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.QuickActions
import to.wim.planner.data.model.Recurrence
import to.wim.planner.data.model.SeriesScope
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.model.SlotCalendar
import to.wim.planner.data.model.SlotDone
import to.wim.planner.data.model.ReadableText
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.StatusEvents
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.runSuspendCatching
import to.wim.planner.data.model.TimePeriods
import to.wim.planner.data.model.WeekGoal
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.calendar.blockActionLabel
import to.wim.planner.ui.components.AddRow
import to.wim.planner.ui.components.CheckSwitch
import to.wim.planner.ui.components.ChipRow
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.components.DateText
import to.wim.planner.ui.components.DeadlineChip
import to.wim.planner.ui.components.ErrorText
import to.wim.planner.ui.components.FormIndent
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.DiscardDialog
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.GoogleMapsAttribution
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.LinkField
import to.wim.planner.ui.components.LinkedSection
import to.wim.planner.ui.components.LocalTileColor
import to.wim.planner.ui.components.OptionsMenu
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.PlainField
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SheetRow
import to.wim.planner.ui.components.StatusButton
import to.wim.planner.ui.components.StatusChoice
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.TimeText
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.rememberKept
import to.wim.planner.ui.components.tile
import to.wim.planner.ui.components.tileListItemColors
import to.wim.planner.ui.settings.ColorPicker
import to.wim.planner.ui.settings.googleColorLabel
import to.wim.planner.ui.theme.AppShapes
import to.wim.planner.viewmodel.PlannerViewModel
import java.time.LocalDate

/** What the event dialog edits: an existing event, or a new Afspraak or Tijdslot at [start]. */
sealed interface EventTarget {
    data class Existing(val event: CalEvent) : EventTarget

    /**
     * [imported]: an event from a calendar file or link, filled in (with its place, description and repeat rule).
     * [allDay]: a tap on the all-day row: the event starts as a whole day.
     * [project]: the project a new time slot starts with (from that project's card on Tijd).
     */
    data class New(val start: Long, val slot: Boolean, val end: Long? = null, val imported: ImportedEvent? = null, val allDay: Boolean = false, val project: String? = null) : EventTarget
}

/**
 * Afspraak and Tijdslot, laid out like Google Calendar's form: a large title without a box,
 * then rows led by an icon and separated by dividers (all day, start, end, calendar or project,
 * busy/free, location, description). A time slot shows its project and ordered tasks; an
 * your answer to an invitation as a button under the title, Deelnemen and the guests.
 */
@Composable
fun EventDialog(target: EventTarget, model: CalendarModel, vm: PlannerViewModel, onOpenTask: (Task) -> Unit, onAction: (CalEvent, BlockMenu.Action) -> Unit, onDismiss: () -> Unit, onStartTimer: (EventTimer.Start) -> Unit = {}) {
    val zone = model.zone
    val existing = (target as? EventTarget.Existing)?.event
    val isSlot = existing?.let(model::isSlot) ?: (target as EventTarget.New).slot
    val start0 = existing?.start ?: (target as EventTarget.New).start
    val end0 = existing?.end ?: (target as EventTarget.New).end?.takeIf { it > start0 } ?: (start0 + Dates.HOUR)
    val imported = (target as? EventTarget.New)?.imported
    val allDay0 = existing?.allDay ?: imported?.allDay ?: (target as EventTarget.New).allDay
    val recurrence = imported?.recurrence.orEmpty()
    // How the event repeats, once chosen here (EventRepeat); an imported one keeps its file's rule.
    var chosenRepeat by rememberSaveable(stateSaver = RepeatSaver) { mutableStateOf<EventRepeat.Rule?>(null) }
    // An occurrence doesn't carry its rule: the series does. Without it (offline) the rows stay away.
    var master by remember { mutableStateOf<JsonObject?>(null) }
    LaunchedEffect(existing?.key) { master = existing?.let { vm.repo.seriesOf(it) } }
    val slotInfo = existing?.let { Slots.parse(it, model.settings) }
    val writable = CalendarOrder.sort(model.data.calendars.filter { it.writable }, model.settings)
    val canEdit = existing == null || (model.data.calendars.firstOrNull { it.id == existing.calendarId }?.writable == true && existing.organizerSelf)
    // The project and colour also on an invitation: they stay on your own copy (EventStyle.canSet).
    val canStyle = existing == null || EventStyle.canSet(model.data.calendars.firstOrNull { it.id == existing.calendarId }?.writable == true, isSlot, existing.onDevice)
    // Its own reminders also on an invitation: they are yours alone in Google (EventReminders.canSet).
    val canRemind = if (existing == null) !isSlot else EventReminders.canSet(model.data.calendars.firstOrNull { it.id == existing.calendarId }?.writable == true, isSlot, StatusEvents.isStatus(existing), existing.onDevice)
    val canSave = canEdit || canStyle || canRemind
    // Guests are edited only on your own events (an invitation keeps its list and RSVP), never on a slot.
    val editGuests = canEdit && !isSlot && existing?.let(StatusEvents::isStatus) != true && Guests.canEdit(existing == null, existing?.organizerSelf ?: true, existing?.withOthers == true)
    val context = LocalContext.current
    // Its own time zone: the date and times in the form are on that clock ([EventExtras]). An event
    // you can't change, a slot and a status event show this phone's times.
    val zone0 = if (canEdit && !isSlot && existing?.let(StatusEvents::isStatus) != true) EventExtras.zoneOf(existing, zone) else zone
    val clock0 = if (allDay0) zone else zone0
    var zoneId by rememberSaveable { mutableStateOf(zone0.id) }

    var title by rememberSaveable { mutableStateOf(existing?.title ?: imported?.title.orEmpty()) }
    var day by rememberSaveable { mutableStateOf(Dates.dayOf(start0, clock0).toString()) }
    // An all-day end is exclusive in Google; the form shows the last day itself.
    var endDay by rememberSaveable { mutableStateOf(Dates.dayOf(if (allDay0) end0 - 1 else end0, clock0).toString()) }
    var startMin by rememberSaveable { mutableIntStateOf(Dates.minuteOfDay(start0, clock0)) }
    var endMin by rememberSaveable { mutableIntStateOf(Dates.minuteOfDay(end0, clock0)) }
    var allDay by rememberSaveable { mutableStateOf(allDay0) }
    var cal by rememberSaveable {
        mutableStateOf(existing?.calendarId ?: if (isSlot) SlotCalendar.of(model.settings.project(slotInfo?.projectId ?: (target as? EventTarget.New)?.project) ?: model.settings.projects.firstOrNull(), model.data.calendars).orEmpty() else (writable.firstOrNull { it.primary } ?: writable.firstOrNull())?.id.orEmpty())
    }
    // A new whole-day event starts free, as in Google Calendar (Wim, 2026-12-09); until busy/free is chosen it follows Hele dag.
    var free by rememberSaveable {
        // A new slot starts busy or free as its project says, before the form counts what was changed in it.
        val first = (target as? EventTarget.New)?.project?.let(model.settings::project) ?: model.settings.projects.firstOrNull()
        mutableStateOf(existing?.free ?: if (isSlot) first?.slotFree ?: false else NewKinds.defaultFree(allDay0))
    }
    var freeChosen by rememberSaveable { mutableStateOf(false) }
    var location by rememberSaveable { mutableStateOf(existing?.location ?: imported?.location.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(existing?.let { ReadableText.of(it.description) } ?: imported?.description.orEmpty()) }
    // Its own reminders as "10,30"; null: the calendar's defaults (EventReminders).
    var reminderText by rememberSaveable { mutableStateOf(existing?.reminders?.joinToString(",")) }
    val reminders = reminderText?.let { t -> t.split(',').mapNotNull { it.toIntOrNull() } }
    // Out of office, focus time or a working location (StatusEvents): an existing one keeps its type;
    // a new one can be one only on a work account's own primary calendar.
    var chosenType by rememberSaveable { mutableStateOf("default") }
    val statusOk = existing == null && !isSlot && imported == null && StatusEvents.canHold(model.data.calendars.firstOrNull { it.id == cal })
    val statusType = existing?.eventType?.takeIf { existing.let(StatusEvents::isStatus) } ?: chosenType.takeIf { statusOk && it != "default" }
    var autoDecline by rememberSaveable { mutableStateOf(existing?.autoDecline ?: false) }
    var declineMessage by rememberSaveable { mutableStateOf(existing?.declineMessage.orEmpty()) }
    var place by rememberSaveable { mutableStateOf(existing?.place ?: StatusEvents.HOME) }
    var placeLabel by rememberSaveable { mutableStateOf(existing?.placeLabel.orEmpty()) }
    val words = to.wim.planner.ui.calendar.placeWords()
    val statusName = to.wim.planner.ui.calendar.statusKindName(existing ?: statusType?.let { CalEvent("", "", "", start = 0, end = 0, eventType = it) })
    // The calendars can arrive after the form opened (Planner started with a calendar file).
    LaunchedEffect(writable.isEmpty()) {
        if (cal.isEmpty() && !isSlot) (writable.firstOrNull { it.primary } ?: writable.firstOrNull())?.let { cal = it.id }
    }
    var project by rememberSaveable { mutableStateOf(slotInfo?.projectId ?: (target as? EventTarget.New)?.project?.takeIf { model.settings.project(it) != null } ?: model.settings.projects.firstOrNull()?.id) }
    // A new slot is saved in its project's time slot calendar and starts busy or free as the project says.
    // Once per project: the form drawn again (a turned phone) keeps the calendar and Busy/Free chosen here.
    var defaultsOf by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(project) {
        if (existing == null && isSlot && defaultsOf != project.orEmpty()) {
            defaultsOf = project.orEmpty()
            val p = model.settings.project(project)
            cal = SlotCalendar.of(p, model.data.calendars).orEmpty()
            free = p?.slotFree ?: false
        }
    }
    // An event's own project and colour, kept on the Google event (EventStyle).
    var eventProject by rememberSaveable { mutableStateOf(existing?.projectId) }
    var eventColor by rememberSaveable { mutableStateOf(existing?.let(EventStyle::ownColor)) }
    var pickColor by rememberSaveable { mutableStateOf(false) }
    val slotTasks = rememberKept { mutableStateListOf<Task>().apply { existing?.let { addAll(model.state.membership.members[it.key].orEmpty()) } } }
    // Its completed tasks: not in the calendar any more, listed after the open ones (Wim, 2026-12-11).
    val slotDone = rememberKept { mutableStateListOf<SlotDone>().apply { existing?.let { addAll(model.state.membership.done[it.key].orEmpty()) } } }
    var picking by rememberSaveable { mutableStateOf(false) }
    var pickingMeeting by rememberSaveable { mutableStateOf(false) }
    var pickingNote by rememberSaveable { mutableStateOf(false) }
    var guests by rememberSaveable(stateSaver = GuestListSaver) { mutableStateOf(existing?.let { Guests.of(it.attendees) }.orEmpty()) }
    var guestText by rememberSaveable { mutableStateOf("") }
    /** What was typed as a guest and is no address: it is shown under the field and nothing is saved. */
    var guestInvalid by rememberSaveable { mutableStateOf("") }
    // How often Save was refused for it: each time the message scrolls into view again.
    var guestRefused by remember { mutableIntStateOf(0) }
    var rights by rememberSaveable(stateSaver = RightsSaver) { mutableStateOf(existing?.rights ?: GuestRights()) }
    var visibility by rememberSaveable { mutableStateOf(existing?.visibility ?: EventExtras.DEFAULT) }
    val hadCall = EventExtras.hasCall(existing)
    var meet by rememberSaveable { mutableStateOf(hadCall) }
    // The files the form opened with: only what is added or taken out here is saved.
    val files0 by rememberSaveable(stateSaver = AttachmentsSaver) { mutableStateOf(existing?.attachments.orEmpty()) }
    var files by rememberSaveable(stateSaver = AttachmentsSaver) { mutableStateOf(existing?.attachments.orEmpty()) }
    // Files chosen in Google's picker, back from the browser.
    val picked by vm.drivePick.collectAsState()
    var pickFailed by rememberSaveable { mutableStateOf(false) }
    val fileName = stringResource(R.string.attach_file)
    LaunchedEffect(picked) {
        picked?.let {
            pickFailed = it.failed
            files = EventExtras.addPicked(files, it.files, fileName)
            vm.takeDrivePick()
        }
    }
    // Google Meet, visibility, time zone and Drive files: not on a slot or a status event.
    val extras = canEdit && !isSlot && statusType == null
    val canMeet = extras && (hadCall || model.data.calendars.firstOrNull { it.id == cal }?.meet != false)
    val contacts by vm.repo.contacts.collectAsState()
    LaunchedEffect(editGuests) { if (editGuests) vm.repo.loadContacts() }
    val knownGuests = remember(model.data.events, contacts.list) { Contacts.merge(Guests.known(model.data.events), contacts.list) }
    val ownAddresses = (listOfNotNull(model.data.calendars.firstOrNull { it.primary }?.id, cal) + existing?.attendees.orEmpty().filter { it.self }.map { it.email }).filter { '@' in it }
    var askNotify by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var askInvite by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var askScope by remember { mutableStateOf<((SeriesScope) -> Unit)?>(null) }
    var scopeFollowing by remember { mutableStateOf(true) }
    var scopeSelf by remember { mutableStateOf(true) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var saving by rememberKept { mutableStateOf(false) }

    val d = LocalDate.parse(day)
    val ed = LocalDate.parse(endDay)
    // An imported series keeps its file's time zone, a status event has this phone's.
    val zoned = !allDay && extras && recurrence.isEmpty()
    val clock = (if (zoned) EventExtras.zone(zoneId) else null) ?: zone
    val startMs = if (allDay) Dates.startOfDay(d, zone) else Dates.at(d, startMin, clock)
    val endMs = if (allDay) Dates.startOfDay(ed.plusDays(1), zone) else Dates.at(ed, endMin, clock)
    // The repeat as it is, the day it is read from, and the other one chosen here.
    val repeatable = !isSlot && recurrence.isEmpty() && (existing == null || (canEdit && !existing.onDevice && EventRepeat.canChange(existing) && (existing.recurringEventId == null || master != null)))
    val series = master?.takeIf { repeatable && existing != null }
    val (keptRepeat, repeatStart) = if (series != null && existing != null) EventRepeat.ofSeries(series, existing, if (allDay || clock == zone0) startMs else EventExtras.rezone(startMs, clock, Recurrence.zoneOf(series) ?: zone), GoogleCalendarClient.asDates(existing, allDay), zone) else EventRepeat.Rule() to d
    val newRepeat = chosenRepeat?.takeIf { repeatable && !EventRepeat.same(it, keptRepeat, repeatStart) }
    // What the form held when it opened: closing it with something else in it asks first.
    val filled = listOf(title, day, endDay, startMin, endMin, allDay, cal, free, location, description, project, eventProject, eventColor, guests.joinToString { "${it.email} ${it.optional}" }, guestText, rights, visibility, meet, files, if (zoned) clock.id else "", slotTasks.joinToString { it.id }, slotDone.joinToString { it.id }, chosenType, autoDecline, declineMessage, place, placeLabel, reminderText, newRepeat).joinToString("\u0001")
    val opened = rememberSaveable { filled }
    val changed = filled != opened
    // Being changed: a new event, or once a date or time was tapped or anything is different. Then its time zone always shows.
    var editing by rememberSaveable { mutableStateOf(existing == null) }
    LaunchedEffect(changed) { if (changed) editing = true }
    // Ja / Nee / Misschien waiting for "Versturen": the answer, then the rest of the form is saved with it.
    var answering by remember { mutableStateOf<Pair<String, Int>?>(null) }

    val ends = endMs > startMs
    val repeatWrong = newRepeat?.let { EventRepeat.problem(it, repeatStart) }
    val valid = ends && repeatWrong == null && cal.isNotEmpty()

    // Moving the start keeps the length, as in Google Calendar.
    fun moveStart(newStart: Long) {
        // An end that was typed first (still before the start) stays once the new start comes before it;
        // a time that was too early on the start's own day moves along to another day.
        val typedFirst = !allDay && endMs < startMs && newStart < endMs && (Dates.dayOf(newStart, clock) == d || ed != d)
        val newEnd = if (typedFirst) endMs else newStart + if (allDay) (endMs - startMs).coerceAtLeast(Dates.DAY) else endMs - startMs
        day = Dates.dayOf(newStart, clock).toString()
        startMin = Dates.minuteOfDay(newStart, clock)
        // Whole days move by days: a day on which the clock changes isn't 24 hours.
        endDay = (if (allDay) Dates.dayOf(newStart, clock).plusDays(java.time.temporal.ChronoUnit.DAYS.between(d, maxOf(d, ed))) else Dates.dayOf(newEnd, clock)).toString()
        endMin = Dates.minuteOfDay(newEnd, clock)
    }

    // A changed guest list asks whether Google should email the guests; another change to an event
    // with guests asks whether to tell them; a repeating one asks which part. The project or colour
    // alone stays on your own copy: the guests aren't told, and an invitation's series can't be
    // split into a new event of your own. Deleting asks its own single question (DeleteEventDialog).
    fun withChoices(guestsChanged: Boolean, styleOnly: Boolean, action: (notify: Boolean, scope: SeriesScope) -> Unit) {
        val hasGuests = existing?.guests?.isNotEmpty() == true
        val run = { scope: SeriesScope ->
            when {
                guestsChanged -> askInvite = { n -> action(n, scope) }
                hasGuests && !styleOnly -> askNotify = { n -> action(n, scope) }
                else -> action(false, scope)
            }
        }
        if (existing?.recurringEventId != null) {
            scopeFollowing = !(styleOnly && !canEdit)
            // As in Google: another rule or visibility is never one occurrence's.
            scopeSelf = newRepeat == null && visibility == existing.visibility
            askScope = run
        } else run(SeriesScope.THIS)
    }

    fun save() {
        // An address still in the field counts too.
        val typed = Guests.add(guests, if (editGuests && statusType == null) guestText else "", ownAddresses, knownGuests)
        if (typed.rest.isNotEmpty()) {
            // No address: saving would leave that guest out without a word.
            guests = typed.list
            guestText = typed.rest
            guestInvalid = typed.rest
            guestRefused++
            return
        }
        val finalGuests = typed.list
        val changedGuests = editGuests && Guests.changed(existing?.let { Guests.of(it.attendees) }.orEmpty(), finalGuests)
        val status = StatusEvents.Settings(autoDecline, declineMessage, place, placeLabel, existing?.declineMode, existing?.chatStatus)
        // Another day or time chosen for an imported series: the days in its rule move along.
        val importedRule = if (recurrence.isEmpty() || imported == null || (startMs == imported.start && allDay == imported.allDay)) recurrence else {
            val own = to.wim.planner.data.model.EventExtras.zone(imported.timeZone) ?: zone0
            to.wim.planner.data.model.Recurrence.move(recurrence, imported.start, startMs, allDay, own, zone0)
        }
        val draft = EventDraft(
            title = when {
                // A working location is named after its place, as Google Calendar names it.
                statusType == StatusEvents.WORK_LOCATION -> StatusEvents.placeName(place, placeLabel.trim(), "", words)
                isSlot -> title.ifBlank { model.settings.project(project)?.name.orEmpty() }
                else -> title.ifBlank { statusName.orEmpty() }
            },
            start = startMs,
            end = endMs,
            allDay = allDay,
            description = if (isSlot) null else if (existing == null) description else description.takeIf { it != ReadableText.of(existing.description) }?.let { ReadableText.stored(it, existing.description) },
            location = location.takeIf { existing == null || it != existing.location },
            free = free,
            guests = if (changedGuests) finalGuests else null,
            recurrence = if (existing != null || isSlot) emptyList() else importedRule.ifEmpty { newRepeat?.let { EventRepeat.lines(it, d, allDay, clock, statusType) }.orEmpty() },
            repeat = newRepeat.takeIf { existing != null },
            timeZone = if (recurrence.isNotEmpty()) imported?.timeZone else clock.id.takeIf { zoned && it != zone0.id },
            visibility = visibility.takeIf { extras && it != (existing?.visibility ?: EventExtras.DEFAULT) },
            conference = if (!canMeet || meet == hadCall) null else if (meet) EventExtras.newMeet() else JsonNull,
            rights = rights.takeIf { editGuests && finalGuests.isNotEmpty() && (existing == null || it != existing.rights) },
            attachments = files.takeIf { extras && it != files0 }?.let { EventExtras.rebase(files0, it, existing?.attachments.orEmpty()) },
            statusType = statusType,
            status = status,
            style = EventStyle.Choice(eventProject, eventColor).takeIf {
                !isSlot && (existing == null || eventProject != existing.projectId || eventColor != EventStyle.ownColor(existing))
            },
            reminders = EventReminders.Choice(reminders).takeIf {
                canRemind && statusType == null && (if (existing == null) reminders != null else !EventReminders.same(reminders, existing.reminders))
            },
        )
        withChoices(changedGuests, existing != null && EventStyle.onlyStyle(existing, cal, draft, zone)) { notify, scope ->
            saving = true
            // A project's first slot: the calendar it goes in becomes the project's own.
            if (isSlot && existing == null) vm.keepSlotCalendar(project, cal)
            vm.saveEvent(existing, cal, draft, notify, if (isSlot) project else null, if (isSlot) slotTasks.toList() else null, scope, slotDone = if (isSlot) slotDone.toList() else null) { ok ->
                saving = false
                if (ok) onDismiss()
            }
        }
    }

    // An action of the menu works on the event as it is saved: what was typed is asked about first.
    var actionAfter by rememberSaveable { mutableStateOf<BlockMenu.Action?>(null) }
    FullScreenDialog(
        title = "",
        confirm = if (!canSave) null else stringResource(if (existing == null) R.string.action_create else R.string.action_save),
        confirmEnabled = EventForm.canSave(existing == null, valid, changed),
        dirty = canSave && changed,
        saving = saving,
        onDismiss = onDismiss,
        onConfirm = { save() },
        onDelete = if (existing != null && canEdit) {
            {
                // One question (as on the PC): for a repeating event "this / following / all" is the confirmation.
                confirmDelete = true
            }
        } else {
            null
        },
        actions = {
            existing?.htmlLink?.let { link ->
                IconTooltip(stringResource(R.string.open_in_google)) { IconButton(onClick = { context.openWeb(link) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = stringResource(R.string.open_in_google)) } }
            }
            if (existing?.onDevice == true) {
                // A phone calendar's event opens in the phone's calendar app (Planner only reads it).
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = {
                    val id = existing.id.substringBefore('_').toLongOrNull() ?: return@IconButton
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, id))
                                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, existing.start)
                                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, existing.end),
                        )
                    }
                }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.open_in_calendar_app)) }
            }
            // "Timer starten" for an event or slot with a project that tracks time (Wim, 2026-12-10).
            existing?.let { e -> EventTimer.of(e, isSlot, slotInfo?.projectId, model.state.membership.members[e.key].orEmpty(), model.settings.projects) }?.let { start ->
                IconTooltip(stringResource(R.string.timer_start)) { IconButton(onClick = { onStartTimer(start) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.timer_start)) } }
            }
            // The same actions as the block's long-press menu in the calendar.
            if (existing != null) {
                val kind = when {
                    StatusEvents.isStatus(existing) -> BlockMenu.Kind.STATUS
                    isSlot -> BlockMenu.Kind.SLOT
                    existing.withOthers -> BlockMenu.Kind.MEETING
                    else -> BlockMenu.Kind.EVENT
                }
                val actions = BlockMenu.actions(kind, existing.allDay, canEdit && !existing.onDevice, model.state.membership.members[existing.key].orEmpty().size)
                if (actions.isNotEmpty()) {
                    var more by remember { mutableStateOf(false) }
                    Box {
                        IconTooltip(stringResource(R.string.more_actions)) { IconButton(onClick = { more = true }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more_actions)) } }
                        DropdownMenu(more, onDismissRequest = { more = false }) {
                            actions.forEach { a ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(blockActionLabel(a))) },
                                    onClick = {
                                        more = false
                                        if (canSave && changed) {
                                            actionAfter = a
                                        } else {
                                            onDismiss()
                                            onAction(existing, a)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
    ) {
        val heading = MaterialTheme.typography.headlineSmall
        if (isSlot) TileGroup {
            // A time slot is named after its project: the project is its title.
            val p = model.settings.project(project)
            MenuRow(
                icon = null,
                leading = { ColorDot(hexColor(p?.color), size = 18) },
                label = stringResource(R.string.field_project),
                options = model.settings.projects,
                optionLabel = { it.name },
                optionLeading = { ColorDot(hexColor(it.color)) },
                onChoose = { project = it.id },
                enabled = canEdit,
                named = false,
            ) {
                Text(p?.name ?: stringResource(R.string.field_project), style = heading, color = if (p == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        } else if (statusType == StatusEvents.WORK_LOCATION) {
            // A working location is named after its place.
            Text(StatusEvents.placeName(place, placeLabel.trim(), "", words), Modifier.fillMaxWidth().padding(horizontal = 32.dp), style = heading)
        } else {
            PlainField(title, { title = it }, statusName ?: stringResource(R.string.event_title_hint), Modifier.fillMaxWidth().padding(horizontal = 32.dp), style = heading, enabled = canEdit, singleLine = false)
        }
        // Under the title one state (Wim, 2026-12-12): your answer to an invitation, or a slot's progress.
        val me = existing?.selfAttendee
        if (me != null) {
            val answers = listOf("accepted" to R.string.rsvp_yes, "declined" to R.string.rsvp_no, "tentative" to R.string.rsvp_maybe)
            val names = answers.map { stringResource(it.second) }
            val colors = listOf("green", "red", "yellow")
            Row(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusButton(
                    answers.indexOfFirst { it.first == me.response }.takeIf { it >= 0 }?.let { names[it] },
                    names.mapIndexed { i, n -> StatusChoice(n, colors[i]) },
                    label = stringResource(R.string.invitation),
                ) { picked ->
                    val i = names.indexOf(picked)
                    if (i >= 0 && me.response != answers[i].first) answering = answers[i].first to answers[i].second
                }
            }
        }
        if (isSlot && (slotTasks.isNotEmpty() || slotDone.isNotEmpty())) {
            Text(
                stringResource(R.string.slot_progress, slotDone.size, slotTasks.size + slotDone.size),
                Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (statusOk || (statusType != null && canEdit)) {
            FormDivider()
            TileGroup {
                if (statusOk) {
                    val types = listOf("default", StatusEvents.AWAY, StatusEvents.FOCUS, StatusEvents.WORK_LOCATION)
                    val typeNames = listOf(
                        stringResource(R.string.kind_event),
                        stringResource(R.string.kind_away),
                        stringResource(R.string.kind_focus),
                        stringResource(R.string.kind_location),
                    )
                    MenuRow(
                        icon = Icons.Outlined.Category,
                        label = stringResource(R.string.event_type),
                        options = types,
                        optionLabel = { typeNames[types.indexOf(it)] },
                        onChoose = {
                            chosenType = it
                            autoDecline = it == StatusEvents.AWAY
                        },
                        enabled = true,
                    ) { Text(typeNames[types.indexOf(statusType ?: "default")], style = MaterialTheme.typography.bodyLarge) }
                }
                StatusRows(
                    type = statusType,
                    autoDecline = autoDecline,
                    onAutoDecline = { autoDecline = it },
                    declineMessage = declineMessage,
                    onDeclineMessage = { declineMessage = it },
                    place = place,
                    onPlace = { place = it },
                    placeLabel = placeLabel,
                    onPlaceLabel = { placeLabel = it },
                    words = words,
                )
            }
        }
        FormDivider()
        // Its weather, for the times and the place as they are here; project time has no place of its own.
        val weatherItem = existing?.takeIf { ends && Weather.eventHas(it) }?.let { Weather.Item(startMs, endMs, allDay, if (isSlot) "" else location) }
        val weather = rememberWeather(vm, weatherItem, model.settings.home)
        TileGroup {
        if (!isSlot) {
            FormRow(Icons.Outlined.Schedule, Modifier.toggleable(allDay, enabled = canEdit, role = Role.Switch) { on ->
                allDay = on
                if (ed < d) endDay = day
                // A whole day made into a timed one ends after its start (it began 00:00 to 00:00).
                if (existing == null && !isSlot && !freeChosen) free = NewKinds.defaultFree(on)
                if (!on && endDay == day && endMin <= startMin) endMin = (startMin + 60).coerceAtMost(24 * 60 - 1)
            }) {
                Text(stringResource(R.string.all_day), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                CheckSwitch(allDay, enabled = canEdit)
            }
        }
        FormRow(if (isSlot) Icons.Outlined.Schedule else null) {
            DateText(stringResource(R.string.field_start_date), d, Format.dayMedium(d), { nd -> moveStart(if (allDay) Dates.startOfDay(nd, zone) else Dates.at(nd, startMin, clock)) }, enabled = canEdit, onOpen = { editing = true }, modifier = Modifier.weight(1f))
            if (!allDay) TimeText(stringResource(R.string.field_start), startMin, { m -> moveStart(Dates.at(d, m, clock)) }, enabled = canEdit, onOpen = { editing = true })
        }
        FormRow(null) {
            DateText(stringResource(R.string.field_end_date), ed, Format.dayMedium(ed), { endDay = it.toString() }, enabled = canEdit, onOpen = { editing = true }, modifier = Modifier.weight(1f))
            if (!allDay) TimeText(stringResource(R.string.field_end), endMin, { endMin = it }, enabled = canEdit, onOpen = { editing = true })
        }
        if (weather != null && weatherItem != null) WeatherRow(weather, weatherItem)
        if (zoned && EventExtras.showsZone(clock, zone, startMs, endMs, editing)) ZoneRow(clock.id, zone, startMs, endMs) { zoneId = it }
        // A new slot of a project with a weekly goal: the goal split in tracked, planned, this slot and the rest. Toggl's
        // time counts too, as in Tijd and on the PC.
        if (isSlot && existing == null && !allDay) {
            val p = model.settings.project(project)
            val first = Dates.weekStartOf(d, model.settings.weekStart)
            val from = Dates.startOfDay(first, zone)
            val to = Dates.startOfDay(first.plusDays(7), zone)
            val tracked = TimePeriods.columns((model.data.entries + model.state.toggl).distinctBy { it.id }, model.settings.projects, emptySet(), from, to, model.now).columns.firstOrNull { it.project?.id == p?.id }?.minutes ?: 0
            // Without the week's time the bar would leave it out.
            val timeKnown = from >= model.data.entriesFrom && minOf(to, model.now) <= model.data.entriesTo
            val bar = if (!timeKnown) null else WeekGoal.slotBar(p, model.settings, tracked, model.data.events, startMs, endMs, from, to, model.now, model.data.rangeFrom, model.data.rangeTo)
            // A bar of the goal with what this slot adds, padded clear of the tile's edges (Wim, 2026-12-16).
            if (bar != null) {
                Tile(padding = PaddingValues(start = FormIndent, end = 16.dp, top = 12.dp, bottom = 16.dp)) {
                    SlotGoalBar(bar, hexColor(p?.color))
                }
            }
        }
        if (recurrence.isNotEmpty()) {
            FormRow(Icons.Outlined.Repeat) {
                Text(stringResource(R.string.event_repeats), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            }
        } else if (repeatable) {
            RepeatRows(newRepeat ?: keptRepeat, repeatStart, repeatWrong, other = keptRepeat.kind == EventRepeat.OTHER) { chosenRepeat = it }
        }
        if (!ends && cal.isNotEmpty()) {
            Tile(padding = PaddingValues(start = FormIndent, end = 16.dp, top = 4.dp, bottom = 12.dp)) { ErrorText(stringResource(R.string.error_end_before_start)) }
        }
        }
        FormDivider()
        if (isSlot) {
            // A slot starts busy or free as its project says, and can be changed here (Wim, 2026-12-09).
            // A new one goes in its project's calendar unless another is picked (Wim, 2026-12-17); an
            // existing one shows where it is.
            TileGroup {
                if (writable.isNotEmpty()) CalendarRow(model, writable, cal, enabled = existing == null) { cal = it }
                AvailabilityRow(free, canEdit) { free = it }
            }
            FormDivider()
            SlotTasks(slotTasks, slotDone, model = model, slot = existing, onOpenTask = onOpenTask, onAdd = { picking = true })
        } else {
            SectionTitle(stringResource(R.string.field_calendar), padding = PaddingValues(start = 32.dp, end = 32.dp, bottom = 8.dp))
            TileGroup {
            if (writable.isNotEmpty() && (existing == null || canEdit)) {
                // An event stays in its calendar.
                CalendarRow(model, writable, cal, enabled = existing == null) { cal = it }
            }
            // Google sets busy or free for a status event itself.
            if (statusType == null) AvailabilityRow(free, canEdit) { free = it; freeChosen = true }
            if (extras) VisibilityRow(visibility) { visibility = it }
            if (statusType != StatusEvents.WORK_LOCATION) EventStyleRows(
                model = model,
                projectId = eventProject,
                color = eventColor,
                calendarColor = model.data.calendars.firstOrNull { it.id == cal }?.let { model.settings.cal[it.id]?.color ?: it.color },
                enabled = canStyle,
                onProject = { eventProject = it },
                onPickColor = { pickColor = true },
            )
            }
            FormDivider()
            if (editGuests && statusType == null) {
                TileGroup {
                    GuestEditor(guests, { guests = it }, guestText, { guestText = it }, guestInvalid, { guestInvalid = it }, guestRefused, ownAddresses, knownGuests, contacts.reauth) {
                        context.openWeb(vm.signInUrl(Service.GOOGLE))
                    }
                    if (guests.isNotEmpty()) GuestRightsRows(rights) { rights = it }
                }
                FormDivider()
            }
            SectionTitle(stringResource(R.string.event_details), padding = PaddingValues(start = 32.dp, end = 32.dp, bottom = 8.dp))
            TileGroup {
            if (canMeet) MeetRow(EventExtras.callName(existing), meet) { meet = it }
            if (statusType == null) LocationField(location, { location = it }, vm.repo.places, enabled = canEdit)
            if (canRemind && statusType == null) {
                ReminderRows(reminders, model.data.calendars.firstOrNull { it.id == cal }?.defaultReminders.orEmpty(), allDay) { list -> reminderText = list?.joinToString(",") }
            }
            FormRow(Icons.AutoMirrored.Outlined.Notes, top = true) {
                LinkField(description, { description = it }, stringResource(R.string.description_hint), Modifier.weight(1f), enabled = canEdit)
            }
            if (!isSlot && statusType == null) AttachmentRows(files, existing?.attachments.orEmpty(), extras, { context.openWeb(it) }, pickFailed, { pickFailed = false; context.openWeb(vm.drivePickUrl()) }) { files = it }
            if (existing != null) Invitation(existing, context, showGuests = !editGuests)
            }
            if (existing != null && !existing.allDay && !model.isSlot(existing) && !StatusEvents.takesNoTasks(existing)) {
                // The tasks linked to this event live in Planner's own synced storage (any timed event, as a meeting).
                val kids = model.state.membership.members[existing.key].orEmpty()
                // Linking here does what dropping a task on the meeting does.
                LinkedSection(stringResource(R.string.meeting_tasks), stringResource(R.string.meeting_link_task), onAdd = { pickingMeeting = true }) {
                val tile = LocalTileColor.current
                kids.forEachIndexed { i, t ->
                    key(t.id) {
                        // The arrows, as a slot's tasks: they write the links' order numbers.
                        fun moveTo(to: Int) { if (to != i) vm.dropTask(t, existing.start, existing.key, Slots.moveIndex(i, to)) }
                        TaskOrderRow(
                            task = t,
                            model = model,
                            tile = tile,
                            index = i,
                            count = kids.size,
                            onMove = { _, to -> moveTo(to) },
                            removeLabel = stringResource(R.string.remove_from_meeting),
                            onRemove = { vm.leaveMeeting(t) },
                            onOpen = { onOpenTask(t) },
                            own = existing.takeIf { !it.allDay && Slots.inWindow(t, it.start, it.end, model.zone) }?.let { Slots.ownTime(t, it.start, it.end, model.zone) },
                        )
                    }
                }
                }
            }
            if (existing != null) {
                // The meeting note of an event whose project has a notes database (MeetingNotes).
                val live = model.data.events.firstOrNull { it.key == existing.key } ?: existing
                val notes = MeetingNotes.ofProject(model.settings.projects, live.projectId)
                if (MeetingNotes.canLink(canStyle, isSlot, StatusEvents.isStatus(live), notes)) {
                    MeetingNoteSection(live, vm, onLink = { pickingNote = true })
                }
            }
        }
    }

    if (pickingNote && existing != null) {
        val live = model.data.events.firstOrNull { it.key == existing.key } ?: existing
        NotePicker(
            choices = { vm.repo.meetingNoteChoices(live, live.projectId) },
            zone = zone,
            onPick = { n -> pickingNote = false; vm.setMeetingNote(live, n.id to n.title) },
            onDismiss = { pickingNote = false },
        )
    }
    if (pickingMeeting && existing != null) {
        val linked = model.state.membership.members[existing.key].orEmpty().map { it.id }.toSet()
        val ok = { t: Task -> model.taskVisible(t) && vm.repo.planAccess(t) == GtaskTimes.Access.ALL }
        val meetingPick = NewKinds.linkPickerLists(model.data.tasks, linked, eventProject, model.zone).let { (a, b) -> a.filter(ok) to b.filter(ok) }
        TaskPicker(
            model = model,
            // A meeting gives the task its time: only tasks whose time Planner can write (Wim, 2026-12-04).
            // An event with a project lists that project's tasks; the others are found by typing.
            tasks = meetingPick.first,
            more = meetingPick.second,
            onPick = { t -> pickingMeeting = false; vm.planTask(t, Plan(existing.start, existing.end, false), existing.key) },
            onDismiss = { pickingMeeting = false },
        )
    }
    if (picking) {
        val ok = { t: Task -> model.taskVisible(t) && vm.repo.planAccess(t) == GtaskTimes.Access.ALL }
        val slotPick = NewKinds.linkPickerLists(model.data.tasks, slotTasks.map { it.id }.toSet(), project, model.zone).let { (a, b) -> a.filter(ok) to b.filter(ok) }
        TaskPicker(
            model = model,
            tasks = slotPick.first,
            more = slotPick.second,
            onPick = { slotTasks.add(it); picking = false },
            onDismiss = { picking = false },
        )
    }
    if (pickColor) {
        val p = model.settings.project(eventProject)
        ColorPicker(
            current = eventColor?.let { GoogleCalendarClient.EVENT_COLORS[it] },
            onPick = { hex ->
                eventColor = hex?.let { h -> GoogleCalendarClient.EVENT_COLORS.entries.firstOrNull { it.value.equals(h, true) }?.key }
                pickColor = false
            },
            onDismiss = { pickColor = false },
            allowCustom = false,
            defaultLabel = stringResource(if (p != null) R.string.color_project else R.string.color_default),
        )
    }
    askNotify?.let { go ->
        AlertDialog(
            onDismissRequest = { askNotify = null },
            title = { Text(stringResource(R.string.notify_guests_title)) },
            text = { Text(stringResource(R.string.notify_guests_body)) },
            // Email on the confirm side, as when guests are invited and as Google Calendar (AI testers, 2026-12-19).
            confirmButton = { TextButton(onClick = { askNotify = null; go(true) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.notify_guests_yes)) } },
            dismissButton = { TextButton(onClick = { askNotify = null; go(false) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.notify_guests_no)) } },
        )
    }
    askInvite?.let { go ->
        AlertDialog(
            onDismissRequest = { askInvite = null },
            title = { Text(stringResource(R.string.invite_guests_title)) },
            text = { Text(stringResource(if (existing == null) R.string.invite_guests_body_new else R.string.invite_guests_body_changed)) },
            confirmButton = { TextButton(onClick = { askInvite = null; go(true) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.notify_guests_yes)) } },
            dismissButton = { TextButton(onClick = { askInvite = null; go(false) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.notify_guests_no)) } },
        )
    }
    askScope?.let { go -> ScopeDialog(onPick = { askScope = null; go(it) }, onDismiss = { askScope = null }, following = scopeFollowing, self = scopeSelf) }
    answering?.let { (value, label) ->
        if (existing == null) return@let
        ConfirmDialog(
            title = stringResource(R.string.rsvp_send_title),
            text = stringResource(R.string.rsvp_send_body, stringResource(label)),
            confirm = stringResource(R.string.rsvp_send),
            onConfirm = {
                answering = null
                saving = true
                vm.respond(existing, value) { sent ->
                    saving = false
                    when (EventForm.afterAnswer(sent, changed && canSave)) {
                        EventForm.AfterAnswer.SAVE -> save()
                        EventForm.AfterAnswer.CLOSE -> onDismiss()
                        null -> {}
                    }
                }
            },
            onDismiss = { answering = null },
        )
    }
    actionAfter?.takeIf { existing != null }?.let { a ->
        DiscardDialog(
            onDiscard = {
                actionAfter = null
                onDismiss()
                existing?.let { onAction(it, a) }
            },
            onKeep = { actionAfter = null },
        )
    }
    if (confirmDelete && existing != null) {
        DeleteEventDialog(
            existing,
            onDelete = { scope, notify ->
                confirmDelete = false
                vm.deleteEvent(existing, notify, scope) { ok -> if (ok) onDismiss() }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

/**
 * The settings of a status event ([StatusEvents]): out of office and focus time decline new
 * invitations or not, with a message; a working location is at home, at the office or elsewhere.
 */
@Composable
private fun StatusRows(
    type: String?,
    autoDecline: Boolean,
    onAutoDecline: (Boolean) -> Unit,
    declineMessage: String,
    onDeclineMessage: (String) -> Unit,
    place: String,
    onPlace: (String) -> Unit,
    placeLabel: String,
    onPlaceLabel: (String) -> Unit,
    words: Map<String, String>,
) {
    when (type) {
        StatusEvents.AWAY, StatusEvents.FOCUS -> {
            FormRow(Icons.Outlined.EventBusy, Modifier.toggleable(autoDecline, role = Role.Switch, onValueChange = onAutoDecline)) {
                Text(stringResource(R.string.status_decline), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                CheckSwitch(autoDecline)
            }
            if (autoDecline) {
                FormRow(null) {
                    PlainField(declineMessage, onDeclineMessage, stringResource(R.string.status_message), Modifier.weight(1f), singleLine = false)
                }
            }
        }
        StatusEvents.WORK_LOCATION -> {
            MenuRow(
                icon = Icons.Outlined.Place,
                label = stringResource(R.string.kind_location),
                options = StatusEvents.PLACES,
                optionLabel = { words[it].orEmpty() },
                onChoose = onPlace,
                enabled = true,
            ) { Text(words[place].orEmpty(), style = MaterialTheme.typography.bodyLarge) }
            if (place != StatusEvents.HOME) {
                FormRow(null) {
                    PlainField(placeLabel, onPlaceLabel, stringResource(R.string.status_place_label), Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * An event's Planner project and its own colour ([EventStyle]), both kept on the Google event.
 * Without a colour of its own the event shows its project's colour, else its calendar's.
 */
@Composable
private fun EventStyleRows(
    model: CalendarModel,
    projectId: String?,
    color: String?,
    calendarColor: String?,
    enabled: Boolean,
    onProject: (String?) -> Unit,
    onPickColor: () -> Unit,
) {
    val p = model.settings.project(projectId)
    val choices = listOf<Project?>(null) + model.settings.projects
    val none = stringResource(R.string.none)
    MenuRow(
        icon = null,
        leading = { ColorDot(if (p != null) hexColor(p.color) else MaterialTheme.colorScheme.outlineVariant, size = 14) },
        label = stringResource(R.string.field_project),
        options = choices,
        optionLabel = { it?.name ?: none },
        optionLeading = { o -> ColorDot(if (o != null) hexColor(o.color) else MaterialTheme.colorScheme.outlineVariant) },
        onChoose = { onProject(it?.id) },
        enabled = enabled,
    ) { Text(p?.name ?: none, style = MaterialTheme.typography.bodyLarge, color = if (p == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface) }
    val shown = color?.let { GoogleCalendarClient.EVENT_COLORS[it] } ?: p?.color ?: calendarColor
    MenuRowLook(
        label = stringResource(R.string.color),
        leading = { ColorDot(hexColor(shown), size = 14) },
        enabled = enabled,
        onClick = onPickColor,
    ) {
        Text(
            when {
                color != null -> stringResource(googleColorLabel(SettingsCodec.GOOGLE_COLORS.firstOrNull { it.second.equals(GoogleCalendarClient.EVENT_COLORS[color], true) }?.first ?: "graphite"))
                p != null -> stringResource(R.string.color_project)
                else -> stringResource(R.string.color_default)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = if (color == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** The look of a [MenuRow] for a row that opens a sheet instead of a menu (an event's colour). */
@Composable
private fun MenuRowLook(label: String, leading: @Composable () -> Unit, enabled: Boolean, onClick: () -> Unit, value: @Composable RowScope.() -> Unit) {
    FormRow(null, leading = leading, onClick = if (enabled) onClick else null, onClickLabel = label) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) { value() }
        }
        if (enabled) Icon(Icons.Rounded.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The room between two groups of tiles in a form (a divider line before the tiles). */
@Composable
internal fun FormDivider() = Spacer(Modifier.height(12.dp))

/**
 * A form row that opens a menu of [options] (calendar, project, status): the same look as
 * [ChoiceField], the [label] small above the value. [named] = false only where the value is the
 * form's heading (a time slot's project).
 */
@Composable
internal fun <T> MenuRow(
    icon: ImageVector?,
    label: String,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    enabled: Boolean,
    leading: (@Composable () -> Unit)? = null,
    optionLeading: (@Composable (T) -> Unit)? = null,
    named: Boolean = true,
    /** Options found only by typing in the menu's search ([OptionSearch.shown]). */
    more: List<T> = emptyList(),
    value: @Composable RowScope.() -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FormRow(icon, leading = leading, onClick = if (enabled) ({ open = true }) else null, onClickLabel = label) {
            if (named) {
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) { value() }
                }
            } else {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { value() }
            }
            if (enabled) Icon(Icons.Rounded.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val labels = options.map { optionLabel(it) }
        val moreLabels = more.map { optionLabel(it) }
        OptionsMenu(open, onDismissRequest = { open = false }, options = options, labels = labels, offset = DpOffset(FormIndent, 0.dp), more = more, moreLabels = moreLabels) { shown ->
            shown.forEach { o ->
                DropdownMenuItem(
                    text = { Text(optionLabel(o)) },
                    leadingIcon = optionLeading?.let { { it(o) } },
                    onClick = { open = false; onChoose(o) },
                )
            }
        }
    }
}

/**
 * A form row for a choice of several (a multi-select or people property): [label] above the
 * chosen [value], with the same dropdown arrow as [MenuRow]. Its menu has a check box per option
 * and stays open while they are ticked (Wim, 2026-12-05: select and multi-select as dropdowns).
 */
@Composable
internal fun <T> MultiMenuRow(
    icon: ImageVector?,
    label: String,
    value: String,
    options: List<T>,
    optionLabel: (T) -> String,
    checked: (T) -> Boolean,
    onToggle: (T, Boolean) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FormRow(icon, onClick = { open = true }, onClickLabel = label) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, style = MaterialTheme.typography.bodyLarge)
            }
            Icon(Icons.Rounded.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OptionsMenu(open, onDismissRequest = { open = false }, options = options, labels = options.map(optionLabel), offset = DpOffset(FormIndent, 0.dp)) { shown ->
            shown.forEach { o ->
                val on = checked(o)
                DropdownMenuItem(
                    text = { Text(optionLabel(o)) },
                    leadingIcon = { Checkbox(on, null) },
                    onClick = { onToggle(o, !on) },
                    modifier = Modifier.semantics {
                        role = Role.Checkbox
                        toggleableState = ToggleableState(on)
                    },
                )
            }
        }
    }
}

/**
 * A time slot's tasks in their order: list rows with the drag handle (drag to reorder; move up and
 * down are accessibility actions), the project's colour, the title and Remove; then the "Taak
 * toevoegen" row of [LinkedSection]. Its completed tasks ([slotDone]) come after the open ones,
 * checked and struck through, without a handle: they keep their place at the end.
 */
@Composable
private fun SlotTasks(slotTasks: MutableList<Task>, slotDone: MutableList<SlotDone>, model: CalendarModel, slot: CalEvent?, onOpenTask: (Task) -> Unit, onAdd: () -> Unit) {
    LinkedSection(stringResource(R.string.slot_tasks), stringResource(R.string.slot_add_task), onAdd = onAdd) {
    val tile = LocalTileColor.current
    slotTasks.forEachIndexed { i, t ->
        key(t.id) {
            TaskOrderRow(
                task = t,
                model = model,
                tile = tile,
                index = i,
                count = slotTasks.size,
                onMove = { from, to -> slotTasks.add(to, slotTasks.removeAt(from)) },
                removeLabel = stringResource(R.string.remove_from_slot),
                onRemove = { slotTasks.removeAt(i) },
                onOpen = { onOpenTask(t) },
                // The time it has of its own in the slot ("15:00 – 16:00"), as on desktop (Wim, 2026-12-19).
                own = slot?.takeIf { Slots.inWindow(t, it.start, it.end, model.zone) }?.let { Slots.ownTime(t, it.start, it.end, model.zone) },
            )
        }
    }
    slotDone.toList().forEach { d ->
        key("done:" + d.id) {
            DoneTaskRow(d, model, tile, onRemove = { slotDone.remove(d) }, onOpen = d.task?.let { t -> { onOpenTask(t) } })
        }
    }
    }
}

/**
 * A completed task of a time slot: checked, its title struck through, and Remove. It opens when
 * Planner still has the task ([SlotDone.task]); otherwise it only shows what the slot says.
 */
@Composable
private fun DoneTaskRow(done: SlotDone, model: CalendarModel, tile: Color, onRemove: () -> Unit, onOpen: (() -> Unit)?) {
    val project = done.task?.let { model.settings.project(it.projectId) }
    val completed = stringResource(R.string.slot_task_completed)
    ListItem(
        leadingContent = { Icon(Icons.Rounded.CheckCircle, completed, tint = MaterialTheme.colorScheme.primary) },
        headlineContent = {
            Text(
                done.title.ifBlank { stringResource(R.string.slot_unknown_task) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDecoration = TextDecoration.LineThrough,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        supportingContent = project?.let { p ->
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(hexColor(p.color), size = 8)
                    Spacer(Modifier.width(6.dp))
                    Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        trailingContent = { IconTooltip(stringResource(R.string.remove_from_slot)) { IconButton(onClick = onRemove, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.remove_from_slot)) } } },
        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = tile),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = TaskRowHeight)
            .then(if (onOpen != null) Modifier.clickable(onClickLabel = stringResource(R.string.action_edit), onClick = onOpen) else Modifier),
    )
}

/** A slot's or an event's task rows: a two-line list row (design.md), plus a 2dp gap between them. */
private val TaskRowHeight = 72.dp

/**
 * One task of a time slot or an event, in the same row for both and in the look of the time
 * entries on a task's screen (Wim, 2026-12-05): a list row with the title over the project's dot
 * and name, then remove and the up/down arrows ([MoveArrows]).
 */
@Composable
private fun TaskOrderRow(
    task: Task,
    model: CalendarModel,
    tile: Color,
    index: Int,
    count: Int,
    onMove: (Int, Int) -> Unit,
    removeLabel: String,
    onRemove: () -> Unit,
    onOpen: () -> Unit,
    /** Its own time in its slot; null when it has the slot's times (or is in a meeting). */
    own: Plan? = null,
) {
    val project = model.settings.project(task.projectId)
    val deadline = task.deadlineFull ?: task.deadline
    ListItem(
        headlineContent = { Text(task.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = if (project == null && deadline == null && own == null) null else {
            {
                // What doesn't fit beside the rest goes on a next line, whole.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    if (own != null) Text(if (own.noEnd) Format.time(own.start) else Format.time(own.start) + " – " + Format.time(own.end), maxLines = 1)
                    // Its deadline label, as in Taken (Wim, 2026-12-12).
                    if (deadline != null) DeadlineChip(deadline, model.now, model.zone)
                    if (project != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(hexColor(project.color), size = 8)
                        Spacer(Modifier.width(6.dp))
                        Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = onRemove) { Icon(Icons.Rounded.Close, removeLabel) }
                MoveArrows(index, count, onMove)
            }
        },
        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = tile),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = TaskRowHeight)
            .clickable(onClickLabel = stringResource(R.string.action_edit), onClick = onOpen),
    )
}

/** Deelnemen for a video call, and the guests: rows led by an icon. */
@Composable
private fun Invitation(e: CalEvent, context: android.content.Context, showGuests: Boolean) {
    // Your answer is the button under the title.
    if (e.joinUrl == null && (e.guests.isEmpty() || !showGuests)) return
    e.joinUrl?.let { url ->
        FormRow(Icons.Outlined.Videocam) {
            FilledTonalButton(onClick = { context.openWeb(url) }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.join_call))
            }
        }
    }
    if (showGuests && e.guests.isNotEmpty()) {
        FormRow(Icons.Outlined.Groups, top = true) {
            Column(Modifier.weight(1f).padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                e.guests.forEach { g -> Text(g.name ?: g.email, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/** A chosen repeat over a rotation, as its fields in order. */
private val RepeatSaver = listSaver<EventRepeat.Rule?, String>(
    save = { r -> if (r == null) emptyList() else listOf(r.kind, "${r.every}", r.days.joinToString(","), r.by.name, r.end.name, r.until?.toString().orEmpty(), "${r.count}", r.weekStart.orEmpty()) },
    restore = { v ->
        if (v.size < 8) {
            null
        } else {
            EventRepeat.Rule(
                v[0], v[1].toInt(), v[2].split(',').mapNotNull { it.toIntOrNull() }, EventRepeat.By.valueOf(v[3]), EventRepeat.End.valueOf(v[4]),
                v[5].ifEmpty { null }?.let(LocalDate::parse), v[6].toInt(), v[7].ifEmpty { null },
            )
        }
    },
)

private val GuestListSaver = listSaver<List<Guest>, String>(
    save = { list -> list.flatMap { listOf(it.email, it.name, it.optional.toString()) } },
    restore = { flat -> flat.chunked(3).map { Guest(it[0], it[1], it[2].toBoolean()) } },
)

/**
 * "Gasten toevoegen": the guests as chips (the cross removes one), an address field (Done, comma or
 * semicolon adds it) and suggestions from the guests of the loaded events and your Google Contacts.
 * [reauth]: the Google sign-in lacks the contacts scopes; [onSignIn] signs in to Google again.
 */
@Composable
private fun GuestEditor(guests: List<Guest>, onChange: (List<Guest>) -> Unit, text: String, onText: (String) -> Unit, invalid: String, onInvalid: (String) -> Unit, refused: Int, own: List<String>, known: List<Guest>, reauth: Boolean, onSignIn: () -> Unit) {
    val shown = remember { BringIntoViewRequester() }
    LaunchedEffect(invalid, refused) { if (invalid.isNotEmpty()) shown.bringIntoView() }
    fun commit(value: String) {
        if (value.isBlank()) return
        val r = Guests.add(guests, value, own, known)
        if (r.list.size != guests.size) onChange(r.list)
        onText(r.rest)
        onInvalid(r.rest)
    }
    FormRow(Icons.Outlined.Groups, top = guests.isNotEmpty()) {
        Column(Modifier.weight(1f)) {
            if (guests.isNotEmpty()) {
                ChipRow(Modifier.padding(top = 12.dp)) {
                    guests.forEach { g ->
                        val remove = stringResource(R.string.guest_remove, g.name.ifEmpty { g.email })
                        val optional = stringResource(R.string.guest_optional)
                        var menu by remember { mutableStateOf(false) }
                        // Only the cross removes a guest: a tap on the name must not lose one by accident, it opens whether they are optional.
                        Box {
                            InputChip(
                                selected = false,
                                onClick = { menu = true },
                                label = { Text(g.name.ifEmpty { g.email } + if (g.optional) " · ${optional.lowercase()}" else "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                trailingIcon = {
                                    Box(
                                        Modifier.size(24.dp).clip(CircleShape).clickable(onClickLabel = remove, role = Role.Button) { onChange(Guests.remove(guests, g.email)) }.semantics { contentDescription = remove },
                                        contentAlignment = Alignment.Center,
                                    ) { Icon(Icons.Rounded.Close, null, Modifier.size(InputChipDefaults.IconSize)) }
                                },
                            )
                            OptionsMenu(menu, onDismissRequest = { menu = false }, options = listOf(optional), labels = listOf(optional)) {
                                DropdownMenuItem(
                                    text = { Text(optional) },
                                    leadingIcon = { Checkbox(g.optional, null) },
                                    onClick = {
                                        menu = false
                                        onChange(Guests.setOptional(guests, g.email, !g.optional))
                                    },
                                    modifier = Modifier.semantics {
                                        role = Role.Checkbox
                                        toggleableState = ToggleableState(g.optional)
                                    },
                                )
                            }
                        }
                    }
                }
            }
            PlainField(
                text,
                { v ->
                    onInvalid("")
                    if (v.contains(',') || v.contains(';')) commit(v) else onText(v)
                },
                stringResource(R.string.guests_add),
                Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onDone = { commit(text) }),
            )
        }
    }
    if (invalid.isNotEmpty()) {
        Tile(padding = PaddingValues(start = FormIndent, end = 16.dp, top = 4.dp, bottom = 12.dp)) { ErrorText(stringResource(R.string.guest_invalid, invalid), Modifier.bringIntoViewRequester(shown)) }
    }
    if (reauth) {
        Row(Modifier.fillMaxWidth().tile(LocalTileColor.current).padding(start = FormIndent, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.guests_contacts_reauth), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onSignIn, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_sign_in_again)) }
        }
    }
    Guests.suggest(known, text, guests, own).forEach { g ->
        ListItem(
            headlineContent = { Text(g.name.ifEmpty { g.email }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingContent = if (g.name.isNotEmpty()) ({ Text(g.email, maxLines = 1, overflow = TextOverflow.Ellipsis) }) else null,
            colors = tileListItemColors(),
            modifier = Modifier.tile(LocalTileColor.current).padding(start = FormIndent - 16.dp).selectable(false, onClick = { commit(g.email) }, role = Role.Button),
        )
    }
}

/**
 * An event's location: a text field with Google Maps places under it while typing (addresses,
 * businesses, landmarks). A tap fills in "Name, address" as Google Calendar shows it; free text stays
 * possible. The map button opens it in Google Maps ([QuickActions.placeUrl]), also on an event
 * you can't change. [hint]: what it is for, when not an event's location. The same field as Windows'
 * LocationInput.
 */
@Composable
internal fun LocationField(value: String, onChange: (String) -> Unit, search: PlaceSearch?, enabled: Boolean, hint: String = stringResource(R.string.location_hint)) {
    var typing by remember { mutableStateOf(false) }
    // The text of the last pick: not asked about again.
    var picked by remember { mutableStateOf("") }
    var list by remember { mutableStateOf(emptyList<PlaceSuggestion>()) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val text by rememberUpdatedState(value)
    // A newer text cancels the question before it (and its answer).
    LaunchedEffect(value, typing, enabled) {
        if (!typing || !enabled || search == null || !Places.shouldSearch(value, picked)) {
            list = emptyList()
            return@LaunchedEffect
        }
        delay(Places.DEBOUNCE_MS)
        list = search.suggest(value)
    }
    FormRow(Icons.Outlined.Place) {
        PlainField(
            value,
            {
                typing = true
                onChange(it)
            },
            hint,
            Modifier.weight(1f).onFocusChanged {
                if (!it.isFocused && typing) {
                    typing = false
                    search?.reset()
                }
            },
            enabled = enabled,
        )
        QuickActions.placeUrl(value)?.let { url ->
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { context.openWeb(url) }) {
                Icon(Icons.Outlined.Map, stringResource(R.string.open_maps), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (list.isEmpty()) return
    list.forEach { s ->
        ListItem(
            headlineContent = { Text(s.main, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingContent = if (s.secondary.isNotEmpty()) ({ Text(s.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }) else null,
            colors = tileListItemColors(),
            modifier = Modifier.tile(LocalTileColor.current).padding(start = FormIndent - 16.dp).selectable(false, role = Role.Button, onClick = {
                list = emptyList()
                typing = false
                picked = s.text
                onChange(s.text)
                focus.clearFocus()
                if (search != null) {
                    scope.launch {
                        val place = search.pick(s)
                        // Typed on (or another place picked) meanwhile: that stays.
                        if (text != s.text) return@launch
                        picked = place
                        onChange(place)
                    }
                }
            }),
        )
    }
    GoogleMapsAttribution(Modifier.fillMaxWidth().tile(LocalTileColor.current).padding(end = 16.dp, bottom = 8.dp))
}

/**
 * "Deze afspraak / Deze en volgende / Alle afspraken" before changing a repeating event: Material's
 * dialog with a list of choices (as Google Calendar and the PC ask it), answered with OK.
 */
@Composable
fun ScopeDialog(onPick: (SeriesScope) -> Unit, onDismiss: () -> Unit, following: Boolean = true, self: Boolean = true) {
    SeriesQuestion(
        title = stringResource(R.string.scope_edit_title),
        text = null,
        choices = Recurrence.scopeChoices(following, self),
        confirm = stringResource(R.string.action_ok),
        destructive = false,
        notifyOption = false,
        onAnswer = { scope, _ -> onPick(scope) },
        onDismiss = onDismiss,
    )
}

/**
 * The one question before deleting an event (as on the PC): for a repeating one the "this /
 * following / all" radio list, else "Deze afspraak verwijderen?" with its title; Verwijderen in
 * the error colour. An event with guests adds "Gasten mailen" (off at first): Google then emails
 * them the cancellation. Only the organizer can delete, so its guests are the ones to tell.
 */
@Composable
fun DeleteEventDialog(event: CalEvent, onDelete: (SeriesScope, Boolean) -> Unit, onDismiss: () -> Unit) {
    val series = event.recurringEventId != null
    SeriesQuestion(
        title = stringResource(if (series) R.string.scope_delete_title else R.string.delete_event_title),
        text = if (series) null else event.title,
        choices = if (series) Recurrence.scopeChoices(true) else emptyList(),
        confirm = stringResource(R.string.action_delete),
        destructive = true,
        notifyOption = event.guests.isNotEmpty(),
        onAnswer = onDelete,
        onDismiss = onDismiss,
    )
}

/**
 * Material's basic dialog: headline, optional supporting text, a radio list of [choices] (the
 * first chosen when it opens; none means [SeriesScope.THIS]), an optional "Gasten mailen"
 * checkbox, then Annuleren and [confirm] as text buttons.
 */
@Composable
private fun SeriesQuestion(
    title: String,
    text: String?,
    choices: List<SeriesScope>,
    confirm: String,
    destructive: Boolean,
    notifyOption: Boolean,
    onAnswer: (SeriesScope, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf(choices.firstOrNull() ?: SeriesScope.THIS) }
    var notify by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = if (text == null && choices.isEmpty() && !notifyOption) null else {
            {
                Column {
                    text?.let { Text(it) }
                    if (choices.isNotEmpty()) {
                        Column(Modifier.selectableGroup()) {
                            choices.forEach { s ->
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = picked == s, role = Role.RadioButton) { picked = s },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = picked == s, onClick = null)
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        stringResource(
                                            when (s) {
                                                SeriesScope.THIS -> R.string.scope_this
                                                SeriesScope.FOLLOWING -> R.string.scope_following
                                                SeriesScope.ALL -> R.string.scope_all
                                            },
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    if (notifyOption) {
                        if (text != null && choices.isEmpty()) Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = notify, role = Role.Checkbox) { notify = it },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = notify, onCheckedChange = null)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.delete_notify_guests))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onAnswer(picked, notifyOption && notify) }, shapes = ButtonDefaults.shapes(), colors = if (destructive) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error) else ButtonDefaults.textButtonColors()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/**
 * The meeting note of an event (MeetingNotes; the PC's MeetingNoteSection): linked, its title
 * (opens it in Notion) and a remove button; else Verslag koppelen and Nieuw verslag. Both write at
 * once, on your own copy of the event.
 */
@Composable
private fun MeetingNoteSection(e: CalEvent, vm: PlannerViewModel, onLink: () -> Unit) {
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    val untitled = stringResource(R.string.no_title)
    val eventLabel = stringResource(R.string.note_event_link)
    val guestsLabel = stringResource(R.string.note_guests)
    val noteId = e.noteId
    if (noteId != null) {
        SectionTitle(stringResource(R.string.note_title))
        TileGroup {
            ListItem(
                headlineContent = { Text(e.noteTitle?.ifEmpty { null } ?: untitled, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                leadingContent = { Icon(Icons.AutoMirrored.Outlined.Notes, null) },
                trailingContent = {
                    IconButton(shapes = IconButtonDefaults.shapes(), enabled = !busy, onClick = { busy = true; vm.setMeetingNote(e, null) { busy = false } }) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.note_unlink))
                    }
                },
                colors = tileListItemColors(),
                modifier = Modifier.fillMaxWidth().clip(AppShapes.Tile).clickable(role = Role.Button) { context.openWeb(MeetingNotes.url(noteId)) },
            )
        }
    } else {
        LinkedSection(stringResource(R.string.note_title), stringResource(R.string.note_link), onAdd = { if (!busy) onLink() }) {
            AddRow(stringResource(R.string.note_new)) {
                if (!busy) {
                    busy = true
                    vm.createMeetingNote(e, untitled, eventLabel, guestsLabel) { busy = false }
                }
            }
        }
    }
}

/** Choose a meeting note from the project's database: that day first, by title with a search field. */
@Composable
private fun NotePicker(choices: suspend () -> List<NoteChoice>, zone: java.time.ZoneId, onPick: (NoteChoice) -> Unit, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var all by remember { mutableStateOf<List<NoteChoice>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runSuspendCatching { choices() }.onSuccess { all = it }.onFailure { failed = true } }
    InputSheet(title = stringResource(R.string.note_link), onDismiss = onDismiss) {
        SheetRow(Icons.Rounded.Search) { PlainField(query, { query = it }, stringResource(R.string.search), Modifier.weight(1f)) }
        val loaded = all
        val list = remember(loaded, query) { loaded.orEmpty().filter { query.isBlank() || it.title.contains(query, ignoreCase = true) } }
        when {
            failed -> Text(stringResource(R.string.load_failed), Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error)
            loaded == null -> Text(stringResource(R.string.loading), Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            list.isEmpty() -> Text(stringResource(if (query.isBlank()) R.string.note_none else R.string.search_no_results), Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val untitled = stringResource(R.string.no_title)
        LazyColumn(Modifier.heightIn(max = 360.dp)) {
            items(list, key = { it.id }) { n ->
                ListItem(
                    headlineContent = { Text(n.title.ifEmpty { untitled }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = n.date?.let { d -> { Text(Format.dayMedium(Dates.dayOf(d, zone))) } },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.selectable(false, onClick = { onPick(n) }, role = Role.Button),
                )
            }
        }
    }
}

/** Choose a task (for a slot or an event), in the order [tasks] come (deadline, then planning: TaskOrder); each with its project and planning, as in Taken. */
@Composable
fun TaskPicker(model: CalendarModel, tasks: List<Task>, onPick: (Task) -> Unit, onDismiss: () -> Unit, onNone: (() -> Unit)? = null, more: List<Task> = emptyList()) {
    var query by rememberSaveable { mutableStateOf("") }
    val noneLabel = stringResource(R.string.toggl_no_task)
    InputSheet(
        title = stringResource(R.string.slot_add_task),
        onDismiss = onDismiss,
    ) {
        SheetRow(Icons.Rounded.Search) { PlainField(query, { query = it }, stringResource(R.string.search), Modifier.weight(1f)) }
        // [more]: tasks found only by typing (another project's, for a slot or event; Wim, 2026-12-20).
        val list = remember(tasks, more, query) { NewKinds.pickerShown(tasks, more, query) }
        if (list.isEmpty()) Text(stringResource(if (query.isBlank()) R.string.tasks_empty else R.string.search_no_results), Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.heightIn(max = 360.dp)) {
            // Unlinking happens here, in the picker, never with a ✕ beside the task (Wim, 2026-12-16).
            if (onNone != null && query.isBlank()) item(key = "none") {
                ListItem(
                    headlineContent = { Text(noneLabel) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.selectable(false, onClick = onNone, role = Role.Button),
                )
            }
            items(list, key = { it.id }) { t ->
                val project = model.settings.project(t.projectId)
                val planned = Planning.planOf(t, model.zone)?.let { Format.planned(t, it) } ?: stringResource(R.string.not_planned)
                ListItem(
                    headlineContent = { Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    leadingContent = { ColorDot(hexColor(project?.color)) },
                    supportingContent = { Text(listOfNotNull(project?.name, planned).joinToString(" · "), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.selectable(false, onClick = { onPick(t) }, role = Role.Button),
                )
            }
        }
    }
}

/** Agenda: the calendar an event or slot is saved in, with its colour. */
@Composable
private fun CalendarRow(model: CalendarModel, writable: List<CalendarInfo>, cal: String, enabled: Boolean, onChoose: (String) -> Unit) {
    val c = model.data.calendars.firstOrNull { it.id == cal }
    MenuRow(
        icon = null,
        leading = { ColorDot(hexColor(c?.let { model.settings.cal[it.id]?.color ?: it.color }), size = 14) },
        label = stringResource(R.string.field_calendar),
        options = writable,
        optionLabel = { it.name },
        optionLeading = { ColorDot(hexColor(model.settings.cal[it.id]?.color ?: it.color)) },
        onChoose = { onChoose(it.id) },
        enabled = enabled,
    ) { Text(c?.name ?: stringResource(R.string.none), style = MaterialTheme.typography.bodyLarge) }
}

/** Busy or free: a choice of two, so the connected buttons, as Tonen als on the PC. */
@Composable
internal fun AvailabilityRow(free: Boolean, canEdit: Boolean, onChoose: (Boolean) -> Unit) {
    FormRow(Icons.Outlined.WorkOutline) {
        if (canEdit) {
            ConnectedChoice(
                listOf(false, true),
                free,
                { stringResource(if (it) R.string.availability_free else R.string.availability_busy) },
                onChoose,
                Modifier.weight(1f).padding(vertical = 8.dp),
            )
        } else {
            Text(stringResource(if (free) R.string.availability_free else R.string.availability_busy), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        }
    }
}
