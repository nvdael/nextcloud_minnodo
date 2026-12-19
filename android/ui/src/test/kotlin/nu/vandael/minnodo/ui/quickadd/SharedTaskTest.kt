package nu.vandael.minnodo.ui.quickadd

import nu.vandael.minnodo.model.Lists
import org.junit.Assert.assertEquals
import org.junit.Test

class SharedTaskTest {
    @Test
    fun `takes the first line as title and the rest as note`() {
        assertEquals(SharedTask("Buy paint", "White, 2 litres\nFor the shed"), SharedTask.of("  Buy paint\r\nWhite, 2 litres\r\nFor the shed\n", null))
        assertEquals(SharedTask("Call Bram", ""), SharedTask.of("Call Bram", null))
    }

    @Test
    fun `takes the subject as title and the text as note, as for a web page`() {
        assertEquals(SharedTask("Fractional indexing", "https://example.com/fractional"), SharedTask.of("https://example.com/fractional", "Fractional indexing"))
        assertEquals(SharedTask("Same", ""), SharedTask.of("Same", "Same"))
        assertEquals(SharedTask("First line", "Text"), SharedTask.of("Text", "\nFirst line\nSecond line"))
    }

    @Test
    fun `starts empty without text`() {
        assertEquals(SharedTask("", ""), SharedTask.of(null, null))
        assertEquals(SharedTask("", ""), SharedTask.of("   ", " "))
    }

    @Test
    fun `keeps all the text in the note when the first line is too long for a title`() {
        val line = "x".repeat(Lists.TASK_TITLE_LENGTH + 5)
        val shared = SharedTask.of("$line\nmore", null)
        assertEquals("x".repeat(Lists.TASK_TITLE_LENGTH), shared.title)
        assertEquals("$line\nmore", shared.note)
    }
}
