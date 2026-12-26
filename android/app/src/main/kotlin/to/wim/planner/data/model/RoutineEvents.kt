package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * A routine category's settings (settings `routines.cats`, a category works like a light project):
 * the calendar its planned routines go in ([cal]), whether they start as free, its colour
 * ("#rrggbb") and the length of a planned moment ([minutes]).
 */
data class RoutineCat(val cal: String? = null, val free: Boolean = false, val color: String? = null, val minutes: Int? = null, val weather: Boolean = false)

/** Where and how a routine is planned ([RoutineEvents.place]). */
data class RoutinePlace(val cal: String?, val free: Boolean, val color: String?, val minutes: Int)

/**
 * The Google Calendar event that holds a planned routine moment ([RoutineEvents.eventLogs]):
 * [minutes] null for a whole-day event, [series] the time of an "Altijd inplannen" series,
 * [seriesId] and [creator] the series and the account it was made with ([RoutineEvents.seriesSeen]).
 */
@kotlinx.serialization.Serializable
data class RoutineEvent(val calId: String, val id: String, val minutes: Int?, val free: Boolean, val recurring: Boolean, val series: String? = null, val seriesId: String? = null, val creator: String? = null)

/** A repeating event of "Altijd inplannen" to write: its fixed [id], [time], calendar and body. */
data class SeriesEvent(val id: String, val time: String, val cal: String, val body: JsonObject)

/** An "Altijd inplannen" series the loaded events belong to ([RoutineEvents.seriesSeen]): [routine] its key, [time] "HH:MM". */
data class SeriesSeen(val cal: String, val id: String, val routine: String, val time: String)

/** A [series] and its occurrences, deleted ones included, as Google sends them. */
data class SeriesHistory(val series: JsonObject, val items: List<JsonObject>)

/** The series to write and the ones to delete ([RoutineEvents.seriesChanges]). */
data class SeriesChanges(
    val write: List<SeriesEvent>,
    val remove: List<Pair<String, String>>,
    /**
     * The ones to write that were like that before: only the routine's supply changed, say. None
     * after a pause or "Altijd inplannen" off: Google doesn't have them any more.
     */
    val same: Set<SeriesEvent> = emptySet(),
)

/**
 * Routines in Google Calendar (docs/planner-spec.md, "Routines", Wim 2026-12-14): a planned routine
 * is a Google Calendar event in the calendar of its category; "Altijd inplannen" is a repeating
 * event per time. Done and skipped stay log pages in Notion. The same rules as the web app's
 * lib/routineEvents.js (twin tests in RoutineEventsTest).
 */
object RoutineEvents {
    /**
     * Whether a deleted series ([deletedAt], ISO) stays deleted for a routine last changed in Notion at
     * [edited] as this phone knows it. Deleted after that, another device took it out (another time,
     * paused, off) and this one hasn't loaded that yet, or it was deleted in Google itself.
     */
    fun staysDeleted(deletedAt: String?, edited: String): Boolean {
        fun at(iso: String?) = runCatching { java.time.OffsetDateTime.parse(iso).toInstant() }.getOrNull()
        return !(at(edited) ?: return true).isAfter(at(deletedAt) ?: return true)
    }

    /** How long a planned routine lasts when neither it nor its category says (minutes). */
    const val DEFAULT_MIN = 15

    /** The event's private property that names its routine (the Notion page id without dashes). */
    const val ROUTINE_PROP = "plannerRoutine"

    /** Set on the repeating events of "Altijd inplannen": the routine's time ("HH:MM"). */
    const val SERIES_PROP = "plannerRoutineAt"

    private val NO_REMINDERS = mapOf("useDefault" to false, "overrides" to emptyList<Any>())

    private val COLOR = Regex("^#[0-9a-fA-F]{6}$")

    private fun hex(id: String?) = id.orEmpty().replace("-", "").lowercase()

