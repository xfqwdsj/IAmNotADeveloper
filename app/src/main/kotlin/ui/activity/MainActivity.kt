package top.ltfan.notdeveloper.ui.activity

import android.R as AndroidR
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.runtime.serialization.NavBackStackSerializer
import androidx.navigation3.ui.NavDisplay
import top.ltfan.m3x.backdrop.BackdropHost
import top.ltfan.m3x.backdrop.captureBackdrop
import top.ltfan.m3x.backdrop.rememberBackdropLayer
import top.ltfan.m3x.compose.foundation.GroupedLazyListState
import top.ltfan.m3x.compose.foundation.only
import top.ltfan.m3x.compose.ui.visual.LocalBlurEnabled
import top.ltfan.m3x.material.FloatingBottomBar
import top.ltfan.m3x.material.TextButton
import top.ltfan.m3x.material.item
import top.ltfan.m3x.material.overlay.OverlayAlertDialog
import top.ltfan.m3x.overlay.OverlayHost
import top.ltfan.m3x.overlay.OverlayHostState
import top.ltfan.notdeveloper.R
import top.ltfan.notdeveloper.application.NotDevApplication
import top.ltfan.notdeveloper.settings.UiSettingsModel
import top.ltfan.notdeveloper.ui.page.Apps
import top.ltfan.notdeveloper.ui.page.AppsScreen
import top.ltfan.notdeveloper.ui.page.Main
import top.ltfan.notdeveloper.ui.page.Overview
import top.ltfan.notdeveloper.ui.page.Settings
import top.ltfan.notdeveloper.ui.theme.IAmNotADeveloperTheme
import top.ltfan.notdeveloper.ui.util.LocalBottomBarHeight
import top.ltfan.notdeveloper.ui.viewmodel.AppViewModel
import top.ltfan.notdeveloper.ui.viewmodel.StorageFailure
import top.ltfan.notdeveloper.ui.viewmodel.StorageViewModel
import top.ltfan.notdeveloper.util.isMiui

class MainActivity : ComponentActivity() {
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
        val app = application as NotDevApplication
        val deadline = android.os.SystemClock.elapsedRealtime() + 2000
        setContent {
            if (!app.isConfigurationOwner) {
                AppHost(UiSettingsModel()) {
                    OverlayAlertDialog(
                        visible = { true },
                        onDismissRequest = ::finish,
                        title = { Text(stringResource(R.string.app_name)) },
                        text = { Text(stringResource(R.string.configuration_owner_only)) },
                        confirmButton = {
                            TextButton(onClick = ::finish) {
                                Text(stringResource(AndroidR.string.ok))
                            }
                        },
                    )
                }
                return@setContent
            }

            val storage = viewModel { StorageViewModel(app) }
            DisposableEffect(storage) {
                splash.setKeepOnScreenCondition {
                    val (preferences, failure) = storage.state.value
                    preferences == null &&
                        failure == null &&
                        android.os.SystemClock.elapsedRealtime() < deadline
                }
                onDispose {}
            }
            val state by storage.state.collectAsStateWithLifecycle()
            val preferences = state.preferences
            AppHost(preferences?.ui?.value ?: UiSettingsModel()) {
                if (preferences != null) {
                    val model = viewModel { AppViewModel(app, preferences) }
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME, onEvent = model::onResume)
                    MainNavigation(model)
                } else if (state.failure == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                StorageError(state.failure, storage::retry, ::finish)
            }
        }
    }
}

@Composable
private fun AppHost(settings: UiSettingsModel, content: @Composable () -> Unit) {
    IAmNotADeveloperTheme(settings) {
        val background = MaterialTheme.colorScheme.background
        val backdrop = rememberBackdropLayer(background)
        val overlayHost = remember { OverlayHostState() }
        CompositionLocalProvider(LocalBlurEnabled provides settings.blur) {
            BackdropHost(backdrop) {
                OverlayHost(overlayHost) {
                    Box(Modifier.fillMaxSize().captureBackdrop(backdrop).background(background)) {
                        content()
                    }
                }
            }
        }
    }
}

@Composable
private fun MainNavigation(model: AppViewModel) {
    val backStack =
        rememberSerializable(serializer = NavBackStackSerializer(Main.serializer())) {
            NavBackStack(Overview)
        }
    val apps = remember { AppsScreen() }
    val settingsList = remember { GroupedLazyListState() }
    val scene = rememberBackdropLayer(MaterialTheme.colorScheme.background)
    val bottomBarHeight = remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        BackdropHost(scene) {
            CompositionLocalProvider(LocalBottomBarHeight provides bottomBarHeight.value) {
                NavDisplay(
                    backStack = backStack,
                    modifier = Modifier.fillMaxSize().captureBackdrop(scene),
                    entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                    entryProvider = { page ->
                        NavEntry(page) {
                            when (page) {
                                Overview ->
                                    Overview.Content(
                                        model.detections,
                                        model.isSystemServiceConnected,
                                    )
                                Apps -> apps.Content(model)
                                Settings -> Settings.Content(model.settingsDescriber, settingsList)
                            }
                        }
                    },
                )
            }
            Box(
                Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only { horizontal + bottom },
                    ),
            ) {
                Box(
                    Modifier.onGloballyPositioned {
                        bottomBarHeight.value = with(density) { it.size.height.toDp() }
                    },
                ) {
                    BottomBar(backStack.last()) { page ->
                        when (page) {
                            backStack.last() -> if (page == Apps) model.updateAppList()
                            Overview -> backStack.subList(1, backStack.size).clear()
                            else -> {
                                backStack.remove(page)
                                backStack.add(page)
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
private fun BottomBar(current: Main, navigate: (Main) -> Unit) {
    val pages = Main.pages
    val selectedIndex = pages.indexOf(current).coerceAtLeast(0)
    FloatingBottomBar(
        selectedTabIndex = selectedIndex,
        onTabSelected = { index -> navigate(pages[index]) },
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

@Composable
private fun StorageError(failure: StorageFailure?, retry: () -> Unit, close: () -> Unit) {
    OverlayAlertDialog(
        visible = { failure != null },
        onDismissRequest = close,
        title = { Text(stringResource(R.string.app_name)) },
        text = {
            Text(
                stringResource(
                    if (failure == StorageFailure.Write) R.string.configuration_save_failed
                    else R.string.storage_read_failed,
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = retry) { Text(stringResource(R.string.storage_retry)) }
        },
        dismissButton = {
            TextButton(onClick = close) { Text(stringResource(AndroidR.string.cancel)) }
        },
    )
}
