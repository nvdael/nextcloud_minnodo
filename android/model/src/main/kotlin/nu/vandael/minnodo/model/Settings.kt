package nu.vandael.minnodo.model

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** A sort choice of a list or a smart list (docs/spec.md#showing-a-list). */
enum class SortBy(
    /** As the API writes it. */
    val value: String,
) {
    /** The user's own order. */
    MANUAL("manual"),
    IMPORTANCE("importance"),
    DUE_DATE("dueDate"),
    MY_DAY("myDay"),
    TITLE("title"),
    CREATED_AT("createdAt"),
    ;

    companion object {
        fun of(value: String?): SortBy? = entries.firstOrNull { it.value == value }
    }
}

/**
 * The user's settings (docs/spec.md#your-settings): the values they set, the defaults for the
 * others. The defaults, and the sort orders each smart list offers, are shared with the server and
 * the web client in testdata/settings.json.
 */
data class Settings(
    val confirmDelete: Boolean = true,
    val addToTop: Boolean = false,
    val starredToTop: Boolean = true,
    val completionSound: Boolean = true,
    val dueTodayInMyDay: Boolean = false,
    val showImportant: Boolean = true,
    val showPlanned: Boolean = true,
    val showAssignedToMe: Boolean = true,
    val showAll: Boolean = false,
    val showCompleted: Boolean = false,
    val autoHideEmptySmartLists: Boolean = false,
    val remindersEnabled: Boolean = true,
    val sharedListActivity: Boolean = true,
    val nextcloudNotifications: Boolean = true,
    val rightClickMenus: Boolean = true,
    val myDaySortBy: SortBy = SortBy.MANUAL,
    val myDaySortReversed: Boolean = false,
    val importantSortBy: SortBy = SortBy.MANUAL,
    val importantSortReversed: Boolean = false,
    val assignedToMeSortBy: SortBy = SortBy.MANUAL,
    val assignedToMeSortReversed: Boolean = false,
    val allSortBy: SortBy = SortBy.MANUAL,
    val allSortReversed: Boolean = false,
) {
    /** Every setting by its key, as the API writes the values. */
    fun values(): Map<String, JsonPrimitive> = linkedMapOf(
        "confirmDelete" to JsonPrimitive(confirmDelete),
        "addToTop" to JsonPrimitive(addToTop),
        "starredToTop" to JsonPrimitive(starredToTop),
        "completionSound" to JsonPrimitive(completionSound),
        "dueTodayInMyDay" to JsonPrimitive(dueTodayInMyDay),
        "showImportant" to JsonPrimitive(showImportant),
        "showPlanned" to JsonPrimitive(showPlanned),
        "showAssignedToMe" to JsonPrimitive(showAssignedToMe),
        "showAll" to JsonPrimitive(showAll),
        "showCompleted" to JsonPrimitive(showCompleted),
        "autoHideEmptySmartLists" to JsonPrimitive(autoHideEmptySmartLists),
        "remindersEnabled" to JsonPrimitive(remindersEnabled),
        "sharedListActivity" to JsonPrimitive(sharedListActivity),
        "nextcloudNotifications" to JsonPrimitive(nextcloudNotifications),
        "rightClickMenus" to JsonPrimitive(rightClickMenus),
        "myDaySortBy" to JsonPrimitive(myDaySortBy.value),
        "myDaySortReversed" to JsonPrimitive(myDaySortReversed),
        "importantSortBy" to JsonPrimitive(importantSortBy.value),
        "importantSortReversed" to JsonPrimitive(importantSortReversed),
        "assignedToMeSortBy" to JsonPrimitive(assignedToMeSortBy.value),
        "assignedToMeSortReversed" to JsonPrimitive(assignedToMeSortReversed),
        "allSortBy" to JsonPrimitive(allSortBy.value),
        "allSortReversed" to JsonPrimitive(allSortReversed),
    )

    companion object {
        /** The sort orders each smart list offers: not the one it is made of, such as importance in Important. */
        val SORT_ORDERS: Map<String, List<SortBy>> =
            mapOf(
                "myDaySortBy" to listOf(SortBy.MANUAL, SortBy.IMPORTANCE, SortBy.DUE_DATE, SortBy.TITLE, SortBy.CREATED_AT),
                "importantSortBy" to listOf(SortBy.MANUAL, SortBy.DUE_DATE, SortBy.MY_DAY, SortBy.TITLE, SortBy.CREATED_AT),
                "assignedToMeSortBy" to listOf(SortBy.MANUAL, SortBy.IMPORTANCE, SortBy.DUE_DATE, SortBy.MY_DAY, SortBy.TITLE, SortBy.CREATED_AT),
                "allSortBy" to listOf(SortBy.MANUAL, SortBy.IMPORTANCE, SortBy.DUE_DATE, SortBy.MY_DAY, SortBy.TITLE, SortBy.CREATED_AT),
            )

        /**
         * The settings from the user's rows, by key. A value of the wrong kind, or a sort order the
         * smart list does not offer, counts as not set.
         */
        fun of(rows: Map<String, Setting>): Settings {
            val defaults = Settings()
            fun flag(
                key: String,
                default: Boolean,
            ): Boolean = (rows[key]?.value as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: default

            fun sort(
                key: String,
                default: SortBy,
            ): SortBy = (rows[key]?.value as? JsonPrimitive)
                ?.takeIf { it.isString }
                ?.let { SortBy.of(it.content) }
                ?.takeIf { it in SORT_ORDERS.getValue(key) }
                ?: default
            return Settings(
                confirmDelete = flag("confirmDelete", defaults.confirmDelete),
                addToTop = flag("addToTop", defaults.addToTop),
                starredToTop = flag("starredToTop", defaults.starredToTop),
                completionSound = flag("completionSound", defaults.completionSound),
                dueTodayInMyDay = flag("dueTodayInMyDay", defaults.dueTodayInMyDay),
                showImportant = flag("showImportant", defaults.showImportant),
                showPlanned = flag("showPlanned", defaults.showPlanned),
                showAssignedToMe = flag("showAssignedToMe", defaults.showAssignedToMe),
                showAll = flag("showAll", defaults.showAll),
                showCompleted = flag("showCompleted", defaults.showCompleted),
                autoHideEmptySmartLists = flag("autoHideEmptySmartLists", defaults.autoHideEmptySmartLists),
                remindersEnabled = flag("remindersEnabled", defaults.remindersEnabled),
                sharedListActivity = flag("sharedListActivity", defaults.sharedListActivity),
                nextcloudNotifications = flag("nextcloudNotifications", defaults.nextcloudNotifications),
                rightClickMenus = flag("rightClickMenus", defaults.rightClickMenus),
                myDaySortBy = sort("myDaySortBy", defaults.myDaySortBy),
                myDaySortReversed = flag("myDaySortReversed", defaults.myDaySortReversed),
                importantSortBy = sort("importantSortBy", defaults.importantSortBy),
                importantSortReversed = flag("importantSortReversed", defaults.importantSortReversed),
                assignedToMeSortBy = sort("assignedToMeSortBy", defaults.assignedToMeSortBy),
                assignedToMeSortReversed = flag("assignedToMeSortReversed", defaults.assignedToMeSortReversed),
                allSortBy = sort("allSortBy", defaults.allSortBy),
                allSortReversed = flag("allSortReversed", defaults.allSortReversed),
            )
        }
    }
}
