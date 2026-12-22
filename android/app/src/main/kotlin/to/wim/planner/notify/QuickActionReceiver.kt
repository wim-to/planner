package to.wim.planner.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.planner.PlannerApp
import to.wim.planner.R
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.QuickAction
import to.wim.planner.data.model.QuickActions
import to.wim.planner.data.model.Reminder
import to.wim.planner.data.model.ReminderKind
import to.wim.planner.data.model.Reminders
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.WatchData
import to.wim.planner.data.repo.Notice
import to.wim.planner.data.repo.PlannerRepository
import to.wim.planner.ui.Format
import to.wim.planner.watch.WatchAction
import to.wim.planner.watch.WatchResult
import to.wim.planner.watch.WatchStart
import to.wim.planner.watch.WatchSync
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * The buttons on a reminder (spec section 6, "Meldingen", quick actions). They write through the
 * same repository calls as the app's own buttons, so they work with the app closed. Voltooien
 * opens the task in the app with its "Taak voltooien?" question (Wim, 2026-12-17; spec 4.4), and a
 * finished change shows what it did with Ongedaan maken for a few seconds.
 */
class QuickActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val r = Alarms.decode(intent.getStringExtra(EXTRA_REMINDER)) ?: return
        val app = context.applicationContext as PlannerApp
        val id = r.id.hashCode()
        if (intent.action in LEGACY_ACTIONS) {
            // Voltooien/Annuleren on a reminder posted before 3.7: it shows again with today's buttons.
            val done = goAsync()
            app.appScope.launch {
                try { show(app, r) } finally { done.finish() }
            }
            return
        }
        // A button answers the reminder: it doesn't come back after a restart (unless it shows again).
        Alarms.gone(app, id)
        // Swiped away or a button: the watch's copy goes too (Wim, 2026-12-18). Not for Ongedaan maken.
        val dismiss = if (intent.action != ACTION_UNDO) Notifications.dismissIds(r) else null
        when (intent.action) {
            ACTION_DISMISSED, ACTION_SNOOZE -> {
                if (intent.action == ACTION_SNOOZE) {
                    Notifications.cancelReminder(app, id)
                    snooze(app, r)
                }
                // Kept alive until the watch heard it, else a stopped process left the watch's copy.
                val pending = goAsync()
                val snoozed = intent.action == ACTION_SNOOZE
                app.appScope.launch {
                    try {
                        withTimeoutOrNull(4_000) { WatchSync.dismiss(app, dismiss.orEmpty()) }
                        // Planned again without the snoozed moment's repeats (also the watch's own alarms).
                        if (snoozed) withTimeoutOrNull(5_000) { app.ensureStarted(); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Background.update(app) } }
                    } finally {
                        pending.finish()
                    }
                }
                return
            }
        }
        if (dismiss != null) app.appScope.launch { WatchSync.dismiss(app, dismiss) }
        val done = goAsync()
        app.appScope.launch {
            try {
                run(app, r, intent)
            } finally {
                done.finish()
            }
        }
    }

    private suspend fun run(app: PlannerApp, r: Reminder, intent: Intent) {
        app.ensureStarted()
        val repo = app.repository
        // Texts in the app's language, as its screens (AppLocale.kt).
        val words = app.inAppLanguage()
        val id = r.id.hashCode()
        when (intent.action) {
            ACTION_UNDO -> {
                val undo = undos.remove(intent.getStringExtra(EXTRA_TOKEN)) ?: return
                Notifications.cancelReminder(app, id)
                runCatching { undo() }
            }
            ACTION_STOP -> {
                val entryId = r.target.removePrefix("time:")
                Notifications.cancelReminder(app, id)
                Background.stopTimer(app, entryId)
            }
            ACTION_TOMORROW -> if (r.combined) tomorrowAll(app, r) else {
                val task = repo.state.value.data.tasks.firstOrNull { "task:${it.id}" == r.target }
                if (task == null) {
                    Notifications.cancelReminder(app, id)
                    return
                }
                val (ok, notice) = capture(repo) {
                    val zone = ZoneId.systemDefault()
                    repo.planTask(task, QuickActions.tomorrow(Planning.planOf(task, zone), System.currentTimeMillis(), zone))
                }
                if (!ok) {
                    // The reminder comes back, with why where the app would say it.
                    show(app, r, problem = notice?.let { Format.notice(words.resources, it) } ?: words.getString(R.string.notify_action_failed))
                    return
                }
                val undo: (suspend () -> Unit)? = when (notice) {
                    is Notice.Planned -> notice.undo ?: { repo.planTask(notice.task, notice.previous, quiet = true); Unit }
                    else -> null
                }
                val text = notice?.let { Format.notice(words.resources, it) } ?: words.resources.getQuantityString(R.plurals.notice_tasks_tomorrow, 1, 1)
                val bundle = Notifications.bundleKey(app, r.kind)
                NotifyGroups.post({ Notifications.postSummary(app, r.kind, bundle, onWatch = true, onlyIfMissing = true) }) { Notifications.post(app, id, result(app, r, text, undo, bundle)) }
            }
            ACTION_ROUTINE_DONE, ACTION_ROUTINE_SKIP -> {
                // Gedaan / Overslaan: no question first (spec "Routines"); Later is the usual snooze.
                // Combined (Alles gedaan / Alles overslaan): each routine of the moment.
                Notifications.cancelReminder(app, id)
                val store = app.routines
                if (!store.ready()) return
                if (!store.state.value.loaded || store.state.value.error != null) store.load()
                val state = if (intent.action == ACTION_ROUTINE_DONE) "done" else "skipped"
                val ok = (if (r.combined) r.parts else listOf(r)).map { tickRoutine(app, it, state) }
                if (ok.any { !it }) show(app, r, problem = words.getString(R.string.notify_action_failed))
                else Background.update(app)
            }
            ACTION_START -> {
                // A task's reminder starts a timer on the task; an event's the one its "Timer starten" fills in.
                val event = r.target.startsWith("event:")
                val result = to.wim.planner.watch.WatchActions.run(
                    app,
                    WatchAction(
                        id = "notify:${r.id}",
                        type = WatchAction.START,
                        target = if (event) r.target.removePrefix("event:") else r.target.removePrefix("task:"),
                        kind = if (event) WatchStart.EVENT else WatchStart.TASK,
                        switch = true,
                    ),
                )
                when {
                    result.ok -> Notifications.cancelReminder(app, id)
                    // A description, task or field only the app can fill in: open the task or event there.
                    result.problem == WatchResult.ON_PHONE -> show(app, r, problem = words.getString(if (event) R.string.notify_start_event_in_app else R.string.notify_start_in_app))
                    else -> show(app, r, problem = words.getString(R.string.notify_action_failed))
                }
            }
        }
    }

    /** Morgen on a combined reminder: each of its tasks, as the app's own button. Ongedaan maken takes them all back. */
    private suspend fun tomorrowAll(app: PlannerApp, r: Reminder) {
        val repo = app.repository
        val words = app.inAppLanguage()
        val id = r.id.hashCode()
        val tasks = r.parts.map { it.target }.distinct().mapNotNull { t -> repo.state.value.data.tasks.firstOrNull { "task:${it.id}" == t } }
        if (tasks.isEmpty()) {
            Notifications.cancelReminder(app, id)
            return
        }
        val undos = ArrayList<suspend () -> Unit>()
        var done = 0
        var lastProblem: Notice? = null
        val zone = ZoneId.systemDefault()
        for (task in tasks) {
            val (ok, notice) = capture(repo) { repo.planTask(task, QuickActions.tomorrow(Planning.planOf(task, zone), System.currentTimeMillis(), zone)) }
            if (!ok) {
                lastProblem = notice
                continue
            }
            done++
            if (notice is Notice.Planned) undos.add(notice.undo ?: { repo.planTask(notice.task, notice.previous, quiet = true); Unit })
        }
        if (done == 0) {
            show(app, r, problem = lastProblem?.let { Format.notice(words.resources, it) } ?: words.getString(R.string.notify_action_failed))
            return
        }
        val text = words.resources.getQuantityString(R.plurals.notice_tasks_tomorrow, done, done)
        val undo: (suspend () -> Unit)? = if (undos.isEmpty()) null else ({ undos.asReversed().forEach { runCatching { it() } } })
        val bundle = Notifications.bundleKey(app, r.kind)
        NotifyGroups.post({ Notifications.postSummary(app, r.kind, bundle, onWatch = true, onlyIfMissing = true) }) { Notifications.post(app, id, result(app, r, text, undo, bundle)) }
    }

    /** Runs [block] and catches the notice it emits (its text and undo), as the app's snackbar would. */
    private suspend fun capture(repo: PlannerRepository, block: suspend () -> Boolean): Pair<Boolean, Notice?> = coroutineScope {
        val seen = ArrayList<Notice>()
        val listener = launch(start = CoroutineStart.UNDISPATCHED) { repo.notices.collect { synchronized(seen) { seen.add(it) } } }
        val ok = runCatching { block() }.getOrDefault(false)
        // The notice is emitted inside the call; let the collector take it.
        delay(50)
        listener.cancel()
        val list = synchronized(seen) { seen.toList() }
        ok to (list.lastOrNull { it is Notice.Planned } ?: list.lastOrNull())
    }

    /** What a button did, with Ongedaan maken for [QuickActions.UNDO_MS]. */
    private fun result(app: Context, r: Reminder, text: String, undo: (suspend () -> Unit)?, bundle: String): android.app.Notification {
        val words = app.inAppLanguage()
        val routine = r.kind == ReminderKind.ROUTINE
        val b = NotificationCompat.Builder(app, if (routine) Notifications.CH_ROUTINES else Notifications.CH_TASKS)
            .setSmallIcon(if (routine) R.drawable.ic_notify_routine else R.drawable.ic_notify_task)
            .ownIcon()
            .setGroup(bundle)
            .setContentTitle(text)
            .setSilent(true)
            .setLocalOnly(true)
            .setAutoCancel(true)
            .setTimeoutAfter(QuickActions.UNDO_MS)
        if (undo != null) {
            val token = r.id + "@" + System.nanoTime()
            undos[token] = undo
            b.addAction(0, words.getString(R.string.action_undo), pending(app, ACTION_UNDO, r) { it.putExtra(EXTRA_TOKEN, token) })
        }
        return b.build()
    }

    companion object {
        const val ACTION_SNOOZE = "to.wim.planner.notify.SNOOZE"

        /** Buttons of reminders posted before Voltooien opened the app (3.7); see [onReceive]. */
        val LEGACY_ACTIONS = setOf("to.wim.planner.notify.ASK_COMPLETE", "to.wim.planner.notify.COMPLETE", "to.wim.planner.notify.CANCEL")
        const val ACTION_TOMORROW = "to.wim.planner.notify.TOMORROW"
        const val ACTION_START = "to.wim.planner.notify.START"
        const val ACTION_STOP = "to.wim.planner.notify.STOP"
        const val ACTION_UNDO = "to.wim.planner.notify.UNDO"
        const val ACTION_ROUTINE_DONE = "to.wim.planner.notify.ROUTINE_DONE"
        const val ACTION_ROUTINE_SKIP = "to.wim.planner.notify.ROUTINE_SKIP"
        /** The reminder was swiped away (its delete intent): it stays away after a restart. */
        const val ACTION_DISMISSED = "to.wim.planner.notify.DISMISSED"
        const val EXTRA_REMINDER = "reminder"
        const val EXTRA_TOKEN = "token"

        /** Undo of a change made from a notification; only while Planner's process lives (the button lasts seconds). */
        private val undos = ConcurrentHashMap<String, suspend () -> Unit>()

        fun pending(ctx: Context, action: String, r: Reminder, extra: (Intent) -> Unit = {}): PendingIntent {
            val i = Intent(ctx, QuickActionReceiver::class.java)
                .setAction(action)
                // One PendingIntent per reminder and button.
                .setData(Uri.parse("planner-notify:${Uri.encode(r.id)}"))
                .putExtra(EXTRA_REMINDER, Alarms.encode(r))
            extra(i)
            return PendingIntent.getBroadcast(ctx, r.id.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        /** The PendingIntent for [a] on the reminder [r]; null for one that opens nothing here. */
        fun intentFor(ctx: Context, a: QuickAction, r: Reminder, location: String?, joinUrl: String?): PendingIntent? = when (a) {
            QuickAction.SNOOZE -> pending(ctx, ACTION_SNOOZE, r)
            // Voltooien opens the task (all of a combined reminder's) with "Taak voltooien?"; the reminder goes.
            QuickAction.COMPLETE -> Notifications.openIntent(ctx, QuickActions.completeTarget(r), ("complete:" + r.id).hashCode(), cancel = r.id.hashCode(), dismiss = Notifications.dismissIds(r))
            QuickAction.TOMORROW -> pending(ctx, ACTION_TOMORROW, r)
            QuickAction.START -> pending(ctx, ACTION_START, r)
            QuickAction.STOP -> pending(ctx, ACTION_STOP, r)
            QuickAction.PLAN -> Notifications.openIntent(ctx, r.target, ("plan:" + r.id).hashCode(), cancel = r.id.hashCode(), dismiss = Notifications.dismissIds(r))
            QuickAction.ROUTE -> location?.let { view(ctx, QuickActions.routeUrl(it), "route:" + r.id) }
            QuickAction.JOIN -> joinUrl?.let { view(ctx, it, "join:" + r.id) }
            QuickAction.DONE -> pending(ctx, ACTION_ROUTINE_DONE, r)
            QuickAction.SKIP -> pending(ctx, ACTION_ROUTINE_SKIP, r)
            // +1 on a count routine: the same tick-off, which adds one to today's count.
            QuickAction.ADD -> pending(ctx, ACTION_ROUTINE_DONE, r)
        }

        private fun view(ctx: Context, url: String, key: String): PendingIntent =
            PendingIntent.getActivity(
                ctx,
                key.hashCode(),
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        /**
         * Shows [r] again later ([QuickActions.snoozeMs]: 15 minutes for an event or birthday, 30 for a
         * task or routine), through the same receiver as its first time. Kept, so a restart of the
         * phone or a stopped Planner doesn't lose it ([Alarms.snooze]).
         */
        fun snooze(ctx: Context, r: Reminder, now: Long = System.currentTimeMillis()) {
            val again = QuickActions.snoozed(r, now)
            Alarms.snooze(ctx, again, again.at)
        }

        /**
         * Shows [r] again as it first came (after a button that did not go through, then with
         * [problem]; or after a restart). As a new showing ([QuickActions.reshown]): the one before
         * may have been taken away, and Wear OS would take one with its dismissal id away at once.
         */
        suspend fun show(app: PlannerApp, r: Reminder, problem: String? = null) {
            app.ensureStarted()
            val again = QuickActions.reshown(r, System.currentTimeMillis())
            Notifications.showReminder(app, again, onWatch = localOnly(app, r.id.hashCode()), actions = actionsFor(app, again), problem = problem, quiet = true)
        }

        /** The notification [id] shows now stays on the phone (Planner's watch app has its own copy). */
        fun localOnly(ctx: Context, id: Int): Boolean {
            val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return false
            val n = runCatching { nm.activeNotifications.firstOrNull { it.id == id } }.getOrNull() ?: return false
            return n.notification.flags and android.app.Notification.FLAG_LOCAL_ONLY != 0
        }

        /** Ticks off the routine moment of the reminder [r] as [state] ("done" or "skipped"); false when that did not go through. */
        suspend fun tickRoutine(app: PlannerApp, r: Reminder, state: String): Boolean {
            val (key, day, time) = Reminders.routineMoment(r.id) ?: return true
            val store = app.routines
            // Not loaded (or deleted): nothing is saved, so it doesn't say it was.
            val routine = store.state.value.list.firstOrNull { it.key == key } ?: return false
            val now = store.now()
            val moment = Routines.calendarMoments(listOf(routine), store.state.value.all, java.time.LocalDate.parse(day), now, store.state.value.series).firstOrNull { it.time == time }
            return runCatching {
                when {
                    moment != null -> store.tickMoment(moment, state)
                    day == now.toLocalDate().toString() -> store.tick(routine, state, time, pick = true)
                    else -> null
                }
                true
            }.getOrDefault(false)
        }

        /** The names of [r]'s buttons ([actionsFor]) for the watch's copy ([WatchData.notice] keeps those that work there). */
        fun buttonNames(app: PlannerApp, r: Reminder, ahead: to.wim.planner.data.repo.PlannerState? = null): List<String> =
            runCatching { actionsFor(app, r, ahead).actions.map { it.name } }.getOrDefault(emptyList())

        /**
         * A button on the watch's copy of a reminder ([WatchAction.QUICK], Wim 2026-12-18): what the
         * same button on the phone does, without its Ongedaan maken (the watch shows what it did).
         * Voltooien completes at once (the watch asked first; a done status still to choose it asks too).
     * The phone's own notification of it goes.
         */
        suspend fun fromWatch(app: PlannerApp, action: WatchAction): WatchResult {
            fun answer(ok: Boolean, problem: String? = WatchResult.FAILED) = WatchResult(action.id, ok, if (ok) null else problem)
            val r = Alarms.decode(action.target) ?: return answer(false, WatchResult.GONE)
            val button = runCatching { QuickAction.valueOf(action.button.orEmpty()) }.getOrNull() ?: return answer(false)
            app.ensureStarted()
            val repo = app.repository
            val id = r.id.hashCode()
            val result = when (button) {
                QuickAction.SNOOZE -> {
                    snooze(app, r)
                    answer(true)
                }
                QuickAction.START, QuickAction.STOP -> {
                    val event = r.target.startsWith("event:")
                    to.wim.planner.watch.WatchActions.run(
                        app,
                        if (button == QuickAction.STOP) {
                            WatchAction(action.id, WatchAction.STOP, target = r.target.removePrefix("time:"))
                        } else {
                            WatchAction(
                                id = action.id,
                                type = WatchAction.START,
                                target = if (event) r.target.removePrefix("event:") else r.target.removePrefix("task:"),
                                kind = if (event) WatchStart.EVENT else WatchStart.TASK,
                                switch = action.switch,
                            )
                        },
                    )
                }
                QuickAction.COMPLETE -> {
                    val ids = QuickActions.completeIds(QuickActions.completeTarget(r).removePrefix("complete:"))
                    val tasks = ids.mapNotNull { t -> repo.state.value.data.tasks.firstOrNull { it.id == t } }
                    // A done status to choose: the watch asks which one and sends it along.
                    if (tasks.isEmpty()) answer(false, WatchResult.GONE)
                    else to.wim.planner.watch.WatchActions.complete(app, action, tasks)
                }
                QuickAction.TOMORROW -> {
                    val zone = ZoneId.systemDefault()
                    val tasks = (if (r.combined) r.parts.map { it.target } else listOf(r.target)).distinct()
                        .mapNotNull { t -> repo.state.value.data.tasks.firstOrNull { "task:${it.id}" == t } }
                    if (tasks.isEmpty()) answer(false, WatchResult.GONE)
                    else answer(tasks.map { task -> runCatching { repo.planTask(task, QuickActions.tomorrow(Planning.planOf(task, zone), System.currentTimeMillis(), zone)) }.getOrDefault(false) }.all { it })
                }
                QuickAction.DONE, QuickAction.ADD, QuickAction.SKIP -> {
                    val store = app.routines
                    if (!store.ready()) return answer(false, WatchResult.ON_PHONE)
                    if (!store.state.value.loaded || store.state.value.error != null) store.load()
                    val state = if (button == QuickAction.SKIP) "skipped" else "done"
                    // The reminders follow once the watch has its answer (WatchListener).
                    answer((if (r.combined) r.parts else listOf(r)).map { tickRoutine(app, it, state) }.all { it })
                }
                // Deelnemen, Route and Inplannen open something on the phone; the watch doesn't show them.
                else -> answer(false)
            }
            // Done: the phone's own (quiet) copy goes too, as after its own button.
            if (result.ok) {
                Alarms.gone(app, id)
                Notifications.cancelReminder(app, id)
            }
            return result
        }

        /** The buttons [r] gets now, with what the loaded data says about its event or task. */
        fun actionsFor(app: PlannerApp, r: Reminder, ahead: to.wim.planner.data.repo.PlannerState? = null): Notifications.Buttons {
            val repo = app.repository
            return when {
                // Several routines of one category: Alles gedaan, Later, Alles overslaan.
                r.routinesGroup -> Notifications.Buttons(QuickActions.of(ReminderKind.ROUTINE))
                // Several tasks of one project: Alles voltooien (when each can be) and Morgen.
                r.combined -> {
                    val tasks = r.parts.map { it.target }.distinct().map { t -> repo.state.value.data.tasks.firstOrNull { "task:${it.id}" == t } }
                    Notifications.Buttons(QuickActions.combined(canComplete = tasks.isNotEmpty() && tasks.all { it != null && repo.canComplete(it) }))
                }
                r.target.startsWith("event:") -> {
                    val key = r.target.removePrefix("event:")
                    // [ahead]: the caller's, when it builds the buttons of many reminders at once.
                    val st = ahead ?: repo.withAhead(repo.state.value)
                    val e = st.data.events.firstOrNull { it.key == key }
                    val location = e?.location?.takeIf { it.isNotBlank() }
                    val join = e?.joinUrl?.takeIf { it.isNotBlank() }
                    val settings = repo.settings.value
                    val canStart = e != null && WatchData.eventTimeProject(e, Slots.isSlot(e, settings), st.membership.members[e.key].orEmpty(), settings) != null
                    Notifications.Buttons(QuickActions.of(r.kind, hasJoin = join != null, hasLocation = location != null, canStart = canStart), location, join)
                }
                r.target.startsWith("task:") -> {
                    val t = repo.state.value.data.tasks.firstOrNull { "task:${it.id}" == r.target }
                    if (t == null) {
                        Notifications.Buttons(emptyList())
                    } else {
                        val canStart = repo.settings.value.project(t.projectId)?.time != null
                        Notifications.Buttons(QuickActions.of(r.kind, canComplete = repo.canComplete(t), canStart = canStart))
                    }
                }
                r.kind == ReminderKind.LONG_RUNNING -> Notifications.Buttons(QuickActions.of(r.kind))
                Reminders.isSupply(r) -> Notifications.Buttons(emptyList())
                r.kind == ReminderKind.ROUTINE -> Notifications.Buttons(QuickActions.of(r.kind, count = Reminders.isCount(r)))
                else -> Notifications.Buttons(emptyList())
            }
        }
    }
}
