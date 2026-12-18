package nu.vandael.minnodo.model

import java.time.Instant

/**
 * Which tasks the smart lists and the My Day suggestions show, and in which order. See
 * docs/spec.md#smart-lists and docs/spec.md#my-day; the cases, shared with the web client, are in
 * testdata/smart-lists.json.
 */
object SmartLists {
    /** The smart lists, in the order of the navigation. */
    enum class SmartList {
        MY_DAY,
        IMPORTANT,
        PLANNED,
        ASSIGNED,
        ALL,
        COMPLETED,
    }

    enum class PlannedGroup { EARLIER, TODAY, TOMORROW, LATER_THIS_WEEK, NEXT_WEEK, LATER }

    enum class PlannedFilter { ALL, OVERDUE, TODAY, TOMORROW, THIS_WEEK }

    enum class SuggestionGroup { OVERDUE, DUE_SOON, EARLIER_IN_MY_DAY, RECENTLY_ADDED }

    /** The most tasks a group of suggestions shows. */
    const val SUGGESTIONS_PER_GROUP = 10

    private const val RECENT_MILLIS = 7 * 86_400_000L

    /** What the smart lists are made from. */
    data class Data(
        /** The user's lists, in the order of the navigation. */
        val lists: List<TaskList>,
        val tasks: List<Task>,
        /** The user's own settings for tasks, by task ID. */
        val taskPrefs: Map<String, TaskPref>,
        /** Today's date, YYYY-MM-DD. */
        val today: String,
        /** The user's time zone, which gives the date of a reminder. */
        val timeZone: String,
        /** The user's first day of the week, 0 for Sunday to 6 for Saturday, as Nextcloud has it. */
        val firstDayOfWeek: Int,
        val userId: String,
        /** The setting Move starred tasks to top. */
        val starredToTop: Boolean,
        /** The setting Show "Due today" tasks in My Day. */
        val dueTodayInMyDay: Boolean,
    )

    /** Tasks of one group of a smart list. */
    data class Group<G>(
        val group: G,
        val tasks: List<Task>,
    )

    /** My Day's open tasks and, apart from them, its completed ones. */
    data class MyDay(
        val open: List<Task>,
        val completed: List<Task>,
    )

    /**
     * The smart lists the navigation shows: those turned on, and with Auto-hide empty smart lists
     * only those with tasks. My Day is always shown, and so is the smart list that is open.
     */
    fun shown(
        settings: Settings,
        isEmpty: (SmartList) -> Boolean,
        open: SmartList?,
    ): List<SmartList> = SmartList.entries.filter { smartList ->
        if (smartList == SmartList.MY_DAY || smartList == open) return@filter true
        val on =
            when (smartList) {
                SmartList.IMPORTANT -> settings.showImportant
                SmartList.PLANNED -> settings.showPlanned
                SmartList.ASSIGNED -> settings.showAssignedToMe
                SmartList.ALL -> settings.showAll
                SmartList.COMPLETED -> settings.showCompleted
                SmartList.MY_DAY -> true
            }
        on && !(settings.autoHideEmptySmartLists && isEmpty(smartList))
    }

    /** The sort choice of a smart list that can be sorted, from the settings; null for those that cannot. */
    fun sortOf(
        smartList: SmartList,
        settings: Settings,
    ): Pair<SortBy, Boolean>? = when (smartList) {
        SmartList.MY_DAY -> settings.myDaySortBy to settings.myDaySortReversed
        SmartList.IMPORTANT -> settings.importantSortBy to settings.importantSortReversed
        SmartList.ASSIGNED -> settings.assignedToMeSortBy to settings.assignedToMeSortReversed
        SmartList.ALL -> settings.allSortBy to settings.allSortReversed
        SmartList.PLANNED, SmartList.COMPLETED -> null
    }

    /** The keys of the settings that hold the sort choice of a smart list that can be sorted, and whether it is reversed. */
    fun sortSettings(smartList: SmartList): Pair<String, String>? = when (smartList) {
        SmartList.MY_DAY -> "myDaySortBy" to "myDaySortReversed"
        SmartList.IMPORTANT -> "importantSortBy" to "importantSortReversed"
        SmartList.ASSIGNED -> "assignedToMeSortBy" to "assignedToMeSortReversed"
        SmartList.ALL -> "allSortBy" to "allSortReversed"
        SmartList.PLANNED, SmartList.COMPLETED -> null
    }

