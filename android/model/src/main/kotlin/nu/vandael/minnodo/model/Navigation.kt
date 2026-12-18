package nu.vandael.minnodo.model

/**
 * The lists and groups in the navigation, in the user's own order (docs/spec.md#list-groups). The
 * default list *Tasks* comes first and stays there. The others are at the top level or in one of
 * the user's groups, ordered by the position in their preferences; lists the user never moved
 * have none, and come after the others in the order they were made.
 */
data class Navigation(
    val defaultList: TaskList?,
    val entries: List<Entry>,
) {
    /** A list or a group at the top level of the navigation. */
    sealed interface Entry {
        val id: String

        data class OfList(
            val list: TaskList,
        ) : Entry {
            override val id get() = list.id
        }

        data class OfGroup(
            val group: ListGroup,
            val lists: List<TaskList>,
        ) : Entry {
            override val id get() = group.id
        }
    }

    /** Something with a place in a container: the top level or a group. */
    data class Placed(
        val id: String,
        /** Null when it was never moved. */
        val position: String?,
    )

    /** Where an item goes among the others of its container, and what changes for them. */
    data class Place(
        val position: String,
        /** New positions for others, by ID. */
        val others: Map<String, String>,
    )

    /** The lists in the order of the navigation: the default list, then each list at the top level or in a group, as shown. */
    fun listsInOrder(): List<TaskList> = listOfNotNull(defaultList) +
        entries.flatMap {
            when (it) {
                is Entry.OfList -> listOf(it.list)
                is Entry.OfGroup -> it.lists
            }
        }

    companion object {
        /** The navigation of the user's lists, with their preferences by list ID, and groups. */
        fun of(
            lists: Iterable<TaskList>,
            prefs: Map<String, ListPref>,
            groups: Iterable<ListGroup>,
        ): Navigation {
            val allGroups = groups.toList()
            val byGroup = allGroups.associate { it.id to mutableListOf<TaskList>() }
            var defaultList: TaskList? = null
            val topLists = mutableListOf<TaskList>()
            for (list in lists) {
                if (list.isDefault) {
                    defaultList = list
                    continue
                }
                val inGroup = prefs[list.id]?.groupId?.let { byGroup[it] }
                if (inGroup == null) topLists += list else inGroup += list
            }
            val listPlace = { list: TaskList -> Sortable(list.id, prefs[list.id]?.position, list.createdAt) }
            val entries =
                topLists.map { Entry.OfList(it) to listPlace(it) } +
                    allGroups.map { group ->
                        Entry.OfGroup(group, sortPlaced(byGroup.getValue(group.id), listPlace)) to Sortable(group.id, group.position, "")
                    }
            return Navigation(defaultList, sortPlaced(entries) { it.second }.map { it.first })
        }

        /** The ID and position of an entry at the top level. */
        fun placedEntry(
            entry: Entry,
            prefs: Map<String, ListPref>,
        ): Placed = when (entry) {
            is Entry.OfList -> Placed(entry.list.id, prefs[entry.list.id]?.position)
            is Entry.OfGroup -> Placed(entry.group.id, entry.group.position)
        }

        /**
         * The positions that put an item at a place among the others of its container, in the
         * order shown. Items before that place without a position get one first, in the order
         * shown, so that they stay before it; those after it can stay without, as they come after
         * every item that has one.
         *
         * @param others the other items of the container, in the order shown
         * @param index the place among them, from 0 for the first to others.size for the last
         */
        fun placeAt(
            others: List<Placed>,
            index: Int,
        ): Place {
            val assigned = linkedMapOf<String, String>()
            var previous: String? = null
            for (item in others.take(index)) {
                val position = item.position
                if (position != null && (previous == null || position > previous)) {
                    previous = position
                } else if (position == null) {
                    val next = Positions.keyBetween(previous, null)
                    assigned[item.id] = next
                    previous = next
                }
            }
            return Place(between(previous, others.getOrNull(index)?.position), assigned)
        }

        /**
         * A position between two others, either of which may be missing. When two items have the
         * same position, which happens when two devices made it, there is no room between them;
         * the item then goes right after the first.
         */
        fun between(
            before: String?,
            after: String?,
        ): String = if (before != null && after != null && before >= after) {
            Positions.keyBetween(before, null)
        } else {
            Positions.keyBetween(before, after)
        }

        private data class Sortable(
            val id: String,
            val position: String?,
            val createdAt: String,
        )

        /** Orders items: those with a position by it, then those without by when they were made, then by ID. */
        private fun <T> sortPlaced(
            items: List<T>,
            placed: (T) -> Sortable,
        ): List<T> = items.sortedWith(
            compareBy<T, String?>(nullsLast<String>()) { placed(it).position }
                .thenBy { placed(it).createdAt }
                .thenBy { placed(it).id },
        )
    }
}
