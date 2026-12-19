package nu.vandael.minnodo.ui.sharing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import nu.vandael.minnodo.data.api.BadResponseException
import nu.vandael.minnodo.data.api.HttpException
import nu.vandael.minnodo.data.api.UnauthorizedException
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.ui.R
import java.io.IOException

/*
 * What the share screen, the list menus and the join dialog share
 * (docs/spec.md#sharing-and-assigning). As the web client's components/sharing.ts.
 */

/** Someone who has a list, for showing: its owner, a user or a group. */
@Immutable
internal data class ListPerson(
    /** Unique among the people of the list. */
    val key: String,
    val group: Boolean,
    /** The user's or group's ID. */
    val id: String,
    val name: String,
    val owner: Boolean,
    /** The member row, for removing it; the owner has none. */
    val memberId: String?,
)

/** The people of a list: its owner first, then its members in the order they were added. */
internal fun peopleOf(
    overview: Overview,
    list: TaskList,
): List<ListPerson> = listOf(ListPerson("owner:${list.ownerId}", false, list.ownerId, overview.personName(list.ownerId), owner = true, memberId = null)) +
    overview.membersOf(list.id).map { ListPerson(it.id, it.type == "group", it.principal, it.displayName.ifEmpty { it.principal }, owner = false, memberId = it.id) }

/** What to tell the user when a call for sharing failed, in their language. */
@Immutable
internal class ShareErrors(
    private val noConnection: String,
    private val forbidden: String,
    private val gone: String,
    private val failed: String,
) {
    fun of(e: IOException): String = when {
        e is HttpException && e.status == 403 -> forbidden

        e is HttpException && e.status == 404 -> gone

        e is HttpException || e is BadResponseException || e is UnauthorizedException -> failed

        // The server was not reached.
        else -> noConnection
    }
}

@Composable
internal fun rememberShareErrors(): ShareErrors {
    val noConnection = stringResource(R.string.minnodo_no_connection)
    val forbidden = stringResource(R.string.minnodo_share_forbidden)
    val gone = stringResource(R.string.minnodo_share_gone)
    val failed = stringResource(R.string.minnodo_share_failed)
    return remember(noConnection, forbidden, gone, failed) { ShareErrors(noConnection, forbidden, gone, failed) }
}
