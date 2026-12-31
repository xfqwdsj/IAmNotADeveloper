package top.ltfan.notdeveloper.ui.theme

import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
internal fun groupedListItemColors(): ListItemColors {
    val colors = ListItemDefaults.segmentedColors()
    val container = MaterialTheme.colorScheme.surfaceContainer
    return remember(colors, container) {
        // The switch itself indicates the checked state, so its row keeps the resting colors.
        colors.copy(
            containerColor = container,
            disabledContainerColor = container,
            selectedContainerColor = container,
            selectedContentColor = colors.contentColor,
            selectedLeadingContentColor = colors.leadingContentColor,
            selectedTrailingContentColor = colors.trailingContentColor,
            selectedOverlineContentColor = colors.overlineContentColor,
            selectedSupportingContentColor = colors.supportingContentColor,
        )
    }
}
