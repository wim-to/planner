package to.wim.planner.data.model

import java.net.URLEncoder
import java.security.MessageDigest

/** A place whose changes the phone wants to hear about: a ClickUp source or a Toggl workspace. */
sealed interface HookTarget {
    val acct: String?
}

/** A ClickUp source: the workspace (team) and, below it, the space, folder or list it reads. */
data class ClickUpHookTarget(override val acct: String?, val team: String, val level: String, val id: String) : HookTarget

/** A Toggl workspace that a project's time comes from. */
data class TogglHookTarget(override val acct: String?, val workspaceId: Long) : HookTarget

/** A webhook as ClickUp lists it (only the ones its user made can be seen). */
data class CuHook(
    val id: String,
    val endpoint: String,
    val spaceId: String? = null,
    val folderId: String? = null,
    val listId: String? = null,
    val active: Boolean = true,
)

/** A Toggl webhook subscription. */
data class TogglHook(val id: Long, val url: String, val enabled: Boolean, val validated: Boolean)

/** What to change in one ClickUp workspace: hooks to make, to switch on again (ClickUp stops one after failures) and to remove. */
data class CuHookPlan(val create: List<ClickUpHookTarget>, val reactivate: List<CuHook>, val delete: List<CuHook>)

/** What to change in one Toggl workspace. */
data class TogglHookPlan(val create: Boolean, val enable: TogglHook?, val validate: TogglHook?, val delete: List<TogglHook>)

/**
 * Webhooks at ClickUp and Toggl that send their changes to the Planner server, which passes them
 * on to the phones as a push message (worker/src/push.js, /push/hook). The hook's address carries
 * the same signed token as the calendar channels, so the server knows whose phones to tell and the
 * phone can tell its own hooks apart. Every phone of the account checks them about twice a day.
 */
object ServiceHooks {
    const val CHECK_MS = 12 * 60 * Dates.MINUTE
    const val CLICKUP = "clickup"
    const val TOGGL = "toggl"
    val CLICKUP_EVENTS = listOf(
        "taskCreated", "taskUpdated", "taskDeleted", "taskMoved", "taskStatusUpdated",
        "taskAssigneeUpdated", "taskDueDateUpdated", "taskPriorityUpdated", "taskTagUpdated",
    )
    /** Toggl's free plan allows one hook per workspace with at most 3 events. */
    val TOGGL_EVENTS = listOf("created", "updated", "deleted")
    const val TOGGL_DESCRIPTION = "Planner"

    /**
     * The ClickUp sources and Toggl workspaces of every project. A source chosen on the PC or the
     * website doesn't say its workspace: [onlyTeam] gives the one its account has. In an account with
     * several it isn't watched; its changes come with the next load.
     */
    fun targets(settings: PlannerSettings, onlyTeam: (acct: String?) -> String? = { null }): List<HookTarget> {
        val out = LinkedHashSet<HookTarget>()
        for (p in settings.projects) {
            for (s in p.sources) {
                if (s !is ClickUpSource) continue
                val team = if (s.level == "workspace") s.id else s.team ?: onlyTeam(s.acct) ?: continue
                out += ClickUpHookTarget(s.acct, team, s.level, s.id)
            }
            p.toggl?.let { out += TogglHookTarget(it.acct, it.workspaceId) }
        }
        return out.toList()
    }

    /** The ClickUp accounts with a source that doesn't say its workspace. */
    fun withoutTeam(settings: PlannerSettings): Set<String?> =
        settings.projects.flatMap { it.sources }.filterIsInstance<ClickUpSource>().filter { it.level != "workspace" && it.team == null }.mapTo(LinkedHashSet()) { it.acct }

    /** The address a hook of [service] sends to, from the calendar channels' address (`…/push/calendar`). */
    fun endpoint(calendarAddress: String, token: String, service: String): String =
        calendarAddress.substringBeforeLast('/') + "/hook?s=$service&t=" + URLEncoder.encode(token, "UTF-8")

    /** ClickUp's location field for a source; none for a whole workspace. */
    fun location(t: ClickUpHookTarget): Pair<String, String>? = when (t.level) {
        "space" -> "space_id" to t.id
        "folder" -> "folder_id" to t.id
        "list" -> "list_id" to t.id
        else -> null
    }

    private fun matches(h: CuHook, t: ClickUpHookTarget): Boolean = when (t.level) {
        "space" -> h.spaceId == t.id && h.folderId == null && h.listId == null
        "folder" -> h.folderId == t.id && h.listId == null
        "list" -> h.listId == t.id
        else -> h.spaceId == null && h.folderId == null && h.listId == null
    }

    /** One ClickUp workspace: [wanted] its sources, [have] the hooks listed there, [endpoint] ours. */
    fun clickupPlan(wanted: List<ClickUpHookTarget>, have: List<CuHook>, endpoint: String): CuHookPlan {
        val mine = have.filter { it.endpoint == endpoint }
        val create = mutableListOf<ClickUpHookTarget>()
        val reactivate = mutableListOf<CuHook>()
        val keep = HashSet<String>()
        // A source inside a watched workspace or space still gets its own: ClickUp's location is exact.
        for (t in wanted.distinct()) {
            val found = mine.filter { matches(it, t) }
            val first = found.firstOrNull()
            if (first == null) create += t else {
                keep += first.id
                if (!first.active) reactivate += first
            }
        }
        return CuHookPlan(create, reactivate, mine.filter { it.id !in keep })
    }

    /** One Toggl workspace: our hook made, switched on and validated; doubles removed. */
    fun togglPlan(have: List<TogglHook>, endpoint: String): TogglHookPlan {
        val mine = have.filter { it.url == endpoint }
        val first = mine.firstOrNull() ?: return TogglHookPlan(create = true, enable = null, validate = null, delete = emptyList())
        return TogglHookPlan(false, first.takeIf { !it.enabled }, first.takeIf { !it.validated }, mine.drop(1))
    }

    /** Changes when the targets or the address change, so the phone checks again at once. */
    fun signature(targets: List<HookTarget>, token: String): String {
        val text = token + "\n" + targets.joinToString("\n") { it.toString() }
        return MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
    }
}
