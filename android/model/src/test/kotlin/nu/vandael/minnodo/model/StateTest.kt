package nu.vandael.minnodo.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as nextcloud/src/model/state.test.ts. */
class StateTest {
    @Test
    fun `keeps the newest preferences of each list, and removes deleted groups`() {
        var state =
            ServerState().withChanges(
                changes(
                    listPrefs = listOf(ListPref("l1", sortBy = "title", seq = 3)),
                    listGroups = listOf(ListGroup("g1", "Home", "a0", 3), ListGroup("g2", "Home", "a1", 3)),
                ),
            )
        state =
            state.withChanges(
                changes(
                    listPrefs = listOf(ListPref("l1", sortBy = "dueDate", seq = 2)),
                    listGroups = listOf(ListGroup("g1", "Home", "a0", 4, DELETED)),
                ),
            )
        assertEquals("title", state.listPrefs["l1"]?.sortBy)
        assertEquals(listOf("g2"), state.listGroups.keys.toList())
    }

    @Test
    fun `keeps the newest version of each category, and removes deleted ones`() {
        var state = ServerState().withChanges(changes(categories = listOf(Category("c1", "Work", seq = 3), Category("c2", "Home", seq = 3))))
        state =
            state.withChanges(
                changes(categories = listOf(Category("c1", "Job", seq = 2), Category("c2", "Home", seq = 4, deletedAt = DELETED))),
            )
        assertEquals(listOf("Work"), state.categories.values.map { it.name })
    }

    @Test
    fun `adds the rows of a response`() {
        val state =
            ServerState().withChanges(
                changes(
                    lists = listOf(aList("l1")),
                    access = listOf(Access("l1", "owner", true, 2)),
                    tasks = listOf(aTask("t1", "l1")),
                    people = listOf(Person("anna", "Anna de Vries")),
                ),
            )
        assertEquals(listOf("l1"), state.lists.keys.toList())
        assertEquals("owner", state.access["l1"]?.role)
        assertEquals(listOf("t1"), state.tasks.keys.toList())
        assertEquals("Anna de Vries", state.people["anna"])
    }

    @Test
    fun `keeps a row only when its change number is higher`() {
        var state = ServerState().withChanges(changes(tasks = listOf(aTask("t1", "l1", title = "New", seq = 5))))
        state = state.withChanges(changes(tasks = listOf(aTask("t1", "l1", title = "Old", seq = 4))))
        assertEquals("New", state.tasks["t1"]?.title)
        state = state.withChanges(changes(tasks = listOf(aTask("t1", "l1", title = "Newer", seq = 6))))
        assertEquals("Newer", state.tasks["t1"]?.title)
    }

    @Test
    fun `keeps the user's task preferences by task, the newest copy only`() {
        var state = ServerState().withChanges(changes(taskPrefs = listOf(TaskPref("t1", "2026-12-14", "a0", seq = 5))))
        state = state.withChanges(changes(taskPrefs = listOf(TaskPref("t1", null, "a0", seq = 4))))
        assertEquals("2026-12-14", state.taskPrefs["t1"]?.myDayDate)
        state = state.withChanges(changes(taskPrefs = listOf(TaskPref("t1", null, "a0", seq = 6))))
        assertNull(state.taskPrefs["t1"]?.myDayDate)
    }

    @Test
    fun `removes deleted tasks`() {
        var state = ServerState().withChanges(changes(tasks = listOf(aTask("t1", "l1"))))
        state = state.withChanges(changes(tasks = listOf(aTask("t1", "l1", seq = 2, deletedAt = DELETED))))
        assertTrue(state.tasks.isEmpty())
    }

    @Test
    fun `removes a deleted list with its tasks`() {
        var state =
            ServerState().withChanges(
                changes(lists = listOf(aList("l1"), aList("l2")), tasks = listOf(aTask("t1", "l1"), aTask("t2", "l2"))),
            )
        state = state.withChanges(changes(lists = listOf(aList("l1", seq = 3, deletedAt = DELETED))))
        assertEquals(listOf("l2"), state.lists.keys.toList())
        assertEquals(listOf("t2"), state.tasks.keys.toList())
    }

