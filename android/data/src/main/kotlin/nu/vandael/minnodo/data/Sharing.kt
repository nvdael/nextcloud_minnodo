package nu.vandael.minnodo.data

import nu.vandael.minnodo.data.api.Invite
import nu.vandael.minnodo.data.api.Sharee

/*
 * Sharing a list (docs/spec.md#sharing-and-assigning). These need the server there and then, so
 * they are calls of their own and not mutations (docs/api.md#sharing); each syncs after it, so its
 * result shows at once, as the web client's store does. They throw an IOException when the server
 * cannot be reached or refuses: an HttpException with 403 when the server's sharing settings do
 * not allow it, 404 when the list or the link is gone.
 */

/** Users and groups to share a list with, found with Nextcloud's search for sharing. */
suspend fun Session.findSharees(search: String): List<Sharee> = api.sharees(search)

/**
 * Adds a user or a group as a member of a list.
 *
 * @param type `user` or `group`
 * @param principal the user's or group's ID
 */
suspend fun Session.addMember(
    listId: String,
    type: String,
    principal: String,
) = thenSync { api.addMember(listId, type, principal) }

/** Removes a member of a list. */
suspend fun Session.removeMember(
    listId: String,
    memberId: String,
) = thenSync { api.removeMember(listId, memberId) }

/** Leaves a list someone else owns: it is gone after the sync. */
suspend fun Session.leaveList(listId: String) = thenSync { api.leave(listId) }

/** Removes every member of a list and turns its invite link off. */
suspend fun Session.stopSharing(listId: String) = thenSync { api.stopSharing(listId) }

/** Turns a list's invite link on, or makes a new one: the old one stops working. */
suspend fun Session.createInviteLink(listId: String) = thenSync { api.enableInvite(listId) }

/** Turns a list's invite link off: *Limit access to current members*. */
suspend fun Session.turnOffInviteLink(listId: String) = thenSync { api.disableInvite(listId) }

/** What the invite link with this token is for. */
suspend fun Session.invite(token: String): Invite = api.invite(token)

/** Joins the list of an invite link, syncs so that the user has it, and returns its ID. */
suspend fun Session.joinList(token: String): String {
    val listId = api.join(token)
    sync()
    return listId
}

/**
 * The address of a list's invite link, from its token, as the server makes it. With `index.php`,
 * so that it works also on a server without pretty URLs.
 */
fun Session.inviteUrl(token: String): String = "${account.server}/index.php/apps/minnodo/invite/$token"

/** The token of the invite link in a text the user pasted, or null when it has none. */
fun inviteTokenOf(text: String): String? = INVITE.find(text)?.groupValues?.get(1)

// The server's tokens are 32 letters and digits; a link cut short has none, and is not tried.
private val INVITE = Regex("""/apps/minnodo/invite/([0-9A-Za-z]{32})(?![0-9A-Za-z])""")

private suspend fun Session.thenSync(call: suspend () -> Unit) {
    call()
    sync()
}
