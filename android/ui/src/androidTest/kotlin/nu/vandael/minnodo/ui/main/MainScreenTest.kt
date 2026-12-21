package nu.vandael.minnodo.ui.main

import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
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
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.LinkAnnotation
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import nu.vandael.minnodo.data.FakeServer
import nu.vandael.minnodo.data.FakeServer.Companion.API
import nu.vandael.minnodo.data.api.Invite
import nu.vandael.minnodo.data.api.ListUser
import nu.vandael.minnodo.data.api.Sharee
import nu.vandael.minnodo.model.Access
import nu.vandael.minnodo.model.Attachment
import nu.vandael.minnodo.model.Category
import nu.vandael.minnodo.model.Changes
import nu.vandael.minnodo.model.Files
import nu.vandael.minnodo.model.Member
import nu.vandael.minnodo.model.Person
import nu.vandael.minnodo.model.Setting
import nu.vandael.minnodo.model.Snapshot
import nu.vandael.minnodo.model.Step
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.ui.Destination
import nu.vandael.minnodo.ui.LoggedIn
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.theme.MinnodoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * The screens as the user uses them, against a fake server: open a list, open a task and change
 * it, share a list, leave one and join one, search, and change the settings. Runs on an emulator, not in CI; see docs/development.md#android.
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

    /** Whether something on the screen matches. */
    private fun shows(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    /**
     * Has the fake server keep the change the test makes next, as a real one would; see
     * [FakeServer.kept]. Without it the screen would go back to the seed at the next sync.
     */
    private fun serverKeeps(
        tasks: List<Task> = emptyList(),
        settings: List<Setting> = emptyList(),
        lists: List<TaskList> = emptyList(),
        access: List<Access> = emptyList(),
    ) {
        account.server.kept +=
            Changes(cursor = "c2", serverTime = FakeServer.SERVER_TIME, lists = lists, access = access, tasks = tasks, settings = settings)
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
    fun opensAListReadyToAddATaskAsTheWidgetDoes() {
        val destination = MutableStateFlow<Destination?>(Destination.OfList(WORK.id, adding = true))
        compose.setContent { MinnodoTheme { MainScreen(account.session, onLogOut = {}, destination = destination) } }
        waitFor { shows(hasSetTextAction() and isFocused()) }
        compose.onNode(hasSetTextAction() and isFocused()).performTextInput("Book a room")
        compose.onNode(isFocused()).performImeAction()
        waitFor { account.sent { it.fields?.get("title") == JsonPrimitive("Book a room") && it.fields?.get("listId") == JsonPrimitive(WORK.id) } }
        assertEquals(null, destination.value)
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
    fun saysATaskAssignedToTheUserIsTheirs() {
        account.server.listUsers["l1"] = listOf(ListUser("anna", "Anna", "owner"), ListUser("bram", "Bram"))
        openTask()
        compose.onNodeWithText(text(R.string.minnodo_assign_to)).performClick()
        val you = text(R.string.minnodo_name_you, "Anna")
        waitFor { compose.onAllNodesWithText(you).fetchSemanticsNodes().isNotEmpty() }
        serverKeeps(tasks = listOf(TASK.copy(assigneeId = "anna", seq = 2)))
        compose.onNodeWithText(you).performClick()
        waitFor { account.sent { it.id == "t1" && it.fields?.get("assigneeId") == JsonPrimitive("anna") } }
        compose.onNodeWithText(text(R.string.minnodo_assigned_to_you)).assertIsDisplayed()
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

    @Test
    fun showsTheFilesOfATaskAndDeletesOneAfterAsking() {
        // Added elsewhere.
        account.server.pages += Changes(cursor = "c2", serverTime = FakeServer.SERVER_TIME, attachments = listOf(AGENDA))
        runBlocking { account.session.sync() }
        openTask()
        compose.onNodeWithText(AGENDA.name).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(Files.formatSize(AGENDA.size, context.resources.configuration.locales[0])).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.minnodo_add_file)).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.minnodo_delete_file)).performClick()
        compose.onNode(hasText(text(R.string.minnodo_delete_file)) and hasClickAction()).performClick()
        waitFor { account.sent { it.type == "attachment" && it.id == AGENDA.id && it.isDelete } }
    }

    @Test
    fun saysWhyTheServerRefusedAFile() {
        openTask()
        account.server.uploadStatuses += 507
        runBlocking { account.session.addFile("t1", "Budget.ods", null, 3) { "abc".byteInputStream() } }
        waitFor { shows(hasText(text(R.string.minnodo_file_quota_exceeded, "Budget.ods"))) }
        // It is no longer with the task.
        compose.onNodeWithText("Budget.ods").assertDoesNotExist()
    }

    /** Opens the share screen of the list Work, from its list's screen. */
    private fun openShare() {
        compose.setContent { MinnodoTheme { MainScreen(account.session, onLogOut = {}) } }
        compose.onNodeWithText("Work").performClick()
        compose.onNodeWithContentDescription(text(R.string.minnodo_share_list)).performClick()
        compose.onNodeWithText(text(R.string.minnodo_people_with_access)).assertIsDisplayed()
    }

    @Test
    fun sharesAListWithSomeoneFound() {
        account.server.sharees = listOf(Sharee("user", "bram", "Bram"), Sharee("user", "carla", "Carla"))
        openShare()
        compose.onNode(hasSetTextAction() and hasText(text(R.string.minnodo_add_people))).performTextInput("a")
        waitFor { shows(hasText("Carla")) }
        // Bram has the list already, so he is not found again.
        compose.onAllNodesWithText("Bram").assertCountEquals(1)
        compose.onNodeWithText("Carla").performClick()
        waitFor { account.server.bodyOf("POST $API/lists/l1/members") == """{"type":"user","principal":"carla"}""" }
    }

    @Test
    fun removesSomeoneAndTurnsTheInviteLinkOnAndOff() {
        openShare()
        compose.onNodeWithContentDescription(text(R.string.minnodo_remove_person, "Bram")).performClick()
        waitFor { "DELETE $API/lists/l1/members/m1" in account.server.requests }

        // The screen waits for each call before it takes the next.
        val create = hasText(text(R.string.minnodo_create_link)) and hasClickAction() and isEnabled()
        waitFor { shows(create) }
        serverKeeps(lists = listOf(WORK.copy(inviteToken = TOKEN, seq = 2)))
        compose.onNode(create).performClick()
        waitFor { shows(hasText("${account.server.address}/index.php/apps/minnodo/invite/$TOKEN")) }

        compose.onNodeWithContentDescription(text(R.string.minnodo_link_options)).performClick()
        compose.onNodeWithText(text(R.string.minnodo_limit_access)).performClick()
        waitFor { "DELETE $API/lists/l1/invite" in account.server.requests }
    }

    @Test
    fun leavesAListAfterAsking() {
        compose.setContent { MinnodoTheme { MainScreen(account.session, onLogOut = {}) } }
        compose.onNodeWithText("Family").performClick()
        compose.onNodeWithContentDescription(text(R.string.minnodo_list_options)).performClick()
        compose.onNodeWithText(text(R.string.minnodo_leave_list)).performClick()
        compose.onNodeWithText(text(R.string.minnodo_leave_list_message, "Family")).assertIsDisplayed()
        serverKeeps(access = listOf(Access("l2", "member", granted = false, seq = 2)))
        compose.onNode(hasText(text(R.string.minnodo_leave_list)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        waitFor { "POST $API/lists/l2/leave" in account.server.requests }
        // The list closes, and the start screen no longer has it.
        waitFor { !shows(hasText("Family")) }
        compose.onNodeWithText("Work").assertIsDisplayed()
    }

    @Test
    fun joinsAListWithItsInviteLink() {
        account.server.invites[TOKEN] = Invite(listId = "l3", name = "Holiday", ownerId = "carla", ownerName = "Carla", memberCount = 2)
        account.server.snapshots["l3"] = Snapshot(FakeServer.SERVER_TIME, lists = listOf(HOLIDAY), people = listOf(Person("carla", "Carla")))
        compose.setContent { MinnodoTheme { MainScreen(account.session, onLogOut = {}) } }
        compose.onNodeWithContentDescription(text(R.string.minnodo_join_a_list)).performClick()
        val field = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
        // A link being typed is not whole yet: the field says it is not a link only after Done.
        field.performTextInput("h")
        compose.onNodeWithText(text(R.string.minnodo_join_paste)).assertIsDisplayed()
        field.performImeAction()
        compose.onNodeWithText(text(R.string.minnodo_not_invite_link)).assertIsDisplayed()
        // Or after a paste.
        field.performTextReplacement("")
        field.performTextInput("https://example.com/lists/holiday")
        compose.onNodeWithText(text(R.string.minnodo_not_invite_link)).assertIsDisplayed()
        // Only a whole link is looked up: a wrong token counts against the server's protection.
        assertTrue(account.server.requests.none { "/invites/" in it })

        // The link may come with the words of whoever sent it.
        field.performTextReplacement("Join my list: https://cloud.example.com/index.php/apps/minnodo/invite/$TOKEN")
        waitFor { shows(hasText(text(R.string.minnodo_join_named, "Holiday"))) }
        val others = context.resources.getQuantityString(R.plurals.minnodo_invite_others, 2, 2)
        compose.onNodeWithText(text(R.string.minnodo_invite_owner, "Carla") + " " + others).assertIsDisplayed()

        serverKeeps(access = listOf(Access("l3", "member", granted = true, seq = 2)))
        compose.onNodeWithText(text(R.string.minnodo_join)).performClick()
        waitFor { "POST $API/invites/$TOKEN/join" in account.server.requests }
        // The list opens, with what the server has of it.
        waitFor { !shows(isDialog()) && shows(hasText("Holiday")) }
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

    internal companion object {
        const val TITLE = "Write the report"
        const val NOTE = "Room at https://example.com/room."
        const val MINUTES = "Write the minutes"
        const val CREATED = "2026-12-14T09:00:00.000Z"
        const val TOKEN = "0123456789abcdefABCDEF0123456789"

        /** A list of the user's own, which they share. */
        val WORK = TaskList(id = "l1", ownerId = "anna", name = "Work", createdAt = CREATED, seq = 1)

        /** The list the tests join with its invite link. */
        val HOLIDAY = TaskList(id = "l3", ownerId = "carla", name = "Holiday", createdAt = CREATED, seq = 1)

        /** A file of the task the tests open. */
        val AGENDA = Attachment(id = "f1", taskId = "t1", name = "Agenda.pdf", mimeType = "application/pdf", size = 1536, uploadedBy = "bram", createdAt = CREATED, seq = 1)

        /** The task the tests open. */
        val TASK = Task(id = "t1", listId = "l1", title = TITLE, position = "a0", createdAt = CREATED, createdBy = "anna", seq = 1)

        /** A shared list with one task and its step, and a list someone else shares with the user. */
        fun changes() = Changes(
            cursor = "c1",
            serverTime = FakeServer.SERVER_TIME,
            lists =
            listOf(
                TaskList(id = "l0", ownerId = "anna", name = "Tasks", isDefault = true, createdAt = CREATED, seq = 1),
                WORK,
                TaskList(id = "l2", ownerId = "carla", name = "Family", createdAt = CREATED, seq = 1),
            ),
            members =
            listOf(
                Member(id = "m1", listId = "l1", type = "user", principal = "bram", displayName = "Bram", addedBy = "anna", createdAt = CREATED, seq = 1),
                Member(id = "m2", listId = "l2", type = "user", principal = "anna", displayName = "Anna", addedBy = "carla", createdAt = CREATED, seq = 1),
            ),
            access =
            listOf(
                Access("l0", "owner", granted = true, seq = 1),
                Access("l1", "owner", granted = true, seq = 1),
                Access("l2", "member", granted = true, seq = 1),
            ),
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
            people = listOf(Person("anna", "Anna"), Person("bram", "Bram"), Person("carla", "Carla")),
        )
    }
}
