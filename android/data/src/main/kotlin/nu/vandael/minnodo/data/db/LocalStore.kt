package nu.vandael.minnodo.data.db

import java.util.concurrent.Callable

/** The account's database as the session uses it; the tests put one in memory in its place. */
internal interface LocalStore {
    val dao: MinnodoDao

    /** Runs the block in one transaction. */
    fun <T> transaction(block: () -> T): T

    fun close()
}

/** The account's Room database. */
internal class RoomStore(
    private val database: MinnodoDatabase,
) : LocalStore {
    override val dao: MinnodoDao = database.dao()

    override fun <T> transaction(block: () -> T): T = database.runInTransaction(Callable { block() })

    override fun close() = database.close()
}
