package to.wim.planner.data.repo

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import to.wim.planner.data.api.ApiException
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.model.ClickUpHookTarget
import to.wim.planner.data.model.CuHook
import to.wim.planner.data.model.HookTarget
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.ServiceHooks
import to.wim.planner.data.model.TogglHook
import to.wim.planner.data.model.TogglHookTarget

/** The ClickUp and Toggl webhook calls, each with the account the source is read with. */
interface HookApi {
    /** The Planner server's address and token (`/push/watch`, the same as the calendar channels). */
    suspend fun address(): WatchAddress

    suspend fun clickupHooks(acct: String?, team: String): List<CuHook>

    suspend fun clickupCreate(acct: String?, team: String, endpoint: String, location: Pair<String, String>?)

    suspend fun clickupReactivate(acct: String?, hook: CuHook)

    suspend fun clickupDelete(acct: String?, hook: CuHook)

    suspend fun togglHooks(acct: String?, workspace: Long): List<TogglHook>

    suspend fun togglCreate(acct: String?, workspace: Long, endpoint: String)

    suspend fun togglEnable(acct: String?, workspace: Long, hook: TogglHook)

    suspend fun togglPing(acct: String?, workspace: Long, hook: TogglHook)

    suspend fun togglDelete(acct: String?, workspace: Long, hook: TogglHook)
}

/** One ClickUp workspace or Toggl workspace that has (or had) our hooks, with its account. */
@Serializable
data class HookPlace(val service: String, val acct: String? = null, val id: String)

/** Device-only: what was checked last, when, and where hooks were made. */
@Serializable
data class HookState(
    val signature: String? = null,
    val checkedAt: Long = 0,
    val at: WatchAddress? = null,
    val places: List<HookPlace> = emptyList(),
)

interface HookStore {
    suspend fun load(): HookState

    suspend fun save(state: HookState)
}

/**
 * Keeps a webhook at ClickUp and Toggl on every source the projects read, so a task or a time
 * entry changed there reaches the phone within moments ([ServiceHooks] decides what to change).
 * Runs with the periodic refresh but checks only twice a day, or at once when the sources change.
 * A place that is no longer used loses its hooks. Anything that fails is tried again later.
 */
class HookWatcher(private val api: HookApi, private val store: HookStore, private val clock: () -> Long = System::currentTimeMillis) {
    private val mutex = Mutex()

    suspend fun ensure(targets: List<HookTarget>) = mutex.withLock {
        val state = store.load()
        val now = clock()
        val sig = ServiceHooks.signature(targets, state.at?.token.orEmpty())
        if (sig == state.signature && now - state.checkedAt < ServiceHooks.CHECK_MS) return@withLock
        val at = state.at ?: try {
            api.address()
        } catch (_: ApiException) {
            return@withLock
        }
        val clickup = targets.filterIsInstance<ClickUpHookTarget>().groupBy { HookPlace(ServiceHooks.CLICKUP, it.acct, it.team) }
        val toggl = targets.filterIsInstance<TogglHookTarget>().associateBy { HookPlace(ServiceHooks.TOGGL, it.acct, it.workspaceId.toString()) }
        val wanted = clickup.keys + toggl.keys
        var offline = false
        val kept = mutableListOf<HookPlace>()
        for (place in (wanted + state.places).distinct()) {
            val ok = try {
                when (place.service) {
                    ServiceHooks.CLICKUP -> clickup(place, clickup[place].orEmpty(), ServiceHooks.endpoint(at.address, at.token, ServiceHooks.CLICKUP))
                    ServiceHooks.TOGGL -> toggl(place, place in toggl, ServiceHooks.endpoint(at.address, at.token, ServiceHooks.TOGGL))
                }
                true
            } catch (e: ApiException) {
                if (e.code == 0) offline = true
                false
            }
            // A place no longer used stays on the list until its hooks are gone.
            if (place in wanted || !ok) kept += place
        }
        // Without a network nothing was checked: the next refresh tries again.
        if (offline) {
            store.save(state.copy(at = at, places = kept))
            return@withLock
        }
        store.save(HookState(ServiceHooks.signature(targets, at.token), now, at, kept))
    }

    /**
     * Takes our hooks away while the sign-ins still work: of one account ([service], [acct]) that is
     * about to be disconnected, or of all of them before the account's data is deleted. What doesn't
     * go now stays on the list and is tried again by [ensure].
     */
    suspend fun forget(service: String? = null, acct: String? = null) = mutex.withLock {
        val state = store.load()
        val at = state.at ?: return@withLock
        val kept = state.places.filterNot { place ->
            if (service != null && (place.service != service || (place.acct ?: Accounts.FIRST) != (acct ?: Accounts.FIRST))) return@filterNot false
            try {
                when (place.service) {
                    ServiceHooks.CLICKUP -> clickup(place, emptyList(), ServiceHooks.endpoint(at.address, at.token, ServiceHooks.CLICKUP))
                    ServiceHooks.TOGGL -> toggl(place, false, ServiceHooks.endpoint(at.address, at.token, ServiceHooks.TOGGL))
                }
                true
            } catch (_: ApiException) {
                false
            }
        }
        store.save(state.copy(signature = null, places = kept))
    }

    private suspend fun clickup(place: HookPlace, wanted: List<ClickUpHookTarget>, endpoint: String) {
        val plan = ServiceHooks.clickupPlan(wanted, api.clickupHooks(place.acct, place.id), endpoint)
        plan.create.forEach { api.clickupCreate(place.acct, place.id, endpoint, ServiceHooks.location(it)) }
        plan.reactivate.forEach { api.clickupReactivate(place.acct, it) }
        plan.delete.forEach { api.clickupDelete(place.acct, it) }
    }

    private suspend fun toggl(place: HookPlace, wanted: Boolean, endpoint: String) {
        val ws = place.id.toLongOrNull() ?: return
        val have = api.togglHooks(place.acct, ws)
        if (!wanted) {
            have.filter { it.url == endpoint }.forEach { api.togglDelete(place.acct, ws, it) }
            return
        }
        val plan = ServiceHooks.togglPlan(have, endpoint)
        if (plan.create) api.togglCreate(place.acct, ws, endpoint)
        plan.enable?.let { api.togglEnable(place.acct, ws, it) }
        plan.validate?.let { api.togglPing(place.acct, ws, it) }
        plan.delete.forEach { api.togglDelete(place.acct, ws, it) }
    }
}

/** [HookStore] in the device-only DataStore. */
class DeviceHookStore(private val device: DevicePrefs) : HookStore {
    override suspend fun load(): HookState =
        device.get(DeviceKeys.SERVICE_HOOKS)?.let { runCatching { PlannerJson.decodeFromString(HookState.serializer(), it) }.getOrNull() } ?: HookState()

    override suspend fun save(state: HookState) = device.set(DeviceKeys.SERVICE_HOOKS, PlannerJson.encodeToString(HookState.serializer(), state))
}
