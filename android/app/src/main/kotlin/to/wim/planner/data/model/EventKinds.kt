package to.wim.planner.data.model

/**
 * What an event is for Planner (docs/planner-spec.md, section 4, "Recognising events"): the one place
 * that decides it on the phone (Windows/web: planning.js eventKind and eventProjectId). In this order:
 * a planned routine moment (`plannerRoutine`), one of Google's status events, a time slot
 * ([Slots.isSlot]), a meeting (it has guests) or an ordinary event.
 */
object EventKinds {
    enum class Kind { ROUTINE, AWAY, FOCUS, LOCATION, SLOT, MEETING, EVENT }

    fun of(e: CalEvent, settings: PlannerSettings): Kind = when {
        e.routineId != null -> Kind.ROUTINE
        e.eventType == StatusEvents.AWAY -> Kind.AWAY
        e.eventType == StatusEvents.FOCUS -> Kind.FOCUS
        e.eventType == StatusEvents.WORK_LOCATION -> Kind.LOCATION
        Slots.isSlot(e, settings) -> Kind.SLOT
        e.guests.isNotEmpty() -> Kind.MEETING
        else -> Kind.EVENT
    }

    /** The Planner project of [e]: a slot's ([Slots.parse], by id first), else the one kept on the event ([EventStyle]). */
    fun projectId(e: CalEvent, settings: PlannerSettings): String? =
        if (Slots.isSlot(e, settings)) Slots.parse(e, settings).projectId else e.projectId
}
