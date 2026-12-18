package nu.vandael.minnodo.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/*
 * The data as the server last sent it, and the same data with the device's own changes on top.
 * The same rules as the web client's nextcloud/src/model/state.ts; see docs/sync.md#reading-changes
 * and docs/sync.md#local-state-on-android.
 */

/** How Minnodo reads and writes JSON: fields it does not know are left out, and so are nulls. */
val MinnodoJson: Json =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

/** The rows as the server last sent them. Maps keep the order in which rows came. */
data class ServerState(
    val lists: Map<String, TaskList> = emptyMap(),
    /** The members of the lists, by member ID. Only the server changes them. */
    val members: Map<String, Member> = emptyMap(),
    /** The user's access, by list ID. */
    val access: Map<String, Access> = emptyMap(),
    /** The user's own settings for lists, by list ID. */
    val listPrefs: Map<String, ListPref> = emptyMap(),
    /** The user's groups of lists. */
    val listGroups: Map<String, ListGroup> = emptyMap(),
    val tasks: Map<String, Task> = emptyMap(),
    val steps: Map<String, Step> = emptyMap(),
    val attachments: Map<String, Attachment> = emptyMap(),
    /** The user's own settings for tasks, by task ID. */
    val taskPrefs: Map<String, TaskPref> = emptyMap(),
    /** The user's own categories. */
    val categories: Map<String, Category> = emptyMap(),
    /** The user's settings, by key. */
    val settings: Map<String, Setting> = emptyMap(),
    /** Display names, by user ID. */
    val people: Map<String, String> = emptyMap(),
)

/** What the user sees: the server's rows with the mutations the server does not have yet. */
data class View(
    val lists: Map<String, TaskList> = emptyMap(),
    val listPrefs: Map<String, ListPref> = emptyMap(),
    val listGroups: Map<String, ListGroup> = emptyMap(),
    val tasks: Map<String, Task> = emptyMap(),
    val steps: Map<String, Step> = emptyMap(),
    val attachments: Map<String, Attachment> = emptyMap(),
    val taskPrefs: Map<String, TaskPref> = emptyMap(),
    val categories: Map<String, Category> = emptyMap(),
    val settings: Map<String, Setting> = emptyMap(),
    val people: Map<String, String> = emptyMap(),
    /** The members of the lists, by member ID, as the server sent them: only the server changes them. */
    val members: Map<String, Member> = emptyMap(),
)

/**
 * The state with a response of GET /sync merged in. A row replaces the copy only if its change
 * number is higher. Deleted rows, and lists the user lost access to, are removed with what is in
 * them, and so are tasks that moved to a list the user does not have. A step or an attachment may
 * come before its task, in an earlier page; once there are no more pages, those without a task are
 * removed.
 */
