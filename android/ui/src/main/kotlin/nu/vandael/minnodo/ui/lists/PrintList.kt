package nu.vandael.minnodo.ui.lists

import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.text.htmlEncode
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.dateLabel
import nu.vandael.minnodo.ui.common.listName

/**
 * Prints a list: its name and its open tasks, in the order the list shows them, with a star for
 * important tasks, their due dates and their steps (docs/spec.md#your-own-lists). It hands a page
 * to Android's print dialog, which also saves it as a PDF. As the web client's
 * components/PrintList.vue.
 *
 * @param onStarted when the print dialog has the page, or the list is gone
 */
@Composable
internal fun PrintList(
    overview: Overview,
    listId: String,
    onStarted: () -> Unit,
) {
    val context = LocalContext.current
    val currentOnStarted by rememberUpdatedState(onStarted)
    val list = overview.list(listId)
    if (list == null) {
        LaunchedEffect(Unit) { currentOnStarted() }
        return
    }
    val name = listName(list)
    val title = listOfNotNull(name.emoji, name.text).joinToString(" ")
    val important = stringResource(R.string.minnodo_important)
    val tasks =
        overview.openTasksOf(listId).map { task ->
            PrintedTask(
                title = task.title,
                important = task.important,
                due = task.dueDate?.let { stringResource(R.string.minnodo_due_on, dateLabel(it, overview.today)) },
                steps = overview.stepsOf(task.id).map { it.title to it.done },
            )
        }
    val html = printPage(LocalConfiguration.current.locales[0].toLanguageTag(), title, important, tasks)
    // Not shown: Android draws the page from it. Remembered, so that it stays until the print dialog has it.
    val page = remember { WebView(context) }
    LaunchedEffect(Unit) {
        page.webViewClient =
            object : WebViewClient() {
                private var printed = false

                override fun onPageFinished(
                    view: WebView,
                    url: String?,
                ) {
                    if (printed) return
                    printed = true
                    context.getSystemService(PrintManager::class.java).print(title, view.createPrintDocumentAdapter(title), null)
                    currentOnStarted()
                }
            }
        page.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    }
}

private class PrintedTask(
    val title: String,
    val important: Boolean,
    val due: String?,
    /** Each step's title, and whether it is ticked. */
    val steps: List<Pair<String, Boolean>>,
)

/** The page to print, with the same layout as the web client's printout. */
private fun printPage(
    language: String,
    title: String,
    important: String,
    tasks: List<PrintedTask>,
): String {
    val e = { text: String -> text.htmlEncode() }
    return buildString {
        append("<!DOCTYPE html><html lang=\"").append(e(language)).append("\"><head><meta charset=\"utf-8\"><title>").append(e(title)).append("</title>")
        append("<style>").append(PRINT_STYLE).append("</style></head><body><h1>").append(e(title)).append("</h1><ul>")
        for (task in tasks) {
            append("<li class=\"task\"><div><span aria-hidden=\"true\">☐</span> ").append(e(task.title))
            if (task.important) append(" <span title=\"").append(e(important)).append("\">★</span>")
            append("</div>")
            task.due?.let { append("<div class=\"due\">").append(e(it)).append("</div>") }
            if (task.steps.isNotEmpty()) {
                append("<ul class=\"steps\">")
                // U+FE0E asks for the plain glyph, so a ticked box is not drawn as an emoji.
                for ((step, done) in task.steps) append("<li><span aria-hidden=\"true\">").append(if (done) "☑\uFE0E" else "☐").append("</span> ").append(e(step)).append("</li>")
                append("</ul>")
            }
            append("</li>")
        }
        append("</ul></body></html>")
    }
}

private const val PRINT_STYLE =
    "body{font-family:sans-serif;color:black;font-size:12pt}" +
        "h1{margin:0 0 12pt;font-size:18pt}" +
        "ul{margin:0;padding:0;list-style:none}" +
        ".task{padding:6pt 0;border-bottom:1px solid #ccc;break-inside:avoid}" +
        ".due{margin-inline-start:18pt;color:#555;font-size:10pt}" +
        ".steps{margin-inline-start:18pt;font-size:11pt}"
