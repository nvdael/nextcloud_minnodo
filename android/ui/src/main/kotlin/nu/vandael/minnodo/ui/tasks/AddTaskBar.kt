package nu.vandael.minnodo.ui.tasks

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.model.Lists
import nu.vandael.minnodo.ui.R

/**
 * The bar to add a task, at the bottom of a list: type a title and press Enter. The keyboard stays
 * open for the next task (docs/spec.md#adding-a-task).
 */
@Composable
internal fun AddTaskBar(
    onAdd: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var title by rememberSaveable { mutableStateOf("") }
    val add = {
        val trimmed = title.trim()
        if (trimmed.isNotEmpty()) {
            onAdd(trimmed)
            title = ""
        }
    }
    // Transparent, so the list's theme shows behind it.
    Surface(modifier = modifier.fillMaxWidth(), color = Color.Transparent) {
        Row(
            modifier =
            Modifier
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(Lists.TASK_TITLE_LENGTH) },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.minnodo_add_task)) },
                leadingIcon = { Icon(painterResource(R.drawable.minnodo_ic_add), contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surface, focusedContainerColor = MaterialTheme.colorScheme.surface),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
            )
            if (title.isNotBlank()) {
                FilledIconButton(onClick = add, modifier = Modifier.padding(start = 8.dp)) {
                    Icon(painterResource(R.drawable.minnodo_ic_send), contentDescription = stringResource(R.string.minnodo_add_task))
                }
            }
        }
    }
}
