package to.wim.planner.wear

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import to.wim.planner.watch.WatchItem
import to.wim.planner.watch.WatchNow
import to.wim.planner.watch.WatchRoutine
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.watch.WatchTask

/*
 * What the watch's screens, tiles and complications pick out of the phone's [WatchSnapshot].
 * Plain Kotlin, unit tested on the JVM (WatchViewTest).
 */
object WatchView {
    /**
     * Where a tap on a reminder ([to.wim.planner.watch.WatchNotice.target]) opens the watch app: the
     * appointment or the task when the watch has it, else its page; a long-running timer opens the
     * timer while it still runs. A MainActivity screen.
     */
    fun noticeScreen(target: String, s: WatchSnapshot?): String {
        val kind = target.substringBefore(':')
        val id = target.substringAfter(':', "")
        return when (kind) {
            "event" -> if (s?.days.orEmpty().any { d -> d.items.any { it.key == id } }) "item/$id" else MainActivity.SCREEN_CALENDAR
            "task" -> if (s?.tasks.orEmpty().any { it.id == id }) "task/$id" else MainActivity.SCREEN_TASKS
            "time" -> if (s?.running?.entryId == id) MainActivity.SCREEN_TIMER else MainActivity.SCREEN_TIME
            // A routine's reminder: Vandaag holds today's routines.
            "routine" -> MainActivity.SCREEN_TODAY
            // Several tasks of a project or several routines in one reminder (docs/redesign/step4-6.md section 2).
            "place" -> when (id) {
                "plan" -> MainActivity.SCREEN_CALENDAR
                "overview" -> MainActivity.SCREEN_TIME
                else -> MainActivity.SCREEN_TODAY
            }
            "overview" -> if (id == "tasks") MainActivity.SCREEN_TASKS else MainActivity.SCREEN_TIME
            "project" -> MainActivity.SCREEN_TIME
            // From a phone of before the redesign.
            "tab" -> when (id) {
                "routines" -> MainActivity.SCREEN_TODAY
                "time" -> MainActivity.SCREEN_TIME
                else -> MainActivity.SCREEN_TASKS
            }
            else -> MainActivity.SCREEN_CALENDAR
        }
    }

    /** A running timer's time so far as h:mm:ss ("0:05:09"), as the phone's timer bar (TimeTracking.clock). */
    fun elapsed(ms: Long): String {
        val total = ms.coerceAtLeast(0) / 1000
        return "%d:%02d:%02d".format(Locale.ROOT, total / 3600, total / 60 % 60, total % 60)
    }

    /** Minutes as the phone writes a length (Format.duration): "45 min", "3 u 52" with [hour] the short hour word. */
    fun duration(minutes: Long, hour: String): String =
        if (minutes >= 60) "%d %s %02d".format(Locale.ROOT, minutes / 60, hour, minutes % 60) else "$minutes min"

    /** A clock time in the phone's format (DisplayFormat.time): "14:05", or with "12h" "02:05 PM". */
    fun clock(ms: Long, zone: ZoneId, format: String?): String {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        val h = t.hour
        val m = t.minute.toString().padStart(2, '0')
        return if (format == "12h") "${(if (h % 12 == 0) 12 else h % 12).toString().padStart(2, '0')}:$m ${if (h >= 12) "PM" else "AM"}"
        else "${h.toString().padStart(2, '0')}:$m"
    }

    /** "10:00–11:00", or only the start for what keeps no end ([noEnd]), as the phone's lists (Format.range). */
    fun range(start: Long, end: Long, noEnd: Boolean, zone: ZoneId, format: String?): String =
        if (noEnd) clock(start, zone, format) else clock(start, zone, format) + "–" + clock(end, zone, format)

    /** A day as the phone's lists write it (Format.dayMedium): "za 5 dec", without abbreviation dots. */
    fun dayMedium(day: LocalDate, locale: Locale): String = DateTimeFormatter.ofPattern("EEE d MMM", locale).format(day).replace(".", "")

    /** A day as a heading, as the phone's widgets (Format.dayHeading): "Za 5 dec". */
    fun dayHeading(day: LocalDate, locale: Locale): String = dayMedium(day, locale).replaceFirstChar { it.titlecase(locale) }

    /** The phone's language tag ([WatchSnapshot.lang]) as a locale; null when the phone sent none. */
    fun locale(tag: String?): Locale? = tag?.takeIf { it.isNotBlank() }?.let { Locale.forLanguageTag(it) }?.takeIf { it.language.isNotEmpty() }

    /** The status circle of a task, by its status group, as the phone's task rows. */
    enum class Mark { OPEN, BUSY, DONE }

