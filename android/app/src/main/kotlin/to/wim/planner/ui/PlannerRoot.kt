package to.wim.planner.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Service
import to.wim.planner.data.repo.Notice
import to.wim.planner.ui.components.LocalFormStore
import to.wim.planner.ui.components.LocalSnackbars
import to.wim.planner.ui.components.Snackbars
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.onboarding.Onboarding
import to.wim.planner.ui.onboarding.PermissionsScreen
import to.wim.planner.ui.onboarding.SetupScreen
import to.wim.planner.ui.onboarding.missingPermissions
import to.wim.planner.viewmodel.PlannerViewModel

/** Loading, then the first-run setup, the first load and the permissions, then the planner itself. */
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
    val signIn = { s: Service -> context.openWeb(vm.signInUrl(s)) }

    if (!view.ready) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (accounts[Service.GOOGLE]?.status != AccountStatus.CONNECTED || !view.onboarded) {
        SignInErrors(vm) { Onboarding(vm, settings, state.data.calendars, accounts, state.loading, signIn) }
        return
    }
    // The first load on this phone, then once what reminders still need (notifications, alarms on the minute).
    if (view.setup) {
        SignInErrors(vm) { SetupScreen(vm, settings, view.returning, signIn) }
        return
    }
    val asked by produceState<Boolean?>(null) { value = vm.notificationsAsked() }
    var permissionsDone by rememberSaveable { mutableStateOf(false) }
    if (asked == null) return
    val (notify, exact) = remember { missingPermissions(context, vm.exactAlarmsAllowed()) }
    if (asked == false && !permissionsDone && (notify || exact)) {
        PermissionsScreen(vm, onDone = { permissionsDone = true })
        return
    }
    MainScreen(vm, signIn)
}

/** The screens before the planner itself, with a message when a sign-in failed (the main screen has its own). */
@Composable
private fun SignInErrors(vm: PlannerViewModel, content: @Composable () -> Unit) {
    val res = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm) {
        vm.notices.filterIsInstance<Notice.SignInFailed>().collectLatest { n ->
            Format.notice(res, n)?.let { snackbar.showSnackbar(it, withDismissAction = true, duration = SnackbarDuration.Long) }
        }
    }
    Box(Modifier.fillMaxSize()) {
        content()
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
    }
}
