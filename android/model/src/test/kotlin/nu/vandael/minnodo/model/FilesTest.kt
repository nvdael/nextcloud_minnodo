package nu.vandael.minnodo.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** The same cases as nextcloud/src/model/files.test.ts. */
class FilesTest {
    @Test
    fun `shows sizes in units of 1024`() {
        val cases =
            listOf(
                0L to "0 B",
                1023L to "1023 B",
                1024L to "1 KB",
                1536L to "1.5 KB",
                25L * 1024 * 1024 to "25 MB",
                (1.25 * 1024 * 1024 * 1024).toLong() to "1.3 GB",
            )
        for ((bytes, expected) in cases) assertEquals(expected, Files.formatSize(bytes, Locale.ENGLISH))
    }

    @Test
    fun `writes the decimal sign of the locale`() {
        assertEquals("1,5 KB", Files.formatSize(1536, Locale.forLanguageTag("nl")))
    }
}
