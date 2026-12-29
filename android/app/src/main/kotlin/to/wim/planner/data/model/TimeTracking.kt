package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.ZoneId

/**
 * Time tracking (spec section 5): the same pages as Time Tracker for Notion, so its apps and
 * Planner adopt each other's timers. A timer is a page in the project's time-entries database:
 * title = description, date {start} and status = running while it runs; on stop date
 * {start, end} and status = done.
 */
object TimeTracking {
    /** A task a time entry is linked to: [task] when it is among the loaded ones, else [title] as read (null: not known yet). */
    data class LinkedTask(val id: String, val task: Task?, val title: String?)

    /**
     * The tasks [entry] is linked to (its Notion task relation), the other way round from a task's
     * time list; [titles]: page key to title of pages read.
     */
    fun linkedTasks(entry: TimeEntry, tasks: List<Task>, titles: Map<String, String> = emptyMap()): List<LinkedTask> =
        entry.taskIds.map(Facets::pageKey).filter { it.isNotEmpty() }.distinct().map { id ->
            val task = tasks.firstOrNull { it.kind == SourceKind.NOTION && Facets.pageKey(it.id) == id }
            LinkedTask(id, task, task?.title ?: titles[id])
        }

    /**
     * Start and end written at Stop, as Time Tracker and the web app (`roundEntry`): with rounding
     * on, start and end are each rounded to the nearest whole step of [roundingMinutes] (half up),
     * and the entry is at least one step long. Without rounding both are kept to the minute.
     */
    fun stopTimes(start: Long, end: Long, roundingMinutes: Int): Pair<Long, Long> {
        if (roundingMinutes <= 0) {
            val s = Math.floorDiv(start, Dates.MINUTE) * Dates.MINUTE
            return s to maxOf(Math.floorDiv(maxOf(end, start), Dates.MINUTE) * Dates.MINUTE, s)
        }
        val step = roundingMinutes * Dates.MINUTE
        fun round(ms: Long) = Math.floorDiv(ms + step / 2, step) * step
        val s = round(start)
        var e = round(maxOf(end, start))
        if (e - s < step) e = s + step
        return s to e
    }

    /** The Notion title of an entry without a description: its start date in the chosen [dateFormat] (never "Untitled"). */
    fun fallbackTitle(start: Long, zone: ZoneId, dateFormat: String = DisplayFormat.DATE_FORMATS[0]): String = DisplayFormat.date(Dates.dayOf(start, zone), dateFormat)

    /** True when [title] is such a date title (any of Time Tracker's date formats): it reads as empty. */
    fun isFallbackTitle(title: String, start: Long, zone: ZoneId): Boolean {
        val t = title.trim()
        if (t.isEmpty()) return false
        val day = Dates.dayOf(start, zone)
        return DisplayFormat.DATE_FORMATS.any { DisplayFormat.date(day, it) == t }
    }

    /** Pause after the last keystroke before a running timer's description is saved. */
    const val DESCRIPTION_AUTOSAVE_DELAY_MS = 800L

    /** Saves only a real change while typing; an emptied description waits for Done, leaving the dialog or Stop. */
    fun shouldAutoSaveDescription(draft: String, saved: String): Boolean = draft.trim().isNotEmpty() && draft.trim() != saved.trim()

    /** True when an "Einde" at [minuteOfDay] falls on the day after [start]: "Bedoel je de volgende dag?". */
    fun stopAtNextDay(start: Long, minuteOfDay: Int?, zone: ZoneId): Boolean =
        minuteOfDay != null && Dates.dayOf(stopAt(start, minuteOfDay, start, zone), zone) != Dates.dayOf(start, zone)

    /** How long Notion's query may lag behind a start or stop made on this device. */
    const val RECENT_MS = 60_000L

    data class Reconciled(val entries: List<TimeEntry>, val stoppedElsewhere: TimeEntry?)

    /**
     * A fresh load merged with what this device just did (web `reconcileEntries`): an entry stopped
     * here less than a minute ago that still reads as running keeps its stopped version; one started
     * here less than a minute ago that is missing is kept; projects whose load failed keep their old
     * entries. Also the timer that was running before and was stopped on another device.
     */
    fun reconcile(
        loaded: List<TimeEntry>,
        previous: List<TimeEntry>,
        failed: Set<String>,
        recentlyStarted: Map<String, Long>,
        recentlyStopped: Map<String, Pair<Long, TimeEntry>>,
        now: Long,
        preferredId: String? = null,
    ): Reconciled {
        fun fresh(at: Long?) = at != null && now - at < RECENT_MS
        val out = loaded.map { e -> recentlyStopped[e.id]?.takeIf { e.running && fresh(it.first) }?.second ?: e }.toMutableList()
        val ids = out.map { it.id }.toMutableSet()
        for (e in previous) {
            if (e.id in ids) continue
            if (e.projectId in failed || (e.running && fresh(recentlyStarted[e.id]))) {
                out += e
                ids += e.id
            }
        }
        val before = current(previous, preferredId)
        val elsewhere = before?.takeIf {
            // Made offline and still waiting here: no other device can have stopped it.
            !Outbox.isTempId(it.id) && it.projectId !in failed && !fresh(recentlyStopped[it.id]?.first) && !fresh(recentlyStarted[it.id]) &&
                out.firstOrNull { e -> e.id == it.id }?.running != true
        }
        return Reconciled(out, elsewhere)
    }

