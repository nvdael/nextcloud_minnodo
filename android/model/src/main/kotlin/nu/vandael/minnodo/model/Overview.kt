package nu.vandael.minnodo.model

import java.time.Instant

/**
 * What the screens show, worked out from the view on one day: the user's settings, the
 * navigation, each list in the user's sort order, and the smart lists. Each part is worked out
 * when it is first used. The same as the getters of the web client's store
 * (nextcloud/src/store/sync.ts).
 */
class Overview(
    val view: View,
    val userId: String,
    /** Today's date, YYYY-MM-DD: My Day holds the tasks added to it today. */
    val today: String,
    /** The phone's time zone, which gives the date of a reminder. */
    val timeZone: String,
    /** The user's first day of the week in Nextcloud, 0 for Sunday to 6 for Saturday. */
    val firstDayOfWeek: Int,
    /** Compares two titles as the user's language sorts them; see [Sorting.titleOrder]. */
    private val compareTitles: Comparator<String>,
) {
    /** The user's settings, the defaults for those never changed. */
    val settings: Settings by lazy { Settings.of(view.settings) }

    /** The lists and groups in the navigation, in the user's order. */
    val navigation: Navigation by lazy { Navigation.of(view.lists.values, view.listPrefs, view.listGroups.values) }

    /** The lists in the order of the navigation. */
    val lists: List<TaskList> by lazy { navigation.listsInOrder() }

    /** The user's default list, Tasks. */
    val defaultList: TaskList? get() = navigation.defaultList

    /** The user's categories, by name (docs/spec.md#categories). */
    val categories: List<Category> by lazy { view.categories.values.sortedWith(compareBy(compareTitles) { it.name }) }

    private val tasksByList by lazy { view.tasks.values.groupBy { it.listId } }
    private val stepsByTask by lazy { view.steps.values.groupBy { it.taskId }.mapValues { (_, steps) -> Lists.sortSteps(steps) } }
    private val stepCounts by lazy { Lists.stepCounts(view.steps.values) }
    private val openCounts by lazy { view.tasks.values.filter { it.completedAt == null }.groupingBy { it.listId }.eachCount() }
    private val tasksWithFiles by lazy { view.attachments.values.mapTo(HashSet()) { it.taskId } }
    private val attachmentsByTask by lazy {
        view.attachments.values.sortedWith(compareBy<Attachment>({ it.createdAt }, { it.id })).groupBy { it.taskId }
    }
    private val membersByList by lazy {
        view.members.values
            .filter { it.state == "member" }
            .sortedWith(compareBy<Member>({ it.createdAt }, { it.seq }))
            .groupBy { it.listId }
    }

    private val smartData by lazy {
        SmartLists.Data(
            lists = lists,
            tasks = view.tasks.values.toList(),
            taskPrefs = view.taskPrefs,
            today = today,
            timeZone = timeZone,
            firstDayOfWeek = firstDayOfWeek,
            userId = userId,
            starredToTop = settings.starredToTop,
            dueTodayInMyDay = settings.dueTodayInMyDay,
        )
    }

    /** My Day, in the sort order the user chose for it. */
    val myDay: SmartLists.MyDay by lazy {
        val myDay = SmartLists.myDay(smartData)
        myDay.copy(open = sortSmartList(SmartLists.SmartList.MY_DAY, myDay.open))
    }

    val important: List<Task> by lazy { sortSmartList(SmartLists.SmartList.IMPORTANT, SmartLists.important(smartData)) }

    val assignedToMe: List<Task> by lazy { sortSmartList(SmartLists.SmartList.ASSIGNED, SmartLists.assignedToMe(smartData)) }

    /** Planned, in groups by date. */
    val planned: List<SmartLists.Group<SmartLists.PlannedGroup>> by lazy { SmartLists.planned(smartData) }

    /** All, by list, each in the sort order the user chose for All. */
    val all: List<SmartLists.Group<TaskList>> by lazy {
        SmartLists.all(smartData).map { it.copy(tasks = sortSmartList(SmartLists.SmartList.ALL, it.tasks)) }
    }

    /** Completed, by list. */
    val completed: List<SmartLists.Group<TaskList>> by lazy { SmartLists.completed(smartData) }

    /** Planned with a filter. */
    fun planned(filter: SmartLists.PlannedFilter): List<SmartLists.Group<SmartLists.PlannedGroup>> = if (filter == SmartLists.PlannedFilter.ALL) planned else SmartLists.planned(smartData, filter)

    /** The suggestions for My Day. */
    fun suggestions(now: Instant): List<SmartLists.Group<SmartLists.SuggestionGroup>> = SmartLists.suggestions(smartData, now)

    /** How a smart list is sorted: manual is its own order. */
    fun sortOf(smartList: SmartLists.SmartList): Pair<SortBy, Boolean> = SmartLists.sortOf(smartList, settings) ?: (SortBy.MANUAL to false)

    fun list(listId: String): TaskList? = view.lists[listId]

    /** The user's preferences for a list, the defaults when they set none. */
    fun listPref(listId: String): ListPref = view.listPrefs[listId] ?: ListPref(listId)

    fun task(taskId: String): Task? = view.tasks[taskId]

    /** The tasks of a list, all of them. */
    fun tasksOf(listId: String): List<Task> = tasksByList[listId].orEmpty()

    /** How many tasks of a list are not completed. */
    fun openCount(listId: String): Int = openCounts[listId] ?: 0

    /**
     * The open tasks of a list, in the order the user sorts it. Starred tasks go on top only in the
     * list's own order.
     */
    fun openTasksOf(listId: String): List<Task> {
        val pref = listPref(listId)
        val sortBy = SortBy.of(pref.sortBy) ?: SortBy.MANUAL
        val open = Lists.openTasks(tasksOf(listId), settings.starredToTop && sortBy == SortBy.MANUAL)
        return Sorting.sortTasks(open, sortBy, pref.sortReversed, { isInMyDay(it.id) }, compareTitles)
    }

    /** The completed tasks of a list, the last completed first. */
    fun completedTasksOf(listId: String): List<Task> = Lists.completedTasks(tasksOf(listId))

    /**
     * What search finds (docs/spec.md#search): by list in the order of the navigation, the open
     * tasks of each in the list's own order and its completed tasks apart.
     */
    fun search(query: String): List<Search.Result> {
        val found = Search.find(view, query)
        if (found.isEmpty()) return emptyList()
        return lists.mapNotNull { list ->
            val ids = found[list.id]?.mapTo(HashSet()) { it.id } ?: return@mapNotNull null
            Search.Result(list, openTasksOf(list.id).filter { it.id in ids }, completedTasksOf(list.id).filter { it.id in ids })
        }
    }

    /** The steps of a task, in order. */
    fun stepsOf(taskId: String): List<Step> = stepsByTask[taskId].orEmpty()

    /** How many steps a task has and how many of them are done; null when it has none. */
    fun stepCount(taskId: String): Lists.StepCount? = stepCounts[taskId]

    /** Whether a task has files attached. */
    fun hasAttachments(taskId: String): Boolean = taskId in tasksWithFiles

    /** The files of a task, the oldest first. */
    fun attachmentsOf(taskId: String): List<Attachment> = attachmentsByTask[taskId].orEmpty()

    /** Whether a task is in the user's My Day today. */
    fun isInMyDay(taskId: String): Boolean = SmartLists.isInMyDay(view.taskPrefs[taskId], today)

    /** The user's reminder on a task, in ISO 8601. */
    fun reminderAt(taskId: String): String? = view.taskPrefs[taskId]?.reminderAt

    /** The users and groups who have a list besides its owner, in the order they were added; not those who left. */
    fun membersOf(listId: String): List<Member> = membersByList[listId].orEmpty()

    /** Whether a list has members besides its owner: then its tasks can be assigned. */
    fun isShared(listId: String): Boolean = membersOf(listId).isNotEmpty()

    /** Whether the user owns a list: only the owner renames or deletes it. */
    fun isOwner(listId: String): Boolean = list(listId)?.ownerId == userId

    /** A user's display name, as the server last sent it. */
    fun personName(id: String): String = view.people[id] ?: id

    /** The colour a category name shows in: that of the user's own category with the name, or gray. */
    fun categoryColor(name: String): String = Categories.colorOf(view.categories.values, name)

    /** Whether no other category of the user has this name, ignoring case. */
    fun isCategoryNameFree(
        name: String,
        categoryId: String? = null,
    ): Boolean = Categories.find(view.categories.values, name).let { it == null || it.id == categoryId }

    /** The places at one level of the navigation: the top level for null, or the lists in a group. */
    fun placesIn(groupId: String?): List<Navigation.Placed> {
        if (groupId == null) return navigation.entries.map { Navigation.placedEntry(it, view.listPrefs) }
        val group = navigation.entries.firstOrNull { it is Navigation.Entry.OfGroup && it.group.id == groupId } as? Navigation.Entry.OfGroup
        return group?.lists?.map { Navigation.Placed(it.id, view.listPrefs[it.id]?.position) }.orEmpty()
    }

    /** The group a list shows in: not one that is gone. */
    fun groupOf(listId: String): ListGroup? = navigation.entries
        .filterIsInstance<Navigation.Entry.OfGroup>()
        .firstOrNull { entry -> entry.lists.any { it.id == listId } }
        ?.group

    /** Tasks of a smart list in the sort order the user chose for it, if it can be sorted. */
    private fun sortSmartList(
        smartList: SmartLists.SmartList,
        tasks: List<Task>,
    ): List<Task> {
        val (sortBy, reversed) = SmartLists.sortOf(smartList, settings) ?: return tasks
        return Sorting.sortTasks(tasks, sortBy, reversed, { isInMyDay(it.id) }, compareTitles)
    }
}
