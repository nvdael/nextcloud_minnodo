package nu.vandael.minnodo.model

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.Locale

class OverviewTest {
    private val today = "2026-12-15"

    private fun overviewOf(
        view: View,
        today: String = this.today,
    ) = Overview(view, "anna", today, "UTC", 1, Sorting.titleOrder(Locale.ENGLISH))

    private fun inMyDay(
        taskId: String,
        position: String?,
        date: String = today,
    ) = taskId to TaskPref(taskId, myDayDate = date, myDayPosition = position)

    @Test
    fun `searches by list in the navigation's order, each in its own order with the completed tasks apart`() {
        val tasks =
            listOf(
                aTask("t1", "l1", title = "Oat milk").copy(position = "a1"),
                aTask("t2", "l1", title = "Almond milk").copy(position = "a2"),
                aTask("t3", "l1", title = "Milk powder", completedAt = "2026-12-14T09:00:00.000Z"),
                aTask("t4", "l2", title = "Milk the cow"),
                aTask("t5", "l2", title = "Feed the cow"),
            )
        val view =
            View(
                lists = mapOf("l1" to aList("l1", name = "Groceries"), "l2" to aList("l2", name = "Farm")),
                tasks = tasks.associateBy { it.id },
                listPrefs = mapOf("l1" to ListPref("l1", sortBy = "title", position = "a1"), "l2" to ListPref("l2", position = "a0")),
            )
        val found = overviewOf(view).search("milk")
        assertEquals(listOf("l2", "l1"), found.map { it.list.id })
        assertEquals(listOf("t4"), found[0].open.map { it.id })
        assertEquals(listOf("t2", "t1"), found[1].open.map { it.id })
        assertEquals(listOf("t3"), found[1].completed.map { it.id })
        assertEquals(emptyList<Search.Result>(), overviewOf(view).search(" "))
    }

    @Test
    fun `sorts a list and a smart list as the user chose, starred on top only in the own order`() {
        val tasks =
            listOf(
                aTask("t1", "l1", title = "cherry").copy(position = "a1"),
                aTask("t2", "l1", title = "apple", important = true).copy(position = "a2"),
                aTask("t3", "l1", title = "Banana").copy(position = "a3"),
            )
        val view =
            View(
                lists = mapOf("l1" to aList("l1", isDefault = true)),
                tasks = tasks.associateBy { it.id },
                taskPrefs = mapOf(inMyDay("t1", "a1"), inMyDay("t3", "a2")),
                listPrefs = mapOf("l1" to ListPref("l1", sortBy = "title")),
            )
        assertEquals(listOf("t2", "t3", "t1"), overviewOf(view).openTasksOf("l1").map { it.id })
        val reversed = view.copy(listPrefs = mapOf("l1" to ListPref("l1", sortBy = "title", sortReversed = true)))
        assertEquals(listOf("t1", "t3", "t2"), overviewOf(reversed).openTasksOf("l1").map { it.id })
        val manual = view.copy(listPrefs = emptyMap())
        assertEquals(listOf("t2", "t1", "t3"), overviewOf(manual).openTasksOf("l1").map { it.id })

        assertEquals(listOf("t1", "t3"), overviewOf(view).myDay.open.map { it.id })
        val byTitle = view.copy(settings = mapOf("myDaySortBy" to Setting("myDaySortBy", JsonPrimitive("title"))))
        assertEquals(SortBy.TITLE to false, overviewOf(byTitle).sortOf(SmartLists.SmartList.MY_DAY))
        assertEquals(listOf("t3", "t1"), overviewOf(byTitle).myDay.open.map { it.id })
    }

    @Test
    fun `follows the settings, the defaults for those never changed`() {
        val view =
            View(
                lists = mapOf("l1" to aList("l1", isDefault = true)),
                tasks =
                listOf(aTask("t1", "l1").copy(position = "a1"), aTask("t2", "l1", important = true).copy(position = "a2")).associateBy { it.id },
                settings = mapOf("starredToTop" to Setting("starredToTop", JsonPrimitive(false))),
            )
        val overview = overviewOf(view)
        assertFalse(overview.settings.starredToTop)
        assertTrue(overview.settings.confirmDelete)
        assertEquals(listOf("t1", "t2"), overview.openTasksOf("l1").map { it.id })
        assertEquals(2, overview.openCount("l1"))
        assertEquals(0, overview.openCount("l2"))
    }