    /** Running time of a timer as h:mm:ss for the timer bar. */
    fun clock(ms: Long): String {
        val total = maxOf(0L, ms / 1000)
        return "%d:%02d:%02d".format(total / 3600, total / 60 % 60, total % 60)
    }

    /** The same without the seconds, "0:50": the badge on Tijd in the bottom navigation. */
    fun badge(ms: Long): String {
        val minutes = maxOf(0L, ms / Dates.MINUTE)
        return "%d:%02d".format(minutes / 60, minutes % 60)
    }

    /** Duration in minutes for day totals and the task's Tijd section. */
    fun minutes(entries: List<TimeEntry>, now: Long): Long = entries.sumOf { ((it.end ?: now) - it.start).coerceAtLeast(0) } / Dates.MINUTE

    /**
     * The day's list in the Tijd tab: Notion and Toggl entries that start on [day], earliest first
     * (as the PC and the website).
     */
    fun dayList(entries: List<TimeEntry>, day: java.time.LocalDate, zone: ZoneId): List<TimeEntry> {
        val from = Dates.startOfDay(day, zone)
        val to = Dates.startOfDay(day.plusDays(1), zone)
        return entries.filter { it.start in from until to }.sortedBy { it.start }
    }

    /** Total per day of what is logged, in minutes (an entry over midnight counts on each day). */
    fun dayTotal(entries: List<TimeEntry>, day: java.time.LocalDate, now: Long, zone: ZoneId): Long {
        val from = Dates.startOfDay(day, zone)
        val to = Dates.startOfDay(day.plusDays(1), zone)
        return entries.sumOf { e ->
            val s = maxOf(e.start, from)
            val en = minOf(e.end ?: now, to)
            (en - s).coerceAtLeast(0)
        } / Dates.MINUTE
    }

    /**
     * The timer Planner shows as running: the one chosen with "Hier verdergaan" on this device
     * ([preferredId]) while it still runs, else the newest running entry (a timer any app started is adopted).
     */
    fun current(entries: List<TimeEntry>, preferredId: String? = null): TimeEntry? =
        entries.firstOrNull { preferredId != null && it.id == preferredId && it.running } ?: entries.filter { it.running }.maxByOrNull { it.start }

    /** Every running entry, the newest first: "Lopende timers" shows them when there is more than one. */
    fun runningTimers(entries: List<TimeEntry>): List<TimeEntry> = entries.filter { it.running }.sortedByDescending { it.start }

    /** How many entries "Recent" shows, as Time Tracker. */
    const val RECENT_LIMIT = 15

    /** The Notion filter of a project's recent entries: the done and the invoiced ones. */
    fun recentFilter(cfg: TimeConfig, statusType: String): JsonObject {
        fun isValue(name: String) = jsonOf("property" to cfg.status, (if (statusType == "select") "select" else "status") to mapOf("equals" to name))
        return if (cfg.invoiced.isNotEmpty() && cfg.invoiced != cfg.done) jsonOf("or" to listOf(isValue(cfg.done), isValue(cfg.invoiced))) else isValue(cfg.done)
    }

    /** Tijd without the invoiced entries when "Gefactureerd" is switched off in its filter (this device; Wim, 2026-12-08). */
    fun withoutInvoiced(entries: List<TimeEntry>, show: Boolean): List<TimeEntry> = if (show) entries else entries.filter { !it.invoiced }

    /** Whether any project has an invoiced status: only then does Tijd's filter offer "Gefactureerd". */
    fun invoicingUsed(projects: List<Project>): Boolean = projects.any { it.time?.invoiced?.isNotEmpty() == true }

    /** Their order: the newest first. */
    fun recentSorts(cfg: TimeConfig): JsonArray = JsonArray(listOf(jsonOf("property" to cfg.date, "direction" to "descending")))

    /** The recent entries over all time projects: stopped ones only, each once, the newest first, at most [limit]. */
    fun mergeRecent(lists: List<List<TimeEntry>>, limit: Int = RECENT_LIMIT): List<TimeEntry> =
        lists.flatten().filter { !it.running }.distinctBy { it.id }.sortedByDescending { it.start }.take(limit)

    /**
     * "Recent" in Tijd: the Notion entries and the stopped Toggl Track ones
     * together, newest first, without the projects Tijd's filter leaves out ([hidden]).
     */
    fun recentWithToggl(recent: List<TimeEntry>, toggl: List<TimeEntry>, hidden: Set<String>, limit: Int = RECENT_LIMIT): List<TimeEntry> =
        mergeRecent(listOf(recent, toggl.filter { it.end != null }).map { l -> l.filter { it.projectId !in hidden } }, limit)

    /** What ▶ on an entry starts again: the same project, description, task, opdracht and extra values. */
    data class Restart(val projectId: String, val description: String, val taskId: String?, val opdrachtId: String?, val extraValues: Map<String, String>)

    fun restartDetails(entry: TimeEntry): Restart = Restart(entry.projectId, entry.description, entry.taskIds.firstOrNull(), entry.opdrachtIds.firstOrNull(), entry.extraValues)