    fun mark(statusGroup: String?): Mark = when (statusGroup) {
        "in_progress", "custom" -> Mark.BUSY
        "complete", "done", "closed" -> Mark.DONE
        else -> Mark.OPEN
    }

    /** The running timer's notification title as the phone's (TimerText.title): "Project – description". */
    fun timerTitle(project: String?, title: String, fallback: String): String {
        val p = project?.takeIf { it.isNotBlank() }
        return when {
            p != null && title.isNotBlank() && title != p -> "$p – $title"
            p != null -> p
            title.isNotBlank() -> title
            else -> fallback
        }
    }

    /**
     * The timer notification's title and the line under it, as the phone's own: the project as the
     * title with the task under it, or the task alone without a project.
     */
    fun timerLines(project: String?, title: String, fallback: String): Pair<String, String?> {
        val p = project?.takeIf { it.isNotBlank() }
        val t = title.trim().takeIf { it.isNotEmpty() && it != p }
        return when {
            p != null -> p to t
            t != null -> t to null
            else -> fallback to null
        }
    }

    /** How far the running timer is through its task's planned time, 0..1; null without a plan. */
    fun progress(start: Long, plannedMs: Long?, now: Long): Float? {
        if (plannedMs == null || plannedMs <= 0) return null
        return ((now - start).toFloat() / plannedMs).coerceIn(0f, 1f)
    }

    /** The appointment going on now or coming next today or later: not all-day, not a time slot. */
    fun next(s: WatchSnapshot, now: Long): WatchItem? =
        s.days.asSequence()
            .flatMap { it.items.asSequence() }
            .filter { !it.allDay && !it.slot && it.taskId == null && it.label == null && it.end > now }
            .minByOrNull { it.start }

    /** The order of labels from phones of before 2026-12-10, which send no [WatchItem.labelRank]. */
    private val LEGACY_ORDER = listOf(WatchItem.BIRTHDAY, WatchItem.HOLIDAY, WatchItem.AWAY, WatchItem.LOCATION)

    /** The most icons the day line shows on the watch; with more, a small dot follows them (Wim, 2026-12-12). */
    const val LABEL_SLOTS = 4

    /**
     * The day line on the watch (Wim, 2026-12-09; 2026-12-10): one icon per entry of the phone's
     * Compact list ([WatchItem.labelKey]: two birthdays share a cake, out of office of two calendars
     * are two planes), in its order ([WatchItem.labelRank]). The first [LABEL_SLOTS] when they fit,
     * else those and the number of the rest, which shows as a dot. Empty when the day has none.
     */
    fun labelLine(items: List<WatchItem>): Pair<List<WatchItem>, Int> {
        val labels = items.filter { it.label != null }
            .withIndex()
            .sortedWith(compareBy({ it.value.labelRank }, { LEGACY_ORDER.indexOf(it.value.label) }, { it.index }))
            .map { it.value }
            .distinctBy { it.labelKey ?: "${it.label}:${it.key}" }
        if (labels.size <= LABEL_SLOTS) return labels to 0
        return labels.take(LABEL_SLOTS) to labels.size - LABEL_SLOTS
    }

    /** A day's items without the day line's. */
    fun listed(items: List<WatchItem>): List<WatchItem> = items.filter { it.label == null }

    /**
     * A planned task the phone moved to the top of today because its planned day has passed and it
     * is not done (Agenda's overdue rule, Wim 2026-12-08): that old day, shown in the error colour
     * where the time would be; null for anything else.
     */
    fun overdueSince(item: WatchItem, task: WatchTask?, zone: ZoneId, today: LocalDate): LocalDate? {
        if (item.taskId == null) return null
        val start = task?.planStart ?: return null
        return Instant.ofEpochMilli(start).atZone(zone).toLocalDate().takeIf { it < today }
    }

    /** [item] has started and not ended. */
    fun ongoing(item: WatchItem, now: Long): Boolean = item.start <= now && now < item.end

    /** Today's day in the snapshot, or null when the phone had nothing for today. */
    fun today(s: WatchSnapshot, zone: ZoneId, now: Long): List<WatchItem> {
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()
        return s.days.firstOrNull { it.date == date }?.items.orEmpty()
    }

    /**
     * The open tasks for today: late, due today and planned today, each once, in that order.
     * What the Taken tile and the task complication count.
     */
    fun todayTasks(s: WatchSnapshot, zone: ZoneId, now: Long): List<WatchTask> {
        val byId = s.tasks.associateBy { it.id }
        val ids = LinkedHashSet<String>()
        s.groups.filter { it.group == "Late" || it.group == "Today" }.forEach { ids += it.ids }
        today(s, zone, now).forEach { item ->
            item.taskId?.let { ids += it }
            ids += item.taskIds
        }
        return ids.mapNotNull { byId[it] }
    }

