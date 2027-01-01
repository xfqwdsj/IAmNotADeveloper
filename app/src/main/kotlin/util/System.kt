package top.ltfan.notdeveloper.util

import android.annotation.SuppressLint
import android.content.pm.PackageInfo
import kotlin.reflect.full.declaredFunctions

val isMiui: Boolean
    @SuppressLint("PrivateApi")
    get() {
        val clazz = Class.forName("android.os.SystemProperties").kotlin
        val function =
            clazz.declaredFunctions.firstOrNull { it.name == "get" && it.parameters.size == 1 }
        return function?.call("ro.miui.ui.version.name") != ""
    }

fun PackageInfo.getUserId(): Int = requireNotNull(applicationInfo).uid / 100_000

fun PackageInfo.getAppId(): Int = requireNotNull(applicationInfo).uid % 100_000
