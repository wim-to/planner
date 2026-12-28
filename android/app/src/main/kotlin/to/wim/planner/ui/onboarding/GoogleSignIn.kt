package to.wim.planner.ui.onboarding

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.launch
import to.wim.planner.viewmodel.PlannerViewModel

/** The main Google sign-in: [start] it; [busy] while Google Play services or the server is at work. */
class GoogleSignIn(val start: () -> Unit, val busy: Boolean)

/**
 * Signing in with the main Google account in one tap (Wim, 2026-12-18): Google Play services shows
 * the phone's Google accounts and hands a one-time code for the Planner server, which swaps it as
 * it does the browser's ([PlannerViewModel.completeNativeSignIn]). Without Google Play services, or
 * when the server or Google refuses (the app not set up in Google Cloud), the browser sign-in
 * ([browser]) takes over. A sign-in the person cancels does nothing.
 */
@Composable
fun rememberGoogleSignIn(vm: PlannerViewModel, browser: () -> Unit): GoogleSignIn {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    // Busy until the server answered, so a second tap doesn't start a second sign-in.
    fun complete(code: String) = vm.completeNativeSignIn(code, otherwise = browser, done = { busy = false })
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val code = if (result.resultCode == Activity.RESULT_OK) {
            runCatching { Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(result.data).serverAuthCode }.getOrNull()
        } else {
            null
        }
        when {
            code != null -> complete(code)
            else -> {
                busy = false
                if (result.resultCode == Activity.RESULT_OK) browser()
            }
        }
    }
    val start: () -> Unit = start@{
        val activity = context as? Activity ?: return@start browser()
        if (busy) return@start
        // Planner Dev signs in through the browser: any Google account, not only the ones on this phone.
        if (context.packageName.endsWith(".debug")) return@start browser()
        busy = true
        scope.launch {
            val config = vm.nativeSignIn()
            if (config == null) {
                busy = false
                browser()
                return@launch
            }
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(config.scopes.map { Scope(it) })
                // true: a refresh token every time, so the server can keep the sign-in fresh.
                .requestOfflineAccess(config.clientId, true)
                .build()
            runCatching {
                Identity.getAuthorizationClient(activity).authorize(request)
                    .addOnSuccessListener { r ->
                        val pending = r.pendingIntent
                        when {
                            r.hasResolution() && pending != null -> launcher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                            r.serverAuthCode != null -> complete(r.serverAuthCode!!)
                            else -> { busy = false; browser() }
                        }
                    }
                    .addOnFailureListener { busy = false; browser() }
            }.onFailure { busy = false; browser() }
        }
    }
    return GoogleSignIn(start, busy)
}
