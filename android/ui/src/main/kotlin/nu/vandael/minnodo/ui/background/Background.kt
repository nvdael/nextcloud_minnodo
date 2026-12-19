package nu.vandael.minnodo.ui.background

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import nu.vandael.minnodo.data.AccountState
import nu.vandael.minnodo.data.Minnodo
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.setCompleted
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Settings
import nu.vandael.minnodo.ui.widget.TaskWidget

/**
 * What the app does outside its screens (docs/android.md#reminders): it keeps the alarms of the
 * reminders and the widgets in step with the data, after every change and sync, takes away the
 * reminders of tasks completed or deleted elsewhere, and shows what others did. It runs as long as
 * the app's process, once the activity, an alarm, a notification, a widget or Android after a
 * reboot has started it.
 */
internal object Background {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val updating = Mutex()

    @Volatile
    private var started = false

    @OptIn(FlowPreview::class)
    fun start(context: Context) {
        synchronized(this) {
            if (started) return
            started = true
        }
        val app = context.applicationContext
        Notifications.createChannels(app)
        scope.launch {
            Minnodo.get(app).state.collectLatest { state ->
                val session = (state as? AccountState.LoggedIn)?.session
                if (session == null) {
                    if (state is AccountState.None) clear(app)
                    return@collectLatest
                }
                SyncWorker.schedule(app)
                coroutineScope {
                    // Changes made without a connection are sent as soon as there is one, also when the app is closed.
                    launch {
                        session.status
                            .map { it.offline && it.unsent > 0 }
                            .distinctUntilChanged()
                            .collect { if (it) SyncWorker.sendSoon(app) }
                    }
                    // The overview also changes at midnight, which My Day in a widget follows.
                    combine(session.overview, session.events, session.status.map { it.loaded && !it.syncing }.distinctUntilChanged()) { _, _, ready -> ready }
                        .filter { it }
                        .debounce(UPDATE_DELAY_MILLIS)
                        .collect { update(app, session) }
                }
            }
        }
    }

    /** The logged-in session once its data has been read; null without one. */
    suspend fun session(context: Context): Session? {
        start(context)
        val session = (Minnodo.get(context).state.value as? AccountState.LoggedIn)?.session ?: return null
        return withTimeoutOrNull(LOAD_TIMEOUT_MILLIS) { session.status.first { it.loaded } }?.let { session }
    }

    /** Sets the alarms anew and shows what others did, as after a reboot or a sync in the background. */
    suspend fun refresh(context: Context) {
        val session = session(context) ?: return
        update(context.applicationContext, session)
    }

    // The events of the session that have been shown, and the overview the widgets last got; only used while updating.
    private var notifiedSession: Session? = null
    private var notifiedSeq = 0L
    private var widgetOverview: Overview? = null

    private suspend fun update(
        context: Context,
        session: Session,
    ) = updating.withLock {
        val overview = session.overview.value
        val view = overview.view
        val settings = Settings.of(view.settings)
        if (notifiedSession !== session) {
            notifiedSession = session
            notifiedSeq = 0
        }
        val fresh = session.events.value.filter { it.seq > notifiedSeq }
        notifiedSeq = maxOf(notifiedSeq, fresh.maxOfOrNull { it.seq } ?: 0)
        withContext(Dispatchers.IO) {
            Alarms.schedule(context, view, settings.remindersEnabled)
            Notifications.removeStale(context, view)
            if (settings.sharedListActivity && fresh.isNotEmpty()) Notifications.showActivity(context, view, fresh)
        }
        if (overview !== widgetOverview) {
            widgetOverview = overview
            TaskWidget.refresh(context)
        }
    }

    private suspend fun clear(context: Context) = updating.withLock {
        withContext(Dispatchers.IO) {
            SyncWorker.cancel(context)
            Alarms.cancelAll(context)
            Notifications.cancelAll(context)
        }
        widgetOverview = null
        TaskWidget.refresh(context)
    }

    /** Runs work of a receiver in the background, as long as Android allows it one. */
    fun BroadcastReceiver.inBackground(work: suspend () -> Unit) {
        val pending = goAsync()
        scope.launch {
            try {
                withTimeoutOrNull(RECEIVER_TIMEOUT_MILLIS) { work() }
            } finally {
                pending.finish()
            }
        }
    }

    private const val UPDATE_DELAY_MILLIS = 500L
    private const val LOAD_TIMEOUT_MILLIS = 5_000L

    /** Android stops a receiver after ten seconds. */
    private const val RECEIVER_TIMEOUT_MILLIS = 9_000L
}

/**
 * Rings a reminder when its alarm goes off: unless its task was completed, deleted or given
 * another reminder in the meantime, or reminders are turned off.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val taskId = Alarms.taskOf(intent) ?: return
        val at = intent.getLongExtra(Alarms.EXTRA_AT, 0)
        val app = context.applicationContext
        with(Background) {
            inBackground {
                Alarms.rang(app, taskId)
                val session = session(app) ?: return@inBackground
                val view = session.view.value
                val task = view.tasks[taskId] ?: return@inBackground
                val reminderAt = view.taskPrefs[taskId]?.reminderAt?.let(Alarms::millisOf)
                if (task.completedAt != null || reminderAt != at || !Settings.of(view.settings).remindersEnabled) return@inBackground
                Notifications.showReminder(app, task, view.lists[task.listId]?.name)
            }
        }
    }
}

/** Completes a task from its reminder, without opening the app, and syncs. */
class CompleteReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val taskId = intent.data?.lastPathSegment ?: return
        val app = context.applicationContext
        Notifications.cancelReminder(app, taskId)
        with(Background) {
            inBackground {
                val session = session(app) ?: return@inBackground
                session.setCompleted(taskId, true)
                session.sync()
            }
        }
    }
}

/** Sets the alarms again after a reboot, an update of the app, or a change of the time or the time zone. */
class AlarmsReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action !in ACTIONS) return
        val app = context.applicationContext
        with(Background) { inBackground { refresh(app) } }
    }

    private companion object {
        val ACTIONS =
            setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            )
    }
}
