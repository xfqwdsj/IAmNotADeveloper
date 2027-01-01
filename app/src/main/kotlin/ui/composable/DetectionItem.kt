package top.ltfan.notdeveloper.ui.composable

import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.ltfan.notdeveloper.R
import top.ltfan.notdeveloper.data.PackageInfoWrapper
import top.ltfan.notdeveloper.detection.DetectionMethod
import top.ltfan.notdeveloper.ui.theme.groupedListItemColors
import top.ltfan.notdeveloper.ui.viewmodel.DetectionState

@Composable
fun DetectionItem(
    method: DetectionMethod,
    state: DetectionState,
    modifier: Modifier = Modifier,
    packageInfo: PackageInfoWrapper? = null,
    enabled: Boolean = true,
    shapes: ListItemShapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
) {
    val context = LocalContext.current
    val testTrigger = state.globalDetectionTestTrigger
    val app = remember(packageInfo) { packageInfo?.toDatabaseInfo() }
    val configuration by
        remember(state, app, method) { state.observe(app, method) }
            .collectAsStateWithLifecycle(null)
    val global = configuration?.global ?: true
    val override = configuration?.override
    val value = override ?: global
    val edit = state.saveState(app, method)
    val saveFailed =
        edit == DetectionState.Save.Failed &&
            (method !is DetectionMethod.SystemPropertiesMethod || configuration == null)
    val canEdit =
        enabled &&
            (method is DetectionMethod.SystemPropertiesMethod || state.isConfigurationReady) &&
            configuration != null &&
            edit != DetectionState.Save.Saving &&
            (app == null || state.resetState(app) != DetectionState.Save.Saving)
    fun update(next: Boolean?) = state.update(app, method, next)
    if (packageInfo != null) {
        val toggleState =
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
                    toggleableState = toggleState
                },
            trailingContent = {
                TriStateCheckbox(
                    state = toggleState,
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
            mutableStateOf(method.test(context))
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
                method.test(context).also {
                    state.afterGlobalDetectionTest(method, it)
                }
        }
    }
}
