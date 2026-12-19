package nu.vandael.minnodo.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import nu.vandael.minnodo.data.account.Account
import nu.vandael.minnodo.data.api.HttpException
import nu.vandael.minnodo.data.api.Invite
import nu.vandael.minnodo.data.api.MinnodoApi
import nu.vandael.minnodo.data.api.minnodoHttpClient
import nu.vandael.minnodo.model.Access
import nu.vandael.minnodo.model.Attachment
import nu.vandael.minnodo.model.Changes
import nu.vandael.minnodo.model.Event
import nu.vandael.minnodo.model.Mutation
import nu.vandael.minnodo.model.Person
import nu.vandael.minnodo.model.Snapshot
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.model.View
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The sync engine against a fake server, with the database in memory (docs/sync.md). */
class SessionTest {
    private val server = FakeServer()
    private val local = MemoryStore()
    private val unauthorized = CompletableDeferred<Session>()

    /** The device's clock: ten minutes behind the server's. */
    private val now = SERVER_MILLIS - 600_000

    private var blockedByLocalNetwork = false

    @get:Rule
    val temp = TemporaryFolder()

    private val files by lazy { AttachmentFiles(temp.newFolder("uploads"), temp.newFolder("cache")) }

    private fun session(maxAttachmentSize: Long = Session.DEFAULT_MAX_ATTACHMENT_SIZE) = Session(
        account = Account("a1", server.address, "anna", "anna", "Anna"),
        api = MinnodoApi(minnodoHttpClient("Minnodo Test (Android)"), server.loginFor()),
        local = local,
        files = files,
        maxAttachmentSize = maxAttachmentSize,
        onUnauthorized = { unauthorized.complete(it) },
        now = { now },
        // The tests sync themselves.
        sendDelayMillis = 600_000,
        blockedByLocalNetwork = { blockedByLocalNetwork },
    )

    private fun page(
        cursor: String,
        hasMore: Boolean = false,
        lists: List<TaskList> = emptyList(),
        access: List<Access> = emptyList(),
        tasks: List<Task> = emptyList(),
    ) = Changes(cursor = cursor, hasMore = hasMore, serverTime = FakeServer.SERVER_TIME, lists = lists, access = access, tasks = tasks)

    private fun Session.awaitView(predicate: (View) -> Boolean) = runBlocking { withTimeout(5000) { view.first(predicate) } }

    private fun Session.awaitUnsent(count: Int) = runBlocking { withTimeout(5000) { status.first { it.unsent == count } } }

    @After
    fun closeServer() = server.close()

    @Test
    fun `gets everything at the first sync, page by page, and keeps it`() = runBlocking {
        server.pages += page("c1", hasMore = true, lists = listOf(list("l1")), access = listOf(owner("l1")), tasks = listOf(task("t1", "l1")))
        server.pages +=
            Changes(
                cursor = "c2",
                serverTime = FakeServer.SERVER_TIME,
                steps = listOf(step("s1", "t1")),
                people = listOf(Person("anna", "Anna de Vries")),
            )
        val session = session()
        session.sync()
        assertEquals(listOf("", "c1"), server.cursors)
        assertEquals(listOf("l1"), session.view.value.lists.keys.toList())
        assertEquals(listOf("t1"), session.view.value.tasks.keys.toList())
        assertEquals(listOf("s1"), session.view.value.steps.keys.toList())
        assertTrue(session.status.value.complete)
        // A first sync gets everything, so it needs no snapshot of the lists it was given.
        assertFalse(server.requests.any { it.endsWith("/snapshot") })
        session.close()

        val again = session()
        again.sync()
        assertEquals("c2", server.cursors.last())
        assertEquals(listOf("t1"), again.view.value.tasks.keys.toList())
        assertEquals("Anna de Vries", again.view.value.people["anna"])
        assertTrue(again.status.value.complete)
        again.close()
    }

