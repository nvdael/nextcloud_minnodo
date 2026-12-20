package nu.vandael.minnodo.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** The app's colours made from the user's colour in Nextcloud (docs/android.md#colours). */
class MinnodoThemeTest {
    /** Nextcloud's blue, and colours a server or user might choose, a light one among them. */
    private val colors = listOf(0xFF00679E, 0xFFC2185B, 0xFF2E7D32, 0xFFFFE082).map { it.toInt() }

    private fun hueOf(color: Color) = Hct.fromInt(color.toArgb()).hue

    private fun contrast(
        a: Color,
        b: Color,
    ) = (max(a.luminance(), b.luminance()) + 0.05) / (min(a.luminance(), b.luminance()) + 0.05)

    @Test
    fun `keeps the hue of the colour, light and dark`() {
        for (color in colors) {
            val hue = Hct.fromInt(color).hue
            for (dark in listOf(false, true)) {
                val primary = colorSchemeOf(color, dark).primary
                val difference = abs(hueOf(primary) - hue).let { min(it, 360 - it) }
                assertTrue("hue of ${Integer.toHexString(color)}, dark $dark: $difference", difference < 10)
            }
        }
    }

    @Test
    fun `is light in light mode and dark in dark mode, with readable text`() {
        for (color in colors) {
            val light = colorSchemeOf(color, dark = false)
            val dark = colorSchemeOf(color, dark = true)
            assertTrue(light.surface.luminance() > 0.8f)
            assertTrue(dark.surface.luminance() < 0.05f)
            for (scheme in listOf(light, dark)) {
                assertTrue(contrast(scheme.primary, scheme.onPrimary) >= 4.5)
                assertTrue(contrast(scheme.surface, scheme.onSurface) >= 4.5)
                assertTrue(contrast(scheme.primaryContainer, scheme.onPrimaryContainer) >= 4.5)
            }
        }
    }
}
