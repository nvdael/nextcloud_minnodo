package nu.vandael.minnodo.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Repeating tasks: the next due date, and the next task that completing one creates. See
 * docs/spec.md#repeating-tasks and docs/sync.md#repeating-tasks; the cases, shared with the server
 * and the web client, are in testdata/repeat.json.
 */
object Repeats {
    /** The days of the week, from Monday, as repeat rules name them. */
    val WEEKDAYS = listOf("mo", "tu", "we", "th", "fr", "sa", "su")

    /** The highest interval of a repeat rule. */
    const val INTERVAL_MAX = 999

    /** The namespace of derived IDs (docs/data-model.md#identifiers). */
    private const val NAMESPACE = "79e4825a-290e-491e-b125-5d3824de561b"

    /** The day a week starts on, as repeat rules name it, from Nextcloud's first day of the week (0 for Sunday). */
    fun weekStartOf(firstDay: Int): String = WEEKDAYS.getOrNull((firstDay + 6) % 7) ?: "mo"

    /**
     * The due date of the next task: the first date after the current due date that fits the rule.
     *
     * - Weekly with days: the next of those days in the same week, else in the week *interval*
     *   weeks after it. Weeks start on the rule's weekStart, Monday when it has none. Without
     *   days: the due date's own weekday.
     * - Monthly keeps the day of the month, or takes the last day of a shorter month; yearly on
     *   29 February takes 28 February in other years.
     */
    fun nextDueDate(
        rule: Repeat,
        dueDate: String,
    ): String {
        val start = LocalDate.parse(dueDate)
        val interval = rule.interval.coerceAtLeast(1).toLong()
        return when (rule.frequency) {
            "monthly" -> start.plusMonths(interval)
            "yearly" -> start.plusYears(interval)
            "weekly" -> nextWeekly(rule, start, interval)
            else -> start.plusDays(interval)
        }.toString()
    }

    /**
     * The ID of the next task of a repeating task. Every device makes the same one, so a task
     * completed on two devices offline gets one next task.
     */
    fun nextTaskId(taskId: String): String = Uuids.v5(NAMESPACE, "$taskId/next")

    /** The ID of the copy of a step in the next task of a repeating task: the same on every device. */
    fun nextStepId(
        nextTaskId: String,
        stepId: String,
    ): String = Uuids.v5(NAMESPACE, "$nextTaskId/$stepId")

    /**
     * The fields of the next task of a repeating task: a copy in the same place, due on the next
     * date. Not copied: completion, My Day and attachments. The steps are copied apart, see
     * [nextStepId].
     *
     * @param task a task with a repeat rule
     * @param today today's date, for a task without a due date
     */
    fun nextTaskFields(
        task: Task,
        today: String,
    ): JsonObject = buildJsonObject {
        val rule = requireNotNull(task.repeat) { "The task does not repeat." }
        put("listId", task.listId)
        put("title", task.title)
        put("note", task.note)
        put("important", task.important)
        put("categories", JsonArray(task.categories.map(::JsonPrimitive)))
        put("assigneeId", task.assigneeId?.let(::JsonPrimitive) ?: JsonNull)
        put("repeat", MinnodoJson.encodeToJsonElement(Repeat.serializer(), rule))
        put("position", task.position)
        put("dueDate", nextDueDate(rule, task.dueDate ?: today))
        put("previousId", task.id)
    }

    private fun nextWeekly(
        rule: Repeat,
        start: LocalDate,
        interval: Long,
    ): LocalDate {
        // Monday is 0. A day the rule does not know is left out, so the loop always ends.
        fun weekdayOf(date: LocalDate) = date.dayOfWeek.value - 1
        val days = rule.weekdays.orEmpty().map { WEEKDAYS.indexOf(it) }.filter { it >= 0 }.toMutableSet()
        if (days.isEmpty()) days += weekdayOf(start)
        val first = WEEKDAYS.indexOf(rule.weekStart ?: "mo").coerceAtLeast(0)
        fun weekOf(date: LocalDate) = date.minusDays(((weekdayOf(date) - first + 7) % 7).toLong())
        val firstWeek = weekOf(start)
        var date = start.plusDays(1)
        while (true) {
            val weeks = ChronoUnit.DAYS.between(firstWeek, weekOf(date)) / 7
            if (weeks % interval == 0L && weekdayOf(date) in days) return date
            date = date.plusDays(1)
        }
    }
}
