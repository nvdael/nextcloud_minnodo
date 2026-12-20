package nu.vandael.minnodo.data

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import nu.vandael.minnodo.data.account.Account
import nu.vandael.minnodo.data.account.AccountStore
import nu.vandael.minnodo.data.account.KeystoreSecretBox
import nu.vandael.minnodo.data.api.MinnodoApi
import nu.vandael.minnodo.data.api.minnodoHttpClient
import nu.vandael.minnodo.data.db.MinnodoDatabase
import nu.vandael.minnodo.data.db.RoomStore
import nu.vandael.minnodo.model.Access
import nu.vandael.minnodo.model.Changes
import nu.vandael.minnodo.model.Mutation
import nu.vandael.minnodo.model.Person
import nu.vandael.minnodo.model.Search
import nu.vandael.minnodo.model.Setting
import nu.vandael.minnodo.model.Step
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.TaskList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What only a device has: Room, the Keystore and the app's files. Runs on an emulator, not in CI;
 * see docs/development.md#android.
 */
@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = FakeServer()
    private val http = minnodoHttpClient("Minnodo Test (Android)")
    private val preferences = context.getSharedPreferences("minnodo_test_account", Context.MODE_PRIVATE)
    private val box = KeystoreSecretBox("minnodo_test_box")
    private val account = Account("test", server.address, "anna", "anna", "Anna")

    @Before
    fun clean() {
        preferences.edit().clear().commit()
        context.databaseList().filter { it.startsWith("minnodo-") }.forEach { context.deleteDatabase(it) }
        AttachmentFiles.of(context, account.id).deleteAll()
    }

    @After
    fun closeServer() = server.close()

    private fun open(name: String) = Room.databaseBuilder(context, MinnodoDatabase::class.java, name).build()

    private fun session(name: String) = Session(
        account = account,
        api = MinnodoApi(http, server.loginFor()),
        local = RoomStore(open(name)),
        files = AttachmentFiles.of(context, account.id),
        onUnauthorized = {},
        sendDelayMillis = 600_000,
    )

    private fun graph() = Minnodo(context, http, AccountStore(preferences, box)) { open(it.databaseName) }

    private suspend fun Session.awaitStatus(predicate: (SyncStatus) -> Boolean) = withTimeout(10_000) { status.first(predicate) }

    @Test
    fun keepsTheServerStateAndTheOutboxInRoom() = runBlocking {
        val created = "2026-12-14T09:00:00.000Z"
        server.pages +=
            Changes(
                cursor = "c1",
                serverTime = FakeServer.SERVER_TIME,
                lists = listOf(TaskList(id = "l1", ownerId = "anna", name = "Groceries", createdAt = created, seq = 1)),
                access = listOf(Access("l1", "owner", true, 2)),
                tasks = listOf(Task(id = "t1", listId = "l1", title = "Milk", position = "a0", createdAt = created, createdBy = "anna", seq = 3)),
                steps = listOf(Step(id = "s1", taskId = "t1", title = "Oat", position = "a0", seq = 4)),
                settings = listOf(Setting("addToTop", JsonPrimitive(true), 5)),
                people = listOf(Person("anna", "Anna de Vries")),
            )
        val first = session("minnodo-test.db")
        first.sync()
        first.mutate("task", Mutation.UPSERT, "t1", buildJsonObject { put("title", "Bread") })
        first.awaitStatus { it.unsent == 1 }
        val view = first.view.value
        assertEquals("Bread", view.tasks["t1"]?.title)
        first.close()

        val second = session("minnodo-test.db")
        second.awaitStatus { it.loaded }
        assertEquals(view, second.view.value)
        assertEquals(1, second.status.value.unsent)
        assertTrue(second.status.value.complete)
        second.sync()
        assertEquals(listOf("", "c1"), server.cursors)
        assertEquals(JsonPrimitive("Bread"), server.batches.single().single().fields?.get("title"))
        assertEquals(0, second.status.value.unsent)
        second.close()
    }

    @Test
    fun searchesWithAndroidsOwnTextRules() {
        // Android's regular expressions and Unicode tables are not the JVM's; see testdata/search.json.
        assertEquals(listOf("buy", "milk"), Search.words("  Buy\tMILK\u00a0 "))
        val task = Task(id = "t1", listId = "l1", title = "Crème brûlée", note = "Oat milk")
        assertTrue(Search.isFound(task, listOf("Bread"), Search.words("creme BREAD milk")))
        assertFalse(Search.isFound(task, emptyList(), Search.words("tea")))
    }

    @Test
    fun sealsTheAppPasswordWithTheKeystore() {
        val store = AccountStore(preferences, box)
        store.save(account, "app-password")
        assertFalse(preferences.all.values.any { it.toString().contains("app-password") })
        assertEquals(account, store.account())
        assertEquals("app-password", store.appPassword())
        store.forgetAppPassword()
        assertEquals(account, store.account())
        assertNull(store.appPassword())
        store.remove()
        assertNull(store.account())
    }

    @Test
    fun logsInAndOut() = runBlocking {
        val minnodo = graph()
        assertEquals(AccountState.None, minnodo.state.value)
        minnodo.logIn(server.loginFor("first"))
        val session = (minnodo.state.value as AccountState.LoggedIn).session
        session.awaitStatus { it.complete }
        assertEquals("Anna", session.account.displayName)
        val file = context.getDatabasePath(session.account.databaseName)
        assertTrue(file.exists())

        minnodo.logOut().join()
        assertEquals(AccountState.None, minnodo.state.value)
        assertFalse(file.exists())
        assertNull(AccountStore(preferences, box).account())
        assertTrue("DELETE /ocs/v2.php/core/apppassword" in server.requests)
    }

    @Test
    fun keepsTheUsersColourUntilLoggingOut() = runBlocking {
        server.theming = buildJsonObject { put("color", "#c2185b") }
        val minnodo = graph()
        assertNull(minnodo.themeColor.value)
        minnodo.logIn(server.loginFor())
        assertEquals(0xFFC2185B.toInt(), minnodo.themeColor.value)
        // Kept for the next start, also offline.
        assertEquals(0xFFC2185B.toInt(), AccountStore(preferences, box).themeColor())

        // The user chose another colour in Nextcloud: the app takes it when it next comes to the front.
        server.theming = buildJsonObject { put("color", "#2e7d32") }
        val session = (minnodo.state.value as AccountState.LoggedIn).session
        val polling = launch(Dispatchers.Default) { session.poll() }
        withTimeout(10_000) { minnodo.themeColor.first { it == 0xFF2E7D32.toInt() } }
        polling.cancel()

        minnodo.logOut().join()
        assertNull(minnodo.themeColor.value)
        assertNull(AccountStore(preferences, box).themeColor())
    }

    @Test
    fun refusesAServerWithoutMinnodo() = runBlocking {
        server.capabilities = null
        val minnodo = graph()
        try {
            minnodo.logIn(server.loginFor())
            fail("Logged in without Minnodo")
        } catch (_: MinnodoMissingException) {
            // As it should.
        }
        assertEquals(AccountState.None, minnodo.state.value)
        assertTrue("DELETE /ocs/v2.php/core/apppassword" in server.requests)
    }

    @Test
    fun keepsTheDataOfARevokedLoginForTheSameAccountOnly() = runBlocking {
        val minnodo = graph()
        minnodo.logIn(server.loginFor("first"))
        val session = (minnodo.state.value as AccountState.LoggedIn).session
        session.awaitStatus { it.complete }

        server.status = 401
        session.mutate("setting", Mutation.UPSERT, "addToTop", buildJsonObject { put("value", true) })
        session.awaitStatus { it.unsent == 1 }
        session.sync()
        val revoked = withTimeout(10_000) { minnodo.state.first { it is AccountState.NeedsLogin } } as AccountState.NeedsLogin
        assertEquals(1, revoked.unsent)
        assertNull(AccountStore(preferences, box).appPassword())

        // The same account logs in again and sends what was waiting.
        server.status = null
        minnodo.logIn(server.loginFor("second"))
        val again = (minnodo.state.value as AccountState.LoggedIn).session
        assertEquals(revoked.account.id, again.account.id)
        again.awaitStatus { it.complete && it.unsent == 0 }
        assertEquals("addToTop", server.batches.single().single().id)

        // Another account: the data of the first goes.
        val file = context.getDatabasePath(again.account.databaseName)
        server.userId = "bram"
        minnodo.logIn(server.loginFor("third"))
        val other = (minnodo.state.value as AccountState.LoggedIn).session
        assertNotEquals(again.account.id, other.account.id)
        assertFalse(file.exists())
        minnodo.logOut().join()
    }
}
