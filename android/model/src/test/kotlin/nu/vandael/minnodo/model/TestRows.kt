package nu.vandael.minnodo.model

/* Rows for the tests, as the server sends them; the same as nextcloud/src/model/testRows.ts. */

const val CREATED = "2026-12-14T09:00:00.000Z"
const val DELETED = "2026-12-14T09:31:00.000Z"

fun aList(
    id: String,
    ownerId: String = "anna",
    name: String = "Groceries",
    isDefault: Boolean = false,
    seq: Long = 1,
    deletedAt: String? = null,
) = TaskList(id = id, ownerId = ownerId, name = name, isDefault = isDefault, createdAt = CREATED, seq = seq, deletedAt = deletedAt)

fun aMember(
    id: String,
    listId: String,
    principal: String = "bram",
    displayName: String = "Bram",
    seq: Long = 1,
    deletedAt: String? = null,
) = Member(
    id = id,
    listId = listId,
    type = "user",
    principal = principal,
    displayName = displayName,
    addedBy = "anna",
    createdAt = CREATED,
    seq = seq,
    deletedAt = deletedAt,
)

fun aTask(
    id: String,
    listId: String,
    title: String = "Milk",
    note: String = "",
    important: Boolean = false,
    assigneeId: String? = null,
    completedAt: String? = null,
    seq: Long = 1,
    deletedAt: String? = null,
) = Task(
    id = id,
    listId = listId,
    title = title,
    note = note,
    important = important,
    assigneeId = assigneeId,
    position = "a0",
    completedAt = completedAt,
    createdAt = CREATED,
    createdBy = "anna",
    seq = seq,
    deletedAt = deletedAt,
)

fun aStep(
    id: String,
    taskId: String,
    title: String = "Oat",
    done: Boolean = false,
    seq: Long = 1,
    deletedAt: String? = null,
) = Step(id = id, taskId = taskId, title = title, done = done, position = "a0", seq = seq, deletedAt = deletedAt)

fun anAttachment(
    id: String,
    taskId: String,
    seq: Long = 1,
    deletedAt: String? = null,
) = Attachment(
    id = id,
    taskId = taskId,
    name = "receipt.pdf",
    mimeType = "application/pdf",
    size = 2048,
    uploadedBy = "anna",
    createdAt = "2026-12-01T09:00:00.000Z",
    seq = seq,
    deletedAt = deletedAt,
)

/** A response of GET /sync. */
fun changes(
    hasMore: Boolean = false,
    lists: List<TaskList> = emptyList(),
    members: List<Member> = emptyList(),
    access: List<Access> = emptyList(),
    listPrefs: List<ListPref> = emptyList(),
    listGroups: List<ListGroup> = emptyList(),
    tasks: List<Task> = emptyList(),
    steps: List<Step> = emptyList(),
    attachments: List<Attachment> = emptyList(),
    taskPrefs: List<TaskPref> = emptyList(),
    categories: List<Category> = emptyList(),
    settings: List<Setting> = emptyList(),
    taskMoves: List<TaskMove> = emptyList(),
    people: List<Person> = emptyList(),
) = Changes(
    cursor = "c2VxOjE",
    hasMore = hasMore,
    serverTime = "2026-12-14T09:30:00.000Z",
    lists = lists,
    members = members,
    access = access,
    listPrefs = listPrefs,
    listGroups = listGroups,
    tasks = tasks,
    steps = steps,
    attachments = attachments,
    taskPrefs = taskPrefs,
    categories = categories,
    settings = settings,
    taskMoves = taskMoves,
    people = people,
)
