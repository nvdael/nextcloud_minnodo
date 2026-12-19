package nu.vandael.minnodo.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import nu.vandael.minnodo.data.account.Account
import nu.vandael.minnodo.data.api.MinnodoApi
import nu.vandael.minnodo.data.api.minnodoHttpClient
import nu.vandael.minnodo.model.Attachment
import nu.vandael.minnodo.model.Category
import nu.vandael.minnodo.model.Changes
import nu.vandael.minnodo.model.ListGroup
import nu.vandael.minnodo.model.ListPref
import nu.vandael.minnodo.model.Mutation
import nu.vandael.minnodo.model.Navigation
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Repeat
import nu.vandael.minnodo.model.Repeats
import nu.vandael.minnodo.model.Setting
import nu.vandael.minnodo.model.SmartLists.PlannedFilter
import nu.vandael.minnodo.model.SmartLists.SmartList
import nu.vandael.minnodo.model.SortBy
import nu.vandael.minnodo.model.Sorting
import nu.vandael.minnodo.model.Step
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.model.TaskPref
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** The actions of the screens, as the web client's store has them (nextcloud/src/store/sync.test.ts). */
class ActionsTest {
    private val server = FakeServer()
    private val local = MemoryStore()
    private val defaultList = list("l1").copy(name = "Tasks", isDefault = true)

    @get:Rule
    val temp = TemporaryFolder()

    @After
    fun closeServer() = server.close()

    /** A session that has synced these rows; it sends only when a test syncs. */
    private fun sessionWith(changes: Changes): Session = runBlocking {
        server.pages += changes.copy(cursor = "c1", serverTime = FakeServer.SERVER_TIME)
        Session(
            account = Account("a1", server.address, "anna", "anna", "Anna"),
            api = MinnodoApi(minnodoHttpClient("Minnodo Test (Android)"), server.loginFor()),
            local = local,
            files = AttachmentFiles(temp.newFolder(), temp.newFolder()),
            onUnauthorized = {},
            now = { NOW },
            sendDelayMillis = 600_000,
            zone = { ZoneId.of("UTC") },
            compareTitles = Sorting.titleOrder(Locale.ENGLISH),
        ).also { it.sync() }
    }

    private fun rows(
        lists: List<TaskList> = listOf(defaultList),
        tasks: List<Task> = emptyList(),
        steps: List<Step> = emptyList(),
        taskPrefs: List<TaskPref> = emptyList(),
        listPrefs: List<ListPref> = emptyList(),
        listGroups: List<ListGroup> = emptyList(),
        categories: List<Category> = emptyList(),
        settings: List<Setting> = emptyList(),
        attachments: List<Attachment> = emptyList(),
        firstDayOfWeek: Int = 1,
    ) = Changes(
        cursor = "",
        firstDayOfWeek = firstDayOfWeek,
        lists = lists,
        tasks = tasks,
        steps = steps,
        taskPrefs = taskPrefs,
        listPrefs = listPrefs,
        listGroups = listGroups,
        categories = categories,
        settings = settings,
        attachments = attachments,
    )

    /** What the screens would show now. */
    private val Session.seen: Overview get() = Overview(view.value, "anna", TODAY, "UTC", 1, Sorting.titleOrder(Locale.ENGLISH))

    /** Sends what is waiting and returns every mutation the server got. */
    private fun Session.sent(): List<Mutation> = runBlocking {
        sync()
        server.batches.flatten()
    }

    private fun aTask(
        id: String,
        listId: String = "l1",
        position: String = "a0",
    ) = task(id, listId).copy(position = position)

    private fun inMyDay(
        taskId: String,
        position: String?,
    ) = TaskPref(taskId, myDayDate = TODAY, myDayPosition = position, seq = 2)

    private fun Overview.ids(listId: String) = openTasksOf(listId).map { it.id }

