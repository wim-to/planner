package to.wim.planner.wear.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ConfirmationDialogDefaults
import androidx.wear.compose.material3.FailureConfirmationDialog
import androidx.wear.compose.material3.SuccessConfirmationDialog
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.confirmationDialogCurvedText
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import to.wim.planner.watch.WatchAction
import to.wim.planner.watch.WatchNotice
import to.wim.planner.watch.WatchResult
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.wear.MainActivity
import to.wim.planner.wear.PhoneLook
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchStore
import to.wim.planner.wear.WatchView

/** What the phone answered, shown as a short confirmation. */
data class Outcome(val ok: Boolean, val text: Int)

/** An answer to the invitation [key]; [label] for "Antwoord versturen?". */
data class Answer(val key: String, val response: String, val label: String)

/** A [button] on the reminder [notice] that waits for its question. */
data class Quick(val notice: WatchNotice, val button: String)

/** A Voltooien the phone can only do with a done status: [action] goes again with the one picked from [choices]. */
data class Choosing(val action: WatchAction, val done: Int, val onOk: () -> Unit, val choices: List<String>)

/** A timer to start; [title] for the "Timer wisselen?" question. */
data class StartRequest(val kind: String, val id: String, val title: String)

/** Sends taps to the phone and keeps what the screens show while it answers. */
class Phone(private val scope: CoroutineScope, private val context: Context) {
    var busy by mutableStateOf(false)
        private set
    var outcome by mutableStateOf<Outcome?>(null)
    /** Waiting for "Timer wisselen?" (a timer already runs). */
    var switching by mutableStateOf<StartRequest?>(null)
    /** Waiting for "Taak voltooien?". */
    var completing by mutableStateOf<Pair<String, String>?>(null)

    private fun send(action: WatchAction, done: Int, onOk: () -> Unit = {}) {
        if (busy) return
        scope.launch {
            busy = true
            val result = WatchStore.send(context, action)
            busy = false
            // The database has no done status chosen yet: ask which one here (as the phone's "Taak voltooien?").
            if (result.problem == WatchResult.CHOOSE && result.choices.isNotEmpty()) {
                choosing = Choosing(action, done, onOk, result.choices)
                return@launch
            }
            outcome = Outcome(result.ok, if (result.ok) done else problem(result.problem))
            if (result.ok) onOk()
        }
    }

    /** Waiting for a done status to be picked ([Routes.PICK_STATUS]). */
    var choosing by mutableStateOf<Choosing?>(null)

    fun choose(status: String) {
        val c = choosing ?: return
        choosing = null
        send(c.action.copy(id = WatchStore.newId(), status = status), c.done, c.onOk)
    }

    /** Waiting for "Antwoord versturen?". */
    var responding by mutableStateOf<Answer?>(null)

    fun confirmRespond() {
        val a = responding ?: return
        responding = null
        send(WatchAction(WatchStore.newId(), WatchAction.RESPOND, target = a.key, response = a.response), R.string.done_responded)
    }

    /** A new appointment or task ([WatchAction.NEW_EVENT], [WatchAction.NEW_TASK]); [onOk] once the phone made it. */
    fun create(action: WatchAction, done: Int, onOk: () -> Unit) = send(action, done, onOk)

    /** The timer [stopping] asks "Timer stoppen?" about, so a touch by accident doesn't stop it (Wim, 2026-12-09). */
    var stopping by mutableStateOf<String?>(null)

    /**
     * Asks first: from the timer screen (also opened from the Live Update's Stop) and from the
     * tile's Stop. The phone then decides with what Notion holds now: when a required field is still
     * empty it answers "Rond af op je telefoon".
     */
    fun stop(entryId: String) {
        if (busy) return
        stopping = entryId
    }

    fun confirmStop() {
        val id = stopping ?: return
        stopping = null
        send(WatchAction(WatchStore.newId(), WatchAction.STOP, target = id), R.string.done_stopped)
    }

    /** Starts at once, or asks "Timer wisselen?" first when a timer runs. */
    fun start(snapshot: WatchSnapshot?, request: StartRequest) {
        if (snapshot?.running != null) switching = request
        else send(WatchAction(WatchStore.newId(), WatchAction.START, target = request.id, kind = request.kind), R.string.done_started)
    }

