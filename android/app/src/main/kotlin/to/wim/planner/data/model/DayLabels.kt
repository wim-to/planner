package to.wim.planner.data.model

/**
 * The day line (Wim, 2026-12-09; redesigned 2026-12-10): all-day events of compact calendars, a
 * whole day out of office and the working location show on one quiet line at the date, as an icon
 * and a name, instead of taking a line in the all-day row.
 *
 * Every calendar can be compact (`compact` on `cal.<id>`; on by default for Google's holiday
 * calendars and the birthdays calendars) with an icon of its own (`icon`, one of [ICONS]). Out of
 * office and working location are Google event types of a person's calendar: each has its own
 * switch on that calendar's page (`away`, `location`, on unless false). Every compact calendar and
 * every switched-on type of a calendar is one entry of the Compact list in Settings › Agenda's; its
 * order (`compactOrder`, entry keys) is the order of the icons everywhere. One icon per entry and
 * day; nothing merges across entries (Wim, 2026-12-10). Spec section 3. Windows: lib/dayLabels.js.
 */
object DayLabels {
    /** Google's public holiday calendars end in this ("nl.be#holiday@group.v.calendar.google.com"). */
    const val HOLIDAYS = "#holiday@group.v.calendar.google.com"

    /** Planner's birthdays calendar ends in this (GoogleCalendarClient.BIRTHDAYS). */
    private const val BIRTHDAYS = "#birthdays"

    /** A label's entry kind: an all-day event of a compact calendar, out of office, or a working location. */
    enum class Kind { CALENDAR, AWAY, LOCATION }

    /** The icons a compact calendar can take, by their key in the settings (the same keys on Windows). */
    val ICONS = listOf(
        "cake", "flag", "celebration", "gift", "school", "beach", "recycle", "trash",
        "sport", "fitness", "music", "ticket", "star", "heart", "pets", "people",
        "health", "money", "food", "leaf", "tree", "car", "luggage", "event",
    )

    fun isHolidays(calId: String): Boolean = calId.endsWith(HOLIDAYS)

    fun isBirthdays(calId: String): Boolean = calId.endsWith(BIRTHDAYS)

    /** Compact without a choice of the user's: Google's holiday calendars and the birthdays calendars. */
    fun compactByDefault(calId: String): Boolean = isHolidays(calId) || isBirthdays(calId)

    /** "Compact tonen" for calendar [id]: the user's choice, else the default. */
    fun compactOn(settings: PlannerSettings, id: String): Boolean = settings.cal[id]?.compact ?: compactByDefault(id)

    /** The icon of a compact calendar the user didn't choose one for. */
    fun defaultIcon(calId: String): String = when {
        isBirthdays(calId) -> "cake"
        isHolidays(calId) -> "flag"
        else -> "event"
    }

    /** A calendar's icon on the day line: its `icon` when it is a known one, else the default. */
    fun calIcon(settings: PlannerSettings, id: String): String = settings.cal[id]?.icon?.takeIf { it in ICONS } ?: defaultIcon(id)

    private val PERSONAL = Regex("@(gmail|googlemail)\\.com$", RegexOption.IGNORE_CASE)

    /**
     * Whether a calendar can hold out of office and working location. Google keeps them on primary
     * calendars of some accounts only (Google Workspace) and the Calendar API has no flag for it
     * (Wim, 2026-12-10): [seen] (such an event of the calendar was loaded) always counts; otherwise
     * only the account's own primary calendar with an address that isn't a personal Gmail one.
     */
    fun hasTypes(cal: CalendarInfo, seen: Boolean = false): Boolean = when {
        cal.birthdays -> false
        seen -> true
        else -> cal.primary && !PERSONAL.containsMatchIn(cal.id)
    }

    /** The ids of the calendars with an out of office or working location among [events]. */
    fun typeCalendars(events: List<CalEvent>): Set<String> =
        events.filter { it.eventType == StatusEvents.AWAY || it.eventType == StatusEvents.WORK_LOCATION }.map { it.calendarId }.toSet()

