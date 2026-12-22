package to.wim.planner

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.first
import to.wim.planner.data.model.CalendarImport
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.repo.DataStoreSyncState
import to.wim.planner.notify.Notifications
import to.wim.planner.ui.PlannerRoot
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.LocalWeekStart
import to.wim.planner.ui.theme.PlannerTheme
import to.wim.planner.viewmodel.PlannerViewModel
import java.util.Locale
import to.wim.planner.data.model.AppLanguage

class MainActivity : ComponentActivity() {
    private val vm: PlannerViewModel by viewModels()
    private var language: String = "nl"

    override fun attachBaseContext(newBase: Context) {
        // The app's language is a synced setting; "system" follows the phone (newBase still has its locale).
        language = runCatching { runBlocking { SettingsCodec.decode(DataStoreSyncState.settings(newBase).load().local).lang } }.getOrDefault("nl")
        val locale = AppLanguage.locale(language, newBase.resources.configuration.locales[0])
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration)
        config.setLocales(LocaleList(locale))
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Reopened from Recents, Android hands over the intent the app was first opened with (a widget
        // button, shared text). That was handled then: doing it again would, for one, start a timer.
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromRecents) handleIntent(intent)
        // Keep the system splash screen until the first state is loaded (a few ms on a phone, at most 2 s),
        // instead of flashing a spinner between the splash and the first screen.
        val content = findViewById<View>(android.R.id.content)
        val since = SystemClock.uptimeMillis()
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (!vm.view.value.ready && SystemClock.uptimeMillis() - since < 2000) return false
                    content.viewTreeObserver.removeOnPreDrawListener(this)
                    return true
                }
            },
        )
        setContent {
            val settings by vm.settings.collectAsState()
            val view by vm.view.collectAsState()
            // Read by every clock time and numeric date (Format); set before the screens compose.
            Format.timeFormat = settings.timeFormat
            Format.dateFormat = settings.dateFormat
            LaunchedEffect(settings.lang) {
                // Another device (or Settings) changed the language: rebuild with the new strings.
                if (settings.lang != language && vm.view.first { it.ready }.ready) recreate()
            }
            PlannerTheme(settings.theme, view.dynamicColor) {
                CompositionLocalProvider(LocalWeekStart provides settings.weekStart, to.wim.planner.ui.calendar.LocalRoutineCats provides settings.routines?.cats.orEmpty(), to.wim.planner.ui.calendar.LocalRoutineProjects provides settings.projects) {
                    PlannerRoot(vm)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /**
     * A sign-in link, a notification or widget (extra "open"), text shared from another app, or a
     * calendar file or link (an .ics file, webcal://, a Google Calendar or Outlook link).
     */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val stream = streamOf(intent)
                if (stream != null && isCalendarFile(intent.type, stream)) readCalendarFile(stream)
                else vm.share(intent.getStringExtra(Intent.EXTRA_TEXT), intent.getStringExtra(Intent.EXTRA_SUBJECT))
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data
                when (uri?.scheme?.lowercase()) {
                    "content", "file" -> readCalendarFile(uri)
                    "webcal", "webcals", "https", "http" -> vm.openCalendarLink(uri.toString())
                    else -> handleSignInLink(intent)
                }
            }
        }
        // Only Planner's own taps carry a target: another app could otherwise start or stop a timer.
        if (!fromPlanner(intent)) return
        // Inplannen on a reminder: the reminder goes once the task is open.
        intent.getIntExtra(Notifications.EXTRA_CANCEL, 0).takeIf { it != 0 }?.let { Notifications.cancelReminder(this, it) }
        // A tapped reminder is read: it doesn't come back after a restart.
        intent.getIntExtra(Notifications.EXTRA_TAPPED, 0).takeIf { it != 0 }?.let { to.wim.planner.notify.Alarms.gone(this, it) }
        // Tapped or opened by a button: the watch's copy goes too (Wim, 2026-12-18).
        intent.getStringArrayExtra(Notifications.EXTRA_DISMISS)?.toList()?.takeIf { it.isNotEmpty() }?.let { ids ->
            val app = application as to.wim.planner.PlannerApp
            app.appScope.launch { to.wim.planner.watch.WatchSync.dismiss(app, ids) }
        }
        vm.open(intent.getStringExtra(Notifications.EXTRA_OPEN))
    }

    @Suppress("DEPRECATION")
    private fun streamOf(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra(Intent.EXTRA_STREAM)

    private fun isCalendarFile(type: String?, uri: Uri): Boolean =
        type?.lowercase()?.let { it == "text/calendar" || it == "text/x-vcalendar" || it == "application/ics" } == true ||
            CalendarImport.isIcsName(uri.lastPathSegment)

    /** An opened or shared calendar file: the view model reads it off the main thread. */
    private fun readCalendarFile(uri: Uri) = vm.importIcsFile(uri)

    /** Every sign-in comes back as planner://auth?service=…&code=…&state=… (planner-debug:// for Dev). */
    private fun handleSignInLink(intent: Intent?) {
        val uri = intent?.data ?: return
        if (intent.action != Intent.ACTION_VIEW || uri.host != "auth") return
        if (uri.getQueryParameter("service") == "drive") {
            vm.completeDrivePick(uri.getQueryParameter("code"), uri.getQueryParameter("state"), uri.getQueryParameter("picked_file_ids"), uri.getQueryParameter("error"))
            return
        }
        vm.completeSignIn(uri.getQueryParameter("service"), uri.getQueryParameter("code"), uri.getQueryParameter("state"), uri.getQueryParameter("error"))
    }

    private fun fromPlanner(intent: Intent) = intent.component?.className == TAP

    companion object {
        /** The manifest's alias of this activity that only Planner itself can start. */
        private const val TAP = "to.wim.planner.TapActivity"

        /** An intent of Planner's own that opens the app at a target ([Notifications.EXTRA_OPEN]). */
        fun tap(ctx: Context): Intent = Intent().setClassName(ctx, TAP)
    }

    override fun onResume() {
        super.onResume()
        vm.setForeground(true)
        // Back from a workout or Health Connect: what was logged ticks routines off (only when linked).
        vm.syncHealth()
    }

    override fun onPause() {
        super.onPause()
        vm.setForeground(false)
    }
}
