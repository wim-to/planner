package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * The one-time move of routine categories into projects (docs/redesign/step3.md, section 2; Wim,
 * 2026-12-15): what to change, as plain rules with tests (RoutineMoveTest; Windows/web
 * lib/routineMove.js, the same cases). Every part first checks whether there is anything left to
 * do, so running it twice, or on two devices at once, does nothing the second time. The writes
 * themselves are done by the routine store and the repository ([to.wim.planner.data.repo.RoutineMover]).
 */
object RoutineMove {
    /** The settings document's version once the move has finished (`v`). */
    const val VERSION = 2

    /** The private extended property that named a routine on its Google event (before the move). */
    const val ROUTINE_PROP = "plannerRoutine"

    /** Set on the repeating events of "Altijd inplannen" before the move: the routine's time ("HH:MM"). */
    const val SERIES_PROP = "plannerRoutineAt"

    /** The shortest and longest routine moment a project can set (Duur van een routinemoment). */
    const val MIN_MINUTES = 5
    const val MAX_MINUTES = 240

    /** A routine moment's length as a project keeps it: 5 to 240 minutes, null for none. */
    fun clampMinutes(m: Int?): Int? = m?.takeIf { it > 0 }?.coerceIn(MIN_MINUTES, MAX_MINUTES)

    /** A routine category of before (`routines.cats`): its calendar, busy or free, colour and length. */
    data class OldCategory(val cal: String? = null, val free: Boolean = false, val color: String? = null, val minutes: Int? = null)

    /** The categories of before as the settings still hold them (`routines.cats`). */
    fun oldCategories(s: PlannerSettings): Map<String, OldCategory> {
        val o = s.routines?.raw?.o("cats") ?: return emptyMap()
        val out = linkedMapOf<String, OldCategory>()
        for ((name, v) in o) {
            val c = v as? JsonObject ?: continue
            out[name.trim()] = OldCategory(
                cal = c.s("cal")?.takeIf { it.isNotEmpty() },
                free = c.b("free") == true,
                color = c.s("color")?.takeIf { SettingsCodec.isHex(it) }?.lowercase(),
                minutes = (c["minutes"] as? JsonPrimitive)?.content?.toDoubleOrNull()?.let { Math.round(it).toInt() }?.takeIf { it in 1..1440 },
            )
        }
        return out
    }

