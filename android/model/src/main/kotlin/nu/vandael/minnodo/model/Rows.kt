package nu.vandael.minnodo.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/*
 * The rows of the API, as nextcloud/openapi.json describes them; see docs/api.md and
 * docs/data-model.md. Moments are ISO 8601 text, as the server sends them.
 */

@Serializable
data class TaskList(
    val id: String,
    val ownerId: String,
    val name: String,
    val theme: String = "color:blue",
    val isDefault: Boolean = false,
    val inviteToken: String? = null,
    val createdAt: String,
    val seq: Long = 0,
    val deletedAt: String? = null,
)

/**
 * A user or group the owner gave access to a list, or a user who left a list they have through a
 * group (docs/data-model.md#member-minnodo_members).
 */
@Serializable
data class Member(
    val id: String,
    val listId: String,
    /** `user` or `group`. */
    val type: String,
    /** The user's or group's ID. */
    val principal: String,
    val displayName: String = "",
    /** `member`, or `left` for a user who left a list they have through a group. */
    val state: String = "member",
    val addedBy: String,
    val createdAt: String,
    val seq: Long = 0,
    val deletedAt: String? = null,
)

/** The user's access to a list. */
@Serializable
data class Access(
    val listId: String,
    /** `owner` or `member`. */
    val role: String,
    val granted: Boolean,
    val seq: Long = 0,
)

/** The user's own settings for a list, keyed by the list. */
@Serializable
data class ListPref(
    val listId: String,
    /** The user's group the list is in, if any. */
    val groupId: String? = null,
    /** Its place in the navigation, in its group or at the top level; null until it is moved. */
    val position: String? = null,
    /** `manual`, `importance`, `dueDate`, `myDay`, `title` or `createdAt`. */
    val sortBy: String = "manual",
    val sortReversed: Boolean = false,
    val showCompleted: Boolean = true,
    val seq: Long = 0,
)

/** One of the user's groups of lists in the navigation. */
@Serializable
data class ListGroup(
    val id: String,
    val name: String = "",
    /** Its place among the lists and groups at the top level. */
    val position: String = "",
    val seq: Long = 0,
    val deletedAt: String? = null,
)

/** How a task repeats (docs/data-model.md#repeat-rules). */
@Serializable
data class Repeat(
    /** `daily`, `weekly`, `monthly` or `yearly`. */
    val frequency: String,
    val interval: Int = 1,
    /** For weekly: the days, `mo` to `su`. */
    val weekdays: List<String>? = null,
    /** For weekly: the first day of the week of whoever set the rule; missing is Monday. */
    val weekStart: String? = null,
)

@Serializable
data class Task(
    override val id: String,
    val listId: String = "",
    val title: String = "",
    val note: String = "",
    val important: Boolean = false,
    /** `YYYY-MM-DD`. */
    val dueDate: String? = null,
    val repeat: Repeat? = null,
    val categories: List<String> = emptyList(),
    val assigneeId: String? = null,
    override val position: String = "",
    val completedAt: String? = null,
    val completedBy: String? = null,
    val previousId: String? = null,
    val createdAt: String = "",
    val createdBy: String = "",
    val seq: Long = 0,
    val deletedAt: String? = null,
) : Positions.Positioned

/** An item of the checklist inside a task. */
@Serializable
data class Step(
    override val id: String,
    val taskId: String = "",
    val title: String = "",
    val done: Boolean = false,
    override val position: String = "",
    val seq: Long = 0,
    val deletedAt: String? = null,
) : Positions.Positioned

/** A file of a task. Only the server makes them. */
@Serializable
data class Attachment(
    val id: String,
    val taskId: String,
    /** The file's name, without folders. */
    val name: String,
    val mimeType: String,
    /** Bytes. */
    val size: Long,
    val uploadedBy: String,
    val createdAt: String,
    val seq: Long = 0,
    val deletedAt: String? = null,
)

/** The user's own settings for a task, keyed by the task. */
@Serializable
data class TaskPref(
    val taskId: String,
    /** The task is in My Day when this is today. */
    val myDayDate: String? = null,
    /** The task's place in My Day. */
    val myDayPosition: String? = null,
    /** The user's reminder. */
    val reminderAt: String? = null,
    /** The time zone the reminder was set in, to move it along with a repeat. */
    val reminderTimeZone: String? = null,
    val seq: Long = 0,
)

