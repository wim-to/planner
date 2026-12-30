package to.wim.planner.wear

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import to.wim.planner.watch.DayPart
import to.wim.planner.watch.WatchItem
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.watch.WatchStart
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
            // A routine's reminder ("routine:<id>", a moment after a "/"): the routine when the watch has it, else Routines.
            "routine" -> routineKey(id).let { key -> if (s?.routines.orEmpty().any { it.key == key }) "routine/$key" else MainActivity.SCREEN_ROUTINES }
            // Several tasks of a project or several routines in one reminder: their page.
            "tab" -> when (id) {
                "routines" -> MainActivity.SCREEN_ROUTINES
                "time" -> MainActivity.SCREEN_TIME
                else -> MainActivity.SCREEN_TASKS
            }
            else -> MainActivity.SCREEN_CALENDAR
        }
    }

    /** A routine's key ([to.wim.planner.watch.WatchRoutine.key]) from a reminder's "routine:" target: its id without dashes, no moment. */
    fun routineKey(target: String): String = target.substringBefore('/').replace("-", "")

    /** A running timer's time so far as h:mm:ss ("0:05:09"), as the phone's timer bar (TimeTracking.clock). */
    fun elapsed(ms: Long): String {
        val total = ms.coerceAtLeast(0) / 1000
        return "%d:%02d:%02d".format(Locale.ROOT, total / 3600, total / 60 % 60, total % 60)
    }

    /** Minutes the timer started at [start] has run since [from] (midnight, the start of the week), up to [now]. */
    fun runningMinutes(start: Long, from: Long, now: Long): Long = (now - maxOf(start, from)).coerceAtLeast(0) / 60_000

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

    /**
     * The time [task] has of its own in time slot [item] ("15:00–16:00"), or null when it has the
     * slot's times or is not timed; the same in an event holding tasks (Wim, 2026-12-19 and
     * 2026-12-20; phone: Slots.ownTime).
     */
    fun slotOwnTime(item: to.wim.planner.watch.WatchItem, task: to.wim.planner.watch.WatchTask, zone: ZoneId, format: String?): String? {
        val start = task.planStart ?: return null
        if (item.allDay || task.planAllDay) return null
        val end = task.planEnd ?: start
        if (start == item.start && (task.planNoEnd || end == item.end)) return null
        return range(start, end, task.planNoEnd || task.planEnd == null, zone, format)
    }

    /** A day as the phone's lists write it (Format.dayMedium): "za 5 dec", without abbreviation dots. */
    fun dayMedium(day: LocalDate, locale: Locale): String = DateTimeFormatter.ofPattern("EEE d MMM", locale).format(day).replace(".", "")

    /** "5 dec", as the phone's Format.dayMonth. */
    fun dayMonth(day: LocalDate, locale: Locale): String = DateTimeFormatter.ofPattern("d MMM", locale).format(day).replace(".", "")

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

    /** A tick circle (the phone's TickCircle): [progress] 0..1 fills it as a pie, [done] fills it with a check, a cross when [skipped]. */
    data class Tick(val progress: Float, val done: Boolean, val skipped: Boolean = false)

    /** A task's tick circle by its status group, as the phone's task rows: half while in progress, checked when done. */
    fun taskTick(statusGroup: String?): Tick = when (mark(statusGroup)) {
        Mark.BUSY -> Tick(0.5f, false)
        Mark.DONE -> Tick(0f, true)
        Mark.OPEN -> Tick(0f, false)
    }

    /**
     * A routine's tick circle, as the phone's RoutineTick: a counted one fills per +1 and shows the
     * check at its target; one of today fills per moment and is checked when none is left. A phone that sends no
     * progress yet: empty, or checked once finished.
     */
    fun routineTick(r: to.wim.planner.watch.WatchRoutine): Tick = when {
        // As the phone (Routines.tickState): a counted routine shows the check once its target is reached.
        r.count -> Tick((r.progress ?: if (r.finished) 1f else 0f).coerceIn(0f, 1f), r.finished)
        r.finished -> Tick(1f, true, r.skipped)
        else -> Tick((r.progress ?: 0f).coerceIn(0f, 1f), false)
    }

    /** A planned routine moment's tick circle ([WatchItem.routineState]), as the phone's agenda (TickMarks.moment): checked once done, a cross once skipped. */
    fun momentTick(state: String?): Tick = Tick(0f, state == "done" || state == "skipped", state == "skipped")

    /**
     * The Routines page's sections ([to.wim.planner.watch.WatchRoutine.group]) in the phone's order:
     * each run of rows with the same section under one heading. A phone that sends no sections: one
     * section without a heading (null).
     */
    fun routineSections(list: List<to.wim.planner.watch.WatchRoutine>): List<Pair<String?, List<to.wim.planner.watch.WatchRoutine>>> {
        val out = mutableListOf<Pair<String?, MutableList<to.wim.planner.watch.WatchRoutine>>>()
        for (r in list) {
            if (out.isEmpty() || out.last().first != r.group) out += r.group to mutableListOf()
            out.last().second += r
        }
        return out
    }

    /** The routines still to do today ([WatchRoutine.due]): what the Routines tile and complication count. */
    fun openRoutines(s: WatchSnapshot): List<to.wim.planner.watch.WatchRoutine> = s.routines.orEmpty().filter { it.due && !it.finished }

    /**
     * A routine moment planned on the Kalender page ([WatchItem.routine]) with this [key]: the
     * routine's page shows it when the routine is not one of today's.
     */
    fun plannedRoutine(s: WatchSnapshot?, key: String): WatchItem? =
        s?.days.orEmpty().asSequence().flatMap { it.items.asSequence() }.firstOrNull { it.routine == key }

    /** The watch's pages, in the order of the phone's four places: Calendar, Tasks, Routines, Time. */
    val PAGES = listOf(MainActivity.SCREEN_CALENDAR, MainActivity.SCREEN_TASKS, MainActivity.SCREEN_ROUTINES, MainActivity.SCREEN_TIME)

    /** The page a screen opens on ([PAGES]); null for a screen that is not a page (the timer, a task). */
    fun pageOf(screen: String): Int? = PAGES.indexOf(screen).takeIf { it >= 0 }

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

    /**
     * The days Kalender lists at [now]. The phone leaves out what has passed when it sends them, but a watch
     * out of its reach keeps them: yesterday, and today's ended appointments, go here by the same rule
     * (Agenda.stillShown: all day, not ended, or holding an open task).
     */
    fun days(s: WatchSnapshot?, zone: ZoneId, now: Long): List<Pair<LocalDate, List<WatchItem>>> {
        if (s == null) return emptyList()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val open = s.tasks.filter { mark(it.statusGroup) != Mark.DONE }.map { it.id }.toSet()
        return s.days.mapNotNull { d ->
            val day = runCatching { LocalDate.parse(d.date) }.getOrNull()?.takeIf { it >= today } ?: return@mapNotNull null
            val items = d.items.filter { it.allDay || it.end > now || it.routine != null || it.taskId in open || it.taskIds.any { id -> id in open } }
            if (items.isEmpty()) null else day to items
        }
    }

    /** Whether [s] was built on the day of [now]: its worked time and entries are then still today's. */
    fun fromToday(s: WatchSnapshot, zone: ZoneId, now: Long): Boolean =
        Instant.ofEpochMilli(s.at).atZone(zone).toLocalDate() == Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    /**
     * An item's day and time on its own page, as the phone's (Format.daysAndTimes): "za 5 dec 10:00–11:00",
     * a whole day "za 5 dec", with both days when it ends on another. A date never breaks over two lines.
     */
    fun daysAndTimes(item: WatchItem, zone: ZoneId, format: String?, locale: Locale): String {
        val first = Instant.ofEpochMilli(item.start).atZone(zone).toLocalDate()
        val last = DayPart.lastDay(item.start, item.end, zone)
        fun date(d: LocalDate) = dayMedium(d, locale).replace(' ', '\u00a0')
        val day = date(first)
        return when {
            item.allDay -> if (last > first) day + " – " + date(last) else day
            !item.noEnd && last > first -> day + "\u00a0" + clock(item.start, zone, format) + " – " + date(Instant.ofEpochMilli(item.end).atZone(zone).toLocalDate()) + "\u00a0" + clock(item.end, zone, format)
            else -> day + " " + range(item.start, item.end, item.noEnd, zone, format)
        }
    }

    /** The day of an appointment that is not today's, before its time (the phone's Format.nextWhen): "Morgen", "vr 1 jan"; null today or while it goes on. */
    fun nextDay(start: Long, now: Long, zone: ZoneId, locale: Locale, tomorrow: String): String? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
        return when {
            day <= today -> null
            day == today.plusDays(1) -> tomorrow
            else -> dayMedium(day, locale)
        }
    }

    /** The short weekday of [ms], for the narrow next complication: "wo". */
    fun weekday(ms: Long, zone: ZoneId, locale: Locale): String =
        DateTimeFormatter.ofPattern("EEE", locale).format(Instant.ofEpochMilli(ms).atZone(zone)).replace(".", "")

    /** What [day] shows of [item] when it runs over several days ([DayPart]); null for all others. */
    fun part(item: WatchItem, day: LocalDate, zone: ZoneId): DayPart? =
        if (item.allDay || item.noEnd || item.routine != null) null else DayPart.of(item.start, item.end, day, zone)

    /**
     * The appointment going on now or coming next today or later: not all-day, not a time slot. One of a day
     * or longer counts until it starts, as on the phone (Agenda.next).
     */
    fun next(s: WatchSnapshot, now: Long): WatchItem? =
        s.days.asSequence()
            .flatMap { it.items.asSequence() }
            .filter { !it.allDay && !it.slot && it.taskId == null && it.routine == null && it.end > now && (it.start > now || !DayPart.long(it.start, it.end)) }
            .minByOrNull { it.start }

    /**
     * A planned task the phone moved to the top of today because its planned day has passed and it
     * is not done (Agenda's overdue rule, Wim 2026-12-08): that old day, shown in the error colour
     * where the time would be; null for anything else.
     */
    fun overdueSince(item: WatchItem, task: WatchTask?, zone: ZoneId, today: LocalDate): LocalDate? {
        if (item.taskId == null) return null
        val start = task?.planStart ?: return null
        // One over several days that still runs isn't late.
        if ((task.planEnd ?: start) > today.atStartOfDay(zone).toInstant().toEpochMilli()) return null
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

    /**
     * The start a tile's button asks for ("start:kind:id"), or null when the watch doesn't offer it
     * (any more). Another app can open the watch app with such a text too: it can never start more
     * than what is on the timer tile and the start list.
     */
    fun offered(s: WatchSnapshot?, action: String): WatchStart? {
        val parts = action.split(":", limit = 3)
        if (parts.size != 3) return null
        return s?.starts?.firstOrNull { it.kind == parts[1] && it.id == parts[2] }
    }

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