    /** One line of "Te doen vandaag": an open [task], or a [routine] still to do today ([at]: its moment, null for a whole day or a count). */
    data class Todo(val task: WatchTask? = null, val routine: WatchRoutine? = null, val at: Long? = null)

    /**
     * What is still open today (the Te doen vandaag tile and the tasks-today complication, redesign
     * step 5): Vandaag's tasks (in the Nu block, at a time, Nog te doen, Te laat) and its routine
     * moments still to do, each once; a counted routine counts once. Without Vandaag (a phone of
     * before) the open tasks for today ([todayTasks]).
     */
    fun todoToday(s: WatchSnapshot, zone: ZoneId, now: Long): List<Todo> {
        val t = s.today ?: return todayTasks(s, zone, now).map { Todo(task = it) }
        val tasks = s.tasks.associateBy { it.id }
        val routines = s.routines.orEmpty().associateBy { it.key }
        val open = { key: String -> routines[key]?.takeIf { !it.finished } }
        val out = mutableListOf<Todo>()
        val seenTasks = HashSet<String>()
        val seenMoments = HashSet<String>()
        fun task(id: String) { if (seenTasks.add(id)) tasks[id]?.let { out += Todo(task = it) } }
        fun routine(key: String, at: Long?, moment: String) { if (seenMoments.add(moment)) open(key)?.let { out += Todo(routine = it, at = at) } }
        t.now?.let { n ->
            n.taskIds.forEach(::task)
            n.routines.forEach { routine(it, n.start, "now:$it") }
        }
        t.later.forEach { i ->
            val key = i.routine
            if (key != null) routine(key, i.start, i.key) else {
                i.taskId?.let(::task)
                i.taskIds.forEach(::task)
            }
        }
        t.todo.forEach { r ->
            r.task?.let(::task)
            r.routine?.let { routine(it, null, "todo:$it") }
        }
        t.late.forEach(::task)
        return out
    }

    /** The Nu en straks tile: what goes on [now] (a block, appointment or the running timer alone), what comes [next], and a [routine] due now (Gedaan there). */
    data class NowNext(val now: WatchNow?, val next: WatchItem?, val routine: WatchRoutine?)

    fun nowNext(s: WatchSnapshot, now: Long): NowNext {
        val t = s.today ?: return NowNext(null, next(s, now), null)
        val routines = s.routines.orEmpty().associateBy { it.key }
        val cur = t.now?.takeIf { it.item != null || s.running != null }
        val next = t.later.firstOrNull { it.routine == null && it.start > now && !it.allDay }
            ?: t.next?.let { k -> t.later.firstOrNull { it.key == k } }
        val due = t.later.filter { it.routine != null && it.start <= now }
            .mapNotNull { i -> routines[i.routine]?.takeIf { !it.finished } }.firstOrNull()
            ?: cur?.routines?.firstNotNullOfOrNull { k -> routines[k]?.takeIf { !it.finished } }
        return NowNext(cur, next, due)
    }

    /** A weekly goal's bar: [tracked] of [goal], 0..1. */
    fun goalShare(tracked: Long, goal: Long): Float = if (goal <= 0) 0f else (tracked.toFloat() / goal).coerceIn(0f, 1f)

    /** The colour the phone gives what has none of its own (Common.kt hexColor). */
    const val FALLBACK = 0xFF039BE5.toInt()

    /**
     * The day and date complications' patterns (SimpleDateFormat, drawn by the watch face in the
     * watch's language): the day of the month, the short month, the short weekday, and the day with
     * the short month. What each complication puts on its big line and the small one under it is in
     * Complications.kt, as Wear OS's own do (Wim's screenshots, 2026-12-07).
     */
    const val DATE_DAY = "d"
    const val DATE_MONTH = "MMM"
    const val DATE_WEEKDAY = "EEE"
    const val DATE_DAY_MONTH = "d MMM"

    /** Time and date's time: the hour as the watch's clock shows it, 24 hour ("HH:mm") or 12 hour ("h:mm"). */
    fun timePattern(is24: Boolean) = if (is24) "HH:mm" else "h:mm"
    const val DATE_LONG = "EEEE d MMMM"

    /** "#rrggbb" to an ARGB int; [FALLBACK] when it isn't a colour, as on the phone. */
    fun color(hex: String?): Int {
        val h = hex?.removePrefix("#") ?: return FALLBACK
        if (h.length != 6) return FALLBACK
        return h.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() } ?: FALLBACK
    }
}