    /** Settings' `routines.cats` as stored, anything invalid dropped. */
    fun decodeCats(o: JsonObject?): Map<String, RoutineCat> {
        val out = linkedMapOf<String, RoutineCat>()
        for ((name, v) in o.orEmpty()) {
            val c = v as? JsonObject ?: continue
            val minutes = c.d("minutes")?.let { Math.round(it).toInt() }?.takeIf { it in 1..1440 }
            out[name.trim()] = RoutineCat(
                cal = c.s("cal")?.takeIf { it.isNotEmpty() },
                free = c.b("free") == true,
                color = c.s("color")?.takeIf { COLOR.matches(it) }?.lowercase(),
                minutes = minutes,
                weather = c.b("weather") == true,
            )
        }
        return out
    }

    private fun JsonObject.d(key: String): Double? = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()

    fun encodeCats(cats: Map<String, RoutineCat>): JsonObject = JsonObject(
        // `weather` ("Show weather", [Weather]) only once on, so an older document stays as it was.
        cats.mapValues { (_, c) -> jsonOf("cal" to c.cal, "free" to c.free, "color" to c.color, "minutes" to c.minutes, *(if (c.weather) arrayOf("weather" to true) else emptyArray())) },
    )

    /** A category's own settings (none set: all empty). */
    fun cat(cats: Map<String, RoutineCat>, category: String?): RoutineCat = cats[category.orEmpty()] ?: RoutineCat()

    /**
     * The project a routine belongs to: the one whose routine source holds it ([Routine.projectId]), else
     * (2026-12-15) the first project, in the projects' order,
     * whose [Project.routineCats] holds the routine's category ("" = Geen categorie); null: none.
     */
    fun routineProject(r: Routine?, projects: List<Project>): Project? {
        r?.projectId?.let { id -> projects.firstOrNull { it.id == id }?.let { return it } }
        val cat = r?.category.orEmpty()
        return projects.firstOrNull { cat in it.routineCats.orEmpty() }
    }

    /** The project each category belongs to, first project wins. */
    fun categoryProjects(projects: List<Project>): Map<String, Project> {
        val out = linkedMapOf<String, Project>()
        for (p in projects) for (c in p.routineCats.orEmpty()) out.putIfAbsent(c, p)
        return out
    }

    /** [projects] with category [name] in project [projectId] and out of every other one; null: in none. */
    fun withCategoryProject(projects: List<Project>, name: String, projectId: String?): List<Project> = projects.map { p ->
        val had = p.routineCats.orEmpty()
        val rest = had.filter { it != name }
        val next = if (p.id == projectId) rest + name else rest
        if (next == had) p else p.copy(routineCats = next)
    }

    /**
     * Where and how [r] is planned. A routine of a project ([projects], [routineProject]) goes in the
     * project's Projecttijd calendar, busy or free as that says, in the project's colour (Wim,
     * 2026-12-15). Otherwise: its category's calendar, else the one of Zonder categorie (""), busy or
     * free as the category that gave the calendar says, the category's colour. The length: the
     * routine's own, else its category's, else the default's, else [DEFAULT_MIN].
     */
    fun place(r: Routine?, cats: Map<String, RoutineCat>, projects: List<Project> = emptyList()): RoutinePlace {
        val c = cat(cats, r?.category)
        val def = cat(cats, "")
        val minutes = r?.minutes ?: c.minutes ?: def.minutes ?: DEFAULT_MIN
        val p = routineProject(r, projects)
        if (p != null) {
            return RoutinePlace(
                cal = p.slotCal ?: c.cal ?: def.cal,
                free = if (p.slotCal != null) p.slotFree else if (c.cal != null) c.free else def.free,
                // The category's own colour wins over the project's (Wim, 2026-12-16).
                color = c.color ?: p.color,
                minutes = minutes,
            )
        }
        val own = c.cal != null
        return RoutinePlace(cal = c.cal ?: def.cal, free = if (own) c.free else def.free, color = c.color, minutes = minutes)
    }

    /** The calendars routines are planned in: loaded and shown like a project's time slot calendar. */
    fun calendars(cats: Map<String, RoutineCat>, projects: List<Project> = emptyList()): Set<String> =
        cats.values.mapNotNull { it.cal }.toSet() + projects.filter { !it.routineCats.isNullOrEmpty() }.mapNotNull { it.slotCal }

    private fun hm(t: LocalTime) = "%02d:%02d".format(java.util.Locale.ROOT, t.hour, t.minute)