    /** Whether a task is in My Day: its date in My Day is today. */
    fun isInMyDay(
        pref: TaskPref?,
        today: String,
    ): Boolean = pref?.myDayDate == today

    /**
     * My Day: the open tasks added to it today, and with the setting those due today; starred
     * first (with the setting Move starred tasks to top), then in My Day order, those without a
     * place in it last. Apart from them the completed ones, the last completed first.
     */
    fun myDay(data: Data): MyDay {
        fun position(task: Task): String? {
            val pref = data.taskPrefs[task.id]
            return if (isInMyDay(pref, data.today)) pref?.myDayPosition else null
        }
        val tasks = data.tasks.filter { isShownInMyDay(data, it) }
        val open =
            tasks.filter { it.completedAt == null }.sortedWith { a, b ->
                if (data.starredToTop && a.important != b.important) return@sortedWith if (a.important) -1 else 1
                val pa = position(a)
                val pb = position(b)
                when {
                    pa == pb -> a.id.compareTo(b.id)
                    pa == null -> 1
                    pb == null -> -1
                    else -> pa.compareTo(pb)
                }
            }
        return MyDay(open, lastCompletedFirst(tasks.filter { it.completedAt != null }))
    }

    /** Important: the open starred tasks, in the order of the lists. */
    fun important(data: Data): List<Task> = openTasks(data).filter { it.important }.sortedWith(listOrder(data))

    /** Assigned to me: the open tasks assigned to the user, in the order of the lists. */
    fun assignedToMe(data: Data): List<Task> = openTasks(data).filter { it.assigneeId == data.userId }.sortedWith(listOrder(data))

    /**
     * Planned: the open tasks with a due date or with a reminder of the user's, in groups by their
     * date, and in each group by that date and then in the order of the lists. The date of a task
     * is its due date, or else the date of the reminder in the user's time zone. Weeks start on
     * the user's first day of the week. Only groups with tasks.
     */
    fun planned(
        data: Data,
        filter: PlannedFilter = PlannedFilter.ALL,
    ): List<Group<PlannedGroup>> {
        val tomorrow = Dates.addDays(data.today, 1)
        val weekEnd = Dates.addDays(data.today, (data.firstDayOfWeek + 6 - Dates.dayOfWeek(data.today)) % 7)
        val nextWeekEnd = Dates.addDays(weekEnd, 7)
        fun fits(date: String): Boolean = when (filter) {
            PlannedFilter.ALL -> true
            PlannedFilter.OVERDUE -> date < data.today
            PlannedFilter.TODAY -> date == data.today
            PlannedFilter.TOMORROW -> date == tomorrow
            PlannedFilter.THIS_WEEK -> date >= data.today && date <= weekEnd
        }
        fun groupOf(date: String): PlannedGroup = when {
            date < data.today -> PlannedGroup.EARLIER
            date == data.today -> PlannedGroup.TODAY
            date == tomorrow -> PlannedGroup.TOMORROW
            date <= weekEnd -> PlannedGroup.LATER_THIS_WEEK
            date <= nextWeekEnd -> PlannedGroup.NEXT_WEEK
            else -> PlannedGroup.LATER
        }
        // The date of each task, by task ID.
        val dates = hashMapOf<String, String>()
        for (task in openTasks(data)) {
            val reminderAt = data.taskPrefs[task.id]?.reminderAt
            val date = task.dueDate ?: reminderAt?.let { Reminders.date(it, data.timeZone) }
            if (date != null && fits(date)) dates[task.id] = date
        }
        val tasks = openTasks(data).filter { it.id in dates }.sortedWith(compareBy<Task> { dates.getValue(it.id) }.then(listOrder(data)))
        return PlannedGroup.entries
            .map { group -> Group(group, tasks.filter { groupOf(dates.getValue(it.id)) == group }) }
            .filter { it.tasks.isNotEmpty() }
    }

    /** All: the open tasks by list, in the order of the lists. Only lists with tasks. */
    fun all(data: Data): List<Group<TaskList>> = byList(data, openTasks(data).sortedWith(listOrder(data)))