    @Test
    fun `deletes a list with its tasks, and only sends the deletion of the list`() = runBlocking {
        val session = sessionWith(rows(lists = listOf(defaultList, list("l2")), tasks = listOf(aTask("t1", "l2"))))
        session.deleteList("l2")
        assertEquals(listOf("l1"), session.seen.lists.map { it.id })
        assertEquals(emptyList<Task>(), session.seen.openTasksOf("l2"))
        val sent = session.sent().single()
        assertEquals(Triple("list", Mutation.DELETE, "l2"), Triple(sent.type, sent.op, sent.id))
        session.close()
    }

    @Test
    fun `stamps each mutation with a later clock, and completes a task before its clock`() = runBlocking {
        val session = sessionWith(rows(tasks = listOf(aTask("t1"))))
        session.setImportant("t1", true)
        session.setCompleted("t1", true)
        val (first, second) = session.sent()
        assertTrue(first.clock >= SERVER_MILLIS)
        assertTrue(second.clock > first.clock)
        assertTrue(Instant.parse(second.fields!!.getValue("completedAt").jsonPrimitive.content).toEpochMilli() < second.clock)
        session.close()
    }

    @Test
    fun `changes the title, the note and the due date of a task`() = runBlocking {
        val session = sessionWith(rows(tasks = listOf(aTask("t1"))))
        session.renameTask("t1", "Oat milk")
        session.setNote("t1", "The one in the blue carton")
        session.setDueDate("t1", "2026-12-15")
        val task = session.seen.task("t1")!!
        assertEquals(Triple("Oat milk", "The one in the blue carton", "2026-12-15"), Triple(task.title, task.note, task.dueDate))
        session.setDueDate("t1", null)
        assertNull(session.seen.task("t1")?.dueDate)
        session.close()
    }

    @Test
    fun `creates the next task when a repeating task is completed, once, with its steps unticked`() = runBlocking {
        val weekly = Repeat("weekly", 1)
        val session =
            sessionWith(
                rows(
                    tasks = listOf(aTask("t1", position = "a3").copy(title = "Bins", dueDate = "2026-12-15", repeat = weekly)),
                    steps = listOf(step("s1", "t1").copy(title = "Oat", done = true), step("s2", "t1").copy(title = "Soy", position = "a1")),
                ),
            )
        session.setCompleted("t1", true)
        session.setCompleted("t1", false)
        session.setCompleted("t1", true)

        val nextId = Repeats.nextTaskId("t1")
        val seen = session.seen
        assertEquals(listOf(nextId), seen.ids("l1"))
        val next = seen.task(nextId)!!
        assertEquals(listOf("Bins", "a3", "2026-12-22", "t1"), listOf(next.title, next.position, next.dueDate, next.previousId))
        assertEquals(weekly, next.repeat)
        assertNull(next.completedAt)
        assertEquals(listOf("t1"), seen.completedTasksOf("l1").map { it.id })
        assertEquals(
            listOf(Triple(Repeats.nextStepId(nextId, "s1"), "Oat", false), Triple(Repeats.nextStepId(nextId, "s2"), "Soy", false)),
            seen.stepsOf(nextId).map { Triple(it.id, it.title, it.done) },
        )
        assertEquals(1, session.sent().count { it.id == nextId })
        session.close()
    }

    @Test
    fun `sets and removes a reminder in the phone's time zone, and moves it to the next task of a repeating task`() = runBlocking {
        val session =
            sessionWith(
                rows(
                    tasks = listOf(aTask("t1").copy(dueDate = "2027-03-23", repeat = Repeat("weekly", 1)), aTask("t2")),
                    taskPrefs = listOf(TaskPref("t1", reminderAt = "2027-03-23T08:00:00.000Z", reminderTimeZone = "Europe/Amsterdam", seq = 1)),
                ),
            )
        session.setReminder("t2", "2027-01-04T08:00:00.000Z")
        assertEquals("2027-01-04T08:00:00.000Z", session.seen.reminderAt("t2"))
        session.setReminder("t2", null)
        assertNull(session.seen.reminderAt("t2"))
        assertEquals(listOf("t1"), session.seen.planned.flatMap { group -> group.tasks.map { it.id } })

        // 09:00 in Amsterdam stays 09:00 after the change to summer time on 28 March.
        session.setCompleted("t1", true)
        assertEquals("2027-03-30T07:00:00.000Z", session.seen.reminderAt(Repeats.nextTaskId("t1")))

        val reminder = session.sent().first { it.id == "t2" }
        assertEquals(JsonPrimitive("UTC"), reminder.fields?.get("reminderTimeZone"))
        session.close()
    }