    fun confirmSwitch() {
        val r = switching ?: return
        switching = null
        send(WatchAction(WatchStore.newId(), WatchAction.START, target = r.id, kind = r.kind, switch = true), R.string.done_started)
    }

    /** Gedaan or +1 on a routine: at once, like the phone's own button (no question first). */
    fun routine(key: String) = send(WatchAction(WatchStore.newId(), WatchAction.ROUTINE, target = key), R.string.done_routine)

    fun confirmComplete() {
        val (id, _) = completing ?: return
        completing = null
        send(WatchAction(WatchStore.newId(), WatchAction.COMPLETE, target = id), R.string.done_completed)
    }

    /** A reminder's button that asks first: Voltooien, Stoppen, or Timer starten while a timer runs. */
    var asking by mutableStateOf<Quick?>(null)

    /**
     * A button on the reminder [notice] (Wim, 2026-12-18): as on the phone. Voltooien and Stoppen ask
     * first, as the watch's own buttons do, and Timer starten while a timer runs ("Timer wisselen?").
     */
    fun quick(snapshot: WatchSnapshot?, notice: WatchNotice, button: String) {
        if (busy || notice.reminder == null) return
        val ask = when (button) {
            WatchNotice.COMPLETE, WatchNotice.STOP -> true
            WatchNotice.START -> snapshot?.running != null
            else -> false
        }
        if (ask) asking = Quick(notice, button) else sendQuick(Quick(notice, button))
    }

    fun confirmQuick() {
        val q = asking ?: return
        asking = null
        sendQuick(q)
    }

    private fun sendQuick(q: Quick) {
        val done = when (q.button) {
            WatchNotice.SNOOZE -> R.string.done_snoozed
            WatchNotice.START -> R.string.done_started
            WatchNotice.STOP -> R.string.done_stopped
            WatchNotice.COMPLETE -> if (q.notice.parts.isNotEmpty()) R.string.done_completed_all else R.string.done_completed
            WatchNotice.TOMORROW -> R.string.done_tomorrow
            WatchNotice.SKIP -> R.string.done_skipped
            else -> R.string.done_routine
        }
        val action = WatchAction(WatchStore.newId(), WatchAction.QUICK, target = q.notice.reminder, button = q.button, switch = q.button == WatchNotice.START)
        send(action, done) { to.wim.planner.wear.Notices.cancel(context, q.notice.id) }
    }

    companion object {
        fun problem(code: String?): Int = when (code) {
            WatchResult.ON_PHONE -> R.string.problem_on_phone
            WatchResult.GONE -> R.string.problem_gone
            WatchStore.UNREACHABLE -> R.string.problem_unreachable
            WatchStore.NO_ANSWER -> R.string.problem_no_answer
            else -> R.string.problem_failed
        }
    }
}

/** [off]: notifications are not allowed on the watch, so its reminders can't show here; [allow] asks. */
class NotificationsPrompt(val off: androidx.compose.runtime.State<Boolean>, val allow: () -> Unit)

object Routes {
    const val HOME = "home"
    const val TASK = "task/{id}"
    const val ITEM = "item/{key}"
    const val TIMER = "timer"
    const val START = "start"
    const val NEW_EVENT = "new/event"
    const val NEW_TASK = "new/task"
    const val PICK_DAY = "pick/day"
    const val PICK_TIME = "pick/time"
    const val PICK_LENGTH = "pick/length"
    const val PICK_CALENDAR = "pick/calendar"
    const val PICK_TARGET = "pick/target"
    const val FILTER = "filter"
    const val PICK_STATUS = "pick/status"
    fun task(id: String) = "task/${android.net.Uri.encode(id)}"
    fun item(key: String) = "item/${android.net.Uri.encode(key)}"
    const val ROUTINE = "routine/{key}"
    fun routine(key: String) = "routine/${android.net.Uri.encode(key)}"
}

