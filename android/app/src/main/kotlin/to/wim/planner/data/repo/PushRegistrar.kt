package to.wim.planner.data.repo

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** This phone's push address (Firebase Cloud Messaging registration token). */
interface PushTokens {
    /** The current token, created when needed; null when Firebase can't give one (no Play services). */
    suspend fun token(): String?

    /** Forgets the token, so Firebase has no address for this phone until asked again. */
    suspend fun delete()
}

/** The Planner server's /push/devices (worker/src/push.js), signed with the Google sign-in. */
interface DeviceApi {
    suspend fun register(pushToken: String)

    suspend fun unregister(pushToken: String)
}

/** Which push token the server has for this phone (device-only, never backed up). */
interface RegisteredPushToken {
    suspend fun get(): String?

    suspend fun set(token: String?)
}

/**
 * Keeps the Planner server's list of this Google account's phones in line with this phone:
 * registered while signed in with Google (which is what settings sync needs; then timers started
 * on Windows or the website show their notification here), removed before signing out of Google.
 * Failures are left for the next app start.
 */
class PushRegistrar(
    private val wanted: suspend () -> Boolean,
    private val tokens: PushTokens,
    private val api: DeviceApi,
    private val registered: RegisteredPushToken,
) {
    private val mutex = Mutex()

    /** Registers or removes this phone, whichever the current sign-in calls for. */
    suspend fun update() = mutex.withLock {
        if (wanted()) {
            val token = tokens.token() ?: return@withLock
            api.register(token)
            registered.set(token)
        } else {
            removeLocked()
        }
    }

    /** Firebase gave this phone a new address. */
    suspend fun onNewToken(token: String) = mutex.withLock {
        if (!wanted()) return@withLock
        api.register(token)
        registered.set(token)
    }

    /** Before signing out of Google, while its token still works. */
    suspend fun remove() = mutex.withLock { removeLocked() }

    private suspend fun removeLocked() {
        val token = registered.get() ?: return
        // The server also forgets addresses Firebase reports gone, so one of the two is enough. Neither
        // (no connection): it is tried again at the next start, and before another account signs in.
        val told = runCatching { api.unregister(token) }.isSuccess
        val gone = runCatching { tokens.delete() }.isSuccess
        if (told || gone) registered.set(null)
    }
}