    @Test
    fun `empties My Day after midnight, and suggests what was in it`() {
        val view =
            View(
                lists = mapOf("l1" to aList("l1", isDefault = true)),
                tasks = mapOf("t1" to aTask("t1", "l1")),
                taskPrefs = mapOf(inMyDay("t1", "a0", date = "2026-12-15")),
            )
        assertEquals(listOf("t1"), overviewOf(view, today = "2026-12-15").myDay.open.map { it.id })
        val tomorrow = overviewOf(view, today = "2026-12-16")
        assertEquals(emptyList<Task>(), tomorrow.myDay.open)
        assertFalse(tomorrow.isInMyDay("t1"))
        val suggestions = tomorrow.suggestions(Instant.parse("2026-12-16T08:00:00Z"))
        assertEquals(listOf("t1"), suggestions.single { it.group == SmartLists.SuggestionGroup.EARLIER_IN_MY_DAY }.tasks.map { it.id })
    }

    @Test
    fun `lists the categories by name and shows a name without a category in gray`() {
        val view =
            View(
                categories =
                mapOf(
                    "c1" to Category("c1", name = "work", color = "teal"),
                    "c2" to Category("c2", name = "Errands", color = "red"),
                ),
            )
        val overview = overviewOf(view)
        assertEquals(listOf("Errands", "work"), overview.categories.map { it.name })
        assertEquals("teal", overview.categoryColor("Work"))
        assertEquals("gray", overview.categoryColor("Home"))
        assertFalse(overview.isCategoryNameFree("WORK"))
        assertTrue(overview.isCategoryNameFree("WORK", categoryId = "c1"))
        assertTrue(overview.isCategoryNameFree("Home"))
    }

    @Test
    fun `knows which lists the user owns, and the steps and files of a task`() {
        val view =
            View(
                lists = mapOf("l1" to aList("l1", isDefault = true), "l2" to aList("l2", ownerId = "bram")),
                tasks = mapOf("t1" to aTask("t1", "l1"), "t2" to aTask("t2", "l1")),
                steps = listOf(aStep("s1", "t1", done = true).copy(position = "a1"), aStep("s2", "t1").copy(position = "a0")).associateBy { it.id },
                attachments =
                listOf(
                    anAttachment("f2", "t1").copy(createdAt = "2026-12-14T10:00:00.000Z"),
                    anAttachment("f1", "t1").copy(createdAt = "2026-12-14T09:00:00.000Z"),
                ).associateBy { it.id },
                people = mapOf("bram" to "Bram"),
            )
        val overview = overviewOf(view)
        assertTrue(overview.isOwner("l1"))
        assertFalse(overview.isOwner("l2"))
        assertEquals(listOf("s2", "s1"), overview.stepsOf("t1").map { it.id })
        assertEquals(Lists.StepCount(done = 1, total = 2), overview.stepCount("t1"))
        assertNull(overview.stepCount("t2"))
        assertTrue(overview.hasAttachments("t1"))
        assertFalse(overview.hasAttachments("t2"))
        // The oldest first.
        assertEquals(listOf("f1", "f2"), overview.attachmentsOf("t1").map { it.id })
        assertEquals(emptyList<Attachment>(), overview.attachmentsOf("t2"))
        assertEquals("Bram", overview.personName("bram"))
        assertEquals("carl", overview.personName("carl"))
    }

    @Test
    fun `knows which lists are shared, not counting who left`() {
        val view =
            View(
                lists = mapOf("l1" to aList("l1", isDefault = true), "l2" to aList("l2"), "l3" to aList("l3")),
                members =
                listOf(
                    aMember("m1", "l2", principal = "dirk", seq = 2),
                    aMember("m2", "l2", principal = "bram"),
                    aMember("m3", "l3", principal = "carl").copy(state = "left"),
                ).associateBy { it.id },
            )
        val overview = overviewOf(view)
        assertEquals(listOf("bram", "dirk"), overview.membersOf("l2").map { it.principal })
        assertTrue(overview.isShared("l2"))
        assertFalse(overview.isShared("l3"))
        assertFalse(overview.isShared("l1"))
    }

    @Test
    fun `finds the places in the navigation, and the group a list shows in`() {
        val view =
            View(
                lists = listOf(aList("l1", isDefault = true), aList("l2"), aList("l3"), aList("l4")).associateBy { it.id },
                listPrefs =
                listOf(
                    ListPref("l2", groupId = "g1", position = "a0"),
                    ListPref("l3", position = "a2"),
                    // A group that is gone leaves its list at the top level.
                    ListPref("l4", groupId = "gone"),
                ).associateBy { it.listId },
                listGroups = mapOf("g1" to ListGroup("g1", name = "Home", position = "a1")),
            )
        val overview = overviewOf(view)
        assertEquals(listOf(Navigation.Placed("g1", "a1"), Navigation.Placed("l3", "a2"), Navigation.Placed("l4", null)), overview.placesIn(null))
        assertEquals(listOf(Navigation.Placed("l2", "a0")), overview.placesIn("g1"))
        assertEquals("g1", overview.groupOf("l2")?.id)
        assertNull(overview.groupOf("l4"))
        assertEquals(listOf("l1", "l2", "l3", "l4"), overview.lists.map { it.id })
        assertEquals("l1", overview.defaultList?.id)
    }
}
