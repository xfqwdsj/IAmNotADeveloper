package top.ltfan.notdeveloper.ui.composable

import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import top.ltfan.notdeveloper.R
import top.ltfan.notdeveloper.configuration.DetectionConfiguration
import top.ltfan.notdeveloper.data.PackageInfoWrapper
import top.ltfan.notdeveloper.detection.DetectionMethod
import top.ltfan.notdeveloper.log.Log
import top.ltfan.notdeveloper.ui.theme.groupedListItemColors
import top.ltfan.notdeveloper.ui.viewmodel.AppViewModel

@Composable
context(viewModel: AppViewModel)
fun DetectionItem(
    method: DetectionMethod,
    packageInfo: PackageInfoWrapper? = null,
    afterChange: (DetectionMethod) -> Unit = {},
    afterTest: (DetectionMethod, Boolean) -> Unit = { _, _ -> },
    testTrigger: SharedFlow<DetectionMethod>,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
) {
    val coroutineScope = rememberCoroutineScope()

    val repository = viewModel.configuration
    val configuration by
        remember(method, packageInfo) {
                when (method) {
                    is DetectionMethod.SettingsMethod ->
                        repository.observe(method, packageInfo?.toDatabaseInfo())
                    is DetectionMethod.SystemPropertiesMethod ->
                        viewModel.propertyConfiguration.observe(method).map { value ->
                            value?.let { DetectionConfiguration(it, null) }
                        }
                }
            }
            .collectAsState(null)
    val global = configuration?.global ?: true
    val override = configuration?.override
    val value = override ?: global
    var saving by remember(method, packageInfo) { mutableStateOf(false) }
    var saveFailed by remember(method, packageInfo) { mutableStateOf(false) }
    val canEdit =
        enabled &&
            (method is DetectionMethod.SystemPropertiesMethod || viewModel.isConfigurationReady) &&
            configuration != null &&
            !saving
    fun update(next: Boolean?) {
        saving = true
        saveFailed = false
        coroutineScope.launch {
            try {
                when (method) {
                    is DetectionMethod.SettingsMethod ->
                        if (packageInfo == null) repository.setGlobal(method, next ?: true)
                        else repository.setOverride(packageInfo.toDatabaseInfo(), method, next)
                    is DetectionMethod.SystemPropertiesMethod ->
                        viewModel.propertyConfiguration.set(method, next ?: true)
                }
                afterChange(method)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                saveFailed = true
                Log.Android.e("Failed to save detection configuration", e)
            } finally {
                saving = false
            }
        }
    }
    if (packageInfo != null) {
        val state =
            when (override) {
                null -> ToggleableState.Indeterminate
                true -> ToggleableState.On
                false -> ToggleableState.Off
            }
        val cycle = {
            update(
                when (override) {
                    null -> true
                    true -> false
                    false -> null
                },
            )
        }
        SegmentedListItem(
            onClick = cycle,
            enabled = canEdit,
            shapes = shapes,
            colors = groupedListItemColors(),
            supportingContent = {
                Text(
                    if (saveFailed) stringResource(R.string.configuration_save_failed)
                    else if (override == null)
                        stringResource(
                            R.string.configuration_inherit,
                            stringResource(
                                if (global) R.string.configuration_on
                                else R.string.configuration_off,
                            ),
                        )
                    else
                        stringResource(
                            if (override) R.string.configuration_on else R.string.configuration_off,
                        ),
                )
            },
            modifier =
                modifier.semantics {
                    role = Role.Checkbox
                    toggleableState = state
                },
            trailingContent = {
                TriStateCheckbox(
                    state = state,
                    onClick = null,
                    enabled = canEdit,
                )
            },
        ) {
            Text(stringResource(method.labelResId))
        }
        return
    }

    var testResult by
        remember(method, packageInfo) {
            mutableStateOf(method.test(viewModel.application))
        }

    val description =
        if (testResult) {
            stringResource(R.string.test_result_on)
        } else {
            stringResource(R.string.test_result_off)
        }

    PreferenceItem(
        value = value,
        onValueChange = { update(it) },
        headlineContent = {
            Text(stringResource(method.labelResId))
        },
        modifier =
            modifier.semantics {
                contentDescription = description
            },
        enabled = canEdit,
        supportingContent =
            if (saveFailed) ({ Text(stringResource(R.string.configuration_save_failed)) })
            else if (method is DetectionMethod.SystemPropertiesMethod && configuration == null)
                ({ Text(stringResource(R.string.configuration_properties_unavailable)) })
            else null,
        leadingContent = {
            if (testResult) {
                Icon(
                    painterResource(R.drawable.error_24px),
                    contentDescription = null,
                )
            } else {
                Icon(
                    painterResource(R.drawable.check_circle_24px),
                    contentDescription = null,
                )
            }
        },
        shapes = shapes,
    )

    LaunchedEffect(method, testTrigger) {
        testTrigger.collect { tested ->
            if (tested != method) return@collect
            testResult =
                method.test(viewModel.application).also {
                    afterTest(method, it)
                }
        }
    }
}
