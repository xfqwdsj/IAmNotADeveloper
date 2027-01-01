package top.ltfan.notdeveloper.xposed

import android.content.SharedPreferences
import android.os.SystemClock
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import top.ltfan.notdeveloper.detection.DetectionMethod
import top.ltfan.notdeveloper.xposed.hook.SettingsHook
import top.ltfan.notdeveloper.xposed.hook.hook
import top.ltfan.notdeveloper.xposed.hook.installSettingsCacheCompatibility
import top.ltfan.notdeveloper.xposed.hook.installSystemHooks

/**
 * Entry point of the module; the framework instantiates it for each module generation in a process
 * and notifies it about every package that is loaded into that process.
 *
 * The module app communicates with the framework through the module service (see
 * [top.ltfan.notdeveloper.ModuleService]).
 */
class Module : XposedModule() {
    @Volatile private var loaded: SharedPreferences? = null
    @Volatile private var retryAt = 0L

    internal val preferences: SharedPreferences?
        get() = loaded ?: if (SystemClock.elapsedRealtime() < retryAt) null else loadPreferences()

    @Synchronized
    private fun loadPreferences(): SharedPreferences? {
        loaded?.let {
            return it
        }
        val now = SystemClock.elapsedRealtime()
        if (now < retryAt) return null
        retryAt = now + 5000
        return try {
            getRemotePreferences(RemotePreferencesGroup).also { loaded = it }
        } catch (e: Exception) {
            Log.e("Remote preferences unavailable, will retry on a later read", e)
            null
        }
    }

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        Log.d(
            "loaded into ${param.processName} by $frameworkName $frameworkVersion (API $apiVersion)",
        )
    }

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        Log.d("installing system server hooks")
        try {
            installSystemHooks(param.classLoader)
        } catch (e: Throwable) {
            Log.e("failed to install system server hooks: ${e.message}", e)
        }
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        val methods =
            if (param.packageName == SettingsHook.SETTINGS_PROVIDER_PACKAGE) {
                installSettingsCacheCompatibility(param)
                DetectionMethod.SettingsMethod.all
            } else {
                if (
                    param.packageName.startsWith("android") ||
                        param.packageName.startsWith("com.android")
                )
                    return
                DetectionMethod.SystemPropertiesMethod.all
            }
        methods.forEach { method ->
            val hook = method.hook
            try {
                val installed = hook.install(param)
                if (installed > 0) {
                    Log.d(
                        "applied ${method.preferenceKey} to ${param.packageName}: $installed method(s)",
                    )
                } else {
                    Log.w("no method hooked for ${method.preferenceKey} in ${param.packageName}")
                }
            } catch (e: Exception) {
                Log.w(
                    "failed to apply ${method.preferenceKey} to ${param.packageName}: ${e.message}",
                    e,
                )
            }
        }
    }
}