    @Test
    fun `adds a task with a reminder, and with the due date and the repeat set in the bar`() = runBlocking {
        val session = sessionWith(rows(firstDayOfWeek = 0))
        val reminded = session.addTask("l1", "Call Bram", NewTask(reminderAt = "2027-01-04T08:00:00.000Z"))
        val weekly = session.addTask("l1", "Bins out", NewTask(repeat = Repeat("weekly", 1)))
        val dated = session.addTask("l1", "Call Bram", NewTask(dueDate = "2026-12-24", repeat = Repeat("yearly", 1)))
        session.addTaskInSmartList(SmartList.PLANNED, "Buy a tree", NewTask(dueDate = "2026-12-20"))

        val seen = session.seen
        assertEquals("2027-01-04T08:00:00.000Z", seen.reminderAt(reminded))
        assertEquals(TODAY, seen.task(weekly)?.dueDate)
        assertEquals(Repeat("weekly", 1, weekStart = "su"), seen.task(weekly)?.repeat)
        assertEquals("2026-12-24", seen.task(dated)?.dueDate)
        assertEquals(Repeat("yearly", 1), seen.task(dated)?.repeat)
        assertEquals("2026-12-20", seen.openTasksOf("l1").single { it.title == "Buy a tree" }.dueDate)
        session.close()
    }

    @Test
    fun `adds steps at the bottom, ticks, renames, moves and deletes them`() = runBlocking {
        val session = sessionWith(rows(tasks = listOf(aTask("t1"))))
        val first = session.addStep("t1", "Oat")
        val second = session.addStep("t1", "Soy")
        session.setStepDone(first, true)
        session.renameStep(second, "Soy milk")
        assertEquals(listOf("Oat" to true, "Soy milk" to false), session.seen.stepsOf("t1").map { it.title to it.done })
        session.moveStep(second, 0)
        assertEquals(listOf(second, first), session.seen.stepsOf("t1").map { it.id })

        session.deleteStep(first)
        assertEquals(listOf(second), session.seen.stepsOf("t1").map { it.id })
        session.deleteStep(second)
        assertNull(session.seen.stepCount("t1"))
        session.close()
    }

    @Test
    fun `promotes a step to a task at the bottom of its task's list, also with new tasks on top`() = runBlocking {
        val session =
            sessionWith(
                rows(
                    tasks = listOf(aTask("t1", position = "a5")),
                    steps = listOf(step("s1", "t1").copy(title = "Call the plumber", done = true)),
                    settings = listOf(Setting("addToTop", JsonPrimitive(true), 3)),
                ),
            )
        val id = session.promoteStep("s1")!!
        val task = session.seen.task(id)!!
        assertEquals(listOf("l1", "Call the plumber", "a6"), listOf(task.listId, task.title, task.position))
        assertNull(task.completedAt)
        assertEquals(emptyList<Step>(), session.seen.stepsOf("t1"))
        assertNull(session.promoteStep("s1"))
        session.close()
    }

