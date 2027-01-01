package top.ltfan.notdeveloper.xposed.hook

import android.content.ContentProvider
import android.os.Bundle
import android.os.IBinder
import android.os.SharedMemory
import androidx.core.net.toUri
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference
import top.ltfan.notdeveloper.configuration.GenerationExtra
import top.ltfan.notdeveloper.provider.BundleExtraService
import top.ltfan.notdeveloper.provider.CallMethodGet
import top.ltfan.notdeveloper.service.DatabaseServiceInterface
import top.ltfan.notdeveloper.service.unwrap
import top.ltfan.notdeveloper.xposed.Log
import top.ltfan.notdeveloper.xposed.Module

/** Reconnect lazily after Binder death. An unavailable database never means 'stop hiding'. */
internal object SettingsConfigurationClient {
    private class Connection(val binder: IBinder, extras: Bundle) {
        val service = binder.unwrap(DatabaseServiceInterface::class)

        // The buffer stays strongly reachable throughout a read, including Binder death races.
        @Suppress("DEPRECATION")
        private val mapped =
            try {
                extras.getParcelable<SharedMemory>(GenerationExtra)?.use {
                    it.mapReadOnly().order(ByteOrder.nativeOrder())
                }
            } catch (_: Exception) {
                null
            }
        val cache = mapped?.let { SettingsCache { it.getInt(0) } }
    }

    private val connection = AtomicReference<Connection?>()
    private val lookup = SettingsLookup()

    context(module: Module)
    fun isEnabled(
        provider: ContentProvider,
        packageName: String,
        uid: Int,
        method: String,
    ): Boolean {
        val key = SettingsKey(packageName, uid, method)
        liveConnection()?.cache?.get(key)?.let {
            return it
        }
        return lookup.resolve { read(provider, key) }
    }

    private fun liveConnection() = connection.get()?.takeIf { it.binder.isBinderAlive }

    @Synchronized
    private fun connect(provider: ContentProvider): Connection? {
        liveConnection()?.let {
            return it
        }
        val extras =
            provider.context
                ?.contentResolver
                ?.call(
                    "content://0@notdevsettings".toUri(),
                    CallMethodGet,
                    null,
                    null,
                ) ?: return null
        val binder = extras.getBinder(BundleExtraService) ?: return null
        return Connection(binder, extras).also { connection.set(it) }
    }

    context(module: Module)
    private fun read(provider: ContentProvider, key: SettingsKey): Boolean {
        var current = liveConnection()
        return try {
            val active = current ?: connect(provider)?.also { current = it } ?: return true
            fun query() =
                active.service.resolveDetection(
                    key.packageName,
                    key.uid / 100000,
                    key.uid % 100000,
                    key.method,
                )
            active.cache?.resolve(key, ::query) ?: query()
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
