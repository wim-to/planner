package to.wim.planner.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * The buttons on a reminder (spec section 6, "Meldingen", quick actions). They write through the
 * same repository calls as the app's own buttons, so they work with the app closed. As in the app
 * (spec 4.4): Voltooid asks first (the notification turns into the question), and a finished
 * change shows what it did with Ongedaan maken for a few seconds.
 */
class QuickActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val r = Alarms.decode(intent.getStringExtra(EXTRA_REMINDER)) ?: return
        val app = context.applicationContext as PlannerApp
        val id = r.id.hashCode()
        when (intent.action) {
            ACTION_SNOOZE -> {
                NotificationManagerCompat.from(app).cancel(id)
                snooze(app, r)
                return
            }
            ACTION_ASK_COMPLETE -> {
                val local = localOnly(app, id)
                val bundle = bundleOf(app, id)?.takeIf { ':' in it } ?: Notifications.bundleKey(app, r.kind)
                NotifyGroups.post({ Notifications.postSummary(app, r.kind, bundle, local, onlyIfMissing = true) }) { Notifications.post(app, id, ask(app, r, local, bundle)) }
                return
            }
            ACTION_CANCEL -> {
                val done = goAsync()
                app.appScope.launch {
                    try {
                        show(app, r)
                    } finally {
                        done.finish()
                    }
                }
                return
            }
        }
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
                NotificationManagerCompat.from(app).cancel(id)
                runCatching { undo() }
            }
            ACTION_STOP -> {
                val entryId = r.target.removePrefix("time:")
                NotificationManagerCompat.from(app).cancel(id)
                Background.stopTimer(app, entryId)
            }
            ACTION_COMPLETE, ACTION_TOMORROW -> if (r.combined) runAll(app, r, intent.action == ACTION_COMPLETE) else {
                val task = repo.state.value.data.tasks.firstOrNull { "task:${it.id}" == r.target }
                if (task == null) {
                    NotificationManagerCompat.from(app).cancel(id)
                    return
                }
                // A Notion database without "Status bij voltooien" and several done statuses: the app asks which.
                if (intent.action == ACTION_COMPLETE && repo.completeChoices(task).isNotEmpty()) {
                    show(app, r, problem = words.getString(R.string.notify_complete_in_app))
                    return
                }
                val (ok, notice) = capture(repo) {
                    if (intent.action == ACTION_COMPLETE) {
                        repo.canComplete(task) && repo.completeTask(task)
                    } else {
                        val zone = ZoneId.systemDefault()
                        repo.planTask(task, QuickActions.tomorrow(Planning.planOf(task, zone), System.currentTimeMillis(), zone))
                    }
                }
                if (!ok) {
                    // The reminder comes back, with why where the app would say it.
                    show(app, r, problem = notice?.let { Format.notice(words.resources, it) } ?: words.getString(R.string.notify_action_failed))
                    return
                }
                val undo: (suspend () -> Unit)? = when (notice) {
                    is Notice.TaskCompleted -> notice.undo
                    is Notice.Planned -> notice.undo ?: { repo.planTask(notice.task, notice.previous, quiet = true); Unit }
                    else -> null
                }
                val text = notice?.let { Format.notice(words.resources, it) } ?: words.getString(R.string.notice_task_completed)
                val bundle = Notifications.bundleKey(app, r.kind)
                NotifyGroups.post({ Notifications.postSummary(app, r.kind, bundle, onWatch = true, onlyIfMissing = true) }) { Notifications.post(app, id, result(app, r, text, undo, bundle)) }
            }
            ACTION_ROUTINE_DONE, ACTION_ROUTINE_SKIP -> {
                // Gedaan / Overslaan: no question first (spec "Routines"); Later is the usual snooze.
                // Combined (Alles gedaan / Alles overslaan): each routine of the moment.
                NotificationManagerCompat.from(app).cancel(id)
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
                    result.ok -> NotificationManagerCompat.from(app).cancel(id)
                    // A description, task or field only the app can fill in: open the task or event there.
                    result.problem == WatchResult.ON_PHONE -> show(app, r, problem = words.getString(if (event) R.string.notify_start_event_in_app else R.string.notify_start_in_app))
                    else -> show(app, r, problem = words.getString(R.string.notify_action_failed))
                }
            }
        }
    }

    /** Ticks off the routine moment of the reminder [r] as [state] ("done" or "skipped"); false when that did not go through. */
    private suspend fun tickRoutine(app: PlannerApp, r: Reminder, state: String): Boolean {
        val (key, day, time) = Reminders.routineMoment(r.id) ?: return true
        val store = app.routines
        val routine = store.state.value.list.firstOrNull { it.key == key } ?: return true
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

    /**
     * Alles voltooien ([complete]) or Morgen on a combined reminder: each of its tasks, as the app's
     * own buttons. Ongedaan maken takes them all back. One that only the app can finish (a Notion
     * database that asks which done status) sends the whole lot to the app.
     */
    private suspend fun runAll(app: PlannerApp, r: Reminder, complete: Boolean) {
        val repo = app.repository
        val words = app.inAppLanguage()
        val id = r.id.hashCode()
        val tasks = r.parts.map { it.target }.distinct().mapNotNull { t -> repo.state.value.data.tasks.firstOrNull { "task:${it.id}" == t } }
        if (tasks.isEmpty()) {
            NotificationManagerCompat.from(app).cancel(id)
            return
        }
        if (complete && tasks.any { repo.completeChoices(it).isNotEmpty() }) {
            show(app, r, problem = words.getString(R.string.notify_complete_in_app))
            return
        }
        val undos = ArrayList<suspend () -> Unit>()
        var done = 0
        var lastProblem: Notice? = null
        val zone = ZoneId.systemDefault()
        for (task in tasks) {
            val (ok, notice) = capture(repo) {
                if (complete) repo.canComplete(task) && repo.completeTask(task)
                else repo.planTask(task, QuickActions.tomorrow(Planning.planOf(task, zone), System.currentTimeMillis(), zone))
            }
            if (!ok) {
                lastProblem = notice
                continue
            }
            done++
            when (notice) {
                is Notice.TaskCompleted -> notice.undo?.let { undos.add(it) }
                is Notice.Planned -> undos.add(notice.undo ?: { repo.planTask(notice.task, notice.previous, quiet = true); Unit })
                else -> Unit
            }
        }
        if (done == 0) {
            show(app, r, problem = lastProblem?.let { Format.notice(words.resources, it) } ?: words.getString(R.string.notify_action_failed))
            return
        }
        val text = words.resources.getQuantityString(if (complete) R.plurals.notice_tasks_completed else R.plurals.notice_tasks_tomorrow, done, done)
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
        ok to (list.lastOrNull { it is Notice.TaskCompleted || it is Notice.Planned } ?: list.lastOrNull())
    }

    /** The reminder turned into the question "Taak voltooien?" (Annuleren / Voltooien). */
    private fun ask(app: Context, r: Reminder, local: Boolean, bundle: String): android.app.Notification {
        val words = app.inAppLanguage()
        return NotificationCompat.Builder(app, Notifications.CH_TASKS)
            .setSmallIcon(R.drawable.ic_notify_task)
            .ownIcon()
            .setGroup(bundle)
            .setContentTitle(if (r.combined) words.resources.getQuantityString(R.plurals.task_complete_all_title, r.parts.size, r.parts.size) else words.getString(R.string.task_complete_title))
            .setContentText(if (r.combined) Notifications.reminderText(app, r) else r.title)
            .setSilent(true)
            .setContentIntent(Notifications.openIntent(app, r.target, r.id.hashCode()))
            // Where the reminder was copied to the watch, the question is too.
            .setLocalOnly(local)
            .extend(NotificationCompat.WearableExtender().setDismissalId(to.wim.planner.watch.WatchCodec.dismissalId(r.id)))
            .addAction(0, words.getString(R.string.action_cancel), pending(app, ACTION_CANCEL, r))
            .addAction(0, words.getString(if (r.combined) R.string.action_complete_all else R.string.action_complete), pending(app, ACTION_COMPLETE, r))
            .build()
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
        const val ACTION_ASK_COMPLETE = "to.wim.planner.notify.ASK_COMPLETE"
        const val ACTION_COMPLETE = "to.wim.planner.notify.COMPLETE"
        const val ACTION_CANCEL = "to.wim.planner.notify.CANCEL"
        const val ACTION_TOMORROW = "to.wim.planner.notify.TOMORROW"
        const val ACTION_START = "to.wim.planner.notify.START"
        const val ACTION_STOP = "to.wim.planner.notify.STOP"
        const val ACTION_UNDO = "to.wim.planner.notify.UNDO"
        const val ACTION_ROUTINE_DONE = "to.wim.planner.notify.ROUTINE_DONE"
        const val ACTION_ROUTINE_SKIP = "to.wim.planner.notify.ROUTINE_SKIP"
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
            QuickAction.COMPLETE -> pending(ctx, ACTION_ASK_COMPLETE, r)
            QuickAction.TOMORROW -> pending(ctx, ACTION_TOMORROW, r)
            QuickAction.START -> pending(ctx, ACTION_START, r)
            QuickAction.STOP -> pending(ctx, ACTION_STOP, r)
            QuickAction.PLAN -> Notifications.openIntent(ctx, r.target, ("plan:" + r.id).hashCode(), cancel = r.id.hashCode())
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

        /** Shows [r] again in [QuickActions.SNOOZE_MS], through the same receiver as its first time. */
        fun snooze(ctx: Context, r: Reminder, now: Long = System.currentTimeMillis()) {
            val am = ctx.getSystemService(AlarmManager::class.java) ?: return
            // Its own action, so rescheduling the regular alarms never cancels it.
            val i = Intent(ctx, ReminderReceiver::class.java)
                .setAction("snooze:${r.id}")
                .putExtra(ReminderReceiver.EXTRA_REMINDER, Alarms.encode(r))
            val pi = PendingIntent.getBroadcast(ctx, ("snooze:" + r.id).hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val at = now + QuickActions.SNOOZE_MS
            val exact = (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) &&
                runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }.isSuccess
            if (!exact) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }

        /** Shows [r] again as it first came (after Annuleren, or a button that did not go through, then with [problem]). */
        suspend fun show(app: PlannerApp, r: Reminder, problem: String? = null) {
            app.ensureStarted()
            Notifications.showReminder(app, r, onWatch = localOnly(app, r.id.hashCode()), actions = actionsFor(app, r), problem = problem, quiet = true)
        }

        /** The bundle the notification [id] that shows now is in. */
        fun bundleOf(ctx: Context, id: Int): String? {
            val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return null
            return runCatching { nm.activeNotifications.firstOrNull { it.id == id && it.tag == null }?.notification?.group }.getOrNull()
        }

        /** The notification [id] shows now stays on the phone (Planner's watch app has its own copy). */
        fun localOnly(ctx: Context, id: Int): Boolean {
            val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return false
            val n = runCatching { nm.activeNotifications.firstOrNull { it.id == id } }.getOrNull() ?: return false
            return n.notification.flags and android.app.Notification.FLAG_LOCAL_ONLY != 0
        }

        /** The buttons [r] gets now, with what the loaded data says about its event or task. */
        fun actionsFor(app: PlannerApp, r: Reminder): Notifications.Buttons {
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
                    val st = repo.withAhead(repo.state.value)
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
