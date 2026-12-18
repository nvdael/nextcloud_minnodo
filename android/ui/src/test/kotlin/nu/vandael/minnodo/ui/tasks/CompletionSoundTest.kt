package nu.vandael.minnodo.ui.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class CompletionSoundTest {
    private val rate = 44_100
    private val samples = CompletionSound.samples(rate)

    @Test
    fun `lasts until the second tone has ended`() {
        assertEquals((rate * 0.49).roundToInt(), samples.size)
    }

    @Test
    fun `starts and ends in silence`() {
        assertTrue(samples.take(10).all { abs(it.toInt()) < 100 })
        assertTrue(samples.takeLast(rate / 20).all { abs(it.toInt()) < 100 })
    }

    @Test
    fun `is never louder than both tones at their loudest`() {
        val loudest = samples.maxOf { abs(it.toInt()) }
        assertTrue(loudest > Short.MAX_VALUE * 0.15)
        assertTrue(loudest <= Short.MAX_VALUE * 0.4)
    }
}
