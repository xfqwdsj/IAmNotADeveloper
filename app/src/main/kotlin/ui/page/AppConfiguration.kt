package top.ltfan.notdeveloper.ui.page

import androidx.compose.animation.core.Transition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import top.ltfan.m3x.compose.foundation.GroupedLazyColumn
import top.ltfan.m3x.compose.foundation.GroupedLazyListScope
import top.ltfan.m3x.compose.foundation.item
import top.ltfan.m3x.material.overlay.IconButtonWithTooltip
import top.ltfan.m3x.material.overlay.OverlayDialog
import top.ltfan.m3x.material.segmentedListGroup
import top.ltfan.m3x.overlay.OverlayNavigationTransition
import top.ltfan.notdeveloper.R
import top.ltfan.notdeveloper.data.PackageInfoWrapper
import top.ltfan.notdeveloper.detection.DetectionCategory
import top.ltfan.notdeveloper.detection.DetectionMethod
import top.ltfan.notdeveloper.ui.composable.AppListItem
import top.ltfan.notdeveloper.ui.composable.DetectionItem
import top.ltfan.notdeveloper.ui.viewmodel.AppViewModel
import top.ltfan.notdeveloper.ui.viewmodel.DetectionState
import top.ltfan.notdeveloper.util.getAppId

@Composable
context(transition: Transition<PackageInfoWrapper?>)
fun AppViewModel.AppConfiguration(navigationTransition: OverlayNavigationTransition) {
    // Keep the outgoing package mounted until the caller-owned timeline has completed.
    val packageInfo = transition.currentState ?: transition.targetState ?: return
    val title = stringResource(R.string.title_apps_modal_configuration)
    OverlayDialog(
        onDismissRequest = { currentConfiguringPackageInfo = null },
        visible = { currentConfiguringPackageInfo == packageInfo },
        navigationTransition = navigationTransition,
        navigationContentKey = packageInfo,
        sharedClipShape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.widthIn(min = 280.dp, max = 560.dp).fillMaxWidth(),
    ) {
        GroupedLazyColumn(
            modifier = Modifier.fillMaxWidth().semantics { paneTitle = title },
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item {
                val app = packageInfo.toDatabaseInfo()
                Header(detections.resetState(app)) {
                    detections.clear(app) {
                        if (currentConfiguringPackageInfo == packageInfo)
                            currentConfiguringPackageInfo = null
                    }
                }
            }
            item { AppListItem(packageInfo = packageInfo) }
            configurationOptions(packageInfo)
        }
    }
}

@Composable
private fun Header(reset: DetectionState.Save?, onClear: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.title_apps_modal_configuration),
                style = MaterialTheme.typography.headlineSmall,
            )
            if (reset == DetectionState.Save.Failed)
                Text(
                    stringResource(R.string.configuration_save_failed),
                    color = MaterialTheme.colorScheme.error,
                )
            Spacer(Modifier.height(24.dp))
        }
        Row(Modifier.padding(horizontal = 8.dp)) {
            IconButtonWithTooltip(
                painter = painterResource(R.drawable.clear_all_24px),
                contentDescription = stringResource(R.string.action_apps_modal_configuration_clear),
            ) {
                if (reset != DetectionState.Save.Saving) onClear()
            }
        }
    }
}

context(viewModel: AppViewModel)
private fun GroupedLazyListScope.configurationOptions(packageInfo: PackageInfoWrapper) {
    if (packageInfo.info.getAppId() < 10000) {
        item {
            Text(
                stringResource(R.string.configuration_system_core),
                Modifier.padding(24.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        return
    }
    if (viewModel.detections.forceGlobalSettings) {
        item {
            Text(
                stringResource(R.string.configuration_forced),
                Modifier.padding(horizontal = 24.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    val listItemModifier = Modifier.padding(horizontal = 16.dp)
    DetectionCategory.values
        .filter { it.methods.any { method -> method is DetectionMethod.SettingsMethod } }
        .forEach { category ->
            segmentedListGroup {
                header(modifier = { listItemModifier }) {
                    Text(stringResource(category.labelResId))
                }
                items(category.methods.filterIsInstance<DetectionMethod.SettingsMethod>()) {
                    method,
                    shapes ->
                    DetectionItem(
                        method = method,
                        packageInfo = packageInfo,
                        state = viewModel.detections,
                        enabled =
                            viewModel.detections.isConfigurationReady &&
                                !viewModel.detections.forceGlobalSettings,
                        modifier = listItemModifier,
                        shapes = shapes,
                    )
                }
            }
        }
}