    @Test
    fun `shows a change at once and sends it, stamped in the server's time`() = runBlocking {
        server.pages += page("c1", lists = listOf(list("l1")), tasks = listOf(task("t1", "l1")))
        val session = session()
        session.sync()
        session.mutate("task", Mutation.UPSERT, "t1", buildJsonObject { put("important", true) })
        session.awaitView { it.tasks["t1"]?.important == true }
        session.awaitUnsent(1)

        server.pages += page("c2", tasks = listOf(task("t1", "l1", important = true, seq = 5)))
        session.sync()
        val mutation = server.batches.single().single()
        assertEquals("t1", mutation.id)
        assertEquals(JsonPrimitive(true), mutation.fields?.get("important"))
        assertEquals(SERVER_MILLIS, mutation.clock)
        assertTrue(Regex("^[0-9a-f-]{36}$").matches(server.deviceIds.single()))
        assertTrue(local.outbox.isEmpty())
        assertEquals(0, session.status.value.unsent)
        assertEquals(true, session.view.value.tasks["t1"]?.important)
        session.close()
    }

    @Test
    fun `keeps showing a sent change until a sync after it has completed`() = runBlocking {
        server.pages += page("c1", lists = listOf(list("l1")), tasks = listOf(task("t1", "l1")))
        val session = session()
        session.sync()
        session.mutate("task", Mutation.UPSERT, "t1", buildJsonObject { put("title", "Bread") })
        session.awaitUnsent(1)

        server.pullStatus = 503
        session.sync()
        assertEquals(1, server.batches.size)
        assertTrue(session.status.value.offline)
        assertEquals(listOf(true), local.outbox.values.map { it.sent })
        assertEquals("Bread", session.view.value.tasks["t1"]?.title)

        server.pullStatus = null
        server.pages += page("c2", tasks = listOf(task("t1", "l1", title = "Bread", seq = 5)))
        session.sync()
        assertEquals(1, server.batches.size)
        assertTrue(local.outbox.isEmpty())
        assertFalse(session.status.value.offline)
        assertEquals("Bread", session.view.value.tasks["t1"]?.title)
        session.close()
    }

    @Test
    fun `says when the server is on the local network, which the app may not reach`() = runBlocking {
        server.pages += page("c1", lists = listOf(list("l1")))
        blockedByLocalNetwork = true
        val session = session()
        session.sync()
        assertTrue(server.requests.isEmpty())
        assertTrue(session.status.value.offline)
        assertTrue(session.status.value.localNetwork)

        blockedByLocalNetwork = false
        session.sync()
        assertEquals(listOf("l1"), session.view.value.lists.keys.toList())
        assertFalse(session.status.value.offline)
        assertFalse(session.status.value.localNetwork)
        session.close()
    }

    @Test
    fun `undoes a change the server refuses, and says so`() = runBlocking {
        server.pages += page("c1", lists = listOf(list("l1")), tasks = listOf(task("t1", "l1")))
        val session = session()
        session.sync()
        val problem = async(start = CoroutineStart.UNDISPATCHED) { session.problems.first() }
        session.mutate("task", Mutation.UPSERT, "t1", buildJsonObject { put("title", "Bread") })
        session.awaitUnsent(1)
        server.results += listOf("rejected")
        session.sync()
        assertEquals(Problem.REJECTED, withTimeout(5000) { problem.await() })
        assertEquals("Milk", session.view.value.tasks["t1"]?.title)
        assertTrue(local.outbox.isEmpty())
        session.close()
    }

    @Test
    fun `keeps changes while the server cannot be reached, and sends them later`() = runBlocking {
        server.pages += page("c1", lists = listOf(list("l1")), tasks = listOf(task("t1", "l1")))
        val session = session()
        session.sync()
        server.status = 503
        val problem = async(start = CoroutineStart.UNDISPATCHED) { session.problems.first() }
        session.mutate("task", Mutation.UPSERT, "t1", buildJsonObject { put("title", "Bread") })
        session.awaitUnsent(1)
        session.sync()
        assertEquals(Problem.OFFLINE, withTimeout(5000) { problem.await() })
        assertTrue(session.status.value.offline)
        assertEquals(1, session.status.value.unsent)
        assertEquals("Bread", session.view.value.tasks["t1"]?.title)

        server.status = null
        session.sync()
        assertFalse(session.status.value.offline)
        assertEquals(0, session.status.value.unsent)
        assertEquals("Bread", server.batches.single().single().fields?.get("title")?.let { (it as JsonPrimitive).content })
        session.close()
    }

