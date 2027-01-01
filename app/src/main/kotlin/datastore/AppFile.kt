package top.ltfan.notdeveloper.datastore

import android.content.Context
import androidx.datastore.core.FileStorage
import androidx.datastore.core.Serializer
import androidx.datastore.core.Storage
import androidx.datastore.dataStoreFile
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import top.ltfan.m3x.datastore.StoreCodec
import top.ltfan.m3x.datastore.StoreFile

/**
 * The Android file backend: stores every model under the standard `filesDir/datastore/<name>` path
 * via `FileStorage`.
 */
class AppFile(private val context: Context) : StoreFile {
    override fun <T> create(name: String, defaultValue: T, codec: StoreCodec<T>): Storage<T> =
        FileStorage(
            serializer = codec.asDataStoreSerializer(defaultValue, context.dataStoreFile(name)),
            produceFile = { context.dataStoreFile(name) },
        )
}

// FileStorage wraps IOExceptions with file diagnostics. Only quarantine our decoder failures.
internal fun Exception.invalidPreferenceFile() =
    generateSequence<Throwable>(this) { it.cause }
        .filterIsInstance<InvalidPreferenceFile>()
        .firstOrNull()

internal class InvalidPreferenceFile(private val file: File, cause: Exception) :
    IOException(cause) {
    fun quarantine(directory: File): Boolean {
        val target = File(directory, "${file.name}.corrupt")
        return file.renameTo(target)
    }
}

internal fun <T> StoreCodec<T>.asDataStoreSerializer(default: T, file: File) =
    object : Serializer<T> {
        override val defaultValue: T
            get() = default

        override suspend fun readFrom(input: InputStream): T {
            val bytes = input.readBytes()
            if (bytes.isEmpty()) return default
            return try {
                decode(bytes)
            } catch (e: IllegalArgumentException) {
                throw InvalidPreferenceFile(file, e)
            }
        }

        // FileStorage runs serializer calls on the store scope (Dispatchers.IO in
        // NotDevApplication), so the blocking write is intended.
        @Suppress("BlockingMethodInNonBlockingContext")
        override suspend fun writeTo(t: T, output: OutputStream) {
            output.write(encode(t))
        }
    }
