package top.ltfan.notdeveloper.ui.viewmodel

import android.content.pm.PackageInfo
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.ltfan.m3x.settingspage.SettingsStoreDescriber
import top.ltfan.notdeveloper.BuildConfig
import top.ltfan.notdeveloper.ModuleService
import top.ltfan.notdeveloper.application.NotDevApplication
import top.ltfan.notdeveloper.data.PackageInfoWrapper
import top.ltfan.notdeveloper.data.UserInfo
import top.ltfan.notdeveloper.data.processed
import top.ltfan.notdeveloper.data.wrapped
import top.ltfan.notdeveloper.datastore.AppFilter
import top.ltfan.notdeveloper.datastore.LoadedPreferences
import top.ltfan.notdeveloper.datastore.filtered
import top.ltfan.notdeveloper.datastore.selectedUser
import top.ltfan.notdeveloper.datastore.sort
import top.ltfan.notdeveloper.log.Log
import top.ltfan.notdeveloper.service.LocalSystemService
import top.ltfan.notdeveloper.service.ScopeController
import top.ltfan.notdeveloper.service.SystemServiceClient
import top.ltfan.notdeveloper.service.remoteSystemService
import top.ltfan.notdeveloper.settings.progressive
import top.ltfan.notdeveloper.settings.settingsDescriber
import top.ltfan.notdeveloper.util.getUserId

class AppViewModel(app: NotDevApplication, preferences: LoadedPreferences) :
    AndroidViewModel<NotDevApplication>(app) {
    private val appListSettingsStore = preferences.apps
    private val uiSettingsStore = preferences.ui

    /** The settings page describer, backed by the persisted user interface settings. */
    val settingsDescriber: SettingsStoreDescriber by lazy {
        uiSettingsStore.settingsDescriber()
    }

    val progressive by uiSettingsStore.progressive

    val detections =
        DetectionState(application.configuration, application.propertyConfiguration, viewModelScope)

    private var remoteService: SystemServiceClient? by mutableStateOf(null)
    private val localService = LocalSystemService(app)
    private var refreshUsersJob: Job? = null

    val isSystemServiceConnected: Boolean
        get() = remoteService != null

    private val myPackageInfo =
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

    var selectedUser by appListSettingsStore.selectedUser

    var appSortMethod by appListSettingsStore.sort
    var appFilteredMethods by appListSettingsStore.filtered

    private var _isAppListError by mutableStateOf(false)
    val isAppListError
        get() = _isAppListError

    val appListErrorSnackbarTrigger = MutableSharedFlow<Unit>()

    private var _isAppListUpdating by mutableStateOf(false)
    val isAppListUpdating
        get() = _isAppListUpdating

    private val refresh = MutableStateFlow<Long?>(null)

    private suspend fun queryAppList(userInfo: UserInfo): Set<PackageInfoWrapper> {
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
        refresh.update { (it ?: 0) + 1 }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val appLists =
        appListSettingsStore.data
            .map { it.selectedUser }
            .distinctUntilChangedBy { it.id }
            .flatMapLatest { user ->
                val apps = refresh.filterNotNull().mapLatest { queryAppList(user) }
                val configured =
                    application.configuration
                        .packages(user.id)
                        .map { it.toSet() }
                        .distinctUntilChanged()
                val options =
                    appListSettingsStore.data
                        .map { (sort, filtered) -> sort to filtered }
                        .distinctUntilChanged()
                combine(apps, configured, options) { installed, packages, [sort, filtered] ->
                        withContext(Dispatchers.Default) {
                            val filters = filtered.subtract(AppFilter.groupingEntries)
                            val [custom, inherited] =
                                installed.partition { it.toDatabaseInfo() in packages }
                            fun List<PackageInfoWrapper>.group(filter: AppFilter) =
                                if (filter in filtered) emptyList()
                                else processed(application.packageManager, sort, filters)
                            custom.group(AppFilter.Configured) to
                                inherited.group(AppFilter.Unconfigured)
                        }
                    }
                    .onStart { emit(emptyList<PackageInfoWrapper>() to emptyList()) }
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                emptyList<PackageInfoWrapper>() to emptyList(),
            )

    fun onResume() {
        ModuleService.retryPreferences()
        updateUsers()
        detections.test()
    }

    fun updateUsers() {
        refreshUsersJob?.cancel()
        refreshUsersJob = viewModelScope.launch {
            remoteService = withContext(Dispatchers.IO) { application.remoteSystemService }
            val refreshed =
                queryService(emptyList()) { queryUsers() }
                    .ifEmpty {
                        listOf(currentUser)
                    }
            _users = refreshed
            val selection = refreshed.firstOrNull { it.id == selectedUser.id } ?: refreshed.first()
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
}
