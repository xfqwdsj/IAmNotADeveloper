package top.ltfan.notdeveloper.xposed.hook

import android.annotation.SuppressLint
import android.content.ContentProvider
import android.os.Binder
import android.os.Bundle
import android.provider.Settings
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import java.lang.reflect.Executable
import kotlin.reflect.KClass
import top.ltfan.notdeveloper.xposed.Module

/**
 * Reads configuration in SettingsProvider, never in the target app. The public three-argument call
 * contract is present in API 27, the PR's compatibility boundary, Android 16 and Android 17; their
 * private packageValueForCallResult helpers have incompatible two/five/six-argument forms.
 */
class SettingsHook(
    private val settingsType: KClass<*>,
    private val settingKey: String,
    private val preferenceKey: String,
) : Hook {
    @SuppressLint("PrivateApi") // Intercepted deliberately in the Xposed module class loader.
    context(module: Module)
    override fun install(param: PackageReadyParam): Int {
        if (param.packageName != SETTINGS_PROVIDER_PACKAGE) return 0
        val type = Class.forName(SETTINGS_PROVIDER_CLASS, false, param.classLoader)
        val executable =
            type.getDeclaredMethod(
                "call",
                String::class.java,
                String::class.java,
                Bundle::class.java,
            )
        module.hook(executable).intercept(interceptor(executable, param.packageName))
        return 1
    }

    context(module: Module)
    override fun interceptor(executable: Executable, packageName: String): Hooker =
        Hooker { chain ->
            val command =
                when (settingsType.java) {
                    Settings.Global::class.java -> "GET_global"
                    Settings.Secure::class.java -> "GET_secure"
                    else -> return@Hooker chain.proceed()
                }
            if (chain.getArg(0) != command || chain.getArg(1) != settingKey) {
                return@Hooker chain.proceed()
            }
            val provider = chain.thisObject as ContentProvider
            val uid = Binder.getCallingUid()
            // Internal system readers must see the real value, including the device's Settings UI.
            if (uid % 100000 < 10000) return@Hooker chain.proceed()
            val callingPackage = provider.callingPackage
            val packages = provider.context?.packageManager?.getPackagesForUid(uid).orEmpty()
            val caller = callingPackage?.takeIf { it in packages } ?: packages.singleOrNull()
            // An ambiguous identity must not accidentally expose the real setting.
            val hidden =
                caller == null ||
                    SettingsConfigurationClient.isEnabled(
                        provider,
                        caller,
                        uid / 100000,
                        preferenceKey,
                    )
            // Config changes do not mutate Android's settings/generation. Do not let a managed
            // value
            // enter NameValueCache, even when the current override is off: the next edit must be
            // read.
            val args = chain.args.toTypedArray()
            args[2] = (args[2] as? Bundle)?.let { Bundle(it).apply { remove("_track_generation") } }
            val original = chain.proceed(args) as? Bundle ?: return@Hooker null
            if (hidden) Bundle(original).apply { putString("value", "0") } else original
        }

    companion object {
        const val SETTINGS_PROVIDER_PACKAGE = "com.android.providers.settings"
        private const val SETTINGS_PROVIDER_CLASS =
            "com.android.providers.settings.SettingsProvider"
    }
}
