package top.ltfan.notdeveloper

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.ltfan.notdeveloper.configuration.commitProperty
import top.ltfan.notdeveloper.service.ScopeController
import top.ltfan.notdeveloper.xposed.Log
import top.ltfan.notdeveloper.xposed.RemotePreferencesGroup

/**
 * Connection between the module app and the Xposed framework.
 *
 * [XposedServiceHelper] delivers an [XposedService] once the framework knows this module, and
 * [XposedService.getRemotePreferences] returns the preferences that the hooked packages read
 * through the framework. Both properties are Compose state, so the UI follows the service being
 * bound and unbound.
 */
object ModuleService : XposedServiceHelper.OnServiceListener {
    /** The framework of the connected Xposed manager, or `null` while no framework is connected. */
    var service: XposedService? by mutableStateOf(null)
        private set

    /**
     * Remote preferences read only by the process-property hooks, or `null` while the framework
     * delivers none.
     */
    var preferences: SharedPreferences? by mutableStateOf(null)
        private set

    /** Whether the framework is connected, i.e. the module is activated. */
    val isActivated
        get() = service != null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recovery: Job? = null
    private var pending: Pair<String, Boolean>? = null

    @Synchronized
    override fun onServiceBind(service: XposedService) {
        if (this.service !== service) {
            recovery?.cancel()
            pending = null
            preferences = null
            this.service = service
        }
        retryPreferences()
        ScopeController.sync(ScopeController.frameworkScope)
    }

    @Synchronized
    fun retryPreferences() {
        val connected = service ?: return
        if (preferences != null || recovery?.isActive == true) return
        val edit = pending
        recovery = scope.launch {
            for (wait in listOf(Duration.ZERO, 500.milliseconds, 2.seconds)) {
                delay(wait)
                if (service !== connected) return@launch
                try {
                    val prefs = connected.getRemotePreferences(RemotePreferencesGroup)
                    // getRemotePreferences reuses its local map. Republish it only after
                    // the failed edit is acknowledged by the same framework connection.
                    if (edit != null && !prefs.commitProperty(edit.first, edit.second)) continue
                    synchronized(this@ModuleService) {
                        if (service === connected) {
                            pending = null
                            preferences = prefs
                        }
                    }
                    return@launch
                } catch (e: Exception) {
                    Log.Android.w("Cannot restore property preferences", e)
                }
            }
        }
    }

    @Synchronized
    fun invalidatePropertyPreferences(instance: SharedPreferences, key: String, value: Boolean) {
        if (preferences !== instance) return
        preferences = null
        pending = key to value
        recovery = null
        retryPreferences()
    }

    @Synchronized
    override fun onServiceDied(service: XposedService) {
        if (this.service === service) {
            recovery?.cancel()
            pending = null
            this.service = null
            preferences = null
            ScopeController.sync(emptySet())
        }
    }
}
