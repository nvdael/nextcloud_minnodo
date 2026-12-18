package nu.vandael.minnodo.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import nu.vandael.minnodo.model.SmartLists.SmartList
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class SmartListsTest {
    private val testdata = testdata("smart-lists.json")
    private val taskDefaults = testdata.getValue("taskDefaults").jsonObject

    /** The data of a case, with the defaults of the test data for the fields a task leaves out. */
    private fun dataOf(case: JsonObject): SmartLists.Data {
        val settings = case["settings"]?.jsonObject
        val defaults = Settings()
        return SmartLists.Data(
            lists =
            case.cases("lists").map {
                aList(it.getValue("id").jsonPrimitive.content, isDefault = it["isDefault"]?.jsonPrimitive?.boolean ?: false)
            },
            tasks = case.cases("tasks").map { MinnodoJson.decodeFromJsonElement(Task.serializer(), JsonObject(taskDefaults + it)) },
            taskPrefs =
            case
                .cases("taskPrefs")
                .map { MinnodoJson.decodeFromJsonElement(TaskPref.serializer(), it) }
                .associateBy { it.taskId },
            today = case.getValue("today").jsonPrimitive.content,
            timeZone = case.stringOrNull("timeZone") ?: "UTC",
            firstDayOfWeek = case.getValue("firstDayOfWeek").jsonPrimitive.int,
            userId = case.getValue("userId").jsonPrimitive.content,
            starredToTop = settings?.get("starredToTop")?.jsonPrimitive?.boolean ?: defaults.starredToTop,
            dueTodayInMyDay = settings?.get("dueTodayInMyDay")?.jsonPrimitive?.boolean ?: defaults.dueTodayInMyDay,
        )
    }

    private fun ids(tasks: List<Task>) = tasks.map { it.id }

    /** Task IDs per group, every group included, as the test data has them. */
    private fun <G : Enum<G>> byGroup(
        all: List<G>,
        groups: List<SmartLists.Group<G>>,
    ): Map<String, List<String>> = all.associate { group -> camelCase(group.name) to ids(groups.firstOrNull { it.group == group }?.tasks.orEmpty()) }

    private fun JsonObject.byKey() = mapValues { it.value.strings() }

    private fun JsonObject.byList(key: String) = getValue(key).jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].strings() }

    @Test
    fun `shows the tasks of the shared cases`() {
        for (case in testdata.cases("cases")) {
            val name = case.getValue("name").jsonPrimitive.content
            val data = dataOf(case)
            val expected = case.getValue("expect").jsonObject
            expected["myDay"]?.let { assertEquals(name, it.strings(), ids(SmartLists.myDay(data).open)) }
            expected["myDayCompleted"]?.let { assertEquals(name, it.strings(), ids(SmartLists.myDay(data).completed)) }
            expected["important"]?.let { assertEquals(name, it.strings(), ids(SmartLists.important(data))) }
            expected["assignedToMe"]?.let { assertEquals(name, it.strings(), ids(SmartLists.assignedToMe(data))) }
            expected["planned"]?.let {
                assertEquals(name, it.jsonObject.byKey(), byGroup(SmartLists.PlannedGroup.entries, SmartLists.planned(data)))
            }
            for ((filterName, filterIds) in expected["plannedFilters"]?.jsonObject.orEmpty()) {
                val filter = SmartLists.PlannedFilter.entries.single { camelCase(it.name) == filterName }
                assertEquals("$name: $filterName", filterIds.strings(), SmartLists.planned(data, filter).flatMap { ids(it.tasks) })
            }
            if ("all" in expected) {
                assertEquals(name, expected.byList("all"), SmartLists.all(data).map { it.group.id to ids(it.tasks) })
            }
            if ("completed" in expected) {
                assertEquals(name, expected.byList("completed"), SmartLists.completed(data).map { it.group.id to ids(it.tasks) })
            }
            expected["suggestions"]?.let {
                val now = Instant.parse(case.getValue("now").jsonPrimitive.content)
                assertEquals(name, it.jsonObject.byKey(), byGroup(SmartLists.SuggestionGroup.entries, SmartLists.suggestions(data, now)))
            }
        }
    }

    @Test
    fun `shows My Day, Important, Planned and Assigned to me by default`() {
        assertEquals(
            listOf(SmartList.MY_DAY, SmartList.IMPORTANT, SmartList.PLANNED, SmartList.ASSIGNED),
            SmartLists.shown(Settings(), { false }, null),
        )
    }

    @Test
    fun `follows the settings, and keeps the open smart list`() {
        val settings = Settings(showPlanned = false, showAll = true, showCompleted = true)
        assertEquals(
            listOf(SmartList.MY_DAY, SmartList.IMPORTANT, SmartList.ASSIGNED, SmartList.ALL, SmartList.COMPLETED),
            SmartLists.shown(settings, { false }, null),
        )
        assertEquals(SmartList.entries, SmartLists.shown(settings, { false }, SmartList.PLANNED))
    }

    @Test
    fun `hides empty smart lists with the setting, but never My Day or the open one`() {
        val settings = Settings(autoHideEmptySmartLists = true)
        val isEmpty = { smartList: SmartList -> smartList != SmartList.PLANNED }
        assertEquals(listOf(SmartList.MY_DAY, SmartList.PLANNED), SmartLists.shown(settings, isEmpty, null))
        assertEquals(listOf(SmartList.MY_DAY, SmartList.IMPORTANT, SmartList.PLANNED), SmartLists.shown(settings, isEmpty, SmartList.IMPORTANT))
    }

    @Test
    fun `takes the sort choice of a smart list from the settings`() {
        val settings = Settings(importantSortBy = SortBy.TITLE, importantSortReversed = true)
        assertEquals(SortBy.TITLE to true, SmartLists.sortOf(SmartList.IMPORTANT, settings))
        assertEquals(SortBy.MANUAL to false, SmartLists.sortOf(SmartList.MY_DAY, settings))
        assertEquals(null, SmartLists.sortOf(SmartList.PLANNED, settings))
    }
}