    @Test
    fun `makes a task due today when it gets a repeat, and stops the repeat without a due date`() = runBlocking {
        val session = sessionWith(rows(tasks = listOf(aTask("t1"), aTask("t2").copy(dueDate = "2026-12-19")), firstDayOfWeek = 0))
        session.setRepeat("t1", Repeat("daily", 1))
        assertEquals(Repeat("daily", 1) to TODAY, session.seen.task("t1")?.let { it.repeat to it.dueDate })
        session.setDueDate("t1", null)
        assertEquals(null to null, session.seen.task("t1")?.let { it.repeat to it.dueDate })

        // A weekly repeat gets the user's first day of the week.
        session.setRepeat("t2", Repeat("weekly", 2, weekdays = listOf("sa", "su")))
        assertEquals(Repeat("weekly", 2, weekdays = listOf("sa", "su"), weekStart = "su"), session.seen.task("t2")?.repeat)
        session.setRepeat("t2", Repeat("monthly", 1))
        assertEquals(Repeat("monthly", 1), session.seen.task("t2")?.repeat)
        assertEquals("2026-12-19", session.seen.task("t2")?.dueDate)
        session.close()
    }

    @Test
    fun `adds tasks to My Day at the bottom, and removes them`() = runBlocking {
        val session = sessionWith(rows(tasks = listOf(aTask("t1"), aTask("t2")), taskPrefs = listOf(inMyDay("t1", "a5"))))
        session.addToMyDay("t2")
        assertEquals(listOf("t1", "t2"), session.seen.myDay.open.map { it.id })
        assertTrue(session.seen.isInMyDay("t2"))
        assertTrue(session.seen.view.taskPrefs.getValue("t2").myDayPosition!! > "a5")

        session.removeFromMyDay("t1")
        assertEquals(listOf("t2"), session.seen.myDay.open.map { it.id })
        assertFalse(session.seen.isInMyDay("t1"))
        val sent = session.sent().first()
        assertEquals(listOf("taskPref", "t2", TODAY), listOf(sent.type, sent.id, sent.fields?.get("myDayDate")?.jsonPrimitive?.content))
        session.close()
    }

    @Test
    fun `adds a task typed in a smart list to Tasks, with the smart list's property`() = runBlocking {
        val session = sessionWith(rows(lists = listOf(defaultList, list("l2"))))
        session.addTaskInSmartList(SmartList.MY_DAY, "Call the plumber")
        session.addTaskInSmartList(SmartList.IMPORTANT, "File taxes")
        session.addTaskInSmartList(SmartList.PLANNED, "Bins out")
        session.addTaskInSmartList(SmartList.ASSIGNED, "Book a table")

        val seen = session.seen
        assertEquals(listOf("File taxes", "Call the plumber", "Bins out", "Book a table"), seen.openTasksOf("l1").map { it.title })
        assertEquals(listOf("Call the plumber"), seen.myDay.open.map { it.title })
        assertEquals(listOf("File taxes"), seen.important.map { it.title })
        assertEquals(listOf("Bins out"), seen.planned(PlannedFilter.TODAY).flatMap { group -> group.tasks.map { it.title } })
        assertEquals(listOf("Book a table"), seen.assignedToMe.map { it.title })
        session.close()
    }

    @Test
    fun `follows the settings for new tasks and for starred tasks`() = runBlocking {
        val session =
            sessionWith(
                rows(
                    tasks = listOf(aTask("t1", position = "a1"), aTask("t2", position = "a2").copy(important = true)),
                    taskPrefs = listOf(inMyDay("t1", "a1")),
                    settings = listOf(Setting("addToTop", JsonPrimitive(true), 3), Setting("starredToTop", JsonPrimitive(false), 4)),
                ),
            )
        assertEquals(listOf("t1", "t2"), session.seen.ids("l1"))
        val added = session.addTask("l1", "Bread")
        assertEquals(added, session.seen.ids("l1").first())
        session.addTaskInSmartList(SmartList.MY_DAY, "Butter")
        assertEquals("Butter", session.seen.myDay.open.first().title)

        session.setSetting("starredToTop", true)
        assertTrue(session.seen.settings.starredToTop)
        assertEquals("t2", session.seen.ids("l1").first())
        val setting = session.sent().single { it.type == "setting" }
        assertEquals(listOf("starredToTop", JsonPrimitive(true)), listOf(setting.id, setting.fields?.get("value")))
        session.close()
    }

