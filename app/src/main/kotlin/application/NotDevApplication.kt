package top.ltfan.notdeveloper.application

import android.app.Application
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import top.ltfan.m3x.datastore.compose.storeHost
import top.ltfan.notdeveloper.ModuleService
import top.ltfan.notdeveloper.configuration.ConfigurationRepository
import top.ltfan.notdeveloper.configuration.PropertyConfiguration
import top.ltfan.notdeveloper.database.PackageSettingsDatabase
import top.ltfan.notdeveloper.datastore.AppFile
import top.ltfan.notdeveloper.datastore.AppListSettingsStore
import top.ltfan.notdeveloper.settings.UiSettingsModelStore

class NotDevApplication : Application() {
    val isConfigurationOwner: Boolean
        get() = applicationInfo.uid / 100_000 == 0

    val database by lazy { PackageSettingsDatabase.get() }

    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Process-wide store host. One host for the whole process keeps the loaded values in memory, so
     * recreating the UI reads the warm values directly.
     */
    val storeHost by lazy {
        storeHost(storeScope, AppFile(this)).also { host ->
            // Load every persisted model eagerly, before the first composition.
            host.mutable(AppListSettingsStore)
            host.mutable(UiSettingsModelStore)
        }
    }

    val configuration by lazy { ConfigurationRepository(database.dao()) }
    val propertyConfiguration =
        PropertyConfiguration(
            current = { ModuleService.preferences },
            unavailable = ModuleService::invalidatePropertyPreferences,
        )

    override fun onCreate() {
        super.onCreate()
        if (!isConfigurationOwner) return
        // Warm the stores up as early as possible.
        storeHost
        XposedServiceHelper.registerListener(ModuleService)
    }
}
