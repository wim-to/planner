package to.wim.planner.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import to.wim.planner.data.model.Links

/**
 * Opens the app Expressive Weather (github.com/visiuun/expressive-weather, Wim's choice, 2026-12-26) at
 * the day [ahead] of today, or as it is without one; [url] on a phone without it. The day goes along as
 * that app's own notifications give it (its MainActivity); a version that doesn't know it just opens.
 * The place can't: it shows the one chosen there.
 */
fun Context.openWeather(ahead: Int?, url: String) {
    val app = Intent(Intent.ACTION_MAIN).setClassName("dev.vis.weather", "dev.vis.weather.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (ahead != null) app.putExtra("dev.vis.weather.OPEN", "day:$ahead")
    try {
        startActivity(app)
    } catch (_: ActivityNotFoundException) {
        openWeb(url)
    } catch (_: SecurityException) {
        openWeb(url) // A version that no longer lets other apps open it.
    }
}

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
