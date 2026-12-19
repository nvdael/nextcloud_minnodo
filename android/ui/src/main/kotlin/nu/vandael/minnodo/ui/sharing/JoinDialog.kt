package nu.vandael.minnodo.ui.sharing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.api.HttpException
import nu.vandael.minnodo.data.api.Invite
import nu.vandael.minnodo.data.invite
import nu.vandael.minnodo.data.inviteTokenOf
import nu.vandael.minnodo.data.joinList
import nu.vandael.minnodo.ui.R
import java.io.IOException

/**
 * *Join a list*: the user pastes a list's invite link, sees the list's name and owner, and joins
 * it, or opens it when they have it already (docs/spec.md#joining-with-a-link). As the web
 * client's views/InviteView.vue. The link is looked up only once it holds a whole token, since
 * every wrong token counts against the server's brute-force protection. While a link is typed it
 * is not whole yet, so the field says it is not a link only after a paste, or after Done.
 *
 * @param onJoined opens the list
 */
@Composable
internal fun JoinDialog(
    session: Session,
    onJoined: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val errors = rememberShareErrors()
    val gone = stringResource(R.string.minnodo_invite_gone)
    val focus = remember { FocusRequester() }
    var link by rememberSaveable { mutableStateOf("") }
    // Whether what is in the field was pasted, or ended with Done, rather than being typed.
    var checked by rememberSaveable { mutableStateOf(false) }
    val token = inviteTokenOf(link)
    var invite by remember { mutableStateOf<Invite?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var joining by remember { mutableStateOf(false) }

    fun problemOf(e: IOException) = if (e is HttpException && e.status == 404) gone else errors.of(e)

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(token) {
        invite = null
        problem = null
        if (token == null) return@LaunchedEffect
        try {
            invite = session.invite(token)
        } catch (e: IOException) {
            problem = problemOf(e)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.minnodo_join_a_list)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val notALink = checked && link.isNotBlank() && token == null
                OutlinedTextField(
                    value = link,
                    onValueChange = {
                        // More than one letter at once is a paste.
                        checked = it.length > link.length + 1
                        link = it
                    },
                    label = { Text(stringResource(R.string.minnodo_invite_link)) },
                    supportingText = { Text(stringResource(if (notALink) R.string.minnodo_not_invite_link else R.string.minnodo_join_paste)) },
                    isError = notALink,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { checked = true }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                val found = invite
                when {
                    problem != null -> Text(problem.orEmpty(), color = MaterialTheme.colorScheme.error)

                    found != null ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.minnodo_join_named, found.name), style = MaterialTheme.typography.titleMedium)
                            val shares = stringResource(R.string.minnodo_invite_owner, found.ownerName.ifEmpty { found.ownerId })
                            val others = if (found.memberCount > 0) " " + pluralStringResource(R.plurals.minnodo_invite_others, found.memberCount, found.memberCount) else ""
                            Text(shares + others, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                    token != null -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            val found = invite
            TextButton(
                onClick = {
                    if (found == null || token == null) return@TextButton
                    if (found.isMember) {
                        onJoined(found.listId)
                    } else {
                        joining = true
                        scope.launch {
                            try {
                                onJoined(session.joinList(token))
                            } catch (e: IOException) {
                                problem = problemOf(e)
                                joining = false
                            }
                        }
                    }
                },
                enabled = found != null && problem == null && !joining,
            ) {
                Text(stringResource(if (found?.isMember == true) R.string.minnodo_open_list else R.string.minnodo_join))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.minnodo_cancel)) } },
    )
}
