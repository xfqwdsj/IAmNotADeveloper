package top.ltfan.notdeveloper.configuration

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import top.ltfan.notdeveloper.xposed.hook.SettingsLookup

class SettingsLookupTest {
    @Test
    fun returnsBackendValueWhenAvailable() {
        SettingsLookup(1_000).use { lookup ->
            assertFalse(lookup.resolve { false })
        }
    }

    @Test
    fun blockedBackendDoesNotBlockTheRequestOrChangeTheNextResult() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        SettingsLookup(200).use { lookup ->
            try {
                assertTrue(
                    lookup.resolve {
                        started.countDown()
                        release.await(10, TimeUnit.SECONDS)
                        false
                    },
                )
                assertTrue(started.await(1, TimeUnit.SECONDS))
                assertEquals(1L, release.count)
                assertFalse(lookup.resolve { false })
            } finally {
                release.countDown()
            }
        }
    }
}
