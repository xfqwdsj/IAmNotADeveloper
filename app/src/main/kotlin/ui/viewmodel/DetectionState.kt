package top.ltfan.notdeveloper.ui.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import top.ltfan.notdeveloper.configuration.ConfigurationRepository
import top.ltfan.notdeveloper.configuration.DetectionConfiguration
import top.ltfan.notdeveloper.configuration.PropertyConfiguration
import top.ltfan.notdeveloper.database.PackageInfo
import top.ltfan.notdeveloper.detection.DetectionCategory
import top.ltfan.notdeveloper.detection.DetectionMethod
import top.ltfan.notdeveloper.log.Log

class DetectionState(
    private val configuration: ConfigurationRepository,
    private val propertyConfiguration: PropertyConfiguration,
    private val scope: CoroutineScope,
) {
    enum class Save {
        Saving,
        Failed,
    }

    private val resets = mutableStateMapOf<PackageInfo, Save>()

    fun resetState(app: PackageInfo) = resets[app]

    private val edits = mutableStateMapOf<Pair<PackageInfo?, DetectionMethod>, Save>()

    fun saveState(app: PackageInfo?, method: DetectionMethod) = edits[app to method]

    fun observe(app: PackageInfo?, method: DetectionMethod) =
        when (method) {
            is DetectionMethod.SettingsMethod -> configuration.observe(method, app)
            is DetectionMethod.SystemPropertiesMethod ->
                propertyConfiguration.observe(method).map { value ->
                    value?.let { DetectionConfiguration(it, null) }
                }
        }

    /** A lazy list item leaving composition must not cancel an accepted edit. */
    fun update(app: PackageInfo?, method: DetectionMethod, value: Boolean?) {
        val key = app to method
        if (edits[key] == Save.Saving || (app != null && resets[app] == Save.Saving)) return
        edits[key] = Save.Saving
        scope.launch {
            try {
                when (method) {
                    is DetectionMethod.SettingsMethod ->
                        if (app == null) configuration.setGlobal(method, requireNotNull(value))
                        else configuration.setOverride(app, method, value)
                    is DetectionMethod.SystemPropertiesMethod ->
                        propertyConfiguration.set(method, requireNotNull(value))
                }
                edits.remove(key)
                if (app == null) test(method)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                edits[key] = Save.Failed
                Log.Android.e("Failed to save detection configuration", e)
            }
        }
    }

    fun clear(app: PackageInfo, onCleared: () -> Unit) {
        if (resets[app] == Save.Saving) return
        resets[app] = Save.Saving
        scope.launch {
            try {
                configuration.clear(app)
                edits.keys.filter { it.first == app }.forEach(edits::remove)
                resets.remove(app)
                onCleared()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                resets[app] = Save.Failed
                Log.Android.e("Failed to reset app configuration", e)
            }
        }
    }

    var forceGlobalSettings by mutableStateOf(false)
        private set

    init {
        scope.launch {
            configuration.forceGlobal.collect {
                forceGlobalSettings = it
                isConfigurationReady = true
            }
        }
    }

    var isSavingConfiguration by mutableStateOf(false)
        private set

    var configurationSaveFailed by mutableStateOf(false)
        private set

    fun enforceGlobalSettings(value: Boolean) {
        if (isSavingConfiguration) return
        isSavingConfiguration = true
        configurationSaveFailed = false
        scope.launch {
            try {
                configuration.setForceGlobal(value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                configurationSaveFailed = true
                Log.Android.e("Failed to save global configuration policy", e)
            } finally {
                isSavingConfiguration = false
            }
        }
    }

    var isConfigurationReady by mutableStateOf(false)
        private set

    val globalDetectionTestTrigger =
        MutableSharedFlow<DetectionMethod>(replay = DetectionCategory.allMethods.size)

    fun test(method: DetectionMethod? = null) {
        if (method != null) {
            scope.launch { globalDetectionTestTrigger.emit(method) }
            return
        }

        DetectionCategory.allMethods.forEach { method ->
            scope.launch { globalDetectionTestTrigger.emit(method) }
        }
    }

    fun afterGlobalDetectionTest(method: DetectionMethod, result: Boolean) {
        Log.v("Global detection ${method.name} test result: $result")
    }
}
