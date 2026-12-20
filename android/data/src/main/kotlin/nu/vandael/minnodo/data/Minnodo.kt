package nu.vandael.minnodo.data

import android.annotation.SuppressLint
import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import nu.vandael.minnodo.data.account.Account
import nu.vandael.minnodo.data.account.AccountStore
import nu.vandael.minnodo.data.account.KeystoreSecretBox
import nu.vandael.minnodo.data.api.Capabilities
import nu.vandael.minnodo.data.api.LoginFlow
import nu.vandael.minnodo.data.api.MinnodoApi
import nu.vandael.minnodo.data.api.minnodoHttpClient
import nu.vandael.minnodo.data.db.MinnodoDatabase
import nu.vandael.minnodo.data.db.RoomStore
import nu.vandael.minnodo.model.Uuids
import okhttp3.OkHttpClient
import java.io.IOException
import nu.vandael.minnodo.data.api.Login as ApiLogin

/** Whether the app has an account, and whether it can use it. */
sealed interface AccountState {
    /** No account: the login screen. */
    data object None : AccountState

    data class LoggedIn(
        val session: Session,
    ) : AccountState

    /**
     * The server revoked the app password. The account's data stays until it logs in again; another
     * account logging in deletes it.
     *
     * @param unsent changes waiting for the login
     */
    data class NeedsLogin(
        val account: Account,
        val unsent: Int,
    ) : AccountState
}

/** Minnodo is not installed on the server, or not enabled for the user. */
class MinnodoMissingException : Exception("Minnodo is not installed on the server, or not enabled for the user")

/**
 * Everything the screens use, made once for the whole app: the account, login and the account's
 * session. There is no framework for this; [get] makes it.
 */
