package top.ltfan.notdeveloper.ui.activity

import android.R as AndroidR
import android.app.AlertDialog
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import top.ltfan.m3x.backdrop.BackdropHost
import top.ltfan.m3x.backdrop.captureBackdrop
import top.ltfan.m3x.backdrop.rememberBackdropLayer
import top.ltfan.m3x.compose.foundation.only
import top.ltfan.m3x.compose.ui.visual.LocalBlurEnabled
import top.ltfan.m3x.material.FloatingBottomBar
import top.ltfan.m3x.material.item
import top.ltfan.m3x.overlay.OverlayHost
import top.ltfan.m3x.overlay.OverlayHostState
import top.ltfan.notdeveloper.R
import top.ltfan.notdeveloper.application.NotDevApplication
import top.ltfan.notdeveloper.ui.page.Main
import top.ltfan.notdeveloper.ui.theme.IAmNotADeveloperTheme
import top.ltfan.notdeveloper.ui.util.LocalBottomBarHeight
import top.ltfan.notdeveloper.ui.viewmodel.AppViewModel
import top.ltfan.notdeveloper.util.isMiui

class MainActivity : ComponentActivity() {
    private val isConfigurationOwner: Boolean
        get() = (application as NotDevApplication).isConfigurationOwner

    private val viewModel: AppViewModel by viewModels {
        viewModelFactory {
            addInitializer(AppViewModel::class) {
                AppViewModel(this@MainActivity.application as NotDevApplication)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (isConfigurationOwner) viewModel.onResume()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge()
        @Suppress("DEPRECATION")
        if (isMiui) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS,
                WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS,
            )
            window.setFlags(
                WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION,
                WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION,
            )
        }
        super.onCreate(savedInstanceState)
        if (!isConfigurationOwner) {
            // The system dialog can explain the owner-only entry before creating Compose content
            // or a configuration ViewModel backed by the secondary user's local database.
            AlertDialog.Builder(this)
                .setTitle(R.string.app_name)
                .setMessage(R.string.configuration_owner_only)
                .setPositiveButton(AndroidR.string.ok) { _, _ -> finish() }
                .setOnCancelListener { finish() }
                .show()
            return
        }
        splash.setKeepOnScreenCondition { !viewModel.storesReady }

        setContent {
            IAmNotADeveloperTheme(viewModel) {
                val vm = this
                val background = MaterialTheme.colorScheme.background
                val backdrop = rememberBackdropLayer(background)
                val sceneBackdrop = rememberBackdropLayer(background)
                val overlayHost = remember { OverlayHostState() }
                val blurEnabled = blur
                val bottomBarHeight = remember { mutableStateOf(0.dp) }
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalBlurEnabled provides blurEnabled,
                ) {
                    BackdropHost(backdrop) {
                        OverlayHost(overlayHost) {
                            Box(Modifier.fillMaxSize().captureBackdrop(backdrop)) {
                                BackdropHost(sceneBackdrop) {
                                    CompositionLocalProvider(
                                        LocalBottomBarHeight provides bottomBarHeight.value,
                                    ) {
                                        NavDisplay(
                                            backStack = backStack,
                                            modifier =
                                                Modifier.fillMaxSize()
                                                    .captureBackdrop(sceneBackdrop),
                                            entryDecorators =
                                                listOf(
                                                    rememberSaveableStateHolderNavEntryDecorator(),
                                                    rememberViewModelStoreNavEntryDecorator(),
                                                ),
                                            entryProvider = { it.navEntry() },
                                        )
                                    }
                                    Box(
                                        Modifier.align(Alignment.BottomCenter)
                                            .windowInsetsPadding(
                                                WindowInsets.safeDrawing.only {
                                                    horizontal + bottom
                                                },
                                            ),
                                    ) {
                                        Box(
                                            Modifier.onGloballyPositioned {
                                                bottomBarHeight.value =
                                                    with(density) { it.size.height.toDp() }
                                            },
                                        ) {
                                            BottomBar(vm)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The floating bottom bar is hosted as a sibling of [NavDisplay] rather than inside a scene, so it
 * is composed once and stays fixed while the scenes cross-fade underneath it. Its measured height
 * is published through [LocalBottomBarHeight] for the pages to reserve as content padding. The
 * inner scene backdrop excludes the bar, avoiding self-sampling. The outer page capture includes
 * both the scene and bar so the overlay host can sample them together in its automatic stack.
 */
@Composable
private fun BottomBar(viewModel: AppViewModel) {
    val pages = Main.pages
    val selectedIndex = pages.indexOf(viewModel.navBarEntry).coerceAtLeast(0)
    FloatingBottomBar(
        selectedTabIndex = selectedIndex,
        onTabSelected = { index -> viewModel.navigateMain(pages[index]) },
        modifier = Modifier.padding(horizontal = 28.dp),
    ) {
        pages.forEach { page ->
            item(key = page) {
                Icon(
                    painterResource(page.navigationIcon),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = stringResource(page.navigationLabel),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                )
            }
        }
    }
}
