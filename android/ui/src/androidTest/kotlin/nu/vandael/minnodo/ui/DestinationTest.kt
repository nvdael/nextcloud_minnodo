package nu.vandael.minnodo.ui

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import nu.vandael.minnodo.model.SmartLists.SmartList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The addresses that open the app from a notification, the widget or a shortcut. Runs on an emulator, not in CI. */
@RunWith(AndroidJUnit4::class)
class DestinationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun opensWhereItsIntentSays() {
        val destinations =
            listOf(
                Destination.OfTask("t1"),
                Destination.OfList("l1"),
                Destination.OfList("l1", adding = true),
                Destination.OfSmartList(SmartList.MY_DAY),
                Destination.OfSmartList(SmartList.ASSIGNED, adding = true),
            )
        for (destination in destinations) assertEquals(destination, Destination.of(destination.intent(context)))
        // Each has an intent of its own, so that their pending intents do not replace each other.
        assertEquals(destinations.size, destinations.map { it.intent(context).data }.toSet().size)
    }

    @Test
    fun leavesOtherIntentsAlone() {
        assertNull(Destination.of(null))
        assertNull(Destination.of(Intent(Intent.ACTION_MAIN)))
        assertNull(Destination.of(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/task/t1"))))
        assertNull(Destination.of(Intent(Intent.ACTION_VIEW, Uri.parse("minnodo://smart/someday"))))
    }
}
