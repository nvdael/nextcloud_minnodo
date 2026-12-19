package nu.vandael.minnodo.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import nu.vandael.minnodo.data.account.Account
import nu.vandael.minnodo.data.api.HttpException
import nu.vandael.minnodo.data.api.ListUser
import nu.vandael.minnodo.data.api.MinnodoApi
import nu.vandael.minnodo.data.api.UnauthorizedException
import nu.vandael.minnodo.data.db.LocalStore
import nu.vandael.minnodo.data.db.OutboxRow
import nu.vandael.minnodo.data.db.ServerRow
import nu.vandael.minnodo.data.db.SyncStateRow
import nu.vandael.minnodo.model.Access
import nu.vandael.minnodo.model.Attachment
import nu.vandael.minnodo.model.Category
import nu.vandael.minnodo.model.Clock
import nu.vandael.minnodo.model.Dates
import nu.vandael.minnodo.model.ListGroup
import nu.vandael.minnodo.model.ListPref
import nu.vandael.minnodo.model.Member
import nu.vandael.minnodo.model.MinnodoJson
import nu.vandael.minnodo.model.Mutation
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.ServerState
import nu.vandael.minnodo.model.Setting
import nu.vandael.minnodo.model.Sorting
import nu.vandael.minnodo.model.Step
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.model.TaskPref
import nu.vandael.minnodo.model.Uuids
import nu.vandael.minnodo.model.View
import nu.vandael.minnodo.model.applyMutations
import nu.vandael.minnodo.model.isoMillis
import nu.vandael.minnodo.model.withChanges
import nu.vandael.minnodo.model.withSnapshot
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.Executors

/** How far sync is, for the screens. */
data class SyncStatus(
    /** The local data has been read. */
    val loaded: Boolean = false,
    /** A sync has gone through to the end since the local copy was empty. */
    val complete: Boolean = false,
    val syncing: Boolean = false,
    /** The last sync did not reach the server. */
    val offline: Boolean = false,
    /**
     * The last sync did not reach the server because it is on the local network, which the app may
     * not reach until the user allows it ([LocalNetwork]).
     */
    val localNetwork: Boolean = false,
    /** Changes the server has not answered yet. */
    val unsent: Int = 0,
)

/** Something the user should hear about. */
enum class Problem {
    /** The server cannot be reached; changes are sent once it can. */
    OFFLINE,

    /** The server refused a change, which is undone. */
    REJECTED,
}

/** A deletion held back while the user can still undo it (docs/spec.md#working-with-tasks). */
interface HeldDeletion {
    /** Sends the deletion, unless it was undone. */
    suspend fun send()

    /** Brings the task back, unless the deletion was sent. */
    suspend fun undo()
}

/**
 * One logged-in account: its data and its sync, following docs/sync.md. The screens read [view],
 * the server state with the outbox on top, and change data with the actions in Actions.kt.
 *
 * The server state and the outbox live in memory and in the account's database. Both are changed
 * on one thread only, the store thread, so that changes keep their order; the database is only
 * used there. Only one sync runs at a time.
 */