    /** Whether [type] ([Kind.AWAY] or [Kind.LOCATION]) of calendar [id] is compact: on unless switched off. */
    fun typeOn(settings: PlannerSettings, id: String, type: Kind): Boolean = when (type) {
        Kind.AWAY -> settings.cal[id]?.away ?: true
        Kind.LOCATION -> settings.cal[id]?.location ?: true
        Kind.CALENDAR -> compactOn(settings, id)
    }

    /** The key of an entry of the Compact list: the calendar's id, with "::away" or "::location" for a type. */
    fun entryKey(calId: String, kind: Kind): String = when (kind) {
        Kind.AWAY -> "$calId::away"
        Kind.LOCATION -> "$calId::location"
        Kind.CALENDAR -> calId
    }

    /** One entry of the Compact list. */
    data class Entry(val key: String, val calId: String, val kind: Kind, val cal: CalendarInfo)

    /**
     * The entries of the Compact list, in their order: every compact calendar (shown or not: its row
     * has the switch to show it), and out of office and working location of every shown calendar
     * that has them and has them on. Entries not in `compactOrder` yet follow the listed ones:
     * birthdays, holidays, out of office, other calendars, working location, each in the list's order.
     */
    fun entries(settings: PlannerSettings, calendars: List<CalendarInfo>, shown: (String) -> Boolean = { true }, seen: Set<String> = emptySet()): List<Entry> {
        val out = ArrayList<Entry>()
        for (cal in calendars) {
            if (compactOn(settings, cal.id)) out += Entry(cal.id, cal.id, Kind.CALENDAR, cal)
            if (hasTypes(cal, cal.id in seen) && shown(cal.id)) {
                for (t in listOf(Kind.AWAY, Kind.LOCATION)) if (typeOn(settings, cal.id, t)) out += Entry(entryKey(cal.id, t), cal.id, t, cal)
            }
        }
        val rank = rank(settings)
        return out.withIndex().sortedWith(compareBy({ rank(it.value.key) }, { it.index })).map { it.value }
    }

    /** Where an entry not in `compactOrder` goes: after the listed ones, by kind. */
    private fun defaultRank(key: String): Int {
        val calId = key.substringBefore("::")
        return when {
            key.endsWith("::location") -> 4
            key.endsWith("::away") -> 2
            isBirthdays(calId) -> 0
            isHolidays(calId) -> 1
            else -> 3
        }
    }

    /** An entry key's place in the icon order (`compactOrder` first, then by kind). */
    fun rank(settings: PlannerSettings): (String) -> Int {
        val order = settings.compactOrder
        val at = order.withIndex().associate { it.value to it.index }
        return { key -> at[key] ?: (order.size + defaultRank(key)) }
    }

    /**
     * The kind of label [e] makes on the day [from, to), or null when it stays an ordinary block:
     * [Kind.LOCATION] and [Kind.AWAY] (out of office only when it covers the whole day; for some
     * hours it stays a striped block) when that type of its calendar is compact, [Kind.CALENDAR]
     * for an all-day event of a compact calendar.
     */
    fun kind(e: CalEvent, from: Long, to: Long, settings: PlannerSettings): Kind? = when {
        e.eventType == StatusEvents.WORK_LOCATION -> if (typeOn(settings, e.calendarId, Kind.LOCATION)) Kind.LOCATION else null
        e.eventType == StatusEvents.AWAY ->
            if ((e.allDay || (e.start <= from && e.end >= to)) && typeOn(settings, e.calendarId, Kind.AWAY)) Kind.AWAY else null
        e.allDay && compactOn(settings, e.calendarId) -> Kind.CALENDAR
        else -> null
    }

    /** A day's labels of one entry of the Compact list. */
    data class Group<T>(val key: String, val kind: Kind, val calId: String, val items: List<T>)

