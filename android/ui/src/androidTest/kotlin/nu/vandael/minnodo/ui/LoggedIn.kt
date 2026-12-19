package nu.vandael.minnodo.ui

import android.Manifest
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import nu.vandael.minnodo.data.AccountState
import nu.vandael.minnodo.data.FakeServer
import nu.vandael.minnodo.data.Minnodo
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.model.Changes
import nu.vandael.minnodo.model.Mutation
import org.junit.rules.ExternalResource

/**
 * The app logged in to a fake server that has [changes], as the user would after logging in, for
 * the tests of the screens. The account and its data are gone again after each test.
 */
class LoggedIn(
    private val changes: () -> Changes,
) : ExternalResource() {
    val server = FakeServer()

    lateinit var session: Session
        private set

    private val minnodo = Minnodo.get(InstrumentationRegistry.getInstrumentation().targetContext)

    override fun before() {
        // So that opening a shared list does not ask for it over the screens being tested.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName, Manifest.permission.POST_NOTIFICATIONS)
        server.pages += changes()
        runBlocking {
            minnodo.logIn(server.loginFor())
            session = (minnodo.state.value as AccountState.LoggedIn).session
            withTimeout(10_000) { session.status.first { it.complete } }
        }
    }

    override fun after() {
        runBlocking { minnodo.logOut().join() }
        server.close()
    }

    /** Whether the app sent a mutation that matches. */
    fun sent(predicate: (Mutation) -> Boolean): Boolean = server.batches.any { batch -> batch.any(predicate) }
}
