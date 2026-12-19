package nu.vandael.minnodo.ui.tasks

import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import nu.vandael.minnodo.data.AttachmentFiles
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The app hands a downloaded file to another app through its FileProvider, and nothing else. */
@RunWith(AndroidJUnit4::class)
class FileProviderTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = AttachmentFiles.of(context, "file-provider-test")

    @After
    fun clean() = files.deleteAll()

    @Test
    fun handsOverAFileOfTheCache() {
        val file = File(context.cacheDir, "minnodo/attachments/file-provider-test/f1/Shopping notes.txt")
        file.parentFile!!.mkdirs()
        file.writeText("Flour")
        val uri = FileProvider.getUriForFile(context, MinnodoFileProvider.authority(context), file)
        assertEquals("Flour", context.contentResolver.openInputStream(uri)!!.use { it.reader().readText() })
    }

    @Test(expected = IllegalArgumentException::class)
    fun handsOverNothingElse() {
        FileProvider.getUriForFile(context, MinnodoFileProvider.authority(context), File(context.filesDir, "minnodo/uploads/x"))
    }
}
