package to.wim.planner.data.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.auth.AuthServer
import to.wim.planner.data.model.CuHook
import to.wim.planner.data.model.TogglHook
import to.wim.planner.data.model.WatchChannel
import to.wim.planner.data.model.WatchTarget
import to.wim.planner.data.model.s
import to.wim.planner.data.repo.DeviceApi
import to.wim.planner.data.repo.HookApi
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

/** ClickUp and Toggl webhooks for [to.wim.planner.data.repo.HookWatcher], with the address from the Planner server. */
class ServiceHookApi(
    private val calendar: CalendarWatchApi,
    private val clickup: ClickUpClient,
    private val toggl: TogglClient,
) : HookApi {
    override suspend fun address(): WatchAddress = calendar.address()

    override suspend fun clickupHooks(acct: String?, team: String): List<CuHook> = clickup.account(acct).webhooks(team)

    override suspend fun clickupCreate(acct: String?, team: String, endpoint: String, location: Pair<String, String>?) =
        clickup.account(acct).createWebhook(team, endpoint, location)

    override suspend fun clickupReactivate(acct: String?, hook: CuHook) = clickup.account(acct).reactivateWebhook(hook)

    override suspend fun clickupDelete(acct: String?, hook: CuHook) = clickup.account(acct).deleteWebhook(hook.id)

    override suspend fun togglHooks(acct: String?, workspace: Long): List<TogglHook> = toggl.account(acct).webhooks(workspace)

    override suspend fun togglCreate(acct: String?, workspace: Long, endpoint: String) = toggl.account(acct).createWebhook(workspace, endpoint)

    override suspend fun togglEnable(acct: String?, workspace: Long, hook: TogglHook) = toggl.account(acct).enableWebhook(workspace, hook)

    override suspend fun togglPing(acct: String?, workspace: Long, hook: TogglHook) = toggl.account(acct).pingWebhook(workspace, hook)

    override suspend fun togglDelete(acct: String?, workspace: Long, hook: TogglHook) = toggl.account(acct).deleteWebhook(workspace, hook)
}