    @Test
    fun `removes a list the user lost access to, with its members`() {
        var state =
            ServerState().withChanges(
                changes(
                    lists = listOf(aList("l1")),
                    members = listOf(aMember("m1", "l1")),
                    access = listOf(Access("l1", "member", true, 2)),
                    tasks = listOf(aTask("t1", "l1")),
                ),
            )
        state = state.withChanges(changes(access = listOf(Access("l1", "member", false, 3))))
        assertTrue(state.lists.isEmpty())
        assertTrue(state.tasks.isEmpty())
        assertTrue(state.members.isEmpty())
    }

    @Test
    fun `keeps the members of lists, the newest copy only, and removes deleted ones`() {
        var state =
            ServerState().withChanges(
                changes(
                    lists = listOf(aList("l1")),
                    members = listOf(aMember("m1", "l1", seq = 5), aMember("m2", "l1", principal = "carl", seq = 6)),
                ),
            )
        state = state.withChanges(changes(members = listOf(aMember("m1", "l1", displayName = "Old", seq = 4))))
        assertEquals("Bram", state.members["m1"]?.displayName)
        state = state.withChanges(changes(members = listOf(aMember("m2", "l1", seq = 7, deletedAt = DELETED))))
        assertEquals(listOf("m1"), state.members.keys.toList())
    }

    @Test
    fun `removes a task that moved to a list the user does not have, with its steps`() {
        var state =
            ServerState().withChanges(
                changes(
                    lists = listOf(aList("l1")),
                    tasks = listOf(aTask("t1", "l1"), aTask("t2", "l1")),
                    steps = listOf(aStep("s1", "t1")),
                ),
            )
        state = state.withChanges(changes(taskMoves = listOf(TaskMove("t1", "l1", 4))))
        assertEquals(listOf("t2"), state.tasks.keys.toList())
        assertTrue(state.steps.isEmpty())
    }

    @Test
    fun `keeps steps, the newest copy only, and removes deleted ones`() {
        var state =
            ServerState().withChanges(
                changes(tasks = listOf(aTask("t1", "l1")), steps = listOf(aStep("s1", "t1", seq = 5), aStep("s2", "t1", seq = 6))),
            )
        state = state.withChanges(changes(steps = listOf(aStep("s1", "t1", title = "Old", seq = 4))))
        assertEquals("Oat", state.steps["s1"]?.title)
        state = state.withChanges(changes(steps = listOf(aStep("s1", "t1", done = true, seq = 7))))
        assertEquals(true, state.steps["s1"]?.done)
        state = state.withChanges(changes(steps = listOf(aStep("s2", "t1", seq = 8, deletedAt = DELETED))))
        assertEquals(listOf("s1"), state.steps.keys.toList())
    }

    @Test
    fun `removes the steps of a deleted task, and of the tasks of a list that goes`() {
        var state =
            ServerState().withChanges(
                changes(
                    lists = listOf(aList("l1"), aList("l2")),
                    tasks = listOf(aTask("t1", "l1"), aTask("t2", "l1"), aTask("t3", "l2")),
                    steps = listOf(aStep("s1", "t1"), aStep("s2", "t2"), aStep("s3", "t3")),
                ),
            )
        state = state.withChanges(changes(tasks = listOf(aTask("t1", "l1", seq = 2, deletedAt = DELETED))))
        assertEquals(listOf("s2", "s3"), state.steps.keys.toList())
        state = state.withChanges(changes(lists = listOf(aList("l1", seq = 3, deletedAt = DELETED))))
        assertEquals(listOf("s3"), state.steps.keys.toList())
    }

