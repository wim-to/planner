package to.wim.planner.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.material3.SnackbarHostState
import to.wim.planner.ui.components.LocalFormStore
import to.wim.planner.ui.components.LocalSnackbars
import to.wim.planner.ui.components.Snackbars
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Service
import to.wim.planner.ui.onboarding.Onboarding
import to.wim.planner.viewmodel.PlannerViewModel

/** Loading, then the first-run setup, then the planner itself. */
@Composable
fun PlannerRoot(vm: PlannerViewModel) {
    val snackbars = remember { Snackbars(SnackbarHostState()) }
    CompositionLocalProvider(LocalFormStore provides vm.forms, LocalSnackbars provides snackbars) { RootContent(vm) }
}

@Composable
private fun RootContent(vm: PlannerViewModel) {
    val context = LocalContext.current
    val view by vm.view.collectAsState()
    val settings by vm.settings.collectAsState()
    val state by vm.state.collectAsState()
    val accounts by vm.accountStates.collectAsState()
    val signIn = { s: Service -> context.startActivity(Intent(Intent.ACTION_VIEW, vm.signInUrl(s).toUri())) }

    if (!view.ready) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (accounts[Service.GOOGLE]?.status != AccountStatus.CONNECTED || !view.onboarded) {
        Onboarding(vm, settings, state.data.calendars, accounts, state.loading, signIn)
        return
    }
    // Ask once for notifications (Android 13+); the app works without them.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.markNotificationsAsked() }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !vm.notificationsAsked()
        ) {
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    MainScreen(vm, signIn)
}