fun ServerState.withChanges(changes: Changes): ServerState {
    if (changes.lists.isEmpty() && changes.members.isEmpty() && changes.access.isEmpty() &&
        changes.listPrefs.isEmpty() && changes.listGroups.isEmpty() && changes.tasks.isEmpty() &&
        changes.steps.isEmpty() && changes.attachments.isEmpty() && changes.taskPrefs.isEmpty() &&
        changes.categories.isEmpty() && changes.settings.isEmpty() && changes.taskMoves.isEmpty() &&
        changes.people.isEmpty()
    ) {
        return this
    }
    val next = MutableState(this)
    for (list in changes.lists) {
        if (isNewer(list.seq, next.lists[list.id]?.seq)) {
            if (list.deletedAt == null) next.lists[list.id] = list else next.removeList(list.id)
        }
    }
    for (member in changes.members) {
        if (isNewer(member.seq, next.members[member.id]?.seq)) {
            if (member.deletedAt == null) next.members[member.id] = member else next.members.remove(member.id)
        }
    }
    for (row in changes.access) {
        if (isNewer(row.seq, next.access[row.listId]?.seq)) {
            next.access[row.listId] = row
            if (!row.granted) next.removeList(row.listId)
        }
    }
    for (pref in changes.listPrefs) {
        if (isNewer(pref.seq, next.listPrefs[pref.listId]?.seq)) next.listPrefs[pref.listId] = pref
    }
    for (group in changes.listGroups) {
        if (isNewer(group.seq, next.listGroups[group.id]?.seq)) {
            if (group.deletedAt == null) next.listGroups[group.id] = group else next.listGroups.remove(group.id)
        }
    }
    for (task in changes.tasks) {
        if (isNewer(task.seq, next.tasks[task.id]?.seq)) {
            if (task.deletedAt == null) next.tasks[task.id] = task else next.removeTask(task.id)
        }
    }
    for (step in changes.steps) {
        if (isNewer(step.seq, next.steps[step.id]?.seq)) {
            if (step.deletedAt == null) next.steps[step.id] = step else next.steps.remove(step.id)
        }
    }
    for (attachment in changes.attachments) {
        if (isNewer(attachment.seq, next.attachments[attachment.id]?.seq)) {
            if (attachment.deletedAt == null) {
                next.attachments[attachment.id] = attachment
            } else {
                next.attachments.remove(attachment.id)
            }
        }
    }
    // The server sends a task move only when the task's list is one the user does not have.
    for (move in changes.taskMoves) {
        next.removeTask(move.taskId)
    }
    if (!changes.hasMore) {
        next.steps.values.removeAll { it.taskId !in next.tasks }
        next.attachments.values.removeAll { it.taskId !in next.tasks }
    }
    for (pref in changes.taskPrefs) {
        if (isNewer(pref.seq, next.taskPrefs[pref.taskId]?.seq)) next.taskPrefs[pref.taskId] = pref
    }
    for (category in changes.categories) {
        if (isNewer(category.seq, next.categories[category.id]?.seq)) {
            if (category.deletedAt == null) next.categories[category.id] = category else next.categories.remove(category.id)
        }
    }
    for (setting in changes.settings) {
        if (isNewer(setting.seq, next.settings[setting.key]?.seq)) next.settings[setting.key] = setting
    }
    for (person in changes.people) {
        next.people[person.id] = person.displayName
    }
    return next.toState()
}

/**
 * The state with the snapshot of a list merged in, as a response of GET /sync would be: for a list
 * the user was just given (docs/sync.md#access-that-changes). A snapshot of a list the user no
 * longer has is left out.
 */
fun ServerState.withSnapshot(snapshot: Snapshot): ServerState {
    val listId = snapshot.lists.firstOrNull()?.id
    if (listId == null || access[listId]?.granted != true) {
        return this
    }
    return withChanges(
        Changes(
            cursor = "",
            lists = snapshot.lists,
            members = snapshot.members,
            listPrefs = snapshot.listPrefs,
            tasks = snapshot.tasks,
            steps = snapshot.steps,
            attachments = snapshot.attachments,
            taskPrefs = snapshot.taskPrefs,
            people = snapshot.people,
        ),
    )
}

/**
 * The server's rows with mutations applied on top, in order. Each mutation is applied as the server
 * would apply a newer change (docs/sync.md#merging-changes), so the user sees their change at once.
 *
 * @param userId the current user
 */
