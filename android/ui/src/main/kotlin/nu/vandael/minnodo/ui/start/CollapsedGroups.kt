package nu.vandael.minnodo.ui.start

import android.content.Context
import androidx.core.content.edit

/**
 * The groups the user folded shut in the start screen; kept on this device only
 * (docs/data-model.md#list-group-minnodo_list_groups-personal). Groups have UUIDs, so one set
 * serves every account.
 */
internal object CollapsedGroups {
    private const val FILE = "minnodo_ui"
    private const val KEY = "collapsed_groups"

    fun read(context: Context): Set<String> = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getStringSet(KEY, null)?.toSet().orEmpty()

    fun write(
        context: Context,
        groupIds: Set<String>,
    ) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putStringSet(KEY, groupIds) }
    }
}