class Minnodo internal constructor(
    private val context: Context,
    private val http: OkHttpClient,
    private val accounts: AccountStore,
    private val openDatabase: (Account) -> MinnodoDatabase,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val changing = Mutex()
    private val mutableState: MutableStateFlow<AccountState>

    val state: StateFlow<AccountState>

    private val mutableThemeColor = MutableStateFlow(accounts.themeColor())

    /**
     * The user's colour in Nextcloud as ARGB, which the app's colours are made from
     * (docs/android.md#colours). Null without an account, or when the server has none.
     */
    val themeColor: StateFlow<Int?> = mutableThemeColor.asStateFlow()

    /** Login Flow v2, for the login screen. */
    val loginFlow = LoginFlow(http)

    /** Whether the app may reach the user's server, when it is on the local network. */
    val localNetwork = LocalNetwork(context)

    init {
        val account = accounts.account()
        val appPassword = accounts.appPassword()
        mutableState =
            MutableStateFlow(
                when {
                    account == null -> AccountState.None
                    appPassword == null -> AccountState.NeedsLogin(account, unsent = 0)
                    else -> AccountState.LoggedIn(session(account, appPassword))
                },
            )
        state = mutableState.asStateFlow()
        if (account != null && appPassword == null) {
            scope.launch { mutableState.value = AccountState.NeedsLogin(account, unsentOf(account)) }
        }
    }

    /**
     * Sets up the account of a login and starts its first sync. The data of another account that
     * was set up before is deleted. Throws [MinnodoMissingException] when the server has no
     * Minnodo, and an [IOException] when the server cannot be reached or refuses.
     */
    suspend fun logIn(login: ApiLogin) {
        changing.withLock {
            val api = MinnodoApi(http, login)
            val capabilities = api.capabilities()
            if (capabilities == null || capabilities.apiVersion < API_VERSION) {
                deleteAppPassword(api)
                throw MinnodoMissingException()
            }
            val user = api.user()
            (mutableState.value as? AccountState.LoggedIn)?.session?.close()
            val previous = accounts.account()
            val same = previous?.takeIf { it.server == login.server && it.userId == user.id }
            if (previous != null && same == null) forget(previous)
            val account =
                Account(
                    id = same?.id ?: Uuids.v4(),
                    server = login.server,
                    loginName = login.loginName,
                    userId = user.id,
                    displayName = user.displayName,
                )
            accounts.save(account, login.appPassword)
            saveThemeColor(capabilities.themeColor)
            val session = session(account, login.appPassword, capabilities)
            mutableState.value = AccountState.LoggedIn(session)
            scope.launch { session.sync() }
        }
    }

    /**
     * Logs out: deletes the app password on the server, then the account and its data. It goes on
     * when the screen that asked for it is gone.
     */
    fun logOut(): Job = scope.launch {
        changing.withLock {
            (mutableState.value as? AccountState.LoggedIn)?.session?.close()
            mutableState.value = AccountState.None
            accounts.account()?.let { forget(it) }
            mutableThemeColor.value = null
        }
    }

    /**
     * Syncs while the app is visible (docs/android.md#syncing). When it goes to the background,
     * the deletions the user could still undo are made, as Android may stop the app then.
     */
    private fun syncInForeground() {
        scope.launch(Dispatchers.Main) {
            ProcessLifecycleOwner.get().lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                state.collectLatest { state ->
                    val session = (state as? AccountState.LoggedIn)?.session ?: return@collectLatest
                    try {
                        session.poll()
                    } finally {
                        withContext(NonCancellable) { session.sendHeld() }
                    }
                }
            }
        }
    }

    /** The session of an account; the capabilities are known right after logging in, else after the first sync. */
    private fun session(
        account: Account,
        appPassword: String,
        capabilities: Capabilities? = null,
    ) = Session(
        account = account,
        api = MinnodoApi(http, ApiLogin(account.server, account.loginName, appPassword)),
        local = RoomStore(openDatabase(account)),
        files = AttachmentFiles.of(context, account.id),
        onUnauthorized = ::onUnauthorized,
        onThemeColor = ::saveThemeColor,
        pollIntervalSeconds = capabilities?.pollInterval ?: Capabilities().pollInterval,
        maxAttachmentSize = capabilities?.maxAttachmentSize?.takeIf { it > 0 } ?: Session.DEFAULT_MAX_ATTACHMENT_SIZE,
        blockedByLocalNetwork = { localNetwork.isNeededFor(account.server) },
    )

    private fun saveThemeColor(color: Int?) {
        accounts.saveThemeColor(color)
        mutableThemeColor.value = color
    }

    private fun onUnauthorized(session: Session) {
        scope.launch {
            changing.withLock {
                val current = mutableState.value
                if (current !is AccountState.LoggedIn || current.session !== session) return@withLock
                accounts.forgetAppPassword()
                mutableState.value = AccountState.NeedsLogin(session.account, session.status.value.unsent)
                session.close()
            }
        }
    }

    /** Deletes an account's app password on the server, as far as it can, and its data here. */
    private suspend fun forget(account: Account) {
        accounts.appPassword()?.let { deleteAppPassword(MinnodoApi(http, ApiLogin(account.server, account.loginName, it))) }
        context.deleteDatabase(account.databaseName)
        withContext(Dispatchers.IO) { AttachmentFiles.of(context, account.id).deleteAll() }
        accounts.remove()
    }

    private suspend fun deleteAppPassword(api: MinnodoApi) {
        try {
            withTimeoutOrNull(DELETE_TIMEOUT_MILLIS) { api.deleteAppPassword() }
        } catch (_: IOException) {
            // Then the user can revoke it in Nextcloud's security settings.
        }
    }

    private suspend fun unsentOf(account: Account): Int = withContext(Dispatchers.IO) {
        val database = openDatabase(account)
        try {
            database.dao().unsentCount()
        } finally {
            database.close()
        }
    }

    companion object {
        /** The version of the API this app speaks. */
        const val API_VERSION = 1

        private const val DELETE_TIMEOUT_MILLIS = 10_000L

        // It holds the application's context only, which lives as long as the app.
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var instance: Minnodo? = null

        /** The app's one instance. */
        fun get(context: Context): Minnodo = instance ?: synchronized(this) {
            instance ?: create(context.applicationContext).also {
                instance = it
                it.syncInForeground()
            }
        }

        private fun create(context: Context): Minnodo {
            // The user agent names the device in Nextcloud's security settings.
            val appName = context.applicationInfo.loadLabel(context.packageManager)
            return Minnodo(
                context = context,
                http = minnodoHttpClient("$appName (Android)"),
                accounts = AccountStore(context.getSharedPreferences("minnodo_account", Context.MODE_PRIVATE), KeystoreSecretBox()),
                openDatabase = { account -> Room.databaseBuilder(context, MinnodoDatabase::class.java, account.databaseName).build() },
            )
        }
    }
}
