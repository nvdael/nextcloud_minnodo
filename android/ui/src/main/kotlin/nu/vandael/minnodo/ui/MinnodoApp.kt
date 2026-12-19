package nu.vandael.minnodo.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import nu.vandael.minnodo.data.AccountState
import nu.vandael.minnodo.data.Minnodo
import nu.vandael.minnodo.ui.login.LoginScreen
import nu.vandael.minnodo.ui.main.MainScreen

/** The login screen without an account that works, the app with one. */
@Composable
internal fun MinnodoApp(
    minnodo: Minnodo,
    destination: MutableStateFlow<Destination?>,
) {
    val state by minnodo.state.collectAsStateWithLifecycle()
    when (val current = state) {
        AccountState.None -> LoginScreen(minnodo, revoked = null)
        is AccountState.NeedsLogin -> LoginScreen(minnodo, revoked = current)
        is AccountState.LoggedIn -> MainScreen(current.session, onLogOut = { minnodo.logOut() }, destination = destination)
    }
}