    @Test
    fun `keeps attachments, the newest copy only, and removes deleted ones and those of a deleted task`() {
        var state =
            ServerState().withChanges(
                changes(
                    tasks = listOf(aTask("t1", "l1"), aTask("t2", "l1")),
                    attachments = listOf(anAttachment("a1", "t1", seq = 5), anAttachment("a2", "t1", seq = 6), anAttachment("a3", "t2", seq = 6)),
                ),
            )
        state = state.withChanges(changes(attachments = listOf(anAttachment("a1", "t2", seq = 4))))
        assertEquals("t1", state.attachments["a1"]?.taskId)
        state = state.withChanges(changes(attachments = listOf(anAttachment("a2", "t1", seq = 7, deletedAt = DELETED))))
        assertEquals(listOf("a1", "a3"), state.attachments.keys.toList())
        state = state.withChanges(changes(tasks = listOf(aTask("t1", "l1", seq = 8, deletedAt = DELETED))))
        assertEquals(listOf("a3"), state.attachments.keys.toList())
    }

    @Test
    fun `keeps a step until the last page, which must bring its task`() {
        var state = ServerState().withChanges(changes(hasMore = true, steps = listOf(aStep("s1", "t1"), aStep("s2", "t2"))))
        assertEquals(2, state.steps.size)
        state = state.withChanges(changes(tasks = listOf(aTask("t1", "l1", seq = 2))))
        assertEquals(listOf("s1"), state.steps.keys.toList())
    }

    @Test
    fun `keeps the user's settings by key, the newest copy only`() {
        var state = ServerState().withChanges(changes(settings = listOf(Setting("confirmDelete", JsonPrimitive(false), 5))))
        state = state.withChanges(changes(settings = listOf(Setting("confirmDelete", JsonPrimitive(true), 4))))
        assertEquals(JsonPrimitive(false), state.settings["confirmDelete"]?.value)
    }

    @Test
    fun `leaves the state alone for an empty response`() {
        val state = ServerState()
        assertSame(state, state.withChanges(changes()))
    }

    @Test
    fun `never changes the state it was given`() {
        val state = ServerState().withChanges(changes(tasks = listOf(aTask("t1", "l1"))))
        state.withChanges(changes(tasks = listOf(aTask("t2", "l1"))))
        assertEquals(1, state.tasks.size)
    }

    private val snapshot =
        Snapshot(
            serverTime = "2026-12-14T09:30:00.000Z",
            lists = listOf(aList("l2", ownerId = "carl", seq = 2)),
            members = listOf(aMember("m1", "l2", principal = "anna", seq = 3)),
            tasks = listOf(aTask("t1", "l2", seq = 2)),
            steps = listOf(aStep("s1", "t1", seq = 2)),
            attachments = listOf(anAttachment("a1", "t1", seq = 2)),
            taskPrefs = listOf(TaskPref("t1", "2026-12-14", "a0", seq = 3)),
            people = listOf(Person("carl", "Carl")),
        )

    @Test
    fun `adds everything of a list the user was given`() {
        val given = ServerState().withChanges(changes(access = listOf(Access("l2", "member", true, 9))))
        val state = given.withSnapshot(snapshot)
        assertEquals(listOf("l2"), state.lists.keys.toList())
        assertEquals(listOf("m1"), state.members.keys.toList())
        assertEquals(listOf("t1"), state.tasks.keys.toList())
        assertEquals(listOf("s1"), state.steps.keys.toList())
        assertEquals(listOf("a1"), state.attachments.keys.toList())
        assertEquals("2026-12-14", state.taskPrefs["t1"]?.myDayDate)
        assertEquals("Carl", state.people["carl"])
    }

    @Test
    fun `leaves out a snapshot of a list the user no longer has, and keeps newer rows`() {
        val lost = ServerState().withChanges(changes(access = listOf(Access("l2", "member", false, 9))))
        assertSame(lost, lost.withSnapshot(snapshot))

        val newer =
            ServerState().withChanges(
                changes(access = listOf(Access("l2", "member", true, 9)), tasks = listOf(aTask("t1", "l2", title = "Bread", seq = 8))),
            )
        assertEquals("Bread", newer.withSnapshot(snapshot).tasks["t1"]?.title)
    }