    @Test
    fun `sorts a list and a smart list as the user chose`() = runBlocking {
        val session =
            sessionWith(
                rows(
                    tasks =
                    listOf(
                        aTask("t1", position = "a1").copy(title = "cherry"),
                        aTask("t2", position = "a2").copy(title = "apple", important = true),
                        aTask("t3", position = "a3").copy(title = "Banana"),
                    ),
                    taskPrefs = listOf(inMyDay("t1", "a1"), inMyDay("t3", "a2")),
                ),
            )
        session.setSort("l1", SortBy.TITLE)
        assertEquals(listOf("t2", "t3", "t1"), session.seen.ids("l1"))
        session.setSort("l1", SortBy.TITLE, reversed = true)
        assertEquals(listOf("t1", "t3", "t2"), session.seen.ids("l1"))
        session.setSort("l1", SortBy.MANUAL)
        assertEquals(listOf("t2", "t1", "t3"), session.seen.ids("l1"))

        session.setSort(SmartList.MY_DAY, SortBy.TITLE)
        assertEquals(SortBy.TITLE to false, session.seen.sortOf(SmartList.MY_DAY))
        assertEquals(listOf("t3", "t1"), session.seen.myDay.open.map { it.id })
        // Planned has no sort choice.
        session.setSort(SmartList.PLANNED, SortBy.TITLE)
        assertEquals(listOf("listPref", "listPref", "listPref", "setting", "setting"), session.sent().map { it.type })

        session.setShowCompleted("l1", false)
        assertFalse(session.seen.listPref("l1").showCompleted)
        session.close()
    }

    @Test
    fun `drags tasks within their list, in My Day, and to another list`() = runBlocking {
        val session =
            sessionWith(
                rows(
                    lists = listOf(defaultList, list("l2")),
                    tasks =
                    listOf(
                        aTask("t1", position = "a1"),
                        aTask("t2", position = "a2"),
                        aTask("t3", position = "a3").copy(important = true),
                        aTask("t4", "l2", position = "a0"),
                        aTask("t5", position = "a4").copy(dueDate = TODAY),
                    ),
                    taskPrefs = listOf(inMyDay("t1", "a1"), inMyDay("t2", "a2")),
                    settings = listOf(Setting("dueTodayInMyDay", JsonPrimitive(true), 3)),
                ),
            )
        assertEquals(listOf("t3", "t1", "t2", "t5"), session.seen.ids("l1"))
        session.moveTask("t2", 1)
        assertEquals(listOf("t3", "t2", "t1", "t5"), session.seen.ids("l1"))
        // A task that is not starred stays below the starred ones.
        session.moveTask("t5", 0)
        assertEquals(listOf("t3", "t5", "t2", "t1"), session.seen.ids("l1"))

        // A task due today gets a place in My Day when it is dragged there.
        assertEquals(listOf("t1", "t2", "t5"), session.seen.myDay.open.map { it.id })
        session.moveInMyDay("t5", 0)
        assertEquals(listOf("t5", "t1", "t2"), session.seen.myDay.open.map { it.id })
        assertTrue(session.seen.isInMyDay("t5"))

        session.moveTaskToList("t1", "l2")
        assertEquals(listOf("t4", "t1"), session.seen.ids("l2"))
        assertEquals(listOf("t3", "t5", "t2"), session.seen.ids("l1"))
        session.close()
    }

