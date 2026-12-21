package nu.vandael.minnodo.ui.tasks

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import nu.vandael.minnodo.data.FakeServer
import nu.vandael.minnodo.data.setSetting
import nu.vandael.minnodo.model.Access
import nu.vandael.minnodo.model.Changes
import nu.vandael.minnodo.model.Mutation
import nu.vandael.minnodo.model.Setting
import nu.vandael.minnodo.model.SmartLists.SmartList
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.model.TaskPref
import nu.vandael.minnodo.ui.Destination
import nu.vandael.minnodo.ui.LoggedIn
import nu.vandael.minnodo.ui.main.MainScreen
import nu.vandael.minnodo.ui.theme.MinnodoTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * A task just added shows, also where it goes below or above what the screen shows of a long list.
 * Runs on an emulator, not in CI; see docs/development.md#android.
 */
@RunWith(AndroidJUnit4::class)
class AddTaskTest {
    private val account = LoggedIn { changes() }
    private val compose = createComposeRule()

    // The screens go before the account does.
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(account).around(compose)

    private val newTask: SemanticsMatcher = hasText(NEW) and !hasSetTextAction()

    /** Opens [destination] with the bar to add a task focused, and adds [NEW]. */
    private fun add(
        destination: Destination,
        before: () -> Unit = {},
    ) {
        serverKeepsTheNewTask()
        compose.setContent { MinnodoTheme { MainScreen(account.session, onLogOut = {}, destination = MutableStateFlow(destination)) } }
        compose.waitUntil(15_000) { compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        before()
        compose.onNode(hasSetTextAction() and isFocused()).performTextInput(NEW)
        compose.onNode(hasSetTextAction() and isFocused()).performImeAction()
        compose.waitUntil(15_000) { compose.onAllNodes(newTask).fetchSemanticsNodes().isNotEmpty() }
    }

    /**
     * Has the fake server keep [NEW] once the app sends it, as a real one would. Without it the
     * task goes again at the sync after it is sent (see [FakeServer.kept]): on a slow emulator
     * before the test has seen it.
     */
    private fun serverKeepsTheNewTask() {
        account.server.keptOf = { batch ->
            batch.firstOrNull { it.type == "task" && it.text("title") == NEW }?.let { added ->
                Changes(
                    cursor = "c3",
                    serverTime = FakeServer.SERVER_TIME,
                    tasks = listOf(
                        Task(id = added.id, listId = added.text("listId")!!, title = NEW, position = added.text("position")!!, createdAt = CREATED, createdBy = "anna", seq = 2),
                    ),
                    taskPrefs =
                    batch
                        .filter { it.type == "taskPref" && it.id == added.id }
                        .map { TaskPref(added.id, myDayDate = it.text("myDayDate"), myDayPosition = it.text("myDayPosition"), seq = 2) },
                )
            }
        }
    }

    private fun Mutation.text(field: String) = fields?.get(field)?.jsonPrimitive?.contentOrNull

    /** That the new task shows whole above the bar to add a task. */
    private fun assertShowsTheNewTask() {
        compose.waitForIdle()
        compose.onNode(newTask).assertIsDisplayed()
        val task = compose.onNode(newTask).fetchSemanticsNode().boundsInRoot
        val bar = compose.onNode(hasSetTextAction() and isFocused()).fetchSemanticsNode().boundsInRoot
        assertTrue("$task should be above $bar", task.bottom <= bar.top)
    }

    @Test
    fun scrollsDownToATaskAddedAtTheBottom() {
        add(Destination.OfList(TASKS.id, adding = true))
        assertShowsTheNewTask()
    }

    @Test
    fun scrollsDownToATaskAddedInASmartList() {
        add(Destination.OfSmartList(SmartList.MY_DAY, adding = true))
        assertShowsTheNewTask()
    }

    @Test
    fun scrollsUpToATaskAddedOnTop() {
        // Kept by the server too, so the next sync does not undo it.
        account.server.kept += Changes(cursor = "c2", serverTime = FakeServer.SERVER_TIME, settings = listOf(Setting("addToTop", JsonPrimitive(true), seq = 2)))
        runBlocking { account.session.setSetting("addToTop", true) }
        add(Destination.OfList(TASKS.id, adding = true)) {
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(COUNT - 1)
        }
        assertShowsTheNewTask()
    }

    private companion object {
        const val NEW = "Water the plants"
        const val COUNT = 30
        const val CREATED = "2026-12-14T09:00:00.000Z"

        val TASKS = TaskList(id = "l0", ownerId = "anna", name = "Tasks", isDefault = true, createdAt = CREATED, seq = 1)

        /**
         * The default list, with more tasks than the screen can show; all of them are in My Day.
         * Without a star, so that a new task goes below them in the list too.
         */
        fun changes() = Changes(
            cursor = "c1",
            serverTime = FakeServer.SERVER_TIME,
            lists = listOf(TASKS),
            access = listOf(Access(TASKS.id, "owner", granted = true, seq = 1)),
            tasks =
            (1..COUNT).map { n ->
                Task(id = "t$n", listId = TASKS.id, title = "Task $n", position = "b${n + 10}", createdAt = CREATED, createdBy = "anna", seq = 1)
            },
            taskPrefs = (1..COUNT).map { n -> TaskPref("t$n", myDayDate = LocalDate.now().toString(), myDayPosition = "b${n + 10}", seq = 1) },
        )
    }
}
