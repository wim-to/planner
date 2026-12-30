package to.wim.planner.notify

import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import to.wim.planner.health.HealthSync
import to.wim.planner.PlannerApp
import to.wim.planner.R
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.runSuspendCatching
import to.wim.planner.data.model.DeviceNotify
import to.wim.planner.data.model.NewKinds
import to.wim.planner.data.repo.DeviceKeys
import to.wim.planner.data.repo.LoadPart
import to.wim.planner.data.repo.PlannerState
import to.wim.planner.data.model.NotifyRestore
import to.wim.planner.data.model.RefreshGate
import to.wim.planner.data.model.Reminder
import to.wim.planner.data.model.Reminders
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.ClickUpHookTarget
import to.wim.planner.data.model.ServiceHooks
import to.wim.planner.data.model.Toggl
import to.wim.planner.data.model.TogglHookTarget
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.WatchData
import to.wim.planner.watch.ReminderRules
import to.wim.planner.ui.components.hexColor
import to.wim.planner.watch.WatchSync
import to.wim.planner.widget.Widgets
import java.time.ZoneId

/** Keeps alarms, the timer notification, the launcher shortcuts and the widgets in step with the loaded data. */
object Background {
    /** One refresh at a time from the jobs; a change that comes in meanwhile waits for it. */
    val gate = RefreshGate()

    /** A stop from the notification that did not go through: (entry id, message), kept until it does. */
    @Volatile private var problem: Pair<String, String>? = null

    /** Reacts to every change of the data or the settings, a second after it settles. */
    fun watch(app: PlannerApp) {
        app.appScope.launch {
            // Never on the empty state of a process that has not read its saved copy yet: that
            // would clear the reminders and draw the widgets from nothing.
            app.ensureStarted()
            // What Android took away with a restart, a stop or a crash shows again (Wim, 2026-12-16).
            runCatching { Restore.shown(app) }
            combine(app.repository.state, app.repository.settings) { s, set -> s.data to set }
                // The loading and error flags change the state too, twice or more per refresh,
                // with nothing new to show: only a change of the data or the settings redraws
                // every widget, reschedules the reminders and builds the watch's snapshot. The
                // times a load stamps on the data are no change (a load every minute that found
                // nothing new did all of that again).
                .distinctUntilChanged { a, b -> a.second == b.second && to.wim.planner.data.repo.DataChange.sameData(a.first, b.first) }
                // Comparing thousands of events and building the reminders: not on the thread that draws the screen.
                .flowOn(Dispatchers.Default)
                .collectLatest {
                    delay(1000)
                    withContext(Dispatchers.Default) { update(app) }
                }
        }
        // The first load can find nothing new; the reminders that waited for it come now.
        app.appScope.launch {
            app.ensureStarted()
            app.repository.state.first { looked(it) }
            delay(1000)
            withContext(Dispatchers.Default) { update(app) }
        }
        // This phone's own notification switches (Settings › Meldingen) reschedule too.
        app.appScope.launch {
            app.ensureStarted()
            app.device.values.map { it[DeviceKeys.NOTIFY] }
                .distinctUntilChanged()
                .drop(1)
                .collectLatest { withContext(Dispatchers.Default) { update(app) } }
        }
        // Routines live apart from the calendar data: a change of a routine or its log reschedules too.
        app.appScope.launch {
            app.ensureStarted()
            app.routines.state.map { it.list to it.all }
                .distinctUntilChanged()
                .flowOn(Dispatchers.Default)
                .drop(1)
                .collectLatest {
                    delay(1000)
                    withContext(Dispatchers.Default) { update(app) }
                }
        }
    }

    /**
     * Whether a load ended since Planner's process started, also one without an answer. Until then a whole
     * day's reminder doesn't come late: the task may be ticked off elsewhere while the phone was off.
     */
    private fun looked(s: PlannerState) = !s.loading && s.loadedParts.containsAll(LoadPart.entries)