    @Test
    fun `orders lists and groups in the navigation, and ungroups a group where it was`() = runBlocking {
        val session =
            sessionWith(
                rows(
                    lists =
                    listOf(
                        defaultList,
                        list("l2").copy(createdAt = "2026-12-14T09:01:00.000Z"),
                        list("l3").copy(createdAt = "2026-12-14T09:02:00.000Z"),
                        list("l4").copy(createdAt = "2026-12-14T09:03:00.000Z"),
                    ),
                ),
            )

        fun shape(): List<Any> = session.seen.navigation.entries.map {
            when (it) {
                is Navigation.Entry.OfList -> it.list.id
                is Navigation.Entry.OfGroup -> it.group.name to it.lists.map { list -> list.id }
            }
        }
        assertEquals(listOf("l2", "l3", "l4"), shape())
        session.moveList("l4", null, 0)
        assertEquals(listOf("l4", "l2", "l3"), shape())

        // A new group goes at the bottom, after the lists that were never moved.
        val home = session.createGroup("Home")
        assertEquals(listOf("l4", "l2", "l3", "Home" to emptyList<String>()), shape())
        session.moveList("l2", home, 0)
        session.setListGroup("l3", home)
        assertEquals(listOf("l4", "Home" to listOf("l2", "l3")), shape())
        assertEquals(listOf("l1", "l4", "l2", "l3"), session.seen.lists.map { it.id })

        session.moveGroup(home, 0)
        session.renameGroup(home, "House")
        assertEquals(listOf("House" to listOf("l2", "l3"), "l4"), shape())
        session.setListGroup("l3", null)
        assertEquals(listOf("House" to listOf("l2"), "l3", "l4"), shape())

        session.ungroup(home)
        assertEquals(listOf("l2", "l3", "l4"), shape())
        session.close()
    }

    @Test
    fun `holds a deleted task back until it is sent, and brings it back with undo`() = runBlocking {
        val session = sessionWith(rows(tasks = listOf(aTask("t1"), aTask("t2"))))
        val first = session.deleteTaskLater("t1")
        session.setImportant("t2", true)
        assertNull(session.seen.task("t1"))
        // Held back: not in the outbox.
        assertEquals(1, session.status.value.unsent)
        assertEquals(listOf(Mutation.UPSERT), local.outbox.values.map { it.op })
        assertEquals(listOf("t2"), session.sent().map { it.id })

        first.undo()
        first.send()
        assertNotNull(session.seen.task("t1"))
        assertEquals(1, session.sent().size)

        val second = session.deleteTaskLater("t1")
        second.send()
        second.undo()
        assertNull(session.seen.task("t1"))
        val sent = session.sent().last()
        assertEquals(Triple("task", Mutation.DELETE, "t1"), Triple(sent.type, sent.op, sent.id))
        session.close()
    }

    @Test
    fun `sends the held deletions when the app goes to the background`() = runBlocking {
        val session = sessionWith(rows(tasks = listOf(aTask("t1"))))
        session.deleteTaskLater("t1")
        assertEquals(emptyList<Mutation>(), session.sent())

        session.sendHeld()
        assertEquals(listOf(Mutation.DELETE to "t1"), session.sent().map { it.op to it.id })
        session.close()
    }

    @Test
    fun `copies a task with its steps, open and without what is personal`() = runBlocking {
        val session =
            sessionWith(
                rows(
                    lists = listOf(defaultList, list("l2")),
                    tasks =
                    listOf(
                        aTask("t1").copy(
                            title = "Plan the trip",
                            note = "Ask Bram",
                            important = true,
                            dueDate = "2026-12-20",
                            repeat = Repeat("monthly", 1),
                            categories = listOf("Holiday"),
                            assigneeId = "bram",
                            completedAt = "2026-12-15T10:00:00.000Z",
                            completedBy = "anna",
                        ),
                        aTask("t2", "l2", position = "a3"),
                    ),
                    steps = listOf(step("s1", "t1").copy(title = "Book a hotel", done = true), step("s2", "t1").copy(title = "Pack", position = "a1")),
                    taskPrefs = listOf(inMyDay("t1", "a0")),
                ),
            )
        val id = session.copyTask("t1", "l2")!!

        val copy = session.seen.task(id)!!
        assertEquals(
            listOf("Plan the trip", "Ask Bram", true, "2026-12-20", Repeat("monthly", 1), listOf("Holiday")),
            listOf(copy.title, copy.note, copy.important, copy.dueDate, copy.repeat, copy.categories),
        )
        assertEquals(listOf("l2", null, null, "a4"), listOf(copy.listId, copy.assigneeId, copy.completedAt, copy.position))
        assertEquals("l1", session.seen.task("t1")?.listId)
        assertEquals(listOf("Book a hotel" to true, "Pack" to false), session.seen.stepsOf(id).map { it.title to it.done })
        assertFalse(session.seen.isInMyDay(id))
        assertNull(session.copyTask("t1", "gone"))
        session.close()
    }

