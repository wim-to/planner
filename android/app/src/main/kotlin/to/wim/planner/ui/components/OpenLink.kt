package to.wim.planner.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import to.wim.planner.data.model.Links

/**
 * Opens a web address in the phone's browser (or the app that owns the link). Links from Notion,
 * ClickUp or Google that aren't a web address, and a phone without anything to open one, do nothing.
 */
fun Context.openWeb(url: String?) {
    val web = Links.web(url) ?: return
    try {
        startActivity(Intent(Intent.ACTION_VIEW, web.toUri()))
    } catch (_: ActivityNotFoundException) {
        // No browser on this phone.
    }
}
