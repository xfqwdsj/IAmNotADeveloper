package top.ltfan.notdeveloper.application

import android.app.Application
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import top.ltfan.notdeveloper.ModuleService
import top.ltfan.notdeveloper.configuration.ConfigurationRepository
import top.ltfan.notdeveloper.configuration.PropertyConfiguration
import top.ltfan.notdeveloper.database.PackageSettingsDatabase
import top.ltfan.notdeveloper.datastore.PreferenceStores

class NotDevApplication : Application() {
    val isConfigurationOwner: Boolean
        get() = applicationInfo.uid / 100_000 == 0

    val database by lazy { PackageSettingsDatabase.get() }

    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val stores by lazy { PreferenceStores(this, storeScope) }

    val configuration by lazy { ConfigurationRepository(database.dao()) }
    val propertyConfiguration =
        PropertyConfiguration(
            current = { ModuleService.preferences },
            unavailable = ModuleService::invalidatePropertyPreferences,
        )

    override fun onCreate() {
        super.onCreate()
        if (!isConfigurationOwner) return
        XposedServiceHelper.registerListener(ModuleService)
    }
}