    /**
     * The entry whose screen opens once a timer started, whatever started it (a task's ▶, ▶ on an
     * entry, the new-timer form), so its fields can be filled in while it runs (Wim, 2026-12-11);
     * null when nothing started or a past time was only saved (it has an end), and for a timer from
     * the new-timer form ([open] false): its fields were just filled in and the timer bar shows it
     * (Wim, 2026-12-16).
     */
    fun openAfterStart(started: TimeEntry?, open: Boolean = true): TimeEntry? = started?.takeIf { open && it.end == null }

    /** `opdracht` auto-fill: the only active option, else the one remembered for this task, else ask. */
    fun pickOpdracht(options: List<String>, remembered: String?): String? = when {
        options.size == 1 -> options[0]
        remembered != null && remembered in options -> remembered
        else -> null
    }

    /**
     * A timer of this project can't start without a linked task (web `taskMissing`): "Verplicht"
     * next to Relatie naar taak is on and [taskId] (a Notion task page) is empty.
     */
    fun taskMissing(cfg: TimeConfig?, taskId: String?): Boolean =
        cfg != null && cfg.taskRequired && cfg.taskRelation != null && taskId.isNullOrBlank()

    /** A timer can't start without a form: its project asks for a description or a task it doesn't have ([taskId] a Notion task page). */
    fun needsForm(cfg: TimeConfig, description: String, taskId: String?): Boolean =
        (cfg.descriptionRequired && description.isBlank()) || taskMissing(cfg, taskId)

    /**
     * ▶ on a task whose timer already runs ([running], same project and task, starting now): a
     * switch would stop it only to start the same one again (web `sameTimer`).
     */
    fun sameTimer(running: TimeEntry, projectId: String, taskId: String?, start: Long?): Boolean =
        start == null && !taskId.isNullOrBlank() && running.projectId == projectId && taskId in running.taskIds

    /**
     * Where a timer that runs since [runningSince] ends when another one takes over that began earlier
     * ([start], "Starttijd"): at that start, so the time in between counts once. Null: it ends now, also
     * when the new one began before it. Windows/web: handoverEnd.
     */
    fun handoverEnd(runningSince: Long, start: Long?, now: Long): Long? = start?.takeIf { it >= runningSince + 1000 && it < now }

    /** What keeps a timer from stopping until the user supplies it. */
    enum class StopBlocker { DESCRIPTION, OPDRACHT, EXTRA }

    /**
     * What blocks a stop (web `stopBlocker`): a required description that is empty, else an
     * opdracht the project needs, has [hasOptions] to choose from and that is not set, else a
     * required extra field that is empty ([missingExtra]: their names).
     */
    fun stopBlocker(cfg: TimeConfig?, description: String, opdrachtId: String?, hasOptions: Boolean, missingExtra: List<String> = emptyList()): StopBlocker? = when {
        cfg == null -> null
        cfg.descriptionRequired && description.isBlank() -> StopBlocker.DESCRIPTION
        cfg.opdracht != null && opdrachtId.isNullOrEmpty() && hasOptions -> StopBlocker.OPDRACHT
        missingExtra.isNotEmpty() -> StopBlocker.EXTRA
        else -> null
    }

    /**
     * A stop from outside the app (notification) can't ask for text: it opens the app when a
     * required description or a required extra field is empty. Without the schema the stored
     * values are checked as text (a checkbox is never empty).
     */
    fun stopNeedsApp(cfg: TimeConfig?, entry: TimeEntry): Boolean {
        if (cfg == null) return false
        if (stopBlocker(cfg, entry.description, "-", false) == StopBlocker.DESCRIPTION) return true
        return cfg.extraProps.any { ep -> ep.required && ep.type != "checkbox" && ExtraFields.isEmpty(ep.type ?: "rich_text", entry.extraValues[ep.propName]) }
    }

    /** How deleting an entry is confirmed (web `deleteConfirmKeys`): a running timer is discarded, a logged one deleted. */
    enum class DeleteConfirm { DISCARD_TIMER, DELETE_ENTRY }

    fun deleteConfirm(entry: TimeEntry): DeleteConfirm = if (entry.running) DeleteConfirm.DISCARD_TIMER else DeleteConfirm.DELETE_ENTRY

    /**
     * "Starttijd" of a new timer: the latest moment at [minuteOfDay] not after [now]. Null (left
     * empty) means now; a time later than now is yesterday (the timer started before midnight).
     * A [day] other than today is that day at the time.
     */
    fun startAt(minuteOfDay: Int?, now: Long, zone: ZoneId, day: java.time.LocalDate? = null): Long {
        // A day picked by hand (the "Datum" row): that day at the time, never later than now.
        if (day != null && day != Dates.dayOf(now, zone)) return minOf(now, Dates.at(day, minuteOfDay ?: Dates.minuteOfDay(now, zone), zone))
        if (minuteOfDay == null) return now
        val today = Dates.at(Dates.dayOf(now, zone), minuteOfDay, zone)
        return if (today > now) Dates.at(Dates.dayOf(now, zone).minusDays(1), minuteOfDay, zone) else today
    }

