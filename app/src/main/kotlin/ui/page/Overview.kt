package top.ltfan.notdeveloper.ui.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import top.ltfan.m3x.backdrop.BackdropHost
import top.ltfan.m3x.backdrop.rememberBackdropLayer
import top.ltfan.m3x.compose.foundation.GroupedLazyColumn
import top.ltfan.m3x.compose.foundation.item
import top.ltfan.m3x.compose.foundation.only
import top.ltfan.m3x.compose.foundation.plus
import top.ltfan.m3x.material.backdrop.BackdropTopAppBar
import top.ltfan.notdeveloper.R
import top.ltfan.notdeveloper.detection.DetectionCategory
import top.ltfan.notdeveloper.ui.composable.PreferenceItem
import top.ltfan.notdeveloper.ui.composable.StatusCard
import top.ltfan.notdeveloper.ui.composable.categoryCards
import top.ltfan.notdeveloper.ui.util.AppWindowInsets
import top.ltfan.notdeveloper.ui.util.PageBackdropContent
import top.ltfan.notdeveloper.ui.viewmodel.DetectionState

@Serializable
object Overview : Main() {
    override val navigationLabel: Int = R.string.label_nav_overview
    override val navigationIcon = R.drawable.home_24px

    @Composable
    fun Content(model: DetectionState, serviceConnected: Boolean) =
        with(model) {
            val scrollBehavior =
                TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState())
            val background = MaterialTheme.colorScheme.background
            val backdrop = rememberBackdropLayer(background)
            BackdropHost(backdrop) {
                Scaffold(
                    modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                    topBar = {
                        BackdropTopAppBar(
                            titleHorizontalAlignment = Alignment.CenterHorizontally,
                            title = {
                                Text(stringResource(R.string.app_name))
                            },
                            windowInsets = AppWindowInsets.only { horizontal + top },
                            scrollBehavior = scrollBehavior,
                        )
                    },
                    contentWindowInsets = AppWindowInsets,
                ) { contentPadding ->
                    val contentPadding = contentPadding + PaddingValues(top = 16.dp, bottom = 16.dp)

                    PageBackdropContent(backdrop, tonalElevation = 4.dp) {
                        GroupedLazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = contentPadding,
                            groupArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            item {
                                StatusCard(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    isConfigurationReady = isConfigurationReady,
                                    isServiceConnected = serviceConnected,
                                )
                            }

                            item(key = "global-preferences") {
                                PreferenceItem(
                                    value = forceGlobalSettings,
                                    enabled = isConfigurationReady && !isSavingConfiguration,
                                    onValueChange = ::enforceGlobalSettings,
                                    headlineContent = {
                                        Text(
                                            stringResource(
                                                R.string.toggle_overview_use_global_preferences,
                                            ),
                                        )
                                    },
                                    supportingContent = {
                                        Text(
                                            stringResource(
                                                if (configurationSaveFailed)
                                                    R.string.configuration_save_failed
                                                else
                                                    R.string
                                                        .description_overview_use_global_preferences,
                                            ),
                                        )
                                    },
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }

                            item {
                                Text(
                                    stringResource(R.string.configuration_property_scope),
                                    Modifier.padding(horizontal = 24.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            categoryCards(
                                state = model,
                                groups = DetectionCategory.values,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
            }
        }
}