    /** Completed: the completed tasks by list, in the order of the lists, the last completed first. Only lists with tasks. */
    fun completed(data: Data): List<Group<TaskList>> = byList(data, lastCompletedFirst(data.tasks.filter { it.completedAt != null }))

    /**
     * The suggestions for My Day: open tasks that are not in it, in four groups. A task is in the
     * first group it fits, also when that group is full. Each group shows the most relevant first:
     *
     * 1. overdue, the latest due date first;
     * 2. due today and tomorrow;
     * 3. earlier in My Day, the latest day first;
     * 4. recently added: created by the user in the last seven days, without a due date, newest first.
     *
     * Only groups with tasks.
     */
    fun suggestions(
        data: Data,
        now: Instant,
    ): List<Group<SuggestionGroup>> {
        val tomorrow = Dates.addDays(data.today, 1)
        fun myDayDate(task: Task): String? = data.taskPrefs[task.id]?.myDayDate
        fun createdMillis(task: Task): Long = Instant.parse(task.createdAt).toEpochMilli()
        fun groupOf(task: Task): SuggestionGroup? {
            val due = task.dueDate
            if (due != null && due < data.today) return SuggestionGroup.OVERDUE
            if (due != null && due <= tomorrow) return SuggestionGroup.DUE_SOON
            val earlier = myDayDate(task)
            if (earlier != null && earlier < data.today) return SuggestionGroup.EARLIER_IN_MY_DAY
            if (task.createdBy == data.userId && due == null && createdMillis(task) > now.toEpochMilli() - RECENT_MILLIS) {
                return SuggestionGroup.RECENTLY_ADDED
            }
            return null
        }
        val byList = listOrder(data)
        val orders =
            mapOf(
                SuggestionGroup.OVERDUE to compareByDescending<Task> { it.dueDate.orEmpty() }.then(byList),
                SuggestionGroup.DUE_SOON to compareBy<Task> { it.dueDate.orEmpty() }.then(byList),
                SuggestionGroup.EARLIER_IN_MY_DAY to compareByDescending<Task> { myDayDate(it).orEmpty() }.then(byList),
                SuggestionGroup.RECENTLY_ADDED to compareByDescending<Task> { createdMillis(it) }.then(byList),
            )
        val candidates = openTasks(data).filter { !isShownInMyDay(data, it) }
        return SuggestionGroup.entries
            .map { group ->
                Group(group, candidates.filter { groupOf(it) == group }.sortedWith(orders.getValue(group)).take(SUGGESTIONS_PER_GROUP))
            }.filter { it.tasks.isNotEmpty() }
    }

    /** Whether My Day shows a task: it was added today, or it is due today and the setting Show "Due today" tasks in My Day is on. */
    private fun isShownInMyDay(
        data: Data,
        task: Task,
    ): Boolean = isInMyDay(data.taskPrefs[task.id], data.today) || (data.dueTodayInMyDay && task.dueDate == data.today)

    private fun openTasks(data: Data): List<Task> = data.tasks.filter { it.completedAt == null }

    /**
     * Orders tasks as the lists show them: by list in the order of the navigation, then in each
     * list starred first (with the setting Move starred tasks to top) and then by position.
     */
    private fun listOrder(data: Data): Comparator<Task> {
        val index = data.lists.withIndex().associate { (i, list) -> list.id to i }
        return Comparator { a, b ->
            val ia = index[a.listId] ?: Int.MAX_VALUE
            val ib = index[b.listId] ?: Int.MAX_VALUE
            when {
                ia != ib -> ia.compareTo(ib)
                data.starredToTop && a.important != b.important -> if (a.important) -1 else 1
                else -> Positions.order.compare(a, b)
            }
        }
    }

    /** Tasks grouped by list, in the order of the lists, keeping the order of the tasks. */
    private fun byList(
        data: Data,
        tasks: List<Task>,
    ): List<Group<TaskList>> = data.lists
        .map { list -> Group(list, tasks.filter { it.listId == list.id }) }
        .filter { it.tasks.isNotEmpty() }

    private fun lastCompletedFirst(tasks: List<Task>): List<Task> = tasks.sortedWith(compareByDescending<Task> { it.completedAt }.thenBy { it.id })
}
