package top.ltfan.notdeveloper.configuration

import android.annotation.SuppressLint
import android.content.SharedPreferences
import androidx.compose.runtime.snapshotFlow
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import top.ltfan.notdeveloper.detection.DetectionMethod

/**
 * Direct access to process-property switches. There is no database mirror or default publication.
 */
class PropertyConfiguration(
    private val current: () -> SharedPreferences?,
    private val unavailable: (SharedPreferences, String, Boolean) -> Unit,
) {
    private val writes = Mutex()

    fun observe(method: DetectionMethod.SystemPropertiesMethod) = observeKey(method.name)

    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun observeKey(key: String) = snapshotFlow {
        current()
    }
        .flatMapLatest { preferences ->
            if (preferences == null) flowOf<Boolean?>(null)
            else
                callbackFlow {
                    val listener =
                        SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
                            if (changed == null || changed == key)
                                trySend(preferences.getBoolean(key, true))
                        }
                    preferences.registerOnSharedPreferenceChangeListener(listener)
                    trySend(preferences.getBoolean(key, true))
                    awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
                }
        }
        .conflate()

    suspend fun set(method: DetectionMethod.SystemPropertiesMethod, value: Boolean) =
        setKey(method.name, value)

    internal suspend fun setKey(key: String, value: Boolean) = writes.withLock {
        val preferences = current() ?: throw IOException("Property preferences are unavailable")
        withContext(Dispatchers.IO) {
            val committed =
                try {
                    preferences.commitProperty(key, value)
                } catch (e: Exception) {
                    unavailable(preferences, key, value)
                    throw IOException("The framework property write failed", e)
                }
            if (!committed) {
                // libxposed updates its local map before attempting the Binder write. Its map is
                // not a confirmed framework value after a failed commit; stop presenting it as one.
                unavailable(preferences, key, value)
                throw IOException("The framework did not accept the property switch")
            }
        }
    }
}

/** Keep the Boolean acknowledgement; KTX edit and apply discard it. Called on Dispatchers.IO. */
@SuppressLint("ApplySharedPref", "UseKtx")
internal fun SharedPreferences.commitProperty(key: String, value: Boolean): Boolean =
    edit().putBoolean(key, value).commit()
