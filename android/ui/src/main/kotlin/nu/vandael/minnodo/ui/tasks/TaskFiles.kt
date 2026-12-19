package nu.vandael.minnodo.ui.tasks

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nu.vandael.minnodo.data.FileProblem
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.api.HttpException
import nu.vandael.minnodo.data.deleteFile
import nu.vandael.minnodo.model.Attachment
import nu.vandael.minnodo.model.Files
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.lists.ConfirmDialog
import java.io.FileNotFoundException
import java.io.IOException
import java.util.Locale

/**
 * The files of a task (docs/spec.md#attachments): each with its icon, name and size, or with a
 * spinner while it is on its way to the server, and Add file. Tapping a file downloads it the first
 * time and opens it in another app; its cross deletes it, after asking when Confirm before deleting
 * is on.
 *
 * @param onAdd opens the system's file picker ([rememberAddFiles])
 */
@Composable
internal fun TaskFiles(
    session: Session,
    taskId: String,
    overview: Overview,
    actions: TaskActions,
    onAdd: () -> Unit,
) {
    val context = LocalContext.current
    val uploading by session.uploading.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    // The file being downloaded to open it; it stops when the screen closes.
    var opening by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<Attachment?>(null) }
    for (attachment in overview.attachmentsOf(taskId)) {
        FileRow(
            attachment,
            pending = attachment.id in uploading,
            opening = attachment.id == opening,
            onOpen = {
                opening = attachment.id
                scope.launch {
                    try {
                        openFile(session, context, attachment)?.let(actions::show)
                    } finally {
                        opening = null
                    }
                }
            },
            onDelete = {
                if (overview.settings.confirmDelete) deleting = attachment else actions.change { deleteFile(attachment.id) }
            },
        )
    }
    FieldRow(R.drawable.minnodo_ic_attachment, stringResource(R.string.minnodo_add_file), onClick = onAdd)

    deleting?.let { attachment ->
        ConfirmDialog(
            title = stringResource(R.string.minnodo_delete_file),
            message = stringResource(R.string.minnodo_delete_task_message, attachment.name),
            confirm = stringResource(R.string.minnodo_delete_file),
            onConfirm = {
                deleting = null
                actions.change { deleteFile(attachment.id) }
            },
            onDismiss = { deleting = null },
        )
    }
}

/**
 * A file of the task. One on its way to the server cannot be opened yet, but can be deleted,
 * which takes back its upload.
 */
@Composable
private fun FileRow(
    attachment: Attachment,
    pending: Boolean,
    opening: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = !pending && !opening, onClickLabel = stringResource(R.string.minnodo_open_file), onClick = onOpen)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (pending || opening) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Icon(painterResource(fileIcon(attachment.mimeType)), contentDescription = null, tint = colors.primary)
            }
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(attachment.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (pending) stringResource(R.string.minnodo_adding_file) else Files.formatSize(attachment.size, LocalConfiguration.current.locales[0]),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(painterResource(R.drawable.minnodo_ic_close), contentDescription = stringResource(R.string.minnodo_delete_file))
        }
    }
}

/**
 * Add file: opens the system's file picker, where several files can be chosen, the phone's photos
 * among them; the app needs no permission to read them. The files are added one after another,
 * also when the task's screen closes meanwhile, and a file that cannot be added is said why.
 */
@Composable
internal fun rememberAddFiles(
    session: Session,
    taskId: String,
    actions: TaskActions,
): () -> Unit {
    val context = LocalContext.current
    val noPicker = stringResource(R.string.minnodo_no_file_picker)
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) actions.change { addFiles(this, context, taskId, uris, actions::show) }
        }
    return {
        try {
            picker.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            actions.show(noPicker)
        }
    }
}

