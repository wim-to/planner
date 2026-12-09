package to.wim.planner.data.model

/**
 * The day line (Wim, 2026-12-09, option A): holidays, birthdays, a whole day out of office and the
 * working location show on one quiet line at the date, as an icon and a name, instead of taking a
 * line in the all-day row. Which calendars count is "Compact tonen" in Settings › Agenda's: on by
 * default for Google's holiday calendars and the birthdays calendars, switchable per calendar
 * (`compact` on `cal.<id>`, spec section 3). Windows: lib/dayLabels.js.
 */
object DayLabels {
    /** Google's public holiday calendars end in this ("nl.be#holiday@group.v.calendar.google.com"). */
    const val HOLIDAYS = "#holiday@group.v.calendar.google.com"

    /** Planner's birthdays calendar ends in this (GoogleCalendarClient.BIRTHDAYS). */
    private const val BIRTHDAYS = "#birthdays"

    /** In the order the line shows them. */
    enum class Kind { HOLIDAY, LOCATION, AWAY, BIRTHDAY }

    fun isHolidays(calId: String): Boolean = calId.endsWith(HOLIDAYS)

    /** Compact without a choice of the user's: Google's holiday calendars and the birthdays calendars. */
    fun compactByDefault(calId: String): Boolean = isHolidays(calId) || calId.endsWith(BIRTHDAYS)

    /** "Compact tonen" for calendar [id]: the user's choice, else the default. */
    fun compactOn(settings: PlannerSettings, id: String): Boolean = settings.cal[id]?.compact ?: compactByDefault(id)

    /**
     * The kind of label [e] makes on the day [from, to), or null when it stays an ordinary block:
     * a working location always, out of office when it covers the whole day (for some hours it stays
     * a striped block), and an all-day event of a compact calendar a birthday or a holiday.
     */
    fun kind(e: CalEvent, from: Long, to: Long, settings: PlannerSettings): Kind? = when {
        e.eventType == StatusEvents.WORK_LOCATION -> Kind.LOCATION
        e.eventType == StatusEvents.AWAY -> if (e.allDay || (e.start <= from && e.end >= to)) Kind.AWAY else null
        e.allDay && compactOn(settings, e.calendarId) -> if (e.calendarId.endsWith(BIRTHDAYS)) Kind.BIRTHDAY else Kind.HOLIDAY
        else -> null
    }

    data class Group<T>(val kind: Kind, val items: List<T>)

    /**
     * A day's labels in the order the line shows them (holiday, working location, out of office,
     * birthdays), as groups of one kind. Birthdays share one group (one cake for all names), and so
     * do holidays and out of office (one flag, one plane, Wim 2026-12-09); each working location is a
     * group of its own (its icon is its place). The same holiday from two holiday calendars shows
     * once; out of office from two calendars stays twice, each opens its own event (Wim, 2026-12-09).
     */
    fun <T> groups(labels: List<T>, kind: (T) -> Kind, title: (T) -> String): List<Group<T>> {
        val out = ArrayList<Group<T>>()
        val seen = HashSet<String>()
        for (l in labels.sortedBy { kind(it).ordinal }) {
            val k = kind(l)
            if (k == Kind.HOLIDAY && !seen.add(title(l).trim().lowercase())) continue
            val last = out.lastOrNull()
            if (k != Kind.LOCATION && last?.kind == k) out[out.size - 1] = last.copy(items = last.items + l)
            else out += Group(k, listOf(l))
        }
        return out
    }

    /** The order of icons where only icons show: birthday, holiday, out of office, working location (Wim, 2026-12-09). */
    private val ICON_ORDER = listOf(Kind.BIRTHDAY, Kind.HOLIDAY, Kind.AWAY, Kind.LOCATION)

    /**
     * A day's [groups] in the order of icons, where only icons show (narrow week columns, the month):
     * birthday, holiday, out of office, then working location. One icon per group and no count
     * beside it, also when a group holds two (Wim, 2026-12-09).
     */
    fun <T> iconOrder(groups: List<Group<T>>): List<Group<T>> = groups.sortedBy { ICON_ORDER.indexOf(it.kind) }

    /**
     * The icons a widget shows of a day's [groups] (Wim, 2026-12-09): no working location (daily
     * routine), birthday, holiday, out of office in that order, at most [max], and how many more
     * groups there are ("+1"). Empty with 0 when the day has none of these.
     */
    fun <T> widgetIcons(groups: List<Group<T>>, max: Int = 2): Pair<List<Group<T>>, Int> {
        val shown = iconOrder(groups.filter { it.kind != Kind.LOCATION })
        return shown.take(max) to (shown.size - max).coerceAtLeast(0)
    }

    /**
     * A calendar's settings with "Compact tonen" [on]: the choice is kept only where it differs from
     * the default, so the default can still follow Google's calendars.
     */
    fun withCompact(pref: CalendarPref, id: String, on: Boolean): CalendarPref =
        pref.copy(compact = if (on == compactByDefault(id)) null else on)
}