class Session internal constructor(
    val account: Account,
    internal val api: MinnodoApi,
    private val local: LocalStore,
    /** Called when the server refuses the app password; it must not wait for [close]. */
    private val onUnauthorized: (Session) -> Unit,
    pollIntervalSeconds: Int = 5,
    private val now: () -> Long = System::currentTimeMillis,
    /** The pause after a change before it is sent, so that a burst of changes goes in one batch. */
    private val sendDelayMillis: Long = 1000,
    /** Whether the server is on the local network, which the app may not reach yet. */
    private val blockedByLocalNetwork: suspend () -> Boolean = { false },
    /** The phone's time zone: it gives today's date and the zone of a reminder. */
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val compareTitles: Comparator<String> = Sorting.titleOrder(),
) {
    private val store = Executors.newSingleThreadExecutor { Thread(it, "minnodo-store") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dao = local.dao
    private val syncing = Mutex()
    private val soon = Channel<Unit>(Channel.CONFLATED)

    // Only used on the store thread.
    private var server = ServerState()
    private var outbox = emptyList<Entry>()

    /** Deletions shown but not sent yet, while the user can undo them; only in memory. */
    private val held = mutableListOf<Held>()
    private lateinit var syncState: SyncStateRow
    private lateinit var clock: Clock

    private val mutableView = MutableStateFlow(View())
    private val mutableStatus = MutableStateFlow(SyncStatus())
    private val mutableProblems = MutableSharedFlow<Problem>(extraBufferCapacity = 8)
    private val firstDayOfWeek = MutableStateFlow(1)

    /** What the user sees. */
    val view: StateFlow<View> = mutableView.asStateFlow()
    val status: StateFlow<SyncStatus> = mutableStatus.asStateFlow()
    val problems: SharedFlow<Problem> = mutableProblems.asSharedFlow()

    /**
     * What the screens show: [view] worked out for today, in the phone's time zone and with the
     * user's first day of the week. It changes with the view, at midnight, and when the time zone
     * or the first day of the week changes.
     */
    val overview: StateFlow<Overview> =
        combine(view, firstDayOfWeek, days()) { view, firstDay, (today, timeZone) ->
            Overview(view, account.userId, today, timeZone, firstDay, compareTitles)
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), dayNow().let { (today, timeZone) -> Overview(View(), account.userId, today, timeZone, 1, compareTitles) })

    /** Seconds between syncs while the app is visible: the administrator's setting. */
    @Volatile
    var pollIntervalSeconds: Int = pollIntervalSeconds
        private set

    private data class Entry(
        val id: Long,
        val mutation: Mutation,
        val sent: Boolean,
    )

    init {
        scope.launch(store) { load() }
        scope.launch {
            for (signal in soon) {
                delay(sendDelayMillis)
                syncOnce()
            }
        }
    }

    /**
     * Makes one mutation: the user sees it at once, and it is sent after a short pause. The
     * actions in Actions.kt are made of these.
     *
     * @param type `list`, `task`, `taskPref` and so on; see docs/sync.md#sending-changes
     * @param fields only the fields that change; none for a deletion
     */
    internal fun mutate(
        type: String,
        op: String,
        id: String,
        fields: JsonObject? = null,
    ) {
        scope.launch { change { mutate(type, op, id, fields) } }
    }

    /**
     * What an action sees and does, on the store thread: the data with every change before it,
     * including its own, and the mutations it makes.
     */
    internal inner class Change {
        private val made = mutableListOf<Mutation>()
        private var seen: Overview? = null

        val userId: String get() = account.userId
        private val day = dayNow()

        /** Today's date in the phone's time zone. */
        val today: String get() = day.first

        /** The phone's time zone, for a reminder. */
        val timeZone: String get() = day.second

        /** The user's first day of the week in Nextcloud. */
        val firstDayOfWeek: Int get() = syncState.firstDayOfWeek

        /** The data as the user sees it now. */
        val overview: Overview
            get() =
                seen ?: Overview(
                    server.applyMutations(outbox.map { it.mutation } + held.map { it.mutation } + made, account.userId),
                    account.userId,
                    today,
                    timeZone,
                    firstDayOfWeek,
                    compareTitles,
                ).also { seen = it }

        /** The moment now, in the server's time, as ISO 8601. */
        fun moment(): String = isoMillis(clock.next())

        /** Makes a mutation, stamped with the next clock. */
        fun mutate(
            type: String,
            op: String,
            id: String,
            fields: JsonObject? = null,
        ) {
            made += Mutation(type, op, id, clock.next(), fields)
            seen = null
        }

        /** Makes a deletion that is shown at once but held back until the user can no longer undo it. */
        fun hold(
            type: String,
            id: String,
        ): HeldDeletion = Held(Mutation(type, Mutation.DELETE, id, clock.next())).also {
            held += it
            seen = null
        }

        /** Saves the mutations in one transaction, shows them and sends them soon. */
        fun commit() {
            if (made.isNotEmpty()) save(made)
            publish()
        }
    }

    /**
     * Runs an action on the store thread. It runs to the end once begun, also when the caller is
     * cancelled, so that a change the user made is never half made.
     */
    internal suspend fun <T> change(action: Change.() -> T): T = scope
        .async(store) {
            val change = Change()
            change.action().also { change.commit() }
        }.await()

    /** Sends every deletion that is held back, for when the app goes to the background. */
    suspend fun sendHeld() {
        // Logging out closes the session first: its deletions go with its data.
        if (!scope.isActive) return
        scope
            .async(store) {
                val all = held.map { it.mutation }
                held.clear()
                if (all.isNotEmpty()) save(all)
                publish()
            }.await()
    }

    private inner class Held(
        val mutation: Mutation,
    ) : HeldDeletion {
        // Whichever comes first wins: sending or undoing.
        override suspend fun send() {
            scope
                .async(store) {
                    if (held.remove(this@Held)) {
                        save(listOf(mutation))
                        publish()
                    }
                }.await()
        }

        override suspend fun undo() {
            scope.async(store) { if (held.remove(this@Held)) publish() }.await()
        }
    }

    /** Puts mutations in the outbox, in one transaction, and sends them soon. Only on the store thread. */
    private fun save(mutations: List<Mutation>) {
        val ids =
            transaction {
                saveSyncState(syncState.copy(clockOffset = clock.offset, lastClock = clock.last))
                mutations.map {
                    dao.insertOutbox(OutboxRow(type = it.type, op = it.op, rowId = it.id, clock = it.clock, fields = it.fields?.toString(), sent = false))
                }
            }
        outbox = outbox + mutations.zip(ids) { mutation, id -> Entry(id, mutation, sent = false) }
        soon.trySend(Unit)
    }

    /** Syncs now, unless a sync is running: then it syncs once that one is done. */
    suspend fun sync() {
        scope.launch { syncOnce() }.join()
    }

    /**
     * Syncs while the caller is active: at once, then every [pollIntervalSeconds], which the
     * server says after the first sync that reaches it.
     */
    suspend fun poll() {
        var intervalKnown = false
        while (true) {
            sync()
            if (!intervalKnown && !mutableStatus.value.offline) {
                try {
                    api.capabilities()?.let { pollIntervalSeconds = it.pollInterval.coerceAtLeast(1) }
                    intervalKnown = true
                } catch (_: IOException) {
                    // The next sync tells the user, or finds that the app password was revoked.
                }
            }
            delay(pollIntervalSeconds * 1000L)
        }
    }

    /**
     * Everyone who has a list, the owner first, asked from the server each time: the members of a
     * group are the server's to know (docs/spec.md#assigning).
     *
     * @throws IOException when the server cannot be reached or refuses
     */
    suspend fun listUsers(listId: String): List<ListUser> = api.listUsers(listId)

    /** Stops syncing and closes the database. The data stays. */
    suspend fun close() {
        soon.close()
        scope.coroutineContext.job.cancelAndJoin()
        withContext(NonCancellable + store) { local.close() }
        store.close()
    }

    private suspend fun syncOnce() {
        syncing.withLock {
            mutableStatus.update { it.copy(syncing = true) }
            try {
                // Trying would only wait for a timeout.
                if (blockedByLocalNetwork()) {
                    offline(localNetwork = true)
                    return@withLock
                }
                send()
                pull()
                mutableStatus.update { it.copy(offline = false, localNetwork = false) }
            } catch (_: UnauthorizedException) {
                onUnauthorized(this)
            } catch (_: IOException) {
                offline(localNetwork = false)
            } finally {
                mutableStatus.update { it.copy(syncing = false) }
            }
        }
    }

    private fun offline(localNetwork: Boolean) {
        if (!mutableStatus.value.offline) mutableProblems.tryEmit(Problem.OFFLINE)
        mutableStatus.update { it.copy(offline = true, localNetwork = localNetwork) }
    }

    /** Sends the outbox, a batch at a time (docs/sync.md#sending-changes). */
    private suspend fun send() {
        while (true) {
            val (deviceId, batch) = withContext(store) { syncState.deviceId to outbox.filter { !it.sent }.take(BATCH_SIZE) }
            if (batch.isEmpty()) return
            val sentAt = now()
            val answer = api.send(deviceId, batch.map { it.mutation })
            val receivedAt = now()
            withContext(store) {
                clock.adjust(answer.serverTime, sentAt, receivedAt)
                val rejected = batch.filterIndexed { index, _ -> answer.results.getOrNull(index)?.isRejected == true }.map { it.id }.toSet()
                val sent = batch.map { it.id }.filter { it !in rejected }.toSet()
                transaction {
                    rejected.chunked(CHUNK).forEach(dao::deleteOutbox)
                    sent.chunked(CHUNK).forEach(dao::markSent)
                    saveSyncState(syncState.copy(clockOffset = clock.offset))
                }
                outbox =
                    outbox.mapNotNull {
                        when (it.id) {
                            in rejected -> null
                            in sent -> it.copy(sent = true)
                            else -> it
                        }
                    }
                publish()
                if (rejected.isNotEmpty()) mutableProblems.tryEmit(Problem.REJECTED)
            }
        }
    }

    /** Gets the changes, page by page, then the lists the user was given (docs/sync.md#reading-changes). */
    private suspend fun pull() {
        // A sync from the start gets everything anyway, so it needs no snapshots.
        var fromStart = withContext(store) { syncState.cursor.isEmpty() }
        do {
            val cursor = withContext(store) { syncState.cursor }
            val sentAt = now()
            val changes = api.changes(cursor)
            val receivedAt = now()
            val more =
                withContext(store) {
                    clock.adjust(changes.serverTime, sentAt, receivedAt)
                    if (changes.resyncRequired) {
                        // Older than the server's clean-up: start over (docs/sync.md#tombstones-and-full-resync).
                        transaction {
                            dao.deleteAllServerRows()
                            saveSyncState(syncState.copy(cursor = "", complete = false, snapshotsDue = "", clockOffset = clock.offset))
                        }
                        server = ServerState()
                        publish()
                        mutableStatus.update { it.copy(complete = false) }
                        fromStart = true
                        return@withContext true
                    }
                    val due = syncState.snapshotsDue.ids().toMutableSet()
                    for (row in changes.access) {
                        if (row.granted && !fromStart && row.listId !in server.lists) {
                            due += row.listId
                        } else if (!row.granted) {
                            due -= row.listId
                        }
                    }
                    val next = server.withChanges(changes)
                    transaction {
                        persist(server, next)
                        saveSyncState(
                            syncState.copy(
                                cursor = changes.cursor,
                                firstDayOfWeek = changes.firstDayOfWeek,
                                snapshotsDue = due.joinToString(","),
                                clockOffset = clock.offset,
                            ),
                        )
                    }
                    server = next
                    publish()
                    changes.hasMore
                }
        } while (more)

        for (listId in withContext(store) { syncState.snapshotsDue.ids() }) {
            val snapshot =
                try {
                    api.snapshot(listId)
                } catch (e: HttpException) {
                    // The list is gone again.
                    if (e.status != 404) throw e
                    null
                }
            withContext(store) {
                val next = if (snapshot == null) server else server.withSnapshot(snapshot)
                transaction {
                    persist(server, next)
                    saveSyncState(syncState.copy(snapshotsDue = (syncState.snapshotsDue.ids() - listId).joinToString(",")))
                }
                server = next
                publish()
            }
        }

        withContext(store) {
            // The server state now has every mutation the server answered before this sync began.
            transaction {
                dao.deleteSentOutbox()
                saveSyncState(syncState.copy(complete = true))
            }
            outbox = outbox.filter { !it.sent }
            publish()
            mutableStatus.update { it.copy(complete = true) }
        }
    }

    private fun load() {
        syncState = dao.syncState() ?: newSyncState().also(dao::saveSyncState)
        firstDayOfWeek.value = syncState.firstDayOfWeek
        server =
            try {
                read(dao.serverRows())
            } catch (_: SerializationException) {
                // Rows this version cannot read: get them all again.
                transaction {
                    dao.deleteAllServerRows()
                    saveSyncState(syncState.copy(cursor = "", complete = false, snapshotsDue = ""))
                }
                ServerState()
            }
        outbox =
            dao.outbox().map { row ->
                val fields = row.fields?.let { MinnodoJson.decodeFromString(JsonObject.serializer(), it) }
                Entry(row.id, Mutation(row.type, row.op, row.rowId, row.clock, fields), row.sent)
            }
        clock = Clock(now, syncState.clockOffset, syncState.lastClock)
        publish()
        mutableStatus.update { it.copy(loaded = true, complete = syncState.complete) }
    }

    private fun newSyncState() = SyncStateRow(
        cursor = "",
        complete = false,
        clockOffset = 0,
        lastClock = 0,
        deviceId = Uuids.v4(),
        firstDayOfWeek = 1,
        snapshotsDue = "",
    )

    private fun publish() {
        mutableView.value = server.applyMutations(outbox.map { it.mutation } + held.map { it.mutation }, account.userId)
        mutableStatus.update { status -> status.copy(unsent = outbox.count { !it.sent }) }
    }

    private fun saveSyncState(state: SyncStateRow) {
        syncState = state
        firstDayOfWeek.value = state.firstDayOfWeek
        dao.saveSyncState(state)
    }

    /** Today's date and the phone's time zone. */
    private fun dayNow(): Pair<String, String> {
        val zone = zone()
        return Dates.today(Instant.ofEpochMilli(now()), zone) to zone.id
    }

    /** Today's date and the phone's time zone, and again whenever one of them changes. */
    private fun days(): Flow<Pair<String, String>> = flow {
        while (true) {
            emit(dayNow())
            delay(DAY_CHECK_MILLIS)
        }
    }.distinctUntilChanged()

    private fun <T> transaction(block: () -> T): T = local.transaction(block)

    /** Writes the rows that changed between two server states. */
    private fun persist(
        old: ServerState,
        new: ServerState,
    ) {
        if (old === new) return
        val upserts = mutableListOf<ServerRow>()
        val deletes = mutableMapOf<String, MutableList<String>>()

        fun <T : Any> diff(
            kind: String,
            before: Map<String, T>,
            after: Map<String, T>,
            serializer: KSerializer<T>,
            seq: (T) -> Long,
        ) {
            // A row that did not change is the same object in both.
            for ((id, row) in after) {
                if (before[id] !== row) upserts += ServerRow(kind, id, seq(row), MinnodoJson.encodeToString(serializer, row))
            }
            for (id in before.keys) {
                if (id !in after) deletes.getOrPut(kind) { mutableListOf() } += id
            }
        }
        diff(LIST, old.lists, new.lists, TaskList.serializer()) { it.seq }
        diff(MEMBER, old.members, new.members, Member.serializer()) { it.seq }
        diff(ACCESS, old.access, new.access, Access.serializer()) { it.seq }
        diff(LIST_PREF, old.listPrefs, new.listPrefs, ListPref.serializer()) { it.seq }
        diff(LIST_GROUP, old.listGroups, new.listGroups, ListGroup.serializer()) { it.seq }
        diff(TASK, old.tasks, new.tasks, Task.serializer()) { it.seq }
        diff(STEP, old.steps, new.steps, Step.serializer()) { it.seq }
        diff(ATTACHMENT, old.attachments, new.attachments, Attachment.serializer()) { it.seq }
        diff(TASK_PREF, old.taskPrefs, new.taskPrefs, TaskPref.serializer()) { it.seq }
        diff(CATEGORY, old.categories, new.categories, Category.serializer()) { it.seq }
        diff(SETTING, old.settings, new.settings, Setting.serializer()) { it.seq }
        diff(PERSON, old.people, new.people, String.serializer()) { 0 }
        upserts.chunked(CHUNK).forEach(dao::upsertServerRows)
        for ((kind, ids) in deletes) ids.chunked(CHUNK).forEach { dao.deleteServerRows(kind, it) }
    }

    /** The server state from the database's rows. */
    private fun read(rows: List<ServerRow>): ServerState {
        val lists = LinkedHashMap<String, TaskList>()
        val members = LinkedHashMap<String, Member>()
        val access = LinkedHashMap<String, Access>()
        val listPrefs = LinkedHashMap<String, ListPref>()
        val listGroups = LinkedHashMap<String, ListGroup>()
        val tasks = LinkedHashMap<String, Task>()
        val steps = LinkedHashMap<String, Step>()
        val attachments = LinkedHashMap<String, Attachment>()
        val taskPrefs = LinkedHashMap<String, TaskPref>()
        val categories = LinkedHashMap<String, Category>()
        val settings = LinkedHashMap<String, Setting>()
        val people = LinkedHashMap<String, String>()

        fun <T> ServerRow.decode(serializer: KSerializer<T>): T = MinnodoJson.decodeFromString(serializer, json)
        for (row in rows) {
            when (row.kind) {
                LIST -> lists[row.id] = row.decode(TaskList.serializer())
                MEMBER -> members[row.id] = row.decode(Member.serializer())
                ACCESS -> access[row.id] = row.decode(Access.serializer())
                LIST_PREF -> listPrefs[row.id] = row.decode(ListPref.serializer())
                LIST_GROUP -> listGroups[row.id] = row.decode(ListGroup.serializer())
                TASK -> tasks[row.id] = row.decode(Task.serializer())
                STEP -> steps[row.id] = row.decode(Step.serializer())
                ATTACHMENT -> attachments[row.id] = row.decode(Attachment.serializer())
                TASK_PREF -> taskPrefs[row.id] = row.decode(TaskPref.serializer())
                CATEGORY -> categories[row.id] = row.decode(Category.serializer())
                SETTING -> settings[row.id] = row.decode(Setting.serializer())
                PERSON -> people[row.id] = row.decode(String.serializer())
            }
        }
        return ServerState(lists, members, access, listPrefs, listGroups, tasks, steps, attachments, taskPrefs, categories, settings, people)
    }

    private fun String.ids(): Set<String> = if (isEmpty()) emptySet() else split(',').toSet()

    private companion object {
        /** The most mutations the server takes in one request. */
        const val BATCH_SIZE = 500

        /** The most IDs in one query. */
        const val CHUNK = 500

        /** How often the overview checks whether the day or the time zone changed. */
        const val DAY_CHECK_MILLIS = 60_000L

        const val LIST = "list"
        const val MEMBER = "member"
        const val ACCESS = "access"
        const val LIST_PREF = "listPref"
        const val LIST_GROUP = "listGroup"
        const val TASK = "task"
        const val STEP = "step"
        const val ATTACHMENT = "attachment"
        const val TASK_PREF = "taskPref"
        const val CATEGORY = "category"
        const val SETTING = "setting"
        const val PERSON = "person"
    }
}
