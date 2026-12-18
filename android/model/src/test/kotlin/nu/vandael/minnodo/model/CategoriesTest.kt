package nu.vandael.minnodo.model

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoriesTest {
    private val testdata = testdata("categories.json")

    private fun String.of(case: kotlinx.serialization.json.JsonObject) = case.getValue(this).jsonPrimitive.content

    @Test
    fun `has the limits of the shared test data`() {
        assertEquals(testdata.getValue("maxPerTask").jsonPrimitive.int, Categories.PER_TASK)
        assertEquals(testdata.getValue("maxNameLength").jsonPrimitive.int, Categories.NAME_LENGTH)
    }

    @Test
    fun `shows the names of the shared cases in their colours`() {
        for (case in testdata.cases("colors")) {
            val categories =
                case.getValue("categories").jsonArray.mapIndexed { i, it ->
                    Category(id = "c$i", name = "name".of(it.jsonObject), color = "color".of(it.jsonObject))
                }
            assertEquals(case.toString(), "color".of(case), Categories.colorOf(categories, "name".of(case)))
        }
    }

    @Test
    fun `gives and takes the categories of the shared cases`() {
        for (case in testdata.cases("toggle")) {
            val names = Categories.withCategory(case.getValue("names").strings(), "name".of(case), case.getValue("on").jsonPrimitive.boolean)
            assertEquals(case.toString(), case.getValue("result").strings(), names)
        }
    }

    @Test
    fun `renames the categories of the shared cases`() {
        for (case in testdata.cases("rename")) {
            val names = Categories.renamed(case.getValue("names").strings(), "from".of(case), "to".of(case))
            assertEquals(case.toString(), case.getValue("result").strings(), names)
        }
    }

    @Test
    fun `gives a new category the colours of the shared cases`() {
        for (case in testdata.cases("nextColor")) {
            assertEquals(case.toString(), "color".of(case), Categories.nextColor(case.getValue("used").strings()))
        }
    }

    @Test
    fun `counts a name in code points`() {
        assertEquals(6, Categories.nameLength("🛒 Shop"))
    }
}
