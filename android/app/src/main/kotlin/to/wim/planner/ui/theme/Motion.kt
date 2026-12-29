package to.wim.planner.ui.theme

import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Material 3 easing and duration tokens. */
object Motion {
    val Standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    const val SHORT_4 = 200
    const val MEDIUM_2 = 300

    /** A colour or opacity changes: the theme's effects spring, which never overshoots. */
    @Composable
    @ReadOnlyComposable
    fun <T> fadeSpec(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultEffectsSpec()

    /** Something appears by moving or growing: the theme's spatial spring. */
    @Composable
    @ReadOnlyComposable
    fun <T> enter(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultSpatialSpec()

    /** Something leaves by moving or shrinking: the same, quicker. */
    @Composable
    @ReadOnlyComposable
    fun <T> exit(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.fastSpatialSpec()

    /** How far a page moves in [sharedAxisX]: Material's shared axis distance. */
    val SharedAxisSlide = 30.dp

    /** The old page is gone after this part of [MEDIUM_2], then the new one appears (fade through). */
    private const val AXIS_OUT = 90

    /**
     * Material 3 "forward and backward" on Android (shared axis X), between a list and its pages:
     * both pages move [slidePx] sideways over 300 ms with emphasized easing; the old page fades out
     * in the first 90 ms and only then the new one fades in, so the two are never readable through
     * each other. [forward] into a page comes from the right, back comes from the left.
     */
    fun sharedAxisX(forward: Boolean, slidePx: Int): ContentTransform {
        val dir = if (forward) 1 else -1
        val enter = slideInHorizontally(tween(MEDIUM_2, easing = Standard)) { dir * slidePx } +
            fadeIn(tween(MEDIUM_2 - AXIS_OUT, delayMillis = AXIS_OUT, easing = LinearEasing))
        val exit = slideOutHorizontally(tween(MEDIUM_2, easing = Standard)) { -dir * slidePx } +
            fadeOut(tween(AXIS_OUT, easing = LinearEasing))
        return enter togetherWith exit
    }

    /** Animations reduced: the pages only fade, briefly. */
    fun fadeOnly(): ContentTransform = fadeIn(tween(SHORT_4, easing = Standard)) togetherWith fadeOut(tween(SHORT_4, easing = Standard))
}

/** True when the user turned animations off in the system settings. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
