package top.ltfan.notdeveloper.configuration

import java.io.IOException
import java.io.InputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.serializer
import top.ltfan.notdeveloper.datastore.AppCodec
import top.ltfan.notdeveloper.datastore.InvalidPreferenceFile
import top.ltfan.notdeveloper.datastore.asDataStoreSerializer
import top.ltfan.notdeveloper.datastore.invalidPreferenceFile
import top.ltfan.notdeveloper.datastore.retryWrite

class PreferenceStorageTest {
    @Test
    fun corruptCborIsPreservedAndIoErrorsAreNotQuarantined() = runBlocking {
        val dir = createTempDirectory().toFile()
        try {
            val file = dir.resolve("prefs")
            val codec = AppCodec.create(String.serializer())
            val serializer = codec.asDataStoreSerializer("default", file)
            val data = codec.encode("value")
            assertEquals("value", serializer.readFrom(data.inputStream()))
            val truncated = data.copyOf(2)
            file.writeBytes(truncated)
            val bad =
                assertFailsWith<InvalidPreferenceFile> {
                    serializer.readFrom(truncated.inputStream())
                }
            assertTrue(
                IOException("diagnostics", bad).invalidPreferenceFile()?.quarantine(dir) == true,
            )
            assertContentEquals(truncated, dir.resolve("prefs.corrupt").readBytes())
            val failure = IOException("read failed")
            val input =
                object : InputStream() {
                    override fun read(): Int = throw failure
                }
            assertEquals(failure, assertFailsWith<IOException> { serializer.readFrom(input) })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun retriesAreBoundedAndStopOnSuccess() = runBlocking {
        var calls = 0
        val immediate = List(3) { Duration.ZERO }
        retryWrite({ true }, { calls++ }, immediate)
        assertEquals(3, calls)
        retryWrite({ calls < 4 }, { calls++ }, immediate)
        assertEquals(4, calls)
    }
}
