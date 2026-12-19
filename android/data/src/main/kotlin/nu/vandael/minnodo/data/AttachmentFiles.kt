package nu.vandael.minnodo.data

import android.content.Context
import java.io.File

/**
 * Where the files of an account's tasks are kept on the phone (docs/android.md#attachments): a
 * file waiting to be uploaded in the app's storage, which Android leaves alone, and a file opened
 * in the app's cache. The cache keeps the files opened last, up to [cacheLimit] bytes.
 */
class AttachmentFiles(
    private val uploads: File,
    private val cache: File,
    private val cacheLimit: Long = CACHE_LIMIT,
) {
    /** Where the file of an attachment waits until it is uploaded. */
    internal fun upload(id: String): File = File(uploads, fileName(id))

    /** Deletes the files waiting to be uploaded that are no longer in the outbox. */
    internal fun deleteUploadsExcept(ids: Set<String>) {
        uploads.listFiles()?.filter { it.name !in ids }?.forEach { it.deleteRecursively() }
    }

    /**
     * Where the file of an attachment is kept once on the phone: in a folder of its own, under its
     * own name, so that the app that opens it sees that name. The ID is a UUID, which the server
     * checks; [fileName] keeps anything else inside the cache too.
     */
    internal fun cached(
        id: String,
        name: String,
    ): File = File(File(cache, fileName(id)), fileName(name))

    /** Keeps a file that was just uploaded as the attachment's file, so that opening it needs no download. */
    internal fun keepUploaded(
        id: String,
        name: String,
        file: File,
    ) {
        val target = cached(id, name)
        target.parentFile?.mkdirs()
        if (!file.renameTo(target)) file.delete()
        trim(keep = target)
    }

    /** Deletes the files opened longest ago until the cache is within its limit, but never [keep]. */
    internal fun trim(keep: File? = null) {
        // A download under way is not counted, nor deleted.
        val files = cache.walkTopDown().filter { it.isFile && !it.name.endsWith(PART) }.sortedBy { it.lastModified() }.toList()
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= cacheLimit) break
            if (file == keep) continue
            total -= file.length()
            file.delete()
            file.parentFile?.delete()
        }
    }

    /** Deletes the files of the account, as when it logs out. */
    fun deleteAll() {
        uploads.deleteRecursively()
        cache.deleteRecursively()
    }

    companion object {
        /** The most the cache keeps: 200 MB. */
        const val CACHE_LIMIT = 200L * 1024 * 1024

        /** How the name of a download under way ends. */
        internal const val PART = ".part"

        /**
         * The files of an account. The cache is the folder that the app's `FileProvider` shares
         * (`ui`'s `res/xml/minnodo_file_paths.xml`).
         */
        fun of(
            context: Context,
            accountId: String,
        ) = AttachmentFiles(File(context.filesDir, "minnodo/uploads/$accountId"), File(context.cacheDir, "minnodo/attachments/$accountId"))

        /**
         * A file's name as it can be kept and sent: without folders or control characters, and at
         * most 255 bytes long, which file systems and the server allow; a name too long keeps its
         * extension.
         */
        fun fileName(name: String): String {
            val clean =
                name
                    .substringAfterLast('/')
                    .substringAfterLast('\\')
                    .filter { it >= ' ' && it != '\u007f' }
                    .trim()
            val whole = if (clean.isEmpty() || clean == "." || clean == "..") "file" else clean
            if (whole.toByteArray().size <= MAX_NAME_BYTES) return whole
            val dot = whole.lastIndexOf('.')
            val extension = if (dot > 0 && whole.length - dot <= MAX_EXTENSION) whole.substring(dot) else ""
            var stem = whole.removeSuffix(extension)
            while (stem.isNotEmpty() && (stem + extension).toByteArray().size > MAX_NAME_BYTES) {
                stem = stem.dropLast(if (stem.length > 1 && stem[stem.length - 1].isLowSurrogate()) 2 else 1)
            }
            return stem + extension
        }

        private const val MAX_NAME_BYTES = 255
        private const val MAX_EXTENSION = 16
    }
}
