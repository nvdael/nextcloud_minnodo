package nu.vandael.minnodo.ui.main

import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.LinkAnnotation
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.serialization.json.JsonPrimitive
import nu.vandael.minnodo.data.FakeServer
import nu.vandael.minnodo.data.api.ListUser
import nu.vandael.minnodo.model.Access
import nu.vandael.minnodo.model.Category
import nu.vandael.minnodo.model.Changes
import nu.vandael.minnodo.model.Member
import nu.vandael.minnodo.model.Person
import nu.vandael.minnodo.model.Setting
import nu.vandael.minnodo.model.Step
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.ui.LoggedIn
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.theme.MinnodoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * The screens as the user uses them, against a fake server: open a list, open a task and change
 * it, search, and change the settings. Runs on an emulator, not in CI; see docs/development.md#android.
 */
@RunWith(AndroidJUnit4::class)
class MainScreenTest {
    private val account = LoggedIn { changes() }
    private val compose = createComposeRule()

    // The screens go before the account does.
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(account).around(compose)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun text(
        @StringRes id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(15_000, condition)

    /**
     * Has the fake server keep the change the test makes next, as a real one would; see
     * [FakeServer.kept]. Without it the screen would go back to the seed at the next sync.
     */
    private fun serverKeeps(
        tasks: List<Task> = emptyList(),
        settings: List<Setting> = emptyList(),
    ) {
        account.server.kept += Changes(cursor = "c2", serverTime = FakeServer.SERVER_TIME, tasks = tasks, settings = settings)
    }

    /** Opens the task with its steps, from the start screen through its list. */
    private fun openTask() {
        compose.setContent { MinnodoTheme { MainScreen(account.session, onLogOut = {}) } }
        compose.onNodeWithText("Work").performClick()
        compose.onNodeWithText(TITLE).performClick()
        compose.onNodeWithText("Outline").assertIsDisplayed()
    }

    @Test
    fun opensATaskFromItsList() {
        openTask()
        compose.onNode(hasSetTextAction() and hasText(TITLE)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.minnodo_add_to_my_day)).assertIsDisplayed()
        // In a shared list it says who.
        compose.onNodeWithText(text(R.string.minnodo_created_by, "Anna", ""), substring = true).assertIsDisplayed()
    }

    @Test
    fun changesTheTitleInPlace() {
        openTask()
        val title = compose.onNode(hasSetTextAction() and hasText(TITLE))
        title.performClick()
        title.performTextReplacement("Write the annual report")
        compose.onNode(isFocused()).performImeAction()
        waitFor { account.sent { it.id == "t1" && it.fields?.get("title") == JsonPrimitive("Write the annual report") } }
    }

    @Test
    fun addsATicksAndKeepsTypingSteps() {
        openTask()
        compose.onNodeWithText(text(R.string.minnodo_next_step)).performClick()
        compose.onNode(isFocused()).performTextInput("Proofread")
        compose.onNode(isFocused()).performImeAction()
        waitFor { account.sent { it.type == "step" && it.fields?.get("title") == JsonPrimitive("Proofread") } }
        // The field stays, for the next step.
        compose.onNode(isFocused()).performTextInput("Send")
        compose.onNode(isFocused()).performImeAction()
        waitFor { account.sent { it.type == "step" && it.fields?.get("title") == JsonPrimitive("Send") } }

        compose.onNode(hasContentDescription(text(R.string.minnodo_mark_completed)) and hasAnySibling(hasText("Outline"))).performClick()
        waitFor { account.sent { it.id == "s1" && it.fields?.get("done") == JsonPrimitive(true) } }
    }

