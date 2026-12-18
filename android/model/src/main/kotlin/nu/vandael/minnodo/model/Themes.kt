package nu.vandael.minnodo.model

/**
 * The themes of a list: a colour of the palette or a background drawn in code
 * (docs/data-model.md#themes). The same as in testdata/themes.json, which the web client follows
 * too. Colours are names; each client picks the actual colours, lighter in light mode and darker
 * in dark mode.
 */
object Themes {
    /** The palette, in the order the theme picker offers it. */
    val COLORS = listOf("blue", "purple", "pink", "red", "orange", "yellow", "green", "teal", "gray", "brown")

    /** The theme a list shows when its own is not known, such as one added in a later version. */
    const val FALLBACK = "color:blue"

    /** A point as fractions of the width and the height, from the top left. */
    data class Point(
        val x: Double,
        val y: Double,
    )

    data class Stop(
        val offset: Double,
        val color: String,
    )

    /** One layer of a background, drawn over the ones before it. */
    sealed interface Layer {
        data class Fill(
            val color: String,
        ) : Layer

        data class Linear(
            val from: Point,
            val to: Point,
            val stops: List<Stop>,
        ) : Layer

        /** The radius is a fraction of the shorter side. */
        data class Circle(
            val center: Point,
            val radius: Double,
            val color: String,
            val opacity: Double,
        ) : Layer
    }

    data class Background(
        /** The colour of the list's name and icon. */
        val accent: String,
        val layers: List<Layer>,
    )

    /** A theme as a client shows it. */
    sealed interface Theme {
        /** The colour of the list's name and icon. */
        val accent: String

        data class OfColor(
            val color: String,
        ) : Theme {
            override val accent get() = color
        }

        data class OfBackground(
            val name: String,
            val background: Background,
        ) : Theme {
            override val accent get() = background.accent
        }
    }

    private fun linear(
        from: Point,
        to: Point,
        vararg stops: Pair<Double, String>,
    ) = Layer.Linear(from, to, stops.map { (offset, color) -> Stop(offset, color) })

    private fun circle(
        x: Double,
        y: Double,
        radius: Double,
        color: String,
        opacity: Double,
    ) = Layer.Circle(Point(x, y), radius, color, opacity)

    /** The backgrounds by name, in the order the theme picker offers them. */
    val BACKGROUNDS: Map<String, Background> =
        linkedMapOf(
            "sunrise" to
                Background(
                    "orange",
                    listOf(
                        linear(Point(0.0, 0.0), Point(1.0, 1.0), 0.0 to "yellow", 0.5 to "orange", 1.0 to "pink"),
                        circle(0.8, 0.25, 0.2, "yellow", 0.8),
                    ),
                ),
            "ocean" to
                Background(
                    "blue",
                    listOf(
                        linear(Point(0.0, 0.0), Point(0.0, 1.0), 0.0 to "teal", 1.0 to "blue"),
                        circle(0.1, 1.0, 0.55, "blue", 0.5),
                        circle(0.85, 1.05, 0.45, "teal", 0.5),
                    ),
                ),
            "forest" to
                Background(
                    "green",
                    listOf(
                        linear(Point(0.0, 0.0), Point(1.0, 0.0), 0.0 to "green", 1.0 to "teal"),
                        circle(0.2, 0.95, 0.45, "green", 0.6),
                        circle(0.7, 1.0, 0.35, "teal", 0.6),
                        circle(0.95, 0.85, 0.25, "green", 0.4),
                    ),
                ),
            "bubbles" to
                Background(
                    "purple",
                    listOf(
                        Layer.Fill("purple"),
                        circle(0.15, 0.2, 0.12, "pink", 0.7),
                        circle(0.85, 0.3, 0.2, "teal", 0.5),
                        circle(0.4, 0.85, 0.25, "blue", 0.5),
                        circle(0.9, 0.9, 0.1, "yellow", 0.6),
                    ),
                ),
            "dusk" to
                Background(
                    "purple",
                    listOf(
                        linear(Point(0.0, 0.0), Point(0.0, 1.0), 0.0 to "blue", 0.6 to "purple", 1.0 to "pink"),
                        circle(0.15, 0.2, 0.1, "yellow", 0.9),
                    ),
                ),
            "autumn" to
                Background(
                    "brown",
                    listOf(
                        linear(Point(0.0, 1.0), Point(1.0, 0.0), 0.0 to "brown", 0.5 to "orange", 1.0 to "yellow"),
                        circle(0.85, 0.15, 0.3, "red", 0.4),
                        circle(0.1, 0.9, 0.2, "brown", 0.5),
                    ),
                ),
        )

    /** The theme a list shows: its own, or the fallback when this app does not know it, such as color:green or background:ocean. */
    fun of(theme: String): Theme {
        val parts = theme.split(':')
        val kind = parts[0]
        val name = parts.getOrNull(1) ?: return Theme.OfColor("blue")
        if (kind == "color" && name in COLORS) return Theme.OfColor(name)
        val background = BACKGROUNDS[name]
        if (kind == "background" && background != null) return Theme.OfBackground(name, background)
        return Theme.OfColor("blue")
    }
}
