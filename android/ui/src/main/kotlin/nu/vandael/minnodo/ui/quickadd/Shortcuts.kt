package nu.vandael.minnodo.ui.quickadd

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import nu.vandael.minnodo.model.SmartLists.SmartList
import nu.vandael.minnodo.ui.Destination
import nu.vandael.minnodo.ui.R

/**
 * The shortcuts on the app's icon (docs/android.md#widget-sharing-and-shortcuts): *Add a task*,
 * which opens the sheet to add one, and *My Day*. They are made when the app opens, not declared in
 * the manifest, because a shortcut declared there must name the application ID.
 */
internal object Shortcuts {
    fun publish(context: Context) {
        val add =
            ShortcutInfoCompat
                .Builder(context, ADD_TASK)
                .setShortLabel(context.getString(R.string.minnodo_add_task))
                .setIcon(IconCompat.createWithResource(context, R.drawable.minnodo_shortcut_add))
                .setIntent(Intent(context, QuickAddActivity::class.java).setAction(Intent.ACTION_VIEW))
                .build()
        val myDay =
            ShortcutInfoCompat
                .Builder(context, MY_DAY)
                .setShortLabel(context.getString(R.string.minnodo_my_day))
                .setIcon(IconCompat.createWithResource(context, R.drawable.minnodo_shortcut_my_day))
                .setIntent(Destination.OfSmartList(SmartList.MY_DAY).intent(context))
                .build()
        ShortcutManagerCompat.setDynamicShortcuts(context, listOf(add, myDay))
    }

    private const val ADD_TASK = "add-task"
    private const val MY_DAY = "my-day"
}
