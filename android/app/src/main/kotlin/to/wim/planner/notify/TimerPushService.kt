package to.wim.planner.notify

import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.planner.PlannerApp
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.RemoteTimer
import to.wim.planner.data.model.RemoteTimerEvent
import to.wim.planner.data.repo.DevicePrefs
import to.wim.planner.data.repo.PushTokens
import to.wim.planner.data.repo.RegisteredPushToken
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Push messages from the Planner server (worker/src/push.js): a timer started, changed or stopped
 * on Windows or the website shows, updates or removes the running-timer notification here and
 * refreshes the widgets (RemoteTimer decides). Nothing is written to Notion. A Google calendar, a
 * ClickUp task, a Notion page or a Toggl entry that changed elsewhere makes the app and the widgets
 * load again ([Background.changedElsewhere]).
 */
class TimerPushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val app = application as PlannerApp
        when (message.data["type"]) {
            CALENDAR, TASKS -> return Background.changedElsewhere(app)
            TIME -> return Background.changedElsewhere(app, toggl = true)
        }
        val event = RemoteTimer.parse(message.data) ?: return
        // Runs on Firebase's own background thread, which waits for this to return.
        runBlocking {
            withTimeoutOrNull(8_000) {
                app.ensureStarted()
                if (!app.accounts.isConnected(Service.GOOGLE) || !app.accounts.isConnected(Service.NOTION)) return@withTimeoutOrNull
                if (!app.repository.applyRemoteTimer(event)) return@withTimeoutOrNull
                // A push carries no extra fields: read them, so a stop here or on the watch knows they are filled in.
                if (event is RemoteTimerEvent.Active) app.repository.reloadEntry(event.entryId)
                Background.update(app)
            }
        }
    }

    override fun onNewToken(token: String) {
        val app = application as PlannerApp
        app.appScope.launch { runCatching { app.pushRegistrar.onNewToken(token) } }
    }

    private companion object {
        /** A watched Google calendar changed (worker/src/push.js, /push/calendar). */
        const val CALENDAR = "calendar"
        /** A ClickUp task or a Notion page changed (/push/hook, /push/notion). */
        const val TASKS = "tasks"
        /** A Toggl time entry changed (/push/hook). */
        const val TIME = "time"
    }
}

/** Firebase's push token for this phone. Firebase only makes one once asked (auto-init is off in the manifest). */
class FirebasePushTokens : PushTokens {
    override suspend fun token(): String? = runCatching {
        val messaging = FirebaseMessaging.getInstance()
        messaging.isAutoInitEnabled = true
        suspendCancellableCoroutine { cont ->
            messaging.token.addOnCompleteListener { task -> cont.resume(if (task.isSuccessful) task.result else null) }
        }
    }.getOrNull()

    override suspend fun delete() {
        val messaging = FirebaseMessaging.getInstance()
        messaging.isAutoInitEnabled = false
        suspendCancellableCoroutine { cont ->
            messaging.deleteToken().addOnCompleteListener { task ->
                // A failure is told: without a connection it is tried again later (PushRegistrar).
                if (task.isSuccessful) cont.resume(Unit) else cont.resumeWithException(task.exception ?: java.io.IOException("deleteToken"))
            }
        }
    }
}

/** The push token the server has, in the device-only DataStore (`planner_device`, never backed up). */
class DeviceRegisteredPushToken(private val device: DevicePrefs) : RegisteredPushToken {
    override suspend fun get(): String? = device.get(KEY)

    override suspend fun set(token: String?) = device.set(KEY, token)

    private companion object {
        const val KEY = "push_registered_token"
    }
}
