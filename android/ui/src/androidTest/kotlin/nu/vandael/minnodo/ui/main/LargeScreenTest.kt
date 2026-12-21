package nu.vandael.minnodo.ui.main

import android.content.res.Resources
import android.os.SystemClock
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import nu.vandael.minnodo.ui.LoggedIn
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.theme.MinnodoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.FileInputStream

/**
 * The screens on a large screen, where they show side by side: the emulator gets a tablet's size
 * while the tests run. Runs on an emulator, not in CI; see docs/development.md#android.
 */
@RunWith(AndroidJUnit4::class)
class LargeScreenTest {
    private val account = LoggedIn { MainScreenTest.changes() }
    private val compose = createComposeRule()

    // The screen is large before the screens start.
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(account).around(LargeScreen()).around(compose)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** That nothing has the focus, so that the keyboard stays closed. */
    private fun assertNothingFocused() = compose.onAllNodes(isFocused()).assertCountEquals(0)

    @Test
    fun opensAndClosesAListAndATaskWithoutStartingToType() {
        compose.setContent { MinnodoTheme { MainScreen(account.session, onLogOut = {}) } }
        compose.onNodeWithText("Work").performClick()
        compose.onNodeWithText(MainScreenTest.TITLE).assertIsDisplayed()
        assertNothingFocused()

        compose.onNodeWithText(MainScreenTest.TITLE).performClick()
        compose.onNodeWithText("Outline").assertIsDisplayed()
        assertNothingFocused()

        compose.onNodeWithContentDescription(context.getString(R.string.minnodo_back)).performClick()
        compose.waitUntil { compose.onAllNodes(hasText("Outline")).fetchSemanticsNodes().isEmpty() }
        assertNothingFocused()
    }
}

/**
 * Gives the emulator a tablet's size and density, and its own back afterwards. Each time it waits
 * until the app has the new size, so that no screen starts while the size still changes.
 */
private class LargeScreen : ExternalResource() {
    override fun before() {
        shell("wm size 2560x1600")
        shell("wm density 320")
        waitUntil { Resources.getSystem().configuration.screenWidthDp >= EXPANDED }
    }

    override fun after() {
        shell("wm size reset")
        shell("wm density reset")
        waitUntil { Resources.getSystem().configuration.screenWidthDp < EXPANDED }
    }

    private fun waitUntil(condition: () -> Boolean) {
        val until = SystemClock.uptimeMillis() + 10_000
        while (!condition() && SystemClock.uptimeMillis() < until) SystemClock.sleep(100)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    private fun shell(command: String) {
        // The command has run once its output is read to the end.
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use { output ->
            FileInputStream(output.fileDescriptor).use { it.readBytes() }
        }
    }

    private companion object {
        /** The width from which a screen shows the panes side by side. */
        const val EXPANDED = 840
    }
}
