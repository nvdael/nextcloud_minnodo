package nu.vandael.minnodo.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.data.createCategory
import nu.vandael.minnodo.data.deleteCategory
import nu.vandael.minnodo.data.renameCategory
import nu.vandael.minnodo.data.setCategoryColor
import nu.vandael.minnodo.model.Categories
import nu.vandael.minnodo.model.Category
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Themes
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.lists.colorNameRes
import nu.vandael.minnodo.ui.tasks.TaskActions
import nu.vandael.minnodo.ui.theme.paletteColor

/** Room for a button at the start of a row, so that the fields of the categories line up. */
private val BUTTON_WIDTH = 48.dp

/**
 * One of the user's categories: its colour, its name, which is saved when the field loses the focus,
 * as Done makes it, and a button that deletes it (docs/spec.md#categories). An empty name puts the
 * old one back; a name another category has is not saved. As the web client's
 * components/CategoryRow.vue.
 */
@Composable
internal fun CategoryRow(
    category: Category,
    overview: Overview,
    actions: TaskActions,
) {
    var name by remember { mutableStateOf(TextFieldValue(category.name)) }
    var focused by remember { mutableStateOf(false) }
    var taken by remember { mutableStateOf(false) }
    val current by rememberUpdatedState(category)
    val currentOverview by rememberUpdatedState(overview)
    val focusManager = LocalFocusManager.current
    val view = remember { BringIntoViewRequester() }
    // The message below the field, which the keyboard may cover.
    LaunchedEffect(taken) { if (taken) view.bringIntoView() }
    // Only when the name changes elsewhere: once saved, what was typed stays until the view has it.
    LaunchedEffect(category.name) {
        if (!focused) {
            name = TextFieldValue(category.name)
            taken = false
        }
    }

    fun reset() {
        name = TextFieldValue(current.name)
        taken = false
    }

    fun save() {
        val trimmed = name.text.trim()
        when {
            trimmed.isEmpty() -> reset()

            trimmed == current.name -> name = TextFieldValue(trimmed)

            !currentOverview.isCategoryNameFree(trimmed, current.id) -> taken = true

            else -> {
                name = TextFieldValue(trimmed)
                actions.change { renameCategory(current.id, trimmed) }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { if (focused && !taken) save() } }

    val label = stringResource(R.string.minnodo_category_name)
    Row(
        modifier = Modifier.fillMaxWidth().bringIntoViewRequester(view).padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        ColorButton(category, actions, modifier = Modifier.padding(top = 4.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { typed ->
                val text = typed.text.replace('\n', ' ')
                if (Categories.nameLength(text) <= Categories.NAME_LENGTH) {
                    name = typed.copy(text = text)
                    taken = false
                }
            },
            modifier =
            Modifier
                .weight(1f)
                .semantics { contentDescription = label }
                .onFocusChanged { state ->
                    // A name another category has is put back when the field is left.
                    if (focused && !state.isFocused) if (taken) reset() else save()
                    focused = state.isFocused
                },
            singleLine = true,
            isError = taken,
            supportingText = if (taken) ({ Text(stringResource(R.string.minnodo_category_taken)) }) else null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            // Keeps the focus while the name is taken, so that it can be changed at once.
            keyboardActions =
            KeyboardActions(onDone = {
                save()
                if (!taken) focusManager.clearFocus()
            }),
        )
        IconButton(onClick = { actions.change { deleteCategory(category.id) } }, modifier = Modifier.padding(top = 4.dp)) {
            Icon(painterResource(R.drawable.minnodo_ic_delete), contentDescription = stringResource(R.string.minnodo_delete_category, category.name))
        }
    }
}

/** The colour of a category, as a button that opens the palette to change it. */
@Composable
private fun ColorButton(
    category: Category,
    actions: TaskActions,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val color = if (Categories.isColor(category.color)) category.color else Categories.NO_CATEGORY_COLOR
    Box(modifier = modifier) {
        IconButton(onClick = { open = true }) {
            Swatch(color, contentDescription = stringResource(R.string.minnodo_category_color, category.name))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (option in Themes.COLORS) {
                DropdownMenuItem(
                    text = { Text(colorNameRes(option)?.let { stringResource(it) } ?: option) },
                    leadingIcon = { Swatch(option) },
                    trailingIcon = if (option == color) ({ Icon(painterResource(R.drawable.minnodo_ic_check), contentDescription = null) }) else null,
                    onClick = {
                        open = false
                        if (option != category.color) actions.change { setCategoryColor(category.id, option) }
                    },
                    modifier =
                    Modifier.semantics {
                        role = Role.RadioButton
                        selected = option == color
                    },
                )
            }
        }
    }
}

@Composable
private fun Swatch(
    color: String,
    contentDescription: String? = null,
) {
    Box(
        modifier =
        Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(paletteColor(color))
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier),
    )
}

/**
 * The field that adds a category. Done adds it and leaves the field ready for the next one; a name
 * another category has is not added. A new category gets the first colour of the palette not in
 * use. As the web client's components/CategorySettings.vue.
 */
@Composable
internal fun NewCategory(
    overview: Overview,
    actions: TaskActions,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var taken by remember { mutableStateOf(false) }
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(taken) { if (taken) view.bringIntoView() }
    val add = {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty()) {
            taken = !overview.isCategoryNameFree(trimmed)
            if (!taken) {
                actions.change { createCategory(trimmed) }
                name = ""
            }
        }
    }
    OutlinedTextField(
        value = name,
        onValueChange = { typed ->
            typed.replace('\n', ' ').let {
                if (Categories.nameLength(it) <= Categories.NAME_LENGTH) {
                    name = it
                    taken = false
                }
            }
        },
        modifier =
        Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(view)
            .padding(start = 4.dp + BUTTON_WIDTH, end = 4.dp + BUTTON_WIDTH, bottom = 8.dp),
        label = { Text(stringResource(R.string.minnodo_new_category)) },
        singleLine = true,
        isError = taken,
        supportingText = if (taken) ({ Text(stringResource(R.string.minnodo_category_taken)) }) else null,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        // Keeps the keyboard open for the next category.
        keyboardActions = KeyboardActions(onDone = { add() }),
    )
}
