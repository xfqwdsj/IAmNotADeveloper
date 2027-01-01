package top.ltfan.notdeveloper.ui.composable

import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import top.ltfan.m3x.material.Switch
import top.ltfan.notdeveloper.ui.theme.groupedListItemColors

@Composable
fun PreferenceItem(
    value: Boolean,
    onValueChange: (Boolean) -> Unit,
    headlineContent: @Composable (() -> Unit),
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    overlineContent: @Composable (() -> Unit)? = null,
    supportingContent: @Composable (() -> Unit)? = null,
    leadingContent: @Composable (() -> Unit)? = null,
    shapes: ListItemShapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
) {
    SegmentedListItem(
        onClick = { onValueChange(!value) },
        colors = groupedListItemColors(),
        enabled = enabled,
        modifier =
            modifier.semantics {
                role = Role.Switch
                toggleableState = ToggleableState(value)
            },
        shapes = shapes,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        leadingContent = leadingContent,
        trailingContent = {
            Switch(checked = value, onCheckedChange = null, enabled = enabled)
        },
    ) {
        headlineContent()
    }
}
