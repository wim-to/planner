package to.wim.planner.data.model

import java.time.Instant

/**
 * A timer change pushed from another device (the Windows app or the website, through the Planner
 * server's /push/timer, worker/src/push.js). Read from the push message's data.
 */
sealed interface RemoteTimerEvent {
    data class Active(
        val entryId: String,
        val previousEntryId: String?,
        val projectId: String,
        val start: Long,
        val description: String,
        val taskIds: List<String>,
        val opdrachtIds: List<String>,
    ) : RemoteTimerEvent

    data class Stopped(val entryId: String) : RemoteTimerEvent
}

/** Plain rules for timer pushes (unit tested): reading the message and what it changes here. */
object RemoteTimer {
    private fun idOf(value: String?): String? = value?.takeIf { it.isNotBlank() }?.let { Slots.notionId(it) ?: it }

    private fun idsOf(value: String?): List<String> =
        value.orEmpty().split(',').mapNotNull { idOf(it.trim()) }

    /** The event in a push message's data, or null when it isn't a timer message. */
    fun parse(data: Map<String, String>): RemoteTimerEvent? {
        if (data["type"] != "timer") return null
        val entryId = idOf(data["entryId"]) ?: return null
        return when (data["event"]) {
            "stopped" -> RemoteTimerEvent.Stopped(entryId)
            "active" -> {
                val projectId = data["projectId"]?.takeIf { it.isNotBlank() } ?: return null
                val start = runCatching { Instant.parse(data["start"]).toEpochMilli() }.getOrNull() ?: return null
                RemoteTimerEvent.Active(
                    entryId = entryId,
                    previousEntryId = idOf(data["previousEntryId"]),
                    projectId = projectId,
                    start = start,
                    description = data["description"].orEmpty(),
                    taskIds = idsOf(data["taskIds"]),
                    opdrachtIds = idsOf(data["opdrachtIds"]),
                )
            }
            else -> null
        }
    }

    /**
     * The time entries after [event], or null when it changes nothing here. The phone follows the
     * other device's timer while it has no running timer of its own, or while it shows that one
     * (or the one the other device switched away from): a timer started here is never replaced.
     * A stop only ends the entry it names. [hasProject] says whether the project is set up for
     * time tracking here. Nothing is written to Notion; the next refresh reads the real entries.
     */
    fun apply(entries: List<TimeEntry>, event: RemoteTimerEvent, hasProject: (String) -> Boolean, now: Long, preferredId: String? = null): List<TimeEntry>? {
        val local = TimeTracking.current(entries, preferredId)
        return when (event) {
            is RemoteTimerEvent.Stopped -> {
                if (entries.none { it.id == event.entryId && it.running }) return null
                entries.map { if (it.id == event.entryId) stopped(it, now) else it }
            }
            is RemoteTimerEvent.Active -> {
                if (!hasProject(event.projectId)) return null
                val follows = local == null || local.id == event.entryId || local.id == event.previousEntryId
                if (!follows) return null
                val existing = entries.firstOrNull { it.id == event.entryId }
                val entry = TimeEntry(
                    id = event.entryId,
                    projectId = event.projectId,
                    description = event.description,
                    start = event.start,
                    end = null,
                    running = true,
                    taskIds = event.taskIds,
                    opdrachtIds = event.opdrachtIds,
                    url = existing?.url,
                    // The push carries no extra fields: the ones read from Notion stay.
                    extraValues = existing?.extraValues.orEmpty(),
                )
                if (existing == entry) return null
                entries.filter { it.id != event.entryId }
                    .map { if (it.running && it.id == event.previousEntryId) stopped(it, now) else it } + entry
            }
        }
    }

    private fun stopped(e: TimeEntry, now: Long) = e.copy(running = false, end = maxOf(e.start, now))
}
