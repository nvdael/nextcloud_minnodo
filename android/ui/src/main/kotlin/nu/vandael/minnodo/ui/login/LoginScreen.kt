package nu.vandael.minnodo.ui.login

import android.content.ActivityNotFoundException
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import nu.vandael.minnodo.data.AccountState
import nu.vandael.minnodo.data.LocalNetwork
import nu.vandael.minnodo.data.Minnodo
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.openAppSettings
import nu.vandael.minnodo.ui.theme.MinnodoTheme

/**
 * The login screen: the server address, then the browser (docs/android.md#logging-in).
 *
 * @param revoked the account whose app password the server revoked, if that is why
 */
@Composable
internal fun LoginScreen(
    minnodo: Minnodo,
    revoked: AccountState.NeedsLogin?,
) {
    val model = viewModel { LoginViewModel(minnodo) }
    val context = LocalContext.current
    val state = model.state
    if (state is LoginState.Waiting && !state.opened) {
        LaunchedEffect(state.url) {
            if (openBrowser(context, state.url)) model.opened() else model.noBrowser()
        }
    }
    val localNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), model::answeredForLocalNetwork)
    LoginContent(
        state = state,
        revoked = revoked,
        onLogIn = model::logIn,
        onAllowLocalNetwork = {
            model.askedForLocalNetwork()
            localNetwork.launch(LocalNetwork.PERMISSION)
        },
        onOpenAgain = { if (state is LoginState.Waiting && !openBrowser(context, state.url)) model.noBrowser() },
        onCancel = model::cancel,
        onOpenSettings = { openAppSettings(context) },
    )
}

@Composable
private fun LoginContent(
    state: LoginState,
    revoked: AccountState.NeedsLogin?,
    onLogIn: (String) -> Unit,
    onAllowLocalNetwork: () -> Unit,
    onOpenAgain: () -> Unit,
    onCancel: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var address by rememberSaveable { mutableStateOf(revoked?.account?.server.orEmpty()) }
    Scaffold { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.minnodo_app_name), style = MaterialTheme.typography.headlineMedium)
                if (revoked != null) {
                    Text(stringResource(R.string.minnodo_login_revoked), textAlign = TextAlign.Center)
                    if (revoked.unsent > 0) {
                        Text(pluralStringResource(R.plurals.minnodo_login_unsent, revoked.unsent, revoked.unsent), textAlign = TextAlign.Center)
                    }
                }
                when (state) {
                    is LoginState.Idle -> {
                        Text(stringResource(R.string.minnodo_login_title), style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.minnodo_login_server)) },
                            placeholder = { Text(stringResource(R.string.minnodo_login_server_example)) },
                            singleLine = true,
                            isError = state.error != null,
                            supportingText = state.error?.let { { Text(stringResource(it.message())) } },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                            keyboardActions = KeyboardActions(onGo = { onLogIn(address) }),
                        )
                        Button(onClick = { onLogIn(address) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.minnodo_login_button))
                        }
                        // Android asks twice at most; after that, only the settings can allow it.
                        if (state.error == LoginError.LOCAL_NETWORK) {
                            TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.minnodo_open_settings)) }
                        }
                    }

                    LoginState.Busy -> Checking()

                    // First why the app needs nearby devices, then Android's question.
                    is LoginState.LocalNetwork ->
                        if (state.asked) {
                            Checking()
                        } else {
                            Text(
                                stringResource(R.string.minnodo_login_local_network_why, stringResource(R.string.minnodo_app_name)),
                                textAlign = TextAlign.Center,
                            )
                            Button(onClick = onAllowLocalNetwork, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.minnodo_continue)) }
                            TextButton(onClick = onCancel) { Text(stringResource(R.string.minnodo_cancel)) }
                        }

                    is LoginState.Waiting -> {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.minnodo_login_waiting), textAlign = TextAlign.Center)
                        OutlinedButton(onClick = onOpenAgain) { Text(stringResource(R.string.minnodo_login_open_again)) }
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.minnodo_cancel)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Checking() {
    CircularProgressIndicator()
    Text(stringResource(R.string.minnodo_login_checking))
}

private fun LoginError.message() = when (this) {
    LoginError.ADDRESS -> R.string.minnodo_login_error_address
    LoginError.UNREACHABLE -> R.string.minnodo_login_error_unreachable
    LoginError.NOT_NEXTCLOUD -> R.string.minnodo_login_error_not_nextcloud
    LoginError.NO_MINNODO -> R.string.minnodo_login_error_no_minnodo
    LoginError.EXPIRED -> R.string.minnodo_login_error_expired
    LoginError.NO_BROWSER -> R.string.minnodo_login_error_no_browser
    LoginError.FAILED -> R.string.minnodo_login_error_failed
    LoginError.LOCAL_NETWORK -> R.string.minnodo_login_error_local_network
}

/** Opens the login page in a Custom Tab; false when there is no browser. */
private fun openBrowser(
    context: Context,
    url: String,
): Boolean = try {
    CustomTabsIntent.Builder().build().launchUrl(context, url.toUri())
    true
} catch (_: ActivityNotFoundException) {
    false
}

@Preview
@Composable
private fun LoginPreview() {
    MinnodoTheme {
        LoginContent(LoginState.Idle(LoginError.UNREACHABLE), revoked = null, onLogIn = {}, onAllowLocalNetwork = {}, onOpenAgain = {}, onCancel = {}, onOpenSettings = {})
    }
}
