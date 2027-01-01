package top.ltfan.notdeveloper.provider

import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import top.ltfan.notdeveloper.BuildConfig
import top.ltfan.notdeveloper.configuration.GenerationExtra
import top.ltfan.notdeveloper.log.Log
import top.ltfan.notdeveloper.log.invalidPackage
import top.ltfan.notdeveloper.service.DatabaseService
import top.ltfan.notdeveloper.service.wrap

class DatabaseServiceProvider : BinderProvider() {
    private var _binder: IBinder? = null

    override fun onCreate(): Boolean {
        _binder = DatabaseService(application.database.dao()).wrap()
        return true
    }

    override val binder: IBinder by lazy { _binder!! }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val packages = context!!.packageManager.getPackagesForUid(Binder.getCallingUid()).orEmpty()
        if (packages.none { it in validPackages || it == BuildConfig.APPLICATION_ID }) {
            throw SecurityException("Only system components may read module configuration")
        }
        return super.call(method, arg, extras)?.apply {
            application.configuration.generation.memory?.let { putParcelable(GenerationExtra, it) }
        }
    }

    companion object : BinderProvider.Companion {
        override val authority = "notdevsettings"
        val validPackages = listOf("android", "com.android.providers.settings")

        /** Whether [callingPackage] is allowed to reach the settings database. */
        fun isAllowed(callingPackage: String): Boolean {
            if (callingPackage !in validPackages) {
                Log invalidPackage
                    callingPackage requesting
                    DatabaseServiceProvider::class.qualifiedName
                return false
            }
            return true
        }
    }
}