    @Test
    fun `sends at most 500 changes at a time`() = runBlocking {
        server.pages += page("c1", lists = listOf(list("l1")))
        val session = session()
        session.sync()
        repeat(501) { session.mutate("step", Mutation.DELETE, "s$it") }
        session.awaitUnsent(501)
        session.sync()
        assertEquals(listOf(500, 1), server.batches.map { it.size })
        assertTrue(local.outbox.isEmpty())
        session.close()
    }

    @Test
    fun `hands over when the server refuses the app password`() = runBlocking {
        val session = session()
        server.status = 401
        session.sync()
        assertSame(session, withTimeout(5000) { unauthorized.await() })
        session.close()
    }

    @Test
    fun `starts over when the server asks`() = runBlocking {
        server.pages += page("c1", lists = listOf(list("l1")))
        val session = session()
        session.sync()
        server.pages += Changes(cursor = "c1", resyncRequired = true, serverTime = FakeServer.SERVER_TIME)
        server.pages += page("c3", lists = listOf(list("l2")))
        session.sync()
        assertEquals(listOf("", "c1", ""), server.cursors)
        assertEquals(listOf("l2"), session.view.value.lists.keys.toList())
        assertEquals(listOf("l2"), local.ids("list"))
        assertTrue(session.status.value.complete)
        session.close()
    }

    @Test
    fun `gets everything of a list the user was given`() = runBlocking {
        server.pages += page("c1", lists = listOf(list("l1")), access = listOf(owner("l1")))
        val session = session()
        session.sync()
        server.snapshots["l2"] =
            Snapshot(serverTime = FakeServer.SERVER_TIME, lists = listOf(list("l2", ownerId = "carl")), tasks = listOf(task("t2", "l2")))
        // l3 is gone again by the time the app asks for it.
        server.pages += page("c2", access = listOf(Access("l2", "member", true, 9), Access("l3", "member", true, 10)))
        session.sync()
        assertEquals(listOf("l1", "l2"), session.view.value.lists.keys.toList())
        assertEquals(listOf("t2"), session.view.value.tasks.keys.toList())
        assertTrue("GET /ocs/v2.php/apps/minnodo/api/v1/lists/l3/snapshot" in server.requests)
        assertEquals("", local.syncState?.snapshotsDue)
        assertEquals(listOf("l1", "l2"), local.ids("list"))
        session.close()
    }

    @Test
    fun `joins a list with an invite link and has it at once`() = runBlocking {
        server.pages += page("c1", lists = listOf(list("l1")), access = listOf(owner("l1")))
        val session = session()
        session.sync()
        server.invites[TOKEN] = Invite("l2", "Groceries", "carl", "Carl")
        server.snapshots["l2"] = Snapshot(serverTime = FakeServer.SERVER_TIME, lists = listOf(list("l2", ownerId = "carl")))
        server.pages += page("c2", access = listOf(Access("l2", "member", true, 9)))
        assertEquals("l2", session.joinList(TOKEN))
        assertEquals(listOf("l1", "l2"), session.view.value.lists.keys.toList())
        session.close()
    }

    @Test
    fun `leaves a list and no longer has it`() = runBlocking {
        server.pages += page("c1", lists = listOf(list("l1"), list("l2", ownerId = "carl")), access = listOf(owner("l1"), Access("l2", "member", true, 2)))
        val session = session()
        session.sync()
        server.pages += page("c2", access = listOf(Access("l2", "member", false, 9)))
        session.leaveList("l2")
        assertTrue("POST /ocs/v2.php/apps/minnodo/api/v1/lists/l2/leave" in server.requests)
        assertEquals(listOf("l1"), session.view.value.lists.keys.toList())
        session.close()
    }

    @Test
    fun `finds the token in a pasted invite link`() {
        assertEquals(TOKEN, inviteTokenOf("https://cloud.example.com/index.php/apps/minnodo/invite/$TOKEN"))
        assertEquals(TOKEN, inviteTokenOf("Join my list: https://cloud.example.com/apps/minnodo/invite/$TOKEN."))
        // A link cut short, or with more after the token, is not tried.
        assertNull(inviteTokenOf("https://cloud.example.com/apps/minnodo/invite/${TOKEN.dropLast(1)}"))
        assertNull(inviteTokenOf("https://cloud.example.com/apps/minnodo/invite/${TOKEN}x"))
        assertNull(inviteTokenOf("https://cloud.example.com/apps/files/"))
    }

