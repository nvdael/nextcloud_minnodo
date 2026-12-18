package nu.vandael.minnodo.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemesTest {
    private val testdata = testdata("themes.json")

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    private fun JsonObject.number(key: String) = getValue(key).jsonPrimitive.double

    private fun JsonElement.point() = jsonArray.let { Themes.Point(it[0].jsonPrimitive.double, it[1].jsonPrimitive.double) }

    private fun layerOf(json: JsonObject): Themes.Layer = when (json.text("type")) {
        "fill" -> Themes.Layer.Fill(json.text("color"))

        "linear" ->
            Themes.Layer.Linear(
                json.getValue("from").point(),
                json.getValue("to").point(),
                json.cases("stops").map { Themes.Stop(it.number("offset"), it.text("color")) },
            )

        "circle" -> Themes.Layer.Circle(json.getValue("center").point(), json.number("radius"), json.text("color"), json.number("opacity"))

        else -> error("Unknown layer $json")
    }

    @Test
    fun `has the palette and the backgrounds of the shared test data`() {
        assertEquals(testdata.getValue("colors").strings(), Themes.COLORS)
        assertEquals(testdata.text("fallback"), Themes.FALLBACK)
        val backgrounds =
            testdata.getValue("backgrounds").jsonObject.mapValues { (_, json) ->
                Themes.Background(json.jsonObject.text("accent"), json.jsonObject.cases("layers").map(::layerOf))
            }
        assertEquals(backgrounds, Themes.BACKGROUNDS)
        assertEquals(backgrounds.keys.toList(), Themes.BACKGROUNDS.keys.toList())
    }

    @Test
    fun `draws backgrounds only in colours of the palette`() {
        val colors =
            Themes.BACKGROUNDS.values.flatMap { background ->
                listOf(background.accent) +
                    background.layers.flatMap {
                        when (it) {
                            is Themes.Layer.Fill -> listOf(it.color)
                            is Themes.Layer.Linear -> it.stops.map { stop -> stop.color }
                            is Themes.Layer.Circle -> listOf(it.color)
                        }
                    }
            }
        assertTrue(colors.all { it in Themes.COLORS })
    }

    @Test
    fun `reads a theme, and shows the fallback for one it does not know`() {
        assertEquals(Themes.Theme.OfColor("green"), Themes.of("color:green"))
        val ocean = Themes.of("background:ocean")
        assertEquals(Themes.Theme.OfBackground("ocean", Themes.BACKGROUNDS.getValue("ocean")), ocean)
        assertEquals("blue", ocean.accent)
        for (unknown in listOf("color:mauve", "background:galaxy", "image:cat", "background:constructor", "color", "")) {
            assertEquals(unknown, Themes.of(Themes.FALLBACK), Themes.of(unknown))
        }
    }
}
