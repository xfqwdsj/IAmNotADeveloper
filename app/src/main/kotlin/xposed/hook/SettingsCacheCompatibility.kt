package top.ltfan.notdeveloper.xposed.hook

import android.annotation.SuppressLint
import android.os.Binder
import android.os.Bundle
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import top.ltfan.notdeveloper.configuration.requiresTableCacheBypass
import top.ltfan.notdeveloper.xposed.Module

/**
 * API 27 and the original PR boundary have one tracker per settings table. A tracker obtained by
 * reading an unrelated key would also cache a managed key. Suppress table tracker creation for
 * application readers on these providers, while keeping the per-key path on modern providers.
 */
@SuppressLint("PrivateApi") // Provider signature inspection is intentional in the module process.
context(module: Module)
internal fun installSettingsCacheCompatibility(param: PackageReadyParam) {
    val provider =
        Class.forName("com.android.providers.settings.SettingsProvider", false, param.classLoader)
    val arities =
        provider.declaredMethods
            .filter { it.name == "packageValueForCallResult" }
            .map { it.parameterCount }
            .toSet()
    if (!requiresTableCacheBypass(arities)) return
    val call =
        provider.getDeclaredMethod(
            "call",
            String::class.java,
            String::class.java,
            Bundle::class.java,
        )
    module
        .hook(call)
        .intercept(
            Hooker { chain ->
                if (
                    Binder.getCallingUid() % 100000 < 10000 ||
                        chain.getArg(0) !in listOf("GET_global", "GET_secure")
                ) {
                    return@Hooker chain.proceed()
                }
                val args = chain.args.toTypedArray()
                args[2] =
                    (args[2] as? Bundle)?.let { Bundle(it).apply { remove("_track_generation") } }
                chain.proceed(args)
            },
        )
}
