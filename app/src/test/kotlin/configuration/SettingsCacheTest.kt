package top.ltfan.notdeveloper.configuration

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import top.ltfan.notdeveloper.xposed.hook.SettingsCache
import top.ltfan.notdeveloper.xposed.hook.SettingsKey

class SettingsCacheTest {
    private val key = SettingsKey("example.app", 10001, "adb_enabled")
    private var version = 0
    private val cache = SettingsCache { version }

    @Test
    fun onlyMatchingInstallUserAndMethodHitTheCache() {
        assertFalse(cache.resolve(key) { false })
        assertFalse(cache.resolve(key) { error("Unexpected IPC") })
        assertNull(cache.get(key.copy(uid = 10002)))
        assertNull(cache.get(key.copy(uid = 1010001)))
        assertNull(cache.get(key.copy(packageName = "other.app")))
        assertNull(cache.get(key.copy(method = "other")))
    }

    @Test
    fun noCachedValueDuringOrAcrossWrites() {
        cache.resolve(key) { false }
        version++
        assertNull(cache.get(key))
        assertFalse(cache.resolve(key) { false })
        version++
        assertNull(cache.get(key))
        cache.resolve(key) {
            version += 2
            false
        }
        assertNull(cache.get(key))
        assertTrue(cache.resolve(key) { true })
    }

    @Test
    fun capacityIsBounded() {
        cache.resolve(key) { false }
        repeat(512) { cache.resolve(key.copy(packageName = "app.$it")) { true } }
        assertNull(cache.get(key))
    }
}
