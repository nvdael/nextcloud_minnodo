package nu.vandael.minnodo.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import nu.vandael.minnodo.model.Categories
import nu.vandael.minnodo.model.Dates
import nu.vandael.minnodo.model.Lists
import nu.vandael.minnodo.model.MinnodoJson
import nu.vandael.minnodo.model.Mutation
import nu.vandael.minnodo.model.Navigation
import nu.vandael.minnodo.model.Positions
import nu.vandael.minnodo.model.Reminders
import nu.vandael.minnodo.model.Repeat
import nu.vandael.minnodo.model.Repeats
import nu.vandael.minnodo.model.SmartLists
import nu.vandael.minnodo.model.SortBy
import nu.vandael.minnodo.model.Step
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.Uuids

/*
 * What the user does with their data: the actions of the web client's store
 * (nextcloud/src/store/sync.ts), each made of mutations (docs/sync.md#sending-changes). Each runs
 * on the store thread, sees every change before it, and saves its mutations in one transaction;
 * see Session.change. Sharing goes to the server directly (Sharing.kt); a file is added with
 * Session.addFile.
 */

/**
 * What a new task gets besides its title: what the bar to add a task set, or the property of the
 * smart list it was added in (docs/spec.md#adding-a-task). Null leaves a field as it is.
 */
data class NewTask(
    val important: Boolean? = null,
    /** YYYY-MM-DD. */
    val dueDate: String? = null,
    val repeat: Repeat? = null,
    val assigneeId: String? = null,
    /** Whether to add it to My Day. */
    val myDay: Boolean? = null,
    /** The user's reminder, in ISO 8601. */
    val reminderAt: String? = null,
) {
    /** These extras, with those [other] sets instead. */
    operator fun plus(other: NewTask) = NewTask(
        important = other.important ?: important,
        dueDate = other.dueDate ?: dueDate,
        repeat = other.repeat ?: repeat,
        assigneeId = other.assigneeId ?: assigneeId,
        myDay = other.myDay ?: myDay,
        reminderAt = other.reminderAt ?: reminderAt,
    )
}

private const val LIST = "list"
private const val LIST_PREF = "listPref"
private const val LIST_GROUP = "listGroup"
private const val TASK = "task"
private const val STEP = "step"
private const val ATTACHMENT = "attachment"
private const val TASK_PREF = "taskPref"
private const val CATEGORY = "category"
private const val SETTING = "setting"

// Lists

/**
 * Creates a list.
 *
 * @param theme its theme, or the server's default
 * @return the new list's ID
 */
suspend fun Session.createList(
    name: String,
    theme: String? = null,
): String = change { createList(name, theme) }

/** Changes the theme of a list: color:<name> or background:<name>. */
suspend fun Session.setTheme(
    listId: String,
    theme: String,
) = change { upsert(LIST, listId, "theme" to theme) }

/**
 * Copies a list right after it in the navigation, in the same group: with its theme and its open
 * tasks with their steps, but not its members, completed tasks or attachments. The copy is the
 * user's own (docs/spec.md#your-own-lists).
 *
 * @param name the copy's name, cut to the longest name a list can have
 * @return the copy's ID, or null when the list is gone
 */
suspend fun Session.duplicateList(
    listId: String,
    name: String,
): String? = change {
    val original = overview.list(listId) ?: return@change null
    val copyId = createList(name.firstCodePoints(Lists.LIST_NAME_LENGTH).trim(), original.theme)
    if (original.isDefault) {
        moveList(copyId, null, 0)
    } else {
        val groupId = overview.groupOf(listId)?.id
        val places = overview.placesIn(groupId).filter { it.id != copyId }
        val index = places.indexOfFirst { it.id == listId }
        moveList(copyId, groupId, if (index == -1) places.size else index + 1)
    }
    val seen = overview
    for (task in seen.tasksOf(listId)) {
        if (task.completedAt == null) copyTaskTo(task, seen.stepsOf(task.id), copyId, task.position)
    }
    copyId
}

suspend fun Session.renameList(
    listId: String,
    name: String,
) = change { upsert(LIST, listId, "name" to name) }

/** Deletes a list and its tasks. */
suspend fun Session.deleteList(listId: String) = change { delete(LIST, listId) }

// Settings and sorting

/** Changes one of the user's settings that are on or off, such as `addToTop`. */
suspend fun Session.setSetting(
    key: String,
    value: Boolean,
) = change { upsert(SETTING, key, "value" to value) }

