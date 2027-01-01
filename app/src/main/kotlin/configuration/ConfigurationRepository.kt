package top.ltfan.notdeveloper.configuration

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import top.ltfan.notdeveloper.database.PackageInfo
import top.ltfan.notdeveloper.database.PackageSettingsDao
import top.ltfan.notdeveloper.detection.DetectionMethod
import top.ltfan.notdeveloper.xposed.Log

data class DetectionConfiguration(val global: Boolean, val override: Boolean?)

/** Owns configuration writes. SettingsProvider reads this same database via Binder. */
class ConfigurationRepository(private val dao: PackageSettingsDao) {
    internal val generation = ConfigurationGeneration()
    private val _readFailed = MutableStateFlow(false)
    val readFailed = _readFailed.asStateFlow()
    private val attempts = MutableStateFlow(0L)

    fun retry() {
        _readFailed.value = false
        attempts.update { it + 1 }
    }

    private fun <T> Flow<T>.recoverable() = retryWhen { cause, _ ->
        if (cause !is Exception) throw cause
        Log.Android.e("Cannot read configuration", cause)
        val failedAt = attempts.value
        _readFailed.value = true
        attempts.first { it != failedAt }
        true
    }

    fun packages(userId: Int) = dao.getPackageInfoFlow(userId).recoverable()

    fun observe(method: DetectionMethod.SettingsMethod, packageInfo: PackageInfo?) =
        combine(
                global(method),
                packageInfo?.let { override(it, method) } ?: flowOf(null),
            ) { global, override ->
                DetectionConfiguration(global, override)
            }
            .recoverable()

    fun global(method: DetectionMethod.SettingsMethod) =
        dao.isGlobalDetectionEnabledFlow(method.name)

    fun override(packageInfo: PackageInfo, method: DetectionMethod.SettingsMethod) =
        dao.getOverrideFlow(
            packageInfo.packageName,
            packageInfo.userId,
            packageInfo.appId,
            method.name,
        )

    suspend fun setGlobal(method: DetectionMethod.SettingsMethod, value: Boolean) =
        generation.write {
            dao.insertGlobalDetection(method.name, value)
        }

    suspend fun setOverride(
        packageInfo: PackageInfo,
        method: DetectionMethod.SettingsMethod,
        value: Boolean?,
    ) = generation.write { dao.setOverride(packageInfo, method.name, value) }

    suspend fun clear(packageInfo: PackageInfo) = generation.write {
        dao.deletePackageInfo(packageInfo.packageName, packageInfo.userId, packageInfo.appId)
    }

    val forceGlobal = dao.forceGlobalFlow().recoverable()

    suspend fun setForceGlobal(value: Boolean) = generation.write { dao.setForceGlobal(value) }
}
