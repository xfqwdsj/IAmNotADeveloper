package top.ltfan.notdeveloper.xposed.hook

import android.content.ContentProvider
import android.os.Binder
import android.os.IBinder
import androidx.core.net.toUri
import top.ltfan.notdeveloper.provider.BundleExtraService
import top.ltfan.notdeveloper.provider.CallMethodGet
import top.ltfan.notdeveloper.service.DatabaseServiceInterface
import top.ltfan.notdeveloper.service.unwrap
import top.ltfan.notdeveloper.xposed.Log
import top.ltfan.notdeveloper.xposed.Module

/** Reconnect lazily after Binder death. An unavailable database never means 'stop hiding'. */
internal object SettingsConfigurationClient {
    private data class Connection(val binder: IBinder, val service: DatabaseServiceInterface)

    @Volatile private var connection: Connection? = null

    context(module: Module)
    fun isEnabled(
        provider: ContentProvider,
        packageName: String,
        userId: Int,
        method: String,
    ): Boolean {
        val identity = Binder.clearCallingIdentity()
        return try {
            var current = connection?.takeIf { it.binder.isBinderAlive }
            if (current == null) {
                val context = provider.context ?: return true
                // The module is installed in the owner user; secondary-user configuration is
                // addressed by the explicit userId argument rather than another database copy.
                val binder =
                    context.contentResolver
                        .call(
                            "content://0@notdevsettings".toUri(),
                            CallMethodGet,
                            null,
                            null,
                        )
                        ?.getBinder(BundleExtraService) ?: return true
                current = Connection(binder, binder.unwrap(DatabaseServiceInterface::class))
                connection = current
            }
            current.service.resolveDetection(packageName, userId, method)
        } catch (e: Exception) {
            connection = null
            Log.e("Cannot read settings configuration; keeping the setting hidden", e)
            true
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }
}
