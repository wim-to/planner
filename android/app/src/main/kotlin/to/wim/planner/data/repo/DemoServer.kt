package to.wim.planner.data.repo

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.api.HttpTransport
import to.wim.planner.data.api.NotionSchema
import to.wim.planner.data.auth.TokenStore
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Person
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskProps
import to.wim.planner.data.model.TimeEntry
import java.time.ZoneId

/**
 * Demo mode for the emulator tests (docs/testing.md, "Emulator tests"). Only a debug build can
 * make one (src/debug/kotlin/to/wim/planner/demo/DemoSetup.kt; the release build's DemoSetup
 * always answers null), and only when a file exists that `adb shell run-as` alone can create.
 *
 * The app then never reaches the network: [http] refuses every call as "no connection", [tokens]
 * holds made-up sign-ins for every service, the synced documents stay on the phone ([docs]) and
 * the repository loads from [server] instead of Google, Notion and ClickUp.
 */
class DemoMode(
    val http: HttpTransport,
    val tokens: TokenStore,
    val docs: (String) -> DocApi,
    val server: DemoServer,
)

/**
 * What the "server" holds in demo mode. A load takes [loadMs], as a real one takes a moment, and
 * returns only what lies in the window asked for, so loading while scrolling is tested too.
 */
class DemoServer(
    val data: PlannerData,
    val loadMs: Long = 600,
    /** No network (demo option `network=off`): every load fails as offline, so the app shows what it kept. */
    val offline: Boolean = false,
    /** The demo's routines and their log (Settings › Routines points at its two databases). */
    val routines: MemoryRoutines? = null,
) {
    /** The events, tasks and time entries a load of [from, to) gets. */
    fun load(from: Long, to: Long): Triple<List<CalEvent>, List<Task>, List<TimeEntry>> = Triple(
        events().filter { it.end > from && it.start < to },
        data.tasks,
        data.entries.filter { it.running || it.start in from until to },
    )

    /** The events of the coming days ([from, to)), for the widgets. */
    fun ahead(from: Long, to: Long): List<CalEvent> = events().filter { it.end > from && it.start < to }

    /** The events as Google gives them: all-day events at midnight in the phone's zone of now ([PlannerData.zone]: the seed's zone). */
    private fun events(): List<CalEvent> = PlannerRepository.placedIn(data, ZoneId.systemDefault()).events

    /** The people tasks can be assigned to (Notion users, ClickUp list members). */
    fun people(): List<Person> = data.tasks.flatMap { it.people }.distinct()

    /** A Notion task's page as Notion would answer it: the properties of [schema] it has a value for. */
    fun page(task: Task, schema: NotionSchema): JsonObject {
        val props = schema.props.mapNotNull { p ->
            val value: Any? = when {
                p.type == "status" || p.name == schema.statusProp -> task.status
                p.type == "date" && p.name == task.deadlineProp -> task.deadline
                p.type == "date" && p.name == task.planProp -> task.ps
                p.type == "people" -> task.people.map { it.id }
                else -> null
            }
            value?.let { p.name to TaskProps.encode(p.type, it) }
        }.toMap()
        return JsonObject(mapOf("id" to JsonPrimitive(task.id), "properties" to JsonObject(props)))
    }
}
