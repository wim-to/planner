package to.wim.planner.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * How a project's or calendar's colour is used (docs/redesign/visual.md): a big area gets the colour
 * mixed into the surface, a routine's icon sits in a round tint with the icon in a darker shade.
 * Text on a tint is always onSurface. The PC uses the same numbers (`--tint` in index.css).
 */
object Tint {
    /** How much of the colour goes into the surface of a block or card (rule 2). */
    const val LIGHT = 0.20f
    const val DARK = 0.38f

    /** The round tint behind an icon (rule 4). */
    const val ICON_CIRCLE = 0.30f

    /** How much of the colour the icon keeps; the rest is onSurface, so it is darker in light mode. */
    const val ICON_SHADE = 0.55f

    fun isDark(surface: Color): Boolean = surface.luminance() < 0.5f

    /** [color] mixed into [surface]: 20 % in light, 38 % in dark, scaled by [amount]. */
    fun fill(color: Color, surface: Color, amount: Float = 1f): Color =
        lerp(surface, color, (if (isDark(surface)) DARK else LIGHT) * amount)

    /** The circle behind a routine's or kind's icon. */
    fun circle(color: Color, surface: Color): Color = lerp(surface, color, ICON_CIRCLE)

    /** The icon on [circle]: a deeper shade of [color] (Banana becomes deep amber, not yellow on yellow). */
    fun shade(color: Color, onSurface: Color): Color = lerp(onSurface, color, ICON_SHADE)
}