    /**
     * The day a start is on in a form that shows a running timer's start on [shown] ([startAt] at [startMin]):
     * [next] is what the picker says now. With only the time changed that is still the day that was [picked],
     * before it became yesterday: 23:00 picked by mistake and then corrected to 9:00 is this morning again.
     */
    fun pickedDay(next: java.time.LocalDate, shown: java.time.LocalDate, picked: java.time.LocalDate?, startMin: Int, now: Long, zone: ZoneId): java.time.LocalDate =
        // Only today's start becomes yesterday; one of a later day shows as now, and is left behind.
        if (picked != null && picked == Dates.dayOf(now, zone) && next == shown && Dates.dayOf(startAt(startMin, now, zone, picked), zone) == shown) picked else next

    /** The start of a time that is saved with its end: on [day] itself, also later than now (planned ahead). */
    fun rangeStart(day: java.time.LocalDate, minuteOfDay: Int?, now: Long, zone: ZoneId): Long =
        Dates.at(day, minuteOfDay ?: Dates.minuteOfDay(now, zone), zone)

    /**
     * "Stoppen om" of a running timer: the first moment at [minuteOfDay] after [start]. Null (left
     * empty) means now; a time before the start is the next day.
     */
    fun stopAt(start: Long, minuteOfDay: Int?, now: Long, zone: ZoneId): Long {
        if (minuteOfDay == null) return now
        val same = Dates.at(Dates.dayOf(start, zone), minuteOfDay, zone)
        return if (same <= start) Dates.at(Dates.dayOf(start, zone).plusDays(1), minuteOfDay, zone) else same
    }

    /**
     * What an open form shows after its entry changed elsewhere: [now], unless [shown] was changed
     * here since it was filled in with [seen]. A timer stopped on another device would else be saved
     * with the end of when its form opened (audit 2026-12-22, round 11). Windows: followForm.
     */
    fun <T> follow(shown: T, seen: T, now: T): T = if (shown == seen) now else shown

    /** The start of an entry that began at [start0] as edited to [day] and [startMin]; unchanged it keeps its seconds. */
    fun editedStart(start0: Long, day: java.time.LocalDate, startMin: Int, zone: ZoneId): Long =
        if (day == Dates.dayOf(start0, zone) && startMin == Dates.minuteOfDay(start0, zone)) start0 else Dates.at(day, startMin, zone)

    /**
     * The end of a logged entry ([start0] to [end0]) as edited to [day], [startMin] and [endMin]. The
     * form has one day, the start's: an entry over midnight keeps the day it ended on, and an end
     * before the start is the next day. An end that was not changed keeps its seconds. Null when the
     * end is the start, or when an entry without an end was not changed.
     */
    fun editedEnd(start0: Long, end0: Long?, day: java.time.LocalDate, startMin: Int, endMin: Int, zone: ZoneId): Long? {
        val from = Dates.dayOf(start0, zone)
        val to = end0?.let { Dates.dayOf(it, zone) }
        val sameStart = day == from && startMin == Dates.minuteOfDay(start0, zone)
        if (end0 != null && sameStart && endMin == Dates.minuteOfDay(end0, zone)) return end0
        if (to != null && to > from && day == from && endMin == Dates.minuteOfDay(end0, zone)) return end0
        if (endMin == startMin) return null
        val end = Dates.at(if (endMin > startMin) day else day.plusDays(1), endMin, zone)
        return if (end0 != null && end0 / Dates.MINUTE == end / Dates.MINUTE) end0 else end
    }

    private fun statusValue(type: String, name: String): JsonElement =
        JsonObject(mapOf(type to JsonObject(mapOf("name" to JsonPrimitive(name)))))

    private fun relation(ids: List<String>): JsonElement =
        JsonObject(mapOf("relation" to JsonArray(ids.map { JsonObject(mapOf("id" to JsonPrimitive(it))) })))

    fun titleValue(text: String): JsonElement =
        JsonObject(mapOf("title" to JsonArray(if (text.isEmpty()) emptyList() else listOf(jsonOf("text" to mapOf("content" to text))))))

    /** The title of an entry: its description; empty stays empty (Wim, 2026-12-06), no longer Time Tracker's date title. */
    @Suppress("UNUSED_PARAMETER")
    private fun entryTitle(description: String, start: Long, zone: ZoneId, dateFormat: String): JsonElement = titleValue(description.trim())

    /**
     * The title of a new entry (a timer started or time saved): its description, else the title of
     * the task it is linked to, else empty (Wim, 2026-12-06). Web `newEntryTitle`.
     */
    fun newEntryTitle(description: String, taskTitle: String?): String = description.trim().ifEmpty { taskTitle?.trim().orEmpty() }

    /** Properties of a new running timer. [statusType] is "status" or "select" (from the database schema). */
    fun startProperties(
        cfg: TimeConfig,
        statusType: String,
        description: String,
        start: Long,
        taskId: String?,
        opdrachtId: String?,
        zone: ZoneId,
        extra: Map<String, JsonElement> = emptyMap(),
        dateFormat: String = DisplayFormat.DATE_FORMATS[0],
    ): JsonObject {
        val props = LinkedHashMap<String, JsonElement>(extra)
        props[cfg.title] = entryTitle(description, start, zone, dateFormat)
        // The exact start, seconds included, as Time Tracker writes it.
        props[cfg.date] = jsonOf("date" to mapOf("start" to Dates.offsetIso(start, zone)))
        props[cfg.status] = statusValue(statusType, cfg.running)
        if (cfg.taskRelation != null && taskId != null) props[cfg.taskRelation] = relation(listOf(taskId))
        if (cfg.opdracht != null && opdrachtId != null) props[cfg.opdracht] = relation(listOf(opdrachtId))
        return JsonObject(props)
    }

