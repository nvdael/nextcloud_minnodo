package nu.vandael.minnodo.model

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PositionsTest {
    @Test
    fun `makes the keys of the shared cases, and refuses the wrong ones`() {
        for (case in testdata("positions.json").cases("cases")) {
            val before = case.stringOrNull("before")
            val after = case.stringOrNull("after")
            if (case["error"]?.jsonPrimitive?.boolean == true) {
                assertThrows(case.toString(), IllegalArgumentException::class.java) { Positions.keyBetween(before, after) }
            } else {
                assertEquals(case.toString(), case.stringOrNull("key"), Positions.keyBetween(before, after))
            }
        }
    }

    @Test
    fun `keeps keys short when adding at the end, and in order`() {
        var last: String? = null
        repeat(10000) {
            val next = Positions.keyBetween(last, null)
            last?.let { assertTrue(next > it) }
            last = next
        }
        assertTrue(last!!.length <= 4)
    }

    @Test
    fun `keeps keys short when adding at the start`() {
        var first: String? = null
        repeat(10000) {
            val next = Positions.keyBetween(null, first)
            first?.let { assertTrue(next < it) }
            first = next
        }
        assertTrue(first!!.length <= 4)
    }

    @Test
    fun `finds room between two keys again and again`() {
        var low = "a0"
        val high = "a1"
        repeat(200) {
            val middle = Positions.keyBetween(low, high)
            assertTrue(middle > low && middle < high)
            assertTrue(middle.matches(Regex("[0-9A-Za-z]+")))
            low = middle
        }
    }

    @Test
    fun `orders by position, then by ID, comparing upper case before lower case`() {
        val items =
            listOf(
                aStep("b", "t").copy(position = "a1"),
                aStep("z", "t").copy(position = "a0"),
                aStep("a", "t").copy(position = "a1"),
                aStep("c", "t").copy(position = "Zz"),
                aStep("d", "t").copy(position = "aa"),
                aStep("e", "t").copy(position = "aZ"),
            )
        assertEquals(listOf("c", "z", "a", "b", "e", "d"), items.sortedWith(Positions.order).map { it.id })
    }
}
