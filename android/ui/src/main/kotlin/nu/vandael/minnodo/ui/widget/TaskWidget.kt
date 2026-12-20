package nu.vandael.minnodo.ui.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.components.Scaffold
import androidx.glance.appwidget.components.TitleBar
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.material3.ColorProviders
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import nu.vandael.minnodo.data.AccountState
import nu.vandael.minnodo.data.Minnodo
import nu.vandael.minnodo.data.setCompleted
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.SmartLists.PlannedFilter
import nu.vandael.minnodo.model.SmartLists.SmartList
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.ui.Destination
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.background.Background
import nu.vandael.minnodo.ui.background.SyncWorker
import nu.vandael.minnodo.ui.common.emptyRes
import nu.vandael.minnodo.ui.common.iconRes
import nu.vandael.minnodo.ui.common.listName
import nu.vandael.minnodo.ui.common.nameRes
import nu.vandael.minnodo.ui.start.Place
import nu.vandael.minnodo.ui.theme.colorSchemeOf

/**
 * The widget on the home screen (docs/android.md#widget-sharing-and-shortcuts): the open tasks of
 * one list or smart list, chosen when it is placed, My Day if none. A checkbox completes a task,
 * tapping a task opens it, the "+" opens the list ready to add one. It reads the local database,
 * and follows every change while it shows; [refresh] updates it after a change or sync while it
 * does not.
 */
class TaskWidget : GlanceAppWidget() {
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        Background.start(context)
        val minnodo = Minnodo.get(context)
        provideContent {
            val state by minnodo.state.collectAsState()
            val themeColor by minnodo.themeColor.collectAsState()
            val place = placeOf(currentState(PLACE))
            GlanceTheme(colors = themeColor?.let { remember(it) { colorsOf(it) } } ?: GlanceTheme.colors) {
                when (val session = (state as? AccountState.LoggedIn)?.session) {
                    null -> Message(context, context.getString(R.string.minnodo_widget_log_in), Destination.OfSmartList(SmartList.MY_DAY))

                    else -> {
                        val overview by session.overview.collectAsState()
                        val status by session.status.collectAsState()
                        if (status.loaded) Content(context, overview, place)
                    }
                }
            }
        }
    }

    companion object {
        /** The list or smart list a widget shows, as [keyOf] writes it. */
        internal val PLACE: Preferences.Key<String> = stringPreferencesKey("place")

        /** Updates every widget, as after a change or sync. */
        internal suspend fun refresh(context: Context) {
            TaskWidget().updateAll(context)
        }
    }
}

/** The widget's colours, light and dark, made from the user's colour in Nextcloud as the app's are. */
private fun colorsOf(themeColor: Int) = ColorProviders(light = colorSchemeOf(themeColor, dark = false), dark = colorSchemeOf(themeColor, dark = true))

/** Places the widget on the home screen. */
class TaskWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TaskWidget()
}

/** Completes a task from its checkbox in the widget, and sends it as soon as there is a network. */
class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val taskId = parameters[TASK_ID] ?: return
        val session = Background.session(context) ?: return
        session.setCompleted(taskId, true)
        SyncWorker.sendSoon(context)
    }
}

private val TASK_ID = ActionParameters.Key<String>("taskId")

/** How a widget's state keeps its list or smart list. */
internal fun keyOf(place: Place): String = when (place) {
    is Place.OfList -> "list:${place.listId}"
    is Place.OfSmartList -> "smart:${place.smartList.name}"
}

/** The list or smart list of a key of [keyOf]: My Day without one. */
internal fun placeOf(key: String?): Place {
    val smartList = key?.removePrefix("smart:")?.takeIf { it != key }
    val listId = key?.removePrefix("list:")?.takeIf { it != key && it.isNotEmpty() }
    return when {
        listId != null -> Place.OfList(listId)
        else -> Place.OfSmartList(SmartList.entries.firstOrNull { it.name == smartList }?.takeIf { it != SmartList.COMPLETED } ?: SmartList.MY_DAY)
    }
}

