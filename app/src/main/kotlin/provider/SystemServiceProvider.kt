package top.ltfan.notdeveloper.provider

import android.content.ComponentName
import android.content.ContentProvider
import android.content.pm.ApplicationInfo
import android.content.pm.ProviderInfo
import android.os.IBinder
import android.os.Process
import android.os.SystemClock
import top.ltfan.notdeveloper.BuildConfig
import top.ltfan.notdeveloper.log.Log
import top.ltfan.notdeveloper.log.invalidPackage
import top.ltfan.notdeveloper.service.SystemServiceTransport
import top.ltfan.notdeveloper.service.wrap
import top.ltfan.notdeveloper.util.Reflect

class SystemServiceProvider(service: SystemServiceTransport) : BinderProvider() {
    override val binder: IBinder = service.wrap()

    companion object : BinderProvider.Companion {
        override val authority: String = SystemServiceProvider::class.java.name

        val info =
            ProviderInfo().apply {
                authority = Companion.authority
                name = Companion.authority
                exported = true
                grantUriPermissions = true
            }

        /**
         * Builds and returns the [ContentProviderHolder] that the system server should hand to the
         * module app for [authority], or `null` when the caller must not receive it.
         */
        fun patch(
            provider: ContentProvider,
            ams: Any,
            helper: Any,
            caller: Any,
            callingPackage: String,
            callingUid: Int,
            userId: Int,
            stable: Boolean,
            classLoader: ClassLoader,
        ): Any? {
            if (callingPackage != BuildConfig.APPLICATION_ID) {
                Log invalidPackage
                    callingPackage requesting
                    SystemServiceProvider::class.qualifiedName
                return null
            }

            Log.d("Building SystemServiceProvider for $callingPackage")

            val contentProviderRecordClass =
                Reflect.findClass(
                    "com.android.server.am.ContentProviderRecord",
                    classLoader,
                )

            val applicationInfo =
                ApplicationInfo().apply {
                    packageName = "android"
                    uid = Process.SYSTEM_UID
                    flags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
                }
            val providerInfo =
                ProviderInfo(info).apply {
                    processName = "system_server"
                    this.applicationInfo = applicationInfo
                }

            val application = Reflect.currentApplication()
            val record =
                Reflect.newInstance(
                    contentProviderRecordClass,
                    ams,
                    providerInfo,
                    applicationInfo,
                    ComponentName(application, SystemServiceProvider::class.java),
                    true,
                )

            // We intercept before AMS enters its own provider lookup, so it does not hold this
            // lock.
            return synchronized(ams) {
                provider.attachInfo(application, providerInfo)
                val iContentProvider = Reflect.callMethod(provider, "getIContentProvider")
                Reflect.setObjectField(record, "provider", iContentProvider)
                connectLocked(
                    ams,
                    helper,
                    caller,
                    record,
                    callingUid,
                    callingPackage,
                    stable,
                    userId,
                )
            }
        }

        private fun connectLocked(
            ams: Any,
            helper: Any,
            caller: Any,
            record: Any,
            callingUid: Int,
            callingPackage: String,
            stable: Boolean,
            userId: Int,
        ): Any? {
            val getProcessRecord =
                Reflect.bindMethod(ams, "getRecordForAppLOSP", caller)
                    ?: Reflect.bindMethod(ams, "getRecordForAppLocked", caller)
            val processRecord =
                try {
                    getProcessRecord?.invoke()
                } catch (e: ReflectiveOperationException) {
                    Log.w("Failed to query process record for SystemServiceProvider", e)
                    return null
                }
            if (processRecord == null) {
                Log.e("Failed to get process record for SystemServiceProvider")
                return null
            }

            val method = "incProviderCountLocked"
            val helperCall =
                if (helper !== ams) {
                    val args =
                        arrayOf(
                            processRecord,
                            record,
                            null,
                            callingUid,
                            callingPackage,
                            null,
                            stable,
                            true,
                            SystemClock.uptimeMillis(),
                            Reflect.getObjectField(ams, "mProcessList"),
                        )
                    // AOSP Android 12 and newer include expectedUserId.
                    Reflect.bindMethod(helper, method, *args, userId)
                        ?: Reflect.bindMethod(helper, method, *args)
                } else {
                    null
                }

            val connect =
                helperCall
                    // AOSP Android 10–11, then Android 9.
                    ?: Reflect.bindMethod(
                        ams,
                        method,
                        processRecord,
                        record,
                        null,
                        callingUid,
                        callingPackage,
                        null,
                        stable,
                    )
                    ?: Reflect.bindMethod(ams, method, processRecord, record, null, stable)
            val connection =
                try {
                    connect?.invoke()
                } catch (e: ReflectiveOperationException) {
                    Log.w("Failed to open provider connection for SystemServiceProvider", e)
                    return null
                }

            if (connection == null) {
                Log.e("Failed to get connection for SystemServiceProvider")
                return null
            }

            Log.d("Got connection for SystemServiceProvider")

            val newHolder =
                Reflect.bindMethod(record, "newHolder", connection, false)
                    ?: Reflect.bindMethod(record, "newHolder", connection)
                    ?: error("No supported ContentProviderRecord.newHolder signature")
            return newHolder().also {
                Log.d("Returning SystemServiceProvider holder for $callingPackage")
            }
        }
    }
}
