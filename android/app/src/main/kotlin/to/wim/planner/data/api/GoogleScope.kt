package to.wim.planner.data.api

/**
 * Google answers 403 when the sign-in was made before a feature's scope existed (Google Tasks, ...).
 * The fix is signing in to Google again, so these answers get their own message.
 */
object GoogleScope {
    fun isScopeError(httpCode: Int, body: String?): Boolean {
        if (httpCode != 403 || body == null) return false
        val text = body.lowercase()
        return "access_token_scope_insufficient" in text || "insufficient authentication scopes" in text
    }

    fun isScopeError(e: Throwable): Boolean = e is ApiException && isScopeError(e.code, e.body)
}
