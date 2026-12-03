package to.wim.planner.data.repo

import to.wim.planner.data.api.HttpTransport
import to.wim.planner.data.auth.TokenStore
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TimeEntry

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
class DemoServer(val data: PlannerData, val loadMs: Long = 600) {
    /** The events, tasks and time entries a load of [from, to) gets. */
    fun load(from: Long, to: Long): Triple<List<CalEvent>, List<Task>, List<TimeEntry>> = Triple(
        data.events.filter { it.end > from && it.start < to },
        data.tasks,
        data.entries.filter { it.running || it.start in from until to },
    )

    /** The events of the coming days ([from, to)), for the widgets. */
    fun ahead(from: Long, to: Long): List<CalEvent> = data.events.filter { it.end > from && it.start < to }
}