/** Sorts a list, or puts it back in its own order with manual. */
suspend fun Session.setSort(
    listId: String,
    sortBy: SortBy,
    reversed: Boolean = false,
) = change { upsert(LIST_PREF, listId, "sortBy" to sortBy.value, "sortReversed" to reversed) }

/** Sorts a smart list that can be sorted, or puts it back in its own order with manual. */
suspend fun Session.setSort(
    smartList: SmartLists.SmartList,
    sortBy: SortBy,
    reversed: Boolean = false,
) = change {
    val (by, reversedKey) = SmartLists.sortSettings(smartList) ?: return@change
    upsert(SETTING, by, "value" to sortBy.value)
    upsert(SETTING, reversedKey, "value" to reversed)
}

/** Shows or hides the completed tasks of a list. */
suspend fun Session.setShowCompleted(
    listId: String,
    show: Boolean,
) = change { upsert(LIST_PREF, listId, "showCompleted" to show) }

// The navigation

/**
 * Moves a list in the navigation: to a place at the top level or in a group.
 *
 * @param listId the list, not the default list
 * @param groupId the group, or null for the top level
 * @param index its place among the others there
 */
suspend fun Session.moveList(
    listId: String,
    groupId: String?,
    index: Int,
) = change { moveList(listId, groupId, index) }

/** Puts a list in a group, at the bottom, or takes it out of its group, right after it. */
suspend fun Session.setListGroup(
    listId: String,
    groupId: String?,
) = change {
    if (groupId != null) {
        moveList(listId, groupId, overview.placesIn(groupId).count { it.id != listId })
        return@change
    }
    val current = overview.listPref(listId).groupId
    val top = overview.placesIn(null)
    val index = top.indexOfFirst { it.id == current || it.id == listId }
    moveList(listId, null, if (index == -1) top.size else index + 1)
}

/**
 * Creates a group at the bottom of the navigation.
 *
 * @return the new group's ID
 */
suspend fun Session.createGroup(name: String): String = change {
    val id = Uuids.v7()
    val top = overview.placesIn(null)
    val place = Navigation.placeAt(top, top.size)
    fixPositions(place.others)
    upsert(LIST_GROUP, id, "name" to name, "position" to place.position)
    id
}

suspend fun Session.renameGroup(
    groupId: String,
    name: String,
) = change { upsert(LIST_GROUP, groupId, "name" to name) }

/** Moves a group to a place among the other lists and groups at the top level of the navigation. */
suspend fun Session.moveGroup(
    groupId: String,
    index: Int,
) = change {
    val place = Navigation.placeAt(overview.placesIn(null).filter { it.id != groupId }, index)
    fixPositions(place.others)
    upsert(LIST_GROUP, groupId, "position" to place.position)
}

/** Removes a group and keeps its lists, where the group was (docs/spec.md#list-groups). */
suspend fun Session.ungroup(groupId: String) = change {
    val seen = overview
    val entries = seen.navigation.entries
    val index = entries.indexOfFirst { it is Navigation.Entry.OfGroup && it.group.id == groupId }
    val entry = entries.getOrNull(index) as? Navigation.Entry.OfGroup ?: return@change
    val next = entries.getOrNull(index + 1)?.let { Navigation.placedEntry(it, seen.view.listPrefs).position }
    var previous = entry.group.position.ifEmpty { null }
    for (list in entry.lists) {
        val position = Navigation.between(previous, next)
        upsert(LIST_PREF, list.id, "groupId" to null, "position" to position)
        previous = position
    }
    delete(LIST_GROUP, groupId)
}

// Moving tasks

/**
 * Moves a task to a place among the open tasks of its list, in the list's own order. With Move
 * starred tasks to top, a task stays among those that are starred as it is, or not.
 *
 * @param index its place among the other open tasks, as shown
 */
suspend fun Session.moveTask(
    taskId: String,
    index: Int,
) = change {
    val current = overview.task(taskId) ?: return@change
    val (others, at) = sameStar(current, overview.openTasksOf(current.listId).filter { it.id != taskId }, index)
    val place = Navigation.placeAt(others.map { Navigation.Placed(it.id, it.position) }, at)
    upsert(TASK, taskId, "position" to place.position)
}

/** Moves a task to another list, at the bottom, or at the top with Add new tasks on top. */
suspend fun Session.moveTaskToList(
    taskId: String,
    listId: String,
) = change { moveTaskToList(taskId, listId) }

