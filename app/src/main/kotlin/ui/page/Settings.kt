package top.ltfan.notdeveloper.ui.page

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import top.ltfan.m3x.backdrop.BackdropHost
import top.ltfan.m3x.backdrop.rememberBackdropLayer
import top.ltfan.m3x.compose.foundation.GroupedLazyListState
import top.ltfan.m3x.compose.foundation.only
import top.ltfan.m3x.compose.foundation.plus
import top.ltfan.m3x.material.backdrop.BackdropTopAppBar
import top.ltfan.m3x.settingspage.SettingsStoreDescriber
import top.ltfan.m3x.settingspage.material.SettingsListItemOptions
import top.ltfan.m3x.settingspage.material.SettingsPage
import top.ltfan.m3x.settingspage.material.SettingsPresentation
import top.ltfan.notdeveloper.R
import top.ltfan.notdeveloper.ui.theme.groupedListItemColors
import top.ltfan.notdeveloper.ui.util.AppWindowInsets
import top.ltfan.notdeveloper.ui.util.PageBackdropContent

@Serializable
object Settings : Main() {
    override val navigationLabel = R.string.label_nav_settings
    override val navigationIcon = R.drawable.settings_24px

    @Composable
    fun Content(describer: SettingsStoreDescriber, lazyListState: GroupedLazyListState) {
        val background = MaterialTheme.colorScheme.background
        val backdrop = rememberBackdropLayer(background)
        val colors = groupedListItemColors()
        val presentation =
            remember(colors) {
                SettingsPresentation { allRows(SettingsListItemOptions(colors = colors)) }
            }
        BackdropHost(backdrop) {
            Scaffold(
                topBar = {
                    BackdropTopAppBar(
                        titleHorizontalAlignment = Alignment.CenterHorizontally,
                        title = { Text(stringResource(navigationLabel)) },
                        windowInsets = AppWindowInsets.only { horizontal + top },
                    )
                },
                contentWindowInsets = AppWindowInsets,
            ) { contentPadding ->
                PageBackdropContent(backdrop, tonalElevation = 4.dp) {
                    SettingsPage(
                        store = describer,
                        presentation = presentation,
                        modifier = Modifier.fillMaxSize(),
                        lazyListState = lazyListState,
                        contentPadding =
                            contentPadding +
                                PaddingValues(
                                    start = 16.dp,
                                    top = 16.dp,
                                    end = 16.dp,
                                    bottom = 16.dp,
                                ),
                    )
                }
            }
        }
    }
}
