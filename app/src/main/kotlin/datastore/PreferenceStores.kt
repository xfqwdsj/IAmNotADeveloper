package top.ltfan.notdeveloper.datastore

import android.content.Context
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.ltfan.m3x.datastore.MutableStore
import top.ltfan.m3x.datastore.StoreHost
import top.ltfan.m3x.datastore.StoreStatus
import top.ltfan.m3x.datastore.compose.storeHost
import top.ltfan.notdeveloper.settings.UiSettingsModelStore
import top.ltfan.notdeveloper.xposed.Log

class LoadedPreferences internal constructor(host: StoreHost) {
    val apps = host.mutable(AppListSettingsStore)
    val ui = host.mutable(UiSettingsModelStore)
}

/**
 * Only publish a host once both models have loaded. Failed hosts must release their files first.
 */
class PreferenceStores(private val context: Context, private val scope: CoroutineScope) {
    private val _loaded = MutableStateFlow<LoadedPreferences?>(null)
    val loaded = _loaded.asStateFlow()
    private val _readFailed = MutableStateFlow(false)
    val readFailed = _readFailed.asStateFlow()

    fun retry() {
        _readFailed.value = false
    }

    init {
        scope.launch {
            while (true) {
                val candidate = storeHost(scope, AppFile(context))
                try {
                    val preferences = LoadedPreferences(candidate)
                    preferences.apps.awaitInitialized()
                    preferences.ui.awaitInitialized()
                    _loaded.value = preferences
                    monitor(preferences.apps)
                    monitor(preferences.ui)
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    candidate.closeAndJoin()
                    Log.Android.e("Preference read failed", e)
                    if (e.invalidPreferenceFile()?.quarantine(context.noBackupFilesDir) == true)
                        continue
                    _readFailed.value = true
                    readFailed.first { !it }
                }
            }
        }
    }

    private fun monitor(store: MutableStore<*>) = scope.launch {
        store.status
            .distinctUntilChangedBy { it is StoreStatus.WriteFailed }
            .collectLatest { status ->
                if (status !is StoreStatus.WriteFailed) return@collectLatest
                Log.Android.e("Preference write failed", status.cause)
                if (status.cause is IOException) {
                    retryWrite({ store.status.value is StoreStatus.WriteFailed }, store::retrySave)
                }
            }
    }
}

internal suspend fun retryWrite(
    failed: () -> Boolean,
    retry: () -> Unit,
    delays: List<Duration> = listOf(250.milliseconds, 1.seconds, 4.seconds),
) {
    for (wait in delays) {
        delay(wait)
        if (!failed()) return
        retry()
    }
}