/**
 * Moves a task to a place in My Day, in its own order. A task that is there because it is due
 * today is then added to it.
 *
 * @param index its place among the other open tasks of My Day, as shown
 */
suspend fun Session.moveInMyDay(
    taskId: String,
    index: Int,
) = change {
    val seen = overview
    val current = seen.task(taskId) ?: return@change
    fun placeInMyDay(task: Task): String? = if (seen.isInMyDay(task.id)) seen.view.taskPrefs[task.id]?.myDayPosition else null
    val (shown, at) = sameStar(current, seen.myDay.open.filter { it.id != taskId }, index)
    // Tasks without a place in My Day come after those with one.
    val placed = shown.filter { placeInMyDay(it) != null }
    val before = shown.take(at).count { placeInMyDay(it) != null }
    val place = Navigation.placeAt(placed.map { Navigation.Placed(it.id, placeInMyDay(it)) }, before)
    upsert(TASK_PREF, taskId, "myDayDate" to today, "myDayPosition" to place.position)
}

// Adding tasks

/**
 * Adds a task at the bottom of a list, or at the top with the setting Add new tasks on top.
 *
 * @param atEnd whether it goes at the bottom whatever the setting
 * @return the new task's ID
 */
suspend fun Session.addTask(
    listId: String,
    title: String,
    extras: NewTask = NewTask(),
    atEnd: Boolean = false,
): String = change { addTask(listId, title, extras, atEnd) }

/**
 * Adds a task typed in a smart list: it goes to the default list, with the smart list's property
 * (docs/spec.md#smart-lists).
 *
 * @param chosen what the bar to add a task set, such as a due date other than Planned's today
 * @return the new task's ID, or null when there is no default list yet
 */
suspend fun Session.addTaskInSmartList(
    smartList: SmartLists.SmartList,
    title: String,
    chosen: NewTask = NewTask(),
): String? = change {
    val list = overview.defaultList ?: return@change null
    val extras =
        when (smartList) {
            SmartLists.SmartList.MY_DAY -> NewTask(myDay = true)
            SmartLists.SmartList.IMPORTANT -> NewTask(important = true)
            SmartLists.SmartList.PLANNED -> NewTask(dueDate = today)
            SmartLists.SmartList.ASSIGNED -> NewTask(assigneeId = userId)
            SmartLists.SmartList.ALL, SmartLists.SmartList.COMPLETED -> NewTask()
        }
    addTask(list.id, title, extras + chosen, atEnd = false)
}

// My Day and reminders

/**
 * Adds a task to the user's My Day, at the bottom.
 *
 * @param atTop whether it goes at the top instead
 */
suspend fun Session.addToMyDay(
    taskId: String,
    atTop: Boolean = false,
) = change { addToMyDay(taskId, atTop) }

suspend fun Session.removeFromMyDay(taskId: String) = change { upsert(TASK_PREF, taskId, "myDayDate" to null, "myDayPosition" to null) }

/**
 * Sets or removes the user's reminder on a task. It keeps the phone's time zone, so that a repeat
 * moves it at the same time of day (docs/sync.md#repeating-tasks).
 *
 * @param reminderAt the moment in ISO 8601, or null
 */
suspend fun Session.setReminder(
    taskId: String,
    reminderAt: String?,
) = change { setReminder(taskId, reminderAt) }

// Changing tasks

/**
 * Completes a task, or makes it active again. Completing a repeating task creates the next one,
 * unless it is there already, and moves the user's reminder to it (docs/sync.md#repeating-tasks).
 * The screen plays the completion sound.
 */
suspend fun Session.setCompleted(
    taskId: String,
    completed: Boolean,
) = change {
    val current = overview.task(taskId)
    upsert(TASK, taskId, "completedAt" to if (completed) moment() else null)
    if (!completed || current == null || current.completedAt != null || current.repeat == null) return@change
    val nextId = Repeats.nextTaskId(taskId)
    if (overview.task(nextId) != null) return@change
    val fields = Repeats.nextTaskFields(current, today)
    mutate(TASK, Mutation.UPSERT, nextId, fields)
    for (step in overview.stepsOf(taskId)) {
        upsert(STEP, Repeats.nextStepId(nextId, step.id), "taskId" to nextId, "title" to step.title, "position" to step.position)
    }
    val pref = overview.view.taskPrefs[taskId]
    val reminderAt = pref?.reminderAt
    if (!reminderAt.isNullOrEmpty()) {
        val dueDate = current.dueDate
        val days = if (dueDate == null) 0 else Dates.daysBetween(dueDate, fields.getValue("dueDate").jsonPrimitive.content)
        upsert(TASK_PREF, nextId, "reminderAt" to Reminders.move(reminderAt, pref.reminderTimeZone, days), "reminderTimeZone" to pref.reminderTimeZone)
    }
}

