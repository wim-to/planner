package to.wim.planner.notify

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import kotlinx.coroutines.runBlocking
import to.wim.planner.PlannerApp
import to.wim.planner.data.model.AppLanguage
import to.wim.planner.data.repo.DataStoreSyncState
import to.wim.planner.data.model.SettingsCodec

/**
 * [this] with the app's own language (a synced setting) for text Planner shows outside its
 * screens: notifications and the launcher's shortcuts. The screens (MainActivity) and the widgets
 * (Widgets.InAppLanguage) already use it; without this, a phone in English showed "New task" and
 * "Stop timer" next to a Dutch app.
 */
fun Context.inAppLanguage(): Context {
    val locale = AppLanguage.locale(appLanguage(this), Resources.getSystem().configuration.locales[0])
    if (resources.configuration.locales[0] == locale) return this
    val config = Configuration(resources.configuration).apply { setLocales(LocaleList(locale)) }
    return createConfigurationContext(config)
}

/** The setting as loaded, or (before the app has started, e.g. an alarm) as stored on the phone. */
internal fun appLanguage(ctx: Context): String? {
    val app = ctx.applicationContext as? PlannerApp
    app?.let { a -> runCatching { a.repository.settings.value.lang }.getOrNull()?.let { return it } }
    return runCatching { runBlocking { SettingsCodec.decode(DataStoreSyncState.settings(ctx).load().local).lang } }.getOrNull()
}
