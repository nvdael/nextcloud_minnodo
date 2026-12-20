package nu.vandael.minnodo.ui.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import nu.vandael.minnodo.data.AccountState
import nu.vandael.minnodo.data.Minnodo
import nu.vandael.minnodo.model.SmartLists
import nu.vandael.minnodo.model.SmartLists.SmartList
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.iconRes
import nu.vandael.minnodo.ui.common.listName
import nu.vandael.minnodo.ui.common.nameRes
import nu.vandael.minnodo.ui.start.Place
import nu.vandael.minnodo.ui.theme.MinnodoTheme

/**
 * Chooses what a widget shows when it is placed, and again from the widget's settings: the smart
 * lists the user shows, then the lists in their order. Without an account only the smart lists.
 */
class TaskWidgetSetup : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        // Leaving without a choice does not place the widget.
        setResult(RESULT_CANCELED, result)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val glanceId = GlanceAppWidgetManager(this).getGlanceIdBy(widgetId)
        val minnodo = Minnodo.get(this)
        setContent {
            MinnodoTheme(minnodo) {
                val state by minnodo.state.collectAsStateWithLifecycle()
                val scope = rememberCoroutineScope()
                WidgetSetup(state, glanceId) { place ->
                    scope.launch {
                        updateAppWidgetState(this@TaskWidgetSetup, glanceId) { it[TaskWidget.PLACE] = keyOf(place) }
                        TaskWidget().update(this@TaskWidgetSetup, glanceId)
                        setResult(RESULT_OK, result)
                        finish()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WidgetSetup(
    state: AccountState,
    glanceId: GlanceId,
    onChoose: (Place) -> Unit,
) {
    val session = (state as? AccountState.LoggedIn)?.session
    val overview = session?.overview?.collectAsStateWithLifecycle()?.value
    var chosen by remember { mutableStateOf<Place?>(null) }
    val context = LocalContext.current
    LaunchedEffect(glanceId) {
        chosen = placeOf(getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId)[TaskWidget.PLACE])
    }
    val smartLists =
        if (overview == null) {
            listOf(SmartList.MY_DAY)
        } else {
            SmartLists.shown(overview.settings, { false }, null)
        }.filter { it != SmartList.COMPLETED }
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.minnodo_widget_choose)) }) }) { padding ->
        LazyColumn(contentPadding = padding) {
            items(smartLists, key = { it.name }) { smartList ->
                PlaceRow(
                    title = stringResource(smartList.nameRes()),
                    icon = smartList.iconRes(),
                    selected = chosen == Place.OfSmartList(smartList),
                    onClick = { onChoose(Place.OfSmartList(smartList)) },
                )
            }
            val lists = overview?.lists.orEmpty()
            if (lists.isNotEmpty()) item(key = "divider") { HorizontalDivider() }
            items(lists, key = { it.id }) { list ->
                val name = listName(list)
                PlaceRow(
                    title = name.text,
                    emoji = name.emoji,
                    icon = R.drawable.minnodo_ic_list,
                    selected = chosen == Place.OfList(list.id),
                    onClick = { onChoose(Place.OfList(list.id)) },
                )
            }
            if (session == null) item(key = "log-in") { ListItem(headlineContent = { Text(stringResource(R.string.minnodo_widget_log_in)) }) }
        }
    }
}

@Composable
private fun PlaceRow(
    title: String,
    icon: Int,
    selected: Boolean,
    onClick: () -> Unit,
    emoji: String? = null,
) {
    ListItem(
        headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = {
            // An emoji takes the place of the icon, as wide as an icon.
            Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                if (emoji != null) Text(emoji) else Icon(painterResource(icon), contentDescription = null)
            }
        },
        trailingContent = { RadioButton(selected = selected, onClick = null) },
        modifier = Modifier.selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
    )
}
