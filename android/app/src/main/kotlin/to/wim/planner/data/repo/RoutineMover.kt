package to.wim.planner.data.repo

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.RoutineMove
import java.time.LocalDate

/**
 * Runs the one-time move of routine categories into projects (docs/redesign/step3.md, section 2)
 * with the rules of [RoutineMove]: on the first device where the settings (`v` below 2), the
 * routines (loaded from Notion) and the calendar list are loaded. Each part checks first whether
 * there is anything left to do; a part that fails leaves `v` as it is, so the next start tries again.
 */
class RoutineMover(
    private val store: RoutineStore,
    private val settings: () -> PlannerSettings,
    private val updateSettings: ((PlannerSettings) -> PlannerSettings) -> Unit,
    /** Whether the calendar list is loaded (the move then knows the calendars). */
    private val calendarsLoaded: () -> Boolean,
    /** The routine moments of before in a calendar, by routine key. */
    private val events: suspend (cal: String, routine: String) -> List<RoutineMove.FoundEvent>,
    private val deleteEvent: suspend (cal: String, id: String) -> Unit,
    private val today: () -> LocalDate,
    private val zone: () -> java.time.ZoneId,
) {
    private val lock = Mutex()

    private val _ask = MutableStateFlow(false)

    /** True while routines without a category wait for the answer which project they join (point 2). */
    val ask: StateFlow<Boolean> = _ask.asStateFlow()

    /** The routines to move, or null while they are not loaded from Notion (nothing is done then). */
    private fun routines() = if (!store.ready()) {
        emptyList()
    } else {
        store.state.value.takeIf { it.loaded && !it.cached && it.error == null }?.list
    }

    /** Runs what is left of the move; true when it finished now (show "Routinecategorieën zijn nu projecten"). */
    suspend fun run(): Boolean = lock.withLock {
        if (!RoutineMove.pending(settings()) || !calendarsLoaded()) return@withLock false
        val list = routines() ?: return@withLock false
        // 1. Categories become projects.
        updateSettings { s -> RoutineMove.projects(s, list).let { if (it === s.projects) s else s.copy(projects = it) } }
        // 2. Routines without a category wait for an answer.
        if (RoutineMove.withoutProject(list).isNotEmpty()) {
            _ask.value = true
            return@withLock false
        }
        _ask.value = false
        try {
            // 3. The column.
            if (list.isNotEmpty()) store.renameCategoryColumn()
            // 4. Routine events become pages Ingepland, then every one of them goes.
            val found = mutableListOf<RoutineMove.FoundEvent>()
            for (cal in RoutineMove.eventCalendars(settings())) for (r in list) {
                if (r.key.isNotEmpty()) found += events(cal, r.key)
            }
            // Single moments from today on become pages Ingepland (unless one holds the moment already); then every event goes.
            for (page in RoutineMove.pagesFromEvents(found, store.state.value.logs, today(), zone())) {
                val r = list.firstOrNull { to.wim.planner.data.model.Routines.pageKey(it.id) == page.routine } ?: continue
                store.plan(r, java.time.LocalDate.parse(page.day), page.time, page.minutes)
            }
            for ((cal, id) in RoutineMove.toDelete(found)) deleteEvent(cal, id)
        } catch (e: Exception) {
            return@withLock false
        }
        // 5. Settings.
        updateSettings { RoutineMove.finish(it) }
        true
    }

    /** The answer to point 2: the routines without a category join the project named [name]; then the move goes on. */
    suspend fun answer(name: String): Boolean {
        val list = routines() ?: return false
        try {
            store.setProject(RoutineMove.withoutProject(list), name)
        } catch (e: Exception) {
            return false
        }
        _ask.value = false
        return run()
    }
}