    @Test
    fun `creates a list named after a task, and moves the task to it`() = runBlocking {
        val title = "🧳 " + "x".repeat(300)
        val session = sessionWith(rows(tasks = listOf(aTask("t1").copy(title = title))))
        val listId = session.createListFromTask("t1")!!
        val seen = session.seen
        assertEquals(title.substring(0, title.offsetByCodePoints(0, 255)), seen.list(listId)?.name)
        assertEquals(listId, seen.task("t1")?.listId)
        assertEquals(listId, seen.lists.last().id)
        assertNull(session.createListFromTask("gone"))
        session.close()
    }

    @Test
    fun `duplicates a list right after it, with its theme and its open tasks and their steps`() = runBlocking {
        val session =
            sessionWith(
                rows(
                    lists = listOf(defaultList, list("l2").copy(name = "🛒 Groceries", theme = "background:ocean"), list("l3").copy(name = "Work")),
                    listGroups = listOf(ListGroup("g1", "Home", "a0", seq = 1)),
                    listPrefs = listOf(ListPref("l2", groupId = "g1", position = "a0"), ListPref("l3", groupId = "g1", position = "a1")),
                    tasks =
                    listOf(
                        aTask("t1", "l2", position = "a0").copy(title = "Milk"),
                        aTask("t2", "l2", position = "a1").copy(title = "Bread", completedAt = "2026-12-15T10:00:00.000Z"),
                        aTask("t3", "l2", position = "a2").copy(title = "Eggs"),
                    ),
                    steps = listOf(step("s1", "t1").copy(title = "Oat milk", done = true)),
                ),
            )
        val copyId = session.duplicateList("l2", "🛒 Groceries (copy)")!!

        val seen = session.seen
        val copy = seen.list(copyId)!!
        assertEquals(listOf("🛒 Groceries (copy)", "background:ocean", "anna"), listOf(copy.name, copy.theme, copy.ownerId))
        assertEquals(listOf("l2", copyId, "l3"), (seen.navigation.entries.first() as Navigation.Entry.OfGroup).lists.map { it.id })
        val copies = seen.openTasksOf(copyId)
        assertEquals(listOf("Milk", "Eggs"), copies.map { it.title })
        assertEquals(emptyList<Task>(), seen.completedTasksOf(copyId))
        assertEquals(listOf("Oat milk" to true), seen.stepsOf(copies.first().id).map { it.title to it.done })
        assertEquals(listOf("Milk", "Eggs"), seen.openTasksOf("l2").map { it.title })

        val ofDefault = session.duplicateList("l1", "Tasks (copy)")!!
        assertEquals(listOf("l1", ofDefault), session.seen.lists.take(2).map { it.id })
        assertNull(session.duplicateList("gone", "Gone (copy)"))
        session.close()
    }

    @Test
    fun `creates, renames and changes the theme of a list`() = runBlocking {
        val session = sessionWith(rows())
        val id = session.createList("Holiday")
        session.renameList(id, "Trip")
        session.setTheme(id, "background:forest")
        val created = session.seen.list(id)!!
        assertEquals(listOf("Trip", "background:forest", "anna"), listOf(created.name, created.theme, created.ownerId))
        val sent = session.sent()
        assertEquals(JsonPrimitive("background:forest"), sent.last().fields?.get("theme"))
        assertFalse("theme" in sent.first().fields!!)
        session.close()
    }

