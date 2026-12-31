package top.ltfan.notdeveloper.ui.page

import androidx.compose.animation.core.Transition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.ltfan.m3x.material.Card
import top.ltfan.m3x.material.ProvidePlainMaterialRendering
import top.ltfan.m3x.material.overlay.IconButtonWithTooltip
import top.ltfan.m3x.material.overlay.OverlayDialog
import top.ltfan.m3x.overlay.OverlayNavigationTransition
import top.ltfan.notdeveloper.R
import top.ltfan.notdeveloper.data.PackageInfoWrapper
import top.ltfan.notdeveloper.detection.DetectionCategory
import top.ltfan.notdeveloper.detection.DetectionMethod
import top.ltfan.notdeveloper.log.Log
import top.ltfan.notdeveloper.ui.composable.AppListItem
import top.ltfan.notdeveloper.ui.composable.DetectionItem
import top.ltfan.notdeveloper.ui.viewmodel.AppViewModel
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
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.widthIn(min = 280.dp, max = 560.dp).fillMaxWidth(),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp).semantics {
                paneTitle = title
            },
        ) {
            Header(packageInfo)
            ProvidePlainMaterialRendering {
                AppListItem(packageInfo = packageInfo)
                ConfigurationOptions(packageInfo)
            }
        }
    }
}

@Composable
context(viewModel: AppViewModel)
private fun Header(packageInfo: PackageInfoWrapper) {
    var clearing by remember(packageInfo) { mutableStateOf(false) }
    var clearFailed by remember(packageInfo) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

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
            if (clearFailed)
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
                if (!clearing) {
                    clearing = true
                    clearFailed = false
                    scope.launch {
                        try {
                            viewModel.configuration.clear(packageInfo.toDatabaseInfo())
                            viewModel.currentConfiguringPackageInfo = null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            clearFailed = true
                            Log.Android.e("Failed to reset app configuration", e)
                        } finally {
                            clearing = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
context(viewModel: AppViewModel)
private fun ConfigurationOptions(packageInfo: PackageInfoWrapper) {
    if (packageInfo.info.getAppId() < 10000) {
        Text(
            stringResource(R.string.configuration_system_core),
            Modifier.padding(24.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Text(
        stringResource(R.string.configuration_java_only),
        Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (viewModel.forceGlobalSettings) {
        Text(
            stringResource(R.string.configuration_forced),
            Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    DetectionCategory.values
        .filter { it.methods.any { method -> method is DetectionMethod.SettingsMethod } }
        .forEach { category ->
            Text(
                stringResource(category.labelResId),
                Modifier.padding(24.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            Card(
                modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                backdrop = false,
            ) {
                category.methods.filterIsInstance<DetectionMethod.SettingsMethod>().forEach { method
                    ->
                    DetectionItem(
                        method = method,
                        packageInfo = packageInfo,
                        testTrigger = viewModel.globalDetectionTestTrigger,
                        enabled = viewModel.isConfigurationReady && !viewModel.forceGlobalSettings,
                    )
                }
            }
        }
}
