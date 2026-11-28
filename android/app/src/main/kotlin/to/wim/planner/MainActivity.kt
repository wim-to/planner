package to.wim.planner

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.repo.DataStoreSyncState
import to.wim.planner.notify.Notifications
import to.wim.planner.ui.PlannerRoot
import to.wim.planner.ui.theme.PlannerTheme
import to.wim.planner.viewmodel.PlannerViewModel
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val vm: PlannerViewModel by viewModels()
    private var language: String = "nl"

    override fun attachBaseContext(newBase: Context) {
        // The app's language is a synced setting (nl or en), not the phone's.
        language = runCatching { runBlocking { SettingsCodec.decode(DataStoreSyncState.settings(newBase).load().local).lang } }.getOrDefault("nl")
        val locale = Locale.forLanguageTag(language)
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration)
        config.setLocales(LocaleList(locale))
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val settings by vm.settings.collectAsState()
            LaunchedEffect(settings.lang) {
                // Another device (or Settings) changed the language: rebuild with the new strings.
                if (settings.lang != language && vm.view.first { it.ready }.ready) recreate()
            }
            PlannerTheme(settings.theme) {
                PlannerRoot(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** A sign-in link, a notification or widget (extra "open") or text shared from another app. */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> vm.share(intent.getStringExtra(Intent.EXTRA_TEXT), intent.getStringExtra(Intent.EXTRA_SUBJECT))
            Intent.ACTION_VIEW -> handleSignInLink(intent)
        }
        vm.open(intent.getStringExtra(Notifications.EXTRA_OPEN))
    }

    /** Every sign-in comes back as planner://auth?service=…&code=…&state=… (planner-debug:// for Dev). */
    private fun handleSignInLink(intent: Intent?) {
        val uri = intent?.data ?: return
        if (intent.action != Intent.ACTION_VIEW || uri.host != "auth") return
        vm.completeSignIn(uri.getQueryParameter("service"), uri.getQueryParameter("code"), uri.getQueryParameter("state"), uri.getQueryParameter("error"))
    }

    override fun onResume() {
        super.onResume()
        vm.setForeground(true)
    }

    override fun onPause() {
        super.onPause()
        vm.setForeground(false)
    }
}
