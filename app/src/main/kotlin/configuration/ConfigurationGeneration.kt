package top.ltfan.notdeveloper.configuration

import android.os.SharedMemory
import android.system.OsConstants
import java.nio.ByteOrder
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import top.ltfan.notdeveloper.xposed.Log

internal const val GenerationExtra = "configuration_generation"

/**
 * Only the owner maps the counter writable. An odd generation disables caching during a
 * transaction. Always invalidate on exit, including cancellation after a successful commit.
 */
internal class ConfigurationGeneration {
    private val writes = Mutex()
    private var generation = 0
    private val counter =
        try {
            val memory = SharedMemory.create(GenerationExtra, Int.SIZE_BYTES)
            try {
                val mapped = memory.mapReadWrite().order(ByteOrder.nativeOrder())
                if (!memory.setProtect(OsConstants.PROT_READ)) {
                    SharedMemory.unmap(mapped)
                    error("Cannot restrict configuration generation to read-only")
                }
                memory to mapped
            } catch (e: Exception) {
                memory.close()
                throw e
            }
        } catch (e: Exception) {
            Log.Android.w("Shared generation unavailable, using direct queries", e)
            null
        }
    val memory
        get() = counter?.first

    suspend fun write(operation: suspend () -> Unit) = writes.withLock {
        counter?.second?.putInt(0, ++generation)
        try {
            operation()
        } finally {
            counter?.second?.putInt(0, ++generation)
        }
    }
}
