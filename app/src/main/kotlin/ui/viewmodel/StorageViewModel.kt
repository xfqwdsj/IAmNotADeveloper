package top.ltfan.notdeveloper.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import top.ltfan.m3x.datastore.StoreStatus
import top.ltfan.notdeveloper.application.NotDevApplication
import top.ltfan.notdeveloper.datastore.LoadedPreferences

enum class StorageFailure {
    Read,
    Write,
}

data class StorageState(
    val preferences: LoadedPreferences? = null,
    val failure: StorageFailure? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class StorageViewModel(private val app: NotDevApplication) : ViewModel() {
    private val stores = app.stores
    val state =
        stores.loaded
            .flatMapLatest { ready ->
                if (ready == null) {
                    stores.readFailed.map {
                        StorageState(failure = if (it) StorageFailure.Read else null)
                    }
                } else {
                    combine(app.configuration.readFailed, ready.apps.status, ready.ui.status) {
                        database,
                        apps,
                        ui ->
                        val failure =
                            when {
                                database -> StorageFailure.Read
                                apps is StoreStatus.WriteFailed || ui is StoreStatus.WriteFailed ->
                                    StorageFailure.Write
                                else -> null
                            }
                        StorageState(ready, failure)
                    }
                }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, StorageState())

    fun retry() {
        val (preferences, failure) = state.value
        when (failure) {
            StorageFailure.Read ->
                if (preferences == null) stores.retry() else app.configuration.retry()
            StorageFailure.Write ->
                preferences?.run {
                    apps.retrySave()
                    ui.retrySave()
                }
            null -> Unit
        }
    }
}