    /**
     * Properties that undo a stop ("Ongedaan maken" after "Timer gestopt"): the exact start again, no
     * end and the running status, so the timer goes on as before (web `resumeProperties`).
     */
    fun resumeProperties(cfg: TimeConfig, statusType: String, start: Long, zone: ZoneId): JsonObject = JsonObject(
        mapOf(
            cfg.date to jsonOf("date" to mapOf("start" to Dates.offsetIso(start, zone))),
            cfg.status to statusValue(statusType, cfg.running),
        ),
    )

    /**
     * A running timer at Stop: [known] is the entry in the list, [given] the one the stop was asked
     * for (its start may have been typed) and [fresh] the page as Notion has it now (null: unknown).
     * What was changed on another device since the last refresh is kept (web `entryAtStop`).
     */
    fun atStop(known: TimeEntry, given: TimeEntry, fresh: TimeEntry?): TimeEntry =
        fresh?.copy(id = given.id, url = fresh.url ?: given.url, start = if (given.start != known.start) given.start else fresh.start) ?: given

    /**
     * An edit of a timer that ran here: the stopped entry to edit instead when [fresh], the page as
     * Notion has it now, was stopped on another device meanwhile (null: it runs on, or unknown).
     * Writing only a start would take that end away. A [start] changed here is used when it is
     * before the end; the second value is the start to write (web `stoppedMeanwhile`).
     */
    fun stoppedMeanwhile(entry: TimeEntry, start: Long?, fresh: TimeEntry?): Pair<TimeEntry, Long>? {
        val end = fresh?.end ?: return null
        if (fresh.running) return null
        val now = fresh.copy(id = entry.id, url = fresh.url ?: entry.url)
        return now to (start?.takeIf { it != entry.start && it < end } ?: fresh.start)
    }

    /**
     * [entry], as a form opened it, with the text, times and extra values that were written here
     * between [before] and [now] (the entry as it was shown at the press and is shown now): typed
     * back to how the form opened, a field is then still a change (web `writtenMeanwhile`).
     */
    fun writtenMeanwhile(entry: TimeEntry, before: TimeEntry?, now: TimeEntry?): TimeEntry {
        if (before == null || now == null || before == now) return entry
        return entry.copy(
            description = if (before.description != now.description) now.description else entry.description,
            start = if (before.start != now.start) now.start else entry.start,
            extraValues = entry.extraValues + now.extraValues.filter { (k, v) -> before.extraValues[k] != v },
        )
    }

    /**
     * [e] as a load gave it, with what [after] changed of [before] where [e] still has the old value:
     * Notion's query can answer an entry as it was for a moment after a save. A field that says
     * something else was changed on another device since (web `overOld`).
     */
    fun overOld(e: TimeEntry, before: TimeEntry, after: TimeEntry): TimeEntry {
        fun <V> pick(of: (TimeEntry) -> V): V = if (of(before) != of(after) && of(e) == of(before)) of(after) else of(e)
        // When it ran and its status go together: a timer resumed here and stopped elsewhere has the old status, but another end.
        val run = if (listOf(e.start, e.end, e.running, e.status, e.invoiced) == listOf(before.start, before.end, before.running, before.status, before.invoiced)) e else null
        fun <V> ran(of: (TimeEntry) -> V): V = if (run != null && of(before) != of(after)) of(after) else of(e)
        val extra = after.extraValues.filter { (k, v) -> v != before.extraValues[k] && e.extraValues[k] == before.extraValues[k] }
        val out = e.copy(
            description = pick { it.description },
            start = ran { it.start },
            end = ran { it.end },
            running = ran { it.running },
            status = ran { it.status },
            invoiced = ran { it.invoiced },
            opdrachtIds = pick { it.opdrachtIds },
            extraValues = e.extraValues + extra,
        )
        return if (out == e) e else out.copy(seen = after.seen ?: e.seen)
    }

    /** Properties written at Stop (or when a logged entry is edited). */
    fun stopProperties(
        cfg: TimeConfig,
        statusType: String,
        start: Long,
        end: Long,
        description: String?,
        opdrachtId: String?,
        zone: ZoneId,
        extra: Map<String, JsonElement> = emptyMap(),
        dateFormat: String = DisplayFormat.DATE_FORMATS[0],
    ): JsonObject {
        val props = LinkedHashMap<String, JsonElement>(extra)
        props[cfg.date] = jsonOf("date" to mapOf("start" to Dates.offsetIso(start, zone), "end" to Dates.offsetIso(end, zone)))
        props[cfg.status] = statusValue(statusType, cfg.stoppedStatus)
        if (description != null) props[cfg.title] = entryTitle(description, start, zone, dateFormat)
        if (cfg.opdracht != null && opdrachtId != null) props[cfg.opdracht] = relation(listOf(opdrachtId))
        return JsonObject(props)
    }