@Composable
fun PlannerWearApp(request: MutableState<MainActivity.Opened?>, notifications: NotificationsPrompt) {
    PlannerWearTheme {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val phone = remember { Phone(scope, context) }
        val snapshot by WatchStore.snapshot.collectAsState()
        val nav = rememberSwipeDismissableNavController()
        val page = remember { mutableIntStateOf(0) }
        val draft = rememberSaveable(saver = Draft.Saver) { Draft() }
        // The form a picker belongs to: a task's day can also be none.
        var forTask by rememberSaveable { mutableStateOf(false) }
        val back: () -> Unit = { nav.popBackStack() }
        val created: () -> Unit = { nav.popBackStack(Routes.HOME, inclusive = false) }

        LaunchedEffect(request.value) {
            val opened = request.value ?: return@LaunchedEffect
            request.value = null
            nav.popBackStack(Routes.HOME, inclusive = false)
            val screen = if (opened.screen.startsWith(MainActivity.NOTICE)) {
                WatchView.noticeScreen(opened.screen.removePrefix(MainActivity.NOTICE), WatchStore.snapshot.value)
            } else {
                opened.screen
            }
            val pageIndex = WatchView.pageOf(screen)
            when {
                pageIndex != null -> page.intValue = pageIndex
                screen == MainActivity.SCREEN_TIMER -> nav.navigate(Routes.TIMER)
                screen == MainActivity.SCREEN_START -> nav.navigate(Routes.START)
                screen == MainActivity.SCREEN_FILTER -> nav.navigate(Routes.FILTER)
                screen.startsWith("task/") -> { page.intValue = WatchView.PAGES.indexOf(MainActivity.SCREEN_TASKS); nav.navigate(Routes.task(screen.removePrefix("task/"))) }
                screen.startsWith("item/") -> { page.intValue = WatchView.PAGES.indexOf(MainActivity.SCREEN_CALENDAR); nav.navigate(Routes.item(screen.removePrefix("item/"))) }
                screen.startsWith("routine/") -> { page.intValue = WatchView.PAGES.indexOf(MainActivity.SCREEN_ROUTINES); nav.navigate(Routes.routine(screen.removePrefix("routine/"))) }
            }
            val action = opened.action
            val snap = WatchStore.snapshot.value
            when {
                action != null && action.startsWith("quick:") && opened.notice != null -> phone.quick(snap, opened.notice, action.removePrefix("quick:"))
                action == MainActivity.ACTION_STOP -> snap?.running?.let { phone.stop(it.entryId) }
                action != null && action.startsWith("start:") -> {
                    val start = WatchView.offered(snap, action)
                    // A tile from before the last news: what can be started now, instead of nothing.
                    if (start != null) phone.start(snap, StartRequest(start.kind, start.id, start.title)) else nav.navigate(Routes.START)
                }
            }
        }

        LaunchedEffect(phone.choosing) {
            if (phone.choosing != null && nav.currentDestination?.route != Routes.PICK_STATUS) nav.navigate(Routes.PICK_STATUS)
        }

        // The phone app's language and clock format, which can differ from the watch's own.
        val phoneContext = remember(context, snapshot?.lang) { PhoneLook.context(context, snapshot) }
        CompositionLocalProvider(
            LocalContext provides phoneContext,
            LocalConfiguration provides phoneContext.resources.configuration,
            LocalResources provides phoneContext.resources,
            LocalTimeFormat provides snapshot?.timeFormat,
        ) {
        AppScaffold {
            SwipeDismissableNavHost(navController = nav, startDestination = Routes.HOME) {
                composable(Routes.HOME) {
                    HomePager(snapshot, page, notifications, open = { route ->
                        when (route) {
                            Routes.NEW_EVENT -> { draft.newEvent(context, snapshot); forTask = false }
                            Routes.NEW_TASK -> { draft.newTask(context, snapshot); forTask = true }
                        }
                        nav.navigate(route)
                    })
                }
                composable(Routes.TASK) { entry ->
                    TaskScreen(snapshot, entry.arguments?.getString("id").orEmpty(), phone)
                }
                composable(Routes.ROUTINE) { entry ->
                    RoutineScreen(snapshot, entry.arguments?.getString("key").orEmpty(), phone)
                }
                composable(Routes.ITEM) { entry ->
                    ItemScreen(snapshot, entry.arguments?.getString("key").orEmpty(), phone, open = { nav.navigate(it) })
                }
                composable(Routes.TIMER) { TimerScreen(snapshot, phone, open = { nav.navigate(it) }) }
                composable(Routes.START) { StartScreen(snapshot, phone) }
                composable(Routes.NEW_EVENT) { NewEventScreen(snapshot, draft, phone, open = { nav.navigate(it) }, done = created) }
                composable(Routes.NEW_TASK) { NewTaskScreen(snapshot, draft, phone, open = { nav.navigate(it) }, done = created) }
                composable(Routes.PICK_DAY) { PickDayScreen(draft, forTask, back) }
                composable(Routes.PICK_TIME) { PickTimeScreen(draft, back) }
                composable(Routes.PICK_LENGTH) { PickLengthScreen(draft, back) }
                composable(Routes.PICK_CALENDAR) { PickCalendarScreen(snapshot, draft, back) }
                composable(Routes.PICK_TARGET) { PickTargetScreen(snapshot, draft, back) }
                composable(Routes.FILTER) { FilterScreen(snapshot) }
                composable(Routes.PICK_STATUS) { PickStatusScreen(phone, back) }
            }
        }

        AlertDialog(
            visible = phone.switching != null,
            onDismissRequest = { phone.switching = null },
            title = { Text(stringResource(R.string.timer_switch_title)) },
            text = {
                Text(stringResource(R.string.timer_switch_body, snapshot?.running?.title.orEmpty(), phone.switching?.title.orEmpty()))
            },
            confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = { phone.confirmSwitch() }) },
            dismissButton = { AlertDialogDefaults.DismissButton(onClick = { phone.switching = null }) },
        )
        AlertDialog(
            visible = phone.stopping != null,
            onDismissRequest = { phone.stopping = null },
            title = { Text(stringResource(R.string.timer_stop_title)) },
            text = { Text(snapshot?.running?.title.orEmpty()) },
            confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = { phone.confirmStop() }) },
            dismissButton = { AlertDialogDefaults.DismissButton(onClick = { phone.stopping = null }) },
        )
        AlertDialog(
            visible = phone.responding != null,
            onDismissRequest = { phone.responding = null },
            title = { Text(stringResource(R.string.rsvp_send_title)) },
            text = { Text(stringResource(R.string.rsvp_send_body, phone.responding?.label.orEmpty())) },
            confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = { phone.confirmRespond() }) },
            dismissButton = { AlertDialogDefaults.DismissButton(onClick = { phone.responding = null }) },
        )
        AlertDialog(
            visible = phone.completing != null,
            onDismissRequest = { phone.completing = null },
            title = { Text(stringResource(R.string.complete_title)) },
            text = { Text(phone.completing?.second.orEmpty()) },
            confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = { phone.confirmComplete() }) },
            dismissButton = { AlertDialogDefaults.DismissButton(onClick = { phone.completing = null }) },
        )
        val quick = phone.asking
        AlertDialog(
            visible = quick != null,
            onDismissRequest = { phone.asking = null },
            title = {
                Text(
                    stringResource(
                        when {
                            quick?.button == WatchNotice.STOP -> R.string.timer_stop_title
                            quick?.button == WatchNotice.START -> R.string.timer_switch_title
                            quick?.notice?.parts?.isNotEmpty() == true -> R.string.complete_all_title
                            else -> R.string.complete_title
                        },
                    ),
                )
            },
            text = {
                val title = quick?.notice?.title.orEmpty()
                Text(if (quick?.button == WatchNotice.START) stringResource(R.string.timer_switch_body, snapshot?.running?.title.orEmpty(), title) else title)
            },
            confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = { phone.confirmQuick() }) },
            dismissButton = { AlertDialogDefaults.DismissButton(onClick = { phone.asking = null }) },
        )
        val outcome = phone.outcome
        val message = outcome?.let { stringResource(it.text) }.orEmpty()
        val curved = ConfirmationDialogDefaults.curvedTextStyle
        SuccessConfirmationDialog(
            visible = outcome?.ok == true,
            onDismissRequest = { phone.outcome = null },
            curvedText = { confirmationDialogCurvedText(message, curved) },
        )
        FailureConfirmationDialog(
            visible = outcome?.ok == false,
            onDismissRequest = { phone.outcome = null },
            curvedText = { confirmationDialogCurvedText(message, curved) },
        )
        }
    }
}

