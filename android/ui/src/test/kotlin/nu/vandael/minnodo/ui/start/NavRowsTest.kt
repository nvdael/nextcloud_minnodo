package nu.vandael.minnodo.ui.start

import nu.vandael.minnodo.model.ListGroup
import nu.vandael.minnodo.model.Navigation
import nu.vandael.minnodo.model.TaskList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Where a list or group goes when it is dragged on the start screen. */
class NavRowsTest {
    private fun list(id: String) = TaskList(id = id, ownerId = "anna", name = id, createdAt = "2026-01-01T00:00:00Z")

    private fun group(id: String) = ListGroup(id = id, name = id)

    // a, the group g with b and c, d, the group h with e
    private val entries =
        listOf(
            Navigation.Entry.OfList(list("a")),
            Navigation.Entry.OfGroup(group("g"), listOf(list("b"), list("c"))),
            Navigation.Entry.OfList(list("d")),
            Navigation.Entry.OfGroup(group("h"), listOf(list("e"))),
        )

    /** The rows as keys, with the group of each list: "b/g". */
    private fun shown(rows: List<NavRow>): List<String> = rows.map { row ->
        when (row) {
            is NavRow.OfList -> if (row.groupId == null) row.key else "${row.key}/${row.groupId}"
            is NavRow.OfGroup -> if (row.open) "[${row.key}]" else "[${row.key}+]"
        }
    }

    @Test
    fun `an open group shows its lists below it, a collapsed one does not`() {
        assertEquals(listOf("a", "[g]", "b/g", "c/g", "d", "[h]", "e/h"), shown(NavRows.of(entries, emptySet())))
        assertEquals(listOf("a", "[g+]", "d", "[h]", "e/h"), shown(NavRows.of(entries, setOf("g"))))
    }

    @Test
    fun `while a group is dragged, only the top level shows`() {
        assertEquals(listOf("a", "[g+]", "d", "[h+]"), shown(NavRows.topLevel(NavRows.of(entries, setOf("g")))))
    }

    @Test
    fun `a list dragged under an open group goes in it`() {
        val rows = NavRows.move(NavRows.of(entries, emptySet()), "a", "g")!!
        assertEquals(listOf("[g]", "a/g", "b/g", "c/g", "d", "[h]", "e/h"), shown(rows))
        assertEquals(NavPlace("g", 0), NavRows.placeOf(rows, "a"))
    }

    @Test
    fun `a list dragged after a collapsed group stays at the top level`() {
        val rows = NavRows.move(NavRows.of(entries, setOf("g")), "a", "g")!!
        assertEquals(listOf("[g+]", "a", "d", "[h]", "e/h"), shown(rows))
        assertEquals(NavPlace(null, 1), NavRows.placeOf(rows, "a"))
    }

    @Test
    fun `a list dragged out of a group goes to the top level`() {
        val rows = NavRows.move(NavRows.of(entries, emptySet()), "b", "d")!!
        assertEquals(listOf("a", "[g]", "c/g", "d", "b", "[h]", "e/h"), shown(rows))
        assertEquals(NavPlace(null, 3), NavRows.placeOf(rows, "b"))
    }

    @Test
    fun `after the last list of a group a list stays in it only when it came from there`() {
        val start = NavRows.of(entries, emptySet())
        // d is right after the last list of g, at the top level.
        assertEquals(NavPlace(null, 2), NavRows.placeOf(start, "d"))
        // Up past c it goes into g, and back down where it was it stays in g.
        val inside = NavRows.move(start, "d", "c")!!
        assertEquals(listOf("a", "[g]", "b/g", "d/g", "c/g", "[h]", "e/h"), shown(inside))
        val back = NavRows.move(inside, "d", "c")!!
        assertEquals(listOf("a", "[g]", "b/g", "c/g", "d/g", "[h]", "e/h"), shown(back))
        assertEquals(NavPlace("g", 2), NavRows.placeOf(back, "d"))
        // Down into h and back up where it was, it is at the top level again.
        val inH = NavRows.move(start, "d", "h")!!
        assertEquals(listOf("a", "[g]", "b/g", "c/g", "[h]", "d/h", "e/h"), shown(inH))
        val again = NavRows.move(inH, "d", "h")!!
        assertEquals(shown(start), shown(again))
        assertEquals(NavRows.placeOf(start, "d"), NavRows.placeOf(again, "d"))
        // From inside g to its end: still in g.
        assertEquals(listOf("a", "[g]", "c/g", "b/g", "d", "[h]", "e/h"), shown(NavRows.move(start, "b", "c")!!))
    }

    @Test
    fun `right under an open group without lists a list goes in it`() {
        val rows = listOf(NavRow.OfList(list("a"), null), NavRow.OfGroup(group("g"), open = true))
        val moved = NavRows.move(rows, "a", "g")!!
        assertEquals(listOf("[g]", "a/g"), shown(moved))
        assertEquals(NavPlace("g", 0), NavRows.placeOf(moved, "a"))
    }

    @Test
    fun `a row that is not there moves nothing`() {
        assertNull(NavRows.move(NavRows.of(entries, emptySet()), "d", "x"))
    }

    @Test
    fun `a group goes among the others at the top level`() {
        val rows = NavRows.move(NavRows.topLevel(NavRows.of(entries, emptySet())), "h", "g")!!
        assertEquals(listOf("a", "[h+]", "[g+]", "d"), shown(rows))
        assertEquals(NavPlace(null, 1), NavRows.placeOf(rows, "h"))
        assertEquals(NavPlace(null, 3), NavRows.placeOf(NavRows.of(entries, emptySet()), "h"))
    }

    @Test
    fun `a list's place counts only the others of its group, or of the top level`() {
        val rows = NavRows.of(entries, emptySet())
        assertEquals(NavPlace(null, 0), NavRows.placeOf(rows, "a"))
        assertEquals(NavPlace("g", 1), NavRows.placeOf(rows, "c"))
        assertEquals(NavPlace(null, 2), NavRows.placeOf(rows, "d"))
        assertEquals(NavPlace("h", 0), NavRows.placeOf(rows, "e"))
        assertNull(NavRows.placeOf(rows, "x"))
    }
}
