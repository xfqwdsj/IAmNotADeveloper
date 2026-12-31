package top.ltfan.notdeveloper.ui.viewmodel

import android.content.Context
import android.content.pm.PackageInfo
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import top.ltfan.m3x.settingspage.SettingsStoreDescriber
import top.ltfan.notdeveloper.BuildConfig
import top.ltfan.notdeveloper.application.NotDevApplication
import top.ltfan.notdeveloper.data.PackageInfoWrapper
import top.ltfan.notdeveloper.data.UserInfo
import top.ltfan.notdeveloper.data.wrapped
import top.ltfan.notdeveloper.datastore.AppFilter
import top.ltfan.notdeveloper.datastore.AppListSettingsStore
import top.ltfan.notdeveloper.datastore.filtered
import top.ltfan.notdeveloper.datastore.selectedUser
import top.ltfan.notdeveloper.datastore.sort
import top.ltfan.notdeveloper.detection.DetectionCategory
import top.ltfan.notdeveloper.detection.DetectionMethod
import top.ltfan.notdeveloper.log.Log
import top.ltfan.notdeveloper.service.LocalSystemService
import top.ltfan.notdeveloper.service.ScopeController
import top.ltfan.notdeveloper.service.SystemServiceClient
import top.ltfan.notdeveloper.service.remoteSystemService
import top.ltfan.notdeveloper.settings.UiSettingsModelStore
import top.ltfan.notdeveloper.settings.blur
import top.ltfan.notdeveloper.settings.progressive
import top.ltfan.notdeveloper.settings.settingsDescriber
import top.ltfan.notdeveloper.settings.smoothRoundedCorners
import top.ltfan.notdeveloper.ui.page.Apps.processed
import top.ltfan.notdeveloper.ui.page.Main
import top.ltfan.notdeveloper.ui.page.Overview
import top.ltfan.notdeveloper.ui.page.Page
import top.ltfan.notdeveloper.util.getUserId

class AppViewModel(app: NotDevApplication) : AndroidViewModel<NotDevApplication>(app) {
    private val stores = app.storeHost
    private val appListSettingsStore = stores.mutable(AppListSettingsStore)
    private val uiSettingsStore = stores.mutable(UiSettingsModelStore)

