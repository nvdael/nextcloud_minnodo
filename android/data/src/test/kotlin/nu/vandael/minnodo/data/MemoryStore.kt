package nu.vandael.minnodo.data

import nu.vandael.minnodo.data.db.LocalStore
import nu.vandael.minnodo.data.db.MinnodoDao
import nu.vandael.minnodo.data.db.OutboxRow
import nu.vandael.minnodo.data.db.ServerRow
import nu.vandael.minnodo.data.db.SyncStateRow
import nu.vandael.minnodo.model.Access
import nu.vandael.minnodo.model.Step
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.TaskList

/**
 * The account's database in memory, for the tests on the JVM. The tests on a device use Room
 * itself. It outlives a session, as the database does.
 */
internal class MemoryStore : LocalStore {
    val rows = LinkedHashMap<Pair<String, String>, ServerRow>()
    val outbox = sortedMapOf<Long, OutboxRow>()
    var syncState: SyncStateRow? = null
    private var nextId = 1L

    override val dao =
        object : MinnodoDao {
            override fun serverRows() = rows.values.sortedBy { it.seq }

            override fun upsertServerRows(rows: List<ServerRow>) {
                for (row in rows) this@MemoryStore.rows[row.kind to row.id] = row
            }

            override fun deleteServerRows(
                kind: String,
                ids: List<String>,
            ) {
                for (id in ids) rows.remove(kind to id)
            }

            override fun deleteAllServerRows() = rows.clear()

            override fun outbox() = outbox.values.toList()

            override fun unsentCount() = outbox.values.count { !it.sent }

            override fun insertOutbox(row: OutboxRow): Long {
                val id = nextId++
                outbox[id] = row.copy(id = id)
                return id
            }

            override fun markSent(ids: List<Long>) {
                for (id in ids) outbox[id]?.let { outbox[id] = it.copy(sent = true) }
            }

            override fun deleteOutbox(ids: List<Long>) {
                for (id in ids) outbox.remove(id)
            }

            override fun deleteSentOutbox() {
                outbox.values.removeAll { it.sent }
            }

            override fun syncState() = syncState

            override fun saveSyncState(state: SyncStateRow) {
                syncState = state
            }
        }

    override fun <T> transaction(block: () -> T): T = synchronized(this) { block() }

    override fun close() {}

    /** The IDs of the stored rows of a kind. */
    fun ids(kind: String) = rows.values.filter { it.kind == kind }.map { it.id }
}

/* Rows as the server sends them. */

fun list(
    id: String,
    ownerId: String = "anna",
    seq: Long = 1,
) = TaskList(id = id, ownerId = ownerId, name = "Groceries", createdAt = "2026-12-14T09:00:00.000Z", seq = seq)

fun owner(listId: String) = Access(listId, "owner", granted = true, seq = 1)

fun task(
    id: String,
    listId: String,
    title: String = "Milk",
    important: Boolean = false,
    seq: Long = 1,
) = Task(
    id = id,
    listId = listId,
    title = title,
    important = important,
    position = "a0",
    createdAt = "2026-12-14T09:00:00.000Z",
    createdBy = "anna",
    seq = seq,
)

fun step(
    id: String,
    taskId: String,
    seq: Long = 1,
) = Step(id = id, taskId = taskId, title = "Oat", position = "a0", seq = seq)
