package nu.vandael.minnodo.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.setSetting
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Settings
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.background.ExactAlarmsRow
import nu.vandael.minnodo.ui.lists.ConfirmDialog
import nu.vandael.minnodo.ui.tasks.TaskActions

/** A setting that is on or off: its key, as the API names it, and how the screen shows it. */
private class Toggle(
    val key: String,
    @param:StringRes val label: Int,
    @param:StringRes val text: Int? = null,
    val value: (Settings) -> Boolean,
)

private val GENERAL =
    listOf(
        Toggle("confirmDelete", R.string.minnodo_setting_confirm_delete) { it.confirmDelete },
        Toggle("addToTop", R.string.minnodo_setting_add_to_top) { it.addToTop },
        Toggle("starredToTop", R.string.minnodo_setting_starred_to_top) { it.starredToTop },
        Toggle("completionSound", R.string.minnodo_setting_completion_sound) { it.completionSound },
        Toggle("dueTodayInMyDay", R.string.minnodo_setting_due_today_in_my_day) { it.dueTodayInMyDay },
    )

private val SMART_LISTS =
    listOf(
        Toggle("showImportant", R.string.minnodo_important) { it.showImportant },
        Toggle("showPlanned", R.string.minnodo_planned) { it.showPlanned },
        Toggle("showAssignedToMe", R.string.minnodo_assigned) { it.showAssignedToMe },
        Toggle("showAll", R.string.minnodo_all) { it.showAll },
        Toggle("showCompleted", R.string.minnodo_completed) { it.showCompleted },
        Toggle("autoHideEmptySmartLists", R.string.minnodo_setting_auto_hide) { it.autoHideEmptySmartLists },
    )

private val NOTIFICATIONS =
    listOf(
        Toggle("remindersEnabled", R.string.minnodo_setting_reminders, R.string.minnodo_setting_reminders_text) { it.remindersEnabled },
        Toggle("sharedListActivity", R.string.minnodo_setting_activity, R.string.minnodo_setting_activity_text) { it.sharedListActivity },
        Toggle(
            "nextcloudNotifications",
            R.string.minnodo_setting_nextcloud_notifications,
            R.string.minnodo_setting_nextcloud_notifications_text,
        ) { it.nextcloudNotifications },
    )

/**
 * The settings (docs/spec.md#your-settings): the account and logging out, the user's settings,
 * which are the same on every device, their categories, and the app's version and the licences of
 * the libraries it uses. Settings that only the web client has, such as right-click menus, are
 * left out.
 *
 * @param onLicenses opens the licences; null when the app has no list of its libraries
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
    session: Session,
    overview: Overview,
    actions: TaskActions,
    onBack: () -> Unit,
    onLicenses: (() -> Unit)?,
    onLogOut: () -> Unit,
) {
    var loggingOut by remember { mutableStateOf(false) }
    val status by session.status.collectAsStateWithLifecycle()
    val settings = overview.settings
    val onChange = { key: String, value: Boolean -> actions.change { setSetting(key, value) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.minnodo_settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.minnodo_ic_back), contentDescription = stringResource(R.string.minnodo_back))
                    }
                },
            )
        },
    ) { padding ->
        // Between the bars, so that a category being renamed is scrolled above the keyboard.
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            item(key = "account") {
                Column {
                    Section(R.string.minnodo_account)
                    ListItem(
                        headlineContent = { Text(session.account.displayName) },
                        supportingContent = { Text(session.account.server.substringAfter("://")) },
                    )
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.minnodo_log_out)) },
                        leadingContent = { Icon(painterResource(R.drawable.minnodo_ic_log_out), contentDescription = null) },
                        modifier = Modifier.clickable { loggingOut = true },
                    )
                }
            }
            item(key = "general") { Toggles(R.string.minnodo_general, GENERAL, settings, onChange) }
            item(key = "smartLists") { Toggles(R.string.minnodo_smart_lists, SMART_LISTS, settings, onChange) }
            item(key = "notifications") {
                Column {
                    Toggles(R.string.minnodo_notifications, NOTIFICATIONS, settings, onChange)
                    ExactAlarmsRow()
                }
            }
            item(key = "categories") {
                Column {
                    Section(R.string.minnodo_categories)
                    if (overview.categories.isEmpty()) {
                        Text(
                            stringResource(R.string.minnodo_no_categories),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            items(overview.categories, key = { it.id }) { category -> CategoryRow(category, overview, actions) }
            item(key = "newCategory") { NewCategory(overview, actions) }
            item(key = "about") { About(onLicenses) }
        }
    }

    if (loggingOut) {
        // Logging out loses the changes not sent yet.
        val unsent = status.unsent
        val lost = if (unsent > 0) pluralStringResource(R.plurals.minnodo_log_out_unsent, unsent, unsent) else null
        ConfirmDialog(
            title = stringResource(R.string.minnodo_log_out_question),
            message = listOfNotNull(stringResource(R.string.minnodo_log_out_message), lost).joinToString(" "),
            confirm = stringResource(R.string.minnodo_log_out),
            onConfirm = {
                loggingOut = false
                onLogOut()
            },
            onDismiss = { loggingOut = false },
        )
    }
}

/** The name of a part of the settings. */
@Composable
internal fun Section(
    @StringRes title: Int,
) {
    Text(
        stringResource(title),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** A part of the settings with settings that are on or off. */
@Composable
private fun Toggles(
    @StringRes title: Int,
    toggles: List<Toggle>,
    settings: Settings,
    onChange: (String, Boolean) -> Unit,
) {
    Column {
        Section(title)
        for (toggle in toggles) {
            val checked = toggle.value(settings)
            ListItem(
                headlineContent = { Text(stringResource(toggle.label)) },
                supportingContent = toggle.text?.let { text -> { Text(stringResource(text)) } },
                trailingContent = { Switch(checked = checked, onCheckedChange = null) },
                modifier = Modifier.toggleable(value = checked, role = Role.Switch) { onChange(toggle.key, it) },
            )
        }
    }
}

/** The app's name and version, and the licences of its libraries. */
@Composable
private fun About(onLicenses: (() -> Unit)?) {
    val context = LocalContext.current
    val name = remember(context) { context.applicationInfo.loadLabel(context.packageManager).toString() }
    val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    Column {
        Section(R.string.minnodo_about)
        ListItem(
            headlineContent = { Text(name) },
            supportingContent = if (version.isNotEmpty()) ({ Text(stringResource(R.string.minnodo_version, version)) }) else null,
            leadingContent = { Icon(painterResource(R.drawable.minnodo_ic_info), contentDescription = null) },
        )
        if (onLicenses != null) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.minnodo_licenses)) },
                leadingContent = { Icon(painterResource(R.drawable.minnodo_ic_list), contentDescription = null) },
                modifier = Modifier.clickable(onClick = onLicenses),
            )
        }
    }
}
