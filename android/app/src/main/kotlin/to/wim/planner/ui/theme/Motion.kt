package to.wim.planner.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Material 3 easing and duration tokens. */
object Motion {
    val Standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    const val SHORT_4 = 200
    const val MEDIUM_2 = 300

    /** State changes fade through. */
    fun <T> fadeSpec(): FiniteAnimationSpec<T> = tween(SHORT_4, easing = Standard)

    /** Something appears: emphasized decelerate. */
    fun <T> enter(): FiniteAnimationSpec<T> = tween(MEDIUM_2, easing = EmphasizedDecelerate)

    /** Something leaves: emphasized accelerate, shorter. */
    fun <T> exit(): FiniteAnimationSpec<T> = tween(SHORT_4, easing = EmphasizedAccelerate)
}

/** True when the user turned animations off in the system settings. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
