package to.wim.planner.wear

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import to.wim.planner.watch.WatchAction
import to.wim.planner.watch.WatchCalendar
import to.wim.planner.watch.WatchTarget

/*
 * A new appointment or task made on the watch: its defaults and what is sent to the phone. Plain
 * Kotlin, unit tested on the JVM (NewItemTest). The phone makes it as its own forms do
 * (app: watch/WatchActions.kt).
 */
object NewItem {
    /** The lengths an appointment can get, in minutes; [ALL_DAY] makes it last the whole day. */
    val DURATIONS = listOf(15, 30, 45, 60, 90, 120, 180)
    const val ALL_DAY = 0
    /** A new appointment lasts an hour, as on the phone. */
    const val DEFAULT_MINUTES = 60
    /** The days the day list offers: today and the next two weeks. */
    const val DAYS = 14

    /** A new appointment starts at the next whole hour, as the phone's new-appointment button. */
    fun defaultStart(now: Long, zone: ZoneId): Pair<LocalDate, LocalTime> {
        val t = Instant.ofEpochMilli(now).atZone(zone).withMinute(0).withSecond(0).withNano(0).plusHours(1)
        return t.toLocalDate() to t.toLocalTime()
    }

    fun days(today: LocalDate): List<LocalDate> = (0 until DAYS).map { today.plusDays(it.toLong()) }

    /** The calendar or task list chosen last on this watch while it is still there, else the phone's first. */
    fun <T> pick(options: List<T>, last: String?, key: (T) -> String): T? = options.firstOrNull { key(it) == last } ?: options.firstOrNull()

    fun calendar(options: List<WatchCalendar>, last: String?): WatchCalendar? = pick(options, last) { it.id }

    fun target(options: List<WatchTarget>, last: String?): WatchTarget? = pick(options, last) { it.key }

    /**
     * [minutes] [ALL_DAY]: the whole of [day]; otherwise from [time] on [day] for that long.
     * [project]: with one it is a block (the phone puts a timed one in the project's calendar).
     */
    fun event(id: String, title: String, calendar: String, day: LocalDate, time: LocalTime, minutes: Int, zone: ZoneId, project: String? = null): WatchAction {
        if (minutes == ALL_DAY) return WatchAction(id, WatchAction.NEW_EVENT, title = title.trim(), calendar = calendar, date = day.toString(), project = project)
        val start = day.atTime(time).atZone(zone).toInstant().toEpochMilli()
        return WatchAction(id, WatchAction.NEW_EVENT, title = title.trim(), calendar = calendar, start = start, end = start + minutes * 60_000L, project = project)
    }

    /** A timed appointment with a project is a block: the phone saves it in the project's calendar, so no calendar is asked. */
    fun isBlock(project: String?, minutes: Int): Boolean = project != null && minutes != ALL_DAY

    /** [day] null: a task without a date. */
    fun task(id: String, title: String, target: WatchTarget, day: LocalDate?): WatchAction =
        WatchAction(id, WatchAction.NEW_TASK, title = title.trim(), project = target.project, source = target.source, date = day?.toString())
}
