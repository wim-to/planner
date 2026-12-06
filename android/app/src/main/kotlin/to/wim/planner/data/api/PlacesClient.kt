package to.wim.planner.data.api

import kotlinx.serialization.json.JsonObject
import to.wim.planner.data.auth.AuthServer
import to.wim.planner.data.model.PlannerJson

/**
 * `https://planner.wim.to/places/…` (worker/src/places.js) with the main Google access token as
 * bearer: Google Maps places for an event's location. Answers the status (0: no answer) and body,
 * never throws, so a missing server or connection only means no suggestions.
 */
class PlacesClient(private val caller: ServiceCaller, private val base: String = AuthServer.URL) {
    suspend fun post(path: String, body: JsonObject): Pair<Int, JsonObject?> = try {
        200 to caller.obj("POST", "$base/places/$path", body)
    } catch (e: ApiException) {
        e.code to runCatching { PlannerJson.parseToJsonElement(e.body) as? JsonObject }.getOrNull()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        // Not signed in, or no answer.
        0 to null
    }
}
