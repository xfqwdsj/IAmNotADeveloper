package top.ltfan.notdeveloper.ui.composable

import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import top.ltfan.m3x.compose.foundation.GroupedLazyListScope
import top.ltfan.m3x.material.segmentedListGroup
import top.ltfan.notdeveloper.detection.DetectionCategory
import top.ltfan.notdeveloper.ui.viewmodel.DetectionState

fun GroupedLazyListScope.categoryCards(
    state: DetectionState,
    groups: List<DetectionCategory>,
    modifier: Modifier = Modifier,
) {
    groups.forEach { category ->
        segmentedListGroup {
            header(modifier = { modifier }) {
                Text(stringResource(category.labelResId))
            }
            items(
                items = category.methods,
                key = { it.toString() },
                contentType = { "detection-method" },
            ) { method, shapes ->
                DetectionItem(
                    method = method,
                    state = state,
                    modifier = modifier,
                    shapes = shapes,
                )
            }
        }
    }
}
