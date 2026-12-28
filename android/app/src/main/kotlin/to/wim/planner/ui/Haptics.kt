package to.wim.planner.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat

/**
 * What the phone lets feel (Wim, 2026-12-28), each as Android's own kind of vibration: no permission, off
 * with the phone's touch feedback, and the nearest older one where the phone doesn't know it yet.
 */
enum class Buzz(val feedback: Int) {
    /** An item is lifted, a new one starts, or a handle is taken. */
    LIFT(HapticFeedbackConstantsCompat.LONG_PRESS),

    /** The item was dropped where it changes something. */
    DROP(HapticFeedbackConstantsCompat.CONFIRM),

    /** The item moved a quarter on. */
    QUARTER(HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK),

    /** It came on a whole hour. */
    HOUR(HapticFeedbackConstantsCompat.SEGMENT_TICK),

    /** Past the point where something else comes in: the handle halfway, a day or the month opening, the next day. */
    THRESHOLD(HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_ACTIVATE),

    /** A task or routine ticked off, or open again. */
    DONE(HapticFeedbackConstantsCompat.CONFIRM),
    UNDONE(HapticFeedbackConstantsCompat.TOGGLE_OFF),

    TIMER_ON(HapticFeedbackConstantsCompat.TOGGLE_ON),
    TIMER_OFF(HapticFeedbackConstantsCompat.TOGGLE_OFF),
}

@Composable
fun rememberBuzz(): (Buzz) -> Unit {
    val view = LocalView.current
    return remember(view) { { ViewCompat.performHapticFeedback(view, it.feedback) } }
}