    /** The category order of before (`routineCatOrder`). */
    fun oldOrder(s: PlannerSettings): List<String> = s.raw.a("routineCatOrder").mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim()?.ifEmpty { null } }

    /** The categories that did not remind (`notify.routinesMuted`). */
    fun oldMuted(s: PlannerSettings): Set<String> = s.notify.raw.a("routinesMuted").mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim() }.toSet()

    /** Whether the move still has to run on these settings (`v` below 2). */
    fun pending(s: PlannerSettings): Boolean = !s.routinesMoved

    /**
     * A project id made from a name, the same on every device (the PC's slug): accents dropped
     * (É → e), lowercase, a–z0–9 and "-"; "x" when nothing is left.
     */
    fun slug(name: String): String =
        java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
            .replace(Regex("[\u0300-\u036f]"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "x" }

    /** The id of the project a category becomes: "r-" + [slug]. */
    fun projectId(name: String): String = "r-" + slug(name)

    // ------------------------------------------------------------------ 1. categories -> projects

    /**
     * Every category name to move, each once (trimmed, case-insensitive): the keys of
     * `routines.cats` except "" and every category value on a routine, in `routineCatOrder` order,
     * then by name.
     */
    fun categoryNames(s: PlannerSettings, routines: List<Routine>): List<String> {
        val seen = LinkedHashMap<String, String>()
        for (n in oldCategories(s).keys + routines.map { it.project.trim() }) {
            if (n.isNotEmpty()) seen.putIfAbsent(Routines.nameKey(n), n)
        }
        val order = oldOrder(s).map(Routines::nameKey)
        val coll = java.text.Collator.getInstance(Locale.ROOT)
        return seen.values.sortedWith(compareBy<String> { order.indexOf(Routines.nameKey(it)).let { i -> if (i < 0) Int.MAX_VALUE else i } }.thenComparator { a, b -> coll.compare(a.lowercase(), b.lowercase()) })
    }

    /**
     * The projects after point 1: a category with a project of that name (trimmed,
     * case-insensitive) only gives that project its length when it has none; any other becomes a
     * new project at the end (id [projectId], the category's colour snapped to a Google colour, else
     * the next free one, its calendar, busy/free and length, no task sources, no time tracking,
     * notifications off when the category was muted). The same list when nothing changes.
     */
    fun projects(s: PlannerSettings, routines: List<Routine>): List<Project> {
        val cats = oldCategories(s)
        val catByKey = cats.entries.associate { Routines.nameKey(it.key) to it.value }
        val muted = oldMuted(s).map(Routines::nameKey).toSet()
        val out = s.projects.toMutableList()
        var changed = false
        for (name in categoryNames(s, routines)) {
            val key = Routines.nameKey(name)
            val cat = catByKey[key] ?: OldCategory()
            val i = out.indexOfFirst { Routines.nameKey(it.name) == key }
            if (i >= 0) {
                val p = out[i]
                val minutes = clampMinutes(cat.minutes)
                if (p.routineMinutes == null && minutes != null) {
                    out[i] = p.copy(routineMinutes = minutes)
                    changed = true
                }
                continue
            }
            var id = projectId(name)
            var n = 2
            while (out.any { it.id == id }) id = projectId(name) + "-" + n++
            out += Project(
                id = id,
                name = name,
                color = cat.color?.let { ColorSnap.snap(it, ColorSnap.PROJECT) } ?: SettingsCodec.nextProjectColor(out.map { it.color }),
                notify = key !in muted,
                sources = emptyList(),
                time = null,
                slotCal = cat.cal,
                slotFree = cat.free,
                routineMinutes = clampMinutes(cat.minutes),
            )
            changed = true
        }
        return if (changed) out else s.projects
    }

    // ------------------------------------------------------------------ 2. routines without a category

    /** The routines without a category (no project name): the move asks once which project they join. */
    fun withoutProject(routines: List<Routine>): List<Routine> = routines.filter { it.project.isBlank() }

    // ------------------------------------------------------------------ 3. the column

    /** A column of the routines database to rename: [from] the old Categorie, [to] Project in the database's language. */
    data class Rename(val from: String, val to: String)

    /**
     * The rename of the routines database's select column Categorie (in any of the six languages) to
     * Project in the database's language ([vocab]). Null when there is nothing to rename: no such
     * column, or a Project column is there already. [props]: the database's columns and their types.
     */
    fun columnRename(props: List<Pair<String, String>>, vocab: RoutineVocab): Rename? {
        if (props.any { it.first == vocab.props.project }) return null
        val old = props.firstOrNull { it.first in RoutineNames.OLD_CATEGORY && it.second == "select" } ?: return null
        return Rename(old.first, vocab.props.project)
    }

    // ------------------------------------------------------------------ 4. routine events -> Planner

    /** An event of a routine found in Google Calendar (before the move). [series]: an "Altijd inplannen" series. */
    data class FoundEvent(
        val cal: String,
        val id: String,
        val routine: String,
        val start: Long,
        val end: Long,
        val allDay: Boolean,
        val startDate: String? = null,
        val endDate: String? = null,
        val series: Boolean = false,
    )

    /** The calendars that held routine moments: the calendar of every category, "" included. */
    fun eventCalendars(s: PlannerSettings): Set<String> = oldCategories(s).values.mapNotNull { it.cal }.toSet()

    /**
     * The pages Ingepland to make from the found events: every single moment that ends [today] or
     * later, at its own start and length (a whole-day event on its first day), unless a page
     * Ingepland of [logs] already holds that moment (same routine, day and time). Series need
     * nothing (their times show anyway, "Altijd inplannen"). Existing pages Ingepland stay.
     */
    fun pagesFromEvents(events: List<FoundEvent>, logs: List<RoutineLog>, today: LocalDate, zone: ZoneId): List<RoutineLog> {
        val from = Dates.startOfDay(today, zone)
        val out = mutableListOf<RoutineLog>()
        fun held(l: RoutineLog) = (logs + out).any {
            it.state == "planned" && Routines.pageKey(it.routine) == Routines.pageKey(l.routine) && it.day == l.day && it.time == l.time
        }
        for (e in events.distinctBy { it.cal + "|" + it.id }) {
            if (e.series || e.end <= from) continue
            val page = if (e.allDay) {
                RoutineLog("", Routines.pageKey(e.routine), e.startDate ?: Dates.dayOf(e.start, zone).toString(), null, "planned", 1)
            } else {
                val at = java.time.Instant.ofEpochMilli(e.start).atZone(zone)
                RoutineLog(
                    "", Routines.pageKey(e.routine), at.toLocalDate().toString(), "%02d:%02d".format(at.hour, at.minute), "planned", 1,
                    minutes = ((e.end - e.start) / Dates.MINUTE).toInt().coerceAtLeast(1),
                )
            }
            if (!held(page)) out += page
        }
        return out
    }

    /** Every found event goes (past ones and the series too): calendar and id, each once. */
    fun toDelete(events: List<FoundEvent>): List<Pair<String, String>> = events.map { it.cal to it.id }.distinct()

    // ------------------------------------------------------------------ 5. settings

    /**
     * The settings once the move is done: project colours snapped to the 11 Google event colours,
     * calendar colours to Google's 24, and `v` 2 (the codec then leaves out `routines.cats`,
     * `routineCatOrder` and `notify.routinesMuted`).
     */
    fun finish(s: PlannerSettings): PlannerSettings = s.copy(
        projects = s.projects.map { p -> ColorSnap.snap(p.color, ColorSnap.PROJECT).let { if (it == p.color) p else p.copy(color = it) } },
        cal = s.cal.mapValues { (_, c) -> c.color?.let { ColorSnap.snap(it, ColorSnap.CALENDAR) }?.takeIf { it != c.color }?.let { c.copy(color = it) } ?: c },
        v = VERSION,
    )
}