    private val base =
        ServerState().withChanges(
            changes(lists = listOf(aList("l1"), aList("l2", name = "Work")), tasks = listOf(aTask("t1", "l1", assigneeId = "bram"))),
        )

    private fun upsert(
        type: String,
        id: String,
        clock: Long,
        fields: JsonObject,
    ) = Mutation(type, Mutation.UPSERT, id, clock, fields)

    private fun delete(
        type: String,
        id: String,
        clock: Long,
    ) = Mutation(type, Mutation.DELETE, id, clock)

    @Test
    fun `shows the server state when nothing is on its way`() {
        assertSame(base.tasks, base.applyMutations(emptyList(), "anna").tasks)
    }

    @Test
    fun `shows a new task with the defaults the server gives it`() {
        val view =
            base.applyMutations(
                listOf(
                    upsert(
                        "task",
                        "t2",
                        1797240600123,
                        buildJsonObject {
                            put("listId", "l1")
                            put("title", "Bread")
                            put("position", "a1")
                        },
                    ),
                ),
                "anna",
            )
        val task = view.tasks.getValue("t2")
        assertEquals("l1", task.listId)
        assertEquals("Bread", task.title)
        assertEquals("a1", task.position)
        assertFalse(task.important)
        assertNull(task.completedAt)
        assertEquals("2026-12-14T09:30:00.123Z", task.createdAt)
        assertEquals("anna", task.createdBy)
    }

    @Test
    fun `shows a new list owned by the user`() {
        val view = base.applyMutations(listOf(upsert("list", "l3", 1797240600123, buildJsonObject { put("name", "Holiday") })), "anna")
        val list = view.lists.getValue("l3")
        assertEquals("Holiday", list.name)
        assertEquals("anna", list.ownerId)
        assertEquals("color:blue", list.theme)
        assertFalse(list.isDefault)
    }

    @Test
    fun `shows task preferences the user just set, also before the server has any`() {
        val view =
            base.applyMutations(
                listOf(
                    upsert(
                        "taskPref",
                        "t1",
                        1797240600123,
                        buildJsonObject {
                            put("myDayDate", "2026-12-14")
                            put("myDayPosition", "a0")
                        },
                    ),
                    upsert("taskPref", "t1", 1797240600124, buildJsonObject { put("myDayDate", null as String?) }),
                ),
                "anna",
            )
        assertEquals(TaskPref("t1", null, "a0", null, null, 0), view.taskPrefs["t1"])
        assertTrue(base.taskPrefs.isEmpty())
    }

    @Test
    fun `changes only the fields of the mutation`() {
        val view = base.applyMutations(listOf(upsert("task", "t1", 1797240600123, buildJsonObject { put("important", true) })), "anna")
        assertEquals("Milk", view.tasks["t1"]?.title)
        assertEquals(true, view.tasks["t1"]?.important)
        assertEquals(false, base.tasks["t1"]?.important)
    }

    @Test
    fun `records who completed a task, and forgets it when the task is reopened`() {
        val complete = upsert("task", "t1", 2, buildJsonObject { put("completedAt", "2026-12-14T09:30:00.000Z") })
        assertEquals("anna", base.applyMutations(listOf(complete), "anna").tasks["t1"]?.completedBy)
        val reopen = upsert("task", "t1", 3, buildJsonObject { put("completedAt", null as String?) })
        val view = base.applyMutations(listOf(complete, reopen), "anna")
        assertNull(view.tasks.getValue("t1").completedBy)
    }

    @Test
    fun `clears the assignment of a task that moves to another list`() {
        val view = base.applyMutations(listOf(upsert("task", "t1", 2, buildJsonObject { put("listId", "l2") })), "anna")
        assertEquals("l2", view.tasks["t1"]?.listId)
        assertNull(view.tasks.getValue("t1").assigneeId)
    }