/** One of the user's own categories (docs/spec.md#categories). */
@Serializable
data class Category(
    val id: String,
    /** Unique among the user's categories, ignoring case; tasks hold this name. */
    val name: String = "",
    /** A colour of the palette (docs/data-model.md#themes). */
    val color: String = "blue",
    val seq: Long = 0,
    val deletedAt: String? = null,
)

/** One of the user's settings: a boolean, or for the sort order of a smart list its name. */
@Serializable
data class Setting(
    val key: String,
    val value: JsonElement,
    val seq: Long = 0,
)

@Serializable
data class Person(
    val id: String,
    val displayName: String,
)

/** A task that moved out of a list to one the user does not have (docs/sync.md#tasks-that-leave-your-sight). */
@Serializable
data class TaskMove(
    val taskId: String,
    val fromListId: String,
    val seq: Long = 0,
)

/** The response of GET /sync. Arrays the server does not send count as empty. */
@Serializable
data class Changes(
    val cursor: String,
    val hasMore: Boolean = false,
    val resyncRequired: Boolean = false,
    val serverTime: String = "",
    /** The user's first day of the week in Nextcloud, 0 for Sunday to 6 for Saturday. */
    val firstDayOfWeek: Int = 1,
    val lists: List<TaskList> = emptyList(),
    val members: List<Member> = emptyList(),
    val access: List<Access> = emptyList(),
    val listPrefs: List<ListPref> = emptyList(),
    val listGroups: List<ListGroup> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val steps: List<Step> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
    val taskPrefs: List<TaskPref> = emptyList(),
    val categories: List<Category> = emptyList(),
    val settings: List<Setting> = emptyList(),
    val taskMoves: List<TaskMove> = emptyList(),
    val events: List<Event> = emptyList(),
    val people: List<Person> = emptyList(),
)

/**
 * Something someone else did that concerns the user (docs/spec.md#activity-in-shared-lists), for a
 * notification. The server keeps it for 30 days.
 */
@Serializable
data class Event(
    val id: String,
    /** `memberJoined`, `listShared`, `taskAdded`, `taskCompleted`, `taskUncompleted`, `taskDeleted` or `taskAssigned`. */
    val type: String,
    val listId: String,
    /** Null for `memberJoined` and `listShared`. */
    val taskId: String? = null,
    val taskTitle: String? = null,
    val actorId: String = "",
    val createdAt: String = "",
    val seq: Long = 0,
)

/** Everything of one list, from GET /lists/{listId}/snapshot: for a list the user was just given. */
@Serializable
data class Snapshot(
    val serverTime: String = "",
    val lists: List<TaskList> = emptyList(),
    val members: List<Member> = emptyList(),
    val listPrefs: List<ListPref> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val steps: List<Step> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
    val taskPrefs: List<TaskPref> = emptyList(),
    val people: List<Person> = emptyList(),
)

/** A change sent with POST /sync (docs/sync.md#sending-changes). The ID of a setting is its key. */
@Serializable
data class Mutation(
    /** `list`, `listPref`, `listGroup`, `task`, `step`, `attachment`, `taskPref`, `category` or `setting`. */
    val type: String,
    /** `upsert` or `delete`. */
    val op: String,
    val id: String,
    val clock: Long,
    /** Only the fields that change; none for a deletion. */
    val fields: JsonObject? = null,
) {
    val isDelete: Boolean get() = op == DELETE

    companion object {
        const val UPSERT = "upsert"
        const val DELETE = "delete"
    }
}

/** The server's answer to one mutation. */
@Serializable
data class MutationResult(
    /** `applied`, `ignored` or `rejected`. */
    val status: String,
    /** For a rejection: `forbidden`, `notFound`, `invalid` or `limit`. */
    val reason: String? = null,
) {
    val isRejected: Boolean get() = status == "rejected"
}

@Serializable
data class MutationResults(
    val serverTime: String = "",
    val results: List<MutationResult> = emptyList(),
)
