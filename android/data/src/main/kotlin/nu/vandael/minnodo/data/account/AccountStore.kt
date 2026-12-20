package nu.vandael.minnodo.data.account

import android.content.SharedPreferences
import androidx.core.content.edit

/** The Nextcloud account the app is set up with. */
data class Account(
    /** The app's own ID for the account; it names the account's database. */
    val id: String,
    /** The server's address, without a slash at the end. */
    val server: String,
    /** The name the user logs in with, for HTTP Basic. */
    val loginName: String,
    /** The user's ID in Nextcloud. */
    val userId: String,
    val displayName: String,
) {
    /** The account's database. */
    val databaseName: String get() = "minnodo-$id.db"
}

/**
 * Where the account is kept (docs/android.md#security-and-privacy). The app password is sealed
 * with a key from the Android Keystore. The account stays without its app password when the server
 * revoked that, so that the same account can log in again and send its outbox.
 */
class AccountStore(
    private val preferences: SharedPreferences,
    private val box: SecretBox,
) {
    /** The account, also when its app password is gone. */
    fun account(): Account? {
        val id = preferences.getString(ID, null) ?: return null
        return Account(
            id = id,
            server = preferences.getString(SERVER, null) ?: return null,
            loginName = preferences.getString(LOGIN_NAME, null) ?: return null,
            userId = preferences.getString(USER_ID, null) ?: return null,
            displayName = preferences.getString(DISPLAY_NAME, null) ?: "",
        )
    }

    /** The account's app password; null when the user must log in again. */
    fun appPassword(): String? = preferences.getString(APP_PASSWORD, null)?.let(box::open)

    fun save(
        account: Account,
        appPassword: String,
    ) {
        preferences.edit(commit = true) {
            putString(ID, account.id)
            putString(SERVER, account.server)
            putString(LOGIN_NAME, account.loginName)
            putString(USER_ID, account.userId)
            putString(DISPLAY_NAME, account.displayName)
            putString(APP_PASSWORD, box.seal(appPassword))
        }
    }

    /**
     * The user's colour in Nextcloud as ARGB, as the server last said it; null when it said none,
     * or before it said any.
     */
    fun themeColor(): Int? = if (preferences.contains(THEME_COLOR)) preferences.getInt(THEME_COLOR, 0) else null

    fun saveThemeColor(color: Int?) {
        preferences.edit(commit = true) {
            if (color == null) remove(THEME_COLOR) else putInt(THEME_COLOR, color)
        }
    }

    /** Forgets the app password, after the server refused it. */
    fun forgetAppPassword() {
        preferences.edit(commit = true) { remove(APP_PASSWORD) }
    }

    /** Forgets the account, after logging out. */
    fun remove() {
        preferences.edit(commit = true) { clear() }
    }

    private companion object {
        const val ID = "id"
        const val SERVER = "server"
        const val LOGIN_NAME = "loginName"
        const val USER_ID = "userId"
        const val DISPLAY_NAME = "displayName"
        const val APP_PASSWORD = "appPassword"
        const val THEME_COLOR = "themeColor"
    }
}
