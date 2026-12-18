package nu.vandael.minnodo.ui.tasks

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.model.SortBy
import nu.vandael.minnodo.ui.R

/** The sort choices of a list: all of them (docs/spec.md#showing-a-list). */
internal val LIST_SORT_ORDERS: List<SortBy> = SortBy.entries

/**
 * The button with the menu to sort a list or a smart list. The list's own order is not in the
 * menu: the bar above the sorted tasks takes the sort away. As the web client's
 * components/SortMenu.vue.
 *
 * @param orders the sort choices it offers
 */
@Composable
internal fun SortMenu(
    orders: List<SortBy>,
    sortBy: SortBy,
    onSort: (SortBy) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(painterResource(R.drawable.minnodo_ic_sort), contentDescription = stringResource(R.string.minnodo_sort))
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        for (order in orders.filter { it != SortBy.MANUAL }) {
            DropdownMenuItem(
                text = { Text(stringResource(order.nameRes())) },
                leadingIcon = { Icon(painterResource(order.iconRes()), contentDescription = null) },
                trailingIcon = if (order == sortBy) {
                    { Icon(painterResource(R.drawable.minnodo_ic_check), contentDescription = null) }
                } else {
                    null
                },
                onClick = {
                    open = false
                    onSort(order)
                },
            )
        }
    }
}

/**
 * Above a sorted list: how it is sorted, a button that reverses the order and one that takes the
 * sort away. As the web client's components/SortBar.vue.
 *
 * @param color the colour of the tasks under it
 */
@Composable
internal fun SortBar(
    sortBy: SortBy,
    onReverse: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
) {
    Surface(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = color) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(sortBy.sortedRes()),
                modifier = Modifier.weight(1f).padding(start = 16.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(onClick = onReverse) {
                Icon(painterResource(R.drawable.minnodo_ic_reverse_sort), contentDescription = stringResource(R.string.minnodo_reverse_sort))
            }
            IconButton(onClick = onClear) {
                Icon(painterResource(R.drawable.minnodo_ic_close), contentDescription = stringResource(R.string.minnodo_remove_sort))
            }
        }
    }
}

@StringRes
private fun SortBy.nameRes(): Int = when (this) {
    SortBy.MANUAL -> R.string.minnodo_sort
    SortBy.IMPORTANCE -> R.string.minnodo_sort_importance
    SortBy.DUE_DATE -> R.string.minnodo_sort_due_date
    SortBy.MY_DAY -> R.string.minnodo_sort_my_day
    SortBy.TITLE -> R.string.minnodo_sort_title
    SortBy.CREATED_AT -> R.string.minnodo_sort_created_at
}

@StringRes
private fun SortBy.sortedRes(): Int = when (this) {
    SortBy.MANUAL -> R.string.minnodo_sort
    SortBy.IMPORTANCE -> R.string.minnodo_sorted_importance
    SortBy.DUE_DATE -> R.string.minnodo_sorted_due_date
    SortBy.MY_DAY -> R.string.minnodo_sorted_my_day
    SortBy.TITLE -> R.string.minnodo_sorted_title
    SortBy.CREATED_AT -> R.string.minnodo_sorted_created_at
}

@DrawableRes
private fun SortBy.iconRes(): Int = when (this) {
    SortBy.MANUAL -> R.drawable.minnodo_ic_sort
    SortBy.IMPORTANCE -> R.drawable.minnodo_ic_star_outline
    SortBy.DUE_DATE -> R.drawable.minnodo_ic_due
    SortBy.MY_DAY -> R.drawable.minnodo_ic_my_day
    SortBy.TITLE -> R.drawable.minnodo_ic_sort_by_title
    SortBy.CREATED_AT -> R.drawable.minnodo_ic_sort_by_created
}