/** The open tasks a widget shows, in the order of their screen; null for a list that is gone. */
internal fun tasksOf(
    overview: Overview,
    place: Place,
): List<Task>? = when (place) {
    is Place.OfList -> overview.list(place.listId)?.let { overview.openTasksOf(it.id) }

    is Place.OfSmartList ->
        when (place.smartList) {
            SmartList.MY_DAY -> overview.myDay.open
            SmartList.IMPORTANT -> overview.important
            SmartList.PLANNED -> overview.planned(PlannedFilter.ALL).flatMap { it.tasks }
            SmartList.ASSIGNED -> overview.assignedToMe
            SmartList.ALL -> overview.all.flatMap { it.tasks }
            SmartList.COMPLETED -> emptyList()
        }
}

@Composable
private fun Content(
    context: Context,
    overview: Overview,
    chosen: Place,
) {
    // A list that is gone, or was left, makes way for My Day.
    val tasks = tasksOf(overview, chosen)
    val place = if (tasks == null) Place.OfSmartList(SmartList.MY_DAY) else chosen
    val shown = tasks ?: tasksOf(overview, place).orEmpty()
    val (title, icon, destination) =
        when (place) {
            is Place.OfList -> {
                val name = listName(context, requireNotNull(overview.list(place.listId)))
                Triple(listOfNotNull(name.emoji, name.text).joinToString(" "), R.drawable.minnodo_ic_list, Destination.OfList(place.listId))
            }

            is Place.OfSmartList -> Triple(context.getString(place.smartList.nameRes()), place.smartList.iconRes(), Destination.OfSmartList(place.smartList))
        }
    val adding =
        when (destination) {
            is Destination.OfList -> destination.copy(adding = true)
            is Destination.OfSmartList -> destination.copy(adding = true)
            is Destination.OfTask -> destination
        }
    Scaffold(
        titleBar = {
            TitleBar(
                startIcon = ImageProvider(icon),
                title = title,
                modifier = GlanceModifier.clickable(actionStartActivity(destination.intent(context))),
                actions = {
                    CircleIconButton(
                        imageProvider = ImageProvider(R.drawable.minnodo_ic_add),
                        contentDescription = context.getString(R.string.minnodo_add_task),
                        onClick = actionStartActivity(adding.intent(context)),
                        backgroundColor = null,
                    )
                },
            )
        },
    ) {
        if (shown.isEmpty()) {
            val empty = (place as? Place.OfSmartList)?.smartList?.emptyRes()?.first ?: R.string.minnodo_empty_list
            Box(modifier = GlanceModifier.fillMaxSize().clickable(actionStartActivity(adding.intent(context))), contentAlignment = Alignment.Center) {
                Text(
                    context.getString(empty),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, textAlign = TextAlign.Center),
                )
            }
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(shown, itemId = { it.id.hashCode().toLong() }) { task ->
                    TaskRow(context, overview, task, showList = place is Place.OfSmartList)
                }
            }
        }
    }
}

@Composable
private fun TaskRow(
    context: Context,
    overview: Overview,
    task: Task,
    showList: Boolean,
) {
    Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        CheckBox(
            checked = false,
            onCheckedChange = actionRunCallback<CompleteTaskAction>(actionParametersOf(TASK_ID to task.id)),
            modifier = GlanceModifier.semantics { contentDescription = context.getString(R.string.minnodo_mark_completed) },
        )
        Column(
            modifier = GlanceModifier.defaultWeight().padding(vertical = 6.dp).clickable(actionStartActivity(Destination.OfTask(task.id).intent(context))),
        ) {
            Text(task.title, maxLines = 2, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 15.sp))
            val list = if (showList) overview.list(task.listId) else null
            if (list != null) {
                val name = listName(context, list)
                Text(
                    listOfNotNull(name.emoji, name.text).joinToString(" "),
                    maxLines = 1,
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                )
            }
        }
        if (task.important) {
            Image(
                ImageProvider(R.drawable.minnodo_ic_star),
                contentDescription = context.getString(R.string.minnodo_important),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                modifier = GlanceModifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun Message(
    context: Context,
    text: String,
    destination: Destination,
) {
    Scaffold {
        Box(modifier = GlanceModifier.fillMaxSize().clickable(actionStartActivity(destination.intent(context))), contentAlignment = Alignment.Center) {
            Text(text, style = TextStyle(color = GlanceTheme.colors.onSurface, textAlign = TextAlign.Center))
        }
    }
}
