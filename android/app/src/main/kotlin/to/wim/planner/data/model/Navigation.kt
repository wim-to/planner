package to.wim.planner.data.model

/**
 * The three places of the redesign (docs/redesign/step4-6.md section 2): Vandaag, Plannen and
 * Overzicht, in this order. [id] is what the settings (`home`) and links (`place:<id>`) use.
 */
enum class Place(val id: String) {
    TODAY("today"),
    PLAN("plan"),
    OVERVIEW("overview");

    companion object {
        fun of(id: String?): Place? = entries.firstOrNull { it.id == id }

        /** Weergave › Startscherm (`home`): Vandaag or Plannen; anything else is Vandaag. */
        fun home(settings: PlannerSettings): Place = if (settings.home == PLAN.id) PLAN else TODAY
    }
}

/** A full page over a place, with Back: Overzicht's three "Alle" pages and a project's page. */
sealed interface PlacePage {
    /** Overzicht › Alle taken, Alle routines or Alle registraties. */
    data class All(val kind: Kind) : PlacePage

    /** A project's page ([id]), opened from anywhere. */
    data class ProjectPage(val id: String) : PlacePage

    /** [id] is the link's (`overview:<id>`). */
    enum class Kind(val id: String) { TASKS("tasks"), ROUTINES("routines"), TIME("time") }
}

/**
 * Where a link into the app goes (docs/redesign/step4-6.md section 2; mobile-proposal.md 3.6 item
 * 10): a place, a page over it and the day Plannen opens on.
 */
data class NavTarget(val place: Place, val page: PlacePage? = null, val day: java.time.LocalDate? = null)

object Navigation {
    /**
     * The place, page and day a link opens: `place:today|plan|overview`,
     * `overview:tasks|routines|time`, `project:<id>`, and the old ones: `tab:tasks` (Taken, full) →
     * Overzicht › Alle taken, `tab:time` (Tijd, full) → Overzicht, `tab:routines` → Vandaag,
     * `tab:calendar` → Plannen, `day:<date>` → Plannen on that day. Null for any other link (a task,
     * an event, a routine: those open their panel where the app is).
     */
    fun target(link: String): NavTarget? {
        val kind = link.substringBefore(':')
        val id = link.substringAfter(':', "")
        return when (kind) {
            "place" -> Place.of(id)?.let { NavTarget(it) }
            "overview" -> if (id.isEmpty()) NavTarget(Place.OVERVIEW) else PlacePage.Kind.entries.firstOrNull { it.id == id }?.let { NavTarget(Place.OVERVIEW, PlacePage.All(it)) }
            "project" -> id.takeIf { it.isNotBlank() }?.let { NavTarget(Place.OVERVIEW, PlacePage.ProjectPage(it)) }
            // The old lists (`tab:` here, `main:` on the PC): Taken → Alle taken, Tijd → Overzicht, Routines → Vandaag, Kalender → Plannen.
            "tab", "main" -> when (id) {
                "tasks" -> NavTarget(Place.OVERVIEW, PlacePage.All(PlacePage.Kind.TASKS))
                "time" -> NavTarget(Place.OVERVIEW)
                "routines", "today" -> NavTarget(Place.TODAY)
                "calendar", "plan" -> NavTarget(Place.PLAN)
                else -> null
            }
            "day" -> id.takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) }?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }?.let { NavTarget(Place.PLAN, day = it) }
            else -> null
        }
    }

    /** The kind "+" opens on in a place (the PC's plusKindOf): Vandaag → Taak, Overzicht → Timer (with time tracking), else Afspraak. */
    fun plusKind(place: Place, canTime: Boolean): NewKind = when {
        place == Place.TODAY -> NewKind.TASK
        place == Place.OVERVIEW && canTime -> NewKind.TIMER
        else -> NewKind.EVENT
    }

    /**
     * Search's projects and routines (docs/redesign/step4-6.md section 2), shown after the tasks and
     * events: projects whose name holds every word of [query], in project order; routines whose name,
     * or their project's name, holds every word, by name. Paused routines too.
     */
    fun search(query: String, projects: List<Project>, routines: List<Routine>, limit: Int = 20): Pair<List<Project>, List<Routine>> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList<Project>() to emptyList()
        fun hit(text: String) = text.lowercase().let { t -> words.all { it in t } }
        val ps = projects.filter { hit(it.name) }.take(limit)
        val rs = routines.filter { r -> hit(r.name) || hit(r.name + " " + (Routines.projectOf(r, projects)?.name ?: r.project)) }
            .sortedBy { it.name.lowercase() }.take(limit)
        return ps to rs
    }

    /** Whether the running timer shows as the bar above the navigation: on Plannen and Overzicht (on Vandaag it is in the Nu card). */
    fun timerBar(place: Place, page: PlacePage?): Boolean = page != null || place != Place.TODAY
}
