package nu.vandael.minnodo.ui.lists

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.model.Themes
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.theme.ThemeBackdrop
import nu.vandael.minnodo.ui.theme.paletteColor

/**
 * Picks the theme of a list: a colour or a background (docs/spec.md#your-own-lists). A choice is
 * saved at once, so the list shows it above the sheet; the sheet stays open to try another. As the
 * web client's components/ThemeDialog.vue.
 *
 * @param theme the list's theme now
 * @param onPick saves a theme: color:<name> or background:<name>
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThemeSheet(
    theme: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val current = Themes.of(theme)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.minnodo_change_theme), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Heading(R.string.minnodo_colors)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (color in Themes.COLORS) {
                    val selected = current is Themes.Theme.OfColor && current.color == color
                    val name = colorNameRes(color)?.let { stringResource(it) } ?: color
                    Box(
                        modifier =
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(paletteColor(color))
                            .selectable(selected, role = Role.RadioButton) { onPick("color:$color") }
                            .semantics { contentDescription = name },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) Icon(painterResource(R.drawable.minnodo_ic_check), contentDescription = null, tint = Color.White)
                    }
                }
            }
            Heading(R.string.minnodo_backgrounds)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (name in Themes.BACKGROUNDS.keys) {
                    val selected = current is Themes.Theme.OfBackground && current.name == name
                    val label = backgroundNameRes(name)?.let { stringResource(it) } ?: name
                    val shape = MaterialTheme.shapes.medium
                    Column(
                        modifier = Modifier.width(96.dp).clip(shape).selectable(selected, role = Role.RadioButton) { onPick("background:$name") },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val border =
                            if (selected) {
                                BorderStroke(3.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            }
                        Box(modifier = Modifier.size(width = 96.dp, height = 64.dp).clip(shape).border(border, shape), contentAlignment = Alignment.Center) {
                            ThemeBackdrop(Themes.of("background:$name"), Modifier.fillMaxSize())
                            if (selected) Icon(painterResource(R.drawable.minnodo_ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(
    @StringRes text: Int,
) {
    Text(stringResource(text), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
}

/** The name of a colour of the palette, as the theme picker and the categories show it. */
@StringRes
internal fun colorNameRes(color: String): Int? = when (color) {
    "blue" -> R.string.minnodo_color_blue
    "purple" -> R.string.minnodo_color_purple
    "pink" -> R.string.minnodo_color_pink
    "red" -> R.string.minnodo_color_red
    "orange" -> R.string.minnodo_color_orange
    "yellow" -> R.string.minnodo_color_yellow
    "green" -> R.string.minnodo_color_green
    "teal" -> R.string.minnodo_color_teal
    "gray" -> R.string.minnodo_color_gray
    "brown" -> R.string.minnodo_color_brown
    else -> null
}

/** The name of a background, as the theme picker shows it. */
@StringRes
private fun backgroundNameRes(name: String): Int? = when (name) {
    "sunrise" -> R.string.minnodo_background_sunrise
    "ocean" -> R.string.minnodo_background_ocean
    "forest" -> R.string.minnodo_background_forest
    "bubbles" -> R.string.minnodo_background_bubbles
    "dusk" -> R.string.minnodo_background_dusk
    "autumn" -> R.string.minnodo_background_autumn
    else -> null
}