    @Test
    fun `creates a category in the first colour not in use, but not with a name in use`() = runBlocking {
        val session = sessionWith(rows(categories = listOf(Category("c1", "Work", "blue", seq = 1))))
        assertNull(session.createCategory("WORK"))
        val id = session.createCategory("Home")
        assertEquals("Home" to "purple", session.seen.categories.single { it.id == id }.let { it.name to it.color })
        session.setCategoryColor(id!!, "teal")
        assertEquals("teal", session.seen.categoryColor("home"))
        assertEquals(2, session.sent().size)
        session.close()
    }

    @Test
    fun `renames a category on every task that has it`() = runBlocking {
        val session =
            sessionWith(
                rows(
                    categories = listOf(Category("c1", "Work", seq = 1), Category("c2", "Home", seq = 1)),
                    tasks = listOf(aTask("t1").copy(categories = listOf("work", "Errands")), aTask("t2").copy(categories = listOf("Errands"))),
                ),
            )
        assertFalse(session.renameCategory("c1", "home"))
        assertTrue(session.renameCategory("c1", "Job"))
        assertEquals(listOf("Home", "Job"), session.seen.categories.map { it.name })
        assertEquals(listOf("Job", "Errands"), session.seen.task("t1")?.categories)
        assertEquals(listOf("Errands"), session.seen.task("t2")?.categories)
        session.close()
    }

    @Test
    fun `gives a task a category and takes it away, and keeps the names when a category is deleted`() = runBlocking {
        val session = sessionWith(rows(categories = listOf(Category("c1", "Work", "green", seq = 1)), tasks = listOf(aTask("t1"))))
        session.setTaskCategory("t1", "Work", true)
        session.setTaskCategory("t1", "Home", true)
        session.setTaskCategory("t1", "home", false)
        assertEquals(listOf("Work"), session.seen.task("t1")?.categories)

        session.deleteCategory("c1")
        assertEquals(emptyList<Category>(), session.seen.categories)
        assertEquals(listOf("Work"), session.seen.task("t1")?.categories)
        assertEquals("gray", session.seen.categoryColor("Work"))
        assertEquals(JsonArray(listOf(JsonPrimitive("Work"), JsonPrimitive("Home"))), session.sent()[1].fields?.get("categories"))
        session.close()
    }

    @Test
    fun `assigns a task, and deletes a task and a file at once`() = runBlocking {
        val session =
            sessionWith(
                rows(
                    tasks = listOf(aTask("t1"), aTask("t2")),
                    attachments = listOf(Attachment("f1", "t2", "receipt.pdf", "application/pdf", 2048, "anna", "2026-12-01T09:00:00.000Z", seq = 1)),
                ),
            )
        session.setAssignee("t1", "bram")
        assertEquals("bram", session.seen.task("t1")?.assigneeId)
        session.setAssignee("t1", null)
        session.deleteAttachment("f1")
        assertEquals(emptyMap<String, Attachment>(), session.seen.view.attachments)
        session.deleteTask("t2")
        assertNull(session.seen.task("t2"))
        val sent = session.sent()
        assertEquals(JsonNull, sent[1].fields?.get("assigneeId"))
        assertEquals(listOf("attachment" to Mutation.DELETE, "task" to Mutation.DELETE), sent.drop(2).map { it.type to it.op })
        session.close()
    }

    private companion object {
        /** FakeServer.SERVER_TIME in milliseconds. */
        const val SERVER_MILLIS = 1_797_240_600_000L

        /** The device's clock: ten minutes behind the server's. */
        const val NOW = SERVER_MILLIS - 600_000

        /** Today in UTC, at NOW. */
        const val TODAY = "2026-12-14"
    }
}
