package to.wim.planner.ui.components

import androidx.activity.compose.LocalActivity
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import to.wim.planner.viewmodel.FormStore
import java.util.UUID

/** The ViewModel's [FormStore]; the planner provides it, a preview gets one of its own. */
val LocalFormStore = staticCompositionLocalOf { FormStore() }

/**
 * As `remember`, but the value survives a rotation: the ViewModel keeps it until this call leaves
 * the screen for another reason (the form closed). For what `rememberSaveable` cannot hold: dates,
 * lists, loaded choices. [inputs] make a new value when they change.
 */
@Composable
fun <T : Any> rememberKept(vararg inputs: Any?, init: () -> T): T {
    val store = LocalFormStore.current
    val activity = LocalActivity.current
    // This call's own name in the store: saved state brings it back after the rotation.
    val key = rememberSaveable(*inputs) { UUID.randomUUID().toString() }
    val value = remember(store, key) { store.get(key, init) }
    DisposableEffect(store, key) {
        onDispose { if (activity?.isChangingConfigurations != true) store.drop(key) }
    }
    return value
}

/**
 * The planner's messages and the windows that can show them. A form is a window over the main
 * screen, so each open form shows the messages itself: only the top one does, to say them once.
 */
class Snackbars(val state: SnackbarHostState) {
    val layers = mutableStateListOf<Any>()
}

/**
 * One kind of form of the main screen (event, task, time entry, ...) while it is open: whether it
 * holds changes that are not saved. What a notification, widget or shortcut opens in its place asks
 * first (audit 2026-12-22, round 16).
 */
class OpenForm {
    private val changed = mutableStateListOf<Any>()
    val dirty: Boolean get() = changed.isNotEmpty()

    fun set(who: Any, dirty: Boolean) {
        if (!dirty) changed.remove(who) else if (who !in changed) changed.add(who)
    }
}

val LocalOpenForm = staticCompositionLocalOf<OpenForm?> { null }

/** Every form and sheet says here whether it has unsaved changes. */
@Composable
fun ReportDirty(dirty: Boolean) {
    val form = LocalOpenForm.current ?: return
    val who = remember { Any() }
    DisposableEffect(form, dirty) {
        form.set(who, dirty)
        onDispose { form.set(who, false) }
    }
}

val LocalSnackbars = staticCompositionLocalOf<Snackbars?> { null }

/** The main screen's messages, while no form covers it. */
@Composable
fun BaseSnackbarHost(modifier: Modifier = Modifier) {
    val bars = LocalSnackbars.current ?: return
    if (bars.layers.isEmpty()) SnackbarHost(bars.state, modifier)
}

/** A form's messages (an error from saving, "Ongedaan maken"), shown while it is the top form. */
@Composable
fun FormSnackbarHost(modifier: Modifier = Modifier) {
    val bars = LocalSnackbars.current ?: return
    val token = remember { Any() }
    DisposableEffect(bars) {
        bars.layers.add(token)
        onDispose { bars.layers.remove(token) }
    }
    if (bars.layers.lastOrNull() === token) SnackbarHost(bars.state, modifier)
}
