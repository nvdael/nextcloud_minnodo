package nu.vandael.minnodo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AttachmentFilesTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `makes a name a file can have`() {
        assertEquals("list.txt", AttachmentFiles.fileName("Downloads/list.txt"))
        assertEquals("list.txt", AttachmentFiles.fileName("C:\\Users\\anna\\list.txt"))
        assertEquals("list.txt", AttachmentFiles.fileName(" list\n.txt "))
        assertEquals("file", AttachmentFiles.fileName(".."))
        assertEquals("file", AttachmentFiles.fileName(""))
        val long = AttachmentFiles.fileName("é".repeat(200) + ".jpeg")
        assertEquals(255, long.toByteArray().size)
        assertTrue(long.endsWith("é.jpeg"))
        // Never half an emoji.
        assertEquals(63 * 4, AttachmentFiles.fileName("😀".repeat(70)).toByteArray().size)
    }

    @Test
    fun `keeps the files opened last, within the limit`() {
        val cache = temp.newFolder()
        val files = AttachmentFiles(temp.newFolder(), cache, cacheLimit = 10)
        val oldest = files.cached("f1", "a.txt").write("12345", 1_000)
        val newer = files.cached("f2", "b.txt").write("12345", 2_000)
        val downloading = files.cached("f3", "c.txt").let { java.io.File(it.parentFile, it.name + AttachmentFiles.PART) }.write("12345", 500)
        val newest = files.cached("f4", "d.txt").write("12345", 3_000)
        files.trim(keep = newest)
        assertFalse(oldest.exists() || oldest.parentFile!!.exists())
        assertTrue(newer.exists() && downloading.exists() && newest.exists())
    }

    private fun java.io.File.write(
        text: String,
        modified: Long,
    ) = apply {
        parentFile!!.mkdirs()
        writeText(text)
        setLastModified(modified)
    }
}
