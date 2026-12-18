package nu.vandael.minnodo.model

import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * The clock that stamps the device's mutations: the device's time, corrected to the server's, and
 * never going backwards. See docs/sync.md#clocks.
 *
 * @param now the device's time in milliseconds; a parameter for the tests
 * @param offset the difference with the server's time learned before, from the database
 * @param last the last clock handed out, from the database
 */
class Clock(
    private val now: () -> Long = System::currentTimeMillis,
    offset: Long = 0,
    last: Long = 0,
) {
    /** The server's time minus the device's, in milliseconds. */
    @Volatile
    var offset: Long = offset
        private set

    /** The last clock handed out. */
    @Volatile
    var last: Long = last
        private set

    /** The device's time, corrected to the server's. */
    fun serverNow(): Long = now() + offset

    /**
     * Learns the difference with the server's time from a response.
     *
     * @param serverTime the response's serverTime
     * @param sentAt when the request was sent, in the device's time
     * @param receivedAt when the response arrived, in the device's time
     */
    fun adjust(
        serverTime: String,
        sentAt: Long,
        receivedAt: Long,
    ) {
        val server =
            try {
                Instant.parse(serverTime).toEpochMilli()
            } catch (_: DateTimeParseException) {
                return
            }
        offset = server - (sentAt + receivedAt) / 2
    }

    /** The clock for a new mutation, in milliseconds since 1970. */
    @Synchronized
    fun next(): Long {
        last = maxOf(serverNow(), last + 1)
        return last
    }
}