    /** Reschedules the reminders, shows or hides the timer notification, refreshes the widgets. */
    suspend fun update(app: PlannerApp) {
        // The sign-ins could not be read at this start: the reminders, widgets and watch stay as they
        // were, not as for a phone that signed out. The keystore may work again by now.
        if (app.accounts.signInUnknown && !app.accounts.reopen()) return
        val repo = app.repository
        // The coming days too, not only the range the app last showed.
        val withAhead = repo.withAhead(repo.state.value)
        val d = withAhead.data
        // Which notifications come is this phone's own choice (Wim, 2026-12-18); the watch gets this list too.
        val settings = DeviceNotify.of(app.device.get(DeviceKeys.NOTIFY), repo.settings.value).applyTo(repo.settings.value)
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        // The ids shown lately, and since when: what didn't show while the phone was off comes late.
        val (fired, since) = Alarms.fired(app, now)
        // An expired sign-in keeps its reminders too: nobody would notice they stopped until the app is opened.
        val reminders = if (app.accounts.keepsData(Service.GOOGLE)) {
            Reminders.build(ScheduleInput(d.calendars, d.events, d.tasks, d.entries + withAhead.toggl), settings, now, zone, fired = fired, since = since, gap = Alarms.gap(app, looked(repo.state.value), now))
        } else {
            emptyList()
        }
        // Routines with Herinneren (spec "Routines"): from the loaded routines, kept apart from Google.
        val routines = app.routines.state.value.takeIf { it.loaded && app.routines.ready() && Notifications.canShow(app) }
        fun routineReminders(horizon: Long) = routines?.let {
            Reminders.routines(Routines.reminders(it.list, it.all, java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone), zone, horizon, settings.weekStart), zone, settings.notify)
        }.orEmpty()
        // Tasks of the same project and routines of the same category at the same moment: one notification.
        fun oneEach(list: List<Reminder>) = Reminders.combine(list.sortedBy { it.at }) { id -> settings.project(id)?.name }
        // A routine's reminder that never showed (the phone was off) comes now, while its moment is still open.
        // A snoozed routine moment doesn't repeat ("Blijven herinneren") before its snooze is over.
        // What was done or ticked off since doesn't come back on the watch either. It stays kept: an undo makes
        // it due again, and [ReminderReceiver] looks once more when it goes off.
        val snoozed = Alarms.snoozed(app).mapNotNull { k -> Restore.standing(app, k.reminder)?.let { it to k.time } }
        val coming = NotifyRestore.withoutSnoozed(routineReminders(2 * Dates.DAY), snoozed)
        val late = routines?.let {
            val local = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone)
            val past = Reminders.routines(Routines.reminders(it.list, it.all, local.minusNanos(NotifyRestore.LATE_ROUTINE_MS * 1_000_000), zone, NotifyRestore.LATE_ROUTINE_MS, settings.weekStart), zone, settings.notify)
            NotifyRestore.lateRoutines(past, coming, fired, now, since) { r -> NotifyRestore.stillOpen(NotifyRestore.momentState(r, it.list, it.all, local)) }
        }.orEmpty()
        Alarms.schedule(app, oneEach(reminders + coming + late))
        Restore.clearDone(app)
        val run = d.running
        // The widgets show a running Toggl timer too; the notification doesn't.
        Alarms.widgetHour(app, Toggl.barTimer(run, withAhead.toggl)?.start)
        if (run != null) {
            Notifications.showTimer(
                app,
                run,
                settings.project(run.projectId)?.name,
                problem?.takeIf { it.first == run.id }?.second,
                stopOpensApp = TimeTracking.stopNeedsApp(settings.project(run.projectId)?.time, run),
                color = settings.project(run.projectId)?.color?.let { hexColor(it).toArgb() },
            )
        } else {
            problem = null
            Notifications.hideTimer(app)
        }
        // Long press on the app icon: Timer starten or stoppen follows the timer.
        val canTime = NewKinds.canTrackTime(settings.projects, { app.accounts.isConnected(Service.NOTION, it) }, { app.accounts.isConnected(Service.TOGGL, it) })
        Shortcuts.update(app, running = run != null, canTime = canTime)
        // Before the watch: Google Play services can take long to answer, and the widgets don't wait for that (Wim, 2026-12-29).
        Widgets.updateAll(app)
        // The watch gets the coming days' reminders for its own alarms, so they also come while the
        // phone is out of reach (Wim, 2026-12-12).
        val ahead = if (app.accounts.keepsData(Service.GOOGLE) && Notifications.canShow(app)) {
            Reminders.build(ScheduleInput(d.calendars, d.events, d.tasks, d.entries + withAhead.toggl), settings, now, zone, horizon = ReminderRules.HORIZON_MS)
        } else {
            emptyList()
        } + NotifyRestore.withoutSnoozed(routineReminders(ReminderRules.HORIZON_MS), snoozed) +
            // A snooze comes back on the watch too while the phone is out of reach.
            snoozed.map { (r, due) -> r.copy(at = due) }
        WatchSync.reminders(
            app,
            WatchData.reminders(
                oneEach(ahead),
                { Notifications.reminderText(app, it, now = it.at) },
                now,
                { Notifications.reminderTitle(app, it) },
                // The same buttons as the phone's notification (Wim, 2026-12-18).
                { QuickActionReceiver.buttonNames(app, it, withAhead) },
                { Alarms.encode(it) },
            ),
        )
        WatchSync.push(app)
    }

    /**
     * The periodic refresh: sync both documents and load the coming days. While the app is open
     * only the coming days are loaded, so the range it shows stays as it is.
     */
    suspend fun refresh(app: PlannerApp, toggl: Boolean = false) {
        app.ensureStarted()
        if (app.accounts.signInUnknown) app.accounts.reopen()
        if (!app.accounts.isConnected(Service.GOOGLE)) {
            // Nothing can be loaded while it is expired; the alarms of the coming days still move on.
            if (app.accounts.keepsData(Service.GOOGLE)) update(app)
            return
        }
        app.repository.syncDocs()
        if (!app.foreground && app.routines.ready()) {
            app.routines.load()
            // Linked routines tick off for what Health Connect logged (needs its background permission).
            HealthSync.run(app)
        }
        if (!app.foreground) {
            val (from, to) = app.repository.aheadWindow()
            // Everything kept: Planning can hold a long stretch when the app comes back.
            app.repository.refresh(from, to, manual = toggl, keepAll = true)
        } else {
            app.repository.refreshAhead()
        }
        update(app)
        watchCalendars(app)
    }

    /**
     * A Google calendar, a ClickUp task, a Notion page or a Toggl entry changed somewhere else
     * (the Planner server passed on the service's note). In front, the open screen loads at once;
     * otherwise a refresh runs a few seconds from now. [toggl]: Toggl is asked at once, not after
     * its usual wait.
     */
    fun changedElsewhere(app: PlannerApp, toggl: Boolean = false) {
        if (app.foreground && app.refreshRequests.subscriptionCount.value > 0 && app.refreshRequests.tryEmit(toggl)) return
        Alarms.refreshSoon(app, toggl)
    }

    /** Makes or renews the push channels of the Google calendars and the ClickUp and Toggl webhooks. */
    suspend fun watchCalendars(app: PlannerApp) {
        app.ensureStarted()
        if (!app.accounts.isConnected(Service.GOOGLE)) return
        app.calendarWatcher?.let { w -> runCatching { w.ensure(app.repository.watchTargets()) } }
        val hooks = app.hookWatcher ?: return
        val settings = app.repository.settings.value
        val teams = ServiceHooks.withoutTeam(settings).filter { app.accounts.isConnected(Service.CLICKUP, it) }.associateWith { acct ->
            // No answer: nothing is made or removed now, the hooks that are there stay.
            runSuspendCatching { app.repository.onlyClickUpTeam(acct) }.getOrElse { return }
        }
        val targets = ServiceHooks.targets(settings) { teams[it] }.filter {
            when (it) {
                is ClickUpHookTarget -> app.accounts.isConnected(Service.CLICKUP, it.acct)
                is TogglHookTarget -> app.accounts.isConnected(Service.TOGGL, it.acct)
            }
        }
        runCatching { hooks.ensure(targets) }
    }

    /** How long a stop waits to hear about a timer this phone doesn't know. */
    private const val ASK_MS = 8_000L

    /** How a stop from the notification or the watch ended. */
    enum class Stop { STOPPED, ON_PHONE, FAILED, GONE }

    /** Stop from the notification or the watch. An opdracht that cannot be chosen alone sends the user to the app. */
    suspend fun stopTimer(app: PlannerApp, entryId: String): Stop {
        app.ensureStarted()
        val repo = app.repository
        if (Toggl.togglId(entryId) != null) {
            // Toggl's timers have no notification of their own and no fields that keep them from stopping.
            val timer = repo.state.value.toggl.firstOrNull { it.id == entryId } ?: return Stop.FAILED
            if (!timer.running) return Stop.GONE
            return if (repo.stopTogglTimer(timer, quiet = true) != null) Stop.STOPPED else Stop.FAILED
        }
        fun running() = repo.state.value.data.entries.firstOrNull { it.id == entryId && it.running }
        var known = running()
        if (known == null && repo.state.value.data.entries.none { it.id == entryId }) {
            // Never heard of here (Android stopped the app right after the start): asked before the
            // timer is called gone, and its notification stays when that can't be told now.
            val told = kotlinx.coroutines.withTimeoutOrNull(ASK_MS) {
                val (from, to) = repo.aheadWindow()
                repo.refresh(from, to, keepAll = true)
                repo.state.value.errors.isEmpty()
            }
            known = running()
            if (known == null && told != true) return Stop.FAILED
        }
        if (known == null) {
            Notifications.hideTimer(app)
            return Stop.GONE
        }
        val settings = repo.settings.value
        val cfg = settings.project(known.projectId)?.time
        // What this phone knows of the fields can be out of date (the timer was started or filled in
        // on another device): before saying something is missing, Notion is asked what it holds now.
        val entry = if (TimeTracking.stopNeedsApp(cfg, known) || (cfg?.opdracht != null && known.opdrachtIds.isEmpty())) {
            repo.reloadEntry(entryId) ?: known
        } else {
            known
        }
        val projectName = settings.project(entry.projectId)?.name
        // The project's colour stays on the notification when stopping needs the app or fails.
        val color = settings.project(entry.projectId)?.color?.let { hexColor(it).toArgb() }
        // A required description or extra field can only be filled in in the app.
        if (TimeTracking.stopNeedsApp(cfg, entry)) {
            val needsDescription = cfg?.descriptionRequired == true && entry.description.isBlank()
            problem = entry.id to app.inAppLanguage().getString(if (needsDescription) R.string.timer_needs_description else R.string.timer_needs_fields)
            Notifications.showTimer(app, entry, projectName, problem?.second, stopOpensApp = true, color = color)
            return Stop.ON_PHONE
        }
        var opdracht: String? = null
        if (cfg?.opdracht != null && entry.opdrachtIds.isEmpty()) {
            val task = entry.taskIds.firstOrNull()?.let { id -> repo.state.value.data.tasks.firstOrNull { it.id == id } }
            val options = repo.opdrachtOptions(entry.projectId, task).map { it.first }
            opdracht = TimeTracking.pickOpdracht(options, task?.let { app.device.get(to.wim.planner.data.repo.DeviceKeys.OPDRACHT + it.id) })
            if (opdracht == null && options.isNotEmpty()) {
                problem = entry.id to app.inAppLanguage().getString(R.string.timer_needs_opdracht)
                Notifications.showTimer(app, entry, projectName, problem?.second, color = color)
                return Stop.ON_PHONE
            }
        }
        return if (repo.stopTimer(entry, opdracht)) {
            problem = null
            Notifications.hideTimer(app)
            Stop.STOPPED
        } else {
            problem = entry.id to app.inAppLanguage().getString(R.string.timer_stop_failed)
            Notifications.showTimer(app, entry, projectName, problem?.second, color = color)
            Stop.FAILED
        }
    }
}
