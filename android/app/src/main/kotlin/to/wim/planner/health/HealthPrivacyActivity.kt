package to.wim.planner.health

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/** Health Connect's link to why Planner reads health data: opens the privacy page and closes. */
class HealthPrivacyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL)))
        } catch (_: ActivityNotFoundException) {
            // No browser: nothing to show.
        }
        finish()
    }

    private companion object {
        const val PRIVACY_URL = "https://planner.wim.to/privacy.html"
    }
}
