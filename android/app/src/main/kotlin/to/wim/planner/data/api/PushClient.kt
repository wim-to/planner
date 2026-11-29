package to.wim.planner.data.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.auth.AuthServer
import to.wim.planner.data.repo.DeviceApi

/**
 * Registers this phone for timer notifications with the Planner server
 * (`https://planner.wim.to/push/devices`, worker/src/push.js), with the Google access token as
 * bearer, so the server files the phone under the right Google account.
 */
class PushClient(private val caller: ServiceCaller, private val base: String = AuthServer.URL) : DeviceApi {
    override suspend fun register(pushToken: String) {
        caller.call("PUT", "$base/push/devices", body(pushToken))
    }

    override suspend fun unregister(pushToken: String) {
        caller.call("DELETE", "$base/push/devices", body(pushToken))
    }

    companion object {
        fun body(pushToken: String) = JsonObject(mapOf("token" to JsonPrimitive(pushToken)))
    }
}
