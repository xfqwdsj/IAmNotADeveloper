package top.ltfan.notdeveloper.configuration

import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import top.ltfan.notdeveloper.database.PackageInfo
import top.ltfan.notdeveloper.database.PackageSettingsDao
import top.ltfan.notdeveloper.detection.DetectionMethod

data class DetectionConfiguration(val global: Boolean, val override: Boolean?)

/** Owns configuration writes. SettingsProvider reads this same database via Binder. */
class ConfigurationRepository(private val dao: PackageSettingsDao) {
    fun observe(method: DetectionMethod.SettingsMethod, packageInfo: PackageInfo?) =
        combine(
            global(method),
            packageInfo?.let { override(it, method) } ?: flowOf(null),
        ) { global, override ->
            DetectionConfiguration(global, override)
        }

    fun global(method: DetectionMethod.SettingsMethod) = dao.isGlobalDetectionEnabledFlow(method)

    fun override(packageInfo: PackageInfo, method: DetectionMethod.SettingsMethod) =
        dao.getOverrideFlow(packageInfo.packageName, packageInfo.userId, method.name)

    suspend fun setGlobal(method: DetectionMethod.SettingsMethod, value: Boolean) =
        dao.insertGlobalDetection(method, value)

    suspend fun setOverride(
        packageInfo: PackageInfo,
        method: DetectionMethod.SettingsMethod,
        value: Boolean?,
    ) = dao.setOverride(packageInfo, method.name, value)

    suspend fun clear(packageInfo: PackageInfo) =
        dao.deletePackageInfo(packageInfo.packageName, packageInfo.userId)

    val forceGlobal = dao.forceGlobalFlow()

    suspend fun setForceGlobal(value: Boolean) = dao.setForceGlobal(value)
}
