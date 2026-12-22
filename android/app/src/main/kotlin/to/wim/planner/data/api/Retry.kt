package to.wim.planner.data.api

import kotlinx.serialization.json.JsonObject
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.a
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s

/**
 * How long to wait before a refused call is sent once more. Only "too many calls" answers count
 * (429, Notion's 529, Google's 403 for it): the service did nothing with those, so a write can be
 * repeated too. The service's own wait is used (header, or Notion's body) when it is short; Toggl's
 * limit lasts an hour and ClickUp's a minute unless it says otherwise. The same rule as
 * windows/src/lib/retry.js.
 */
object Retry {
    private const val MAX_RETRIES = 2
    private const val MAX_WAIT_S = 8.0
    private val RATE_REASONS = setOf("rateLimitExceeded", "userRateLimitExceeded")

    /** Milliseconds to wait before try [attempt] + 2, or null when the answer stands. */
    fun waitMs(service: Service, r: HttpResponse, attempt: Int): Long? {
        if (service == Service.TOGGL || attempt >= MAX_RETRIES || r.code !in setOf(403, 429, 529)) return null
        val data = runCatching { PlannerJson.parseToJsonElement(r.body) as? JsonObject }.getOrNull()
        if (r.code == 403 && data.o("error").a("errors").none { (it as? JsonObject).s("reason") in RATE_REASONS }) return null
        val seconds = (r.retryAfter ?: data.o("additional_data").s("retry_after"))?.toDoubleOrNull()
        if (seconds != null) return if (seconds in 0.0..MAX_WAIT_S) (seconds * 1000).toLong() else null
        return if (service == Service.CLICKUP) null else (attempt + 1) * 1000L
    }
}