    @Test
    fun `makes the address of an invite link`() = runBlocking {
        val session = session()
        assertEquals("${server.address}/index.php/apps/minnodo/invite/$TOKEN", session.inviteUrl(TOKEN))
        session.close()
    }

    @Test
    fun `keeps what others did for notifications, but not from the first sync`() = runBlocking {
        val old = Event("e1", "taskAdded", "l1", "t1", "Milk", "bram", FakeServer.SERVER_TIME, 3)
        val new = Event("e2", "taskCompleted", "l1", "t1", "Milk", "bram", FakeServer.SERVER_TIME, 9)
        server.pages += Changes(cursor = "c1", serverTime = FakeServer.SERVER_TIME, lists = listOf(list("l1")), events = listOf(old))
        val session = session()
        session.sync()
        assertEquals(emptyList<Event>(), session.events.value)
        server.pages += Changes(cursor = "c2", serverTime = FakeServer.SERVER_TIME, events = listOf(new))
        session.sync()
        assertEquals(listOf(new), session.events.value)
        session.close()
    }

    @Test
    fun `uploads a file after the changes before it, and shows it meanwhile`() = runBlocking {
        server.pages += page("c1", lists = listOf(list("l1")), tasks = listOf(task("t1", "l1")))
        val session = session()
        session.sync()
        val before = server.requests.size
        session.mutate("task", Mutation.UPSERT, "t1", buildJsonObject { put("title", "Bread") })
        session.awaitUnsent(1)
        assertNull(session.addFile("t1", "Downloads/list.txt", "text/plain", 5) { "Flour".byteInputStream() })
        session.mutate("task", Mutation.UPSERT, "t1", buildJsonObject { put("important", true) })
        session.awaitUnsent(3)
        val added = session.view.value.attachments.values.single()
        assertEquals(listOf("t1", "list.txt", "text/plain", 5L, "anna"), listOf(added.taskId, added.name, added.mimeType, added.size, added.uploadedBy))
        assertEquals(setOf(added.id), session.uploading.value)

        server.pages +=
            Changes(cursor = "c2", serverTime = FakeServer.SERVER_TIME, attachments = listOf(added.copy(createdAt = FakeServer.SERVER_TIME, seq = 5)))
        session.sync()
        val api = FakeServer.API
        assertEquals(listOf("POST $api/sync", "POST $api/tasks/t1/attachments", "POST $api/sync", "GET $api/sync"), server.requests.drop(before))
        val body = server.bodyOf("POST $api/tasks/t1/attachments").orEmpty()
        assertTrue(added.id in body && "filename=\"list.txt\"" in body && "Flour" in body)
        assertEquals(listOf(listOf("title"), listOf("important")), server.batches.map { it.single().fields?.keys?.toList() })
        assertEquals(emptySet<String>(), session.uploading.value)
        assertEquals(listOf(added.id), session.view.value.attachments.keys.toList())
        assertTrue(local.outbox.isEmpty())
        // Opening it needs no download.
        assertEquals("Flour", session.fileOf(added).readText())
        assertFalse(server.requests.any { it.endsWith("/content") })
        assertEquals(emptyList<String>(), files.uploads())
        session.close()
    }

    @Test
    fun `refuses a file larger than the server takes`() = runBlocking {
        val session = session(maxAttachmentSize = 4)
        assertEquals(FileProblem.TOO_LARGE, session.addFile("t1", "a.txt", null, 5) { error("A file too large is not read") })
        // The size was not known: the copy stops after one byte too many.
        assertEquals(FileProblem.TOO_LARGE, session.addFile("t1", "b.txt", null, null) { "Flour".byteInputStream() })
        assertNull(session.addFile("t1", "c.txt", null, null) { "Oats".byteInputStream() })
        assertEquals(listOf("c.txt" to "application/octet-stream"), session.view.value.attachments.values.map { it.name to it.mimeType })
        assertEquals(1, files.uploads().size)
        session.close()
    }