    /**
     * Properties of time saved afterwards (the new-timer form with an end): title, start and end as
     * chosen (no rounding), the linked task, opdracht, extra fields and the done status, as the
     * web app's `createEntry`.
     */
    fun entryProperties(
        cfg: TimeConfig,
        statusType: String,
        description: String,
        start: Long,
        end: Long,
        zone: ZoneId,
        dateFormat: String = DisplayFormat.DATE_FORMATS[0],
        taskId: String? = null,
        opdrachtId: String? = null,
        extra: Map<String, JsonElement> = emptyMap(),
    ): JsonObject = JsonObject(
        startProperties(cfg, statusType, description, start, taskId, opdrachtId, zone, extra, dateFormat = dateFormat) +
            stopProperties(cfg, statusType, start, end, description, opdrachtId, zone, dateFormat = dateFormat),
    )

    /**
     * Properties for editing an entry, running or not (web `editProperties`): description, start
     * (and end when stopped) and the opdracht. A running entry keeps its open range and its
     * running status, so no status is written. [opdrachtId] null leaves the relation as it is; an
     * empty string clears it. Edited times are kept as typed, without rounding. With [writeDate]
     * false only the description (and [extra]) is written: the auto-save of a running timer.
     */
    fun editProperties(
        cfg: TimeConfig,
        description: String?,
        start: Long,
        end: Long?,
        opdrachtId: String?,
        zone: ZoneId,
        extra: Map<String, JsonElement> = emptyMap(),
        writeDate: Boolean = true,
        dateFormat: String = DisplayFormat.DATE_FORMATS[0],
    ): JsonObject {
        val props = LinkedHashMap<String, JsonElement>(extra)
        if (description != null) props[cfg.title] = entryTitle(description, start, zone, dateFormat)
        val range = if (end != null) mapOf("start" to Dates.offsetIso(start, zone), "end" to Dates.offsetIso(end, zone)) else mapOf("start" to Dates.offsetIso(start, zone))
        if (writeDate) props[cfg.date] = jsonOf("date" to range)
        if (cfg.opdracht != null && opdrachtId != null) props[cfg.opdracht] = relation(if (opdrachtId.isEmpty()) emptyList() else listOf(opdrachtId))
        return JsonObject(props)
    }

    /**
     * Whether a page read from the time database may be shown as [entry] here: all but another person's
     * running timer. In a database shared with others, a running entry whose person fields all hold only
     * other people than their defaults here is theirs: starting or stopping one here must not touch it.
     * The timer this device started or goes on with ([mine], an id) always stays. Windows `ownTimer`.
     */
    fun ownTimer(page: JsonObject, entry: TimeEntry, cfg: TimeConfig, mine: String? = null): Boolean {
        if (!entry.running || (mine != null && entry.id == mine)) return true
        val named = cfg.extraProps.map { ep ->
            personId(ep.defaultValue?.substringBefore(',')) to (page.o("properties").o(ep.propName)?.get("people") as? JsonArray).orEmpty().map { personId((it as? JsonObject).s("id")) }
        }.filter { (me, people) -> me.isNotEmpty() && people.isNotEmpty() }
        return named.isEmpty() || named.any { (me, people) -> me in people }
    }

    /**
     * Whether the projects [after] leave a timer of [entries] that runs now without the place it is
     * tracked in: its project deleted, or that project's time tracking off or somewhere else. Planner
     * could no longer show or stop it. Windows `losesTimer`.
     */
    fun losesTimer(before: List<Project>, after: List<Project>, entries: List<TimeEntry>): Boolean = entries.any { e ->
        val was = before.firstOrNull { it.id == e.projectId }
        val now = after.firstOrNull { it.id == e.projectId }
        when {
            !e.running || was == null -> false
            e.readOnly -> was.toggl != null && was.toggl.place() != now?.toggl?.place()
            else -> was.time != null && was.time.db != now?.time?.db
        }
    }

    private fun TogglConfig.place() = listOf(acct ?: "0", workspaceId, scope, id)

    private fun personId(id: String?): String = id.orEmpty().trim().replace("-", "").lowercase()

    /** The entries of the pages a query of the time database gave ([parseEntry], [ownTimer]). */
    fun parseEntries(pages: List<JsonObject>, cfg: TimeConfig, projectId: String, zone: ZoneId, mine: String? = null): List<TimeEntry> =
        pages.mapNotNull { pg -> parseEntry(pg, cfg, projectId, zone)?.takeIf { ownTimer(pg, it, cfg, mine) } }