private suspend fun addFiles(
    session: Session,
    context: Context,
    taskId: String,
    uris: List<Uri>,
    show: (String) -> Unit,
) {
    val resolver = context.contentResolver
    for (uri in uris) {
        val (found, size) = withContext(Dispatchers.IO) { nameAndSize(resolver, uri) }
        val name = found ?: uri.lastPathSegment ?: FALLBACK_NAME
        val problem =
            try {
                session.addFile(taskId, name, resolver.getType(uri), size) { resolver.openInputStream(uri) ?: throw FileNotFoundException(name) }
            } catch (_: IOException) {
                FileProblem.FAILED
            } catch (_: SecurityException) {
                FileProblem.FAILED
            }
        if (problem != null) show(fileProblemMessage(context, name, problem, session.maxAttachmentSize))
    }
}

/** A chosen file's name and size, as far as the app it comes from says them. */
private fun nameAndSize(
    resolver: ContentResolver,
    uri: Uri,
): Pair<String?, Long?> = try {
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null to null
        val name = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getString)
        val size = cursor.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getLong)
        name to size
    } ?: (null to null)
} catch (_: SecurityException) {
    null to null
} catch (_: IllegalArgumentException) {
    null to null
}

/** What the user hears when a file could not be added: the same as on the web. */
internal fun fileProblemMessage(
    context: Context,
    name: String,
    problem: FileProblem,
    maxSize: Long,
): String = when (problem) {
    FileProblem.TOO_LARGE -> context.getString(R.string.minnodo_file_too_large, name, Files.formatSize(maxSize, context.locale()))
    FileProblem.QUOTA_EXCEEDED -> context.getString(R.string.minnodo_file_quota_exceeded, name)
    FileProblem.FAILED -> context.getString(R.string.minnodo_file_not_added, name)
}

/**
 * Downloads a file the first time, then opens it in the app the user picks for its type, through
 * the app's `FileProvider` ([MinnodoFileProvider]).
 *
 * @return what the user should hear when it could not be opened
 */
private suspend fun openFile(
    session: Session,
    context: Context,
    attachment: Attachment,
): String? {
    val file =
        try {
            session.fileOf(attachment)
        } catch (_: HttpException) {
            return context.getString(R.string.minnodo_file_not_opened, attachment.name)
        } catch (_: IOException) {
            return context.getString(R.string.minnodo_no_connection)
        }
    val uri = FileProvider.getUriForFile(context, MinnodoFileProvider.authority(context), file)
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, attachment.mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return try {
        context.startActivity(intent)
        null
    } catch (_: ActivityNotFoundException) {
        context.getString(R.string.minnodo_file_no_app, attachment.name)
    }
}

/** The icon of a type of file. */
@DrawableRes
private fun fileIcon(mimeType: String): Int = when {
    mimeType.startsWith("image/") -> R.drawable.minnodo_ic_file_image
    mimeType.startsWith("video/") -> R.drawable.minnodo_ic_file_video
    mimeType.startsWith("audio/") -> R.drawable.minnodo_ic_file_audio
    mimeType == "application/pdf" -> R.drawable.minnodo_ic_file_pdf
    mimeType.startsWith("text/") || mimeType in DOCUMENTS -> R.drawable.minnodo_ic_file_text
    mimeType in ARCHIVES -> R.drawable.minnodo_ic_file_archive
    else -> R.drawable.minnodo_ic_file
}

private fun Context.locale(): Locale = resources.configuration.locales[0]

/** The name of a chosen file whose app says none. */
private const val FALLBACK_NAME = "file"

private val DOCUMENTS =
    setOf(
        "application/msword",
        "application/rtf",
        "application/vnd.oasis.opendocument.text",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    )

private val ARCHIVES =
    setOf(
        "application/gzip",
        "application/vnd.rar",
        "application/x-7z-compressed",
        "application/x-bzip2",
        "application/x-gzip",
        "application/x-rar-compressed",
        "application/x-tar",
        "application/x-xz",
        "application/zip",
    )

/**
 * Hands the files of tasks to the app that opens them, from the folder of the cache
 * (`res/xml/minnodo_file_paths.xml`, named in the manifest, where [FileProvider.getUriForFile]
 * reads it). A class of its own, so that an app built from these libraries can have a
 * `FileProvider` of its own beside it.
 */
class MinnodoFileProvider : FileProvider() {
    internal companion object {
        fun authority(context: Context) = "${context.packageName}.minnodo.files"
    }
}