    /** The planned moments that events hold, as log entries of state Ingepland (id "ev:<calId>|<eventId>"). */
    fun eventLogs(events: List<CalEvent>, zone: ZoneId): List<RoutineLog> = events.mapNotNull { ev ->
        val rid = ev.routineId ?: return@mapNotNull null
        val start = LocalDateTime.ofInstant(Instant.ofEpochMilli(ev.start), zone)
        RoutineLog(
            id = "ev:${ev.calendarId}|${ev.id}",
            routine = hex(rid),
            day = (ev.startDate ?: start.toLocalDate().toString()).take(10),
            time = if (ev.allDay) null else hm(start.toLocalTime()),
            state = "planned",
            count = 1,
            event = RoutineEvent(ev.calendarId, ev.id, if (ev.allDay) null else maxOf(1, ((ev.end - ev.start) / 60000).toInt()), ev.free, ev.recurringEventId != null, ev.routineAt, ev.recurringEventId.takeIf { ev.routineAt != null }, ev.creator.takeIf { ev.routineAt != null }),
        )
    }

    /** Whether a log entry is a planned moment held by an event (not a Notion page). */
    fun isEventLog(l: RoutineLog?): Boolean = l != null && l.id.startsWith("ev:")

    /**
     * The Notion log with the planned moments of [entries] ([eventLogs]) in it: an event at a moment
     * that already has a page done or skipped gives that page its event; any other is planned.
     */
    fun withEventLogs(logs: List<RoutineLog>, entries: List<RoutineLog>): List<RoutineLog> {
        if (entries.isEmpty()) return logs
        val out = logs.toMutableList()
        for (e in entries) {
            val i = out.indexOfFirst { !isEventLog(it) && it.event == null && it.routine == e.routine && it.day == e.day && it.time == e.time && it.state != "planned" }
            if (i >= 0) out[i] = out[i].copy(event = e.event) else out += e
        }
        return out
    }

    /** A planned Notion log page of before (state Ingepland, no event) and whether an event already holds its moment. */
    data class LegacyPlanned(val routine: Routine, val log: RoutineLog, val covered: Boolean)

    /**
     * The planned moments still kept as Notion log pages (from before routines were in Google
     * Calendar), so they can become events and the pages go (structure analysis 7, 2026-12-15).
     * [events]: the moments events hold ([eventLogs]). Windows: legacyPlanned in lib/routineEvents.js.
     */
    fun legacyPlanned(logs: List<RoutineLog>, routines: List<Routine>, events: List<RoutineLog>, isTemp: (String) -> Boolean = { false }): List<LegacyPlanned> {
        val byId = routines.associateBy { hex(it.id) }
        val held = events.map { "${hex(it.routine)}|${it.day}|${it.time.orEmpty()}" }.toSet()
        return logs.mapNotNull { l ->
            if (l.state != "planned" || isEventLog(l) || l.event != null || isTemp(l.id)) return@mapNotNull null
            val r = byId[hex(l.routine)] ?: return@mapNotNull null
            LegacyPlanned(r, l, "${hex(l.routine)}|${l.day}|${l.time.orEmpty()}" in held)
        }
    }

    /** Routines whose "Altijd inplannen" moments are repeating events (they have a calendar). */
    fun seriesRoutines(routines: List<Routine>, cats: Map<String, RoutineCat>, projects: List<Project> = emptyList()): Set<String> =
        routines.filter { it.always && !it.paused && place(it, cats, projects).cal != null }.map { hex(it.id) }.toSet()

    /** The id of the repeating event of [r] at [time]: fixed, so every device writes the same one. */
    fun seriesId(r: Routine, time: String) = "rt${hex(r.id)}${time.replace(":", "")}"

    /**
     * Whether the "Altijd inplannen" series at [time] is one [r] no longer wants: another time, a
     * pause, "Altijd inplannen" off or a count. Never because of the calendar it is in: the user can
     * have moved the series there, or another Planner account of theirs keeps it there.
     */
    fun seriesStale(r: Routine, time: String): Boolean = !r.always || r.paused || r.isCount || time !in r.times

