package nu.vandael.minnodo.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert

/*
 * The database of one account (docs/android.md#local-database): the server state, the outbox and
 * where sync stands. The DAO blocks; the session calls it from its own thread only.
 */

/**
 * A row as the server last sent it, as JSON. The model reads the rows into memory at start, so
 * the database needs no columns per field.
 */
@Entity(tableName = "server_rows", primaryKeys = ["kind", "id"])
data class ServerRow(
    /** `list`, `member`, `access`, `listPref`, `listGroup`, `task`, `step`, `attachment`, `taskPref`, `category`, `setting` or `person`. */
    val kind: String,
    /** The row's key: its ID, its list's or task's ID for access and preferences, a setting's key. */
    val id: String,
    val seq: Long,
    val json: String,
)

/** A mutation the server has not confirmed yet, in the order it was made. */
@Entity(tableName = "outbox")
data class OutboxRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val op: String,
    val rowId: String,
    val clock: Long,
    /** The fields as a JSON object; null for a deletion. */
    val fields: String?,
    /** The server answered it; it goes once a sync that started after that answer is complete. */
    val sent: Boolean,
)

/** Where sync stands: one row. */
@Entity(tableName = "sync_state")
data class SyncStateRow(
    @PrimaryKey val id: Int = 1,
    /** The cursor for the next `GET /sync`; empty before the first. */
    val cursor: String,
    /** Whether a sync has gone through to the last page since the server state was empty. */
    val complete: Boolean,
    /** The server's time minus the device's, in milliseconds. */
    val clockOffset: Long,
    /** The last clock handed out. */
    val lastClock: Long,
    /** This device's ID, a version 4 UUID. */
    val deviceId: String,
    /** The user's first day of the week in Nextcloud, 0 for Sunday. */
    val firstDayOfWeek: Int,
    /** Lists whose snapshot is still to be fetched, separated by commas. */
    val snapshotsDue: String,
)

@Dao
interface MinnodoDao {
    @Query("SELECT * FROM server_rows ORDER BY seq")
    fun serverRows(): List<ServerRow>

    @Upsert
    fun upsertServerRows(rows: List<ServerRow>)

    @Query("DELETE FROM server_rows WHERE kind = :kind AND id IN (:ids)")
    fun deleteServerRows(
        kind: String,
        ids: List<String>,
    )

    @Query("DELETE FROM server_rows")
    fun deleteAllServerRows()

    @Query("SELECT * FROM outbox ORDER BY id")
    fun outbox(): List<OutboxRow>

    @Query("SELECT COUNT(*) FROM outbox WHERE sent = 0")
    fun unsentCount(): Int

    @Insert
    fun insertOutbox(row: OutboxRow): Long

    @Query("UPDATE outbox SET sent = 1 WHERE id IN (:ids)")
    fun markSent(ids: List<Long>)

    @Query("DELETE FROM outbox WHERE id IN (:ids)")
    fun deleteOutbox(ids: List<Long>)

    @Query("DELETE FROM outbox WHERE sent = 1")
    fun deleteSentOutbox()

    @Query("SELECT * FROM sync_state WHERE id = 1")
    fun syncState(): SyncStateRow?

    @Upsert
    fun saveSyncState(state: SyncStateRow)
}

@Database(entities = [ServerRow::class, OutboxRow::class, SyncStateRow::class], version = 1)
abstract class MinnodoDatabase : RoomDatabase() {
    abstract fun dao(): MinnodoDao
}