    @Test
    fun keepsANoteAndShowsItsLinks() {
        openTask()
        compose.onNodeWithText(text(R.string.minnodo_note)).performClick()
        // The first letter must not end the typing.
        compose.onNode(isFocused()).performTextInput("R")
        compose.onNode(isFocused()).performTextInput("oom at https://example.com/room.")
        serverKeeps(tasks = listOf(TASK.copy(note = NOTE, seq = 2)))
        // Leaving the screen saves what was typed.
        compose.onNodeWithContentDescription(text(R.string.minnodo_back)).performClick()
        waitFor { account.sent { it.id == "t1" && it.fields?.get("note") == JsonPrimitive(NOTE) } }

        compose.onNodeWithText(TITLE).performClick()
        waitFor { compose.onAllNodesWithText(NOTE).fetchSemanticsNodes().isNotEmpty() }
        val shown = compose.onNodeWithText(NOTE).fetchSemanticsNode().config[SemanticsProperties.Text].single { it.text == NOTE }
        val links = shown.getLinkAnnotations(0, shown.length).map { (it.item as LinkAnnotation.Url).url }
        // The full stop ends the sentence, not the address.
        assertEquals(listOf("https://example.com/room"), links)
    }

    @Test
    fun assignsATaskInASharedList() {
        account.server.listUsers["l1"] = listOf(ListUser("anna", "Anna", "owner"), ListUser("bram", "Bram"))
        openTask()
        compose.onNodeWithText(text(R.string.minnodo_assign_to)).performClick()
        // Who has the list comes from the server.
        waitFor { compose.onAllNodesWithText("Bram").fetchSemanticsNodes().isNotEmpty() }
        serverKeeps(tasks = listOf(TASK.copy(assigneeId = "bram", seq = 2)))
        compose.onNodeWithText("Bram").performClick()
        waitFor { account.sent { it.id == "t1" && it.fields?.get("assigneeId") == JsonPrimitive("bram") } }
        compose.onNodeWithText(text(R.string.minnodo_assigned_to, "Bram")).assertIsDisplayed()
    }

    @Test
    fun deletesATaskAfterAsking() {
        openTask()
        compose.onNodeWithContentDescription(text(R.string.minnodo_delete_task)).performClick()
        compose.onNode(hasText(text(R.string.minnodo_delete_task)) and hasClickAction()).performClick()
        // The task screen closes, and the list no longer shows it.
        waitFor { compose.onAllNodesWithText(TITLE).fetchSemanticsNodes().isEmpty() }
        // The deletion is sent once it can no longer be undone: after the message's 10 seconds.
        compose.mainClock.advanceTimeBy(10_000)
        waitFor { account.sent { it.id == "t1" && it.isDelete } }
    }

    /** Opens the settings from the start screen. */
    private fun openSettings(onLogOut: () -> Unit = {}) {
        compose.setContent { MinnodoTheme { MainScreen(account.session, onLogOut = onLogOut) } }
        compose.onNodeWithContentDescription(text(R.string.minnodo_settings)).performClick()
    }

    /** Scrolls the settings to what matches. */
    private fun settings(matcher: SemanticsMatcher) = compose.onNode(hasScrollToIndexAction()).performScrollToNode(matcher)

    @Test
    fun searchShowsCompletedTasksOnRequest() {
        compose.setContent { MinnodoTheme { MainScreen(account.session, onLogOut = {}) } }
        compose.onNodeWithContentDescription(text(R.string.minnodo_search)).performClick()
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("write")
        compose.onNodeWithText(TITLE).assertIsDisplayed()
        compose.onNodeWithText(MINUTES).assertDoesNotExist()

        compose.onNodeWithContentDescription(text(R.string.minnodo_show_completed)).performClick()
        compose.onNodeWithText(MINUTES).assertIsDisplayed()

        // Only completed tasks match: the screen says so.
        field.performTextReplacement("minutes")
        compose.onNodeWithContentDescription(text(R.string.minnodo_show_completed)).performClick()
        compose.onNodeWithText(text(R.string.minnodo_search_only_completed)).assertIsDisplayed()
    }