    /**
     * The "Altijd inplannen" series the planned moments [entries] ([eventLogs]) belong to, each once.
     * Only those Planner made itself (their id is [seriesId]) under one of the [emails] signed in
     * here: a shared calendar can hold someone else's.
     */
    fun seriesSeen(entries: List<RoutineLog>, emails: Set<String>): List<SeriesSeen> = entries.mapNotNull { l ->
        val e = l.event ?: return@mapNotNull null
        val at = e.series ?: return@mapNotNull null
        if (e.creator == null || emails.none { it.equals(e.creator, ignoreCase = true) }) return@mapNotNull null
        if (e.seriesId != "rt${l.routine}${at.replace(":", "")}") return@mapNotNull null
        SeriesSeen(e.calId, e.seriesId, l.routine, at)
    }.distinct()

    private val BYDAY = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

    /** The repeat rule of [r]'s "Altijd inplannen" events (RFC 5545), or null for a count routine. */
    fun seriesRule(r: Routine): String? = when (r.repeat) {
        "daily" -> "RRULE:FREQ=DAILY"
        "days" -> "RRULE:FREQ=WEEKLY;BYDAY=" + r.days.joinToString(",") { BYDAY[it - 1] }
        "every" -> "RRULE:FREQ=DAILY;INTERVAL=${r.every}"
        else -> null
    }

    /** The first day from [today] on that [r] is due, within a year; null when none. */
    fun seriesStartDay(r: Routine, today: LocalDate): LocalDate? =
        (0L until 366L).map { today.plusDays(it) }.firstOrNull { Routines.isDue(r.copy(paused = false), it) }

    /** The repeating events [r] should have (one per time): none when paused, not always, without times or calendar. */
    fun seriesEvents(r: Routine, cats: Map<String, RoutineCat>, today: LocalDate, zone: ZoneId, projects: List<Project> = emptyList(), clock: LocalTime = LocalTime.MIN): List<SeriesEvent> {
        val place = place(r, cats, projects)
        val rule = seriesRule(r)
        val cal = place.cal
        if (!r.always || r.paused || cal == null || rule == null || r.times.isEmpty()) return emptyList()
        val first = seriesStartDay(r, today) ?: return emptyList()
        val later = seriesStartDay(r, today.plusDays(1)) ?: return emptyList()
        return r.times.map { time ->
            val start = LocalTime.parse(time).let { (if (it < clock) later else first).atTime(it) }
            val end = start.plusMinutes(place.minutes.toLong())
            SeriesEvent(
                id = seriesId(r, time),
                time = time,
                cal = cal,
                body = jsonOf(
                    "summary" to r.name,
                    "start" to mapOf("dateTime" to start.toString().let { if (it.length == 16) "$it:00" else it }, "timeZone" to zone.id),
                    "end" to mapOf("dateTime" to end.toString().let { if (it.length == 16) "$it:00" else it }, "timeZone" to zone.id),
                    "recurrence" to listOf(rule),
                    "transparency" to if (place.free) "transparent" else "opaque",
                    // The routine reminds itself (Herinneren): no calendar reminders on top.
                    "reminders" to NO_REMINDERS,
                    "extendedProperties" to mapOf("private" to mapOf(ROUTINE_PROP to hex(r.id), SERIES_PROP to time)),
                ),
            )
        }
    }

    /**
     * What changes in Google when [before] becomes [after] (either null: made or deleted): the series
     * to write and the ones to delete (calendar, id). [catsBefore]: the settings before.
     */
    fun seriesChanges(
        before: Routine?,
        after: Routine?,
        cats: Map<String, RoutineCat>,
        today: LocalDate,
        zone: ZoneId,
        catsBefore: Map<String, RoutineCat> = cats,
        projects: List<Project> = emptyList(),
        projectsBefore: List<Project> = projects,
        clock: LocalTime = LocalTime.MIN,
    ): SeriesChanges {
        val want = after?.let { seriesEvents(it, cats, today, zone, projects, clock) }.orEmpty()
        val had = before?.let { seriesEvents(it.copy(paused = false, always = true), catsBefore, today, zone, projectsBefore, clock) }.orEmpty()
        val keep = want.map { "${it.cal}|${it.id}" }.toSet()
        return SeriesChanges(want, had.filter { "${it.cal}|${it.id}" !in keep }.map { it.cal to it.id }, if (before?.always == true && !before.paused) want.toSet() intersect had.toSet() else emptySet())
    }

