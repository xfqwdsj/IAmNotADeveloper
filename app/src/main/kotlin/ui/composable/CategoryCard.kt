package top.ltfan.notdeveloper.ui.composable

import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import top.ltfan.m3x.compose.foundation.GroupedLazyListScope
import top.ltfan.m3x.material.segmentedListGroup
import top.ltfan.notdeveloper.detection.DetectionCategory
import top.ltfan.notdeveloper.detection.DetectionMethod
import top.ltfan.notdeveloper.ui.viewmodel.AppViewModel

context(viewModel: AppViewModel)
fun GroupedLazyListScope.categoryCards(
    groups: List<DetectionCategory>,
    afterChange: (DetectionMethod) -> Unit,
    afterTest: (DetectionMethod, Boolean) -> Unit,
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
                    afterChange = afterChange,
                    afterTest = afterTest,
                    testTrigger = viewModel.globalDetectionTestTrigger,
                    modifier = modifier,
                    shapes = shapes,
                )
            }
        }
    }
}
