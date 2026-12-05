package to.wim.planner.data.repo

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import to.wim.planner.data.api.ApiException
import to.wim.planner.data.model.CalendarWatch
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.WatchChannel
import to.wim.planner.data.model.WatchTarget

/** Where Google sends its notes (the Planner server) and the token that names this Google account there. */
@Serializable
data class WatchAddress(val token: String, val address: String)

/** The Planner server's /push/watch and Google's events.watch and channels.stop. */
interface WatchApi {
    suspend fun address(): WatchAddress

    /** Starts a channel; Google's answer (resource id and expiration) in a [WatchChannel]. */
    suspend fun watch(target: WatchTarget, id: String, at: WatchAddress, expiration: Long): WatchChannel

    suspend fun stop(channel: WatchChannel)
}

/** The channels and the address, device-only (never backed up; gone with the account, [DeviceKeys]). */
@Serializable
data class WatchState(val at: WatchAddress? = null, val channels: List<WatchChannel> = emptyList())

interface WatchStore {
    suspend fun load(): WatchState

    suspend fun save(state: WatchState)
}

/**
 * Keeps a Google Calendar push channel on every calendar the app shows, so a change made anywhere
 * (Google Calendar on the web, another phone, an invitation) reaches this phone within moments
 * instead of at the next periodic refresh. [CalendarWatch] decides; this does the calls. Anything
 * that fails is tried again on a later run.
 */
class CalendarWatcher(private val api: WatchApi, private val store: WatchStore, private val clock: () -> Long = System::currentTimeMillis) {
    private val mutex = Mutex()

    suspend fun ensure(targets: List<WatchTarget>) = mutex.withLock {
        var state = store.load()
        val now = clock()
        val plan = CalendarWatch.plan(targets, state.channels, now)
        if (plan.create.isEmpty() && plan.stop.isEmpty() && plan.keep.size == state.channels.size) return@withLock
        val at = state.at ?: runCatching { api.address() }.getOrNull()?.also { state = state.copy(at = it) }
        val channels = plan.keep.toMutableList()
        if (at != null) {
            for (t in plan.create) {
                val id = CalendarWatch.channelId(at.token, t, now)
                val made = try {
                    api.watch(t, id, at, now + CalendarWatch.TTL_MS)
                } catch (e: ApiException) {
                    // No network: simply next time. Refused (a calendar that can't be watched, or
                    // another phone made today's channel): wait a while before asking again.
                    if (e.code == 0) null else WatchChannel(t.calendarId, t.acct, id, null, now + CalendarWatch.RETRY_MS)
                }
                if (made == null) continue
                if (made.resourceId != null) {
                    // The channel it replaces ends now, so Google doesn't send everything twice.
                    channels.filter { it.target == t && it.resourceId != null }.forEach { runCatching { api.stop(it) } }
                    channels.removeAll { it.target == t }
                }
                channels += made
            }
        }
        plan.stop.forEach { runCatching { api.stop(it) } }
        state = state.copy(channels = channels)
        store.save(state)
    }
}

/** [WatchStore] in the device-only DataStore. */
class DeviceWatchStore(private val device: DevicePrefs) : WatchStore {
    override suspend fun load(): WatchState =
        device.get(DeviceKeys.CALENDAR_WATCH)?.let { runCatching { PlannerJson.decodeFromString(WatchState.serializer(), it) }.getOrNull() } ?: WatchState()

    override suspend fun save(state: WatchState) = device.set(DeviceKeys.CALENDAR_WATCH, PlannerJson.encodeToString(WatchState.serializer(), state))
}
