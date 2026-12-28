package to.wim.planner.data.api

import kotlinx.serialization.json.jsonObject
import to.wim.planner.data.auth.AuthServer
import to.wim.planner.data.auth.Pkce
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.Attachment
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.a
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.s
import java.io.IOException

/** What came back from the picker: the chosen [files], or [failed]. */
data class DrivePick(val files: List<Attachment> = emptyList(), val failed: Boolean = false)

/**
 * Google's own file picker, for an event's attachments. It runs in the browser like a sign-in
 * ([AuthServer]) and comes back as `planner://auth?service=drive&…`. The server swaps the code and
 * reads the files' names (worker/src/drive.js): this phone never holds a token for Drive.
 * Windows: `pickDriveFiles` in electron/auth.cjs.
 */
class DrivePicker(private val http: HttpTransport, private val baseUrl: String = AuthServer.URL) {
    @Volatile private var verifier: String? = null

    /** The page to open in the browser; an earlier choice still open there no longer counts. */
    fun begin(platform: String): String {
        val pkce = Pkce.create()
        verifier = pkce.verifier
        return AuthServer.startUrl(Service.GOOGLE, platform, pkce.challenge, baseUrl) + "&pick=1"
    }

    /** The answer in the app link; null when nothing was chosen or nothing was asked. */
    suspend fun finish(code: String?, state: String?, picked: String?, error: String?): DrivePick? {
        val mine = verifier ?: return null
        // Any app can open the app link: only the answer that names this choice ends it (as Accounts.completeSignIn).
        if (AuthServer.challengeOf(state) != Pkce.challengeFor(mine)) return null
        verifier = null
        if (error == "access_denied") return null
        if (error != null || code.isNullOrBlank() || state.isNullOrBlank()) return DrivePick(failed = true)
        if (picked.isNullOrBlank()) return null
        return try {
            val body = jsonOf("code" to code, "state" to state, "verifier" to mine, "picked" to picked)
            val r = http.send("POST", "$baseUrl/auth/google/files", mapOf("Content-Type" to "application/json"), body.toString())
            val data = runCatching { PlannerJson.parseToJsonElement(r.body).jsonObject }.getOrNull()
            val files = data.a("files").mapNotNull { f ->
                val o = runCatching { f.jsonObject }.getOrNull()
                o.s("fileUrl")?.let { Attachment(it, o.s("title").orEmpty(), o.s("mimeType")) }
            }
            if (r.code == 200 && files.isNotEmpty()) DrivePick(files) else DrivePick(failed = true)
        } catch (e: IOException) {
            DrivePick(failed = true)
        }
    }
}
