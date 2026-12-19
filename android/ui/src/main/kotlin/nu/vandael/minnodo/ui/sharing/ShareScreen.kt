package nu.vandael.minnodo.ui.sharing

import android.content.ClipData
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.addMember
import nu.vandael.minnodo.data.api.Sharee
import nu.vandael.minnodo.data.createInviteLink
import nu.vandael.minnodo.data.findSharees
import nu.vandael.minnodo.data.inviteUrl
import nu.vandael.minnodo.data.leaveList
import nu.vandael.minnodo.data.removeMember
import nu.vandael.minnodo.data.stopSharing
import nu.vandael.minnodo.data.turnOffInviteLink
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.listName
import nu.vandael.minnodo.ui.lists.ConfirmDialog
import nu.vandael.minnodo.ui.settings.Section
import nu.vandael.minnodo.ui.tasks.MenuItem
import java.io.IOException

/** What the share screen asks before it does it. */
private enum class Confirm { STOP, LEAVE }

/** How long the search waits after the last letter typed. */
private const val SEARCH_DELAY_MILLIS = 300L

/**
 * Who has a list (docs/spec.md#sharing-and-assigning). Its owner adds users and groups, found with
 * Nextcloud's search for sharing, removes them, turns the invite link on, copies or shares it,
 * makes a new one or turns it off, and stops sharing. A member sees who has the list, and can
 * leave it. Everything here needs the connection. As the web client's components/ShareDialog.vue.
 *
 * @param onMessage shows a message, as when a call failed
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ShareScreen(
    session: Session,
    overview: Overview,
    listId: String,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val list = overview.list(listId)
    if (list == null) {
        // The list is gone, as after leaving it.
        if (overview.view.lists.isNotEmpty()) LaunchedEffect(listId) { onBack() }
        return
    }
    val scope = rememberCoroutineScope()
    val errors = rememberShareErrors()
    val owner = overview.isOwner(listId) && !list.isDefault
    val people = peopleOf(overview, list)
    val link = list.inviteToken?.let(session::inviteUrl)
    var busy by remember { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf<Confirm?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Sharee>?>(null) }
    var searchFailed by remember { mutableStateOf(false) }
    val name = listName(list).text

    // Who joined with the link since the last sync shows at once.
    LaunchedEffect(listId) { session.sync() }

    // Searches a moment after the user stops typing; a new letter cancels the search before it.
    LaunchedEffect(query) {
        found = null
        searchFailed = false
        val search = query.trim()
        if (search.isEmpty()) return@LaunchedEffect
        delay(SEARCH_DELAY_MILLIS)
        try {
            found = session.findSharees(search)
        } catch (_: IOException) {
            searchFailed = true
        }
    }

    fun run(call: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                call()
            } catch (e: IOException) {
                onMessage(errors.of(e))
            } finally {
                busy = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.minnodo_share_list), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(list.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.minnodo_ic_back), contentDescription = stringResource(R.string.minnodo_back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            if (owner) {
                item(key = "search") {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(stringResource(R.string.minnodo_add_people)) },
                        placeholder = { Text(stringResource(R.string.minnodo_search_people)) },
                        leadingIcon = { Icon(painterResource(R.drawable.minnodo_ic_search), contentDescription = null) },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                if (query.isNotBlank()) {
                    // Those who have the list already are left out.
                    val have = people.map { it.group to it.id }.toSet()
                    val results = found?.filter { ((it.type == "group") to it.id) !in have }
                    when {
                        searchFailed -> item(key = "searchFailed") { Note(stringResource(R.string.minnodo_no_connection)) }

                        results == null ->
                            item(key = "searching") {
                                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                }
                            }

                        results.isEmpty() -> item(key = "noOne") { Note(stringResource(R.string.minnodo_no_one_found)) }

                        else ->
                            items(results, key = { "found:${it.type}:${it.id}" }) { sharee ->
                                Person(
                                    name = sharee.displayName.ifEmpty { sharee.id },
                                    group = sharee.type == "group",
                                    role = if (sharee.type == "group") stringResource(R.string.minnodo_group) else null,
                                    onClick = {
                                        query = ""
                                        run { session.addMember(listId, sharee.type, sharee.id) }
                                    }.takeIf { !busy },
                                )
                            }
                    }
                }
            }

            item(key = "people") { Section(R.string.minnodo_people_with_access) }
            items(people, key = { it.key }) { person ->
                val memberId = person.memberId
                Person(
                    name = if (!person.group && person.id == overview.userId) stringResource(R.string.minnodo_name_you, person.name) else person.name,
                    group = person.group,
                    role =
                    when {
                        person.owner -> stringResource(R.string.minnodo_owner)
                        person.group -> stringResource(R.string.minnodo_group)
                        else -> null
                    },
                    removeLabel = stringResource(R.string.minnodo_remove_person, person.name),
                    onRemove = memberId?.takeIf { owner && !busy }?.let { id -> { run { session.removeMember(listId, id) } } },
                )
            }

            if (owner) {
                item(key = "link") {
                    Section(R.string.minnodo_invite_link)
                    if (link == null) {
                        OutlinedButton(onClick = { run { session.createInviteLink(listId) } }, enabled = !busy, modifier = Modifier.padding(horizontal = 16.dp)) {
                            Icon(painterResource(R.drawable.minnodo_ic_link), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Text(stringResource(R.string.minnodo_create_link), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                        }
                    } else {
                        InviteLink(
                            link,
                            busy,
                            onNew = { run { session.createInviteLink(listId) } },
                            onTurnOff = { run { session.turnOffInviteLink(listId) } },
                            onMessage = onMessage,
                        )
                    }
                }
            }

            item(key = "end") {
                val shared = people.size > 1 || link != null
                if (!owner || shared) {
                    TextButton(
                        onClick = { confirming = if (owner) Confirm.STOP else Confirm.LEAVE },
                        enabled = !busy,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
                    ) {
                        Text(stringResource(if (owner) R.string.minnodo_stop_sharing else R.string.minnodo_leave_list))
                    }
                }
            }
        }
    }

    when (confirming) {
        Confirm.STOP ->
            ConfirmDialog(
                title = stringResource(R.string.minnodo_stop_sharing),
                message = stringResource(R.string.minnodo_stop_sharing_message, name),
                confirm = stringResource(R.string.minnodo_stop_sharing),
                onConfirm = {
                    confirming = null
                    run { session.stopSharing(listId) }
                },
                onDismiss = { confirming = null },
            )

        Confirm.LEAVE ->
            ConfirmDialog(
                title = stringResource(R.string.minnodo_leave_list),
                message = stringResource(R.string.minnodo_leave_list_message, name),
                confirm = stringResource(R.string.minnodo_leave_list),
                onConfirm = {
                    confirming = null
                    run { session.leaveList(listId) }
                },
                onDismiss = { confirming = null },
            )

        null -> Unit
    }
}

/** A user or group: one who has the list, or one found to add. */
@Composable
private fun Person(
    name: String,
    group: Boolean,
    role: String?,
    onClick: (() -> Unit)? = null,
    removeLabel: String? = null,
    onRemove: (() -> Unit)? = null,
) {
    ListItem(
        headlineContent = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = role?.let { { Text(it) } },
        leadingContent = { Icon(painterResource(if (group) R.drawable.minnodo_ic_people else R.drawable.minnodo_ic_assigned), contentDescription = null) },
        trailingContent =
        onRemove?.let {
            {
                IconButton(onClick = it) {
                    Icon(painterResource(R.drawable.minnodo_ic_close), contentDescription = removeLabel)
                }
            }
        },
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
}

/** The invite link, with buttons to copy and share it, and its menu: a new link, or none. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InviteLink(
    link: String,
    busy: Boolean,
    onNew: () -> Unit,
    onTurnOff: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val copied = stringResource(R.string.minnodo_link_copied)
    val label = stringResource(R.string.minnodo_invite_link)
    val shareTitle = stringResource(R.string.minnodo_share_link)
    var menuOpen by remember { mutableStateOf(false) }
    Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.minnodo_invite_link_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer { Text(link, style = MaterialTheme.typography.bodyMedium) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, link)))
                        // Android 13 and later say so themselves.
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) onMessage(copied)
                    }
                },
                enabled = !busy,
            ) {
                Icon(painterResource(R.drawable.minnodo_ic_copy), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(stringResource(R.string.minnodo_copy_link), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
            OutlinedButton(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
                    context.startActivity(Intent.createChooser(send, shareTitle))
                },
                enabled = !busy,
            ) {
                Icon(painterResource(R.drawable.minnodo_ic_share), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(shareTitle, modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
            Box {
                IconButton(onClick = { menuOpen = true }, enabled = !busy) {
                    Icon(painterResource(R.drawable.minnodo_ic_more), contentDescription = stringResource(R.string.minnodo_link_options))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    MenuItem(R.string.minnodo_new_link, R.drawable.minnodo_ic_refresh) {
                        menuOpen = false
                        onNew()
                    }
                    MenuItem(R.string.minnodo_limit_access, R.drawable.minnodo_ic_link_off) {
                        menuOpen = false
                        onTurnOff()
                    }
                }
            }
        }
    }
}

/** A line of text in the place of search results. */
@Composable
private fun Note(text: String) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