suspend fun Session.setImportant(
    taskId: String,
    important: Boolean,
) = change { upsert(TASK, taskId, "important" to important) }

/** Changes the title of a task; the title is not empty. */
suspend fun Session.renameTask(
    taskId: String,
    title: String,
) = change { upsert(TASK, taskId, "title" to title) }

suspend fun Session.setNote(
    taskId: String,
    note: String,
) = change { upsert(TASK, taskId, "note" to note) }

/**
 * Sets or removes the due date of a task. Without a due date a task does not repeat, as in To Do.
 *
 * @param dueDate YYYY-MM-DD, or null
 */
suspend fun Session.setDueDate(
    taskId: String,
    dueDate: String?,
) = change {
    if (dueDate == null && overview.task(taskId)?.repeat != null) {
        upsert(TASK, taskId, "dueDate" to null, "repeat" to null)
    } else {
        upsert(TASK, taskId, "dueDate" to dueDate)
    }
}

/**
 * Sets or removes the repeat of a task. A task that gets a repeat without a due date is due today.
 * A weekly rule gets the user's first day of the week, so that every member of a shared list
 * counts its weeks alike (docs/spec.md#repeating-tasks).
 */
suspend fun Session.setRepeat(
    taskId: String,
    rule: Repeat?,
) = change {
    val repeat = rule?.let { withWeekStart(it) }
    if (repeat != null && overview.task(taskId)?.let { it.dueDate == null } == true) {
        upsert(TASK, taskId, "repeat" to repeat, "dueDate" to today)
    } else {
        upsert(TASK, taskId, "repeat" to repeat)
    }
}

/** Assigns a task to someone who has its list, or takes the assignment away. */
suspend fun Session.setAssignee(
    taskId: String,
    assigneeId: String?,
) = change { upsert(TASK, taskId, "assigneeId" to assigneeId) }

suspend fun Session.deleteTask(taskId: String) = change { delete(TASK, taskId) }

/**
 * Deletes a task on screen at once, but sends the deletion only when it is sent, so that the user
 * can still undo it (docs/spec.md#working-with-tasks). Other changes are sent meanwhile. A
 * deletion that is held back when the app stops is not made.
 */
suspend fun Session.deleteTaskLater(taskId: String): HeldDeletion = change { hold(TASK, taskId) }

/**
 * Copies a task to a list, at the bottom, or at the top with Add new tasks on top. The copy is
 * open and has the task's title, note, importance, due date, repeat, categories and steps, but not
 * its assignment, the user's My Day or reminder, or its attachments (docs/spec.md#working-with-tasks).
 *
 * @param listId the list, possibly its own
 * @return the copy's ID, or null when the task or the list is gone
 */
suspend fun Session.copyTask(
    taskId: String,
    listId: String,
): String? = change {
    val original = overview.task(taskId) ?: return@change null
    if (overview.list(listId) == null) return@change null
    copyTaskTo(original, overview.stepsOf(taskId), listId, newTaskPosition(listId, atEnd = false))
}

/**
 * Creates a list named after a task, and moves the task to it (docs/spec.md#working-with-tasks).
 *
 * @return the new list's ID, or null when the task is gone
 */
suspend fun Session.createListFromTask(taskId: String): String? = change {
    val current = overview.task(taskId) ?: return@change null
    val listId = createList(current.title.firstCodePoints(Lists.LIST_NAME_LENGTH).trim(), null)
    moveTaskToList(taskId, listId)
    listId
}

// Steps and files

/**
 * Adds a step at the bottom of a task.
 *
 * @return the new step's ID
 */
suspend fun Session.addStep(
    taskId: String,
    title: String,
): String = change {
    val id = Uuids.v7()
    upsert(STEP, id, "taskId" to taskId, "title" to title, "position" to Lists.positionAtEnd(overview.stepsOf(taskId)))
    id
}

suspend fun Session.renameStep(
    stepId: String,
    title: String,
) = change { upsert(STEP, stepId, "title" to title) }

/** Ticks a step, or unticks it. */
suspend fun Session.setStepDone(
    stepId: String,
    done: Boolean,
) = change { upsert(STEP, stepId, "done" to done) }

suspend fun Session.deleteStep(stepId: String) = change { delete(STEP, stepId) }

