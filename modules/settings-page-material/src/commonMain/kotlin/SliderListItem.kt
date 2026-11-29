package top.ltfan.m3x.settingspage.material

import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** One Material list-item surface for a numeric value and its inline slider controls. */
@Composable
internal fun SliderListItem(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    leadingContent: (@Composable () -> Unit)?,
    supportingContent: @Composable () -> Unit,
    content: @Composable () -> Unit,
    shapes: ListItemShapes,
    colors: ListItemColors,
    listItemOptions: SettingsListItemOptions?,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        modifier = modifier,
        enabled = enabled,
        leadingContent = leadingContent,
        supportingContent = supportingContent,
        verticalAlignment =
            listItemOptions?.verticalAlignment ?: ListItemDefaults.verticalAlignment(),
        colors = colors,
        elevation = listItemOptions?.elevation ?: ListItemDefaults.elevation(),
        contentPadding = listItemOptions?.contentPadding ?: ListItemDefaults.ContentPadding,
        content = content,
    )
}