    /**
     * A day's labels as groups in the icon order, one per entry of the Compact list. Two birthdays of
     * one calendar share its cake; out of office of two calendars are two planes, each in its place in
     * the order (Wim, 2026-12-10). [rank] from [rank].
     */
    fun <T> groups(labels: List<T>, kind: (T) -> Kind, calId: (T) -> String, rank: (String) -> Int = ::defaultRank): List<Group<T>> {
        val byKey = LinkedHashMap<String, Group<T>>()
        for (l in labels) {
            val k = kind(l)
            val id = calId(l)
            val key = entryKey(id, k)
            val g = byKey[key]
            byKey[key] = g?.copy(items = g.items + l) ?: Group(key, k, id, listOf(l))
        }
        return byKey.values.withIndex().sortedWith(compareBy({ rank(it.value.key) }, { it.index })).map { it.value }
    }

    /**
     * How many of a day's [n] icons show where only icons fit [max], and how many more there are: the
     * first [max], and a small dot after them for the rest (Wim, 2026-12-12: hidden icons must be
     * visible, "+n" took a whole place and no counts beside icons). Windows: iconsShown in dayLabels.js.
     */
    fun iconsShown(n: Int, max: Int): Pair<Int, Int> = if (n <= max) n to 0 else max to n - max

    /** The icons a widget shows of a day's [groups]: no working location (daily routine), at most [max], then the dot for the rest. */
    fun <T> widgetIcons(groups: List<Group<T>>, max: Int = 3): Pair<List<Group<T>>, Int> {
        val shown = groups.filter { it.kind != Kind.LOCATION }
        val (n, rest) = iconsShown(shown.size, max)
        return shown.take(n) to rest
    }

    /**
     * A calendar's settings with "Compact tonen" [on]: the choice is kept only where it differs from
     * the default, so the default can still follow Google's calendars.
     */
    fun withCompact(pref: CalendarPref, id: String, on: Boolean): CalendarPref =
        pref.copy(compact = if (on == compactByDefault(id)) null else on)

    /** A calendar's settings with [type] compact [on]. */
    fun withType(pref: CalendarPref, type: Kind, on: Boolean): CalendarPref = when (type) {
        Kind.AWAY -> pref.copy(away = on)
        Kind.LOCATION -> pref.copy(location = on)
        Kind.CALENDAR -> pref
    }

    /** A calendar's settings with [icon]: kept only when it differs from the calendar's default. */
    fun withIcon(pref: CalendarPref, id: String, icon: String): CalendarPref =
        pref.copy(icon = icon.takeIf { it in ICONS && it != defaultIcon(id) })

    /** One sample of [preview]: [kind] is "calendar", "away", "location" or "meeting". */
    data class Sample(val kind: String, val hour: Int = 0)

    /** The sample day of [preview]: icons at the date, all-day samples and timed blocks. */
    data class Preview(val icons: List<String>, val allDay: List<String>, val timed: List<Sample>)

    /**
     * The sample day on a calendar's settings page (Wim, 2026-12-12: a live preview instead of
     * help text). [away] and [location] are the types' switches, or null when the calendar has no
     * such types. A meeting at 10:00 always stays in the grid; out of office at 11:00 is a striped
     * block when not compact. Windows: compactPreview in lib/dayLabels.js.
     */
    fun preview(compact: Boolean, away: Boolean? = null, location: Boolean? = null): Preview {
        val icons = mutableListOf<String>()
        val allDay = mutableListOf<String>()
        val timed = mutableListOf(Sample("meeting", 10))
        (if (compact) icons else allDay).add("calendar")
        if (away == true) icons.add("away")
        if (away == false) timed.add(Sample("away", 11))
        if (location == true) icons.add("location")
        if (location == false) allDay.add("location")
        return Preview(icons, allDay, timed)
    }
}
