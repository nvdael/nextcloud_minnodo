package nu.vandael.minnodo.ui.main

import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.LinkAnnotation
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.serialization.json.JsonPrimitive
import nu.vandael.minnodo.data.FakeServer
import nu.vandael.minnodo.data.api.ListUser
import nu.vandael.minnodo.model.Access
import nu.vandael.minnodo.model.Changes
import nu.vandael.minnodo.model.Member
import nu.vandael.minnodo.model.Person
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
 * it. Runs on an emulator, not in CI; see docs/development.md#android.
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

    private val view get() = account.session.view.value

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
        waitFor { view.steps.values.any { it.taskId == "t1" && it.title == "Proofread" } }
        // The field stays, for the next step.
        compose.onNode(isFocused()).performTextInput("Send")
        compose.onNode(isFocused()).performImeAction()
        waitFor { view.steps.values.any { it.taskId == "t1" && it.title == "Send" } }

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
        // Leaving the screen saves what was typed.
        compose.onNodeWithContentDescription(text(R.string.minnodo_back)).performClick()
        waitFor { view.tasks["t1"]?.note == NOTE }

        compose.onNodeWithText(TITLE).performClick()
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
        compose.onNodeWithText("Bram").performClick()
        waitFor { view.tasks["t1"]?.assigneeId == "bram" }
        compose.onNodeWithText(text(R.string.minnodo_assigned_to, "Bram")).assertIsDisplayed()
    }

    @Test
    fun deletesATaskAfterAsking() {
        openTask()
        compose.onNodeWithContentDescription(text(R.string.minnodo_delete_task)).performClick()
        compose.onNode(hasText(text(R.string.minnodo_delete_task)) and hasClickAction()).performClick()
        // The task screen closes, and the list no longer shows it.
        waitFor { compose.onAllNodesWithText(TITLE).fetchSemanticsNodes().isEmpty() }
        waitFor { account.sent { it.id == "t1" && it.isDelete } }
    }

    private companion object {
        const val TITLE = "Write the report"
        const val NOTE = "Room at https://example.com/room."
        const val CREATED = "2026-12-14T09:00:00.000Z"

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
            tasks = listOf(Task(id = "t1", listId = "l1", title = TITLE, position = "a0", createdAt = CREATED, createdBy = "anna", seq = 1)),
            steps = listOf(Step(id = "s1", taskId = "t1", title = "Outline", position = "a0", seq = 1)),
            people = listOf(Person("anna", "Anna"), Person("bram", "Bram")),
        )
    }
}
