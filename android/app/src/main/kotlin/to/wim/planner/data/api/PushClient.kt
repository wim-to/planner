package to.wim.planner.data.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.auth.AuthServer
import to.wim.planner.data.model.WatchChannel
import to.wim.planner.data.model.WatchTarget
import to.wim.planner.data.model.s
import to.wim.planner.data.repo.DeviceApi
import to.wim.planner.data.repo.WatchAddress
import to.wim.planner.data.repo.WatchApi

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

/**
 * Google Calendar push channels for [to.wim.planner.data.repo.CalendarWatcher]: the address and
 * token from the Planner server (`/push/watch`), the channels themselves at Google, each with the
 * Google account the calendar belongs to.
 */
class CalendarWatchApi(
    private val caller: ServiceCaller,
    private val google: GoogleCalendarClient,
    private val base: String = AuthServer.URL,
) : WatchApi {
    override suspend fun address(): WatchAddress {
        val r = caller.obj("GET", "$base/push/watch")
        val token = r.s("token")
        val address = r.s("address")
        if (token.isNullOrBlank() || address.isNullOrBlank()) throw ApiException(to.wim.planner.data.auth.Service.GOOGLE, 500, "no watch address")
        return WatchAddress(token, address)
    }

    override suspend fun watch(target: WatchTarget, id: String, at: WatchAddress, expiration: Long): WatchChannel {
        val (resourceId, until) = google.account(target.acct).watch(target.calendarId, id, at.address, at.token, expiration)
        return WatchChannel(target.calendarId, target.acct, id, resourceId, until ?: expiration)
    }

    override suspend fun stop(channel: WatchChannel) {
        val resourceId = channel.resourceId ?: return
        google.account(channel.acct).stopChannel(channel.id, resourceId)
    }
}
