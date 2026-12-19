package nu.vandael.minnodo.ui.background

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import nu.vandael.minnodo.ui.R

/**
 * Asks, once, for what reminders and activity need (docs/android.md#notifications): permission to
 * post notifications, from Android 13 on, when the user has a reminder to come or opens a shared
 * list; then, for a reminder, permission for exact alarms, which Android 14 and later leave to the
 * user and which the app explains before it opens Android's page for it.
 *
 * @param wanted whether the user has a reminder to come or a shared list open
 * @param hasReminder whether the user has a reminder to come
 */
@Composable
internal fun AskForReminders(
    wanted: Boolean,
    hasReminder: Boolean,
) {
    val context = LocalContext.current
    val asked = remember(context) { context.getSharedPreferences(ASKED, Context.MODE_PRIVATE) }
    var explaining by remember { mutableStateOf(false) }

    fun askForExactAlarms() {
        if (hasReminder && !Alarms.exact(context) && !asked.getBoolean(EXACT_ALARMS, false)) {
            asked.edit { putBoolean(EXACT_ALARMS, true) }
            explaining = true
        }
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { askForExactAlarms() }
    LaunchedEffect(wanted, hasReminder) {
        if (!wanted) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifications.allowed(context) && !asked.getBoolean(NOTIFICATIONS, false)) {
            asked.edit { putBoolean(NOTIFICATIONS, true) }
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            askForExactAlarms()
        }
    }
    if (explaining) {
        AlertDialog(
            onDismissRequest = { explaining = false },
            title = { Text(stringResource(R.string.minnodo_exact_alarms)) },
            text = { Text(stringResource(R.string.minnodo_exact_alarms_question, stringResource(R.string.minnodo_app_name))) },
            confirmButton = {
                TextButton(
                    onClick = {
                        explaining = false
                        Alarms.openExactSettings(context)
                    },
                ) { Text(stringResource(R.string.minnodo_allow)) }
            },
            dismissButton = { TextButton(onClick = { explaining = false }) { Text(stringResource(R.string.minnodo_not_now)) } },
        )
    }
}

/**
 * The setting Reminders on time: whether the app may ring reminders at their exact time, which
 * opens Android's page to allow or forbid it.
 */
@Composable
internal fun ExactAlarmsRow() {
    val context = LocalContext.current
    var exact by remember { mutableStateOf(Alarms.exact(context)) }
    // The user comes back from Android's page.
    LifecycleResumeEffect(Unit) {
        exact = Alarms.exact(context)
        onPauseOrDispose {}
    }
    ListItem(
        headlineContent = { Text(stringResource(R.string.minnodo_exact_alarms)) },
        supportingContent = { Text(stringResource(if (exact) R.string.minnodo_exact_alarms_allowed else R.string.minnodo_exact_alarms_denied)) },
        modifier = Modifier.clickable { Alarms.openExactSettings(context) },
    )
}

private const val ASKED = "minnodo_asked"
private const val NOTIFICATIONS = "notifications"
private const val EXACT_ALARMS = "exactAlarms"
