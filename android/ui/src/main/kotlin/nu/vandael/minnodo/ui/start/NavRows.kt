package nu.vandael.minnodo.ui.start

import nu.vandael.minnodo.model.ListGroup
import nu.vandael.minnodo.model.Navigation
import nu.vandael.minnodo.model.TaskList

/** A row of the user's lists and groups on the start screen, below the default list. */
internal sealed interface NavRow {
    val key: String

    /** A list, at the top level or in a group. */
    data class OfList(
        val list: TaskList,
        /** Null at the top level. */
        val groupId: String?,
    ) : NavRow {
        override val key get() = list.id
    }

    /** A group: open, with its lists in the rows below it, or collapsed. */
    data class OfGroup(
        val group: ListGroup,
        val open: Boolean,
    ) : NavRow {
        override val key get() = group.id
    }
}

/** Where a list or group goes: a group, or the top level for null, and its place among the others there. */
internal data class NavPlace(
    val groupId: String?,
    val index: Int,
)

/**
 * The rows of the start screen's lists and groups, and where a row that is dragged goes
 * (docs/spec.md#list-groups). A list goes in the group of the place it is dragged to, and its
 * indent shows that while it is dragged; a group stays at the top level, so while one is dragged
 * every group shows collapsed. Every place is a valid one, so a drag never waits.
 */
internal object NavRows {
    /** The rows as the start screen shows them: each group with its lists below it, unless it is collapsed. */
    fun of(
        entries: List<Navigation.Entry>,
        collapsed: Set<String>,
    ): List<NavRow> = entries.flatMap { entry ->
        when (entry) {
            is Navigation.Entry.OfList -> listOf(NavRow.OfList(entry.list, null))

            is Navigation.Entry.OfGroup -> {
                val open = entry.id !in collapsed
                listOf(NavRow.OfGroup(entry.group, open)) + if (open) entry.lists.map { NavRow.OfList(it, entry.id) } else emptyList()
            }
        }
    }

    /** The top level alone, each group collapsed: the rows while a group is dragged. */
    fun topLevel(rows: List<NavRow>): List<NavRow> = rows.mapNotNull { row ->
        when (row) {
            is NavRow.OfList -> row.takeIf { it.groupId == null }
            is NavRow.OfGroup -> row.copy(open = false)
        }
    }

    /**
     * Moves a row to the place of another, as dragging does: a list also takes the group of its new
     * place. Null when either is not there.
     */
    fun move(
        rows: List<NavRow>,
        fromKey: String,
        toKey: String,
    ): List<NavRow>? {
        val from = rows.indexOfFirst { it.key == fromKey }
        val to = rows.indexOfFirst { it.key == toKey }
        if (from < 0 || to < 0) return null
        val moved = rows.toMutableList().apply { add(to, removeAt(from)) }
        val row = moved[to]
        if (row is NavRow.OfList) moved[to] = row.copy(groupId = groupAt(moved, to, row.groupId))
        return moved
    }

    /**
     * The group of a list in a row, from the row before it. Right under an open group it goes in
     * that group, also one without lists; between two lists of a group, in that group. After the
     * last list of a group it can be either: it stays in the group only when it came from there.
     * Anywhere else it is at the top level.
     *
     * @param current the group it was in, before it came here
     */
    fun groupAt(
        rows: List<NavRow>,
        index: Int,
        current: String?,
    ): String? = when (val before = rows.getOrNull(index - 1)) {
        is NavRow.OfGroup -> before.group.id.takeIf { before.open }

        is NavRow.OfList -> {
            val after = rows.getOrNull(index + 1)
            val inside = after is NavRow.OfList && after.groupId == before.groupId
            before.groupId?.takeIf { inside || it == current }
        }

        null -> null
    }

    /** Where the row with this key goes: its group, and its place among the other lists there or the others at the top level. */
    fun placeOf(
        rows: List<NavRow>,
        key: String,
    ): NavPlace? {
        val index = rows.indexOfFirst { it.key == key }
        if (index < 0) return null
        val groupId = (rows[index] as? NavRow.OfList)?.groupId
        val before = rows.take(index)
        return NavPlace(groupId, before.count { groupOf(it) == groupId })
    }

    /** The group a row is in: null at the top level, as a group itself is. */
    private fun groupOf(row: NavRow): String? = (row as? NavRow.OfList)?.groupId
}