fun ServerState.applyMutations(
    mutations: List<Mutation>,
    userId: String,
): View {
    if (mutations.isEmpty()) {
        return View(lists, listPrefs, listGroups, tasks, steps, attachments, taskPrefs, categories, settings, people, members)
    }
    val lists = lists.toMutableMap()
    val listPrefs = listPrefs.toMutableMap()
    val listGroups = listGroups.toMutableMap()
    val tasks = tasks.toMutableMap()
    val steps = steps.toMutableMap()
    val attachments = attachments.toMutableMap()
    val taskPrefs = taskPrefs.toMutableMap()
    val categories = categories.toMutableMap()
    val settings = settings.toMutableMap()
    for (mutation in mutations) {
        val fields = mutation.fields ?: JsonObject(emptyMap())
        val id = mutation.id
        when (mutation.type) {
            "taskPref" -> taskPrefs[id] = (taskPrefs[id] ?: TaskPref(id)).with(fields, TaskPref.serializer())

            "listPref" -> listPrefs[id] = (listPrefs[id] ?: ListPref(id)).with(fields, ListPref.serializer())

            "listGroup" ->
                if (mutation.isDelete) {
                    listGroups.remove(id)
                } else {
                    listGroups[id] = (listGroups[id] ?: ListGroup(id)).with(fields, ListGroup.serializer())
                }

            "category" ->
                if (mutation.isDelete) {
                    categories.remove(id)
                } else {
                    categories[id] = (categories[id] ?: Category(id)).with(fields, Category.serializer())
                }

            "setting" -> settings[id] = (settings[id] ?: Setting(id, JsonPrimitive(false))).with(fields, Setting.serializer())

            "step" ->
                if (mutation.isDelete) {
                    steps.remove(id)
                } else {
                    steps[id] = (steps[id] ?: Step(id)).with(fields, Step.serializer())
                }

            // Attachments are only deleted by mutations; uploading adds them.
            "attachment" -> attachments.remove(id)

            "list" ->
                if (mutation.isDelete) {
                    lists.remove(id)
                    tasks.values.removeAll { it.listId == id }
                } else {
                    val list = lists[id] ?: TaskList(id = id, ownerId = userId, name = "", createdAt = isoMillis(mutation.clock))
                    lists[id] = list.with(fields, TaskList.serializer())
                }

            "task" ->
                if (mutation.isDelete) {
                    tasks.remove(id)
                } else {
                    val existing = tasks[id]
                    var task = (existing ?: Task(id = id, createdAt = isoMillis(mutation.clock), createdBy = userId)).with(fields, Task.serializer())
                    if (existing != null && task.listId != existing.listId && "assigneeId" !in fields) {
                        task = task.copy(assigneeId = null)
                    }
                    if ("completedAt" in fields) {
                        task = task.copy(completedBy = if (task.completedAt == null) null else userId)
                    }
                    tasks[id] = task
                }
        }
    }
    return View(lists, listPrefs, listGroups, tasks, steps, attachments, taskPrefs, categories, settings, people, members)
}

/** A moment as the server writes it: ISO 8601 in UTC, with milliseconds. */
fun isoMillis(millis: Long): String = ISO_MILLIS.format(Instant.ofEpochMilli(millis))

private val ISO_MILLIS: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

/** Whether a row is newer than the copy, if there is one. */
private fun isNewer(
    seq: Long,
    current: Long?,
): Boolean = current == null || seq > current

/** The row with the fields of a mutation laid over it, as the server would set them. */
private fun <T> T.with(
    fields: JsonObject,
    serializer: KSerializer<T>,
): T {
    if (fields.isEmpty()) return this
    val row = MinnodoJson.encodeToJsonElement(serializer, this).jsonObject
    return MinnodoJson.decodeFromJsonElement(serializer, JsonObject(row + fields))
}

/** A copy of a state to change, for withChanges. */
private class MutableState(state: ServerState) {
    val lists = state.lists.toMutableMap()
    val members = state.members.toMutableMap()
    val access = state.access.toMutableMap()
    val listPrefs = state.listPrefs.toMutableMap()
    val listGroups = state.listGroups.toMutableMap()
    val tasks = state.tasks.toMutableMap()
    val steps = state.steps.toMutableMap()
    val attachments = state.attachments.toMutableMap()
    val taskPrefs = state.taskPrefs.toMutableMap()
    val categories = state.categories.toMutableMap()
    val settings = state.settings.toMutableMap()
    val people = state.people.toMutableMap()

    /** Removes a list with its members and tasks. */
    fun removeList(listId: String) {
        lists.remove(listId)
        members.values.removeAll { it.listId == listId }
        tasks.values.filter { it.listId == listId }.forEach { removeTask(it.id) }
    }

    /** Removes a task with its steps and attachments. */
    fun removeTask(taskId: String) {
        tasks.remove(taskId)
        steps.values.removeAll { it.taskId == taskId }
        attachments.values.removeAll { it.taskId == taskId }
    }

    fun toState() = ServerState(lists, members, access, listPrefs, listGroups, tasks, steps, attachments, taskPrefs, categories, settings, people)
}