    /**
     * Reads a page of the time-entries database (Notion API page object). It runs only while its
     * status is the running one, as on Windows: a page without a status is a stopped entry.
     */
    fun parseEntry(page: JsonObject, cfg: TimeConfig, projectId: String, zone: ZoneId): TimeEntry? {
        val id = page.s("id") ?: return null
        val props = page.o("properties") ?: return null
        val date = props.o(cfg.date)?.o("date") ?: return null
        val start = Dates.parse(date.s("start"), zone) ?: return null
        val end = Dates.parse(date.s("end"), zone)
        val statusProp = props.o(cfg.status)
        val status = statusProp?.o("status")?.s("name") ?: statusProp?.o("select")?.s("name")
        // Where running and stopped share one status, an entry with an end has stopped.
        val running = status == cfg.running && !(cfg.running == cfg.done && end != null)
        val title = NotionProps.plainText(props.o(cfg.title))
        return TimeEntry(
            id = Slots.notionId(id) ?: id,
            projectId = projectId,
            description = if (isFallbackTitle(title, start, zone)) "" else title,
            start = start,
            // A stopped entry without an end takes no time, as on Windows.
            end = if (running) null else end ?: start,
            running = running,
            taskIds = cfg.taskRelation?.let { NotionProps.relationIds(props.o(it)) }.orEmpty(),
            opdrachtIds = cfg.opdracht?.let { NotionProps.relationIds(props.o(it)) }.orEmpty(),
            url = page.s("url"),
            extraValues = ExtraFields.valuesFromPage(props, cfg.extraProps, zone),
            // Filter values of the page's other properties (Tijd's filter); its own status is [TimeEntry.status].
            facets = Facets.notionFacets(props, listOf(cfg.status, cfg.running, cfg.done)),
            status = status?.takeIf { it.isNotEmpty() },
            invoiced = !running && cfg.invoiced.isNotEmpty() && status == cfg.invoiced,
            seen = NotionProps.seen(props, listOf(cfg.title, cfg.date, cfg.status, cfg.taskRelation, cfg.opdracht) + cfg.extraProps.map { it.propName }),
        )
    }
}

/**
 * The time database's fields in Settings (web `detectTimeConfig`, `timeFieldOptions` and
 * `withStatus`): guessed from the database's properties when it is chosen, and changeable at any
 * time with a drop-down per field.
 */
object TimeFields {
    /** A property of the time database: its name, its Notion type and (status/select) its options. */
    data class Prop(val name: String, val type: String, val options: List<String> = emptyList(), val relationDb: String? = null)

    /** What each field can be set to. */
    data class Options(
        val title: List<String>,
        val date: List<String>,
        val status: List<String>,
        val statusOptions: Map<String, List<String>>,
        val relation: List<String>,
    )

    // Words in the six app languages (nl, en, de, fr, es, it) that name each field or status value.
    private val RUNNING = Regex("lopend|loopt|running|bezig|actief|active|in progress|gestart|started|läuft|laufend|aktiv|gestartet|en cours|actif|commencé|en curso|activo|iniciado|in corso|attivo|avviato", RegexOption.IGNORE_CASE)
    private val DONE = Regex("klaar|done|gestopt|afgerond|stopped|complete|voltooid|finished|beëindigd|fertig|erledigt|gestoppt|beendet|abgeschlossen|terminé|arrêté|fini|achevé|terminado|detenido|completado|finalizado|terminato|fermato|completato|concluso", RegexOption.IGNORE_CASE)
    private val DATE = Regex("^(datum|date|tijd|time|wanneer|when|periode|period|zeit|zeitraum|période|temps|fecha|tiempo|periodo|data|tempo)$", RegexOption.IGNORE_CASE)
    private val STATUS = Regex("status|staat|state|zustand|état|etat|estado|stato", RegexOption.IGNORE_CASE)
    private val TASK = Regex("taak|taken|task|aufgabe|tâche|tache|tarea|attività|compito", RegexOption.IGNORE_CASE)
    private val INVOICED = Regex("gefactureerd|invoiced|billed|abgerechnet|fakturiert|in rechnung gestellt|facturé|facture envoyée|facturado|fatturato", RegexOption.IGNORE_CASE)
    private val NOT_INVOICED = Regex("\\b(niet|not|un|nicht|non|no|sin|senza|pas)\\b|unbilled|uninvoiced|nog te", RegexOption.IGNORE_CASE)
    private val OPDRACHT = Regex("opdracht|assignment|job|klant|client|auftrag|kunde|mission|encargo|incarico|commessa", RegexOption.IGNORE_CASE)

    private fun isStatus(p: Prop) = p.type == "status" || p.type == "select"

    /**
     * Guesses the fields of database [db] from its properties; null when it has no date or no
     * status (or select) property. Rounding 15 minutes, description not required.
     */
    fun detect(db: String, dbTitle: String?, titleProp: String, props: List<Prop>): TimeConfig? {
        val dates = props.filter { it.type == "date" }
        val statuses = props.filter { it.type == "status" } + props.filter { it.type == "select" }
        val date = dates.firstOrNull { DATE.matches(it.name.trim()) } ?: dates.firstOrNull() ?: return null
        val status = statuses.firstOrNull { STATUS.containsMatchIn(it.name) } ?: statuses.firstOrNull() ?: return null
        val (running, done, invoiced) = guessValues(status.options)
        val relations = props.filter { it.type == "relation" }
        val task = relations.firstOrNull { TASK.containsMatchIn(it.name) }
        val opdracht = relations.firstOrNull { it != task && OPDRACHT.containsMatchIn(it.name) }
        return TimeConfig(
            db = db,
            title = titleProp.ifEmpty { props.firstOrNull { it.type == "title" }?.name.orEmpty() },
            date = date.name,
            status = status.name,
            running = running,
            done = done,
            invoiced = invoiced,
            taskRelation = task?.name,
            opdracht = opdracht?.name,
            dbTitle = dbTitle,
        )
    }