    @Test
    fun changesASettingForEveryDevice() {
        openSettings()
        val addToTop = hasText(text(R.string.minnodo_setting_add_to_top))
        settings(addToTop)
        serverKeeps(settings = listOf(Setting("addToTop", JsonPrimitive(true), seq = 2)))
        compose.onNode(addToTop).performClick()
        waitFor { account.sent { it.type == "setting" && it.id == "addToTop" && it.fields?.get("value") == JsonPrimitive(true) } }
        compose.onNode(addToTop).assertIsOn()
    }

    @Test
    fun managesTheCategories() {
        openSettings()
        val newCategory = hasSetTextAction() and hasText(text(R.string.minnodo_new_category))
        settings(newCategory)
        compose.onNode(newCategory).performClick()
        compose.onNode(isFocused()).performTextInput("Travel")
        compose.onNode(isFocused()).performImeAction()
        waitFor { account.sent { it.type == "category" && it.fields?.get("name") == JsonPrimitive("Travel") } }

        // A name another category has is not added, ignoring case.
        compose.onNode(isFocused()).performTextInput("budget")
        compose.onNode(isFocused()).performImeAction()
        compose.onNodeWithText(text(R.string.minnodo_category_taken)).assertIsDisplayed()

        val name = hasSetTextAction() and hasText("Budget")
        settings(name)
        compose.onNode(name).performClick()
        compose.onNode(isFocused()).performTextReplacement("Home")
        compose.onNode(isFocused()).performImeAction()
        waitFor { account.sent { it.type == "category" && it.id == "c1" && it.fields?.get("name") == JsonPrimitive("Home") } }

        compose.onNodeWithContentDescription(text(R.string.minnodo_delete_category, "Garden")).performClick()
        waitFor { account.sent { it.type == "category" && it.id == "c2" && it.isDelete } }
    }

    @Test
    fun logsOutAfterAsking() {
        var loggedOut = false
        openSettings { loggedOut = true }
        val logOut = hasText(text(R.string.minnodo_log_out)) and hasClickAction()
        compose.onNode(logOut).performClick()
        compose.onNodeWithText(text(R.string.minnodo_log_out_question)).assertIsDisplayed()
        compose.onNode(logOut and hasAnyAncestor(isDialog())).performClick()
        waitFor { loggedOut }
    }

    private companion object {
        const val TITLE = "Write the report"
        const val NOTE = "Room at https://example.com/room."
        const val MINUTES = "Write the minutes"
        const val CREATED = "2026-12-14T09:00:00.000Z"

        /** The task the tests open. */
        val TASK = Task(id = "t1", listId = "l1", title = TITLE, position = "a0", createdAt = CREATED, createdBy = "anna", seq = 1)

        /** A shared list with one task and its step. */
        fun changes() = Changes(
            cursor = "c1",
            serverTime = FakeServer.SERVER_TIME,
            lists =
            listOf(
                TaskList(id = "l0", ownerId = "anna", name = "Tasks", isDefault = true, createdAt = CREATED, seq = 1),
                TaskList(id = "l1", ownerId = "anna", name = "Work", createdAt = CREATED, seq = 1),
            ),
            members =
            listOf(
                Member(id = "m1", listId = "l1", type = "user", principal = "bram", displayName = "Bram", addedBy = "anna", createdAt = CREATED, seq = 1),
            ),
            access = listOf(Access("l0", "owner", granted = true, seq = 1), Access("l1", "owner", granted = true, seq = 1)),
            tasks =
            listOf(
                TASK,
                Task(
                    id = "t2",
                    listId = "l1",
                    title = MINUTES,
                    position = "a1",
                    createdAt = CREATED,
                    createdBy = "anna",
                    completedAt = CREATED,
                    completedBy = "anna",
                    seq = 1,
                ),
            ),
            steps = listOf(Step(id = "s1", taskId = "t1", title = "Outline", position = "a0", seq = 1)),
            categories =
            listOf(
                Category(id = "c1", name = "Budget", color = "green", seq = 1),
                Category(id = "c2", name = "Garden", color = "teal", seq = 1),
            ),
            people = listOf(Person("anna", "Anna"), Person("bram", "Bram")),
        )
    }
}
