package to.wim.planner.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.GoogleColors
import to.wim.planner.data.model.SettingsCodec

/** docs/redesign/visual.md, rules 2 to 4, on the app's own light and dark colours. */
class TintTest {
    private fun color(hex: String): Color {
        val (r, g, b) = GoogleColors.rgb(hex)!!.toList()
        return Color(r, g, b)
    }

    private fun contrast(a: Color, b: Color): Float {
        val x = maxOf(a.luminance(), b.luminance())
        val y = minOf(a.luminance(), b.luminance())
        return (x + 0.05f) / (y + 0.05f)
    }

    @Test
    fun `a tint is 20 percent in light and 38 percent in dark`() {
        val red = Color.Red
        assertEquals(lerp(LightColors.surface, red, 0.20f), Tint.fill(red, LightColors.surface))
        assertEquals(lerp(DarkColors.surface, red, 0.38f), Tint.fill(red, DarkColors.surface))
        assertEquals(lerp(LightColors.surface, red, 0.10f), Tint.fill(red, LightColors.surface, amount = 0.5f))
    }

    @Test
    fun `onSurface reads on the tint of each of Google's 11 colours in both modes`() {
        for ((name, hex) in SettingsCodec.GOOGLE_COLORS) {
            for (scheme in listOf(LightColors, DarkColors)) {
                val ratio = contrast(scheme.onSurface, Tint.fill(color(hex), scheme.surface))
                assertTrue("$name: $ratio", ratio >= 4.5f)
            }
        }
    }

    @Test
    fun `an icon's shade stands out from its circle`() {
        for ((name, hex) in SettingsCodec.GOOGLE_COLORS) {
            val c = color(hex)
            val ratio = contrast(Tint.shade(c, LightColors.onSurface), Tint.circle(c, LightColors.surface))
            assertTrue("$name: $ratio", ratio >= 3f)
        }
    }

    @Test
    fun `Banana's icon is a deeper shade, not yellow on yellow`() {
        val banana = color("#F6BF26")
        assertTrue(Tint.shade(banana, LightColors.onSurface).luminance() < banana.luminance() / 2)
    }
}