    /** The running, done and invoiced values guessed from a status property's options (web `guessValues`). */
    fun guessValues(options: List<String>): Values {
        val running = options.firstOrNull { RUNNING.containsMatchIn(it) } ?: options.firstOrNull().orEmpty()
        val invoiced = options.firstOrNull { it != running && isInvoicedName(it) }.orEmpty()
        val rest = options.filter { it != running && it != invoiced }
        val done = rest.firstOrNull { DONE.containsMatchIn(it) } ?: rest.lastOrNull().orEmpty()
        return Values(running, done, invoiced)
    }

    data class Values(val running: String, val done: String, val invoiced: String = "")

    /** Whether a status value names an invoiced entry ("Gefactureerde tijdsregistratie"), never "factureerbaar" or "niet gefactureerd". */
    fun isInvoicedName(name: String): Boolean = INVOICED.containsMatchIn(name) && !NOT_INVOICED.containsMatchIn(name)

    /** What each field can be set to, from the database's properties (the drop-downs). */
    fun options(props: List<Prop>): Options {
        fun names(vararg types: String) = props.filter { it.type in types }.map { it.name }
        val statusOptions = props.filter(::isStatus).associate { it.name to it.options }
        return Options(names("title"), names("date"), statusOptions.keys.toList(), statusOptions, names("relation"))
    }

    /** The config after choosing another status property: its running, done and invoiced values are guessed again. */
    fun withStatus(cfg: TimeConfig, props: List<Prop>, status: String): TimeConfig {
        val (running, done, invoiced) = props.firstOrNull { it.name == status && isStatus(it) }?.let { guessValues(it.options) } ?: Values("", "")
        return cfg.copy(status = status, running = running, done = done, invoiced = invoiced, invoiceOnStop = cfg.invoiceOnStop && invoiced.isNotEmpty())
    }

    /** The status values that can mean "invoiced": all but the running and the done value. Without any, "Facturatie bijhouden" isn't offered. */
    fun invoicingChoices(cfg: TimeConfig, values: List<String>): List<String> = values.filter { it != cfg.running && it != cfg.done }

    /**
     * "Facturatie bijhouden" (Wim, 2026-12-18): on picks the value that names an invoiced entry,
     * else the first of [invoicingChoices]; off clears it and "Meteen gefactureerd bij stoppen".
     * As the PC's withInvoicing.
     */
    fun withInvoicing(cfg: TimeConfig, values: List<String>, on: Boolean): TimeConfig {
        if (!on) return cfg.copy(invoiced = "", invoiceOnStop = false)
        val list = invoicingChoices(cfg, values)
        return cfg.copy(invoiced = list.firstOrNull { isInvoicedName(it) } ?: list.firstOrNull().orEmpty())
    }

    /**
     * "Timer aan taak koppelen" (Wim, 2026-12-18): on picks the relation that names a task, else
     * the first; off clears it and "Verplicht". As the PC's withTaskLink.
     */
    fun withTaskLink(cfg: TimeConfig, relations: List<String>, on: Boolean): TimeConfig =
        if (!on) cfg.copy(taskRelation = null, taskRequired = false)
        else cfg.copy(taskRelation = relations.firstOrNull { TASK.containsMatchIn(it) } ?: relations.firstOrNull())

    /**
     * The choices of a drop-down: the saved [value] first when the database no longer has it, so
     * it stays visible, then the database's [list]; with [optional] an empty choice ("Geen") first.
     */
    fun choices(list: List<String>, value: String?, optional: Boolean = false): List<String> =
        (if (optional) listOf("") else emptyList()) + (listOfNotNull(value?.takeIf { it.isNotEmpty() }) + list).distinct()
}

/** Readers for Notion property values (Notion API 2022-06-28). */
object NotionProps {
    /** The properties [names] of a page as Notion said them, for a change that has to wait ([OutboxFields.seenBase]). */
    fun seen(props: JsonObject?, names: List<String?>): JsonObject =
        jsonOf("properties" to JsonObject(names.filterNotNull().mapNotNull { n -> props?.get(n)?.let { n to it } }.toMap()))

    fun plainText(prop: JsonObject?): String {
        if (prop == null) return ""
        val type = prop.s("type")
        val parts = when (type) {
            "title", "rich_text" -> prop.a(type)
            else -> prop.a("title").ifEmpty { prop.a("rich_text") }
        }
        return parts.joinToString("") { (it as? JsonObject).s("plain_text") ?: (it as? JsonObject).o("text").s("content").orEmpty() }
    }

    /** A page's title: the plain text of its title property ("" when it has none). */
    fun pageTitle(page: JsonObject?): String =
        page.o("properties")?.values?.firstOrNull { (it as? JsonObject).s("type") == "title" }?.let { plainText(it as JsonObject) }.orEmpty()

    fun relationIds(prop: JsonObject?): List<String> =
        prop.a("relation").mapNotNull { (it as? JsonObject).s("id")?.let { id -> Slots.notionId(id) ?: id } }
}
