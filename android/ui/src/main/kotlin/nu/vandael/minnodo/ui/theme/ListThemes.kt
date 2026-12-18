package nu.vandael.minnodo.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import nu.vandael.minnodo.model.Themes

/*
 * How the app shows the palette of the themes (docs/data-model.md#themes), as the web client's
 * components/themes.ts does: each colour is mixed with the surface and text colours of the Material
 * theme, so the same theme works in light and dark mode.
 */

private val PALETTE =
    mapOf(
        "blue" to Color(0xFF3B82F6),
        "purple" to Color(0xFF8B5CF6),
        "pink" to Color(0xFFEC4899),
        "red" to Color(0xFFEF4444),
        "orange" to Color(0xFFF97316),
        "yellow" to Color(0xFFEAB308),
        "green" to Color(0xFF22C55E),
        "teal" to Color(0xFF14B8A6),
        "gray" to Color(0xFF6B7280),
        "brown" to Color(0xFFA0522D),
    )

/** How much of each colour the layers of a background show, against the surface. */
private const val BACKGROUND_STRENGTH = 0.4f

/** The plain colour of the palette; blue for one this version does not know. */
internal fun paletteColor(name: String): Color = PALETTE[name] ?: PALETTE.getValue("blue")

/** A colour as the background of a list: light in light mode, dark in dark mode. */
@Composable
internal fun tint(
    name: String,
    strength: Float = 0.25f,
): Color = lerp(MaterialTheme.colorScheme.surface, paletteColor(name), strength)

/** A colour for a list's name and icon: darker in light mode and lighter in dark mode, so it stands out against a tint. */
@Composable
internal fun accent(name: String): Color = lerp(MaterialTheme.colorScheme.onSurface, paletteColor(name), 0.7f)

/** The colours of a category label: a light tint with dark text in light mode, and the other way round in dark mode. */
@Composable
internal fun labelColors(name: String): Pair<Color, Color> = tint(name) to lerp(MaterialTheme.colorScheme.onSurface, paletteColor(name), 0.45f)

/** A list's theme as the background behind it: its colour, or the layers of its background, drawn to fit. */
@Composable
internal fun ThemeBackdrop(
    theme: Themes.Theme,
    modifier: Modifier = Modifier,
) {
    when (theme) {
        is Themes.Theme.OfColor -> Box(modifier.background(tint(theme.color)))

        is Themes.Theme.OfBackground -> {
            val surface = MaterialTheme.colorScheme.surface
            val color = { name: String -> lerp(surface, paletteColor(name), BACKGROUND_STRENGTH) }
            Canvas(modifier) {
                for (layer in theme.background.layers) {
                    when (layer) {
                        is Themes.Layer.Fill -> drawRect(color(layer.color))

                        is Themes.Layer.Linear ->
                            drawRect(
                                Brush.linearGradient(
                                    *layer.stops.map { it.offset.toFloat() to color(it.color) }.toTypedArray(),
                                    start = Offset(layer.from.x.toFloat() * size.width, layer.from.y.toFloat() * size.height),
                                    end = Offset(layer.to.x.toFloat() * size.width, layer.to.y.toFloat() * size.height),
                                ),
                            )

                        is Themes.Layer.Circle ->
                            drawCircle(
                                color(layer.color),
                                radius = layer.radius.toFloat() * size.minDimension,
                                center = Offset(layer.center.x.toFloat() * size.width, layer.center.y.toFloat() * size.height),
                                alpha = layer.opacity.toFloat(),
                            )
                    }
                }
            }
        }
    }
}
