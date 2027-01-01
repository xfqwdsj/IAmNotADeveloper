package top.ltfan.notdeveloper.configuration

import android.content.SharedPreferences
import java.io.IOException
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class PropertyConfigurationTest {
    @Test
    fun readingExistingSwitchDoesNotPublishOrOverwriteDefaults() = runBlocking {
        val memory = MemoryPreferences().apply { values["ro_debuggable"] = false }
        val store = PropertyConfiguration({ memory.preferences }, { _, _, _ -> })
        assertEquals(false, withTimeout(3.seconds) { store.observeKey("ro_debuggable").first() })
        assertEquals(0, memory.commits)
        assertEquals(true, withTimeout(3.seconds) { store.observeKey("new_property").first() })
        assertEquals(0, memory.commits)
        assertFalse(memory.values.containsKey("new_property"))
    }

    @Test
    fun editingPropertyWritesOnlyItsPreferenceAndNotifiesCollectors() = runBlocking {
        val memory =
            MemoryPreferences().apply {
                values["ro_debuggable"] = false
                values["adb_enabled"] = true
            }
        val store = PropertyConfiguration({ memory.preferences }, { _, _, _ -> })
        val values = Channel<Boolean?>(Channel.UNLIMITED)
        val job = launch { store.observeKey("ro_debuggable").collect { values.send(it) } }
        assertEquals(false, withTimeout(3.seconds) { values.receive() })
        store.setKey("ro_debuggable", true)
        assertEquals(true, withTimeout(3.seconds) { values.receive() })
        assertEquals(mapOf("ro_debuggable" to true, "adb_enabled" to true), memory.values)
        assertEquals(1, memory.commits)
        job.cancel()
        job.join()
        assertTrue(memory.listeners.isEmpty())
    }

    @Test
    fun disconnectedPreferencesCannotBeEditedOrTreatedAsLoadedDefaults() = runBlocking {
        val store = PropertyConfiguration({ null }, { _, _, _ -> })
        assertNull(withTimeout(3.seconds) { store.observeKey("ro_debuggable").first() })
        try {
            store.setKey("ro_debuggable", false)
            fail("Disconnected edit must fail")
        } catch (_: IOException) {}
    }

    @Test
    fun failedFrameworkCommitInvalidatesTheUnconfirmedLocalMap() = runBlocking {
        val memory = MemoryPreferences(commitSucceeds = false)
        var current: SharedPreferences? = memory.preferences
        val store =
            PropertyConfiguration(
                { current },
                { prefs, _, _ -> if (current === prefs) current = null },
            )
        try {
            store.setKey("ro_debuggable", false)
            fail("Failed commit must be reported")
        } catch (_: IOException) {}
        assertEquals(false, memory.values["ro_debuggable"])
        assertNull(current)
        assertNull(withTimeout(3.seconds) { store.observeKey("ro_debuggable").first() })
    }

    /** Models libxposed's listener and update-before-commit behavior without an Android runtime. */
    private class MemoryPreferences(private val commitSucceeds: Boolean = true) {
        val values = mutableMapOf<String, Boolean>()
        val listeners = mutableSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()
        var commits = 0
        val preferences: SharedPreferences =
            proxy(SharedPreferences::class.java) { receiver, method, args ->
                when (method) {
                    "getBoolean" -> values[args[0]] ?: args[1]
                    "contains" -> values.containsKey(args[0])
                    "getAll" -> values.toMap()
                    "registerOnSharedPreferenceChangeListener" -> {
                        listeners += args[0] as SharedPreferences.OnSharedPreferenceChangeListener
                        null
                    }
                    "unregisterOnSharedPreferenceChangeListener" -> {
                        listeners -= args[0] as SharedPreferences.OnSharedPreferenceChangeListener
                        null
                    }
                    "edit" -> editor()
                    "equals" -> receiver === args[0]
                    "hashCode" -> System.identityHashCode(receiver)
                    "toString" -> "MemoryPreferences"
                    else -> error("Unexpected preference method $method")
                }
            }

        private fun editor(): SharedPreferences.Editor {
            val pending = mutableMapOf<String, Boolean>()
            return proxy(SharedPreferences.Editor::class.java) { receiver, method, args ->
                when (method) {
                    "putBoolean" -> {
                        pending[args[0] as String] = args[1] as Boolean
                        receiver
                    }
                    "commit" -> {
                        commits++
                        values.putAll(pending)
                        pending.keys.forEach { key ->
                            listeners.toList().forEach {
                                it.onSharedPreferenceChanged(preferences, key)
                            }
                        }
                        commitSucceeds
                    }
                    else -> error("Unexpected editor method $method")
                }
            }
        }

        @Suppress("UNCHECKED_CAST")
        private fun <T> proxy(type: Class<T>, invoke: (Any, String, Array<out Any?>) -> Any?): T =
            Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { receiver, method, args ->
                invoke(receiver, method.name, args ?: emptyArray())
            } as T
    }
}
