package nu.vandael.minnodo.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationTest {
    private fun prefsOf(vararg prefs: ListPref) = prefs.associateBy { it.listId }

    /** The navigation as IDs: a list as its ID, a group as its ID with its lists. */
    private fun shape(navigation: Navigation): List<Any> = navigation.entries.map {
        when (it) {
            is Navigation.Entry.OfList -> it.list.id
            is Navigation.Entry.OfGroup -> it.group.id to it.lists.map { list -> list.id }
        }
    }

    @Test
    fun `puts the default list apart, then the lists as they were made when none was moved`() {
        val navigation =
            Navigation.of(
                listOf(
                    aList("b").copy(createdAt = "2026-12-14T09:02:00.000Z"),
                    aList("a").copy(createdAt = "2026-12-14T09:03:00.000Z"),
                    aList("d", isDefault = true).copy(createdAt = "2026-12-14T09:05:00.000Z"),
                    aList("c").copy(createdAt = "2026-12-14T09:02:00.000Z"),
                ),
                emptyMap(),
                emptyList(),
            )
        assertEquals("d", navigation.defaultList?.id)
        assertEquals(listOf("b", "c", "a"), shape(navigation))
        assertEquals(listOf("d", "b", "c", "a"), navigation.listsInOrder().map { it.id })
    }

    @Test
    fun `orders lists and groups by position, those never moved after them, and lists in their group`() {
        val navigation =
            Navigation.of(
                listOf(
                    aList("tasks", isDefault = true),
                    aList("new").copy(createdAt = "2026-12-14T10:00:00.000Z"),
                    aList("moved"),
                    aList("home1"),
                    aList("home2"),
                    aList("lost"),
                ),
                prefsOf(
                    ListPref("moved", position = "a2"),
                    ListPref("home1", groupId = "home", position = "a5"),
                    ListPref("home2", groupId = "home", position = "a1"),
                    // A group that is gone leaves its lists at the top level.
                    ListPref("lost", groupId = "gone", position = "a0"),
                ),
                listOf(ListGroup("home", position = "a1"), ListGroup("empty", position = "a3")),
            )
        assertEquals(listOf("lost", "home" to listOf("home2", "home1"), "moved", "empty" to emptyList<String>(), "new"), shape(navigation))
        assertEquals(listOf("tasks", "lost", "home2", "home1", "moved", "new"), navigation.listsInOrder().map { it.id })
    }

    @Test
    fun `puts an item between its neighbours and changes nothing else`() {
        val others = listOf(Navigation.Placed("a", "a0"), Navigation.Placed("b", "a1"))
        val start = Navigation.placeAt(others, 0)
        assertTrue(start.position < "a0")
        assertEquals(emptyMap<String, String>(), start.others)
        val middle = Navigation.placeAt(others, 1).position
        assertTrue(middle > "a0" && middle < "a1")
        assertTrue(Navigation.placeAt(others, 2).position > "a1")
    }

    @Test
    fun `gives items that were never moved a position when the item goes after them`() {
        val others = listOf(Navigation.Placed("a", "a0"), Navigation.Placed("b", null), Navigation.Placed("c", null))
        val result = Navigation.placeAt(others, 2)
        assertEquals(listOf("b"), result.others.keys.toList())
        val b = result.others.getValue("b")
        assertTrue(b > "a0")
        assertTrue(result.position > b)

        // Before them, they can stay as they are: they come after every item with a position.
        assertEquals(emptyMap<String, String>(), Navigation.placeAt(others, 1).others)
    }

    @Test
    fun `finds room after the first of two equal positions`() {
        assertTrue(Navigation.between("a1", "a1") > "a1")
        assertEquals("a0", Navigation.between(null, null))
    }
}
