package nu.vandael.minnodo.ui.login

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import nu.vandael.minnodo.data.Minnodo
import nu.vandael.minnodo.data.MinnodoMissingException
import nu.vandael.minnodo.data.api.BadResponseException
import nu.vandael.minnodo.data.api.HttpException
import nu.vandael.minnodo.data.api.Login
import nu.vandael.minnodo.data.api.LoginFlow
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Why logging in did not work. */
enum class LoginError {
    ADDRESS,
    UNREACHABLE,
    NOT_NEXTCLOUD,
    NO_MINNODO,
    EXPIRED,
    NO_BROWSER,
    FAILED,
}

/** Where a login stands (docs/android.md#logging-in). */
sealed interface LoginState {
    data class Idle(
        val error: LoginError? = null,
    ) : LoginState

    /** Asking the server to start a login, or checking it afterwards. */
    data object Busy : LoginState

    /**
     * Waiting until the user has granted access in the browser.
     *
     * @param opened whether the browser was opened, so that it opens once
     */
    data class Waiting(
        val url: String,
        val opened: Boolean = false,
    ) : LoginState
}

class LoginViewModel(
    private val minnodo: Minnodo,
) : ViewModel() {
    var state: LoginState by mutableStateOf(LoginState.Idle())
        private set

    private var job: Job? = null

    fun logIn(address: String) {
        val server = LoginFlow.serverAddress(address)
        if (server == null) {
            state = LoginState.Idle(LoginError.ADDRESS)
            return
        }
        job?.cancel()
        job =
            viewModelScope.launch {
                state = LoginState.Busy
                val start =
                    try {
                        minnodo.loginFlow.start(server)
                    } catch (_: HttpException) {
                        return@launch fail(LoginError.NOT_NEXTCLOUD)
                    } catch (_: BadResponseException) {
                        return@launch fail(LoginError.NOT_NEXTCLOUD)
                    } catch (_: IOException) {
                        return@launch fail(LoginError.UNREACHABLE)
                    }
                state = LoginState.Waiting(start.login)
                val login = poll(start) ?: return@launch fail(LoginError.EXPIRED)
                state = LoginState.Busy
                try {
                    minnodo.logIn(login)
                    state = LoginState.Idle()
                } catch (_: MinnodoMissingException) {
                    fail(LoginError.NO_MINNODO)
                } catch (_: HttpException) {
                    fail(LoginError.FAILED)
                } catch (_: BadResponseException) {
                    fail(LoginError.FAILED)
                } catch (_: IOException) {
                    fail(LoginError.UNREACHABLE)
                }
            }
    }

    /** The browser was opened for the login. */
    fun opened() {
        (state as? LoginState.Waiting)?.let { state = it.copy(opened = true) }
    }

    /** There is no browser to log in with. */
    fun noBrowser() {
        job?.cancel()
        fail(LoginError.NO_BROWSER)
    }

    fun cancel() {
        job?.cancel()
        state = LoginState.Idle()
    }

    private fun fail(error: LoginError) {
        state = LoginState.Idle(error)
    }

    /** Asks for the login every two seconds, until the user granted access or the token expired. */
    private suspend fun poll(start: LoginFlow.Start): Login? = withTimeoutOrNull(TimeUnit.MINUTES.toMillis(LoginFlow.EXPIRES_MINUTES)) {
        var login: Login? = null
        while (login == null) {
            delay(TimeUnit.SECONDS.toMillis(LoginFlow.POLL_SECONDS))
            login =
                try {
                    minnodo.loginFlow.poll(start)
                } catch (_: IOException) {
                    // The connection may come back before the token expires.
                    null
                }
        }
        login
    }
}
