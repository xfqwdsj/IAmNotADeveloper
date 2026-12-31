package top.ltfan.notdeveloper.xposed.hook

import android.content.ContentProvider
import android.os.IBinder
import androidx.core.net.toUri
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference
import top.ltfan.notdeveloper.provider.BundleExtraService
import top.ltfan.notdeveloper.provider.CallMethodGet
import top.ltfan.notdeveloper.service.DatabaseServiceInterface
import top.ltfan.notdeveloper.service.unwrap
import top.ltfan.notdeveloper.xposed.Log
import top.ltfan.notdeveloper.xposed.Module

/** Reconnect lazily after Binder death. An unavailable database never means 'stop hiding'. */
internal object SettingsConfigurationClient {
    private data class Connection(val binder: IBinder, val service: DatabaseServiceInterface)

    private val connection = AtomicReference<Connection?>()
    private val lookup = SettingsLookup()

    context(module: Module)
    fun isEnabled(
        provider: ContentProvider,
        packageName: String,
        userId: Int,
        method: String,
    ): Boolean = lookup.resolve { read(provider, packageName, userId, method) }

    context(module: Module)
    private fun read(
        provider: ContentProvider,
        packageName: String,
        userId: Int,
        method: String,
    ): Boolean {
        var current = connection.get()?.takeIf { it.binder.isBinderAlive }
        return try {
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
                connection.set(current)
            }
            current.service.resolveDetection(packageName, userId, method)
        } catch (e: Exception) {
            connection.compareAndSet(current, null)
            Log.e("Cannot read settings configuration; keeping the setting hidden", e)
            true
        }
    }
}

/** Bounds the time and worker capacity spent on a potentially stalled module process. */
internal class SettingsLookup(private val timeoutMs: Long = 150) : AutoCloseable {
    private val executor =
        ThreadPoolExecutor(
                4,
                4,
                30,
                TimeUnit.SECONDS,
                ArrayBlockingQueue(16),
            ) { task ->
                Thread(task, "NotDevSettingsLookup").apply { isDaemon = true }
            }
            .apply { allowCoreThreadTimeOut(true) }

    fun resolve(read: () -> Boolean): Boolean {
        val task = FutureTask(read)
        return try {
            executor.execute(task)
            task.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: RejectedExecutionException) {
            true
        } catch (_: TimeoutException) {
            task.cancel(false)
            executor.remove(task)
            true
        } catch (_: InterruptedException) {
            task.cancel(false)
            executor.remove(task)
            Thread.currentThread().interrupt()
            true
        } catch (_: ExecutionException) {
            true
        }
    }

    override fun close() {
        executor.shutdownNow()
    }
}
