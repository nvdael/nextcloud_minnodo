package nu.vandael.minnodo.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTest {
    private val testdata = testdata("settings.json")

    private fun rows(vararg settings: Pair<String, JsonPrimitive>) = settings.withIndex().associate { (i, setting) -> setting.first to Setting(setting.first, setting.second, i + 1L) }

    @Test
    fun `has the defaults and the sort orders of the shared test data`() {
        val defaults = testdata.getValue("defaults").jsonObject
        assertEquals(defaults, JsonObject(Settings().values()))
        assertEquals(defaults.keys.toList(), Settings().values().keys.toList())
        val sortOrders = testdata.getValue("sortOrders").jsonObject.mapValues { it.value.strings() }
        assertEquals(sortOrders, Settings.SORT_ORDERS.mapValues { (_, orders) -> orders.map { it.value } })
    }

    @Test
    fun `takes the values the user set, and the defaults for the others`() {
        val settings = Settings.of(rows("confirmDelete" to JsonPrimitive(false), "futureSetting" to JsonPrimitive(true)))
        assertEquals(Settings(confirmDelete = false), settings)
    }

    @Test
    fun `takes only sort orders the smart list offers, and values of the right kind`() {
        val settings =
            Settings.of(
                rows(
                    "myDaySortBy" to JsonPrimitive("title"),
                    "importantSortBy" to JsonPrimitive("importance"),
                    "allSortBy" to JsonPrimitive(true),
                    "addToTop" to JsonPrimitive("yes"),
                    "showAll" to JsonPrimitive("true"),
                ),
            )
        assertEquals(Settings(myDaySortBy = SortBy.TITLE), settings)
    }
}
