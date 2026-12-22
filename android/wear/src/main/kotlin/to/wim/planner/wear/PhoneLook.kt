package to.wim.planner.wear

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import android.view.ContextThemeWrapper
import java.time.ZoneId
import java.util.Locale
import to.wim.planner.watch.WatchSnapshot

/**
 * Text as Planner on the phone writes it: in the phone app's language (its own setting, which can
 * differ from the watch's) and with its clock format. The app, tiles, complications and the timer
 * notification all read their words through [context].
 */
object PhoneLook {
    /** [base] in the language the phone sent, or [base] itself when it sent none. */
    fun context(base: Context, snap: WatchSnapshot?): Context {
        val locale = WatchView.locale(snap?.lang) ?: return base
        if (base.resources.configuration.locales[0] == locale) return base
        // Around [base], not createConfigurationContext: the screens still have to find the activity
        // through it (New event asks for its title there, and crashed when it could not).
        val config = Configuration().apply { setLocales(LocaleList(locale)) }
        return ContextThemeWrapper(base, 0).apply { applyOverrideConfiguration(config) }
    }

    fun locale(context: Context): Locale = context.resources.configuration.locales[0]

    fun clock(ms: Long, snap: WatchSnapshot?): String = WatchView.clock(ms, ZoneId.systemDefault(), snap?.timeFormat)

    fun range(start: Long, end: Long, snap: WatchSnapshot?, noEnd: Boolean = false): String =
        WatchView.range(start, end, noEnd, ZoneId.systemDefault(), snap?.timeFormat)
}
