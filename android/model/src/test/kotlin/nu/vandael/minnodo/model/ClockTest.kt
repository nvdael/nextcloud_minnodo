package nu.vandael.minnodo.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** The same cases as nextcloud/src/model/clock.test.ts. */
class ClockTest {
    @Test
    fun `uses the device time until it knows the server time`() {
        assertEquals(1000L, Clock({ 1000 }).next())
    }

    @Test
    fun `corrects the device time to the server time`() {
        val clock = Clock({ 10_000 })
        // Sent at 9,000 and answered at 10,000 by a server that said 60,500.
        clock.adjust(isoMillis(60_500), 9_000, 10_000)
        assertEquals(61_000L, clock.next())
    }

    @Test
    fun `never goes backwards`() {
        var now = 5000L
        val clock = Clock({ now })
        assertEquals(5000L, clock.next())
        assertEquals(5001L, clock.next())
        now = 4000
        assertEquals(5002L, clock.next())
    }

    @Test
    fun `ignores a server time it cannot read`() {
        val clock = Clock({ 1000 })
        clock.adjust("not a time", 0, 0)
        assertEquals(1000L, clock.next())
    }

    @Test
    fun `starts from what it learned before`() {
        val clock = Clock({ 1000 }, offset = 500, last = 2000)
        assertEquals(2001L, clock.next())
    }
}