    @Test
    fun `hides a deleted task`() {
        assertFalse("t1" in base.applyMutations(listOf(delete("task", "t1", 2)), "anna").tasks)
    }

    @Test
    fun `shows a new step, and its changes, until it is deleted`() {
        val add =
            upsert(
                "step",
                "s1",
                2,
                buildJsonObject {
                    put("taskId", "t1")
                    put("title", "Oat")
                    put("position", "a0")
                },
            )
        var view = base.applyMutations(listOf(add, upsert("step", "s1", 3, buildJsonObject { put("done", true) })), "anna")
        assertEquals(Step("s1", "t1", "Oat", true, "a0", 0, null), view.steps["s1"])
        assertTrue(base.steps.isEmpty())
        view = base.applyMutations(listOf(add, delete("step", "s1", 3)), "anna")
        assertTrue(view.steps.isEmpty())
    }

    @Test
    fun `hides a deleted attachment`() {
        val withFile = base.withChanges(changes(attachments = listOf(anAttachment("a1", "t1", seq = 2))))
        val view = withFile.applyMutations(listOf(delete("attachment", "a1", 2)), "anna")
        assertTrue(view.attachments.isEmpty())
        assertEquals(1, withFile.attachments.size)
    }

    @Test
    fun `shows a setting the user just changed`() {
        val view = base.applyMutations(listOf(upsert("setting", "showAll", 2, buildJsonObject { put("value", true) })), "anna")
        assertEquals(Setting("showAll", JsonPrimitive(true), 0), view.settings["showAll"])
        assertTrue(base.settings.isEmpty())
    }

    @Test
    fun `hides a deleted list with its tasks`() {
        val view = base.applyMutations(listOf(delete("list", "l1", 2)), "anna")
        assertEquals(listOf("l2"), view.lists.keys.toList())
        assertTrue(view.tasks.isEmpty())
    }

    @Test
    fun `shows the preferences and groups the user just changed`() {
        val view =
            base.applyMutations(
                listOf(
                    upsert("listPref", "l1", 2, buildJsonObject { put("sortBy", "title") }),
                    upsert(
                        "listGroup",
                        "g1",
                        3,
                        buildJsonObject {
                            put("name", "Home")
                            put("position", "a0")
                        },
                    ),
                    upsert(
                        "listGroup",
                        "g2",
                        4,
                        buildJsonObject {
                            put("name", "Work")
                            put("position", "a1")
                        },
                    ),
                    delete("listGroup", "g2", 5),
                ),
                "anna",
            )
        assertEquals(ListPref("l1", sortBy = "title"), view.listPrefs["l1"])
        assertEquals(listOf(ListGroup("g1", "Home", "a0")), view.listGroups.values.toList())
        assertTrue(base.listPrefs.isEmpty())
    }

    @Test
    fun `shows the categories the user just changed`() {
        val view =
            base.applyMutations(
                listOf(
                    upsert(
                        "category",
                        "c1",
                        2,
                        buildJsonObject {
                            put("name", "Work")
                            put("color", "teal")
                        },
                    ),
                    upsert("category", "c2", 3, buildJsonObject { put("name", "Home") }),
                    delete("category", "c2", 4),
                ),
                "anna",
            )
        assertEquals(listOf(Category("c1", "Work", "teal")), view.categories.values.toList())
    }

    @Test
    fun `reads and writes rows as the server does`() {
        val json = """{"id":"t1","listId":"l1","title":"Milk","dueDate":null,"repeat":{"frequency":"weekly","weekdays":["mo"]},"unknown":1}"""
        val task = MinnodoJson.decodeFromString(Task.serializer(), json)
        assertEquals(Repeat("weekly", 1, listOf("mo")), task.repeat)
        assertNull(task.dueDate)
        assertEquals(task, MinnodoJson.decodeFromString(Task.serializer(), MinnodoJson.encodeToString(Task.serializer(), task)))
    }
}