    /** `true` when every persisted store has read its first value. */
    var storesReady by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            withTimeoutOrNull(StoreReadyTimeout) {
                appListSettingsStore.awaitInitialized()
                uiSettingsStore.awaitInitialized()
            }
            storesReady = true
        }
    }

    /** The settings page describer, backed by the persisted user interface settings. */
    val settingsDescriber: SettingsStoreDescriber by lazy {
        uiSettingsStore.settingsDescriber()
    }

    var blur by uiSettingsStore.blur
    var smoothRoundedCorners by uiSettingsStore.smoothRoundedCorners
    var progressive by uiSettingsStore.progressive

    val configuration = application.configuration
    val propertyConfiguration = application.propertyConfiguration

    val backStack = mutableStateListOf<Page>(Overview)
    val currentPage
        inline get() = backStack.last()

    val navBarEntry
        inline get() = backStack.last { it is Main }

    fun navigateMain(page: Main) {
        if (currentPage == page) {
            page.secondClick()
            return
        }
        val existingIndex = backStack.indexOfFirst { it == page }

        if (existingIndex == -1) {
            backStack.add(page)
            return
        }

        if (page is Overview) {
            backStack.removeRange(existingIndex + 1, backStack.size)
            return
        }

        val nextMainIndex =
            backStack
                .subList(existingIndex + 1, backStack.size)
                .indexOfFirst { it is Main }
                .let { if (it == -1) backStack.size else existingIndex + 1 + it }

        val pagesToMove = backStack.subList(existingIndex, nextMainIndex)
        backStack.addAll(pagesToMove)
        backStack.removeRange(existingIndex, nextMainIndex)
    }

    var forceGlobalSettings by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            configuration.forceGlobal.collect {
                forceGlobalSettings = it
                isConfigurationReady = true
            }
        }
    }

    var isSavingConfiguration by mutableStateOf(false)
        private set

    var configurationSaveFailed by mutableStateOf(false)
        private set

    fun enforceGlobalSettings(value: Boolean) {
        if (isSavingConfiguration) return
        isSavingConfiguration = true
        configurationSaveFailed = false
        viewModelScope.launch {
            try {
                configuration.setForceGlobal(value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                configurationSaveFailed = true
                Log.Android.e("Failed to save global configuration policy", e)
            } finally {
                isSavingConfiguration = false
            }
        }
    }

    var isConfigurationReady by mutableStateOf(false)
        private set

    private var remoteService: SystemServiceClient? by mutableStateOf(null)
    private val localService = LocalSystemService(app)
    private var refreshUsersJob: Job? = null

    val isSystemServiceConnected: Boolean
        get() = remoteService != null

    val myPackageInfo =
        PackageInfo()
            .apply {
                packageName = BuildConfig.APPLICATION_ID
                applicationInfo = application.applicationInfo
                versionName = BuildConfig.VERSION_NAME
                setLongVersionCode(BuildConfig.VERSION_CODE.toLong())
            }
            .wrapped()

    val packageInfoConfiguringTransitionState = SeekableTransitionState<PackageInfoWrapper?>(null)
    var currentConfiguringPackageInfo by mutableStateOf<PackageInfoWrapper?>(null)

    private val currentUser = UserInfo.current.copy(id = myPackageInfo.info.getUserId())
    private var _users by mutableStateOf(listOf(currentUser))
    val users
        get() = _users

    val selectedUserFlow =
        appListSettingsStore.data
            .map { it.selectedUser }
            .shareIn(
                viewModelScope,
                started = SharingStarted.Eagerly,
                replay = 1,
            )
    var selectedUser by appListSettingsStore.selectedUser

    val appSortMethodFlow =
        appListSettingsStore.data
            .map { it.sort }
            .shareIn(
                viewModelScope,
                started = SharingStarted.Eagerly,
                replay = 1,
            )
    var appSortMethod by appListSettingsStore.sort

    val appFilteredMethodsFlow =
        appListSettingsStore.data
            .map { it.filtered }
            .shareIn(
                viewModelScope,
                started = SharingStarted.Eagerly,
                replay = 1,
            )
    var appFilteredMethods by appListSettingsStore.filtered

    private var _isAppListError by mutableStateOf(false)
    val isAppListError
        get() = _isAppListError

    val appListErrorSnackbarTrigger = MutableSharedFlow<Unit>()

    private var _isAppListUpdating by mutableStateOf(false)
    val isAppListUpdating
        get() = _isAppListUpdating

    private val appListUpdateTrigger = MutableSharedFlow<Unit>()
    val appListFlow =
        combine(selectedUserFlow, appListUpdateTrigger) { userInfo, _ ->
                queryAppList(userInfo)
            }
            .shareIn(viewModelScope, started = SharingStarted.Eagerly, replay = 1)

    suspend fun queryAppList(userInfo: UserInfo = selectedUser): Set<PackageInfoWrapper> {
        _isAppListUpdating = true
        try {
            val list = queryService(emptyList()) { queryApps(userInfo.id) }
            _isAppListError = list.isEmpty() && remoteService == null
            if (_isAppListError) {
                viewModelScope.launch { appListErrorSnackbarTrigger.emit(Unit) }
                if (userInfo.id == currentUser.id) return setOf(myPackageInfo)
            }
            return list.toSet()
        } finally {
            _isAppListUpdating = false
        }
    }

    fun updateAppList() {
        viewModelScope.launch {
            appListUpdateTrigger.emit(Unit)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val databaseListFlow =
        selectedUserFlow
            .flatMapLatest {
                queryDatabaseList(it)
            }
            .stateIn(viewModelScope, started = SharingStarted.Eagerly, initialValue = emptySet())

    val appLists =
        combine(
                appListFlow,
                databaseListFlow,
                appSortMethodFlow,
                appFilteredMethodsFlow,
            ) { appList, databaseList, sortMethod, filteredMethods ->
                withContext(Dispatchers.IO) {
                        val filters = filteredMethods.subtract(AppFilter.groupingEntries)
                        ((if (AppFilter.Configured !in filteredMethods) {
                            databaseList.asSequence().processed(sortMethod, filters)
                        } else emptyList()) to
                            (if (AppFilter.Unconfigured !in filteredMethods) {
                                appList
                                    .subtract(databaseList)
                                    .asSequence()
                                    .processed(sortMethod, filters)
                            } else emptyList()))
                    }
            }
            .stateIn(
                viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = emptyList<PackageInfoWrapper>() to emptyList(),
            )

    @Composable
    fun collectAppLists(): Pair<List<PackageInfoWrapper>, List<PackageInfoWrapper>> {
        var configured by remember { mutableStateOf(appLists.value.first) }
        var unconfigured by remember { mutableStateOf(appLists.value.second) }

        LaunchedEffect(Unit) {
            appLists.collect { [c, u] ->
                configured = c
                unconfigured = u
            }
        }

        return configured to unconfigured
    }

    val globalDetectionTestTrigger =
        MutableSharedFlow<DetectionMethod>(replay = DetectionCategory.allMethods.size)

    fun test(method: DetectionMethod? = null) {
        if (method != null) {
            viewModelScope.launch { globalDetectionTestTrigger.emit(method) }
            return
        }

        DetectionCategory.allMethods.forEach { method ->
            viewModelScope.launch { globalDetectionTestTrigger.emit(method) }
        }
    }

    fun afterGlobalDetectionChange(method: DetectionMethod) = test(method)

    fun afterGlobalDetectionTest(method: DetectionMethod, result: Boolean) {
        Log.v("Global detection ${method.name} test result: $result")
    }

    context(context: Context)
    fun onResume() {
        updateUsers()
        test()
    }

    fun updateUsers() {
        refreshUsersJob?.cancel()
        refreshUsersJob =
            viewModelScope.launch {
                remoteService = withContext(Dispatchers.IO) { application.remoteSystemService }
                val refreshed = queryService(emptyList()) { queryUsers() }.ifEmpty {
                    listOf(currentUser)
                }
                _users = refreshed
                val selection =
                    refreshed.firstOrNull { it.id == selectedUser.id } ?: refreshed.first()
                if (selection != selectedUser) selectedUser = selection
                updateAppList()
                withContext(Dispatchers.IO) { ScopeController.sync(ScopeController.frameworkScope) }
            }
    }

    private suspend fun <T> queryService(default: T, query: SystemServiceClient.() -> T): T {
        val remote = remoteService
        if (remote != null) {
            try {
                return withContext(Dispatchers.IO) { remote.query() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.Android.w("System service query failed, using local package manager", e)
                if (remoteService === remote) remoteService = null
            }
        }
        return try {
            withContext(Dispatchers.IO) { localService.query() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.Android.w("Local package manager query failed", e)
            default
        }
    }

    fun queryDatabaseList(userInfo: UserInfo? = null) =
        application.database
            .dao()
            .let {
                if (userInfo != null) {
                    it.getPackageInfoFlow(userInfo.id)
                } else {
                    it.getPackageInfoFlow()
                }
            }
            .combine(snapshotFlow { remoteService }) { packages, _ ->
                queryService(emptyList()) { queryApps(packages) }.toSet()
            }
}

private val StoreReadyTimeout = 2.seconds