    @Test
    fun `drops a file the server refuses, and says why`() = runBlocking {
        server.pages += page("c1", lists = listOf(list("l1")), tasks = listOf(task("t1", "l1")))
        val session = session()
        session.sync()
        val refused = async(start = CoroutineStart.UNDISPATCHED) { session.refusedFiles.take(3).toList() }
        server.uploadStatuses += listOf(413, 507, 404)
        for (name in listOf("a.txt", "b.txt", "c.txt")) session.addFile("t1", name, "text/plain", 1) { "x".byteInputStream() }
        session.sync()
        assertEquals(
            listOf(RefusedFile("a.txt", FileProblem.TOO_LARGE), RefusedFile("b.txt", FileProblem.QUOTA_EXCEEDED), RefusedFile("c.txt", FileProblem.FAILED)),
            withTimeout(5000) { refused.await() },
        )
        assertTrue(session.view.value.attachments.isEmpty())
        assertTrue(local.outbox.isEmpty())
        assertEquals(emptyList<String>(), files.uploads())
        assertFalse(session.status.value.offline)
        session.close()
    }

    @Test
    fun `keeps a file while the server cannot be reached, also after a restart, and uploads it later`() = runBlocking {
        server.pages += page("c1", lists = listOf(list("l1")), tasks = listOf(task("t1", "l1")))
        val session = session()
        session.sync()
        server.status = 503
        session.addFile("t1", "list.txt", "text/plain", 5) { "Flour".byteInputStream() }
        session.sync()
        assertTrue(session.status.value.offline)
        session.close()

        val again = session()
        again.awaitUnsent(1)
        val id = again.view.value.attachments.keys.single()
        assertEquals(setOf(id), again.uploading.value)
        server.status = null
        server.uploadStatuses += 500
        again.sync()
        assertEquals(setOf(id), again.uploading.value)
        again.sync()
        // Offline, then the server's error, then through.
        assertEquals(3, server.requests.count { it.endsWith("/attachments") })
        assertEquals(emptySet<String>(), again.uploading.value)
        again.close()
    }

    @Test
    fun `takes back a file that is not uploaded yet, and deletes one that is`() = runBlocking {
        val uploaded = Attachment("f1", "t1", "old.txt", "text/plain", 3, "anna", FakeServer.SERVER_TIME, seq = 2)
        server.pages += Changes(cursor = "c1", serverTime = FakeServer.SERVER_TIME, lists = listOf(list("l1")), tasks = listOf(task("t1", "l1")), attachments = listOf(uploaded))
        val session = session()
        session.sync()
        session.addFile("t1", "list.txt", "text/plain", 5) { "Flour".byteInputStream() }
        val id = session.uploading.value.single()
        session.deleteFile(id)
        session.deleteFile("f1")
        assertTrue(session.view.value.attachments.isEmpty())
        assertEquals(emptySet<String>(), session.uploading.value)
        assertEquals(emptyList<String>(), files.uploads())
        session.sync()
        assertFalse(server.requests.any { it.endsWith("/attachments") })
        assertEquals(listOf(Triple("attachment", Mutation.DELETE, "f1")), server.batches.single().map { Triple(it.type, it.op, it.id) })
        session.close()
    }

    @Test
    fun `downloads a file the first time it is opened`() = runBlocking {
        val attachment = Attachment("f1", "t1", "list.txt", "text/plain", 5, "anna", FakeServer.SERVER_TIME)
        server.files["f1"] = "Flour".toByteArray()
        val session = session()
        val file = session.fileOf(attachment)
        assertEquals("list.txt", file.name)
        assertEquals("Flour", file.readText())
        assertEquals(file, session.fileOf(attachment))
        assertEquals(1, server.requests.count { it.endsWith("/content") })
        // Gone from the server: nothing is kept.
        val gone = attachment.copy(id = "f2")
        assertEquals(404, assertThrows(HttpException::class.java) { runBlocking { session.fileOf(gone) } }.status)
        assertFalse(files.cached("f2", "list.txt").parentFile!!.listFiles().orEmpty().isNotEmpty())
        session.close()
    }

    /** The names of the files waiting to be uploaded. */
    private fun AttachmentFiles.uploads(): List<String> = upload("x").parentFile?.list()?.toList().orEmpty()

    private companion object {
        /** FakeServer.SERVER_TIME in milliseconds. */
        const val SERVER_MILLIS = 1_797_240_600_000L

        /** An invite link's token, as the server makes them. */
        const val TOKEN = "0123456789abcdefABCDEF0123456789"
    }
}
