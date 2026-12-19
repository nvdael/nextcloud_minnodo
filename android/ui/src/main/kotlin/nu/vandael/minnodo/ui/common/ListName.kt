package nu.vandael.minnodo.ui.common

import android.content.Context
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.icu.text.BreakIterator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.ui.R

/** A list's name as it is shown: the emoji it starts with, as its icon, and the rest. */
internal data class ListName(
    val emoji: String?,
    val text: String,
)

/**
 * A list's name split into the emoji it starts with, shown as its icon, and the rest
 * (docs/spec.md#your-own-lists): "🛒 Groceries" is 🛒 and "Groceries". It follows `splitEmoji` in
 * the web client's `model/lists.ts`, and lives here because it needs Android's ICU.
 */
internal fun splitEmoji(name: String): ListName {
    val characters = BreakIterator.getCharacterInstance()
    characters.setText(name)
    val end = characters.next()
    if (end == BreakIterator.DONE) return ListName(null, name)
    val first = name.substring(0, end)
    val isEmoji =
        first.codePoints().anyMatch {
            UCharacter.hasBinaryProperty(it, UProperty.EXTENDED_PICTOGRAPHIC) || UCharacter.hasBinaryProperty(it, UProperty.REGIONAL_INDICATOR)
        }
    if (!isEmoji) return ListName(null, name)
    val text = name.substring(end).trim()
    return if (text.isEmpty()) ListName(null, name) else ListName(first, text)
}

/** How a list's name is shown: the default list in the user's language, any other with its emoji apart. */
@Composable
internal fun listName(list: TaskList): ListName {
    val default = stringResource(R.string.minnodo_list_default)
    return remember(list.isDefault, list.name, default) { if (list.isDefault) ListName(null, default) else splitEmoji(list.name) }
}

/** As [listName], outside the screens, as in the widget. */
internal fun listName(
    context: Context,
    list: TaskList,
): ListName = if (list.isDefault) ListName(null, context.getString(R.string.minnodo_list_default)) else splitEmoji(list.name)