/**
 * Deletes a file of a task (docs/spec.md#attachments). One that is not uploaded yet is taken back;
 * the server deletes one it has at once, so it cannot be undone.
 */
suspend fun Session.deleteFile(attachmentId: String) = change { if (!cancelUpload(attachmentId)) delete(ATTACHMENT, attachmentId) }

/** Moves a step to a place among the other steps of its task. */
suspend fun Session.moveStep(
    stepId: String,
    index: Int,
) = change {
    val step = overview.view.steps[stepId] ?: return@change
    val others = overview.stepsOf(step.taskId).filter { it.id != stepId }
    val place = Navigation.placeAt(others.map { Navigation.Placed(it.id, it.position) }, index)
    upsert(STEP, stepId, "position" to place.position)
}

/**
 * Turns a step into a task of its own, at the bottom of its task's list (docs/spec.md#steps).
 *
 * @return the new task's ID, or null when the step or its task is gone
 */
suspend fun Session.promoteStep(stepId: String): String? = change {
    val step = overview.view.steps[stepId] ?: return@change null
    val parent = overview.task(step.taskId) ?: return@change null
    val id = addTask(parent.listId, step.title, NewTask(), atEnd = true)
    delete(STEP, stepId)
    id
}

/** Deletes a file of a task. The server deletes it at once: it cannot be brought back. */
suspend fun Session.deleteAttachment(attachmentId: String) = change { delete(ATTACHMENT, attachmentId) }

// Categories

/**
 * Creates a category. It gets the first colour of the palette not in use.
 *
 * @param name its name, not empty
 * @return the new category's ID, or null when another category has the name
 */
suspend fun Session.createCategory(name: String): String? = change {
    if (!overview.isCategoryNameFree(name)) return@change null
    val id = Uuids.v7()
    upsert(CATEGORY, id, "name" to name, "color" to Categories.nextColor(overview.categories.map { it.color }))
    id
}

/**
 * Renames a category, and the name on every task in the user's lists that has it, shared lists
 * included (docs/spec.md#categories).
 *
 * @param name the new name, not empty
 * @return false when another category has the name
 */
suspend fun Session.renameCategory(
    categoryId: String,
    name: String,
): Boolean = change {
    val seen = overview
    val category = seen.view.categories[categoryId] ?: return@change false
    if (!seen.isCategoryNameFree(name, categoryId)) return@change false
    if (category.name == name) return@change true
    upsert(CATEGORY, categoryId, "name" to name)
    for (task in seen.view.tasks.values) {
        if (task.categories.any { Categories.sameName(it, category.name) }) {
            upsert(TASK, task.id, "categories" to Categories.renamed(task.categories, category.name, name))
        }
    }
    true
}

/** Changes the colour of a category to one of the palette. */
suspend fun Session.setCategoryColor(
    categoryId: String,
    color: String,
) = change { upsert(CATEGORY, categoryId, "color" to color) }

/** Deletes a category. Tasks keep the name, which then shows in gray (docs/spec.md#categories). */
suspend fun Session.deleteCategory(categoryId: String) = change { delete(CATEGORY, categoryId) }

/** Gives a task a category, or takes it away. A task that has the most categories gets no more. */
suspend fun Session.setTaskCategory(
    taskId: String,
    name: String,
    on: Boolean,
) = change {
    val current = overview.task(taskId) ?: return@change
    val next = Categories.withCategory(current.categories, name, on)
    if (next != current.categories) upsert(TASK, taskId, "categories" to next)
}

// The parts that actions share, on the store thread.

private fun Session.Change.upsert(
    type: String,
    id: String,
    vararg fields: Pair<String, Any?>,
) = mutate(type, Mutation.UPSERT, id, JsonObject(fields.associate { (key, value) -> key to json(value) }))

private fun Session.Change.delete(
    type: String,
    id: String,
) = mutate(type, Mutation.DELETE, id)

private fun Session.Change.createList(
    name: String,
    theme: String?,
): String {
    val id = Uuids.v7()
    if (theme == null) upsert(LIST, id, "name" to name) else upsert(LIST, id, "name" to name, "theme" to theme)
    return id
}

private fun Session.Change.moveList(
    listId: String,
    groupId: String?,
    index: Int,
) {
    val place = Navigation.placeAt(overview.placesIn(groupId).filter { it.id != listId }, index)
    fixPositions(place.others)
    upsert(LIST_PREF, listId, "groupId" to groupId, "position" to place.position)
}

