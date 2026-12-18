package nu.vandael.minnodo.model

/**
 * The rules for categories (docs/spec.md#categories): a task holds category names, and each user
 * sees a name in the colour of their own category with that name. The cases, shared with the web
 * client, are in testdata/categories.json.
 */
object Categories {
    /** The most categories a task has (docs/data-model.md#limits). */
    const val PER_TASK = 25

    /** The longest name of a category, in characters (code points). */
    const val NAME_LENGTH = 100

    /** The colour of a name the user has no category for. */
    const val NO_CATEGORY_COLOR = "gray"

    /** Whether two names are the same category: names are compared ignoring case, as the server does. */
    fun sameName(
        a: String,
        b: String,
    ): Boolean = a.lowercase() == b.lowercase()

    /** The length of a name as the limit counts it, in code points. */
    fun nameLength(name: String): Int = name.codePointCount(0, name.length)

    /** The user's category with this name, if there is one. */
    fun find(
        categories: Iterable<Category>,
        name: String,
    ): Category? = categories.firstOrNull { sameName(it.name, name) }

    /**
     * The colour a name shows in: that of the user's category with the name, or gray when there is
     * none, or when its colour is not in the palette.
     */
    fun colorOf(
        categories: Iterable<Category>,
        name: String,
    ): String = find(categories, name)?.color?.takeIf(::isColor) ?: NO_CATEGORY_COLOR

    /** A task's names after giving it a category or taking it away. A task has each name once, and at most [PER_TASK]. */
    fun withCategory(
        names: List<String>,
        name: String,
        on: Boolean,
    ): List<String> = when {
        !on -> names.filterNot { sameName(it, name) }
        names.any { sameName(it, name) } || names.size >= PER_TASK -> names
        else -> names + name
    }

    /**
     * A task's names after the user renamed one of their categories. The new name takes the old
     * one's place; a name the task already has is not added twice.
     */
    fun renamed(
        names: List<String>,
        from: String,
        to: String,
    ): List<String> {
        val result = mutableListOf<String>()
        for (name in names) {
            val next = if (sameName(name, from)) to else name
            if (result.none { sameName(it, next) }) result += next
        }
        return result
    }

    /**
     * The colour a new category gets: the first colour of the palette not in use, or else the
     * palette again from the start, by the number of categories.
     */
    fun nextColor(used: List<String>): String = Themes.COLORS.firstOrNull { it !in used } ?: Themes.COLORS[used.size % Themes.COLORS.size]

    /** Whether a colour is in the palette. */
    fun isColor(color: String): Boolean = color in Themes.COLORS
}