    // What a moment holds besides its times: kept in the past, and what makes one day differ from its series.
    private val KEPT = listOf("summary", "description", "location", "colorId", "transparency", "visibility")
    private val COMPACT = java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmm").withZone(java.time.ZoneOffset.UTC)

    /**
     * The events that keep the past of an "Altijd inplannen" series before it is written again or
     * deleted: a copy of it that ends before [cut], without the days that were deleted, and an event
     * of its own for each day that was changed on its own. The copy isn't the routine's series (no
     * [SERIES_PROP]), and its id is fixed, so a second try writes the same one. Empty without a past.
     * [moved]: also a moment from before [cut] that was moved to after it (the routine goes on).
     * Windows: pastCopies (lib/routineEvents.js).
     */
    fun pastCopies(old: SeriesHistory, cut: Long, moved: Boolean = false): List<JsonObject> {
        fun at(o: JsonObject, key: String) = o.o(key).s("dateTime")?.let { Dates.parse(it, ZoneId.systemDefault()) }
        fun props(o: JsonObject) = o.o("extendedProperties").o("private")?.filterKeys { it != SERIES_PROP }.orEmpty()
        fun look(o: JsonObject) = KEPT.map { o.s(it) } to props(o)
        val series = old.series
        val start = at(series, "start") ?: return emptyList()
        val long = (at(series, "end") ?: return emptyList()) - start
        fun body(o: JsonObject, id: String) = JsonObject(
            jsonOf("id" to id, "reminders" to NO_REMINDERS) + o.filterKeys { it in KEPT || it == "start" || it == "end" } +
                ("extendedProperties" to JsonObject(mapOf("private" to JsonObject(props(o))))),
        )
        val days = old.items.mapNotNull { i -> at(i, "originalStartTime")?.let { it to i } }
        val shown = days.filter { (at, i) -> i.s("status") != "cancelled" && at(i, "start")?.let { it < cut || (moved && at < cut) } == true }
        val (own, same) = shown.partition { (at, i) -> at(i, "start") != at || (at(i, "end") ?: 0) - at != long || look(i) != look(series) }
        val plain = same.map { it.first }.toSet()
        val id = "${series.s("id")}p${COMPACT.format(Instant.ofEpochMilli(start))}"
        val copy = plain.maxOrNull()?.let { last ->
            // Until the last one there was: a series ended in Google itself doesn't go on.
            val left = days.map { it.first }.filter { it <= last && it !in plain }
            val lines = series.a("recurrence").mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
            val rules = Recurrence.withSkipped(Recurrence.endBefore(lines, last + 1000, false, java.time.ZoneOffset.UTC), left, false, java.time.ZoneOffset.UTC)
            JsonObject(body(series, id) + jsonOf("recurrence" to rules))
        }
        return listOfNotNull(copy) + own.map { (at, i) -> body(i, "${id}d${COMPACT.format(Instant.ofEpochMilli(at))}") }
    }

    /** The body of a single planned moment of [r] on [day] at [time] (null: the whole day) for [minutes]. */
    fun momentEvent(r: Routine, place: RoutinePlace, day: LocalDate, time: String?, minutes: Int? = null, free: Boolean = place.free, zone: ZoneId): JsonObject {
        val base = mapOf(
            "summary" to r.name,
            "reminders" to NO_REMINDERS,
            "transparency" to if (free) "transparent" else "opaque",
            "extendedProperties" to mapOf("private" to mapOf(ROUTINE_PROP to hex(r.id))),
        )
        if (time == null) return jsonOf(*(base + mapOf("start" to mapOf("date" to day.toString()), "end" to mapOf("date" to day.plusDays(1).toString()))).toList().toTypedArray())
        val start = day.atTime(LocalTime.parse(time)).atZone(zone)
        val end = start.plusMinutes((minutes ?: place.minutes).toLong())
        val ms = { z: java.time.ZonedDateTime -> Dates.offsetIso(z.toInstant().toEpochMilli(), zone) }
        return jsonOf(*(base + mapOf("start" to mapOf("dateTime" to ms(start), "timeZone" to zone.id), "end" to mapOf("dateTime" to ms(end), "timeZone" to zone.id))).toList().toTypedArray())
    }
}
