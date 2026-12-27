package to.wim.planner.ui.components

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import to.wim.planner.data.model.Links

private val WEATHER_APP = ComponentName("dev.vis.weather", "dev.vis.weather.MainActivity")

/** Whether Expressive Weather is on this phone and can be opened (a `<queries>` entry in the manifest, no permission). */
fun Context.hasWeatherApp(): Boolean = try {
    packageManager.getActivityInfo(WEATHER_APP, 0).exported
} catch (_: PackageManager.NameNotFoundException) {
    false
}

/**
 * Opens the app Expressive Weather (github.com/visiuun/expressive-weather, Wim's choice, 2026-12-26) with
 * [link] (Weather.appLink: the place and the day). A version without that link (up to 1.10.0) opens at the
 * day [ahead] of today, given as its own notifications do, with the place chosen there. [url] on a phone
 * without the app.
 */
fun Context.openWeather(link: String, ahead: Int?, url: String) {
    val withPlace = Intent(Intent.ACTION_VIEW, link.toUri()).setPackage(WEATHER_APP.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val dayOnly = Intent(Intent.ACTION_MAIN).setComponent(WEATHER_APP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (ahead != null) dayOnly.putExtra("dev.vis.weather.OPEN", "day:$ahead")
    if (!tryStart(withPlace) && !tryStart(dayOnly)) openWeb(url)
}

/** Starts [intent]; false when nothing on the phone takes it, or it isn't open to other apps. */
private fun Context.tryStart(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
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
