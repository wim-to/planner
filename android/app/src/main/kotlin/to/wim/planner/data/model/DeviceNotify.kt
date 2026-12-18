package to.wim.planner.data.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Notifications per device (Wim, 2026-12-18): which notifications come is kept on the phone (the
 * DataStore `planner_device`, never synced; the watch gets the phone's list, so it follows the
 * phone). When and how they come (Vooraf, Hele dag, the birthday times, the long-running timer's
 * hours) stays in the synced [NotifySettings]. A phone without its own choice yet starts from the
 * synced switches ([seed]). Windows: lib/deviceNotify.js, the same JSON.
 */
data class DeviceNotify(
    val events: Boolean = true,
    val birthdays: Boolean = true,
    val tasks: Boolean = true,
    val taskPlanning: Boolean = true,
    val taskDeadline: Boolean = true,
    val routines: Boolean = true,
    val routineSupply: Boolean = true,
    val longRunning: Boolean = true,
    val offCals: List<String> = emptyList(),
    val offProjects: List<String> = emptyList(),
    /** Task source keys ([TaskSource.key]). */
    val offSources: List<String> = emptyList(),
    /** Routine category names ("" = none). */
    val offCats: List<String> = emptyList(),
) {
    enum class Kind { CAL, PROJECT, SOURCE, CAT }

    private fun list(kind: Kind) = when (kind) {
        Kind.CAL -> offCals
        Kind.PROJECT -> offProjects
        Kind.SOURCE -> offSources
        Kind.CAT -> offCats
    }

    /** Whether one list switch is on. */
    fun on(kind: Kind, id: String): Boolean = id !in list(kind)

    /** This choice with one list switch set. */
    fun with(kind: Kind, id: String, on: Boolean): DeviceNotify {
        val next = (list(kind) - id).let { if (on) it else it + id }
        return when (kind) {
            Kind.CAL -> copy(offCals = next)
            Kind.PROJECT -> copy(offProjects = next)
            Kind.SOURCE -> copy(offSources = next)
            Kind.CAT -> copy(offCats = next)
        }
    }

    /** The synced times with this device's switches; Afspraken covers the birthdays, Taken both its kinds. */
    fun effective(n: NotifySettings): NotifySettings = n.copy(
        events = events,
        birthdays = events && birthdays,
        taskPlanning = tasks && taskPlanning,
        taskDeadline = tasks && taskDeadline,
        routines = routines,
        routineSupply = routineSupply,
        routinesMuted = offCats,
        longRunningHours = if (longRunning) n.longRunningHours.takeIf { it > 0 } ?: 8 else 0,
    )

    /** [settings] as the reminders on this phone are built from: its own switches in place of the synced ones. */
    fun applyTo(settings: PlannerSettings): PlannerSettings = settings.copy(
        notify = effective(settings.notify),
        cal = settings.cal.mapValues { (id, p) -> p.copy(notify = on(Kind.CAL, id)) } +
            offCals.filter { it !in settings.cal }.associateWith { CalendarPref(notify = false) },
        projects = settings.projects.map { p ->
            p.copy(notify = on(Kind.PROJECT, p.id), sources = p.sources.map { s -> NotifySources.with(s, on(Kind.SOURCE, s.key)) })
        },
    )

    fun encode(): String = JsonObject(
        mapOf(
            "events" to JsonPrimitive(events), "birthdays" to JsonPrimitive(birthdays), "tasks" to JsonPrimitive(tasks),
            "taskPlanning" to JsonPrimitive(taskPlanning), "taskDeadline" to JsonPrimitive(taskDeadline),
            "routines" to JsonPrimitive(routines), "routineSupply" to JsonPrimitive(routineSupply), "longRunning" to JsonPrimitive(longRunning),
            "offCals" to JsonArray(offCals.map(::JsonPrimitive)), "offProjects" to JsonArray(offProjects.map(::JsonPrimitive)),
            "offSources" to JsonArray(offSources.map(::JsonPrimitive)), "offCats" to JsonArray(offCats.map(::JsonPrimitive)),
        ),
    ).toString()

    companion object {
        /** A saved choice; everything on until switched off, lists without doubles. Null when there is none (or it can't be read). */
        fun decode(text: String?): DeviceNotify? {
            val o = text?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() } ?: return null
            fun b(k: String) = (o[k] as? JsonPrimitive)?.booleanOrNull != false
            fun l(k: String) = (o[k] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.distinct()
            return DeviceNotify(
                b("events"), b("birthdays"), b("tasks"), b("taskPlanning"), b("taskDeadline"), b("routines"), b("routineSupply"), b("longRunning"),
                l("offCals"), l("offProjects"), l("offSources"), l("offCats"),
            )
        }

        /** What a phone without its own choice starts from: the synced switches (spec section 3). */
        fun seed(settings: PlannerSettings): DeviceNotify {
            val n = settings.notify
            return DeviceNotify(
                events = n.events, birthdays = n.birthdays, tasks = true, taskPlanning = n.taskPlanning, taskDeadline = n.taskDeadline,
                routines = n.routines, routineSupply = n.routineSupply, longRunning = n.longRunningHours > 0,
                offCals = settings.cal.filterValues { !it.notify }.keys.toList(),
                offProjects = settings.projects.filter { !it.notify }.map { it.id },
                offSources = settings.projects.flatMap { p -> p.sources.filter { !NotifySources.on(it) }.map { it.key } },
                offCats = n.routinesMuted,
            )
        }

        /** This phone's choice: its own once saved ([saved]), else the synced switches. */
        fun of(saved: String?, settings: PlannerSettings): DeviceNotify = decode(saved) ?: seed(settings)
    }
}