/** Gives lists that were never moved the positions placeAt found for them. */
private fun Session.Change.fixPositions(positions: Map<String, String>) {
    for ((listId, position) in positions) upsert(LIST_PREF, listId, "position" to position)
}

/**
 * With Move starred tasks to top, the tasks a task can move among: those starred as it is, and
 * its place among them.
 */
private fun Session.Change.sameStar(
    moved: Task,
    others: List<Task>,
    index: Int,
): Pair<List<Task>, Int> {
    if (!overview.settings.starredToTop) return others to index
    val alike = { task: Task -> task.important == moved.important }
    return others.filter(alike) to others.take(index).count(alike)
}

/** The place of a task added to a list: at the bottom, or at the top with Add new tasks on top. */
private fun Session.Change.newTaskPosition(
    listId: String,
    atEnd: Boolean,
): String {
    val tasks = overview.tasksOf(listId)
    return if (overview.settings.addToTop && !atEnd) Lists.positionAtStart(tasks) else Lists.positionAtEnd(tasks)
}

private fun Session.Change.moveTaskToList(
    taskId: String,
    listId: String,
) {
    val current = overview.task(taskId) ?: return
    if (current.listId == listId || overview.list(listId) == null) return
    upsert(TASK, taskId, "listId" to listId, "position" to newTaskPosition(listId, atEnd = false))
}

private fun Session.Change.addTask(
    listId: String,
    title: String,
    extras: NewTask,
    atEnd: Boolean,
): String {
    val id = Uuids.v7()
    val onTop = overview.settings.addToTop && !atEnd
    val fields = mutableListOf<Pair<String, Any?>>("listId" to listId, "title" to title, "position" to newTaskPosition(listId, atEnd))
    extras.important?.let { fields += "important" to it }
    extras.dueDate?.let { fields += "dueDate" to it }
    extras.assigneeId?.let { fields += "assigneeId" to it }
    // A repeat needs a due date, as setRepeat gives it.
    extras.repeat?.let {
        fields += "repeat" to withWeekStart(it)
        if (extras.dueDate == null) fields += "dueDate" to today
    }
    upsert(TASK, id, *fields.toTypedArray())
    if (extras.myDay == true) addToMyDay(id, onTop)
    extras.reminderAt?.let { setReminder(id, it) }
    return id
}

private fun Session.Change.addToMyDay(
    taskId: String,
    atTop: Boolean,
) {
    val positions = overview.view.taskPrefs.values.filter { it.myDayDate == today }.mapNotNull { it.myDayPosition }
    val position = if (atTop) Positions.keyBetween(null, positions.minOrNull()) else Positions.keyBetween(positions.maxOrNull(), null)
    upsert(TASK_PREF, taskId, "myDayDate" to today, "myDayPosition" to position)
}

private fun Session.Change.setReminder(
    taskId: String,
    reminderAt: String?,
) = upsert(TASK_PREF, taskId, "reminderAt" to reminderAt, "reminderTimeZone" to reminderAt?.let { timeZone })

/** A repeat rule as it is stored: a weekly rule gets the user's first day of the week. */
private fun Session.Change.withWeekStart(rule: Repeat): Repeat = if (rule.frequency == "weekly") rule.copy(weekStart = Repeats.weekStartOf(firstDayOfWeek)) else rule

/** Makes an open copy of a task with its steps, as Copy task to… and Duplicate list do. */
private fun Session.Change.copyTaskTo(
    original: Task,
    steps: List<Step>,
    listId: String,
    position: String,
): String {
    val id = Uuids.v7()
    upsert(
        TASK,
        id,
        "listId" to listId,
        "title" to original.title,
        "note" to original.note,
        "important" to original.important,
        "dueDate" to original.dueDate,
        "repeat" to original.repeat,
        "categories" to original.categories,
        "position" to position,
    )
    for (step in steps) {
        upsert(STEP, Uuids.v7(), "taskId" to id, "title" to step.title, "done" to step.done, "position" to step.position)
    }
    return id
}

/** A field's value as JSON. */
private fun json(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is String -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Repeat -> MinnodoJson.encodeToJsonElement(Repeat.serializer(), value)
    is List<*> -> JsonArray(value.map(::json))
    else -> throw IllegalArgumentException("Not a field: $value")
}

/** The first characters of a text, counting code points, so that an emoji is not cut in two. */
private fun String.firstCodePoints(count: Int): String = if (codePointCount(0, length) <= count) this else substring(0, offsetByCodePoints(0, count))
